package dev.ragdoll.forge.body;

import dev.ragdoll.forge.net.Net;
import dev.ragdoll.nm.NmBody;
import dev.ragdoll.physics.Skeleton;
import dev.ragdoll.physics.BipedSize;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.ArrayList;
import java.util.List;

/** Shared helpers: block collision around a body, network sync of the render boxes. */
public final class BodyIO {
    private BodyIO() {}

    /** Solid block boxes around a point (the static level the NM body collides with). */
    public static List<double[]> collectTerrain(Level level, double[] center) {
        return collectTerrain(level, terrainAround(center));
    }

    /** Refresh every tick while falling fast, including after a living body becomes a corpse. */
    public static void refreshTerrain(Level level, NmBody body, boolean refreshMesh) {
        double[] motion = body.motionMc();
        boolean falling = body.needsFallTerrain(motion[1]);
        if (!refreshMesh && !falling) return;
        AABB query = terrainAround(body.hipsMc());
        if (falling) {
            query = query.expandTowards(Mth.clamp(motion[0] * NmBody.DT, -6, 6),
                    Mth.clamp(motion[1] * NmBody.DT, -12, 0),
                    Mth.clamp(motion[2] * NmBody.DT, -6, 6));
        }
        List<double[]> terrain = collectTerrain(level, query);
        body.setTerrain(terrain);
        body.setFallTerrain(terrain, motion);
    }

    private static AABB terrainAround(double[] center) {
        return new AABB(center[0] - 3, center[1] - 2.5, center[2] - 3, center[0] + 3, center[1] + 3, center[2] + 3);
    }

    private static List<double[]> collectTerrain(Level level, AABB query) {
        List<double[]> out = new ArrayList<>();
        for (VoxelShape shape : level.getBlockCollisions(null, query)) {
            for (AABB b : shape.toAabbs()) out.add(new double[]{b.minX, b.minY, b.minZ, b.maxX, b.maxY, b.maxZ});
        }
        return out;
    }

    /** Render state (7 doubles per box) to everyone tracking the entity: they draw it from this. */
    public static void sendState(Entity entity, double[] state) {
        sendState(entity, state, false, -1);
    }

    static void sendState(Entity entity, double[] state, boolean combatAllowed, int shotAge) {
        Net.toTracking(entity, new Net.State(entity.getId(), state.clone(), combatAllowed, shotAge));
    }

    public static void sendState(int entityId, double[] state, ServerPlayer player) {
        sendState(entityId, state, player, false, -1);
    }

    static void sendState(int entityId, double[] state, ServerPlayer player, boolean combatAllowed, int shotAge) {
        Net.toPlayer(player, new Net.State(entityId, state.clone(), combatAllowed, shotAge));
    }

    /** Tells the players to draw the entity with its own animations again. */
    public static void sendDrop(Entity entity) {
        Net.toTracking(entity, new Net.Drop(entity.getId()));
    }

    /** Axis aligned bounds of the render boxes. */
    public static AABB bounds(double[] state) {
        return bounds(state, BipedSize.ADULT);
    }

    public static AABB bounds(double[] state, BipedSize size) {
        return bounds(state, size, 0, Skeleton.PARTS);
    }

    static AABB partBounds(double[] state, BipedSize size, int part) {
        return bounds(state, size, part, part + 1);
    }

    private static AABB bounds(double[] state, BipedSize size, int first, int end) {
        double[] mn = {1e18, 1e18, 1e18}, mx = {-1e18, -1e18, -1e18};
        for (int p = first; p < end; p++) {
            int o = p * 7;
            double[] q = {state[o + 3], state[o + 4], state[o + 5], state[o + 6]};
            for (int c = 0; c < Skeleton.CORNERS; c++) {
                double[] corner = dev.ragdoll.pose.M.mul(Skeleton.BIND[p][c], size.part(p));
                double[] w = dev.ragdoll.pose.M.add(new double[]{state[o], state[o + 1], state[o + 2]}, dev.ragdoll.pose.M.rot(q, corner));
                for (int i = 0; i < 3; i++) { mn[i] = Math.min(mn[i], w[i]); mx[i] = Math.max(mx[i], w[i]); }
            }
        }
        return new AABB(mn[0], mn[1], mn[2], mx[0], mx[1], mx[2]);
    }
}
