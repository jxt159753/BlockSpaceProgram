#version 150

uniform mat4 ClipToWorld;
uniform mat4 GalaxyToLocal;
uniform int Mode;
uniform vec3 BodyDirection;
uniform float Radius;
uniform vec3 LightDirection;
uniform vec3 SkySunDirection;
uniform vec3 SkyTint;
uniform vec3 ShellExtinction;
uniform int DrySurface;
uniform vec3 SolarColor;
uniform vec3 BodyPole;
uniform vec3 PrimeMeridian;
uniform int SurfaceSeed;
uniform float Density;
uniform float SkyDensity;
uniform vec2 BodyOpacity;
uniform float Weather;
uniform float LightningFlash;
uniform float StarBrightness;
uniform float HaloRadius;
uniform float SolarHaloRadius;
uniform float Horizon;
// Outer radius and scale height, divided by distance to the body, followed by density at the top.
uniform vec3 BodyAtmosphere;
uniform float TerrainClip;
uniform vec2 CloudRotation;
uniform sampler2D SurfaceMap;
uniform sampler2D LoadedSurface;
uniform sampler2D LoadedSurfaceFade;
uniform float SurfaceOverlayOpacity;
uniform int SurfaceTileFading;
uniform float SurfaceCircumference;
// World center and its toroidal texture coordinates, in blocks.
uniform vec4 OverlayCenter;
uniform float SurfaceMapWeight;
uniform float NightSideBrightness;
uniform float MapRim;
// Cells per radian at the equator, followed by the minimum squared cosine of latitude.
uniform vec2 SurfaceMapSampling;
uniform float SurfaceMapEdgeWarp;
uniform vec3 AmbientExtinction;
uniform float LunarHaloStrength;
uniform vec3 HighlandColor;
uniform vec3 MareColor;
uniform vec3 LimbDayColor;
uniform vec3 LimbTwilightColor;
uniform float CloudOpacity;
uniform float WaterGlintStrength;
uniform float SurfaceDetailStrength;

in vec2 screenPosition;
out vec4 fragColor;

const vec3 CLOUD_COLOR = vec3(0.92, 0.94, 0.97);
const vec2 CLOUD_THRESHOLDS = vec2(0.47, 0.66);
const vec3 WATER_GLINT = vec3(1.0, 0.91, 0.75);
const vec2 SOLAR_HALO_STRENGTH = vec2(0.44, 0.11);
const float HORIZON_ROUNDING_TOLERANCE = 2e-7;

vec3 atmosphere(vec3 ray) {
    float daylight = smoothstep(-0.18, 0.15, SkySunDirection.y);
    float horizonGlow = exp(-5.0 * abs(ray.y));
    vec3 zenith = SkyTint + vec3(0.11, 0.04, 0.0);
    vec3 horizon = 0.5 * SkyTint + vec3(0.605, 0.55, 0.45);
    vec3 day = mix(zenith, horizon, horizonGlow);
    day = mix(day, vec3(0.37, 0.42, 0.46), Weather * 0.75);
    float twilight = max(0.0, 1.0 - abs(SkySunDirection.y) * 5.0);
    float towardSun = pow(max(0.0, dot(ray, SkySunDirection)), 4.0);
    vec3 glow = vec3(0.72, 0.25, 0.08) * twilight * towardSun * horizonGlow * (1.0 - Weather);
    return SkyDensity * (day * daylight + glow);
}

vec3 transmittance(vec3 ray) {
    if (Density <= 0.0) {
        return vec3(1.0);
    }
    // A curved atmosphere has a finite path length even along the horizon.
    float zenithCosine = max(0.0, ray.y);
    float airMass = inversesqrt(0.009 + 0.991 * zenithCosine * zenithCosine);
    vec3 extinction = AmbientExtinction + 1.45 * Weather;
    return exp(-Density * airMass * extinction);
}

struct Air {
    vec3 scatter;
    vec3 transmission;
};

Air traceAtmosphere(vec3 ray, float alongRay, float shellDiscriminant, float surfaceDistance, float coverage) {
    float shellDepth = sqrt(max(0.0, shellDiscriminant));
    float near = max(0.0, alongRay - shellDepth);
    // Rays reaching the surface traverse only the near side of the atmosphere.
    float far = mix(alongRay + shellDepth, surfaceDistance, coverage);
    if (far <= near || shellDiscriminant <= 0.0) {
        return Air(vec3(0.0), vec3(1.0));
    }

    float closest = clamp(alongRay, near, far);
    vec3 position = closest * ray - BodyDirection;
    float radius = length(position);
    float scaleHeight = BodyAtmosphere.y;
    float topDensity = BodyAtmosphere.z;
    float density = exp(-max(0.0, radius - Radius) / scaleHeight);
    density = max(0.0, density - topDensity) / max(1.0 - topDensity, 1e-6);

    // Approximate the column by the exponential at the densest point and the ray
    // distance to a rise of one scale height. The scale stays finite at tangency.
    float radialOffset = abs(closest - alongRay);
    float rise = scaleHeight * (2.0 * radius + scaleHeight);
    float falloffLength = rise / (sqrt(radialOffset * radialOffset + rise) + radialOffset);
    vec2 span = vec2(closest - near, far - closest) / falloffLength;
    float column = density * (falloffLength / scaleHeight) * (2.0 - exp(-span.x) - exp(-span.y));
    vec3 transmission = exp(-column * ShellExtinction);

    float sun = dot(position, LightDirection) / radius;
    float illumination = smoothstep(-0.012, 0.12, sun);
    vec3 tint = mix(LimbTwilightColor, LimbDayColor, smoothstep(0.12, 0.40, sun));
    return Air(tint * (illumination * (1.0 - min(transmission.r, min(transmission.g, transmission.b)))), transmission);
}

const float TWO_PI = 6.28318530718;
const int RIME = 2;
const int CINDER = 3;

bool hasRegionalTerrain() {
    return (Mode == 2 || Mode == 4) && (DrySurface == RIME || DrySurface == CINDER);
}

vec2 surfaceUV(vec3 normal) {
    // The third body-fixed component points west, and grid rows run north to south.
    float longitude = normal.x == 0.0 && normal.z == 0.0 ? 0.0 : atan(-normal.z, normal.x);
    float latitude = asin(clamp(normal.y, -1.0, 1.0));
    return vec2(0.5 + longitude / TWO_PI, 0.5 - 2.0 * latitude / TWO_PI);
}

bool knownColumn(vec2 p, float size) {
    return texelFetch(LoadedSurface, ivec2(mod(floor(p), size)), 0).a > 0.0;
}

vec4 loadedSurface(vec4 base, vec3 normal, vec2 uv, float footprint) {
    if (SurfaceCircumference <= 0.0) return base;
    float size = float(textureSize(LoadedSurface, 0).x);
    vec2 delta = (uv - 0.5) * vec2(1.0, 0.5) * SurfaceCircumference - OverlayCenter.xy;
    delta.x -= SurfaceCircumference * round(delta.x / SurfaceCircumference);
    float coverage = 1.0;
    if (hasRegionalTerrain()) {
        // Avoid an island of crisp blocks on the much coarser biome map.
        // TerrainClip spans four view distances, in the same units as Radius.
        if (TerrainClip <= 0.0) return base;
        float view = 0.25 * TerrainClip;
        float reach = min(0.5 * size, view * SurfaceCircumference / (TWO_PI * Radius));
        coverage = (1.0 - smoothstep(0.5 * reach, reach, length(delta)))
                 * (1.0 - smoothstep(view, 5.0 * view, 1.0 - Radius));
        if (coverage <= 0.0) return base;
    }
    vec2 bounds = 0.5 * size - abs(delta);
    vec2 p = OverlayCenter.zw + delta;
    float edge = min(bounds.x, bounds.y);
    if (edge <= 0.0 || !knownColumn(p, size)) return base;

    // Feather the last six blocks facing an absent tile, including diagonal holes.
    vec2 cell = mod(p, 16.0);
    vec2 gap = min(cell, 16.0 - cell);
    vec2 stepToTile = mix(vec2(-16.0), vec2(16.0), step(vec2(8.0), cell));
    if (gap.x < 6.0 && !knownColumn(p + vec2(stepToTile.x, 0.0), size)) edge = min(edge, gap.x);
    if (gap.y < 6.0 && !knownColumn(p + vec2(0.0, stepToTile.y), size)) edge = min(edge, gap.y);
    if (max(gap.x, gap.y) < 6.0 && !knownColumn(p + stepToTile, size)) edge = min(edge, length(gap));

    float blocks = footprint * SurfaceCircumference / (TWO_PI * max(0.001, length(normal.xz)));
    vec4 top = textureLod(LoadedSurface, p / size, log2(max(1.0, blocks)));
    top.a = clamp((255.0 * top.a - 128.0) / 127.0, 0.0, 1.0);
    float fade = SurfaceTileFading == 0 ? 1.0 : texelFetch(LoadedSurfaceFade, ivec2(mod(p, size) / 16.0), 0).r;
    return mix(base, top, smoothstep(0.0, 6.0, edge) * fade * SurfaceOverlayOpacity * coverage);
}

// Basin centers and chord radii. Overlapping basins form the larger maria.
const vec4 MARIA[9] = vec4[9](
    vec4(0.8803, 0.3201, -0.3501, 0.370),
    vec4(0.7196, 0.5777, -0.3852, 0.245),
    vec4(0.9580, 0.0916, -0.2718, 0.183),
    vec4(0.8360, -0.3727, 0.4029, 0.385),
    vec4(0.6678, -0.2592, 0.6977, 0.240),
    vec4(0.6124, 0.6024, 0.5120, 0.167),
    vec4(-0.7320, 0.4613, 0.5014, 0.316),
    vec4(-0.8508, -0.4004, 0.3403, 0.274),
    vec4(-0.7492, 0.2597, -0.6093, 0.208)
);
const vec4 CRATERS[6] = vec4[6](
    vec4(0.9199, -0.3700, -0.1300, 0.087),
    vec4(0.8190, 0.2996, 0.4894, 0.067),
    vec4(0.5500, 0.8000, -0.2400, 0.076),
    vec4(-0.7887, -0.3294, -0.5191, 0.108),
    vec4(-0.4209, 0.6313, 0.6514, 0.088),
    vec4(-0.6721, 0.6721, -0.3109, 0.076)
);

vec4 randomUnit(uvec4 bits) {
    bits = (bits ^ (bits >> 16u)) * 0x85ebca6bu;
    bits = (bits ^ (bits >> 13u)) * 0xc2b2ae35u;
    return vec4((bits ^ (bits >> 16u)) >> 8u) * (1.0 / 16777216.0);
}

float surfaceNoise(vec3 point) {
    vec3 cell = floor(point);
    vec3 t = point - cell;
    t = t * t * (3.0 - 2.0 * t);
    const uint X = 0x9e3779b1u;
    const uint Y = 0x85ebca77u;
    const uint Z = 0xc2b2ae3du;
    uvec3 index = uvec3(ivec3(cell));
    uint key = uint(SurfaceSeed) + index.x * X + index.y * Y + index.z * Z;
    uvec4 corners = key + uvec4(0u, X, Y, X + Y);
    vec4 values = mix(randomUnit(corners), randomUnit(corners + Z), t.z);
    return mix(mix(values.x, values.y, t.x), mix(values.z, values.w, t.x), t.y);
}

vec4 mappedSurface(vec3 normal, vec2 uv, float footprint) {
    // The 2:1 grid has equal angular steps. Longitude is the denser axis away from the equator.
    // Use the spherical footprint directly so the longitude seam does not affect the LOD.
    float longitudeScaleSquared = 1.0 / max(dot(normal.xz, normal.xz), SurfaceMapSampling.y);
    float cells = footprint * SurfaceMapSampling.x;
    // Raise the minimum LOD smoothly where longitude cells are more than twice as narrow as latitude cells.
    float polarScale = 0.25 * longitudeScaleSquared;
    float polarCellsSquared = polarScale * polarScale * polarScale;
    float lod = 0.5 * log2(max(cells * cells * longitudeScaleSquared, polarCellsSquared));
    if (lod >= 1.0 || (SurfaceMapEdgeWarp == 0.0 && lod > 0.0)) {
        return textureLod(SurfaceMap, uv, lod);
    }

    vec2 size = vec2(textureSize(SurfaceMap, 0));
    vec2 grid = uv * size;
    if (SurfaceMapEdgeWarp == 0.0) {
        // Sample the texel center to reproduce nearest magnification with the linear sampler.
        return textureLod(SurfaceMap, (floor(grid) + 0.5) / size, 0.0);
    }

    // Body-fixed noise repeats across the longitude seam. At the poles the usual mip filter takes over.
    vec3 point = normal * (1.5 * SurfaceMapSampling.x);
    vec2 noise = vec2(surfaceNoise(point), surfaceNoise(point + vec3(19.4, 31.6, 47.2)));
    vec2 warped = grid - 0.5 + SurfaceMapEdgeWarp * (2.0 * noise - 1.0);
    // Use hardware bilinear filtering for both color and the water mask in a narrow band.
    // The icy and volcanic terrains have no water mask to preserve. Interpolate
    // over the full cell to avoid outlining isolated, sub-grid valleys and rifts.
    vec2 blend = hasRegionalTerrain() ? smoothstep(0.0, 1.0, fract(warped))
                                      : smoothstep(vec2(0.38), vec2(0.62), fract(warped));
    vec4 close = textureLod(SurfaceMap, (floor(warped) + 0.5 + blend) / size, 0.0);
    if (lod <= -0.5) return close;
    return mix(close, textureLod(SurfaceMap, uv, lod), smoothstep(-0.5, 1.0, lod));
}

float filteredSurfaceNoise(vec3 point, float frequency, float footprint) {
    float detail = 1.0 - smoothstep(0.30, 0.90, footprint * frequency);
    return detail > 0.0 ? (surfaceNoise(point * frequency) - 0.5) * detail : 0.0;
}

float surfaceDetail(vec3 normal, float footprint) {
    return 0.48 * filteredSurfaceNoise(normal, 250.0, footprint)
         + 0.92 * filteredSurfaceNoise(normal, 1500.0, footprint);
}

float craterRelief(vec3 normal, vec4 crater, float footprint, uint craterIndex) {
    vec3 offset = normal - crater.xyz;
    float distanceSquared = dot(offset, offset);
    float extent = 3.3 * crater.w;
    if (distanceSquared >= extent * extent) {
        return 0.0;
    }
    float distance = sqrt(distanceSquared);
    float radial = distance / crater.w;
    float detail = 1.0 - smoothstep(0.25, 0.90, footprint / crater.w);
    float floorShade = 1.0 - smoothstep(0.50, 0.96, radial);
    float rim = smoothstep(0.62, 0.94, radial) * (1.0 - smoothstep(0.94, 1.31, radial));
    float rays = 0.0;
    float rayDetail = 1.0 - smoothstep(0.16, 0.46, footprint / max(distance, crater.w));
    if (radial > 1.0 && rayDetail > 0.0) {
        vec3 tangent = normalize(cross(crater.xyz, vec3(0.0, 0.0, 1.0)));
        vec3 bitangent = cross(crater.xyz, tangent);
        float sector = 14.0 * (atan(dot(offset, bitangent), dot(offset, tangent)) / TWO_PI + 0.5);
        uint key = uint(SurfaceSeed) ^ (craterIndex * 0x9e3779b1u + uint(sector) % 14u);
        float jitter = randomUnit(uvec4(key)).x;
        float streak = 1.0 - smoothstep(0.03, 0.27, abs(fract(sector) - mix(0.30, 0.70, jitter)));
        float lengthFade = 1.0 - smoothstep(1.25, mix(1.7, 3.3, jitter), radial);
        rays = streak * lengthFade * smoothstep(1.0, 1.18, radial) * rayDetail;
    }
    return detail * (0.17 * rim - 0.18 * floorShade) + 0.18 * rays;
}

vec3 lunarSurface(vec3 normal, float footprint) {
    vec3 fixedNormal = normal;
    vec2 uv = surfaceUV(normal);
    vec3 mapped = SurfaceMapWeight > 0.0 ? mappedSurface(normal, uv, footprint).rgb : vec3(0.0);
    // Rotate the basins and craters around the body-fixed prime meridian.
    float angle = float(uint(SurfaceSeed) & 65535u) * (TWO_PI / 65536.0);
    float c = cos(angle);
    float s = sin(angle);
    normal.yz = mat2(c, s, -s, c) * normal.yz;

    float terrain = filteredSurfaceNoise(normal, 6.0, footprint);
    vec3 ground = mapped;
    if (SurfaceMapWeight < 1.0) {
        float shore = -1.0;
        for (int i = 0; i < MARIA.length(); i++) {
            vec4 basin = MARIA[i];
            float distanceSquared = 2.0 * (1.0 - dot(normal, basin.xyz));
            shore = max(shore, basin.w * basin.w - distanceSquared);
        }
        float shoreWidth = max(0.025, 0.48 * footprint);
        float mare = smoothstep(-shoreWidth, shoreWidth, shore + 0.25 * terrain);
        ground = mix(mix(HighlandColor, MareColor, mare), mapped, SurfaceMapWeight);
    }
    float relief = 0.22 * terrain + 0.17 * filteredSurfaceNoise(normal, 24.0, footprint)
                 + (0.23 * SurfaceDetailStrength) * surfaceDetail(normal, footprint);
    for (int i = 0; i < CRATERS.length(); i++) {
        relief += craterRelief(normal, CRATERS[i], footprint, uint(i));
    }
    return loadedSurface(vec4(ground, 0.0), fixedNormal, uv, footprint).rgb + relief;
}

float cloudOpacity(vec3 point, float footprint) {
    point.xz = mat2(CloudRotation.x, CloudRotation.y, -CloudRotation.y, CloudRotation.x) * point.xz;
    point.y *= 1.3;
    point += vec3(2.1, 0.5, 1.7);
    float pattern = 0.5 + filteredSurfaceNoise(point, 8.0, footprint)
                  + 0.52 * filteredSurfaceNoise(point, 21.0, footprint)
                  + 0.28 * filteredSurfaceNoise(point, 52.0, footprint)
                  + 0.15 * filteredSurfaceNoise(point, 185.0, footprint);
    return CloudOpacity * smoothstep(CLOUD_THRESHOLDS.x, CLOUD_THRESHOLDS.y, pattern);
}

// Displace the sample positions on the sphere, so the coastline and smaller
// scars bend together without an axis-aligned grid or a longitude seam.
vec3 warpedCrust(vec3 p, float footprint) {
    vec3 bend = vec3(filteredSurfaceNoise(p, 3.2, footprint),
                     filteredSurfaceNoise(p.zxy + 1.9, 5.7, footprint),
                     filteredSurfaceNoise(p.yzx - 0.8, 8.3, footprint));
    float fractures = filteredSurfaceNoise(p, 23.0, footprint) + 0.45 * filteredSurfaceNoise(p, 57.0, footprint);
    return p + 0.13 * bend + 0.045 * fractures * vec3(1.0, -0.72, 0.46);
}

// Snow bridges leave a blue fringe around the exposed lowlands. Fractures
// split into narrower branches where they cross a second fold.
vec3 glacialSurface(vec3 p, float footprint) {
    vec3 q = warpedCrust(p, footprint);
    float shear = filteredSurfaceNoise(q, 12.0, footprint);
    float chips = filteredSurfaceNoise(q, 37.0, footprint);
    float fold = q.y + 0.26 * sin(4.0 * q.x + 2.0 * q.z) + 0.085 * shear + 0.029 * chips;
    float ridge = abs(sin(8.0 * fold + 2.0 * q.z));
    float branch = abs(sin(12.0 * (q.x + 0.5 * fold) + 0.8 * chips)) + max(0.0, -shear);
    float cap = smoothstep(0.49, 0.88, abs(q.y) + 0.18 * shear);
    float shelf = filteredSurfaceNoise(q, 3.3, footprint) + 0.36 * shear + 0.20 * chips + 0.52 * cap;
    float w = max(0.01, 2.0 * footprint);
    float ice = smoothstep(-0.20 - w, -0.09 + w, shelf);
    float snow = smoothstep(0.015 - w, 0.21 + w, shelf + 0.16 * (0.55 - ridge));
    vec3 blue = mix(MareColor, HighlandColor, vec3(0.35, 0.68, 0.82));
    vec3 ground = mix(MareColor, mix(blue, HighlandColor, snow), ice);
    float lead = 1.0 - smoothstep(0.012, 0.08 + 6.0 * w, min(ridge, branch));
    lead *= (1.0 - smoothstep(0.003, 0.04, footprint)) * (1.0 - snow);
    return mix(ground, MareColor, lead) * (1.04 - 0.10 * ridge + 0.14 * chips);
}

// The nearest volcanic centre defines the local shield, broken rim and vent.
// Chord distance keeps the calderas continuous over the longitude seam.
vec3 volcanicSurface(vec3 p, float footprint, out float lava) {
    vec3 q = warpedCrust(p, footprint);
    float plate = filteredSurfaceNoise(q, 3.0, footprint);
    float fault = filteredSurfaceNoise(q, 8.0, footprint);
    float ash = filteredSurfaceNoise(q, 32.0, footprint);
    float w = max(0.004, footprint);
    float radius = min(length(p - normalize(vec3(0.94, 0.24, -0.25))) / 0.22,
                       length(p - normalize(vec3(0.63, -0.48, 0.61))) / 0.14);
    radius = min(radius, length(p - normalize(vec3(-0.83, -0.20, 0.52))) / 0.27);
    radius = min(radius, length(p - normalize(vec3(-0.52, 0.54, -0.67))) / 0.17);
    radius += 0.26 * fault + 0.13 * ash;
    float rim = smoothstep(0.29, 0.52, radius) * (1.0 - smoothstep(0.52, 1.35, radius));
    float vent = 1.0 - smoothstep(0.21, 0.30, radius);
    float heights = plate + 0.44 * fault + 0.16 * ash + 0.52 * rim;
    float mesa = 0.46 * smoothstep(-0.12 - w, -0.06 + w, heights)
               + 0.54 * smoothstep(0.12 - w, 0.19 + w, heights);
    vec3 ground = mix(MareColor, HighlandColor, 0.14 + 0.70 * mesa + 0.20 * ash);
    float fissure = q.y + 0.36 * sin(3.5 * q.z - q.x) + 0.28 * plate + 0.13 * fault + 0.05 * ash;
    float rift = min(abs(fissure), abs(fissure + 0.45 * fault + 0.25 * plate) + 0.006);
    float basalt = 1.0 - smoothstep(0.021, 0.093, rift);
    ground = mix(ground, MareColor * 0.55, max(basalt, vent));
    float flow = 1.0 - smoothstep(0.002, 0.018 + w + 0.024 * ash, rift);
    flow *= smoothstep(-0.23, 0.20, 0.16 - plate + 0.35 * ash);
    lava = max(vent, flow) * (1.0 - smoothstep(0.01, 0.08, footprint));
    return mix(ground, HighlandColor, lava);
}

vec4 proceduralSurface(vec3 normal, float footprint, out float lava) {
    lava = 0.0;
    if (DrySurface == RIME) {
        return vec4(glacialSurface(normal, footprint), 0.0);
    }
    if (DrySurface == CINDER) {
        return vec4(volcanicSurface(normal, footprint, lava), 0.0);
    }
    if (DrySurface != 0) {
        float elevation = filteredSurfaceNoise(normal, 5.0, footprint)
                        + 0.55 * filteredSurfaceNoise(normal, 13.0, footprint)
                        + 0.25 * filteredSurfaceNoise(normal, 43.0, footprint);
        float width = max(0.04, footprint * 2.0);
        float terraces = 0.33 * smoothstep(-0.18 - width, -0.18 + width, elevation)
                       + 0.30 * smoothstep(-width, width, elevation)
                       + 0.37 * smoothstep(0.14 - width, 0.14 + width, elevation);
        return vec4(mix(MareColor, HighlandColor, terraces), 0.0);
    }
    float relief = sin(6.0 * normal.x + sin(8.0 * normal.z)) * sin(7.0 * normal.z - 4.0 * normal.y);
    relief += 0.34 * sin(19.0 * normal.x - 17.0 * normal.y) * cos(23.0 * normal.z);
    relief += 0.12 * cos(47.0 * normal.y + 41.0 * normal.z) * sin(43.0 * normal.x);
    vec3 water = mix(vec3(0.025, 0.13, 0.31), vec3(0.05, 0.30, 0.45), smoothstep(-0.5, 0.08, relief));
    vec3 land = mix(vec3(0.22, 0.40, 0.18), vec3(0.53, 0.43, 0.27), smoothstep(0.18, 0.9, relief));
    float landFraction = smoothstep(0.08, 0.16, relief);
    float ice = smoothstep(0.83, 0.94, abs(normal.y) + 0.06 * relief);
    vec3 ground = mix(mix(water, land, landFraction), vec3(0.79, 0.85, 0.87), ice);
    float waterFraction = (1.0 - landFraction) * (1.0 - ice);
    return vec4(ground, waterFraction);
}

// Smaller relief within the broad biome cells. Stretch the ice along the
// folds and light the banks separately from the cut between them.
vec3 mappedRock(vec3 color, vec3 p, float footprint) {
    float fade = 1.0 - smoothstep(0.0005, 0.003, footprint);
    if (fade <= 0.0) return color;
    float bend = filteredSurfaceNoise(p, 38.0, footprint);
    float grit = filteredSurfaceNoise(p, 640.0, footprint);
    vec3 q = p + vec3(0.7, -0.5, 1.0) * (0.015 * bend + 0.0007 * grit);
    float width = max(0.006, 68.0 * footprint);
    if (DrySurface == RIME) {
        vec3 axis = normalize(vec3(0.6, 1.0, -0.3));
        q += 2.2 * dot(q, axis) * axis;
        float shear = filteredSurfaceNoise(q, 174.0, footprint);
        float fold = filteredSurfaceNoise(q, 44.0, footprint) + 0.20 * shear;
        float split = min(abs(fold), abs(fold - 0.17 * shear - 0.04) + 0.009);
        float cut = (1.0 - smoothstep(0.0, 0.028 + width, split)) * smoothstep(-0.24, 0.19, bend + 0.38 * shear);
        float bank = smoothstep(0.0, 0.18 + width, fold);
        vec3 ice = mix(color, MareColor, 0.62 * cut) * (0.94 + 0.13 * bank + 0.25 * fold);
        return mix(color, ice, fade);
    }
    float shelf = filteredSurfaceNoise(q, 72.0, footprint);
    float height = shelf + 0.24 * filteredSurfaceNoise(q, 208.0, footprint);
    float cliff = smoothstep(0.06, 0.12 + width, height);
    // A long fault crosses several plateaus. Shorter arms split off around the mesas.
    float fault = sin(dot(p, vec3(49.0, -34.0, 24.0)) + 4.0 * filteredSurfaceNoise(p, 11.0, footprint));
    float crack = fault + 0.91 * bend + 0.55 * height + 0.042 * grit;
    float rift = min(abs(crack), abs(crack - 0.9 * shelf) + 0.013);
    float basalt = 1.0 - smoothstep(0.045, 0.23 + width, rift);
    float flow = (1.0 - smoothstep(0.0, 0.04 + width, rift)) * smoothstep(-0.27, 0.13, bend - height);
    vec3 ground = color * (0.98 + 0.19 * cliff - 0.45 * basalt + 0.18 * height);
    return mix(color, mix(ground, HighlandColor, flow), fade);
}

vec3 atmosphericSurface(vec3 normal, vec3 ray, vec3 worldNormal, float light, float footprint, float distance) {
    float lava = 0.0;
    vec4 surface = SurfaceMapWeight < 1.0 ? proceduralSurface(normal, footprint, lava) : vec4(0.0);
    vec2 uv = surfaceUV(normal);
    if (SurfaceMapWeight > 0.0) {
        vec4 mapped = mappedSurface(normal, uv, footprint);
        if (hasRegionalTerrain()) {
            mapped.rgb = mappedRock(mapped.rgb, normal, footprint);
        }
        surface = mix(surface, mapped, SurfaceMapWeight);
    }
    surface = loadedSurface(surface, normal, uv, footprint);
    vec3 ground = surface.rgb * (1.0 + SurfaceDetailStrength * surfaceDetail(normal, footprint));
    // Near loaded terrain the cloud layer is rendered separately. Keep its surface haze faint
    // and use water's grazing-angle reflectance. Distant rays resolve the full planetary cloud field.
    float nearField = max(TerrainClip, 0.5 * (BodyAtmosphere.x - Radius));
    float farSurface = TerrainClip > 0.0 ? smoothstep(nearField, 2.5 * nearField, distance) : 1.0;
    float clouds = cloudOpacity(normal, footprint) * mix(0.04, 1.0, farSurface);
    float daylight = pow(light, 0.65);
    vec3 color = mix(ground * max(0.035 + 0.965 * daylight, NightSideBrightness), CLOUD_COLOR * daylight, clouds);
    color += lava * (1.0 - SurfaceMapWeight) * (1.0 - clouds) * (1.0 - 0.65 * daylight) * vec3(0.90, 0.24, 0.035);
    float reflection = max(0.0, dot(reflect(-LightDirection, worldNormal), -ray));
    float glint = pow(reflection, 84.0) * smoothstep(0.0, 0.08, light);
    float fresnel = 0.02 + 0.98 * pow(1.0 - clamp(dot(-ray, worldNormal), 0.0, 1.0), 5.0);
    return color + WATER_GLINT * (mix(fresnel, 1.0, farSurface) * glint * surface.a * (1.0 - clouds) * WaterGlintStrength);
}

// Sample on the unit sphere to keep the dust continuous across longitude zero and the poles.
vec3 milkyWay(vec3 ray) {
    vec3 p = ray * mat3(GalaxyToLocal);
    float footprint = max(length(dFdx(p)), length(dFdy(p)));
    float visibility = StarBrightness * StarBrightness * (1.0 - 0.62 * Density);
    if (visibility < 0.005 || abs(p.z) > 0.55) return vec3(0.0);

    float broad = surfaceNoise(p * 5.7) - 0.5;
    float knots = surfaceNoise(p * 13.8) - 0.5;
    vec3 dust = p + vec3(0.0, 0.05 * knots, 0.72 * p.z + 0.1 * broad);
    float wisps = filteredSurfaceNoise(dust, 32.0, footprint)
                + 0.68 * filteredSurfaceNoise(dust, 71.0, footprint)
                + 0.47 * filteredSurfaceNoise(dust, 157.0, footprint)
                + 0.32 * filteredSurfaceNoise(dust, 346.0, footprint);
    float height = p.z + 0.085 * broad + 0.037 * knots;
    float center = exp(-6.0 * (1.0 - p.x));
    float disk = exp(-abs(height) * 10.0);
    float bulge = center * exp(-31.0 * height * height);
    float clouds = max(0.0, 1.0 + 0.95 * broad + 0.72 * knots + 0.54 * wisps);

    // Dense foreground dust splits the central glow into irregular lanes.
    float offset = height + 0.085 * knots + 0.041 * wisps;
    float opacity = smoothstep(-0.42, 0.44, 0.67 * wisps - 0.48 * broad + 0.21 - 6.0 * abs(offset));
    vec3 stars = vec3(0.092, 0.109, 0.149) * disk * (0.78 + 0.22 * p.x)
               + vec3(0.155, 0.132, 0.104) * bulge;
    return stars * clouds * (1.0 - 0.86 * opacity) * visibility * transmittance(ray);
}

void main() {
    vec3 ray = normalize((ClipToWorld * vec4(screenPosition, 1.0, 1.0)).xyz);
    if (Mode == 7) {
        // Keep orbital paths legible even when looking into the galactic bulge.
        float vignette = 1.0 - smoothstep(0.0, 1.9, dot(screenPosition, screenPosition));
        float haze = 0.65 * surfaceNoise(ray * 4.0) + 0.35 * surfaceNoise(ray * 12.0);
        vec3 sky = mix(vec3(0.010, 0.022, 0.052), vec3(0.038, 0.103, 0.181), vignette * (0.33 + 0.67 * haze));
        fragColor = vec4(sky + 0.38 * milkyWay(ray), 1.0);
        return;
    }
    if (Mode == 0) {
        vec3 sky = atmosphere(ray) + milkyWay(ray);
        fragColor = vec4(mix(sky, vec3(0.8, 0.8, 1.0), LightningFlash), 1.0);
        return;
    }

    // Intersect the view ray with a sphere at unit distance, with radius R / distance.
    float alongRay = dot(ray, BodyDirection);
    vec3 perpendicular = cross(ray, BodyDirection);
    float distanceSquared = dot(perpendicular, perpendicular);
    float radiusSquared = Radius * Radius;
    float discriminant = radiusSquared - distanceSquared;
    float pixelWidth = max(fwidth(discriminant), 1e-10);
    bool localAirless = Mode == 5;
    // Cover the local airless horizon fully, including rounding in the normalized ray.
    float edgeCoverage = localAirless ? step(-Horizon - HORIZON_ROUNDING_TOLERANCE, alongRay)
            : clamp(0.5 + discriminant / pixelWidth, 0.0, 1.0);
    float coverage = alongRay > 0.0 ? edgeCoverage : 0.0;
    bool atmospheric = Mode == 2 || Mode == 4;
    // Evaluate ray derivatives before the non-uniform disk and horizon tests.
    float rayStep = Mode == 3 ? 0.0 : max(length(dFdx(ray)), length(dFdy(ray)));
    bool lunarHalo = Mode == 1 && Density > 0.0 && StarBrightness > 0.0;
    bool solarHalo = (Mode == 3 || Mode == 6) && Density < 1.0;
    float haloRadius = solarHalo ? SolarHaloRadius : HaloRadius;
    bool inHalo = alongRay > 0.0 && (lunarHalo || solarHalo)
               && distanceSquared < radiusSquared * haloRadius * haloRadius;
    float outerRadius = BodyAtmosphere.x;
    float shellDiscriminant = outerRadius * outerRadius - distanceSquared;
    bool inShell = atmospheric && outerRadius > Radius && shellDiscriminant > 0.0
                && (alongRay > 0.0 || outerRadius > 1.0);
    if ((!localAirless && ray.y < Horizon) || (coverage == 0.0 && !inHalo && !inShell)) {
        discard;
    }

    vec3 transmission = Mode == 4 ? vec3(1.0) : transmittance(ray);
    float litFraction = 0.5 * (1.0 - dot(BodyDirection, LightDirection));
    vec3 halo = vec3(0.0);
    if (inHalo) {
        float radial = sqrt(distanceSquared) / Radius;
        if (lunarHalo) {
            float falloff = 1.0 - smoothstep(1.0, HaloRadius, radial);
            halo = transmission * (LunarHaloStrength * Density * StarBrightness * litFraction * falloff);
        } else if (coverage < 1.0) {
            float fromEdge = max(0.0, radial - 1.0);
            if (Mode == 6) fromEdge *= 1.0 + 16.0 * Radius;
            float falloff = dot(SOLAR_HALO_STRENGTH, exp(-fromEdge * vec2(1.4, 0.42)));
            falloff *= 1.0 - smoothstep(6.0, SolarHaloRadius, radial);
            float vacuum = 1.0 - Density;
            halo = transmission * SolarColor * vec3(1.0, 0.85, 0.72) * (falloff * vacuum * vacuum * (1.0 - coverage));
        }
    }

    float depth = sqrt(max(0.0, discriminant));
    float distance = alongRay - depth;
    if (localAirless) {
        distance = max(0.0, distance);
    }
    vec3 color = vec3(0.0);
    if (coverage > 0.0) {
        vec3 normal = normalize(ray * distance - BodyDirection);
        if (Mode == 3 || Mode == 6) {
            float limb = max(0.0, dot(-ray, normal));
            float granulation = 0.0;
            if (Mode == 6) {
                vec3 fixedNormal = vec3(dot(normal, PrimeMeridian), dot(normal, BodyPole),
                                        dot(normal, cross(PrimeMeridian, BodyPole)));
                float footprint = rayStep * distance / Radius / max(0.1, limb);
                granulation = filteredSurfaceNoise(fixedNormal, 11.0, footprint)
                        + 0.48 * filteredSurfaceNoise(fixedNormal, 64.0, footprint)
                        + 0.22 * filteredSurfaceNoise(fixedNormal, 147.0, footprint);
            }
            float light = clamp(pow(limb, 0.65) + 0.30 * granulation, 0.0, 1.0);
            color = SolarColor * mix(vec3(1.0, 0.51, 0.19), vec3(1.0), light) * (1.0 + Density);
        } else {
            float light = max(0.0, dot(normal, LightDirection));
            vec3 fixedNormal = vec3(dot(normal, PrimeMeridian), dot(normal, BodyPole),
                                    dot(normal, cross(PrimeMeridian, BodyPole)));
            float viewCosine = depth / Radius;
            // A pixel spans more of the surface near the limb. The square-root bound
            // accounts for curvature at tangency, where the linear estimate diverges.
            float projectedStep = rayStep * distance / Radius;
            float footprint = localAirless && projectedStep == 0.0 ? 0.0
                    : projectedStep / max(viewCosine, sqrt(projectedStep));
            if (Mode == 1 || localAirless) {
                // Lommel-Seeliger, normalized to a uniform disk at full phase.
                float reflected = 2.0 * light / max(light + viewCosine, 1e-4);
                // Limit the grazing-angle gain to keep albedo detail visible from close orbit.
                reflected = min(reflected, 1.05) * mix(0.49, 1.0, litFraction);
                float earthshine = 0.10 * (1.0 - litFraction) * StarBrightness;
                color = lunarSurface(fixedNormal, footprint) * max(reflected + earthshine, NightSideBrightness);
            } else {
                color = atmosphericSurface(fixedNormal, ray, normal, light, footprint, distance);
            }
            // Keep the night limb readable as a distant body approaches icon size.
            color += MapRim * vec3(0.38, 0.60, 0.80) * (1.0 - smoothstep(0.0, 0.66, viewCosine));
        }
    }

    vec3 sky = Mode == 4 || SkyDensity <= 0.0 ? vec3(0.0) : atmosphere(ray);
    // The local atmospheric globe fills the edge of the loaded ground sooner on steep rays.
    // Keep its horizon transition broad and interpolate from 30 to 45 degrees below it.
    float bodyOpacity = Mode == 4 ? mix(BodyOpacity.x, BodyOpacity.y, smoothstep(0.5, 0.70710678, -ray.y)) : 1.0;
    if (inShell) {
        Air air = traceAtmosphere(ray, alongRay, shellDiscriminant, distance, coverage);
        float opacity = 1.0 - (1.0 - coverage) * air.transmission.b;
        fragColor = vec4(opacity * sky + transmission * (air.scatter + coverage * air.transmission * color),
                         opacity) * bodyOpacity;
        return;
    }
    vec3 disk = sky + transmission * color;
    if (Mode == 3) {
        // Expose the solar disk without clipping away the sunset tint.
        disk /= max(1.0, max(disk.r, max(disk.g, disk.b)));
    }
    fragColor = vec4(coverage * disk + halo, coverage) * bodyOpacity;
}
