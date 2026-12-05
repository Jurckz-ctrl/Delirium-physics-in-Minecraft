package dev.ragdoll.forge.body;

import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ItemMergingTest {
    @Test
    void renderStackCountMatchesVanillaBuckets() {
        assertEquals(1, ItemMerging.renderStackCount(0));
        assertEquals(1, ItemMerging.renderStackCount(1));
        assertEquals(2, ItemMerging.renderStackCount(2));
        assertEquals(2, ItemMerging.renderStackCount(16));
        assertEquals(3, ItemMerging.renderStackCount(17));
        assertEquals(3, ItemMerging.renderStackCount(32));
        assertEquals(4, ItemMerging.renderStackCount(33));
        assertEquals(4, ItemMerging.renderStackCount(48));
        assertEquals(5, ItemMerging.renderStackCount(49));
        assertEquals(5, ItemMerging.renderStackCount(64));
    }

    @Test
    void withinRangeChecksHorizontalAndVerticalLimits() {
        Vec3 origin = new Vec3(10, 64, -5);
        assertTrue(ItemMerging.withinRange(origin, origin.add(1.25, 0, 0)));
        assertTrue(ItemMerging.withinRange(origin, origin.add(0.8, 0.85, 0.8)));
        assertFalse(ItemMerging.withinRange(origin, origin.add(1.26, 0, 0)));
        assertFalse(ItemMerging.withinRange(origin, origin.add(2.0, 0, 0)));
        assertFalse(ItemMerging.withinRange(origin, origin.add(0, 0.86, 0)));
        assertFalse(ItemMerging.withinRange(origin, origin.add(0.95, 0, 0.95)));
    }

    @Test
    void transferAmountHandlesFullPartialAndMaxStack() {
        assertEquals(16, ItemMerging.transferAmount(10, 16, 64));
        assertEquals(24, ItemMerging.transferAmount(40, 40, 64));
        assertEquals(0, ItemMerging.transferAmount(64, 1, 64));
        assertEquals(0, ItemMerging.transferAmount(1, 1, 1));
        assertEquals(6, ItemMerging.transferAmount(10, 12, 16));
        assertEquals(0, ItemMerging.transferAmount(0, 5, 64));
        assertEquals(0, ItemMerging.transferAmount(5, 0, 64));
    }

    @Test
    void preferFirstAsSurvivorBreaksTiesDeterministically() {
        assertTrue(ItemMerging.preferFirstAsSurvivor(20, false, 1, 5, 10, true, 99, 1));
        assertFalse(ItemMerging.preferFirstAsSurvivor(10, true, 99, 1, 20, false, 1, 5));

        assertTrue(ItemMerging.preferFirstAsSurvivor(10, true, 1, 9, 10, false, 99, 1));
        assertFalse(ItemMerging.preferFirstAsSurvivor(10, false, 99, 1, 10, true, 1, 9));

        assertTrue(ItemMerging.preferFirstAsSurvivor(10, true, 50, 9, 10, true, 20, 1));
        assertFalse(ItemMerging.preferFirstAsSurvivor(10, true, 20, 1, 10, true, 50, 9));

        assertTrue(ItemMerging.preferFirstAsSurvivor(10, true, 20, 3, 10, true, 20, 8));
        assertFalse(ItemMerging.preferFirstAsSurvivor(10, true, 20, 8, 10, true, 20, 3));
    }
}
