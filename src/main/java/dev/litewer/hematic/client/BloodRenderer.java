package dev.litewer.hematic.client;

import dev.litewer.hematic.Hematic;
import dev.litewer.hematic.HematicConfig;
import dev.litewer.hematic.SurfaceKey;
import dev.litewer.hematic.core.Ballistics;
import dev.litewer.hematic.core.BloodCanvas;
import dev.litewer.hematic.core.CompatibleMaterial;
import dev.litewer.hematic.core.FluidPalette;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.RayTraceResult;
import net.minecraft.util.math.Vec3d;
import net.minecraftforge.client.event.RenderWorldLastEvent;
import org.lwjgl.opengl.GL11;

/**
 * 1.12.2 world renderer. Surface films are drawn directly as 24x24 cell quads
 * with vertex colours (no dynamic texture / shader required), which is robust
 * with OptiFine/FoamFix and renders correctly on walls, ceilings and partial
 * block shapes. Droplets/mist keep textured ribbons.
 */
public final class BloodRenderer {
    private static final int MAX_FILM_QUADS = 24000;
    private static Vec3d viewOrigin = Vec3d.ZERO;
    private static long selectedTick = Long.MIN_VALUE;
    private static final ArrayList<SurfaceKey> selected = new ArrayList<SurfaceKey>();
    private static List<net.minecraft.entity.item.EntityItem> stainedItemCache = Collections.emptyList();
    private static long stainedItemTick = Long.MIN_VALUE;
    private static int stainedItemDimension = Integer.MIN_VALUE;

    public static void render(RenderWorldLastEvent event) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.world == null || !ClientBlood.visible || !HematicConfig.visible) return;
        WorldClient level = mc.world;
        float partial = event.getPartialTicks();
        Vec3d camera = new Vec3d(mc.getRenderManager().viewerPosX,
                mc.getRenderManager().viewerPosY, mc.getRenderManager().viewerPosZ);
        viewOrigin = camera;
        double range = HematicConfig.renderDistance;
        double rangeSq = range * range;
        long nowTick = level.getTotalWorldTime();
        if (selectedTick != nowTick) {
            selectedTick = nowTick;
            selected.clear();
            for (SurfaceKey k : ClientBlood.FILMS.keySet()) {
                BlockPos p = k.pos();
                double dx = p.getX() + 0.5 - camera.x;
                double dy = p.getY() + 0.5 - camera.y;
                double dz = p.getZ() + 0.5 - camera.z;
                if (dx * dx + dy * dy + dz * dz < rangeSq) selected.add(k);
            }
            Collections.sort(selected, new Comparator<SurfaceKey>() {
                @Override
                public int compare(SurfaceKey a, SurfaceKey b) {
                    return Double.compare(distSq(a.pos(), camera), distSq(b.pos(), camera));
                }
            });
            int limit = Math.min(512, HematicConfig.renderFilms);
            if (selected.size() > limit) selected.subList(limit, selected.size()).clear();
        }
        PuddleAppearance.refresh();
        ClientBlood.refreshVisibleGeometry(selected);
        boolean pixel = HematicConfig.style == HematicConfig.BloodStyle.PIXEL;

        // Vanilla leaves: lighting off, fog off, cull on, blend off, depthMask true,
        // texture2D on at this point (right before hand/GUI rendering).
        int previousShade = GL11.glGetInteger(GL11.GL_SHADE_MODEL);
        GlStateManager.pushMatrix();
        // Ensure per-vertex colours interpolate across cells (never flat-shaded grid).
        GlStateManager.shadeModel(GL11.GL_SMOOTH);
        GlStateManager.disableLighting();
        GlStateManager.disableCull();
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, 1, 0);
        GlStateManager.enableAlpha();
        GlStateManager.color(1.0f, 1.0f, 1.0f, 1.0f);
        try {
            GlStateManager.disableTexture2D();

            // Surface films: direct vertex-coloured 24x24 cell quads + item stains.
            java.util.List<net.minecraft.entity.item.EntityItem> stainedItems =
                    collectStainedItems(level);
            if (!selected.isEmpty() || !stainedItems.isEmpty()) {
                Tessellator tess = Tessellator.getInstance();
                BufferBuilder buf = tess.getBuffer();
                buf.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_COLOR);
                int quads = 0;
                for (int idx = 0; idx < selected.size() && quads < MAX_FILM_QUADS; ++idx) {
                    SurfaceKey key = selected.get(idx);
                    BlockPos pos = key.pos();
                    if (!level.isBlockLoaded(pos, false)) continue;
                    if (level.getBlockState(pos).getBlock().isAir(level.getBlockState(pos), level, pos)) continue;
                    BloodCanvas canvas = ClientBlood.FILMS.get(key);
                    if (canvas == null || !ClientBlood.surfaceVisible(key)) continue;
                    Vec3d normal = key.normal();
                    Vec3d center = key.point(0.5, 0.5);
                    if (camera.subtract(center).dotProduct(normal) < -0.02) continue;
                    float shade;
                    switch (key.face()) {
                        case UP: shade = 1.0f; break;
                        case DOWN: shade = 0.52f; break;
                        case NORTH:
                        case SOUTH: shade = 0.78f; break;
                        default: shade = 0.88f;
                    }
                    BlockPos lightPos = pos.offset(key.face());
                    float bright = ClientLight.brightness(level, lightPos,
                            ClientLight.packed(level, lightPos));
                    float glow = glowFactor(canvas);
                    if (glow > 0.0f) bright = Math.max(bright, 0.55f + 0.45f * glow);
                    boolean snow = ClientBlood.snow(key);
                    quads += renderSurfaceCells(buf, key, canvas, pixel, camera, center,
                            normal, shade, bright, snow, MAX_FILM_QUADS - quads);
                }
                for (net.minecraft.entity.item.EntityItem item : stainedItems) {
                    if (quads >= MAX_FILM_QUADS) break;
                    quads += renderItemStain(buf, item, camera, level);
                }
                tess.draw();
            }

            // Droplets and mist (textured ribbons).
            if (HematicConfig.meshDetail >= 0) {
                GlStateManager.enableTexture2D();
                mc.getTextureManager().bindTexture(Hematic.id(
                        pixel ? "textures/effect/stream_neutral_pixel.png" : "textures/effect/stream_neutral.png"));
                Tessellator tess = Tessellator.getInstance();
                BufferBuilder buf = tess.getBuffer();
                buf.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_TEX_COLOR_NORMAL);
                LiquidMesh.Sink sink = new LiquidMesh.Sink() {
                    int pigment;

                    @Override
                    public void pigment(int id) {
                        this.pigment = id;
                    }

                    @Override
                    public void vertex(Vec3d p, Vec3d n, float u, float v, float tint, int light) {
                        FluidPalette color = FluidPalette.of(this.pigment);
                        float bright = ClientLight.brightness(level, new BlockPos(p), light);
                        float r = (this.pigment == 0 ? 0.58f : color.red()) * tint;
                        float g = (this.pigment == 0 ? 0.025f : color.green()) * tint;
                        float b = (this.pigment == 0 ? 0.085f : color.blue()) * tint;
                        buf.pos(p.x - camera.x, p.y - camera.y, p.z - camera.z)
                                .tex(u, v)
                                .color(r * bright, g * bright, b * bright, 1.0f)
                                .normal((float) n.x, (float) n.y, (float) n.z)
                                .endVertex();
                    }
                };
                List<Ballistics.Drop> drops = new ArrayList<Ballistics.Drop>(ClientBlood.DROPS);
                LiquidMesh.render(drops, partial, HematicConfig.meshDetail, pixel, camera,
                        HematicConfig.lod, p -> ClientLight.packed(level, new BlockPos(p)), sink);
                ImpactMist.render(partial, pixel, camera, p -> ClientLight.packed(level, new BlockPos(p)), sink);
                tess.draw();
            }

            GlStateManager.disableTexture2D();
            GoreClient.render(camera, partial);
        } finally {
            GlStateManager.enableTexture2D();
            GlStateManager.disableBlend();
            GlStateManager.enableCull();
            GlStateManager.shadeModel(previousShade);
            GlStateManager.popMatrix();
        }
    }

    private static java.util.List<net.minecraft.entity.item.EntityItem> collectStainedItems(WorldClient level) {
        if (!HematicConfig.itemStains) return Collections.emptyList();
        long now = level.getTotalWorldTime();
        int dim = level.provider.getDimension();
        if (dim == stainedItemDimension && now >= stainedItemTick && now - stainedItemTick < 5L) {
            return stainedItemCache;
        }
        stainedItemTick = now;
        stainedItemDimension = dim;
        ArrayList<net.minecraft.entity.item.EntityItem> out = new ArrayList<net.minecraft.entity.item.EntityItem>();
        for (net.minecraft.entity.Entity e : level.loadedEntityList) {
            if (!(e instanceof net.minecraft.entity.item.EntityItem) || e.isDead) continue;
            net.minecraft.item.ItemStack stack = ((net.minecraft.entity.item.EntityItem) e).getItem();
            if (dev.litewer.hematic.ItemBlood.hasMapBlood(stack) || dev.litewer.hematic.ItemBlood.load(stack) > 0.03f) {
                out.add((net.minecraft.entity.item.EntityItem) e);
            }
        }
        stainedItemCache = out;
        return out;
    }

    public static void clear() {
        selected.clear();
        selectedTick = Long.MIN_VALUE;
        stainedItemCache = Collections.emptyList();
        stainedItemTick = Long.MIN_VALUE;
        stainedItemDimension = Integer.MIN_VALUE;
    }

    private static int renderItemStain(BufferBuilder buf, net.minecraft.entity.item.EntityItem item,
                                       Vec3d camera, WorldClient level) {
        net.minecraft.item.ItemStack stack = item.getItem();
        float amount = dev.litewer.hematic.ItemBlood.load(stack);
        if (amount <= 0.03f) return 0;
        float strength = Math.min(1.0f, amount / 4.0f);
        FluidPalette pal = FluidPalette.of(dev.litewer.hematic.ItemBlood.pigment(stack));
        double cx = (item.getEntityBoundingBox().minX + item.getEntityBoundingBox().maxX) * 0.5;
        double cz = (item.getEntityBoundingBox().minZ + item.getEntityBoundingBox().maxZ) * 0.5;
        double y = item.getEntityBoundingBox().minY + 0.012;
        RayTraceResult ground = level.rayTraceBlocks(
                new Vec3d(cx, item.posY + 0.2, cz), new Vec3d(cx, item.posY - 0.6, cz), false, true, false);
        if (ground != null && ground.typeOfHit == RayTraceResult.Type.BLOCK && ground.sideHit == EnumFacing.UP) {
            y = ground.hitVec.y + 0.012;
        }
        BlockPos lightPos = new BlockPos(cx, y + 0.05, cz);
        float bright = ClientLight.brightness(level, lightPos, ClientLight.packed(level, lightPos));
        float r = Math.min(1.0f, pal.red() * 1.25f) * bright;
        float g = Math.min(1.0f, pal.green() * 1.1f) * bright;
        float b = Math.min(1.0f, pal.blue() * 1.1f) * bright;
        float alpha = 0.38f + 0.42f * strength;
        long hash = item.getEntityId() * 341873128712L + 132897987541L;
        double angle = ((hash & 1023) / 1023.0) * Math.PI * 2.0;
        double radius = 0.20 + 0.22 * strength;
        int count = emitSoftPuddle(buf, cx, y, cz, radius, angle, r, g, b, alpha, camera, hash, 8);
        // A few small satellite droplets make the puddle look organic, never a square.
        for (int i = 0; i < 2; ++i) {
            long h = hash ^ (i * 0x9E3779B97F4A7C15L);
            double a = ((h & 1023) / 1023.0) * Math.PI * 2.0;
            double dist = radius * (0.95 + 0.55 * ((h >>> 10 & 255) / 255.0));
            double rad = 0.035 + 0.05 * ((h >>> 18 & 255) / 255.0) * (0.6 + strength);
            count += emitSoftPuddle(buf, cx + Math.cos(a) * dist, y + 0.001, cz + Math.sin(a) * dist,
                    rad, a, r * 0.92f, g * 0.92f, b * 0.92f, alpha * 0.85f, camera, h, 5);
        }
        return count;
    }

    /** Triangle-fan style quads (alpha fades to 0 at irregular rim) for soft puddles. */
    private static int emitSoftPuddle(BufferBuilder buf, double cx, double y, double cz, double radius,
                                      double angle, float r, float g, float b, float alpha,
                                      Vec3d camera, long hash, int segments) {
        int count = 0;
        double rimR = radius * 0.0;
        double prevX = 0.0;
        double prevZ = 0.0;
        boolean havePrev = false;
        for (int i = 0; i <= segments; ++i) {
            double t = (double) i / segments * Math.PI * 2.0 + angle;
            double wobble = 0.78 + 0.28 * Math.sin(t * 3.0 + (hash & 7)) + 0.12 * Math.sin(t * 5.0 + ((hash >> 3) & 7));
            double rr = radius * wobble;
            double px = cx + Math.cos(t) * rr;
            double pz = cz + Math.sin(t) * rr * 0.88;
            if (havePrev) {
                buf.pos(cx - camera.x, y - camera.y, cz - camera.z)
                        .color(r, g, b, alpha).endVertex();
                buf.pos(prevX - camera.x, y - camera.y, prevZ - camera.z)
                        .color(r * 0.72f, g * 0.72f, b * 0.72f, 0.0f).endVertex();
                buf.pos(px - camera.x, y - camera.y, pz - camera.z)
                        .color(r * 0.72f, g * 0.72f, b * 0.72f, 0.0f).endVertex();
                buf.pos(cx - camera.x, y - camera.y, cz - camera.z)
                        .color(r, g, b, alpha).endVertex();
                ++count;
            }
            prevX = px;
            prevZ = pz;
            havePrev = true;
        }
        return count;
    }

    private static double distSq(BlockPos p, Vec3d c) {
        double dx = p.getX() + 0.5 - c.x;
        double dy = p.getY() + 0.5 - c.y;
        double dz = p.getZ() + 0.5 - c.z;
        return dx * dx + dy * dy + dz * dz;
    }

    private static float glowFactor(BloodCanvas canvas) {
        if (canvas == null) return 0.0f;
        float total = 0.0f;
        float glow = 0.0f;
        for (int i = 0; i < 576; ++i) {
            float m = canvas.mass[i];
            if (m <= 0.0f) continue;
            total += m;
            int level = ClientLight.glowLevel(canvas.pigments[i]);
            if (level > 0) glow += m * level / 12.0f;
        }
        return total <= 0.0f ? 0.0f : Math.min(1.0f, glow / total * 1.6f);
    }

    // Reusable scratch buffers (render thread only).
    private static final float[] CELL_R = new float[576];
    private static final float[] CELL_G = new float[576];
    private static final float[] CELL_B = new float[576];
    private static final float[] CELL_A = new float[576];
    private static final float[] CELL_OCC = new float[576];
    private static final float[] CORNER_R = new float[625];
    private static final float[] CORNER_G = new float[625];
    private static final float[] CORNER_B = new float[625];
    private static final float[] CORNER_A = new float[625];

    /**
     * Renders one 24x24 surface canvas. Cell colours are bilinearly shared at
     * grid corners (same vertex colour on both sides of each edge) so pools
     * look like smooth liquid gradients instead of pixel blocks; border cells
     * pull inward/fade only where real adjacent cells are empty.
     */
    private static int renderSurfaceCells(BufferBuilder buf, SurfaceKey key, BloodCanvas canvas,
                                          boolean pixel, Vec3d camera, Vec3d center,
                                          Vec3d normal, float shade, float bright, boolean snow,
                                          int budget) {
        if (budget <= 0) return 0;
        byte[] packed = canvas.packed();
        boolean[] sup = canvas.supported;
        Vec3d toCam = camera.subtract(center);
        double camDist = toCam.length();
        double facing = camDist > 1.0E-4 ? Math.abs(toCam.scale(1.0 / camDist).dotProduct(normal)) : 1.0;
        float grazing = (float) Math.pow(1.0 - Math.min(1.0, facing), 1.6);
        for (int i = 0; i < 576; ++i) {
            int density = packed[i] & 0xFF;
            if (!sup[i] || density == 0) {
                CELL_A[i] = 0.0f;
                CELL_OCC[i] = 0.0f;
                continue;
            }
            int wet = packed[i + 576] & 0xFF;
            int pigment = packed[i + 1152] & 0xFF;
            if (snow) pigment |= 0x80;
            int argb = CompatibleMaterial.pixel(0, 0xFF000000 | density | (wet << 8) | (pigment << 16), 255, pixel);
            int alpha = (argb >>> 24) & 0xFF;
            if (alpha < 2) {
                CELL_A[i] = 0.0f;
                CELL_OCC[i] = 0.0f;
                continue;
            }
            float r = ((argb & 0xFF) / 255.0f) * shade * bright;
            float g = (((argb >>> 8) & 0xFF) / 255.0f) * shade * bright;
            float b = (((argb >>> 16) & 0xFF) / 255.0f) * shade * bright;
            float wetness = wet / 255.0f;
            if (HematicConfig.gloss && wetness > 0.04f) {
                float shine = wetness * (0.07f + 0.28f * grazing);
                r = Math.min(1.0f, r + shine * 0.60f);
                g = Math.min(1.0f, g + shine * 0.25f);
                b = Math.min(1.0f, b + shine * 0.25f);
            }
            CELL_R[i] = r;
            CELL_G[i] = g;
            CELL_B[i] = b;
            CELL_A[i] = alpha / 255.0f;
            // Any visible blood cell counts as occupied; using a low threshold
            // removes per-cell gaps/seams (the old pixel-grid look).
            CELL_OCC[i] = Math.min(1.0f, (density / 255.0f) / 0.035f);
        }
        // 25x25 corner grid: blend the (up to) 4 cells touching each grid corner.
        for (int gy = 0; gy <= 24; ++gy) {
            for (int gx = 0; gx <= 24; ++gx) {
                float sr = 0.0f;
                float sg = 0.0f;
                float sb = 0.0f;
                float sa = 0.0f;
                float occSum = 0.0f;
                int count = 0;
                for (int dy = -1; dy <= 0; ++dy) {
                    for (int dx = -1; dx <= 0; ++dx) {
                        // Clamp to the block border so adjacent block surfaces keep
                        // continuous colours/alphas (no grid seams at block edges).
                        int x = Math.max(0, Math.min(23, gx + dx));
                        int y = Math.max(0, Math.min(23, gy + dy));
                        int idx = x + y * 24;
                        float a = CELL_A[idx];
                        if (a <= 0.001f) continue;
                        sr += CELL_R[idx] * a;
                        sg += CELL_G[idx] * a;
                        sb += CELL_B[idx] * a;
                        sa += a;
                        occSum += CELL_OCC[idx];
                        ++count;
                    }
                }
                int k = gx + gy * 25;
                if (count == 0) {
                    CORNER_R[k] = 0.0f;
                    CORNER_G[k] = 0.0f;
                    CORNER_B[k] = 0.0f;
                    CORNER_A[k] = 0.0f;
                } else {
                    float inv = 1.0f / sa;
                    CORNER_R[k] = sr * inv;
                    CORNER_G[k] = sg * inv;
                    CORNER_B[k] = sb * inv;
                    float edgeFade = 0.66f + 0.34f * (occSum * 0.25f);
                    CORNER_A[k] = (sa / count) * edgeFade;
                }
            }
        }
        float smooth = HematicConfig.smoothing ? (pixel ? 0.10f : 0.16f) : 0.0f;
        int quads = 0;
        for (int cy = 0; cy < 24; ++cy) {
            for (int cx = 0; cx < 24; ++cx) {
                int idx = cx + cy * 24;
                if (CELL_A[idx] <= 0.002f) continue;
                if (quads >= budget) return quads;
                float self = CELL_OCC[idx];
                float nU0 = occ(cx - 1, cy, self);
                float nU1 = occ(cx + 1, cy, self);
                float nV0 = occ(cx, cy - 1, self);
                float nV1 = occ(cx, cy + 1, self);
                double u0 = cx / 24.0;
                double u1 = (cx + 1) / 24.0;
                double v0 = cy / 24.0;
                double v1 = (cy + 1) / 24.0;
                double uc = (u0 + u1) * 0.5;
                double vc = (v0 + v1) * 0.5;
                double uL = u0 + (uc - u0) * smooth * (1.0f - nU0);
                double uR = u1 - (u1 - uc) * smooth * (1.0f - nU1);
                double vB = v0 + (vc - v0) * smooth * (1.0f - nV0);
                double vT = v1 - (v1 - vc) * smooth * (1.0f - nV1);
                int kLB = cx + cy * 25;
                int kRB = (cx + 1) + cy * 25;
                int kRT = (cx + 1) + (cy + 1) * 25;
                int kLT = cx + (cy + 1) * 25;
                Vec3d off = normal.scale(0.004);
                vertex(buf, key.point(uL, vB).add(off), camera, CORNER_R[kLB], CORNER_G[kLB], CORNER_B[kLB], CORNER_A[kLB]);
                vertex(buf, key.point(uR, vB).add(off), camera, CORNER_R[kRB], CORNER_G[kRB], CORNER_B[kRB], CORNER_A[kRB]);
                vertex(buf, key.point(uR, vT).add(off), camera, CORNER_R[kRT], CORNER_G[kRT], CORNER_B[kRT], CORNER_A[kRT]);
                vertex(buf, key.point(uL, vT).add(off), camera, CORNER_R[kLT], CORNER_G[kLT], CORNER_B[kLT], CORNER_A[kLT]);
                ++quads;
            }
        }
        return quads;
    }

    private static float occ(int x, int y, float borderFallback) {
        if (x < 0 || x >= 24 || y < 0 || y >= 24) return borderFallback;
        return CELL_OCC[x + y * 24];
    }

    private static void vertex(BufferBuilder buf, Vec3d p, Vec3d camera,
                               float r, float g, float b, float a) {
        if (a <= 0.001f) {
            // Tiny nonzero alpha keeps quads valid while effectively invisible.
            a = 0.001f;
        }
        buf.pos(p.x - camera.x, p.y - camera.y, p.z - camera.z)
                .color(Math.min(1.0f, r), Math.min(1.0f, g), Math.min(1.0f, b), Math.min(1.0f, a))
                .endVertex();
    }

    private static float cellDensity(byte[] packed, boolean[] supported, int x, int y, float borderFallback) {
        // Treat block borders as continuing so multi-block puddles have no seams;
        // smoothing happens only against real adjacent cells inside this canvas.
        if (x < 0 || x >= 24 || y < 0 || y >= 24) return borderFallback;
        int idx = x + y * 24;
        if (supported != null && !supported[idx]) return 0.0f;
        // Occupancy, not raw log density: ordinary blood cells must read as full so
        // continuous pools never get gaps between cells (the old checkerboard bug).
        float density = (packed[idx] & 0xFF) / 255.0f;
        return Math.min(1.0f, density / 0.11f);
    }

    /**
     * Soft, organic cell quad: corners pull inward and fade toward empty
     * neighbours so splats/puddles look rounded instead of 24x24 pixel blocks.
     */
    private static void emitCellSmooth(BufferBuilder buf, SurfaceKey key, byte[] packed,
                                       boolean[] supported, int cx, int cy,
                                       double u0, double u1, double v0, double v1, double offset,
                                       float r, float g, float b, float alpha,
                                       Vec3d n, Vec3d camera, float smooth) {
        float self = cellDensity(packed, supported, cx, cy, 0.0f);
        float nU0 = cellDensity(packed, supported, cx - 1, cy, self);
        float nU1 = cellDensity(packed, supported, cx + 1, cy, self);
        float nV0 = cellDensity(packed, supported, cx, cy - 1, self);
        float nV1 = cellDensity(packed, supported, cx, cy + 1, self);
        double uc = (u0 + u1) * 0.5;
        double vc = (v0 + v1) * 0.5;
        double uL = u0 + (uc - u0) * smooth * (1.0f - nU0);
        double uR = u1 - (u1 - uc) * smooth * (1.0f - nU1);
        double vB = v0 + (vc - v0) * smooth * (1.0f - nV0);
        double vT = v1 - (v1 - vc) * smooth * (1.0f - nV1);
        Vec3d off = n.scale(offset);
        float aLB = alpha * (0.72f + 0.28f * 0.5f * (nU0 + nV0));
        float aRB = alpha * (0.72f + 0.28f * 0.5f * (nU1 + nV0));
        float aRT = alpha * (0.72f + 0.28f * 0.5f * (nU1 + nV1));
        float aLT = alpha * (0.72f + 0.28f * 0.5f * (nU0 + nV1));
        Vec3d pLB = key.point(uL, vB).add(off);
        Vec3d pRB = key.point(uR, vB).add(off);
        Vec3d pRT = key.point(uR, vT).add(off);
        Vec3d pLT = key.point(uL, vT).add(off);
        buf.pos(pLB.x - camera.x, pLB.y - camera.y, pLB.z - camera.z).color(r, g, b, aLB).endVertex();
        buf.pos(pRB.x - camera.x, pRB.y - camera.y, pRB.z - camera.z).color(r, g, b, aRB).endVertex();
        buf.pos(pRT.x - camera.x, pRT.y - camera.y, pRT.z - camera.z).color(r, g, b, aRT).endVertex();
        buf.pos(pLT.x - camera.x, pLT.y - camera.y, pLT.z - camera.z).color(r, g, b, aLT).endVertex();
    }

    private static void emitCell(BufferBuilder buf, SurfaceKey key, double u0, double v0,
                                 double u1, double v1, double offset, float r, float g, float b,
                                 float alpha, Vec3d n, Vec3d camera) {
        Vec3d off = n.scale(offset);
        boolean forward = key.face() == EnumFacing.SOUTH || key.face() == EnumFacing.DOWN
                || key.face() == EnumFacing.WEST;
        double[][] uv;
        if (forward) {
            uv = new double[][]{{u0, v0}, {u1, v0}, {u1, v1}, {u0, v1}};
        } else {
            uv = new double[][]{{u0, v1}, {u1, v1}, {u1, v0}, {u0, v0}};
        }
        for (double[] v : uv) {
            Vec3d p = key.point(v[0], v[1]).add(off);
            buf.pos(p.x - camera.x, p.y - camera.y, p.z - camera.z)
                    .color(r, g, b, alpha)
                    .endVertex();
        }
    }

    private BloodRenderer() {
    }
}
