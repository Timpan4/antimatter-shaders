#version 120
uniform sampler2D colortex0;
varying vec2 uv;

void main() {
    vec3 colour = texture2D(colortex0, uv).rgb;
    colour *= vec3(1.1, 1.0, 0.9);
    gl_FragColor = vec4(colour, 1.0);
}
