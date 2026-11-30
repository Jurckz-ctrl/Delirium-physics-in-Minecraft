package dev.ragdoll.client;

import dev.ragdoll.entity.PoseSource;
import dev.ragdoll.physics.Skeleton;
import dev.ragdoll.pose.M;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.util.math.MatrixStack;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

class LimbMeshTest {
    /** Collects emitted vertices. */
    static final class Capture implements VertexConsumer {
        final List<float[]> v = new ArrayList<>();
        @Override public void vertex(float x, float y, float z, float r, float g, float b, float a, float u, float vv, int o, int l, float nx, float ny, float nz) {
            v.add(new float[]{x, y, z, u, vv, nx, ny, nz, r, g, b});
        }
        @Override public VertexConsumer vertex(double x, double y, double z) { return this; }
        @Override public VertexConsumer color(int r, int g, int b, int a) { return this; }
        @Override public VertexConsumer texture(float u, float v) { return this; }
        @Override public VertexConsumer overlay(int u, int v) { return this; }
        @Override public VertexConsumer light(int u, int v) { return this; }
        @Override public VertexConsumer normal(float x, float y, float z) { return this; }
        @Override public void next() {}
        @Override public void fixedColor(int r, int g, int b, int a) {}
        @Override public void unfixColor() {}
    }

    /** The rest pose at yaw 0, with an optional knee/elbow bend (model pitch) on the lower parts. */
    static PoseSource rest(double bend) {
        return (part, td, tOut, qOut) -> {
            double[] q = {0, 1, 0, 0};       // L space -> MC world at yaw 0
            double[] t = {0, 1.5, 0};
            boolean lower = part == Skeleton.R_LARM || part == Skeleton.L_LARM || part == Skeleton.R_SHIN || part == Skeleton.L_SHIN;
            if (lower && bend != 0) {
                double[] jm = part == Skeleton.R_SHIN ? new double[]{-1.9, 18, 0} : part == Skeleton.L_SHIN ? new double[]{1.9, 18, 0}
                        : part == Skeleton.R_LARM ? new double[]{-6, 6, 0} : new double[]{6, 6, 0};
                double[] jl = {-jm[0] / 16, -jm[1] / 16, jm[2] / 16};
                // model pitch +b -> L space rotation about X by -b, then into the world
                double[] r = M.qAxisAngle(new double[]{1, 0, 0}, -bend);
                double[] qw = M.qMul(q, r);
                // keep the joint where it is: t' = t + q*j - qw*j
                double[] tw = M.sub(M.add(t, M.rot(q, jl)), M.rot(qw, jl));
                q = qw; t = tw;
            }
            tOut[0] = t[0]; tOut[1] = t[1]; tOut[2] = t[2];
            qOut.set((float) q[0], (float) q[1], (float) q[2], (float) q[3]);
        };
    }

    @Test
    void straightMatchesVanillaBox() {
        Capture c = new Capture();
        LimbMesh.draw(rest(0), 0, 0, 0, 0, new MatrixStack(), c, 0, 0);
        // right leg = vanilla cuboid at pivot (-1.9,12,0), box x -3.9..0.1, y 12..24 model px -> world x 0.24..-0.006, y 0.75..0
        double minX = 1e9, maxX = -1e9, minY = 1e9, maxY = -1e9;
        int legVerts = 0;
        for (float[] v : c.v) {
            if (v[0] > 0.2 && v[0] < 0.26 || v[0] < -0.005 && v[0] > 0.01) {}
        }
        // check the whole mesh's bounds equal the four limbs' boxes
        for (float[] v : c.v) { minX = Math.min(minX, v[0]); maxX = Math.max(maxX, v[0]); minY = Math.min(minY, v[1]); maxY = Math.max(maxY, v[1]); }
        System.out.printf("straight: %d vertices, x %.4f..%.4f, y %.4f..%.4f (expect x -0.5..0.5, y 0..1.5)%n", c.v.size(), minX, maxX, minY, maxY);
        if (Math.abs(minX + 0.5) > 1e-4 || Math.abs(maxX - 0.5) > 1e-4 || Math.abs(minY) > 1e-4 || Math.abs(maxY - 1.5) > 1e-4)
            throw new AssertionError("straight limbs don't match the vanilla boxes");
        // uv range: arms 40..56 x 16..32, legs 0..16 x 16..32 (texels / 64)
        double uMin = 1, uMax = 0, vMin = 1, vMax = 0;
        for (float[] v : c.v) { uMin = Math.min(uMin, v[3]); uMax = Math.max(uMax, v[3]); vMin = Math.min(vMin, v[4]); vMax = Math.max(vMax, v[4]); }
        System.out.printf("uv u %.4f..%.4f v %.4f..%.4f (expect u 0..0.875, v 0.25..0.5)%n", uMin, uMax, vMin, vMax);
        if (Math.abs(uMin) > 1e-6 || Math.abs(uMax - 56 / 64.0) > 1e-6 || Math.abs(vMin - 0.25) > 1e-6 || Math.abs(vMax - 0.5) > 1e-6)
            throw new AssertionError("uv layout differs from vanilla");
    }

    @Test
    void limbFacesWindOutwardAndCapsKeepTheirNormalsAsTheBodyMoves() {
        int[] proximal = {Skeleton.R_UARM, Skeleton.L_UARM, Skeleton.R_THIGH, Skeleton.L_THIGH};
        int[] distal = {Skeleton.R_LARM, Skeleton.L_LARM, Skeleton.R_SHIN, Skeleton.L_SHIN};
        for (int frame = 0; frame < 12; frame++) {
            PoseSource base = rest(frame == 0 ? 0 : Math.PI / 3);
            Quaternionf rotation = new Quaternionf().rotationXYZ(0.19f * frame, -0.07f * frame, 0.11f * frame);
            PoseSource pose = (part, td, t, q) -> {
                base.lerpPart(part, td, t, q);
                Vector3f position = rotation.transform(new Vector3f((float) t[0], (float) t[1], (float) t[2]));
                t[0] = 1203.31 + position.x;
                t[1] = 63.77 + position.y;
                t[2] = -803.28 + position.z;
                q.premul(rotation);
            };
            Capture capture = new Capture();
            LimbMesh.draw(pose, 0, 1203.31, 63.77, -803.28, new MatrixStack(), capture, 0, 0);
            int verticesPerLimb = capture.v.size() / proximal.length;
            for (int limb = 0; limb < proximal.length; limb++) {
                for (int cap = 0; cap < 2; cap++) {
                    Quaternionf segment = new Quaternionf();
                    pose.lerpPart(cap == 0 ? proximal[limb] : distal[limb], 0, new double[3], segment);
                    Vector3f outward = segment.transform(new Vector3f(0, cap == 0 ? 1 : -1, 0));
                    int start = limb * verticesPerLimb + cap * 4;
                    for (float[] vertex : capture.v.subList(start, start + 4)) {
                        if (outward.dot(vertex[5], vertex[6], vertex[7]) < 0.999f) {
                            throw new AssertionError("flipped limb cap normal at limb " + limb + ", cap " + cap + ", frame " + frame);
                        }
                    }
                }
            }
            // In the straight pose, all skin quads must face out for back-face culling.
            if (frame != 0) continue;
            for (int i = 0; i < capture.v.size(); i += 4) {
                float[] a = capture.v.get(i), b = capture.v.get(i + 1), c = capture.v.get(i + 2);
                Vector3f ab = new Vector3f(b[0] - a[0], b[1] - a[1], b[2] - a[2]);
                Vector3f ac = new Vector3f(c[0] - a[0], c[1] - a[1], c[2] - a[2]);
                if (ab.cross(ac).normalize().dot(a[5], a[6], a[7]) < 0.999f) {
                    throw new AssertionError("inward face winding at quad " + i / 4);
                }
            }
        }
    }

    @Test
    void bentKneeSquashesInsideStretchesOutside() {
        PoseSource bent = rest(Math.PI / 2);
        // right leg (limb 2): the knee bends backward, so the front edge (model z -2) is the outside of
        // the bend and the back edge (model z +2) the inside. Walk each edge from hip (y 12) to sole (y 24).
        double front = edge(bent, -2), back = edge(bent, 2), straightFront = edge(rest(0), -2);
        double maxGap = 0;
        for (double y = 12; y < 24; y += 0.25) {
            double[] a = LimbMesh.skinPoint(bent, 2, -1.9, y, -2), b = LimbMesh.skinPoint(bent, 2, -1.9, y + 0.25, -2);
            maxGap = Math.max(maxGap, M.len(M.sub(a, b)));
        }
        System.out.printf("knee bent 90 deg: outside (front) edge %.3f, inside (back) edge %.3f, straight %.3f, biggest step along the outside %.3f%n",
                front, back, straightFront, maxGap);
        if (!(front > straightFront + 0.02 && back < straightFront - 0.02)) throw new AssertionError("no stretch outside / squash inside");
        if (maxGap > 0.05) throw new AssertionError("the surface tears at the joint");
    }

    @Test
    void armorFoldsOverBothElbowsAndKneesWithVanillaUvs() {
        for (boolean arms : new boolean[]{true, false}) {
            for (boolean inner : new boolean[]{true, false}) {
                Capture straight = drawArmor(rest(0), arms, inner);
                Capture bent = drawArmor(rest(Math.PI / 2), arms, inner);
                double[] flat = armorEdges(straight.v);
                double[] curved = armorEdges(bent.v);
                if (curved[0] < flat[0] + 0.025 || curved[1] > flat[1] - 0.025) {
                    throw new AssertionError("armor shell did not stretch and squeeze around the joint");
                }
                for (float[] vertex : bent.v) {
                    if (vertex[4] < 0.5f || vertex[4] > 1 || vertex[8] != 0.35f || vertex[9] != 0.65f || vertex[10] != 0.85f) {
                        throw new AssertionError("armor mesh has incorrect 64x32 UVs or tint");
                    }
                }
                System.out.printf("armor %s %s: outer edge %.3f -> %.3f, inner edge %.3f -> %.3f%n",
                        arms ? "arms" : "legs", inner ? "inner layer" : "outer layer", flat[0], curved[0], flat[1], curved[1]);
            }
        }
    }

    private static Capture drawArmor(PoseSource pose, boolean arms, boolean inner) {
        Capture capture = new Capture();
        LimbMesh.drawArmor(pose, 0, 0, 0, 0, new MatrixStack(), capture, 0, 0,
                arms, inner, 0.35f, 0.65f, 0.85f);
        return capture;
    }

    private static double[] armorEdges(List<float[]> vertices) {
        // The first limb starts with two caps, then the rings along its first side.
        int rings = (vertices.size() / 8 - 2) / 4;
        double[] lengths = new double[2];
        for (int i = 0; i < rings; i++) {
            int k = 8 + i * 4;
            lengths[0] += distance(vertices.get(k), vertices.get(k + 3));
            lengths[1] += distance(vertices.get(k + 1), vertices.get(k + 2));
            if (i > 0 && (distance(vertices.get(k), vertices.get(k - 1)) > 1e-5
                    || distance(vertices.get(k + 1), vertices.get(k - 2)) > 1e-5)) {
                throw new AssertionError("the shell split between adjacent rings");
            }
        }
        return lengths;
    }

    private static double distance(float[] a, float[] b) {
        return M.len(new double[]{a[0] - b[0], a[1] - b[1], a[2] - b[2]});
    }

    @Test
    void heldItemFollowsBentForearmInBothHands() {
        PoseSource pose = rest(Math.PI / 2);
        for (boolean left : new boolean[]{true, false}) {
            MatrixStack matrices = new MatrixStack();
            double offset = 0.125;
            EquipmentRenderer.placeHeldItem(pose, left, 0, offset, 0, 0, matrices);
            double[] t = new double[3];
            Quaternionf q = new Quaternionf();
            pose.lerpPart(left ? Skeleton.L_LARM : Skeleton.R_LARM, 0, t, q);
            Vector3f grip = new Vector3f((left ? -6f : 6f) / 16, -12f / 16, -2f / 16);
            q.transform(grip);
            grip.add((float) (t[0] - offset), (float) t[1], (float) t[2]);
            var actual = matrices.peek().getPositionMatrix().transformPosition(new Vector3f());
            if (actual.distance(grip) > 1e-5) throw new AssertionError("item grip left the forearm: " + actual);
            Vector3f itemUp = matrices.peek().getPositionMatrix().transformDirection(new Vector3f(0, 1, 0));
            Vector3f wristUp = q.transform(new Vector3f(0, 0, -1));
            if (itemUp.distance(wristUp) > 1e-5) throw new AssertionError("item orientation did not follow the physical wrist");
        }
    }

    static double edge(PoseSource pose, double z) {
        double len = 0;
        double[] prev = LimbMesh.skinPoint(pose, 2, -1.9, 12, z);
        for (double y = 12.25; y <= 24 + 1e-9; y += 0.25) {
            double[] p = LimbMesh.skinPoint(pose, 2, -1.9, y, z);
            len += M.len(M.sub(p, prev));
            prev = p;
        }
        return len;
    }

    /** Length of the polyline through the leg's front-most or back-most vertices, ordered by original slice. */
    static double pathLength(List<float[]> verts, boolean front) {
        // vertices are emitted as quads in order; take the extreme z vertex of each quad's top/bottom pairs
        List<double[]> pts = new ArrayList<>();
        for (int i = 0; i + 3 < verts.size(); i += 4) {
            float[] a = verts.get(i), d = verts.get(i + 3);
            // keep quads lying on the front (z max) or back (z min) of the straight leg: their normals point there
            float nz = a[7];
            if (front ? a[7] > 0.5 : a[7] < -0.5) { pts.add(new double[]{a[0], a[1], a[2]}); pts.add(new double[]{d[0], d[1], d[2]}); }
        }
        if (pts.isEmpty()) return 0;
        pts.sort((p, q) -> Double.compare(q[1], p[1]));
        double len = 0;
        for (int i = 1; i < pts.size(); i++) len += Math.sqrt(Math.pow(pts.get(i)[0] - pts.get(i - 1)[0], 2) + Math.pow(pts.get(i)[1] - pts.get(i - 1)[1], 2) + Math.pow(pts.get(i)[2] - pts.get(i - 1)[2], 2));
        return len;
    }
}
