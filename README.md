<div align="center">
  <img src="src/main/resources/logo.png" width="128" alt="Hematic Gibs logo">
  <h1>Hematic Gibs</h1>
  <p><strong>Blood physics, persistent gore, painted equipment, and physical gibs for Minecraft 1.12.2.</strong></p>
  <p>
    <img alt="Minecraft 1.12.2" src="https://img.shields.io/badge/Minecraft-1.12.2-2f6f44?style=for-the-badge">
    <img alt="Forge 14.23.5.2860" src="https://img.shields.io/badge/Forge-14.23.5.2860-7b2d3b?style=for-the-badge">
    <img alt="Java 8" src="https://img.shields.io/badge/Java-8-b06a18?style=for-the-badge">
    <img alt="MixinBooter" src="https://img.shields.io/badge/MixinBooter-required-5b3a8c?style=for-the-badge">
    <img alt="Bundled Gibbed 1.0.5" src="https://img.shields.io/badge/Gibbed-1.0.5%20bundled-3a5f8c?style=for-the-badge">
  </p>
  <p><a href="#overview">Overview</a> | <a href="#installation">Installation</a> | <a href="#blood-system">Blood System</a> | <a href="#equipment">Equipment</a> | <a href="#bundled-gibbed">Bundled Gibbed</a> | <a href="#configuration">Configuration</a> | <a href="#licenses">Licenses</a></p>
</div>

---

## Overview

Hematic Gibs is one mod for Minecraft 1.12.2 that combines two projects in a single JAR. **Hematic** handles blood simulation, persistent surface stains, flowing spills, equipment blood, screen effects and the cleaning brush. **Gibbed**, modified and bundled right inside the same JAR, handles dismemberment by turning eligible dying entities into physical gib pieces.

Both mod source trees live in this repository. Hematic is under `src/main/java/dev/litewer/hematic`, and the bundled modified Gibbed source is under `src/main/java/fonnymunkey/gibbed`. The build produces one unified artifact:

```text
build/libs/hematic-gibs-1.12.2-forge-0.14.1.jar
```

> **One JAR, two Forge mod containers.** The JAR registers both `hematic` and `gibbed`. Remove any separate `Gibbed-*.jar` from your `mods` folder before installing this mod, or Forge will reject duplicate mod IDs.

## Highlights

| Area | What it does |
| --- | --- |
| Living blood simulation | Directional splatter for melee, heavy hits, headshots, arrows, falls and explosions. Ballistic droplets, 24x24 persistent surface canvases, wet flow fronts, wall runs, ceiling drips, drying and rain washing. |
| Creatures and footprints | Eight-region entity blood coatings, dripping, contact transfer, footprints and paw prints, staining and washing, with Mo' Bends animation support. |
| Equipment blood | Persistent 16x16 per-pixel blood maps on held and dropped items, weapons, shields, armor and stackable items. Armor blood renders at 4x resolution with smooth organic edges. |
| Screen effects | Smooth screen-edge blood vignette plus a brief high definition first person kill splatter with animated blood rivulets when a close kill splashes onto you. |
| Bundled Gibbed | Dynamic gibs for vanilla and modded models, optional gore textures and stains, particles, sounds, pushing physics, and Hematic blood bursts and landing stains. |
| Unified configuration | One `config/hematic.cfg` with `world`, `client` and `gibbed` categories. The old standalone `gibbed.cfg` is not used. |

---

## Installation

Hematic Gibs targets **Minecraft 1.12.2** on **Forge 14.23.5.2860** (older 14.23.5.2859 or newer should work) with **Java 8 bytecode**. It is designed for RLCraft Dregora and Cleanroom stacks and works with OptiFine, FoamFix, MixinBooter, Better Combat and RLCombat, Mo' Bends and Lycanites Mobs.

| Requirement | Details |
| --- | --- |
| Minecraft | 1.12.2 |
| Forge | 14.23.5.2860 baseline |
| Java | Java 8 or newer runtime, Java 8 bytecode target |
| MixinBooter for gibs | Required for the bundled Gibbed mixins, for example `-mixinbooter-11.12.jar` in RLCraft Dregora |
| Optional compatibility | Mo' Bends, LLibrary, Lycanites Mobs, GeckoLib 3, AzureLib, BallisticBlood through reflection |

1. Put `hematic-gibs-1.12.2-forge-0.14.1.jar` in your `mods` folder.
2. Remove any standalone `Gibbed-*.jar` from the same folder.
3. Launch the game once to generate `config/hematic.cfg`.
4. For multiplayer, install the same JAR on the server and every client.

Without MixinBooter, Hematic still loads and simulates blood, but bundled Gibbed parts stay disabled and deaths use normal vanilla animations plus Hematic's own gore.

---

## Blood System

### Combat and impacts

Every valid hit feeds the server simulation using the final post armor damage value. Blood volume scales with real damage without touching combat balance. Different damage types create different splatter patterns.

<p align="center">
  <img alt="Combat flow" src="https://img.shields.io/badge/HIT-Directional%20spray-c22b3b?style=for-the-badge">
  <img alt="Flight" src="https://img.shields.io/badge/FLIGHT-Ballistic%20drops-8c3c52?style=for-the-badge">
  <img alt="Surface" src="https://img.shields.io/badge/SURFACE-Persistent%20stains-6f2a3b?style=for-the-badge">
  <img alt="Cleanup" src="https://img.shields.io/badge/WATER-Dissolve%20and%20wash-2d6b8a?style=for-the-badge">
</p>

- **Melee and slashes** send a directional cone along the swing with back spray and a wound stream.
- **Heavy blows and headshots** add extra volume, wider spread and optional head gore above the target's head line.
- **Arrows and projectiles** carry blood along the shot and leave a streaming puncture wound.
- **Explosions** paint nearby walls and floors with a radial blast and deeper gore.
- **Falls** produce grounded splashes without a fake mid-air wound stream.

Every non-fall hit also deposits a small floor splash so blood starts pooling near the victim. Volume and gore scale with `world.bloodPerHp` and `world.brutality`. Impacts can use layered wet and squish sounds controlled by `world.bloodSounds`.

### Surfaces, puddles and flow

When a droplet hits the world it paints the touched block face's persistent canvas. Each face stores a **24x24 grid** of blood mass, wetness, pigment and age. Canvases are persisted to per-world `WorldSavedData`, synchronized to watching players and updated through a dirty budget so busy fights do not flood the network.

Fresh blood is wet. Wet spill fronts spread across the face, smear existing blood and pull over block edges to coat the next surface or drip down. Blood collects in pools, runs down walls, hangs from ceilings and dries over time. Rain washes exposed stains after `world.rainWashSeconds`, and `world.fadeSeconds` can remove stains after a delay or keep them forever when set to zero.

| Stage | What happens |
| --- | --- |
| Impact | Droplets collide with blocks or entities and deposit blood into the hit face. |
| Settle | The face canvas records mass, wetness, pigment and age for each cell. |
| Spread | Wet fronts smear blood, push outward and spill over edges and down walls. |
| Age | Blood dries, drips from ceilings, washes away in rain, or stays until cleaned. |

Support geometry comes from real 1.12 collision boxes, so fences, walls, gates, slabs, snow layers and partial blocks hold blood correctly. Removing or changing a supporting block updates or drops affected films instead of leaving blood floating in the air.

### Entities, footprints and palettes

Living entities carry an eight-region blood coating with wetness, pigment and sole pickup. Coated entities drip droplets, transfer blood on contact, leave footprints or paw prints, smear existing films while walking through them, and gradually dry or wash clean.

Bipeds and quadrupeds render blood on the correct body regions through an overlay that follows Mo' Bends animation matrices and respects player skin transparency. Other models use a whole-model fallback.

Blood uses one of seven palettes: `BLOOD`, `ENDER`, `SLIME`, `MAGMA`, `INK`, `ICHOR` and `SCULK`. Species profiles choose a fitting palette and volume automatically. Override any entity with `world.entityFluidProfiles`, for example:

```text
minecraft:enderman=ENDER,minecraft:blaze=MAGMA
```

The same pigment drives droplets, surface stains, item blood, gore, screen effects and bundled Gibbed gibs.

### Water, rain and cleaning

Droplets that hit water dissolve into short lived clouds and rings. Water volumes clean covered films and active flow fronts, rain washes exposed surfaces over time, and held items, armor, weapons, brushes and dropped items lose blood when submerged or rained on. Bloody item stacks also show puddles and drip effects while sitting on the ground.

---

## Equipment

Blood on equipment is stored on the item stack as a scalar amount, a pigment, a seed and a persistent **16x16 pixel map**. The map survives saves, inventory moves, drops, splits and merges.

| Equipment | Behavior |
| --- | --- |
| Held and dropped items | Item models render red sub-quads only for blooded texture pixels. Both faces of swords and blades render blood, blood sits slightly in front of the base model, and the enchantment glint pass is skipped so blood stays visible and hides glint on blooded pixels. |
| Worn armor | Armor generates a 4x resolution blood-only dynamic texture with bilinear map sampling, multi-octave coherent noise erosion, smooth alpha falloff and strict base texture alpha masking. Mo' Bends armor wrappers are supported. |
| Stackable items | Vanilla refuses to merge stacks with different NBT. Hematic detects failed cursor swaps, chest interactions and pickups, merges the stacks, and combines blood maps so the merged stack is bloody. Controlled by `world.itemStackMergeFix`. |
| Weapons and shields | Swords, tools and shields keep separate weapon blood with pigmentation and washing. Attacks can fling droplets from the blade and active blocking shields can catch blood from splashes. |

### Screen effects

Taking damage, low health or a heavy blood coating raises a smooth screen-edge vignette built from a 1024x1024 linear filtered texture. Opacity is controlled by `client.screenBlood` and `client.screenBloodOpacity`.

When a close-range kill splashes blood onto you, the server sends a small message and the client plays a brief first person kill splatter lasting about 2.8 seconds. It uses a high resolution procedural splat mask with animated running rivulets and leading droplets. All textures use linear filtering so nothing looks pixelated. Turn it off with `client.killScreenSplatter`.

Press **H** to toggle all blood visuals, and enable `client.performanceOverlay` for live surface, droplet and atlas diagnostics.

### Cleaning brush

The mod adds one utility item, `hematic:brush`.

Craft the brush with three planks and six wool blocks in the vanilla crafting table (three planks down the left column and wool filling the other two columns). Hold right click and move your camera left, right, up or down across a bloodied surface to scrub blood into the brush. Holding still does not clean anything. Scrubbing smears and gradually removes stains while filling the brush and wearing the bristles. Shift and right click on water, or use it while standing in water, rinses the brush clean and dissolves collected blood. The tooltip shows controls, bristle dirt percentage and rinse hint, and bristles tint with the absorbed fluid.

---

## Bundled Gibbed

The second half of Hematic Gibs is a modified copy of **Gibbed 1.0.5**. It captures the dying entity's renderer and model, splits the body into dynamic gib pieces, and simulates each piece as a client-side entity with velocity, gravity, drag, bouncing, water drag and rolling friction. Gibs inherit the victim's Hematic pigment and blood volume, emit palette matched bursts and gore, leave blood trails, splash on landing, and report exact landing hits to the server so the same persistent surface system records them.

| Feature | Details |
| --- | --- |
| Dynamic models | Generates gibs from vanilla model boxes with optional compatibility for Mo' Bends, LLibrary, Lycanites Mobs, GeckoLib 3 and AzureLib. A fallback generator rebuilds gibs from the renderer model when the entity was never rendered on screen. |
| Physics | Gib pieces collide with ground and water, slide and roll with momentum, and can be pushed by gibs, players and mobs. Lifetime, ground lifetime, collision width and push rules are configurable. |
| Textures and gore | Gibs keep entity textures or use Gibbed's generic gore texture, with optional random gore stains and configurable coverage. |
| Particles and sounds | Gib blood particles can use Hematic droplets or vanilla particles. Gibbed includes its own gib and landing sounds with adjustable volume and pitch. |
| Packaging | The same JAR registers the `hematic` and `gibbed` mod containers. Gibbed's old FermiumBooter core plugin is replaced by `fonnymunkey.gibbed.GibbedPlugin`, a Forge `FMLCorePlugin` implementing MixinBooter's `IEarlyMixinLoader`, so targets such as `EntityLivingBase` are transformed before they load. |

### How Hematic and Gibbed connect

Gibbed reaches Hematic through a reflective bridge called `GibbedHooks`, so standalone Gibbed builds still work without Hematic and Hematic stays safe when gibbing is disabled. All bundled Gibbed options live in `config/hematic.cfg` under the `gibbed` category and are pushed into Gibbed's config holder at startup.

Set `gibbed.enabled=false` to turn off all bundled Gibbed parts. Gibbed then spawns nothing and Hematic's server gib death burst is skipped, leaving normal death animations plus Hematic gore. To keep gib parts while disabling Hematic's extra gib blood bursts, trails and landing stains, keep `gibbed.enabled=true` and set `world.gibbedIntegration=false`.

By default the gib blacklist excludes slimes, magma cubes, the ender dragon, major Ice and Fire and Lycanites bosses, Defiled Lands bosses, `betternether:firefly`, `charm:spectre` and all `srparasites:*` entities. It supports `modid:*` wildcards and can be inverted into a whitelist.

---

## Commands and controls

All commands use the alias `/hem`, require operator permission level 2, and are available under `/hematic`.

| Command | What it does |
| --- | --- |
| `/hematic status` | Shows loaded surface count, physical droplet count, active spill fronts and last blood tick time. |
| `/hematic demo` | Fires a 12 volume blood burst from your eyes along your look direction. |
| `/hematic coat` | Applies an 8 volume blood coating to your body regions and soles. |
| `/hematic clear <radius>` | Removes films and active flows within 1 to 128 blocks and reports how many surfaces were removed. |

| Control | Action |
| --- | --- |
| `H` | Toggle Hematic blood visuals on and off. |
| Brush right click | Hold and sweep blocks to scrub blood into the brush. |
| Brush shift right click | Rinse the brush on water. |

---

## Configuration

Everything lives in `config/hematic.cfg`. Existing keys from earlier Hematic 1.12.2 builds keep their names, and bundled Gibbed options live in a dedicated `gibbed` category. On a dedicated server, `world` settings are server-side, while `client` and `gibbed` settings apply on the client.

### World settings

<details open>
<summary>Expand or collapse world category</summary>

| Key | Default | Range | Description |
| --- | --- | --- | --- |
| `bloodPerHp` | 1.2 | 0 to 5 | Blood volume per point of HP lost. Does not change damage. |
| `brutality` | 2.0 | 0.25 to 4 | Extra blood and gore volume multiplier for heavier splatter. |
| `gibbedIntegration` | true | bool | Connects Hematic to Gibbed events for extra bursts, trails, landing splashes and surface stains. |
| `gibbedBloodScale` | 2.5 | 0.25 to 8 | Blood burst multiplier when an entity is gibbed. |
| `itemStackMergeFix` | true | bool | Lets clean and bloody copies of stackable items merge, with the merged stack inheriting blood. |
| `bloodSounds` | true | bool | Layered wet and gore sounds on impacts, gibs, landings and brush work. |
| `entityDripping` | true | bool | Blood covered entities drip droplets onto the ground. |
| `physicalSamples` | 128 | 32 to 160 | Maximum simultaneous physical blood droplets. |
| `activeSpillBudgetMillis` | 0.9 | 0.2 to 1.0 | Per tick millisecond budget for spill front simulation. |
| `spillStepsPerTick` | 24 | 1 to 48 | Flow simulation steps attempted each tick. |
| `activeSpills` | 64 | 4 to 96 | Maximum concurrent wet spill fronts. |
| `maxSurfacesPerDimension` | 4096 | 64 to 16384 | Maximum stored stained block faces per dimension. |
| `maxSurfacesPerChunk` | 96 | 8 to 512 | Maximum stored stained faces per chunk. |
| `dryingSeconds` | 360 | 10 to 3600 | Seconds for surface blood to dry. |
| `footprintsAndTransfer` | true | bool | Entity contact transfer, footprints, paw prints and smearing. |
| `rainWashesBlood` | true | bool | Exposed blood surfaces are washed by rain. |
| `rainWashSeconds` | 45 | 5 to 600 | Seconds of exposed rainfall needed to wash a stain away. |
| `fadeSeconds` | 0 | 0 to 7200 | Stain lifetime after the last deposit. Zero keeps stains indefinitely. |
| `entityFluidProfiles` | empty | string | Entity palette overrides such as `minecraft:enderman=ENDER,minecraft:blaze=MAGMA`. |
| `spatterStyle` | REALISTIC | REALISTIC / ARCADE | Arcade throws more blood faster and wider with a larger mist on hits. |

</details>

### Client settings

<details open>
<summary>Expand or collapse client category</summary>

| Key | Default | Range | Description |
| --- | --- | --- | --- |
| `enabled` | true | bool | Show Hematic blood visuals. |
| `entityStains` | true | bool | Show blood coatings on entities. Data is still stored when hidden. |
| `gore` | true | bool | Show visual gore pieces on brutal hits and gibs. |
| `itemStains` | true | bool | Show blood on items, weapons, armor, dropped items and brush bristles. |
| `wetHighlights` | true | bool | Wet gloss highlights on fresh blood. |
| `smoothSpreading` | true | bool | Smoothly interpolate spill fronts between ticks. |
| `distanceLOD` | true | bool | Reduce droplet geometry at a distance. |
| `performanceOverlay` | false | bool | Show surface, droplet and atlas diagnostics in the corner. |
| `screenBlood` | true | bool | Show the screen-edge blood vignette when hurt, low on health or blood soaked. |
| `screenBloodOpacity` | 0.7 | 0 to 1 | Maximum opacity of the screen blood overlay. |
| `killScreenSplatter` | true | bool | Show the high definition first person kill splatter flash with running blood. |
| `bloodStyle` | REALISTIC | REALISTIC / PIXEL | Blood rendering style preference. |
| `renderer` | AUTO | AUTO / COMPATIBLE / NATIVE | Renderer backend preference. |
| `streamDetail` | 1 | 0 to 2 | Droplet and stream detail level. |
| `renderDistanceBlocks` | 48 | 8 to 128 | Maximum distance in blocks at which blood is drawn. |
| `maxVisibleSurfaces` | 256 | 16 to 512 | Maximum visible stained surfaces considered each frame. |
| `ribbonSamples` | 256 | 32 to 384 | Maximum simultaneous visible client droplets. |
| `puddleOpacity` | 1.0 | 0.1 to 1 | Surface blood opacity multiplier. |
| `puddleEdgeSoftness` | 0.0 | 0 to 1 | Softening of puddle edges. |
| `puddleOutlineStrength` | 0.0 | 0 to 1 | Outline strength around puddles. |
| `puddleBloodColor` | 940616 | hex RGB | Base blood color for puddles. |
| `puddleOutlineColor` | 21040a | hex RGB | Outline color for puddles. |

</details>

### Gibbed settings

<details open>
<summary>Expand or collapse gibbed category</summary>

> **Quick switches:** set `gibbed.enabled=false` to disable all bundled Gibbed parts. Keep it true and set `world.gibbedIntegration=false` if you want gibs but not Hematic's extra blood bursts, trails and landing stains.

| Key | Default | Range | Description |
| --- | --- | --- | --- |
| `enabled` | true | bool | Master switch for bundled Gibbed dismemberment. False uses normal deaths plus Hematic gore. |
| `playerGibChance` | 1.0 | 0 to 1 | Chance for a dying player to be gibbed. |
| `entityGibChance` | 1.0 | 0 to 1 | Chance for a dying mob to be gibbed. |
| `perGibSpawnChance` | 1.0 | 0 to 1 | Chance per gib piece once the entity is chosen to gib. At least one piece always spawns. |
| `explosionsAlwaysGib` | true | bool | Explosive deaths always gib regardless of entity chance. |
| `explosionsSpawnAllGibs` | true | bool | Explosive deaths spawn every gib piece. |
| `maxQueuedEntities` | 20 | 1 to 128 | Maximum dying entities queued for gibbing at once. |
| `entityBlacklist` | see below | string list | Entity registry names excluded from gibbing. Supports `modid:*` wildcards. |
| `entityBlacklistIsWhitelist` | false | bool | Treat the entity blacklist as a whitelist instead. |
| `gibLifetimeTicks` | 320 | 20 to 2000 | Total gib lifetime in ticks. |
| `gibGroundLifetimeTicks` | 120 | 20 to 2000 | Gib lifetime in ticks once resting on the ground. |
| `collisionWidthMultiplier` | 1.0 | 0 to 1 | Gib collision box width multiplier. |
| `pushGibs` | true | bool | Gibs can push other gibs on the ground. |
| `playersPushGibs` | true | bool | Players can push gibs on the ground. |
| `entitiesPushGibs` | true | bool | Other entities can push gibs on the ground. |
| `onlyCapturedEntities` | true | bool | Require captured render context for gibbing. Off screen fallback still runs. |
| `particles` | true | bool | Spawn gib blood particles. |
| `particleAmountScale` | 1.0 | 0.1 to 5 | Multiplier for gib particle count. |
| `sounds` | true | bool | Play bundled Gibbed sound effects on gibbing and landings. |
| `soundVolume` | 1.0 | 0 to 3 | Volume for Gibbed gib and landing sounds. |
| `soundPitch` | 0.9 | 0.3 to 2 | Pitch for Gibbed gib and landing sounds. |
| `landSounds` | true | bool | Play a sound when a gib lands. Requires `sounds`. |
| `goreTextures` | false | bool | Render all gibs with Gibbed's generic gore texture instead of entity textures. |
| `stainGibsWithGore` | true | bool | Overlay random gore patches on gibs that use entity textures. |
| `goreStainCoverage` | 20 | 0 to 100 | Percentage of the entity texture covered by gore stains. |

Default blacklist: `minecraft:slime`, `minecraft:magma_cube`, `minecraft:ender_dragon`, Ice and Fire dragons and bosses, Lycanites bosses and elementals, Defiled Lands bosses, `betternether:firefly`, `charm:spectre` and `srparasites:*`.

</details>

---

## Compatibility and performance

Hematic Gibs is built for large 1.12.2 modpacks such as RLCraft Dregora and Cleanroom. Hematic uses Forge events, `WorldSavedData`, `SimpleNetworkWrapper`, `DynamicTexture` and `Tessellator`. Its simulation is bounded by hard caps on droplets, flows, surfaces and per-tick milliseconds, and event pre-checks skip entities that are not blood active.

The bundled Gibbed code uses MixinBooter's early loader instead of a separate FermiumBooter coremod. Optional compatibility mixin configs are queued only when Mo' Bends, LLibrary, Lycanites Mobs, GeckoLib 3 or AzureLib is installed. Render capture data uses a small map pool with timed cleanup, gore stain textures are released when unused, and gib lifetimes and spawn counts are configurable.

On servers, Gibbed's mod container is client side only. Hematic stays safe on dedicated servers and uses reflection for Gibbed config access, so a server without the client side mixins still runs the blood simulation. Remove any separate standalone Gibbed JAR to avoid duplicate mod IDs.

---

## Build and project layout

This repository holds both mod source trees in one Gradle project.

```text
src/main/java/dev/litewer/hematic     Hematic source
src/main/java/fonnymunkey/gibbed     bundled modified Gibbed source
src/main/resources/assets/hematic    Hematic assets
src/main/resources/assets/gibbed     bundled Gibbed sounds and textures
src/main/resources/mixins.gibbed.*   bundled Gibbed mixin configs
```

Build and test offline with Java 8:

```bash
./gradlew clean test build --offline
```

Output:

```text
build/libs/hematic-gibs-1.12.2-forge-0.14.1.jar
```

The test suite runs 11 core physics tests in `CorePhysicsTest`. MixinGradle generates the bundled Gibbed mixin refmap during the build, and all license texts are copied into the JAR under `META-INF`.

See [PORT_COVERAGE.md](PORT_COVERAGE.md) for the original Hematic 1.20 to 1.12 class mapping and the systems intentionally left out of the port.

---

## Licenses and credits

### Hematic

**Hematic: Blood Physics** was created by **litewer**. Upstream repository: [github.com/Litewer/Hematic](https://github.com/Litewer/Hematic). Project page: [CurseForge](https://www.curseforge.com/minecraft/mc-mods/hematic).

Hematic is distributed under the **Hematic Custom License 1.0**, included in [LICENSE](LICENSE). Earlier MIT releases retain their MIT permissions in [LICENSE-LEGACY-MIT](LICENSE-LEGACY-MIT).

### Bundled Gibbed

**Mob-Dismemberment** was created by **iChun** at [github.com/iChun/Mob-Dismemberment](https://github.com/iChun/Mob-Dismemberment). **Gibbed** is maintained by **fonnymunkey and FermiumModding** at [github.com/FermiumModding/Gibbed](https://github.com/FermiumModding/Gibbed).

Gibbed is licensed under **LGPL-3.0-or-later**. The full texts are in [licenses/Gibbed/COPYING.LESSER](licenses/Gibbed/COPYING.LESSER) and [licenses/Gibbed/COPYING](licenses/Gibbed/COPYING). The bundled copy includes Hematic integration patches, and its source is part of this repository.

The brush scrubbing sound was converted from the MP3 track "brush-83215" by **freesound_community** on Pixabay. Credit: <https://pixabay.com/users/freesound_community-46691455/>

Full attribution and third party notices are in [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
