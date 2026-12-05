package dev.ragdoll.forge.body;

import dev.ragdoll.forge.CorpseEquipmentOptions;
import dev.ragdoll.forge.net.Net;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Manual pickup uses the same inventory and Forge events as walking over an item. */
public final class ItemPickup {
    private ItemPickup() {}
    private record Request(ItemEntity item, Player player) {}
    private static final ThreadLocal<Request> MANUAL_PICKUP = new ThreadLocal<>();

    public static boolean blockAutomatic(ItemEntity item, Player player) {
        if (!CorpseEquipmentOptions.rightClickPickup() || !(player instanceof ServerPlayer server)) return false;
        Request manual = MANUAL_PICKUP.get();
        if (manual != null && manual.item == item && manual.player == player) return false;
        return server.connection != null && server.connection.connection.channel() != null
                && Net.CHANNEL.isRemotePresent(server.connection.connection);
    }

    public static void pickUp(Player player) {
        if (player.level().isClientSide || !CorpseEquipmentOptions.rightClickPickup() || !player.isAlive() || player.isSpectator()) return;
        ItemEntity item = aimedAt(player);
        if (item == null || item.hasPickUpDelay()) return;
        MANUAL_PICKUP.set(new Request(item, player));
        try {
            item.playerTouch(player);
        } finally {
            MANUAL_PICKUP.remove();
        }
    }

    public static ItemEntity aimedAt(Player player) {
        double reach = player.getEntityReach();
        if (reach <= 0) return null;
        Vec3 eye = player.getEyePosition();
        Vec3 end = eye.add(player.getLookAngle().scale(reach));
        Vec3 target = player.level().clip(new ClipContext(eye, end, ClipContext.Block.OUTLINE,
                ClipContext.Fluid.NONE, player)).getLocation();
        double closest = 1;
        ItemEntity selected = null;
        for (ItemEntity item : player.level().getEntitiesOfClass(ItemEntity.class, new AABB(eye, target).inflate(.08),
                candidate -> candidate.isAlive() && !candidate.hasPickUpDelay())) {
            AABB bounds = item.getBoundingBox();
            ItemPhysics.State physics = ItemPhysics.enabled(item) ? ItemPhysics.state(item) : null;
            if (physics != null && physics.shape() != null) {
                double time = physics.rayTime(item, eye, target);
                if (time < closest) {
                    selected = item;
                    closest = time;
                }
                continue;
            }
            if (bounds.contains(eye)) return item;
            var hit = bounds.clip(eye, target);
            if (hit.isEmpty()) continue;
            double time = Math.sqrt(eye.distanceToSqr(hit.get()) / eye.distanceToSqr(target));
            if (time < closest) {
                selected = item;
                closest = time;
            }
        }
        return selected;
    }
}
