package dev.ragdoll.physics;

/**
 * Static description of a generic 10 segment humanoid matching the vanilla biped proportions
 * (head, torso, upper/lower arms, thighs, shins). Each vanilla 12px limb is split in half at
 * the elbow / knee.
 *
 * Coordinate spaces:
 *  - "model px": vanilla model space, 1/16 block units, +Y is DOWN, -Z is the FRONT (face).
 *  - "L space":  model space in blocks with the renderer flip applied, L = (-mx/16, -my/16, mz/16).
 *                +Y is up. A part drawn with world transform (R, t) in L space renders exactly.
 *
 * Every part is a rigid box simulated by its 8 corner particles; corner c = i + 2j + 4k picks
 * min/max on the L-space x/y/z axes.
 */
public final class Skeleton {
    private Skeleton() {}

    public static final int HEAD = 0, BODY = 1,
            R_UARM = 2, R_LARM = 3, L_UARM = 4, L_LARM = 5,
            R_THIGH = 6, R_SHIN = 7, L_THIGH = 8, L_SHIN = 9;
    public static final int PARTS = 10, CORNERS = 8, PARTICLES = PARTS * CORNERS;

    /** Part boxes in model px (absolute). */
    public static final double[][] BOX_MIN = {
            {-4, -8, -4}, {-4, 0, -2},
            {-8, 0, -2}, {-8, 6, -2}, {4, 0, -2}, {4, 6, -2},
            {-3.9, 12, -2}, {-3.9, 18, -2}, {-0.1, 12, -2}, {-0.1, 18, -2},
    };
    public static final double[][] BOX_MAX = {
            {4, 0, 4}, {4, 12, 2},
            {-4, 6, 2}, {-4, 12, 2}, {8, 6, 2}, {8, 12, 2},
            {0.1, 18, 2}, {0.1, 24, 2}, {3.9, 18, 2}, {3.9, 24, 2},
    };

    /** Masses (arbitrary units, total ~74) roughly following human segment fractions. */
    public static final double[] MASS = {6, 30, 3, 2, 3, 2, 9, 5, 9, 5};

    /** Vanilla ModelPart pivot used to draw each part (both halves of a limb share it). */
    public static final double[][] PIVOT = {
            {0, 0, 0}, {0, 0, 0},
            {-5, 2, 0}, {-5, 2, 0}, {5, 2, 0}, {5, 2, 0},
            {-1.9, 12, 0}, {-1.9, 12, 0}, {1.9, 12, 0}, {1.9, 12, 0},
    };

    /** Parent of each part in the kinematic tree (-1 = root). */
    public static final int[] PARENT = {BODY, -1, BODY, R_UARM, BODY, L_UARM, BODY, R_THIGH, BODY, L_THIGH};

    /** Joint centre (model px) between a part and its parent; used for motors and posing. */
    public static final double[][] JOINT_CENTER = {
            {0, 0, 0}, null,
            {-5, 2, 0}, {-6, 6, 0}, {5, 2, 0}, {6, 6, 0},
            {-1.9, 12, 0}, {-1.9, 18, 0}, {1.9, 12, 0}, {1.9, 18, 0},
    };

    /**
     * Point constraints {child, parent, x, y, z} in model px. Ball joints use one point; hinges
     * (elbows, knees) use two points on the hinge axis (model x), which removes the other two
     * rotational degrees of freedom exactly.
     */
    static final double[][] JOINT_DEFS = {
            {HEAD, BODY, 0, 0, 0},
            {R_UARM, BODY, -5, 2, 0},
            {L_UARM, BODY, 5, 2, 0},
            {R_LARM, R_UARM, -7.5, 6, 0}, {R_LARM, R_UARM, -4.5, 6, 0},
            {L_LARM, L_UARM, 4.5, 6, 0}, {L_LARM, L_UARM, 7.5, 6, 0},
            {R_THIGH, BODY, -1.9, 12, 0},
            {L_THIGH, BODY, 1.9, 12, 0},
            {R_SHIN, R_THIGH, -3.4, 18, 0}, {R_SHIN, R_THIGH, -0.4, 18, 0},
            {L_SHIN, L_THIGH, 0.4, 18, 0}, {L_SHIN, L_THIGH, 3.4, 18, 0},
    };

    /**
     * Angle limits as distance bounds between points on two parts:
     * {partA, ax, ay, az, partB, bx, by, bz, minPx, maxPx} (max < 0 = none).
     */
    static final double[][] LIMIT_DEFS = {
            // neck: bend <= ~60 deg, face stays roughly forward
            {HEAD, 0, -8, 0, BODY, 0, 12, 0, 17.4, -1},
            {HEAD, 0, -4, -4, BODY, 0, 6, -2, 0, 11.3},
            // hands and elbows stay out of the torso
            {R_LARM, -6, 12, 0, BODY, 0, 6, 0, 5.5, -1},
            {L_LARM, 6, 12, 0, BODY, 0, 6, 0, 5.5, -1},
            {R_UARM, -6, 6, 0, BODY, 0, 6, 0, 5.0, -1},
            {L_UARM, 6, 6, 0, BODY, 0, 6, 0, 5.0, -1},
            // elbows: forearm folds forward only, up to ~145 deg
            {R_LARM, -6, 12, 0, R_UARM, -6, 6, 6, 8.3, -1},
            {L_LARM, 6, 12, 0, L_UARM, 6, 6, 6, 8.3, -1},
            {R_LARM, -6, 12, 0, R_UARM, -6, 0, 0, 3.6, -1},
            {L_LARM, 6, 12, 0, L_UARM, 6, 0, 0, 3.6, -1},
            // knees: shin folds backward only, up to ~140 deg
            {R_SHIN, -1.9, 24, 0, R_THIGH, -1.9, 18, -6, 8.3, -1},
            {L_SHIN, 1.9, 24, 0, L_THIGH, 1.9, 18, -6, 8.3, -1},
            {R_SHIN, -1.9, 24, 0, R_THIGH, -1.9, 12, 0, 4.1, -1},
            {L_SHIN, 1.9, 24, 0, L_THIGH, 1.9, 12, 0, 4.1, -1},
            // hips: flexion <= ~120 deg, extension <= ~30 deg
            {R_THIGH, -1.9, 18, 0, BODY, 0, 0, 0, 10.5, -1},
            {L_THIGH, 1.9, 18, 0, BODY, 0, 0, 0, 10.5, -1},
            {R_THIGH, -1.9, 18, 0, BODY, 0, 6, 4, 11.4, -1},
            {L_THIGH, 1.9, 18, 0, BODY, 0, 6, 4, 11.4, -1},
            // knees and feet don't pass through each other
            {R_THIGH, -1.9, 18, 0, L_THIGH, 1.9, 18, 0, 3.0, -1},
            {R_SHIN, -1.9, 24, 0, L_SHIN, 1.9, 24, 0, 3.0, -1},
    };

    /**
     * Rest pose: pitch (rad, model space, + = limb swings backward) of each part relative to
     * its parent. Arms hang relaxed with a slight elbow bend, knees slightly bent.
     */
    public static final double[] REST_PITCH = {0, 0, -0.10, -0.30, -0.10, -0.30, -0.15, 0.30, -0.15, 0.30};
    /** Small outward roll of the upper arms so they hang beside the body (rad, model z axis). */
    public static final double[] REST_ROLL = {0, 0, 0.08, 0, -0.08, 0, 0, 0, 0, 0};

    /** FK order: parents before children. */
    public static final int[] ORDER = {BODY, HEAD, R_UARM, R_LARM, L_UARM, L_LARM, R_THIGH, R_SHIN, L_THIGH, L_SHIN};

    /** L-space box bounds per part, blocks. */
    public static final double[][] LMIN = new double[PARTS][3];
    public static final double[][] LMAX = new double[PARTS][3];
    /** Bind (rest, unrotated) corner positions in L space: [part][corner][xyz]. */
    public static final double[][][] BIND = new double[PARTS][CORNERS][3];
    public static final double[][] BIND_CENTER = new double[PARTS][3];

    static {
        for (int p = 0; p < PARTS; p++) {
            LMIN[p][0] = -BOX_MAX[p][0] / 16.0;
            LMAX[p][0] = -BOX_MIN[p][0] / 16.0;
            LMIN[p][1] = -BOX_MAX[p][1] / 16.0;
            LMAX[p][1] = -BOX_MIN[p][1] / 16.0;
            LMIN[p][2] = BOX_MIN[p][2] / 16.0;
            LMAX[p][2] = BOX_MAX[p][2] / 16.0;
            for (int c = 0; c < CORNERS; c++) {
                for (int a = 0; a < 3; a++) {
                    double v = ((c >> a) & 1) == 0 ? LMIN[p][a] : LMAX[p][a];
                    BIND[p][c][a] = v;
                    BIND_CENTER[p][a] += v / CORNERS;
                }
            }
        }
    }

    public static boolean isLeg(int p) {
        return p >= R_THIGH;
    }

    public static double[] modelToL(double mx, double my, double mz) {
        return new double[]{-mx / 16.0, -my / 16.0, mz / 16.0};
    }

    /** Corner of a part in model px (absolute, unrotated). */
    public static double[] cornerModel(int p, int c) {
        return new double[]{
                (c & 1) == 0 ? BOX_MAX[p][0] : BOX_MIN[p][0],
                ((c >> 1) & 1) == 0 ? BOX_MAX[p][1] : BOX_MIN[p][1],
                ((c >> 2) & 1) == 0 ? BOX_MIN[p][2] : BOX_MAX[p][2],
        };
    }

    /** Trilinear weights of an L-space point w.r.t. a part's 8 bind corners (may extrapolate). */
    public static double[] weights(int p, double[] l) {
        double[] u = new double[3];
        for (int a = 0; a < 3; a++) u[a] = (l[a] - LMIN[p][a]) / (LMAX[p][a] - LMIN[p][a]);
        double[] w = new double[CORNERS];
        for (int c = 0; c < CORNERS; c++) {
            double v = 1;
            for (int a = 0; a < 3; a++) v *= ((c >> a) & 1) == 0 ? 1 - u[a] : u[a];
            w[c] = v;
        }
        return w;
    }

    public static double[] weightsModel(int p, double mx, double my, double mz) {
        return weights(p, modelToL(mx, my, mz));
    }
}
