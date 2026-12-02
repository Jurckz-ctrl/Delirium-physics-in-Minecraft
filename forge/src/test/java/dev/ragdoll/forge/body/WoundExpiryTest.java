package dev.ragdoll.forge.body;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WoundExpiryTest {
    @Test
    void expiredWoundsDryAndTheirStainsArePreserved() {
        ListTag marks = new ListTag();
        for (String kind : new String[]{"gun", "arrow", "slash", ""}) marks.add(mark(kind, 100, 0));
        assertEquals(0, BloodMarks.dryWounds(marks, 2499));
        marks.add(mark("gun", 2400, 0));
        assertEquals(3, BloodMarks.dryWounds(marks, 2500));
        assertEquals(5, marks.size());
        for (int i = 0; i < 3; i++) assertTrue(marks.getCompound(i).getBoolean("Dried"));
        assertFalse(marks.getCompound(3).getBoolean("Dried"));
        assertFalse(marks.getCompound(4).getBoolean("Dried"));
        assertEquals(0, BloodMarks.dryWounds(marks, 2501));
    }

    @Test
    void repeatedHitsAtTheCapPreserveMarksElsewhere() {
        ListTag marks = new ListTag();
        BloodMarks.append(marks, mark("gun", 0, -3));
        for (int i = 1; i <= BloodMarks.MAX_WOUNDS; i++) BloodMarks.append(marks, mark("gun", i, 1));
        assertEquals(BloodMarks.MAX_WOUNDS, marks.size());
        assertEquals(-3, marks.getCompound(0).getDouble("X"));
        assertEquals(BloodMarks.MAX_WOUNDS, marks.getCompound(marks.size() - 1).getLong("Born"));
    }

    @Test
    void runoffDoesNotDisplaceExistingImpactMarks() {
        ListTag marks = new ListTag();
        for (int i = 0; i < BloodMarks.MAX_WOUNDS; i++) BloodMarks.append(marks, mark("", i, i));
        var runoff = mark("", BloodMarks.MAX_WOUNDS, 0);
        runoff.putBoolean("Runoff", true);
        assertTrue(BloodMarks.append(marks, runoff));
        for(int i=1;i<200;i++) {
            var trail=mark("",i,i);trail.putBoolean("Runoff",true);BloodMarks.append(marks,trail);
        }
        assertEquals(BloodMarks.MAX, marks.size());
        assertEquals(0, marks.getCompound(0).getLong("Born"));
    }

    private static CompoundTag mark(String kind, long born, double x) {
        var mark = new CompoundTag();
        mark.putString("Kind", kind);
        mark.putLong("Born", born);
        mark.putDouble("X", x);
        return mark;
    }
}
