package dev.ragdoll.forge.mixin;

import org.spongepowered.asm.mixin.injection.Redirect;
import dev.ragdoll.forge.body.HumanoidGun;
import net.minecraft.world.entity.Mob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/** Mobs Use Gun TACZ 1.1.1 forces right-handedness on join and equip, even
 * for a summoned lefty. Delirium renders either grip, so keep the mob's choice. */
@Pseudo
@Mixin(targets = {
        "com.vomiter.mobstacz.common.event.MobSpawnEvent",
        "com.vomiter.mobstacz.common.event.EquipGunEvent"
}, remap = false)
abstract class MobsTaczGunHandMixin {
    @Redirect(method = {"onEntityJoinLevel", "onMobEquipGun"}, require = 0,
            at = @At(value = "INVOKE", remap = true, target = "Lnet/minecraft/world/entity/Mob;setLeftHanded(Z)V"))
    private static void activeragdoll$keepGunHand(Mob mob, boolean left) {
        if (left || !mob.isLeftHanded() || !HumanoidGun.holding(mob)) mob.setLeftHanded(left);
    }
}
