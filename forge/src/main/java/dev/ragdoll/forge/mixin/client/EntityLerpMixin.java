package dev.ragdoll.forge.mixin.client;

import dev.ragdoll.forge.body.ItemPhysics;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Entity.class)
abstract class EntityLerpMixin {
    @Inject(method = "lerpTo", at = @At("HEAD"), cancellable = true)
    private void activeragdoll$keepPhysicalItemPose(double x, double y, double z, float yRot, float xRot,
                                                    int steps, boolean teleport, CallbackInfo ci) {
        if ((Object) this instanceof ItemEntity item && ItemPhysics.hasActiveClientPose(item)) {
            ci.cancel();
        }
    }
}
