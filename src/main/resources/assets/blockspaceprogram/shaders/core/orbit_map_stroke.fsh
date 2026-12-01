#version 150

uniform float Ink;
in vec4 vertexColor;
out vec4 fragColor;

void main() {
    fragColor = vec4(vertexColor.rgb * Ink, vertexColor.a);
}
