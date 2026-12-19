package dev.litewer.hematic.client;

import dev.litewer.hematic.FluidTrace;
import dev.litewer.hematic.core.WaterDissolve;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

/** Client-side cached water medium used by dissolved blood clouds. */
public final class WaterMedium implements WaterDissolve.Medium {
    private static final Cell EMPTY = new Cell(Collections.<AxisAlignedBB>emptyList(), Vec3d.ZERO);
    private final World level;
    private final Map<BlockPos, Cell> cells = new HashMap<BlockPos, Cell>();
    private long tick = Long.MIN_VALUE;

    public WaterMedium(World level) {
        this.level = level;
    }

    public World level() {
        return this.level;
    }

    public void beginTick() {
        if (this.tick != this.level.getTotalWorldTime()) {
            this.tick = this.level.getTotalWorldTime();
            this.cells.clear();
        }
    }

    private Cell cell(BlockPos position) {
        Cell value = this.cells.get(position);
        if (value != null) return value;
        if (this.cells.size() >= 256 || !this.level.isBlockLoaded(position, false)) return EMPTY;
        BlockPos pos = new BlockPos(position);
        if (!FluidTrace.isWater(this.level.getBlockState(pos))) {
            this.cells.put(pos, EMPTY);
            return EMPTY;
        }
        List<AxisAlignedBB> boxes = FluidTrace.waterVolumes(this.level, pos);
        Vec3d flow = approximateFlow(pos);
        value = new Cell(boxes, flow);
        this.cells.put(pos, value);
        return value;
    }

    private Vec3d approximateFlow(BlockPos pos) {
        float here = FluidTrace.waterHeight(this.level, pos, this.level.getBlockState(pos));
        double fx = 0.0;
        double fz = 0.0;
        for (net.minecraft.util.EnumFacing face : net.minecraft.util.EnumFacing.Plane.HORIZONTAL.facings()) {
            BlockPos n = pos.offset(face);
            if (!this.level.isBlockLoaded(n, false)) continue;
            if (!FluidTrace.isWater(this.level.getBlockState(n))) continue;
            float other = FluidTrace.waterHeight(this.level, n, this.level.getBlockState(n));
            double diff = here - other;
            fx -= face.getXOffset() * diff;
            fz -= face.getZOffset() * diff;
        }
        double len = Math.sqrt(fx * fx + fz * fz);
        if (len < 1.0E-4) return Vec3d.ZERO;
        return new Vec3d(fx / len * 0.02, 0.0, fz / len * 0.02);
    }

    @Override
    public boolean contains(Vec3d point) {
        BlockPos pos = new BlockPos(point.x, point.y, point.z);
        if (this.cells.size() >= 256 && !this.cells.containsKey(pos)) {
            return FluidTrace.inWater(this.level, point);
        }
        for (AxisAlignedBB box : this.cell(pos).boxes) {
            if (box.contains(point)) return true;
        }
        return false;
    }

    @Override
    public Vec3d flow(Vec3d point) {
        BlockPos pos = new BlockPos(point.x, point.y, point.z);
        if (this.cells.size() >= 256 && !this.cells.containsKey(pos)) {
            return this.level.isBlockLoaded(pos, false) ? approximateFlow(pos) : Vec3d.ZERO;
        }
        return this.cell(pos).flow;
    }

    @Override
    public List<AxisAlignedBB> boxes(Vec3d point, double radius) {
        ArrayList<AxisAlignedBB> boxes = new ArrayList<AxisAlignedBB>();
        BlockPos min = new BlockPos(point.x - radius, point.y - radius, point.z - radius);
        BlockPos max = new BlockPos(point.x + radius, point.y + radius, point.z + radius);
        for (BlockPos pos : BlockPos.getAllInBox(min, max)) {
            for (AxisAlignedBB box : this.cell(pos).boxes) addMerged(boxes, box);
        }
        return boxes;
    }

    private static void addMerged(List<AxisAlignedBB> boxes, AxisAlignedBB incoming) {
        int i = 0;
        while (i < boxes.size()) {
            AxisAlignedBB a = boxes.get(i);
            AxisAlignedBB b = incoming;
            boolean x = a.minY == b.minY && a.maxY == b.maxY && a.minZ == b.minZ
                    && a.maxZ == b.maxZ && touch(a.minX, a.maxX, b.minX, b.maxX);
            boolean y = a.minX == b.minX && a.maxX == b.maxX && a.minZ == b.minZ
                    && a.maxZ == b.maxZ && touch(a.minY, a.maxY, b.minY, b.maxY);
            boolean z = a.minX == b.minX && a.maxX == b.maxX && a.minY == b.minY
                    && a.maxY == b.maxY && touch(a.minZ, a.maxZ, b.minZ, b.maxZ);
            if (x || y || z) {
                incoming = a.union(b);
                boxes.remove(i);
                i = 0;
                continue;
            }
            ++i;
        }
        if (boxes.size() < 32) boxes.add(incoming);
    }

    private static boolean touch(double a, double b, double c, double d) {
        return a <= d + 1.0E-7 && c <= b + 1.0E-7;
    }

    public int cachedCells() {
        return this.cells.size();
    }

    private static final class Cell {
        final List<AxisAlignedBB> boxes;
        final Vec3d flow;

        Cell(List<AxisAlignedBB> boxes, Vec3d flow) {
            this.boxes = boxes;
            this.flow = flow;
        }
    }
}
