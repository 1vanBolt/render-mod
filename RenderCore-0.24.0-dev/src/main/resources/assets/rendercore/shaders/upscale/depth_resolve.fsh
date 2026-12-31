#version 330 core

uniform sampler2D SourceDepth;
uniform ivec2 SourceSize;
uniform ivec2 OutputSize;

void main() {
    ivec2 outputPixel = ivec2(gl_FragCoord.xy);
    vec2 sourcePosition = (vec2(outputPixel) + vec2(0.5)) * vec2(SourceSize) / vec2(OutputSize);
    ivec2 sourcePixel = clamp(ivec2(floor(sourcePosition)), ivec2(0), SourceSize - ivec2(1));
    gl_FragDepth = texelFetch(SourceDepth, sourcePixel, 0).r;
}
