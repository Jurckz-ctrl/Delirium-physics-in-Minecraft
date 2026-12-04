package dev.ragdoll.forge.mixin;

import dev.ragdoll.forge.body.LimbInjuries;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Mob.class)
abstract class GripPickupMixin {
    @Inject(method = "wantsToPickUp", at = @At("HEAD"), cancellable = true)
    private void checkGrip(ItemStack stack, CallbackInfoReturnable<Boolean> result) {
        if (LimbInjuries.blocksPickup((Mob)(Object)this, stack)) result.setReturnValue(false);
    }

    @Inject(method = "equipItemIfPossible", at = @At("HEAD"), cancellable = true)
    private void checkEquipmentGrip(ItemStack stack, CallbackInfoReturnable<ItemStack> result) {
        if (LimbInjuries.blocksPickup((Mob)(Object)this, stack)) result.setReturnValue(ItemStack.EMPTY);
    }
}
