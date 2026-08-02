package dev.engine_room.flywheel.backend.compile.component;

import java.util.ArrayList;

import dev.engine_room.flywheel.api.instance.InstanceType;
import dev.engine_room.flywheel.api.layout.Layout;
import dev.engine_room.flywheel.backend.glsl.generate.FnSignature;
import dev.engine_room.flywheel.backend.glsl.generate.GlslBlock;
import dev.engine_room.flywheel.backend.glsl.generate.GlslBuilder;
import dev.engine_room.flywheel.backend.glsl.generate.GlslExpr;
import dev.engine_room.flywheel.backend.glsl.generate.GlslStmt;
import dev.engine_room.flywheel.lib.math.MoreMath;
import dev.engine_room.flywheel.lib.util.ResourceUtil;

public class BufferTextureInstanceComponent extends InstanceAssemblerComponent {
	/**
	 * 26.1.2 C 组: 实例 texel buffer 统一 R8I（1 字节/texel）。
	 * 每个 uint32 由 4 个 texel 的 8bit 分量位组装（掩码去符号位后移位拼接）。
	 * R8I 是有符号格式，采样器必须用 isamplerBuffer（texelFetch 返回 ivec4，
	 * .r 为 int，与生成的 int tN 声明匹配）；usamplerBuffer 配 R8I 在 NVIDIA
	 * 上会产生 uint→int 隐式转换编译错误（C7011）且格式不匹配。
	 */
	private static final int TEXELS_PER_UINT = 4;

	public BufferTextureInstanceComponent(InstanceType<?> type) {
		super(type);
	}

	@Override
	public String name() {
		return ResourceUtil.rl("buffer_texture_instance_assembler").toString();
	}

	@Override
	protected void generateUnpacking(GlslBuilder builder) {
		var fnBody = new GlslBlock();

		int texels = layout.byteSize();
		int uints = texels / TEXELS_PER_UINT;

		fnBody.add(GlslStmt.raw("int base = " + UNPACK_ARG + " * " + texels + ";"));

		for (int i = 0; i < uints * TEXELS_PER_UINT; i++) {
			// Fetch all the texels for the given instance ahead of time to simplify the unpacking generators.
			fnBody.add(GlslStmt.raw("int t" + i + " = texelFetch(_flw_instances, base + " + i + ").r;"));
		}

		for (int k = 0; k < uints; k++) {
			int t = k * TEXELS_PER_UINT;
			fnBody.add(GlslStmt.raw("uint u" + k + " = uint(t" + t + " & 0xFF) | (uint(t" + (t + 1) + " & 0xFF) << 8) | (uint(t" + (t + 2) + " & 0xFF) << 16) | (uint(t" + (t + 3) + " & 0xFF) << 24);"));
		}

		var unpackArgs = new ArrayList<GlslExpr>();
		for (Layout.Element element : layout.elements()) {
			unpackArgs.add(unpackElement(element));
		}

		fnBody.ret(GlslExpr.call(STRUCT_NAME, unpackArgs));

		builder.uniform()
				.type("isamplerBuffer")
				.name("_flw_instances");
		builder.blankLine();
		builder.function()
				.signature(FnSignature.create()
						.returnType(STRUCT_NAME)
						.name(UNPACK_FN_NAME)
						.arg("int", UNPACK_ARG)
						.build())
				.body(fnBody);
	}

	@Override
	protected GlslExpr access(int uintOffset) {
		return GlslExpr.variable("u" + uintOffset);
	}
}
