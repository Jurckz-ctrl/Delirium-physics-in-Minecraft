package dev.ragdoll.mixin;

import dev.ragdoll.body.BodyManager;
import net.minecraft.entity.Entity;
import net.minecraft.entity.MovementType;
import net.minecraft.entity.mob.ZombieEntity;
import net.minecraft.util.math.Vec3d;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Entity.class)
abstract class ZombieFallMixin {
    @Inject(method = "move", at = @At("HEAD"))
    private void activeragdoll$startBeforeFallMovement(MovementType type, Vec3d movement, CallbackInfo ci) {
        if (movement.y <= -0.16 && type == MovementType.SELF && (Entity) (Object) this instanceof ZombieEntity zombie) {
            BodyManager.beforeFallMove(zombie, movement.y);
        }
    }
}

