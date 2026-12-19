package dev.litewer.hematic;

import java.io.File;
import java.util.Locale;
import net.minecraftforge.common.config.Configuration;

/** 1.12.2 Forge configuration (config/hematic.cfg). */
public final class HematicConfig {
    public enum SpatterStyle { REALISTIC, ARCADE }
    public enum BloodStyle { REALISTIC, PIXEL }
    public enum Renderer { AUTO, COMPATIBLE, NATIVE }

    private static final String[] DEFAULT_GIBBED_BLACKLIST = new String[] {
            "minecraft:slime", "minecraft:magma_cube", "minecraft:ender_dragon",
            "iceandfire:firedragon", "iceandfire:icedragon", "iceandfire:lightningdragon",
            "iceandfire:shivaxi_dragon", "iceandfire:black_frost", "iceandfire:dread_queen",
            "iceandfire:dread_lich", "iceandfire:dread_knight", "iceandfire:dread_thrall",
            "iceandfire:ghost", "iceandfire:gorgon", "iceandfire:if_hydra",
            "lycanitesmobs:amalgalich", "lycanitesmobs:asmodeus", "lycanitesmobs:rahovart",
            "lycanitesmobs:sylph", "lycanitesmobs:wisp", "lycanitesmobs:jengu",
            "lycanitesmobs:cinder", "lycanitesmobs:reiver", "lycanitesmobs:wraith",
            "lycanitesmobs:zephyr", "lycanitesmobs:djinn", "lycanitesmobs:grue",
            "lycanitesmobs:spectre", "defiledlands:the_destroyer", "defiledlands:the_mourner",
            "defiledlands:slime_defiled", "betternether:firefly", "charm:spectre",
            "srparasites:*"
    };

    // World simulation (server authoritative)
    public static double amount = 1.2;
    public static double brutality = 2.0;
    public static boolean gibbedIntegration = true;
    public static double gibbedBloodScale = 2.5;
    public static boolean itemStackMergeFix = true;
    public static boolean bloodSounds = true;
    public static boolean entityDripping = true;
    public static int maxDrops = 128;
    public static double simBudget = 0.9;
    public static int simSurfaces = 24;
    public static int maxFlows = 64;
    public static int maxFilms = 4096;
    public static int perChunk = 96;
    public static int drySeconds = 360;
    public static boolean transfer = true;
    public static boolean rainWash = true;
    public static int rainSeconds = 45;
    public static int fadeSeconds = 0;
    public static String entityProfiles = "";
    public static SpatterStyle spatter = SpatterStyle.REALISTIC;

    // Client visuals
    public static boolean visible = true;
    public static boolean coatings = true;
    public static boolean gore = true;
    public static boolean itemStains = true;
    public static boolean gloss = true;
    public static boolean smoothing = true;
    public static boolean lod = true;
    public static boolean diagnostics = false;
    public static boolean screenBlood = true;
    public static double screenBloodOpacity = 0.7;
    public static boolean killScreenSplatter = true;
    public static BloodStyle style = BloodStyle.REALISTIC;
    public static Renderer renderer = Renderer.AUTO;
    public static int meshDetail = 1;
    public static int renderDistance = 48;
    public static int renderFilms = 256;
    public static int clientDrops = 256;
    public static double opacity = 1.0;
    public static double edgeSoftness = 0.0;
    public static double outlineStrength = 0.0;
    public static String bloodColor = "940616";
    public static String outlineColor = "21040a";

    // Bundled Gibbed (client-side dismemberment parts; values are pushed into
    // the bundled Gibbed ConfigHandler on load)
    public static boolean gibbedEnabled = true;
    public static double gibbedPlayerGibChance = 1.0;
    public static double gibbedEntityGibChance = 1.0;
    public static double gibbedPerGibSpawnChance = 1.0;
    public static boolean gibbedExplosionsAlwaysGib = true;
    public static boolean gibbedExplosionsSpawnAllGibs = true;
    public static int gibbedMaxQueuedEntities = 20;
    public static String[] gibbedEntityBlacklist = defaultGibbedBlacklist();
    public static boolean gibbedBlacklistIsWhitelist = false;
    public static int gibbedLifetimeTicks = 320;
    public static int gibbedGroundLifetimeTicks = 120;
    public static double gibbedCollisionWidthMultiplier = 1.0;
    public static boolean gibbedPushGibs = true;
    public static boolean gibbedPlayersPushGibs = true;
    public static boolean gibbedEntitiesPushGibs = true;
    public static boolean gibbedOnlyCapturedEntities = true;
    public static boolean gibbedParticles = true;
    public static double gibbedParticleScale = 1.0;
    public static boolean gibbedSounds = true;
    public static double gibbedSoundVolume = 1.0;
    public static double gibbedSoundPitch = 0.9;
    public static boolean gibbedLandSounds = true;
    public static boolean gibbedGoreTextures = false;
    public static boolean gibbedGoreStains = true;
    public static int gibbedGoreStainCoverage = 20;

    private static Configuration config;

    private HematicConfig() {
    }

    public static void load(File file) {
        config = new Configuration(file);
        config.load();
        String w = "world";
        amount = config.get(w, "bloodPerHp", 1.2, "Blood volume per HP lost. Does not change damage.", 0.0, 5.0).getDouble(1.2);
        brutality = config.get(w, "brutality", 2.0, "Extra blood/gore volume multiplier for more brutal splatter.", 0.25, 4.0).getDouble(2.0);
        gibbedIntegration = config.get(w, "gibbedIntegration", true, "Integrate with Gibbed: exact gib bursts, trails, landing splashes and persistent stains.").getBoolean(true);
        gibbedBloodScale = config.get(w, "gibbedBloodScale", 2.5, "Blood burst multiplier when Gibbed gibs an entity.", 0.25, 8.0).getDouble(2.5);
        itemStackMergeFix = config.get(w, "itemStackMergeFix", true, "Merge clean and bloody copies of stackable items (blood prevails on the merged stack).").getBoolean(true);
        bloodSounds = config.get(w, "bloodSounds", true, "Play layered wet splatter/gore sounds on heavy impacts, gibs and cleanup.").getBoolean(true);
        entityDripping = config.get(w, "entityDripping", true, "Blood-covered entities drip droplets onto the ground.").getBoolean(true);
        maxDrops = config.get(w, "physicalSamples", 128, "Maximum simultaneous blood droplets.", 32, 160).getInt(128);
        simBudget = config.get(w, "activeSpillBudgetMillis", 0.9, "Time budget for short-lived spill fronts, not settled blood.", 0.2, 1.0).getDouble(0.9);
        simSurfaces = config.get(w, "spillStepsPerTick", 24, "Flow simulation steps per tick (minimum effective 16).", 1, 48).getInt(24);
        maxFlows = config.get(w, "activeSpills", 64, "Maximum active spill fronts (minimum effective 44 for heavier spreading).", 4, 96).getInt(64);
        maxFilms = config.get(w, "maxSurfacesPerDimension", 4096, "Maximum stained surfaces per dimension.", 64, 16384).getInt(4096);
        perChunk = config.get(w, "maxSurfacesPerChunk", 96, "Maximum stained surfaces per chunk.", 8, 512).getInt(96);
        drySeconds = config.get(w, "dryingSeconds", 360, "Seconds for surface blood to dry.", 10, 3600).getInt(360);
        transfer = config.get(w, "footprintsAndTransfer", true, "Enable blood transfer between entities and footprints.").getBoolean(true);
        rainWash = config.get(w, "rainWashesBlood", true, "Exposed stains are washed away by rain.").getBoolean(true);
        rainSeconds = config.get(w, "rainWashSeconds", 45, "Seconds of exposed rainfall to wash a stain away.", 5, 600).getInt(45);
        fadeSeconds = config.get(w, "fadeSeconds", 0, "Stain lifetime in seconds after last deposit. Zero keeps stains indefinitely.", 0, 7200).getInt(0);
        entityProfiles = config.get(w, "entityFluidProfiles", "", "Comma-separated entity ID=fluid overrides, e.g. minecraft:enderman=ENDER.").getString();
        spatter = parseSpatter(config.get(w, "spatterStyle", "REALISTIC", "REALISTIC or ARCADE").getString());

        String c = "client";
        visible = config.get(c, "enabled", true, "Show blood visuals.").getBoolean(true);
        coatings = config.get(c, "entityStains", true, "Show blood on entities (stored even if hidden).").getBoolean(true);
        gore = config.get(c, "gore", true, "Show visual gore pieces.").getBoolean(true);
        itemStains = config.get(c, "itemStains", true, "Show blood on dirty brush bristles and bloodied dropped items.").getBoolean(true);
        gloss = config.get(c, "wetHighlights", true, "Wet highlights.").getBoolean(true);
        smoothing = config.get(c, "smoothSpreading", true, "Smooth spreading between ticks.").getBoolean(true);
        lod = config.get(c, "distanceLOD", true, "Reduce droplet geometry in the distance.").getBoolean(true);
        diagnostics = config.get(c, "performanceOverlay", false, "Show effect counters in the corner.").getBoolean(false);
        screenBlood = config.get(c, "screenBlood", true, "Show blood splatter/vignette on the player's screen when hurt or blood-soaked.").getBoolean(true);
        screenBloodOpacity = config.get(c, "screenBloodOpacity", 0.7, "Maximum screen blood overlay opacity.", 0.0, 1.0).getDouble(0.7);
        killScreenSplatter = config.get(c, "killScreenSplatter", true, "Show the first-person HD kill splatter flash with blood running down the screen.").getBoolean(true);
        style = parseStyle(config.get(c, "bloodStyle", "REALISTIC", "REALISTIC or PIXEL").getString());
        renderer = parseRenderer(config.get(c, "renderer", "AUTO", "AUTO, COMPATIBLE or NATIVE").getString());
        meshDetail = config.get(c, "streamDetail", 1, "Stream detail 0..2.", 0, 2).getInt(1);
        renderDistance = config.get(c, "renderDistanceBlocks", 48, "Visible blood range in blocks.", 8, 128).getInt(48);
        renderFilms = config.get(c, "maxVisibleSurfaces", 256, "Maximum visible stained surfaces.", 16, 512).getInt(256);
        clientDrops = config.get(c, "ribbonSamples", 256, "Maximum visible droplets.", 32, 384).getInt(256);
        opacity = config.get(c, "puddleOpacity", 1.0, "Puddle opacity.", 0.1, 1.0).getDouble(1.0);
        edgeSoftness = config.get(c, "puddleEdgeSoftness", 0.0, "Puddle edge softness.", 0.0, 1.0).getDouble(0.0);
        outlineStrength = config.get(c, "puddleOutlineStrength", 0.0, "Puddle outline strength.", 0.0, 1.0).getDouble(0.0);
        bloodColor = config.get(c, "puddleBloodColor", "940616", "Six-digit RGB hex for red blood.").getString();
        outlineColor = config.get(c, "puddleOutlineColor", "21040a", "Six-digit RGB hex for puddle outline.").getString();

        String g = "gibbed";
        gibbedEnabled = config.get(g, "enabled", true, "Enable the bundled Gibbed dismemberment parts. false disables gibbing completely and falls back to vanilla deaths + Hematic gore.").getBoolean(true);
        gibbedPlayerGibChance = config.get(g, "playerGibChance", 1.0, "Chance for a dying player to be gibbed (0..1).", 0.0, 1.0).getDouble(1.0);
        gibbedEntityGibChance = config.get(g, "entityGibChance", 1.0, "Chance for a dying mob to be gibbed (0..1).", 0.0, 1.0).getDouble(1.0);
        gibbedPerGibSpawnChance = config.get(g, "perGibSpawnChance", 1.0, "Chance per gib piece to spawn once an entity gibs; at least one piece always spawns.", 0.0, 1.0).getDouble(1.0);
        gibbedExplosionsAlwaysGib = config.get(g, "explosionsAlwaysGib", true, "Explosive deaths always gib regardless of the entity chance.").getBoolean(true);
        gibbedExplosionsSpawnAllGibs = config.get(g, "explosionsSpawnAllGibs", true, "Explosive deaths spawn all gib pieces regardless of per-gib chance.").getBoolean(true);
        gibbedMaxQueuedEntities = config.get(g, "maxQueuedEntities", 20, "Maximum dying entities queued for gibbing at once.", 1, 128).getInt(20);
        gibbedEntityBlacklist = config.getStringList("entityBlacklist", g, DEFAULT_GIBBED_BLACKLIST,
                "Entity registry names to exclude from gibbing. Supports modid:* wildcards. Toggle entityBlacklistIsWhitelist to invert.");
        gibbedBlacklistIsWhitelist = config.get(g, "entityBlacklistIsWhitelist", false, "Treat entityBlacklist as a whitelist instead of a blacklist.").getBoolean(false);
        gibbedLifetimeTicks = config.get(g, "gibLifetimeTicks", 320, "Total gib lifetime in ticks.", 20, 2000).getInt(320);
        gibbedGroundLifetimeTicks = config.get(g, "gibGroundLifetimeTicks", 120, "Gib lifetime in ticks once resting on the ground.", 20, 2000).getInt(120);
        gibbedCollisionWidthMultiplier = config.get(g, "collisionWidthMultiplier", 1.0, "Gib collision box width multiplier (0..1).", 0.0, 1.0).getDouble(1.0);
        gibbedPushGibs = config.get(g, "pushGibs", true, "Gibs can push other gibs on the ground.").getBoolean(true);
        gibbedPlayersPushGibs = config.get(g, "playersPushGibs", true, "Players can push gibs on the ground.").getBoolean(true);
        gibbedEntitiesPushGibs = config.get(g, "entitiesPushGibs", true, "Other entities can push gibs on the ground.").getBoolean(true);
        gibbedOnlyCapturedEntities = config.get(g, "onlyCapturedEntities", true, "Only gib entities whose render context was captured; false uses renderer-model fallback more aggressively.").getBoolean(true);
        gibbedParticles = config.get(g, "particles", true, "Spawn gib blood particles (Hematic ballistic droplets when Hematic integration is on).").getBoolean(true);
        gibbedParticleScale = config.get(g, "particleAmountScale", 1.0, "Multiplier for the number of gib blood particles.", 0.1, 5.0).getDouble(1.0);
        gibbedSounds = config.get(g, "sounds", true, "Play bundled Gibbed sound effects on gibbing and landings.").getBoolean(true);
        gibbedSoundVolume = config.get(g, "soundVolume", 1.0, "Volume for Gibbed gib and landing sound effects.", 0.0, 3.0).getDouble(1.0);
        gibbedSoundPitch = config.get(g, "soundPitch", 0.9, "Pitch for Gibbed gib and landing sound effects.", 0.3, 2.0).getDouble(0.9);
        gibbedLandSounds = config.get(g, "landSounds", true, "Play a sound when a gib lands (requires sounds=true).").getBoolean(true);
        gibbedGoreTextures = config.get(g, "goreTextures", false, "Render gibs with Gibbed's generic gore texture instead of entity textures.").getBoolean(false);
        gibbedGoreStains = config.get(g, "stainGibsWithGore", true, "Overlay random gore patches on gibs that use entity textures.").getBoolean(true);
        gibbedGoreStainCoverage = config.get(g, "goreStainCoverage", 20, "Percentage of each entity texture covered by gore stains (0..100).", 0, 100).getInt(20);

        if (config.hasChanged()) config.save();
        dev.litewer.hematic.core.BloodAppearance.configure(opacity, edgeSoftness, bloodColor, outlineColor, outlineStrength);
        GibbedCompat.applyBundledConfig();
    }

    private static String[] defaultGibbedBlacklist() {
        return DEFAULT_GIBBED_BLACKLIST.clone();
    }

    private static SpatterStyle parseSpatter(String s) {
        try {
            return SpatterStyle.valueOf(s.trim().toUpperCase(Locale.ROOT));
        } catch (RuntimeException e) {
            return SpatterStyle.REALISTIC;
        }
    }

    private static BloodStyle parseStyle(String s) {
        try {
            return BloodStyle.valueOf(s.trim().toUpperCase(Locale.ROOT));
        } catch (RuntimeException e) {
            return BloodStyle.REALISTIC;
        }
    }

    private static Renderer parseRenderer(String s) {
        try {
            return Renderer.valueOf(s.trim().toUpperCase(Locale.ROOT));
        } catch (RuntimeException e) {
            return Renderer.AUTO;
        }
    }
}
