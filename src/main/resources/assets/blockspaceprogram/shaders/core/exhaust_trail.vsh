#version 150

in vec3 Position;
in vec2 UV0;
in vec4 Color;
in ivec2 UV2;

uniform sampler2D Sampler2;
uniform mat4 ModelViewMat;
uniform mat4 ProjMat;

out vec2 texCoord;
out vec4 vertexColor;
out vec2 puffCoord;

void main() {
    vec4 clip = ProjMat * ModelViewMat * vec4(Position, 1.0);
    if (clip.w > 0.0) {
        // Keep the original bearing and apparent size at distances beyond the far plane.
        clip.z = min(clip.z, clip.w * 0.999999);
    }
    gl_Position = clip;
    // Local coordinates on a SingleQuadParticle, independent of the particle atlas layout.
    const vec2 corners[4] = vec2[4](vec2(1, -1), vec2(1, 1), vec2(-1, 1), vec2(-1, -1));
    puffCoord = corners[gl_VertexID & 3];
    texCoord = UV0;
    vertexColor = Color * texelFetch(Sampler2, UV2 / 16, 0);
}
