package dev.litewer.hematic;

import dev.litewer.hematic.core.MopScrub;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.RayTraceResult;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.WorldServer;

/** Server-side brush stroke controller. */
public final class BrushController {
    private static final Map<UUID, Stroke> STROKES = new HashMap<UUID, Stroke>();

    public static void stop(UUID player) {
        STROKES.remove(player);
    }

    public static void clear() {
        STROKES.clear();
    }

    public static double plane(SurfaceKey k) {
        BlockPos pos = k.pos();
        double base;
        switch (k.face().getAxis()) {
            case X:
                base = pos.getX();
                break;
            case Y:
                base = pos.getY();
                break;
            default:
                base = pos.getZ();
                break;
        }
        return base + k.plane() / 256.0;
    }

    public static boolean coplanar(SurfaceKey a, SurfaceKey b) {
        return a.face() == b.face() && Math.abs(plane(a) - plane(b)) < 0.003;
    }

    public static float tick(EntityPlayerMP player, ItemStack stack) {
        if (player == null || !player.isEntityAlive() || player.isSpectator() || !player.isHandActive()
                || !(stack.getItem() instanceof BrushItem) || player.getHeldItemMainhand() != stack) {
            if (player != null) stop(player.getUniqueID());
            return 0.0f;
        }
        Stroke s = STROKES.get(player.getUniqueID());
        if (s == null) {
            s = new Stroke();
            STROKES.put(player.getUniqueID(), s);
        }
        // Scrubbing only starts and continues while the camera is actually turned
        // left/right or up/down. Holding RMB without looking around does nothing.
        float yaw = player.rotationYaw;
        float pitch = player.rotationPitch;
        if (!s.hasRotation) {
            s.hasRotation = true;
            s.lastYaw = yaw;
            s.lastPitch = pitch;
        }
        float deltaYaw = net.minecraft.util.math.MathHelper.wrapDegrees(yaw - s.lastYaw);
        float deltaPitch = pitch - s.lastPitch;
        s.lastYaw = yaw;
        s.lastPitch = pitch;
        if (Math.abs(deltaYaw) + Math.abs(deltaPitch) < 0.05f) {
            s.previous = null;
            s.rhythm.quality = 0.0f;
            s.rhythm.combo = 0;
            return 0.0f;
        }
        WorldServer level = player.getServerWorld();
        long now = level.getTotalWorldTime();
        int elapsed = s.tick == Long.MIN_VALUE ? 1 : (int) Math.max(0L, Math.min(20L, now - s.tick));
        if (elapsed < 1) return 0.0f;
        s.tick = now;
        Vec3d eye = player.getPositionEyes(1.0f);
        Vec3d look = player.getLook(1.0f);
        RayTraceResult hit = FluidTrace.trace(level, eye, eye.add(look.scale(BrushItem.REACH))).hit;
        if (hit == null || hit.typeOfHit != RayTraceResult.Type.BLOCK) {
            s.previous = null;
            s.rhythm.quality = 0.0f;
            s.rhythm.combo = 0;
            return 0.0f;
        }
        RayTraceResult previous = s.previous;
        s.previous = hit;
        int dimension = level.provider.getDimension();
        boolean sameDimension = dimension == s.dimension;
        s.dimension = dimension;
        if (previous == null || !sameDimension
                || !coplanar(SurfaceKey.of(previous), SurfaceKey.of(hit))
                || previous.hitVec.distanceTo(hit.hitVec) > 0.65) {
            s.rhythm.quality = 0.0f;
            s.rhythm.combo = 0;
            return 0.0f;
        }
        SurfaceKey base = SurfaceKey.of(hit);
        s.rhythm.stroke(base.u(hit.hitVec) - base.u(previous.hitVec),
                base.v(hit.hitVec) - base.v(previous.hitVec), elapsed);
        BloodWorld world = BloodWorld.get(level);
        float picked = world.brushScrub(previous, hit, s.rhythm.quality, player.isSneaking(),
                BrushItem.load(stack) / 24.0f);
        if (picked > 0.0f) {
            BrushItem.absorb(stack, picked, player, world.lastBrushPigment);
            if (s.lastSoundTick == Long.MIN_VALUE || now - s.lastSoundTick >= 8L) {
                s.lastSoundTick = now;
                BloodSounds.brush(level, hit.hitVec, picked);
            }
        }
        return picked;
    }

    private BrushController() {
    }

    private static final class Stroke {
        long tick = Long.MIN_VALUE;
        long lastSoundTick = Long.MIN_VALUE;
        RayTraceResult previous;
        int dimension = Integer.MIN_VALUE;
        float lastYaw;
        float lastPitch;
        boolean hasRotation;
        final MopScrub.Rhythm rhythm = new MopScrub.Rhythm();
    }
}
