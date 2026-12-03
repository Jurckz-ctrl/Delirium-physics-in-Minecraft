package dev.ragdoll.forge.body;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("activeragdoll_ascent")
@PrefixGameTestTemplate(false)
public class FullBlockAscentGameTests {
    @GameTest(template="empty5x5", timeoutTicks=260)
    public static void zombieClimbsThreeFullBlocks(GameTestHelper helper) {
        climb(helper, EntityType.ZOMBIE);
    }

    @GameTest(template="empty5x5", timeoutTicks=260)
    public static void mercenaryClimbsThreeFullBlocks(GameTestHelper helper) {
        var type = net.minecraftforge.registries.ForgeRegistries.ENTITY_TYPES.getValue(
                new net.minecraft.resources.ResourceLocation("hundred_years_war", "tacz_mercenary"));
        helper.assertTrue(type != null && type != EntityType.PIG, "Hundred Years War mercenary is required");
        climb(helper, type);
    }

    private static void climb(GameTestHelper helper, EntityType<?> type) {
        for (int z = 0; z <= 12; z++) {
            int height = Math.min(3, Math.max(0, z - 2));
            for (int x = 0; x < 5; x++) {
                for (int y = 0; y <= height + 3; y++)
                    helper.setBlock(new BlockPos(x,y,z), y <= height ? Blocks.STONE : Blocks.AIR);
            }
        }
        var mob = (net.minecraft.world.entity.Mob) helper.spawn(type, new BlockPos(2,1,1));
        mob.removeFreeWill();
        if (mob instanceof net.minecraft.world.entity.monster.Zombie zombie) zombie.setBaby(false);
        if (type != EntityType.ZOMBIE) {
            var target = helper.spawnWithNoFreeWill(EntityType.VILLAGER, new BlockPos(2,4,12));
            target.setInvulnerable(true);
            try {
                var integration = Class.forName("ydmsama.hundred_years_war.main.utils.TaczIntegration");
                var gun = (net.minecraft.world.item.ItemStack) integration.getMethod("createGunItemStack",
                        String.class, int.class, boolean.class).invoke(null, "tacz:g36k", 30, false);
                mob.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, gun);
                mob.getClass().getMethod("setHywTarget", net.minecraft.world.entity.LivingEntity.class).invoke(mob,target);
            } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
        }
        mob.setYRot(0);
        var end = new BlockPos(2,4,11);
        helper.walkTo(mob, end, 1);
        boolean[] walking = {false};
        int[] stable = {0};
        helper.onEachTick(() -> {
            if (BodyManager.usesPhysicalWalking(mob)) {
                walking[0] = true;
                var rig = BodyManager.ensure(mob, helper.getLevel()).body;
                if (rig.fallen()) helper.fail("rig fell at " + mob.position(), mob);
            }
            else if (walking[0]) helper.fail("physical walking interrupted at " + mob.position(), mob);
            var top = helper.absolutePos(end);
            if (walking[0] && mob.onGround() && mob.getY() == top.getY() && mob.getZ() >= top.getZ() - .5) {
                if (++stable[0] == 12) helper.succeed();
            } else stable[0] = 0;
        });
    }
}
