#version 150

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform vec2 StarViewport;
uniform float StarBrightness;

in vec3 Position;
in vec2 UV0;
in vec4 Color;
out vec2 offset;
out vec3 light;

void main() {
    // Project the center first so the profile stays circular at the edge of a wide view.
    gl_Position = ProjMat * ModelViewMat * vec4(100.0 * Position, 1.0);
    float radius = abs(UV0.x * ProjMat[1][1]) * 0.5 * StarViewport.y;
    float filtered = max(radius, 0.70);
    offset = sign(UV0) * 3.0;
    gl_Position.xy += offset * filtered * (2.0 / StarViewport) * gl_Position.w;
    light = Color.rgb * (StarBrightness * radius / filtered);
}
