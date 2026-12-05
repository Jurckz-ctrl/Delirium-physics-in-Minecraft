package dev.ragdoll.forge.body;

import dev.ragdoll.physics.Skeleton;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ItemVolumeTest {
    @Test
    void shieldRimBoundsExpandOnRotation() {
        var shape = new ItemPhysics.Shape(.75f, 1.15f, .14f, 3.5f, List.of(
                new ItemPhysics.Part(0, 0, 0, 1, 1, 1, .10f)));
        AABB flat = ItemVolume.bounds(shape, Vec3.ZERO, new Quaternionf());
        AABB turned = ItemVolume.bounds(shape, Vec3.ZERO, new Quaternionf().rotateY(.4f));
        assertTrue(turned.getZsize() > flat.getZsize());
        assertEquals(.75, flat.getXsize(), 1e-6);
        assertEquals(1.15, flat.getYsize(), 1e-6);
    }

    @Test
    void compoundShapeRayAndOverlapIgnoreEmptyCorner() {
        var shape = new ItemPhysics.Shape(.4f, 1.0f, .2f, 2.0f, List.of(
                new ItemPhysics.Part(0, -.3f, 0, .4f, .4f, .5f, .1f),
                new ItemPhysics.Part(0, .3f, 0, 1f, .4f, 1f, .1f)));
        Quaternionf rot = new Quaternionf().rotateY((float) Math.PI / 4);
        AABB emptyCorner = new AABB(.15, -.45, -.15, .19, -.15, -.11);
        assertFalse(ItemVolume.intersects(shape, Vec3.ZERO, rot, emptyCorner));
        assertEquals(Double.POSITIVE_INFINITY,
                ItemVolume.rayTime(shape, Vec3.ZERO, rot, new Vec3(.17, -1, -.13), new Vec3(.17, 1, -.13)));
        assertTrue(ItemVolume.rayTime(shape, Vec3.ZERO, rot, new Vec3(0, -1, 0), new Vec3(0, 1, 0)) < 1);
    }

    @Test
    void regionKeyPartitionsFarCoordinatesLocally() {
        long origin = DropWorld.regionKey(new Vec3(10, 64, 10));
        long same = DropWorld.regionKey(new Vec3(500, 80, 500));
        long far = DropWorld.regionKey(new Vec3(100_000, 64, -100_000));
        assertEquals(origin, same);
        assertNotEquals(origin, far);
    }

    @Test
    void clientPoseQueueDeadReckonsOneMissedTickAndHaltsWhenSleeping() {
        var state = new ItemPhysics.State();
        state.receiveSnapshot(null, new Vec3(0, 10, 0), new Quaternionf(), new Vec3(.2, 0, 0), new Vector3f(0, 1, 0), false);
        state.receiveSnapshot(null, new Vec3(.2, 10, 0), new Quaternionf(), new Vec3(.2, 0, 0), new Vector3f(0, 1, 0), false);
        state.stepClient(null);
        assertEquals(.2, state.center(1).x, 1e-6);
        // One missed server packet extrapolates smoothly instead of freezing.
        state.stepClient(null);
        assertTrue(state.center(1).x > .35);
        assertTrue(Math.abs(state.orientation(1).y) > .01f);

        state.receiveSnapshot(null, new Vec3(.5, 10, 0), new Quaternionf(), Vec3.ZERO, new Vector3f(), true);
        state.stepClient(null);
        double settledX = state.center(1).x;
        state.stepClient(null);
        assertEquals(settledX, state.center(1).x, 1e-6);
    }

    @Test
    void blockFrictionMapsIceMuchLowerThanStone() {
        float ice = DropWorld.slipperinessToFriction(0.98f, true, false);
        float stone = DropWorld.slipperinessToFriction(0.60f, false, false);
        float slime = DropWorld.slipperinessToFriction(0.80f, false, true);
        assertEquals(0.04f, ice, 1e-6f);
        assertEquals(0.72f, stone, 1e-6f);
        assertEquals(0.75f, slime, 1e-6f);
        assertTrue(ice < stone * 0.1f);
    }

    @Test
    void heldOrientationMatchesEquipmentAndDroppedWeaponRotations() {
        double[] pose = new double[Skeleton.PARTS * 7];
        Quaternionf arm = new Quaternionf().rotateX(-.6f).rotateY(.4f).rotateZ(.2f).normalize();
        int o = Skeleton.R_LARM * 7;
        pose[o + 3] = arm.x;
        pose[o + 4] = arm.y;
        pose[o + 5] = arm.z;
        pose[o + 6] = arm.w;

        Quaternionf handheldRot = new Quaternionf().rotationXYZ(0, (float) Math.toRadians(-90), (float) Math.toRadians(55));
        Quaternionf canonicalSword = new Quaternionf().rotationZ((float) (Math.PI / 4));
        Quaternionf qBody = CorpseEquipment.heldOrientation(pose, Skeleton.R_LARM, handheldRot, canonicalSword);
        // EquipmentRenderer: qPart * rotZ(180) * rotX(-90) * rotY(180) * handheldRot([0, -90, 55])
        Quaternionf expectedInWorld = new Quaternionf(arm)
                .rotateZ((float) Math.PI)
                .rotateX((float) (-Math.PI / 2))
                .rotateY((float) Math.PI)
                .mul(handheldRot);
        // DroppedWeaponRenderer: qBody * canonical(rotZ(45))
        Quaternionf actualInWorld = new Quaternionf(qBody).mul(canonicalSword);
        assertTrue(Math.abs(expectedInWorld.dot(actualInWorld)) > .9999f);
    }

    @Test
    void corpseReleaseDefaultKeepsHeldItemAtEightPercent() {
        assertEquals(0.92, dev.ragdoll.forge.CorpseEquipmentOptions.RELEASE_CHANCE.getDefault(), 1e-6);
    }

    @Test
    void impactVolumeScalesWithSpeedAndClamps() {
        float low = PhysicsSounds.impactVolume(1.35, 1.35, 7.5, 0.22f, 0.80f);
        float mid = PhysicsSounds.impactVolume(5.10, 1.35, 7.5, 0.22f, 0.80f);
        float high = PhysicsSounds.impactVolume(20.0, 1.35, 7.5, 0.22f, 0.80f);
        assertEquals(0.22f, low, 1e-5f);
        assertTrue(mid > low && mid < high);
        assertEquals(0.80f, high, 1e-5f);
    }
}
