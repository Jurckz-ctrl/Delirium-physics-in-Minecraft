package dev.ragdoll.forge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.ragdoll.forge.body.DuelWeapon;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class BladePoseTest {
    @Test void tridentTineTracksServerReachAfterBuiltinItemTransform() {
        var grip=new Vector3f(.25f,1.2f,-.4f);
        for (Vec3 dir:new Vec3[]{new Vec3(.2,.5,-1),new Vec3(-1,-.75,.25),new Vec3(0,1,0)}) {
            var stack=new PoseStack();
            float length=(float)DuelWeapon.TRIDENT.length;
            BladePose.placeWeapon(stack,grip,dir,length,DuelWeapon.TRIDENT);
            stack.translate(-.5,-.5,-.5);
            stack.scale(1,-1,-1);
            var matrix=stack.last().pose();
            var handle=matrix.transformPosition(new Vector3f(0,19f/16,0));
            var tine=matrix.transformPosition(new Vector3f(0,-4f/16,0));
            assertEquals(0,handle.distance(grip),1e-5);
            assertEquals(0,tine.distance(dir.normalize().scale(length).toVector3f().add(grip)),1e-5);
        }
    }
}
