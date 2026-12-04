package dev.ragdoll.forge.body;

import dev.ragdoll.forge.RagdollForge;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(RagdollForge.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CliffFallGameTests {
    private CliffFallGameTests() {}

    @GameTest(template = "empty5x5", timeoutTicks = 55, batch = "cliff_physical_push")
    public static void shoveCarriesZombieOffTheCliff(GameTestHelper helper) {
        Zombie zombie = byCliff(helper);
        helper.runAfterDelay(3, () -> {
            var level = helper.getLevel();
            int pushed = BodyManager.shoveNear(level, zombie.position(), new Vec3(1, 0, 0), 250,
                    zombie.position().add(-1, 1, 0));
            helper.assertTrue(pushed > 0, "the shove did not hit the zombie");
        });
        watchFall(helper, zombie);
    }

    @GameTest(template = "empty5x5", timeoutTicks = 55, batch = "cliff_vanilla_push")
    public static void knockbackCarriesTrackedZombieOffTheCliff(GameTestHelper helper) {
        Zombie zombie = byCliff(helper);
        helper.runAfterDelay(3, () -> {
            var host = BodyManager.ensure(zombie, helper.getLevel());
            helper.assertTrue(host != null, "zombie has no physical body");
            zombie.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(0);
            zombie.knockback(.95, -1, 0);
        });
        watchFall(helper, zombie);
    }

    private static Zombie byCliff(GameTestHelper helper) {
        for (int z = 0; z < 5; z++) {
            for (int x = 0; x < 5; x++) helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
            for (int x = 0; x < 3; x++) for (int y = 1; y < 7; y++) {
                helper.setBlock(new BlockPos(x, y, z), Blocks.STONE);
            }
        }
        Zombie zombie = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, new BlockPos(2, 7, 2));
        zombie.setBaby(false);
        zombie.setPos(zombie.position().add(.19, 0, 0));
        return zombie;
    }

    private static void watchFall(GameTestHelper helper, Zombie zombie) {
        BlockPos lip = helper.absolutePos(new BlockPos(3, 7, 2));
        boolean[] outside = {false};
        helper.onEachTick(() -> {
            if (zombie.getX() > lip.getX() + .12) outside[0] = true;
            if (outside[0] && zombie.getX() < lip.getX() - .08 && zombie.getY() > lip.getY() - .5) {
                helper.fail("zombie snapped back onto the cliff", zombie);
            }
            if (outside[0] && zombie.getX() > lip.getX() && zombie.getY() < lip.getY() - 2) helper.succeed();
        });
    }
}
