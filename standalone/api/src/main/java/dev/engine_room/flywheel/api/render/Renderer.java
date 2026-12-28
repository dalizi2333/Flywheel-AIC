package dev.engine_room.flywheel.api.render;

import java.nio.ByteBuffer;

/** Host render thread only. The renderer never retains borrowed input buffers after a call. */
@FunctionalInterface
public interface Renderer {
	Model upload(ModelData data);

	/** Shared resident resources. Close all instances before releasing the model. */
	interface Model extends AutoCloseable {
		Instance instantiate();
		@Override void close();
	}

	/** Independent pose and simulation history. One update can feed multiple draw passes. */
	interface Instance extends AutoCloseable {
		void update(ByteBuffer locals, float seconds, boolean reset);
		/** The animation host supplies the evaluated active flag. A bind pose invalidates spring history. */
		default void update(ByteBuffer locals, float seconds, boolean reset, boolean physicsActive) {
			update(locals, seconds, reset || !physicsActive);
		}
		/** Rotation of the previous simulation frame about +Y, in radians. */
		default void update(ByteBuffer locals, float seconds, boolean reset, boolean physicsActive, float yawRadians) {
			update(locals, seconds, reset, physicsActive);
		}
		void draw(float[] viewProjection);
		/** Draw a static prop using a previously updated parent's palette, without a CPU readback. */
		void drawAttached(Model prop, int bone, float[] socket, float[] viewProjection);
		@Override void close();
	}
}
