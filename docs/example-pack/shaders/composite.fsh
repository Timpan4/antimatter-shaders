#version 120
// Haze: what is far away takes the colour of the horizon.
#include "/lib/place.glsl"

uniform sampler2D colortex0, depthtex0;
uniform mat4 gbufferProjectionInverse;
uniform vec3 fogColor;
uniform float far, mist;
#ifdef DISTANT_HORIZONS
uniform sampler2D dhDepthTex0;
uniform mat4 dhProjectionInverse;
uniform int dhRenderDistance;
#endif
varying vec2 uv;

void main() {
    vec3 colour = texture2D(colortex0, uv).rgb;
    float depth = texture2D(depthtex0, uv).r, reach = far, away = -1.0;
    if (depth < 1.0) away = length(placeOf(uv, depth, gbufferProjectionInverse));
#ifdef DISTANT_HORIZONS
    // Far land has a depth texture and a projection of its own, and the haze goes as far as the land does.
    float farDepth = texture2D(dhDepthTex0, uv).r;
    reach = float(dhRenderDistance);
    if (depth == 1.0 && farDepth < 1.0) away = length(placeOf(uv, farDepth, dhProjectionInverse));
#endif
    if (away >= 0.0) colour = mix(colour, fogColor, smoothstep(0.45, 1.0, mist * away / reach)); // the sky has no haze
    /* DRAWBUFFERS:0 */
    gl_FragData[0] = vec4(colour, 1.0);
}
