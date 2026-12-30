package dev.ragdoll.forge.body;

import dev.ragdoll.entity.PoseSource;
import dev.ragdoll.physics.BipedSize;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import static dev.ragdoll.forge.body.BladeMotion.ease;
import static dev.ragdoll.physics.Skeleton.*;

/** Contact in scaled bone space, shared by the weapon and the struck character. */
public record BladeHit(int part, Vec3 local, Vec3 inset, Vec3 force, float phase, float fraction) {
    public static final int REACTION_TICKS=9;

    // A sweep often first touches a corner. Limit the edge's travel to the interior of this box.
    static Vec3 cutInset(int part, Vec3 local, double scale, Vec3 edge, double depth) {
        double[] delta={edge.x,edge.y,edge.z};
        double[] origin={local.x,local.y,local.z};
        for (int i=0;i<3;i++) {
            double low=LMIN[part][i]*scale, high=LMAX[part][i]*scale;
            double margin=Math.min(depth*.45,(high-low)*.28);
            double p=origin[i]+delta[i]*depth;
            delta[i]=Math.max(low+margin,Math.min(high-margin,p))-origin[i];
        }
        Vec3 into=new Vec3(delta[0],delta[1],delta[2]);
        return into.length()>depth ? into.normalize().scale(depth) : into;
    }

    public Vec3 anchor(PoseSource pose,float delta) {
        double[] t=new double[3];
        Quaternionf q=new Quaternionf();
        pose.lerpPart(part,delta,t,q);
        return new Vec3(t[0],t[1],t[2]).add(rotate(q,local.add(inset)));
    }

    public double release(BladeMotion move) {
        return Math.min(move.total-phase-1,move==BladeMotion.CHOP ? 7 : move.pierces() ? 6 : 4.5);
    }

    /** Additional give for an upright fighter. Pivot the whole upper chain about the pelvis,
     * then move the struck arm or head about its own joint. Feet stay on the physics pose. */
    public PoseSource react(PoseSource base, float delta, double age) {
        if (age<0 || age>=REACTION_TICKS) return base;
        double pulse=ease((age+.35)/1.65)*(1-ease((age-2)/(REACTION_TICKS-2)));
        Vec3 axis=new Vec3(force.z,0,-force.x).normalize();
        if (axis.lengthSqr()<.5) return base;
        double[] t=new double[3];
        Quaternionf q=new Quaternionf();
        base.lerpPart(BODY,delta,t,q);
        Vec3 neck=new Vec3(t[0],t[1],t[2]);
        Vec3 hips=neck.add(rotate(q,new Vec3(0,-.75*base.size().body,0)));
        if (neck.y-hips.y<.42*base.size().body) return base;
        double power=pulse*force.length();
        boolean arm=part>=R_UARM && part<=L_LARM;
        double angle=part>=R_THIGH ? .13 : arm ? .16 : .26;
        Quaternionf tilt=turn(axis,angle*power);
        int upper=part & ~1;
        Vec3 pivot=arm ? neck.add(rotate(q,new Vec3(upper==R_UARM?.3125:-.3125,-.125,0).scale(base.size().body))) : neck;
        Quaternionf flinch=turn(axis, (arm ? -.48 : part==HEAD ? .26 : .08)*power);
        return new PoseSource() {
            @Override public BipedSize size() { return base.size(); }
            @Override public void lerpPart(int bone,float tick,double[] pos,Quaternionf rot) {
                base.lerpPart(bone,tick,pos,rot);
                if (bone>=R_THIGH) return;
                Vec3 origin=new Vec3(pos[0],pos[1],pos[2]);
                if (arm ? (bone & ~1)==upper : bone==HEAD) {
                    origin=pivot.add(rotate(flinch,origin.subtract(pivot)));
                    rot.premul(flinch);
                }
                origin=hips.add(rotate(tilt,origin.subtract(hips)));
                rot.premul(tilt);
                pos[0]=origin.x; pos[1]=origin.y; pos[2]=origin.z;
            }
        };
    }

    private static Quaternionf turn(Vec3 axis,double angle) {
        return new Quaternionf().rotationAxis((float)angle,(float)axis.x,(float)axis.y,(float)axis.z);
    }
    private static Vec3 rotate(Quaternionf q, Vec3 v) {
        var p=new Vector3f((float)v.x,(float)v.y,(float)v.z).rotate(q);
        return new Vec3(p.x,p.y,p.z);
    }
}
