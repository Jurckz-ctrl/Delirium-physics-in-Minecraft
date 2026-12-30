package dev.ragdoll.forge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.ragdoll.entity.PoseSource;
import dev.ragdoll.forge.body.BladeMotion;
import dev.ragdoll.forge.body.BladeHit;
import dev.ragdoll.forge.body.HostTypes;
import dev.ragdoll.forge.body.DuelPose;
import dev.ragdoll.forge.body.DuelWeapon;
import dev.ragdoll.forge.net.Net;
import dev.ragdoll.physics.BipedSize;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import java.util.WeakHashMap;

/** Render the same fixed-length weapon and joint chain sampled on the server. */
public final class BladePose implements PoseSource {
    private record Action(Net.Blade current, Net.Blade previous, Net.Impact impact) {}
    private static final WeakHashMap<LivingEntity,Net.Impact> reactions=new WeakHashMap<>();
    private static final WeakHashMap<LivingEntity, Action> actions = new WeakHashMap<>();
    private final PoseSource base;
    private final DuelPose pose;

    private BladePose(PoseSource base, DuelPose pose) {
        this.base=base;
        this.pose=pose;
    }

    public static void receive(Net.Blade msg) {
        var level=Minecraft.getInstance().level;
        if (level==null || !(level.getEntity(msg.attacker()) instanceof LivingEntity a)) return;
        if (msg.path().move()==BladeMotion.STOP) actions.remove(a);
        else {
            var old=actions.get(a);
            actions.put(a,new Action(msg,old==null ? null : old.current,null));
        }
    }

    public static void receive(Net.Impact msg) {
        var level=Minecraft.getInstance().level;
        if (level==null || !(level.getEntity(msg.victim()) instanceof LivingEntity victim)) return;
        reactions.put(victim,msg);
        if (msg.hit().phase()<0 || !(level.getEntity(msg.attacker()) instanceof LivingEntity a)) return;
        var action=actions.get(a);
        if (action!=null && msg.tick()-action.current.start()==Math.ceil(msg.hit().phase()))
            actions.put(a,new Action(action.current,action.previous,msg));
    }

    private static PoseSource recoil(LivingEntity a,PoseSource base,float delta) {
        var impact=reactions.get(a);
        if (impact==null) return base;
        double age=a.level().getGameTime()-impact.tick()+delta;
        if (age>=BladeHit.REACTION_TICKS || !a.isAlive() || ClientBodies.severed(a.getId())!=0) {
            reactions.remove(a);
            return base;
        }
        return impact.hit().react(base,delta,age);
    }

    private static DuelPose.Frame sample(LivingEntity a,Action action,Vec3 feet,BipedSize size,double age,float delta) {
        var path=action.current.path();
        var impact=action.impact;
        if (impact!=null && age-impact.hit().phase()<impact.hit().release(path.move())
                && a.level().getEntity(impact.victim()) instanceof LivingEntity victim
                && victim.isAlive() && reactions.get(victim)==impact && ClientBodies.severed(victim.getId())==0
                && a.distanceToSqr(victim)<9) {
            var tracked=ClientBodies.get(victim.getId());
            if (tracked!=null) {
                var pose=recoil(victim,PoseSource.sized(tracked,HostTypes.size(victim)),delta);
                return path.embedded(feet,size,age,impact.hit(),impact.hit().anchor(pose,delta));
            }
        }
        return path.sample(feet,size,age);
    }

    public static PoseSource apply(LivingEntity a, PoseSource base, float delta) {
        base=recoil(a,base,delta);
        var action=actions.get(a);
        if (action==null) return base;
        var msg=action.current;
        var path=msg.path();
        double age=a.level().getGameTime()-msg.start()+delta;
        if (age>=path.move().total || !a.isAlive() || ClientBodies.severed(a.getId())!=0) {
            actions.remove(a);
            return base;
        }
        if (age<0) return base;
        Vec3 feet=a.getPosition(delta);
        // On a bind, carry the previous contact pose into recoil instead of flashing through idle.
        var old=action.previous;
        if (old!=null && age<2 && msg.start()-old.start()<old.path().move().total) {
            var held=old.path().sample(feet,base.size(),msg.start()-old.start());
            base=new DuelPose(old.path(),held,base.size(),feet);
        }
        var frame=sample(a,action,feet,base.size(),age,delta);
        return new BladePose(base,new DuelPose(path,frame,base.size(),feet));
    }

    @Override public BipedSize size() { return base.size(); }

    @Override public void lerpPart(int part,float delta,double[] t,Quaternionf q) {
        pose.lerpPart(part,delta,t,q);
        double mix=1-pose.frame.weight();
        if (mix<=0) return;
        double[] old=new double[3];
        Quaternionf rotation=new Quaternionf();
        base.lerpPart(part,delta,old,rotation);
        for (int i=0;i<3;i++) t[i]+=(old[i]-t[i])*mix;
        q.slerp(rotation,(float)mix);
    }

    static boolean place(PoseSource source, PoseStack matrices, Vector3f grip, net.minecraft.world.item.Item item) {
        if (!(source instanceof BladePose duel)) return false;
        var blade=duel.pose.frame.blade();
        Vec3 dir=blade.tip().subtract(blade.hand());
        float length=(float)dir.length();
        if (duel.base instanceof DuelPose held && duel.pose.frame.weight()<1) {
            Vec3 old=held.frame.blade().tip().subtract(held.frame.blade().hand());
            dir=old.lerp(dir,duel.pose.frame.weight());
        }
        placeWeapon(matrices,grip,dir,length,DuelWeapon.of(item));
        return true;
    }

    static void placeWeapon(PoseStack matrices,Vector3f grip,Vec3 dir,float length,DuelWeapon weapon) {
        matrices.translate(grip.x,grip.y,grip.z);
        // Face the broad side of the sprite across the swing plane, even for vertical cuts.
        float yaw=(float)Math.atan2(-dir.x,-dir.z);
        float pitch=(float)Math.atan2(dir.y,dir.horizontalDistance());
        matrices.mulPose(new Quaternionf().rotationY(yaw).rotateX(pitch).rotateY((float)Math.PI/2));
        if (weapon==DuelWeapon.TRIDENT) {
            // The built-in trident model runs along Y, with its center tine at -4 px.
            // Undo ItemRenderer's half-block offset and grip it at +19 px.
            matrices.mulPose(new Quaternionf().rotateZ(-(float)Math.PI/2));
            float scale=length*16/23;
            matrices.scale(scale,scale,scale);
            matrices.translate(.5,.5+19.0/16,.5);
        } else {
            float span=switch (weapon) {
                case PIKE, LANCE, GLAIVE -> .89f;
                case GREAT_AXE -> .81f;
                default -> 1.06f;
            };
            // The axe edge sits above the sprite diagonal. Roll around the haft
            // so the edge, not the poll, leads the descending arc.
            if (weapon==DuelWeapon.AXE || weapon==DuelWeapon.GREAT_AXE)
                matrices.mulPose(new Quaternionf().rotationX((float)Math.PI));
            matrices.translate(length*.32,0,0);
            matrices.mulPose(new Quaternionf().rotateZ(-(float)Math.PI/4));
            float scale=length/span;
            matrices.scale(scale,scale,scale);
        }
    }
}
