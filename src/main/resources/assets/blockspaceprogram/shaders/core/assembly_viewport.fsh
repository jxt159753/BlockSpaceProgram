#version 150

uniform sampler2D Sampler0;

in vec4 vertexColor;
in vec4 lightMapColor;
in vec2 texCoord0;
flat in vec4 segmentTint;
flat in float segmentBrightness;

out vec4 fragColor;

void main() {
    vec4 color = texture(Sampler0, texCoord0);
    if (color.a < 0.1) {
        discard;
    }
    color *= vertexColor * lightMapColor;
    color.rgb = mix(color.rgb, segmentTint.rgb, segmentTint.a) * segmentBrightness;
    fragColor = color;
}
