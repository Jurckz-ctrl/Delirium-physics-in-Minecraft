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
import dev.ragdoll.physics.Skeleton;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.Mob;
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

    static boolean draw(PoseSource source, PoseStack matrices, Vector3f grip, LivingEntity entity,float delta,
                        net.minecraft.world.item.ItemStack stack,net.minecraft.client.renderer.MultiBufferSource buffers,int light) {
        var colors=SwordMesh.palette(stack.getItem());
        if (!(source instanceof BladePose duel)) {
            if (colors==null || !(entity instanceof Mob)) return false;
            placeSword(matrices,grip,restingSword(source,entity,delta),(float)(DuelWeapon.SWORD.length*source.size().body));
            SwordMesh.draw(matrices.last(),buffers,light,stack,colors);
            return true;
        }
        var blade=duel.pose.frame.blade();
        Vec3 dir=blade.tip().subtract(blade.hand());
        float length=(float)dir.length();
        if (duel.base instanceof DuelPose held && duel.pose.frame.weight()<1) {
            Vec3 old=held.frame.blade().tip().subtract(held.frame.blade().hand());
            dir=old.lerp(dir,duel.pose.frame.weight());
        }
        if (colors!=null) {
            var right=new Vector3f(1,0,0).rotate(duel.pose.frame.facing());
            var orientation=swordRotation(dir,right);
            if (duel.pose.frame.weight()<1 && !(duel.base instanceof DuelPose))
                orientation=restingSword(duel.base,entity,delta).slerp(orientation,(float)duel.pose.frame.weight());
            placeSword(matrices,grip,orientation,length);
            SwordMesh.draw(matrices.last(),buffers,light,stack,colors);
        } else {
            placeWeapon(matrices,grip,dir,length,DuelWeapon.of(stack.getItem()));
            Minecraft.getInstance().getItemRenderer().renderStatic(entity,stack,
                    net.minecraft.world.item.ItemDisplayContext.NONE,false,matrices,buffers,entity.level(),light,
                    net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY,entity.getId());
        }
        return true;
    }

    private static Quaternionf restingSword(PoseSource source,LivingEntity entity,float delta) {
        int arm=entity.getMainArm()==HumanoidArm.LEFT ? Skeleton.L_LARM : Skeleton.R_LARM;
        var rotation=new Quaternionf();
        source.lerpPart(arm,delta,new double[3],rotation);
        // Local +X runs along the blade, toward the front of the fist.
        return rotation.rotateY((float)Math.PI/2);
    }

    // Orient the cutting edges with the actor's vertical swing plane, even at the top
    // of the arc where a yaw derived from the tip would be unstable.
    static Quaternionf swordRotation(Vec3 dir,Vector3f right) {
        var axis=dir.toVector3f().normalize();
        var edge=new Vector3f(right).cross(axis);
        if (edge.lengthSquared()<1e-6f) edge.set(0,1,0).cross(axis);
        edge.normalize();
        var normal=new Vector3f(axis).cross(edge);
        var basis=new org.joml.Matrix3f().setColumn(0,axis).setColumn(1,edge).setColumn(2,normal);
        return new Quaternionf().setFromNormalized(basis);
    }

    static void placeSword(PoseStack matrices,Vector3f grip,Quaternionf orientation,float length) {
        matrices.translate(grip.x,grip.y,grip.z);
        matrices.mulPose(orientation);
        matrices.scale(length,length,length);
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
            matrices.translate(length*.32,0,0);
            matrices.mulPose(new Quaternionf().rotateZ(-(float)Math.PI/4));
            float scale=length/span;
            matrices.scale(scale,scale,weapon==DuelWeapon.SWORD ? scale*1.6f : scale);
        }
    }
}
