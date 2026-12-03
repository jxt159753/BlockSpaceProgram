#version 150

uniform vec3 PilotUp;
in vec2 dialPosition;
out vec4 fragColor;

const float PI = 3.14159265359;
const float RADIUS = 40.0;
const vec3 SKY = vec3(31, 58, 92) / 255.0;
const vec3 GROUND = vec3(74, 52, 38) / 255.0;
const vec3 RING = vec3(159, 180, 204) / 255.0;
const vec3 HORIZON = vec3(230, 240, 255) / 255.0;

vec4 over(vec4 bottom, vec3 top, float alpha) {
    float total = alpha + bottom.a * (1.0 - alpha);
    return vec4(mix(bottom.rgb, top, alpha / total), total);
}

float narrowStroke(float distance) {
    return 1.0 - smoothstep(0.25, 0.75, abs(distance));
}

void main() {
    float r = length(dialPosition);
    float coverage = 1.0 - smoothstep(RADIUS - 0.5, RADIUS + 0.5, r);
    if (coverage == 0.0) discard;

    float horizon = 0.0;
    vec3 background = SKY;
    if (dot(PilotUp, PilotUp) > 0.5) {
        // Inverse of the attitude projection. The horizon is where the projected ray is horizontal.
        vec2 across = r > 0.0001 ? dialPosition / r : vec2(1.0, 0.0);
        float angle = r * PI / RADIUS;
        float sine = sin(angle);
        float cosine = cos(angle);
        float horizontal = dot(across, PilotUp.xz);
        float elevation = sine * horizontal + cosine * PilotUp.y;

        // Convert the dot product to a distance in GUI pixels using its radial and tangential slopes.
        float radial = (cosine * horizontal - sine * PilotUp.y) * PI / RADIUS;
        float tangent = (r > 0.0001 ? sine / r : PI / RADIUS) * dot(vec2(-across.y, across.x), PilotUp.xz);
        float distance = elevation / max(0.00001, length(vec2(radial, tangent)));
        background = mix(GROUND, SKY, smoothstep(-0.5, 0.5, distance));
        horizon = 0.6 * narrowStroke(distance);
    }

    vec4 dial = vec4(background, 0.85);
    float rings = 0.25 * (narrowStroke(r - RADIUS * 0.25) + narrowStroke(r - RADIUS * 0.75))
            + 0.6 * narrowStroke(r - RADIUS * 0.5);
    dial = over(dial, RING, rings);
    dial = over(dial, HORIZON, horizon);
    fragColor = vec4(dial.rgb, dial.a * coverage);
}
