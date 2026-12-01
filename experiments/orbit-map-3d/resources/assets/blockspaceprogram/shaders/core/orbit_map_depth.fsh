#version 150

uniform vec2 RayScale;
uniform vec2 Depth;
uniform vec3 CenterInRadii;
uniform float Radius;
in vec2 screenPosition;

void main() {
    vec3 ray = normalize(vec3(screenPosition * RayScale, 1.0));
    float along = dot(ray, CenterInRadii);
    vec3 across = cross(ray, CenterInRadii);
    float discriminant = 1.0 - dot(across, across);
    if (along <= 0.0 || discriminant < 0.0) discard;
    float depth = Depth.x - Depth.y / ((along - sqrt(discriminant)) * ray.z * Radius);
    if (depth < 0.0 || depth > 1.0) discard;
    gl_FragDepth = depth;
}
