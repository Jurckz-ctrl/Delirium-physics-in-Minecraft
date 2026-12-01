package dev.ragdoll.forge.body;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class BleedingTest {
    @Test void woundFollowsDetachedPartTranslationAndRotation() {
        double[] pose=new double[70];
        for(int part=0;part<10;part++)pose[part*7+6]=1;
        pose[14]=12;pose[15]=64;pose[16]=-3;
        assertArrayEquals(new double[]{12.2,64.1,-2.7},Bleeding.world(pose,2,new double[]{.2,.1,.3}),1e-9);
        pose[17]=0;pose[18]=1;pose[19]=0;pose[20]=0;
        assertArrayEquals(new double[]{11.8,64.1,-3.3},Bleeding.world(pose,2,new double[]{.2,.1,.3}),1e-9);
    }
}
