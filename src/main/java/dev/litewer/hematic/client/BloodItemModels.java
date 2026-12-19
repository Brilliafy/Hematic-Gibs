package dev.litewer.hematic.client;

import com.google.common.collect.ImmutableList;
import dev.litewer.hematic.BloodVisuals;
import dev.litewer.hematic.ItemBlood;
import dev.litewer.hematic.core.FluidPalette;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import javax.vecmath.Matrix4f;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.IBakedModel;
import net.minecraft.client.renderer.block.model.ItemCameraTransforms;
import net.minecraft.client.renderer.block.model.ItemOverrideList;
import net.minecraft.client.renderer.block.model.ModelResourceLocation;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.vertex.VertexFormat;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.item.ItemStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.ITextureObject;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.registry.IRegistry;
import net.minecraft.world.World;
import net.minecraftforge.client.event.ModelBakeEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import org.apache.commons.lang3.tuple.Pair;
import org.lwjgl.opengl.GL11;

/**
 * Baked item model wrapper that renders a blood overlay using the item's own
 * texture. When the ItemStack has a persistent 16x16 blood pixel map
 * (hematic_item_blood_map), only those exact texture pixels are tinted; otherwise
 * a uniform blood tint masked by the item texture alpha is used.
 */
public final class BloodItemModels {
    private static final Map<IBakedModel, Map<Long, IBakedModel>> CACHE =
            new IdentityHashMap<IBakedModel, Map<Long, IBakedModel>>();
    private static final ResourceLocation GLINT =
            new ResourceLocation("textures/misc/enchanted_item_glint.png");
    private static int glintTextureId;
    private static final float OVERLAY_OFFSET = 0.05f;

    @SubscribeEvent
    public void onModelBake(ModelBakeEvent event) {
        clearCache();
        IRegistry<ModelResourceLocation, IBakedModel> registry = event.getModelRegistry();
        List<ModelResourceLocation> keys = new ArrayList<ModelResourceLocation>(registry.getKeys());
        for (ModelResourceLocation key : keys) {
            String path = key.getPath();
            // Item models use variant "inventory"; Forge strips the item/ folder
            // from registry key paths (e.g. minecraft:diamond_sword#inventory).
            boolean itemModel = "inventory".equals(key.getVariant())
                    || (path != null && path.startsWith("item/"));
            if (!itemModel) continue;
            IBakedModel base = registry.getObject(key);
            if (base == null || base.isBuiltInRenderer() || base instanceof BloodWrappedModel) continue;
            registry.putObject(key, new BloodWrappedModel(base));
        }
    }

    static IBakedModel withBlood(IBakedModel base, ItemStack stack) {
        if (base == null || base.isBuiltInRenderer()) return base;
        float amount = BloodVisuals.amount(stack);
        byte[] map = ItemBlood.map(stack);
        boolean hasMap = false;
        if (map != null && map.length == ItemBlood.MAP_SIZE) {
            for (byte b : map) {
                if ((b & 0xFF) != 0) {
                    hasMap = true;
                    break;
                }
            }
        }
        if (!hasMap && amount < 0.025f) return base;
        return overlay(base, amount, BloodVisuals.pigment(stack), hasMap ? map : null);
    }

    private static IBakedModel overlay(IBakedModel base, float amount, int pigment, byte[] bloodMap) {
        if (base instanceof BloodOverlayModel) return base;
        int stage = Math.max(1, Math.min(5, (int) Math.ceil(amount * 5.0f)));
        int mapHash = bloodMap == null ? 0 : ItemBlood.mapHash(bloodMap);
        long key = ((long) mapHash << 16) ^ ((long) stage << 8) ^ (pigment & 0xF);
        if (CACHE.size() > 48) CACHE.clear();
        Map<Long, IBakedModel> byKey = CACHE.get(base);
        if (byKey == null) {
            byKey = new IdentityHashMap<Long, IBakedModel>();
            CACHE.put(base, byKey);
        }
        IBakedModel cached = byKey.get(key);
        if (cached == null) {
            if (byKey.size() > 2) byKey.clear();
            cached = new BloodOverlayModel(base, stage / 5.0f, pigment,
                    bloodMap == null ? null : bloodMap.clone());
            byKey.put(key, cached);
        }
        return cached;
    }

    static void clearCache() {
        CACHE.clear();
        glintTextureId = 0;
    }

    /** True during RenderItem.renderEffect's enchantment glint pass. */
    private static boolean isGlintPass() {
        try {
            if (glintTextureId == 0) {
                ITextureObject glint = Minecraft.getMinecraft().getTextureManager().getTexture(GLINT);
                if (glint != null) glintTextureId = glint.getGlTextureId();
            }
            return glintTextureId != 0
                    && GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D) == glintTextureId;
        } catch (Throwable ignored) {
            return false;
        }
    }

    public BloodItemModels() {
    }

    static final class BloodWrappedModel implements IBakedModel {
        final IBakedModel delegate;
        final ItemOverrideList overrides;

        BloodWrappedModel(IBakedModel delegate) {
            this.delegate = delegate;
            this.overrides = new BloodOverrideList(delegate, delegate.getOverrides());
        }

        @Override
        public List<BakedQuad> getQuads(IBlockState state, EnumFacing side, long rand) {
            return delegate.getQuads(state, side, rand);
        }

        @Override
        public boolean isAmbientOcclusion() {
            return delegate.isAmbientOcclusion();
        }

        @Override
        public boolean isAmbientOcclusion(IBlockState state) {
            return delegate.isAmbientOcclusion(state);
        }

        @Override
        public boolean isGui3d() {
            return delegate.isGui3d();
        }

        @Override
        public boolean isBuiltInRenderer() {
            return delegate.isBuiltInRenderer();
        }

        @Override
        public TextureAtlasSprite getParticleTexture() {
            return delegate.getParticleTexture();
        }

        @Override
        public ItemCameraTransforms getItemCameraTransforms() {
            return delegate.getItemCameraTransforms();
        }

        @Override
        public ItemOverrideList getOverrides() {
            return overrides;
        }

        @Override
        public Pair<? extends IBakedModel, Matrix4f> handlePerspective(ItemCameraTransforms.TransformType type) {
            Pair<? extends IBakedModel, Matrix4f> pair = delegate.handlePerspective(type);
            IBakedModel left = pair.getLeft();
            if (left != delegate && left != null) {
                return Pair.of(new BloodWrappedModel(left), pair.getRight());
            }
            return Pair.of(this, pair.getRight());
        }
    }

    static final class BloodOverrideList extends ItemOverrideList {
        final IBakedModel baseModel;
        final ItemOverrideList delegate;

        BloodOverrideList(IBakedModel baseModel, ItemOverrideList delegate) {
            super(delegate == null ? ImmutableList.of() : delegate.getOverrides());
            this.baseModel = baseModel;
            this.delegate = delegate == null ? ItemOverrideList.NONE : delegate;
        }

        @Override
        public IBakedModel handleItemState(IBakedModel model, ItemStack stack, World world, EntityLivingBase entity) {
            IBakedModel resolved = delegate.handleItemState(baseModel, stack, world, entity);
            if (resolved == null) resolved = baseModel;
            if (resolved instanceof BloodWrappedModel) resolved = ((BloodWrappedModel) resolved).delegate;
            if (stack == null || stack.isEmpty()) return resolved;
            return withBlood(resolved, stack);
        }
    }

    static final class BloodOverlayModel implements IBakedModel {
        final IBakedModel delegate;
        final float amount;
        final int pigment;
        final byte[] bloodMap;
        private static final int MAX_OVERLAY_QUADS = 900;
        @SuppressWarnings("unchecked")
        private final List<BakedQuad>[] baseCache = new List[7];
        @SuppressWarnings("unchecked")
        private final List<BakedQuad>[] combinedCache = new List[7];

        BloodOverlayModel(IBakedModel delegate, float amount, int pigment, byte[] bloodMap) {
            this.delegate = delegate;
            this.amount = amount;
            this.pigment = pigment;
            this.bloodMap = bloodMap;
        }

        @Override
        public List<BakedQuad> getQuads(IBlockState state, EnumFacing side, long rand) {
            List<BakedQuad> base = delegate.getQuads(state, side, rand);
            if (base == null || base.isEmpty()) return base;
            // Never emit blood during RenderItem's enchantment glint pass; blood
            // quads sit slightly in front and occlude glint via depth, staying topmost.
            if (isGlintPass()) return base;
            int slot = state == null ? (side == null ? 6 : side.getIndex()) : -1;
            if (slot >= 0 && baseCache[slot] == base && combinedCache[slot] != null) {
                return combinedCache[slot];
            }
            List<BakedQuad> overlay = buildBloodQuads(base);
            if (overlay.isEmpty()) return base;
            List<BakedQuad> out = new ArrayList<BakedQuad>(base.size() + overlay.size());
            out.addAll(base);
            out.addAll(overlay);
            if (slot >= 0) {
                baseCache[slot] = base;
                combinedCache[slot] = out;
            }
            return out;
        }

        private List<BakedQuad> buildBloodQuads(List<BakedQuad> base) {
            FluidPalette pal = FluidPalette.of(pigment);
            int r = Math.min(255, (int) (pal.red() * 255.0f * 1.32f + 42.0f));
            int g = Math.min(80, (int) (pal.green() * 255.0f * 1.2f + 4.0f));
            int b = Math.min(80, (int) (pal.blue() * 255.0f * 1.2f + 5.0f));
            List<BakedQuad> out = new ArrayList<BakedQuad>();
            if (bloodMap != null) {
                for (BakedQuad quad : base) {
                    if (out.size() >= MAX_OVERLAY_QUADS) break;
                    int before = out.size();
                    appendPixelQuads(out, quad, r, g, b);
                    if (out.size() == before) {
                        // Non-axis-aligned or unsupported UV quad: subtle fallback.
                        BakedQuad fallback = tintUniform(quad, r, g, b,
                                Math.min(180, (int) ((0.20f + 0.30f * amount) * 255.0f)));
                        if (fallback != null) out.add(fallback);
                    }
                }
            } else {
                int alpha = Math.min(225, (int) ((0.34f + 0.46f * amount) * 255.0f));
                for (BakedQuad quad : base) {
                    BakedQuad tinted = tintUniform(quad, r, g, b, alpha);
                    if (tinted != null) out.add(tinted);
                }
            }
            return out;
        }

        private static BakedQuad tintUniform(BakedQuad quad, int r, int g, int b, int alpha) {
            int color = (alpha << 24) | (b << 16) | (g << 8) | r; // ABGR
            try {
                VertexFormat format = quad.getFormat();
                if (format == null || !format.hasColor()) return null;
                int[] source = quad.getVertexData();
                if (source == null) return null;
                int stride = format.getIntegerSize();
                int colorOffset = format.getColorOffset() / 4;
                int posIndex = format.getOffset(0) / 4;
                if (stride <= 0 || colorOffset < 0) return null;
                int[] data = source.clone();
                float[] normal = outwardNormal(quad, source, format);
                for (int v = 0; v < 4; ++v) {
                    int base = v * stride;
                    int index = base + colorOffset;
                    if (index < data.length) data[index] = color;
                    if (posIndex >= 0 && base + posIndex + 2 < data.length) {
                        data[base + posIndex] = Float.floatToRawIntBits(
                                Float.intBitsToFloat(data[base + posIndex]) + normal[0] * OVERLAY_OFFSET);
                        data[base + posIndex + 1] = Float.floatToRawIntBits(
                                Float.intBitsToFloat(data[base + posIndex + 1]) + normal[1] * OVERLAY_OFFSET);
                        data[base + posIndex + 2] = Float.floatToRawIntBits(
                                Float.intBitsToFloat(data[base + posIndex + 2]) + normal[2] * OVERLAY_OFFSET);
                    }
                }
                return new BakedQuad(data, -1, quad.getFace(), quad.getSprite(),
                        quad.shouldApplyDiffuseLighting(), format);
            } catch (Throwable ignored) {
                return null;
            }
        }

        private static float[] outwardNormal(BakedQuad quad, int[] data, VertexFormat format) {
            EnumFacing face = quad.getFace();
            if (face != null && (face.getXOffset() != 0 || face.getYOffset() != 0 || face.getZOffset() != 0)) {
                return new float[]{face.getXOffset(), face.getYOffset(), face.getZOffset()};
            }
            if (format.hasNormal() && data != null) {
                int offset = format.getNormalOffset();
                int nx = readByte(data, offset);
                int ny = readByte(data, offset + 1);
                int nz = readByte(data, offset + 2);
                float fx = nx / 127.0f;
                float fy = ny / 127.0f;
                float fz = nz / 127.0f;
                float len = (float) Math.sqrt(fx * fx + fy * fy + fz * fz);
                if (len > 1.0E-4f) return new float[]{fx / len, fy / len, fz / len};
            }
            return new float[]{0.0f, 0.0f, 1.0f};
        }

        private static int readByte(int[] data, int byteOffset) {
            int wi = byteOffset >>> 2;
            int shift = (byteOffset & 3) * 8;
            if (wi < 0 || wi >= data.length) return 0;
            int value = (data[wi] >>> shift) & 0xFF;
            return value > 127 ? value - 256 : value;
        }

        private void appendPixelQuads(List<BakedQuad> out, BakedQuad quad, int r, int g, int b) {
            try {
                VertexFormat format = quad.getFormat();
                TextureAtlasSprite sprite = quad.getSprite();
                if (format == null || sprite == null || !format.hasColor()) return;
                int[] source = quad.getVertexData();
                if (source == null) return;
                int stride = format.getIntegerSize();
                int posIndex = format.getOffset(0) / 4;
                int colorIndex = format.getColorOffset() / 4;
                int uvIndex = format.getUvOffsetById(0) / 4;
                if (stride <= 0 || posIndex < 0 || colorIndex < 0 || uvIndex < 0) return;
                double[] u = new double[4];
                double[] v = new double[4];
                double[][] pos = new double[4][3];
                double minU = Double.MAX_VALUE, maxU = -Double.MAX_VALUE;
                double minV = Double.MAX_VALUE, maxV = -Double.MAX_VALUE;
                for (int i = 0; i < 4; ++i) {
                    int base = i * stride;
                    pos[i][0] = Float.intBitsToFloat(source[base + posIndex]);
                    pos[i][1] = Float.intBitsToFloat(source[base + posIndex + 1]);
                    pos[i][2] = Float.intBitsToFloat(source[base + posIndex + 2]);
                    u[i] = Float.intBitsToFloat(source[base + uvIndex]);
                    v[i] = Float.intBitsToFloat(source[base + uvIndex + 1]);
                    minU = Math.min(minU, u[i]);
                    maxU = Math.max(maxU, u[i]);
                    minV = Math.min(minV, v[i]);
                    maxV = Math.max(maxV, v[i]);
                }
                if (maxU - minU < 1.0E-7 || maxV - minV < 1.0E-7) return;
                double eps = 1.0E-4;
                double[][] corners = new double[4][3];
                boolean[] found = new boolean[4];
                int[] cornerOfVertex = new int[4];
                for (int i = 0; i < 4; ++i) {
                    boolean atMinU = Math.abs(u[i] - minU) <= eps;
                    boolean atMaxU = Math.abs(u[i] - maxU) <= eps;
                    boolean atMinV = Math.abs(v[i] - minV) <= eps;
                    boolean atMaxV = Math.abs(v[i] - maxV) <= eps;
                    if (!(atMinU || atMaxU) || !(atMinV || atMaxV)) return;
                    int idx = (atMaxU ? 1 : 0) | (atMaxV ? 2 : 0);
                    if (found[idx]) return;
                    found[idx] = true;
                    cornerOfVertex[i] = idx;
                    corners[idx] = pos[i];
                }
                for (boolean f : found) if (!f) return;
                // Preserve the base quad's outward winding (front and back faces
                // have mirrored 3D winding with identical UVs, so a UV-area flip
                // would back-face-cull blood on one side of a sword).
                int blVertex = 0;
                while (blVertex < 4 && cornerOfVertex[blVertex] != 0) ++blVertex;
                if (blVertex >= 4) return;
                boolean uFirst = cornerOfVertex[(blVertex + 1) & 3] == 1;
                double spriteDx = sprite.getMaxU() - sprite.getMinU();
                double spriteDy = sprite.getMaxV() - sprite.getMinV();
                if (spriteDx < 1.0E-7 || spriteDy < 1.0E-7) return;
                double lu0 = (minU - sprite.getMinU()) / spriteDx;
                double lu1 = (maxU - sprite.getMinU()) / spriteDx;
                double lv0 = (minV - sprite.getMinV()) / spriteDy;
                double lv1 = (maxV - sprite.getMinV()) / spriteDy;
                double tx0 = lu0 * 16.0;
                double tx1 = lu1 * 16.0;
                double ty0 = lv0 * 16.0;
                double ty1 = lv1 * 16.0;
                int ix0 = Math.max(0, (int) Math.floor(tx0 + 1.0E-3));
                int ix1 = Math.min(16, (int) Math.ceil(tx1 - 1.0E-3));
                int iy0 = Math.max(0, (int) Math.floor(ty0 + 1.0E-3));
                int iy1 = Math.min(16, (int) Math.ceil(ty1 - 1.0E-3));
                if (ix1 <= ix0 || iy1 <= iy0 || tx1 - tx0 < 1.0E-7 || ty1 - ty0 < 1.0E-7) return;
                float[] normal = outwardNormal(quad, source, format);
                int[] template = new int[stride];
                System.arraycopy(source, 0, template, 0, Math.min(stride, source.length));
                double[] sSeq = new double[4];
                double[] tSeq = new double[4];
                for (int py = iy0; py < iy1 && out.size() < MAX_OVERLAY_QUADS; ++py) {
                    for (int px = ix0; px < ix1 && out.size() < MAX_OVERLAY_QUADS; ++px) {
                        int val = bloodMap[(py & 15) * 16 + (px & 15)] & 0xFF;
                        if (val <= 0) continue;
                        double s0 = clamp01((px - tx0) / (tx1 - tx0));
                        double s1 = clamp01((px + 1 - tx0) / (tx1 - tx0));
                        double t0 = clamp01((py - ty0) / (ty1 - ty0));
                        double t1 = clamp01((py + 1 - ty0) / (ty1 - ty0));
                        if (uFirst) {
                            sSeq[0] = s0; sSeq[1] = s1; sSeq[2] = s1; sSeq[3] = s0;
                            tSeq[0] = t0; tSeq[1] = t0; tSeq[2] = t1; tSeq[3] = t1;
                        } else {
                            sSeq[0] = s0; sSeq[1] = s0; sSeq[2] = s1; sSeq[3] = s1;
                            tSeq[0] = t0; tSeq[1] = t1; tSeq[2] = t1; tSeq[3] = t0;
                        }
                        float intensity = val / 255.0f;
                        int alpha = Math.min(235, (int) ((0.24f + 0.66f * intensity) * 255.0f));
                        int color = (alpha << 24) | (b << 16) | (g << 8) | r;
                        int[] data = new int[stride * 4];
                        for (int vi = 0; vi < 4; ++vi) {
                            System.arraycopy(template, 0, data, vi * stride, Math.min(stride, template.length));
                            double s = sSeq[vi];
                            double t = tSeq[vi];
                            double px3 = bi(corners[0][0], corners[1][0], corners[3][0], corners[2][0], s, t);
                            double py3 = bi(corners[0][1], corners[1][1], corners[3][1], corners[2][1], s, t);
                            double pz3 = bi(corners[0][2], corners[1][2], corners[3][2], corners[2][2], s, t);
                            px3 += normal[0] * OVERLAY_OFFSET;
                            py3 += normal[1] * OVERLAY_OFFSET;
                            pz3 += normal[2] * OVERLAY_OFFSET;
                            int bse = vi * stride;
                            data[bse + posIndex] = Float.floatToRawIntBits((float) px3);
                            data[bse + posIndex + 1] = Float.floatToRawIntBits((float) py3);
                            data[bse + posIndex + 2] = Float.floatToRawIntBits((float) pz3);
                            data[bse + colorIndex] = color;
                            data[bse + uvIndex] = Float.floatToRawIntBits((float) (minU + s * (maxU - minU)));
                            data[bse + uvIndex + 1] = Float.floatToRawIntBits((float) (minV + t * (maxV - minV)));
                        }
                        out.add(new BakedQuad(data, -1, quad.getFace(), sprite,
                                quad.shouldApplyDiffuseLighting(), format));
                    }
                }
            } catch (Throwable ignored) {
            }
        }

        private static double bi(double p00, double p10, double p11, double p01, double s, double t) {
            return p00 * (1.0 - s) * (1.0 - t) + p10 * s * (1.0 - t) + p11 * s * t + p01 * (1.0 - s) * t;
        }

        private static double clamp01(double x) {
            return x < 0.0 ? 0.0 : (x > 1.0 ? 1.0 : x);
        }

        @Override
        public boolean isAmbientOcclusion() {
            return delegate.isAmbientOcclusion();
        }

        @Override
        public boolean isAmbientOcclusion(IBlockState state) {
            return delegate.isAmbientOcclusion(state);
        }

        @Override
        public boolean isGui3d() {
            return delegate.isGui3d();
        }

        @Override
        public boolean isBuiltInRenderer() {
            return delegate.isBuiltInRenderer();
        }

        @Override
        public TextureAtlasSprite getParticleTexture() {
            return delegate.getParticleTexture();
        }

        @Override
        public ItemCameraTransforms getItemCameraTransforms() {
            return delegate.getItemCameraTransforms();
        }

        @Override
        public ItemOverrideList getOverrides() {
            return delegate.getOverrides();
        }

        @Override
        public Pair<? extends IBakedModel, Matrix4f> handlePerspective(ItemCameraTransforms.TransformType type) {
            Pair<? extends IBakedModel, Matrix4f> pair = delegate.handlePerspective(type);
            IBakedModel left = pair.getLeft();
            if (left != null && left != delegate) {
                return Pair.of(overlay(left, amount, pigment, bloodMap), pair.getRight());
            }
            return Pair.of(this, pair.getRight());
        }
    }
}
