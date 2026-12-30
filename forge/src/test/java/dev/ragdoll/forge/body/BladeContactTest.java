package dev.ragdoll.forge.body;

import org.junit.jupiter.api.Test;
import net.minecraft.world.phys.Vec3;
import static org.junit.jupiter.api.Assertions.*;

class BladeContactTest {
    private final double[] min = {-1,-1,-1}, max = {1,1,1};

    @Test void exitsOppositeFaceAtBodyScale() {
        assertEquals(1, BladeContact.thickness(new double[]{1,0,0}, new double[]{-1,0,0}, min,max,.5), 1e-8);
    }

    @Test void grazingRayLeavesThroughSide() {
        assertEquals(.125, BladeContact.thickness(new double[]{-1,.9,0}, new double[]{.6,.8,0}, min,max,1), 1e-8);
        assertEquals(0, BladeContact.thickness(max, new double[]{1,0,0}, min,max,1));
    }

    @Test void weaponAndRemainingReachLimitPenetration() {
        assertEquals(.11, BladeContact.depth(true,10,.8),1e-8);
        assertEquals(.46, BladeContact.depth(false,10,.8),1e-8);
        assertEquals(.05, BladeContact.depth(false,10,1.5),1e-8);
        assertEquals(0, BladeContact.depth(false,10,2));
    }

    @Test void finiteWeaponSegmentsMustOverlap() {
        Vec3 a=Vec3.ZERO, b=new Vec3(1,0,0);
        assertNotNull(BladeContact.crossing(a,b,new Vec3(.5,0,-1),new Vec3(.5,0,1)));
        assertNotNull(BladeContact.crossing(a,b,new Vec3(.8,0,0),new Vec3(2,0,0)));
        assertNull(BladeContact.crossing(a,b,new Vec3(2,0,-1),new Vec3(2,0,1)));
        assertNull(BladeContact.crossing(a,b,new Vec3(.5,.4,-1),new Vec3(.5,.4,1)));
        assertNull(BladeContact.crossing(a,a,a,b));
    }

    @Test void onlyFastDeepTransverseCutsSever() {
        assertEquals(2,BladeContact.cutPart(3,-.4,.12,7,.85,8));
        assertEquals(6,BladeContact.cutPart(7,-1,.12,7,.85,8));
        assertEquals(-1,BladeContact.cutPart(3,-.4,.04,7,.85,8));
        assertEquals(-1,BladeContact.cutPart(3,-.4,.12,3,.85,8));
        assertEquals(-1,BladeContact.cutPart(3,-.4,.12,7,.1,8));
        assertEquals(0,BladeContact.cutPart(0,.04,.12,7,.85,8));
        assertEquals(-1,BladeContact.cutPart(0,.35,.12,7,.85,8));
        assertEquals(-1,BladeContact.cutPart(1,-.4,.12,7,.85,8));
    }

    @Test void actionsRecoverAndThrustsNeverCut() {
        var ready=CombatMotion.sample(CombatMotion.Action.READY,0,0,0);
        for (BladeMotion move:BladeMotion.values()) {
            assertEquals(ready,move.pose(ready,0));
            assertNotEquals(ready,move.pose(ready,move.duration()*.5f));
            assertEquals(ready,move.pose(ready,move.duration()));
            assertEquals(0,move.twist(move.duration()),1e-6);
            assertFalse(move.cuts() && move.pierces());
        }
    }
}
