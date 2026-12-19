package dev.litewer.hematic.core;

/** Axis helper used by core math without exposing Minecraft types. */
public final class EnumFacingRef {
    public final int x;
    public final int y;
    public final int z;

    public EnumFacingRef(int x, int y, int z) {
        this.x = x;
        this.y = y;
        this.z = z;
    }
}
