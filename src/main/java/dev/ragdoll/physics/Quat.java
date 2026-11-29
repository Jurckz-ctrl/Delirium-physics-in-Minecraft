package dev.ragdoll.physics;

/** Minimal quaternion helpers, quaternions are {x, y, z, w}; matrices are row-major 3x3. */
public final class Quat {
    private Quat() {}

    public static double[] toMatrix(double[] q) {
        double x = q[0], y = q[1], z = q[2], w = q[3];
        return new double[]{
                1 - 2 * (y * y + z * z), 2 * (x * y - z * w), 2 * (x * z + y * w),
                2 * (x * y + z * w), 1 - 2 * (x * x + z * z), 2 * (y * z - x * w),
                2 * (x * z - y * w), 2 * (y * z + x * w), 1 - 2 * (x * x + y * y),
        };
    }

    /** r = a * b */
    public static double[] mul(double[] a, double[] b) {
        return new double[]{
                a[3] * b[0] + a[0] * b[3] + a[1] * b[2] - a[2] * b[1],
                a[3] * b[1] - a[0] * b[2] + a[1] * b[3] + a[2] * b[0],
                a[3] * b[2] + a[0] * b[1] - a[1] * b[0] + a[2] * b[3],
                a[3] * b[3] - a[0] * b[0] - a[1] * b[1] - a[2] * b[2],
        };
    }

    public static void normalize(double[] q) {
        double n = Math.sqrt(q[0] * q[0] + q[1] * q[1] + q[2] * q[2] + q[3] * q[3]);
        if (n < 1e-12) { q[0] = q[1] = q[2] = 0; q[3] = 1; return; }
        for (int i = 0; i < 4; i++) q[i] /= n;
    }

    /**
     * Finds the rotation closest to A (polar decomposition) by the iterative method of
     * Mueller, Bender, Chentanez, Macklin 2016. q is used as warm start and updated in place.
     */
    public static void extractRotation(double[] A, double[] q, int maxIter) {
        for (int iter = 0; iter < maxIter; iter++) {
            double[] R = toMatrix(q);
            double ox = 0, oy = 0, oz = 0, dot = 0;
            for (int i = 0; i < 3; i++) {
                double rx = R[i], ry = R[3 + i], rz = R[6 + i];   // column i of R
                double ax = A[i], ay = A[3 + i], az = A[6 + i];   // column i of A
                ox += ry * az - rz * ay;
                oy += rz * ax - rx * az;
                oz += rx * ay - ry * ax;
                dot += rx * ax + ry * ay + rz * az;
            }
            double inv = 1.0 / (Math.abs(dot) + 1e-9);
            ox *= inv; oy *= inv; oz *= inv;
            double w = Math.sqrt(ox * ox + oy * oy + oz * oz);
            if (w < 1e-9) break;
            double s = Math.sin(w / 2) / w;
            double[] dq = {ox * s, oy * s, oz * s, Math.cos(w / 2)};
            double[] r = mul(dq, q);
            normalize(r);
            System.arraycopy(r, 0, q, 0, 4);
        }
    }
}
