package dev.ragdoll.forge.body;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ResidentMotionTest {
    @Test void readingKeepsBothHandsSteadyThroughTheCycle() {
        var book = ResidentMotion.sample("READING", 0);
        assertNotNull(book);
        assertTrue(book.main().elbow() < -1);
        assertTrue(book.support().elbow() < -1);
        assertEquals(book, ResidentMotion.sample("OWNER_REVIEWING_LEDGER", 0.5f));
    }

    @Test void plantingExtendsEarlyAndHoldsThroughContact() {
        var ready = ResidentMotion.sample("FARM_PLANTING", 0);
        var contact = ResidentMotion.sample("FARM_PLANTING", 0.2f);
        assertTrue(contact.main().elbow() - ready.main().elbow() > 1);
        assertEquals(contact, ResidentMotion.sample("FARM_PLANTING", 0.45f));
        assertEquals(ready, ResidentMotion.sample("FARM_PLANTING", 1));
    }

    @Test void workingLoopsAndSocialActivitiesLeaveHandsFree() {
        var raised = ResidentMotion.sample("REPAIRING", 0);
        assertEquals(raised, ResidentMotion.sample("REPAIRING", 1));
        assertNotEquals(raised, ResidentMotion.sample("REPAIRING", 0.32f));
        assertNull(ResidentMotion.sample("SOCIALIZING", 0.5f));
        assertNull(ResidentMotion.sample("GUARD_COMBAT", 0.5f));
    }
}
