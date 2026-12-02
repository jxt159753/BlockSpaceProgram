#version 150

uniform sampler2D SceneColor;
uniform sampler2D WorldDepth;
uniform sampler2D SkyLayer;
uniform sampler2D DistantDepth;
uniform mat4 ClipToWorld;
uniform mat4 DistantClipToWorld;
uniform vec2 DistantDepthRange;
uniform float HorizonY;
uniform int HasDistantDepth;
out vec4 fragColor;

// Iris scales hand clip-space Z by 1/8, so hand fragments have window depth at most 0.5625.
const float HAND_FAR_DEPTH = 0.5625;

void main() {
    // Five columns of 16x9 tiles. Each tile reduces 4x4 of the 64x36 sample grid.
    ivec2 tile = ivec2(gl_FragCoord.xy);
    int group = tile.x / 16;
    ivec2 sampleStart = ivec2(tile.x % 16, tile.y) * 4;
    vec4 sums = vec4(0.0);
    vec2 size = vec2(textureSize(WorldDepth, 0));
    for (int y = 0; y < 4; ++y) {
        for (int x = 0; x < 4; ++x) {
            vec2 uv = (vec2(sampleStart + ivec2(x, y)) + 0.5) / vec2(64.0, 36.0);
            ivec2 pixel = ivec2(uv * size);
            float worldDepth = texelFetch(WorldDepth, pixel, 0).r;
            if (worldDepth <= HAND_FAR_DEPTH) continue;
            bool vanilla = worldDepth < 1.0;
            if (group == 4) {
                sums.x += vanilla ? 1.0 : 0.0;
                continue;
            }
            vec3 ray;
            if (vanilla) {
                vec2 ndc = 2.0 * (vec2(pixel) + 0.5) / size - 1.0;
                ray = (ClipToWorld * vec4(ndc, 1.0, 1.0)).xyz;
            } else {
                if (HasDistantDepth == 0) continue;
                vec2 lodSize = vec2(textureSize(DistantDepth, 0));
                ivec2 lodPixel = ivec2(uv * lodSize);
                float depth = mix(DistantDepthRange.x, 1.0, texelFetch(DistantDepth, lodPixel, 0).r);
                if (depth == DistantDepthRange.y) continue;
                vec2 ndc = 2.0 * (vec2(lodPixel) + 0.5) / lodSize - 1.0;
                vec4 position = DistantClipToWorld * vec4(ndc, depth, 1.0);
                ray = position.xyz / position.w;
            }
            if (normalize(ray).y > HorizonY) continue;

            vec3 sky = texelFetch(SkyLayer, pixel, 0).rgb;
            vec3 terrain = texelFetch(SceneColor, pixel, 0).rgb;
            if (group < 3) {
                float s = sky[group];
                float t = terrain[group];
                sums += vec4(s, t, s * s, s * t);
            } else {
                sums += vec4(terrain * terrain, 1.0);
            }
        }
    }
    fragColor = sums;
}
