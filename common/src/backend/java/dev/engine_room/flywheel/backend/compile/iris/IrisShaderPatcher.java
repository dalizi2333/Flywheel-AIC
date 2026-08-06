package dev.engine_room.flywheel.backend.compile.iris;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * PLAN_IRIS_EMBEDDING.md S4：嵌入点着色器源文本 patcher。
 * <p>
 * 把 shaderpack 的 clrwl_* 源（原版语法）变换为可拼接进 Flywheel 组件链的形式：
 * <ul>
 * <li>剥离 #version/#extension（版本由 Flywheel 侧提供）。</li>
 * <li>原版内置变量/属性/uniform 名替换为 Flywheel 侧等价物（gl_Vertex→flw_vertexPos
 * 等；clrwl_vertex* 是嵌入点契约变量，pack 侧读取）。</li>
 * <li>{@code void main()} 改名为 {@code _clrwl_shader_main}（Flywheel 的 main 调用
 * 它——避免双 main 链接冲突）。</li>
 * </ul>
 * 注意：这是文本级替换（Colorwheel 的 AST 变换依赖 AGPL 的 glsl-transformer，不可
 * 并入 MIT 项目）；替换表针对嵌入点契约的实际用法（mellow/Steadfast），标识符均带
 * 词边界，避免误伤注释/字符串。
 */
public final class IrisShaderPatcher {
	public static final String SHADER_MAIN = "_clrwl_shader_main";

	/**
	 * 标识符级替换表（词边界匹配）。
	 */
	private static final List<Replacement> IDENTIFIER_REPLACEMENTS = List.of(
			// 顶点属性 → Flywheel/嵌入点契约变量
			new Replacement("gl_Vertex", "flw_vertexPos"),
			new Replacement("gl_Normal", "flw_vertexNormal"),
			new Replacement("gl_Color", "flw_vertexColor"),
			new Replacement("gl_MultiTexCoord0", "vec4(flw_vertexTexCoord, 0.0, 1.0)"),
			new Replacement("gl_MultiTexCoord1", "vec4(flw_vertexLight * 240.0, 0.0, 1.0)"),
			new Replacement("gl_MultiTexCoord2", "vec4(flw_vertexLight * 240.0, 0.0, 1.0)"),
			new Replacement("at_tangent", "clrwl_vertexTangent"),
			new Replacement("mc_midTexCoord", "clrwl_vertexMidTexCoord"),
			new Replacement("mc_Entity", "clrwl_vertexEntity"),
			new Replacement("gl_TextureMatrix[0]", "flw_textureMatrix0"),
			new Replacement("gl_TextureMatrix[1]", "flw_textureMatrix1"),
			// 矩阵（core profile 无原版内置）
			new Replacement("gl_ModelViewProjectionMatrixInverse", "flw_viewProjectionInverse"),
			new Replacement("modelViewProjectionMatrixInverse", "flw_viewProjectionInverse"),
			new Replacement("gl_ModelViewProjectionMatrix", "flw_viewProjection"),
			new Replacement("modelViewProjectionMatrix", "flw_viewProjection"),
			new Replacement("gl_ModelViewMatrixInverse", "flw_viewInverse"),
			new Replacement("modelViewMatrixInverse", "flw_viewInverse"),
			new Replacement("gl_ModelViewMatrix", "flw_view"),
			new Replacement("modelViewMatrix", "flw_view"),
			new Replacement("gl_ProjectionMatrixInverse", "flw_projectionInverse"),
			new Replacement("projectionMatrixInverse", "flw_projectionInverse"),
			new Replacement("gl_ProjectionMatrix", "flw_projection"),
			new Replacement("projectionMatrix", "flw_projection"),
			new Replacement("gl_NormalMatrix", "flw_normalMatrix"),
			// pack 侧 Flywheel 等价物统一为 flw_ 前缀
			new Replacement("clrwl_vertexPos", "flw_vertexPos"),
			new Replacement("clrwl_vertexColor", "flw_vertexColor"),
			new Replacement("clrwl_vertexTexCoord", "flw_vertexTexCoord"),
			new Replacement("clrwl_vertexOverlay", "flw_vertexOverlay"),
			new Replacement("clrwl_vertexLight", "flw_vertexLight"),
			new Replacement("clrwl_vertexNormal", "flw_vertexNormal"),
			new Replacement("clrwl_distance", "flw_distance"),
			// 嵌入点 uniform 改名（Flywheel 侧以 _clrwl_ 前缀提供）
			new Replacement("renderStage", "_clrwl_renderPhase"),
			new Replacement("blendFunc", "_clrwl_blendFunc"),
			new Replacement("atlasSize", "_clrwl_atlasSize"),
			new Replacement("blockEntityId", "_clrwl_blockEntityId"),
			new Replacement("entityId", "_clrwl_entityId"),
			new Replacement("entityColor", "clrwl_overlayColor"),
			new Replacement("mc_chunkFade", "1.0"),
			// 纹理 uniform
			new Replacement("gtexture", "flw_diffuseTex"),
			new Replacement("tex", "flw_diffuseTex"));

	private static final Pattern VERSION_LINE = Pattern.compile("^\\s*#version\\b.*$", Pattern.MULTILINE);
	private static final Pattern EXTENSION_LINE = Pattern.compile("^\\s*#extension\\b.*$", Pattern.MULTILINE);
	private static final Pattern ATTRIBUTE_DECLARATION = Pattern.compile("^\\s*attribute\\s+[^;]+;\\s*$", Pattern.MULTILINE);
	/**
	 * entityColor 的 uniform 声明删除（pack 的 all_the_uniforms 风格）：引用替换为
	 * clrwl_overlayColor（胶水提供），声明必须移除防重复声明冲突。
	 */
	private static final Pattern ENTITY_COLOR_DECLARATION = Pattern.compile("^\\s*uniform\\s+vec4\\s+entityColor\\s*;\\s*$", Pattern.MULTILINE);
	/**
	 * gtexture 的 sampler2D 声明删除（pack 的 all_the_uniforms 风格）：引用替换为
	 * flw_diffuseTex（api_impl.frag 提供声明），声明必须移除防重复声明冲突。
	 */
	private static final Pattern GTEXTURE_DECLARATION = Pattern.compile("^\\s*uniform\\s+sampler2D\\s+gtexture\\s*;\\s*$", Pattern.MULTILINE);
	private static final Pattern MAIN_FUNCTION = Pattern.compile("\\bvoid\\s+main\\s*\\(\\s*\\)");

	private IrisShaderPatcher() {
	}

	/**
	 * 处理顶点着色器源。
	 */
	public static String patchVertex(String source) {
		return patch(source, "out");
	}

	/**
	 * 处理片元着色器源。
	 */
	public static String patchFragment(String source) {
		return patch(source, "in");
	}

	private static String patch(String source, String varyingKeyword) {
		String out = VERSION_LINE.matcher(source).replaceAll("");
		out = EXTENSION_LINE.matcher(out).replaceAll("");

		// entityColor uniform 声明删除必须先于引用替换（声明形式是 entityColor，
		// 替换后变成 clrwl_overlayColor 就匹配不到了）
		out = ENTITY_COLOR_DECLARATION.matcher(out).replaceAll("");
		// gtexture 声明删除同理（替换后变成 flw_diffuseTex 匹配不到）
		out = GTEXTURE_DECLARATION.matcher(out).replaceAll("");

		for (var replacement : IDENTIFIER_REPLACEMENTS) {
			out = replacement.applyTo(out);
		}

		// attribute 声明删除（core profile 无 attribute 关键字；嵌入点属性由
		// Flywheel 侧 vertex_input.vert + 胶水全局变量提供，声明删除后引用仍成立）
		out = ATTRIBUTE_DECLARATION.matcher(out).replaceAll("");
		// varying 关键字转 in/out（core profile 语法）
		out = out.replace("varying", varyingKeyword);

		// main 改名最后做：替换表不含 main 内容，词边界防误伤注释中的 "void main()"
		out = MAIN_FUNCTION.matcher(out).replaceFirst("void " + SHADER_MAIN + "()");

		return out;
	}

	private record Replacement(String name, String value) {
		String applyTo(String source) {
			// 完整词边界（前后均非标识符字符）：防 "tex" 误伤 "texture"/"texelFetch" 等
			var pattern = Pattern.compile("(?<![\\w$])" + Pattern.quote(name) + "(?![\\w$])");
			return pattern.matcher(source).replaceAll(Matcher.quoteReplacement(value));
		}
	}
}
