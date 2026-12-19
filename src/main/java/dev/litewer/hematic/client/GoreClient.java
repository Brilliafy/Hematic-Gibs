package dev.litewer.hematic.client;

import dev.litewer.hematic.BloodNetwork;
import dev.litewer.hematic.HematicConfig;
import dev.litewer.hematic.core.GorePattern;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.util.math.Vec3d;
import net.minecraftforge.client.event.RenderWorldLastEvent;
import org.lwjgl.opengl.GL11;

/** Lightweight 1.12 gore chunk simulation + billboard renderer (no textures needed). */
public final class GoreClient {
    private static final List<Bit> BITS = new ArrayList<Bit>();
    private static final int MAX_ALIVE = 360;

    public static void receive(BloodNetwork.GoreMessage p) {
        Minecraft mc = Minecraft.getMinecraft();
        WorldClient level = mc.world;
        if (level == null || level.provider.getDimension() != p.dimension
                || !HematicConfig.gore || !HematicConfig.visible) return;
        if (mc.player != null && mc.player.getPositionVector().squareDistanceTo(p.origin) > 4096.0) return;
        GorePattern.Kind kind = GorePattern.Kind.values()[Math.max(0, Math.min(1, p.kind))];
        List<GorePattern.Chunk> chunks = GorePattern.emit(kind, p.origin, p.direction,
                p.strength, p.scale, p.pigment, p.seed);
        for (GorePattern.Chunk c : chunks) {
            if (BITS.size() >= MAX_ALIVE) BITS.remove(0);
            BITS.add(new Bit(c));
        }
    }

    /** Client-only gore burst (used by the direct Gibbed hook / local deaths). */
    public static void spawnLocal(GorePattern.Kind kind, Vec3d origin, Vec3d direction,
                                  float strength, float scale, int pigment, long seed) {
        if (!HematicConfig.gore || !HematicConfig.visible || !ClientBlood.visible) return;
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.world == null || mc.player == null) return;
        if (mc.player.getPositionVector().squareDistanceTo(origin) > 4096.0) return;
        List<GorePattern.Chunk> chunks = GorePattern.emit(kind, origin, direction,
                strength, scale, pigment, seed);
        for (GorePattern.Chunk c : chunks) {
            if (BITS.size() >= MAX_ALIVE) BITS.remove(0);
            BITS.add(new Bit(c));
        }
    }

    public static void tick() {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.world == null) {
            BITS.clear();
            return;
        }
        Iterator<Bit> it = BITS.iterator();
        while (it.hasNext()) {
            Bit b = it.next();
            if (++b.age > b.life) {
                it.remove();
                continue;
            }
            b.ox = b.x;
            b.oy = b.y;
            b.oz = b.z;
            b.vy -= 0.04;
            b.x += b.vx;
            b.y += b.vy;
            b.z += b.vz;
            b.vx *= 0.98;
            b.vz *= 0.98;
            b.vy *= 0.98;
            if (b.y < b.groundY) {
                b.y = b.groundY;
                b.vy = -b.vy * 0.22;
                b.vx *= 0.55;
                b.vz *= 0.55;
                if (Math.abs(b.vy) < 0.02) {
                    b.vx = 0.0;
                    b.vy = 0.0;
                    b.vz = 0.0;
                }
            }
        }
    }

    public static void render(Vec3d camera, float partial) {
        if (BITS.isEmpty()) return;
        Tessellator tess = Tessellator.getInstance();
        BufferBuilder buf = tess.getBuffer();
        buf.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_COLOR);
        Vec3d up = new Vec3d(0.0, 1.0, 0.0);
        for (Bit b : BITS) {
            float fade = Math.max(0.0f, Math.min(1.0f, (b.life - b.age - partial) / 20.0f));
            if (fade <= 0.0f) continue;
            Vec3d p = new Vec3d(b.ox + (b.x - b.ox) * partial,
                    b.oy + (b.y - b.oy) * partial, b.oz + (b.z - b.oz) * partial);
            if (p.squareDistanceTo(camera) > 4096.0) continue;
            Vec3d toCam = camera.subtract(p).normalize();
            Vec3d right = toCam.crossProduct(up);
            if (right.length() < 1.0E-4) right = new Vec3d(1.0, 0.0, 0.0);
            right = right.normalize();
            Vec3d v = right.crossProduct(toCam).normalize();
            double sx = b.sx * 0.5 * fade;
            double sy = b.sy * 0.5 * fade;
            Vec3d[] corners = new Vec3d[]{
                    p.subtract(right.scale(sx)).subtract(v.scale(sy)),
                    p.add(right.scale(sx)).subtract(v.scale(sy)),
                    p.add(right.scale(sx)).add(v.scale(sy)),
                    p.subtract(right.scale(sx)).add(v.scale(sy))};
            float r = ((b.rgb >> 16) & 0xFF) / 255.0f;
            float g = ((b.rgb >> 8) & 0xFF) / 255.0f;
            float bl = (b.rgb & 0xFF) / 255.0f;
            float shade = 0.72f + 0.28f * (float) Math.abs(toCam.y);
            for (Vec3d c : corners) {
                buf.pos(c.x - camera.x, c.y - camera.y, c.z - camera.z)
                        .color(r * shade, g * shade, bl * shade, fade)
                        .endVertex();
            }
            // Second crossed plane gives gore chunks a meaty 3D volume.
            Vec3d right2 = toCam.crossProduct(v);
            if (right2.length() > 1.0E-4) {
                right2 = right2.normalize();
                Vec3d v2 = right2.crossProduct(toCam).normalize();
                double sx2 = sx * 0.82;
                double sy2 = sy * 0.92;
                Vec3d[] cross = new Vec3d[]{
                        p.subtract(right2.scale(sx2)).subtract(v2.scale(sy2)),
                        p.add(right2.scale(sx2)).subtract(v2.scale(sy2)),
                        p.add(right2.scale(sx2)).add(v2.scale(sy2)),
                        p.subtract(right2.scale(sx2)).add(v2.scale(sy2))};
                float dark = shade * 0.68f;
                for (Vec3d c : cross) {
                    buf.pos(c.x - camera.x, c.y - camera.y, c.z - camera.z)
                            .color(r * dark, g * dark, bl * dark, fade)
                            .endVertex();
                }
            }
        }
        tess.draw();
    }

    public static void clear() {
        BITS.clear();
    }

    private GoreClient() {
    }

    private static final class Bit {
        double x, y, z, ox, oy, oz;
        double vx, vy, vz;
        double groundY;
        final float sx, sy;
        final int rgb;
        final int life;
        int age;

        Bit(GorePattern.Chunk c) {
            this.x = this.ox = c.x;
            this.y = this.oy = c.y;
            this.z = this.oz = c.z;
            // GorePattern speeds/sizes are already in world blocks per tick / blocks.
            // The old *20 conversion launched giant 2-4 block red slabs into the sky.
            this.vx = c.vx;
            this.vy = c.vy;
            this.vz = c.vz;
            this.sx = Math.max(0.015f, c.sx);
            this.sy = Math.max(0.015f, c.sy);
            this.rgb = c.rgb;
            this.life = c.life;
            WorldClient world = Minecraft.getMinecraft().world;
            double ground = c.y;
            if (world != null) {
                int by = (int) Math.floor(c.y);
                for (int i = 0; i < 8; ++i) {
                    net.minecraft.util.math.BlockPos pos = new net.minecraft.util.math.BlockPos(c.x, by - i, c.z);
                    if (world.isBlockLoaded(pos, false)
                            && world.getBlockState(pos).getMaterial().isSolid()) {
                        ground = by - i + 1.05;
                        break;
                    }
                }
            }
            this.groundY = ground;
        }
    }
}
