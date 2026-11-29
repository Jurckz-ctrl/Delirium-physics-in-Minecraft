package dev.ragdoll.nm;

import dev.ragdoll.pose.M;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

import java.util.function.DoubleBinaryOperator;

/** Places each ankle independently on the collision surface under its next footfall. */
final class StairGait {
    static final double ANKLE_HEIGHT = McRig.BIND[McRig.L_FOOT][2];
    private static final double REACH = 0.63;
    private static final double FOOT_WIDTH = McRig.BIND[McRig.L_FOOT][0];

    private final Vec3d[] ankles;
    private final double[][] entryPose;
    private Vec3d hips;
    private Vec3d swingFrom, swingTo;
    private int leg;
    private int age;
    private double progress;

    StairGait(NmBody body, double[][] pose, Vec3d heading) {
        entryPose = pose;
        hips = vec(body.hipsMc());
        ankles = new Vec3d[]{bone(body, pose[McRig.L_FOOT]), bone(body, pose[McRig.R_FOOT])};
        leg = ankles[0].subtract(ankles[1]).dotProduct(heading) <= 0 ? 0 : 1;
    }

    double[][] advance(NmBody body, Vec3d feet, Vec3d forward, double speed, float yaw, DoubleBinaryOperator tread) {
        if (swingTo == null && speed > 0.01) {
            Vec3d left = new Vec3d(forward.z, 0, -forward.x);
            double stride = MathHelper.clamp(speed * 4.3 + 0.10, 0.30, 0.59);
            Vec3d landing = feet.add(forward.multiply(stride)).add(left.multiply(leg == 0 ? FOOT_WIDTH : -FOOT_WIDTH));
            double surface = tread.applyAsDouble(landing.x, landing.z);
            if (Double.isFinite(surface)) {
                swingFrom = ankles[leg];
                swingTo = new Vec3d(landing.x, surface + ANKLE_HEIGHT, landing.z);
                progress = 0;
            }
        }

        if (swingTo != null) {
            progress = Math.min(1, progress + MathHelper.clamp(speed * 2.4, 0.15, 0.33));
            double xz = M.smoothstep(0.14, 1, progress);
            boolean up = swingTo.y > swingFrom.y;
            double rise = up ? M.smoothstep(0, 0.60, progress) : M.smoothstep(0.32, 1, progress);
            Vec3d foot = swingFrom.lerp(swingTo, xz);
            double height = M.lerp(swingFrom.y, swingTo.y, rise) + 0.10 * Math.sin(Math.PI * progress);
            double surface = tread.applyAsDouble(foot.x, foot.z);
            if (Double.isFinite(surface)) height = Math.max(height, surface + ANKLE_HEIGHT);
            ankles[leg] = new Vec3d(foot.x, height, foot.z);
            if (progress >= 1) {
                swingTo = null;
                leg = 1 - leg;
            }
        }

        // Keep the hips over the support while the legs straddle two treads.
        Vec3d left = new Vec3d(forward.z, 0, -forward.x);
        double offset = ankles[0].lerp(ankles[1], 0.5).subtract(feet).dotProduct(forward);
        Vec3d pelvis = feet.add(forward.multiply(MathHelper.clamp(offset * 0.55, -0.16, 0.12)));
        double targetY = feet.y + 0.73;
        for (int i = 0; i < ankles.length; i++) {
            Vec3d socket = pelvis.add(left.multiply(i == 0 ? FOOT_WIDTH : -FOOT_WIDTH));
            double reach = Math.sqrt(Math.max(0.06, REACH * REACH - ankles[i].subtract(socket).horizontalLengthSquared()));
            targetY = Math.min(targetY, ankles[i].y + reach);
        }
        double underHips = tread.applyAsDouble(pelvis.x, pelvis.z);
        if (Double.isFinite(underHips)) targetY = Math.max(targetY, underHips + 0.52);
        double y = hips.y + MathHelper.clamp(targetY - hips.y, -0.16, 0.14);
        hips = new Vec3d(MathHelper.lerp(0.85, hips.x, pelvis.x), y, MathHelper.lerp(0.85, hips.z, pelvis.z));
        double leading = ankles[0].subtract(ankles[1]).dotProduct(forward);
        return McRig.stairPose(body.toNm(xyz(hips)), yaw, body.toNm(xyz(ankles[0])), body.toNm(xyz(ankles[1])),
                leading, entryPose, Math.min(1, ++age / 4.0));
    }

    boolean onLevelTread(Vec3d feet) {
        return swingTo == null && Math.abs(hips.y - feet.y - 0.73) < 0.10
                && Math.abs(ankles[0].y - feet.y - ANKLE_HEIGHT) < 0.05
                && Math.abs(ankles[1].y - feet.y - ANKLE_HEIGHT) < 0.05;
    }

    private static Vec3d bone(NmBody body, double[] frame) {
        return vec(body.toMc(new double[]{frame[0], frame[1], frame[2]}));
    }

    private static Vec3d vec(double[] v) { return new Vec3d(v[0], v[1], v[2]); }
    private static double[] xyz(Vec3d v) { return new double[]{v.x, v.y, v.z}; }
}
