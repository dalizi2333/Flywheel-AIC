package dev.engine_room.flywheel.impl.compat.iris;

import java.io.StringReader;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Properties;

import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import dev.engine_room.flywheel.backend.engine.iris.IrisOitAccumulateOverride;
import net.irisshaders.iris.gl.texture.InternalTextureFormat;

/**
 * PLAN_IRIS_EMBEDDING.md S2：shaderpack 的 {@code colorwheel.properties} 只读视图。
 * <p>
 * 解析嵌入点 OIT 契约键（P3 消费；首发只解析不消费）。键语义与 Colorwheel 契约一致：
 * <ul>
 * <li>{@code oit} / {@code oit.gbuffers} / {@code oit.shadow}：各 program 组是否启用 OIT。</li>
 * <li>{@code oit.gbuffers.coefficientRanks} / {@code oit.shadow.coefficientRanks}：系数阶数。</li>
 * <li>{@code oit.gbuffers.colortexN = idx|frontmost} + {@code .format}：accumulate 目标
 * （idx = 系数秩下标，frontmost = 最近层缓冲；Bliss 的 colortex2/7 系数 + colortex11/14 frontmost）。</li>
 * </ul>
 * 文件缺失或键非法时保持默认值（全部 false / 空阶数 / 空列表），不抛异常。
 */
public final class IrisShaderProperties {
	private static final Logger LOGGER = LogUtils.getLogger();

	private boolean oitEnabled;
	private boolean shadowOitEnabled;
	private int[] gbuffersCoeffRanks = new int[0];
	private int[] shadowCoeffRanks = new int[0];
	private List<IrisOitAccumulateOverride> gbuffersOitAccumulateOverrides = new ArrayList<>();

	/**
	 * P2：嵌入点内容是否参与 shadow pass（键 {@code shadow}，默认 true——
	 * 与 Colorwheel 契约一致；pack 显式 {@code shadow = false} 时跳过）。
	 */
	private boolean shadowEnabled = true;

	public IrisShaderProperties() {
	}

	public static IrisShaderProperties parse(String str) {
		var out = new IrisShaderProperties();
		var properties = new Properties();

		try {
			properties.load(new StringReader(str));
		} catch (java.io.IOException e) {
			LOGGER.error("Failed to parse colorwheel.properties", e);
			return out;
		}

		var oit = properties.getProperty("oit");
		var gbuffersOit = properties.getProperty("oit.gbuffers");
		var shadowOit = properties.getProperty("oit.shadow");
		var shadow = properties.getProperty("shadow");

		// P2：shadow = false 显式关闭嵌入点 shadow pass（pack 侧声明）
		if (shadow != null) {
			out.shadowEnabled = shadow.trim().equalsIgnoreCase("true");
		}

		// oit = true 同时启用 gbuffers 与 shadow；子键可覆盖
		out.oitEnabled = parseBool(oit) || parseBool(gbuffersOit);
		out.shadowOitEnabled = parseBool(oit) || parseBool(shadowOit);

		out.gbuffersCoeffRanks = parseRanks(properties.getProperty("oit.gbuffers.coefficientRanks"));
		out.shadowCoeffRanks = parseRanks(properties.getProperty("oit.shadow.coefficientRanks"));
		out.gbuffersOitAccumulateOverrides = parseAccumulateOverrides(properties);

		return out;
	}

	/**
	 * 解析 {@code oit.gbuffers.colortexN = idx|frontmost} 与可选 {@code .format}。
	 * 同一 drawBuffer 的 coefficientId 与 format 可能分两条键声明，合并到一条 override。
	 */
	private static List<IrisOitAccumulateOverride> parseAccumulateOverrides(Properties properties) {
		var out = new ArrayList<IrisOitAccumulateOverride>();

		for (String key : properties.stringPropertyNames()) {
			if (!key.startsWith("oit.gbuffers.colortex") || key.endsWith(".format")) {
				continue;
			}

			int drawBuffer;
			try {
				drawBuffer = Integer.parseUnsignedInt(key.substring("oit.gbuffers.colortex".length()));
			} catch (NumberFormatException e) {
				LOGGER.error("Invalid OIT attachment key: {}", key);
				continue;
			}

			String value = properties.getProperty(key).trim();
			int coefficientId;
			if (value.equalsIgnoreCase("frontmost")) {
				coefficientId = IrisOitAccumulateOverride.FRONTMOST;
			} else {
				try {
					coefficientId = Integer.parseUnsignedInt(value);
				} catch (NumberFormatException e) {
					LOGGER.error("Invalid OIT coefficient id: {} for key {}", value, key);
					continue;
				}
			}

			var format = InternalTextureFormat.RGBA16F;
			String formatStr = properties.getProperty(key + ".format");
			if (formatStr != null) {
				try {
					format = InternalTextureFormat.valueOf(formatStr.trim());
				} catch (IllegalArgumentException e) {
					LOGGER.error("Invalid OIT accumulate format: {} for key {}", formatStr, key);
				}
			}

			out.add(new IrisOitAccumulateOverride(drawBuffer, coefficientId, format));
		}

		return out;
	}

	private static boolean parseBool(@Nullable String value) {
		return value != null && value.trim().equalsIgnoreCase("true");
	}

	private static int[] parseRanks(@Nullable String value) {
		if (value == null) {
			return new int[0];
		}

		try {
			return Arrays.stream(value.trim()
							.split(","))
					.map(String::trim)
					.mapToInt(Integer::parseInt)
					.toArray();
		} catch (NumberFormatException e) {
			LOGGER.error("Invalid coefficientRanks: {}", value);
			return new int[0];
		}
	}

	public boolean isOitEnabled() {
		return oitEnabled;
	}

	public boolean isShadowOitEnabled() {
		return shadowOitEnabled;
	}

	public int[] getGbuffersCoeffRanks() {
		return gbuffersCoeffRanks;
	}

	public int[] getShadowCoeffRanks() {
		return shadowCoeffRanks;
	}

	/**
	 * gbuffers accumulate 目标配置（{@code oit.gbuffers.colortexN}，Bliss 的
	 * colortex2/7 系数 + colortex11/14 frontmost；mellow 仅 colortex0 系数）。
	 */
	public List<IrisOitAccumulateOverride> getGbuffersOitAccumulateOverrides() {
		return gbuffersOitAccumulateOverrides;
	}

	/**
	 * 嵌入点内容是否渲染进 shadow pass（colorwheel.properties 的 {@code shadow} 键）。
	 */
	public boolean shouldRenderShadow() {
		return shadowEnabled;
	}
}
