package dev.ragdoll.forge.body;

import dev.ragdoll.nm.McRig;
import dev.ragdoll.physics.Skeleton;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class CorpseLeadTest {
    @Test void fenceRopeTakesUpSlackGraduallyAndPreservesItsFinalLength() {
        var rope = lead(Skeleton.HEAD);
        rope.putDouble("Length",1.5);
        rope.putDouble("ReelFrom",3);
        rope.putLong("TiedAt",100);
        assertTrue(CorpseLead.valid(rope));
        assertEquals(3,CorpseLead.length(rope,100),1e-8);
        assertEquals(2.6,CorpseLead.length(rope,110),1e-8);
        assertEquals(1.5,CorpseLead.length(rope,200),1e-8);
        rope.putDouble("ReelFrom",Double.NaN);
        assertFalse(CorpseLead.valid(rope));
    }

    @Test void multipleRopesRejectDuplicatePartsAndMalformedAdditionalEntries() {
        var first = lead(Skeleton.L_LARM);
        var more = new net.minecraft.nbt.ListTag();
        more.add(lead(Skeleton.R_LARM));
        first.put("More", more);
        assertTrue(CorpseLead.valid(first));
        assertEquals(2, CorpseLead.entries(first).size());
        more.add(lead(Skeleton.L_LARM));
        assertFalse(CorpseLead.valid(first));
        first.putString("More", "broken");
        assertFalse(CorpseLead.valid(first));
    }

    private CompoundTag lead(int part) {
        CompoundTag data = new CompoundTag();
        data.putUUID("Holder", UUID.randomUUID());
        data.putInt("Part", part);
        data.putDouble("Length", 2.5);
        for (int axis = 0; axis < 3; axis++) data.putDouble("Local" + axis,
                (Skeleton.LMIN[part][axis] + Skeleton.LMAX[part][axis]) / 2);
        return data;
    }

    @Test void savedAttachmentFollowsTheSelectedPartAtEveryHeadingAndScale() {
        for (int part = 0; part < Skeleton.PARTS; part++)
        for (var size : dev.ragdoll.physics.BipedSize.values())
        for (double yaw : new double[]{0, 90, 180, -90}) {
            var data = lead(part);
            assertTrue(CorpseLead.valid(data));
            var pose = McRig.walkingPose(new double[]{0, 0, .75}, yaw, .8, .7);
            double[] state = McRig.renderState(pose, new double[]{12345, 70, -12345}, size);
            var point = CorpseLead.point(state, size.part(part), data);
            var hit = Wounds.entry(state, point.add(0, 0, -.001), point.add(0, 0, .001), size);
            assertNotNull(hit);
            var translated = state.clone();
            translated[part * 7] += 3;
            assertEquals(3, CorpseLead.point(translated, size.part(part), data).x - point.x, 1e-8);
            assertEquals(point.y, CorpseLead.point(translated, size.part(part), data).y, 0);
        }
    }

    @Test void malformedSavedDataCannotAddressAnInvalidPartOrGenerateNonfiniteForces() {
        var data = lead(Skeleton.HEAD);
        data.putInt("Part", -1); assertFalse(CorpseLead.valid(data));
        data = lead(Skeleton.HEAD);
        data.putDouble("Local0", Double.NaN); assertFalse(CorpseLead.valid(data));
        data = lead(Skeleton.HEAD);
        data.putDouble("Length", Double.POSITIVE_INFINITY); assertFalse(CorpseLead.valid(data));
        data = lead(Skeleton.HEAD);
        data.putLong("Fence", BlockPos.ZERO.asLong()); assertFalse(CorpseLead.valid(data));
        data.remove("Holder"); assertTrue(CorpseLead.valid(data));
        data.remove("Fence"); assertFalse(CorpseLead.valid(data));
        assertTrue(CorpseLead.valid(new CompoundTag()));
    }
}
