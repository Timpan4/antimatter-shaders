// Where a pixel lies. uv: 0 to 1 across the screen, depth: what a depth texture says there.
// The result is in blocks, seen from the camera, in the direction of the view.
vec3 placeOf(vec2 uv, float depth, mat4 projectionInverse) {
    vec4 p = projectionInverse * vec4(vec3(uv, depth) * 2.0 - 1.0, 1.0);
    return p.xyz / p.w;
}
