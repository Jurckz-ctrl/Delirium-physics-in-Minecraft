package dev.ragdoll.forge.body;

import dev.ragdoll.physics.BipedSize;
import dev.ragdoll.physics.Skeleton;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class DuelPoseTest {
    private static Vec3 point(DuelPose pose,int part,double x,double y,double z) {
        var q=new Quaternionf();
        double[] origin=new double[3];
        pose.lerpPart(part,1,origin,q);
        var p=new Vector3f((float)x,(float)y,(float)z).mul((float)pose.size().body/16).rotate(q);
        assertEquals(1,q.lengthSquared(),1e-5);
        return new Vec3(origin[0]+p.x,origin[1]+p.y,origin[2]+p.z);
    }

    @Test void gripAndJointsStayAttachedAcrossSweeps() {
        Vec3 base=new Vec3(11602,64,-5234);
        for (BipedSize size:BipedSize.values()) for (boolean left:new boolean[]{false,true}) {
            for (BladeMotion motion:BladeMotion.values()) {
                if (motion==BladeMotion.STOP) continue;
                var path=new DuelPose.Path(motion,2.42f,-.25f,(float)(1.1*size.body),left);
                for(double t=0;t<=motion.total;t+=.5) {
                    var frame=path.sample(base,size,t);
                    DuelPose pose=new DuelPose(path,frame,size,base);
                    assertEquals(path.length(),frame.blade().hand().distanceTo(frame.blade().tip()),1e-6);
                    Vec3 hand=point(pose,left?Skeleton.L_LARM:Skeleton.R_LARM,left?-6:6,-12,-2);
                    assertEquals(0,frame.blade().hand().distanceTo(hand),1e-5,motion+" hand @ "+t);
                    for(int part=2;part<Skeleton.PARTS;part++) {
                        double[] j=Skeleton.JOINT_CENTER[part];
                        Vec3 joint=point(pose,part,-j[0],-j[1],j[2]);
                        Vec3 parent=point(pose,Skeleton.PARENT[part],-j[0],-j[1],j[2]);
                        assertEquals(0,joint.distanceTo(parent),1e-5,motion+" joint "+part);
                    }
                }
            }
        }
    }

    @Test void bladeDoesNotTeleportWithOpponent() {
        var path=new DuelPose.Path(BladeMotion.SLASH,0,0,1.12f,false);
        var start=path.sample(Vec3.ZERO,BipedSize.ADULT,4);
        var mid=path.sample(Vec3.ZERO,BipedSize.ADULT,6);
        var end=path.sample(Vec3.ZERO,BipedSize.ADULT,8);
        assertTrue(start.blade().tip().x<-.55 && end.blade().tip().x>.55);
        assertTrue(mid.blade().tip().z < -1.6);
        assertTrue(mid.hip().z<start.hip().z);
    }
}
