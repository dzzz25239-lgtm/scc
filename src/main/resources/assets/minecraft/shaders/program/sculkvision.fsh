#version 150

uniform sampler2D DiffuseSampler;
uniform sampler2D DiffuseDepthSampler;
uniform vec2 InSize;

in vec2 texCoord;
out vec4 fragColor;

// Настройки: меньше порог = больше линий
const float DEPTH_THRESHOLD = 0.06;
const float COLOR_THRESHOLD = 0.60;
const float FADE_START = 6.0;
const float FADE_END = 48.0;

const float NEAR = 0.05;
const float FAR = 512.0;

float linearize(float d) {
    return (2.0 * NEAR * FAR) / (FAR + NEAR - (d * 2.0 - 1.0) * (FAR - NEAR));
}

float inv(vec2 uv) {
    return 1.0 / linearize(texture(DiffuseDepthSampler, uv).r);
}

float lum(vec2 uv) {
    return dot(texture(DiffuseSampler, uv).rgb, vec3(0.299, 0.587, 0.114));
}

bool isMobColor(vec3 c) {
    return distance(c, vec3(0.251, 0.816, 1.0)) < 0.15
        || distance(c, vec3(1.0, 0.251, 0.251)) < 0.15
        || distance(c, vec3(0.376, 1.0, 0.502)) < 0.15;
}

void main() {
    vec2 px = 1.0 / InSize;
    vec3 base = texture(DiffuseSampler, texCoord).rgb;

    // контуры существ (цвета из мода) показываем всегда
    if (isMobColor(base)) {
        fragColor = vec4(base, 1.0);
        return;
    }

    float dc = texture(DiffuseDepthSampler, texCoord).r;
    if (dc > 0.99999) {
        fragColor = vec4(0.0, 0.0, 0.0, 1.0);
        return;
    }

    vec2 dx = vec2(px.x, 0.0);
    vec2 dy = vec2(0.0, px.y);

    // края по глубине (вторая производная от 1/z: плоскости не светятся)
    float ic = inv(texCoord);
    float edgeD = (abs(inv(texCoord - dx) + inv(texCoord + dx) - 2.0 * ic)
                 + abs(inv(texCoord - dy) + inv(texCoord + dy) - 2.0 * ic)) / ic;

    // края по яркости
    float lc = lum(texCoord);
    float edgeC = abs(lum(texCoord - dx) + lum(texCoord + dx) - 2.0 * lc)
                + abs(lum(texCoord - dy) + lum(texCoord + dy) - 2.0 * lc);

    float edge = max(step(DEPTH_THRESHOLD, edgeD), step(COLOR_THRESHOLD, edgeC));

    // цвет линии: яркая версия цвета поверхности
    vec3 col = base / max(max(base.r, base.g), max(base.b, 0.05));

    float z = linearize(dc);
    float fade = 1.0 - smoothstep(FADE_START, FADE_END, z);

    fragColor = vec4(col * edge * fade, 1.0);
} 
