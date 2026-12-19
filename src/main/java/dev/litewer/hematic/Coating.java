package dev.litewer.hematic;

import dev.litewer.hematic.core.FluidPalette;
import java.util.Arrays;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

/** Per-entity blood coating (8 body regions + soles) with footprints/transfer. */
public final class Coating {
    public final float[] mass = new float[8];
    public final float[] wet = new float[8];
    public final byte[] pigments = new byte[8];
    public byte solePigment;
    public float sole;
    public float soleWet;
    public Vec3d lastStep;
    public int foot;
    public int revision;
    public long lastTick;
    public long lastStepTick;
    public boolean dirty;

    public Coating(EntityLivingBase e) {
        NBTTagCompound t = e.getEntityData().getCompoundTag("hematic");
        for (int i = 0; i < 8; ++i) {
            this.mass[i] = MathHelper.clamp(t.getFloat("m" + i), 0.0f, 20.0f);
            this.wet[i] = MathHelper.clamp(t.getFloat("w" + i), 0.0f, this.mass[i]);
        }
        this.sole = MathHelper.clamp(t.getFloat("sole"), 0.0f, 10.0f);
        this.soleWet = MathHelper.clamp(t.getFloat("soleWet"), 0.0f, this.sole);
        if (t.hasKey("pigments")) {
            byte[] colors = t.getByteArray("pigments");
            if (colors.length == 8) System.arraycopy(colors, 0, this.pigments, 0, 8);
        }
        this.solePigment = t.getByte("solePigment");
        this.lastTick = t.getLong("time");
        this.lastStep = e.getPositionVector();
    }

    public float total() {
        float s = 0.0f;
        for (float m : this.mass) s += m;
        return s;
    }

    public float add(int region, float amount, float water) {
        return this.add(region, amount, water, 0);
    }

    public float add(int region, float amount, float water, int pigment) {
        float accepted = Math.min(20.0f - this.mass[region], amount);
        if (accepted > this.mass[region] * 0.35f) {
            this.pigments[region] = (byte) FluidPalette.of(pigment).ordinal();
        }
        this.mass[region] += accepted;
        this.wet[region] += accepted * MathHelper.clamp(water, 0.0f, 1.0f);
        this.dirty = true;
        ++this.revision;
        return accepted;
    }

    public boolean empty() {
        return this.total() <= 0.0f && this.sole <= 0.0f;
    }

    public void save(EntityLivingBase entity) {
        NBTTagCompound persistent = entity.getEntityData();
        if (this.empty()) {
            persistent.removeTag("hematic");
            return;
        }
        NBTTagCompound t = new NBTTagCompound();
        for (int i = 0; i < 8; ++i) {
            t.setFloat("m" + i, this.mass[i]);
            t.setFloat("w" + i, this.wet[i]);
        }
        t.setByteArray("pigments", this.pigments);
        t.setByte("solePigment", this.solePigment);
        t.setFloat("sole", this.sole);
        t.setFloat("soleWet", this.soleWet);
        t.setLong("time", this.lastTick);
        persistent.setTag("hematic", t);
    }

    public void age(EntityLivingBase e) {
        byte[] before = this.packed();
        long now = e.world.getTotalWorldTime();
        int dt = (int) Math.max(0L, Math.min(72000L, now - this.lastTick));
        this.lastTick = now;
        float dry = (float) Math.exp((double) (-dt) * 3.5 / (double) (HematicConfig.drySeconds * 20));
        float wash = 1.0f;
        if (e.isWet()) {
            wash = e.isInWater() ? 0.65f : 0.96f;
        }
        if (!HematicConfig.rainWash && !e.isInWater()) wash = 1.0f;
        for (int i = 0; i < 8; ++i) {
            this.mass[i] *= wash;
            this.wet[i] *= dry * wash;
            if (this.mass[i] < 0.001) {
                this.wet[i] = 0.0f;
                this.mass[i] = 0.0f;
            }
        }
        this.sole *= wash;
        this.soleWet *= dry * wash;
        this.runDown(0, 1, 0.005f);
        this.runDown(6, 4, 0.0025f);
        this.runDown(6, 5, 0.0025f);
        this.runDown(1, 4, 0.0025f);
        this.runDown(1, 5, 0.0025f);
        if (!Arrays.equals(before, this.packed())) {
            this.dirty = true;
            ++this.revision;
        } else if (wash < 1.0f) {
            Arrays.fill(this.mass, 0.0f);
            Arrays.fill(this.wet, 0.0f);
            this.dirty = true;
            ++this.revision;
        }
    }

    private void runDown(int from, int to, float rate) {
        if (!(this.mass[from] > 0.0f) || this.wet[from] < this.mass[from] * 0.6f) return;
        float moving = this.wet[from] * rate;
        if (!(moving > 2.0E-4f)) return;
        float accepted = Math.min(Math.max(0.0f, 20.0f - this.mass[to]), Math.min(moving, this.mass[from]));
        if (accepted <= 0.0f) return;
        if (accepted > this.mass[to] * 0.35f) this.pigments[to] = this.pigments[from];
        this.mass[from] -= accepted;
        this.wet[from] = Math.max(0.0f, this.wet[from] - accepted);
        this.mass[to] += accepted;
        this.wet[to] += accepted;
    }

    public byte[] packed() {
        byte[] out = new byte[24];
        for (int i = 0; i < 8; ++i) {
            out[i] = (byte) Math.round(Math.min(1.0f, this.mass[i] / 6.0f) * 255.0f);
            out[i + 16] = this.pigments[i];
            out[i + 8] = (byte) Math.round(this.mass[i] > 1.0E-4
                    ? MathHelper.clamp(this.wet[i] / this.mass[i], 0.0f, 1.0f) * 255.0f : 0.0f);
        }
        return out;
    }
}
