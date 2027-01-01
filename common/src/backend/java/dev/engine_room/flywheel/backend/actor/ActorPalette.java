package dev.engine_room.flywheel.backend.actor;

import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.List;

import org.jspecify.annotations.Nullable;
import org.lwjgl.opengl.GL43C;
import org.lwjgl.system.MemoryUtil;

import dev.engine_room.flywheel.api.backend.Engine;
import dev.engine_room.flywheel.api.backend.RenderContext;
import dev.engine_room.flywheel.backend.compile.FlwPrograms;

/** Frame-scoped affine palette read by both the culling and the vertex stages. */
final class ActorPalette implements AutoCloseable {
	// Flywheel uses 0..7. Colorwheel uses 0..9 and relocates Iris' pack buffers by 10.
	// Shader pack conflicts must be excluded before enabling this stream.
	static final int BINDING = 15;
	static final int MAX_BYTES = 64 << 20;
	private static final int TARGET = GL43C.GL_SHADER_STORAGE_BUFFER;
	private static final int BIND = GL43C.GL_SHADER_STORAGE_BUFFER_BINDING;
	private final int capacity;
	private final List<Span> spans = new ArrayList<>();
	private @Nullable ActorSolver solver;
	private int used;
	private FloatBuffer data;
	private int buffer;
	private boolean live;

	static boolean supported() {
		return GL43C.glGetInteger(GL43C.GL_MAX_SHADER_STORAGE_BUFFER_BINDINGS) > BINDING
				&& GL43C.glGetInteger(GL43C.GL_MAX_VERTEX_SHADER_STORAGE_BLOCKS) >= 8
				&& GL43C.glGetInteger(GL43C.GL_MAX_COMPUTE_SHADER_STORAGE_BLOCKS) >= 8;
	}

	ActorPalette() {
		int bytes = Math.min(MAX_BYTES, GL43C.glGetInteger(GL43C.GL_MAX_SHADER_STORAGE_BLOCK_SIZE));
		capacity = bytes / Float.BYTES;
		if (Boolean.getBoolean("flywheel.actor.compute")) {
			try {
				solver = ActorSolver.create();
			} catch (RuntimeException failure) {
				FlwPrograms.LOGGER.warn("Local hierarchy shader unavailable, keeping host bone transforms", failure);
			}
		}
	}

	void begin() {
		reset();
		live = false;
	}

	private void reset() {
		used = 0;
		spans.clear();
		if (data != null) data.clear();
		if (solver != null) solver.clear();
	}

	boolean fits(int parts) {
		return parts <= Short.MAX_VALUE && parts <= capacity / ActorPose.STRIDE - used;
	}

	boolean hasSolver() {
		return solver != null;
	}

	boolean canSolve(ActorLocalPose pose) {
		return solver != null && solver.count() < ActorSolver.MAX_GROUPS && fits(pose.geometry.partCount())
				&& pose.size() <= capacity / ActorPose.STRIDE - used;
	}

	int append(ActorGeometry geometry, ActorPose pose, boolean centerLight) {
		int destination = used;
		if (pose.locals != null) {
			if (solver == null) throw new IllegalStateException("Local pose without a solver");
			solver.append(pose.locals, destination);
			used += pose.locals.size();
			return destination;
		}
		if (used != 0 && solver != null && solver.count() != 0
				&& (spans.isEmpty() || spans.getLast().end != used)) {
			spans.add(new Span(used, data == null ? 0 : data.position()));
		}
		int first = data == null ? 0 : data.position();
		int required = first + geometry.partCount() * ActorPose.STRIDE;
		if (data == null || data.capacity() < required) {
			int size = Math.min(capacity, Math.max(4096, Integer.highestOneBit(required - 1) * 2));
			var next = MemoryUtil.memAllocFloat(size);
			if (data != null) {
				next.put(data.flip());
				MemoryUtil.memFree(data);
			}
			data = next;
		}
		pose.palette(data, geometry, centerLight);
		used += geometry.partCount();
		if (!spans.isEmpty()) spans.getLast().end = used;
		return destination;
	}

	// CPU matrices are packed densely in staging. Upload each contiguous run once and
	// never transfer space reserved for GPU results. The common all-CPU path is unchanged.
	private static final class Span {
		final int destination, source;
		int end;

		Span(int destination, int source) {
			this.destination = destination;
			this.source = source;
		}
	}

	private void upload() {
		if (solver == null || solver.count() == 0) {
			GL43C.glBufferData(TARGET, data.flip(), GL43C.GL_STREAM_DRAW);
			return;
		}
		GL43C.glBufferData(TARGET, (long) used * ActorPose.STRIDE * Float.BYTES, GL43C.GL_STREAM_DRAW);
		if (data == null || data.position() == 0) return;
		int prefix = spans.isEmpty() ? data.position() : spans.getFirst().source;
		if (prefix > 0) GL43C.glBufferSubData(TARGET, 0, data.slice(0, prefix));
		for (var span : spans) {
			int size = (span.end - span.destination) * ActorPose.STRIDE;
			GL43C.glBufferSubData(TARGET, (long) span.destination * ActorPose.STRIDE * Float.BYTES, data.slice(span.source, size));
		}
	}

	record Binding(int index, int name, long start, long size) {
		static Binding save(int index) {
			int name = GL43C.glGetIntegeri(BIND, index);
			if (name == 0) return new Binding(index, 0, 0, 0);
			return new Binding(index, name, GL43C.glGetInteger64i(GL43C.GL_SHADER_STORAGE_BUFFER_START, index),
					GL43C.glGetInteger64i(GL43C.GL_SHADER_STORAGE_BUFFER_SIZE, index));
		}

		void restore() {
			if (size == 0) GL43C.glBindBufferBase(TARGET, index, name);
			else GL43C.glBindBufferRange(TARGET, index, name, start, size);
		}
	}

	void render(Engine engine, RenderContext context) {
		boolean upload = used > 0;
		if (!upload && !live) {
			engine.render(context);
			return;
		}
		int generic = GL43C.glGetInteger(BIND);
		var previous = Binding.save(BINDING);
		try {
			if (upload) {
				if (buffer == 0) buffer = GL43C.glGenBuffers();
				GL43C.glBindBuffer(TARGET, buffer);
				upload();
				live = true;
			}
			GL43C.glBindBufferBase(TARGET, BINDING, buffer);
			if (upload) {
				if (solver != null && solver.count() > 0) solver.dispatch();
				reset();
			}
			engine.render(context);
		} finally {
			previous.restore();
			GL43C.glBindBuffer(TARGET, generic);
		}
	}

	@Override
	public void close() {
		if (solver != null) solver.close();
		solver = null;
		if (data != null) MemoryUtil.memFree(data);
		if (buffer != 0) GL43C.glDeleteBuffers(buffer);
		data = null;
		buffer = 0;
		live = false;
	}
}
