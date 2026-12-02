package dev.ragdoll.forge.body;

import dev.ragdoll.forge.RagdollForge;
import dev.ragdoll.physics.Skeleton;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.Tag;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("activeragdoll_bloodflow")
@PrefixGameTestTemplate(false)
public final class BloodFlowGameTests {
    @GameTest(template="empty5x5",timeoutTicks=40)
    public static void corpseRunoffStainsClothingAndExpiresWithoutRemovingStains(GameTestHelper helper) {
        var level=helper.getLevel();
        var feet=helper.absoluteVec(new Vec3(2,1,2));
        var corpse=RagdollForge.RAGDOLL.get().create(level);
        helper.assertTrue(corpse.initDummy(feet.x,feet.y,feet.z,0),"native body unavailable");
        var body=corpse.physicsBody();
        body.die();corpse.initFromBody(body,true);
        corpse.setBloodEquipment(EquipmentSlot.CHEST,new ItemStack(Items.LEATHER_CHESTPLATE));
        level.addFreshEntity(corpse);
        var setting = dev.ragdoll.forge.BloodOptions.CONTINUOUS_BLEEDING;
        boolean previous = setting.get();
        try {
            setting.set(true);
            var surface=BloodRunoff.start(Skeleton.BODY,new double[]{-2,2,-2});
            var hit=BloodRunoff.world(surface,body.renderState(),body.size(),0);
            for(int i=0;i<20;i++)
                Bleeding.impact(corpse,body,new Wounds.Entry(Skeleton.BODY,hit,new double[3],new double[3]),5,"arrow");
            helper.assertTrue(corpse.getPersistentData().getList(Bleeding.KEY,Tag.TAG_COMPOUND).size()==20,
                    "twentieth hit displaced an earlier bleeding wound");
            BloodMarks.runoff(corpse,surface,1,level.getGameTime()+300,1);
            var initial=corpse.getPersistentData().getList(BloodMarks.KEY,Tag.TAG_COMPOUND);
            int before=initial.size();float radius=initial.getCompound(before-1).getFloat("Radius");
            BloodMarks.runoff(corpse,surface,2,level.getGameTime()+300,1);
            helper.assertTrue(initial.size()==before && initial.getCompound(before-1).getFloat("Radius")>radius,
                    "neighbouring wounds did not combine into a growing stain");
            // Exercise a complete wound lifecycle with a fixed actual native pose, without wall-clock waiting.
            for(int tick=0;tick<Bleeding.duration(5)+2;tick++) {
                corpse.tickCount++;
                Bleeding.tick(corpse,body);
            }
            helper.assertTrue(!corpse.getPersistentData().contains(Bleeding.KEY),"bleeding did not stop");
            var marks=corpse.getPersistentData().getList(BloodMarks.KEY,Tag.TAG_COMPOUND);
            helper.assertTrue(marks.size()>4 && marks.size()<=BloodMarks.MAX,"missing or unbounded surface trail");
            var armor=corpse.equipment(EquipmentSlot.CHEST).getOrCreateTag().getList(BloodMarks.KEY,Tag.TAG_COMPOUND);
            helper.assertTrue(armor.size()>1,"runoff did not stain the worn chestplate");
            String stopped=marks.toString();
            for(int tick=0;tick<100;tick++){corpse.tickCount++;Bleeding.tick(corpse,body);}
            helper.assertTrue(stopped.equals(corpse.getPersistentData().getList(BloodMarks.KEY,Tag.TAG_COMPOUND).toString()),
                    "stopped wound changed its permanent stains");
            helper.succeed();
        } finally {
            setting.set(previous);
            corpse.discard();
        }
    }
}
