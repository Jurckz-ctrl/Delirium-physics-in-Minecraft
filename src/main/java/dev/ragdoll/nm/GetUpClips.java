package dev.ragdoll.nm;

import dev.ragdoll.pose.M;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * GTA IV's own get-up animations (get_up.wad / get_up_back.wad "get_up_fast", exported from the
 * player's game by tools/getup-export), retargeted onto the Minecraft rig: each of our bones takes
 * its GTA bone's world rotation relative to the clip's last (standing) frame, which is our bind pose;
 * the pelvis path is scaled to our hip height. Facing is turned to the rig's -Y.
 */
public final class GetUpClips {
    public static final int FRONT = 0, BACK = 1;

    /** Our bone -> GTA bone name. */
    private static final String[] SOURCE = {
            "Char_Pelvis", "Char_Spine", "Char_Spine1", "Char_Spine3", "Char_Neck", "Char_Head",
            "Char_L_UpperArm", "Char_L_Forearm", "Char_L_Hand", "Char_R_UpperArm", "Char_R_Forearm", "Char_R_Hand",
            "Char_L_Thigh", "Char_L_Calf", "Char_L_Foot", "Char_R_Thigh", "Char_R_Calf", "Char_R_Foot"};

    /** Per clip: duration and frames [frame][bone] = {px,py,pz,qx,qy,qz,qw} (rig bone world frames, clip space). */
    public final double[] duration = new double[2];
    public final double[][][][] frames = new double[2][][][];

    public static GetUpClips load(Path file) {
        if (!Files.exists(file)) return null;
        try {
            return new GetUpClips(Files.readAllLines(file, StandardCharsets.UTF_8));
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    private GetUpClips(List<String> lines) {
        int n = Integer.parseInt(lines.get(0).split(" ")[1]);
        Map<String, Integer> index = new HashMap<>();
        for (int i = 0; i < n; i++) index.put(lines.get(1 + i).split(" ")[0], i);
        int[] src = new int[McRig.BONES];
        for (int b = 0; b < McRig.BONES; b++) {
            Integer g = index.get(SOURCE[b]);
            if (g == null) throw new IllegalStateException("no bone " + SOURCE[b]);
            src[b] = g;
        }
        int at = 1 + n;
        for (int c = 0; c < 2; c++) {
            String[] h = lines.get(at++).split(" ");
            duration[c] = Double.parseDouble(h[2]);
            int count = Integer.parseInt(h[3]);
            double[][][] raw = new double[count][][];
            for (int k = 0; k < count; k++) {
                String[] v = lines.get(at++).trim().split(" ");
                raw[k] = new double[n][7];
                for (int i = 0; i < n; i++) for (int j = 0; j < 7; j++) raw[k][i][j] = Double.parseDouble(v[i * 7 + j]);
            }
            frames[c] = retarget(raw, src);
        }
    }

    private static double[] q(double[] f) { return new double[]{f[3], f[4], f[5], f[6]}; }
    private static double[] p(double[] f) { return new double[]{f[0], f[1], f[2]}; }

    private static double[][][] retarget(double[][][] raw, int[] src) {
        double[][] end = raw[raw.length - 1];
        // turn the clip so the standing end frame faces -Y with its left side on +X (our bind)
        double[] left = M.sub(p(end[src[McRig.L_UPLEG]]), p(end[src[McRig.R_UPLEG]]));
        double yawLeft = Math.atan2(left[1], left[0]);
        double[] align = {0, 0, Math.sin(-yawLeft / 2), Math.cos(-yawLeft / 2)};
        double[] pelvisEnd = M.rot(align, p(end[src[McRig.HIPS]]));
        // GTA's origin is at the pelvis: the ground is under the standing end frame's ankles
        double ankle = Math.min(end[src[McRig.L_FOOT]][2], end[src[McRig.R_FOOT]][2]);
        double ourAnkle = McRig.BIND[McRig.L_FOOT][2];
        double scale = (McRig.BIND[McRig.HIPS][2] - ourAnkle) / Math.max(0.3, pelvisEnd[2] - ankle);
        // pelvis path relative to the end frame's pelvis (horizontally) and the ankles' height
        double[] base = {pelvisEnd[0], pelvisEnd[1], ankle - ourAnkle / scale};
        double[][][] out = new double[raw.length][McRig.BONES][];
        double[][] endInv = new double[McRig.BONES][];
        for (int b = 0; b < McRig.BONES; b++) endInv[b] = M.qConj(M.qMul(align, q(end[src[b]])));
        for (int k = 0; k < raw.length; k++) {
            double[][] rot = new double[McRig.BONES][];
            for (int b = 0; b < McRig.BONES; b++) rot[b] = M.qNorm(M.qMul(M.qMul(align, q(raw[k][src[b]])), endInv[b]));
            double[] pelvis = M.mul(M.sub(M.rot(align, p(raw[k][src[McRig.HIPS]])), base), scale);
            out[k] = fkWorld(rot, pelvis);
            // our limbs are shaped differently from GTA's man: keep every frame out of the floor
            double low = 0;
            for (int b = 0; b < McRig.BONES; b++) low = Math.min(low, out[k][b][2] - McRig.THICK[b]);
            if (low < 0) for (int b = 0; b < McRig.BONES; b++) out[k][b][2] -= low;
        }
        return out;
    }

    /** Bone frames from world rotations and the hips place (positions by our bone offsets). */
    static double[][] fkWorld(double[][] rot, double[] hips) {
        double[][] out = new double[McRig.BONES][];
        double[][] pos = new double[McRig.BONES][];
        for (int b = 0; b < McRig.BONES; b++) {
            int par = McRig.PARENT[b];
            pos[b] = par < 0 ? hips.clone() : M.add(pos[par], M.rot(rot[par], M.sub(McRig.BIND[b], McRig.BIND[par])));
            out[b] = new double[]{pos[b][0], pos[b][1], pos[b][2], rot[b][0], rot[b][1], rot[b][2], rot[b][3]};
        }
        return out;
    }

    /** Clip c at time t (s): bone frames in clip space. */
    public double[][] sample(int c, double t) {
        double[][][] f = frames[c];
        double x = M.clamp(t / duration[c], 0, 1) * (f.length - 1);
        int i = (int) Math.floor(x);
        if (i >= f.length - 1) return f[f.length - 1];
        return McRig.blend(f[i], f[i + 1], x - i);
    }

    /** A chosen clip placed on a lying body: turned by `yaw` about Z, moved by `move`. */
    public record Rise(int clip, double yaw, double[] turn, double[] move) {}

    private static double spineYaw(double[] frame) {
        double[] a = M.rot(q(frame), new double[]{0, 0, 1});
        return Math.atan2(a[1], a[0]);
    }

    /**
     * delirium-room's Clips::start: for each clip, turn its first frame so the chest lies the same
     * way as the body (yaw of the spine), put its pelvis on the body's, and take the clip whose
     * chest then matches best (face down -> get_up, on the back -> get_up_back). Its standing end
     * frame lands with the feet on `groundZ`.
     */
    public Rise start(double[][] lay, double groundZ) {
        Rise best = null;
        double bestAngle = 1e9;
        for (int c = 0; c < 2; c++) {
            double[][] first = frames[c][0];
            double yaw = spineYaw(lay[McRig.SPINE2]) - spineYaw(first[McRig.SPINE2]);
            double[] turn = {0, 0, Math.sin(yaw / 2), Math.cos(yaw / 2)};
            double[] fp = M.rot(turn, p(first[McRig.HIPS]));
            double[] move = {lay[McRig.HIPS][0] - fp[0], lay[McRig.HIPS][1] - fp[1], groundZ};
            double[] d = M.qMul(M.qMul(turn, q(first[McRig.SPINE2])), M.qConj(q(lay[McRig.SPINE2])));
            double angle = 2 * Math.acos(Math.min(1, Math.abs(d[3])));
            if (angle < bestAngle) { bestAngle = angle; best = new Rise(c, yaw, turn, move); }
        }
        return best;
    }

    /** The placed clip at time t. */
    public double[][] at(Rise r, double t) { return place(sample(r.clip, t), r.turn, r.move); }

    /** The same frames turned about Z by `turn` and moved by `move` (NM space). */
    public static double[][] place(double[][] f, double[] turn, double[] move) {
        double[][] rot = new double[McRig.BONES][];
        for (int b = 0; b < McRig.BONES; b++) rot[b] = M.qMul(turn, q(f[b]));
        double[] hips = M.add(move, M.rot(turn, p(f[McRig.HIPS])));
        return fkWorld(rot, hips);
    }
}
