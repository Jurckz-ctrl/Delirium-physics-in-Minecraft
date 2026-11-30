package dev.ragdoll.body;

import dev.ragdoll.RagdollMod;
import dev.ragdoll.nm.NmBody;
import dev.ragdoll.physics.Skeleton;
import dev.ragdoll.physics.BipedSize;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.world.World;

import java.util.ArrayList;
import java.util.List;

/** Shared helpers: block collision around a body, network sync of the render boxes. */
public final class BodyIO {
    private BodyIO() {}

    /** Solid block boxes around a point (the static level the NM body collides with). */
    public static List<double[]> collectTerrain(World world, double[] center) {
        return collectTerrain(world, terrainAround(center));
    }

    /** Refresh every tick while falling fast, including after a living body becomes a corpse. */
    public static void refreshTerrain(World world, NmBody body, boolean refreshMesh) {
        double[] motion = body.motionMc();
        boolean falling = body.needsFallTerrain(motion[1]);
        if (!refreshMesh && !falling) return;
        Box query = terrainAround(body.hipsMc());
        if (falling) {
            query = query.stretch(MathHelper.clamp(motion[0] * NmBody.DT, -6, 6),
                    MathHelper.clamp(motion[1] * NmBody.DT, -12, 0),
                    MathHelper.clamp(motion[2] * NmBody.DT, -6, 6));
        }
        List<double[]> terrain = collectTerrain(world, query);
        body.setTerrain(terrain);
        body.setFallTerrain(terrain, motion);
    }

    private static Box terrainAround(double[] center) {
        return new Box(center[0] - 3, center[1] - 2.5, center[2] - 3, center[0] + 3, center[1] + 3, center[2] + 3);
    }

    private static List<double[]> collectTerrain(World world, Box query) {
        List<double[]> out = new ArrayList<>();
        for (VoxelShape shape : world.getBlockCollisions(null, query)) {
            for (Box b : shape.getBoundingBoxes()) out.add(new double[]{b.minX, b.minY, b.minZ, b.maxX, b.maxY, b.maxZ});
        }
        return out;
    }

    /** Render state (7 doubles per box) to the players: they draw the entity from it. */
    public static void sendState(int entityId, double[] state, Iterable<ServerPlayerEntity> players) {
        if (!players.iterator().hasNext()) return;
        PacketByteBuf proto = PacketByteBufs.create();
        proto.writeVarInt(entityId);
        for (int i = 0; i < Skeleton.PARTS * 7; i++) {
            if (i % 7 < 3) proto.writeDouble(state[i]);
            else proto.writeFloat((float) state[i]);
        }
        for (ServerPlayerEntity player : players) ServerPlayNetworking.send(player, RagdollMod.STATE_PACKET, PacketByteBufs.copy(proto));
        proto.release();
    }

    /** Tells the players to draw the entity with its own animations again. */
    public static void sendDrop(int entityId, Iterable<ServerPlayerEntity> players) {
        for (ServerPlayerEntity player : players) {
            PacketByteBuf buf = PacketByteBufs.create();
            buf.writeVarInt(entityId);
            ServerPlayNetworking.send(player, RagdollMod.DROP_PACKET, buf);
        }
    }

    /** Axis aligned bounds of the render boxes. */
    public static Box bounds(double[] state) {
        return bounds(state, BipedSize.ADULT);
    }

    public static Box bounds(double[] state, BipedSize size) {
        double[] mn = {1e18, 1e18, 1e18}, mx = {-1e18, -1e18, -1e18};
        for (int p = 0; p < Skeleton.PARTS; p++) {
            int o = p * 7;
            double[] q = {state[o + 3], state[o + 4], state[o + 5], state[o + 6]};
            for (int c = 0; c < Skeleton.CORNERS; c++) {
                double[] corner = dev.ragdoll.pose.M.mul(Skeleton.BIND[p][c], size.part(p));
                double[] w = dev.ragdoll.pose.M.add(new double[]{state[o], state[o + 1], state[o + 2]}, dev.ragdoll.pose.M.rot(q, corner));
                for (int i = 0; i < 3; i++) { mn[i] = Math.min(mn[i], w[i]); mx[i] = Math.max(mx[i], w[i]); }
            }
        }
        return new Box(mn[0], mn[1], mn[2], mx[0], mx[1], mx[2]);
    }
}
