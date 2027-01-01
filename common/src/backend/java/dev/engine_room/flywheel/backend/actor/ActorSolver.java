package dev.engine_room.flywheel.backend.actor;

import java.nio.FloatBuffer;
import java.util.IdentityHashMap;
import java.util.List;

import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL43C;
import org.lwjgl.system.MemoryUtil;

import dev.engine_room.flywheel.backend.compile.FlwPrograms;
import dev.engine_room.flywheel.backend.compile.core.Compilation;
import dev.engine_room.flywheel.backend.compile.core.ProgramLinker;
import dev.engine_room.flywheel.backend.gl.shader.GlProgram;
import dev.engine_room.flywheel.backend.gl.shader.ShaderType;
import dev.engine_room.flywheel.backend.glsl.GlslVersion;
import dev.engine_room.flywheel.lib.util.IdentifierUtil;

/** One compute workgroup per submitted hierarchy. No readback or cross-pass ownership. */
final class ActorSolver implements AutoCloseable {
	// Portable X workgroup count. This bounds jobs per pass, not bones per job.
	static final int MAX_GROUPS = 65535;
	private static final int INPUT = 14;
	private static final int TARGET = GL43C.GL_SHADER_STORAGE_BUFFER;
	private final GlProgram program;
	private final IdentityHashMap<ActorLocalPose, Integer> layouts = new IdentityHashMap<>();
	private final Matrix4f previousRoot = new Matrix4f();
	private final Matrix3f previousNormal = new Matrix3f();
	private FloatBuffer input = MemoryUtil.memAllocFloat(4096);
	private FloatBuffer jobs = MemoryUtil.memAllocFloat(192);
	private int buffer;

	static ActorSolver create() {
		var compilation = new Compilation();
		compilation.version(GlslVersion.V430);
		compilation.appendComponent(FlwPrograms.SOURCES.get(IdentifierUtil.id("instance/actor_solve.glsl")));
		var shader = compilation.compile(ShaderType.COMPUTE, "actor_solve").unwrap();
		try {
			return new ActorSolver(new ProgramLinker().link(List.of(shader), p -> {}));
		} finally {
			shader.delete();
		}
	}

	private ActorSolver(GlProgram program) {
		this.program = program;
	}

	void clear() {
		jobs.clear();
		input.clear();
		layouts.clear();
	}

	int count() {
		return jobs.position() / 3;
	}

	private static FloatBuffer grow(FloatBuffer old, int extra) {
		if (extra <= old.remaining()) return old;
		int size = Math.max(old.capacity() * 2, old.position() + extra);
		var replacement = MemoryUtil.memAllocFloat(size);
		replacement.put(old.flip());
		MemoryUtil.memFree(old);
		return replacement;
	}

	boolean merge(ActorLocalPose pose, int mask) {
		int first = input.position() - pose.values.length;
		return previousRoot.set(first - 25, input).equals(pose.root)
				&& previousNormal.set(first - 9, input).equals(pose.normal)
				&& pose.mergeVisibility(input, first, mask);
	}

	void append(ActorLocalPose pose, int destination) {
		// All indices are exact in float. The 64 MiB palette limits us to 599186 nodes.
		// At most 20 floats per node + 29 per job (65535 jobs) fit in 2^24 floats.
		Integer definition = layouts.get(pose);
		if (definition == null) {
			definition = input.position();
			layouts.put(pose, definition);
			input = grow(input, pose.layout.length).put(pose.layout);
		}
		jobs = grow(jobs, 3).put(definition).put(input.position()).put(destination);
		input = grow(input, pose.values.length + 25);
		pose.root.get(input);
		input.position(input.position() + 16);
		pose.normal.get(input);
		input.position(input.position() + 9);
		input.put(pose.values);
	}

	/** The palette is bound for both compute writes and the subsequent engine reads. */
	void dispatch() {
		int previous = GL43C.glGetInteger(GL43C.GL_CURRENT_PROGRAM);
		var binding = ActorPalette.Binding.save(INPUT);
		int groups = count();
		int table = input.position();
		try {
			input = grow(input, jobs.position()).put(jobs.flip());
			if (buffer == 0) buffer = GL43C.glGenBuffers();
			GL43C.glBindBuffer(TARGET, buffer);
			GL43C.glBufferData(TARGET, input.flip(), GL43C.GL_STREAM_DRAW);
			GL43C.glBindBufferBase(TARGET, INPUT, buffer);
			GL43C.glUseProgram(program.handle());
			GL43C.glUniform1i(0, table);
			GL43C.glDispatchCompute(groups, 1, 1);
			GL43C.glMemoryBarrier(GL43C.GL_SHADER_STORAGE_BARRIER_BIT);
		} finally {
			GL43C.glUseProgram(previous);
			binding.restore();
			clear();
		}
	}

	@Override
	public void close() {
		if (buffer != 0) GL43C.glDeleteBuffers(buffer);
		MemoryUtil.memFree(input);
		MemoryUtil.memFree(jobs);
		program.delete();
	}
}
