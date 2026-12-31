# Writing shader packs for Antimatter

This page is for people who write a shader pack or adapt one. Antimatter Shaders runs packs in the format of OptiFine and Iris, on Minecraft 1.21.1 (OpenGL)
and 26.4.1 (Vulkan), from the same files. A pack that runs there needs no change to run here.

It describes Antimatter Shaders 0.4.4 with Antimatter 0.5.13. Older versions run packs too, but have no Fast Rendering and do not know the names that begin with `antimatter`.

You should know a little GLSL. Everything else is explained as it comes. Every piece of code on this page stands in one of two folders beside it, and a
test loads both with every change to Antimatter:

* [first-pack](first-pack): two short programs, the pack of the first chapter.
* [example-pack](example-pack): light, haze, far land, smoothing over several frames, options, and everything a pack can say to Antimatter.

On GitHub, Code and then Download ZIP brings this page and both folders. They lie in `docs` and work in `shaderpacks` as they are.

1. [A pack in five minutes](#1-a-pack-in-five-minutes)
2. [How a frame is drawn](#2-how-a-frame-is-drawn)
3. [The example pack, step by step](#3-the-example-pack-step-by-step)
4. [What Antimatter does by itself](#4-what-antimatter-does-by-itself)
5. [What a pack can say to Antimatter](#5-what-a-pack-can-say-to-antimatter)
6. [What a pack must not do](#6-what-a-pack-must-not-do)
7. [Finding mistakes](#7-finding-mistakes)
8. [All names](#8-all-names)

## 1. A pack in five minutes

A pack is a folder in `shaderpacks` of the game, with a folder called `shaders` inside that holds everything. To give it to others, make a zip with
`shaders` at its top. A folder is easier while you write, because you can change a file and look at it at once.

Make `shaderpacks/first-pack/shaders` with two files. `final.vsh` places a rectangle over the screen and says where on it a pixel lies, from 0 to 1:

```glsl
// first-pack: final.vsh
#version 120
varying vec2 uv;

void main() {
    gl_Position = ftransform();
    uv = gl_MultiTexCoord0.xy;
}
```

`final.fsh` runs once for every pixel. It takes the finished picture out of `colortex0` and makes it a little warmer:

```glsl
// first-pack: final.fsh
#version 120
uniform sampler2D colortex0;
varying vec2 uv;

void main() {
    vec3 colour = texture2D(colortex0, uv).rgb;
    colour *= vec3(1.1, 1.0, 0.9);
    gl_FragColor = vec4(colour, 1.0);
}
```

Start the game and open a world. Press O on 1.21.1 or I on 26.4.1, choose `first-pack` and press Apply. Now change `0.9` to `0.5`, save the file and press R
in the game. The pack is read again and the picture is yellow.

With only these two files the game draws the world as it always does. Every program you add takes over one part of it.

## 2. How a frame is drawn

Programs run in this order. Those with a star may have up to 100 parts, called for example `composite`, `composite1`, `composite2`.

| Step | Programs | What they are for |
|---|---|---|
| 1 | `shadow`, then `shadowcomp`* | The world from the direction of the sun or moon, into the shadow map. |
| 2 | `prepare`* | Full screen, before the world. |
| 3 | `gbuffers_...`, `dh_terrain` | The world without water and glass. Far land comes before near land. |
| 4 | `deferred`* | Full screen, when everything solid is there. |
| 5 | `gbuffers_water`, `dh_water` and other translucent things, the hand | Over the result of step 4. |
| 6 | `composite`* | Full screen, over the finished world. |
| 7 | `final` | Full screen. Writes to the screen. |

In a pack without compute programs, `prepare` runs before `shadow` on 1.21.1, so do not read the shadow map there.

A program is a pair of files with the same name, `.vsh` for the corners and `.fsh` for the pixels. If a pack has no program for something, a more general one is
used, see [the table of programs](#programs). If there is none at all, the game draws it itself.

Programs write into buffers called `colortex0` to `colortex15`, each as large as the picture. A comment in the pixel program says into which:
`/* DRAWBUFFERS:05 */` means that `gl_FragData[0]` goes to `colortex0` and `gl_FragData[1]` to `colortex5`. The longer form
`/* RENDERTARGETS: 0,12 */` is needed for numbers above 9. Without either, output 0 goes to `colortex0`.

A full screen program may read a buffer it also writes. It reads what was there before it.

A `gbuffers` program can write to all of them but read only `colortex4` to `colortex15`. The names `colortex0` to `colortex3`, and their older ones, give it the
texture of what is being drawn, unless the pack puts a picture of its own there. OptiFine and Iris have the same rule. So what water needs from a `deferred`
program goes into 4 or higher. Do the same for `dh` programs.

All buffers are emptied at the beginning of a frame, unless the pack says `const bool colortex5Clear = false;`. That is how a pack keeps something for the
next frame.

Depth textures hold how far away a pixel is, from 0 (close) to 1 (nothing there). `depthtex0` has everything, `depthtex1` leaves water and glass out,
`depthtex2` leaves the hand out as well.

## 3. The example pack, step by step

### Light on the land

`gbuffers_terrain` draws all blocks. The corner program hands four things to the pixel program: the place in the texture, the light of the game, the
direction the side of the block looks in and its colour. `gl_Color` holds the green of grass and the soft shadows in corners.

```glsl
// example-pack: gbuffers_terrain.vsh
void main() {
    gl_Position = ftransform();
    uv = (gl_TextureMatrix[0] * gl_MultiTexCoord0).xy;
    light = (gl_TextureMatrix[1] * gl_MultiTexCoord1).xy;
    normal = normalize(gl_NormalMatrix * gl_Normal);
    tint = gl_Color;
}
```

The pixel program takes the game's own light, adds a little on sides that face the sun and takes a little from the others. `light.y` is the light of the sky, 0 in
caves, so those stay as they are.

```glsl
// example-pack: gbuffers_terrain.fsh
void main() {
    vec4 colour = texture2D(texture, uv) * tint;
    float sun = max(dot(normal, normalize(shadowLightPosition)), 0.0) * light.y * (1.0 - rainStrength);
    colour.rgb *= texture2D(lightmap, light).rgb * (1.0 + SUN * (sun - 0.5 * light.y));
    /* DRAWBUFFERS:0 */
    gl_FragData[0] = colour;
}
```

### An option for the player

A `#define` with a list of values behind it is an option. A `#define` without a value is a switch, and `//#define` is one that is off from the start.

```glsl
// example-pack: gbuffers_terrain.fsh
#define SUN 0.4 // [0.0 0.2 0.4 0.6 0.8]
```

If the same option stands in several files, it must have the same value in all of them. The page of options and the sliders are listed in
`shaders.properties`, the words for them in `lang/en_us.lang`:

```properties
# example-pack: shaders.properties
screen=SUN WARMTH SOFT_CORNERS
sliders=SUN WARMTH
```

```properties
# example-pack: lang/en_us.lang
option.SUN=Sunlight
option.SUN.comment=How much brighter the sides of blocks are that face the sun.
```

What the player chooses is written to `shaderpacks/example-pack.txt`. Your files are never changed.

### Haze

To know how far away a pixel is, take its place on the screen and its depth back through the projection. This is needed in almost every pack, so it has a file
of its own:

```glsl
// example-pack: lib/place.glsl
vec3 placeOf(vec2 uv, float depth, mat4 projectionInverse) {
    vec4 p = projectionInverse * vec4(vec3(uv, depth) * 2.0 - 1.0, 1.0);
    return p.xyz / p.w;
}
```

`#include "/lib/place.glsl"` puts it into another file. A path that begins with `/` counts from the folder `shaders`.

```glsl
// example-pack: composite.fsh
    float depth = texture2D(depthtex0, uv).r, reach = far, away = -1.0;
    if (depth < 1.0) away = length(placeOf(uv, depth, gbufferProjectionInverse));
```

### Far land

With Distant Land the game shows land beyond the render distance. There are two ways for a pack.

**Do nothing.** A pack without the programs `dh_terrain` and `dh_water` still shows far land. Its programs `gbuffers_terrain` and `gbuffers_water` draw it, into the
same depth as everything else. They need no change, because they are told the same things as for near blocks:

* the texture is white and the colour of the block is in `gl_Color`,
* `mc_Entity.x` is the number from `block.properties` for stone, dirt, grass, sand, snow, leaves and water,
* the light is in `gl_MultiTexCoord1` and `lightmap` as always,
* `at_midBlock`, `at_tangent` and `mc_midTexCoord` say nothing useful there,
* `far` is the distance the land reaches, up to 4096 blocks, so haze that is made with `far` moves out with it. The land can become shorter while playing, when the
  computer is busy.

The shadow map does not reach that far. Give everything beyond `shadowDistance` full light, or far land is dark.

**Draw it yourself.** Add `dh_terrain` and `dh_water`. The names are those of Iris for the mod Distant Horizons, and one pair of programs serves both. Then

* `DISTANT_HORIZONS` is defined while there is far land,
* far land has a depth texture of its own, `dhDepthTex0` (`dhDepthTex1` without its water), because it reaches further than the normal one,
* `dhProjectionInverse` belongs to that depth, not `gbufferProjectionInverse`,
* `dhRenderDistance` is how far the land goes, in blocks, and `dhNearPlane` and `dhFarPlane` are where its depth begins and ends.

Far land has a colour for every block and no texture. Its programs are those for near blocks without the texture:

```glsl
// example-pack: dh_terrain.fsh
    vec4 colour = tint; // far land has a colour for every block and no texture
```

The haze looks for near land first, then for far land, and leaves the sky alone:

```glsl
// example-pack: composite.fsh
#ifdef DISTANT_HORIZONS
    // Far land has a depth texture and a projection of its own, and the haze goes as far as the land does.
    float farDepth = texture2D(dhDepthTex0, uv).r;
    reach = float(dhRenderDistance);
    if (depth == 1.0 && farDepth < 1.0) away = length(placeOf(uv, farDepth, dhProjectionInverse));
#endif
    if (away >= 0.0) colour = mix(colour, fogColor, smoothstep(0.45, 1.0, mist * away / reach)); // the sky has no haze
```

Always ask `dhNearPlane`, `dhFarPlane` or `dhProjectionInverse` for the far depth. Numbers that were tried out with one mod are wrong with another.

Antimatter removes far land chunk by chunk where real blocks are drawn, but only up to about 60 percent of the render distance. Further out both are there, so that a
pack can let the edge of near land fade and far land shows through. Solid land does not mind, because near land is drawn over it. Water has to step aside by itself:

```glsl
// example-pack: dh_water.fsh
    // From about 60 percent of the render distance on, far land lies under the real chunks as well. Where a real block lies, this water would cover it.
    if (texture2D(depthtex1, gl_FragCoord.xy / vec2(viewWidth, viewHeight)).r < 1.0) discard;
```

### A value of your own

`mist` in the haze above is not a value of the game. The pack makes it in `shaders.properties` out of others, once in every frame:

```properties
# example-pack: shaders.properties
uniform.float.mist=smooth(1.0 + 0.6 * rainStrength, 4.0)
```

`smooth` lets it follow within 4 seconds. A program asks for it like for any other value, with `uniform float mist;`. Work that is the same for every pixel belongs
here: it is done once and not millions of times.

### Smoothing over several frames

`composite1` finds out where a pixel was in the last frame and mixes the two pictures. That is what most packs call TAA. `colortex5` keeps the picture.

```glsl
// example-pack: composite1.fsh
    vec4 place = gbufferModelViewInverse * vec4(placeOf(uv, texture2D(depthtex0, uv).r, gbufferProjectionInverse), 1.0);
    place.xyz += cameraPosition - previousCameraPosition;
    place = gbufferPreviousProjection * (gbufferPreviousModelView * place);
    vec2 before = place.xy / place.w * 0.5 + 0.5;
    if (before == clamp(before, 0.0, 1.0)) colour = mix(colour, texture2D(colortex5, before).rgb, 0.8);
```

## 4. What Antimatter does by itself

### Only what is needed runs

A buffer that no program reads is not made. A full screen program whose result nobody reads does not run. The shadow map is drawn when a program reads it, and only
again when something in it has changed. `#ifdef` and options are worked out before that, so a switched off effect costs nothing.

### Fast Rendering

Nearly everything a pack does costs time per pixel. With Fast Rendering the pack draws a smaller picture, and every frame is moved by another part of a pixel.
Antimatter puts the full size together from the last frames. The player finds it in Video Settings, Advanced, on computers with a graphics card of their own.
Beside Distant Horizons it does nothing.

On Auto the pack draws half of the width and height in a window of 1080 to 2160 lines, more in a smaller one and 0.4 in a larger one. The player can also choose
between 67 and 25 percent. At 25 a window of 2560 x 1440 gives the pack 640 x 360 pixels, so a buffer of a quarter of that has only 160 x 90.

It works with packs that know nothing about it. Antimatter looks at what a program does, never at the name of a pack:

* **Movement.** A pack that moves its picture by parts of a pixel itself stands still meanwhile. `frameCounter` and every custom uniform made of it do not change in
  the programs that place corners. In pixel programs `frameCounter` goes on, so noise may use it.
* **Mixing.** The last `composite` program that uses `gbufferPreviousProjection` and reads a buffer that it also writes and that is never emptied is taken for the one
  that mixes frames. There `gbufferPreviousProjection` leads out of the screen, so the program finds no last frame and passes the new picture on.
  One that keeps a brightness in the alpha of that buffer and divides colours by it goes on mixing.
* **Own scale.** An option called ResolutionScale, RENDER_SCALE or alike that makes the land smaller is set to its largest value.
* **Large pixels.** A pack whose last programs round places on the screen to blocks larger than a pixel (`floor(uv * n) / n`) keeps its full size on Auto.

If the finished picture turns black again and again, Fast Rendering switches itself off for that pack and writes it into the log. Another choice in Video Settings
tries it again. See [Finding mistakes](#7-finding-mistakes).

In full screen programs, `gbufferProjection`, its inverse and `gbufferPreviousProjection` hold the movement of this frame. A place worked out with them is right.
`viewWidth`, `viewHeight` and `textureSize` are the size of the small picture.

## 5. What a pack can say to Antimatter

None of this is needed. It helps where a program cannot be recognised, or where a pack can leave work out.

| Name | Where | What it does |
|---|---|---|
| `ANTIMATTER_SHADERS` | `#ifdef` | Always defined with Antimatter. |
| `ANTIMATTER_FULL_SIZE` | `#ifdef` | Defined while the full size is put together from smaller pictures. |
| `antimatter.fullSize` | `shaders.properties` | `false`: always draw the full size. A number from 0.25 to 1: the part of the width and height to draw. |
| `antimatter.mixes` | `shaders.properties` | The program that mixes frames, or `none`. |
| `antimatterMove` | `uniform vec2` | By which part of the screen this frame is moved. |

The player goes first: a size chosen as Fast Rendering or Render Scale in Video Settings is used instead of `antimatter.fullSize`.

```properties
# example-pack: shaders.properties
antimatter.fullSize=0.6
# composite1 mixes the picture with the last one. With Antimatter it finds nothing there, so nothing is mixed twice.
antimatter.mixes=composite1
```

The full size is smooth already, so a pack can leave its own softening of edges out:

```glsl
// example-pack: final.fsh
#ifndef ANTIMATTER_FULL_SIZE
    // Softens edges. Not needed when the full size comes from several frames, they are smooth already.
    vec2 one = 0.5 / vec2(viewWidth, viewHeight);
    colour = 0.5 * colour + 0.25 * (texture2D(colortex0, uv + one).rgb + texture2D(colortex0, uv - one).rgb);
#endif
```

Something that is fixed to the screen, like dark corners, moves with the picture unless the movement is taken out:

```glsl
// example-pack: final.fsh
#ifdef ANTIMATTER_FULL_SIZE
    place -= antimatterMove; // where this pixel lies without the movement: the dark corners stand still
#endif
```

## 6. What a pack must not do

* **Take the size of a buffer for the size of the window.** It may be a quarter of it, and it may change while playing. Lines that are one pixel wide become wider.
* **Read the last frame without asking whether the place is on the screen.** `if (before == clamp(before, 0.0, 1.0))` is enough. Ask before you read or calculate with
  the place, also with `texelFetch`: a place far outside can give values that are no numbers, and multiplying them by 0 does not remove them.
* **Be darker or brighter without a last frame than with one.** Some mixing programs cut the new colour off at 1 and get strong lights back from the last frames only.
  The first frame after a jump is then too dark, and an automatic exposure goes wrong for as long as there is no last frame.
* **Work out the depth of far land with fixed numbers.** See [Far land](#far-land).
* **Rely on what one driver forgives.** On 26.4.1 programs are compiled for Vulkan, by the same compiler on every computer. A mistake shows on all of
  them, not only on some.
* **Use names that begin with `am_`, or with `am` and a capital letter.** They belong to Antimatter.

## 7. Finding mistakes

**A program does not compile.** The pack goes on without it and the list of packs says how many failed. Click that line. It shows the message, the file and the line of
your pack, with included files taken into account. Copy Report puts everything on the clipboard. The same text is in `logs/latest.log`.

**The picture is wrong.** On 26.4.1, start the game with `-Dantimatter_shaders.dump=300`. After every 300 frames all buffers are saved as pictures in
`antimatter/dump`, with `values.txt` for the smallest and largest number in each and how many are no number at all. Look for the first buffer that is wrong. The
program that writes it has the mistake.

**It is slow.** On 26.4.1, start the game with `-Dantimatter_shaders.watch=10`. Every 10 seconds the log gets a table of what each program costs in
milliseconds.

**Nothing changes after R.** Look at the option files: a value in `shaderpacks/NAME.txt` goes before the one in your program.

**Common causes**

| What you see | Look at |
|---|---|
| Black picture | A division by 0, or `pow` and `sqrt` of a negative number. One such pixel spreads through blur and exposure. |
| The picture smears when you turn | The place in the last frame. Add the movement of the camera, as `composite1` does. |
| Far land is white or missing | `gbufferProjectionInverse` used with `dhDepthTex0`. |
| Light areas with stairs for edges on near water | `dh_water` without the line that lets it step aside, see [Far land](#far-land). |
| Thin line in the middle or at the edge | Reading half a pixel aside. Use `(gl_FragCoord.xy) / vec2(viewWidth, viewHeight)` or `texelFetch`. |
| Every second frame is black | A program that keeps something in its own last frame and got a value that is no number, for example from `0.0 / 0.0` or the root of a negative number. |
| Only wrong with Fast Rendering | A size in pixels that should be a part of the screen, or the mixing program. Name it with `antimatter.mixes`. |

## 8. All names

Names that are not listed here, or that the pack makes itself, work as described for OptiFine and Iris.

### Programs

`.vsh` and `.fsh` are needed. For the Nether put them into `shaders/world-1`, for the End into `shaders/world1`; what is missing there is not taken from the
folder above.

| Also possible | On 1.21.1 | On 26.4.1 |
|---|---|---|
| `.gsh` | Yes. For blocks only in a pack that also has compute programs, `image.NAME` or `bufferObject.N`. | Yes |
| `.csh`, with `composite_a.csh` and so on for more than one | With OpenGL 4.3 or newer. Without it the pack stays off and the list of packs says why. | Yes |
| `.tcs`, `.tes` | No | Yes |

If the program on the left is missing, the one on the right is used.

| Program | Draws | Else |
|---|---|---|
| `gbuffers_basic` | Lines and plain colour | the game itself |
| `gbuffers_line` | The outline of the block you look at, fishing lines | `gbuffers_basic` |
| `gbuffers_textured` | Anything with a texture | `gbuffers_basic` |
| `gbuffers_textured_lit` | Anything with a texture and light | `gbuffers_textured` |
| `gbuffers_skybasic` | Sky, stars | `gbuffers_basic` |
| `gbuffers_skytextured` | Sun, moon, the sky of the End | `gbuffers_textured` |
| `gbuffers_clouds` | Clouds | `gbuffers_textured` |
| `gbuffers_terrain` | Blocks | `gbuffers_textured_lit` |
| `gbuffers_terrain_solid` | Blocks without holes | `gbuffers_terrain` |
| `gbuffers_terrain_cutout` | Leaves, grass and the like | `gbuffers_terrain` |
| `gbuffers_water` | Water, stained glass, ice | `gbuffers_terrain` |
| `gbuffers_damagedblock` | Cracks of a block being broken | `gbuffers_terrain` |
| `gbuffers_block` | Chests, signs and other blocks that move | `gbuffers_terrain` |
| `gbuffers_block_translucent` | Those of them that light goes through | `gbuffers_block` |
| `gbuffers_beaconbeam` | The beam of a beacon | `gbuffers_textured` |
| `gbuffers_item` | Items lying around | `gbuffers_textured_lit` |
| `gbuffers_entities` | Mobs, players, item frames | `gbuffers_textured_lit` |
| `gbuffers_entities_translucent` | Those that light goes through | `gbuffers_entities` |
| `gbuffers_entities_glowing` | With the glowing effect | `gbuffers_entities` |
| `gbuffers_lightning` | Lightning, beams of the dragon | `gbuffers_entities` |
| `gbuffers_armor_glint` | The shimmer of enchanted things | `gbuffers_textured` |
| `gbuffers_spidereyes` | Eyes that shine in the dark | `gbuffers_textured` |
| `gbuffers_particles` | Particles | `gbuffers_textured_lit` |
| `gbuffers_particles_translucent` | Those that light goes through | `gbuffers_particles` |
| `gbuffers_weather` | Rain and snow | `gbuffers_textured_lit` |
| `gbuffers_hand` | The hand and what it holds | `gbuffers_textured_lit` |
| `gbuffers_hand_water` | Glass and the like in the hand | `gbuffers_hand` |
| `dh_terrain` | Far land | see [Far land](#far-land) |
| `dh_water` | Its water | see [Far land](#far-land) |
| `shadow` | Everything, for the shadow map | |
| `shadow_solid`, `shadow_cutout`, `shadow_water`, `shadow_entities`, `shadow_block` | Only that part of it | `shadow` |

Full screen: `shadowcomp`, `prepare`, `deferred`, `composite` and `final`. All but `final` go up to 99. Two more run first: `setup`, once when the pack is loaded, and
`begin`, at the start of every frame. On 1.21.1 these two need a pack with compute programs, `image.NAME` or `bufferObject.N`.

### Textures

| Name | What it holds |
|---|---|
| `texture`, `gtexture`, `tex` | The texture of what is being drawn. |
| `lightmap` | The game's light, by light of blocks across and of the sky up. |
| `normals`, `specular` | The maps a resource pack brings with it, neutral ones without. |
| `colortex0` to `colortex15` | The pack's buffers. Older names: `gcolor`, `gdepth`, `gnormal`, `composite`, `gaux1` to `gaux4` for 0 to 7. A `gbuffers` program reads only 4 to 15. |
| `depthtex0`, `depthtex1`, `depthtex2` | Depth of everything, without translucent things, and without those and the hand. |
| `dhDepthTex0`, `dhDepthTex1` | Depth of far land, and without its water. 1 everywhere when there is none. |
| `shadowtex0`, `shadowtex1` | The shadow map, and without translucent things. |
| `shadowcolor0`, `shadowcolor1` | Colours of the shadow map. |
| `noisetex` | Random numbers, 256 by 256 or as `noiseTextureResolution` says. |

Constants in any pixel program set them up:

| Constant | Example | Without it |
|---|---|---|
| `colortexNFormat` | `const int colortex2Format = RGBA16F;`, in a comment as below | `RGBA8` |
| `colortexNClear` | `const bool colortex5Clear = false;` | `true` |
| `colortexNClearColor` | `const vec4 colortex3ClearColor = vec4(0.0);` | Buffer 0 the fog, 1 white, others 0 |
| `colortexNMipmapEnabled` | `const bool colortex0MipmapEnabled = true;` | `false`, for the program it stands in |
| `shadowMapResolution` | `const int shadowMapResolution = 2048;` | 1024 |
| `shadowDistance` | `const float shadowDistance = 128.0;` | 160 |
| `sunPathRotation` | `const float sunPathRotation = -30.0;` | 0 |

Write each on a line of its own that begins with `const`. Formats are names that no compiler knows, so those lines stand between a `/*` and a `*/` that have
lines of their own:

```glsl
/*
const int colortex0Format = R11F_G11F_B10F;
const int colortex2Format = RGBA16F;
*/
```

### Attributes of a corner

| Name | Type | |
|---|---|---|
| `gl_Vertex`, `gl_Color`, `gl_Normal` | vec4, vec4, vec3 | Place, colour and direction. |
| `gl_MultiTexCoord0`, `gl_MultiTexCoord1` | vec4 | Place in the texture, light. |
| `mc_Entity` | vec4 | `x`: number of the block from `block.properties`. |
| `mc_midTexCoord` | vec4 | Middle of the block's picture in the texture. |
| `at_tangent` | vec4 | Direction in which the texture runs. |
| `at_midBlock` | vec4 | From the corner to the middle of the block, in 1/64 block. `w`: the light the block gives. |

The names from Minecraft 1.17 on (`vaPosition`, `vaColor`, `vaUV0`, `vaUV2`, `vaNormal`, `modelViewMatrix`, `projectionMatrix`, `chunkOffset` and so on) work as well.

### Values

Write `uniform`, the type and the name, and the value is there. What the player has not got, as hearts in creative mode, is -1. Values that begin with a
version of the game exist only there. More can be made, see
[A value of your own](#a-value-of-your-own).

**Matrices**

| Name | Type | |
|---|---|---|
| `gbufferModelView` | mat4 | World to view, without the camera's place. |
| `gbufferModelViewInverse` | mat4 | View to world. |
| `gbufferProjection` | mat4 | View to screen. |
| `gbufferProjectionInverse` | mat4 | Screen to view. |
| `gbufferPreviousModelView` | mat4 | `gbufferModelView` of the last frame. |
| `gbufferPreviousProjection` | mat4 | `gbufferProjection` of the last frame. |
| `shadowModelView` | mat4 | World to the view of the light. |
| `shadowModelViewInverse` | mat4 | Back. |
| `shadowProjection` | mat4 | View of the light to the shadow map. |
| `shadowProjectionInverse` | mat4 | Back. |
| `dhProjection` | mat4 | View to screen for far land. |
| `dhProjectionInverse` | mat4 | Back. Belongs to `dhDepthTex0`. |
| `dhPreviousProjection` | mat4 | `dhProjection` of the last frame. |

**Camera and picture**

| Name | Type | |
|---|---|---|
| `cameraPosition` | vec3 | Place of the camera in the world. Small steps get lost far from the middle of the world, use the next two there. |
| `cameraPositionInt` | ivec3 | The whole blocks of it. |
| `cameraPositionFract` | vec3 | The rest, 0 to 1. |
| `previousCameraPosition` | vec3 | The same of the last frame. |
| `previousCameraPositionInt` | ivec3 |  |
| `previousCameraPositionFract` | vec3 |  |
| `eyePosition` | vec3 | Place of the player's eyes in the world, also when the camera is behind. |
| `relativeEyePosition` | vec3 | Camera minus eyes. |
| `eyeAltitude` | float | Height of the eyes. |
| `playerLookVector` | vec3 | Direction the player looks in, in the world. |
| `playerBodyVector` | vec3 | The same. |
| `near` | float | Where the depth textures begin, in blocks. |
| `far` | float | The render distance in blocks. With far land and no program for it in the pack, how far the land goes, up to 4096. |
| `viewWidth` | float | Width of the picture that is drawn. |
| `viewHeight` | float | Its height. |
| `aspectRatio` | float | Width by height. |
| `antimatterMove` | vec2 | By which part of the screen this frame is moved, see [chapter 5](#5-what-a-pack-can-say-to-antimatter). |
| `centerDepthSmooth` | float | Depth in the middle of the screen, following slowly. |
| `screenBrightness` | float | The player's Brightness, 0 to 1. |
| `hideGUI` | bool | F1 was pressed. |
| `firstPersonCamera` | bool |  |
| `isSpectator` | bool |  |
| `currentColorSpace` | int | Always 0. |
| `textureFilteringMode` | int | 26.4.1: the game's setting, 0 none, 1 RGSS, 2 anisotropic. |
| `isChangingRealtimeSetting` | bool | 26.4.1: always false. |

**Far land**

| Name | Type | |
|---|---|---|
| `dhNearPlane` | float | Where the depth of far land begins, in blocks. |
| `dhFarPlane` | float | Where it ends. |
| `dhRenderDistance` | int | How far the land goes, in blocks. |

**Time and sky**

| Name | Type | |
|---|---|---|
| `worldTime` | int | 0 to 23999, 6000 is noon. |
| `worldDay` | int | Days so far. |
| `moonPhase` | int | 0 to 7, 0 is full. |
| `sunAngle` | float | 0 to 1, 0 is sunrise, 0.25 noon, 0.5 sunset. |
| `shadowAngle` | float | The same for the sun or moon that casts shadows, 0 to 0.5. |
| `sunPosition` | vec3 | Direction to the sun in the view, 100 long. |
| `moonPosition` | vec3 | To the moon. |
| `shadowLightPosition` | vec3 | To the one of the two that casts shadows. |
| `upPosition` | vec3 | Upwards. |
| `frameCounter` | int | Number of the frame, 0 to 720719, then from 0 again. |
| `frameTime` | float | Seconds since the last frame. |
| `frameTimeCounter` | float | Seconds since the start, from 0 again after an hour. |
| `currentDate` | ivec3 | Year, month, day. |
| `currentTime` | ivec3 | Hour, minute, second. |
| `currentYearTime` | ivec2 | 26.4.1: seconds since the year began, seconds until it ends. |
| `skyColor` | vec3 | The game's colour of the sky. |
| `cloudHeight` | float | Height of the clouds. |
| `cloudTime` | float | How far the clouds have moved. |

**Weather and fog**

| Name | Type | |
|---|---|---|
| `rainStrength` | float | 0 to 1. |
| `wetness` | float | `rainStrength`, following slowly. |
| `thunderStrength` | float | 0 to 1. |
| `fogColor` | vec3 | The game's colour of the fog. |
| `fogStart` | float | Where the game's fog begins, in blocks. |
| `fogEnd` | float | Where it is full. |
| `fogDensity` | float | For fog in water and lava, 0 in air. |
| `fogMode` | int | 0 without fog, 9729 for fog between start and end. |
| `fogShape` | int | 0 round, 1 like a cylinder, -1 without fog. |
| `lightningBoltPosition` | vec4 | 26.4.1: from the camera to a lightning bolt, `w` is 1 while there is one. 1.21.1: always 0. |
| `endFlashIntensity` | float | 26.4.1: how strong the flash in the End is. 1.21.1: always 0. |
| `previousEndFlashIntensity` | float | 26.4.1: of the last frame. |
| `endFlashPosition` | vec3 | 26.4.1: direction to it in the view. |

**Place in the world**

| Name | Type | |
|---|---|---|
| `isEyeInWater` | int | 0 air, 1 water, 2 lava, 3 powder snow. |
| `eyeBrightness` | ivec2 | Light of blocks and of the sky at the eyes, 0 to 240. |
| `eyeBrightnessSmooth` | ivec2 | The same, following slowly. |
| `ambientLight` | float | Light of the dimension itself. |
| `bedrockLevel` | int | Lowest height of the world. |
| `heightLimit` | int | How many blocks high it is. |
| `logicalHeightLimit` | int | Up to where things like portals work. |
| `hasCeiling` | bool | The Nether has one. |
| `hasSkylight` | bool | The Overworld has it. |
| `biome` | int | Number of the biome, compare it with `BIOME_PLAINS` and so on in custom uniforms. |
| `biome_category` | int | Compare with `CAT_DESERT` and so on. |
| `biome_precipitation` | int | 0 none, 1 rain, 2 snow. |
| `temperature` | float | Of the biome. |
| `rainfall` | float | Of the biome. |
| `heavyFog` | bool | A boss or the biome makes thick fog. |

**Player**

| Name | Type | |
|---|---|---|
| `nightVision` | float | 0 to 1. |
| `blindness` | float | 0 to 1. |
| `darknessFactor` | float | Effect of the Warden, 0 to 1. |
| `darknessLightFactor` | float | Its beat. |
| `playerMood` | float | 0 to 1, how close a cave sound is. |
| `constantMood` | float | 26.4.1: the same, staying at 1 until the sound has come. |
| `currentPlayerHealth` | float | 0 to 1. |
| `maxPlayerHealth` | float | In half hearts. |
| `currentPlayerAir` | float | 0 to 1. |
| `maxPlayerAir` | float |  |
| `currentPlayerHunger` | float | 0 to 1. |
| `maxPlayerHunger` | float |  |
| `currentPlayerArmor` | float | 0 to 1. |
| `maxPlayerArmor` | float |  |
| `heldItemId` | int | Number from `item.properties` of what is in the main hand, -1 for none. |
| `heldItemId2` | int | In the other hand. |
| `heldBlockLightValue` | int | Light of the thing in the main hand, 0 to 15. |
| `heldBlockLightValue2` | int | In the other hand. |
| `heldBlockLightColor` | vec3 | Always white. |
| `heldBlockLightColor2` | vec3 | Always white. |
| `isRightHanded` | bool |  |
| `isElytraFlying` | bool |  |
| `is_sneaking` | bool |  |
| `is_sprinting` | bool |  |
| `is_hurt` | bool |  |
| `is_invisible` | bool |  |
| `is_burning` | bool |  |
| `is_on_ground` | bool |  |
| `is_alive` | bool |  |
| `isRiding` | bool | 26.4.1. |
| `vehicleId` | int | 26.4.1: number from `entity.properties` of what the player rides, -1 for none. |
| `relativeVehiclePosition` | vec3 | 26.4.1: camera minus its place. |
| `vehicleLookVector` | vec3 | 26.4.1: the direction it looks in. |
| `vehicleInWater` | bool | 26.4.1. |
| `feetInWater` | bool | 26.4.1. |
| `inSwimmingAnimation` | bool | 26.4.1. |
| `currentSelectedBlockId` | int | 26.4.1: number from `block.properties` of the block the player looks at. |
| `currentSelectedBlockPos` | vec3 | 26.4.1: its middle, from the camera. |

**What is being drawn**

| Name | Type | |
|---|---|---|
| `renderStage` | int | Compare with `MC_RENDER_STAGE_SUN` and so on. |
| `entityId` | int | Number from `entity.properties`. |
| `blockEntityId` | int | Number from `block.properties`, for chests and the like. |
| `currentRenderedItemId` | int | Number from `item.properties`. |
| `entityColor` | vec4 | Red of a hurt mob, white of a creeper, strength in the alpha. |
| `atlasSize` | ivec2 | Size of the texture with all blocks, 0 when another is bound. |
| `spriteBounds` | vec4 | Always the whole texture. |
| `alphaTestRef` | float | Pixels with less alpha are left out. |
| `instanceId` | int | Always 0. |
| `bossBattle` | int | 26.4.1: 0 none, 1 another boss, 2 the dragon, 3 the Wither, 4 a raid. 1.21.1: always 0. |

### Macros

| Name | Value |
|---|---|
| `ANTIMATTER_SHADERS` | 1 |
| `ANTIMATTER_FULL_SIZE` | Defined while the full size is put together from several frames. |
| `DISTANT_HORIZONS` | Defined while there is far land and the pack has `dh_terrain`. |
| `IS_IRIS` | Defined, because packs ask it for the newer half of the format. On 26.4.1 also `IRIS_VERSION`, 11205. |
| `MC_VERSION` | 12101 on 1.21.1, 260401 on 26.4.1 |
| `MC_GL_VERSION`, `MC_GLSL_VERSION` | 460 for 4.6 |
| `MC_OS_WINDOWS`, `MC_OS_LINUX`, `MC_OS_MAC`, `MC_OS_OTHER` | One of them is defined. |
| `MC_GL_VENDOR_...`, `MC_GL_RENDERER_...` | The maker of the graphics card and its kind, for example `MC_GL_VENDOR_INTEL`. |
| `MC_RENDER_STAGE_...` | For `renderStage`. |
| `MC_HAND_DEPTH` | 0.125, the hand's depth is pressed together by this. |
| `MC_NORMAL_MAP`, `MC_SPECULAR_MAP` | Defined. |
| `MC_RENDER_QUALITY`, `MC_SHADOW_QUALITY` | 1.0 |
