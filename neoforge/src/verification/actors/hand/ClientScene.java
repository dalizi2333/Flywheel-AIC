package dev.engine_room.flywheel.actorcheck;

import static org.lwjgl.opengl.GL33C.*;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.ArrayList;
import java.util.List;

import org.joml.Matrix4f;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.opengl.GlStateManager;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.tacz.guns.api.item.IGun;

import cn.sh1rocu.tacz.compat.meshloader.render.PolyMeshGpuRenderer;
import cn.sh1rocu.tacz.compat.meshloader.render.PolyMeshGpuRenderer.DrawEntry;
import dev.engine_room.flywheel.api.backend.Backend;
import dev.engine_room.flywheel.api.backend.BackendManager;
import dev.engine_room.flywheel.lib.util.ShadersModHelper;
import dev.engine_room.flywheel.protectedprobe.DrawTiming;
import dev.engine_room.flywheel.protectedprobe.PairedFrames;

import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;

import static dev.engine_room.flywheel.actorcheck.Control.*;

/** Either replay the hand flush on identical inputs or time unmodified frames with one equipped item. */
public final class ClientScene implements PolyMeshGpuRenderer.DrawObserver {
	private static final Identifier GEAR = Identifier.parse("fwprobe:gear");
	private static final boolean ATLAS = Boolean.getBoolean("hand.atlas");
	private static final boolean LIVE = Boolean.getBoolean("hand.live");
	private PairedFrames live;
	private DrawEntry livePart;
	private final DrawTiming.Counter counter = new DrawTiming.Counter();
	private final int[] sizes = Boolean.getBoolean("hand.reverse") ? new int[]{4, 1} : new int[]{1, 4};
	private MethodHandle hand, submit;
	private TextureTarget backup;
	private DrawTiming timing;
	private int trial, frames, samples, poseTick, stable, draws, firstUpload, verts, countedVertices;
	private boolean measuring, ranges, replaying;
	private Throwable error;

	ClientScene() {
		check(PolyMeshGpuRenderer.observer == null, "A second observer would invalidate this timing");
		PolyMeshGpuRenderer.observer = this;
	}

	@SubscribeEvent(priority = EventPriority.LOWEST)
	public void begin(RenderFrameEvent.Pre event) {
		draws = 0;
		if (live != null && !live.done()) {
			countedVertices = 0;
			live.begin();
		}
	}

	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public void end(RenderFrameEvent.Post event) {
		if (live == null || live.done()) return;
		boolean grouped = live.grouped();
		live.end();
		check(draws == (grouped ? 1 : 3) && countedVertices == verts, "Wrong hand draw count or vertex total");
	}

	@Override
	public boolean forceRanges() {
		return live != null && !live.done() ? !live.grouped() : replaying && ranges;
	}

	@Override
	public void uploaded(boolean flywheel, int count) {
		firstUpload++;
		check(!measuring && flywheel && firstUpload == 1, "Unexpected cold or steady upload");
		verts = count;
	}

	@Override
	public void drawn(boolean flywheel, int count) {
		if (ATLAS) {
			if (measuring) check(flywheel && ++draws == 1 && count == verts, "Unexpected mesh draw during icon timing");
			return;
		}
		if (LIVE) {
			if (live == null) {
				// Borrow a reference before any timing starts. No inspection during a timed frame.
				if (livePart == null && flywheel) {
					try {
						var queue = PolyMeshGpuRenderer.class.getDeclaredField("HAND_DRAWS");
						check(queue.trySetAccessible(), "Cannot inspect the hand batch");
						livePart = (DrawEntry) ((List<?>) queue.get(null)).getFirst();
					} catch (ReflectiveOperationException e) {
						error = e;
					}
				}
			} else {
				check(flywheel == live.grouped(), "Unexpected live hand fallback");
				draws++;
				countedVertices += count;
			}
			return;
		}
		if (replaying) {
			check(flywheel != ranges, "Unexpected hand fallback");
			counter.draw(1);
			countedVertices += count;
			return;
		}
		if (!measuring || error != null) return;
		try {
			draws++;
			check(flywheel && draws == 1 && count == verts, "Missing, repeated or incomplete live submission");
			sample(Minecraft.getInstance().getMainRenderTarget());
		} catch (Throwable problem) {
			error = problem;
		}
	}

	private void checkSetup() {
		var backend = Backend.REGISTRY.getIdOrThrow(BackendManager.currentBackend()).toString();
		check("flywheel:indirect".equals(backend) && !ShadersModHelper.isShaderPackInUse(), "Unexpected backend " + backend);
		check(verts == 264 || verts == 4224 || verts == 67584, "Unexpected gear size " + verts);
		LOG.info("HAND_TIMING_START backend={} vertices={} uploads={}", backend, verts, firstUpload);
	}

	private void open(RenderTarget main) throws ReflectiveOperationException {
		checkSetup();
		var type = PolyMeshGpuRenderer.class;
		var lookup = MethodHandles.privateLookupIn(type, MethodHandles.lookup());
		hand = lookup.findStaticGetter(type, "HAND_DRAWS", List.class);
		submit = lookup.findStatic(type, "drawList", MethodType.methodType(void.class, List.class, boolean.class, boolean.class));
		backup = new TextureTarget("Hand test backup", main.width, main.height, true);
	}

	// HandTarget only accepts the real, unredirected hand pass. Save and restore it on the GPU.
	private static void copy(RenderTarget source, RenderTarget dest) {
		var encoder = RenderSystem.getDevice().createCommandEncoder();
		encoder.copyTextureToTexture(source.getColorTexture(), dest.getColorTexture(), 0, 0, 0, 0, 0, source.width, source.height);
		encoder.copyTextureToTexture(source.getDepthTexture(), dest.getDepthTexture(), 0, 0, 0, 0, 0, source.width, source.height);
	}

	@SuppressWarnings("unchecked")
	private void sample(RenderTarget target) throws Throwable {
		if (backup == null) open(target);
		check(target.width == backup.width && target.height == backup.height, "Unexpected resize");
		var entries = (List<DrawEntry>) hand.invokeExact();
		var buffer = entries.getFirst().bone().vertexBuffer;
		check(entries.size() == 3 && entries.stream().allMatch(e -> e.world() == null && e.bone().vertexBuffer == buffer),
				"Expected three hand parts from the same mesh");
		int size = sizes[trial];
		if (timing == null) timing = new DrawTiming("hand", size, counter, 120);
		var poses = new ArrayList<List<DrawEntry>>(size);
		for (int i = 0; i < size; i++) {
			var parts = new ArrayList<DrawEntry>(entries.size());
			for (var entry : entries) {
				var pose = new Matrix4f(entry.model());
				if (size > 1) pose.translateLocal(-.13f * (i % 2), .13f * (i / 2), 0);
				float phase = .065f * poseTick + .7f * i + 1.2f * parts.size();
				pose.rotateZ(.17f * (float) Math.sin(phase));
				parts.add(new DrawEntry(pose, entry.texture(), entry.bone(), entry.display()));
			}
			poses.add(parts);
		}
		int draw = glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING), read = glGetInteger(GL_READ_FRAMEBUFFER_BINDING);
		copy(target, backup);
		try {
			samples++;
			poseTick++;
			if (timing.next(target, () -> replay(poses, true), () -> replay(poses, false), size * 3, size,
					"verticesEach=" + verts + " draws=" + (size * 3) + "/" + size + " sharedVertexBytes=" + buffer.size()
							+ " matrixBytes=" + (size * 3 * 64) + " vertexUploads=0")) {
				timing.report(target);
				storage(entries.getFirst(), size);
				timing = null;
				poseTick = 0;
				trial++;
			}
		} finally {
			copy(backup, target);
			GlStateManager._glBindFramebuffer(GL_DRAW_FRAMEBUFFER, draw);
			GlStateManager._glBindFramebuffer(GL_READ_FRAMEBUFFER, read);
		}
	}

	private static Object field(Object owner, String name) throws ReflectiveOperationException {
		var value = owner.getClass().getDeclaredField(name);
		if (!value.trySetAccessible()) throw new AssertionError("Cannot inspect hand allocation " + name);
		return value.get(owner);
	}

	// Inspect only the current ring after all timing queries have retired. Avoid attributing old buffers
	// or driver allocations to this draw. The live object and both variants share one mesh.
	private static void storage(DrawEntry entry, int size) throws ReflectiveOperationException {
		var mesh = field(field(entry.bone(), "batch"), "mesh");
		var transforms = field(mesh, "transforms");
		int blockBytes = (int) field(transforms, "blockSize");
		var buffers = (GpuBuffer[]) field(field(transforms, "ringBuffer"), "buffers");
		long ringBytes = 0;
		for (var buffer : buffers) ringBytes += buffer.size();
		int alignment = RenderSystem.getDevice().getUniformOffsetAlignment();
		check(blockBytes % alignment == 0 && blockBytes >= 3 * 64, "Undersized palette or invalid alignment");
		// A replay frame also renders the original item. A live frame only draws the equipped gun.
		int slices = LIVE ? 1 : size + 1;
		check(buffers.length == 3 && ringBytes >= (long) buffers.length * slices * blockBytes, "Missing pose storage");
		LOG.info("HAND_TIMING_MEMORY size={} alignment={} ringBuffers={} blockBytes={} sharedRingBytes={} vertexBytes={}",
				size, alignment, buffers.length, blockBytes, ringBytes, entry.bone().vertexBuffer.size());
	}

	private void replay(List<List<DrawEntry>> poses, boolean separate) throws Throwable {
		replaying = true;
		ranges = separate;
		countedVertices = 0;
		try {
			for (var parts : poses) submit.invokeExact(parts, false, false);
			check(countedVertices == verts * poses.size(), "Submission dropped a part");
		} finally {
			replaying = false;
		}
	}

	boolean frame(Minecraft mc) throws ReflectiveOperationException {
		if (error != null) throw new AssertionError("Hand timing failed", error);
		check(++frames < 3000, "No stable first-person gear");
		if (ATLAS && measuring) {
			check(firstUpload == 1 && draws == 1 && glGetError() == GL_NO_ERROR, "Interrupted icon timing");
			if (!AtlasTiming.frame(verts)) return false;
			PolyMeshGpuRenderer.observer = null;
			return true;
		}
		if (live != null) {
			check(firstUpload == 1 && glGetError() == GL_NO_ERROR, "Live frame upload or GL error");
			check(mc.getMainRenderTarget().width == 854 && mc.getMainRenderTarget().height == 480
					&& !mc.options.enableVsync().get() && mc.getFramerateLimitTracker().getFramerateLimit() >= 260,
					"Live target, VSync or frame limit changed");
			if (!live.done()) return false;
			live.report("HAND_FRAME_PASS", 1, 3, 1);
			storage(livePart, 1);
			livePart = null;
			PolyMeshGpuRenderer.observer = null;
			LOG.info("HAND_TIMING_LIVE verticesEach={} uploads={} reverse={} resolution=854x480 uncapped=1 replay=0 backup=0", verts, firstUpload,
					Boolean.getBoolean("hand.reverse"));
			return true;
		}
		if (measuring) {
			check(draws == 1 && firstUpload == 1 && glGetError() == GL_NO_ERROR, "Interrupted hand or GL error");
			if (trial < sizes.length) return false;
			measuring = false;
			PolyMeshGpuRenderer.observer = null;
			backup.destroyBuffers();
			LOG.info("HAND_TIMING_PASS pairsWithWarmup={} uploads={} verticesEach={}", samples, firstUpload, verts);
			return true;
		}
		var stack = mc.player.getMainHandItem();
		if (mc.options.getCameraType().isFirstPerson() && !mc.options.hideGui
				&& stack.getItem() instanceof IGun gun && GEAR.equals(gun.getGunId(stack)) && verts > 0) {
			if (++stable >= 100 && mc.player.tickCount > 70) {
				measuring = true;
				if (ATLAS) {
					checkSetup();
					AtlasTiming.start(mc);
				} else if (LIVE) {
					checkSetup();
					check(livePart != null && mc.getMainRenderTarget().width == 854 && mc.getMainRenderTarget().height == 480,
							"Unexpected live hand or target");
					check(!mc.options.enableVsync().get() && mc.getFramerateLimitTracker().getFramerateLimit() >= 260,
							"Live timing needs VSync off and an unlimited frame rate");
					LOG.info("HAND_TIMING_DEVICE renderer={} GL={}", glGetString(GL_RENDERER), glGetString(GL_VERSION));
					live = new PairedFrames(120, Boolean.getBoolean("hand.reverse"));
				}
			}
		} else {
			stable = 0;
		}
		return false;
	}
}
