package dev.litewer.hematic.client;

import dev.litewer.hematic.BloodNetwork;
import dev.litewer.hematic.Hematic;
import dev.litewer.hematic.HematicConfig;
import dev.litewer.hematic.core.WaterDissolve;
import dev.litewer.hematic.core.WaterMesh;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraftforge.client.event.RenderWorldLastEvent;
import org.lwjgl.opengl.GL11;

/** Client-side dissolved blood cloud pool and renderer. */
public final class WaterBlood {
    private static final WaterDissolve.Pool POOL = new WaterDissolve.Pool();
    private static WaterMedium medium;

    private static WaterMedium medium() {
        WorldClient world = Minecraft.getMinecraft().world;
        if (medium == null || medium.level() != world) {
            medium = new WaterMedium(world);
        }
        medium.beginTick();
        return medium;
    }

    public static void receive(BloodNetwork.DissolvesMessage packet) {
        if (Minecraft.getMinecraft().world == null) return;
        WaterMedium water = medium();
        for (BloodNetwork.WaterHit hit : packet.hits) {
            POOL.emit(hit.position(), hit.momentum(), hit.amount(), hit.seed(), hit.surface(), water, hit.pigment());
        }
    }

    public static void tick() {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.world == null || !ClientBlood.visible || !HematicConfig.visible) {
            clear();
            return;
        }
        if (!POOL.clouds.isEmpty()) POOL.tick(medium());
    }

    public static void clear() {
        POOL.clear();
        medium = null;
    }

    public static int nodeCount() {
        return POOL.nodeCount();
    }

    public static void render(RenderWorldLastEvent event) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.world == null || POOL.clouds.isEmpty() || !ClientBlood.visible || !HematicConfig.visible) return;
        boolean pixel = HematicConfig.style == HematicConfig.BloodStyle.PIXEL;
        Vec3d camera = new Vec3d(mc.getRenderManager().viewerPosX,
                mc.getRenderManager().viewerPosY, mc.getRenderManager().viewerPosZ);
        float partial = event.getPartialTicks();
        GlStateManager.pushMatrix();
        GlStateManager.disableCull();
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, 1, 0);
        GlStateManager.enableTexture2D();
        try {
            mc.getTextureManager().bindTexture(Hematic.id(
                    pixel ? "textures/effect/dissolve_pixel.png" : "textures/effect/dissolve.png"));
            Tessellator tess = Tessellator.getInstance();
            BufferBuilder buf = tess.getBuffer();
            buf.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_TEX_COLOR_NORMAL);
            WaterMesh.render(POOL, partial, camera, pixel, Math.min(64, HematicConfig.renderDistance),
                    p -> ClientLight.packed(mc.world, new BlockPos(p)),
                    new WaterMesh.Sink() {
                        @Override
                        public void vertex(Vec3d p, float u, float v, float r, float g, float b, float a, int light) {
                            float bright = ClientLight.brightness(mc.world, new BlockPos(p), light);
                            buf.pos(p.x - camera.x, p.y - camera.y, p.z - camera.z)
                                    .tex(u, v)
                                    .color(r * bright, g * bright, b * bright, a)
                                    .normal(0.0f, 1.0f, 0.0f)
                                    .endVertex();
                        }
                    });
            tess.draw();
        } finally {
            GlStateManager.enableTexture2D();
            GlStateManager.disableBlend();
            GlStateManager.enableCull();
            GlStateManager.popMatrix();
        }
    }

    private WaterBlood() {
    }
}
