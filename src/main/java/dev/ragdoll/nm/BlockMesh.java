package dev.ragdoll.nm;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Turns Minecraft block collision boxes into an outward-wound triangle mesh (the level geometry
 * Delirium balances on). Faces between two full blocks are dropped and the tops of full blocks at
 * one height are merged into big rectangles, so the feet don't stand on seams.
 */
public final class BlockMesh {
    private BlockMesh() {}

    public static final class Mesh {
        public final List<double[]> verts = new ArrayList<>();
        public final List<int[]> tris = new ArrayList<>();

        /** Quad p, p+u, p+u+v, p+v; its normal is u x v (point it out of the solid). */
        void quad(double[] p, double[] u, double[] v) {
            int i = verts.size();
            verts.add(p);
            verts.add(new double[]{p[0] + u[0], p[1] + u[1], p[2] + u[2]});
            verts.add(new double[]{p[0] + u[0] + v[0], p[1] + u[1] + v[1], p[2] + u[2] + v[2]});
            verts.add(new double[]{p[0] + v[0], p[1] + v[1], p[2] + v[2]});
            tris.add(new int[]{i, i + 1, i + 2});
            tris.add(new int[]{i, i + 2, i + 3});
        }
    }

    private static boolean isFullCube(double[] b) {
        return b[3] - b[0] > 0.999 && b[4] - b[1] > 0.999 && b[5] - b[2] > 0.999
                && Math.abs(b[0] - Math.rint(b[0])) < 1e-6 && Math.abs(b[1] - Math.rint(b[1])) < 1e-6 && Math.abs(b[2] - Math.rint(b[2])) < 1e-6
                && b[3] - b[0] < 1.001 && b[4] - b[1] < 1.001 && b[5] - b[2] < 1.001;
    }

    private static long key(int x, int y, int z) {
        return ((long) (x & 0x1FFFFF) << 42) | ((long) (y & 0x1FFFFF) << 21) | (z & 0x1FFFFF);
    }

    /** Builds the mesh in Minecraft coordinates (Y up). */
    public static Mesh build(List<double[]> boxes) {
        Mesh m = new Mesh();
        Set<Long> full = new HashSet<>();
        List<int[]> cubes = new ArrayList<>();
        for (double[] b : boxes) {
            if (isFullCube(b)) {
                int x = (int) Math.rint(b[0]), y = (int) Math.rint(b[1]), z = (int) Math.rint(b[2]);
                if (full.add(key(x, y, z))) cubes.add(new int[]{x, y, z});
            } else {
                box(m, b);
            }
        }
        // full cubes: side and bottom faces where the neighbour isn't a full cube
        Set<Long> tops = new HashSet<>();
        for (int[] c : cubes) {
            int x = c[0], y = c[1], z = c[2];
            if (!full.contains(key(x, y + 1, z))) tops.add(key(x, y, z));
            if (!full.contains(key(x, y - 1, z))) m.quad(new double[]{x, y, z}, new double[]{1, 0, 0}, new double[]{0, 0, 1});
            if (!full.contains(key(x + 1, y, z))) m.quad(new double[]{x + 1, y, z}, new double[]{0, 1, 0}, new double[]{0, 0, 1});
            if (!full.contains(key(x - 1, y, z))) m.quad(new double[]{x, y, z}, new double[]{0, 0, 1}, new double[]{0, 1, 0});
            if (!full.contains(key(x, y, z + 1))) m.quad(new double[]{x, y, z + 1}, new double[]{1, 0, 0}, new double[]{0, 1, 0});
            if (!full.contains(key(x, y, z - 1))) m.quad(new double[]{x, y, z}, new double[]{0, 1, 0}, new double[]{1, 0, 0});
        }
        // full cube tops: greedy rectangles per height
        Set<Long> used = new HashSet<>();
        for (int[] c : cubes) {
            int x = c[0], y = c[1], z = c[2];
            long k = key(x, y, z);
            if (!tops.contains(k) || used.contains(k)) continue;
            int w = 1;
            while (tops.contains(key(x + w, y, z)) && !used.contains(key(x + w, y, z))) w++;
            int d = 1;
            outer:
            while (true) {
                for (int i = 0; i < w; i++) {
                    long kk = key(x + i, y, z + d);
                    if (!tops.contains(kk) || used.contains(kk)) break outer;
                }
                d++;
            }
            for (int i = 0; i < w; i++) for (int j = 0; j < d; j++) used.add(key(x + i, y, z + j));
            m.quad(new double[]{x, y + 1, z}, new double[]{0, 0, d}, new double[]{w, 0, 0});
        }
        return m;
    }

    /** All six faces of a partial block (slab, stair step, fence...). */
    private static void box(Mesh m, double[] b) {
        double x0 = b[0], y0 = b[1], z0 = b[2], dx = b[3] - b[0], dy = b[4] - b[1], dz = b[5] - b[2];
        if (dx < 1e-4 || dy < 1e-4 || dz < 1e-4) return;
        m.quad(new double[]{x0, y0 + dy, z0}, new double[]{0, 0, dz}, new double[]{dx, 0, 0});   // +Y
        m.quad(new double[]{x0, y0, z0}, new double[]{dx, 0, 0}, new double[]{0, 0, dz});        // -Y
        m.quad(new double[]{x0 + dx, y0, z0}, new double[]{0, dy, 0}, new double[]{0, 0, dz});   // +X
        m.quad(new double[]{x0, y0, z0}, new double[]{0, 0, dz}, new double[]{0, dy, 0});        // -X
        m.quad(new double[]{x0, y0, z0 + dz}, new double[]{dx, 0, 0}, new double[]{0, dy, 0});   // +Z
        m.quad(new double[]{x0, y0, z0}, new double[]{0, dy, 0}, new double[]{dx, 0, 0});        // -Z
    }
}
