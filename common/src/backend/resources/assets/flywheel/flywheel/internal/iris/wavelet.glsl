// PLAN_IRIS_EMBEDDING.md P3：嵌入点 OIT 小波函数（AIC wavelet.glsl 的 rank 参数化版）。
// 差异（对照 AIC 版）：
// - 系数采样改为 sampler2DArray（每秩一张，layer = index >> 2），函数带 rank 参数——
//   支持双秩（Bliss 3,3）；AIC 版固定 rank=3 + 4×sampler2D，仅匹配单秩。
// - 内联 linear_depth/tented_blue_noise（iris/common.frag 已去 import 防 pack 冲突，
//   见 P3 首期；DEPTH_RANGE/collect/evaluate 变体共用本文件，仅注入 OIT 变体）。
// - 新增 frontmost_transmittance_from_depth（Bliss 等 pack 的 frontmost 缓冲评估）。

uniform sampler2D _flw_depthRange;
uniform sampler2D _flw_blueNoise;

// depth.glsl 内联改名版（同 P3 首期）：mellow 等 pack 展开源自带单参数 linearize_depth(float D)，
// GLSL 无重载——注入 AIC 三参数版会重定义冲突；改名前缀内联，与 pack 同名函数共存。
float _flw_linearizeDepth(float d, float zNear, float zFar) {
    float z_n = 2.0 * d - 1.0;
    return 2.0 * zNear * zFar / (zFar + zNear - z_n * (zFar - zNear));
}

float linear_depth() {
    return _flw_linearizeDepth(gl_FragCoord.z, _flw_cullData.znear, _flw_cullData.zfar);
}

float tented_blue_noise(float normalizedDepth) {
    float tentIn = abs(normalizedDepth * 2. - 1);
    float tentIn2 = tentIn * tentIn;
    float tentIn4 = tentIn2 * tentIn2;
    float tent = 1 - (tentIn2 * tentIn4);

    float b = texture(_flw_blueNoise, gl_FragCoord.xy / vec2(64)).r;

    return b * tent;
}

// -------------------------------------------------------------------------
// WRITING
// -------------------------------------------------------------------------

void add_to_index(inout vec4[4] coefficients, int index, float addend) {
    coefficients[index >> 2][index & 3] = addend;
}

void add_absorbance(inout vec4[4] coefficients, float signal, float depth, int rank) {
    int count = 1 << (rank + 1);

    depth *= float(count - 1) / count;

    int index = clamp(int(floor(depth * count)), 0, count - 1);
    index += count - 1;

    for (int i = 0; i < (rank + 1); ++i) {
        int power = rank - i;
        int new_index = (index - 1) >> 1;
        float k = float((new_index + 1) & ((1 << power) - 1));

        int wavelet_sign = ((index & 1) << 1) - 1;
        float wavelet_phase = ((index + 1) & 1) * exp2(-power);
        float addend = fma(fma(-exp2(-power), k, depth), wavelet_sign, wavelet_phase) * exp2(power * 0.5) * signal;
        add_to_index(coefficients, new_index, addend);

        index = new_index;
    }

    float addend = fma(signal, -depth, signal);
    add_to_index(coefficients, count - 1, addend);
}

void add_transmittance(inout vec4[4] coefficients, float transmittance, float depth, int rank) {
    float absorbance = -log(max(transmittance, 0.00001));// transforming the signal from multiplicative transmittance to additive absorbance
    add_absorbance(coefficients, absorbance, depth, rank);
}

// -------------------------------------------------------------------------
// READING
// -------------------------------------------------------------------------

// 每秩一张 2D_ARRAY：layer = index >> 2（rank ≤ 3 时 index < 16，layer < 4）。
float get_coefficients(sampler2DArray coefficients, int index) {
    return texelFetch(coefficients, ivec3(gl_FragCoord.xy, index >> 2), 0)[index & 3];
}

/// Compute the total absorbance, as if at infinite depth.
float total_absorbance(sampler2DArray coefficients, int rank) {
    int count = 1 << (rank + 1);

    float scale_coefficient = get_coefficients(coefficients, count - 1);
    if (scale_coefficient == 0) {
        return 0;
    }

    int index_b = count - 1;

    index_b += count - 1;

    float b = scale_coefficient;

    for (int i = 0; i < (rank + 1); ++i) {
        int power = rank - i;

        int new_index_b = (index_b - 1) >> 1;
        int wavelet_sign_b = ((index_b & 1) << 1) - 1;
        float coeff_b = get_coefficients(coefficients, new_index_b);
        b -= exp2(float(power) * 0.5) * coeff_b * wavelet_sign_b;
        index_b = new_index_b;
    }

    return b;
}

/// Compute the absorbance at a given normalized depth.
float absorbance(float depth, sampler2DArray coefficients, int rank) {
    int count = 1 << (rank + 1);

    float scale_coefficient = get_coefficients(coefficients, count - 1);
    if (scale_coefficient == 0) {
        return 0;
    }

    depth *= float(count - 1) / count;

    float coefficient_depth = depth * count;
    int index_b = clamp(int(floor(coefficient_depth)), 0, count - 1);
    bool sample_a = index_b >= 1;
    int index_a = sample_a ? (index_b - 1) : index_b;

    index_b += count - 1;
    index_a += count - 1;

    float b = scale_coefficient;
    float a = sample_a ? scale_coefficient : 0;

    for (int i = 0; i < (rank + 1); ++i) {
        int power = rank - i;

        int new_index_b = (index_b - 1) >> 1;
        int wavelet_sign_b = ((index_b & 1) << 1) - 1;
        float coeff_b = get_coefficients(coefficients, new_index_b);
        b -= exp2(float(power) * 0.5) * coeff_b * wavelet_sign_b;
        index_b = new_index_b;

        if (sample_a) {
            int new_index_a = (index_a - 1) >> 1;
            int wavelet_sign_a = ((index_a & 1) << 1) - 1;
            float coeff_a = (new_index_a == new_index_b) ? coeff_b : get_coefficients(coefficients, new_index_a);
            a -= exp2(float(power) * 0.5) * coeff_a * wavelet_sign_a;
            index_a = new_index_a;
        }
    }

    float t = coefficient_depth >= count ? 1.0 : fract(coefficient_depth);

    return mix(a, b, t);
}

/// Compute the absorbance at a given normalized depth,
/// correcting for self-occlusion by undoing the previously recorded absorbance event.
float signal_corrected_absorbance(float depth, float signal, sampler2DArray coefficients, int rank) {
    int count = 1 << (rank + 1);

    float scale_coefficient = get_coefficients(coefficients, count - 1);
    if (scale_coefficient == 0) {
        return 0;
    }

    depth *= float(count - 1) / count;

    float scale_coefficient_addend = fma(signal, -depth, signal);
    scale_coefficient -= scale_coefficient_addend;

    float coefficient_depth = depth * count;
    int index_b = clamp(int(floor(coefficient_depth)), 0, count - 1);
    bool sample_a = index_b >= 1;
    int index_a = sample_a ? (index_b - 1) : index_b;

    index_b += count - 1;
    index_a += count - 1;

    float b = scale_coefficient;
    float a = sample_a ? scale_coefficient : 0;

    for (int i = 0; i < (rank + 1); ++i) {
        int power = rank - i;

        int new_index_b = (index_b - 1) >> 1;
        int wavelet_sign_b = ((index_b & 1) << 1) - 1;
        float coeff_b = get_coefficients(coefficients, new_index_b);

        float wavelet_phase_b = ((index_b + 1) & 1) * exp2(-power);
        float k = float((new_index_b + 1) & ((1 << power) - 1));
        float addend = fma(fma(-exp2(-power), k, depth), wavelet_sign_b, wavelet_phase_b) * exp2(power * 0.5) * signal;
        coeff_b -= addend;

        b -= exp2(float(power) * 0.5) * coeff_b * wavelet_sign_b;
        index_b = new_index_b;

        if (sample_a) {
            int new_index_a = (index_a - 1) >> 1;
            int wavelet_sign_a = ((index_a & 1) << 1) - 1;
            float coeff_a = (new_index_a == new_index_b) ? coeff_b : get_coefficients(coefficients, new_index_a);// No addend here on purpose, the original signal didn't contribute to this coefficient
            a -= exp2(float(power) * 0.5) * coeff_a * wavelet_sign_a;
            index_a = new_index_a;
        }
    }

    float t = coefficient_depth >= count ? 1.0 : fract(coefficient_depth);

    return mix(a, b, t);
}

// Helpers below to deal directly in transmittance.

#define ABSORBANCE_TO_TRANSMITTANCE(a) clamp(exp(-(a)), 0., 1.)

float total_transmittance(sampler2DArray coefficients, int rank) {
    return ABSORBANCE_TO_TRANSMITTANCE(total_absorbance(coefficients, rank));
}

float transmittance(float depth, sampler2DArray coefficients, int rank) {
    return ABSORBANCE_TO_TRANSMITTANCE(absorbance(depth, coefficients, rank));
}

float signal_corrected_transmittance(float depth, float signal, sampler2DArray coefficients, int rank) {
    return ABSORBANCE_TO_TRANSMITTANCE(signal_corrected_absorbance(depth, signal, coefficients, rank));
}

/// Frontmost 缓冲的透射率：在记录的最小深度（depthRange.x 的相反数）之前的片段透射率 = 1，
/// 之后为 0——frontmost 只保留最近一层半透明内容的颜色。
float frontmost_transmittance_from_depth(float linear, vec2 range) {
    return linear <= -range.x + 2e-5 ? 1.0 : 0.0;
}
