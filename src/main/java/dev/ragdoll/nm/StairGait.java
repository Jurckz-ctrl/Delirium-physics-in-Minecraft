package dev.ragdoll.nm;

import dev.ragdoll.pose.M;
import dev.ragdoll.pose.V3;

import java.util.function.DoubleBinaryOperator;

/** Places each ankle independently on the collision surface under its next footfall. */
final class StairGait {
    static final double ANKLE_HEIGHT = McRig.BIND[McRig.L_FOOT][2];
    private static final double REACH = 0.63;
    private static final double FOOT_WIDTH = McRig.BIND[McRig.L_FOOT][0];

    private final V3[] ankles;
    private final double[][] entryPose;
    private final double scale;
    private V3 hips;
    private V3 swingFrom, swingTo;
    private int leg;
    private int age;
    private int landingTicks;
    private double progress;
    private double swingClearance = Double.NEGATIVE_INFINITY;

    StairGait(NmBody body, double[][] pose, V3 heading) {
        entryPose = pose;
        scale = body.size().body;
        hips = vec(body.hipsMc());
        ankles = new V3[]{bone(body, pose[McRig.L_FOOT]), bone(body, pose[McRig.R_FOOT])};
        leg = ankles[0].subtract(ankles[1]).dotProduct(heading) <= 0 ? 0 : 1;
    }

    double[][] advance(NmBody body, V3 feet, V3 forward, double speed, float yaw, DoubleBinaryOperator tread,
                       DoubleBinaryOperator obstacle) {
        if (swingTo == null && speed > 0.01) {
            startSwing(feet, forward, speed, tread, obstacle);
        }

        if (swingTo != null) {
            progress = Math.min(1, progress + M.clamp(speed / scale * 2.4, 0.15, 0.33));
            double xz = M.smoothstep(0.14, 1, progress);
            boolean up = swingTo.y > swingFrom.y;
            double rise = up ? M.smoothstep(0, 0.60, progress) : M.smoothstep(0.32, 1, progress);
            V3 foot = swingFrom.lerp(swingTo, xz);
            double clearance = swingTo.y < swingFrom.y - .06 * scale ? .025 : .10;
            double height = M.lerp(swingFrom.y, swingTo.y, rise) + clearance * scale * Math.sin(Math.PI * progress);
            double surface = tread.applyAsDouble(foot.x, foot.z);
            if (Double.isFinite(surface)) height = Math.max(height, surface + ANKLE_HEIGHT * scale);
            if (Double.isFinite(swingClearance)) {
                // Lift before advancing, then lower after clearing the obstacle.
                double lift = progress < 0.5 ? M.smoothstep(0, 0.28, progress) : 1 - M.smoothstep(0.66, 1, progress);
                height = Math.max(height, M.lerp(foot.y, swingClearance, lift));
                if (obstacle != null) {
                    double top = obstacle.applyAsDouble(foot.x, foot.z);
                    if (Double.isFinite(top)) height = Math.max(height, top + (ANKLE_HEIGHT + 0.035) * scale);
                }
            }
            ankles[leg] = new V3(foot.x, height, foot.z);
            // Contact belongs to the preceding native step. Hold the target briefly,
            // then fall back to the terrain probe if a keyed foot reports no contact.
            if (progress >= 1 && (body.footPlanted(leg, ankles[leg]) || ++landingTicks >= 2)) {
                swingTo = null;
                leg = 1 - leg;
            }
        }

        // Keep the hips over the support while the legs straddle two treads.
        V3 left = new V3(forward.z, 0, -forward.x);
        double offset = ankles[0].lerp(ankles[1], 0.5).subtract(feet).dotProduct(forward);
        V3 pelvis = feet.add(forward.multiply(M.clamp(offset * 0.55, -0.16 * scale, 0.12 * scale)));
        double targetY = feet.y + 0.73 * scale;
        for (int i = 0; i < ankles.length; i++) {
            V3 socket = pelvis.add(left.multiply((i == 0 ? FOOT_WIDTH : -FOOT_WIDTH) * scale));
            double reach = Math.sqrt(Math.max(0.06, REACH * REACH
                    - ankles[i].subtract(socket).horizontalLengthSquared() / (scale * scale))) * scale;
            targetY = Math.min(targetY, ankles[i].y + reach);
        }
        double underHips = tread.applyAsDouble(pelvis.x, pelvis.z);
        if (Double.isFinite(underHips)) targetY = Math.max(targetY, underHips + 0.52 * scale);
        double y = hips.y + M.clamp(targetY - hips.y, -0.16 * scale, 0.14 * scale);
        hips = new V3(M.lerp(hips.x, pelvis.x, 0.85), y, M.lerp(hips.z, pelvis.z, 0.85));
        double leading = ankles[0].subtract(ankles[1]).dotProduct(forward);
        return McRig.stairPose(body.toRig(xyz(hips)), yaw, body.toRig(xyz(ankles[0])), body.toRig(xyz(ankles[1])),
                leading / scale, entryPose, Math.min(1, ++age / 4.0));
    }

    private void startSwing(V3 feet, V3 forward, double speed, DoubleBinaryOperator tread, DoubleBinaryOperator obstacle) {
        V3 left = new V3(forward.z, 0, -forward.x);
        V3 origin = feet.add(left.multiply((leg == 0 ? FOOT_WIDTH : -FOOT_WIDTH) * scale));
        double stride = M.clamp(speed * 4.3 + 0.10 * scale, 0.30 * scale, 0.59 * scale);
        // A corpse can obstruct the usual landing. Test farther footholds within the fitted leg's span.
        int attempts = obstacle == null ? 1 : 5;
        for (int i = 0; i < attempts; i++) {
            double distance = Math.min(stride + i * 0.12 * scale, 0.85 * scale);
            V3 landing = origin.add(forward.multiply(distance));
            double surface = tread.applyAsDouble(landing.x, landing.z);
            if (!Double.isFinite(surface) || obstacle != null && Double.isFinite(obstacle.applyAsDouble(landing.x, landing.z))) continue;
            swingFrom = ankles[leg];
            swingTo = new V3(landing.x, surface + ANKLE_HEIGHT * scale, landing.z);
            swingClearance = Double.NEGATIVE_INFINITY;
            if (obstacle != null) {
                for (int sample = 0; sample < 6; sample++) {
                    V3 point = swingFrom.lerp(swingTo, sample / 6.0);
                    double top = obstacle.applyAsDouble(point.x, point.z);
                    swingClearance = Math.max(swingClearance, top + (ANKLE_HEIGHT + 0.035) * scale);
                }
            }
            progress = 0;
            landingTicks = 0;
            return;
        }
    }

    boolean clearingObstacle() { return swingTo != null && Double.isFinite(swingClearance); }

    boolean onLevelTread(V3 feet) {
        return swingTo == null && Math.abs(hips.y - feet.y - 0.73 * scale) < 0.10 * scale
                && Math.abs(ankles[0].y - feet.y - ANKLE_HEIGHT * scale) < 0.05 * scale
                && Math.abs(ankles[1].y - feet.y - ANKLE_HEIGHT * scale) < 0.05 * scale;
    }

    private static V3 bone(NmBody body, double[] frame) {
        return vec(body.rigToMc(new double[]{frame[0], frame[1], frame[2]}));
    }

    private static V3 vec(double[] v) { return new V3(v[0], v[1], v[2]); }
    private static double[] xyz(V3 v) { return new double[]{v.x, v.y, v.z}; }
}
