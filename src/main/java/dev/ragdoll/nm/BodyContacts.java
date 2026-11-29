package dev.ragdoll.nm;

import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Resolve body pairs from one snapshot, before stepping the bodies in their local terrain worlds. */
public final class BodyContacts {
    private static final double SLOP = 0.012;
    static final double LOCAL_IMPULSE_SHARE = 0.72;
    private static final double MAX_PART_SPEED_CHANGE = 5.0;
    private static final int MAX_CONTACTS_PER_PAIR = 6;

    private BodyContacts() {}

    public static void resolve(List<NmBody> bodies) {
        if (bodies.size() < 2) return;
        List<Snapshot> snapshots = new ArrayList<>(bodies.size());
        for (NmBody body : bodies) {
            if (body.acceptsBodyContacts()) snapshots.add(new Snapshot(body));
        }
        snapshots.sort(Comparator.comparingDouble(s -> s.bounds.minX));
        for (int i = 0; i < snapshots.size(); i++) {
            Snapshot a = snapshots.get(i);
            for (int j = i + 1; j < snapshots.size(); j++) {
                Snapshot b = snapshots.get(j);
                if (b.bounds.minX > a.bounds.maxX) break;
                if (a.bounds.intersects(b.bounds)) resolvePair(a, b);
            }
        }
    }

    private static final class Snapshot {
        final NmBody body;
        final Vec3d hips;
        final Box bounds;
        private Part[] parts;

        Snapshot(NmBody body) {
            this.body = body;
            hips = vector(body.hipsMc());
            Vec3d travel = vector(body.motionMc()).multiply(NmBody.DT);
            bounds = new Box(hips, hips).expand(1.35).stretch(travel);
        }

        Part[] parts() {
            if (parts == null) parts = body.contactParts();
            return parts;
        }
    }

    static final class Part {
        final int index;
        final Vec3d center, axis, linear, angular;
        final NmSystem.PartShape shape;
        final Box bounds;

        Part(int index, Vec3d center, Vec3d axis, Vec3d linear, Vec3d angular, NmSystem.PartShape shape) {
            this.index = index;
            this.center = center;
            this.axis = axis;
            this.shape = shape;
            this.linear = linear;
            this.angular = angular;
            double reach = Math.min(0.2, axis.length() * angular.length() * NmBody.DT);
            bounds = new Box(center.subtract(axis), center.add(axis)).expand(shape.radius() + SLOP + reach)
                    .stretch(linear.multiply(NmBody.DT));
        }

        Vec3d velocityAt(Vec3d point) {
            return linear.add(angular.crossProduct(point.subtract(center)));
        }

        double inverseEffectiveMass(Vec3d point, Vec3d direction, double inverseBodyMass) {
            double torque = point.subtract(center).crossProduct(direction).lengthSquared();
            double local = shape.inverseMass() + torque * shape.inverseInertia();
            return MathHelper.lerp(LOCAL_IMPULSE_SHARE, inverseBodyMass, local);
        }
    }

    private record Contact(Part a, Part b, Vec3d pointA, Vec3d pointB, Vec3d impulse) {}

    private static void resolvePair(Snapshot a, Snapshot b) {
        Part[] partsA = a.parts(), partsB = b.parts();
        Vec3d separation = a.hips.subtract(b.hips);
        double inverseMassA = a.body.inverseContactMass(), inverseMassB = b.body.inverseContactMass();
        List<Contact> contacts = new ArrayList<>();
        for (Part left : partsA) {
            for (Part right : partsB) {
                if (!left.bounds.intersects(right.bounds)) continue;
                Contact contact = contact(left, right, separation, inverseMassA, inverseMassB);
                if (contact != null) contacts.add(contact);
            }
        }
        // Many overlapping capsules can describe the same hit. Limit the manifold and give
        // each part at most one impulse per pair so piled bodies do not amplify that hit.
        contacts.sort(Comparator.comparingDouble((Contact c) -> c.impulse.lengthSquared()).reversed());
        if (contacts.isEmpty()) return;
        boolean[] usedA = new boolean[partsA.length], usedB = new boolean[partsB.length];
        int count = 0;
        for (Contact c : contacts) {
            if (usedA[c.a.index] || usedB[c.b.index]) continue;
            usedA[c.a.index] = usedB[c.b.index] = true;
            a.body.applyBodyContact(c.a.index, c.pointA, c.impulse);
            b.body.applyBodyContact(c.b.index, c.pointB, c.impulse.negate());
            if (++count == MAX_CONTACTS_PER_PAIR) break;
        }
    }

    private static Contact contact(Part a, Part b, Vec3d separation, double inverseMassA, double inverseMassB) {
        Closest closest = closestSegments(a.center.subtract(a.axis), a.axis.multiply(2),
                b.center.subtract(b.axis), b.axis.multiply(2));
        Vec3d difference = closest.a.subtract(closest.b);
        double distance = difference.length();
        Vec3d normal = distance > 1e-6 ? difference.multiply(1 / distance) : a.center.subtract(b.center).normalize();
        if (normal.lengthSquared() < 1e-6) normal = separation.normalize();
        if (normal.lengthSquared() < 1e-6) normal = new Vec3d(1, 0, 0);

        Vec3d pointA = closest.a.subtract(normal.multiply(a.shape.radius()));
        Vec3d pointB = closest.b.add(normal.multiply(b.shape.radius()));
        Vec3d relative = a.velocityAt(pointA).subtract(b.velocityAt(pointB));
        double approach = relative.dotProduct(normal);
        double depth = a.shape.radius() + b.shape.radius() - distance;
        // A separated pair can close its gap during this tick. Correct the predicted overlap,
        // or let an already overlapping pair separate with a small, capped bias.
        double targetSpeed = depth < 0 ? depth / NmBody.DT
                : MathHelper.clamp((depth - SLOP) * 0.32 / NmBody.DT, 0, 1.5);
        double correction = targetSpeed - approach;
        if (correction <= 0.04) return null;
        double effectiveMass = a.inverseEffectiveMass(pointA, normal, inverseMassA)
                + b.inverseEffectiveMass(pointB, normal, inverseMassB);
        double limit = MAX_PART_SPEED_CHANGE / (LOCAL_IMPULSE_SHARE * Math.max(a.shape.inverseMass(), b.shape.inverseMass()));
        double magnitude = Math.min(limit, correction / effectiveMass);
        Vec3d impulse = normal.multiply(magnitude);

        Vec3d tangent = relative.subtract(normal.multiply(approach));
        double slip = tangent.length();
        if (slip > 0.04) {
            tangent = tangent.multiply(1 / slip);
            double tangentMass = a.inverseEffectiveMass(pointA, tangent, inverseMassA)
                    + b.inverseEffectiveMass(pointB, tangent, inverseMassB);
            impulse = impulse.subtract(tangent.multiply(Math.min(0.22 * magnitude, slip / tangentMass)));
        }
        return new Contact(a, b, pointA, pointB, impulse);
    }

    private record Closest(Vec3d a, Vec3d b) {}

    /** Closest points on two finite segments, including zero-length capsules such as the feet. */
    private static Closest closestSegments(Vec3d startA, Vec3d deltaA, Vec3d startB, Vec3d deltaB) {
        double lengthA = deltaA.lengthSquared(), lengthB = deltaB.lengthSquared();
        Vec3d diff = startA.subtract(startB);
        double offsetB = deltaB.dotProduct(diff);
        double s = 0, t = 0;
        if (lengthA > 1e-10) {
            double offsetA = deltaA.dotProduct(diff);
            if (lengthB > 1e-10) {
                double cross = deltaA.dotProduct(deltaB);
                double denominator = lengthA * lengthB - cross * cross;
                if (denominator > 1e-10) s = MathHelper.clamp((cross * offsetB - offsetA * lengthB) / denominator, 0, 1);
                t = (cross * s + offsetB) / lengthB;
                if (t < 0 || t > 1) {
                    t = MathHelper.clamp(t, 0, 1);
                    s = MathHelper.clamp((cross * t - offsetA) / lengthA, 0, 1);
                }
            } else {
                s = MathHelper.clamp(-offsetA / lengthA, 0, 1);
            }
        } else if (lengthB > 1e-10) {
            t = MathHelper.clamp(offsetB / lengthB, 0, 1);
        }
        return new Closest(startA.add(deltaA.multiply(s)), startB.add(deltaB.multiply(t)));
    }

    private static Vec3d vector(double[] v) { return new Vec3d(v[0], v[1], v[2]); }
}

