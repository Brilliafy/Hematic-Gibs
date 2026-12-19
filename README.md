# Hematic Gibs

**Blood physics, persistent stains, painted equipment, and physical gibs for Minecraft 1.12.2 on Forge and Cleanroom.**

Hematic Gibs is a unified mod that combines two projects in one JAR: Hematic, a full blood simulation and visual overhaul, and a modified copy of Gibbed, a dismemberment system that breaks dying mobs into physical gib pieces. Both source trees live in this repository.

[Open the full HTML documentation](README.html) for the complete feature guide, configuration tables, compatibility notes, architecture, and credits.

---

## Overview

Most blood mods spawn a handful of particles. Hematic Gibs simulates the whole event instead. Hits create directional droplets that travel through the world, hit blocks and creatures, and leave persistent blood on surfaces. Fresh blood spreads across block faces, pours over edges, runs down walls, and drips from ceilings. Entities carry blood on their bodies and gear, leave footprints, and transfer blood on contact. Water and rain clean it up over time.

The bundled Gibbed code takes over eligible deaths. It captures the dying entity model and splits it into physical gibs that inherit the victim's blood type and volume, spray blood along their flight path, splash on landing, and feed those landings into the same persistent surface system.

## Highlights

| Area | What it does |
| --- | --- |
| Blood simulation | Directional combat splatter, ballistic droplets, 24x24 persistent surface canvases, wet flow fronts, wall runs, ceiling drips, drying and rain washing. |
| Entities and gear | Per-region entity blood coatings, drips, footprints, contact transfer, persistent per-pixel blood on items, weapons, shields and armor, and clean stacking with bloody items. |
| Bundled Gibbed | Dynamic gibs from vanilla and modded models, gore textures, particles, sounds, pushing physics, and Hematic blood bursts and landing stains. |
| Presentation | Smooth surface puddles, wet gloss, a screen edge blood vignette, and a high definition first person kill splatter with blood running down the screen. |
| Configuration | One file, `config/hematic.cfg`, covering world simulation, client visuals and the full bundled Gibbed category. |

## Installation

Place `hematic-gibs-1.12.2-forge-0.14.1.jar` in your `mods` folder. If you have a separate `Gibbed-*.jar`, remove it first because the bundle already provides the `gibbed` mod ID. For multiplayer, install the same JAR on the server and every client.

Hematic Gibs targets Minecraft 1.12.2 with Forge 14.23.5.2860 and uses Java 8 bytecode. The bundled Gibbed parts require MixinBooter, which is already present in RLCraft Dregora and standard Cleanroom stacks. Without MixinBooter, Hematic still runs but gibbing stays disabled.

## What Hematic adds

**Combat and impacts.** Every valid hit uses the final post armor damage value, so blood volume scales with real damage without changing combat balance. Slashes, heavy blows, headshots, arrows, falls and explosions each produce their own spray behavior. Blood always reaches the floor near the victim, and impacts can play layered wet and splatter sounds.

**Persistent surfaces.** Each touched block face keeps a 24x24 blood canvas with mass, wetness, pigment and age. These canvases are stored in per world saved data and synced to watching players. Wet fronts spread, smear existing blood and spill over edges. Real collision shapes support fences, walls, slabs, snow and partial blocks, so blood stays attached to the right surface.

**Creatures and cleaning.** Entities keep an eight region blood coating that dries, washes, transfers on contact and leaves footprints or paw prints. Bipeds and quadrupeds show blood on the correct body regions and follow Mo' Bends animation matrices. Water dissolves flying droplets and cleans covered surfaces, while rain slowly washes exposed stains.

**Equipment blood.** Held items, dropped items, weapons, shields and armor store a persistent 16x16 pixel blood map on their item stack. Item models render blood only on blooded texture pixels, with both sword faces handled and the enchantment glint hidden over bloody areas. Armor generates a smooth 4x resolution blood texture with soft organic edges and alpha masking. Clean and bloody copies of stackable items still merge, and the merged stack takes on the blood.

**Screen effects and brush.** Taking damage or low health raises a smooth screen edge vignette. Close range kills trigger a brief first person kill splatter with a high resolution splat mask and animated falling rivulets. The `hematic:brush` item lets you scrub blood into a brush and rinse it clean on water.

## Bundled Gibbed

The same JAR registers two Forge mod containers, `hematic` and `gibbed`. The bundled Gibbed source lives under `src/main/java/fonnymunkey/gibbed`, and its assets and mixin configs live in `src/main/resources`.

Gibbed's old FermiumBooter core plugin is replaced by `fonnymunkey.gibbed.GibbedPlugin`, a Forge `FMLCorePlugin` that implements MixinBooter's `IEarlyMixinLoader`. This loads the mixin configs during early launch so targets such as `EntityLivingBase` are transformed before they load. Optional compatibility configs are queued only when Mo' Bends, LLibrary, Lycanites Mobs, GeckoLib 3 or AzureLib is present.

Gibbed supports vanilla models and modded models through those optional compat layers. If a dying mob was never rendered on screen, a fallback generator rebuilds gibs from the renderer model instead of returning to the normal death animation. Gib pieces inherit Hematic blood type and volume, leave trails, splash on landing and push each other, players and mobs.

All Gibbed settings live in `config/hematic.cfg` under the `gibbed` category. There is no separate `config/gibbed.cfg` for the bundled copy. Set `gibbed.enabled=false` to turn off all bundled gib parts and return to normal deaths with Hematic gore. To keep gib parts but disable Hematic's extra gib blood effects, leave `gibbed.enabled=true` and set `world.gibbedIntegration=false`.

## Commands and controls

| Control | Action |
| --- | --- |
| `/hematic status` | Show surface count, droplet count, active spills and last blood tick time. |
| `/hematic demo` | Fire a blood burst from your view direction. |
| `/hematic coat` | Coat your own body with blood. |
| `/hematic clear <radius>` | Remove blood films and active flows within 1 to 128 blocks. |
| `H` | Toggle blood visuals on and off. |
| Brush right click | Hold and sweep blocks to scrub blood into the brush. |
| Brush shift right click | Rinse the brush on water. |

The command alias is `/hem`. All commands require operator permission level 2.

## Build

```bash
./gradlew clean test build --offline
```

The build produces `build/libs/hematic-gibs-1.12.2-forge-0.14.1.jar`. The test suite runs 11 core physics tests in `CorePhysicsTest`. MixinGradle generates the bundled Gibbed mixin refmap, and all license texts are copied into the JAR under `META-INF`.

## Repository layout

- `src/main/java/dev/litewer/hematic`: Hematic source.
- `src/main/java/fonnymunkey/gibbed`: bundled modified Gibbed source.
- `src/main/resources/assets/hematic`: Hematic assets.
- `src/main/resources/assets/gibbed`: bundled Gibbed sounds and textures.
- `src/main/resources/mixins.gibbed.*.json`: bundled Gibbed mixin configs.
- `config/hematic.cfg`: generated on first launch.

## Licenses and credits

**Hematic** was created by litewer. Upstream: [github.com/Litewer/Hematic](https://github.com/Litewer/Hematic). License: Hematic Custom License 1.0 in [LICENSE](LICENSE). Previously distributed MIT versions keep their MIT permissions in [LICENSE-LEGACY-MIT](LICENSE-LEGACY-MIT).

**Bundled Gibbed** is based on Mob-Dismemberment by iChun and Gibbed by fonnymunkey and FermiumModding. Upstream: [github.com/FermiumModding/Gibbed](https://github.com/FermiumModding/Gibbed). License: LGPL-3.0-or-later, with texts in [licenses/Gibbed/COPYING.LESSER](licenses/Gibbed/COPYING.LESSER) and [licenses/Gibbed/COPYING](licenses/Gibbed/COPYING). The bundled source includes Hematic integration patches.

Full attribution is in [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md). The 1.20 to 1.12 class mapping is in [PORT_COVERAGE.md](PORT_COVERAGE.md).
