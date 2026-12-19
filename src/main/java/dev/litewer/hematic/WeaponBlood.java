package dev.litewer.hematic;

import dev.litewer.hematic.core.Ballistics;
import java.util.Arrays;
import java.util.List;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemShield;
import net.minecraft.item.ItemStack;
import net.minecraft.item.ItemSword;
import net.minecraft.item.ItemTool;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.EnumHand;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.WorldServer;

/** Blood stored on melee weapons (stains + fling after hit). */
public final class WeaponBlood {
    private static final String KEY = "hematic_weapon_blood";

    public static boolean accepts(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return false;
        return stack.getItem() instanceof ItemSword
                || stack.getItem() instanceof ItemTool
                || stack.getItem() instanceof ItemShield;
    }

    public static float load(ItemStack stack) {
        if (stack == null || !stack.hasTagCompound()) return 0.0f;
        float value = stack.getTagCompound().getFloat(KEY);
        return Float.isFinite(value) ? MathHelper.clamp(value, 0.0f, 4.0f) : 0.0f;
    }

    public static int stage(ItemStack stack) {
        float amount = load(stack);
        return amount < 0.02f ? 0 : (amount < 0.65f ? 1 : (amount < 1.8f ? 2 : 3));
    }

    private static NBTTagCompound tag(ItemStack stack, boolean create) {
        if (stack == null) return null;
        NBTTagCompound root = stack.getTagCompound();
        if (root == null && create) {
            root = new NBTTagCompound();
            stack.setTagCompound(root);
        }
        return root;
    }

    private static void set(ItemStack stack, float amount) {
        NBTTagCompound root = tag(stack, amount >= 0.002f);
        if (root == null) return;
        if (amount < 0.002f) root.removeTag(KEY);
        else root.setFloat(KEY, amount);
    }

    public static int pigment(ItemStack stack) {
        if (stack == null || !stack.hasTagCompound()) return 0;
        return stack.getTagCompound().getByte("hematic_weapon_blood_fluid");
    }

    public static float stain(ItemStack stack, float amount, int pigment) {
        float before = load(stack);
        float accepted = stain(stack, amount);
        if (accepted > before * 0.35f && stack.getTagCompound() != null) {
            stack.getTagCompound().setByte("hematic_weapon_blood_fluid", (byte) pigment);
        }
        return accepted;
    }

    public static float stain(ItemStack stack, float amount) {
        if (!accepts(stack) || !Float.isFinite(amount) || amount <= 0.0f) return 0.0f;
        float before = load(stack);
        float accepted = Math.min(4.0f - before, amount);
        if (accepted > 0.0f) {
            set(stack, before + accepted);
        }
        return accepted;
    }

    public static float wash(ItemStack stack, boolean submerged) {
        float held = load(stack);
        if (held <= 0.0f || !accepts(stack)) return 0.0f;
        float next = submerged ? held * 0.45f - 0.02f : held * 0.86f - 0.006f;
        if (next < 0.02f) next = 0.0f;
        set(stack, next);
        return held - next;
    }

    public static void flingAfterHit(EntityLivingBase entity, EnumHand hand) {
        if (!(entity.world instanceof WorldServer)) return;
        WorldServer level = (WorldServer) entity.world;
        ItemStack stack = entity.getHeldItem(hand);
        float held = load(stack);
        if (held < 0.02f || !accepts(stack) || stack.getItem() instanceof ItemShield) return;
        long now = level.getTotalWorldTime();
        NBTTagCompound data = entity.getEntityData();
        if (data.hasKey("hematic_fling_tick") && now - data.getLong("hematic_fling_tick") < 8L) return;
        BloodWorld world = BloodWorld.get(level);
        if (world.remainingDropCapacity() < 2) return;
        data.setLong("hematic_fling_tick", now);
        Vec3d look = entity.getLookVec();
        Vec3d side = new Vec3d(look.z, 0.0, -look.x);
        Vec3d origin = entity.getPositionEyes(1.0f).add(look.scale(0.45))
                .add(side.scale(hand == EnumHand.MAIN_HAND ? 0.22 : -0.22)).add(0.0, -0.35, 0.0);
        float amount = Math.min(0.18f, held * 0.16f);
        set(stack, held - amount);
        Vec3d a = look.scale(0.2).add(side.scale(0.07)).add(0.0, 0.02, 0.0);
        Vec3d b = look.scale(0.15).add(side.scale(-0.04));
        List<Ballistics.Drop> drops = Arrays.asList(
                new Ballistics.Drop(origin.x, origin.y, origin.z, a.x, a.y, a.z, amount * 0.7f),
                new Ballistics.Drop(origin.x, origin.y, origin.z, b.x, b.y, b.z, amount * 0.3f));
        byte pigment = (byte) pigment(stack);
        for (Ballistics.Drop d : drops) d.pigment = pigment;
        world.spawn(drops, entity.getEntityId(), origin);
    }

    private WeaponBlood() {
    }
}
