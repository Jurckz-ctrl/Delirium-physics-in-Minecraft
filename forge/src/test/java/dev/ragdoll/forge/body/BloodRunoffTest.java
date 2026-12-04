package dev.ragdoll.forge.body;

import dev.ragdoll.nm.McRig;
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
    @Test void runoffReachesTheOuterThighWhenTheHipBends() {
        for (var size : BipedSize.values()) {
            var bones = McRig.bipedPose(new double[]{0, 0, .75}, 0, 0, .6, 0);
            var state = McRig.renderState(bones, new double[3], size);
            for (int leg : new int[]{-1, 1}) {
                int thigh = leg < 0 ? Skeleton.R_THIGH : Skeleton.L_THIGH;
                for (int side : new int[]{-1, 1}) {
                    var point = new BloodRunoff.Point(Skeleton.BODY, 2, side, 2 * leg, 12, 2 * side);
                    var next = BloodRunoff.next(point, state, size, 0);
                    assertNotNull(next, () -> size + " " + point);
                    assertEquals(thigh, next.part());
                    assertEquals(2, next.face());
                    assertEquals(side, next.side());
                    assertTrue(BloodRunoff.world(next, state, size, 0)[1] < BloodRunoff.world(point, state, size, 0)[1]);
                }
            }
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
