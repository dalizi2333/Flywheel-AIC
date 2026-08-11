package dev.engine_room.flywheel.backend.compile.iris;

import org.junit.jupiter.api.Test;

/**
 * IrisShaderPatcher 替换表单测（用例取自 mellow 实际 clrwl shader 片段）。
 */
class IrisShaderPatcherTest {
	@Test
	void patchesVertexVariables() {
		String input = """
				#version 150 compatibility

				out vec2 LightmapCoords;
				out vec2 texcoord;
				attribute vec4 mc_Entity;
				attribute vec2 mc_midTexCoord;
				attribute vec4 at_tangent;

				void main() {
				    gl_Position = ftransform();
				    texcoord = get_texcoord(gl_TextureMatrix[0], gl_MultiTexCoord0);
				    LightmapCoords = get_lightmap(gl_TextureMatrix[1], gl_MultiTexCoord1);
				    material = blockEntityId != 65535 ? blockEntityId : 0;
				    ViewPos = (gl_ModelViewMatrix * gl_Vertex).xyz;
				    glcolor = gl_Color;
				    Normal = normalize(gl_NormalMatrix * gl_Normal);
				    Tangent.xyz = gl_NormalMatrix * normalize(at_tangent.xyz + vec3(1e-9,0,0));
				    float e = mc_Entity.x;
				    float m = mc_midTexCoord.x;
				}
				""";

		String out = IrisShaderPatcher.patchVertex(input);

		org.junit.jupiter.api.Assertions.assertFalse(out.contains("#version"));
		org.junit.jupiter.api.Assertions.assertTrue(out.contains("void " + IrisShaderPatcher.SHADER_MAIN + "()"));
		org.junit.jupiter.api.Assertions.assertTrue(out.contains("vec4(flw_vertexTexCoord, 0.0, 1.0)"));
		org.junit.jupiter.api.Assertions.assertTrue(out.contains("vec4(flw_vertexLight * 240.0, 0.0, 1.0)"));
		org.junit.jupiter.api.Assertions.assertTrue(out.contains("flw_textureMatrix0"));
		org.junit.jupiter.api.Assertions.assertTrue(out.contains("flw_textureMatrix1"));
		org.junit.jupiter.api.Assertions.assertTrue(out.contains("(flw_view * flw_vertexPos).xyz"));
		org.junit.jupiter.api.Assertions.assertTrue(out.contains("flw_vertexColor"));
		org.junit.jupiter.api.Assertions.assertTrue(out.contains("normalize(flw_normalMatrix * flw_vertexNormal)"));
		org.junit.jupiter.api.Assertions.assertTrue(out.contains("clrwl_vertexTangent"));
		org.junit.jupiter.api.Assertions.assertTrue(out.contains("clrwl_vertexEntity"));
		org.junit.jupiter.api.Assertions.assertTrue(out.contains("clrwl_vertexMidTexCoord"));
		// 不误伤其他标识符
		org.junit.jupiter.api.Assertions.assertFalse(out.contains("textureMatrix0" + "x"));
	}

	@Test
	void patchesFragmentVariables() {
		String input = """
				#version 150

				layout(location = 0) out vec4 Color;

				void main() {
				    Color = texture(gtexture, texcoord);
				    vec4 glcolor = clrwl_vertexColor;
				    float Dither = dither(gl_FragCoord.xy);
				    if (transition_to_dh(PlayerPos, false, Dither)) {
				        discard;
				    }
				}
				""";

		String out = IrisShaderPatcher.patchFragment(input);

		org.junit.jupiter.api.Assertions.assertTrue(out.contains("texture(flw_diffuseTex, texcoord)"));
		org.junit.jupiter.api.Assertions.assertTrue(out.contains("flw_vertexColor"));
		org.junit.jupiter.api.Assertions.assertTrue(out.contains("void " + IrisShaderPatcher.SHADER_MAIN + "()"));
		// gl_FragCoord 是 core 内置，不替换
		org.junit.jupiter.api.Assertions.assertTrue(out.contains("gl_FragCoord.xy"));
		// discard 保留
		org.junit.jupiter.api.Assertions.assertTrue(out.contains("discard;"));
	}

	@Test
	void doesNotTouchSubstrings() {
		String input = """
				void main() {
				    vec2 texcoord = texture(noisetex, vec2(0.5));
				    float x = texture2D(gtexture, texcoord).x;
				    vec4 textureMatrix = vec4(1.0);
				}
				""";

		String out = IrisShaderPatcher.patchFragment(input);

		// "tex" 不误伤 texture/texcoord/noisetex/textureMatrix 标识符
		org.junit.jupiter.api.Assertions.assertTrue(out.contains("texture(noisetex"));
		org.junit.jupiter.api.Assertions.assertTrue(out.contains("texcoord = texture"));
		org.junit.jupiter.api.Assertions.assertTrue(out.contains("textureMatrix"));
		// 老式 texture2D 调用经 120 兼容层有意转换为 texture()（IrisShaderPatcher Replacement 表，
		// Bliss 等 120 语法 pack 适配）——调用形式不再保留，变量标识符不受影响
		org.junit.jupiter.api.Assertions.assertFalse(out.contains("texture2D"));
		// gtexture 替换 + 老式调用转换
		org.junit.jupiter.api.Assertions.assertTrue(out.contains("texture(flw_diffuseTex"));
	}

	@Test
	void deletesAttributeDeclarations() {
		String input = """
				attribute vec4 mc_Entity;
				attribute vec2 mc_midTexCoord;
				void main() { gl_Position = ftransform(); }
				""";

		String out = IrisShaderPatcher.patchVertex(input);

		org.junit.jupiter.api.Assertions.assertFalse(out.contains("attribute"));
		org.junit.jupiter.api.Assertions.assertTrue(out.contains("void " + IrisShaderPatcher.SHADER_MAIN + "()"));
	}

	@Test
	void convertsVaryingKeyword() {
		String vertex = "varying vec2 texcoord; void main() { gl_Position = ftransform(); }";
		String fragment = "varying vec2 texcoord; void main() { gl_FragData[0] = vec4(1.0); }";

		org.junit.jupiter.api.Assertions.assertTrue(IrisShaderPatcher.patchVertex(vertex).contains("out vec2 texcoord;"));
		org.junit.jupiter.api.Assertions.assertTrue(IrisShaderPatcher.patchFragment(fragment).contains("in vec2 texcoord;"));
	}

	@Test
	void convertsAssignedVaryingWithCompoundAssignment() {
		// W5：复合赋值（+=）同样是给 varying 赋值 → 转普通全局而非只读 in
		// （否则对只读 in 赋值 GLSL 编译错误，link 失败）。
		// 声明须独占一行（VARYING_DECL 是行锚定正则），赋值在同源其他位置。
		String fragment = """
				varying vec2 texCoord;
				void main() { texCoord += vec2(1.0); gl_FragData[0] = vec4(1.0); }
				""";

		String out = IrisShaderPatcher.patchFragment(fragment);

		org.junit.jupiter.api.Assertions.assertTrue(out.contains("vec2 texCoord;"));
		org.junit.jupiter.api.Assertions.assertFalse(out.contains("in vec2 texCoord;"));
	}

	@Test
	void deletesEntityColorDeclaration() {
		String input = """
				uniform vec4 entityColor;
				void main() { gl_FragColor = entityColor; }
				""";

		String out = IrisShaderPatcher.patchFragment(input);

		// uniform 声明删除（防与胶水的 clrwl_overlayColor 冲突）；引用替换
		org.junit.jupiter.api.Assertions.assertFalse(out.contains("uniform vec4 entityColor"));
		org.junit.jupiter.api.Assertions.assertTrue(out.contains("clrwl_overlayColor"));
	}

	@Test
	void mainIsRenamedOnce() {
		String input = "void main() { gl_Position = ftransform(); }";
		String out = IrisShaderPatcher.patchVertex(input);
		org.junit.jupiter.api.Assertions.assertEquals("void " + IrisShaderPatcher.SHADER_MAIN + "() { gl_Position = ftransform(); }", out.trim());
	}

	// ===== F3：pack fragment 输出提取（OIT 变体用）=====

	@Test
	void extractsLayoutOutputKeepsOutWhenNotCustom() {
		String input = """
				#version 150

				layout(location = 0) out vec4 Color;

				void main() {
				    Color = texture(gtexture, texcoord);
				}
				""";

		var patched = IrisShaderPatcher.patchFragment(input, false);

		// 非 customOutputs（EVALUATE/OFF）：保留 out 声明（位置即 accumulate/gbuffers 目标）
		org.junit.jupiter.api.Assertions.assertTrue(patched.code().contains("layout(location = 0) out vec4 Color;"));
		org.junit.jupiter.api.Assertions.assertEquals("Color", patched.outputs().get(0));
		org.junit.jupiter.api.Assertions.assertEquals(1, patched.outputs().size());
	}

	@Test
	void extractsLayoutOutputConvertsToGlobalWhenCustom() {
		String input = """
				#version 150

				layout(location = 0) out vec4 Color;

				void main() {
				    Color = texture(gtexture, texcoord);
				}
				""";

		var patched = IrisShaderPatcher.patchFragment(input, true);

		// customOutputs（DEPTH_RANGE/COLLECT）：剥 layout+out 降为普通全局，防位置冲突
		org.junit.jupiter.api.Assertions.assertFalse(patched.code().contains("out vec4 Color"));
		org.junit.jupiter.api.Assertions.assertTrue(patched.code().contains("vec4 Color;"));
		org.junit.jupiter.api.Assertions.assertEquals("Color", patched.outputs().get(0));
	}

	@Test
	void extractsMultipleLayoutOutputs() {
		String input = """
				#version 150

				layout(location = 0) out vec4 colortex2;
				layout(location = 1) out vec4 colortex7;
				layout(location = 2) out vec4 colortex11;
				layout(location = 3) out vec4 colortex14;

				void main() {
				    colortex2 = vec4(1.0);
				}
				""";

		var patched = IrisShaderPatcher.patchFragment(input, false);

		org.junit.jupiter.api.Assertions.assertEquals(4, patched.outputs().size());
		org.junit.jupiter.api.Assertions.assertEquals("colortex2", patched.outputs().get(0));
		org.junit.jupiter.api.Assertions.assertEquals("colortex7", patched.outputs().get(1));
		org.junit.jupiter.api.Assertions.assertEquals("colortex11", patched.outputs().get(2));
		org.junit.jupiter.api.Assertions.assertEquals("colortex14", patched.outputs().get(3));
	}

	@Test
	void extractsOutColorStyleOutput() {
		String input = """
				#version 150

				out vec4 outColor0;

				void main() {
				    outColor0 = texture(gtexture, texcoord);
				}
				""";

		var patched = IrisShaderPatcher.patchFragment(input, false);

		org.junit.jupiter.api.Assertions.assertEquals("outColor0", patched.outputs().get(0));
	}

	@Test
	void fragColorBecomesFragDataOutput() {
		String input = """
				#version 150

				void main() {
				    gl_FragColor = texture(gtexture, texcoord);
				}
				""";

		var patched = IrisShaderPatcher.patchFragment(input, false);

		// gl_FragColor → gl_FragData[0] → _flw_fragData0，非 customOutputs 注入 out 声明
		org.junit.jupiter.api.Assertions.assertFalse(patched.code().contains("gl_FragColor"));
		org.junit.jupiter.api.Assertions.assertTrue(patched.code().contains("layout(location = 0) out vec4 _flw_fragData0;"));
		org.junit.jupiter.api.Assertions.assertEquals("_flw_fragData0", patched.outputs().get(0));
	}

	@Test
	void fragDataBecomesGlobalWhenCustom() {
		String input = """
				#version 150

				void main() {
				    gl_FragData[0] = texture(gtexture, texcoord);
				}
				""";

		var patched = IrisShaderPatcher.patchFragment(input, true);

		// customOutputs：注入普通全局（非 out），供 collect/depth_range post-shader 读取
		org.junit.jupiter.api.Assertions.assertTrue(patched.code().contains("vec4 _flw_fragData0;"));
		org.junit.jupiter.api.Assertions.assertFalse(patched.code().contains("out vec4 _flw_fragData0"));
		org.junit.jupiter.api.Assertions.assertEquals("_flw_fragData0", patched.outputs().get(0));
	}
}
