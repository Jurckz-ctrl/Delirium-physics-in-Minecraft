package dev.ragdoll.forge.mixin;

import dev.ragdoll.forge.compat.Tacz;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "com.tacz.guns.util.EntityUtil", remap = false)
abstract class TaczRocketCollisionMixin {
    @Inject(method = "getHitResult", at = @At("RETURN"), cancellable = true, require = 0)
    private static void activeragdoll$checkCandidate(Projectile bullet, Entity candidate, Vec3 from, Vec3 to,
                                                      CallbackInfoReturnable<Object> cir) {
        Object original = cir.getReturnValue();
        Object hit = Tacz.explosiveHit(bullet, candidate, from, to, original);
        if (hit != original) cir.setReturnValue(hit);
    }

    @Inject(method = "findEntityOnPath", at = @At("RETURN"), cancellable = true, require = 0)
    private static void activeragdoll$hitDrawnBody(Projectile bullet, Vec3 from, Vec3 to, CallbackInfoReturnable<Object> cir) {
        Object original = cir.getReturnValue();
        Object hit = Tacz.explosiveHit(bullet, null, from, to, original);
        if (hit != original) cir.setReturnValue(hit);
    }
}
