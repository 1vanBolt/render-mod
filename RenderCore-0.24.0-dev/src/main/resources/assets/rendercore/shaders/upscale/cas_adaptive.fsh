#version 330 core
/*
 * AMD FidelityFX Contrast Adaptive Sharpening (CAS), 5-tap sharpen-only path.
 * GLSL fragment adaptation of the no-scaling filter from ffx_cas.h.
 * Copyright (c) 2017-2019 Advanced Micro Devices, Inc. All rights reserved.
 * Licensed under the MIT License; see THIRD_PARTY_LICENSES/AMD-FidelityFX-CAS-MIT.txt.
 *
 * RenderCore uses the documented gamma-2.0 approximation for UNORM input:
 * square RGB before filtering and square-root the result for output.
 */
uniform sampler2D InSampler;
uniform float SharpnessGain;
out vec4 fragColor;

vec3 loadLinearApprox(ivec2 p, ivec2 size) {
    vec3 encoded = texelFetch(InSampler, clamp(p, ivec2(0), size - 1), 0).rgb;
    return encoded * encoded;
}

void main() {
    ivec2 size = textureSize(InSampler, 0);
    ivec2 p = ivec2(gl_FragCoord.xy);

    // The low-cost CAS sharpen-only kernel uses the cross-shaped 5-tap neighborhood.
    vec3 b = loadLinearApprox(p + ivec2(0, -1), size);
    vec3 d = loadLinearApprox(p + ivec2(-1, 0), size);
    vec4 centerEncoded = texelFetch(InSampler, clamp(p, ivec2(0), size - 1), 0);
    vec3 e = centerEncoded.rgb * centerEncoded.rgb;
    vec3 f = loadLinearApprox(p + ivec2(1, 0), size);
    vec3 h = loadLinearApprox(p + ivec2(0, 1), size);

    vec3 mn = min(min(d, e), min(f, min(b, h)));
    vec3 mx = max(max(d, e), max(f, max(b, h)));
    vec3 amplitude = clamp(min(mn, vec3(1.0) - mx) / max(mx, vec3(1.0e-6)), 0.0, 1.0);
    amplitude = sqrt(amplitude);

    float gain = clamp(SharpnessGain, 0.0, 1.0);
    float peak = -mix(0.125, 0.2, gain) * gain;
    vec3 lobe = amplitude * peak;

    // Green-channel coefficient is the faster CAS quality path; output remains per-channel RGB.
    float weight = 1.0 / max(1.0 + 4.0 * lobe.g, 1.0e-5);
    vec3 filteredLinear = (b * lobe.g + d * lobe.g + f * lobe.g + h * lobe.g + e) * weight;
    vec3 filtered = sqrt(clamp(filteredLinear, 0.0, 1.0));
    fragColor = vec4(filtered, centerEncoded.a);
}
