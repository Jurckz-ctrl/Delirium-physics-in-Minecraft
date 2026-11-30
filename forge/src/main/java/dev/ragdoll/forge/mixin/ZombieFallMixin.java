package dev.ragdoll.forge.mixin;

import dev.ragdoll.forge.body.BodyManager;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Entity.class)
abstract class ZombieFallMixin {
    @Inject(method = "move", at = @At("HEAD"))
    private void activeragdoll$startBeforeFallMovement(MoverType type, Vec3 movement, CallbackInfo ci) {
        if (movement.y <= -0.16 && type == MoverType.SELF && (Entity) (Object) this instanceof Mob zombie && BodyManager.isHost(zombie)) {
            BodyManager.beforeFallMove(zombie, movement.y);
        }
    }
}
