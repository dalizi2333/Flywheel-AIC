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
			new Replacement("texture3DProj", "textureProj"),
			new Replacement("texture3DLod", "textureLod"),
			new Replacement("texture3D", "texture"),
			new Replacement("textureCubeLod", "textureLod"),
			new Replacement("textureCube", "texture"),
			new Replacement("shadow2D", "texture"));

	private static final Pattern VERSION_LINE = Pattern.compile("^[ \\t\\r]*#version\\b.*$", Pattern.MULTILINE);
	private static final Pattern EXTENSION_LINE = Pattern.compile("^[ \\t\\r]*#extension\\b.*$", Pattern.MULTILINE);
	/**
	 * attribute 声明删除。行内空白不跨行（防大文本回溯），字符类限定 [^;\n]。
	 */
	private static final Pattern ATTRIBUTE_DECLARATION = Pattern.compile("^[ \\t\\r]*attribute[ \\t\\r]+[^;\\n]+;[ \\t\\r]*$", Pattern.MULTILINE);
	/**
	 * entityColor 的 uniform 声明删除（pack 的 all_the_uniforms 风格）：引用替换为
	 * clrwl_overlayColor（胶水提供），声明必须移除防重复声明冲突。
	 */
	private static final Pattern ENTITY_COLOR_DECLARATION = Pattern.compile("^[ \\t\\r]*uniform[ \\t\\r]+vec4[ \\t\\r]+entityColor[ \\t\\r]*;[ \\t\\r]*$", Pattern.MULTILINE);
	/**
	 * gtexture 的 sampler2D 声明删除（pack 的 all_the_uniforms 风格）：引用替换为
	 * flw_diffuseTex（api_impl.frag 提供声明），声明必须移除防重复声明冲突。
	 */
	private static final Pattern GTEXTURE_DECLARATION = Pattern.compile("^[ \\t\\r]*uniform[ \\t\\r]+sampler2D[ \\t\\r]+gtexture[ \\t\\r]*;[ \\t\\r]*$", Pattern.MULTILINE);
	/**
	 * tex 的 sampler2D 声明删除（Bliss 等老 pack 的 shadow fsh 用 `uniform sampler2D tex;`）：
	 * 标识符替换会把 tex → flw_diffuseTex，声明必须先行移除防与 api_impl.frag 冲突。
	 */
	private static final Pattern TEX_DECLARATION = Pattern.compile("^[ \\t\\r]*uniform[ \\t\\r]+sampler2D[ \\t\\r]+tex[ \\t\\r]*;[ \\t\\r]*$", Pattern.MULTILINE);
	/**
	 * tex 多变量声明摘除（Solas：`uniform sampler2D tex, noisetex;`——tex 被替换为 flw_diffuseTex 后冲突）。
	 */
	private static final Pattern TEX_DECL_MULTI_FIRST = Pattern.compile("^(uniform[ \\t\\r]+sampler2D[ \\t\\r]+)tex,[ \\t\\r]*(.+;)[ \\t\\r]*$", Pattern.MULTILINE);
	private static final Pattern TEX_DECL_MULTI_MIDDLE = Pattern.compile("^(.+,[ \\t\\r]*)tex,[ \\t\\r]*(.+;)[ \\t\\r]*$", Pattern.MULTILINE);
	private static final Pattern TEX_DECL_MULTI_LAST = Pattern.compile("^(.+,[ \\t\\r]*)tex;[ \\t\\r]*$", Pattern.MULTILINE);
	/**
	 * texture 的 sampler2D 声明删除（Bliss 等老 pack 的 gbuffers fsh 用 `uniform sampler2D texture;`）：
	 * 引用替换（texture→flw_diffuseTex）后声明必须移除，否则与 460 内建 texture() 冲突。
	 */
	private static final Pattern TEXTURE_DECLARATION = Pattern.compile("^[ \\t\\r]*uniform[ \\t\\r]+sampler2D[ \\t\\r]+texture[ \\t\\r]*;[ \\t\\r]*$", Pattern.MULTILINE);
	/**
	 * 一行多变量声明（Solas：`uniform sampler2D texture, noisetex;`）——摘除 texture 保留其余：
	 * 首位 / 中间 / 末尾三态，必须先于 TEXTURE_VAR_REFERENCE（否则 texture 变 flw_diffuseTex 匹配不到）。
	 */
	private static final Pattern TEXTURE_DECL_MULTI_FIRST = Pattern.compile("^(uniform[ \\t\\r]+sampler2D[ \\t\\r]+)texture,[ \\t\\r]*(.+;)$", Pattern.MULTILINE);
	private static final Pattern TEXTURE_DECL_MULTI_MIDDLE = Pattern.compile("^(.+,[ \\t\\r]*)texture,[ \\t\\r]*(.+;)$", Pattern.MULTILINE);
	private static final Pattern TEXTURE_DECL_MULTI_LAST = Pattern.compile("^(.+,[ \\t\\r]*)texture;[ \\t\\r]*$", Pattern.MULTILINE);
	/**
	 * Solas 等 pack 的 attribute at_midBlock（声明被 ATTRIBUTE_DECLARATION 删除后引用残留）→
	 * 嵌入点 attribute（vertex_input.vert 提供 _clrwl_aMidBlock）。
	 */
	private static final Pattern AT_MIDBLOCK_REFERENCE = Pattern.compile("\\bat_midBlock\\b");
	/**
	 * texture 变量引用替换（老 pack 的 diffuse sampler 变量）：负向断言排除 texture( 函数调用
	 * （mellow 等新式 pack 用内建 texture()），且必须在 texture2D→texture 生成调用之前执行。
	 */
	private static final Pattern TEXTURE_VAR_REFERENCE = Pattern.compile("(?<![\\w$])texture(?![\\w$])(?!\\s*\\()");
	private static final Pattern MAIN_FUNCTION = Pattern.compile("\\bvoid\\s+main\\s*\\(\\s*\\)");

	/**
	 * varying 声明（支持一行多变量与 GLSL 120 限定符：varying vec3 normal, binormal, tangent; / flat varying vec4 x;）。
	 * 行内空白限定 [ \t\r]（不跨行）+ 字符类排除 \n：防大文本下跨行贪婪回溯（CPU 死锁，
	 * Complementary r5.8.1 实测触发——无 varying 的上万行展开文本逐行失败回溯）。
	 * 限定符必须是捕获组（convertVaryings 用 group(1/2/3) 取限定符/类型/变量列表）。
	 */
	private static final Pattern VARYING_DECL = Pattern.compile("^[ \\t\\r]*(flat[ \\t\\r]+|noperspective[ \\t\\r]+|centroid[ \\t\\r]+)?varying[ \\t\\r]+(\\w+)[ \\t\\r]+([\\w,\\[\\] \\t]+);[ \\t\\r]*$", Pattern.MULTILINE);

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

	/**
	 * F3：pack 显式 fragment 输出声明 {@code layout(location = N) out <type> <name>;}。
	 * 单变量声明（多变量声明不支持，超范围时该 pack 的 OIT 变体走 brokenShaders 降级）。
	 * 捕获：1=location 索引，2=类型，3=变量名。
	 */
	private static final Pattern LAYOUT_OUT_DECLARATION = Pattern.compile(
			"^[ \\t]*layout[ \\t]*\\([ \\t]*location[ \\t]*=[ \\t]*(\\d+)[ \\t]*\\)[ \\t]+out[ \\t]+(\\w+)[ \\t]+(\\w+)[ \\t]*;[ \\t\\r]*$",
			Pattern.MULTILINE);

	/**
	 * F3：Iris 风格输出 {@code out vec4 outColorN;}（无 layout，位置取名字后缀）。
	 * 捕获：1=完整变量名，2=数字后缀。
	 */
	private static final Pattern OUTCOLOR_DECLARATION = Pattern.compile(
			"^[ \\t]*out[ \\t]+vec4[ \\t]+(outColor(\\d+))[ \\t]*;[ \\t\\r]*$", Pattern.MULTILINE);
	
	/**
	 * gl_Fog（GLSL 120 雾内建，140 后移除，C7616）：改 irisInt_Fog + 注入替代声明（Iris CommonTransformer 同款）。
	 * 词边界防误伤 gl_FogFragCoord 等（Iris 另有 iris_FogFragCoord 处理）。
	 */
	private static final Pattern GL_FOG_REFERENCE = Pattern.compile("gl_Fog(?![\\w$])");
	
	/**
	 * GLSL 140 后移除的内建名（C7616 保留字）：start/scale 全词边界改名（声明+引用一致，
	 * 含 .start/.scale 成员访问——struct 成员名在 FOG_GLUE 中对齐）。
	 */
	private static final Pattern RESERVED_START = Pattern.compile("\\bstart\\b");
	private static final Pattern RESERVED_SCALE = Pattern.compile("\\bscale\\b");
	
	/**
	 * gl_Fog 的嵌入点替代声明（Iris CommonTransformer 同款）：fog uniform + struct +
	 * 全局实例。struct 成员 flw_start/flw_scale 与 RESERVED_START/SCALE 替换后一致。
	 */
	private static final String FOG_GLUE = "\tuniform float iris_FogDensity;\n"
			+ "\tuniform float iris_FogStart;\n"
			+ "\tuniform float iris_FogEnd;\n"
			+ "\tuniform vec4 iris_FogColor;\n"
			+ "\tstruct iris_FogParameters {\n"
			+ "\t\tvec4 color;\n"
			+ "\t\tfloat density;\n"
			+ "\t\tfloat flw_start;\n"
			+ "\t\tfloat end;\n"
			+ "\t\tfloat flw_scale;\n"
			+ "\t};\n"
			+ "\tiris_FogParameters irisInt_Fog = iris_FogParameters(iris_FogColor, iris_FogDensity, iris_FogStart, iris_FogEnd, 1.0 / (iris_FogEnd - iris_FogStart));\n";

	private IrisShaderPatcher() {
	}

	/**
	 * 处理顶点着色器源。
	 */
	public static String patchVertex(String source) {
		return patch(source, "out", false, new java.util.LinkedHashMap<>());
	}

	/**
	 * 处理片元着色器源（非 OIT / 默认路径：pack 输出保留为 out，outputs 仅记录供 OIT 用）。
	 */
	public static String patchFragment(String source) {
		return patchFragment(source, false).code();
	}

	/**
	 * 处理片元着色器源（OIT 变体入口）。
	 * <p>
	 * OIT_EMBED_FIX_PLAN F3：除常规 patch 外，提取 pack 的 fragment 输出变量
	 * （{@code layout(location=N) out <type> <name>;} / {@code out vec4 outColorN;} /
	 * {@code gl_FragData[N]} / {@code gl_FragColor}）→ {@code Map<Integer,String>}
	 * （location→变量名）。{@code customOutputs=true}（DEPTH_RANGE / GENERATE_COEFFICIENTS
	 * 变体）时把 pack 输出声明降级为普通全局（防与 OIT 变体自己的 out 位置冲突，
	 * 对齐 Colorwheel {@code ClrwlASTTransformer} 的 usesCustomOutputs 语义）；
	 * {@code customOutputs=false}（EVALUATE 变体）时保留为 out（其位置即 accumulate 目标）。
	 *
	 * @param customOutputs true=pack 输出转普通全局；false=保留 out
	 */
	public static PatchedFragment patchFragment(String source, boolean customOutputs) {
		var outputs = new java.util.LinkedHashMap<Integer, String>();
		String patched = patch(source, "in", customOutputs, outputs);
		return new PatchedFragment(patched, java.util.Collections.unmodifiableMap(outputs));
	}

	/**
	 * patch 产物：文本 + pack fragment 输出表（location→变量名）。
	 */
	public record PatchedFragment(String code, java.util.Map<Integer, String> outputs) {
	}

	private static String patch(String source, String varyingKeyword, boolean customOutputs, java.util.Map<Integer, String> outputs) {
		String out = VERSION_LINE.matcher(source).replaceAll("");
		out = EXTENSION_LINE.matcher(out).replaceAll("");

		// entityColor uniform 声明删除必须先于引用替换（声明形式是 entityColor，
		// 替换后变成 clrwl_overlayColor 就匹配不到了）
		out = ENTITY_COLOR_DECLARATION.matcher(out).replaceAll("");
		// gtexture/tex/texture 声明删除同理（替换后变成 flw_diffuseTex 匹配不到）
		out = GTEXTURE_DECLARATION.matcher(out).replaceAll("");
		out = TEX_DECLARATION.matcher(out).replaceAll("");
		// tex 多变量声明摘除（Solas：`uniform sampler2D tex, noisetex;`——tex 替换为 flw_diffuseTex 后冲突）
		out = TEX_DECL_MULTI_FIRST.matcher(out).replaceAll("$1$2");
		out = TEX_DECL_MULTI_MIDDLE.matcher(out).replaceAll("$1$2");
		out = TEX_DECL_MULTI_LAST.matcher(out).replaceAll("$1");
		out = TEXTURE_DECLARATION.matcher(out).replaceAll("");
		// 多变量声明摘除 texture（Solas：`uniform sampler2D texture, noisetex;`；必须在引用替换前）
		out = TEXTURE_DECL_MULTI_FIRST.matcher(out).replaceAll("$1$2");
		out = TEXTURE_DECL_MULTI_MIDDLE.matcher(out).replaceAll("$1$2");
		out = TEXTURE_DECL_MULTI_LAST.matcher(out).replaceAll("$1");

		// texture 变量引用先行替换（排除 texture( 调用；必须在 texture2D→texture 之前，
		// 否则新生成的 texture( 调用会被误伤）
		out = TEXTURE_VAR_REFERENCE.matcher(out).replaceAll("flw_diffuseTex");

		for (var replacement : IDENTIFIER_REPLACEMENTS) {
			out = replacement.applyTo(out);
		}

		// attribute 声明删除（core profile 无 attribute 关键字；嵌入点属性由
		// Flywheel 侧 vertex_input.vert + 胶水全局变量提供，声明删除后引用仍成立）
		out = ATTRIBUTE_DECLARATION.matcher(out).replaceAll("");
		// Solas 的 attribute at_midBlock（vec3）：声明删除后引用替换为嵌入点 attribute 的 xyz 分量
		// （_clrwl_aMidBlock 是 vec4，取 .xyz 保持 pack 的 vec3 语义，防 C7011 隐式转换）
		out = AT_MIDBLOCK_REFERENCE.matcher(out).replaceAll("_clrwl_aMidBlock.xyz");
		// varying 关键字转 in/out（core profile 语法）；fsh（in）侧被赋值的 varying
		// 转普通全局（BSL 等 pack 在 fsh main 里给 varying 赋值，见 convertVaryings）
		out = convertVaryings(out, varyingKeyword);

		// pack 的 Fog() 函数与嵌入点 uniform Fog UBO 冲突 → 改名（定义+调用）
		out = FOG_FUNCTION.matcher(out).replaceAll("_flw_packFog(");

		// main 改名最后做：替换表不含 main 内容，词边界防误伤注释中的 "void main()"
		out = MAIN_FUNCTION.matcher(out).replaceFirst("void " + SHADER_MAIN + "()");

		// ===== F3：OIT 变体输出处理（仅 fragment 侧；提取 pack 输出 + 按变体降级全局）=====
		// customOutputs=true（DEPTH_RANGE/GENERATE_COEFFICIENTS 变体）：pack 输出声明降级为
		// 普通全局，防与 OIT 变体自带 out（_flw_depthRange_out/_flw_coeffs{i}{d}）位置冲突；
		// false（EVALUATE/OFF）：保留 pack out（其位置即 accumulate/gbuffers 目标）。
		boolean isFragment = varyingKeyword.equals("in");
		if (isFragment) {
			// gl_FragColor → gl_FragData[0]（Colorwheel 同款，统一走 fragData 通路）
			out = out.replaceAll("gl_FragColor(?![\\w$])", "gl_FragData[0]");

			// 老式 pack 的 gl_FragData[N]（GLSL 120 MRT，420 后移除）：替换为输出变量 +
			// 注入声明（main 已改名；仅源含 gl_FragData 时注入，避免与新式 pack 自带 out 冲突）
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
					outputs.put(i, "_flw_fragData" + i);
					if (customOutputs) {
						decl.append("vec4 _flw_fragData").append(i).append(";\n");
					} else {
						decl.append("layout(location = ").append(i).append(") out vec4 _flw_fragData").append(i).append(";\n");
					}
				}
				out = out.replaceFirst(Pattern.quote("void " + SHADER_MAIN + "()"),
						decl + "\nvoid " + SHADER_MAIN + "()");
			}

			// pack 显式 out 声明：layout(location = N) out <type> <name>;
			Matcher layoutOut = LAYOUT_OUT_DECLARATION.matcher(out);
			StringBuffer sb = new StringBuffer();
			while (layoutOut.find()) {
				int index = Integer.parseInt(layoutOut.group(1));
				String type = layoutOut.group(2);
				String name = layoutOut.group(3);
				outputs.putIfAbsent(index, name);
				// customOutputs：剥 layout+out 降为普通全局；否则原样保留
				String replacement = customOutputs ? (type + " " + name + ";") : layoutOut.group(0);
				layoutOut.appendReplacement(sb, Matcher.quoteReplacement(replacement));
			}
			layoutOut.appendTail(sb);
			out = sb.toString();

			// Iris 风格 outColorN（无 layout，位置取自名字后缀）
			Matcher outColor = OUTCOLOR_DECLARATION.matcher(out);
			sb = new StringBuffer();
			while (outColor.find()) {
				String name = outColor.group(1);
				int index = Integer.parseInt(outColor.group(2));
				outputs.putIfAbsent(index, name);
				String replacement = customOutputs ? ("vec4 " + name + ";") : outColor.group(0);
				outColor.appendReplacement(sb, Matcher.quoteReplacement(replacement));
			}
			outColor.appendTail(sb);
			out = sb.toString();
		}

		// gl_Fog（GLSL 120 雾内建，140 后移除，C7616——Complementary 等 pack 的
		// mainFog.glsl 用 gl_Fog.start/scale）：改 irisInt_Fog（Iris CommonTransformer 同款）
		if (out.contains("gl_Fog")) {
			out = GL_FOG_REFERENCE.matcher(out).replaceAll("irisInt_Fog");
		}

		// GLSL 140 后保留字 start/scale（C7616——Complementary 的 nightNebula 局部
		// `float scale`、mainFog 的 `gl_Fog.start` 成员访问）：全词边界改名（声明+引用一致）
		out = RESERVED_START.matcher(out).replaceAll("flw_start");
		out = RESERVED_SCALE.matcher(out).replaceAll("flw_scale");

		// gl_Fog 替代声明（Iris 同款；成员名与上面替换对齐，注入在最后防被替换误伤）
		if (out.contains("irisInt_Fog")) {
			out = FOG_GLUE + "\n" + out;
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
			return source.replaceAll("(?<![\\w$])varying(?![\\w$])", "out");
		}

		// 快速门控：无 varying 的文本（现代语法 pack，如 Complementary r5.8.1）直接返回，
		// 避免大文本下正则逐行尝试失败触发灾难性回溯（CPU 卡死）
		if (!source.contains("varying")) {
			return source;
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
		// fallback：清理所有残留 varying（防限定符变体等未匹配形式残留）；词边界防误伤
		// varyingWeight 类标识符（S3）
		return sb.toString()
				.replaceAll("(?<![\\w$])varying(?![\\w$])", varyingKeyword);
	}

	/**
	 * 源中是否存在对该变量的赋值（含分量赋值 .st/.xy 与复合赋值 +=/-=/*=/=，
	 * 排除 ==/>=/<=/!= 比较）。
	 */
	private static boolean isAssigned(String source, String name) {
		var pattern = Pattern.compile("\\b" + Pattern.quote(name) + "\\b(?:\\.[A-Za-z0-9]+)?\\s*[+\\-*/]?=(?![=<>!])");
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
