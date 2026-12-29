#version 150

uniform float Ink;
in vec2 stroke;
in vec4 vertexColor;
out vec4 fragColor;

void main() {
    float edge = abs(stroke.x) - stroke.y;
    float core = 1.0 - smoothstep(-0.75, 0.75, edge);
    float glow = stroke.y >= 1.0 ? 0.18 * (1.0 - smoothstep(0.0, 3.0, edge)) : 0.0;
    fragColor = vec4(vertexColor.rgb * Ink, vertexColor.a * mix(glow, 1.0, core));
}
