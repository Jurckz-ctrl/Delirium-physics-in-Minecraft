package dev.ragdoll.forge.body;

import dev.ragdoll.physics.BipedSize;
import dev.ragdoll.physics.Skeleton;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class BloodRunoffTest {
    private double[] pose() {
        double[] state=new double[70];
        for(int p=0;p<10;p++)state[p*7+6]=1;
        return state;
    }
    @Test void trailCrossesConnectedClothingAndEndsUnderFoot() {
        for(var size:BipedSize.values()) {
            var state=pose();
            var point=BloodRunoff.start(Skeleton.BODY,new double[]{-2,2,-2});
            boolean thigh=false,shin=false;
            for(int i=0;i<BloodRunoff.MAX_STEPS;i++) {
                var next=BloodRunoff.next(point,state,size,0);
                if(next==null)break;
                assertTrue(BloodRunoff.world(next,state,size,0)[1]<=BloodRunoff.world(point,state,size,0)[1]+1e-9);
                assertNotNull(BloodRunoff.load(next.save()));
                point=next;
                thigh|=point.part()==Skeleton.R_THIGH;
                shin|=point.part()==Skeleton.R_SHIN;
            }
            assertTrue(thigh);assertTrue(shin);
            assertTrue(BloodRunoff.normal(point,state)[1]<-.9);
        }
    }
    @Test void severedOrDistantLegCannotReceiveRunoff() {
        var point=BloodRunoff.start(Skeleton.BODY,new double[]{-2,12,-2});
        var state=pose();
        int mask=(1<<Skeleton.R_THIGH)|(1<<Skeleton.L_THIGH);
        var next=BloodRunoff.next(point,state,BipedSize.ADULT,mask);
        assertTrue(next==null || next.part()==Skeleton.BODY);
        state[Skeleton.R_THIGH*7]=10;state[Skeleton.L_THIGH*7]=-10;
        next=BloodRunoff.next(point,state,BipedSize.ADULT,0);
        assertTrue(next==null || next.part()==Skeleton.BODY);
    }
    @Test void invertedBodyFollowsWorldGravity() {
        var state=pose();
        for(int p=0;p<10;p++){state[p*7+5]=1;state[p*7+6]=0;}
        var point=BloodRunoff.start(Skeleton.BODY,new double[]{-2,6,-2});
        var next=BloodRunoff.next(point,state,BipedSize.ADULT,0);
        assertNotNull(next);assertTrue(next.y()<point.y());
    }
    @Test void upwardSurfacePoolsAndMalformedSurfaceIsRejected() {
        var point=BloodRunoff.start(Skeleton.HEAD,new double[]{0,-8,0});
        assertNull(BloodRunoff.next(point,pose(),BipedSize.ADULT,0));
        var tag=point.save();tag.putDouble("X",Double.NaN);
        assertNull(BloodRunoff.load(tag));
        tag=point.save();tag.putInt("Face",9);assertNull(BloodRunoff.load(tag));
    }
}
