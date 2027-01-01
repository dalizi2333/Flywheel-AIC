package dev.engine_room.flywheel.protectedprobe;

import static org.lwjgl.opengl.GL33C.*;

import java.util.ArrayList;
import java.util.List;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.opengl.GlTexture;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.textures.GpuTexture;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.client.renderer.item.ItemSkins;
import cn.sh1rocu.tacz.compat.meshloader.render.PolyMeshGpuRenderer;

import dev.engine_room.flywheel.api.skin.SkinPixels;
import dev.engine_room.flywheel.backend.actor.ActorGeometry;
import dev.engine_room.flywheel.backend.item.RigidPartMesh;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemDisplayContext;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.common.NeoForge;

/** Test-only observation of completed TaCZ hand and world draws. Never saves or owns the borrowed resources. */
public final class GunCheck implements PolyMeshGpuRenderer.DrawObserver {
	private static final GunCheck INSTANCE = new GunCheck();
	static final Identifier GEAR = Identifier.fromNamespaceAndPath("fwprobe", "gear");
	static final int ORIGINAL = 264, MARE = 5784;
	private static int draws, vertices, uploads, mareUploads, checkedUploads, handTotal;
	private static boolean batched;
	private static GpuBuffer vbo;
	private static Image base, icon;
	private static final List<GpuBuffer> worldBuffers = new ArrayList<>();
	private static int ground, remote, plain, worldUploads, totalWorldUploads;
	private static Identifier remoteKey;

	private static int lastSamples, groundSamples, remoteSamples;
	private static GpuBuffer shaderVbo;
	private static int shaderRanges, shaderVertices, shaderSamples, shaderUploads, query;
	private static int shaderProgram, pendingStride;
	static IrisTransferCheck transfer;
	private static int handSamples;
	private static final List<GpuBuffer> transferBuffers = new ArrayList<>();

	public static boolean measureWorld() {
		return Probe.OBSERVERS;
	}

	public static void samples(int count) {
		lastSamples = count;
		if (OpticCheck.running()) OpticCheck.rigid(count);
	}

	static void install() {
		// Loading the renderer registers its pipelines. Keep that step on the client thread.
		NeoForge.EVENT_BUS.addListener(RenderFrameEvent.Pre.class, event -> {
			if (PolyMeshGpuRenderer.observer == null) PolyMeshGpuRenderer.observer = INSTANCE;
			draws = vertices = uploads = handTotal = 0;
			if (Probe.PARTS) PartCheck.beginFrame();
			if (OpticCheck.running()) OpticCheck.beginFrame();
			ground = remote = plain = worldUploads = 0;
			GunIndirect.frame();
			indirect = false;
			remoteKey = null;
			lastSamples = handSamples = groundSamples = remoteSamples = 0;
			if (transfer != null) transfer.beginFrame();
			shaderRanges = shaderVertices = shaderSamples = 0;
			batched = false;
		});
	}

	@Override
	public void drawn(boolean flywheel, int count) {
		handSamples += lastSamples;
		lastSamples = 0;
		draws++;
		batched = flywheel;
		vertices = count;
		handTotal += count;
		if (Probe.PARTS) PartCheck.opaque(true);
	}

	@Override
	public void uploaded(boolean flywheel, int count) {
		uploads++;
		if (flywheel && count == MARE) {
			mareUploads++;
			if (Probe.TWO_GUNS) ClusterDraw.handUploaded(uploadedBuffer(ItemSkins.model(Probe.TARGET)));
		}
	}

	@Override
	public void worldUploaded(Identifier key, GpuBuffer buffer, int count) {
		if (!(Probe.TWO_GUNS ? Probe.OTHER : Probe.TARGET).equals(key) || count != MARE || buffer.isClosed())
			throw new AssertionError("Unexpected world mesh upload");
		if (Probe.TWO_GUNS) ClusterDraw.worldUploaded(buffer);
		else worldBuffers.add(buffer);
		worldUploads++;
		totalWorldUploads++;
	}

	@Override
	public void worldDrawn(ItemDisplayContext context, Identifier key, boolean replacement, int count) {
		if (OpticCheck.narrow()) {
			OpticCheck.world(context, key, replacement, count, lastSamples);
			lastSamples = 0;
			return;
		}
		if (Probe.PARTS) PartCheck.opaque(false);
		if (!Probe.OBSERVERS) return;
		int samples = lastSamples;
		lastSamples = 0;
		if (count != (replacement ? MARE : ORIGINAL) || replacement && !(Probe.TWO_GUNS ? Probe.OTHER : Probe.TARGET).equals(key))
			throw new AssertionError("Wrong world mesh for " + context + " " + key + " vertices=" + count);
		if (Probe.TWO_GUNS) {
			if (context != ItemDisplayContext.THIRD_PERSON_RIGHT_HAND)
				throw new AssertionError("Unexpected cluster draw " + context);
			remoteKey = key;
			remote += count;
			remoteSamples += samples;
		} else if (Probe.TARGET.equals(key)) {
			if (context == ItemDisplayContext.GROUND) {
				ground += count;
				groundSamples += samples;
			} else if (context == ItemDisplayContext.THIRD_PERSON_RIGHT_HAND) {
				remote += count;
				remoteSamples += samples;
			} else throw new AssertionError("Unexpected instance context " + context);
		} else if (GEAR.equals(key) && context == ItemDisplayContext.THIRD_PERSON_RIGHT_HAND) {
			plain += count;
			remoteSamples += samples;
		}
	}

	private static boolean indirect;
	private static boolean indirectWorkspace;

	@Override
	public void worldIndirect(ItemDisplayContext context, Identifier key, Identifier albedo, ActorGeometry geometry,
			boolean replacement, int count, boolean shadow, boolean glass) {
		if (Probe.HANDOFF && replacement) {
			if (transfer == null) transfer = new IrisTransferCheck(true);
			if (base == null) captureImages(ItemSkins.model(key));
		}
		GunIndirect.offer(context, key, albedo, geometry, replacement, count, shadow, glass);
	}

	static void indirectDraw(ItemDisplayContext context, int count, int passed) {
		if (indirect || count != MARE || !GunIndirect.live()) throw new AssertionError("Bad world command");
		if (transfer != null) transfer.indirect(context == ItemDisplayContext.GROUND, count, passed);
		indirect = true;
		indirectWorkspace |= Probe.WORKBENCH;
		shaderRanges++;
		shaderVertices += count;
		shaderSamples += passed;
	}

	private static boolean fullDraw() {
		return shaderRanges == (indirect ? 1 : 3) && shaderVertices == MARE && shaderSamples > 0;
	}

	@Override
	public void shaderUploaded(Identifier key, boolean world, GpuBuffer buffer, int count, int stride) {
		if (!Probe.SHADERS || !Probe.TARGET.equals(key) || count != MARE
				|| stride <= DefaultVertexFormat.ENTITY.getVertexSize() || buffer.size() != (long) count * stride
				|| buffer.isClosed())
			throw new AssertionError("Unexpected shader upload " + key + " world=" + world + " stride=" + stride);
		// The handoff probe starts with the pack enabled. Each new grant gets a fresh
		// tracker, even if a remote hand is the first context after reconnect.
		if (Probe.HANDOFF && transfer == null) transfer = new IrisTransferCheck(true);
		if (transfer != null) {
			transfer.upload(world, buffer);
			transferBuffers.add(buffer);
			return;
		}
		if (world != Probe.WORKBENCH || ++shaderUploads != 1) throw new AssertionError("Unexpected shader rebuild");
		shaderVbo = buffer;
		pendingStride = stride;
	}

	@Override
	public void beforeShaderRange(PolyMeshGpuRenderer.DrawEntry entry, int firstVertex) {
		var model = ItemSkins.model(Probe.TARGET);
		if (model == null || !Probe.TARGET.equals(entry.display()) || !model.texture.equals(entry.texture())
				|| entry.bone().vertexBuffer.isClosed() || query != 0)
			throw new AssertionError("Wrong shader range " + firstVertex + " " + status());
		if (Probe.HANDOFF && base == null) captureImages(model);
		if (OpticCheck.narrow()) OpticCheck.before(entry, firstVertex);
		else if (transfer != null) transfer.before(entry, firstVertex);
		else if ((entry.world() != null) != Probe.WORKBENCH || entry.bone().vertexBuffer != shaderVbo
				|| firstVertex != shaderVertices) throw new AssertionError("Unexpected range " + firstVertex);
		// Keep the receiver's upload stack completely free of I/O, including probe logs.
		if (pendingStride != 0) {
			com.mojang.logging.LogUtils.getLogger().info("IRIS_UPLOAD world={} vertices={} stride={}",
					entry.world() != null, MARE, pendingStride);
			pendingStride = 0;
		}
		query = glGenQueries();
		glBeginQuery(GL_SAMPLES_PASSED, query);
	}

	@Override
	public void afterShaderRange(PolyMeshGpuRenderer.DrawEntry entry, boolean completed) {
		glEndQuery(GL_SAMPLES_PASSED);
		int passed;
		try {
			passed = glGetQueryObjecti(query, GL_QUERY_RESULT);
		} finally {
			glDeleteQueries(query);
			query = 0;
		}
		if (!completed) return; // Do not mask a failed draw with a stale texture assertion.
		if (OpticCheck.narrow()) OpticCheck.after(entry, passed);
		else {
			shaderSamples += passed;
			if (transfer != null) transfer.after(entry, passed);
			shaderRanges++;
			shaderVertices += entry.bone().indexCount / 6 * 4;
			if (OpticCheck.running() && entry.world() == null) OpticCheck.handRange(passed);
		}
		var texture = Minecraft.getInstance().getTextureManager().getTexture(entry.texture()).getTexture();
		int active = glGetInteger(GL_ACTIVE_TEXTURE);
		try {
			glActiveTexture(GL_TEXTURE0);
			int program = glGetInteger(GL_CURRENT_PROGRAM);
			if (!(texture instanceof GlTexture gl) || gl.isClosed()) throw new AssertionError("Missing session palette");
			int bound = glGetInteger(GL_TEXTURE_BINDING_2D);
			if (bound != gl.glId() || program == 0)
				throw new AssertionError("Iris albedo expected=" + gl.glId() + " bound=" + bound + " program=" + program);
			MaterialCheck.range(program, entry);
			if (shaderProgram != program) {
				int normal = glGetUniformLocation(program, "iris_NormalMat");
				int inverse = glGetUniformLocation(program, "iris_ModelViewMatInverse");
				if (normal < 0 && inverse < 0) throw new AssertionError("Missing Iris transform uniforms in program " + program);
				shaderProgram = program;
				com.mojang.logging.LogUtils.getLogger().info("IRIS_PROGRAM world={} id={} normal={} inverse={}",
						entry.world() != null, program, normal, inverse);
			}
		} finally {
			glActiveTexture(active);
		}
	}

	static void observeTransfer(Minecraft mc) {
		transfer.observe(mc, handTotal, ground, remote, handSamples, groundSamples, remoteSamples);
	}

	@Override
	public void pendingPickup(Identifier key) {
		if (transfer == null) return;
		if (!Probe.TARGET.equals(key)) throw new AssertionError("Unexpected queued pickup " + key);
		transfer.pending();
	}

	static boolean transferMatches(boolean first, int phase) {
		if (!transfer.matches(phase)) return false;
		if (!first) return matches(false, false) && worldMatches(false, phase, false);
		return !batched && draws == 3 && uploads == 0 && worldUploads == 0 && fullDraw()
				&& handTotal == (phase == 3 ? MARE : ORIGINAL)
				&& ground == (phase == 4 ? MARE : 0) && remote == (phase == 5 ? MARE : 0)
				&& plain == (phase == 5 ? 0 : ORIGINAL);
	}

	static boolean handoffShader(int view, boolean installed) {
		var mc = Minecraft.getInstance();
		if (mc.screen != null || mc.getOverlay() != null || mc.options.hideGui || mc.options.getCameraType() != CameraType.FIRST_PERSON
				|| batched || draws != 3 || uploads != 0 || worldUploads != 0) return false;
		ShaderCheck.verify(true);
		int expected = installed ? MARE : ORIGINAL;
		if (handTotal != (view == 3 ? expected : ORIGINAL) || ground != (view == 4 ? expected : 0)
				|| remote != (view == 5 ? expected : 0) || plain != (view == 5 ? 0 : ORIGINAL)) return false;
		if (!installed) return shaderRanges == 0 && shaderVertices == 0 && ItemSkins.model(Probe.TARGET) == null;
		return fullDraw() && transfer != null
				&& base != null && base.open() && icon.open() && ItemSkins.model(Probe.TARGET) != null;
	}

	private static boolean shaderMesh() {
		if (indirect) return fullDraw() && GunIndirect.live() && ItemSkins.model(Probe.TARGET) != null;
		return shaderRanges == 3 && shaderVertices == MARE && shaderSamples > 0 && shaderUploads == 1
				&& shaderVbo != null && !shaderVbo.isClosed() && ItemSkins.model(Probe.TARGET) != null;
	}

	static boolean irisHand() {
		var player = Minecraft.getInstance().player;
		return !batched && draws == 3 && handTotal == MARE && shaderMesh() && player != null
				&& Probe.TARGET.equals(ItemSkins.modelKey(player.getMainHandItem())) && vbo != null && vbo.isClosed();
	}

	static int replacementUploads() {
		return mareUploads + totalWorldUploads + shaderUploads + (transfer == null ? 0 : transfer.uploads());
	}

	static boolean scoped(boolean held) {
		if (handTotal != (held ? MARE : ORIGINAL) || (held ? plain : remote) != (held ? ORIGINAL : MARE)) return false;
		if (Probe.SHADERS) return !batched && draws == 3 && fullDraw();
		return batched && draws == 1 && handSamples > 0 && remoteSamples > 0 && worldUploads == 0 && uploads == 0;
	}

	static boolean refit(boolean observer) {
		if (observer && transfer != null) return transferMatches(true, 5);
		return batched && draws == 1 && handTotal == ORIGINAL && handSamples > 0
				&& uploads == 0 && worldMatches(observer, 5, observer);
	}

	static boolean returnHand() {
		return shaderVbo != null && shaderVbo.isClosed() && shaderRanges == 0 && mareUploads == 2 && matches(true, true);
	}

	static boolean shaderWorld() {
		if (batched || handTotal != ORIGINAL || remote != MARE || worldUploads != 0 || !shaderMesh()) {
			com.mojang.logging.LogUtils.getLogger().info("WORKBENCH_SHADER_WAIT handTotal={} {}", handTotal, status());
			return false;
		}
		if (totalWorldUploads != 1) throw new AssertionError("Unexpected shader-on world upload " + totalWorldUploads);
		if (!PartCheck.shaderLayers()) throw new AssertionError("Iris hand or world layers " + PartCheck.layers());
		com.mojang.logging.LogUtils.getLogger().info("WORKBENCH_SHADER_MESH hand={} world={} grant=true ranges={} samples={} {}",
				handTotal, remote, shaderRanges, shaderSamples, PartCheck.layers());
		return true;
	}

	static boolean shaderReturn() {
		if (shaderRanges != 0 || (indirectWorkspace ? GunIndirect.live() : shaderVbo == null || !shaderVbo.isClosed())) return false;
		if (!batched || draws != 1 || vertices != ORIGINAL || remote != MARE || remoteSamples <= 0
				|| worldUploads != 0 || ItemSkins.model(Probe.TARGET) == null) return false;
		verifyRebuild(2);
		com.mojang.logging.LogUtils.getLogger().info("WORKBENCH_SHADER_RETURN world={} uploads={} samples={}",
				remote, totalWorldUploads, remoteSamples);
		return true;
	}

	private static void verifyRebuild(int expected) {
		if (totalWorldUploads != expected || worldBuffers.size() != expected || worldBuffers.getLast().isClosed()
				|| worldBuffers.stream().filter(buffer -> !buffer.isClosed()).count() != 1)
			throw new AssertionError("Expected one current world VBO after " + expected + " uploads, saw " + totalWorldUploads);
	}

	static boolean clusterMatches(boolean first, int mask) {
		if (mask < 0 || mask > 3 || !first && mask != 0) throw new AssertionError("Invalid cluster grants " + mask);
		// An upload frame is never a stable sample. B sees X in the world and holds Y, both original.
		return ClusterDraw.matches(first, mask) && batched && draws == 1 && uploads == 0 && worldUploads == 0
				&& vertices == ((mask & 1) != 0 ? MARE : ORIGINAL) && remoteSamples > 0
				&& (first ? Probe.OTHER : Probe.TARGET).equals(remoteKey)
				&& remote == ((mask & 2) != 0 ? MARE : ORIGINAL);
	}

	static void clusterReleased() {
		ClusterDraw.released();
	}

	static boolean worldMatches(boolean first, int phase, boolean installed) {
		if (phase == Probe.AWAY || Probe.COMBINED && phase == Combined.AWAY)
			return ground == 0 && remote == 0 && plain == 0 && worldUploads == 0;
		boolean heldByOther = Probe.COMBINED ? first : first ? phase >= 5 && phase != 6 : phase == 0 || phase == 1 || phase == 3;
		boolean onGround = !Probe.COMBINED && phase == 4;
		int expected = installed ? MARE : ORIGINAL;
		if (remoteSamples <= 0 || onGround && groundSamples <= 0) return false;
		if (worldUploads != 0 || ground != (onGround ? expected : 0) || remote != (heldByOther ? expected : 0)
				|| plain != (heldByOther ? 0 : ORIGINAL)) return false;
		// Leaving the Iris vertex format and reloading resources are separate generation changes.
		int reloads = Probe.WORKBENCH && first && WorkbenchCheck.completedReload() ? (Probe.SHADERS ? 2 : 1) : 0;
		if (reloads != 0 && phase == 1) verifyRebuild(1 + reloads);
		if (Probe.COMBINED && (mareUploads != 0 || totalWorldUploads != (first ? Combined.GUN.models()[phase] + reloads : 0)))
			throw new AssertionError("Unexpected hand/world upload count " + status());
		return ground != MARE && remote != MARE || worldBuffers.stream().anyMatch(buffer -> !buffer.isClosed());
	}

	static boolean matches(boolean protectedGun, boolean installed) {
		var mc = Minecraft.getInstance();
		if (mc.player == null || mc.screen != null || mc.getOverlay() != null
				|| mc.options.getCameraType() != CameraType.FIRST_PERSON || mc.options.hideGui
				|| !mc.player.getOffhandItem().isEmpty()) return false;
		var hand = mc.player.getMainHandItem();
		if (!(hand.getItem() instanceof IGun gun) || !GEAR.equals(gun.getGunId(hand))) return false;
		if (!batched || draws != 1 || vertices != (protectedGun ? MARE : ORIGINAL)) return false;
		var model = ItemSkins.model(Probe.TARGET);
		if (Probe.TRANSFER && (ItemSkins.model(GEAR) != null || ItemSkins.revision(GEAR) != 0))
			throw new AssertionError("Instance binding leaked to the whole gun type");
		if (protectedGun != (ItemSkins.modelKey(hand) != null)) return false;
		if (!installed) return model == null && ItemSkins.revision(Probe.TARGET) == 0 && uploads == 0;
		if (model == null || ItemSkins.revision(Probe.TARGET) <= 0 || model.asset.vertexCount() != MARE) return false;

		if (base == null || checkedUploads != mareUploads) captureImages(model);
		if (checkedUploads != mareUploads) {
			if (vbo != null && !vbo.isClosed()) throw new AssertionError("Old replacement VBO still open");
			vbo = uploadedBuffer(model);
			checkedUploads = mareUploads;
		}
		// A cold upload is allowed. Only count subsequent frames as stable.
		return uploads == 0 && (!protectedGun || vbo != null && !vbo.isClosed()) && base.open() && icon.open();
	}

	private static void captureImages(ItemSkins.DisplayModel model) {
		MaterialCheck.mounted(model);
		var next = image(model.texture, model.asset.palette());
		var nextIcon = image(model.texture.withSuffix("_icon"), model.asset.icon());
		if (base != null && next.gpu != base.gpu) base.assertClosed();
		if (icon != null && nextIcon.gpu != icon.gpu) icon.assertClosed();
		base = next;
		icon = nextIcon;
	}

	// TaCZ exposes the material and its asset, but not the uploaded VBO. A test-only read
	// avoids calling prepare(), which would create a new binding and change the draw under test.
	private static GpuBuffer uploadedBuffer(ItemSkins.DisplayModel model) {
		if (model == null) throw new AssertionError("Missing display model during hand upload");
		try {
			var field = ItemSkins.DisplayModel.class.getDeclaredField("mesh");
			if (!field.trySetAccessible()) throw new AssertionError("TaCZ mesh is not visible to the probe");
			if (field.get(model) instanceof RigidPartMesh mesh && mesh.vertexCount() == MARE)
				return mesh.vertexBuffer();
			throw new AssertionError("TaCZ replacement draw has no matching mesh");
		} catch (ReflectiveOperationException e) {
			throw new AssertionError("Unexpected TaCZ DisplayModel layout", e);
		}
	}

	record Image(NativeImage pixels, GpuTexture gpu) {
		boolean open() { return !pixels.isClosed() && !gpu.isClosed(); }

		void assertClosed() {
			if (!pixels.isClosed() || !gpu.isClosed()) throw new AssertionError("Session image still open");
		}
	}

	static Image image(Identifier id, SkinPixels expected) {
		var texture = Minecraft.getInstance().getTextureManager().getTexture(id);
		if (!(texture instanceof DynamicTexture dynamic)) throw new AssertionError("Missing dynamic texture " + id);
		var pixels = dynamic.getPixels();
		if (pixels.getWidth() != expected.width() || pixels.getHeight() != expected.height())
			throw new AssertionError("Wrong session texture size " + id);
		for (int y = 0; y < expected.height(); y++)
			for (int x = 0; x < expected.width(); x++)
				if (pixels.getPixel(x, y) != expected.argb(x, y))
					throw new AssertionError("Wrong session texture pixels " + id);
		return new Image(pixels, dynamic.getTexture());
	}

	static void requireLiveWorld() {
		if (base == null || icon == null || !base.open() || !icon.open() ||
				worldBuffers.stream().noneMatch(buffer -> !buffer.isClosed()))
			throw new AssertionError("No live replacement to test before disconnect");
	}

	static void neverMounted() {
		if (mareUploads != 0 || totalWorldUploads != 0 || shaderUploads != 0) throw new AssertionError("Unauthorized display mesh uploaded");
		if (Probe.TWO_GUNS) clusterReleased();
		else released();
	}

	static void released() {
		GunIndirect.released();
		MaterialCheck.released();
		for (var buffer : transferBuffers)
			if (!buffer.isClosed()) throw new AssertionError("Transfer shader VBO still open");
		transferBuffers.clear();
		if (Probe.HANDOFF) transfer = null;
		if (shaderVbo != null && !shaderVbo.isClosed()) throw new AssertionError("Session shader VBO still open");
		if (ItemSkins.model(Probe.TARGET) != null || ItemSkins.revision(Probe.TARGET) != 0)
			throw new AssertionError("TaCZ skin binding still installed");
		if (vbo != null && !vbo.isClosed()) throw new AssertionError("Session hand VBO still open");
		vbo = null;
		for (var buffer : worldBuffers)
			if (!buffer.isClosed()) throw new AssertionError("Session world VBO still open");
		worldBuffers.clear();
		if (base != null) {
			base.assertClosed();
			icon.assertClosed();
			base = icon = null;
		}
	}

	static String status() {
		return "TaCZ[draws=" + draws + ",batched=" + batched + ",vertices=" + vertices + ",uploads=" + uploads
				+ ",mareUploads=" + mareUploads + ",revision=" + ItemSkins.revision(Probe.TARGET)
				+ ",ground=" + ground + ",remote=" + remote + ",plain=" + plain + ",worldUploads=" + totalWorldUploads
				+ ",groundSamples=" + groundSamples + ",remoteSamples=" + remoteSamples
				+ ",iris=" + shaderRanges + "/" + shaderVertices + "/" + shaderSamples + "/" + shaderUploads
				+ (Probe.HANDOFF ? ",handTotal=" + handTotal : "")
				+ (Probe.TWO_GUNS ? ",remoteKey=" + remoteKey + ClusterDraw.status()
						: ",vbo=" + (vbo == null ? "none" : vbo.isClosed() ? "closed" : "open")) + "]";
	}
}
