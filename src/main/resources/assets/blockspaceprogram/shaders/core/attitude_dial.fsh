#version 150

uniform vec3 PilotUp;
uniform vec3 PilotNorth;
uniform vec3 PilotEast;
in vec2 dialPosition;
out vec4 fragColor;

const float RADIUS = 40.0;
const float TEN_DEGREES = 0.1745329252;
const vec3 SKY = vec3(43, 102, 143) / 255.0;
const vec3 GROUND = vec3(128, 78, 48) / 255.0;
const vec3 GRID = vec3(216, 227, 225) / 255.0;
const vec3 HORIZON = vec3(255, 248, 221) / 255.0;

float stroke(float distance) {
    return 1.0 - smoothstep(0.0, 1.0, abs(distance));
}

// The bezel is fixed to the cockpit.
vec3 bezel(float r, vec2 radial) {
    float rim = r - RADIUS;
    if (rim > 4.0) {
        // A narrow, lit outer casing keeps the dial distinct against terrain and the sky.
        float bevel = smoothstep(4.0, 4.7, rim) * (1.0 - smoothstep(5.8, 6.8, rim));
        float light = 0.32 - 0.16 * radial.y - 0.08 * radial.x;
        return vec3(0.03, 0.05, 0.06) + GRID * light * bevel;
    }
    float tick = atan(radial.x, -radial.y) / TEN_DEGREES;
    float delta = abs(tick - round(tick)) * TEN_DEGREES * r;
    float line = 0.65 * stroke(delta * 1.6) * smoothstep(1.2, 2.0, rim);
    if (mod(round(tick), 3.0) == 0.0) {
        line = stroke(delta) * smoothstep(0.0, 0.8, rim);
    }
    float lip = stroke(rim - 3.6) * (0.32 - 0.18 * radial.y);
    vec3 metal = vec3(0.04, 0.07, 0.09) + lip * GRID;
    return mix(metal, GRID, line * (1.0 - smoothstep(2.5, 3.5, rim)));
}

// Distance in GUI pixels to a level set of dot(normal, direction).
float gridDistance(vec3 normal, vec3 direction, vec2 disk, float depth, float level) {
    vec2 slope = normal.xz - disk * normal.y / max(depth, 0.001);
    return RADIUS * (dot(normal, direction) - level) / max(length(slope), 0.001);
}

float meridianDistance(float bearing, vec3 direction, vec2 disk, float depth) {
    vec3 normal = PilotEast * cos(bearing) - PilotNorth * sin(bearing);
    return gridDistance(normal, direction, disk, depth, 0.0);
}

void main() {
    float r = length(dialPosition);
    if (r >= RADIUS + 7.5) discard;
    vec3 rim = vec3(0.0);
    if (r > RADIUS - 0.5) {
        rim = bezel(r, dialPosition / r);
        if (r >= RADIUS + 0.5) {
            fragColor = vec4(rim, 1.0 - smoothstep(RADIUS + 6.5, RADIUS + 7.5, r));
            return;
        }
    }
    float coverage = 1.0 - smoothstep(RADIUS - 0.5, RADIUS + 0.5, r);
    float grid = 0.0;
    float horizon = 0.0;
    vec2 disk = dialPosition / max(r, RADIUS);
    float depth = sqrt(max(0.0, 1.0 - dot(disk, disk)));
    vec3 background = SKY;
    if (dot(PilotUp, PilotUp) > 0.5) {
        // Recover the direction on the visible hemisphere from the orthographic projection.
        vec3 direction = vec3(disk.x, depth, disk.y);
        float elevation = clamp(dot(direction, PilotUp), -1.0, 1.0);

        float upLength = length(PilotUp.xz);
        if (elevation < 0.0) {
            background = GROUND;
        }
        if (upLength > 0.0001) {
            // In axes aligned to the projected up vector, the horizon is half an ellipse.
            vec2 axis = PilotUp.xz / upLength;
            float across = dot(disk, vec2(-axis.y, axis.x));
            float span = sqrt(max(0.000001, 1.0 - across * across));
            float slope = PilotUp.y * across / span;
            float distance = RADIUS * (dot(disk, axis) + PilotUp.y * span) / sqrt(1.0 + slope * slope);
            background = mix(GROUND, SKY, smoothstep(-0.5, 0.5, distance));
            horizon = 0.96 * stroke(distance);

            vec2 heading = vec2(dot(direction, PilotNorth), dot(direction, PilotEast));
            if (dot(heading, heading) > 0.000001 && abs(distance) < 3.0) {
                float tick = round(atan(heading.y, heading.x) / TEN_DEGREES);
                float halfLength = 1.5;
                if (mod(tick, 3.0) == 0.0) {
                    halfLength = 2.5;
                }
                grid = 0.95 * stroke(meridianDistance(tick * TEN_DEGREES, direction, disk, depth))
                        * (1.0 - smoothstep(halfLength - 0.5, halfLength + 0.5, abs(distance)));
            }
        }

        float latitude = round(asin(elevation) / TEN_DEGREES);
        if (latitude != 0.0 && abs(latitude) < 9.0) {
            float distance = gridDistance(PilotUp, direction, disk, depth, sin(latitude * TEN_DEGREES));
            float opacity = 0.24;
            if (mod(latitude, 3.0) == 0.0) {
                opacity = 0.56;
            } else {
                distance *= 1.6;
            }
            grid = max(grid, opacity * stroke(distance));
        }
        vec2 heading = vec2(dot(direction, PilotNorth), dot(direction, PilotEast));
        if (dot(heading, heading) > 0.000001) {
            float step = 3.0 * TEN_DEGREES;
            float bearing = round(atan(heading.y, heading.x) / step) * step;
            grid = max(grid, 0.18 * stroke(1.5 * meridianDistance(bearing, direction, disk, depth)));
        }
        grid *= depth;
    }

    float lighting = 0.57 + 0.46 * depth - 0.10 * disk.y - 0.04 * disk.x;
    vec3 ball = mix(background * lighting, GRID, grid);
    ball = mix(ball, HORIZON, horizon);
    ball = mix(ball, GRID, 0.52 * stroke(r - RADIUS + 0.5));
    fragColor = vec4(mix(rim, ball, coverage), 1.0);
}
