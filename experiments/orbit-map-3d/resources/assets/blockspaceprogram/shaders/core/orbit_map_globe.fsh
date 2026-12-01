#version 150

uniform sampler2D SurfaceMap;
uniform vec2 RayScale;
uniform vec2 Depth;
uniform vec3 CenterInRadii;
uniform float Radius;
uniform vec3 PrimeMeridian;
uniform vec3 North;
uniform vec3 West;
uniform vec3 Sun;
uniform float Halo;
uniform int Rocky;
uniform int SurfaceSeed;
uniform vec3 HighlandColor;
uniform vec3 MareColor;
uniform float SurfaceDetailStrength;
uniform float SurfaceMapWeight;
uniform vec2 SurfaceMapSampling;
uniform float SurfaceMapEdgeWarp;

in vec2 screenPosition;
out vec4 fragColor;

// The map draws the whole globe. There is no overlay from loaded chunks.
vec4 loadedSurface(vec4 base, vec3 normal, vec2 uv, float footprint) {
    return base;
}

#moj_import <blockspaceprogram:orbit_map_3d_surface.glsl>

void main() {
    vec3 ray = normalize(vec3(screenPosition * RayScale, 1.0));
    float along = dot(ray, CenterInRadii);
    vec3 across = cross(ray, CenterInRadii);
    float separation = dot(across, across);
    if (along <= 0.0 || separation > (1.0 + Halo) * (1.0 + Halo)) discard;

    if (Halo > 0.0) {
        if (separation < 1.0) discard;
        float depth = Depth.x - Depth.y / (along * ray.z * Radius);
        if (depth < 0.0 || depth > 1.0) discard;
        float rim = 1.0 - smoothstep(1.0, 1.0 + Halo, sqrt(separation));
        vec3 tangent = normalize(ray * along - CenterInRadii);
        float lit = smoothstep(-0.18, 0.4, dot(tangent, Sun));
        fragColor = vec4(0.29, 0.64, 1.0, rim * rim * (0.12 + 0.63 * lit));
        gl_FragDepth = depth;
        return;
    }

    float distance = along - sqrt(1.0 - separation);
    float depth = Depth.x - Depth.y / (distance * ray.z * Radius);
    if (depth < 0.0 || depth > 1.0) discard;
    vec3 normal = normalize(ray * distance - CenterInRadii);
    vec3 fixedNormal = vec3(dot(normal, PrimeMeridian), dot(normal, North), dot(normal, West));
    float footprint = max(0.000001, length(fwidth(ray)) * along / max(0.14, -dot(normal, ray)));
    vec3 ground;
    if (Rocky == 1) {
        ground = lunarSurface(fixedNormal, footprint);
    } else {
        ground = SurfaceMapWeight > 0.0 ? mappedSurface(fixedNormal, surfaceUV(fixedNormal), footprint).rgb
                : proceduralSurface(fixedNormal).rgb;
    }
    float daylight = max(dot(normal, Sun), 0.0);
    float rim = Rocky == 0 ? pow(1.0 - max(0.0, -dot(normal, ray)), 3.0) * (0.05 + 0.26 * daylight) : 0.0;
    fragColor = vec4(max(ground, 0.0) * (0.20 + 0.88 * pow(daylight, 0.7)) + rim * vec3(0.24, 0.54, 1.0), 1.0);
    gl_FragDepth = depth;
}
