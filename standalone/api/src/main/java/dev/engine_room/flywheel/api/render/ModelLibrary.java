package dev.engine_room.flywheel.api.render;

import java.nio.ByteBuffer;
import java.util.HashMap;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Objects;

/**
 * Render-thread model generations. Updating a key affects future instances only.
 * Existing instances keep their exact generation alive until closed.
 */
public final class ModelLibrary<K> implements AutoCloseable {
	private final Renderer renderer;
	private final Map<K, Generation> models = new HashMap<>();
	private boolean closed;

	public ModelLibrary(Renderer renderer) {
		this.renderer = Objects.requireNonNull(renderer);
	}

	public void publish(K key, ModelData data) {
		if (closed) throw new IllegalStateException("Library closed");
		Objects.requireNonNull(key);
		var replacement = new Generation(renderer.upload(data));
		var old = models.put(key, replacement);
		if (old != null) old.release();
	}

	public Renderer.Instance instantiate(K key) {
		var generation = models.get(key);
		if (generation == null) throw new NoSuchElementException("No resident model for " + key);
		return generation.instantiate();
	}

	public void remove(K key) {
		var old = models.remove(key);
		if (old != null) old.release();
	}

	@Override
	public void close() {
		closed = true;
		models.values().forEach(Generation::release);
		models.clear();
	}

	private static final class Generation {
		final Renderer.Model model;
		int references = 1;

		Generation(Renderer.Model model) { this.model = Objects.requireNonNull(model); }

		void release() {
			if (--references == 0) model.close();
		}

		Renderer.Instance instantiate() {
			var actor = model.instantiate();
			references++;
			return new Renderer.Instance() {
				private boolean closed;

				@Override
				public void update(ByteBuffer locals, float seconds, boolean reset) {
					if (closed) throw new IllegalStateException("Instance closed");
					actor.update(locals, seconds, reset);
				}

				@Override
				public void draw(float[] matrix) {
					if (closed) throw new IllegalStateException("Instance closed");
					actor.draw(matrix);
				}

				@Override
				public void drawAttached(Renderer.Model prop, int bone, float[] socket, float[] matrix) {
					if (closed) throw new IllegalStateException("Instance closed");
					actor.drawAttached(prop, bone, socket, matrix);
				}

				@Override
				public void close() {
					if (closed) return;
					closed = true;
					try {
						actor.close();
					} finally {
						release();
					}
				}
			};
		}
	}
}
