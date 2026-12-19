package dev.litewer.hematic.client;

import dev.litewer.hematic.BloodVisuals;
import dev.litewer.hematic.ItemBlood;
import dev.litewer.hematic.core.FluidPalette;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.ModelBiped;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.entity.RenderLivingBase;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.TextureUtil;
import net.minecraft.client.resources.IResource;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.inventory.EntityEquipmentSlot;
import net.minecraft.item.Item;
import net.minecraft.item.ItemArmor;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.MathHelper;
import net.minecraftforge.client.ForgeHooksClient;
import net.minecraftforge.client.event.RenderLivingEvent;
import net.minecraftforge.fml.common.eventhandler.EventPriority;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import org.lwjgl.opengl.GL11;

/**
 * Renders blood overlays on worn armor 3D models using the armor texture's
 * own alpha mask and the item's persistent 16x16 blood pixel map. Only texture
 * pixels that are at least 50% opaque receive blood; Mo' Bends' mutated armor
 * model is reused when present so blood follows its animations.
 */
public final class BloodArmorRenderer {
    private static final ModelBiped DEFAULT_ARMOR = new ModelBiped(1.0f);
    private static final ModelBiped DEFAULT_LEGGINGS = new ModelBiped(0.5f);
    private static final Map<ResourceLocation, TextureInfo> TEXTURE_INFO = new HashMap<ResourceLocation, TextureInfo>();
    private static final LinkedHashMap<String, ResourceLocation> OVERLAY_CACHE =
            new LinkedHashMap<String, ResourceLocation>(32, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, ResourceLocation> eldest) {
                    if (this.size() > 24) {
                        if (eldest.getValue() != null) {
                            try {
                                Minecraft.getMinecraft().getTextureManager().deleteTexture(eldest.getValue());
                            } catch (Throwable ignored) {
                            }
                        }
                        return true;
                    }
                    return false;
                }
            };
    private static int overlayCounter;

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void onRenderPost(RenderLivingEvent.Post event) {
        if (!ClientBlood.visible || !dev.litewer.hematic.HematicConfig.visible) return;
        EntityLivingBase entity = event.getEntity();
        if (!(entity instanceof EntityPlayer) || entity.isInvisible()) return;
        EntityPlayer player = (EntityPlayer) entity;
        if (player.isSpectator()) return;
        boolean any = false;
        for (EntityEquipmentSlot slot : EntityEquipmentSlot.values()) {
            if (slot.getSlotType() != EntityEquipmentSlot.Type.ARMOR) continue;
            ItemStack stack = player.getItemStackFromSlot(slot);
            if (stack.isEmpty() || !(stack.getItem() instanceof ItemArmor)) continue;
            if (BloodVisuals.amount(stack) > 0.015f || ItemBlood.hasMapBlood(stack)) {
                any = true;
                break;
            }
        }
        if (!any) return;
        RenderLivingBase renderer = event.getRenderer();
        if (renderer == null || RenderPassCompat.isOutlinePass(renderer)) return;
        Minecraft mc = Minecraft.getMinecraft();
        float partial = event.getPartialRenderTick();
        double x = event.getX();
        double y = event.getY();
        double z = event.getZ();
        float bodyYaw = interp(player.prevRenderYawOffset, player.renderYawOffset, partial);
        float headYaw = interp(player.prevRotationYawHead, player.rotationYawHead, partial) - bodyYaw;
        float pitch = player.prevRotationPitch + (player.rotationPitch - player.prevRotationPitch) * partial;
        float limbAmount = player.prevLimbSwingAmount
                + (player.limbSwingAmount - player.prevLimbSwingAmount) * partial;
        float limbSwing = player.limbSwing - player.limbSwingAmount * (1.0f - partial);
        if (limbAmount > 1.0f) limbAmount = 1.0f;
        float age = player.ticksExisted + partial;

        boolean cullWasEnabled = GL11.glIsEnabled(GL11.GL_CULL_FACE);
        boolean blendWasEnabled = GL11.glIsEnabled(GL11.GL_BLEND);
        boolean alphaTestWasEnabled = GL11.glIsEnabled(GL11.GL_ALPHA_TEST);
        int previousTexture = 0;
        GlStateManager.pushMatrix();
        try {
            GlStateManager.disableCull();
            GlStateManager.enableBlend();
            GlStateManager.enableAlpha();
            GlStateManager.alphaFunc(GL11.GL_GREATER, 0.05f);
            GlStateManager.tryBlendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, 1, 0);
            GlStateManager.enableTexture2D();
            GlStateManager.setActiveTexture(OpenGlHelper.defaultTexUnit);
            previousTexture = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
            GlStateManager.translate(x, y, z);
            GlStateManager.rotate(180.0f - bodyYaw, 0.0f, 1.0f, 0.0f);
            float scale = renderer.prepareScale(player, partial);
            GlStateManager.enablePolygonOffset();
            GlStateManager.doPolygonOffset(-1.0f, -1.0f);
            for (EntityEquipmentSlot slot : EntityEquipmentSlot.values()) {
                if (slot.getSlotType() != EntityEquipmentSlot.Type.ARMOR) continue;
                ItemStack stack = player.getItemStackFromSlot(slot);
                if (stack.isEmpty() || !(stack.getItem() instanceof ItemArmor)) continue;
                float amount = BloodVisuals.amount(stack);
                if (amount <= 0.015f && !ItemBlood.hasMapBlood(stack)) continue;
                renderArmor(mc, renderer, player, slot, stack, amount, BloodVisuals.pigment(stack),
                        limbSwing, limbAmount, age, headYaw, pitch, partial, scale);
            }
        } finally {
            GlStateManager.alphaFunc(GL11.GL_GREATER, 0.1f);
            if (!alphaTestWasEnabled) GlStateManager.disableAlpha();
            GlStateManager.disablePolygonOffset();
            GlStateManager.color(1.0f, 1.0f, 1.0f, 1.0f);
            GlStateManager.disableRescaleNormal();
            if (previousTexture != 0) GlStateManager.bindTexture(previousTexture);
            if (blendWasEnabled) GlStateManager.enableBlend();
            else GlStateManager.disableBlend();
            if (cullWasEnabled) GlStateManager.enableCull();
            else GlStateManager.disableCull();
            GlStateManager.popMatrix();
        }
    }

    private static void renderArmor(Minecraft mc, RenderLivingBase renderer, EntityPlayer player,
                                    EntityEquipmentSlot slot, ItemStack stack, float amount, int pigment,
                                    float limbSwing, float limbAmount, float age,
                                    float headYaw, float pitch, float partial, float scale) {
        Item item = stack.getItem();
        if (!(item instanceof ItemArmor)) return;
        ItemArmor armor = (ItemArmor) item;
        String materialName = armor.getArmorMaterial().getName();
        String namespace = "minecraft";
        int colon = materialName.indexOf(':');
        if (colon >= 0) {
            namespace = materialName.substring(0, colon);
            materialName = materialName.substring(colon + 1);
        }
        int layer = slot == EntityEquipmentSlot.LEGS ? 2 : 1;
        String base = String.format("%s:textures/models/armor/%s_layer_%d.png", namespace, materialName, layer);
        String resolved = ForgeHooksClient.getArmorTexture(player, stack, base, slot, null);
        if (resolved == null || resolved.isEmpty()) resolved = base;
        ResourceLocation armorTexture;
        try {
            armorTexture = new ResourceLocation(resolved);
        } catch (RuntimeException e) {
            return;
        }
        ResourceLocation bloodTexture = bloodTexture(mc, armorTexture, stack);
        if (bloodTexture == null) return;
        ModelBiped defaultModel = slot == EntityEquipmentSlot.LEGS ? DEFAULT_LEGGINGS : DEFAULT_ARMOR;
        ModelBiped model = item.getArmorModel(player, stack, slot, defaultModel);
        if (model == null) model = defaultModel;
        ModelBiped animated = MoBendsClientCompat.wrapArmor(model, player, item);
        if (animated != null) model = animated;
        if (renderer != null && renderer.getMainModel() != null) {
            model.setModelAttributes(renderer.getMainModel());
        }
        model.isChild = false;
        model.isRiding = player.isRiding();
        model.isSneak = player.isSneaking();
        model.setLivingAnimations(player, limbSwing, limbAmount, partial);
        setSlotVisible(model, slot);
        GlStateManager.color(1.0f, 1.0f, 1.0f, 1.0f);
        mc.getTextureManager().bindTexture(bloodTexture);
        GlStateManager.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
        GlStateManager.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
        GlStateManager.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL11.GL_CLAMP);
        GlStateManager.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL11.GL_CLAMP);
        model.render(player, limbSwing, limbAmount, age, headYaw, pitch, scale);
    }

    /** Builds (and caches) a blood-only texture in armor-texture space from the item's pixel map. */
    private static ResourceLocation bloodTexture(Minecraft mc, ResourceLocation armorTexture, ItemStack stack) {
        byte[] map = ItemBlood.map(stack);
        if (map == null || map.length != ItemBlood.MAP_SIZE) return null;
        int hash = ItemBlood.mapHash(map);
        int pigment = BloodVisuals.pigment(stack);
        String key = armorTexture.toString() + "#" + hash + "#" + pigment;
        if (OVERLAY_CACHE.containsKey(key)) return OVERLAY_CACHE.get(key);
        TextureInfo info = textureInfo(mc, armorTexture);
        if (info == null) {
            OVERLAY_CACHE.put(key, null);
            return null;
        }
        int w = info.width;
        int h = info.height;
        // Render at 4x armor-texture resolution so blood edges are organic
        // instead of 16x16 map cells stretched across the armor texture.
        final int scale = 4;
        int ow = w * scale;
        int oh = h * scale;
        int[] data = new int[ow * oh];
        FluidPalette pal = FluidPalette.of(pigment);
        int baseR = Math.min(255, (int) (pal.red() * 255.0f * 1.25f + 35.0f));
        int baseG = Math.min(90, (int) (pal.green() * 255.0f * 1.15f + 5.0f));
        int baseB = Math.min(90, (int) (pal.blue() * 255.0f * 1.15f + 7.0f));
        boolean painted = false;
        for (int y = 0; y < oh; ++y) {
            int row = y * ow;
            int by = y / scale;
            for (int x = 0; x < ow; ++x) {
                int bx = x / scale;
                // Keep transparent armor texture pixels fully transparent.
                if (info.alpha[by * w + bx] < 128) continue;
                float u = (x + 0.5f) * 16.0f / ow;
                float v = (y + 0.5f) * 16.0f / oh;
                float center = sampleMapBilinear(map, u, v) / 255.0f;
                if (center <= 0.001f) continue;
                float nx = x * 16.0f / ow;
                float ny = y * 16.0f / oh;
                float n1 = valueNoise(nx * 0.9f, ny * 0.9f, hash);
                float n2 = valueNoise(nx * 2.3f + 11.7f, ny * 2.3f + 4.3f, hash * 31 + 17);
                float n = n1 * 0.68f + n2 * 0.32f;
                float field = center * 1.12f + n * (0.17f + 0.21f * center);
                float threshold = 0.22f;
                if (field <= threshold) continue;
                float a = smoothstep(threshold, threshold + 0.48f, field);
                float detail = 0.84f + 0.16f * valueNoise(nx * 4.1f, ny * 4.1f, hash ^ 0x5bd1e995);
                float shade = MathHelper.clamp(0.78f + 0.26f * smoothstep(0.25f, 0.92f, field) + 0.05f * n2,
                        0.58f, 1.16f);
                int alpha = (int) MathHelper.clamp(a * (165.0f + 70.0f * center) * detail, 0.0f, 240.0f);
                if (alpha < 6) continue;
                int r = Math.min(255, (int) (baseR * shade));
                int g = Math.min(255, (int) (baseG * shade));
                int b = Math.min(255, (int) (baseB * shade));
                data[row + x] = (alpha << 24) | (r << 16) | (g << 8) | b;
                painted = true;
            }
        }
        if (!painted) {
            OVERLAY_CACHE.put(key, null);
            return null;
        }
        DynamicTexture texture = new DynamicTexture(ow, oh);
        int[] target = texture.getTextureData();
        System.arraycopy(data, 0, target, 0, Math.min(target.length, data.length));
        texture.updateDynamicTexture();
        ResourceLocation location = mc.getTextureManager().getDynamicTextureLocation(
                "hematic_armor_blood_" + (overlayCounter++), texture);
        OVERLAY_CACHE.put(key, location);
        return location;
    }

    private static float sampleMapBilinear(byte[] map, float u, float v) {
        float fx = MathHelper.clamp(u - 0.5f, 0.0f, 15.0f);
        float fy = MathHelper.clamp(v - 0.5f, 0.0f, 15.0f);
        int x0 = (int) fx;
        int y0 = (int) fy;
        int x1 = Math.min(15, x0 + 1);
        int y1 = Math.min(15, y0 + 1);
        float tx = fx - x0;
        float ty = fy - y0;
        float a = map[y0 * 16 + x0] & 0xFF;
        float b = map[y0 * 16 + x1] & 0xFF;
        float c = map[y1 * 16 + x0] & 0xFF;
        float d = map[y1 * 16 + x1] & 0xFF;
        float top = a + (b - a) * tx;
        float bottom = c + (d - c) * tx;
        return top + (bottom - top) * ty;
    }

    private static float smoothstep(float edge0, float edge1, float x) {
        if (edge1 <= edge0) return x >= edge1 ? 1.0f : 0.0f;
        float t = MathHelper.clamp((x - edge0) / (edge1 - edge0), 0.0f, 1.0f);
        return t * t * (3.0f - 2.0f * t);
    }

    /** Smooth 2D value noise in [-1, 1], independent of armor texture resolution. */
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

    private static TextureInfo textureInfo(Minecraft mc, ResourceLocation armorTexture) {
        if (TEXTURE_INFO.containsKey(armorTexture)) return TEXTURE_INFO.get(armorTexture);
        try {
            IResource resource = mc.getResourceManager().getResource(armorTexture);
            BufferedImage image;
            try (InputStream in = resource.getInputStream()) {
                image = TextureUtil.readBufferedImage(in);
            }
            int w = image.getWidth();
            int h = image.getHeight();
            int[] pixels = image.getRGB(0, 0, w, h, null, 0, w);
            int[] alpha = new int[w * h];
            for (int i = 0; i < pixels.length; ++i) alpha[i] = (pixels[i] >>> 24) & 0xFF;
            TextureInfo info = new TextureInfo(w, h, alpha);
            TEXTURE_INFO.put(armorTexture, info);
            return info;
        } catch (Throwable t) {
            TEXTURE_INFO.put(armorTexture, null);
            return null;
        }
    }

    private static void setSlotVisible(ModelBiped model, EntityEquipmentSlot slot) {
        model.setVisible(false);
        switch (slot) {
            case HEAD:
                model.bipedHead.showModel = true;
                model.bipedHeadwear.showModel = true;
                break;
            case CHEST:
                model.bipedBody.showModel = true;
                model.bipedRightArm.showModel = true;
                model.bipedLeftArm.showModel = true;
                break;
            case LEGS:
                model.bipedBody.showModel = true;
                model.bipedRightLeg.showModel = true;
                model.bipedLeftLeg.showModel = true;
                break;
            case FEET:
                model.bipedRightLeg.showModel = true;
                model.bipedLeftLeg.showModel = true;
                break;
            default:
                break;
        }
    }

    public static void clear() {
        for (ResourceLocation location : OVERLAY_CACHE.values()) {
            if (location == null) continue;
            try {
                Minecraft.getMinecraft().getTextureManager().deleteTexture(location);
            } catch (Throwable ignored) {
            }
        }
        OVERLAY_CACHE.clear();
        TEXTURE_INFO.clear();
    }

    private static float interp(float prev, float current, float partial) {
        float diff = current - prev;
        while (diff >= 180.0f) diff -= 360.0f;
        while (diff < -180.0f) diff += 360.0f;
        return prev + diff * partial;
    }

    @SubscribeEvent
    public void onTextureStitch(net.minecraftforge.client.event.TextureStitchEvent.Post event) {
        clear();
    }

    public BloodArmorRenderer() {
    }

    private static final class TextureInfo {
        final int width;
        final int height;
        final int[] alpha;

        TextureInfo(int width, int height, int[] alpha) {
            this.width = width;
            this.height = height;
            this.alpha = alpha;
        }
    }
}
