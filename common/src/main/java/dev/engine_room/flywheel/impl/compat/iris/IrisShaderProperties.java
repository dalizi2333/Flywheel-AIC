package dev.engine_room.flywheel.impl.compat.iris;

import java.io.StringReader;
import java.util.Arrays;
import java.util.Properties;

import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

/**
 * PLAN_IRIS_EMBEDDING.md S2：shaderpack 的 {@code colorwheel.properties} 只读视图。
 * <p>
 * 解析嵌入点 OIT 契约键（P3 消费；首发只解析不消费）。键语义与 Colorwheel 契约一致：
 * <ul>
 * <li>{@code oit} / {@code oit.gbuffers} / {@code oit.shadow}：各 program 组是否启用 OIT。</li>
 * <li>{@code oit.gbuffers.coefficientRanks} / {@code oit.shadow.coefficientRanks}：系数阶数。</li>
 * </ul>
 * 文件缺失或键非法时保持默认值（全部 false / 空阶数），不抛异常。
 */
public final class IrisShaderProperties {
	private static final Logger LOGGER = LogUtils.getLogger();

	private boolean oitEnabled;
	private boolean shadowOitEnabled;
	private int[] gbuffersCoeffRanks = new int[0];
	private int[] shadowCoeffRanks = new int[0];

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

		// oit = true 同时启用 gbuffers 与 shadow；子键可覆盖
		out.oitEnabled = parseBool(oit) || parseBool(gbuffersOit);
		out.shadowOitEnabled = parseBool(oit) || parseBool(shadowOit);

		out.gbuffersCoeffRanks = parseRanks(properties.getProperty("oit.gbuffers.coefficientRanks"));
		out.shadowCoeffRanks = parseRanks(properties.getProperty("oit.shadow.coefficientRanks"));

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
}
