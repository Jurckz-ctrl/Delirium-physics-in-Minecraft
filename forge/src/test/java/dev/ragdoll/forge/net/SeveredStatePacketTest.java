package dev.ragdoll.forge.net;

import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class SeveredStatePacketTest {
   @Test void lateTrackingReceivesMaskAndFullDetachedPose() {
      double[] pose=new double[70];for(int i=0;i<70;i++)pose[i]=i%7<3?10000000+i*.125:(float)(i*.01);
      FriendlyByteBuf buffer=new FriendlyByteBuf(Unpooled.buffer());
      try {
         new Net.State(123,pose,true,7,0x30c).write(buffer);
         Net.State restored=Net.State.read(buffer);
         assertEquals(123,restored.id());assertEquals(0x30c,restored.severed());
         assertArrayEquals(pose,restored.state(),0);assertEquals(0,buffer.readableBytes());
      } finally {buffer.release();}
   }
}
