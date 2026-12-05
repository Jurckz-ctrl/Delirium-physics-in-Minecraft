package dev.ragdoll.forge.body;

import dev.ragdoll.forge.BloodOptions;
import dev.ragdoll.forge.RagdollOptions;
import dev.ragdoll.forge.client.ClientWounds;
import dev.ragdoll.nm.BodyContacts;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class PhysicsOptimizationTest {
    @Test
    void physicsExecutorRunsInlineAndParallelTasksCompletely() {
        AtomicInteger inlineSum = new AtomicInteger();
        List<Runnable> small = List.of(() -> inlineSum.addAndGet(1), () -> inlineSum.addAndGet(2), () -> inlineSum.addAndGet(3));
        PhysicsExecutor.stepAll(small);
        assertEquals(6, inlineSum.get());

        int count = 48;
        int[] results = new int[count];
        List<Runnable> many = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            int idx = i;
            many.add(() -> results[idx] = idx * 3 + 1);
        }
        try {
            PhysicsExecutor.stepAll(many);
            for (int i = 0; i < count; i++) {
                assertEquals(i * 3 + 1, results[i]);
            }
        } finally {
            PhysicsExecutor.shutdown();
        }
    }

    @Test
    void clientWoundsRemoveCleansUpEntityEntry() {
        try {
            ClientWounds.set(9991, List.<float[]>of(new float[]{1, 0, 0, 0, 0, 0, 1}));
            assertNotNull(ClientWounds.get(9991));
            ClientWounds.remove(9991);
            assertNull(ClientWounds.get(9991));
        } finally {
            ClientWounds.clear();
        }
    }

    @Test
    void walkThroughCorpsesFilterSkipsOnlyLivingCorpsePairs() {
        assertFalse(RagdollOptions.WALK_THROUGH_CORPSES.getDefault());

        // When disabled, awake pairs collide regardless of living/corpse role.
        assertTrue(BodyContacts.shouldCollide(false, false, false, true, false));
        assertTrue(BodyContacts.shouldCollide(false, true, false, false, false));
        assertTrue(BodyContacts.shouldCollide(true, true, false, false, false));

        // When enabled, living-vs-corpse is skipped bidirectionally, while same-role pairs still collide.
        assertFalse(BodyContacts.shouldCollide(false, false, false, true, true));
        assertFalse(BodyContacts.shouldCollide(false, true, false, false, true));
        assertFalse(BodyContacts.shouldCollide(false, false, true, true, true));
        assertTrue(BodyContacts.shouldCollide(false, false, false, false, true));
        assertTrue(BodyContacts.shouldCollide(false, true, true, true, true));

        // Two sleeping bodies never need contact resolution either way.
        assertFalse(BodyContacts.shouldCollide(true, true, true, true, false));
        assertFalse(BodyContacts.shouldCollide(true, true, true, true, true));
    }

    @Test
    void hurtRedTintDefaultsToEnabled() {
        assertTrue(BloodOptions.HURT_RED_TINT.getDefault());
        assertTrue(BloodOptions.hurtRedTint());
    }
}
