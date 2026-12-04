package dev.ragdoll.forge.body;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("activeragdoll_recovery")
@PrefixGameTestTemplate(false)
public final class ChannelRecoveryGameTests {
    @GameTest(template="empty5x5", timeoutTicks=220)
    public static void deepWaterHitKeepsBodyBuoyant(GameTestHelper helper) {
        WaterReactionGameTests.stationaryFloatingZombieKeepsBuoyancyAfterAnArrowHit(helper);
    }

    @GameTest(template="empty5x5", timeoutTicks=300)
    public static void wallSideWalkAndDeath(GameTestHelper helper) {
        for (int z = 0; z <= 12; z++) for (int x = 1; x <= 3; x++) {
            helper.setBlock(new BlockPos(x,0,z), Blocks.STONE);
            for (int y = 1; y < 4; y++) helper.setBlock(new BlockPos(x,y,z), x == 2 ? Blocks.AIR : Blocks.STONE);
        }
        var mob = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, new BlockPos(2,1,1));
        mob.setBaby(false);
        mob.setPos(mob.getX() - .15, mob.getY(), mob.getZ());
        float health = mob.getHealth();
        helper.walkTo(mob, new BlockPos(2,1,10), 1);
        int[] deadAt = {-1};
        helper.onEachTick(() -> {
            if (deadAt[0] < 0) {
                helper.assertTrue(mob.getHealth() == health && !mob.isInWall(), "wall-side walk injured the host");
                if (!BodyManager.usesPhysicalWalking(mob) || mob.getZ() < helper.absolutePos(new BlockPos(2,1,8)).getZ()) return;
                mob.hurt(helper.getLevel().damageSources().genericKill(), 1000);
                deadAt[0] = mob.tickCount;
            }
            var corpses = helper.getLevel().getEntities(dev.ragdoll.forge.RagdollForge.RAGDOLL.get(),
                    corpse -> corpse.isCorpse() && corpse.distanceToSqr(mob) < 9);
            helper.assertTrue(corpses.size() == 1, "missing corridor corpse");
            var corpse = corpses.get(0);
            var body = corpse.physicsBody();
            for (double[] point : new double[][]{body.hipsMc(), body.headCenterMc()}) {
                var core = net.minecraft.world.phys.AABB.ofSize(HostEnvironment.vector(point), .20,.16,.20);
                helper.assertFalse(helper.getLevel().collidesWithSuffocatingBlock(corpse,core), "corpse embedded");
            }
            if (corpse.tickCount >= 40) helper.succeed();
        });
    }

    @GameTest(template="empty5x5", timeoutTicks=320)
    public static void downedZombieRecoversInFlowingChannel(GameTestHelper helper) {
        checkRecovery(helper, true);
    }

    @GameTest(template="empty5x5", timeoutTicks=320)
    public static void downedZombieRecoversInDryCorridor(GameTestHelper helper) {
        checkRecovery(helper, false);
    }

    private static void checkRecovery(GameTestHelper helper, boolean flowing) {
        for (int z = 0; z <= 10; z++) {
            for (int x = 1; x <= 3; x++) {
                helper.setBlock(new BlockPos(x,0,z), Blocks.STONE);
                for (int y = 1; y <= 3; y++)
                    helper.setBlock(new BlockPos(x,y,z), x == 2 && z > 0 ? Blocks.AIR : Blocks.STONE);
            }
        }
        if (flowing) helper.setBlock(new BlockPos(2,1,1), Blocks.WATER);
        var subject = new net.minecraft.world.entity.monster.Zombie[1];
        double[] start = {0};
        boolean[] down = {false};
        helper.onEachTick(() -> {
            if (helper.getTick() < 40) return;
            if (subject[0] == null) {
            var mob = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, new BlockPos(2,1,3));
            mob.setBaby(false);
            var host = BodyManager.ensure(mob, helper.getLevel());
            var body = host.body;
            subject[0] = mob;
            start[0] = body.hipsMc()[2];
            body.shove(null, new double[]{0,0,0}, null);
            body.startHighFall();
            }
                var mob = subject[0];
                var body = BodyManager.ensure(mob, helper.getLevel()).body;
                double floor = helper.absolutePos(new BlockPos(2,1,3)).getY();
                down[0] |= body.hipsMc()[1] - floor < .48;
                helper.assertFalse(mob.isInWall(), "entered channel wall at " + mob.tickCount + " phase " + body.phase + " head " + HostEnvironment.vector(body.headCenterMc()) + " feet " + mob.position());
                if (down[0] && (!flowing || body.hipsMc()[2] > start[0] + .15) && BodyManager.usesPhysicalWalking(mob)
                        && body.uprightAt(floor)) helper.succeed();
        });
    }
}
