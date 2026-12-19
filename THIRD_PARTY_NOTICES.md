# Third-party notices

## Hematic

- **Hematic: Blood Physics** - © 2026 litewer
- Upstream: <https://github.com/Litewer/Hematic>
- License: **Hematic Custom License 1.0** - full text in [`LICENSE`](LICENSE).
- Previously distributed MIT versions retain their MIT permissions; the original
  MIT text is preserved in [`LICENSE-LEGACY-MIT`](LICENSE-LEGACY-MIT).
- This 1.12.2 Forge/Cleanroom port and its modifications are distributed under
  the same Hematic Custom License 1.0. No ownership of Minecraft, Forge,
  Cleanroom, or other third-party material is claimed.

Original upstream third-party notice:

> The Gradle Wrapper scripts and JARs are distributed under the Apache License 2.0.
> Their original notices are retained. See
> [Gradle's license](https://github.com/gradle/gradle/blob/master/LICENSE).
> The upstream Apache 2.0 notice is included in [`LICENSE-GRADLE-APACHE-2.0`](LICENSE-GRADLE-APACHE-2.0).
>
> Minecraft, Forge, NeoForge and other build dependencies are obtained by Gradle.
> They remain subject to their respective licenses and are not relicensed by this repository.
>
> Previously distributed MIT versions of Hematic retain their MIT permissions.
> The original text is included in LICENSE-LEGACY-MIT.

## Bundled Gibbed (modified)

This mod JAR bundles a modified copy of **Gibbed 1.12.2 - 1.0.5**:

- **Original Mob-Dismemberment** by **iChun** - <https://github.com/iChun/Mob-Dismemberment>
- **Gibbed** by **fonnymunkey / FermiumModding** - <https://github.com/FermiumModding/Gibbed>
- License: **GNU Lesser General Public License v3.0 (LGPL-3.0-or-later)**.
- The LGPLv3 text is included in [`licenses/Gibbed/COPYING.LESSER`](licenses/Gibbed/COPYING.LESSER)
  and the GPLv3 base text in [`licenses/Gibbed/COPYING`](licenses/Gibbed/COPYING).
  The same texts are embedded in the built JAR under `META-INF/`.
- Bundled source: [`src/main/java/fonnymunkey/gibbed`](src/main/java/fonnymunkey/gibbed)
  and bundled resources: `src/main/resources/assets/gibbed`, `src/main/resources/mixins.gibbed.*.json`.

Modifications made for the Hematic bundle:

- Added reflective Hematic hooks for entity blood pigment/volume, gib-created
  bursts, gib-landing splashes and the Hematic `gibbed.enabled` master switch.
- Added a fallback gib generator when render capture is unavailable.
- Tuned gib physics, collision size and ground pushing for RLCraft; made
  BallisticBlood compatibility optional/reflection-only.
- Replaced the standalone FermiumBooter core plugin in the bundled copy with a
  MixinBooter `IEarlyMixinLoader` coremod plugin (`GibbedPlugin`) so Gibbed loads from the
  Hematic JAR without a separate coremod.
- Removed Gibbed's separate `config/gibbed.cfg`; all gibbed settings are now in
  `config/hematic.cfg` under the `gibbed` category and pushed into the bundled
  Gibbed `ConfigHandler`.

## Runtime/build libraries

- **MixinBooter** (required for the bundled Gibbed mixins in RLCraft/Cleanroom) - 
  <https://github.com/CleanroomMC/MixinBooter>
- Optional compatibility targets compiled against but not bundled: Mo' Bends,
  LLibrary, Lycanites Mobs, GeckoLib 3, AzureLib, FermiumBooter (in the original
  standalone Gibbed build only), MixinExtras.
- These libraries are not relicensed by this project; they remain under their
  respective licenses and are not included in the Hematic JAR except for the
  modified Gibbed code and assets described above.

## Brush scrubbing sound

The brush scrubbing sound in `src/main/resources/assets/hematic/sounds/brush.ogg` was converted from the MP3 track "brush-83215" by **freesound_community** on Pixabay:

- Author profile: <https://pixabay.com/users/freesound_community-46691455/>
- Source: <https://pixabay.com/sound-effects/brush-83215/>

Credit: freesound_community on Pixabay.
