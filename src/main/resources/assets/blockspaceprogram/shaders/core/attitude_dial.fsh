#version 150

uniform vec3 PilotUp;
uniform vec3 PilotNorth;
uniform vec3 PilotEast;
in vec2 dialPosition;
out vec4 fragColor;

const float RADIUS = 40.0;
const float TEN_DEGREES = 0.1745329252;
const vec3 SKY = vec3(31, 58, 92) / 255.0;
const vec3 GROUND = vec3(74, 52, 38) / 255.0;
const vec3 GRID = vec3(159, 180, 204) / 255.0;
const vec3 HORIZON = vec3(230, 240, 255) / 255.0;

vec4 over(vec4 bottom, vec3 top, float alpha) {
    float total = alpha + bottom.a * (1.0 - alpha);
    return vec4(mix(bottom.rgb, top, alpha / max(total, 0.00001)), total);
}

float stroke(float distance) {
    return 1.0 - smoothstep(0.0, 1.0, abs(distance));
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
    if (r >= RADIUS + 1.0) discard;
    float coverage = 1.0 - smoothstep(RADIUS - 0.5, RADIUS + 0.5, r);
    float grid = 0.0;
    float horizon = 0.0;
    vec3 background = SKY;
    if (dot(PilotUp, PilotUp) > 0.5) {
        // Recover the direction on the visible hemisphere from the orthographic projection.
        vec2 disk = dialPosition / max(r, RADIUS);
        float depth = sqrt(max(0.0, 1.0 - dot(disk, disk)));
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
            horizon = 0.6 * stroke(distance);

            vec2 heading = vec2(dot(direction, PilotNorth), dot(direction, PilotEast));
            if (dot(heading, heading) > 0.000001 && abs(distance) < 3.0) {
                float tick = round(atan(heading.y, heading.x) / TEN_DEGREES);
                float halfLength = 1.5;
                if (mod(tick, 3.0) == 0.0) {
                    halfLength = 2.5;
                }
                grid = 0.5 * stroke(meridianDistance(tick * TEN_DEGREES, direction, disk, depth))
                        * (1.0 - smoothstep(halfLength - 0.5, halfLength + 0.5, abs(distance)));
            }
        }

        float latitude = round(asin(elevation) / TEN_DEGREES);
        if (latitude != 0.0 && abs(latitude) < 9.0) {
            float distance = gridDistance(PilotUp, direction, disk, depth, sin(latitude * TEN_DEGREES));
            float opacity = 0.25;
            if (mod(latitude, 3.0) == 0.0) {
                opacity = 0.5;
                distance *= 0.85;
            }
            grid = max(grid, opacity * stroke(distance));
        }
        vec2 heading = vec2(dot(direction, PilotNorth), dot(direction, PilotEast));
        if (dot(heading, heading) > 0.000001) {
            float step = 3.0 * TEN_DEGREES;
            float bearing = round(atan(heading.y, heading.x) / step) * step;
            grid = max(grid, 0.25 * stroke(meridianDistance(bearing, direction, disk, depth)));
        }
        grid *= depth;
    }

    vec4 ball = vec4(background, 0.85);
    ball = over(ball, GRID, grid);
    ball = over(ball, HORIZON, horizon);
    ball.a *= coverage;
    fragColor = over(ball, GRID, 0.6 * stroke(r - RADIUS));
}
