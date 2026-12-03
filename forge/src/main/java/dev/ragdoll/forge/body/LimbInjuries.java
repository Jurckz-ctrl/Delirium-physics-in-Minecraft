package dev.ragdoll.forge.body;

import dev.ragdoll.forge.AnimationOptions;
import dev.ragdoll.nm.NmBody;
import dev.ragdoll.physics.Skeleton;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;

/** Each expiry encodes remaining injury, so recovery also advances while the host is unloaded. */
final class LimbInjuries {
    private static final String[] KEYS = {"RagdollRightArmUntil", "RagdollLeftArmUntil",
            "RagdollRightLegUntil", "RagdollLeftLegUntil"};
    private static final int RECOVERY = 1200;

    static void hit(Entity owner, int part, float damage) {
        if (!(owner instanceof Mob mob) || !mob.isAlive() || !AnimationOptions.LIMB_INJURIES.get()
                || part < Skeleton.R_UARM || part > Skeleton.L_SHIN || !(damage > 0)) return;
        String key = KEYS[(part - Skeleton.R_UARM) / 2];
        long now = mob.level().getGameTime();
        long previous = Math.max(now, mob.getPersistentData().getLong(key));
        long added = Math.round(RECOVERY * damage / Math.max(1, mob.getMaxHealth() * .35));
        mob.getPersistentData().putLong(key, Math.min(now + RECOVERY, previous + added));
    }

    static boolean active(Mob mob) {
        if (!AnimationOptions.LIMB_INJURIES.get()) return false;
        long now = mob.level().getGameTime();
        for (String key : KEYS) if (mob.getPersistentData().getLong(key) > now) return true;
        return false;
    }

    static boolean update(Mob mob, NmBody body) {
        long now = mob.level().getGameTime();
        boolean enabled = AnimationOptions.LIMB_INJURIES.get();
        boolean active = false;
        for (int i = 0; i < KEYS.length; i++) {
            long remaining = mob.getPersistentData().getLong(KEYS[i]) - now;
            double severity = enabled ? Math.min(1, Math.max(0, remaining) / (double) RECOVERY) : 0;
            body.setLimbInjury(i, severity);
            active |= severity > 0;
            if (remaining <= 0) mob.getPersistentData().remove(KEYS[i]);
            if (i >= 2 || severity < .95) continue;
            boolean left = i == 1;
            var hand = left == (mob.getMainArm() == HumanoidArm.LEFT) ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
            ItemStack held = mob.getItemInHand(hand);
            if (held.isEmpty()) continue;
            if (CorpseEquipment.releaseHeld(mob, body, left ? Skeleton.L_LARM : Skeleton.R_LARM,
                    left, held)) {
                if (mob.isUsingItem() && mob.getUsedItemHand() == hand) mob.stopUsingItem();
                mob.setItemInHand(hand, ItemStack.EMPTY);
            }
        }
        return active;
    }
}
