package dev.litewer.hematic;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityList;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.fml.common.Loader;

/**
 * Compatibility bridge for the Gibbed dismemberment code bundled inside
 * Hematic (and optionally a separately installed Gibbed mod). All access to
 * Gibbed settings is reflective so dedicated servers and disabled bundles stay
 * safe without loading client-only classes.
 */
public final class GibbedCompat {
    private static final String BUNDLED_GIBBED_CLASS = "fonnymunkey.gibbed.Gibbed";
    private static final String MIXINBOOTER_API_CLASS = "zone.rong.mixinbooter.ILateMixinLoader";
    private static Boolean loaded;
    private static Boolean mixinBooter;
    private static boolean reflectionTried;
    private static boolean reflectionOk;
    private static double playerGibChance = 1.0;
    private static double entityGibChance = 1.0;
    private static boolean blacklistIsWhitelist = false;
    private static boolean explosionsAlwaysGib = true;
    private static final Set<String> blacklistExact = new HashSet<String>();
    private static final Set<String> blacklistMod = new HashSet<String>();

    public static boolean isLoaded() {
        if (loaded == null) {
            boolean present = false;
            try {
                present = Loader.isModLoaded("gibbed");
            } catch (Throwable ignored) {
            }
            if (!present) {
                try {
                    Class.forName(BUNDLED_GIBBED_CLASS, false, GibbedCompat.class.getClassLoader());
                    present = true;
                } catch (Throwable ignored) {
                    present = false;
                }
            }
            loaded = present;
        }
        return loaded;
    }

    public static boolean mixinBooterAvailable() {
        if (mixinBooter == null) {
            boolean present = false;
            try {
                present = Loader.isModLoaded("mixinbooter");
            } catch (Throwable ignored) {
            }
            if (!present) {
                try {
                    Class.forName(MIXINBOOTER_API_CLASS, false, GibbedCompat.class.getClassLoader());
                    present = true;
                } catch (Throwable ignored) {
                    present = false;
                }
            }
            mixinBooter = present;
        }
        return mixinBooter;
    }

    /** Bundled Gibbed parts are active only when enabled, present and MixinBooter is available. */
    public static boolean isEnabled() {
        return HematicConfig.gibbedEnabled && isLoaded() && mixinBooterAvailable();
    }

    private static void initConfig() {
        if (reflectionTried) return;
        reflectionTried = true;
        if (!isLoaded()) return;
        try {
            Class<?> ch = Class.forName("fonnymunkey.gibbed.config.ConfigHandler");
            Object general = ch.getField("GENERAL").get(null);
            Class<?> gc = general.getClass();
            playerGibChance = gc.getField("playerGibChance").getDouble(general);
            entityGibChance = gc.getField("entityGibChance").getDouble(general);
            blacklistIsWhitelist = gc.getField("entityGibBlacklistIsWhitelist").getBoolean(general);
            explosionsAlwaysGib = gc.getField("explosionsAlwaysGib").getBoolean(general);
            String[] list = (String[]) gc.getField("entityGibBlacklist").get(general);
            blacklistExact.clear();
            blacklistMod.clear();
            if (list != null) {
                for (String raw : list) {
                    if (raw == null) continue;
                    String name = raw.trim();
                    if (name.isEmpty()) continue;
                    int colon = name.indexOf(':');
                    if (colon > 0 && name.endsWith(":*")) {
                        blacklistMod.add(name.substring(0, colon));
                    } else {
                        blacklistExact.add(name);
                    }
                }
            }
            reflectionOk = true;
        } catch (Throwable ignored) {
            reflectionOk = false;
        }
    }

    /** Server-safe mirror of Gibbed's shouldEntityBeGibbed() for death burst sync. */
    public static boolean willGib(EntityLivingBase entity, boolean explosion) {
        if (!isEnabled() || entity == null || entity.world == null) return false;
        if (entity.isChild()) return false;
        initConfig();
        if (!reflectionOk) return true;
        if (entity instanceof EntityPlayer) {
            return entity.getRNG().nextFloat() < playerGibChance;
        }
        ResourceLocation id = EntityList.getKey(entity);
        if (id == null) return false;
        boolean listed = blacklistExact.contains(id.toString()) || blacklistMod.contains(id.getNamespace());
        if (blacklistIsWhitelist == listed) {
            if (explosion && explosionsAlwaysGib) return true;
            return entity.getRNG().nextFloat() < entityGibChance;
        }
        return false;
    }

    /** Copies the bundled "gibbed" category from config/hematic.cfg into Gibbed's ConfigHandler. */
    public static void applyBundledConfig() {
        if (!isLoaded()) return;
        try {
            Class<?> ch = Class.forName("fonnymunkey.gibbed.config.ConfigHandler");
            Object general = ch.getField("GENERAL").get(null);
            set(general, "playerGibChance", HematicConfig.gibbedPlayerGibChance);
            set(general, "entityGibChance", HematicConfig.gibbedEntityGibChance);
            set(general, "perGibSpawnChance", HematicConfig.gibbedPerGibSpawnChance);
            set(general, "explosionsAlwaysGib", HematicConfig.gibbedExplosionsAlwaysGib);
            set(general, "explosionsSpawnAllGibs", HematicConfig.gibbedExplosionsSpawnAllGibs);
            set(general, "maximumQueuedGibbedEntities", HematicConfig.gibbedMaxQueuedEntities);
            set(general, "entityGibBlacklist", HematicConfig.gibbedEntityBlacklist == null
                    ? new String[0] : HematicConfig.gibbedEntityBlacklist.clone());
            set(general, "entityGibBlacklistIsWhitelist", HematicConfig.gibbedBlacklistIsWhitelist);

            Object physics = ch.getField("PHYSICS").get(null);
            set(physics, "gibLifetime", HematicConfig.gibbedLifetimeTicks);
            set(physics, "gibGroundLifetime", HematicConfig.gibbedGroundLifetimeTicks);
            set(physics, "gibCollisionWidthMult", HematicConfig.gibbedCollisionWidthMultiplier);
            set(physics, "gibsPushGibs", HematicConfig.gibbedPushGibs);
            set(physics, "playersPushGibs", HematicConfig.gibbedPlayersPushGibs);
            set(physics, "entitiesPushGibs", HematicConfig.gibbedEntitiesPushGibs);

            Object models = ch.getField("MODELS").get(null);
            set(models, "onlyGibContextCapturedEntities", HematicConfig.gibbedOnlyCapturedEntities);

            Object textures = ch.getField("TEXTURES").get(null);
            set(textures, "useGoreTextures", HematicConfig.gibbedGoreTextures);
            set(textures, "stainGibsWithGore", HematicConfig.gibbedGoreStains);
            set(textures, "goreStainCoverage", HematicConfig.gibbedGoreStainCoverage);

            Object sounds = ch.getField("SOUNDS").get(null);
            set(sounds, "playSoundOnGibbed", HematicConfig.gibbedSounds);
            set(sounds, "gibbedVolume", HematicConfig.gibbedSoundVolume);
            set(sounds, "gibbedPitch", HematicConfig.gibbedSoundPitch);
            set(sounds, "playSoundOnGibLand", HematicConfig.gibbedSounds && HematicConfig.gibbedLandSounds);
            set(sounds, "gibLandVolume", HematicConfig.gibbedSoundVolume);
            set(sounds, "gibLandPitch", HematicConfig.gibbedSoundPitch);

            Object particles = ch.getField("PARTICLES").get(null);
            set(particles, "spawnParticlesOnGibbed", HematicConfig.gibbedParticles);
            set(particles, "spawnParticlesOnGibLand", HematicConfig.gibbedParticles);
            set(particles, "particleAmountScale", (float) HematicConfig.gibbedParticleScale);

            // Clear cached parsed lists if the config is reloaded.
            resetPrivateStatic(ch, "entityGibBlacklist");
            resetPrivateStatic(ch, "entityGibModidBlacklist");
            resetPrivateStatic(ch, "goreTextureBlacklist");
            resetPrivateStatic(ch, "layerTextureBlacklist");
            resetPrivateStatic(ch, "entityBranchRatioOverrides");
            try {
                Class<?> gg = Class.forName("fonnymunkey.gibbed.client.gib.GibGenerator");
                Method reset = gg.getMethod("resetCache");
                reset.invoke(null);
            } catch (Throwable ignored) {
            }
        } catch (Throwable ignored) {
        }
        reflectionTried = false;
        reflectionOk = false;
    }

    private static void set(Object target, String field, Object value) throws Exception {
        Field f = target.getClass().getField(field);
        f.set(target, value);
    }

    private static void resetPrivateStatic(Class<?> owner, String field) {
        try {
            Field f = owner.getDeclaredField(field);
            f.setAccessible(true);
            f.set(null, null);
        } catch (Throwable ignored) {
        }
    }

    private GibbedCompat() {
    }
}
