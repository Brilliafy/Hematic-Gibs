package dev.litewer.hematic;

import dev.litewer.hematic.core.FluidPalette;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityList;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.monster.EntityBlaze;
import net.minecraft.entity.monster.EntityEnderman;
import net.minecraft.entity.monster.EntityEndermite;
import net.minecraft.entity.monster.EntityGhast;
import net.minecraft.entity.monster.EntityMagmaCube;
import net.minecraft.entity.monster.EntitySilverfish;
import net.minecraft.entity.monster.EntitySlime;
import net.minecraft.entity.monster.EntitySpider;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.MathHelper;

/** Maps entity species to blood/fluid palettes and volume scaling. */
public final class EntityBlood {
    private static String previous;
    private static final Map<String, FluidPalette> OVERRIDES = new HashMap<String, FluidPalette>();

    public static FluidPalette profile(EntityLivingBase e) {
        String entries = HematicConfig.entityProfiles;
        if (entries == null) entries = "";
        if (!entries.equals(previous)) {
            previous = entries;
            OVERRIDES.clear();
            for (String value : entries.split(",")) {
                String[] parts = value.split("=", 2);
                if (parts.length != 2) continue;
                try {
                    OVERRIDES.put(parts[0].trim().toLowerCase(Locale.ROOT),
                            FluidPalette.valueOf(parts[1].trim().toUpperCase(Locale.ROOT)));
                } catch (IllegalArgumentException ignored) {
                }
            }
        }
        ResourceLocation id = EntityList.getKey(e);
        if (id == null) id = new ResourceLocation("minecraft", "unknown");
        String key = id.toString().toLowerCase(Locale.ROOT);
        FluidPalette override = OVERRIDES.get(key);
        if (override == null) override = OVERRIDES.get(id.getNamespace().toLowerCase(Locale.ROOT) + ":*");
        if (override != null) return override;
        if (e instanceof EntityMagmaCube || e instanceof EntityBlaze || e instanceof EntityGhast) return FluidPalette.MAGMA;
        if (e instanceof EntitySlime) return FluidPalette.SLIME;
        if (e instanceof EntityEnderman || e instanceof EntityEndermite) return FluidPalette.ENDER;
        if (e instanceof EntitySpider || e instanceof EntitySilverfish) return FluidPalette.ICHOR;
        if (!"minecraft".equalsIgnoreCase(id.getNamespace())) {
            String path = id.getPath().toLowerCase(Locale.ROOT);
            if (path.endsWith("enderman") || path.endsWith("endermite") || path.endsWith("shulker")) return FluidPalette.ENDER;
            if (path.endsWith("magma_cube") || path.endsWith("blaze") || path.endsWith("ghast")) return FluidPalette.MAGMA;
            if (path.endsWith("slime")) return FluidPalette.SLIME;
            if (path.endsWith("spider")) return FluidPalette.ICHOR;
        }
        return FluidPalette.BLOOD;
    }

    public static float volumeScale(EntityLivingBase e) {
        double volume = Math.max(0.001, (double) (e.width * e.width * e.height));
        return (float) MathHelper.clamp(Math.sqrt(volume / 0.648), 1.0, 4.0);
    }

    public static float stainScale(EntityLivingBase e) {
        return (float) Math.max(1.0, Math.pow(volumeScale(e), 1.5));
    }

    public static boolean bloodless(Entity e) {
        // Original mod decides this with the hematic:bloodless entity tag (not present
        // by default); without that data pack every living mob bleeds.
        return false;
    }

    private EntityBlood() {
    }
}
