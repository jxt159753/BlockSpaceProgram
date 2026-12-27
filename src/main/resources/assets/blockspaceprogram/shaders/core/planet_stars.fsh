#version 150

in vec2 offset;
in vec3 light;
out vec4 fragColor;

void main() {
    float r2 = dot(offset, offset);
    float profile = 0.92 * exp(-r2) + 0.08 * exp(-0.44 * r2);
    fragColor = vec4(light * profile, 0.0);
}
