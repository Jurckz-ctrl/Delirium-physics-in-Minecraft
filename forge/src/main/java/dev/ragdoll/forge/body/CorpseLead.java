package dev.ragdoll.forge.body;

import dev.ragdoll.forge.RagdollForge;
import dev.ragdoll.forge.entity.RagdollEntity;
import dev.ragdoll.pose.M;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.decoration.LeashFenceKnotEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.LeadItem;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/** Independent surface attachments, with backwards-compatible single-rope save data. */
@Mod.EventBusSubscriber(modid = RagdollForge.MOD_ID)
public final class CorpseLead {
    private CorpseLead() {}

    private static final double MAX_DISTANCE = 12;

    public static List<CompoundTag> entries(CompoundTag data) {
        var result = new ArrayList<CompoundTag>();
        if (data.isEmpty()) return result;
        var first = data.copy();
        first.remove("More");
        result.add(first);
        var more = data.getList("More", Tag.TAG_COMPOUND);
        for (int i = 0; i < more.size(); i++) result.add(more.getCompound(i).copy());
        return result;
    }

    public static void setEntries(RagdollEntity corpse, List<CompoundTag> entries) {
        CompoundTag data = entries.isEmpty() ? new CompoundTag() : entries.get(0).copy();
        if (entries.size() > 1) {
            var more = new ListTag();
            for (int i = 1; i < entries.size(); i++) more.add(entries.get(i).copy());
            data.put("More", more);
        }
        corpse.setLeadData(data);
    }

    private static Vec3 fenceAnchor(BlockPos pos) {
        return new Vec3(pos.getX() + .5, pos.getY() + LeashFenceKnotEntity.OFFSET_Y + .2, pos.getZ() + .5);
    }

    private static LeashFenceKnotEntity ensureKnot(RagdollEntity corpse, BlockPos pos) {
        var knot = LeashFenceKnotEntity.getOrCreateKnot(corpse.level(), pos);
        corpse.setLeadKnot(pos, knot);
        return knot;
    }

    public static InteractionResult interact(RagdollEntity corpse, Player player, InteractionHand hand) {
        if (!corpse.isCorpse()) return InteractionResult.PASS;
        boolean attached = !corpse.leadData().isEmpty();
        var item = player.getItemInHand(hand);
        if (!item.is(Items.LEAD) && !(attached && player.isShiftKeyDown() && item.isEmpty())) return InteractionResult.PASS;
        if (corpse.level().isClientSide) return InteractionResult.SUCCESS;
        if (GravityGun.isHeld(corpse)) return InteractionResult.FAIL;
        if (corpse.physicsBody() == null) return InteractionResult.FAIL;
        Vec3 eye = player.getEyePosition();
        Vec3 end = eye.add(player.getLookAngle().scale(player.getEntityReach()));
        end = corpse.level().clip(new net.minecraft.world.level.ClipContext(eye, end,
                net.minecraft.world.level.ClipContext.Block.COLLIDER,
                net.minecraft.world.level.ClipContext.Fluid.NONE, player)).getLocation();
        var hit = Wounds.entry(corpse.physicsBody().renderState(), eye, end, corpse.size());
        if (hit == null) return InteractionResult.PASS;
        if (player.isShiftKeyDown()) {
            releaseMatching(corpse, d -> d.getInt("Part") == hit.part());
            return InteractionResult.CONSUME;
        }
        var ropes = entries(corpse.leadData());
        // A second interaction packet or clicking the same segment must not consume another item.
        if (ropes.stream().anyMatch(d -> d.getInt("Part") == hit.part())) return InteractionResult.CONSUME;
        CompoundTag data = new CompoundTag();
        data.putUUID("Holder", player.getUUID());
        data.putInt("Part", hit.part());
        for (int axis = 0; axis < 3; axis++) data.putDouble("Local" + axis, hit.local()[axis]);
        data.putDouble("Length", 2.5);
        data.putBoolean("DropLead", !player.getAbilities().instabuild);
        ropes.add(data);
        setEntries(corpse, ropes);
        if (!player.getAbilities().instabuild) player.getItemInHand(hand).shrink(1);
        return InteractionResult.CONSUME;
    }

    private static boolean held(CompoundTag data, Player player) {
        return data.hasUUID("Holder") && data.getUUID("Holder").equals(player.getUUID());
    }
    private static boolean atFence(CompoundTag data, BlockPos pos) {
        return data.contains("Fence") && BlockPos.of(data.getLong("Fence")).equals(pos);
    }

    @SubscribeEvent
    public static void fence(PlayerInteractEvent.RightClickBlock event) {
        if (!event.getLevel().getBlockState(event.getPos()).is(BlockTags.FENCES)) return;
        Player player = event.getEntity();
        var corpses = event.getLevel().getEntitiesOfClass(RagdollEntity.class, new AABB(event.getPos()).inflate(16),
                c -> c.isCorpse() && !c.leadData().isEmpty());
        boolean handled = false, sound = false;
        Vec3 anchor = fenceAnchor(event.getPos());
        for (var corpse : corpses) {
            var ropes = entries(corpse.leadData());
            var heldRopes = ropes.stream().filter(d -> held(d, player)).toList();
            if (!heldRopes.isEmpty()) {
                if (event.getLevel().isClientSide) {
                    handled = true;
                    continue;
                }
                var body = corpse.physicsBody();
                if (body == null) continue;
                double[] pose = body.renderState();
                boolean transferred = false;
                for (var data : heldRopes) {
                    double distance = point(pose, corpse.size().part(data.getInt("Part")), data).distanceTo(anchor);
                    if (distance > MAX_DISTANCE) continue;
                    transferred = true;
                    data.remove("Holder");
                    data.putLong("Fence", event.getPos().asLong());
                    // Take up slack gradually; instant shortening kicks the attached limb upward.
                    data.putDouble("Length", Math.max(.4, Math.min(1.5, distance)));
                    data.putDouble("ReelFrom", Math.max(.4, distance));
                    data.putLong("TiedAt", corpse.level().getGameTime());
                }
                if (!transferred) continue;
                handled = true;
                setEntries(corpse, ropes);
                var knot = ensureKnot(corpse, event.getPos());
                if (!sound) { knot.playPlacementSound(); sound = true; }
            } else if (player.isShiftKeyDown() && ropes.stream().anyMatch(d -> atFence(d, event.getPos()))) {
                handled = true;
                if (!event.getLevel().isClientSide) releaseMatching(corpse, d -> atFence(d, event.getPos()));
            }
        }
        if (handled) {
            if (!event.getLevel().isClientSide) LeadItem.bindPlayerMobs(player, event.getLevel(), event.getPos());
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.sidedSuccess(event.getLevel().isClientSide));
        }
    }

    @SubscribeEvent
    public static void knot(PlayerInteractEvent.EntityInteract event) {
        if (!(event.getTarget() instanceof LeashFenceKnotEntity knot) || event.getLevel().isClientSide) return;
        var player = event.getEntity();
        var corpses = event.getLevel().getEntitiesOfClass(RagdollEntity.class, knot.getBoundingBox().inflate(16));
        boolean transferring = corpses.stream().anyMatch(c -> entries(c.leadData()).stream().anyMatch(d -> held(d, player)));
        boolean animalTransfer = !event.getLevel().getEntitiesOfClass(Mob.class, knot.getBoundingBox().inflate(7),
                mob -> mob.getLeashHolder() == player).isEmpty();
        if (transferring) {
            var transfer = new PlayerInteractEvent.RightClickBlock(player, event.getHand(), knot.getPos(),
                    new net.minecraft.world.phys.BlockHitResult(knot.position(), net.minecraft.core.Direction.UP, knot.getPos(), false));
            fence(transfer);
            if (transfer.isCanceled()) {
                event.setCanceled(true);
                event.setCancellationResult(InteractionResult.CONSUME);
            }
        } else if (!animalTransfer) {
            for (var corpse : corpses) releaseMatching(corpse, d -> atFence(d, knot.getPos()));
            if (knot.isRemoved()) {
                event.setCanceled(true);
                event.setCancellationResult(InteractionResult.CONSUME);
            }
        }
    }

    public static void tick(RagdollEntity corpse) {
        var body = corpse.physicsBody();
        if (body == null) return;
        var ropes = entries(corpse.leadData());
        if (ropes.isEmpty()) return;
        var invalid = new java.util.HashSet<Integer>();
        double[] pose = body.renderState();
        for (var data : ropes) {
            int part = data.getInt("Part");
            if (data.contains("Fence")) {
                var fence = BlockPos.of(data.getLong("Fence"));
                if (!corpse.level().hasChunkAt(fence)) continue;
                var knot = corpse.leadKnot(fence);
                if (!corpse.level().getBlockState(fence).is(BlockTags.FENCES)
                        || knot != null && knot.isRemoved() && knot.getRemovalReason().shouldDestroy()) {
                    invalid.add(part); continue;
                }
                if (knot == null || knot.isRemoved()) ensureKnot(corpse, fence);
            }
            Vec3 target = target(corpse, data, 1);
            Vec3 point = point(pose, corpse.size().part(part), data);
            if (target == null || point.distanceToSqr(target) > MAX_DISTANCE * MAX_DISTANCE) { invalid.add(part); continue; }
            Player holder = data.hasUUID("Holder") ? corpse.level().getPlayerByUUID(data.getUUID("Holder")) : null;
            Vec3 velocity = holder == null ? Vec3.ZERO : holder.getDeltaMovement().scale(20);
            body.tetherRenderPart(part, xyz(point), xyz(target), xyz(velocity),
                    length(data, corpse.level().getGameTime()), data.contains("Fence"));
        }
        if (!invalid.isEmpty()) releaseMatching(corpse, d -> invalid.contains(d.getInt("Part")));
    }

    public static Vec3 target(RagdollEntity corpse, CompoundTag data, float delta) {
        if (data.contains("Fence")) return fenceAnchor(BlockPos.of(data.getLong("Fence")));
        if (!data.hasUUID("Holder")) return null;
        Player player = corpse.level().getPlayerByUUID(data.getUUID("Holder"));
        return player == null || !player.isAlive() || player.isSpectator() ? null : player.getRopeHoldPosition(delta);
    }
    public static double length(CompoundTag data, double gameTime) {
        double length = data.getDouble("Length");
        if (!data.contains("ReelFrom")) return length;
        return Math.max(length, data.getDouble("ReelFrom") - Math.max(0, gameTime-data.getLong("TiedAt")) * .04);
    }
    public static Vec3 attachment(RagdollEntity corpse, CompoundTag data) {
        return point(corpse.physicsBody().renderState(), corpse.size().part(data.getInt("Part")), data);
    }
    public static Vec3 point(double[] state, double scale, CompoundTag data) {
        int offset = data.getInt("Part") * 7;
        double[] local = {data.getDouble("Local0"), data.getDouble("Local1"), data.getDouble("Local2")};
        double[] q = {state[offset+3], state[offset+4], state[offset+5], state[offset+6]};
        double[] rotated = M.rot(q, M.mul(local, scale));
        return new Vec3(state[offset]+rotated[0], state[offset+1]+rotated[1], state[offset+2]+rotated[2]);
    }
    public static boolean valid(CompoundTag data) {
        if (data.isEmpty()) return true;
        if (data.contains("More") && (!data.contains("More", Tag.TAG_LIST)
                || data.getList("More", Tag.TAG_COMPOUND).size() != ((ListTag)data.get("More")).size())) return false;
        var ropes = entries(data);
        if (ropes.size() > dev.ragdoll.physics.Skeleton.PARTS) return false;
        var parts = new java.util.HashSet<Integer>();
        for (var rope : ropes) {
            int part = rope.getInt("Part");
            if (rope.contains("More") || !parts.add(part) || part < 0 || part >= dev.ragdoll.physics.Skeleton.PARTS
                    || rope.hasUUID("Holder") == rope.contains("Fence")
                    || !Double.isFinite(rope.getDouble("Length")) || rope.getDouble("Length") < .1 || rope.getDouble("Length") > 5) return false;
            if (rope.contains("ReelFrom") && (!Double.isFinite(rope.getDouble("ReelFrom"))
                    || rope.getDouble("ReelFrom") < .1 || rope.getDouble("ReelFrom") > 12 || !rope.contains("TiedAt", Tag.TAG_LONG))) return false;
            for (int axis=0; axis<3; axis++) {
                double v = rope.getDouble("Local"+axis);
                if (!Double.isFinite(v) || v < dev.ragdoll.physics.Skeleton.LMIN[part][axis]-.001
                        || v > dev.ragdoll.physics.Skeleton.LMAX[part][axis]+.001) return false;
            }
        }
        return true;
    }
    public static void release(RagdollEntity corpse) { releaseMatching(corpse, d -> true); }
    private static void releaseMatching(RagdollEntity corpse, Predicate<CompoundTag> predicate) {
        var ropes = entries(corpse.leadData());
        var removed = ropes.stream().filter(predicate).toList();
        if (removed.isEmpty()) return;
        ropes.removeIf(predicate);
        setEntries(corpse, ropes);
        for (var data : removed) {
            if (corpse.physicsBody() != null) corpse.physicsBody().clearTether(data.getInt("Part"));
            if (data.getBoolean("DropLead")) corpse.spawnAtLocation(Items.LEAD);
            if (data.contains("Fence")) {
                var pos = BlockPos.of(data.getLong("Fence"));
                if (ropes.stream().noneMatch(d -> atFence(d, pos))) {
                    var knot = corpse.leadKnot(pos);
                    corpse.setLeadKnot(pos, null);
                    if (knot != null && !knot.isRemoved()) cleanupKnot(corpse.level(), knot);
                }
            }
        }
    }
    private static void cleanupKnot(Level level, LeashFenceKnotEntity knot) {
        boolean corpses = !level.getEntitiesOfClass(RagdollEntity.class, knot.getBoundingBox().inflate(16),
                c -> entries(c.leadData()).stream().anyMatch(d -> atFence(d, knot.getPos()))).isEmpty();
        boolean animals = !level.getEntitiesOfClass(Mob.class, knot.getBoundingBox().inflate(16), mob -> mob.getLeashHolder() == knot).isEmpty();
        if (!corpses && !animals) { knot.playSound(net.minecraft.sounds.SoundEvents.LEASH_KNOT_BREAK, 1, 1); knot.discard(); }
    }
    private static double[] xyz(Vec3 v) { return new double[]{v.x,v.y,v.z}; }
}
