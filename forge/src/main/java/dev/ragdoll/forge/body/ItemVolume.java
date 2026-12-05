package dev.ragdoll.forge.body;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3d;
import org.joml.Quaternionfc;
import org.joml.Vector3d;

/** Broad bounds, exact SAT overlap test, and visual-side ray preview. */
final class ItemVolume {
    private ItemVolume() {}

    static AABB bounds(ItemPhysics.Shape shape, Vec3 center, Quaternionfc rotation) {
        var x = rotation.transform(new Vector3d(shape.x(), 0, 0));
        var y = rotation.transform(new Vector3d(0, shape.y(), 0));
        var z = rotation.transform(new Vector3d(0, 0, shape.z()));
        return AABB.ofSize(center, Math.abs(x.x) + Math.abs(y.x) + Math.abs(z.x),
                Math.abs(x.y) + Math.abs(y.y) + Math.abs(z.y), Math.abs(x.z) + Math.abs(y.z) + Math.abs(z.z));
    }

    static boolean intersects(ItemPhysics.Shape shape, Vec3 center, Quaternionfc rotation, AABB worldBox) {
        if (!bounds(shape, center, rotation).intersects(worldBox)) return false;
        Matrix3d basis = new Matrix3d().set(rotation);
        Vector3d ax = basis.getColumn(0, new Vector3d());
        Vector3d ay = basis.getColumn(1, new Vector3d());
        Vector3d az = basis.getColumn(2, new Vector3d());
        Vector3d boxCenter = new Vector3d(
                (worldBox.minX + worldBox.maxX) * .5,
                (worldBox.minY + worldBox.maxY) * .5,
                (worldBox.minZ + worldBox.maxZ) * .5);
        Vector3d boxHalf = new Vector3d(worldBox.getXsize() * .5, worldBox.getYsize() * .5, worldBox.getZsize() * .5);
        for (var part : shape.parts()) {
            Vector3d localOffset = new Vector3d(part.x() * shape.x(), part.y() * shape.y(), part.z() * shape.z());
            rotation.transform(localOffset);
            Vector3d partCenter = new Vector3d(center.x + localOffset.x, center.y + localOffset.y, center.z + localOffset.z);
            Vector3d partHalf = new Vector3d(
                    part.width() * shape.x() * .5,
                    part.length() * shape.y() * .5,
                    part.depth() * shape.z() * .5);
            if (obbIntersectsAabb(partCenter, ax, ay, az, partHalf, boxCenter, boxHalf)) return true;
        }
        return false;
    }

    private static boolean obbIntersectsAabb(Vector3d cA, Vector3d ax, Vector3d ay, Vector3d az, Vector3d hA,
                                             Vector3d cB, Vector3d hB) {
        Vector3d d = new Vector3d(cB).sub(cA);
        double[][] r = {
                {ax.x, ay.x, az.x},
                {ax.y, ay.y, az.y},
                {ax.z, ay.z, az.z}
        };
        double[][] absR = new double[3][3];
        for (int i = 0; i < 3; i++) {
            for (int j = 0; j < 3; j++) absR[i][j] = Math.abs(r[i][j]) + 1e-9;
        }
        double[] tB = {d.x, d.y, d.z};
        double[] eB = {hB.x, hB.y, hB.z};
        double[] eA = {hA.x, hA.y, hA.z};
        for (int i = 0; i < 3; i++) {
            double ra = eA[0] * absR[i][0] + eA[1] * absR[i][1] + eA[2] * absR[i][2];
            if (Math.abs(tB[i]) > ra + eB[i]) return false;
        }
        double[] tA = {d.dot(ax), d.dot(ay), d.dot(az)};
        for (int j = 0; j < 3; j++) {
            double rb = eB[0] * absR[0][j] + eB[1] * absR[1][j] + eB[2] * absR[2][j];
            if (Math.abs(tA[j]) > eA[j] + rb) return false;
        }
        for (int i = 0; i < 3; i++) {
            for (int j = 0; j < 3; j++) {
                int i1 = (i + 1) % 3, i2 = (i + 2) % 3;
                int j1 = (j + 1) % 3, j2 = (j + 2) % 3;
                double ra = eA[j1] * absR[i][j2] + eA[j2] * absR[i][j1];
                double rb = eB[i1] * absR[i2][j] + eB[i2] * absR[i1][j];
                double dist = Math.abs(tB[i2] * r[i1][j] - tB[i1] * r[i2][j]);
                if (dist > ra + rb) return false;
            }
        }
        return true;
    }

    static double rayTime(ItemPhysics.Shape shape, Vec3 center, Quaternionfc rotation, Vec3 from, Vec3 to) {
        Vec3 start = local(rotation, from.subtract(center));
        Vec3 end = local(rotation, to.subtract(center));
        double travelSquared = start.distanceToSqr(end);
        if (travelSquared < 1e-12) return Double.POSITIVE_INFINITY;
        double first = Double.POSITIVE_INFINITY;
        for (var part : shape.parts()) {
            var bounds = AABB.ofSize(new Vec3(part.x() * shape.x(), part.y() * shape.y(), part.z() * shape.z()),
                    part.width() * shape.x(), part.length() * shape.y(), part.depth() * shape.z());
            if (bounds.contains(start)) return 0;
            var point = bounds.clip(start, end);
            if (point.isPresent()) first = Math.min(first, Math.sqrt(start.distanceToSqr(point.get()) / travelSquared));
        }
        return first;
    }

    private static Vec3 local(Quaternionfc rotation, Vec3 offset) {
        var translated = new org.joml.Vector3f((float) offset.x, (float) offset.y, (float) offset.z);
        rotation.transformInverse(translated);
        return new Vec3(translated.x, translated.y, translated.z);
    }
}
