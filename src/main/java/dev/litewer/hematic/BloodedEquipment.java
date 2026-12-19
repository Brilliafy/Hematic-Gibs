package dev.litewer.hematic;

import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumHand;

/** Server-side blood staining for held items, armor and equipment washing. */
public final class BloodedEquipment {
    public static void stainHands(EntityLivingBase entity, float amount, int pigment) {
        if (entity == null || !(amount > 0.0f)) return;
        boolean changed = false;
        for (EnumHand hand : EnumHand.values()) {
            ItemStack stack = entity.getHeldItem(hand);
            if (stack.isEmpty() || stack.getItem() instanceof BrushItem) continue;
            if (ItemBlood.stain(stack, amount, pigment) > 0.0f) changed = true;
        }
        if (changed) markDirty(entity);
    }

    public static void stainArmor(EntityLivingBase entity, float amount, int pigment) {
        if (entity == null || !(amount > 0.0f)) return;
        boolean changed = false;
        Iterable<ItemStack> armor = entity.getArmorInventoryList();
        if (armor == null) return;
        for (ItemStack stack : armor) {
            if (stack == null || stack.isEmpty()) continue;
            if (ItemBlood.stain(stack, amount, pigment) > 0.0f) changed = true;
        }
        if (changed) markDirty(entity);
    }

    public static void stainWearer(EntityLivingBase entity, float amount, int pigment) {
        if (entity == null || !(amount > 0.0f)) return;
        stainHands(entity, amount, pigment);
        stainArmor(entity, amount, pigment);
    }

    public static void stainBoots(EntityLivingBase entity, float amount, int pigment) {
        if (entity == null || !(amount > 0.0f)) return;
        boolean changed = false;
        for (ItemStack stack : entity.getArmorInventoryList()) {
            if (stack == null || stack.isEmpty()) continue;
            if (stack.getItem() instanceof net.minecraft.item.ItemArmor
                    && ((net.minecraft.item.ItemArmor) stack.getItem()).getEquipmentSlot()
                    == net.minecraft.inventory.EntityEquipmentSlot.FEET) {
                if (ItemBlood.stain(stack, amount, pigment) > 0.0f) changed = true;
            }
        }
        if (changed) markDirty(entity);
    }

    public static boolean hasBlood(EntityLivingBase entity) {
        if (entity == null) return false;
        for (EnumHand hand : EnumHand.values()) {
            ItemStack stack = entity.getHeldItem(hand);
            if (stack != null && !stack.isEmpty() && !(stack.getItem() instanceof BrushItem) && ItemBlood.load(stack) > 0.01f) return true;
        }
        Iterable<ItemStack> armor = entity.getArmorInventoryList();
        if (armor != null) {
            for (ItemStack stack : armor) {
                if (stack != null && !stack.isEmpty() && ItemBlood.load(stack) > 0.01f) return true;
            }
        }
        return false;
    }

    /** Wash bloodied equipment in water/rain; returns total washed-off amount. */
    public static float wash(EntityLivingBase entity, boolean submerged) {
        if (entity == null) return 0.0f;
        float washed = 0.0f;
        boolean changed = false;
        for (EnumHand hand : EnumHand.values()) {
            ItemStack stack = entity.getHeldItem(hand);
            if (stack.isEmpty() || stack.getItem() instanceof BrushItem || !stack.hasTagCompound()) continue;
            float amount = ItemBlood.wash(stack, submerged);
            if (amount > 0.0f) {
                washed += amount;
                changed = true;
            }
        }
        Iterable<ItemStack> armor = entity.getArmorInventoryList();
        if (armor != null) {
            for (ItemStack stack : armor) {
                if (stack == null || stack.isEmpty() || !stack.hasTagCompound()) continue;
                float amount = ItemBlood.wash(stack, submerged);
                if (amount > 0.0f) {
                    washed += amount;
                    changed = true;
                }
            }
        }
        if (changed) markDirty(entity);
        return washed;
    }

    private static void markDirty(EntityLivingBase entity) {
        if (!(entity instanceof EntityPlayerMP)) return;
        EntityPlayerMP player = (EntityPlayerMP) entity;
        player.inventory.markDirty();
        try {
            player.inventoryContainer.detectAndSendChanges();
        } catch (Throwable ignored) {
        }
    }

    private BloodedEquipment() {
    }
}
