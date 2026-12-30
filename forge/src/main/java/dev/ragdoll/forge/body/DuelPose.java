package dev.ragdoll.forge.body;

import dev.ragdoll.entity.PoseSource;
import dev.ragdoll.physics.BipedSize;
import dev.ragdoll.physics.Skeleton;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import static dev.ragdoll.forge.body.BladeMotion.*;
import static dev.ragdoll.physics.Skeleton.*;

/** One kinematic rig for the drawn hands, collision segments and the opponent's exposed boxes.
 * The root follows actual travel. Local +X points right and -Z points forward. */
public final class DuelPose implements PoseSource {
    public record Blade(Vec3 hand, Vec3 tip) {
        public Vec3 at(double t) { return hand.lerp(tip,t); }
    }
    public record Path(BladeMotion move, float yaw, float slope, float length, boolean left) {
        public Vec3 forward() { return new Vec3(-Math.sin(yaw),0,-Math.cos(yaw)); }

        public Frame sample(Vec3 feet, BipedSize size, double age) {
            double scale = size.body;
            int hand = left ? -1 : 1;
            double weight = ease(age / Math.min(2, Math.max(1,move.windup))) * ease((move.total-age)/3);
            double load = ease(age / Math.max(1,move.windup));
            double across = ease((age-move.windup) / Math.max(1,move.end-move.windup));
            double recover = ease((age-move.end) / Math.max(1,move.total-move.end));
            double drive = ease((age-move.windup+1.5)/(move.end-move.windup+.5)) * (1-recover);
            double wind = load*(1-across);
            double follow = across*(1-recover);
            double side = move == SLASH ? -1 : 1;
            double coil = -(move.cuts() ? side*(move==CHOP?.32:.66) : .29)*(wind-follow);
            double step = drive, lean = .06 + drive*.21 - wind*.1;
            double shift = drive*.105 - wind*.065;
            double lateral = 0;
            // Weapon aim and wrist path are independent of the torso twist.
            double x = .23, y = 1.19, z = .37, dx = -.28, dy = .58, dz = .8;
            if (move.cuts()) {
                double arc = (1-2*across)*side;
                double sweep = (move==CHOP?.28:1.25)*arc;
                double pitch = move==CHOP ? 1.32-2.27*across : move==SWING ? .77-1.38*across : .06;
                x = .12 + .38*Math.sin(sweep);
                y = 1.18 + .49*Math.sin(pitch);
                z = .34 + .32*Math.cos(sweep)*Math.cos(pitch);
                dx = Math.sin(sweep)-.15;
                dy = Math.sin(pitch)+slope;
                dz = Math.cos(sweep)*Math.cos(pitch);
            } else if (move.pierces()) {
                // Bring both points onto the centre line before extending the elbow.
                x = .055+.075*wind;
                y = 1.17+.09*drive;
                z = .30-.18*wind+.51*drive;
                dx = -.13-.05*wind;
                dy = slope+.2*wind;
                dz = 1;
            } else if (move==GUARD) {
                x=.32; y=.90; z=.49; dx=-.73; dy=.68; dz=.09;
                coil=.15; lean=.08; shift=-.04; step=.25;
            } else if (move==EVADE || move==PARRY) {
                double retreat = Math.sin(Math.PI*Math.min(1,age/move.total));
                step=-retreat; shift=-.10*retreat; lean=-.21*retreat;
                lateral = move==EVADE ? -.13*hand*retreat : 0;
                coil=-.4*retreat;
                x=.28+.13*retreat; y=1.24+.23*retreat; z=.29;
                dx=.34; dy=.94; dz=.15;
            }
            Quaternionf facing = new Quaternionf().rotationY(yaw);
            Quaternionf chest = new Quaternionf(facing).rotateY((float)(hand*coil)).rotateX((float)-lean);
            Vec3 hip = feet.add(rotate(facing, new Vec3(lateral,.70-.058*load*(1-recover)-.025*drive,-shift).scale(scale)));
            Vec3 neck = hip.add(rotate(chest,new Vec3(0,.75*scale,0)));
            Vec3 shoulder = neck.add(rotate(chest,new Vec3(hand*.3125,-.125,0).scale(scale)));
            Vec3 wrist = feet.add(rotate(facing,new Vec3(hand*x,y+Math.max(-.33,Math.min(.21,slope*.46)),-z).scale(scale)));
            wrist = limit(shoulder,wrist,.65*scale);
            Vec3 direction = rotate(facing,new Vec3(hand*dx,dy,-dz)).normalize();
            Vec3 ready = rotate(facing,new Vec3(-.24*hand,.65,-.72)).normalize();
            double extend = move.attacks() ? load*(1-recover) : weight;
            direction = ready.lerp(direction,extend).normalize();
            wrist = limit(shoulder,feet.add(rotate(facing,new Vec3(hand*.26,1.14,-.33).scale(scale))).lerp(wrist,extend),.65*scale);
            return new Frame(hip,neck,chest,facing,new Blade(wrist,wrist.add(direction.scale(length))),step,weight,hand);
        }
    }

    public record Frame(Vec3 hip, Vec3 neck, Quaternionf chest, Quaternionf facing, Blade blade,
                        double step, double weight, int hand) {}

    private final double[] state = new double[7*PARTS];
    private final BipedSize size;
    public final Frame frame;

    public DuelPose(Path path, Frame frame, BipedSize size, Vec3 feet) {
        this.frame=frame;
        this.size=size;
        double s=size.body;
        set(BODY,frame.neck,frame.chest);
        set(HEAD,frame.neck,new Quaternionf(frame.facing).rotateX((float)Math.atan(path.slope)));
        for(int sign : new int[]{1,-1}) {
            boolean main = sign==frame.hand;
            Vec3 shoulder=frame.neck.add(rotate(frame.chest,new Vec3(sign*.3125,-.125,0).scale(s)));
            Vec3 target=main ? frame.blade.hand : path.move==SPEAR ? frame.blade.at(.17)
                    : frame.hip.add(rotate(frame.facing,new Vec3(sign*.27,.43,-.34+.16*frame.step).scale(s)));
            int arm=sign==1 ? R_UARM : L_UARM;
            chain(arm,shoulder,target,rotate(frame.facing,new Vec3(sign*.54,-1,.42)),
                    new Vec3(sign*.375,-.75,-.125).scale(s));
            int leg=sign==1 ? R_THIGH : L_THIGH;
            Vec3 socket=frame.hip.add(rotate(frame.chest,new Vec3(sign*1.9/16,0,0).scale(s)));
            double lead=main ? 1 : -1;
            double lift=main ? .065*Math.sin(Math.PI*Math.abs(frame.step)) : 0;
            Vec3 foot=feet.add(rotate(frame.facing,new Vec3(sign*.18,lift,-lead*(.11+.17*frame.step)).scale(s)));
            chain(leg,socket,foot,rotate(frame.facing,new Vec3(sign*.13,0,-1)),
                    new Vec3(sign*1.9/16,-1.5,0).scale(s));
        }
    }

    private Vec3 joint(int part) {
        double[] p=Skeleton.JOINT_CENTER[part];
        return new Vec3(-p[0],-p[1],p[2]).scale(size.body/16);
    }

    // Solve a two-link chain using the cosine rule. Pole selects the elbow/knee side.
    private void chain(int part, Vec3 socket, Vec3 goal, Vec3 pole, Vec3 end) {
        Vec3 root=joint(part), hinge=joint(part+1);
        double a=root.distanceTo(hinge), b=hinge.distanceTo(end);
        Vec3 axis=goal.subtract(socket).normalize();
        double d=Math.max(Math.abs(a-b)+1e-5,Math.min(a+b-1e-5,goal.distanceTo(socket)));
        double along=(d*d+a*a-b*b)/(2*d);
        Vec3 bend=pole.subtract(axis.scale(axis.dot(pole))).normalize();
        Vec3 middle=socket.add(axis.scale(along)).add(bend.scale(Math.sqrt(Math.max(0,a*a-along*along))));
        Vec3 tip=socket.add(axis.scale(d));
        orient(part,socket,root,hinge.subtract(root),middle.subtract(socket));
        orient(part+1,middle,hinge,end.subtract(hinge),tip.subtract(middle));
    }

    private void orient(int part, Vec3 world, Vec3 local, Vec3 from, Vec3 to) {
        Vec3 start=rotate(frame.facing,from);
        Quaternionf q=new Quaternionf().rotationTo((float)start.x,(float)start.y,(float)start.z,
                (float)to.x,(float)to.y,(float)to.z).mul(frame.facing);
        set(part,world.subtract(rotate(q,local)),q);
    }
    private static Vec3 limit(Vec3 a, Vec3 b, double length) {
        Vec3 delta=b.subtract(a);
        return delta.lengthSqr()>length*length ? a.add(delta.normalize().scale(length)) : b;
    }
    private static Vec3 rotate(Quaternionf q, Vec3 v) {
        var p=new Vector3f((float)v.x,(float)v.y,(float)v.z).rotate(q);
        return new Vec3(p.x,p.y,p.z);
    }
    private void set(int part, Vec3 t, Quaternionf q) {
        int i=part*7;
        state[i]=t.x; state[i+1]=t.y; state[i+2]=t.z;
        state[i+3]=q.x; state[i+4]=q.y; state[i+5]=q.z; state[i+6]=q.w;
    }
    double[] state() { return state; }
    @Override public BipedSize size() { return size; }
    @Override public void lerpPart(int part,float delta,double[] t,Quaternionf q) {
        int i=part*7;
        System.arraycopy(state,i,t,0,3);
        q.set((float)state[i+3],(float)state[i+4],(float)state[i+5],(float)state[i+6]);
    }
}
