package dev.ragdoll.forge.body;

import dev.ragdoll.forge.net.Net;
import dev.ragdoll.nm.BlockMesh;
import dev.ragdoll.nm.NmBody;
import dev.ragdoll.physics.BipedSize;
import dev.ragdoll.physics.Skeleton;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/** Shared helpers: block collision around a body, network sync of the render boxes. */
public final class BodyIO {
    private static final double DETACHED_BOUNDS_RADIUS = 12;
    private static final Map<Entity, Net.State> SENT = new WeakHashMap<>();

    private BodyIO() {}

    /** Solid block boxes around a point (the static level the NM body collides with). */
    public static List<double[]> collectTerrain(Level level, double[] center) {
        return collectTerrain(level, terrainAround(center));
    }

    /** Refresh along the next step of a fast fall or throw, including for corpses. */
    public static void refreshTerrain(Level level, NmBody body, boolean refreshMesh) {
        if (!refreshMesh && body.corpseSleeping()) return;
        double[] motion = body.motionMc();
        boolean falling = body.needsFallTerrain(motion[1]);
        boolean swept = body.needsSideWallTerrain(motion);
        if (!refreshMesh && !falling && !swept) return;
        AABB query = terrainAround(body.hipsMc());
        if (falling || swept) {
            query = query.expandTowards(Mth.clamp(motion[0] * NmBody.DT, -6, 6),
                    Mth.clamp(motion[1] * NmBody.DT, -12, swept ? 6 : 0),
                    Mth.clamp(motion[2] * NmBody.DT, -6, 6));
        }
        List<double[]> terrain = collectTerrain(level, query);
        body.setTerrain(terrain);
        body.setFastTerrain(terrain, motion, true);
    }

    private static AABB terrainAround(double[] center) {
        return new AABB(center[0] - 3, center[1] - 2.5, center[2] - 3, center[0] + 3, center[1] + 3, center[2] + 3);
    }

    private static List<double[]> collectTerrain(Level level, AABB query) {
        List<double[]> out = new ArrayList<>();
        for (VoxelShape shape : level.getBlockCollisions(null, query)) {
            for (AABB b : shape.toAabbs()) {
                var state = level.getBlockState(BlockPos.containing((b.minX + b.maxX) / 2, b.minY + 0.001, (b.minZ + b.maxZ) / 2));
                int surface = state.is(BlockTags.ICE) ? BlockMesh.ICE : state.is(Blocks.SLIME_BLOCK) ? BlockMesh.SLIME : 0;
                out.add(BlockMesh.surfaceBox(b.minX, b.minY, b.minZ, b.maxX, b.maxY, b.maxZ, surface));
            }
        }
        return out;
    }

    /** Sample the water column under the pelvis. A bounded search suffices while the body is still deeply submerged. */
    public static double waterSurface(Level level, double[] hips) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos().set(hips[0], hips[1], hips[2]);
        var fluid = level.getFluidState(pos);
        if (!fluid.is(FluidTags.WATER)) {
            pos.move(0, -1, 0);
            fluid = level.getFluidState(pos);
            if (!fluid.is(FluidTags.WATER) || hips[1] - (pos.getY() + fluid.getHeight(level, pos)) > 0.75) return Double.NaN;
        }
        double surface = pos.getY() + fluid.getHeight(level, pos);
        for (int blocks = 0; blocks < 12; blocks++) {
            pos.move(0, 1, 0);
            fluid = level.getFluidState(pos);
            if (!fluid.is(FluidTags.WATER)) break;
            surface = pos.getY() + fluid.getHeight(level, pos);
        }
        return surface;
    }

    public static Vec3 resolveRigMotion(ServerLevel level, Entity owner, NmBody body, Vec3 before, Vec3 headBefore) {
        Vec3 hips = resolvePelvisMotion(level, owner, body, before);
        return resolveHeadMotion(level, owner, body, hips, headBefore);
    }

    public static void resolveCorpseMotion(ServerLevel level, Entity owner, NmBody body, Vec3 before, Vec3 headBefore) {
        Vec3 hips = HostEnvironment.vector(body.hipsMc());
        Vec3 head = HostEnvironment.vector(body.headCenterMc());
        // Ordinary floor contact can move the core a few thousandths of a block each tick.
        // Keep those resting poses with the native solver so rewriting them cannot keep a corpse awake.
        double lateralNoise = .005 * body.size().body;
        if (hips.subtract(before).horizontalDistanceSqr() > lateralNoise * lateralNoise
                || head.subtract(headBefore).horizontalDistanceSqr() > lateralNoise * lateralNoise
                || HostEnvironment.overlapsBlock(level, owner, hips, .04, .04)
                || (body.severedMask() & (1 << Skeleton.HEAD)) == 0
                && HostEnvironment.overlapsBlock(level, owner, head, .04, .04)) {
            Vec3 resolved = resolvePelvisMotion(level, owner, body, before, true);
            resolveHeadMotion(level, owner, body, resolved, headBefore, true);
        }
    }

    static Vec3 resolvePelvisMotion(ServerLevel level, Entity owner, NmBody body, Vec3 before) {
        return resolvePelvisMotion(level, owner, body, before, false);
    }

    private static Vec3 resolvePelvisMotion(ServerLevel level, Entity owner, NmBody body, Vec3 before,
                                            boolean lateralOnly) {
        Vec3 hips = HostEnvironment.vector(body.hipsMc());
        double scale = body.size().body;
        Vec3 resolved = sweepCore(level, owner, before, hips, .34 * scale, .18 * scale, lateralOnly);
        Vec3 correction = resolved.subtract(hips);
        if (correction.lengthSqr() > 1e-8) body.correctTerrainOverlap(HostEnvironment.xyz(correction));
        return resolved;
    }

    static Vec3 resolveHeadMotion(ServerLevel level, Entity owner, NmBody body, Vec3 hips, Vec3 before) {
        return resolveHeadMotion(level, owner, body, hips, before, false);
    }

    private static Vec3 resolveHeadMotion(ServerLevel level, Entity owner, NmBody body, Vec3 hips, Vec3 before,
                                          boolean lateralOnly) {
        if ((body.severedMask() & (1 << Skeleton.HEAD)) != 0) return hips;
        Vec3 head = HostEnvironment.vector(body.headCenterMc());
        double width = .22 * body.size().part(Skeleton.HEAD);
        Vec3 safeHead = sweepCore(level, owner, before, head, width, width, lateralOnly);
        Vec3 shift = safeHead.subtract(head);
        if (shift.lengthSqr() < 1e-8) return hips;

        // An embedded pose can escape nearby. A clear starting pose can be swept across a longer move.
        boolean embedded = HostEnvironment.overlapsBlock(level, owner, before, width, width);
        if (embedded && shift.lengthSqr() > .35 * .35) return hips;
        if (HostEnvironment.overlapsBlock(level, owner, safeHead, width, width)) return hips;

        // Move the rig only if both ends can take the same displacement.
        double scale = body.size().body;
        Vec3 target = hips.add(shift);
        Vec3 safeHips = HostEnvironment.resolveBodyMovement(level, owner, hips, target, .34 * scale, .18 * scale);
        if (safeHips.distanceToSqr(target) > 1e-8
                || HostEnvironment.overlapsBlock(level, owner, target, .34 * scale, .18 * scale)) return hips;
        body.correctTerrainOverlap(HostEnvironment.xyz(shift));
        return target;
    }

    private static Vec3 sweepCore(ServerLevel level, Entity owner, Vec3 from, Vec3 to, double width, double height,
                                  boolean lateralOnly) {
        if (!lateralOnly) return HostEnvironment.resolveBodyMovement(level, owner, from, to, width, height);
        // The native floor solver owns the vertical motion of a corpse.
        Vec3 start = new Vec3(from.x, to.y, from.z);
        Vec3 safe = HostEnvironment.resolveBodyMovement(level, owner, start, to, width, height);
        Vec3 horizontal = new Vec3(safe.x, to.y, safe.z);
        return HostEnvironment.overlapsBlock(level, owner, horizontal, width, height) ? to : horizontal;
    }

    /** Couple Minecraft's local current to the velocity of the physical pelvis (blocks/second). */
    public static boolean applyWaterCurrent(Level level, NmBody body, double surface) {
        if (!Double.isFinite(surface)) return false;
        double[] hips = body.hipsMc();
        double sampleY = Math.min(hips[1], surface - .02);
        BlockPos pos = BlockPos.containing(hips[0], sampleY, hips[2]);
        var fluid = level.getFluidState(pos);
        if (!fluid.is(FluidTags.WATER)) return false;
        var flow = fluid.getFlow(level, pos);
        if (flow.lengthSqr() < 1e-6) return false;
        double immersed = Math.min(1, (surface - hips[1] + body.standingHipHeight()) / body.size().body);
        if (immersed <= 0) return false;
        double[] motion = body.motionMc();
        double along = flow.x * motion[0] + flow.y * motion[1] + flow.z * motion[2];
        double gain = Math.max(0, 1.8 - along) * .12 * immersed;
        if (gain > .001) body.kick(new double[]{flow.x * gain, flow.y * gain, flow.z * gain});
        return flow.horizontalDistanceSqr() > 1e-6;
    }

    /** Render state (7 doubles per box) to everyone tracking the entity: they draw it from this. */
    public static void sendState(Entity entity, double[] state) {
        sendState(entity, state, false, -1);
    }

    static void sendState(Entity entity, double[] state, boolean combatAllowed, int shotAge) {
        int mask = entity.getPersistentData().getInt(Dismemberment.KEY);
        Net.State previous = SENT.get(entity);
        if (previous != null && previous.severed() == mask
                && PoseUpdates.identical(previous, state, combatAllowed, shotAge)) return;
        Net.State snapshot = new Net.State(entity.getId(), state.clone(), combatAllowed, shotAge, mask);
        SENT.put(entity, snapshot);
        Net.toTracking(entity, snapshot);
    }

    public static void sendState(Entity entity, double[] state, ServerPlayer player) {
        sendState(entity, state, player, false, -1);
    }

    static void sendState(Entity entity, double[] state, ServerPlayer player, boolean combatAllowed, int shotAge) {
        int mask = entity.getPersistentData().getInt(Dismemberment.KEY);
        Net.toPlayer(player, new Net.State(entity.getId(), state.clone(), combatAllowed, shotAge, mask));
    }

    /** Tells the players to draw the entity with its own animations again. */
    public static void sendDrop(Entity entity) {
        SENT.remove(entity);
        Net.toTracking(entity, new Net.Drop(entity.getId()));
    }

    public static void clear() {
        SENT.clear();
    }

    /** Axis aligned bounds of the render boxes. */
    public static AABB bounds(double[] state) {
        return bounds(state, BipedSize.ADULT);
    }

    public static AABB bounds(double[] state, BipedSize size) {
        return bounds(state, size, 0);
    }

    /** Nearby cuts remain in the bounds. A distant cut must not expand every entity query around the torso. */
    public static AABB bounds(double[] state, BipedSize size, int severed) {
        return bounds(state, size, 0, Skeleton.PARTS, severed);
    }

    static AABB partBounds(double[] state, BipedSize size, int part) {
        return bounds(state, size, part, part + 1, 0);
    }

    private static AABB bounds(double[] state, BipedSize size, int first, int end, int severed) {
        double minX = 1e18, minY = 1e18, minZ = 1e18;
        double maxX = -1e18, maxY = -1e18, maxZ = -1e18;
        for (int part = first; part < end; part++) {
            int offset = part * 7;
            if ((severed & (1 << part)) != 0) {
                int torso = Skeleton.BODY * 7;
                double x = state[offset] - state[torso];
                double y = state[offset + 1] - state[torso + 1];
                double z = state[offset + 2] - state[torso + 2];
                if (x * x + y * y + z * z > DETACHED_BOUNDS_RADIUS * DETACHED_BOUNDS_RADIUS) continue;
            }
            double qx = state[offset + 3], qy = state[offset + 4], qz = state[offset + 5], qw = state[offset + 6];
            double scale = size.part(part);
            for (double[] bind : Skeleton.BIND[part]) {
                double x = bind[0] * scale, y = bind[1] * scale, z = bind[2] * scale;
                double tx = (qy * z - qz * y) * 2, ty = (qz * x - qx * z) * 2, tz = (qx * y - qy * x) * 2;
                double wx = state[offset] + ((x + tx * qw) + (qy * tz - qz * ty));
                double wy = state[offset + 1] + ((y + ty * qw) + (qz * tx - qx * tz));
                double wz = state[offset + 2] + ((z + tz * qw) + (qx * ty - qy * tx));
                minX = Math.min(minX, wx);
                minY = Math.min(minY, wy);
                minZ = Math.min(minZ, wz);
                maxX = Math.max(maxX, wx);
                maxY = Math.max(maxY, wy);
                maxZ = Math.max(maxZ, wz);
            }
        }
        return new AABB(minX, minY, minZ, maxX, maxY, maxZ);
    }
}
