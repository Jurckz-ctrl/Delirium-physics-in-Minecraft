package dev.ragdoll.nm;
import dev.ragdoll.pose.M;
import java.util.Random;
import static org.junit.jupiter.api.Assertions.*;
class QuaternionRotationTest {
@org.junit.jupiter.api.Test
void scalarQuaternionRotationPreservesOriginalArithmetic() {
      Random random=new Random(17);
      for(int i=0;i<1000;i++) {
         double[] q={random.nextDouble(),random.nextDouble(),random.nextDouble(),random.nextDouble()};
         double[] v={random.nextDouble()*100,random.nextDouble()*100,random.nextDouble()*100};
         double[] u={q[0],q[1],q[2]},t=M.mul(M.cross(u,v),2);
         assertArrayEquals(M.add(M.add(v,M.mul(t,q[3])),M.cross(u,t)),M.rot(q,v),0);
      }
   }
}
