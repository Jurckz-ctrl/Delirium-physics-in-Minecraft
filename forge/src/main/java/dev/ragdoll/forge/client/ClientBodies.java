package dev.ragdoll.forge.client;

import dev.ragdoll.entity.PoseSource;
import dev.ragdoll.forge.entity.RagdollEntity;
import net.minecraft.client.multiplayer.ClientLevel;
import org.joml.Quaternionf;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/** Client copies of living-body poses streamed by the server, keyed by entity id. */
public final class ClientBodies {
    private ClientBodies() {}

    /** State may arrive before the entity's spawn packet. */
    private static final int SPAWN_GRACE_TICKS = 10;

    public static final class Pose implements PoseSource {
        final double[] net = new double[RagdollEntity.STATE_FLOATS];
        final double[] cur = new double[RagdollEntity.STATE_FLOATS];
        final double[] prev = new double[RagdollEntity.STATE_FLOATS];
        int missingTicks;

        @Override
        public void lerpPart(int part, float tickDelta, double[] tOut, Quaternionf qOut) {
            int o = part * 7;
            for (int i = 0; i < 3; i++) tOut[i] = prev[o + i] + (cur[o + i] - prev[o + i]) * tickDelta;
            Quaternionf a = new Quaternionf((float) prev[o + 3], (float) prev[o + 4], (float) prev[o + 5], (float) prev[o + 6]);
            Quaternionf b = new Quaternionf((float) cur[o + 3], (float) cur[o + 4], (float) cur[o + 5], (float) cur[o + 6]);
            a.slerp(b, tickDelta, qOut);
        }
    }

    private static final Map<Integer, Pose> POSES = new HashMap<>();

    public static void receive(int entityId, double[] state) {
        Pose p = POSES.get(entityId);
        if (p == null) {
            p = new Pose();
            System.arraycopy(state, 0, p.cur, 0, state.length);
            System.arraycopy(state, 0, p.prev, 0, state.length);
            POSES.put(entityId, p);
        }
        System.arraycopy(state, 0, p.net, 0, state.length);
        p.missingTicks = 0;
    }

    public static Pose get(int entityId) {
        return POSES.get(entityId);
    }

    public static void tick(ClientLevel level) {
        Iterator<Map.Entry<Integer, Pose>> it = POSES.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<Integer, Pose> entry = it.next();
            Pose p = entry.getValue();
            if (level.getEntity(entry.getKey()) == null) {
                if (++p.missingTicks > SPAWN_GRACE_TICKS) it.remove();
                continue;
            }
            p.missingTicks = 0;
            System.arraycopy(p.cur, 0, p.prev, 0, p.cur.length);
            System.arraycopy(p.net, 0, p.cur, 0, p.net.length);
            if(level.getEntity(entry.getKey()) instanceof net.minecraft.world.entity.LivingEntity living) RunPose.tick(living,p);
        }
    }

    public static void remove(int entityId) {
        POSES.remove(entityId);
        SEVERED.remove(entityId);
    }

    public static void clear() {
        POSES.clear();
        SEVERED.clear();
        RunPose.clear();
    }
    private static final Map<Integer,Integer> SEVERED=new HashMap<>();
    public static int severed(int id){return SEVERED.getOrDefault(id,0);}
    public static void setSevered(int id,int mask){if(mask==0)SEVERED.remove(id);else SEVERED.put(id,mask);}
}
