package dev.engine_room.flywheel.actorcheck;

import java.lang.reflect.Field;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import org.lwjgl.opengl.GL46C;
import org.lwjgl.system.MemoryStack;

import com.mojang.blaze3d.opengl.GlTexture;

import dev.engine_room.flywheel.api.backend.Backend;
import dev.engine_room.flywheel.api.backend.BackendManager;
import dev.engine_room.flywheel.api.model.Mesh;
import dev.engine_room.flywheel.backend.actor.ActorGeometry;
import dev.engine_room.flywheel.lib.util.ShadersModHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;

/** Synchronous, test-only attribution. No asset names, captures, GL handles or vertex data in the report. */
public final class WorldTrace {
	private record Key(boolean shadow, int image, int indices) {}
	private record Host(Identifier entity, String namespace) {}
	private record Visit(Host host, boolean shadow, boolean shared) {}

	private static final Map<Key, Set<Host>> submitted = new HashMap<>();
	private static final Set<Visit> seen = new HashSet<>();
	private static final Field whole;
	private static int query, instances, indices;
	private static Visit visit;

	static {
		try {
			whole = ActorGeometry.class.getDeclaredField("whole");
			whole.setAccessible(true);
		} catch (ReflectiveOperationException failure) {
			throw new AssertionError(failure);
		}
	}

	public static void begin() {
		submitted.clear();
	}

	public static void accept(Identifier entity, ActorGeometry mesh, Identifier texture) {
		try {
			int count = ((Mesh) whole.get(mesh)).vertexCount() / 4 * 6;
			int image = ((GlTexture) Minecraft.getInstance().getTextureManager().getTexture(texture).getTexture()).glId();
			var key = new Key(ShadersModHelper.isRenderingShadowPass(), image, count);
			submitted.computeIfAbsent(key, ignored -> new HashSet<>()).add(new Host(entity, texture.getNamespace()));
		} catch (IllegalAccessException failure) {
			throw new AssertionError(failure);
		}
	}

	public static void before(int start, int end, long stride) {
		if (submitted.isEmpty() || end <= start || GL46C.glGetQueryi(GL46C.GL_SAMPLES_PASSED, GL46C.GL_CURRENT_QUERY) != 0) return;
		boolean shadow = ShadersModHelper.isRenderingShadowPass();
		int image = GL46C.glGetIntegeri(GL46C.GL_TEXTURE_BINDING_2D, 0);
		if (submitted.keySet().stream().noneMatch(k -> k.shadow == shadow && k.image == image)) return;
		// Ignore empty commands and reject ambiguous mixtures. Only attribute the
		// measured samples if every live command matches the same accepted host.
		int step = Math.toIntExact(stride) / Integer.BYTES;
		Host selected = null;
		int largest = 0, total = 0;
		try (var stack = MemoryStack.stackPush()) {
			var buffer = stack.mallocInt((end - start) * step);
			GL46C.glMemoryBarrier(GL46C.GL_BUFFER_UPDATE_BARRIER_BIT);
			GL46C.glGetBufferSubData(GL46C.GL_DRAW_INDIRECT_BUFFER, start * stride, buffer);
			for (int i = 0; i < buffer.limit(); i += step) {
				int count = buffer.get(i), n = buffer.get(i + 1);
				if (count == 0 || n == 0) continue;
				var hosts = submitted.get(new Key(shadow, image, count));
				if (hosts == null || hosts.size() != 1) return;
				Host host = hosts.iterator().next();
				if (selected != null && !selected.equals(host)) return;
				selected = host;
				largest = Math.max(largest, n);
				total += count * n;
			}
		}
		if (selected == null) return;
		visit = new Visit(selected, shadow, largest > 1);
		if (seen.contains(visit)) return;
		instances = largest;
		indices = total;
		query = GL46C.glGenQueries();
		GL46C.glBeginQuery(GL46C.GL_SAMPLES_PASSED, query);
	}

	public static void after() {
		if (query == 0) return;
		GL46C.glEndQuery(GL46C.GL_SAMPLES_PASSED);
		int samples = GL46C.glGetQueryObjecti(query, GL46C.GL_QUERY_RESULT);
		GL46C.glDeleteQueries(query);
		query = 0;
		if (samples <= 0) return;
		seen.add(visit);
		System.out.println("ACTOR_WORLD backend=" + Backend.REGISTRY.getIdOrThrow(BackendManager.currentBackend())
				+ " entity=" + visit.host.entity + " shadow=" + visit.shadow + " texture=" + visit.host.namespace
				+ " max=" + instances + " indices=" + indices + " samples=" + samples);
	}
}
