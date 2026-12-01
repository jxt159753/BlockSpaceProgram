#version 150

uniform sampler2D SkyLayer;
uniform sampler2D DistantDepth;
uniform vec2 DistantDepthRange;
uniform float Opacity;
uniform int ReplaceSky;
in vec2 skyUv;
out vec4 fragColor;

void main() {
    // The depth test already masks the vanilla scene. DH's texture stores window depth in [0, 1].
    ivec2 lodPixel = ivec2(skyUv * vec2(textureSize(DistantDepth, 0)));
    float depth = mix(DistantDepthRange.x, 1.0, texelFetch(DistantDepth, lodPixel, 0).r);
    float alpha = depth != DistantDepthRange.y ? Opacity : float(ReplaceSky);
    if (alpha == 0.0) {
        discard;
    }
    fragColor = vec4(texture(SkyLayer, skyUv).rgb * alpha, alpha);
}
