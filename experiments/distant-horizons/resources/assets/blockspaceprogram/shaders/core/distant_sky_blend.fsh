#version 150

uniform sampler2D SkyLayer;
uniform float Opacity;
in vec2 skyUv;
out vec4 fragColor;

void main() {
    fragColor = vec4(texture(SkyLayer, skyUv).rgb * Opacity, Opacity);
}
