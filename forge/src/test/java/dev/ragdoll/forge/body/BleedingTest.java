package dev.ragdoll.forge.body;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class BleedingTest {
    @Test void bleedingSlowsAndStopsWithBoundedDamageDuration() {
        assertEquals(200,Bleeding.duration(-1));
        assertEquals(200,Bleeding.duration(Float.NaN));
        assertEquals(600,Bleeding.duration(Float.POSITIVE_INFINITY));
        assertEquals(600,Bleeding.duration(Float.MAX_VALUE));
        assertEquals(300,Bleeding.duration(5));
        assertEquals(3,Bleeding.interval(600,600));
        assertEquals(20,Bleeding.interval(0,600));
        assertEquals(1,Bleeding.intensity(600,600));
        assertEquals(0,Bleeding.intensity(0,600));
        for(int left=1;left<600;left++) {
            assertTrue(Bleeding.intensity(left,600)<=Bleeding.intensity(left+1,600));
            assertTrue(Bleeding.interval(left,600)>=Bleeding.interval(left+1,600));
        }
    }
    @Test void woundFollowsDetachedPartTranslationAndRotation() {
        double[] pose=new double[70];
        for(int part=0;part<10;part++)pose[part*7+6]=1;
        pose[14]=12;pose[15]=64;pose[16]=-3;
        assertArrayEquals(new double[]{12.2,64.1,-2.7},Bleeding.world(pose,2,new double[]{.2,.1,.3}),1e-9);
        pose[17]=0;pose[18]=1;pose[19]=0;pose[20]=0;
        assertArrayEquals(new double[]{11.8,64.1,-3.3},Bleeding.world(pose,2,new double[]{.2,.1,.3}),1e-9);
    }
}
