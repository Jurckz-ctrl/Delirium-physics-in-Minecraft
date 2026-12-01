package dev.ragdoll.mixin;

import dev.ragdoll.body.BodyManager;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.mob.MobEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LivingEntity.class)
abstract class ZombieDamageMixin {
    @Inject(method = "applyDamage", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/entity/LivingEntity;setHealth(F)V", shift = At.Shift.AFTER))
    private void activeragdoll$reactToHealthDamage(DamageSource source, float amount, CallbackInfo ci) {
        if ((Object) this instanceof MobEntity mob) BodyManager.damageApplied(mob, source, amount);
    }

    @Inject(method = "damage", at = @At("RETURN"))
    private void activeragdoll$finishArrowDamage(DamageSource source, float amount, CallbackInfoReturnable<Boolean> cir) {
        if ((Object) this instanceof MobEntity mob && !mob.getWorld().isClient) BodyManager.finishArrowDamage(mob, source);
    }
}

