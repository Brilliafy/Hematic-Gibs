# Hematic 0.14.1 → 1.12.2 Port Coverage

Decompiler: CFR 0.152 (`java -jar cfr-0.152.jar hematic-forge-1.20.1-0.14.1.jar --outputdir ...`).
Jar contents: **196 class files / 84 top-level classes**; CFR emitted **84/84 `.java` files** (100% decompile coverage, no skipped classes).

## Ported classes (blood physics / cleaning / brush / rendering)

### Main (`dev.litewer.hematic`)
- `hematic` (`Hematic.java`) - mod entry, config load, network registration, item registration, command.
- `BloodEvents.java` - Forge 1.12 events: hurt blood, entity tick pre-check, world tick, block break/neighbour, explosions, chunk watch, tracking/login, brush block-deny/logout/dimension cleanup.
- `BloodWorld.java` - complete port of combat spray, ballistic flight, deposits, wet fronts, flows, edge spill, ceilings, support changes, water dissolve, drying/rain/fade, footprints/transfer, brush scrub, mop scrub helpers, wounds, blast death, gore dispatch, damage budgets. Removed only `gunInjury`/`flushInjuries`/`throughSpray`/`pendingGunInjuries` (gun compatibility omitted per request).
- `BloodStore.java` - `WorldSavedData` port of NBT surface/flow persistence.
- `BloodNetwork.java` - client messages (`Films`, `Drops`, `Coat`, `Dissolves`, `Gore`) plus client→server `GibImpact` for landed Gibbed gibs, replacing the 1.20 `SimpleChannel`.
- `BrushItem.java`, `BrushController.java` - single cleaning brush + server stroke rhythm/coplanar scrubbing.
- `ItemBlood.java` - synced NBT blood on dropped `EntityItem`s (stain/hit/wash/ground pickup, 24-byte coating region mirror).
- `GibbedCompat.java` - reflection-only 1.12.2 Gibbed mod detection/config mirror for server-side gibbed death bursts (no compile dependency).
- `GibbedHooks.java` - public bridge invoked by modified Gibbed (`../Gibbed` source clone) for exact entity pigment/volume, real gib creation bursts and exact landing notifications.
- `BloodSounds.java` - server-side layered vanilla wet/gore sound effects (impacts, gibs, landings, brush).
- `EntityBlood.java` - species palettes, volume/stain scale, config overrides (all living mobs bleed; 1.20 `hematic:bloodless` entity tag data pack is absent by default).
- `Coating.java` - per-entity 8-region coating + sole state, NBT, age/wash/run-down.
- `CombatImpact.java` - 1.12 `DamageSource` → impact kind/origin/direction/tangent.
- `ArrowWounds.java` - arrow splash/coat + streaming puncture bleed (1.12 has no arrow-count field; stream starts immediately).
- `WeaponBlood.java` - weapon NBT staining, washing, fling-after-hit.
- `FluidTrace.java` - 1.12 replacement for 1.20 clip context: block DDA, collision-box hits, water volumes/heights, water/liquid detection.
- `SurfaceKey.java`, `SurfaceGeometry.java`, `EdgeSpill.java`, `SnowSupport.java` - 1.12 block/face/plane identity, collision-box shape sampling, edge spill geometry, snow layer reseating.
- `HematicConfig.java`, `CommandHematic.java`, `CommonProxy.java` - config, commands, proxy.

### Core (`dev.litewer.hematic.core`)
- `Ballistics.java`, `Splatter.java`, `BloodCanvas.java`, `SurfaceFlow.java`, `SurfaceField.java`
- `CombatPattern.java`, `CompatibleMaterial.java`, `BloodAppearance.java`, `FluidPalette.java`, `Numbers.java`
- `BrushScrub.java`, `MopScrub.java`, `SurfaceWash.java`
- `GorePattern.java`, `CoatPattern.java`, `CoatCoverage.java`
- `WaterDissolve.java`, `WaterMesh.java`, `WetHighlights.java`
- New helpers: `Vec.java` (1.12 `Vec3d` lerp/horizontal/yaw helpers), `EnumFacingRef.java` (unused marker helper).

### Client (`dev.litewer.hematic.client`)
- `ClientBlood.java` - client film/drop/coat/dissolve mirror, geometry refresh.
- `BloodAtlas.java` - dynamic 1.12 `DynamicTexture` atlas replacing 1.20 shader atlas.
- `BloodRenderer.java` - RenderWorldLastEvent Tessellator renderer for films/drops/mist/gore.
- `LiquidMesh.java`, `ImpactMist.java`, `GoreClient.java`, `ClientLight.java`, `PuddleAppearance.java`.
- `WaterMedium.java`, `WaterBlood.java`, `BloodMaterials.java`.
- `GibbedClient.java` - full Gibbed client integration: direct modified-Gibbed hooks (`onGibsCreated`/`onExternalLanding`) + class-name fallback tracker, entity-palette trails, local bursts/gore, landing impact batching (`GibImpact` packets).
- `BloodCoatRenderer.java` - `RenderLivingEvent.Post` translucent blood overlay; per-region passes for `ModelBiped`/`ModelQuadruped` (head/torso/arms/legs) with whole-model fallback + `white.png` tint.
- `BloodHudOverlay.java` + `textures/gui/blood_hud.png` - screen-edge blood splatter / low-health vignette with damage pulse and blood-coating fade.
- `ClientEvents.java`, `ClientProxy.java` - render/tick/keybind/diagnostics/colour handler; bloody-item drip ticks and render events; Gibbed hook callbacks.

## Explicitly omitted (requested: guns/items not needed; blood physics/water/brush only)

| Original class(es) | Reason |
|---|---|
| `GunCompatibility`, `core/GunPower` | Firearm mod compatibility (TaCZ/Superb/etc.) |
| `ToolgunItem`, `ToolgunMode`, `ToolgunNetwork`, `ToolgunClient`, `ToolgunScreen`, `core/ToolParams`, `core/ToolMenuView`, `core/RadialMenu`, `client/GraphicsScreen` | Paint gun and its config/menu UI |
| `ShieldBlood`, `EpicKnightsShieldBlood`, `ShieldBloodModel`, `compat/mixin/EpicKnightsShieldRendererMixin` | Shield blood compatibility / renderer |
| `compat/melee/MeleeCompatibility`, `core/MeleeStrike`, `compat/mixin/*` | BetterCombat/EpicFight/TaCZ mixin hooks; simplified vanilla `CombatImpact` used instead (no mixins needed for Cleanroom/RLCraft) |
| `client/BloodLayer`, `client/CoatMasks`, `client/BloodOverlayModel`, `client/WeaponModels`, `client/ShieldBloodModel`, `client/BrushItemRenderer`, `client/BrushClient`, `client/ReequipCheck`, `core/BrushPose`, `client/EpicKnightsShieldBlood` | Original 1.20 custom model/render-layer overlays and held-brush renderer; replaced by simplified 1.12 `RenderLivingEvent.Post` coating overlay + standard item models, server-side coating/weapon NBT physics still ported. |
| `client/ShaderCompatibility`, `client/BloodRenderTypes`, `client/BloodGlow`, `client/SurfaceGloss`, `client/Epilogue`, `shaders/*` | 1.20 shader/gloss pipeline replaced by 1.12 fixed-function atlas + Tessellator rendering; core `WetHighlights` math retained |
| `core/MopScrub` mop item (`MopView`, `ToolgunMode.WASH/DRY`) | Mop item not requested; `MopScrub`/`MopView` math and `BloodWorld.mopScrub` helper retained, brush is the single cleaning item |

## Assets adapted for 1.12.2

- `textures/item/brush.png` → `textures/items/brush.png`
- `models/item/brush.json` → 1.12 `item/generated` model
- `lang/en_us.json` → `lang/en_us.lang`
- Effect textures (`dissolve*`, `stream_neutral*`, etc.) copied unchanged under `textures/effect/`
- Mod `logo.png` / `mcmod.info` generated

## Known 1.12 adaptation differences

- `ArrowWounds` streams bleed immediately on arrow hit instead of the 1.20 stuck-arrow-count lifecycle (1.12 `EntityLivingBase` has no `getArrowCount`).
- Entity blood coating is stored/synced/aged/transferred server-side; a 1.12 `RenderLivingEvent.Post` model overlay (`BloodCoatRenderer`) renders the coating client-side without mixins (the 1.20 `RenderLayer` armor-skin masks are simplified to a whole-model tint pass).
- Item blood uses synced `ItemStack` NBT (`hematic_item_blood`, `hematic_item_blood_fluid`) plus client puddle/drip rendering; no custom item layer required.
- Gibbed integration is patched into the modified Gibbed source (cloned at `../Gibbed`) and **bundled inside the Hematic JAR** (`src/main/java/fonnymunkey/gibbed`, assets/mixins, `mcmod.info` registers both `hematic` and `gibbed`): `EntityGib` stores `hematicPigment`/`hematicBloodScale`, `EventHandlerClient` calls `HematicCompat.onGibsCreated`, `EntityGib.onUpdate` calls `HematicCompat.onGibLanded` via reflection; Gibbed's optional BallisticBlood bridge was made reflection-only; bundled copy replaces the standalone FermiumBooter plugin with MixinBooter `IEarlyMixinLoader` coremod plugin (`GibbedPlugin`) and takes all its settings from `config/hematic.cfg` `gibbed` category (master switch `gibbed.enabled`). Hematic still works when `gibbed.enabled=false` or MixinBooter is unavailable (no-op/fallback).
- Surface rendering uses smoothed vertex-colored cell quads from a 24×24 canvas (not the old shader atlas): corner pull-in/alpha feathered toward empty neighbors, wet gloss highlights, tuned realistic blood colors, nearest-first draw ordering.
- Rain washing uses `World.isRaining()` + `canSeeSky` exactly like the 1.20 `canSeeSky` exposure check.
- ASM/RLCraft-safe: Hematic core uses no mixins/coremod; the **bundled modified Gibbed** uses MixinBooter early mixins (`IEarlyMixinLoader` coremod plugin), Java 8 bytecode, no `module-info`, dependencies `after:forge@[14.23.5.2859,);after:mixinbooter` (MixinBooter required for bundled Gibbed parts; Hematic core degrades gracefully without it).
