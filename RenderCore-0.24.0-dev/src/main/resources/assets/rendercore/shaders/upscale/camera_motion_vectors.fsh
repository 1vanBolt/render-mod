#version 330 core

uniform sampler2D CurrentDepth;
uniform mat4 InverseCurrentViewProjection;
uniform mat4 PreviousViewProjection;

// RG = previousUV - currentUV, B = expected previous depth, A = validity.
out vec4 fragColor;

bool finiteFloat(float value) {
    return !isnan(value) && !isinf(value);
}

bool finiteVec4(vec4 value) {
    return all(not(isnan(value))) && all(not(isinf(value)));
}

void main() {
    ivec2 size = textureSize(CurrentDepth, 0);
    ivec2 pixel = clamp(ivec2(gl_FragCoord.xy), ivec2(0), size - 1);
    vec2 currentUv = (vec2(pixel) + vec2(0.5)) / vec2(size);
    float currentDepth = texelFetch(CurrentDepth, pixel, 0).r;
    if (!finiteFloat(currentDepth)) {
        fragColor = vec4(0.0);
        return;
    }

    // Sky/far plane and near-plane anomalies cannot provide a reliable world position.
    if (currentDepth <= 0.000001 || currentDepth >= 0.999999) {
        fragColor = vec4(0.0);
        return;
    }

    vec4 currentClip = vec4(currentUv * 2.0 - 1.0, currentDepth * 2.0 - 1.0, 1.0);
    vec4 worldPosition = InverseCurrentViewProjection * currentClip;
    if (!finiteVec4(worldPosition) || abs(worldPosition.w) < 1.0e-7) {
        fragColor = vec4(0.0);
        return;
    }
    worldPosition /= worldPosition.w;

    vec4 previousClip = PreviousViewProjection * worldPosition;
    if (!finiteVec4(previousClip) || previousClip.w <= 1.0e-7) {
        fragColor = vec4(0.0);
        return;
    }

    vec3 previousNdc = previousClip.xyz / previousClip.w;
    vec2 previousUv = previousNdc.xy * 0.5 + 0.5;
    float expectedPreviousDepth = previousNdc.z * 0.5 + 0.5;
    if (!finiteVec4(vec4(previousUv, expectedPreviousDepth, 1.0)) || any(lessThan(previousUv, vec2(0.0))) || any(greaterThan(previousUv, vec2(1.0)))
            || expectedPreviousDepth < 0.0 || expectedPreviousDepth > 1.0) {
        fragColor = vec4(0.0);
        return;
    }

    fragColor = vec4(previousUv - currentUv, expectedPreviousDepth, 1.0);
}
