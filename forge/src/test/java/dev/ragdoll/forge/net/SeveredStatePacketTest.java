package dev.ragdoll.forge.net;

import dev.ragdoll.forge.body.AnimationFrames;
import dev.ragdoll.forge.body.ImpactMaterial;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class SeveredStatePacketTest {
   @Test void directedSlashPreservesIncomingVelocityAndSweepSeparately() {
      var sweep = new net.minecraft.world.phys.Vec3(-.7, -.6, .4).normalize();
      var message = new Net.Blood(new ResourceLocation("overworld"), 2, 4, -6,
              .15f, .24f, -.02f, 6, 735, Net.Burst.SLASH, ImpactMaterial.BLOOD, sweep);
      var buffer = new FriendlyByteBuf(Unpooled.buffer());
      try {
         message.write(buffer);
         var decoded = Net.Blood.read(buffer);
         assertEquals(1, sweep.dot(decoded.sweep()), .0001);
         assertEquals(message.vx(), decoded.vx());
         assertEquals(message.vy(), decoded.vy());
         assertEquals(message.vz(), decoded.vz());
         assertEquals(0, buffer.readableBytes());
      } finally {
         buffer.release();
      }
   }

   @Test void impactBurstPreservesMaterialAndMistStyle() {
      assertEquals(0, Net.Burst.IMPACT.ordinal());
      assertEquals(1, Net.Burst.RUNOFF.ordinal());
      for (Net.Burst burst : Net.Burst.values()) for (ImpactMaterial material : ImpactMaterial.values()) {
         var message = new Net.Blood(new ResourceLocation("overworld"), 2, 4, -6,
                 .15f, .24f, -.02f, 12, 735, burst, material);
         var buffer = new FriendlyByteBuf(Unpooled.buffer());
         try {
            message.write(buffer);
            assertEquals(message, Net.Blood.read(buffer));
            assertEquals(0, buffer.readableBytes());
         } finally {
            buffer.release();
         }
      }
   }

   @Test void animationGaitPreservesBothFramesYawAndGunReadiness() {
      var gait = new AnimationFrames.Gait(12.5f, 13.25f, .75f, 179, -178, .25f, true);
      var message = new Net.AnimationGait(123, gait);
      var buffer = new FriendlyByteBuf(Unpooled.buffer());
      try {
         message.write(buffer);
         assertEquals(message, Net.AnimationGait.read(buffer));
         assertEquals(0, buffer.readableBytes());
      } finally {
         buffer.release();
      }
   }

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
