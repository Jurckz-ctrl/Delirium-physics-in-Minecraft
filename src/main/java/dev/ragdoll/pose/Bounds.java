package dev.ragdoll.pose;

/** An axis aligned box for the physics core (Minecraft's Box / AABB maths, loader-independent). */
public final class Bounds {
    public final double minX, minY, minZ, maxX, maxY, maxZ;

    public Bounds(double x1, double y1, double z1, double x2, double y2, double z2) {
        minX = Math.min(x1, x2);
        minY = Math.min(y1, y2);
        minZ = Math.min(z1, z2);
        maxX = Math.max(x1, x2);
        maxY = Math.max(y1, y2);
        maxZ = Math.max(z1, z2);
    }

    public Bounds(V3 a, V3 b) { this(a.x, a.y, a.z, b.x, b.y, b.z); }

    public Bounds union(Bounds other) {
        return new Bounds(Math.min(minX, other.minX), Math.min(minY, other.minY), Math.min(minZ, other.minZ),
                Math.max(maxX, other.maxX), Math.max(maxY, other.maxY), Math.max(maxZ, other.maxZ));
    }

    public Bounds expand(double d) { return new Bounds(minX - d, minY - d, minZ - d, maxX + d, maxY + d, maxZ + d); }

    /** Grows towards `d` on each axis (Minecraft's stretch / expandTowards). */
    public Bounds stretch(V3 d) {
        double x0 = minX, y0 = minY, z0 = minZ, x1 = maxX, y1 = maxY, z1 = maxZ;
        if (d.x < 0) x0 += d.x; else if (d.x > 0) x1 += d.x;
        if (d.y < 0) y0 += d.y; else if (d.y > 0) y1 += d.y;
        if (d.z < 0) z0 += d.z; else if (d.z > 0) z1 += d.z;
        return new Bounds(x0, y0, z0, x1, y1, z1);
    }

    public boolean intersects(Bounds o) {
        return minX < o.maxX && maxX > o.minX && minY < o.maxY && maxY > o.minY && minZ < o.maxZ && maxZ > o.minZ;
    }
}
