package dev.ragdoll.forge.mixin;

import dev.ragdoll.forge.body.LimbInjuries;
import net.minecraft.world.entity.Mob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "ydmsama.hundred_years_war.main.entity.entities.BaseTaczCombatEntity", remap = false)
abstract class SoldierRearmMixin {
    @Inject(method = "restoreVisibleTaczMainhandIfMissing", at = @At("HEAD"), cancellable = true, require = 0)
    private void activeragdoll$checkGripBeforeRearming(CallbackInfo ci) {
        if (LimbInjuries.blocksTaczRearm((Mob) (Object) this)) ci.cancel();
    }
}
