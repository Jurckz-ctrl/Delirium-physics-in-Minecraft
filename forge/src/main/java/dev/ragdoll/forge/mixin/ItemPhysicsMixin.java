package dev.ragdoll.forge.mixin;

import dev.ragdoll.forge.body.ItemPhysics;
import dev.ragdoll.forge.body.ItemPickup;
import dev.ragdoll.forge.entity.DroppedWeaponEntity;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ItemEntity.class)
abstract class ItemPhysicsMixin implements ItemPhysics.Access {
    @Unique private ItemPhysics.State activeragdoll$physics;

    @Override
    public ItemPhysics.State activeragdoll$itemPhysics() {
        if (activeragdoll$physics == null && ItemPhysics.enabled((ItemEntity) (Object) this)) {
            activeragdoll$physics = new ItemPhysics.State();
        }
        return activeragdoll$physics;
    }

    @Inject(method = "tick", at = @At("HEAD"))
    private void activeragdoll$preparePhysics(CallbackInfo ci) {
        ItemEntity item = (ItemEntity) (Object) this;
        ItemPhysics.State state = activeragdoll$itemPhysics();
        if (state != null) state.prepare(item);
    }

    @Redirect(method = "tick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;noCollision(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/AABB;)Z"))
    private boolean activeragdoll$skipAnchorDepenetration(Level level, Entity entity, AABB bounds) {
        return activeragdoll$physics != null && activeragdoll$physics.active() || level.noCollision(entity, bounds);
    }

    @Redirect(method = "tick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/item/ItemEntity;move(Lnet/minecraft/world/entity/MoverType;Lnet/minecraft/world/phys/Vec3;)V"))
    private void activeragdoll$moveVolume(ItemEntity item, MoverType type, Vec3 motion) {
        if (activeragdoll$physics == null || !activeragdoll$physics.active()) item.move(type, motion);
    }

    @Inject(method = "tick", at = @At("RETURN"))
    private void activeragdoll$finishPhysics(CallbackInfo ci) {
        if (activeragdoll$physics != null) activeragdoll$physics.finish((ItemEntity) (Object) this);
    }

    @Inject(method = "addAdditionalSaveData", at = @At("RETURN"))
    private void activeragdoll$savePose(CompoundTag tag, CallbackInfo ci) {
        if (activeragdoll$physics != null) activeragdoll$physics.save(tag);
    }

    @Inject(method = "readAdditionalSaveData", at = @At("RETURN"))
    private void activeragdoll$loadPose(CompoundTag tag, CallbackInfo ci) {
        var state = activeragdoll$itemPhysics();
        if (state != null) state.load(tag);
    }

    @Inject(method = "playerTouch", at = @At("HEAD"), cancellable = true)
    private void activeragdoll$requirePickupClick(Player player, CallbackInfo ci) {
        if (ItemPickup.blockAutomatic((ItemEntity) (Object) this, player)) ci.cancel();
    }

    @Inject(method = "isMergable", at = @At("HEAD"), cancellable = true)
    private void activeragdoll$blockVanillaMergeForPhysicalItems(CallbackInfoReturnable<Boolean> cir) {
        if ((Object) this instanceof DroppedWeaponEntity
                || (activeragdoll$physics != null && activeragdoll$physics.active())) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "mergeWithNeighbours", at = @At("HEAD"), cancellable = true)
    private void activeragdoll$usePhysicalMerging(CallbackInfo ci) {
        if ((Object) this instanceof DroppedWeaponEntity
                || (activeragdoll$physics != null && activeragdoll$physics.active())) {
            ci.cancel();
        }
    }
}
