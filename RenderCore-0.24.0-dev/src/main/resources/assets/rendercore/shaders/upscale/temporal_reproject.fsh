#version 330 core

uniform sampler2D CurrentColor;
uniform sampler2D CurrentDepth;
uniform sampler2D PreviousColor;
uniform sampler2D PreviousDepth;
uniform sampler2D MotionVectors;
uniform sampler2D OpticalFlowVectors;
uniform vec2 OutputSize;
uniform int MotionVectorDebugMode;
uniform float HistoryWeight;
uniform float DepthRejectThreshold;
uniform int StabilityGuardEnabled;
uniform float MotionRejectStartPixels;
uniform float MotionRejectEndPixels;
uniform float ColorRejectStart;
uniform float ColorRejectEnd;
uniform int HistoryValid;
uniform int UseOpticalFlowVectors;
uniform int OpticalFlowBlockScale;

out vec4 fragColor;

bool finiteFloat(float value) {
    return !isnan(value) && !isinf(value);
}

bool finiteVec3(vec3 value) {
    return all(not(isnan(value))) && all(not(isinf(value)));
}

bool finiteVec4(vec4 value) {
    return all(not(isnan(value))) && all(not(isinf(value)));
}

vec3 currentNeighborhoodMin(ivec2 center, ivec2 size) {
    vec3 result = vec3(1.0e20);
    for (int y = -1; y <= 1; ++y) {
        for (int x = -1; x <= 1; ++x) {
            ivec2 p = clamp(center + ivec2(x, y), ivec2(0), size - 1);
            vec3 sampleColor = texelFetch(CurrentColor, p, 0).rgb;
            if (finiteVec3(sampleColor)) result = min(result, sampleColor);
        }
    }
    return result;
}

vec3 currentNeighborhoodMax(ivec2 center, ivec2 size) {
    vec3 result = vec3(-1.0e20);
    for (int y = -1; y <= 1; ++y) {
        for (int x = -1; x <= 1; ++x) {
            ivec2 p = clamp(center + ivec2(x, y), ivec2(0), size - 1);
            vec3 sampleColor = texelFetch(CurrentColor, p, 0).rgb;
            if (finiteVec3(sampleColor)) result = max(result, sampleColor);
        }
    }
    return result;
}

vec3 confidenceHeat(float confidence) {
    float c = clamp(confidence, 0.0, 1.0);
    vec3 low = vec3(0.035, 0.025, 0.055);
    vec3 mid = vec3(0.02, 0.48, 0.90);
    vec3 high = vec3(1.0, 0.28, 0.025);
    return c < 0.55
            ? mix(low, mid, smoothstep(0.0, 0.55, c))
            : mix(mid, high, smoothstep(0.55, 1.0, c));
}

void main() {
    vec2 uv = gl_FragCoord.xy / OutputSize;
    vec4 current = texture(CurrentColor, uv);
    if (!finiteVec4(current)) {
        fragColor = vec4(0.0);
        return;
    }
    ivec2 inputSize = textureSize(CurrentDepth, 0);
    ivec2 currentPixel = clamp(ivec2(uv * vec2(inputSize)), ivec2(0), inputSize - 1);
    float currentDepth = texelFetch(CurrentDepth, currentPixel, 0).r;
    vec4 cameraMotion = texelFetch(MotionVectors, currentPixel, 0);
    // Never let undefined depth/vector values reach reprojection arithmetic.
    if (!finiteFloat(currentDepth) || !finiteVec4(cameraMotion)) {
        fragColor = current;
        return;
    }

    vec4 flowMotion = vec4(0.0);
    bool flowValid = false;
    if (UseOpticalFlowVectors != 0) {
        ivec2 flowSize = textureSize(OpticalFlowVectors, 0);
        ivec2 flowPixel = clamp(currentPixel / max(OpticalFlowBlockScale, 1), ivec2(0), flowSize - 1);
        flowMotion = texelFetch(OpticalFlowVectors, flowPixel, 0);
        flowValid = finiteVec4(flowMotion) && flowMotion.z >= 0.22 && flowMotion.w >= 0.22;
    }

    float flowConfidence = flowValid ? min(clamp(flowMotion.z, 0.0, 1.0), clamp(flowMotion.w, 0.0, 1.0)) : 0.0;
    float flowDeltaPixels = flowValid ? length((flowMotion.xy - cameraMotion.xy) * vec2(inputSize)) : 0.0;
    bool dynamicFlowSelected = flowValid && flowDeltaPixels >= 1.25;

    vec4 motion = cameraMotion;
    if (dynamicFlowSelected) {
        // alpha=2 marks an image-space object-motion estimate. Such vectors do not
        // carry a camera-projected previous depth, so confidence replaces depth rejection.
        motion = vec4(flowMotion.xy, flowConfidence, 2.0);
    }
    float motionPixels = length(motion.xy * vec2(inputSize));

    if (MotionVectorDebugMode != 0) {
        if (MotionVectorDebugMode == 3) {
            if (!flowValid) {
                fragColor = vec4(0.45, 0.03, 0.45, 1.0);
                return;
            }
            vec2 direction = normalize(flowMotion.xy * OutputSize + vec2(1.0e-5));
            fragColor = vec4(direction * 0.5 + 0.5, flowConfidence, 1.0);
            return;
        }
        if (MotionVectorDebugMode == 4) {
            fragColor = vec4(confidenceHeat(flowConfidence), 1.0);
            return;
        }
        if (MotionVectorDebugMode == 5) {
            float consistency = UseOpticalFlowVectors != 0 ? clamp(flowMotion.w, 0.0, 1.0) : 0.0;
            vec3 c = mix(vec3(0.72, 0.035, 0.025), vec3(0.035, 0.72, 0.18), consistency);
            fragColor = vec4(c, 1.0);
            return;
        }
        if (motion.a < 0.5) {
            fragColor = vec4(1.0, 0.0, 1.0, 1.0);
            return;
        }
        if (MotionVectorDebugMode == 1) {
            vec2 direction = motionPixels > 0.001 ? normalize(motion.xy * OutputSize) : vec2(0.0);
            vec3 directionColor = vec3(direction * 0.5 + 0.5, dynamicFlowSelected ? flowConfidence : 0.0);
            if (motionPixels < 0.05) directionColor = vec3(0.08, 0.08, 0.08);
            fragColor = vec4(directionColor, 1.0);
            return;
        }
        float magnitude = clamp(motionPixels / 32.0, 0.0, 1.0);
        fragColor = vec4(confidenceHeat(magnitude), 1.0);
        return;
    }

    // Diagnostic vector views are useful even when temporal history is invalid
    // (for example during sprint/FOV projection changes). Only the history blend
    // below is gated by HistoryValid.
    if (HistoryValid == 0) {
        fragColor = current;
        return;
    }

    if (currentDepth >= 0.999999 || currentDepth <= 0.000001 || motion.a < 0.5) {
        fragColor = current;
        return;
    }
    vec2 previousUv = uv + motion.xy;
    if (any(lessThan(previousUv, vec2(0.0))) || any(greaterThan(previousUv, vec2(1.0)))) {
        fragColor = current;
        return;
    }

    float depthConfidence = 1.0;
    if (!dynamicFlowSelected) {
        float expectedPreviousDepth = motion.z;
        if (!finiteFloat(expectedPreviousDepth)
                || expectedPreviousDepth < 0.0 || expectedPreviousDepth > 1.0) {
            fragColor = current;
            return;
        }
        ivec2 previousPixel = clamp(ivec2(previousUv * vec2(inputSize)), ivec2(0), inputSize - 1);
        float observedPreviousDepth = texelFetch(PreviousDepth, previousPixel, 0).r;
        if (!finiteFloat(observedPreviousDepth)) {
            fragColor = current;
            return;
        }
        float depthDelta = abs(observedPreviousDepth - expectedPreviousDepth);
        float threshold = max(DepthRejectThreshold, 1.0e-6);
        if (depthDelta > threshold) {
            fragColor = current;
            return;
        }
        depthConfidence = 1.0 - smoothstep(threshold * 0.35, threshold, depthDelta);
    } else {
        depthConfidence = flowConfidence;
    }

    vec3 sampledHistory = texture(PreviousColor, previousUv).rgb;
    if (!finiteVec3(sampledHistory)) {
        fragColor = current;
        return;
    }
    vec3 neighborhoodMin = currentNeighborhoodMin(currentPixel, inputSize);
    vec3 neighborhoodMax = currentNeighborhoodMax(currentPixel, inputSize);
    vec3 history = clamp(sampledHistory, neighborhoodMin - vec3(0.015), neighborhoodMax + vec3(0.015));

    float motionConfidence = 1.0;
    float colorConfidence = 1.0;
    if (StabilityGuardEnabled != 0) {
        motionConfidence = 1.0 - smoothstep(MotionRejectStartPixels, MotionRejectEndPixels, motionPixels);
        float currentLuma = dot(current.rgb, vec3(0.2126, 0.7152, 0.0722));
        float historyLuma = dot(history, vec3(0.2126, 0.7152, 0.0722));
        float lumaDelta = abs(historyLuma - currentLuma);
        colorConfidence = 1.0 - smoothstep(ColorRejectStart, ColorRejectEnd, lumaDelta);
    }

    float blendWeight = clamp(HistoryWeight, 0.0, 0.95)
            * depthConfidence * motionConfidence * colorConfidence;
    fragColor = vec4(mix(current.rgb, history, blendWeight), current.a);
}
