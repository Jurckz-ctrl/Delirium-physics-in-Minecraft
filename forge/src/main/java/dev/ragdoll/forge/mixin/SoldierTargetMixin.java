package dev.ragdoll.forge.mixin;

import dev.ragdoll.forge.compat.HundredYearsWar;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "ydmsama.hundred_years_war.main.entity.entities.BaseCombatEntity", remap = false)
abstract class SoldierTargetMixin {
    @Inject(method = "setHywTarget", at = @At("RETURN"), remap = false, require = 0)
    private void rememberAimTarget(LivingEntity target, CallbackInfo ci) {
        Mob soldier = (Mob)(Object)this;
        if (!soldier.level().isClientSide && target != null && HundredYearsWar.holdingGun(soldier))
            HundredYearsWar.rememberTarget(soldier, target);
    }
}
