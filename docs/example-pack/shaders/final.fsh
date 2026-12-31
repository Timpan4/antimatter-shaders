#version 120
#define WARMTH 0.05 // [0.0 0.05 0.1 0.15]
#define SOFT_CORNERS

uniform sampler2D colortex0;
uniform float viewWidth, viewHeight;
#ifdef ANTIMATTER_FULL_SIZE
uniform vec2 antimatterMove; // by which part of the screen this frame is moved
#endif
varying vec2 uv;

void main() {
    vec3 colour = texture2D(colortex0, uv).rgb;
#ifndef ANTIMATTER_FULL_SIZE
    // Softens edges. Not needed when the full size comes from several frames, they are smooth already.
    vec2 one = 0.5 / vec2(viewWidth, viewHeight);
    colour = 0.5 * colour + 0.25 * (texture2D(colortex0, uv + one).rgb + texture2D(colortex0, uv - one).rgb);
#endif
    colour *= vec3(1.0 + WARMTH, 1.0, 1.0 - WARMTH);
#ifdef SOFT_CORNERS
    vec2 place = uv;
#ifdef ANTIMATTER_FULL_SIZE
    place -= antimatterMove; // where this pixel lies without the movement: the dark corners stand still
#endif
    colour *= 1.0 - 0.3 * dot(place - 0.5, place - 0.5);
#endif
#ifndef ANTIMATTER_SHADERS
    colour = colour.brg; // never seen with Antimatter
#endif
    gl_FragColor = vec4(colour, 1.0);
}
