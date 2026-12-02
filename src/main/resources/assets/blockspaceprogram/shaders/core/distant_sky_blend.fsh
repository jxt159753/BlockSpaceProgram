#version 150

uniform sampler2D SkyLayer;
uniform sampler2D DistantDepth;
uniform vec2 DistantDepthRange;
uniform mat4 DistantClipToWorld;
uniform vec2 DistantEdgeRange;
uniform float HorizonY;
uniform float Opacity;
in vec2 skyUv;
out vec4 fragColor;

void main() {
    // The depth test already masks the vanilla scene. DH's texture stores window depth in [0, 1].
    vec2 size = vec2(textureSize(DistantDepth, 0));
    ivec2 lodPixel = ivec2(skyUv * size);
    float depth = mix(DistantDepthRange.x, 1.0, texelFetch(DistantDepth, lodPixel, 0).r);
    float alpha = 1.0;
    if (depth != DistantDepthRange.y) {
        vec2 ndc = 2.0 * (vec2(lodPixel) + 0.5) / size - 1.0;
        vec4 world = DistantClipToWorld * vec4(ndc, depth, 1.0);
        vec3 position = world.xyz / world.w;
        float edge = smoothstep(DistantEdgeRange.x, DistantEdgeRange.y, length(position.xz));
        float outside = HorizonY < 1.0 && normalize(position).y > HorizonY ? 1.0 : 0.0;
        alpha = max(Opacity, max(edge, outside));
    }
    if (alpha == 0.0) {
        discard;
    }
    fragColor = vec4(texture(SkyLayer, skyUv).rgb * alpha, alpha);
}
