package dev.ragdoll.nm;

import dev.ragdoll.physics.Skeleton;
import dev.ragdoll.pose.M;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(named = "ACTIVERAGDOLL_TEST_CONFIG", matches = ".+")
class CorpseTetherTest {
    private double[] nativeCenter(double[] state, int nativePart) {
        return java.util.Arrays.copyOfRange(state, nativePart * 13, nativePart * 13 + 3);
    }

    @Test void headSuspensionKeepsNeckTogetherAndSettlesWithoutHeadWhipping() {
        var system = NmSystem.get(Path.of(System.getenv("ACTIVERAGDOLL_TEST_CONFIG")));
        for (var size : dev.ragdoll.physics.BipedSize.values()) {
            var body = NmBody.takeOver(system, new double[]{0, 2, 0}, 0, 0, 0, 0,
                    new double[3], List.of(new double[]{-8,-1,-8,8,0,8}), size);
            try {
                body.die();
                int head = system.map[McRig.HEAD_B], neck = system.map[McRig.NECK];
                var rest = body.saveBodyState();
                double neckDistance = M.len(M.sub(nativeCenter(rest, head), nativeCenter(rest, neck)));
                var target = M.add(point(body, Skeleton.HEAD), new double[]{.3 * size.body, .6 * size.body, 0});
                for (int tick=0; tick<300; tick++) {
                    body.tetherRenderPart(Skeleton.HEAD, point(body, Skeleton.HEAD), target, new double[3], .5 * size.body);
                    body.tick(false);
                    var state = body.saveBodyState();
                    assertTrue(M.len(M.sub(nativeCenter(state, head), nativeCenter(state, neck))) < neckDistance * 1.5 + .05 * size.body,
                            "head suspension stretched the native neck");
                    if (tick > 240) assertTrue(M.len(java.util.Arrays.copyOfRange(state, head*13+10, head*13+13)) < 4,
                            "head kept whipping after suspension settled");
                }
                assertTrue(body.hipsMc()[1] > size.body, "head suspension failed to support torso");
            } finally { body.destroy(); }
        }
    }

    @Test void twoForearmRopesSuspendOneBodyAndCanBeReleasedIndependently() {
        var system = NmSystem.get(Path.of(System.getenv("ACTIVERAGDOLL_TEST_CONFIG")));
        for (var size : dev.ragdoll.physics.BipedSize.values()) {
            var body = NmBody.takeOver(system, new double[]{0, 2, 0}, 0, 0, 0, 0,
                    new double[3], List.of(new double[]{-8,-1,-8,8,0,8}), size);
            try {
                body.die();
                int left = Skeleton.L_LARM, right = Skeleton.R_LARM;
                double[] l = point(body, left), r = point(body, right);
                l = M.add(l, new double[]{Math.copySign(.45 * size.body, l[0]), .9 * size.body, 0});
                r = M.add(r, new double[]{Math.copySign(.45 * size.body, r[0]), .9 * size.body, 0});
                for (int tick=0; tick<300; tick++) {
                    body.tetherRenderPart(left, point(body,left), l, new double[3], .55 * size.body);
                    body.tetherRenderPart(right, point(body,right), r, new double[3], .55 * size.body);
                    body.tick(false);
                    assertTrue(body.finite() && M.len(body.motionMc()) < 10, "two ropes launched body");
                }
                assertTrue(M.len(M.sub(point(body,left),l)) < .95 * size.body, "left forearm not supported");
                assertTrue(M.len(M.sub(point(body,right),r)) < .95 * size.body, "right forearm not supported");
                assertTrue(body.hipsMc()[1] > size.body, "two arm ropes failed to lift torso");
                body.clearTether(left);
                for (int tick=0; tick<120; tick++) {
                    body.tetherRenderPart(right, point(body,right), r, new double[3], .55 * size.body);
                    body.tick(false);
                }
                assertTrue(M.len(M.sub(point(body,right),r)) < .95 * size.body, "releasing left also released right");
                body.clearTether();
                for (int tick=0; tick<100; tick++) body.tick(false);
                assertTrue(body.hipsMc()[1] < .7 * size.body, "releasing both ropes left body suspended");
            } finally { body.destroy(); }
        }
    }

    @Test void twelveTetheredCorpsesRemainStableTogether() {
        var system = NmSystem.get(Path.of(System.getenv("ACTIVERAGDOLL_TEST_CONFIG")));
        var bodies = new java.util.ArrayList<NmBody>();
        try {
            for (int i = 0; i < 12; i++) {
                var body = NmBody.takeOver(system, new double[]{0, 2, i * 3}, 0, 0, 0, 0,
                        new double[3], List.of(new double[]{-40,-1,-8,40,0,48}));
                body.die();
                bodies.add(body);
            }
            long start = System.nanoTime();
            for (int tick = 0; tick < 200; tick++) {
                for (int i = 0; i < bodies.size(); i++) {
                    var body = bodies.get(i);
                    body.tetherRenderPart(i % Skeleton.PARTS, point(body, i % Skeleton.PARTS),
                            new double[]{tick * .14, 2.5, i * 3}, new double[]{2.8,0,0}, 2.5);
                    body.tick(false);
                    assertTrue(body.finite() && M.len(body.motionMc()) < 15, "unstable simultaneous tether " + i);
                }
            }
            System.out.printf(java.util.Locale.ROOT,
                    "Twelve ropes: %.3f ms per physics tick (native solver only; excludes server/network/rendering)%n",
                    (System.nanoTime() - start) / 200e6);
        } finally { bodies.forEach(NmBody::destroy); }
    }

    private double[] point(NmBody body, int part) {
        double[] state = body.renderState();
        double[] local = new double[3];
        for (int axis = 0; axis < 3; axis++) local[axis] =
                Skeleton.LMAX[part][axis];
        int offset = part * 7;
        double[] rotated = M.rot(new double[]{state[offset+3],state[offset+4],state[offset+5],state[offset+6]},
                M.mul(local, body.size().part(part)));
        return M.add(new double[]{state[offset],state[offset+1],state[offset+2]}, rotated);
    }

    @Test void ropeCanSuspendACorpseByDifferentBodyPartsWithoutLaunchingIt() {
        var system = NmSystem.get(Path.of(System.getenv("ACTIVERAGDOLL_TEST_CONFIG")));
        for (var size : dev.ragdoll.physics.BipedSize.values())
        for (int part : new int[]{Skeleton.HEAD, Skeleton.R_LARM, Skeleton.L_SHIN, Skeleton.BODY}) {
            var body = NmBody.takeOver(system, new double[]{0, 2, 0}, 0, 0, 0, 0,
                    new double[3], List.of(new double[]{-8,-1,-8,8,0,8}), size);
            try {
                body.die();
                double[] target = point(body, part);
                target[1] += .5;
                for (int tick = 0; tick < 240; tick++) {
                    body.tetherRenderPart(part, point(body, part), target, new double[3], .5);
                    body.tick(false);
                    assertTrue(body.finite());
                    assertTrue(M.len(body.motionMc()) < 15, "rope launched the corpse");
                }
                assertTrue(M.len(M.sub(point(body, part), target)) < 1.3,
                        "rope failed to suspend part " + part + " at size " + size + " distance="
                                + M.len(M.sub(point(body, part), target)) + " hips=" + java.util.Arrays.toString(body.hipsMc())
                                + " map=" + java.util.Arrays.toString(system.map));
                assertTrue(body.hipsMc()[1] > .5 * size.body, "hanging corpse collapsed to the floor");
            } finally { body.destroy(); }
        }
    }

    @Test void movingRopeDragsTheCorpseAndReleaseLetsItFall() {
        var system = NmSystem.get(Path.of(System.getenv("ACTIVERAGDOLL_TEST_CONFIG")));
        for (int part = 0; part < Skeleton.PARTS; part++) {
            var body = NmBody.takeOver(system, new double[]{0, 0, 0}, 0, 0, 0, 0,
                    new double[3], List.of(new double[]{-40,-1,-8,40,0,8}));
            try {
                body.die();
                for (int tick = 0; tick < 240; tick++) {
                    double x = tick * .14;
                    body.tetherRenderPart(part, point(body, part), new double[]{x, 1.8, 0},
                            // Server player motion packets can move the holder while deltaMovement is zero.
                            new double[3], 2.5, false);
                    body.tick(false);
                    assertTrue(body.finite());
                    assertTrue(M.len(body.motionMc()) < 15);
                }
                assertTrue(body.hipsMc()[0] > 28, "walking rope did not drag torso from part " + part + " hips=" + java.util.Arrays.toString(body.hipsMc()));
                body.clearTether();
                for (int tick = 0; tick < 100; tick++) body.tick(false);
                assertTrue(body.finite());
                assertTrue(body.hipsMc()[1] < .7, "released body remains suspended");
            } finally { body.destroy(); }
        }
    }
}
