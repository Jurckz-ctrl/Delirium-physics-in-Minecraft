package dev.ragdoll.forge.body;

import org.junit.jupiter.api.Test;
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
}
