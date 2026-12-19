package dev.litewer.hematic.core;

import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CorePhysicsTest {
    @Test
    void canvasDepositAgeWashAndPersistence() {
        BloodCanvas c = new BloodCanvas();
        float accepted = c.deposit(0.5, 0.5, 0.2, 0.2, 4.0f, 1.0f, 42L);
        assertTrue(accepted > 0.0f);
        assertEquals(accepted, c.total(), 0.001f);
        assertTrue(c.active());
        byte[] packed = c.packed();
        assertEquals(1728, packed.length);
        BloodCanvas unpacked = BloodCanvas.unpack(packed);
        assertEquals(c.total(), unpacked.total(), 0.05f);
        long now = 100L;
        c.lastTick = 0L;
        c.age(now, 7200);
        BloodCanvas trimmed = new BloodCanvas();
        trimmed.deposit(0.5, 0.5, 0.2, 0.2, 4.0f, 1.0f, 1L);
        float wetBefore = 0.0f;
        for (float v : trimmed.liquid) wetBefore += v;
        trimmed.lastTick = 0L;
        trimmed.age(now, 7200);
        float wetAfter = 0.0f;
        for (float v : trimmed.liquid) wetAfter += v;
        assertTrue(wetAfter < wetBefore);
        trimmed.wash(0.5f);
        assertEquals(2.0f, trimmed.total(), 0.05f);
    }

    @Test
    void canvasCapacityAndRestore() {
        BloodCanvas c = new BloodCanvas();
        for (int i = 0; i < 20; ++i) c.deposit(0.5, 0.5, 0.5, 0.5, 48.0f, 1.0f, i);
        for (float m : c.mass) assertTrue(m <= 48.0001f);
        float[] solids = new float[12 * 12];
        float[] water = new float[12 * 12];
        solids[0] = 3.0f;
        water[0] = 1.0f;
        BloodCanvas up = BloodCanvas.restore(solids, water);
        assertEquals(3.0f, up.total(), 1.0f);
    }

    @Test
    void splatterShapesAreDeterministicAndBounded() {
        Splatter s = new Splatter(0.5, 0.5, 0.1, 0.08, 0.3, 0.7, 99L, Splatter.Kind.IMPACT);
        Splatter s2 = new Splatter(0.5, 0.5, 0.1, 0.08, 0.3, 0.7, 99L, Splatter.Kind.IMPACT);
        assertTrue(s.bound() > 0.0);
        assertTrue(s.weight(0.5, 0.5) > 0.0);
        assertEquals(0.0, s.weight(0.5 + s.bound() * 3.0, 0.5), 1.0E-9);
        assertEquals(s.weight(0.43, 0.52), s2.weight(0.43, 0.52), 1.0E-12);
        assertTrue(new Splatter(0.5, 0.5, 0.12, 0.1, 0.0, 0.0, 7L, Splatter.Kind.FOOT).weight(0.45, 0.5) > 0.0);
        assertTrue(new Splatter(0.5, 0.5, 0.1, 0.1, 0.0, 0.0, 7L, Splatter.Kind.PAW).weight(0.5, 0.5) > 0.0);
    }

    @Test
    void ballisticsConserveVolumeAndStayFinite() {
        List<Ballistics.Drop> drops = Ballistics.burst(0.0, 1.0, 0.0, 1.0, 0.0, 0.0, 6.0f, 123L);
        assertTrue(drops.size() >= 5);
        float total = 0.0f;
        for (Ballistics.Drop d : drops) {
            assertTrue(d.finite());
            assertTrue(d.volume > 0.0f);
            d.advance(1.0);
            assertTrue(d.finite());
            total += d.volume;
        }
        assertEquals(6.0f, total, 0.01f);
        List<Ballistics.Drop> stream = Ballistics.stream(0.0, 1.0, 0.0, 0.1, 0.0, 0.0, 2.0f, 5L, 4.0f);
        assertTrue(stream.size() >= 4);
        float streamTotal = 0.0f;
        for (Ballistics.Drop d : stream) {
            assertTrue(d.delay >= 0.0f && d.delay <= 4.0f);
            streamTotal += d.volume;
        }
        assertEquals(2.0f, streamTotal, 0.001f);
        assertTrue(Ballistics.burst(0, 0, 0, 0, 1, 0, 0.0f, 1L).isEmpty());
    }

    @Test
    void combatPatternsConserveBloodForEveryImpactKind() {
        for (CombatPattern.Kind kind : CombatPattern.Kind.values()) {
            List<Ballistics.Drop> drops = CombatPattern.emit(kind,
                    new net.minecraft.util.math.Vec3d(0.0, 1.0, 0.0),
                    new net.minecraft.util.math.Vec3d(0.0, 0.0, 1.0),
                    new net.minecraft.util.math.Vec3d(1.0, 0.0, 0.0),
                    10.0f, 0.7f, 55L);
            assertFalse(drops.isEmpty(), kind.name());
            float total = 0.0f;
            for (Ballistics.Drop d : drops) {
                assertNotNull(d);
                assertTrue(d.finite(), kind.name());
                assertTrue(d.volume > 0.0f, kind.name());
                assertTrue(d.delay >= 0.0f && d.delay <= 4.5f, kind.name());
                assertTrue(d.vx * d.vx + d.vy * d.vy + d.vz * d.vz <= 0.81, kind.name());
                total += d.volume;
            }
            assertEquals(10.0f, total, 0.05f, kind.name());
        }
    }

    @Test
    void higherDamageProducesMoreDropletsAndStainPressure() {
        net.minecraft.util.math.Vec3d o = new net.minecraft.util.math.Vec3d(0.0, 1.0, 0.0);
        net.minecraft.util.math.Vec3d d = new net.minecraft.util.math.Vec3d(0.0, 0.0, 1.0);
        net.minecraft.util.math.Vec3d t = new net.minecraft.util.math.Vec3d(1.0, 0.0, 0.0);
        List<Ballistics.Drop> weak = CombatPattern.emit(CombatPattern.Kind.IMPACT, o, d, t, 1.0f, 0.15f, 7L);
        List<Ballistics.Drop> strong = CombatPattern.emit(CombatPattern.Kind.IMPACT, o, d, t, 20.0f, 1.0f, 7L);
        assertTrue(strong.size() > weak.size());
        float weakAvg = 0.0f;
        for (Ballistics.Drop drop : weak) weakAvg += drop.volume;
        weakAvg /= weak.size();
        float strongAvg = 0.0f;
        for (Ballistics.Drop drop : strong) strongAvg += drop.volume;
        strongAvg /= strong.size();
        assertTrue(strongAvg > weakAvg * 4.0f);
        assertEquals(0.0, CombatPattern.emit(CombatPattern.Kind.IMPACT, o, d, t, 0.0f, 1.0f, 7L).size(), 0.0);
    }

    @Test
    void brushScrubRemovesBloodAndMarksRevision() {
        BloodCanvas c = new BloodCanvas();
        c.deposit(0.5, 0.5, 0.2, 0.2, 8.0f, 0.8f, 1L);
        int rev = c.revision;
        BrushScrub.Cut cut = BrushScrub.cut(c, 0.35, 0.5, 0.65, 0.5, 0.5, true);
        assertTrue(cut.mass() > 0.0f);
        assertTrue(cut.liquid() > 0.0f);
        assertTrue(cut.mass() < 8.0f);
        assertTrue(c.revision > rev);
        assertTrue(c.total() >= 0.0f);
        BrushScrub.Cut skipped = BrushScrub.cut(c, 0.0, 0.0, 0.0001, 0.0, 0.5, true);
        assertEquals(0.0f, skipped.mass(), 0.0f);
    }

    @Test
    void mopScrubAndRhythm() {
        BloodCanvas c = new BloodCanvas();
        c.deposit(0.5, 0.5, 0.2, 0.2, 8.0f, 0.8f, 1L);
        MopScrub.Cut cut = MopScrub.cut(c, 0.35, 0.5, 0.65, 0.5, 0.3f, false);
        assertTrue(cut.mass() > 0.0f);
        assertEquals(0.0, MopScrub.segmentDistance(0.5, 0.0, 0.0, 0.0, 1.0, 0.0), 1.0E-9);
        assertEquals(0.5, MopScrub.segmentDistance(0.5, 0.5, 0.0, 0.0, 1.0, 0.0), 1.0E-9);
        MopScrub.Rhythm rhythm = new MopScrub.Rhythm();
        rhythm.stroke(0.1, 0.0, 1);
        rhythm.stroke(-0.1, 0.0, 1);
        assertTrue(rhythm.combo >= 1);
        assertTrue(rhythm.quality > 0.0f);
    }

    @Test
    void surfaceFieldPacksNeighborHalos() {
        BloodCanvas c = new BloodCanvas();
        c.deposit(0.5, 0.5, 0.3, 0.3, 4.0f, 0.7f, 1L);
        byte[] packed = c.packed();
        int[] pixels = SurfaceField.packedPixels((u, v) -> u == 0 && v == 0 ? packed : null,
                (u, v) -> false);
        assertEquals(784, pixels.length);
        int center = pixels[14 + 14 * 28];
        assertTrue((center & 0xFF) > 0);
        assertTrue((center >>> 24) != 0);
    }

    @Test
    void spillFrontsSpreadLongerAndGoreIsHeavier() {
        dev.litewer.hematic.SurfaceKey key = new dev.litewer.hematic.SurfaceKey(
                new net.minecraft.util.math.BlockPos(0, 64, 0), net.minecraft.util.EnumFacing.UP, 256);
        SurfaceFlow flow = new SurfaceFlow(key, 0.5, 0.5, 0.05, 0.05, 0.1, 1.0f, 1.0f, 7L);
        float first = flow.portion();
        assertTrue(first > 0.0f && first < 1.0f);
        double radiusBefore = flow.shape().ru;
        for (int i = 0; i < 12; ++i) flow.advance();
        assertTrue(flow.shape().ru > radiusBefore);
        assertFalse(flow.finished());
        for (int i = 0; i < 30; ++i) flow.advance();
        assertTrue(flow.finished());
        java.util.List<GorePattern.Chunk> chunks = GorePattern.emit(GorePattern.Kind.BLAST,
                new net.minecraft.util.math.Vec3d(0.0, 1.0, 0.0),
                new net.minecraft.util.math.Vec3d(0.0, 1.0, 0.0), 1.0f, 1.8f, 0, 5L);
        assertTrue(chunks.size() >= 35);
        assertEquals(40, GorePattern.MAX_CHUNKS);
    }

    @Test
    void paletteAndAppearanceAreSafe() {
        assertEquals(FluidPalette.BLOOD, FluidPalette.of(0));
        assertEquals(FluidPalette.BLOOD, FluidPalette.of(999));
        assertTrue(FluidPalette.recolor(0xFF112233, 1) != 0);
        BloodAppearance.configure(0.8, 0.2, "#aa1122", "21040a", 0.3);
        int packed = 0xFF000000 | 200 | 100 << 8;
        int abgr = CompatibleMaterial.pixel(0, packed, 255, true);
        assertTrue((abgr >>> 24) > 0);
        assertEquals(3, Numbers.clamp(3, 1, 5));
        assertEquals(1, Numbers.clamp(-5, 1, 5));
        assertEquals(5, Numbers.clamp(12, 1, 5));
    }
}
