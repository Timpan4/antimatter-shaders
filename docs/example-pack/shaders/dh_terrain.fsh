#version 120
#define SUN 0.4 // [0.0 0.2 0.4 0.6 0.8]

uniform sampler2D lightmap;
uniform vec3 shadowLightPosition;
uniform float rainStrength;
varying vec2 light;
varying vec3 normal;
varying vec4 tint;

void main() {
    vec4 colour = tint; // far land has a colour for every block and no texture
    float sun = max(dot(normal, normalize(shadowLightPosition)), 0.0) * light.y * (1.0 - rainStrength);
    colour.rgb *= texture2D(lightmap, light).rgb * (1.0 + SUN * (sun - 0.5 * light.y));
    /* DRAWBUFFERS:0 */
    gl_FragData[0] = colour;
}
