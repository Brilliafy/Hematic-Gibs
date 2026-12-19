package dev.litewer.hematic.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;
import java.util.Random;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.Vec3d;

/** Client-side cloud simulation of blood dissolving into water. */
public final class WaterDissolve {
    public static final int MAX_CLOUDS = 12;
    public static final int NODES = 5;
    public static final int MAX_LIFE = 116;
    public static final double MAX_RADIUS = 1.05;

    private WaterDissolve() {
    }

    public static final class Pool {
        public final List<Cloud> clouds = new ArrayList<Cloud>(12);

        public void emit(Vec3d point, Vec3d momentum, float amount, long seed, boolean surface, Medium medium) {
            this.emit(point, momentum, amount, seed, surface, medium, 0);
        }

        public void emit(Vec3d point, Vec3d momentum, float amount, long seed, boolean surface, Medium medium, int pigment) {
            if (!((double) amount > 0.001 && Float.isFinite(amount) && Double.isFinite(point.length())
                    && Double.isFinite(momentum.length()) && medium.contains(point))) {
                return;
            }
            for (Cloud cloud : this.clouds) {
                if (cloud.pigment != pigment || cloud.age >= 10 || !(cloud.center().squareDistanceTo(point) < 0.25)) continue;
                for (Node node : cloud.nodes) {
                    node.strength = Math.min(1.0, node.strength + Math.cbrt(amount) * 0.12);
                }
                return;
            }
            if (this.clouds.size() >= 12) {
                Cloud oldest = this.clouds.get(0);
                for (Cloud cloud : this.clouds) {
                    if (cloud.age > oldest.age) oldest = cloud;
                }
                this.clouds.remove(oldest);
            }
            this.clouds.add(new Cloud(point, momentum, amount, seed, surface, medium, pigment));
        }

        public void tick(Medium medium) {
            Iterator<Cloud> it = this.clouds.iterator();
            while (it.hasNext()) {
                Cloud cloud = it.next();
                cloud.tick(medium);
                if (!cloud.nodes.isEmpty() && cloud.age <= 116) continue;
                it.remove();
            }
        }

        public int nodeCount() {
            int count = 0;
            for (Cloud cloud : this.clouds) {
                count += cloud.nodes.size();
            }
            return count;
        }

        public void clear() {
            this.clouds.clear();
        }
    }

    public static final class Cloud {
        public final List<Node> nodes = new ArrayList<Node>(5);
        public final int pigment;
        public final boolean surface;
        public final double surfaceY;
        public int age;

        private Cloud(Vec3d point, Vec3d motion, float amount, long seed, boolean surface, Medium medium, int pigment) {
            this.pigment = pigment;
            this.surface = surface;
            this.surfaceY = point.y + 0.008;
            Random random = new Random(seed);
            double strength = Math.min(1.0, Math.cbrt(amount) * 0.55);
            for (int i = 0; i < 5; ++i) {
                Vec3d offset = new Vec3d((random.nextDouble() - 0.5) * 0.2,
                        -random.nextDouble() * 0.1, (random.nextDouble() - 0.5) * 0.2);
                Vec3d at = medium.contains(point.add(offset)) ? point.add(offset) : point;
                Vec3d velocity = motion.scale(0.065 + i * 0.012)
                        .add((random.nextDouble() - 0.5) * 0.009, -0.001, (random.nextDouble() - 0.5) * 0.009);
                Node node = new Node(at, velocity, random.nextDouble() * Math.PI * 2.0,
                        80 + random.nextInt(37), strength);
                node.pigment = pigment;
                this.nodes.add(node);
            }
            this.refreshWater(medium);
        }

        private void refreshWater(Medium medium) {
            if (this.nodes.isEmpty()) return;
            AxisAlignedBB bounds = null;
            for (Node node : this.nodes) {
                double radius = node.radius(1.0) * 1.55 + 0.2;
                Vec3d p = node.position;
                AxisAlignedBB box = new AxisAlignedBB(p.x - radius, p.y - radius, p.z - radius,
                        p.x + radius, p.y + radius, p.z + radius);
                bounds = bounds == null ? box : bounds.union(box);
            }
            double sizeX = bounds.maxX - bounds.minX;
            double sizeY = bounds.maxY - bounds.minY;
            double sizeZ = bounds.maxZ - bounds.minZ;
            double radius = Math.max(sizeX, Math.max(sizeY, sizeZ)) * 0.5;
            if (radius <= 2.0) {
                List<AxisAlignedBB> water = medium.boxes(bounds.getCenter(), radius);
                for (Node node : this.nodes) node.water = water;
            } else {
                for (Node node : this.nodes) {
                    node.water = medium.boxes(node.position, node.radius(1.0) * 1.55 + 0.2);
                }
            }
        }

        public Vec3d center() {
            return this.nodes.isEmpty() ? Vec3d.ZERO : this.nodes.get(0).position;
        }

        private void tick(Medium medium) {
            ++this.age;
            Iterator<Node> it = this.nodes.iterator();
            while (it.hasNext()) {
                Node n = it.next();
                n.previous = n.position;
                n.age += 1.0;
                if (n.age >= (double) n.life || !medium.contains(n.position)) {
                    it.remove();
                    continue;
                }
                Vec3d flow = medium.flow(n.position);
                if (!Double.isFinite(flow.length())) flow = Vec3d.ZERO;
                if (flow.length() > 1.0) flow = flow.normalize();
                double curl = Math.sin(n.age * 0.11 + n.phase) * 0.0016;
                n.velocity = n.velocity.scale(0.9).add(flow.scale(0.016))
                        .add(Math.cos(n.phase) * curl, -7.0E-4 + Math.sin(n.phase) * 3.0E-4, Math.sin(n.phase) * curl);
                if (n.velocity.length() > 0.04) n.velocity = n.velocity.normalize().scale(0.2);
                Vec3d next = n.position.add(n.velocity);
                if (medium.contains(next) && medium.contains(Vec.lerp(n.position, next, 0.5))) {
                    n.position = next;
                    continue;
                }
                for (int axis = 0; axis < 3; ++axis) {
                    Vec3d step;
                    if (axis == 0) step = new Vec3d(n.velocity.x, 0.0, 0.0);
                    else if (axis == 1) step = new Vec3d(0.0, n.velocity.y, 0.0);
                    else step = new Vec3d(0.0, 0.0, n.velocity.z);
                    if (!medium.contains(n.position.add(step)) || !medium.contains(n.position.add(step.scale(0.5)))) continue;
                    n.position = n.position.add(step);
                }
                n.velocity = n.velocity.scale(0.35);
            }
            this.refreshWater(medium);
        }
    }

    public static final class Node {
        public int pigment;
        public Vec3d position;
        public Vec3d previous;
        public Vec3d velocity;
        public List<AxisAlignedBB> water = Collections.emptyList();
        public final double phase;
        public final int life;
        public double age;
        public double strength;

        private Node(Vec3d point, Vec3d velocity, double phase, int life, double strength) {
            this.position = this.previous = point;
            this.velocity = velocity;
            this.phase = phase;
            this.life = life;
            this.strength = strength;
        }

        public double radius(double partial) {
            return Math.min(1.05, 0.18 + 0.18 * this.strength + Math.max(0.0, this.age - 1.0 + partial) * 0.009);
        }

        public double opacity(double partial) {
            double elapsed = Math.max(0.0, this.age - 1.0 + partial);
            double t = Numbers.clamp(elapsed / (double) this.life, 0.0, 1.0);
            return (0.38 + 0.42 * this.strength) * Math.min(1.0, elapsed / 3.0)
                    * Math.pow(1.0 - t, 1.55) / (1.0 + t * 0.7);
        }
    }

    public static interface Medium {
        public boolean contains(Vec3d var1);

        public Vec3d flow(Vec3d var1);

        public List<AxisAlignedBB> boxes(Vec3d var1, double var2);
    }
}
