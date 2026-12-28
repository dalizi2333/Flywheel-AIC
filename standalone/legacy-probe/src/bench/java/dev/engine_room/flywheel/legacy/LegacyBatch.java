package dev.engine_room.flywheel.legacy;

import java.nio.file.Path;

import dev.engine_room.flywheel.preview.BatchBench;
import org.lwjgl.BufferUtils;

/** Reuses the local import probe and the same paired test as the open model. */
public final class LegacyBatch {
	public static void main(String[] args) throws Exception {
		var rig = LegacyCheck.read(Path.of(args[0]), Path.of(args[1]));
		int head = rig.names().indexOf("Head");
		if (head < 0) throw new IllegalArgumentException("Expected a Head bone");
		int yaw = head * LegacyModel.LOCAL_BYTES + 4;
		float rest = rig.locals().getFloat(yaw);
		BatchBench.run(rig.data(), true, rig.widthScale(), rig.heightScale(), () -> {
			var locals = BufferUtils.createByteBuffer(rig.locals().remaining()).put(rig.locals().duplicate()).flip();
			return time -> locals.putFloat(yaw, rest + .25f * (float)Math.sin(time * 1.3f));
		});
	}
}
