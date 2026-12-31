#version 120
varying vec2 light;
varying vec3 normal;
varying vec4 tint;

void main() {
    gl_Position = ftransform();
    light = (gl_TextureMatrix[1] * gl_MultiTexCoord1).xy;
    normal = normalize(gl_NormalMatrix * gl_Normal);
    tint = gl_Color;
}
