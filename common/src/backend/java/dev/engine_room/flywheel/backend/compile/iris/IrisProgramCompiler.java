package dev.engine_room.flywheel.backend.compile.iris;

import java.util.List;
import java.util.Optional;

import org.jetbrains.annotations.Nullable;

import dev.engine_room.flywheel.api.instance.InstanceType;
import dev.engine_room.flywheel.api.material.Material;
import dev.engine_room.flywheel.backend.compile.component.BufferTextureInstanceComponent;
import dev.engine_room.flywheel.backend.compile.component.InstanceStructComponent;
import dev.engine_room.flywheel.backend.compile.core.Compilation;
import dev.engine_room.flywheel.backend.compile.PipelineCompiler;
import dev.engine_room.flywheel.backend.gl.GlCompat;
import dev.engine_room.flywheel.backend.glsl.GlslVersion;
import dev.engine_room.flywheel.backend.glsl.ShaderSources;
import dev.engine_room.flywheel.backend.glsl.SourceComponent;
import dev.engine_room.flywheel.backend.iris.EmbedProgram;
import dev.engine_room.flywheel.backend.iris.IrisEmbedBridge;
import dev.engine_room.flywheel.backend.iris.IrisVertex;
import dev.engine_room.flywheel.lib.util.ResourceUtil;
import net.minecraft.resources.Identifier;

/**
 * PLAN_IRIS_EMBEDDING.md S4：嵌入点程序编译器（组件链编排）。
 * <p>
 * vertex 链：api_impl → InstanceStruct → instanceType.vsh → material.vsh →
 * IrisVertex 布局 shader → iris_compat.vert → instance 组装（BufferTexture）→
 * patched pack vsh → instancing_main.vert。
 * fragment 链：api_impl.frag → material.fsh → light → iris_compat.frag →
 * patched pack fsh → instancing_main.frag。
 * <p>
 * 编译产物是字符串源码（{@link Compilation#source()}），由 {@link EmbedIrisProgram}
 * 创建 Iris GL 程序。pack 源缺失（非兼容 pack）返回 null。
 */
public class IrisProgramCompiler {
	private static final Identifier API_IMPL_VERT = ResourceUtil.rl("internal/api_impl.vert");
	private static final Identifier API_IMPL_FRAG = ResourceUtil.rl("internal/api_impl.frag");
	private static final Identifier COMPONENTS_HEADER_FRAG = ResourceUtil.rl("internal/components_header.frag");
	private static final Identifier IRIS_COMMON_VERT = ResourceUtil.rl("internal/iris/common.vert");
	private static final Identifier IRIS_COMPAT_VERT = ResourceUtil.rl("internal/iris/iris_compat.vert");
	private static final Identifier IRIS_COMPAT_FRAG = ResourceUtil.rl("internal/iris/iris_compat.frag");
	private static final Identifier IRIS_WAVELET_GLSL = ResourceUtil.rl("internal/iris/wavelet.glsl");
	private static final Identifier PACKED_MATERIAL_GLSL = ResourceUtil.rl("internal/packed_material.glsl");
	private static final Identifier INSTANCING_LIGHT_GLSL = ResourceUtil.rl("internal/instancing/light.glsl");
	private static final Identifier INSTANCING_MAIN_VERT = ResourceUtil.rl("internal/iris/instancing_main.vert");
	private static final Identifier INSTANCING_MAIN_FRAG = ResourceUtil.rl("internal/iris/instancing_main.frag");

	public static final List<String> EXTENSIONS = List.of();

	private final ShaderSources sources;

	public IrisProgramCompiler(ShaderSources sources) {
		this.sources = sources;
	}

	/**
	 * 编译单个程序。
	 *
	 * @return 程序源码（vertex/geometry/fragment），pack 源缺失时 null。
	 */
	@Nullable
	public EmbeddedSources compile(IrisShaderKey key) {
		var packVertex = IrisEmbedBridge.INSTANCE.getProgramVertexSource(key.program());
		var packFragment = IrisEmbedBridge.INSTANCE.getProgramFragmentSource(key.program());

		if (packVertex == null || packFragment == null) {
			return null;
		}

		var patchedVertex = IrisShaderPatcher.patchVertex(packVertex);
		// F3：DEPTH_RANGE/GENERATE_COEFFICIENTS 变体把 pack 输出降级为普通全局
		// （防与 OIT 变体自带 out 位置冲突）；EVALUATE/OFF 保留 pack out。
		boolean customOutputs = key.oit() == PipelineCompiler.OitMode.DEPTH_RANGE
				|| key.oit() == PipelineCompiler.OitMode.GENERATE_COEFFICIENTS;
		var patchedFragment = IrisShaderPatcher.patchFragment(packFragment, customOutputs);

		var vertex = compileVertex(key, patchedVertex);
		var fragment = compileFragment(key, patchedFragment);

		return new EmbeddedSources(vertex, Optional.empty(), fragment);
	}

	private String compileVertex(IrisShaderKey key, String patchedPack) {
		var instanceType = key.instanceType();
		var material = key.material();
		var shaders = material.shaders();

		var compilation = new Compilation();
		setupCommon(compilation, key);

		compilation.define("IS_COLORWHEEL");

		compilation.appendComponent(sources.get(API_IMPL_VERT));
		compilation.appendComponent(new InstanceStructComponent(instanceType));
		compilation.appendComponent(sources.get(instanceType.vertexShader()));
		compilation.appendComponent(sources.get(shaders.vertexSource()));
		compilation.appendComponent(sources.get(IrisVertex.LAYOUT_SHADER));
		compilation.appendComponent(sources.get(IRIS_COMPAT_VERT));
		compilation.appendComponent(new BufferTextureInstanceComponent(instanceType));
		compilation.appendComponent(new IrisShaderComponent(key.program().programName() + ".vsh", patchedPack));
		// main.vert 的 import 显式前置（main 必须是最后一个 SourceFile——#line 文件号
		// 最大，Iris 编译器按文件号解析符号，否则 main 调用 import 中的函数报 undefined）
		compilation.appendComponent(sources.get(IRIS_COMMON_VERT));
		compilation.appendComponent(sources.get(PACKED_MATERIAL_GLSL));
		compilation.appendComponent(sources.get(INSTANCING_LIGHT_GLSL));
		compilation.appendComponent(sources.get(INSTANCING_MAIN_VERT));

		return compilation.source();
	}

	private String compileFragment(IrisShaderKey key, IrisShaderPatcher.PatchedFragment patchedPack) {
		var material = key.material();
		var shaders = material.shaders();

		var compilation = new Compilation();
		setupCommon(compilation, key);

		compilation.define("IS_COLORWHEEL");

		compilation.appendComponent(sources.get(COMPONENTS_HEADER_FRAG));
		compilation.appendComponent(sources.get(API_IMPL_FRAG));
		compilation.appendComponent(sources.get(shaders.fragmentSource()));
		compilation.appendComponent(sources.get(material.light()
				.source()));
		compilation.appendComponent(sources.get(IRIS_COMPAT_FRAG));
		if (key.oit() != PipelineCompiler.OitMode.OFF) {
			// P3：OIT 变体补注透射率小波函数（iris/wavelet.glsl——AIC 版 rank 参数化：
			// sampler2DArray 系数支持双秩，内联 linear_depth/tented_blue_noise 防 pack
			// 同名冲突）；_clrwl_post_shader 定义按 pack 配置（ranks/drawBuffers/overrides）
			// 在 main 之后生成（见下方 getOitPostShader）。
			compilation.appendComponent(sources.get(IRIS_WAVELET_GLSL));
		}
		compilation.appendComponent(new IrisShaderComponent(key.program().programName() + ".fsh", patchedPack.code()));
		// main.frag 的 import 显式前置（同 vertex；common.frag 自带 packed_material import）
		compilation.appendComponent(sources.get(ResourceUtil.rl("internal/iris/common.frag")));
		compilation.appendComponent(sources.get(INSTANCING_LIGHT_GLSL));
		compilation.appendComponent(sources.get(INSTANCING_MAIN_FRAG));
		// F3：_clrwl_post_shader 定义追加在 main 之后（对齐 Colorwheel——其读取/改写 pack
		// 输出，须待 pack 声明在前）。非 OIT 变体注入 no-op。
		compilation.appendComponent(oitPostShader(key, patchedPack.outputs()));

		return compilation.source();
	}

	/**
	 * F3：按 OIT 模式生成 {@code _clrwl_post_shader} 定义组件（追加在 main 之后）。
	 * DEPTH_RANGE 写 _flw_depthRange_out；GENERATE_COEFFICIENTS 收集系数；
	 * EVALUATE 原地改写 pack 输出；OFF 注入 no-op（iris_compat.frag 恒调用）。
	 */
	private SourceComponent oitPostShader(IrisShaderKey key, java.util.Map<Integer, String> packOutputs) {
		return switch (key.oit()) {
			case DEPTH_RANGE -> new IrisOitDepthRangeComponent();
			case GENERATE_COEFFICIENTS -> new IrisOitCollectComponent(key.oitInfo());
			case EVALUATE -> new IrisOitEvaluateComponent(key.oitInfo(), packOutputs);
			case OFF -> new SourceComponent() {
				@Override
				public java.util.Collection<? extends SourceComponent> included() {
					return java.util.List.of();
				}

				@Override
				public String source() {
					return "void _clrwl_post_shader() {}\n";
				}

				@Override
				public String name() {
					return "flywheel:iris_noop_post_shader";
				}
			};
		};
	}

	private void setupCommon(Compilation compilation, IrisShaderKey key) {
		compilation.version(GlCompat.MAX_GLSL_VERSION);

		if (GlCompat.MAX_GLSL_VERSION.compareTo(GlslVersion.V400) < 0) {
			// Only define fma if it wouldn't be declared by gpu shader 5
			compilation.define("fma(a, b, c)", "((a) * (b) + (c))");
		}

		key.context().onCompile(compilation);

		// AIC-CUTOUT-EMBED-FIX：嵌入路径对 CUTOUT 材质不启用 _FLW_USE_DISCARD。
		// 原因：CUTOUT mesh 混入光影 gbuffers_terrain（不透明通道），光影 terrain fsh 输出的
		// sampleColor 无 alpha 语义（普遍为 0/不确定），clrwl_computeDiscard 的 HALF 阈值
		// （alpha<0.5 discard）会把整面丢弃（AIC 熔炉顶/底面在全部光影下消失，2026-08-14 实测）。
		// 取舍：嵌入路径 CUTOUT 按不透明渲染（透明像素显示为纹理色，无真镂空）；
		// 真镂空需嵌入点支持 gbuffers_cutout 通道（EmbedProgram 无此程序，留待官方决策）。
		// 原生（非嵌入）路径的 CUTOUT discard 不受影响（PipelineCompiler 仍定义 _FLW_USE_DISCARD）。

		if (key.isShadow()) {
			compilation.define("CLRWL_IS_SHADOW");
		}

		if (key.oit() != PipelineCompiler.OitMode.OFF) {
			compilation.define("_FLW_OIT");
			compilation.define(key.oit().define);
		}
	}

	/**
	 * 编译产物（vertex/geometry/fragment 源码）。
	 */
	public record EmbeddedSources(String vertex, Optional<String> geometry, String fragment) {
	}
}
