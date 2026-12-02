package dev.ragdoll.forge.mixin;

import dev.ragdoll.forge.RagdollForge;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Transfer equipment only after death is accepted, before vanilla rolls equipment drops. */
@Mixin(LivingEntity.class)
abstract class LivingDeathMixin {
    @Shadow protected boolean dead;

    @Inject(method = "dropAllDeathLoot", at = @At("HEAD"))
    private void activeragdoll$retainEquipment(DamageSource source, CallbackInfo ci) {
        LivingEntity self = (LivingEntity) (Object) this;
        if (!self.level().isClientSide) RagdollForge.onDeath(self, source);
    }

    @Inject(method = "die", at = @At("TAIL"))
    private void activeragdoll$becomeCorpse(DamageSource source, CallbackInfo ci) {
        LivingEntity self = (LivingEntity) (Object) this;
        if (!self.level().isClientSide && dead) RagdollForge.onDeath(self, source);
    }
}
