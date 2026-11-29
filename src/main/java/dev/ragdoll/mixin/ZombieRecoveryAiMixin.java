package dev.ragdoll.mixin;

import dev.ragdoll.body.BodyManager;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.mob.ZombieEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MobEntity.class)
abstract class ZombieRecoveryAiMixin {
    @Inject(method = "tickNewAi", at = @At("HEAD"), cancellable = true)
    private void activeragdoll$pausePursuitWhileRecovering(CallbackInfo ci) {
        if ((Object) this instanceof ZombieEntity mob && BodyManager.pauseAi(mob)) ci.cancel();
    }
}

