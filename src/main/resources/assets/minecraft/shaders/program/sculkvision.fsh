#version 150

uniform sampler2D DiffuseSampler;
uniform vec2 InSize;
// Сила слепоты: 0 — нет, 1 — максимум (задаётся из меню мода)
uniform float Blindness;

in vec2 texCoord;
out vec4 fragColor;

// Меньше LOW/HIGH = больше линий
const float EDGE_LOW = 0.30;
const float EDGE_HIGH = 0.80;
const float FILL = 0.03;
// В темноте: ниже порог контуров, ярче линии и чуть видно саму сцену
const float DARK_EDGE_LOW = 0.20;
const float DARK_EDGE_HIGH = 0.62;
// Чувствительность в темноте (меньше = чувствительнее)
const float DARK_BIAS = 0.05;
// Яркость линий в полной темноте (1.0 = как на свету)
const float DARK_STRENGTH = 0.60;
// Насколько видно саму сцену в темноте (0 = только контуры)
const float DARK_FILL = 0.12;

vec3 tex(vec2 uv) {
    return texture(DiffuseSampler, uv).rgb;
}

void main() {
    vec2 px = 1.0 / InSize;
    vec3 base = tex(texCoord);

    // Контуры существ: чистый насыщенный цвет
    float mx = max(base.r, max(base.g, base.b));
    float mn = min(base.r, min(base.g, base.b));
    float sat = (mx - mn) / max(mx, 0.001);
    if (mx > 0.45 && sat > 0.55) {
        fragColor = vec4(base / mx, 1.0);
        return;
    }

    vec3 tl = tex(texCoord + px * vec2(-1.0, -1.0));
    vec3 t  = tex(texCoord + px * vec2( 0.0, -1.0));
    vec3 tr = tex(texCoord + px * vec2( 1.0, -1.0));
    vec3 l  = tex(texCoord + px * vec2(-1.0,  0.0));
    vec3 r  = tex(texCoord + px * vec2( 1.0,  0.0));
    vec3 bl = tex(texCoord + px * vec2(-1.0,  1.0));
    vec3 b  = tex(texCoord + px * vec2( 0.0,  1.0));
    vec3 br = tex(texCoord + px * vec2( 1.0,  1.0));

    vec3 gx = (tr + 2.0 * r + br) - (tl + 2.0 * l + bl);
    vec3 gy = (bl + 2.0 * b + br) - (tl + 2.0 * t + tr);
    float mag = sqrt(dot(gx, gx) + dot(gy, gy));

    vec3 s = base + tl + t + tr + l + r + bl + b + br;
    float avg = dot(s, vec3(0.3333)) / 9.0;

    float light = smoothstep(0.02, 0.30, avg);

    // В темноте перепады маленькие, поэтому делим на яркость
    float edgeLow = mix(DARK_EDGE_LOW, EDGE_LOW, light);
    float edgeHigh = mix(DARK_EDGE_HIGH, EDGE_HIGH, light);
    float edge = smoothstep(edgeLow, edgeHigh, mag / (avg + DARK_BIAS));

    float strength = mix(DARK_STRENGTH, 1.0, light);
    float fill = mix(DARK_FILL, FILL, light);
    // Слепота гасит и контуры, и остатки сцены: чем сильнее, тем глуше картинка.
    strength *= 1.0 - Blindness * 0.70;
    fill *= 1.0 - Blindness * 0.90;

    vec3 col = s / max(max(s.r, max(s.g, s.b)), 0.001);
    fragColor = vec4(col * edge * strength + base * fill, 1.0);
}
