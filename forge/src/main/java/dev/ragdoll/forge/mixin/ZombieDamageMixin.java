package dev.ragdoll.forge.mixin;

import dev.ragdoll.forge.body.BodyManager;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LivingEntity.class)
abstract class ZombieDamageMixin {
    @Inject(method = "actuallyHurt", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/LivingEntity;setHealth(F)V", shift = At.Shift.AFTER))
    private void activeragdoll$reactToHealthDamage(DamageSource source, float amount, CallbackInfo ci) {
        if ((Object) this instanceof Mob zombie && BodyManager.isHost(zombie)) BodyManager.damageApplied(zombie, source, amount);
    }

    @Inject(method = "hurt", at = @At("RETURN"))
    private void activeragdoll$finishArrowDamage(DamageSource source, float amount, CallbackInfoReturnable<Boolean> cir) {
        if ((Object) this instanceof Mob mob && !mob.level().isClientSide) BodyManager.finishArrowDamage(mob, source);
    }
}
