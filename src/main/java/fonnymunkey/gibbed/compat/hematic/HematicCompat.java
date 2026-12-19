package fonnymunkey.gibbed.compat.hematic;

import fonnymunkey.gibbed.client.gib.EntityGib;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;

import java.lang.reflect.Method;

/**
 * Optional bridge to Hematic's GibbedHooks. Everything is reflective so Gibbed
 * keeps working alone (and on clients without Hematic) with zero hard dependency.
 */
public final class HematicCompat {
    private static boolean checked;
    private static boolean available;
    private static Method pigmentOf;
    private static Method bloodScaleOf;
    private static Method onGibsCreated;
    private static Method onGibLanded;
    private static Method isGibbedEnabled;

    private static synchronized void init() {
        if (checked) return;
        checked = true;
        try {
            Class<?> hooks = Class.forName("dev.litewer.hematic.GibbedHooks");
            pigmentOf = hooks.getMethod("pigmentOf", Entity.class);
            bloodScaleOf = hooks.getMethod("bloodScaleOf", Entity.class);
            onGibsCreated = hooks.getMethod("onGibsCreated", EntityLivingBase.class, int.class, boolean.class, float.class);
            onGibLanded = hooks.getMethod("onGibLanded", Entity.class);
            try {
                isGibbedEnabled = hooks.getMethod("isGibbedEnabled");
            } catch (Throwable ignored) {
                isGibbedEnabled = null;
            }
            available = true;
        } catch (Throwable ignored) {
            available = false;
        }
    }

    /**
     * False only when Hematic's bundled-Gibbed master switch is off. When
     * Hematic is absent this returns true so standalone Gibbed keeps working.
     */
    public static boolean isEnabled() {
        init();
        if (!available || isGibbedEnabled == null) return true;
        try {
            Object value = isGibbedEnabled.invoke(null);
            return !(value instanceof Boolean) || (Boolean) value;
        } catch (Throwable ignored) {
            return true;
        }
    }

    public static int pigmentFor(EntityLivingBase entity) {
        if (entity == null) return 0;
        init();
        if (!available) return 0;
        try {
            Object value = pigmentOf.invoke(null, entity);
            return value instanceof Integer ? (Integer) value : 0;
        } catch (Throwable ignored) {
            return 0;
        }
    }

    public static float bloodScaleFor(EntityLivingBase entity) {
        if (entity == null) return 1.0F;
        init();
        if (!available) return 1.0F;
        try {
            Object value = bloodScaleOf.invoke(null, entity);
            return value instanceof Number ? ((Number) value).floatValue() : 1.0F;
        } catch (Throwable ignored) {
            return 1.0F;
        }
    }

    public static void onGibsCreated(EntityLivingBase entity, int gibCount, boolean explosion, float particleScale) {
        if (entity == null) return;
        init();
        if (!available) return;
        try {
            onGibsCreated.invoke(null, entity, gibCount, explosion, particleScale);
        } catch (Throwable ignored) {
        }
    }

    public static void onGibLanded(EntityGib gib) {
        if (gib == null) return;
        init();
        if (!available) return;
        try {
            onGibLanded.invoke(null, gib);
        } catch (Throwable ignored) {
        }
    }

    private HematicCompat() {
    }
}
