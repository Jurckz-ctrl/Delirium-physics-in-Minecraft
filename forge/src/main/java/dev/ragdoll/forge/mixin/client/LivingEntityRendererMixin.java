package dev.ragdoll.forge.mixin.client;

import dev.ragdoll.entity.PoseSource;
import dev.ragdoll.physics.BipedSize;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.ragdoll.forge.client.ClientBodies;
import dev.ragdoll.forge.client.EquipmentRenderer;
import dev.ragdoll.forge.client.PoseRenderer;
import dev.ragdoll.forge.client.RagdollModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Living entities that have a server-side physics body are drawn from that body. */
@Mixin(LivingEntityRenderer.class)
public abstract class LivingEntityRendererMixin {
    @Inject(method = "render(Lnet/minecraft/world/entity/LivingEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At("HEAD"), cancellable = true)
    private void activeragdoll$renderBody(LivingEntity entity, float yaw, float partialTick, PoseStack poseStack,
                                          MultiBufferSource buffers, int light, CallbackInfo ci) {
        ClientBodies.Pose tracked = ClientBodies.get(entity.getId());
        if (tracked == null && !(dev.ragdoll.forge.body.BodyManager.animatedLocomotion() && entity.isAlive() && dev.ragdoll.forge.body.HostTypes.eligible(entity))) return;
        PoseSource pose = tracked==null ? dev.ragdoll.forge.client.AnimatedPose.base(entity,partialTick) : PoseSource.sized(tracked,dev.ragdoll.forge.body.HostTypes.size(entity));
        pose = dev.ragdoll.forge.client.RunPose.apply(pose,entity,partialTick);
        pose = dev.ragdoll.forge.client.CombatPose.apply(pose, entity, partialTick);
        pose=dev.ragdoll.forge.client.AnimatedPose.transition(entity,pose,tracked!=null,partialTick);
        ci.cancel();
        if (entity.isInvisible()) return;
        @SuppressWarnings("unchecked")
        LivingEntityRenderer<LivingEntity, ?> self = (LivingEntityRenderer<LivingEntity, ?>) (Object) this;
        ResourceLocation texture = self.getTextureLocation(entity);
        VertexConsumer vc = buffers.getBuffer(RenderType.entityCutout(texture));
        int overlay = LivingEntityRenderer.getOverlayCoords(entity, 0.0f);
        PoseRenderer.draw(pose, entity, partialTick, RagdollModel.slim(entity), poseStack, vc, light, overlay);
        EquipmentRenderer.draw(pose, entity, partialTick, poseStack, buffers, light);
        PoseRenderer.drawArrows(pose, entity, partialTick, poseStack, buffers, light);
    }
}
