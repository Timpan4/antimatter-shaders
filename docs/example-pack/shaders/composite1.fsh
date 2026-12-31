#version 120
// Smooths the picture over several frames, as many packs do.
#include "/lib/place.glsl"

uniform sampler2D colortex0, colortex5, depthtex0;
uniform mat4 gbufferProjectionInverse, gbufferModelViewInverse, gbufferPreviousModelView, gbufferPreviousProjection;
uniform vec3 cameraPosition, previousCameraPosition;
const bool colortex5Clear = false; // keeps its picture for the next frame
varying vec2 uv;

void main() {
    vec3 colour = texture2D(colortex0, uv).rgb;
    vec4 place = gbufferModelViewInverse * vec4(placeOf(uv, texture2D(depthtex0, uv).r, gbufferProjectionInverse), 1.0);
    place.xyz += cameraPosition - previousCameraPosition;
    place = gbufferPreviousProjection * (gbufferPreviousModelView * place);
    vec2 before = place.xy / place.w * 0.5 + 0.5;
    if (before == clamp(before, 0.0, 1.0)) colour = mix(colour, texture2D(colortex5, before).rgb, 0.8);
    /* DRAWBUFFERS:05 */
    gl_FragData[0] = vec4(colour, 1.0);
    gl_FragData[1] = vec4(colour, 1.0);
}
