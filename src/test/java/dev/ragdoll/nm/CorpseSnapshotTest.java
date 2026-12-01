package dev.ragdoll.nm;

import dev.ragdoll.physics.BipedSize;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class CorpseSnapshotTest {
    @Test void fullSnapshotRestoresIntactAndSeveredBodiesAtBothSizes() {
        for(var size:BipedSize.values()) for(boolean severed:new boolean[]{false,true}) {
            NmBody a=NmBody.takeOver(NmBodyTest.nm(),new double[]{0.5,64,0.5},90,0,0,0,new double[3],NmBodyTest.floor(),size);
            NmBody b=NmBody.takeOver(NmBodyTest.nm(),new double[]{4.5,64,2.5},0,0,0,0,new double[3],NmBodyTest.floor(),size);
            try {
                a.startWalking();NmBodyTest.run(a,15,0);
                if(severed) {a.severLimb(2);a.severLimb(8);}
                a.die();NmBodyTest.run(a,30,0);
                double[] saved=a.saveBodyState(), pose=a.renderState();
                b.restoreBodyState(a.severedMask(),saved);b.die();
                assertArrayEquals(saved,b.saveBodyState(),1e-4);
                assertArrayEquals(pose,b.renderState(),1e-4);
                NmBodyTest.run(b,20,0);assertTrue(b.finite());assertEquals(a.severedMask(),b.severedMask());
                assertFalse(b.shouldGetUp(1));
            } finally {a.destroy();b.destroy();}
        }
    }
}
