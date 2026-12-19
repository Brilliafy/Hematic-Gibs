package dev.litewer.hematic.client;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import net.minecraft.client.model.ModelBiped;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.item.Item;
import net.minecraftforge.fml.common.Loader;

/**
 * Optional reflection bridge to Mo' Bends (mobends). Mo' Bends mutates the
 * player/entity model and swaps armor layers for ArmorWrapper models; we reuse
 * its mutated armor model so Hematic blood overlays follow its animations
 * (sneak/swim/attack/idle) instead of floating as a vanilla-model shadow.
 */
public final class MoBendsClientCompat {
    private static boolean tried;
    private static boolean available;
    private static Object registry;
    private static Object database;
    private static Method getForEntity;
    private static Method isAnimated;
    private static Method databaseGet;
    private static Method keepArmorVanilla;
    private static Method getArmorModel;
    private static Class<?> bipedDataClass;

    private static synchronized void init() {
        if (tried) return;
        tried = true;
        try {
            if (!Loader.isModLoaded("mobends")) return;
            Class<?> registryClass = Class.forName("goblinbob.mobends.core.bender.EntityBenderRegistry");
            Field instanceField = registryClass.getField("instance");
            registry = instanceField.get(null);
            getForEntity = registryClass.getMethod("getForEntity", EntityLivingBase.class);
            Class<?> benderClass = Class.forName("goblinbob.mobends.core.bender.EntityBender");
            isAnimated = benderClass.getMethod("isAnimated");

            Class<?> databaseClass = Class.forName("goblinbob.mobends.core.data.EntityDatabase");
            database = databaseClass.getField("instance").get(null);
            databaseGet = databaseClass.getMethod("get", EntityLivingBase.class);
            bipedDataClass = Class.forName("goblinbob.mobends.standard.data.BipedEntityData");

            Class<?> configClass = Class.forName("goblinbob.mobends.standard.main.ModConfig");
            keepArmorVanilla = configClass.getMethod("shouldKeepArmorAsVanilla", Item.class);

            Class<?> factory = Class.forName("goblinbob.mobends.standard.client.model.armor.ArmorModelFactory");
            getArmorModel = factory.getMethod("getArmorModel", ModelBiped.class, boolean.class);
            available = true;
        } catch (Throwable ignored) {
            available = false;
        }
    }

    public static boolean isAnimated(EntityLivingBase entity) {
        if (entity == null) return false;
        init();
        if (!available) return false;
        try {
            Object bender = getForEntity.invoke(registry, entity);
            return bender != null && Boolean.TRUE.equals(isAnimated.invoke(bender));
        } catch (Throwable t) {
            return false;
        }
    }

    public static boolean keepArmorAsVanilla(Item item) {
        if (item == null) return true;
        init();
        if (!available) return true;
        try {
            return Boolean.TRUE.equals(keepArmorVanilla.invoke(null, item));
        } catch (Throwable t) {
            return true;
        }
    }

    /** Returns a Mo' Bends mutated armor model for this player, or null. */
    public static ModelBiped wrapArmor(ModelBiped suggested, EntityLivingBase entity, Item item) {
        if (suggested == null || entity == null) return null;
        init();
        if (!available) return null;
        try {
            if (keepArmorAsVanilla(item)) return null;
            if (!isAnimated(entity)) return null;
            Object data = databaseGet.invoke(database, entity);
            if (data == null || !bipedDataClass.isInstance(data)) return null;
            Object wrapped = getArmorModel.invoke(null, suggested, true);
            return wrapped instanceof ModelBiped ? (ModelBiped) wrapped : null;
        } catch (Throwable t) {
            return null;
        }
    }

    private MoBendsClientCompat() {
    }
}
