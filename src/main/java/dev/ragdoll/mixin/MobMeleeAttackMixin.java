package dev.ragdoll.mixin;

import dev.ragdoll.body.BodyManager;
import net.minecraft.entity.Entity;
import net.minecraft.entity.mob.MobEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(MobEntity.class)
abstract class MobMeleeAttackMixin {
    @Inject(method = "tryAttack", at = @At("RETURN"))
    private void activeragdoll$playPhysicalStrike(Entity target, CallbackInfoReturnable<Boolean> cir) {
        if (cir.getReturnValueZ()) BodyManager.meleeAttack((MobEntity) (Object) this, target);
    }
}
