#version 120
#define SUN 0.4 // [0.0 0.2 0.4 0.6 0.8]

uniform sampler2D lightmap, depthtex1;
uniform float viewWidth, viewHeight;
uniform vec3 shadowLightPosition;
uniform float rainStrength;
varying vec2 light;
varying vec3 normal;
varying vec4 tint;

void main() {
    // From about 60 percent of the render distance on, far land lies under the real chunks as well. Where a real block lies, this water would cover it.
    if (texture2D(depthtex1, gl_FragCoord.xy / vec2(viewWidth, viewHeight)).r < 1.0) discard;
    vec4 colour = tint; // far land has a colour for every block and no texture
    float sun = max(dot(normal, normalize(shadowLightPosition)), 0.0) * light.y * (1.0 - rainStrength);
    colour.rgb *= texture2D(lightmap, light).rgb * (1.0 + SUN * (sun - 0.5 * light.y));
    colour.a = 0.75;
    /* DRAWBUFFERS:0 */
    gl_FragData[0] = colour;
}
