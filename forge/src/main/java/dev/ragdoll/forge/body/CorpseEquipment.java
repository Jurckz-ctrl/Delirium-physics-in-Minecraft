package dev.ragdoll.forge.body;

import dev.ragdoll.forge.entity.RagdollEntity;
import dev.ragdoll.physics.Skeleton;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;

/** Server-owned, one-slot-at-a-time transfer; no random replacement stacks or client authority. */
public final class CorpseEquipment {
    private CorpseEquipment() {}
    private static final EquipmentSlot[] ORDER = {EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND,
            EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

    public static InteractionResult interact(RagdollEntity corpse, Player player, InteractionHand hand) {
        // Reserve leads for corpse tethering and ignore the second-hand fallback packet.
        if (!corpse.isCorpse() || player.isSpectator() || hand != InteractionHand.MAIN_HAND
                || player.getItemInHand(hand).is(Items.LEAD)) return InteractionResult.PASS;
        if (corpse.level().isClientSide) return InteractionResult.SUCCESS;
        if (corpse.physicsBody() == null || corpse.isRemoved() || !player.isAlive()) return InteractionResult.PASS;
        var eye = player.getEyePosition();
        var end = eye.add(player.getLookAngle().scale(player.getEntityReach()));
        end = corpse.level().clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, player)).getLocation();
        var hit = Wounds.entry(corpse.physicsBody().renderState(), eye, end, corpse.size());
        if (hit == null) return InteractionResult.PASS;
        var slot = slot(hit.part(), corpse.mainArm());
        if (corpse.equipment(slot).isEmpty()) {
            slot = null;
            for (var candidate : ORDER) if (!corpse.equipment(candidate).isEmpty()) {slot = candidate; break;}
        }
        if (slot == null) return InteractionResult.CONSUME;
        var stack = corpse.equipment(slot).copy();
        corpse.setBloodEquipment(slot, ItemStack.EMPTY);
        var inventory = player.getInventory();
        // Explicit occupied/free slots avoid creative Inventory.add silently deleting overflow.
        while (!stack.isEmpty()) {
            int index = inventory.getSlotWithRemainingSpace(stack);
            if (index < 0) index = inventory.getFreeSlot();
            if (index < 0) break;
            int room = Math.min(stack.getMaxStackSize(), inventory.getMaxStackSize()) - inventory.getItem(index).getCount();
            if (room <= 0) break;
            inventory.add(index, stack.split(room));
        }
        if (!stack.isEmpty() && player.drop(stack, false) == null) {
            // A cancelled toss keeps the unclaimed remainder on the corpse.
            corpse.setBloodEquipment(slot, stack);
        }
        return InteractionResult.CONSUME;
    }

    static EquipmentSlot slot(int part, HumanoidArm mainArm) {
        if (part == Skeleton.HEAD) return EquipmentSlot.HEAD;
        if (part == Skeleton.R_LARM || part == Skeleton.L_LARM) {
            boolean right = part == Skeleton.R_LARM;
            return right == (mainArm == HumanoidArm.RIGHT) ? EquipmentSlot.MAINHAND : EquipmentSlot.OFFHAND;
        }
        if (part == Skeleton.R_THIGH || part == Skeleton.L_THIGH) return EquipmentSlot.LEGS;
        if (part == Skeleton.R_SHIN || part == Skeleton.L_SHIN) return EquipmentSlot.FEET;
        return EquipmentSlot.CHEST;
    }
}
