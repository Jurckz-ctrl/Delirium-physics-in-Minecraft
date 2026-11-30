package dev.ragdoll.nm;

import dev.ragdoll.pose.M;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The two-handed aiming pose: both hands out along the aim, meeting in front of the chest. */
class McRigAimTest {
    private static double[] p(double[] frame) { return new double[]{frame[0], frame[1], frame[2]}; }

    private static void check(double yawDeg, double[] aim) {
        double[][] stand = McRig.bipedPose(new double[]{0, 0, 0.75}, yawDeg, 0, 0, 0);
        double[][] pose = McRig.aimingArms(stand, aim);
        double[] l = p(pose[McRig.L_HAND]), r = p(pose[McRig.R_HAND]);
        double[] mid = M.mul(M.add(p(stand[McRig.L_ARM]), p(stand[McRig.R_ARM])), 0.5);
        double gap = M.len(M.sub(l, r));
        assertTrue(gap < 0.12, "the hand targets meet (a little crossed): " + gap);
        double[] hands = M.sub(M.mul(M.add(l, r), 0.5), mid);
        assertTrue(M.dot(M.norm(hands), M.norm(aim)) > 0.97, "hands out along the aim");
        assertTrue(M.len(hands) > 0.3, "arms reach out: " + M.len(hands));
        for (int s : new int[]{McRig.L_ARM, McRig.R_ARM}) {
            double upper = M.len(M.sub(McRig.BIND[s + 1], McRig.BIND[s])), lower = M.len(M.sub(McRig.BIND[s + 2], McRig.BIND[s + 1]));
            assertEquals(upper, M.len(M.sub(p(pose[s + 1]), p(pose[s]))), 1e-6, "upper arm length");
            assertEquals(lower, M.len(M.sub(p(pose[s + 2]), p(pose[s + 1]))), 1e-6, "forearm length");
            assertEquals(stand[s][0], pose[s][0], 1e-9, "the shoulder stays where the chest has it");
        }
        // the elbows stay outside the hands (no arm crossing the other)
        assertTrue(M.len(M.sub(p(pose[McRig.L_FORE]), p(pose[McRig.R_FORE]))) > gap + 0.2, "elbows out");
    }

    @Test
    void aimsAhead() {
        check(0, new double[]{0, -1, 0});   // NM -Y: the bind pose's facing
    }

    @Test
    void aimsUpAndDownAndTurned() {
        check(0, new double[]{0, -1, 0.6});
        check(0, new double[]{0, -1, -0.5});
        check(90, M.rot(McRig.qz(McRig.nmYaw(90)), new double[]{0.3, -1, 0.2}));
    }
}
