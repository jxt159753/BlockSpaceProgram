#version 150

uniform sampler2D SkyLayer;
uniform mat4 TintClipToWorld;
uniform float HorizonY;
uniform vec3 TintGain;
uniform vec3 TintOffset;
uniform float TintStrength;
in vec2 skyUv;
out vec4 fragColor;

void main() {
    fragColor = texture(SkyLayer, skyUv);
    if (TintStrength > 0.0) {
        vec3 ray = (TintClipToWorld * vec4(2.0 * skyUv - 1.0, 1.0, 1.0)).xyz;
        if (normalize(ray).y <= HorizonY) {
            vec3 tinted = clamp(TintGain * fragColor.rgb + TintOffset, 0.0, 1.0);
            fragColor.rgb = mix(fragColor.rgb, tinted, TintStrength);
        }
    }
}
