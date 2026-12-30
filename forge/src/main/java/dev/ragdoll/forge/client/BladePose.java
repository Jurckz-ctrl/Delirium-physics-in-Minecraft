package dev.ragdoll.forge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.ragdoll.forge.net.Net;
import dev.ragdoll.forge.body.CombatMotion;
import dev.ragdoll.forge.body.BladeMotion;
import dev.ragdoll.physics.Skeleton;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SwordItem;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.WeakHashMap;

/** Short-lived visual grip constraint. Never moves an entity or creates a second hit. */
public final class BladePose {
    private BladePose() {}
    private record Strike(Net.Blade packet, int start) {}
    private static final WeakHashMap<Entity, Strike> hits = new WeakHashMap<>();

    public static void receive(Net.Blade packet) {
        var level = Minecraft.getInstance().level;
        if (level == null || packet.part() < 0 || packet.part() >= Skeleton.PARTS) return;
        Entity a = level.getEntity(packet.attacker());
        if (a != null) hits.put(a, new Strike(packet, a.tickCount));
    }

    public static boolean active(Entity entity, float delta) {
        return twist(entity,delta) != 0;
    }

    static float twist(Entity a, float delta) {
        Strike strike = hits.get(a);
        return strike == null ? 0 : strike.packet.motion().twist(a.tickCount - strike.start + delta);
    }

    static CombatMotion.Frame follow(Entity a, CombatMotion.Frame base, float delta) {
        Strike strike = hits.get(a);
        if (strike == null) return base;
        return strike.packet.motion().pose(base, a.tickCount - strike.start + delta);
    }

    static boolean place(Entity a, ItemStack stack, float delta, double x, double y, double z,
                         PoseStack matrices, Vector3f grip) {
        Strike strike = hits.get(a);
        if (strike == null) return false;
        float age = a.tickCount - strike.start + delta;
        boolean axe = stack.getItem() instanceof AxeItem;
        Net.Blade packet = strike.packet;
        if (packet.motion() == BladeMotion.PARRY || (packet.motion().cuts() && !axe)) return false;
        var target = ClientBodies.get(packet.victim());
        if (a.level().getEntity(packet.victim()) == null || age >= packet.motion().duration() || target == null || (!axe && !(stack.getItem() instanceof SwordItem) && !(stack.getItem() instanceof net.minecraft.world.item.TridentItem))) {
            hits.remove(a);
            return false;
        }
        double[] t = new double[3];
        Quaternionf q = new Quaternionf();
        target.lerpPart(packet.part(), delta, t, q);
        Vector3f axis = new Vector3f(packet.x(),packet.y(),packet.z())
                .mul((float)dev.ragdoll.forge.body.HostTypes.size(a.level().getEntity(packet.victim())).part(packet.part())).rotate(q)
                .add((float)(t[0]-x),(float)(t[1]-y),(float)(t[2]-z)).sub(grip);
        float reach = axis.length();
        if (reach < .15f || reach > (packet.motion()==BladeMotion.SPEAR ? 2.1f : 1.65f)) return false;
        axis.normalize();

        float length = Math.max(.58f, Math.min(axe ? .93f : packet.motion()==BladeMotion.SPEAR ? 1.65f : 1.18f, reach));
        // Vanilla handheld sprites run from lower left (grip) to upper right (tip).
        matrices.translate(grip.x,grip.y,grip.z);
        matrices.mulPose(new Quaternionf().rotationTo(1,0,0,axis.x,axis.y,axis.z));
        float drive = packet.motion().drive(age);
        matrices.translate(length * .32f - .24f * (1-drive),0,0);
        matrices.mulPose(new Quaternionf().rotateZ(-(float)Math.PI/4));
        float scale = length / 1.06f;
        matrices.scale(scale,scale,scale);
        return true;
    }
}
