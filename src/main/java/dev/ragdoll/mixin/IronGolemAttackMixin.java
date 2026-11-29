package dev.ragdoll.mixin;

import dev.ragdoll.body.BodyManager;
import net.minecraft.entity.Entity;
import net.minecraft.entity.passive.IronGolemEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(IronGolemEntity.class)
abstract class IronGolemAttackMixin {
    @Inject(method = "tryAttack", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/entity/Entity;setVelocity(Lnet/minecraft/util/math/Vec3d;)V",
            shift = At.Shift.AFTER))
    private void activeragdoll$transferLaunch(Entity target, CallbackInfoReturnable<Boolean> cir) {
        BodyManager.golemLaunch(target);
    }
}
