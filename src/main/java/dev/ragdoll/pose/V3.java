package dev.ragdoll.pose;

/**
 * An immutable 3D vector for the loader-independent physics core (the same maths as Minecraft's
 * Vec3d / Vec3, so the core compiles unchanged on Fabric and Forge).
 */
public final class V3 {
    public static final V3 ZERO = new V3(0, 0, 0);

    public final double x, y, z;

    public V3(double x, double y, double z) {
        this.x = x;
        this.y = y;
        this.z = z;
    }

    public static V3 of(double[] v) { return new V3(v[0], v[1], v[2]); }

    public double[] xyz() { return new double[]{x, y, z}; }

    public V3 add(V3 o) { return new V3(x + o.x, y + o.y, z + o.z); }
    public V3 add(double dx, double dy, double dz) { return new V3(x + dx, y + dy, z + dz); }
    public V3 subtract(V3 o) { return new V3(x - o.x, y - o.y, z - o.z); }
    public V3 multiply(double s) { return new V3(x * s, y * s, z * s); }
    public V3 multiply(double sx, double sy, double sz) { return new V3(x * sx, y * sy, z * sz); }
    public V3 negate() { return new V3(-x, -y, -z); }
    public V3 lerp(V3 to, double t) { return new V3(x + (to.x - x) * t, y + (to.y - y) * t, z + (to.z - z) * t); }

    public double dotProduct(V3 o) { return x * o.x + y * o.y + z * o.z; }

    public V3 crossProduct(V3 o) {
        return new V3(y * o.z - z * o.y, z * o.x - x * o.z, x * o.y - y * o.x);
    }

    public double lengthSquared() { return x * x + y * y + z * z; }
    public double length() { return Math.sqrt(lengthSquared()); }
    public double horizontalLengthSquared() { return x * x + z * z; }
    public double horizontalLength() { return Math.sqrt(horizontalLengthSquared()); }

    public double squaredDistanceTo(V3 o) {
        double dx = o.x - x, dy = o.y - y, dz = o.z - z;
        return dx * dx + dy * dy + dz * dz;
    }

    /** As Minecraft's: zero below a length of 1e-4. */
    public V3 normalize() {
        double l = length();
        return l < 1.0E-4 ? ZERO : new V3(x / l, y / l, z / l);
    }

    @Override
    public String toString() { return "(" + x + ", " + y + ", " + z + ")"; }
}
