#version 330 core

uniform sampler2D CurrentColor;
uniform sampler2D PreviousColor;
uniform sampler2D CameraMotionVectors;
uniform int BlockScale;

// Quarter-resolution, camera-seeded local block matching.
// Output RG = previousUV - currentUV, B = forward match confidence, A = forward/backward consistency.
// This is an image-space estimate, not engine-authored object motion data.
out vec4 fragColor;

const int SEARCH_RADIUS = 4;
const int SEARCH_STEP = 2;

bool finiteFloat(float value) {
    return !isnan(value) && !isinf(value);
}

bool finiteVec4(vec4 value) {
    return all(not(isnan(value))) && all(not(isinf(value)));
}

float luminanceAt(sampler2D image, ivec2 pixel, ivec2 size) {
    vec3 color = texelFetch(image, clamp(pixel, ivec2(0), size - 1), 0).rgb;
    return dot(color, vec3(0.2126, 0.7152, 0.0722));
}

float crossPatchCost(ivec2 aPixel, sampler2D aImage,
                     ivec2 bPixel, sampler2D bImage, ivec2 size) {
    float a0 = luminanceAt(aImage, aPixel, size);
    float a1 = luminanceAt(aImage, aPixel + ivec2(2, 0), size);
    float a2 = luminanceAt(aImage, aPixel + ivec2(-2, 0), size);
    float a3 = luminanceAt(aImage, aPixel + ivec2(0, 2), size);
    float a4 = luminanceAt(aImage, aPixel + ivec2(0, -2), size);
    float b0 = luminanceAt(bImage, bPixel, size);
    float b1 = luminanceAt(bImage, bPixel + ivec2(2, 0), size);
    float b2 = luminanceAt(bImage, bPixel + ivec2(-2, 0), size);
    float b3 = luminanceAt(bImage, bPixel + ivec2(0, 2), size);
    float b4 = luminanceAt(bImage, bPixel + ivec2(0, -2), size);
    return (abs(a0 - b0) + abs(a1 - b1) + abs(a2 - b2)
            + abs(a3 - b3) + abs(a4 - b4)) * 0.2;
}

void main() {
    ivec2 inputSize = textureSize(CurrentColor, 0);
    ivec2 currentPixel = min(ivec2(gl_FragCoord.xy) * BlockScale + ivec2(BlockScale / 2), inputSize - 1);
    vec4 cameraMotion = texelFetch(CameraMotionVectors, currentPixel, 0);
    if (!finiteVec4(cameraMotion) || cameraMotion.a < 0.5) {
        fragColor = vec4(0.0);
        return;
    }

    vec2 cameraPreviousPixel = vec2(currentPixel) + cameraMotion.xy * vec2(inputSize);
    ivec2 basePreviousPixel = ivec2(floor(cameraPreviousPixel + vec2(0.5)));

    // Five-point cross patch: enough local texture to disambiguate a match without
    // the cost of a full 5x5 SAD block for every search candidate.
    float c0 = luminanceAt(CurrentColor, currentPixel, inputSize);
    float c1 = luminanceAt(CurrentColor, currentPixel + ivec2(2, 0), inputSize);
    float c2 = luminanceAt(CurrentColor, currentPixel + ivec2(-2, 0), inputSize);
    float c3 = luminanceAt(CurrentColor, currentPixel + ivec2(0, 2), inputSize);
    float c4 = luminanceAt(CurrentColor, currentPixel + ivec2(0, -2), inputSize);
    if (!finiteFloat(c0) || !finiteFloat(c1) || !finiteFloat(c2)
            || !finiteFloat(c3) || !finiteFloat(c4)) {
        fragColor = vec4(0.0);
        return;
    }

    float bestCost = 1.0e6;
    float secondCost = 1.0e6;
    ivec2 bestOffset = ivec2(0);

    for (int y = -SEARCH_RADIUS; y <= SEARCH_RADIUS; ++y) {
        for (int x = -SEARCH_RADIUS; x <= SEARCH_RADIUS; ++x) {
            ivec2 offset = ivec2(x, y) * SEARCH_STEP;
            ivec2 candidate = basePreviousPixel + offset;
            if (candidate.x < 2 || candidate.y < 2
                    || candidate.x >= inputSize.x - 2 || candidate.y >= inputSize.y - 2) {
                continue;
            }

            float p0 = luminanceAt(PreviousColor, candidate, inputSize);
            float p1 = luminanceAt(PreviousColor, candidate + ivec2(2, 0), inputSize);
            float p2 = luminanceAt(PreviousColor, candidate + ivec2(-2, 0), inputSize);
            float p3 = luminanceAt(PreviousColor, candidate + ivec2(0, 2), inputSize);
            float p4 = luminanceAt(PreviousColor, candidate + ivec2(0, -2), inputSize);
            if (!finiteFloat(p0) || !finiteFloat(p1) || !finiteFloat(p2)
                    || !finiteFloat(p3) || !finiteFloat(p4)) continue;
            float cost = (abs(c0 - p0) + abs(c1 - p1) + abs(c2 - p2)
                    + abs(c3 - p3) + abs(c4 - p4)) * 0.2;
            if (!finiteFloat(cost)) continue;

            if (cost < bestCost) {
                secondCost = bestCost;
                bestCost = cost;
                bestOffset = offset;
            } else if (cost < secondCost) {
                secondCost = cost;
            }
        }
    }

    if (bestCost > 1.0e5 || secondCost > 1.0e5) {
        fragColor = vec4(0.0);
        return;
    }

    float matchQuality = 1.0 - smoothstep(0.045, 0.20, bestCost);
    float uniqueness = clamp((secondCost - bestCost) / max(secondCost, 0.025), 0.0, 1.0);
    float uniquenessQuality = smoothstep(0.08, 0.38, uniqueness);
    float confidence = matchQuality * uniquenessQuality;

    // Validate the selected current->previous match in the reverse direction.
    // Search only a tight 3x3 neighbourhood around the original current pixel;
    // the forward candidate must map back to this same location.
    ivec2 bestPreviousPixel = basePreviousPixel + bestOffset;
    float reverseBestCost = 1.0e6;
    float reverseSecondCost = 1.0e6;
    ivec2 reverseBestOffset = ivec2(0);
    for (int ry = -1; ry <= 1; ++ry) {
        for (int rx = -1; rx <= 1; ++rx) {
            ivec2 reverseOffset = ivec2(rx, ry);
            ivec2 reverseCandidate = currentPixel + reverseOffset;
            if (reverseCandidate.x < 2 || reverseCandidate.y < 2
                    || reverseCandidate.x >= inputSize.x - 2 || reverseCandidate.y >= inputSize.y - 2) {
                continue;
            }
            float reverseCost = crossPatchCost(bestPreviousPixel, PreviousColor,
                    reverseCandidate, CurrentColor, inputSize);
            if (!finiteFloat(reverseCost)) continue;
            if (reverseCost < reverseBestCost) {
                reverseSecondCost = reverseBestCost;
                reverseBestCost = reverseCost;
                reverseBestOffset = reverseOffset;
            } else if (reverseCost < reverseSecondCost) {
                reverseSecondCost = reverseCost;
            }
        }
    }

    float reverseMatchQuality = 1.0 - smoothstep(0.045, 0.20, reverseBestCost);
    float reverseUniqueness = clamp((reverseSecondCost - reverseBestCost)
            / max(reverseSecondCost, 0.025), 0.0, 1.0);
    float reverseUniquenessQuality = smoothstep(0.04, 0.28, reverseUniqueness);
    float roundTripError = length(vec2(reverseBestOffset));
    float positionalConsistency = 1.0 - smoothstep(0.75, 1.75, roundTripError);
    float consistency = reverseMatchQuality * reverseUniquenessQuality * positionalConsistency;

    // Flat surfaces, repeated patterns, and non-reciprocal matches fall back to camera vectors.
    if (confidence < 0.22 || consistency < 0.22) {
        fragColor = vec4(0.0, 0.0, confidence, consistency);
        return;
    }

    vec2 previousPixel = vec2(bestPreviousPixel);
    vec2 motionUv = (previousPixel - vec2(currentPixel)) / vec2(inputSize);
    fragColor = vec4(motionUv, confidence, consistency);
}
