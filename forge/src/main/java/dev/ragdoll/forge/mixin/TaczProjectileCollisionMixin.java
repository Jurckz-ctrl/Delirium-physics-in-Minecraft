package dev.ragdoll.forge.mixin;

import dev.ragdoll.forge.body.BodyManager;
import dev.ragdoll.forge.compat.Tacz;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

@Pseudo
@Mixin(targets = "com.tacz.guns.util.EntityUtil", remap = false)
abstract class TaczProjectileCollisionMixin {
    @Inject(method = "getHitResult", at = @At(value = "INVOKE",
            target = "Lcom/tacz/guns/util/HitboxHelper;getFixedBoundingBox(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/entity/Entity;)Lnet/minecraft/world/phys/AABB;"),
            cancellable = true, require = 0)
    private static void activeragdoll$checkCandidate(Projectile bullet, Entity target, Vec3 from, Vec3 to,
                                                     CallbackInfoReturnable<Object> cir) {
        if (Tacz.usesPhysicalCollision(bullet) && BodyManager.hasProjectileBody(target)) {
            cir.setReturnValue(Tacz.physicalHit(bullet, target, from, to));
        }
    }

    @Inject(method = "findEntityOnPath", at = @At("RETURN"), cancellable = true, require = 0)
    private static void activeragdoll$closestBody(Projectile bullet, Vec3 from, Vec3 to, CallbackInfoReturnable<Object> cir) {
        Object original = cir.getReturnValue();
        Object hit = Tacz.closestPhysicalHit(bullet, from, to, original);
        if (hit != original) cir.setReturnValue(hit);
    }

    @Inject(method = "findEntitiesOnPath", at = @At("RETURN"), cancellable = true, require = 0)
    private static void activeragdoll$penetratedBodies(Projectile bullet, Vec3 from, Vec3 to,
                                                      CallbackInfoReturnable<List<?>> cir) {
        List<?> original = cir.getReturnValue();
        List<?> hits = Tacz.additionalPhysicalHits(bullet, from, to, original);
        if (hits != original) cir.setReturnValue(hits);
    }
}
