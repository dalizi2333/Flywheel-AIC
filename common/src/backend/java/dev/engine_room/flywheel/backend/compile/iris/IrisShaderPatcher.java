package dev.engine_room.flywheel.backend.compile.iris;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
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
			new Replacement("tex", "flw_diffuseTex"),
			// GLSL 120 老式采样函数：语义与 460 内建等价（签名相同），
			// 老 pack（如 Bliss/Chocapic13 系 lib）在 460 下无需扩展声明。长名先于短名（词边界已防误伤）
			new Replacement("texelFetch2D", "texelFetch"),
			new Replacement("texture2DGradARB", "textureGrad"),
			new Replacement("texture2DProjLod", "textureProjLod"),
			new Replacement("texture2DProj", "textureProj"),
			new Replacement("texture2DLod", "textureLod"),
			new Replacement("texture2D", "texture"),
			new Replacement("textureCubeLod", "textureLod"),
			new Replacement("textureCube", "texture"),
			new Replacement("shadow2D", "texture"));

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
	/**
	 * tex 的 sampler2D 声明删除（Bliss 等老 pack 的 shadow fsh 用 `uniform sampler2D tex;`）：
	 * 标识符替换会把 tex → flw_diffuseTex，声明必须先行移除防与 api_impl.frag 冲突。
	 */
	private static final Pattern TEX_DECLARATION = Pattern.compile("^\\s*uniform\\s+sampler2D\\s+tex\\s*;\\s*$", Pattern.MULTILINE);
	/**
	 * texture 的 sampler2D 声明删除（Bliss 等老 pack 的 gbuffers fsh 用 `uniform sampler2D texture;`）：
	 * 引用替换（texture→flw_diffuseTex）后声明必须移除，否则与 460 内建 texture() 冲突。
	 */
	private static final Pattern TEXTURE_DECLARATION = Pattern.compile("^\\s*uniform\\s+sampler2D\\s+texture\\s*;\\s*$", Pattern.MULTILINE);
	/**
	 * texture 变量引用替换（老 pack 的 diffuse sampler 变量）：负向断言排除 texture( 函数调用
	 * （mellow 等新式 pack 用内建 texture()），且必须在 texture2D→texture 生成调用之前执行。
	 */
	private static final Pattern TEXTURE_VAR_REFERENCE = Pattern.compile("(?<![\\w$])texture(?![\\w$])(?!\\s*\\()");
	private static final Pattern MAIN_FUNCTION = Pattern.compile("\\bvoid\\s+main\\s*\\(\\s*\\)");

	/**
	 * varying 声明（支持一行多变量与 GLSL 120 限定符：varying vec3 normal, binormal, tangent; / flat varying vec4 x;）。
	 */
	private static final Pattern VARYING_DECL = Pattern.compile("^\\s*(flat|noperspective|centroid)?\\s*varying\\s+(\\w+)\\s+([\\w\\s,\\[\\]]+);\\s*$", Pattern.MULTILINE);

	/**
	 * BSL 等 pack 的 Fog() 函数与嵌入点 uniform Fog UBO 命名冲突（C1002）：
	 * pack 侧函数改名 _flw_packFog（定义+调用一并替换，词边界防误伤 GetFogColor 等）。
	 */
	private static final Pattern FOG_FUNCTION = Pattern.compile("\\bFog\\s*\\(");

	/**
	 * GLSL 120 老式 MRT 输出（420 后移除）：gl_FragData[N] → _flw_fragDataN + 注入 out 声明。
	 * location 0 绑定嵌入点 framebuffer；更高索引无绑定 → 写丢弃（单目标限制，视觉差异可接受）。
	 */
	private static final Pattern FRAG_DATA_PATTERN = Pattern.compile("gl_FragData\\[(\\d)\\]");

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
		// gtexture/tex/texture 声明删除同理（替换后变成 flw_diffuseTex 匹配不到）
		out = GTEXTURE_DECLARATION.matcher(out).replaceAll("");
		out = TEX_DECLARATION.matcher(out).replaceAll("");
		out = TEXTURE_DECLARATION.matcher(out).replaceAll("");

		// texture 变量引用先行替换（排除 texture( 调用；必须在 texture2D→texture 之前，
		// 否则新生成的 texture( 调用会被误伤）
		out = TEXTURE_VAR_REFERENCE.matcher(out).replaceAll("flw_diffuseTex");

		for (var replacement : IDENTIFIER_REPLACEMENTS) {
			out = replacement.applyTo(out);
		}

		// attribute 声明删除（core profile 无 attribute 关键字；嵌入点属性由
		// Flywheel 侧 vertex_input.vert + 胶水全局变量提供，声明删除后引用仍成立）
		out = ATTRIBUTE_DECLARATION.matcher(out).replaceAll("");
		// varying 关键字转 in/out（core profile 语法）；fsh（in）侧被赋值的 varying
		// 转普通全局（BSL 等 pack 在 fsh main 里给 varying 赋值，见 convertVaryings）
		out = convertVaryings(out, varyingKeyword);

		// pack 的 Fog() 函数与嵌入点 uniform Fog UBO 冲突 → 改名（定义+调用）
		out = FOG_FUNCTION.matcher(out).replaceAll("_flw_packFog(");

		// main 改名最后做：替换表不含 main 内容，词边界防误伤注释中的 "void main()"
		out = MAIN_FUNCTION.matcher(out).replaceFirst("void " + SHADER_MAIN + "()");

		// 老式 pack 的 gl_FragData[N]（GLSL 120 MRT，420 后移除）：替换为 460 输出变量 +
		// 注入 out 声明（main 已改名；仅源含 gl_FragData 时注入，避免与新式 pack 自带 out 冲突）
		Matcher fragDataMatcher = FRAG_DATA_PATTERN.matcher(out);
		if (fragDataMatcher.find()) {
			fragDataMatcher.reset();
			Set<Integer> used = new LinkedHashSet<>();
			StringBuilder replaced = new StringBuilder();
			while (fragDataMatcher.find()) {
				used.add(Integer.parseInt(fragDataMatcher.group(1)));
				fragDataMatcher.appendReplacement(replaced, "_flw_fragData" + fragDataMatcher.group(1));
			}
			fragDataMatcher.appendTail(replaced);
			out = replaced.toString();

			StringBuilder decl = new StringBuilder();
			for (int i : used) {
				decl.append("layout(location = ")
						.append(i)
						.append(") out vec4 _flw_fragData")
						.append(i)
						.append(";\n");
			}
			out = out.replaceFirst(Pattern.quote("void " + SHADER_MAIN + "()"),
					decl + "\nvoid " + SHADER_MAIN + "()");
		}

		return out;
	}

	/**
	 * varying 转 in/out；fsh（in）侧：被赋值的 varying 转普通全局变量。
	 * <p>
	 * GLSL 120 的 fsh varying 只读，但 BSL 等 pack 的 Clrwl 适配模板在 fsh main 里
	 * 给 varying 赋值（Colorwheel 的 AST 变换能做局部副本，文本 patcher 折中为：
	 * 被赋值的变量转普通全局——这些变量在模板里都是 main 开头先赋值后使用，安全）。
	 */
	private static String convertVaryings(String source, String varyingKeyword) {
		if (varyingKeyword.equals("out")) {
			// vsh：varying 是输出，赋值合法，直接转 out（含 flat/noperspective/centroid 限定符）
			return source.replace("varying", "out");
		}

		Matcher m = VARYING_DECL.matcher(source);
		StringBuilder sb = new StringBuilder();
		while (m.find()) {
			String qualifier = m.group(1);
			String type = m.group(2);
			StringBuilder converted = new StringBuilder();
			for (String name : m.group(3).split(",")) {
				name = name.trim();
				String baseName = name;
				int bracket = baseName.indexOf('[');
				if (bracket >= 0) {
					baseName = baseName.substring(0, bracket);
				}
				if (isAssigned(source, baseName)) {
					// 被赋值 → 普通全局（先赋值后使用，去掉限定符）
					converted.append(type)
							.append(' ')
							.append(name)
							.append(";\n");
				} else {
					if (qualifier != null) {
						converted.append(qualifier)
								.append(' ');
					}
					converted.append("in ")
							.append(type)
							.append(' ')
							.append(name)
							.append(";\n");
				}
			}
			m.appendReplacement(sb, Matcher.quoteReplacement(converted.toString()));
		}
		m.appendTail(sb);
		// fallback：清理所有残留 varying（防限定符变体等未匹配形式残留）
		return sb.toString()
				.replace("varying", varyingKeyword);
	}

	/**
	 * 源中是否存在对该变量的赋值（含分量赋值 .st/.xy，排除 ==/>=/<=/!= 比较）。
	 */
	private static boolean isAssigned(String source, String name) {
		var pattern = Pattern.compile("\\b" + Pattern.quote(name) + "\\b(?:\\.[A-Za-z0-9]+)?\\s*=(?![=<>!])");
		return pattern.matcher(source)
				.find();
	}

	private record Replacement(String name, String value) {
		String applyTo(String source) {
			// 完整词边界（前后均非标识符字符）：防 "tex" 误伤 "texture"/"texelFetch" 等
			var pattern = Pattern.compile("(?<![\\w$])" + Pattern.quote(name) + "(?![\\w$])");
			return pattern.matcher(source).replaceAll(Matcher.quoteReplacement(value));
		}
	}
}
