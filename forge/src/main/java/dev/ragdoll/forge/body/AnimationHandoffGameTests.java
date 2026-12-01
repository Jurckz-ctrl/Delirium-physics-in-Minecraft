package dev.ragdoll.forge.body;

import dev.ragdoll.forge.AnimationOptions;
import net.minecraft.gametest.framework.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("activeragdoll")
@PrefixGameTestTemplate(false)
public final class AnimationHandoffGameTests {
    private static boolean previous;
    @BeforeBatch(batch="animated_handoff")
    public static void enable(net.minecraft.server.level.ServerLevel level) {
        previous=AnimationOptions.ENABLED.get();AnimationOptions.ENABLED.set(true);
    }
    @AfterBatch(batch="animated_handoff")
    public static void restore(net.minecraft.server.level.ServerLevel level) {AnimationOptions.ENABLED.set(previous);}
    @GameTest(template="empty5x5",timeoutTicks=80,batch="animated_handoff")
    public static void animationHandsPoseToPhysicsAtBothSizes(GameTestHelper helper) {
        for(int x=0;x<5;x++)for(int z=0;z<5;z++)helper.setBlock(new BlockPos(x,0,z),Blocks.STONE);
        var adult=helper.spawn(EntityType.ZOMBIE,new BlockPos(1,1,2));
        var baby=helper.spawn(EntityType.ZOMBIE,new BlockPos(3,1,2));baby.setBaby(true);
        adult.setNoAi(true);baby.setNoAi(true);
        helper.runAfterDelay(3,()->{
            for(var mob:java.util.List.of(adult,baby)) {
                helper.assertTrue(!BodyManager.hasBody(mob),"idle animation allocated physics");
                mob.xo=mob.getX()-.025;mob.yo=mob.getY();mob.zo=mob.getZ();
                var host=BodyManager.ensure(mob,helper.getLevel());
                helper.assertTrue(host!=null,"handoff did not create physics");
                helper.assertTrue(host.body.finite(),"nonfinite handed off pose");
                helper.assertTrue(Math.abs(host.body.hipsMc()[0]-mob.getX())<.03,"handoff displaced hips");
                helper.assertTrue(Math.abs(host.body.motionMc()[0]-.5)<.2,"handoff lost incoming velocity");
                helper.assertTrue(host.body.size()==(mob.isBaby()?dev.ragdoll.physics.BipedSize.BABY:dev.ragdoll.physics.BipedSize.ADULT),"handoff lost baby scale");
            }
            helper.succeed();
        });
    }
}
