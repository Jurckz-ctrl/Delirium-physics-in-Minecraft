package dev.ragdoll.forge.body;

import dev.ragdoll.forge.RagdollForge;
import dev.ragdoll.forge.entity.RagdollEntity;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("activeragdoll_leads")
@PrefixGameTestTemplate(false)
public final class CorpseLeadGameTests {
    @GameTest(template = "empty5x5", timeoutTicks = 40)
    public static void bothForearmsCanBeClickedAndTiedToSeparateFences(GameTestHelper helper) {
        var level = helper.getLevel();
        var feet = helper.absoluteVec(new Vec3(2,1,2));
        var corpse = RagdollForge.RAGDOLL.get().create(level);
        helper.assertTrue(corpse.initDummy(feet.x,feet.y,feet.z,0), "native body unavailable");
        corpse.physicsBody().die(); corpse.initFromBody(corpse.physicsBody(),true);
        level.addFreshEntity(corpse);
        try {
            var player = helper.makeMockPlayer();
            player.getAbilities().instabuild = false;
            player.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(Items.LEAD,3));
            int[] parts = {dev.ragdoll.physics.Skeleton.L_LARM,dev.ragdoll.physics.Skeleton.R_LARM};
            var fences = java.util.List.of(helper.absolutePos(new BlockPos(1,3,2)),helper.absolutePos(new BlockPos(3,3,2)));
            for (int i=0;i<2;i++) {
                var local = new net.minecraft.nbt.CompoundTag();
                local.putInt("Part",parts[i]);
                for (int axis=0;axis<3;axis++) local.putDouble("Local"+axis,
                        (dev.ragdoll.physics.Skeleton.LMIN[parts[i]][axis]+dev.ragdoll.physics.Skeleton.LMAX[parts[i]][axis])/2);
                var point = CorpseLead.attachment(corpse,local);
                player.setPos(point.x,point.y-player.getEyeHeight(),point.z+2);
                player.lookAt(EntityAnchorArgument.Anchor.EYES,point);
                CorpseLead.interact(corpse,player,InteractionHand.MAIN_HAND);
                helper.assertTrue(CorpseLead.entries(corpse.leadData()).size()==i+1,"second forearm did not get its own rope");
                CorpseLead.interact(corpse,player,InteractionHand.MAIN_HAND);
                helper.assertTrue(player.getMainHandItem().getCount()==2-i,"repeat click consumed extra rope");
                var fence=fences.get(i);
                level.setBlockAndUpdate(fence,Blocks.OAK_FENCE.defaultBlockState());
                CorpseLead.fence(new PlayerInteractEvent.RightClickBlock(player,InteractionHand.MAIN_HAND,fence,
                        new BlockHitResult(Vec3.atCenterOf(fence),Direction.UP,fence,false)));
            }
            var ropes=CorpseLead.entries(corpse.leadData());
            helper.assertTrue(ropes.get(0).getLong("Fence")!=ropes.get(1).getLong("Fence"),"new fence moved old attachment");
            var saved=new net.minecraft.nbt.CompoundTag(); corpse.saveWithoutId(saved);
            var restored=RagdollForge.RAGDOLL.get().create(level);
            restored.load(saved);
            helper.assertTrue(restored.leadData().equals(corpse.leadData()),"multi-rope save lost data");
            restored.setLeadData(new net.minecraft.nbt.CompoundTag()); restored.discard();
            level.setBlockAndUpdate(fences.get(0),Blocks.AIR.defaultBlockState());
            CorpseLead.tick(corpse);
            helper.assertTrue(CorpseLead.entries(corpse.leadData()).size()==1,"breaking one fence released both arms");
            helper.assertTrue(corpse.leadData().getLong("Fence")==fences.get(1).asLong(),"wrong arm survived release");
            helper.succeed();
        } finally { corpse.discard(); }
    }

    @GameTest(template = "empty5x5", timeoutTicks = 40)
    public static void playersTransferOnlyTheirOwnCorpsesAndShareKnot(GameTestHelper helper) {
        var level = helper.getLevel();
        var first = helper.makeMockPlayer();
        var second = helper.makeMockPlayer();
        var fence = helper.absolutePos(new BlockPos(2, 2, 2));
        level.setBlockAndUpdate(fence, Blocks.OAK_FENCE.defaultBlockState());
        var bodies = new java.util.ArrayList<RagdollEntity>();
        try {
            for (var player : java.util.List.of(first, second)) {
                var body = RagdollForge.RAGDOLL.get().create(level);
                helper.assertTrue(body.initDummy(fence.getX(), fence.getY(), fence.getZ(), 0), "native body unavailable");
                body.physicsBody().die();
                body.initFromBody(body.physicsBody(), true);
                var data = new net.minecraft.nbt.CompoundTag();
                data.putUUID("Holder", player.getUUID());
                data.putInt("Part", dev.ragdoll.physics.Skeleton.HEAD);
                data.putDouble("Length", 2.5);
                body.setLeadData(data);
                level.addFreshEntity(body);
                bodies.add(body);
            }
            CorpseLead.fence(new PlayerInteractEvent.RightClickBlock(first, InteractionHand.MAIN_HAND, fence,
                    new BlockHitResult(Vec3.atCenterOf(fence), Direction.UP, fence, false)));
            helper.assertTrue(bodies.get(0).leadData().contains("Fence"), "own corpse was not transferred");
            helper.assertTrue(bodies.get(1).leadData().hasUUID("Holder"), "another player's corpse was transferred");
            var knot = bodies.get(0).leadKnot();
            var click = new PlayerInteractEvent.EntityInteract(second, InteractionHand.MAIN_HAND, knot);
            CorpseLead.knot(click);
            helper.assertTrue(click.isCanceled() && bodies.get(1).leadKnot() == knot, "existing knot transfer failed");
            CorpseLead.release(bodies.get(0));
            helper.assertTrue(!knot.isRemoved() && bodies.get(1).leadData().contains("Fence"), "shared corpse knot removed too early");
            knot.discard();
            CorpseLead.tick(bodies.get(1));
            helper.assertTrue(bodies.get(1).leadData().isEmpty(), "destroyed knot did not release corpse");
            helper.succeed();
        } finally { bodies.forEach(RagdollEntity::discard); }
    }

    @GameTest(template = "empty5x5", timeoutTicks = 1800)
    public static void fenceLeadSurvivesActualChunkUnloadAndReload(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos fence = helper.absolutePos(new BlockPos(8192, 8, 8192));
        int chunkX = fence.getX() >> 4, chunkZ = fence.getZ() >> 4;
        level.setChunkForced(chunkX, chunkZ, true);
        level.getChunk(chunkX, chunkZ);
        level.setBlockAndUpdate(fence.below(), Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(fence, Blocks.OAK_FENCE.defaultBlockState());
        var secondFence = (fence.getX() & 15) < 15 ? fence.east() : fence.west();
        level.setBlockAndUpdate(secondFence, Blocks.OAK_FENCE.defaultBlockState());
        var corpse = RagdollForge.RAGDOLL.get().create(level);
        helper.assertTrue(corpse.initDummy(fence.getX() + .5, fence.getY(), fence.getZ() + .5, 0), "native body unavailable");
        corpse.physicsBody().die();
        corpse.initFromBody(corpse.physicsBody(), true);
        var data = new net.minecraft.nbt.CompoundTag();
        data.putLong("Fence", fence.asLong());
        data.putInt("Part", dev.ragdoll.physics.Skeleton.HEAD);
        data.putDouble("Length", .5);
        var second = new net.minecraft.nbt.CompoundTag();
        second.putLong("Fence", secondFence.asLong());
        int secondPart = dev.ragdoll.physics.Skeleton.R_LARM;
        second.putInt("Part", secondPart);
        second.putDouble("Length", 5);
        for (int axis=0;axis<3;axis++) second.putDouble("Local"+axis,
                (dev.ragdoll.physics.Skeleton.LMIN[secondPart][axis]+dev.ragdoll.physics.Skeleton.LMAX[secondPart][axis])/2);
        var more = new net.minecraft.nbt.ListTag(); more.add(second); data.put("More", more);
        corpse.setLeadData(data);
        level.addFreshEntity(corpse);
        CorpseLead.tick(corpse);
        var oldKnot = corpse.leadKnot();
        var id = corpse.getUUID();
        int[] stage = {0};
        helper.runAfterDelay(40, () -> {
            level.save(null, true, false);
            level.setChunkForced(chunkX, chunkZ, false);
            stage[0] = 1;
        });
        helper.onEachTick(() -> {
            if (stage[0] == 1 && corpse.isRemoved() && !level.hasChunk(chunkX, chunkZ)) {
                helper.assertTrue(corpse.leadKnot() == null, "unloaded corpse retained knot reference");
                helper.assertTrue(corpse.leadData().equals(data), "unloading released saved lead");
                level.setChunkForced(chunkX, chunkZ, true);
                level.getChunk(chunkX, chunkZ);
                stage[0] = 2;
            } else if (stage[0] == 2 && level.getEntity(id) instanceof RagdollEntity loaded) {
                helper.assertTrue(loaded != corpse, "test did not reload entity from disk");
                if (loaded.physicsBody() == null) loaded.tick(); // Restore lazily on the first entity tick.
                helper.assertTrue(loaded.physicsBody() != null, "saved native body could not be restored");
                helper.assertTrue(loaded.leadData().equals(data), "lead lost after actual chunk reload");
                CorpseLead.tick(loaded);
                helper.assertTrue(loaded.leadKnot() != null && !loaded.leadKnot().isRemoved(), "knot was not restored");
                helper.assertTrue(loaded.leadKnot(fence) != null && loaded.leadKnot(secondFence) != null,
                        "one of the two saved knots was lost");
                helper.assertTrue(loaded.leadKnot() != oldKnot, "stale knot reused after unloading");
                helper.assertTrue(!loaded.physicsBody().sleepCorpse(false), "restored rope failed to wake corpse");
                loaded.discard();
                level.setBlockAndUpdate(fence, Blocks.AIR.defaultBlockState());
                level.setBlockAndUpdate(secondFence, Blocks.AIR.defaultBlockState());
                level.setChunkForced(chunkX, chunkZ, false);
                stage[0] = 3;
                helper.succeed();
            }
        });
        helper.runAfterDelay(1750, () -> helper.assertTrue(stage[0] == 3,
                "reload stalled: stage=" + stage[0] + " oldRemoved=" + corpse.isRemoved()
                        + " chunkLoaded=" + level.hasChunk(chunkX, chunkZ) + " restored=" + level.getEntity(id)));
    }

    @GameTest(template = "empty5x5", timeoutTicks = 40)
    public static void attachesConsumesTransfersPersistsAndReleases(GameTestHelper helper) {
        var level = helper.getLevel();
        Vec3 feet = helper.absoluteVec(new Vec3(2, 1, 2));
        RagdollEntity corpse = RagdollForge.RAGDOLL.get().create(level);
        helper.assertTrue(corpse != null && corpse.initDummy(feet.x, feet.y, feet.z, 0), "native body unavailable");
        corpse.physicsBody().die();
        corpse.initFromBody(corpse.physicsBody(), true);
        level.addFreshEntity(corpse);
        try {
            var player = helper.makeMockPlayer();
            player.getAbilities().instabuild = false;
            player.setPos(feet.x, feet.y, feet.z + 2);
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.LEAD, 2));
            Vec3 head = feet.add(0, 1.55, 0);
            player.lookAt(EntityAnchorArgument.Anchor.EYES, head);
            helper.assertTrue(CorpseLead.interact(corpse, player, InteractionHand.MAIN_HAND).consumesAction(), "lead interaction failed");
            helper.assertTrue(corpse.leadData().hasUUID("Holder"), "holder was not set");
            helper.assertTrue(corpse.leadData().getInt("Part") == dev.ragdoll.physics.Skeleton.HEAD, "wrong clicked part");
            helper.assertTrue(player.getMainHandItem().getCount() == 1, "lead not consumed exactly once");
            CorpseLead.interact(corpse, player, InteractionHand.MAIN_HAND);
            helper.assertTrue(player.getMainHandItem().getCount() == 1, "second interaction consumed another lead");
            BlockPos fence = helper.absolutePos(new BlockPos(2, 2, 3));
            level.setBlockAndUpdate(fence, Blocks.OAK_FENCE.defaultBlockState());
            var event = new PlayerInteractEvent.RightClickBlock(player, InteractionHand.MAIN_HAND, fence,
                    new BlockHitResult(Vec3.atCenterOf(fence), Direction.UP, fence, false));
            CorpseLead.fence(event);
            helper.assertTrue(event.isCanceled() && corpse.leadData().contains("Fence"), "fence transfer failed");
            helper.assertTrue(!corpse.leadData().hasUUID("Holder"), "old player holder remains");
            var knot = net.minecraft.world.entity.decoration.LeashFenceKnotEntity.getOrCreateKnot(level, fence);
            helper.assertTrue(level.getEntitiesOfClass(net.minecraft.world.entity.decoration.LeashFenceKnotEntity.class,
                    new net.minecraft.world.phys.AABB(fence).inflate(1)).size() == 1, "missing or duplicate vanilla knot");
            helper.assertTrue(CorpseLead.target(corpse, corpse.leadData(), 1).distanceTo(knot.getRopeHoldPosition(1)) < .001,
                    "rope does not end at vanilla knot");
            var saved = new net.minecraft.nbt.CompoundTag();
            corpse.saveWithoutId(saved);
            RagdollEntity restored = RagdollForge.RAGDOLL.get().create(level);
            try {
                restored.load(saved);
                helper.assertTrue(restored.leadData().equals(corpse.leadData()), "attachment lost across save/load");
            } finally { restored.discard(); }
            var tied = corpse.leadData();
            var pig = net.minecraft.world.entity.EntityType.PIG.create(level);
            pig.setPos(Vec3.atCenterOf(fence));
            level.addFreshEntity(pig);
            try {
                pig.setLeashedTo(knot, true);
                CorpseLead.release(corpse);
                helper.assertTrue(!knot.isRemoved() && pig.getLeashHolder() == knot, "release removed shared animal knot");
                corpse.setLeadData(tied);
                CorpseLead.tick(corpse);
                var click = new PlayerInteractEvent.EntityInteract(player, InteractionHand.MAIN_HAND, knot);
                CorpseLead.knot(click);
                helper.assertTrue(corpse.leadData().isEmpty(), "clicking knot did not release corpse");
                helper.assertTrue(!click.isCanceled(), "vanilla animal/knot interaction was blocked");
                pig.dropLeash(true, false);
                corpse.setLeadData(tied);
                CorpseLead.tick(corpse);
                CorpseLead.release(corpse);
                helper.assertTrue(knot.isRemoved(), "empty knot was not cleaned up");
                corpse.setLeadData(tied);
                CorpseLead.tick(corpse);
                var rebuilt = net.minecraft.world.entity.decoration.LeashFenceKnotEntity.getOrCreateKnot(level, fence);
                helper.assertTrue(!rebuilt.isRemoved() && rebuilt != knot, "saved fence did not rebuild knot");
            } finally { pig.discard(); }
            level.setBlockAndUpdate(fence, Blocks.AIR.defaultBlockState());
            CorpseLead.tick(corpse);
            helper.assertTrue(corpse.leadData().isEmpty(), "broken fence did not release rope");
            helper.succeed();
        } finally { corpse.discard(); }
    }
}
