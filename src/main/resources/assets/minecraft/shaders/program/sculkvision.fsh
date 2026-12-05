#version 150

uniform sampler2D DiffuseSampler;
uniform vec2 InSize;

in vec2 texCoord;
out vec4 fragColor;

// Настройки: меньше LOW/HIGH = больше линий
const float EDGE_LOW = 0.25;
const float EDGE_HIGH = 0.70;
const float FILL = 0.03;

vec3 tex(vec2 uv) {
    return texture(DiffuseSampler, uv).rgb;
}

void main() {
    vec2 px = 1.0 / InSize;
    vec3 base = tex(texCoord);

    // Контуры существ: почти чистый насыщенный цвет
    float mx = max(base.r, max(base.g, base.b));
    float mn = min(base.r, min(base.g, base.b));
    float sat = (mx - mn) / max(mx, 0.001);
    if (mx > 0.45 && sat > 0.55) {
        fragColor = vec4(base / mx, 1.0);
        return;
    }

    // Края мира по цвету (оператор Собеля)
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
    float edge = sqrt(dot(gx, gx) + dot(gy, gy));
    edge = smoothstep(EDGE_LOW, EDGE_HIGH, edge);

    vec3 col = base / max(mx, 0.15);
    vec3 outCol = col * edge + base * FILL;

    fragColor = vec4(outCol, 1.0);
} 
