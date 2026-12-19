package dev.litewer.hematic;

import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.util.math.MathHelper;

/**
 * Stable public bridge called by modified Gibbed (via reflection). Keeps all
 * client-only work behind the sided proxy so dedicated servers stay safe.
 */
public final class GibbedHooks {
    /** Master switch checked by the bundled Gibbed code before spawning any parts. */
    public static boolean isGibbedEnabled() {
        return HematicConfig.gibbedEnabled && GibbedCompat.isEnabled();
    }

    public static int pigmentOf(Entity entity) {
        if (!(entity instanceof EntityLivingBase)) return 0;
        return EntityBlood.profile((EntityLivingBase) entity).ordinal();
    }

    public static float bloodScaleOf(Entity entity) {
        if (!(entity instanceof EntityLivingBase)) return 1.0f;
        EntityLivingBase living = (EntityLivingBase) entity;
        float volume = EntityBlood.volumeScale(living);
        float health = MathHelper.clamp(living.getMaxHealth() / 60.0f, 0.0f, 1.0f);
        return MathHelper.clamp(volume * (1.0f + health * 0.65f), 0.6f, 4.0f);
    }

    public static void onGibsCreated(EntityLivingBase entity, int gibCount, boolean explosion, float particleScale) {
        if (entity == null || Hematic.proxy == null) return;
        Hematic.proxy.onGibsCreated(entity, gibCount, explosion, particleScale);
    }

    public static void onGibLanded(Entity gib) {
        if (gib == null || Hematic.proxy == null) return;
        Hematic.proxy.onGibLanded(gib);
    }

    private GibbedHooks() {
    }
}
