package dev.ragdoll.forge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.ragdoll.entity.PoseSource;
import dev.ragdoll.physics.BipedSize;
import dev.ragdoll.physics.Skeleton;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertFalse;

class PixelBloodTest {
    @Test
    void woundsStartAtTheImpactAndSpreadToABoundedPatch() {
        for (String kind : List.of("arrow", "gun", "slash")) {
            var cells = PixelBlood.cells(kind);
            assertTrue(cells.stream().anyMatch(cell -> cell.u() == 0 && cell.v() == 0 && cell.core() && cell.delay() == 0));
            long initial = cells.stream().filter(cell -> cell.delay() == 0).count();
            long middle = cells.stream().filter(cell -> cell.delay() <= 20).count();
            long finished = cells.stream().filter(cell -> cell.delay() <= 70).count();
            assertTrue(initial < middle && middle < finished);
            assertEquals(3, cells.stream().mapToInt(PixelBlood.Cell::delay).filter(delay -> delay > 0).min().orElseThrow());
            assertEquals(cells.size(), finished);
            for (int rotation = 0; rotation < 4; rotation++) {
                var locations = new HashSet<String>();
                for (var cell : cells) {
                    int u = cell.u(rotation), v = cell.v(rotation);
                    assertTrue(Math.abs(u) <= 2 && Math.abs(v) <= 2);
                    assertTrue(locations.add(u + "," + v));
                }
            }
        }
    }

    @Test
    void splashDoesNotGrowAndStaysWithinTheGroundStamp() {
        assertEquals(PixelBlood.SPLASH, PixelBlood.cells("blood"));
        for (var cell : PixelBlood.SPLASH) {
            assertEquals(0, cell.delay());
            assertTrue(Math.abs(cell.u()) <= 1 && Math.abs(cell.v()) <= 1);
        }
    }

    @Test
    void texelAnchorsStayOnTheFaceAtItsEdges() {
        assertEquals(-2.5, PixelBlood.texel(-3, -2.5, 1.5));
        assertEquals(-1.5, PixelBlood.texel(-1.2, -2.5, 1.5));
        assertEquals(.5, PixelBlood.texel(1.5, -2.5, 1.5));
    }

    @Test
    void gravityUsesWorldHeightAndLeavesPaintedPixelsWhenTheBodyTurns() {
        var flow = new PixelBlood.Flow(3);
        var spread = PixelBlood.cells("gun");
        flow.advance(spread, 0, PixelBlood.FLOW_START - 1, (u, v) -> -.0625 * u);
        assertTrue(flow.trail.isEmpty());
        flow.advance(spread, 0, PixelBlood.FLOW_START, (u, v) -> -.0625 * u);
        assertEquals(1, flow.trail.size());
        var first = flow.trail.get(0);
        flow.advance(spread, 0, PixelBlood.FLOW_START + 100, (u, v) -> .0625 * v);
        assertEquals(3, flow.trail.size());
        assertEquals(first, flow.trail.get(0));
        assertTrue(flow.trail.get(1).v() < first.v());
    }

    @Test
    void waistStainsFollowTheMatchingLegFacesAtBothSizes() {
        for (BipedSize size : List.of(BipedSize.ADULT, BipedSize.BABY)) {
            var pose = PoseSource.sized((part, delta, p, q) -> q.identity(), size);
            for (int facing : new int[]{-1, 1}) {
                var torso = torso(pose, 1.2, 10.5, facing * 2);
                var waist = new BodyBlood.Waist(torso, pose, 0, false, false);
                assertEquals(Skeleton.BODY, waist.at(1, 11).part());
                assertEquals(Skeleton.R_THIGH, waist.at(-2, 12).part());
                assertEquals(Skeleton.L_THIGH, waist.at(2, 12).part());
                assertEquals(Skeleton.L_SHIN, waist.at(2, 18).part());
                assertEquals(facing, waist.at(2, 12).sign());
                assertNull(waist.at(4, 12));
                assertNull(waist.at(1, 24));

                var flow = new PixelBlood.Flow(3);
                flow.advance(PixelBlood.cells("gun"), 0, 250, waist.gravity(1, 10));
                assertFalse(flow.trail.isEmpty());
                assertTrue(flow.trail.stream().anyMatch(point -> waist.at(1 + point.u(), 10 + point.v()).part() == Skeleton.L_THIGH));
            }
        }
    }

    @Test
    void runoffCannotJumpBetweenLegsOrReachADetachedThigh() {
        PoseSource upright = (part, delta, p, q) -> q.identity();
        var front = torso(upright, 1.2, 10.5, -2);
        var waist = new BodyBlood.Waist(front, upright, 1 << Skeleton.L_THIGH, false, false);
        assertNull(waist.at(1, 12));
        assertFalse(waist.gravity(-1, 12).connects(new PixelBlood.Point(0, 0), new PixelBlood.Point(1, 0)));
        var left = new BodyBlood.Waist(torso(upright, 4, 10.5, 0), upright, 0, false, false);
        assertEquals(Skeleton.L_THIGH, left.at(12, 0).part());
        assertEquals(0, left.at(12, 0).axis());

        PoseSource raisedLeg = (part, delta, p, q) -> {
            q.identity();
            if (part == Skeleton.L_THIGH || part == Skeleton.L_SHIN) p[1] = 1;
        };
        var folded = new BodyBlood.Waist(torso(raisedLeg, 1.2, 10.5, -2), raisedLeg, 0, false, false);
        var gravity = folded.gravity(1, 11);
        assertTrue(gravity.worldY(0, 1) > gravity.worldY(0, 0));
    }

    private static BodyBlood.Surface torso(PoseSource pose, double x, double y, double z) {
        var mark = new CompoundTag();
        mark.putDouble("X", x);
        mark.putDouble("Y", y);
        mark.putDouble("Z", z);
        return BodyBlood.Surface.at(pose, Vec3.ZERO, new PoseStack().last(), 0, mark, Skeleton.BODY, false, false, false);
    }

    @Test
    void horizontalFacesAndSomeWoundsLeaveNoTrail() {
        var flow = new PixelBlood.Flow(8);
        flow.advance(PixelBlood.cells("gun"), 0, 120, (u, v) -> 1);
        assertTrue(flow.trail.isEmpty());
        assertEquals(0, PixelBlood.flowLength(0));
        int dry = 0, shortTrail = 0;
        for (int seed = 0; seed < 100; seed++) {
            int length = PixelBlood.flowLength(seed);
            assertTrue(length <= 11);
            if (length == 0) dry++;
            if (length >= 2 && length <= 4) shortTrail++;
        }
        assertEquals(30, dry);
        assertEquals(58, shortTrail);
    }
}
