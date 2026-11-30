package dev.ragdoll.forge.test;

import dev.ragdoll.forge.RagdollForge;
import dev.ragdoll.forge.body.BodyManager;
import dev.ragdoll.forge.entity.RagdollEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/** Forge wiring checks (`gradlew -p forge runGameTestServer`): hits reach the body, deaths become corpses. */
@GameTestHolder(RagdollForge.MOD_ID)
@PrefixGameTestTemplate(false)
public final class RagdollGameTests {
    private RagdollGameTests() {}

    private static Zombie zombieOnFloor(GameTestHelper helper) {
        for (int x = 0; x < 5; x++) for (int z = 0; z < 5; z++) helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
        Zombie zombie = helper.spawn(EntityType.ZOMBIE, new BlockPos(2, 1, 2));
        zombie.setNoAi(true);
        zombie.setPersistenceRequired();
        return zombie;
    }

    private static void shoot(GameTestHelper helper, Zombie zombie) {
        Arrow arrow = new Arrow(helper.getLevel(), zombie.getX() - 3, zombie.getY() + 1.4, zombie.getZ());
        arrow.setDeltaMovement(new Vec3(2.5, 0, 0));
        zombie.hurt(helper.getLevel().damageSources().arrow(arrow, null), 3);
    }

    @GameTest(template = "empty5x5")
    public static void arrowHitGivesTheZombieAPhysicalBody(GameTestHelper helper) {
        Zombie zombie = zombieOnFloor(helper);
        helper.runAfterDelay(5, () -> shoot(helper, zombie));
        helper.succeedWhen(() -> {
            helper.assertTrue(zombie.isAlive(), "the zombie died from one arrow");
            helper.assertTrue(BodyManager.hasBody(zombie), "the hit zombie has no physical body");
        });
    }

    /** With TACZ loaded (forge/libs): its real bullets hit a zombie through the gun path. Passes at once without TACZ. */
    @GameTest(template = "empty5x5", timeoutTicks = 100)
    public static void taczBulletsHitTheZombie(GameTestHelper helper) {
        if (!net.minecraftforge.fml.ModList.get().isLoaded("tacz")) {
            helper.succeed();
            return;
        }
        helper.assertTrue(dev.ragdoll.forge.compat.Tacz.loaded(), "TACZ is loaded but its API was not found");
        Zombie zombie = zombieOnFloor(helper);
        float before = zombie.getHealth();
        helper.runAfterDelay(5, () -> {
            try {
                Class<?> type = Class.forName("com.tacz.guns.entity.EntityKineticBullet");
                EntityType<?> bulletType = (EntityType<?>) type.getField("TYPE").get(null);
                for (int i = 0; i < 3; i++) {   // three in one tick, as a burst or pellets arrive
                    net.minecraft.world.entity.Entity bullet = (net.minecraft.world.entity.Entity)
                            type.getConstructor(EntityType.class, net.minecraft.world.level.Level.class)
                                    .newInstance(bulletType, helper.getLevel());
                    bullet.setPos(zombie.getX() - 4, zombie.getY() + 1.3 + i * 0.1, zombie.getZ());
                    bullet.setDeltaMovement(new Vec3(15, 0, 0));
                    helper.assertTrue(dev.ragdoll.forge.compat.Tacz.isBullet(bullet), "a TACZ bullet is not recognised");
                    zombie.invulnerableTime = 0;
                    zombie.hurt(helper.getLevel().damageSources().thrown(bullet, null), 2);
                }
            } catch (ReflectiveOperationException e) {
                throw new AssertionError("could not make a TACZ bullet: " + e);
            }
        });
        helper.runAfterDelay(30, () -> helper.succeedIf(() -> {
            helper.assertTrue(zombie.getHealth() < before, "the bullets did no damage");
            helper.assertTrue(!zombie.isAlive() || BodyManager.hasBody(zombie), "the shot zombie has no physical body");
        }));
    }

    @GameTest(template = "empty5x5", timeoutTicks = 120)
    public static void killedZombieBecomesACorpse(GameTestHelper helper) {
        Zombie zombie = zombieOnFloor(helper);
        helper.runAfterDelay(5, () -> zombie.hurt(helper.getLevel().damageSources().generic(), 1000));
        helper.succeedWhen(() -> {
            AABB area = new AABB(helper.absolutePos(BlockPos.ZERO)).inflate(6);
            helper.assertTrue(!helper.getLevel().getEntitiesOfClass(RagdollEntity.class, area, r -> r.isCorpse()).isEmpty(),
                    "no corpse after the zombie died");
            helper.assertTrue(zombie.isInvisible(), "the vanilla zombie is still drawn");
        });
    }
}
