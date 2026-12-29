#version 150

in vec3 Position;
in vec2 UV0;
in vec4 Color;
out vec2 stroke;
out vec4 vertexColor;

void main() {
    gl_Position = vec4(Position, 1.0);
    stroke = UV0;
    vertexColor = Color;
}
