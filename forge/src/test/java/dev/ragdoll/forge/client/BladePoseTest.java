package dev.ragdoll.forge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.ragdoll.forge.body.DuelWeapon;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class BladePoseTest {
    @Test void swordHasTwoEdgesAndAVisibleSpineAllTheWayToTheTip() {
        float length=(float)DuelWeapon.SWORD.length;
        var grip=new Vector3f(.25f,1.3f,-.4f);
        for (Vec3 dir:new Vec3[]{new Vec3(0,1,0),new Vec3(0,0,-1),new Vec3(-.04,-1,-.5)}) {
            var stack=new PoseStack();
            BladePose.placeSword(stack,grip,BladePose.swordRotation(dir,new Vector3f(1,0,0)),length);
            var tip=dir.normalize().scale(length).toVector3f().add(grip);
            boolean point=false,upper=false,lower=false,spine=false;
            for (var face:SwordMesh.FACES) {
                assertEquals(1,face.normal().length(),1e-5);
                for (var p:java.util.List.of(face.a(),face.b(),face.c(),face.d())) {
                    if (p.x<.7) continue;
                    upper|=p.y>.045; lower|=p.y<-.045; spine|=Math.abs(p.z)>.025;
                    if (p.x==1) {
                        point=true;
                        assertEquals(0,stack.last().pose().transformPosition(new Vector3f(p)).distance(tip),1e-5);
                    }
                }
            }
            org.junit.jupiter.api.Assertions.assertTrue(point && upper && lower && spine);
        }
    }

    @Test void swordTurnsFromRestThroughVerticalWithoutFlippingTheEdge() {
        var right=new Vector3f(1,0,0);
        var rest=new org.joml.Quaternionf().rotationY((float)Math.PI/2);
        for (double pitch:new double[]{0,1.56,Math.PI/2,1.58,-.72}) {
            var dir=new Vec3(0,Math.sin(pitch),-Math.cos(pitch));
            var turn=BladePose.swordRotation(dir,right);
            var halfway=new org.joml.Quaternionf(rest).slerp(turn,.5f);
            var tip=new Vector3f(1,0,0).rotate(halfway);
            assertEquals(Math.sin(pitch/2),tip.y,1e-5);
            assertEquals(-Math.cos(pitch/2),tip.z,1e-5);
            assertEquals(1,new Vector3f(0,0,1).rotate(halfway).x,1e-5);
        }
    }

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
