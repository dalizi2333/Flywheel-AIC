package dev.engine_room.flywheel.backend.actor;

import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.lwjgl.system.MemoryUtil;

import dev.engine_room.flywheel.api.instance.InstanceHandle;
import dev.engine_room.flywheel.api.instance.InstanceType;
import dev.engine_room.flywheel.api.layout.FloatRepr;
import dev.engine_room.flywheel.api.layout.IntegerRepr;
import dev.engine_room.flywheel.api.layout.LayoutBuilder;
import dev.engine_room.flywheel.api.layout.UnsignedIntegerRepr;
import dev.engine_room.flywheel.lib.instance.ColoredLitOverlayInstance;
import dev.engine_room.flywheel.lib.instance.SimpleInstanceType;
import dev.engine_room.flywheel.lib.util.ExtraMemoryOps;
import dev.engine_room.flywheel.lib.util.IdentifierUtil;

/** One visible actor material layer, independent of the number of rigid parts. */
final class ActorInstance extends ColoredLitOverlayInstance {
	static final InstanceType<ActorInstance> TYPE = create("actor");
	static final InstanceType<ActorInstance> SKIN = create("skin");

	private static InstanceType<ActorInstance> create(String name) {
		return SimpleInstanceType.builder(ActorInstance::new)
				.layout(LayoutBuilder.create()
						.vector("color", FloatRepr.NORMALIZED_UNSIGNED_BYTE, 4)
						.vector("overlay", IntegerRepr.SHORT, 2)
						.vector("light", FloatRepr.UNSIGNED_SHORT, 2)
						.matrix("pose", FloatRepr.FLOAT, 4)
						.matrix("normal", FloatRepr.FLOAT, 3)
						.scalar("firstPart", UnsignedIntegerRepr.UNSIGNED_INT)
						.scalar("partCount", UnsignedIntegerRepr.UNSIGNED_SHORT)
						.scalar("layerMask", UnsignedIntegerRepr.UNSIGNED_SHORT)
						.build())
				.writer((ptr, i) -> {
					MemoryUtil.memPutByte(ptr, i.red);
					MemoryUtil.memPutByte(ptr + 1, i.green);
					MemoryUtil.memPutByte(ptr + 2, i.blue);
					MemoryUtil.memPutByte(ptr + 3, i.alpha);
					ExtraMemoryOps.put2x16(ptr + 4, i.overlay);
					ExtraMemoryOps.put2x16(ptr + 8, i.light);
					ExtraMemoryOps.putMatrix4f(ptr + 12, i.pose);
					ExtraMemoryOps.putMatrix3f(ptr + 76, i.normal);
					MemoryUtil.memPutInt(ptr + 112, i.first);
					MemoryUtil.memPutShort(ptr + 116, (short) i.count);
					MemoryUtil.memPutShort(ptr + 118, (short) i.layerMask);
				})
				.vertexShader(IdentifierUtil.id("instance/" + name + ".vert"))
				.cullShader(IdentifierUtil.id("instance/cull/" + name + ".glsl"))
				.build();
	}

	final Matrix4f pose = new Matrix4f();
	final Matrix3f normal = new Matrix3f();
	int first, count, layerMask;

	private ActorInstance(InstanceType<ActorInstance> type, InstanceHandle handle) {
		super(type, handle);
	}
}
