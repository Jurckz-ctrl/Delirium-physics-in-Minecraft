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
        Net.toTracking(entity, new Net.State(entity.getId(), state.clone()));
    }

    public static void sendState(int entityId, double[] state, ServerPlayer player) {
        Net.toPlayer(player, new Net.State(entityId, state.clone()));
    }

    /** Tells the players to draw the entity with its own animations again. */
    public static void sendDrop(Entity entity) {
        Net.toTracking(entity, new Net.Drop(entity.getId()));
    }

    /** Axis aligned bounds of the render boxes. */
    public static AABB bounds(double[] state) {
        return bounds(state, BipedSize.ADULT);
    }

   public static AABB bounds(double[] state, dev.ragdoll.physics.BipedSize size) {
      double minX=1e18,minY=1e18,minZ=1e18,maxX=-1e18,maxY=-1e18,maxZ=-1e18;
      for (int p = 0; p < 10; p++) {
         int o = p * 7;
         double qx=state[o+3],qy=state[o+4],qz=state[o+5],qw=state[o+6];
         for (int c = 0; c < 8; c++) {
            double[] bind=Skeleton.BIND[p][c];
            double scale=size.part(p);
            double[] v={bind[0]*scale,bind[1]*scale,bind[2]*scale};
            double tx=(qy*v[2]-qz*v[1])*2,ty=(qz*v[0]-qx*v[2])*2,tz=(qx*v[1]-qy*v[0])*2;
            double x=state[o]+((v[0]+tx*qw)+(qy*tz-qz*ty));
            double y=state[o+1]+((v[1]+ty*qw)+(qz*tx-qx*tz));
            double z=state[o+2]+((v[2]+tz*qw)+(qx*ty-qy*tx));
            minX=Math.min(minX,x);minY=Math.min(minY,y);minZ=Math.min(minZ,z);
            maxX=Math.max(maxX,x);maxY=Math.max(maxY,y);maxZ=Math.max(maxZ,z);
         }
      }
      return new AABB(minX,minY,minZ,maxX,maxY,maxZ);
   }
}
