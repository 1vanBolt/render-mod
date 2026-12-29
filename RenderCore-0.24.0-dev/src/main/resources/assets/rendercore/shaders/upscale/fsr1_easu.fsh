#version 420 core
/*
 * AMD FidelityFX Super Resolution 1 - EASU spatial upscaling pass.
 * GLSL adaptation of the published EASU algorithm.
 * Copyright (c) 2021 Advanced Micro Devices, Inc. All rights reserved.
 * Licensed under the MIT License; see THIRD_PARTY_LICENSES/AMD-FSR1-MIT.txt.
 */
uniform sampler2D InSampler;
uniform vec2 ScreenSize;
out vec4 fragColor;

float sat1(float x) { return clamp(x, 0.0, 1.0); }
float loRcp(float x) { return 1.0 / max(abs(x), 1.0e-20); }
float loRsq(float x) { return inversesqrt(max(x, 1.0e-20)); }
float medRcp(float x) { return 1.0 / max(abs(x), 1.0e-20); }
float max3(float a, float b, float c) { return max(max(a, b), c); }
float min3(float a, float b, float c) { return min(min(a, b), c); }
vec3 min3(vec3 a, vec3 b, vec3 c) { return min(min(a, b), c); }
vec3 max3(vec3 a, vec3 b, vec3 c) { return max(max(a, b), c); }

void easuTap(inout vec3 accumColor, inout float accumWeight,
             vec2 offset, vec2 direction, vec2 length2,
             float lobe, float clipPoint, vec3 color) {
    vec2 v;
    v.x = offset.x * direction.x + offset.y * direction.y;
    v.y = offset.x * (-direction.y) + offset.y * direction.x;
    v *= length2;
    float d2 = min(dot(v, v), clipPoint);
    float wB = 0.4 * d2 - 1.0;
    float wA = lobe * d2 - 1.0;
    wB *= wB;
    wA *= wA;
    wB = (25.0 / 16.0) * wB - (9.0 / 16.0);
    float w = wB * wA;
    accumColor += color * w;
    accumWeight += w;
}

void easuSet(inout vec2 direction, inout float edgeLength, vec2 pp,
             bool topLeft, bool topRight, bool bottomLeft, bool bottomRight,
             float a, float b, float c, float d, float e) {
    float w = 0.0;
    if (topLeft)     w = (1.0 - pp.x) * (1.0 - pp.y);
    if (topRight)    w =          pp.x  * (1.0 - pp.y);
    if (bottomLeft)  w = (1.0 - pp.x) *          pp.y;
    if (bottomRight) w =          pp.x  *          pp.y;

    float dc = d - c;
    float cb = c - b;
    float lenX = max(abs(dc), abs(cb));
    lenX = loRcp(lenX);
    float dirX = d - b;
    direction.x += dirX * w;
    lenX = sat1(abs(dirX) * lenX);
    lenX *= lenX;
    edgeLength += lenX * w;

    float ec = e - c;
    float ca = c - a;
    float lenY = max(abs(ec), abs(ca));
    lenY = loRcp(lenY);
    float dirY = e - a;
    direction.y += dirY * w;
    lenY = sat1(abs(dirY) * lenY);
    lenY *= lenY;
    edgeLength += lenY * w;
}

void main() {
    ivec2 outputPixel = ivec2(gl_FragCoord.xy);
    vec2 inputSize = vec2(textureSize(InSampler, 0));
    vec2 scale = inputSize / ScreenSize;
    vec2 pp = vec2(outputPixel) * scale + (0.5 * scale - 0.5);
    vec2 fp = floor(pp);
    pp -= fp;

    vec2 invInput = 1.0 / inputSize;
    vec2 p0 = fp * invInput + vec2(invInput.x, -invInput.y);
    vec2 p1 = p0 + vec2(-invInput.x, 2.0 * invInput.y);
    vec2 p2 = p0 + vec2( invInput.x, 2.0 * invInput.y);
    vec2 p3 = p0 + vec2(0.0, 4.0 * invInput.y);

    vec4 bcR = textureGather(InSampler, p0, 0);
    vec4 bcG = textureGather(InSampler, p0, 1);
    vec4 bcB = textureGather(InSampler, p0, 2);
    vec4 ijfeR = textureGather(InSampler, p1, 0);
    vec4 ijfeG = textureGather(InSampler, p1, 1);
    vec4 ijfeB = textureGather(InSampler, p1, 2);
    vec4 klhgR = textureGather(InSampler, p2, 0);
    vec4 klhgG = textureGather(InSampler, p2, 1);
    vec4 klhgB = textureGather(InSampler, p2, 2);
    vec4 zzonR = textureGather(InSampler, p3, 0);
    vec4 zzonG = textureGather(InSampler, p3, 1);
    vec4 zzonB = textureGather(InSampler, p3, 2);

    vec4 bcL = bcB * 0.5 + (bcR * 0.5 + bcG);
    vec4 ijL = ijfeB * 0.5 + (ijfeR * 0.5 + ijfeG);
    vec4 klL = klhgB * 0.5 + (klhgR * 0.5 + klhgG);
    vec4 zzL = zzonB * 0.5 + (zzonR * 0.5 + zzonG);

    float bL = bcL.x;
    float cL = bcL.y;
    float iL = ijL.x;
    float jL = ijL.y;
    float fL = ijL.z;
    float eL = ijL.w;
    float kL = klL.x;
    float lL = klL.y;
    float hL = klL.z;
    float gL = klL.w;
    float oL = zzL.z;
    float nL = zzL.w;

    vec2 direction = vec2(0.0);
    float edgeLength = 0.0;
    easuSet(direction, edgeLength, pp, true,  false, false, false, bL,eL,fL,gL,jL);
    easuSet(direction, edgeLength, pp, false, true,  false, false, cL,fL,gL,hL,kL);
    easuSet(direction, edgeLength, pp, false, false, true,  false, fL,iL,jL,kL,nL);
    easuSet(direction, edgeLength, pp, false, false, false, true,  gL,jL,kL,lL,oL);

    float directionLength2 = dot(direction, direction);
    bool zeroDirection = directionLength2 < (1.0 / 32768.0);
    float invDirectionLength = zeroDirection ? 1.0 : loRsq(directionLength2);
    direction = (zeroDirection ? vec2(1.0, 0.0) : direction) * invDirectionLength;

    edgeLength = edgeLength * 0.5;
    edgeLength *= edgeLength;
    float stretch = dot(direction, direction) / max(max(abs(direction.x), abs(direction.y)), 1.0e-6);
    vec2 length2 = vec2(1.0 + (stretch - 1.0) * edgeLength, 1.0 - 0.5 * edgeLength);
    float lobe = 0.5 + ((0.25 - 0.04) - 0.5) * edgeLength;
    float clipPoint = loRcp(lobe);

    vec3 min4 = min3(vec3(ijfeR.z,ijfeG.z,ijfeB.z),
                     vec3(klhgR.w,klhgG.w,klhgB.w),
                     vec3(ijfeR.y,ijfeG.y,ijfeB.y));
    vec3 max4 = max3(vec3(ijfeR.z,ijfeG.z,ijfeB.z),
                     vec3(klhgR.w,klhgG.w,klhgB.w),
                     vec3(ijfeR.y,ijfeG.y,ijfeB.y));
    min4 = min(min4, vec3(klhgR.x,klhgG.x,klhgB.x));
    max4 = max(max4, vec3(klhgR.x,klhgG.x,klhgB.x));

    vec3 accumColor = vec3(0.0);
    float accumWeight = 0.0;
    easuTap(accumColor,accumWeight,vec2( 0.0,-1.0)-pp,direction,length2,lobe,clipPoint,vec3(bcR.x,bcG.x,bcB.x));
    easuTap(accumColor,accumWeight,vec2( 1.0,-1.0)-pp,direction,length2,lobe,clipPoint,vec3(bcR.y,bcG.y,bcB.y));
    easuTap(accumColor,accumWeight,vec2(-1.0, 1.0)-pp,direction,length2,lobe,clipPoint,vec3(ijfeR.x,ijfeG.x,ijfeB.x));
    easuTap(accumColor,accumWeight,vec2( 0.0, 1.0)-pp,direction,length2,lobe,clipPoint,vec3(ijfeR.y,ijfeG.y,ijfeB.y));
    easuTap(accumColor,accumWeight,vec2( 0.0, 0.0)-pp,direction,length2,lobe,clipPoint,vec3(ijfeR.z,ijfeG.z,ijfeB.z));
    easuTap(accumColor,accumWeight,vec2(-1.0, 0.0)-pp,direction,length2,lobe,clipPoint,vec3(ijfeR.w,ijfeG.w,ijfeB.w));
    easuTap(accumColor,accumWeight,vec2( 1.0, 1.0)-pp,direction,length2,lobe,clipPoint,vec3(klhgR.x,klhgG.x,klhgB.x));
    easuTap(accumColor,accumWeight,vec2( 2.0, 1.0)-pp,direction,length2,lobe,clipPoint,vec3(klhgR.y,klhgG.y,klhgB.y));
    easuTap(accumColor,accumWeight,vec2( 2.0, 0.0)-pp,direction,length2,lobe,clipPoint,vec3(klhgR.z,klhgG.z,klhgB.z));
    easuTap(accumColor,accumWeight,vec2( 1.0, 0.0)-pp,direction,length2,lobe,clipPoint,vec3(klhgR.w,klhgG.w,klhgB.w));
    easuTap(accumColor,accumWeight,vec2( 1.0, 2.0)-pp,direction,length2,lobe,clipPoint,vec3(zzonR.z,zzonG.z,zzonB.z));
    easuTap(accumColor,accumWeight,vec2( 0.0, 2.0)-pp,direction,length2,lobe,clipPoint,vec3(zzonR.w,zzonG.w,zzonB.w));

    vec3 color = clamp(accumColor / max(abs(accumWeight), 1.0e-6), min4, max4);
    fragColor = vec4(color, 1.0);
}
