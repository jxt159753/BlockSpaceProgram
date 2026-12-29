#version 150

uniform sampler2D Sampler0;
uniform vec4 ColorModulator;

in vec2 texCoord;
in vec2 puffCoord;
in vec4 vertexColor;
out vec4 fragColor;

// Smooth value noise at the four corners of a grid cell.
float noise2d(vec2 p) {
    vec2 cell = floor(p);
    vec2 f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    vec4 h = fract(dot(cell, vec2(0.1031, 0.1137)) + vec4(0.0, 0.1031, 0.1137, 0.2168));
    h = fract(h * (h + 31.7) * (h + 5.3));
    return mix(mix(h.x, h.y, f.x), mix(h.z, h.w, f.x), f.y);
}

void main() {
    // Keep the top of each billow lit as the texture rolls outward.
    vec2 up = normalize(dFdy(puffCoord));
    float radius2 = dot(puffCoord, puffCoord);
    if (radius2 >= 1.0) discard;
    float eddies = 0.57 * noise2d(puffCoord * 3.2 + 1.7)
                 + 0.29 * noise2d(puffCoord * 7.5 - 2.1)
                 + 0.14 * noise2d(puffCoord * 16.0);
    float body = 1.0 - radius2 + 0.64 * (eddies - 0.5);
    float height = dot(puffCoord, up);
    float opacity = smoothstep(0.14, 0.83, body) * (1.0 - smoothstep(0.72, 1.0, radius2));
    // Feather the lower edge where the upright billboards intersect the launch pad.
    opacity *= smoothstep(-0.31, 0.08, height + 0.15 * (eddies - 0.5));
    opacity *= 0.78 + 0.22 * texture(Sampler0, texCoord).a;
    float light = clamp(0.55 + 0.64 * height + 0.7 * (eddies - 0.5), 0.0, 1.0);
    vec3 tint = mix(vec3(0.60, 0.67, 0.74), vec3(1.04), light);
    fragColor = vec4(tint, opacity) * vertexColor * ColorModulator;
}
