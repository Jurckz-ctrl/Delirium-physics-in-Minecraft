package dev.ragdoll.forge.body;

import dev.ragdoll.forge.RagdollForge;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(RagdollForge.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TerrainCollisionGameTests {
    private TerrainCollisionGameTests() {}

    @GameTest(template = "empty5x5", timeoutTicks = 80, batch = "body_terrain")
    public static void downedZombieSuffocatesAtItsPhysicalHead(GameTestHelper helper) {
        var zombie = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, new BlockPos(2, 1, 2));
        zombie.setBaby(false);
        var level = helper.getLevel();
        var eyeBlock = BlockPos.containing(zombie.getEyePosition());
        level.setBlockAndUpdate(eyeBlock, Blocks.STONE.defaultBlockState());
        helper.assertTrue(zombie.isInWall(), "upright zombie must still suffocate");

        var body = BodyManager.ensure(zombie, level).body;
        var hips = HostEnvironment.vector(body.hipsMc());
        Vec3 head = HostEnvironment.vector(body.headCenterMc());
        Vec3 exposed = Vec3.atCenterOf(eyeBlock.below());
        body.followNavigation(HostEnvironment.xyz(hips.add(exposed.subtract(head))), new double[3]);
        helper.assertFalse(zombie.isInWall(), "the clear physical head must not suffocate under a low ceiling");

        var headBlock = BlockPos.containing(HostEnvironment.vector(body.headCenterMc()));
        helper.assertFalse(headBlock.equals(eyeBlock), "test requires different blocks for the two head positions");
        level.setBlockAndUpdate(eyeBlock, Blocks.AIR.defaultBlockState());
        level.setBlockAndUpdate(headBlock, Blocks.STONE.defaultBlockState());
        helper.assertTrue(zombie.isInWall(), "burying the physical head must still cause suffocation");
        helper.succeed();
    }

    @GameTest(template = "empty5x5", timeoutTicks = 80, batch = "body_terrain")
    public static void downedZombieCannotCrossWallsAndCanEscapeAnOverlap(GameTestHelper helper) {
        for (int x = 0; x < 5; x++) for (int z = 0; z < 5; z++) {
            helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
        }
        for (int y = 1; y <= 2; y++) for (int z = 0; z < 5; z++) {
            helper.setBlock(new BlockPos(2, y, z), Blocks.STONE);
        }
        var zombie = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, new BlockPos(1, 1, 2));
        zombie.setBaby(false);
        var level = helper.getLevel();
        double wall = helper.absolutePos(new BlockPos(2, 1, 2)).getX();
        var body = BodyManager.ensure(zombie, level).body;
        Vec3 from = HostEnvironment.vector(body.hipsMc());
        Vec3 swept = HostEnvironment.resolveBodyMovement(level, zombie, from, from.add(2, 0, .35), .34, .18);
        helper.assertTrue(swept.x < wall && Math.abs(swept.z - from.z - .35) < .001,
                "the body must stop at the wall and keep sliding along it");

        body.followNavigation(HostEnvironment.xyz(new Vec3(wall + .15, from.y, from.z)), new double[3]);
        helper.runAfterDelay(2, () -> {
            helper.assertTrue(body.hipsMc()[0] < wall, "the rig did not recover to the near side of the wall");
            helper.assertTrue(zombie.getX() < wall, "the vanilla entity followed the pose into the wall");
            helper.succeed();
        });
    }
}
