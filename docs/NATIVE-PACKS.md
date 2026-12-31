# Native Antimatter packs

Put a pack folder or ZIP in `shaderpacks` and choose it on the Shader Packs screen. The same add-on can switch between native packs and conventional Iris or OptiFine format packs. Use a single shader add-on.

## How selection works

A native pack has a UTF-8 `shaders/antimatter.json` manifest. It takes precedence even if the archive also includes conventional programs. The reader checks the manifest once and opens the functions it names. A malformed or unsupported manifest produces a load error. Without the manifest, the conventional reader handles the pack and its settings as before.

The v1 reader uses Antimatter's own manifest parser and pass planner. The material, frame table and sky are required. Functions live in GLSL files relative to `shaders/`. The loader generates device programs from these functions. No legacy stage files, properties, translation directives or shader options embedded in GLSL are required.

The renderer shares its normal terrain and water materials with Distant Land. One native graph supplies both the OpenGL and Vulkan programs. The game retains control of Fast Rendering and the shadow distance limit. Entering the Nether or End removes the outside sky and sun shadows. Blocks and lamp sources are mapped per pack, so changing packs also changes the lighting inputs.

## Supported subset

* Use `antimatter` version 1 and provide `material`, `sky` and a `frame` object with a file and size. Frame tables contain up to 4,096 entries.
* The active graph supports fragment passes, a screen output and up to nine images. It supports the color, depth, opaque depth, material and shadow inputs used by Cinema and Vivid. Custom material vertex stages, compute-only steps and separate normal targets require further renderer support.
* `"noise": true` gives every program of the pack `am_noise(vec3)`: a volume of noise of 64 cells a side that repeats without a seam, made once by the loader. Red: soft lumps in four sizes. Green, blue, alpha: round cells, 4, 8 and 16 a side, bright in the middle.
* A pass with `"history": true` keeps its picture for the next frame. Reading `"NAME.prev"` as an input (`AM_SAMPLE(NAME_prev, uv)`) gives the last one. `am_prevView`, `am_prevProj`, `am_moved` (how far the eye has gone since) and `am_frameIndex` tell where things stood then, `am_timeStep` how many seconds ago that was. Cinema puts its clouds together from sixteen frames this way.
* `"weather": "weather.glsl"` with `vec4 weather(AmDrop d)` draws rain and snow. `d.snow` tells them apart, `d.picture` is the game's texel, `d.uv`, `d.pos`, `d.dist` and `d.light` say where the place lies in its column and how much light falls on it. A finish that shades water itself paints over what falls in front of it. Where `AM_FALL_MASK` is defined, `AM_LOAD(material).b` says how much rain and `.a` how much snow that was, so it can be put back on top.
* `"glass": true` inside `"shadow"` lets stained glass, ice and slime color the sun. `am_sunGlass(pos)` returns that color in the material. Passes can read `shadow_opaque` (the sun map without what is see-through) and `shadow_color` beside `shadow`.
* Animals, players, dropped things, chests and the hand use the pack's own material with `AM_FIGURE` defined, in the same light as the land.
* A pack without a custom cloud stage keeps the game's clouds. Cinema draws clouds in its reduced-resolution sky pass.
* Low runs the material directly. Medium adds the screen passes and a sun shadow. High includes additional samples and lets more things cast. Shadow quality still observes the player's shared limit.
* Brightness, water clarity and haze use uniforms. Vivid always uses its 0.4 shadow softness setting, including with old settings files. Cinema also has shadow softness. Both have colored light strength; zero leaves the colors of placed lamps out.
* Driver compilation may still occur on first use. Prepared translations and subsequent loads can reuse Antimatter's caches. No driver binaries are part of the packs.

## Shadows of what moves

The land's part of the shadow map stays as it is while light, place and land stay the same. Whatever moves is drawn over it in every frame, and only the places it touched are put back. This holds on both versions:

* Entities, dropped items, vehicles and the player cast, and block entities such as chests. They are not chosen by kind but by how large they look from the eye (`pack/ShadowPick`): on Medium up to 64 entities within half the shadow distance and 32 block entities within 24 blocks, on High 160 within 0.6 of the distance and 80. What casts already keeps its place a little longer, so that no shadow comes and goes at the limit. The choice is made some 20 times a second.
* With nothing of the kind near, the land's map is used directly and nothing is drawn.
* In first person the player's shadow has a place of its own, the right eighth of the map, with more pixels to a block than anything else, because it is seen closest. The shadow program knows the player by `entityId` 1.
* Fire, glints, eyes, names and hitboxes do not cast.

On 1.21.1 two more things keep it cheap: what can neither be seen itself nor throw its shadow into the picture is not drawn, and above 250 frames a second the last map with the casters stays for up to 4 ms, as long as none of them moved more than 1 cm. Up to 250 frames a second every frame draws them.

`PackInfo.Shadow.most` holds the limit. It is 0 for conventional packs, where everything in reach casts as their properties say.

## Colored lamps

`blocks` puts lamps into groups and `lamps` gives a group its color as red, green and blue from 0 to 1, for at most 15 groups:

    "blocks": {"12": ["minecraft:soul_torch", "minecraft:soul_lantern"]},
    "lamps": {"12": [0.07, 0.79, 1.0]}

* `#include "/lib/lamps.glsl"` provides `vec3 lampColor(int id)`. The loader writes this file from the manifest, so held and placed lamps cannot differ.
* `am_lampTint(pos, normal, warm)` returns the color of the light that reaches a place. `pos` is relative to the camera along the axes of the world. Where no lamp with a color reaches, it returns `warm`. Multiply the block light by it. It costs one texture read, and none while no such lamp is in reach.
* A light source that is in no group, or in a group without a color, shines `warm`.
* The colors come from a volume of 64 x 32 x 64 cells of two blocks around the camera (`lamps/LampVolume`). The light of each group is spread from block to block like the light of the game, so walls keep it out. It fades to `warm` between 38 and 50 blocks from the camera, in height between 19 and 25. A thread of its own makes it again when a block changes that light depends on, a chunk arrives or the camera has moved.
* On 26.4.1 entities, particles and other things use the same colors. On 1.21.1 the game's own programs draw them, without these colors.
