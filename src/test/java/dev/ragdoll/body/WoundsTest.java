package dev.ragdoll.body;

import dev.ragdoll.nm.McRig;
import dev.ragdoll.physics.Skeleton;
import dev.ragdoll.pose.M;
import org.junit.jupiter.api.Test;

class WoundsTest {
    /** The standing bind pose's render state at origin (0, 64, 0), facing +Z (yaw 0). */
    static double[] state() {
        double[][] local = new double[McRig.BONES][];
        for (int i = 0; i < McRig.BONES; i++) local[i] = M.qId();
        double[][] bones = McRig.fk(local, McRig.BIND[McRig.HIPS].clone());
        return McRig.renderState(bones, new double[]{0, 64, 0});
    }

    @Test
    void arrowFromTheFrontEntersTheChestSurface() {
        double[] st = state();
        // facing +Z: shoot from in front (z = +3) toward -Z at chest height (y 64 + 1.2)
        Wounds.Entry e = Wounds.entry(st, new double[]{0.05, 65.2, 3}, new double[]{0, 0, -1}, 12);
        if (e == null) throw new AssertionError("missed");
        System.out.printf("entry part %d at (%.3f, %.3f, %.3f); chest front surface is z = 0.125%n", e.part(), e.world()[0], e.world()[1], e.world()[2]);
        if (e.part() != Skeleton.BODY || Math.abs(e.world()[2] - 0.125) > 1e-6) throw new AssertionError("wrong entry");
        // the arrow's stored model-space point lies on the torso's front face (model z = -2) and points into it (+z in model space)
        double[] l = M.add(e.local(), M.mul(e.localDir(), 1.5 / 16));
        System.out.printf("model px point (%.2f, %.2f, %.2f), model dir (%.2f, %.2f, %.2f)%n",
                -16 * l[0], -16 * l[1], 16 * l[2], -e.localDir()[0], -e.localDir()[1], e.localDir()[2]);
        if (Math.abs(16 * l[2] - (-0.5)) > 1e-6 || e.localDir()[2] < 0.99) throw new AssertionError("model space point/dir wrong");
    }
}
