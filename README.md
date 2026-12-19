# Hematic Gibs — Minecraft 1.12.2 (Forge / Cleanroom)

> Open **[README.html](README.html)** for the complete rich HTML documentation (features, configuration tables, bundled Gibbed details, compatibility, architecture, licenses).

Blood splashes, persistent surface stains, flowing spill physics, water/rain cleaning, footprints/transfer, entity coatings, per-pixel blood on items & armor, a cleaning brush and a high-definition first-person kill splatter for **Minecraft 1.12.2** (Forge 14.23.5.2860 / Cleanroom, Java 8 bytecode).

This unified repo/mod **bundles a modified copy of Gibbed 1.0.5** inside the Hematic Gibs JAR (`fonnymunkey.gibbed.*`), including its mixins, assets, sounds, particles, physics and optional compat code. **Remove any separate `Gibbed-*.jar`** from `mods/` before installing this JAR.

Built JAR: `build/libs/hematic-gibs-1.12.2-forge-0.14.1.jar`

## Requirements

- Minecraft 1.12.2, Forge 14.23.5.2860 (14.23.5.2859+), Java 8 runtime target.
- **MixinBooter** (required for the bundled Gibbed mixins; RLCraft Dregora includes `-mixinbooter-11.12.jar`). Without it Hematic still loads, but bundled Gibbed parts stay disabled.
- Optional compile/runtime compat targets: Mo' Bends, LLibrary, Lycanites Mobs, GeckoLib 3, AzureLib, BallisticBlood (reflective optional).

## Unified sources: Hematic + Gibbed

Both mod source trees live in this one repository:
- Hematic: `src/main/java/dev/litewer/hematic` + Hematic resources
- Gibbed (modified/bundled): `src/main/java/fonnymunkey/gibbed` + `src/main/resources/assets/gibbed`, mixins/refmap, and `LICENSE`/LGPL texts

## Bundled Gibbed

- The Hematic JAR registers two Forge mod containers: `hematic` and `gibbed` (`clientSideOnly`).
- Gibbed's old FermiumBooter core plugin is replaced by `fonnymunkey.gibbed.GibbedPlugin` (Forge `FMLCorePlugin` implementing MixinBooter's `IEarlyMixinLoader`, so vanilla targets like `EntityLivingBase` are transformed before being loaded). Compat mixin configs queue only when their target mod is present.
- Gibbed calls Hematic's `GibbedHooks` reflectively for entity pigment/volume, gib bursts, landing stains and the master switch.
- All Gibbed settings are in **`config/hematic.cfg`** under the **`gibbed`** category (no separate `gibbed.cfg` when bundled). Set `gibbed.enabled=false` to disable Gibbed parts completely; set `world.gibbedIntegration=false` to keep parts but disable Hematic's extra gib blood effects.
- Modified editable source remains in sibling `../Gibbed`; the vendored bundle source in this repo is under `src/main/java/fonnymunkey/gibbed` with assets/mixins in `src/main/resources`.

## Main features

- Damage-driven blood simulation: melee/slash/heavy/headshot, projectiles/arrows, falls, explosions; ballistic droplets, puddles, 24×24 per-face persistent canvases, spill fronts, edge spill/wall runs, ceiling drips, drying, rain washing, support geometry updates.
- Fluid palettes: `BLOOD`, `ENDER`, `SLIME`, `MAGMA`, `INK`, `ICHOR`, `SCULK` + species profiles and config overrides.
- Entities: region coatings, drips, footprints/paw prints, contact transfer, washing, per-region overlays (Mo' Bends-compatible), gore pieces.
- Items/equipment: persistent 16×16 per-pixel blood map on item NBT; held/dropped/inventory item models; blood on weapon/shield NBT; 4× resolution smooth armor blood texture with alpha masking; clean + bloody stackable items merge with blood prevailing (`world.itemStackMergeFix`).
- Client: screen-edge blood vignette, HD kill splatter with blood rivulets (`client.killScreenSplatter`), wet gloss, linear-filtered effects, toggles/diagnostics.
- Brush (`hematic:brush`): hold RMB sweep to scrub blood into brush; Shift+RMB water to rinse; wears with use.
- Commands: `/hematic status`, `/hematic demo`, `/hematic coat`, `/hematic clear <radius>` (alias `/hem`, OP level 2). Key `H` toggles blood visuals.
- Full configuration tables: see `README.html#config` (world, client and bundled `gibbed` categories).

## Build & test

```bash
./gradlew clean test build --offline
```

- Output: `build/libs/hematic-gibs-1.12.2-forge-0.14.1.jar`
- Tests: 11 core physics tests in `CorePhysicsTest` (all pass).
- The build includes MixinGradle refmap generation for bundled Gibbed and copies license texts into the JAR under `META-INF/`.

## Licenses

- **Hematic** by litewer — **Hematic Custom License 1.0** ([`LICENSE`](LICENSE)); previously distributed MIT versions retain MIT permissions ([`LICENSE-LEGACY-MIT`](LICENSE-LEGACY-MIT)). Upstream: <https://github.com/Litewer/Hematic>.
- **Bundled Gibbed** (modified) — original Mob-Dismemberment by iChun, Gibbed by fonnymunkey/FermiumModding — **LGPL-3.0-or-later**. Texts: [`licenses/Gibbed/COPYING.LESSER`](licenses/Gibbed/COPYING.LESSER) and [`licenses/Gibbed/COPYING`](licenses/Gibbed/COPYING). Upstream: <https://github.com/FermiumModding/Gibbed>.
- Full third-party notices: [`THIRD_PARTY_NOTICES.md`](THIRD_PARTY_NOTICES.md).
