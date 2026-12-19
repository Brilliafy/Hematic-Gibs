package dev.litewer.hematic.client;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import net.minecraft.client.entity.AbstractClientPlayer;
import net.minecraft.client.renderer.entity.Render;
import net.minecraft.client.renderer.entity.RenderLivingBase;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.fml.relauncher.ReflectionHelper;

/** Reflection helpers for vanilla dark corners: glowing outline pass and entity textures. */
public final class RenderPassCompat {
    private static boolean outlineFieldTried;
    private static Field outlineField;
    private static boolean textureMethodTried;
    private static Method textureMethod;

    @SuppressWarnings("unchecked")
    public static boolean isOutlinePass(RenderLivingBase renderer) {
        if (renderer == null) return false;
        if (!outlineFieldTried) {
            outlineFieldTried = true;
            try {
                // Render.renderOutlines; SRG name field_188301_f in production.
                outlineField = ReflectionHelper.findField(Render.class, "renderOutlines", "field_188301_f");
                outlineField.setAccessible(true);
            } catch (Throwable ignored) {
                outlineField = null;
            }
        }
        if (outlineField == null) return false;
        try {
            return outlineField.getBoolean(renderer);
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static ResourceLocation entityTexture(RenderLivingBase renderer, EntityLivingBase entity) {
        if (entity == null) return null;
        if (entity instanceof AbstractClientPlayer) {
            try {
                return ((AbstractClientPlayer) entity).getLocationSkin();
            } catch (Throwable ignored) {
            }
        }
        if (renderer == null) return null;
        if (!textureMethodTried) {
            textureMethodTried = true;
            try {
                textureMethod = ReflectionHelper.findMethod(Render.class, "getEntityTexture", "func_110775_a", Entity.class);
                textureMethod.setAccessible(true);
            } catch (Throwable ignored) {
                textureMethod = null;
            }
        }
        if (textureMethod == null) return null;
        try {
            Object value = textureMethod.invoke(renderer, entity);
            return value instanceof ResourceLocation ? (ResourceLocation) value : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private RenderPassCompat() {
    }
}
