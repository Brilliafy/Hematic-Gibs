package dev.litewer.hematic.client;

import dev.litewer.hematic.BloodNetwork;
import dev.litewer.hematic.Hematic;
import dev.litewer.hematic.HematicConfig;
import dev.litewer.hematic.core.FluidPalette;
import java.util.Random;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.MathHelper;
import net.minecraftforge.client.event.RenderGameOverlayEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import org.lwjgl.opengl.GL11;

/**
 * Immersive screen-edge blood splatter / low-health vignette, plus a smooth
 * high-definition first-person kill splatter with blood rivulets running down
 * the screen.
 */
public final class BloodHudOverlay {
    private static final ResourceLocation TEX = Hematic.id("textures/gui/blood_hud.png");
    private static float damagePulse;
    private static float coatIntensity;
    private static float lastHealth = -1.0f;

    private static final float SPLATTER_DURATION = 2.8f;
    private static final int DRIPS = 36;
    private static final float[] dripX = new float[DRIPS];
    private static final float[] dripY = new float[DRIPS];
    private static final float[] dripSpeed = new float[DRIPS];
    private static final float[] dripWidth = new float[DRIPS];
    private static final float[] dripDelay = new float[DRIPS];
    private static final float[] dripAlpha = new float[DRIPS];
    private static final float[] dripWobble = new float[DRIPS];
    private static final float[] dripBead = new float[DRIPS];
    private static boolean splatterActive;
    private static float splatterAge;
    private static float splatterIntensity;
    private static int splatterPigment;
    private static long splatterSeed;
    private static ResourceLocation splatterTexture;
    private static ResourceLocation trailTexture;
    private static ResourceLocation beadTexture;

    public static void triggerSplatter(BloodNetwork.SplatterMessage message) {
        if (message == null || !HematicConfig.killScreenSplatter
                || !HematicConfig.screenBlood || !HematicConfig.visible
                || !ClientBlood.visible || HematicConfig.screenBloodOpacity <= 0.005) return;
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.world == null || mc.player == null) return;
        if (mc.world.provider.getDimension() != message.dimension) return;
        float power = Float.isFinite(message.intensity)
                ? MathHelper.clamp(message.intensity, 0.15f, 1.0f) : 0.7f;
        if (splatterActive && splatterAge < 0.35f) {
            splatterIntensity = Math.max(splatterIntensity, power);
        } else {
            splatterActive = true;
            splatterAge = 0.0f;
            splatterIntensity = power;
            splatterPigment = message.pigment & 0xFF;
            splatterSeed = message.seed;
            initDrips(message.seed);
        }
    }

    private static void initDrips(long seed) {
        Random rnd = new Random(seed ^ 0x9E3779B97F4A7C15L);
        for (int i = 0; i < DRIPS; ++i) {
            dripX[i] = rnd.nextFloat();
            dripY[i] = 0.02f + rnd.nextFloat() * 0.64f;
            dripSpeed[i] = 0.26f + rnd.nextFloat() * 0.54f;
            float w = rnd.nextFloat();
            dripWidth[i] = 0.007f + w * w * 0.021f;
            dripDelay[i] = rnd.nextFloat() * 0.24f;
            dripAlpha[i] = 0.5f + rnd.nextFloat() * 0.5f;
            dripWobble[i] = 0.7f + rnd.nextFloat() * 2.4f;
            dripBead[i] = rnd.nextFloat();
        }
    }

    @SubscribeEvent
    public void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getMinecraft();
        EntityPlayer player = mc.player;
        if (player == null || mc.world == null) {
            reset();
            return;
        }
        if (splatterActive) {
            splatterAge += 0.05f;
            if (splatterAge >= SPLATTER_DURATION) splatterActive = false;
        }
        float health = player.getHealth();
        if (lastHealth >= 0.0f && health < lastHealth - 0.01f) {
            float lost = lastHealth - health;
            damagePulse = Math.min(1.0f, Math.max(damagePulse, 0.5f + lost * 0.06f));
        }
        if (player.hurtTime > 0 && damagePulse < 0.45f) damagePulse = 0.45f;
        lastHealth = health;
        damagePulse *= 0.93f;
        if (damagePulse < 0.01f) damagePulse = 0.0f;
        byte[] regions = ClientBlood.regions(player);
        float coat = 0.0f;
        if (regions != null && regions.length >= 8) {
            float sum = 0.0f;
            for (int i = 0; i < 8; ++i) sum += (regions[i] & 0xFF);
            coat = Math.min(1.0f, sum / 900.0f);
        }
        coatIntensity += (coat - coatIntensity) * 0.12f;
    }

    @SubscribeEvent
    public void render(RenderGameOverlayEvent.Post event) {
        // Render after the vanilla vignette/helmet layer, before hotbar/health/chat.
        if (event.getType() != RenderGameOverlayEvent.ElementType.HELMET) return;
        if (!HematicConfig.screenBlood || !HematicConfig.visible || !ClientBlood.visible) return;
        if (HematicConfig.screenBloodOpacity <= 0.005) return;
        Minecraft mc = Minecraft.getMinecraft();
        EntityPlayer player = mc.player;
        if (player == null || mc.world == null || player.isSpectator()) return;
        float healthFrac = player.getMaxHealth() > 0.0f
                ? player.getHealth() / player.getMaxHealth() : 1.0f;
        float lowHealth = Math.min(1.0f, Math.max(0.0f, (0.5f - healthFrac) / 0.5f)) * 0.62f;
        float intensity = Math.max(damagePulse * 0.92f, Math.max(lowHealth, coatIntensity * 0.72f));
        boolean drawVignette = intensity > 0.015f;
        boolean drawSplatter = splatterActive;
        if (!drawVignette && !drawSplatter) return;
        float alpha = (float) Math.min(1.0, intensity * HematicConfig.screenBloodOpacity);
        if (player.isDead) alpha *= 0.65f;

        boolean blendWasEnabled = GL11.glIsEnabled(GL11.GL_BLEND);
        boolean depthWasEnabled = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
        boolean depthMask;
        try {
            depthMask = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
        } catch (Throwable ignored) {
            depthMask = true;
        }
        GlStateManagerCompat.disableDepth();
        GlStateManagerCompat.depthMask(false);
        GlStateManagerCompat.enableBlend();
        GlStateManagerCompat.blendAlpha();
        ScaledResolution res = event.getResolution();
        if (drawVignette) {
            GlStateManagerCompat.color(1.0f, 1.0f, 1.0f, alpha);
            mc.getTextureManager().bindTexture(TEX);
            setLinearClamp();
            Gui.drawModalRectWithCustomSizedTexture(0, 0, 0.0f, 0.0f,
                    res.getScaledWidth(), res.getScaledHeight(), 1024.0f, 1024.0f);
        }
        if (drawSplatter) {
            renderSplatter(mc, res, event.getPartialTicks());
        }
        GlStateManagerCompat.color(1.0f, 1.0f, 1.0f, 1.0f);
        if (depthMask) GlStateManagerCompat.depthMask(true);
        if (depthWasEnabled) GlStateManagerCompat.enableDepth();
        else GlStateManagerCompat.disableDepth();
        if (!blendWasEnabled) GlStateManagerCompat.disableBlend();
    }

    private static void renderSplatter(Minecraft mc, ScaledResolution res, float partial) {
        if (mc.gameSettings.thirdPersonView != 0) return;
        float age = splatterAge + partial * 0.05f;
        if (age >= SPLATTER_DURATION) {
            splatterActive = false;
            return;
        }
        ensureSplatTextures(mc);
        int sw = res.getScaledWidth();
        int sh = res.getScaledHeight();
        float opacity = splatterIntensity * (float) HematicConfig.screenBloodOpacity;
        if (opacity <= 0.005f) return;
        FluidPalette pal = FluidPalette.of(splatterPigment);
        float r = MathHelper.clamp(pal.red() * 0.78f + 0.14f, 0.0f, 1.0f);
        float g = MathHelper.clamp(pal.green() * 0.42f + 0.015f, 0.0f, 1.0f);
        float b = MathHelper.clamp(pal.blue() * 0.42f + 0.018f, 0.0f, 1.0f);
        float baseFade = 1.0f - smoothstep(1.15f, SPLATTER_DURATION, age);
        float dripFade = 1.0f - smoothstep(SPLATTER_DURATION - 0.9f, SPLATTER_DURATION, age);
        GlStateManagerCompat.color(1.0f, 1.0f, 1.0f, 1.0f);

        // Smooth high-resolution splatter mask stretched over the screen.
        if (baseFade > 0.01f) {
            mc.getTextureManager().bindTexture(splatterTexture);
            setLinearClamp();
            boolean flipU = (splatterSeed & 1L) != 0L;
            boolean flipV = (splatterSeed & 2L) != 0L;
            float u0 = flipU ? 1.0f : 0.0f;
            float u1 = flipU ? 0.0f : 1.0f;
            float v0 = flipV ? 1.0f : 0.0f;
            float v1 = flipV ? 0.0f : 1.0f;
            drawQuad(0, 0, sw, sh, u0, v0, u1, v1, r * 1.05f, g, b, opacity * baseFade * 0.92f);
        }

        // Running rivulets with leading droplets.
        if (dripFade > 0.01f) {
            for (int i = 0; i < DRIPS; ++i) {
                float t = age - dripDelay[i];
                if (t <= 0.0f) continue;
                float width = dripWidth[i] * sh;
                float startX = dripX[i] * sw;
                float startY = dripY[i] * sh;
                float headY = startY + dripSpeed[i] * (t + 0.22f * t * t) * sh;
                if (startY > sh + 8.0f) continue;
                float headX = startX + (float) Math.sin(t * dripWobble[i] * 2.4f + i * 1.7f)
                        * width * 0.35f;
                float a = opacity * dripFade * dripAlpha[i];
                float trailBottom = Math.min(headY, sh + width * 2.0f);
                if (trailBottom > startY + 1.0f) {
                    mc.getTextureManager().bindTexture(trailTexture);
                    setLinearClamp();
                    drawQuad(headX - width * 0.5f, startY, width, trailBottom - startY,
                            0.0f, 0.0f, 1.0f, 1.0f, r * 0.92f, g, b, a * 0.82f);
                }
                if (headY < sh + width * 2.5f && headY > -width) {
                    float bw = width * (1.12f + 0.34f * dripBead[i]);
                    float bh = bw * (1.25f + 0.38f * dripBead[i]);
                    mc.getTextureManager().bindTexture(beadTexture);
                    setLinearClamp();
                    drawQuad(headX - bw * 0.5f, headY - bh * 0.5f, bw, bh,
                            0.0f, 0.0f, 1.0f, 1.0f, r, g, b, a * 0.96f);
                }
            }
        }
    }

    private static void setLinearClamp() {
        GlStateManager.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
        GlStateManager.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
        GlStateManager.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL11.GL_CLAMP);
        GlStateManager.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL11.GL_CLAMP);
    }

    private static void drawQuad(float x, float y, float w, float h,
                                 float u0, float v0, float u1, float v1,
                                 float r, float g, float b, float a) {
        if (!(w > 0.0f) || !(h > 0.0f) || !(a > 0.003f)) return;
        Tessellator tessellator = Tessellator.getInstance();
        BufferBuilder buf = tessellator.getBuffer();
        buf.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_TEX_COLOR);
        buf.pos(x, y + h, 0.0).tex(u0, v1).color(r, g, b, a).endVertex();
        buf.pos(x + w, y + h, 0.0).tex(u1, v1).color(r, g, b, a).endVertex();
        buf.pos(x + w, y, 0.0).tex(u1, v0).color(r, g, b, a).endVertex();
        buf.pos(x, y, 0.0).tex(u0, v0).color(r, g, b, a).endVertex();
        tessellator.draw();
    }

    private static void ensureSplatTextures(Minecraft mc) {
        if (splatterTexture != null && trailTexture != null && beadTexture != null) return;
        if (splatterTexture == null) splatterTexture = buildSplatTexture(mc);
        if (trailTexture == null) trailTexture = buildTrailTexture(mc);
        if (beadTexture == null) beadTexture = buildBeadTexture(mc);
    }

    private static ResourceLocation buildSplatTexture(Minecraft mc) {
        final int size = 512;
        float[] density = new float[size * size];
        Random rnd = new Random(0x51A77E12L);
        for (int i = 0; i < 17; ++i) {
            float cx = 0.5f + (rnd.nextFloat() - 0.5f) * 0.88f;
            float cy = 0.42f + (rnd.nextFloat() - 0.5f) * 0.78f;
            float rx = 0.075f + rnd.nextFloat() * 0.18f;
            float ry = rx * (0.72f + rnd.nextFloat() * 0.62f);
            if (i < 3) {
                rx *= 1.45f;
                ry *= 1.25f;
            }
            addBlob(density, size, cx, cy, rx, ry, 0.80f + rnd.nextFloat() * 0.55f);
            int satellites = 5 + rnd.nextInt(9);
            for (int k = 0; k < satellites; ++k) {
                double ang = rnd.nextDouble() * Math.PI * 2.0;
                float dist = (0.55f + rnd.nextFloat() * 1.15f) * Math.max(rx, ry);
                float sx = cx + (float) Math.cos(ang) * dist;
                float sy = cy + (float) Math.sin(ang) * dist * 0.78f;
                float sr = 0.003f + rnd.nextFloat() * rnd.nextFloat() * 0.018f;
                addBlob(density, size, sx, sy, sr * (0.7f + rnd.nextFloat() * 0.9f), sr,
                        0.75f + rnd.nextFloat() * 0.55f);
            }
        }
        for (int i = 0; i < 22; ++i) {
            float cx = 0.08f + rnd.nextFloat() * 0.84f;
            float cy = 0.12f + rnd.nextFloat() * 0.65f;
            float rx = 0.008f + rnd.nextFloat() * 0.022f;
            float ry = 0.030f + rnd.nextFloat() * 0.10f;
            addBlob(density, size, cx, cy, rx, ry, 0.55f + rnd.nextFloat() * 0.45f);
        }
        DynamicTexture texture = new DynamicTexture(size, size);
        int[] data = texture.getTextureData();
        for (int y = 0; y < size; ++y) {
            int row = y * size;
            for (int x = 0; x < size; ++x) {
                float d = density[row + x];
                if (d <= 0.001f) continue;
                float nx = (x + 0.5f) / size;
                float ny = (y + 0.5f) / size;
                float noise = valueNoise(nx * 11.0f, ny * 11.0f, 0x2F6E2B1)
                        * 0.65f + valueNoise(nx * 27.0f, ny * 27.0f, 0x7A3D19E) * 0.35f;
                float field = d + noise * 0.14f;
                float a = smoothstep(0.16f, 0.82f, field);
                if (a <= 0.004f) continue;
                float shade = MathHelper.clamp(0.74f + 0.26f * smoothstep(0.25f, 0.95f, field)
                        + 0.06f * valueNoise(nx * 6.0f, ny * 6.0f, 0x4B1D5C7), 0.62f, 1.0f);
                int alpha = (int) (a * 244.0f);
                int grey = (int) (shade * 255.0f);
                data[row + x] = (alpha << 24) | (grey << 16) | (grey << 8) | grey;
            }
        }
        texture.updateDynamicTexture();
        return mc.getTextureManager().getDynamicTextureLocation("hematic_screen_splat", texture);
    }

    private static void addBlob(float[] density, int size, float cx, float cy,
                                float rx, float ry, float strength) {
        if (rx <= 0.0005f || ry <= 0.0005f) return;
        int x0 = Math.max(0, (int) ((cx - rx) * size));
        int x1 = Math.min(size - 1, (int) ((cx + rx) * size) + 1);
        int y0 = Math.max(0, (int) ((cy - ry) * size));
        int y1 = Math.min(size - 1, (int) ((cy + ry) * size) + 1);
        float invRx2 = 1.0f / (rx * rx);
        float invRy2 = 1.0f / (ry * ry);
        for (int y = y0; y <= y1; ++y) {
            float dy = (y + 0.5f) / size - cy;
            float yTerm = dy * dy * invRy2;
            if (yTerm >= 1.0f) continue;
            int row = y * size;
            for (int x = x0; x <= x1; ++x) {
                float dx = (x + 0.5f) / size - cx;
                float d2 = dx * dx * invRx2 + yTerm;
                if (d2 >= 1.0f) continue;
                float t = 1.0f - d2;
                float c = t * t * (0.58f + 0.42f * t) * strength;
                if (c > 0.95f) c = 0.95f;
                density[row + x] = 1.0f - (1.0f - density[row + x]) * (1.0f - c);
            }
        }
    }

    private static ResourceLocation buildTrailTexture(Minecraft mc) {
        final int w = 32;
        final int h = 256;
        DynamicTexture texture = new DynamicTexture(w, h);
        int[] data = texture.getTextureData();
        for (int y = 0; y < h; ++y) {
            float v = (y + 0.5f) / h;
            float along = smoothstep(0.0f, 0.42f, v) * (0.7f + 0.3f * v);
            for (int x = 0; x < w; ++x) {
                float u = (x + 0.5f) / w * 2.0f - 1.0f;
                float across = MathHelper.clamp(1.0f - Math.abs(u), 0.0f, 1.0f);
                across = smoothstep(0.0f, 0.72f, across);
                float a = along * across;
                if (a <= 0.004f) continue;
                float shade = 0.78f + 0.22f * across;
                int grey = (int) (shade * 255.0f);
                data[y * w + x] = ((int) (a * 255.0f) << 24) | (grey << 16) | (grey << 8) | grey;
            }
        }
        texture.updateDynamicTexture();
        return mc.getTextureManager().getDynamicTextureLocation("hematic_screen_trail", texture);
    }

    private static ResourceLocation buildBeadTexture(Minecraft mc) {
        final int size = 64;
        DynamicTexture texture = new DynamicTexture(size, size);
        int[] data = texture.getTextureData();
        for (int y = 0; y < size; ++y) {
            float dy = ((y + 0.5f) / size) * 2.0f - 1.0f;
            for (int x = 0; x < size; ++x) {
                float dx = ((x + 0.5f) / size) * 2.0f - 1.0f;
                // Slightly elongated drop, tapered toward the top.
                float stretch = dy < 0.0f ? 0.82f : 1.0f;
                float d = (float) Math.sqrt(dx * dx + (dy / stretch) * (dy / stretch));
                if (d >= 1.0f) continue;
                float a = smoothstep(1.0f, 0.28f, d);
                if (a <= 0.004f) continue;
                float shade = 0.72f + 0.28f * smoothstep(0.92f, 0.08f, d);
                int grey = (int) (shade * 255.0f);
                data[y * size + x] = ((int) (a * 255.0f) << 24) | (grey << 16) | (grey << 8) | grey;
            }
        }
        texture.updateDynamicTexture();
        return mc.getTextureManager().getDynamicTextureLocation("hematic_screen_bead", texture);
    }

    private static float smoothstep(float edge0, float edge1, float x) {
        if (edge1 <= edge0) return x >= edge1 ? 1.0f : 0.0f;
        float t = MathHelper.clamp((x - edge0) / (edge1 - edge0), 0.0f, 1.0f);
        return t * t * (3.0f - 2.0f * t);
    }

    private static float valueNoise(float x, float y, int seed) {
        int xi = (int) Math.floor(x);
        int yi = (int) Math.floor(y);
        float tx = x - xi;
        float ty = y - yi;
        tx = tx * tx * (3.0f - 2.0f * tx);
        ty = ty * ty * (3.0f - 2.0f * ty);
        float n00 = hashUnit(xi, yi, seed);
        float n10 = hashUnit(xi + 1, yi, seed);
        float n01 = hashUnit(xi, yi + 1, seed);
        float n11 = hashUnit(xi + 1, yi + 1, seed);
        float top = n00 + (n10 - n00) * tx;
        float bottom = n01 + (n11 - n01) * tx;
        return (top + (bottom - top) * ty) * 2.0f - 1.0f;
    }

    private static float hashUnit(int x, int y, int seed) {
        int n = x * 374761393 + y * 668265263 + seed * 1274126177;
        n = (n ^ (n >>> 13)) * 1274126177;
        n = n ^ (n >>> 16);
        return (n & 0xFFFF) / 65535.0f;
    }

    public static void reset() {
        damagePulse = 0.0f;
        coatIntensity = 0.0f;
        lastHealth = -1.0f;
        splatterActive = false;
        splatterAge = 0.0f;
    }

    /** Thin wrapper to keep all GL state calls in one place. */
    private static final class GlStateManagerCompat {
        static void disableDepth() { GlStateManager.disableDepth(); }
        static void enableDepth() { GlStateManager.enableDepth(); }
        static void depthMask(boolean flag) { GlStateManager.depthMask(flag); }
        static void enableBlend() { GlStateManager.enableBlend(); }
        static void disableBlend() { GlStateManager.disableBlend(); }
        static void color(float r, float g, float b, float a) {
            GlStateManager.color(r, g, b, a);
        }
        static void blendAlpha() {
            GlStateManager.tryBlendFuncSeparate(
                    GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, 1, 0);
        }
    }

    public BloodHudOverlay() {
    }
}
