#version 330 core
uniform sampler2D InSampler;
uniform vec2 ScreenSize;
uniform int FilterMode; // 0=nearest, 1=Catmull-Rom bicubic, 2=Lanczos2, 3=bilinear
out vec4 fragColor;

const float PI = 3.14159265358979323846;

float cubicWeight(float x) {
    x = abs(x);
    if (x < 1.0) return 1.5*x*x*x - 2.5*x*x + 1.0;
    if (x < 2.0) return -0.5*x*x*x + 2.5*x*x - 4.0*x + 2.0;
    return 0.0;
}

float sinc(float x) {
    if (abs(x) < 1.0e-5) return 1.0;
    float p = PI * x;
    return sin(p) / p;
}

float lanczos2Weight(float x) {
    x = abs(x);
    return x < 2.0 ? sinc(x) * sinc(x * 0.5) : 0.0;
}

void main() {
    ivec2 size = textureSize(InSampler, 0);
    vec2 uv = gl_FragCoord.xy / ScreenSize;
    vec2 sourcePos = uv * vec2(size) - 0.5;

    if (FilterMode == 0) {
        ivec2 p = clamp(ivec2(floor(sourcePos + 0.5)), ivec2(0), size - 1);
        fragColor = texelFetch(InSampler, p, 0);
        return;
    }

    if (FilterMode == 3) {
        ivec2 base = ivec2(floor(sourcePos));
        vec2 f = fract(sourcePos);
        vec3 c00 = texelFetch(InSampler, clamp(base, ivec2(0), size - 1), 0).rgb;
        vec3 c10 = texelFetch(InSampler, clamp(base + ivec2(1, 0), ivec2(0), size - 1), 0).rgb;
        vec3 c01 = texelFetch(InSampler, clamp(base + ivec2(0, 1), ivec2(0), size - 1), 0).rgb;
        vec3 c11 = texelFetch(InSampler, clamp(base + ivec2(1, 1), ivec2(0), size - 1), 0).rgb;
        vec3 color = mix(mix(c00, c10, f.x), mix(c01, c11, f.x), f.y);
        fragColor = vec4(color, 1.0);
        return;
    }

    ivec2 base = ivec2(floor(sourcePos));
    vec2 f = fract(sourcePos);
    vec3 sum = vec3(0.0);
    float total = 0.0;

    for (int y = -1; y <= 2; ++y) {
        float wy = FilterMode == 1 ? cubicWeight(float(y) - f.y)
                                   : lanczos2Weight(float(y) - f.y);
        for (int x = -1; x <= 2; ++x) {
            float wx = FilterMode == 1 ? cubicWeight(float(x) - f.x)
                                       : lanczos2Weight(float(x) - f.x);
            float w = wx * wy;
            ivec2 p = clamp(base + ivec2(x, y), ivec2(0), size - 1);
            sum += texelFetch(InSampler, p, 0).rgb * w;
            total += w;
        }
    }

    vec3 color = sum / max(total, 1.0e-6);
    fragColor = vec4(clamp(color, 0.0, 1.0), 1.0);
}
