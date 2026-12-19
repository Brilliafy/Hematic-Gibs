package dev.litewer.hematic.client;

import dev.litewer.hematic.Hematic;
import dev.litewer.hematic.HematicConfig;
import dev.litewer.hematic.core.FluidPalette;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.ModelBase;
import net.minecraft.client.model.ModelBiped;
import net.minecraft.client.model.ModelQuadruped;
import net.minecraft.client.model.ModelRenderer;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.entity.RenderLivingBase;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.client.event.RenderLivingEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import org.lwjgl.opengl.GL11;

/**
 * Renders synced blood coatings over living entities. Biped and quadruped
 * models get per-body-region passes (head/torso/arms/legs) so blood appears
 * where the entity was actually hit; other models get a whole-body pass.
 */
public final class BloodCoatRenderer {
    private static final ResourceLocation WHITE = Hematic.id("textures/effect/white.png");

    // HIGHEST runs before Mo' Bends' RenderLivingEvent.Post handler pops its
    // animation matrix, so our overlay inherits the exact animated transform.
    @SubscribeEvent(priority = net.minecraftforge.fml.common.eventhandler.EventPriority.HIGHEST)
    public void onRenderPost(RenderLivingEvent.Post event) {
        if (!ClientBlood.visible || !HematicConfig.visible || !HematicConfig.coatings) return;
        EntityLivingBase entity = event.getEntity();
        if (entity == null || entity.isInvisible()) return;
        if (entity instanceof EntityPlayer && ((EntityPlayer) entity).isSpectator()) return;
        byte[] regions = ClientBlood.regions(entity);
        if (regions == null || regions.length < 24) return;
        float[] mass = new float[8];
        float[] wet = new float[8];
        int[] pigment = new int[8];
        float total = 0.0f;
        for (int i = 0; i < 8; ++i) {
            mass[i] = (regions[i] & 0xFF) / 255.0f;
            wet[i] = (regions[i + 8] & 0xFF) / 255.0f;
            pigment[i] = regions[i + 16] & 0xFF;
            total += mass[i];
        }
        if (total < 0.02f) return;

        RenderLivingBase renderer = event.getRenderer();
        if (RenderPassCompat.isOutlinePass(renderer)) return;
        ModelBase model = renderer.getMainModel();
        if (model == null || !supportsColorOverlay(renderer, model)) return;
        Minecraft mc = Minecraft.getMinecraft();
        float partial = event.getPartialRenderTick();
        double x = event.getX();
        double y = event.getY();
        double z = event.getZ();
        float bodyYaw = interp(entity.prevRenderYawOffset, entity.renderYawOffset, partial);
        float headYaw = interp(entity.prevRotationYawHead, entity.rotationYawHead, partial) - bodyYaw;
        float pitch = entity.prevRotationPitch + (entity.rotationPitch - entity.prevRotationPitch) * partial;
        float limbAmount = entity.prevLimbSwingAmount
                + (entity.limbSwingAmount - entity.prevLimbSwingAmount) * partial;
        float limbSwing = entity.limbSwing - entity.limbSwingAmount * (1.0f - partial);
        if (limbAmount > 1.0f) limbAmount = 1.0f;
        if (entity.isChild()) limbSwing *= 3.0f;
        float age = entity.ticksExisted + partial;

        boolean cullWasEnabled = GL11.glIsEnabled(GL11.GL_CULL_FACE);
        boolean blendWasEnabled = GL11.glIsEnabled(GL11.GL_BLEND);
        boolean rescaleWasEnabled = GL11.glIsEnabled(org.lwjgl.opengl.GL12.GL_RESCALE_NORMAL);
        int previousTexture = 0;
        GlStateManager.pushMatrix();
        try {
            GlStateManager.disableCull();
            GlStateManager.enableBlend();
            GlStateManager.tryBlendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, 1, 0);
            GlStateManager.enableTexture2D();
            GlStateManager.setActiveTexture(OpenGlHelper.defaultTexUnit);
            previousTexture = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
            // Use the entity's own texture so transparent skin/outer-layer pixels
            // stay transparent instead of becoming solid blood squares.
            // Players use their own skin texture so transparent outer-layer pixels
            // stay transparent; opaque mobs use white tint so blood stays visible.
            ResourceLocation skin = entity instanceof EntityPlayer
                    ? RenderPassCompat.entityTexture(renderer, entity) : null;
            mc.getTextureManager().bindTexture(skin == null ? WHITE : skin);
            GlStateManager.translate(x, y, z);
            GlStateManager.rotate(180.0f - bodyYaw, 0.0f, 1.0f, 0.0f);
            if (entity.deathTime > 0) {
                float tilt = (entity.deathTime + partial - 1.0f) / 20.0f * 1.6f;
                tilt = (float) Math.sqrt(tilt);
                if (tilt > 1.0f) tilt = 1.0f;
                GlStateManager.rotate(tilt * 90.0f, 0.0f, 0.0f, 1.0f);
            }
            float scale = renderer.prepareScale(entity, partial);
            GlStateManager.enablePolygonOffset();
            GlStateManager.doPolygonOffset(-0.2f, -0.2f);
            model.setLivingAnimations(entity, limbSwing, limbAmount, partial);
            model.setRotationAngles(limbSwing, limbAmount, age, headYaw, pitch, scale, entity);
            renderRegions(entity, model, mass, wet, pigment, scale, total,
                    limbSwing, limbAmount, age, headYaw, pitch);
        } finally {
            GlStateManager.disablePolygonOffset();
            GlStateManager.color(1.0f, 1.0f, 1.0f, 1.0f);
            // Restore the texture that was bound before us so mod renderers
            // (e.g. Lycanites custom creatures) never render with white.png.
            try {
                GlStateManager.bindTexture(previousTexture);
            } catch (Throwable ignored) {
            }
            if (rescaleWasEnabled) GlStateManager.enableRescaleNormal();
            else GlStateManager.disableRescaleNormal();
            if (blendWasEnabled) GlStateManager.enableBlend();
            else GlStateManager.disableBlend();
            if (cullWasEnabled) GlStateManager.enableCull();
            else GlStateManager.disableCull();
            GlStateManager.popMatrix();
        }
    }

    /** Custom OBJ/shader models (e.g. Lycanites) ignore GL colour tinting; skip them. */
    private static boolean supportsColorOverlay(RenderLivingBase renderer, ModelBase model) {
        if (model instanceof ModelBiped || model instanceof ModelQuadruped) return true;
        String modelClass = model.getClass().getName();
        String rendererClass = renderer == null ? "" : renderer.getClass().getName();
        if (modelClass.startsWith("com.lycanitesmobs") || rendererClass.startsWith("com.lycanitesmobs")) return false;
        if (modelClass.contains("Obj") || modelClass.contains("ModelCustom")
                || modelClass.contains("Geo") || modelClass.contains("Azure")) return false;
        return modelClass.startsWith("net.minecraft.");
    }

    private static void renderRegions(EntityLivingBase entity, ModelBase model,
                                      float[] mass, float[] wet, int[] pigment,
                                      float scale, float total,
                                      float limbSwing, float limbAmount, float age,
                                      float headYaw, float pitch) {
        boolean specialTransform = entity.isChild() || entity.isSneaking();
        if (!specialTransform && model instanceof ModelBiped) {
            ModelBiped biped = (ModelBiped) model;
            boolean bipedParts = renderPart(biped.bipedHead, mass[0], wet[0], pigment[0], scale, 1.0f, mass[7], pigment[7]);
            bipedParts |= renderPart(biped.bipedHeadwear, mass[0], wet[0], pigment[0], scale, 0.62f, mass[7], pigment[7]);
            float torso = Math.max(mass[1], mass[6]);
            int torsoPigment = mass[6] > mass[1] ? pigment[6] : pigment[1];
            float torsoWet = mass[6] > mass[1] ? wet[6] : wet[1];
            bipedParts |= renderPart(biped.bipedBody, torso, torsoWet, torsoPigment, scale, 1.0f, mass[7], pigment[7]);
            bipedParts |= renderPart(biped.bipedRightArm, mass[2], wet[2], pigment[2], scale, 1.0f, mass[7], pigment[7]);
            bipedParts |= renderPart(biped.bipedLeftArm, mass[3], wet[3], pigment[3], scale, 1.0f, mass[7], pigment[7]);
            bipedParts |= renderPart(biped.bipedRightLeg, mass[4], wet[4], pigment[4], scale, 1.0f, mass[7], pigment[7]);
            bipedParts |= renderPart(biped.bipedLeftLeg, mass[5], wet[5], pigment[5], scale, 1.0f, mass[7], pigment[7]);
            if (bipedParts) return;
        } else if (!specialTransform && model instanceof ModelQuadruped) {
            ModelQuadruped quad = (ModelQuadruped) model;
            float torso = Math.max(mass[1], mass[6]);
            int torsoPigment = mass[6] > mass[1] ? pigment[6] : pigment[1];
            float torsoWet = mass[6] > mass[1] ? wet[6] : wet[1];
            float legMass = (mass[4] + mass[5]) * 0.5f;
            float legWet = (wet[4] + wet[5]) * 0.5f;
            int legPigment = mass[4] >= mass[5] ? pigment[4] : pigment[5];
            boolean quadParts = renderPart(quad.head, mass[0], wet[0], pigment[0], scale, 1.0f, mass[7], pigment[7]);
            quadParts |= renderPart(quad.body, torso, torsoWet, torsoPigment, scale, 1.0f, mass[7], pigment[7]);
            quadParts |= renderPart(quad.leg1, legMass, legWet, legPigment, scale, 0.9f, mass[7], pigment[7]);
            quadParts |= renderPart(quad.leg2, legMass, legWet, legPigment, scale, 0.9f, mass[7], pigment[7]);
            quadParts |= renderPart(quad.leg3, legMass, legWet, legPigment, scale, 0.9f, mass[7], pigment[7]);
            quadParts |= renderPart(quad.leg4, legMass, legWet, legPigment, scale, 0.9f, mass[7], pigment[7]);
            if (quadParts) return;
        }
        // Generic fallback / special transforms: whole model with strongest region plus faint whole-body pass.
        float best = 0.0f;
        float bestWet = 0.0f;
        int bestPigment = 0;
        for (int i = 0; i < 7; ++i) {
            if (mass[i] > best) {
                best = mass[i];
                bestWet = wet[i];
                bestPigment = pigment[i];
            }
        }
        if (best > 0.015f) {
            setColor(best, bestWet, bestPigment, 0.62f);
            model.setRotationAngles(limbSwing, limbAmount, age, headYaw, pitch, scale, entity);
            model.render(entity, limbSwing, limbAmount, age, headYaw, pitch, scale);
        }
        if (mass[7] > 0.02f) {
            setColor(mass[7], wet[7], pigment[7], 0.42f);
            model.render(entity, limbSwing, limbAmount, age, headYaw, pitch, scale);
        }
    }

    private static boolean renderPart(ModelRenderer part, float regionMass, float regionWet, int regionPigment,
                                      float scale, float alphaScale, float overallMass, int overallPigment) {
        if (part == null || !part.showModel) return false;
        boolean body = overallMass > 0.03f && bodyAlpha(overallMass) > 0.04f;
        float tint = regionMass;
        int pigment = regionPigment;
        if (body && tint < overallMass * 0.55f) {
            tint = overallMass * 0.55f;
            pigment = overallPigment;
        }
        if (tint <= 0.012f) return false;
        setColor(tint, regionWet, pigment, alphaScale);
        part.render(scale);
        return true;
    }

    private static float bodyAlpha(float mass) {
        return (0.08f + 0.50f * mass) * 0.55f;
    }

    private static void setColor(float mass, float wet, int pigment, float alphaScale) {
        FluidPalette pal = FluidPalette.of(pigment);
        float r = Math.min(1.0f, pal.red() * 1.28f + 0.03f);
        float g = Math.min(1.0f, pal.green() * 1.12f + 0.008f);
        float b = Math.min(1.0f, pal.blue() * 1.12f + 0.012f);
        float strength = Math.min(1.0f, mass * 1.15f);
        float alpha = (0.10f + 0.62f * strength) * (0.76f + 0.24f * wet) * alphaScale;
        GlStateManager.color(r, g, b, Math.min(0.80f, alpha));
    }

    private static float interp(float prev, float current, float partial) {
        float diff = current - prev;
        while (diff >= 180.0f) diff -= 360.0f;
        while (diff < -180.0f) diff += 360.0f;
        return prev + diff * partial;
    }

    public static void clear() {
    }

    public BloodCoatRenderer() {
    }
}
