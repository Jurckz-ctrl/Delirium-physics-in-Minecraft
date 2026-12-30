package dev.ragdoll.forge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.ragdoll.forge.net.Net;
import dev.ragdoll.forge.body.CombatMotion;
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

    static CombatMotion.Frame follow(Entity a, CombatMotion.Frame base, boolean axe, float delta) {
        Strike strike = hits.get(a);
        if (strike == null || ClientBodies.get(strike.packet.victim()) == null) return base;
        float age = a.tickCount - strike.start + delta;
        if (age < 0 || age >= 6) return base;
        float drive = Math.min(1, age / 1.5f) * Math.min(1, (6-age)/3);
        CombatMotion.Arm arm = axe
                ? new CombatMotion.Arm(-1.75f + .65f*drive, -.18f, -.14f, -.55f + .4f*drive)
                : new CombatMotion.Arm(-.88f - .53f*drive, -.24f, .03f, -.98f + .92f*drive);
        return CombatMotion.blend(base, new CombatMotion.Frame(arm,base.support()), Math.min(1, drive*2));
    }

    static boolean place(Entity a, ItemStack stack, float delta, double x, double y, double z,
                         PoseStack matrices, Vector3f grip) {
        Strike strike = hits.get(a);
        if (strike == null) return false;
        float age = a.tickCount - strike.start + delta;
        boolean axe = stack.getItem() instanceof AxeItem;
        Net.Blade packet = strike.packet;
        var target = ClientBodies.get(packet.victim());
        if (age >= 6 || target == null || (!axe && !(stack.getItem() instanceof SwordItem))) {
            hits.remove(a);
            return false;
        }
        double[] t = new double[3];
        Quaternionf q = new Quaternionf();
        target.lerpPart(packet.part(), delta, t, q);
        Vector3f axis = new Vector3f(packet.x(),packet.y(),packet.z())
                .mul((float)target.size().part(packet.part())).rotate(q)
                .add((float)(t[0]-x),(float)(t[1]-y),(float)(t[2]-z)).sub(grip);
        float reach = axis.length();
        if (reach < .15f || reach > 1.65f) return false;
        axis.normalize();

        float length = Math.max(.58f, Math.min(axe ? .93f : 1.18f, reach));
        // Vanilla handheld sprites run from lower left (grip) to upper right (tip).
        matrices.translate(grip.x,grip.y,grip.z);
        matrices.mulPose(new Quaternionf().rotationTo(1,0,0,axis.x,axis.y,axis.z));
        matrices.translate(length * .32f,0,0);
        matrices.mulPose(new Quaternionf().rotateZ(-(float)Math.PI/4));
        float scale = length / 1.06f;
        matrices.scale(scale,scale,scale);
        return true;
    }
}
