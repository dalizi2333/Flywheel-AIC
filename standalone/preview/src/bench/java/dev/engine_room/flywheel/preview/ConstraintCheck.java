package dev.engine_room.flywheel.preview;

import static org.lwjgl.glfw.GLFW.*;
import static org.lwjgl.opengl.GL43C.*;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL;

import com.elfmcys.ysm.model.BedrockGeometry;
import com.elfmcys.ysm.model.BedrockGeometry.Node;
import com.elfmcys.ysm.model.VisualConstraints;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import dev.engine_room.flywheel.backend.pose.GpuPose;
import dev.engine_room.flywheel.render.gl.ActorMesh;
import dev.engine_room.flywheel.scene.OpenModel;

/** Read-only local fixtures. No distribution, animation scripts, model cache or game client. */
public final class ConstraintCheck {
	private static final float DT = 1f / 60, EPS = 1e-4f;
	private final List<Node> bones;
	private final VisualConstraints rig;
	private final ByteBuffer locals, actual, control, plain;
	private final int stride;
	private final Hinge[] hinges;
	private final float[] response;
	private final float[] peakDegrees = new float[3];
	private float maxPivot, maxAxis;

	private record Hinge(Node node, Vector3f axis, int degrees) {}

	private ConstraintCheck(Path root, boolean scaled) throws IOException {
		BedrockGeometry mesh;
		// Parse all authored bones and cubes. A white coverage mask avoids loading the artwork.
		try (var reader = Files.newBufferedReader(root.resolve("models/main.json"))) {
			mesh = BedrockGeometry.read(reader, 1, 1, (x, y) -> 255, null);
		}
		bones = mesh.nodes();
		JsonObject spec;
		try (var reader = Files.newBufferedReader(root.resolve("physics.json"))) {
			spec = JsonParser.parseReader(reader).getAsJsonObject();
		}
		rig = VisualConstraints.compile(mesh, spec);
		stride = scaled ? GpuPose.SCALED_LOCAL_STRIDE : GpuPose.LOCAL_STRIDE;
		locals = BufferUtils.createByteBuffer(bones.size() * stride);
		actual = BufferUtils.createByteBuffer(bones.size() * GpuPose.PALETTE_STRIDE);
		control = BufferUtils.createByteBuffer(actual.capacity());
		plain = BufferUtils.createByteBuffer(actual.capacity());
		var joints = spec.getAsJsonArray("joints");
		hinges = new Hinge[joints.size()];
		response = new float[hinges.length];
		for (int i = 0; i < hinges.length; i++) {
			var joint = joints.get(i).getAsJsonObject();
			var node = bone(joint.get("anchor_bone").getAsString());
			var limit = joint.getAsJsonObject("rotation_limit");
			boolean twist = limit.get("twist_max").getAsFloat() > 0;
			int degrees = limit.get(twist ? "twist_max" : "swing_y_max").getAsInt();
			var angles = joint.getAsJsonArray("anchor_rotation");
			var axis = twist ? new Vector3f(1, 0, 0) : new Vector3f(0, 1, 0);
			for (int j = 0; j < 3; j++) {
				float r = (float) Math.toRadians(angles.get(j).getAsDouble());
				if (j == 0) axis.rotateX(r);
				if (j == 1) axis.rotateY(r);
				if (j == 2) axis.rotateZ(r);
			}
			if (degrees != 11 + 3 * (i % 3)
					|| axis.distance(new Vector3f(node.index() * VisualConstraints.STRIDE, rig.constraints())) > EPS
					|| Math.abs(Math.toRadians(degrees) - rig.skeleton().getFloat(node.index() * GpuPose.SKELETON_STRIDE + 28)) > EPS)
				throw new AssertionError("Unexpected hinge geometry at " + node.name());
			hinges[i] = new Hinge(node, axis, degrees);
		}
	}

	private Node bone(String name) {
		return bones.stream().filter(b -> name.equals(b.name())).findFirst().orElseThrow();
	}

	private void animate(float yaw) {
		locals.clear();
		for (var node : bones) {
			var r = node.rotation();
			locals.putFloat(r.x()).putFloat(r.y() + (node.name().equals("AllBody") ? yaw : 0)).putFloat(r.z()).putInt(0);
			locals.putLong(0).putLong(0).putInt(-1).putInt(-1).putInt(1).putInt(node.index());
			if (stride == GpuPose.SCALED_LOCAL_STRIDE) locals.putFloat(1).putFloat(1).putFloat(1).putFloat(0);
		}
		locals.flip();
	}

	private static void read(int id, ByteBuffer result) {
		int previous = glGetInteger(GL_COPY_READ_BUFFER);
		try {
			glBindBuffer(GL_COPY_READ_BUFFER, id);
			if (glGetBufferParameteri(GL_COPY_READ_BUFFER, GL_BUFFER_SIZE) != result.capacity())
				throw new AssertionError("Invalid constrained palette size");
			glGetBufferSubData(GL_COPY_READ_BUFFER, 0, result);
		} finally {
			glBindBuffer(GL_COPY_READ_BUFFER, previous);
		}
		if (glGetError() != GL_NO_ERROR) throw new AssertionError("OpenGL error on palette read");
	}

	private static Matrix4f matrix(ByteBuffer data, int index) {
		return new Matrix4f().set(index * GpuPose.PALETTE_STRIDE, data);
	}

	private static Matrix4f relative(ByteBuffer data, Node node) {
		return matrix(data, node.parent()).invertAffine().mul(matrix(data, node.index()));
	}

	// Measure each hinge in its parent's current coordinates, removing the authored local pose.
	private float checkHinges(ByteBuffer data, ByteBuffer other) {
		float lag = 0;
		for (int index = 0; index < hinges.length; index++) {
			var hinge = hinges[index];
			var node = hinge.node;
			var local = relative(data, node);
			var delta = new Matrix4f(local).mul(relative(plain, node).invertAffine());
			var axis = hinge.axis;
			float pivot = delta.transformPosition(new Vector3f(node.pivot())).distance(node.pivot());
			float drift = delta.transformDirection(new Vector3f(axis)).distance(axis);
			double sin = (delta.m12() - delta.m21()) * axis.x + (delta.m20() - delta.m02()) * axis.y
					+ (delta.m01() - delta.m10()) * axis.z;
			double cos = delta.m00() + delta.m11() + delta.m22() - 1;
			float angle = (float) Math.abs(Math.toDegrees(Math.atan2(sin, cos)));
			if (!(pivot < EPS && drift < EPS && angle <= hinge.degrees + .01f))
				throw new AssertionError(node.name() + " angle=" + angle + " drift=" + drift + " pivot=" + pivot);
			int segment = (hinge.degrees - 11) / 3;
			peakDegrees[segment] = Math.max(peakDegrees[segment], angle);
			maxPivot = Math.max(maxPivot, pivot);
			maxAxis = Math.max(maxAxis, drift);
			var reference = relative(other, node);
			float movement = 0;
			for (int i = 0; i < 3; i++)
				for (int j = 0; j < 3; j++) movement = Math.max(movement, Math.abs(local.get(i, j) - reference.get(i, j)));
			lag = Math.max(lag, movement);
			response[index] = Math.max(response[index], movement);
		}
		return lag;
	}

	private float difference(ByteBuffer a, ByteBuffer b) {
		float max = 0;
		for (var bone : bones) {
			int p = bone.index() * GpuPose.PALETTE_STRIDE;
			for (int k = 0; k < 112; k += 4) {
				if (k >= 64 && k % 16 == 12) continue;
				float error = Math.abs(a.getFloat(p + k) - b.getFloat(p + k));
				if (!Float.isFinite(error)) throw new AssertionError("Non-finite pose at " + bone.name());
				max = Math.max(max, error);
			}
			if (a.getInt(p + 120) != 1 || a.getInt(p + 124) != bone.index())
				throw new AssertionError("Invalid pose metadata");
		}
		return max;
	}

	private Vector3f endpoint(ByteBuffer data, Node node) {
		var offset = new Vector3f(node.index() * GpuPose.SKELETON_STRIDE + 16, rig.skeleton());
		return matrix(data, node.index()).transformPosition(offset.add(node.pivot()));
	}

	private void seam(GpuPose linked, boolean scaled) {
		var left = bone("HairTipR3");
		var right = bone("HairTipR2");
		animate(0);
		// Pull a strand away from its neighbour. The control sees identical motion and no lateral spring.
		locals.putFloat(bone("HairNapeR3").index() * stride + 16, .04f);
		var rules = BufferUtils.createByteBuffer(rig.constraints().remaining()).put(rig.constraints().duplicate()).flip();
		for (int i = 0; i < bones.size(); i++)
			rules.putFloat(i * VisualConstraints.STRIDE + 44, 0).putFloat(i * VisualConstraints.STRIDE + 60, 0);
		try (var detached = GpuPose.constrained(rig.skeleton(), rules, scaled)) {
			for (int frame = 0; frame < 3; frame++) {
				read(detached.solveConstrained(locals, DT, 0, 0, 0, 0, frame == 0, true, false), control);
				read(linked.solveConstrained(locals, DT, 0, 0, 0, 0, frame == 0, true, false), actual);
			}
		}
		float off = endpoint(control, left).distance(endpoint(control, right));
		float on = endpoint(actual, left).distance(endpoint(actual, right));
		float bound = rig.constraints().getFloat(left.index() * VisualConstraints.STRIDE + 40);
		if (!(off > bound + .01f && Math.abs(on - bound) < off - bound - .001f))
			throw new AssertionError("Hair seam bound=" + bound + " off=" + off + " on=" + on);
		System.out.printf(Locale.ROOT, "SEAM_PASS bound=%g distanceOff=%g distanceOn=%g%n", bound, off, on);
	}

	private static float distance(Vector3f start, Vector3f direction, float t, float half) {
		var point = new Vector3f(start).fma(t, direction);
		point.y = Math.max(0, Math.abs(point.y) - half);
		return point.length();
	}

	private float clearance(ByteBuffer data, Node cloth, Node leg) {
		int body = leg.index() * VisualConstraints.STRIDE;
		var info = rig.constraints();
		// Minimize distance along the whole cloth segment in capsule space, independently of the shader.
		var frame = matrix(data, leg.index()).invertAffine();
		var center = new Vector3f(body + 144, info).add(leg.pivot());
		var start = frame.transformPosition(matrix(data, cloth.index()).transformPosition(new Vector3f(cloth.pivot()))).sub(center);
		var direction = frame.transformPosition(endpoint(data, cloth)).sub(center).sub(start);
		float half = info.getFloat(body + 88);
		float lo = 0, hi = 1;
		for (int i = 0; i < 32; i++) {
			float a = (2 * lo + hi) / 3, b = (lo + 2 * hi) / 3;
			if (distance(start, direction, a, half) > distance(start, direction, b, half)) lo = a;
			else hi = b;
		}
		return distance(start, direction, (lo + hi) / 2, half) - info.getFloat(body + 156)
				- info.getFloat(cloth.index() * VisualConstraints.STRIDE + 12);
	}

	private void contact(GpuPose a, GpuPose b) {
		var cloth = bone("LeftTrain");
		var leg = bone("LeftLowerLeg");
		animate(0);
		// Place the capsule slightly behind the train's tip, with identical input to both solvers.
		int legOffset = leg.index() * stride;
		locals.putFloat(legOffset + 16, -.08f).putFloat(legOffset + 20, .10f).putFloat(legOffset + 24, .30f);
		for (int frame = 0; frame < 90; frame++) {
			read(a.solveConstrained(locals, DT, 0, 0, 0, 0, frame == 0, true, false), control);
			read(b.solveConstrained(locals, DT, 0, 0, 0, 0, frame == 0, true, true), actual);
		}
		float off = clearance(control, cloth, leg), on = clearance(actual, cloth, leg);
		// Soft constraints can leave residual overlap. Require at least 75% penetration reduction.
		if (!(off < -.01f && on > off * .25f))
			throw new AssertionError("LeftTrain clearance off=" + off + " on=" + on);
		System.out.printf(Locale.ROOT, "CONTACT_PASS clearanceOff=%g clearanceOn=%g%n", off, on);
	}

	private record Track(int offset, double[] times, Vector3f[] values) {
		void apply(ByteBuffer dst, double t) {
			int hi = 1;
			while (hi < times.length - 1 && times[hi] < t) hi++;
			float u = (float) ((t - times[hi - 1]) / (times[hi] - times[hi - 1]));
			if (!(u >= 0 && u <= 1)) throw new AssertionError("Missing run keyframe");
			new Vector3f(values[hi - 1]).lerp(values[hi], u).add(new Vector3f(offset, dst)).get(offset, dst);
		}
	}

	// Sample the fixture's numeric run clip in place. This does not evaluate a YSM controller.
	private void runClip(Path root, GpuPose a, GpuPose b, OpenModel.Motion motion) throws IOException {
		JsonObject clip;
		try (var reader = Files.newBufferedReader(root.resolve("animations/main.animation.json"))) {
			clip = JsonParser.parseReader(reader).getAsJsonObject().getAsJsonObject("animations").getAsJsonObject("run");
		}
		var tracks = new ArrayList<Track>();
		for (var entry : clip.getAsJsonObject("bones").entrySet()) {
			int pos = bone(entry.getKey()).index() * stride;
			for (var channel : entry.getValue().getAsJsonObject().entrySet()) {
				boolean rotation = channel.getKey().equals("rotation");
				if (!rotation && !channel.getKey().equals("position")) throw new AssertionError("Unexpected run channel");
				var keys = channel.getValue().getAsJsonObject();
				var times = new double[keys.size()];
				var values = new Vector3f[keys.size()];
				int i = 0;
				for (var key : keys.entrySet()) {
					times[i] = Double.parseDouble(key.getKey());
					var v = key.getValue().getAsJsonArray();
					var xyz = new Vector3f(v.get(0).getAsFloat(), v.get(1).getAsFloat(), v.get(2).getAsFloat());
					values[i++] = rotation ? xyz.mul(-1, -1, 1).mul((float) (Math.PI / 180)) : xyz.mul(-1, 1, 1).div(16);
				}
				tracks.add(new Track(pos + (rotation ? 0 : 16), times, values));
			}
		}
		// At 100 Hz each authored 90 ms interval includes nine samples. Measure the third full cycle.
		int frames = (int) Math.round(clip.get("animation_length").getAsDouble() * 100);
		if (!clip.get("loop").getAsBoolean() || frames != 72 || tracks.size() != 65)
			throw new AssertionError("Unexpected run clip");
		var cloth = bone("LeftTrain");
		var leg = bone("LeftLowerLeg");
		int negativeOff = 0, negativeOn = 0;
		float minOff = Float.POSITIVE_INFINITY, minOn = Float.POSITIVE_INFINITY;
		for (int i = 0; i < frames * 3; i++) {
			animate(0);
			for (var track : tracks) track.apply(locals, (i % frames) / 100.0);
			// Compare Stage's runtime sampler against the independent double-time fixture reader.
			var sample = motion.sampleAction("ysm:main:run", i / 100f);
			for (var node : bones) {
				for (int offset = 0; offset < 28; offset += 4) {
					float expected = locals.getFloat(stride * node.index() + offset);
					float actual = sample.getFloat(GpuPose.LOCAL_STRIDE * node.index() + offset);
					if (!(Math.abs(actual - expected) < 1e-5f))
						throw new AssertionError("Run sample mismatch " + node.name() + " frame " + i);
				}
			}
			int off = a.solveConstrained(locals, .01f, 0, 0, 0, 0, i == 0, true, false);
			int on = b.solveConstrained(locals, .01f, 0, 0, 0, 0, i == 0, true, true);
			if (i < frames * 2) continue;
			read(off, control);
			read(on, actual);
			float x = clearance(control, cloth, leg), y = clearance(actual, cloth, leg);
			if (!Float.isFinite(x + y)) throw new AssertionError("Non-finite run clearance");
			if (x < 0) negativeOff++;
			if (y < 0) negativeOn++;
			minOff = Math.min(minOff, x);
			minOn = Math.min(minOn, y);
		}
		System.out.printf(Locale.ROOT, "RUN_CONTACT samples=%d minOff=%g minOn=%g negativeOff=%d negativeOn=%d%n",
				frames, minOff, minOn, negativeOff, negativeOn);
		if (negativeOff == 0 || negativeOn != 0)
			throw new AssertionError("Expected run overlap only with contacts disabled");
	}

	private void headTurn(GpuPose a, GpuPose b, boolean train) {
		var watched = train ? List.of(bone("HairTipCenter"), bone("HairLockL"))
				: List.of(bone("HairTipCenter"), bone("HairLockL"), bone("Crown"));
		var peak = new float[watched.size()];
		var tail = new float[watched.size()];
		int head = bone("Head").index() * stride;
		for (int frame = 0; frame < 280; frame++) {
			animate(0);
			int still = b.solveConstrained(locals, DT, 0, 0, 0, 0, frame == 0, true, false);
			if (frame >= 50 && frame < 80) {
				locals.putFloat(head + 4, locals.getFloat(head + 4) + .85f);
				locals.putFloat(head, locals.getFloat(head) + .23f);
			}
			int moving = a.solveConstrained(locals, DT, 0, 0, 0, 0, frame == 0, true, false);
			if (frame < 50 || frame >= 87 && frame < 274) continue;
			read(still, control);
			read(moving, actual);
			if (frame == 52) {
				read(a.solveConstrained(locals, 0, .1f, 0, 0, .35f, false, true, false), plain);
				if (difference(actual, plain) > EPS) throw new AssertionError("Paused simulation advanced");
			}
			for (int i = 0; i < watched.size(); i++) {
				var x = relative(actual, watched.get(i));
				var y = relative(control, watched.get(i));
				float delta = 0;
				for (int j = 0; j < 3; j++)
					for (int k = 0; k < 3; k++) delta = Math.max(delta, Math.abs(x.get(j,k) - y.get(j,k)));
				if (frame < 87) peak[i] = Math.max(peak[i], delta);
				else tail[i] = Math.max(tail[i], delta);
			}
		}
		for (int i = 0; i < peak.length; i++) {
			System.out.printf(Locale.ROOT, "HEAD_TURN bone=%s peak=%g settled=%g%n", watched.get(i).name(), peak[i], tail[i]);
			if (!(peak[i] > .001f && tail[i] < peak[i] * .1f)) throw new AssertionError("Head response " + watched.get(i).name());
		}
	}

	private void run(Path root, boolean scaled, OpenModel.Motion motion) throws IOException {
		boolean train = bones.stream().anyMatch(b -> b.name().equals("LeftTrain"));
		if (hinges.length != (train ? 6 : 9) || rig.links() == 0 || rig.colliders() != 7)
			throw new AssertionError("Unexpected fixture");
		var skeleton = BufferUtils.createByteBuffer(rig.skeleton().remaining()).put(rig.skeleton().duplicate()).flip();
		for (int i = 0; i < bones.size(); i++)
			for (int k = 16; k < 44; k += 4) skeleton.putInt(i * GpuPose.SKELETON_STRIDE + k, 0);
		float turn = 0, stop = 0, settled = 0, reset = 0;
		int output = 0;
		var idle = BufferUtils.createByteBuffer(actual.capacity());
		try (var a = GpuPose.constrained(rig.skeleton(), rig.constraints(), scaled);
			 var b = GpuPose.constrained(rig.skeleton(), rig.constraints(), scaled);
			 var animation = GpuPose.storage(skeleton, scaled)) {
			animate(.21f);
			read(animation.solve(locals, DT, 0, 0, 0, true), plain);
			for (int frame = 0; frame < 360; frame++) {
				// The control actor feels gravity but never receives A's turn or abrupt stop.
				float yaw = frame == 60 ? 1.1f : 0;
				float z = frame >= 120 && frame < 130 ? .08f : 0;
				output = a.solveConstrained(locals, DT, 0, 0, z, yaw, frame == 0, true, false);
				int baseline = b.solveConstrained(locals, DT, 0, 0, 0, 0, frame == 0, true, false);
				if (output == baseline) throw new AssertionError("Shared simulation palette");
				read(output, actual);
				read(baseline, control);
				if (frame == 130) idle.put(0, control, 0, control.capacity());
				float gap = difference(actual, control);
				if (frame < 60 && gap > EPS) throw new AssertionError("Divergent initial states");
				float lag = checkHinges(actual, control);
				if (frame == 60) turn = lag;
				if (frame == 130) stop = lag;
				if (frame == 359) settled = lag;
			}
			if (!(turn > .005f && stop > .005f && settled < .002f && settled < .1f * Math.min(turn, stop)))
				throw new AssertionError("turn=" + turn + " stop=" + stop + " settled=" + settled);
			for (int i = 0; i < response.length; i++)
				if (!(response[i] > .001f)) throw new AssertionError("Immobile hinge " + hinges[i].node.name());
			// Replay B alone. Neither A's turn nor its stop may have altered B's history.
			int isolated = 0;
			for (int frame = 0; frame <= 130; frame++)
				isolated = b.solveConstrained(locals, DT, 0, 0, 0, 0, frame == 0, true, false);
			read(isolated, control);
			if (difference(control, idle) > EPS) throw new AssertionError("Actor histories are not independent");
			for (boolean active : new boolean[]{false, false, true}) {
				animate(active ? -.3f : .42f);
				read(animation.solve(locals, DT, 0, 0, 0, true), plain);
				read(a.solveConstrained(locals, DT, .25f, 0, .1f, -.5f, false, active, true), actual);
				reset = Math.max(reset, difference(actual, plain));
			}
			if (reset > EPS) throw new AssertionError("Bind or resume pose changed by " + reset);
			headTurn(a, b, train);
			seam(a, scaled);
			if (train) {
				contact(a, b);
				runClip(root, a, b, motion);
			}
		}
		if (glIsBuffer(output) || glGetError() != GL_NO_ERROR) throw new AssertionError("Palette cleanup failed");
		System.out.printf(Locale.ROOT, "CONSTRAINT_PASS model=%s scaled=%s bones=%d dynamic=%d links=%d colliders=%d "
						+ "peaksDeg=%.4f,%.4f,%.4f turn=%g stop=%g settled=%g reset=%g pivot=%g axis=%g%n",
				root.getFileName(), scaled, bones.size(), rig.dynamicBones(), rig.links(), rig.colliders(),
				peakDegrees[0], peakDegrees[1], peakDegrees[2], turn, stop, settled, reset, maxPivot, maxAxis);
	}

	/** Exercise the production folder loader, upload, multiple draws, and per-instance bind-pose switch. */
	private static OpenModel.Motion verifyRenderer(Path root) throws IOException {
		var model = new OpenModel(root);
		if (model.data().constraints() == null) throw new AssertionError("Lost visual constraints during import");
		var motion = model.motion();
		var clips = motion.actions().stream().filter(id -> id.startsWith("ysm:")).toList();
		if (clips.size() != 12 || !clips.stream().filter(motion::bindPose).toList().equals(List.of("ysm:extra:a_pose")))
			throw new AssertionError("Unexpected local actions or bind flag");
		float[] transform = new Matrix4f().scaling(.85f).translate(0, -1, 0).get(new float[16]);
		glViewport(0, 0, 16, 16);
		for (var mode : ActorMesh.Palette.values()) {
			if (mode == ActorMesh.Palette.STORAGE && glGetInteger(GL_MAX_VERTEX_SHADER_STORAGE_BLOCKS) < 1) continue;
			try (var mesh = new ActorMesh(model.data(), mode); var actor = mesh.instantiate()) {
				int query = glGenQueries();
				try {
					for (var id : clips) {
						actor.update(motion.sampleAction(id, .35f), DT, false, !motion.bindPose(id), .08f);
						for (int draw = 0; draw < 2; draw++) {
							glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT);
							glBeginQuery(GL_ANY_SAMPLES_PASSED, query);
							actor.draw(transform);
							glEndQuery(GL_ANY_SAMPLES_PASSED);
							if (glGetQueryObjecti(query, GL_QUERY_RESULT) == 0 || glGetError() != GL_NO_ERROR)
								throw new AssertionError("Missing constrained draw " + mode);
						}
					}
				} finally {
					glDeleteQueries(query);
				}
			}
			System.out.println("CONSTRAINT_DRAW_PASS model=" + root.getFileName() + " mode=" + mode);
		}
		return motion;
	}

	public static void main(String[] args) throws IOException {
		if (args.length != 1) throw new IllegalArgumentException("Expected a local snapshot directory");
		var root = Path.of(args[0]);
		if (!glfwInit()) throw new IllegalStateException("GLFW unavailable");
		try {
			glfwWindowHint(GLFW_VISIBLE, GLFW_FALSE);
			glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR, Integer.getInteger("probe.major", 4));
			glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR, 3);
			glfwWindowHint(GLFW_OPENGL_PROFILE, GLFW_OPENGL_CORE_PROFILE);
			long window = glfwCreateWindow(16, 16, "Pose constraints", 0, 0);
			if (window == 0) throw new IllegalStateException("Requested OpenGL context unavailable");
			glfwMakeContextCurrent(window);
			GL.createCapabilities();
			if (!GpuPose.supported()) throw new IllegalStateException("OpenGL 4.3 or equivalent ARB extensions required");
			System.out.println(glGetString(GL_RENDERER) + " / " + glGetString(GL_VERSION));
			for (var model : List.of("lumine", "paimon")) {
				var motion = verifyRenderer(root.resolve(model));
				for (boolean scaled : new boolean[]{false, true})
					new ConstraintCheck(root.resolve(model), scaled).run(root.resolve(model), scaled, motion);
			}
		} finally {
			glfwTerminate();
		}
	}
}
