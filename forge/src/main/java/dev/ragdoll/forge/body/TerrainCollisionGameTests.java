package dev.ragdoll.forge.body;

import dev.ragdoll.forge.RagdollForge;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(RagdollForge.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TerrainCollisionGameTests {
    private TerrainCollisionGameTests() {}

    @GameTest(template = "empty5x5", timeoutTicks = 80, batch = "body_terrain")
    public static void downedZombieSuffocatesOnlyWhenItsBodyIsBuried(GameTestHelper helper) {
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
        var hipsBlock = BlockPos.containing(HostEnvironment.vector(body.hipsMc()));
        helper.assertFalse(hipsBlock.equals(headBlock), "test requires open space around the pelvis");
        helper.assertFalse(zombie.isInWall(), "a head clipping the wall must not suffocate a downed zombie");
        level.setBlockAndUpdate(hipsBlock, Blocks.STONE.defaultBlockState());
        helper.assertTrue(zombie.isInWall(), "an enclosed head and pelvis must still cause suffocation");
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

    @GameTest(template = "empty5x5", timeoutTicks = 40, batch = "body_terrain")
    public static void aClippedHeadCanMoveAwayFromTheWall(GameTestHelper helper) {
        for (int x = 0; x < 5; x++) for (int z = 0; z < 5; z++) {
            helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
        }
        var zombie = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, new BlockPos(2, 1, 2));
        zombie.setBaby(false);
        var level = helper.getLevel();
        var body = BodyManager.ensure(zombie, level).body;
        Vec3 head = HostEnvironment.vector(body.headCenterMc());
        BlockPos wall = BlockPos.containing(head).east();
        Vec3 embeddedHead = new Vec3(wall.getX() + .05, head.y, head.z);
        level.setBlockAndUpdate(wall, Blocks.STONE.defaultBlockState());
        Vec3 hips = HostEnvironment.vector(body.hipsMc());
        body.followNavigation(HostEnvironment.xyz(hips.add(embeddedHead.subtract(head))), new double[3]);
        helper.assertTrue(level.collidesWithSuffocatingBlock(zombie, AABB.ofSize(embeddedHead, .2, .2, .2)),
                "the fixture must put the head inside the wall");
        helper.succeedWhen(() -> {
            Vec3 currentHead = HostEnvironment.vector(body.headCenterMc());
            helper.assertFalse(level.collidesWithSuffocatingBlock(zombie, AABB.ofSize(currentHead, .2, .2, .2)),
                    "the physical head stayed inside the wall");
            helper.assertTrue(zombie.getHealth() == zombie.getMaxHealth(), "head clipping caused suffocation damage");
        });
    }

    @GameTest(template = "empty5x5", timeoutTicks = 40, batch = "body_terrain")
    public static void headSweepDoesNotPartiallyShiftBlockedPelvis(GameTestHelper helper) {
        var zombie = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, new BlockPos(3, 1, 2));
        zombie.setBaby(false);
        var level = helper.getLevel();
        var body = BodyManager.ensure(zombie, level).body;
        BlockPos headBlock = helper.absolutePos(new BlockPos(3, 2, 2));
        Vec3 head = HostEnvironment.vector(body.headCenterMc());
        Vec3 embedded = Vec3.atCenterOf(headBlock).add(-.31, 0, 0);
        Vec3 hips = HostEnvironment.vector(body.hipsMc()).add(embedded.subtract(head));
        body.followNavigation(HostEnvironment.xyz(hips), new double[3]);
        hips = HostEnvironment.vector(body.hipsMc());

        helper.setBlock(new BlockPos(3, 2, 2), Blocks.STONE);
        helper.setBlock(new BlockPos(2, 1, 2), Blocks.STONE);
        Vec3 before = embedded.add(-.4, 0, 0);
        helper.assertTrue(HostEnvironment.overlapsBlock(level, zombie, embedded, .22, .22),
                "the fixture must embed the head");
        helper.assertFalse(HostEnvironment.overlapsBlock(level, zombie, hips, .34, .18),
                "the fixture must leave the pelvis clear");
        Vec3 correction = HostEnvironment.resolveBodyMovement(level, zombie, before, embedded, .22, .22)
                .subtract(embedded);
        Vec3 allowed = HostEnvironment.resolveBodyMovement(level, zombie, hips, hips.add(correction), .34, .18);
        helper.assertTrue(correction.x < -.25 && allowed.x < hips.x && allowed.x > hips.x + correction.x,
                "the lower block must stop only part of the required correction");

        BodyIO.resolveHeadMotion(level, zombie, body, hips, before);
        helper.assertTrue(hips.distanceToSqr(HostEnvironment.vector(body.hipsMc())) < 1e-8,
                "a truncated head correction must leave the pelvis in place");
        helper.succeed();
    }
}
