package dev.ragdoll.forge.body;

import dev.ragdoll.forge.RagdollForge;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(RagdollForge.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TerrainImpactGameTests {
    @GameTest(template = "empty5x5", batch = "static_impact", timeoutTicks = 45)
    public static void fastWallImpactKillsAfterTheLaunchHit(GameTestHelper helper) {
        Zombie victim = spawnAboveFloor(helper, 2);
        for (int y = 1; y <= 4; y++) for (int z = 0; z < 5; z++) {
            helper.setBlock(new BlockPos(4, y, z), Blocks.STONE);
        }
        helper.runAfterDelay(2, () -> {
            var host = readyHost(helper, victim);
            if (host == null) return;
            victim.hurt(helper.getLevel().damageSources().magic(), 19.5f);
            launch(host, new double[]{33, 0, 0});
            helper.succeedWhen(() -> {
                helper.assertTrue(victim.isDeadOrDying(), "wall impact should finish the injured host");
                var source = victim.getLastDamageSource();
                helper.assertTrue(source != null && source.getMsgId().equals("activeragdoll.wall_impact"),
                        "the collision should apply its own damage through the launch hit's cooldown");
            });
        });
    }

    @GameTest(template = "empty5x5", batch = "static_impact", timeoutTicks = 45)
    public static void physicalLandingThenVanillaFallDealsDamageOnce(GameTestHelper helper) {
        Zombie victim = spawnAboveFloor(helper, 3);
        helper.runAfterDelay(2, () -> {
            var host = readyHost(helper, victim);
            if (host == null) return;
            launch(host, new double[]{0, -14, 0});
            helper.succeedWhen(() -> {
                var source = victim.getLastDamageSource();
                helper.assertTrue(source != null && source.getMsgId().equals("activeragdoll.ground_impact"),
                        "the native body should hit the floor before the vanilla entity");
                float health = victim.getHealth();
                victim.invulnerableTime = 0;
                victim.causeFallDamage(7, 1, helper.getLevel().damageSources().fall());
                helper.assertTrue(victim.getHealth() == health, "vanilla must not charge for the same landing again");
            });
        });
    }

    @GameTest(template = "empty5x5", batch = "static_impact", timeoutTicks = 45)
    public static void vanillaFallThenPhysicalLandingDealsDamageOnce(GameTestHelper helper) {
        Zombie victim = spawnAboveFloor(helper, 2);
        helper.runAfterDelay(2, () -> {
            var host = readyHost(helper, victim);
            if (host == null) return;
            launch(host, new double[]{0, -17, 0});
            victim.causeFallDamage(7, 1, helper.getLevel().damageSources().fall());
            float health = victim.getHealth();
            helper.assertTrue(health < victim.getMaxHealth(), "the vanilla hit should deal damage first");
            helper.runAfterDelay(8, () -> {
                helper.assertTrue(victim.getHealth() == health, "the native contact duplicated vanilla fall damage");
                helper.assertTrue(host.body.hipsMc()[1] < victim.getY(), "the native body never reached the floor");
                helper.succeed();
            });
        });
    }

    private static Zombie spawnAboveFloor(GameTestHelper helper, int y) {
        for (int x = 0; x < 5; x++) for (int z = 0; z < 5; z++) {
            helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
        }
        Zombie victim = helper.spawn(EntityType.ZOMBIE, new BlockPos(2, y, 2));
        victim.setBaby(false);
        victim.setNoAi(true);
        victim.setNoGravity(true);
        victim.setPersistenceRequired();
        return victim;
    }

    private static BodyManager.Host readyHost(GameTestHelper helper, Zombie victim) {
        var sdk = BodyManager.nm();
        helper.assertTrue(sdk != null, "Delirium SDK unavailable");
        if (!sdk.staticImpactsSupported) {
            helper.succeed();
            return null;
        }
        var host = BodyManager.ensure(victim, helper.getLevel());
        helper.assertTrue(host != null, "test host has no physics body");
        return host;
    }

    private static void launch(BodyManager.Host host, double[] speed) {
        host.react();
        host.body.launch(speed);
    }
}
