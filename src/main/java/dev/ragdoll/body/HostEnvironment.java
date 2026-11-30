package dev.ragdoll.body;

import dev.ragdoll.mixin.EntityStepAccessor;
import dev.ragdoll.nm.NmBody;
import dev.ragdoll.physics.BipedSize;
import net.minecraft.entity.Entity;
import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.vehicle.AbstractMinecartEntity;
import net.minecraft.entity.vehicle.BoatEntity;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;

import java.util.List;

final class HostEnvironment {
    private HostEnvironment() {}

    record Vehicle(Entity entity, Vec3d center, Vec3d half, Vec3d velocity) {
        double[] mover() {
            // Sweep ahead of the vanilla box, which stops against the mob's wider upright hitbox.
            Vec3d swept = center.add(velocity.multiply(1, 0, 1).normalize()
                    .multiply(Math.min(0.36, velocity.horizontalLength() * 0.05)));
            return new double[]{swept.x, swept.y, swept.z, half.x, half.y, half.z,
                    velocity.x, velocity.y, velocity.z};
        }

        boolean playerDriven() { return entity.getFirstPassenger() instanceof PlayerEntity; }

        boolean approaching(Box mob) {
            Vec3d toward = mob.getCenter().subtract(center).multiply(1, 0, 1);
            if (velocity.horizontalLengthSquared() < 9 || velocity.dotProduct(toward) <= 0) return false;
            Box path = mob.expand(half.x + 0.07, half.y, half.z + 0.07);
            return path.contains(center) || path.raycast(center, center.add(velocity.multiply(0.30))).isPresent();
        }
    }

    static boolean isVehicle(Entity e) {
        return e instanceof BoatEntity || e instanceof AbstractMinecartEntity;
    }

    static Vehicle vehicle(Entity entity) {
        Box box = entity.getBoundingBox();
        Vec3d now = entity.getVelocity();
        Vec3d displacement = entity.getPos().subtract(entity.prevX, entity.prevY, entity.prevZ);
        // Rail travel is capped independently of the cart's reported velocity. It can also lose
        // that velocity entirely in the tick when Minecraft stops it against another entity.
        double moved = displacement.lengthSquared();
        if (moved > 0.0001 && moved <= 1.0) now = displacement;
        return new Vehicle(entity, box.getCenter(), new Vec3d(box.getXLength() / 2, box.getYLength() / 2, box.getZLength() / 2),
                now.multiply(20));
    }

    /** Let the physical root follow a nearby moving box while its push is still being resolved. */
    static boolean movingPlayerContact(List<double[]> players, Box body) {
        Box contactArea = body.expand(0.07);
        for (double[] p : players) {
            double dx = p[6] * 0.05, dz = p[8] * 0.05;
            if (dx * dx + dz * dz < 0.0004) continue;
            Box player = new Box(p[0] - p[3], p[1] - p[4], p[2] - p[5],
                    p[0] + p[3], p[1] + p[4], p[2] + p[5]);
            if (player.stretch(dx, 0, dz).intersects(contactArea)) return true;
        }
        return false;
    }

    static Vehicle threat(ServerWorld world, MobEntity mob) {
        Vehicle closest = null;
        double distance = Double.POSITIVE_INFINITY;
        Box bounds = mob.getBoundingBox();
        for (Entity entity : world.getOtherEntities(mob, bounds.expand(3.5, 0.75, 3.5),
                e -> e.isAlive() && isVehicle(e))) {
            Vehicle candidate = vehicle(entity);
            double d = candidate.center.squaredDistanceTo(bounds.getCenter());
            if (d < distance && candidate.approaching(bounds)) {
                closest = candidate;
                distance = d;
            }
        }
        return closest;
    }

    /** The level-ground case where physics can drive the root position. */
    static boolean walking(MobEntity mob) {
        if (!mob.isOnGround() || mob.isTouchingWater() || mob.isInLava() || mob.isClimbing()
                || mob.isAiDisabled() || mob.getVelocity().y > 0.10) return false;
        Path path = mob.getNavigation().getCurrentPath();
        if (path == null || path.isFinished() || mob.getVelocity().horizontalLengthSquared() < 0.0004) return false;
        return path.getCurrentNode().y == mob.getBlockY();
    }

    static double lowStepHeight(MobEntity mob) {
        return Math.min(mob.getStepHeight(), 0.6) + 1e-5;
    }

    enum Step {
        UP, DOWN, BALANCE_UP, BALANCE_DOWN, LEVEL, BLOCKED;

        boolean rises() { return this == UP || this == BALANCE_UP; }
    }

    static Step stepAhead(ServerWorld world, MobEntity mob, double x, double z) {
        Vec3d toward = new Vec3d(x - mob.getX(), 0, z - mob.getZ());
        double distance = toward.horizontalLength();
        if (!mob.isOnGround() || distance < 0.02) return Step.BLOCKED;
        Vec3d probe = toward.multiply(Math.min(0.8, distance + 0.10) / distance);
        Vec3d moved = ((EntityStepAccessor) mob).activeragdoll$resolveStep(probe.add(0, -0.02, 0));
        double maxStep = lowStepHeight(mob);
        double bodyScale = (mob.isBaby() ? BipedSize.BABY : BipedSize.ADULT).body;
        Vec3d feet = mob.getPos().add(moved);
        if (moved.y > 0.02) {
            return moved.y <= maxStep && moved.horizontalLengthSquared() > 0.0004 && canStandAt(world, mob, feet)
                    ? (NmBody.canBalanceStep(moved.y, bodyScale) ? Step.BALANCE_UP : Step.UP) : Step.BLOCKED;
        }
        if (moved.subtract(probe).horizontalLengthSquared() >= 0.0025) return Step.BLOCKED;
        // Check near the centre so an overlap with the old tread at the back of the hitbox doesn't hide a drop.
        Box centre = new Box(feet.x - 0.05, feet.y, feet.z - 0.05, feet.x + 0.05, feet.y + 0.02, feet.z + 0.05);
        double drop = floorDistance(world, mob, centre, maxStep);
        if (drop >= maxStep) return Step.BLOCKED;
        if (drop <= 0.02) return Step.LEVEL;
        return NmBody.canBalanceStep(-drop, bodyScale) ? Step.BALANCE_DOWN : Step.DOWN;
    }

    static boolean onStairTread(ServerWorld world, MobEntity mob) {
        return world.getBlockState(mob.getBlockPos()).isIn(BlockTags.STAIRS);
    }

    static double treadHeight(ServerWorld world, MobEntity mob, double x, double z) {
        double height = mob.getY(), reach = lowStepHeight(mob);
        Box column = new Box(x - 0.035, height - reach - 0.08, z - 0.035,
                x + 0.035, height + reach + 0.01, z + 0.035);
        double top = Double.NEGATIVE_INFINITY;
        for (var shape : world.getBlockCollisions(mob, column)) {
            for (Box block : shape.getBoundingBoxes()) {
                if (block.maxY <= height + reach && block.maxY >= height - reach - 0.08) {
                    top = Math.max(top, block.maxY);
                }
            }
        }
        return top;
    }

    static boolean safeWalk(ServerWorld world, MobEntity mob, Vec3d feet) {
        Box box = mob.getBoundingBox().offset(feet.subtract(mob.getPos())).contract(0.02);
        return world.isSpaceEmpty(mob, box)
                && solidBetween(world, mob, feet.add(0, 0.05, 0), feet.add(0, -0.30, 0));
    }

    static Vec3d standingSpot(ServerWorld world, MobEntity mob, Vec3d hips) {
        double scale = (mob.isBaby() ? BipedSize.BABY : BipedSize.ADULT).body;
        Box area = new Box(hips.add(-0.45, -0.95 * scale, -0.45), hips.add(0.45, 0.22 * scale, 0.45));
        Vec3d nearest = null;
        double nearestDistance = Double.POSITIVE_INFINITY;
        for (var shape : world.getBlockCollisions(mob, area)) {
            for (Box block : shape.getBoundingBoxes()) {
                if (block.maxY > hips.y + 0.20 * scale) continue;
                double marginX = Math.min(0.10, block.getXLength() / 2);
                double marginZ = Math.min(0.10, block.getZLength() / 2);
                Vec3d spot = new Vec3d(MathHelper.clamp(hips.x, block.minX + marginX, block.maxX - marginX), block.maxY,
                        MathHelper.clamp(hips.z, block.minZ + marginZ, block.maxZ - marginZ));
                double distance = hips.squaredDistanceTo(spot);
                if (distance < nearestDistance && canStandAt(world, mob, spot)) {
                    nearest = spot;
                    nearestDistance = distance;
                }
            }
        }
        return nearest;
    }

    static boolean canStandAt(ServerWorld world, MobEntity mob, Vec3d feet) {
        Box box = mob.getBoundingBox().offset(feet.subtract(mob.getPos()));
        return floorDistance(world, mob, box, 0.08) < 0.08
                && !world.getBlockCollisions(mob, box.contract(0.01)).iterator().hasNext();
    }

    static boolean nearLanding(ServerWorld world, MobEntity mob, Vec3d feet, double depth) {
        Box footprint = mob.getBoundingBox().offset(feet.add(0, 0.15, 0).subtract(mob.getPos()));
        return floorDistance(world, mob, footprint, depth + 0.15) < depth + 0.15;
    }

    static double floorDistance(ServerWorld world, MobEntity mob, Box footprint, double depth) {
        double feet = footprint.minY;
        Box column = new Box(footprint.minX, feet - depth, footprint.minZ,
                footprint.maxX, feet + 0.02, footprint.maxZ);
        double distance = depth;
        for (var shape : world.getBlockCollisions(mob, column)) {
            for (Box block : shape.getBoundingBoxes()) {
                if (block.maxY <= feet + 0.02 && block.maxX > column.minX && block.minX < column.maxX
                        && block.maxZ > column.minZ && block.minZ < column.maxZ) {
                    distance = Math.min(distance, Math.max(0, feet - block.maxY));
                }
            }
        }
        return distance;
    }

    private static boolean solidBetween(ServerWorld world, MobEntity mob, Vec3d from, Vec3d to) {
        return world.raycast(new RaycastContext(from, to, RaycastContext.ShapeType.COLLIDER,
                RaycastContext.FluidHandling.NONE, mob)).getType() == HitResult.Type.BLOCK;
    }

    record HandSupport(Vec3d point, Vec3d normal, boolean left) {
        boolean remains(ServerWorld world, MobEntity mob) {
            return solidBetween(world, mob, point.add(normal.multiply(0.08)), point.subtract(normal.multiply(0.08)));
        }
    }

    /** Pick a reachable face the stagger is carrying one of the shoulders towards. */
    static HandSupport handSupport(ServerWorld world, MobEntity mob, NmBody body) {
        Vec3d motion = vector(body.motionMc()).multiply(1, 0, 1);
        if (motion.horizontalLengthSquared() < 0.09) return null;
        Vec3d direction = motion.normalize();
        HandSupport best = null;
        double closest = 0.59 * 0.59;
        for (boolean left : new boolean[]{true, false}) {
            Vec3d shoulder = vector(body.shoulderMc(left));
            Box vicinity = new Box(shoulder, shoulder).expand(0.65);
            for (var shape : world.getBlockCollisions(mob, vicinity)) {
                for (Box block : shape.getBoundingBoxes()) {
                    double y = MathHelper.clamp(shoulder.y - 0.10, block.minY + 0.02, block.maxY - 0.02);
                    double x = MathHelper.clamp(shoulder.x + direction.x * 0.18, block.minX + 0.02, block.maxX - 0.02);
                    double z = MathHelper.clamp(shoulder.z + direction.z * 0.18, block.minZ + 0.02, block.maxZ - 0.02);
                    Vec3d[] normals = {new Vec3d(-1, 0, 0), new Vec3d(1, 0, 0),
                            new Vec3d(0, 0, -1), new Vec3d(0, 0, 1), new Vec3d(0, 1, 0)};
                    Vec3d[] points = {new Vec3d(block.minX, y, z), new Vec3d(block.maxX, y, z),
                            new Vec3d(x, y, block.minZ), new Vec3d(x, y, block.maxZ), new Vec3d(x, block.maxY, z)};
                    for (int face = 0; face < points.length; face++) {
                        Vec3d point = points[face], normal = normals[face], offset = point.subtract(shoulder);
                        double distance = offset.lengthSquared();
                        if (distance >= closest || offset.dotProduct(normal) > -0.035 || offset.dotProduct(direction) < 0.035) continue;
                        if (normal.y == 0 && normal.dotProduct(direction) > -0.35) continue;
                        var hit = world.raycast(new RaycastContext(shoulder, point.subtract(normal.multiply(0.025)),
                                RaycastContext.ShapeType.COLLIDER, RaycastContext.FluidHandling.NONE, mob));
                        if (hit.getType() != HitResult.Type.BLOCK || hit.getPos().squaredDistanceTo(point) > 0.007) continue;
                        best = new HandSupport(point, normal, left);
                        closest = distance;
                    }
                }
            }
        }
        return best;
    }

    record Ledge(Vec3d left, Vec3d right, Vec3d outward) {
        Vec3d centre() { return left.lerp(right, 0.5); }

        Vec3d keepOutside(Vec3d feet, double margin) {
            double clearance = margin - feet.subtract(left).dotProduct(outward);
            return feet.add(outward.multiply(Math.max(0, clearance)));
        }

        boolean remains(ServerWorld world, MobEntity mob) {
            Vec3d inside = left.subtract(outward.multiply(0.12));
            return solidBetween(world, mob, inside.add(0, 0.10, 0), inside.add(0, -0.18, 0));
        }
    }

    /** Find the top of a nearby exposed collision face, within reach of the shoulders. */
    static Ledge ledge(ServerWorld world, MobEntity mob, Vec3d shoulder) {
        Box area = new Box(shoulder, shoulder).expand(0.9, 0.7, 0.9);
        Ledge closest = null;
        double distance = 0.82 * 0.82;
        for (var shape : world.getBlockCollisions(mob, area)) {
            for (Box block : shape.getBoundingBoxes()) {
                if (block.maxY < shoulder.y - 0.46 || block.maxY > shoulder.y + 0.66) continue;
                for (int axis = 0; axis < 2; axis++) {
                    double alongMin = axis == 0 ? block.minZ : block.minX;
                    double alongMax = axis == 0 ? block.maxZ : block.maxX;
                    if (alongMax - alongMin < 0.45) continue;
                    double along = MathHelper.clamp(axis == 0 ? shoulder.z : shoulder.x, alongMin + 0.22, alongMax - 0.22);
                    for (int sign : new int[]{-1, 1}) {
                        double face = axis == 0 ? (sign < 0 ? block.minX : block.maxX) : (sign < 0 ? block.minZ : block.maxZ);
                        Vec3d normal = axis == 0 ? new Vec3d(sign, 0, 0) : new Vec3d(0, 0, sign);
                        Vec3d edge = axis == 0 ? new Vec3d(face, block.maxY, along) : new Vec3d(along, block.maxY, face);
                                                double clearance = shoulder.subtract(edge).dotProduct(normal);
                        if (clearance < 0.12 || clearance > 0.77) continue;
                        double d = shoulder.squaredDistanceTo(edge);
                        if (d >= distance) continue;
                        Vec3d outside = edge.add(normal.multiply(0.16));
                        Vec3d inside = edge.subtract(normal.multiply(0.16));
                        if (solidBetween(world, mob, outside.add(0, 0.1, 0), outside.add(0, -0.75, 0))
                                || solidBetween(world, mob, inside.add(0, 0.35, 0), inside.add(0, 0.06, 0))) continue;
                        Vec3d across = new Vec3d(-normal.z, 0, normal.x).multiply(0.20);
                        closest = new Ledge(edge.add(across), edge.subtract(across), normal);
                        distance = d;
                    }
                }
            }
        }
        return closest;
    }

    static double[] xyz(Vec3d v) { return new double[]{v.x, v.y, v.z}; }

    static Vec3d vector(double[] v) { return new Vec3d(v[0], v[1], v[2]); }

    static dev.ragdoll.pose.V3 v3(Vec3d v) { return new dev.ragdoll.pose.V3(v.x, v.y, v.z); }
}

