package dev.ragdoll.forge.mixin.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.ragdoll.forge.client.DroppedWeaponRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.ItemEntityRenderer;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.world.entity.item.ItemEntity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ItemEntityRenderer.class)
abstract class ItemPhysicsRendererMixin {
    @Shadow @Final private ItemRenderer itemRenderer;

    @Inject(method = "render(Lnet/minecraft/world/entity/item/ItemEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At("HEAD"), cancellable = true)
    private void activeragdoll$renderPhysical(ItemEntity entity, float yaw, float delta, PoseStack matrices,
                                               MultiBufferSource buffers, int light, CallbackInfo ci) {
        if (DroppedWeaponRenderer.renderPhysical(itemRenderer, entity, delta, matrices, buffers, light)) ci.cancel();
    }
}
