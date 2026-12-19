package dev.litewer.hematic;

import net.minecraft.init.SoundEvents;
import net.minecraft.util.SoundCategory;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

/** Layered vanilla wet/gore sound effects for impacts, gibs and brush work. */
public final class BloodSounds {
    public static void impact(World world, Vec3d pos, float damage, boolean lethal, int pigment) {
        if (!HematicConfig.bloodSounds || world == null || world.isRemote || pos == null) return;
        if (damage < 1.5f && !lethal) return;
        float volume = MathHelper.clamp(0.16f + damage * 0.045f, 0.16f, 0.85f);
        if (lethal) volume = Math.min(1.0f, volume + 0.18f);
        float pitch = 0.58f + world.rand.nextFloat() * 0.26f - Math.min(0.15f, damage * 0.004f);
        world.playSound(null, pos.x, pos.y, pos.z, SoundEvents.ENTITY_SLIME_SQUISH,
                SoundCategory.PLAYERS, volume * 0.85f, Math.max(0.35f, pitch));
        if (damage >= 5.0f || lethal) {
            world.playSound(null, pos.x, pos.y, pos.z, SoundEvents.ENTITY_GENERIC_SPLASH,
                    SoundCategory.PLAYERS, volume * 0.55f, 0.62f + world.rand.nextFloat() * 0.2f);
        }
        if (lethal) {
            world.playSound(null, pos.x, pos.y, pos.z, SoundEvents.BLOCK_SLIME_BREAK,
                    SoundCategory.PLAYERS, volume * 0.7f, 0.45f + world.rand.nextFloat() * 0.15f);
        }
    }

    public static void gib(World world, Vec3d pos, float scale) {
        if (!HematicConfig.bloodSounds || world == null || world.isRemote || pos == null) return;
        float volume = MathHelper.clamp(0.8f + scale * 0.18f, 0.7f, 1.25f);
        world.playSound(null, pos.x, pos.y, pos.z, SoundEvents.ENTITY_SLIME_SQUISH,
                SoundCategory.PLAYERS, volume, 0.42f + world.rand.nextFloat() * 0.12f);
        world.playSound(null, pos.x, pos.y, pos.z, SoundEvents.BLOCK_SLIME_BREAK,
                SoundCategory.PLAYERS, volume * 0.9f, 0.38f + world.rand.nextFloat() * 0.12f);
        world.playSound(null, pos.x, pos.y, pos.z, SoundEvents.ENTITY_GENERIC_SPLASH,
                SoundCategory.PLAYERS, volume * 0.7f, 0.55f + world.rand.nextFloat() * 0.15f);
    }

    public static void landing(World world, Vec3d pos, float amount) {
        if (!HematicConfig.bloodSounds || world == null || world.isRemote || pos == null) return;
        float volume = MathHelper.clamp(0.12f + amount * 0.06f, 0.1f, 0.55f);
        world.playSound(null, pos.x, pos.y, pos.z, SoundEvents.ENTITY_SLIME_SQUISH,
                SoundCategory.PLAYERS, volume, 0.6f + world.rand.nextFloat() * 0.25f);
    }

    public static void brush(World world, Vec3d pos, float amount) {
        if (!HematicConfig.bloodSounds || world == null || world.isRemote || pos == null || amount <= 0.0f) return;
        float volume = MathHelper.clamp(0.08f + amount * 0.05f, 0.06f, 0.32f);
        world.playSound(null, pos.x, pos.y, pos.z, SoundEvents.BLOCK_SLIME_HIT,
                SoundCategory.PLAYERS, volume, 0.75f + world.rand.nextFloat() * 0.35f);
    }

    private BloodSounds() {
    }
}
