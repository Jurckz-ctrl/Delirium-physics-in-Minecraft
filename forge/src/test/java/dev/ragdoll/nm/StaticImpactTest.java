package dev.ragdoll.nm;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(named = "ACTIVERAGDOLL_TEST_CONFIG", matches = ".+")
class StaticImpactTest {
    @Test
    void wallMeshReportsAConsumableObliqueImpact() {
        var nm = system();
        var body = NmBody.takeOver(nm, new double[]{0, 2, 0}, 0, 0, 0, 0, new double[3],
                List.of(new double[]{2, -2, -5, 3, 8, 5}));
        try {
            body.launch(new double[]{25, 0, 5});
            var hit = firstImpact(body, 10);
            assertNotNull(hit);
            assertTrue(hit.normal()[0] < -.9, "expected the inward-facing side of the test wall");
            assertTrue(hit.approachSpeed() > 10);
            assertEquals(2, hit.point()[0], .25);
            assertTrue(hit.normalImpulse() > 0 && hit.damage() > 0);
            assertTrue(hit.nativePart() >= 0);
            assertNull(body.takeStaticImpact(), "the same native step must be consumed only once");
        } finally {
            body.destroy();
        }
    }

    @Test
    void hardLandingIsReportedAndRestingSupportIsQuiet() {
        var nm = system();
        var floor = List.of(new double[]{-8, -1, -8, 8, 0, 8});
        var body = NmBody.takeOver(nm, new double[]{0, 2, 0}, 0, 0, 0, 0, new double[3], floor);
        try {
            body.launch(new double[]{0, -15, 0});
            var hit = firstImpact(body, 12);
            assertNotNull(hit);
            assertTrue(hit.normal()[1] > .9);
            assertTrue(hit.damage() > 0);
            for (int tick = 0; tick < 80; tick++) {
                body.tick(false);
                var settled = body.takeStaticImpact();
                if (tick >= 40) assertNull(settled, "ground support must not be a fresh impact");
            }
        } finally {
            body.destroy();
        }
    }

    @Test
    void thrownCorpseReportsItsPhysicalContact() {
        var nm = system();
        var body = NmBody.takeOver(nm, new double[]{0, 2, 0}, 0, 0, 0, 0, new double[3],
                List.of(new double[]{2, -2, -5, 3, 8, 5}));
        try {
            body.die();
            body.launch(new double[]{52, 0, 0});
            var hit = firstImpact(body, 10);
            assertNotNull(hit);
            assertTrue(hit.normal()[0] < -.8);
            assertTrue(hit.approachSpeed() >= 27);
        } finally {
            body.destroy();
        }
    }

    private static NmSystem system() {
        var nm = NmSystem.get(Path.of(System.getenv("ACTIVERAGDOLL_TEST_CONFIG")));
        org.junit.jupiter.api.Assumptions.assumeTrue(nm.staticImpactsSupported, "requires the static-impact SDK patch");
        return nm;
    }

    private static NmBody.StaticImpact firstImpact(NmBody body, int ticks) {
        for (int tick = 0; tick < ticks; tick++) {
            body.tick(false);
            var hit = body.takeStaticImpact();
            if (hit != null) return hit;
        }
        return null;
    }
}
