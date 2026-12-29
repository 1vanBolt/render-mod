#version 330 core
/*
 * AMD FidelityFX Super Resolution 1 - RCAS sharpening pass.
 * GLSL adaptation of the published RCAS algorithm.
 * Copyright (c) 2021 Advanced Micro Devices, Inc. All rights reserved.
 * Licensed under the MIT License; see THIRD_PARTY_LICENSES/AMD-FSR1-MIT.txt.
 */
uniform sampler2D InSampler;
uniform float SharpnessGain;
uniform float DenoiseStrength;
out vec4 fragColor;

const float FSR_RCAS_LIMIT = 0.25 - (1.0 / 16.0);

float safeRcp(float x) {
    return abs(x) < 1.0e-6 ? 0.0 : 1.0 / x;
}
float safeSignedDenom(float x) {
    if (abs(x) >= 1.0e-6) return x;
    return x < 0.0 ? -1.0e-6 : 1.0e-6;
}
float max3(float a, float b, float c) { return max(max(a, b), c); }
float min3(float a, float b, float c) { return min(min(a, b), c); }

vec3 loadRgb(ivec2 p) {
    ivec2 size = textureSize(InSampler, 0);
    return texelFetch(InSampler, clamp(p, ivec2(0), size - 1), 0).rgb;
}

void main() {
    ivec2 p = ivec2(gl_FragCoord.xy);
    vec3 b = loadRgb(p + ivec2(0,-1));
    vec3 d = loadRgb(p + ivec2(-1,0));
    vec4 centreSample = texelFetch(InSampler, clamp(p, ivec2(0), textureSize(InSampler, 0)-1), 0);
    vec3 e = centreSample.rgb;
    vec3 f = loadRgb(p + ivec2(1,0));
    vec3 h = loadRgb(p + ivec2(0,1));

    float bL = b.b*0.5 + (b.r*0.5 + b.g);
    float dL = d.b*0.5 + (d.r*0.5 + d.g);
    float eL = e.b*0.5 + (e.r*0.5 + e.g);
    float fL = f.b*0.5 + (f.r*0.5 + f.g);
    float hL = h.b*0.5 + (h.r*0.5 + h.g);

    float lumaRange = max3(max3(bL,dL,eL),fL,hL) - min3(min3(bL,dL,eL),fL,hL);
    float noiseMetric = clamp(abs(0.25*bL + 0.25*dL + 0.25*fL + 0.25*hL - eL)
                              * safeRcp(lumaRange), 0.0, 1.0);
    float denoise = clamp(DenoiseStrength, 0.0, 1.0);
    float noise = 1.0 - 0.5 * noiseMetric * denoise;

    vec3 mn4 = min(min(b,d), min(f,h));
    vec3 mx4 = max(max(b,d), max(f,h));

    vec3 hitMin = min(mn4,e) / max(4.0*mx4, vec3(1.0e-6));
    vec3 hitMax = (vec3(1.0)-max(mx4,e)) / vec3(
        safeSignedDenom(4.0*mn4.r-4.0),
        safeSignedDenom(4.0*mn4.g-4.0),
        safeSignedDenom(4.0*mn4.b-4.0));

    vec3 lobeRgb = max(-hitMin, hitMax);
    float lobe = max(-FSR_RCAS_LIMIT, min(max(lobeRgb.r,max(lobeRgb.g,lobeRgb.b)), 0.0));
    lobe *= clamp(SharpnessGain, 0.0, 1.0);
    lobe *= noise;

    float resolve = safeRcp(4.0*lobe + 1.0);
    vec3 result = (lobe*b + lobe*d + lobe*f + lobe*h + e) * resolve;
    fragColor = vec4(clamp(result, 0.0, 1.0), centreSample.a);
}
