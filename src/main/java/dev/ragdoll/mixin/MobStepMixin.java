package dev.ragdoll.mixin;

import dev.ragdoll.body.BodyManager;
import net.minecraft.entity.ai.control.MoveControl;
import net.minecraft.entity.mob.MobEntity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MoveControl.class)
abstract class MobStepMixin {
    @Shadow @Final protected MobEntity entity;
    @Shadow protected double targetX;
    @Shadow protected double targetY;
    @Shadow protected double targetZ;

    @Inject(method = "tick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/entity/mob/MobEntity;getBlockPos()Lnet/minecraft/util/math/BlockPos;"))
    private void activeragdoll$paceStairSteps(CallbackInfo ci) {
        if (BodyManager.walkingOnStairs(entity)) entity.setMovementSpeed(entity.getMovementSpeed() * 0.82f);
    }

    @Inject(method = "tick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/entity/ai/control/JumpControl;setActive()V"), cancellable = true)
    private void activeragdoll$walkOntoLowStep(CallbackInfo ci) {
        if (BodyManager.walkInsteadOfJump(entity, targetX, targetY, targetZ)) ci.cancel();
    }
}
