package dev.litewer.hematic;

import dev.litewer.hematic.core.FluidPalette;
import net.minecraft.item.ItemStack;

/** Shared client/server helper for how bloody an ItemStack should render. */
public final class BloodVisuals {
    public static float amount(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return 0.0f;
        float blood = ItemBlood.load(stack);
        if (WeaponBlood.accepts(stack)) blood = Math.max(blood, WeaponBlood.load(stack) * 1.6f);
        if (stack.getItem() instanceof BrushItem) blood = Math.max(blood, BrushItem.load(stack) * 0.16f);
        return Math.min(1.0f, Math.max(0.0f, blood / 3.2f));
    }

    /** Persistent 16x16 per-pixel blood map for this item stack, or null. */
    public static byte[] map(ItemStack stack) {
        byte[] map = ItemBlood.map(stack);
        return map == null ? null : map.clone();
    }

    public static int pigment(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return 0;
        if (ItemBlood.load(stack) > 0.01f) return ItemBlood.pigment(stack) & 0xFF;
        if (WeaponBlood.accepts(stack) && WeaponBlood.load(stack) > 0.01f) return WeaponBlood.pigment(stack) & 0xFF;
        if (stack.getItem() instanceof BrushItem) {
            int raw = BrushItem.pigment(stack) & 0xFF;
            return raw < FluidPalette.COUNT ? raw : 0;
        }
        return 0;
    }

    private BloodVisuals() {
    }
}
