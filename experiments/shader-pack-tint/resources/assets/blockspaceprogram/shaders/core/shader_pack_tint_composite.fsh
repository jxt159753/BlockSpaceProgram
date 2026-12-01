#version 150

uniform sampler2D SkyLayer;
uniform mat4 ClipToWorld;
uniform float HorizonY;
uniform vec3 Gain;
uniform vec3 Offset;
uniform float Strength;
in vec2 skyUv;
out vec4 fragColor;

void main() {
    vec3 color = texture(SkyLayer, skyUv).rgb;
    vec3 ray = (ClipToWorld * vec4(2.0 * skyUv - 1.0, 1.0, 1.0)).xyz;
    if (Strength > 0.0 && normalize(ray).y <= HorizonY) {
        vec3 tinted = clamp(Gain * color + Offset, 0.0, 1.0);
        color = mix(color, tinted, Strength);
    }
    fragColor = vec4(color, 1.0);
}
