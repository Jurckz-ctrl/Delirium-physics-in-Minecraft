package dev.ragdoll.forge.body;

import com.mojang.authlib.GameProfile;
import dev.ragdoll.forge.RagdollOptions;
import dev.ragdoll.forge.entity.RagdollEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.BeforeBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;

@GameTestHolder("activeragdoll_equipment")
@PrefixGameTestTemplate(false)
public final class CorpsePassthroughGameTests {
    private CorpsePassthroughGameTests() {}

    private static boolean prior;

    @BeforeBatch(batch = "walk_through_corpses")
    public static void enableWalkThroughCorpses(ServerLevel level) {
        prior = RagdollOptions.WALK_THROUGH_CORPSES.get();
        RagdollOptions.WALK_THROUGH_CORPSES.set(true);
    }

    @AfterBatch(batch = "walk_through_corpses")
    public static void restoreWalkThroughCorpses(ServerLevel level) {
        RagdollOptions.WALK_THROUGH_CORPSES.set(prior);
    }

    @GameTest(template = "empty5x5", timeoutTicks = 160, batch = "walk_through_corpses")
    public static void livingRagdollWalksThroughCorpseWithoutMovingIt(GameTestHelper helper) {
        for (int x = 0; x < 5; x++) {
            for (int z = 0; z < 5; z++) {
                helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
            }
        }
        Zombie victim = helper.spawn(EntityType.ZOMBIE, new BlockPos(2, 1, 2));
        victim.setNoAi(true);
        victim.setPersistenceRequired();
        helper.runAtTickTime(2, () -> victim.hurt(helper.getLevel().damageSources().generic(), 1000));

        RagdollEntity[] corpse = {null};
        Vec3[] beforeHips = {null};
        Zombie[] walker = {null};
        boolean[] done = {false};
        AABB area = new AABB(helper.absolutePos(new BlockPos(2, 1, 2))).inflate(3);

        helper.runAtTickTime(45, () -> {
            var corpses = helper.getLevel().getEntitiesOfClass(RagdollEntity.class, area, RagdollEntity::isCorpse);
            helper.assertTrue(corpses.size() == 1 && corpses.get(0).physicsBody() != null,
                    "expected 1 settled corpse, found " + corpses.size());
            corpse[0] = corpses.get(0);
            double[] h = corpse[0].physicsBody().hipsMc();
            beforeHips[0] = new Vec3(h[0], h[1], h[2]);

            Vec3 start = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(0, 1, 2)));
            Zombie living = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, new BlockPos(0, 1, 2));
            living.setPersistenceRequired();
            living.setPos(start.x, start.y, beforeHips[0].z);
            living.setYRot(-90);
            walker[0] = living;
        });

        helper.onEachTick(() -> {
            if (done[0] || walker[0] == null || beforeHips[0] == null) return;
            Vec3 goal = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(4, 1, 2)));
            if (walker[0].getNavigation().isDone()) {
                walker[0].getNavigation().moveTo(goal.x, goal.y, beforeHips[0].z, 1.0);
            }
            if (walker[0].getX() > beforeHips[0].x + 0.55 && BodyManager.hasBody(walker[0])) {
                done[0] = true;
                try {
                    helper.assertTrue(corpse[0].isAlive() && corpse[0].physicsBody() != null,
                            "corpse was removed unexpectedly");
                    double[] after = corpse[0].physicsBody().hipsMc();
                    Vec3 afterHips = new Vec3(after[0], after[1], after[2]);
                    double drift = afterHips.distanceTo(beforeHips[0]);
                    helper.assertTrue(drift < 0.12,
                            "living ragdoll displaced the corpse instead of walking through it: drift=" + drift);
                    helper.succeed();
                } finally {
                    walker[0].discard();
                    if (corpse[0] != null) corpse[0].discard();
                }
            }
        });
    }

    @GameTest(template = "empty5x5", timeoutTicks = 90, batch = "walk_through_corpses")
    public static void playerStillPushesCorpseWhenWalkThroughCorpsesEnabled(GameTestHelper helper) {
        for (int x = 0; x < 5; x++) {
            for (int z = 0; z < 5; z++) {
                helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
            }
        }
        ServerLevel level = helper.getLevel();
        Zombie victim = helper.spawn(EntityType.ZOMBIE, new BlockPos(2, 1, 2));
        victim.setNoAi(true);
        victim.setPersistenceRequired();
        helper.runAtTickTime(2, () -> victim.hurt(level.damageSources().generic(), 1000));

        RagdollEntity[] corpse = {null};
        Vec3[] beforeHips = {null};
        FakePlayer[] player = {null};
        AABB area = new AABB(helper.absolutePos(new BlockPos(2, 1, 2))).inflate(3);

        helper.runAtTickTime(45, () -> {
            var corpses = level.getEntitiesOfClass(RagdollEntity.class, area, RagdollEntity::isCorpse);
            helper.assertTrue(corpses.size() == 1 && corpses.get(0).physicsBody() != null,
                    "expected 1 settled corpse, found " + corpses.size());
            corpse[0] = corpses.get(0);
            double[] h = corpse[0].physicsBody().hipsMc();
            beforeHips[0] = new Vec3(h[0], h[1], h[2]);
            double floorY = helper.absolutePos(new BlockPos(2, 1, 2)).getY();
            FakePlayer fp = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "CorpsePusher"));
            fp.setPos(beforeHips[0].x - 1.1, floorY, beforeHips[0].z);
            level.players().add(fp);
            player[0] = fp;
        });

        helper.runAtTickTime(48, () -> {
            if (player[0] != null && beforeHips[0] != null) {
                double floorY = helper.absolutePos(new BlockPos(2, 1, 2)).getY();
                player[0].setPos(beforeHips[0].x - 0.35, floorY, beforeHips[0].z);
            }
        });
        helper.runAtTickTime(49, () -> {
            if (player[0] != null && beforeHips[0] != null) {
                double floorY = helper.absolutePos(new BlockPos(2, 1, 2)).getY();
                player[0].setPos(beforeHips[0].x + 0.25, floorY, beforeHips[0].z);
            }
        });

        helper.runAtTickTime(56, () -> {
            try {
                helper.assertTrue(corpse[0] != null && corpse[0].physicsBody() != null, "corpse missing");
                double[] after = corpse[0].physicsBody().hipsMc();
                helper.assertTrue(after[0] > beforeHips[0].x + 0.12,
                        "player walking did not push corpse when walkThroughCorpses is enabled: afterX="
                                + after[0] + " vs beforeX=" + beforeHips[0].x);
                helper.succeed();
            } finally {
                if (player[0] != null) {
                    level.players().remove(player[0]);
                    player[0].discard();
                }
                if (corpse[0] != null) corpse[0].discard();
            }
        });
    }
}
