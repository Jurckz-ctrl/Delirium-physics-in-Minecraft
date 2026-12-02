package dev.ragdoll.forge.body;

import dev.ragdoll.physics.BipedSize;
import dev.ragdoll.physics.Skeleton;
import dev.ragdoll.pose.M;
import net.minecraft.nbt.CompoundTag;

/** Bounded gravity routing on the actual oriented segment surfaces, in model pixels. */
public final class BloodRunoff {
    public static final int MAX_STEPS = 48;
    private BloodRunoff() {}
    public record Point(int part, int face, int side, double x, double y, double z) {
        public double[] local() { return new double[]{x,y,z}; }
        public CompoundTag save() {
            var tag=new CompoundTag();tag.putInt("Part",part);tag.putInt("Face",face);tag.putInt("Side",side);
            tag.putDouble("X",x);tag.putDouble("Y",y);tag.putDouble("Z",z);return tag;
        }
    }
    public static Point start(int part,double[] model) {
        if(part<0 || part>=Skeleton.PARTS || model.length!=3)throw new IllegalArgumentException("Invalid blood surface");
        var p=model.clone();int face=0,side=1;double nearest=Double.POSITIVE_INFINITY;
        for(int axis=0;axis<3;axis++) {
            if(!Double.isFinite(p[axis]))throw new IllegalArgumentException("Nonfinite blood surface");
            p[axis]=Math.max(Skeleton.BOX_MIN[part][axis],Math.min(Skeleton.BOX_MAX[part][axis],p[axis]));
            for(int sign:new int[]{-1,1}) {
                double distance=Math.abs(p[axis]-(sign<0?Skeleton.BOX_MIN[part][axis]:Skeleton.BOX_MAX[part][axis]));
                if(distance<nearest){nearest=distance;face=axis;side=sign;}
            }
        }
        p[face]=side<0?Skeleton.BOX_MIN[part][face]:Skeleton.BOX_MAX[part][face];
        return new Point(part,face,side,p[0],p[1],p[2]);
    }
    public static Point load(CompoundTag tag) {
        int part=tag.getInt("Part"),face=tag.getInt("Face"),side=tag.getInt("Side");
        if(part<0 || part>=10 || face<0 || face>2 || Math.abs(side)!=1)return null;
        var p=new double[]{tag.getDouble("X"),tag.getDouble("Y"),tag.getDouble("Z")};
        for(int axis=0;axis<3;axis++) if(!Double.isFinite(p[axis]) || p[axis]<Skeleton.BOX_MIN[part][axis]-.001
                || p[axis]>Skeleton.BOX_MAX[part][axis]+.001)return null;
        if(Math.abs(p[face]-(side<0?Skeleton.BOX_MIN[part][face]:Skeleton.BOX_MAX[part][face]))>.001)return null;
        return new Point(part,face,side,p[0],p[1],p[2]);
    }
    public static double[] world(Point point,double[] pose,BipedSize size,double pad) {
        var p=point.local();p[point.face]+=point.side*pad;
        double scale=size.part(point.part)/16;
        int o=point.part*7;
        return M.add(new double[]{pose[o],pose[o+1],pose[o+2]},M.rot(
                new double[]{pose[o+3],pose[o+4],pose[o+5],pose[o+6]},new double[]{-p[0]*scale,-p[1]*scale,p[2]*scale}));
    }
    public static double[] normal(Point point,double[] pose) {
        var n=new double[3];n[point.face]=point.side*(point.face==2?1:-1);int o=point.part*7;
        return M.rot(new double[]{pose[o+3],pose[o+4],pose[o+5],pose[o+6]},n);
    }
    public static Point next(Point from,double[] pose,BipedSize size,int severed) {
        Point best=null;
        var origin=world(from,pose,size,0);
        double lowest=origin[1]-.002*size.body;
        for(int axis=0;axis<3;axis++) if(axis!=from.face) for(int direction:new int[]{-1,1}) {
            var p=from.local();p[axis]+=direction;int face=from.face,side=from.side;
            double min=Skeleton.BOX_MIN[from.part][axis],max=Skeleton.BOX_MAX[from.part][axis];
            if(p[axis]<min || p[axis]>max) {
                p[axis]=direction<0?min:max;
                p[face]-=side;face=axis;side=direction;
            }
            var candidate=new Point(from.part,face,side,p[0],p[1],p[2]);
            double y=world(candidate,pose,size,0)[1];
            if(y<lowest){lowest=y;best=candidate;}
            else if(best==null && Math.abs(y-origin[1])<1e-8
                    && normal(candidate,pose)[1]<-.15 && normal(from,pose)[1]>=-.15) {
                // A level hem/sole corner must turn onto its downward face before dripping.
                best=candidate;
            }
        }
        // Only touching, connected anatomical neighbours can receive runoff.
        for(int part=0;part<10;part++) {
            if(part==from.part || (severed & ((1<<part)|(1<<from.part)))!=0
                    || Skeleton.PARENT[part]!=from.part && Skeleton.PARENT[from.part]!=part)continue;
            int o=part*7;double[] q={pose[o+3],pose[o+4],pose[o+5],pose[o+6]};
            var offset=M.rot(M.qConj(q),M.sub(origin,new double[]{pose[o],pose[o+1],pose[o+2]}));
            double s=16/size.part(part);var model=new double[]{-offset[0]*s,-offset[1]*s,offset[2]*s};
            var projected=start(part,model);
            // At seams continue along the outer face instead of selecting its top cap.
            var incoming=M.rot(M.qConj(q),normal(from,pose));
            double alignment=-2;
            var clamped=projected.local();
            for(int axis=0;axis<3;axis++)for(int sign:new int[]{-1,1}) {
                double edge=sign<0?Skeleton.BOX_MIN[part][axis]:Skeleton.BOX_MAX[part][axis];
                double dot=incoming[axis]*sign*(axis==2?1:-1);
                if(Math.abs(clamped[axis]-edge)<1e-8 && dot>alignment) {
                    alignment=dot;projected=new Point(part,axis,sign,clamped[0],clamped[1],clamped[2]);
                }
            }
            for(int axis=0;axis<3;axis++)if(axis!=projected.face)for(int direction:new int[]{-1,1}) {
                var p=projected.local();p[axis]=Math.max(Skeleton.BOX_MIN[part][axis],Math.min(Skeleton.BOX_MAX[part][axis],p[axis]+direction));
                var candidate=new Point(part,projected.face,projected.side,p[0],p[1],p[2]);
                var at=world(candidate,pose,size,0);
                if(M.len(M.sub(at,origin))>.10*size.body || at[1]>=lowest)continue;
                best=candidate;lowest=at[1];
            }
        }
        return best;
    }
}
