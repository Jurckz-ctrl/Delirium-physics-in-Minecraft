package dev.ragdoll.mixin.client;

import dev.ragdoll.entity.PoseSource;
import dev.ragdoll.physics.BipedSize;

import dev.ragdoll.client.ClientBodies;
import dev.ragdoll.client.EquipmentRenderer;
import dev.ragdoll.client.PoseRenderer;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.LivingEntityRenderer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.LivingEntity;
import net.minecraft.util.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Living entities that have a server-side physics body are drawn from that body. */
@Mixin(LivingEntityRenderer.class)
public abstract class LivingEntityRendererMixin {
    @Inject(method = "render(Lnet/minecraft/entity/LivingEntity;FFLnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/VertexConsumerProvider;I)V",
            at = @At("HEAD"), cancellable = true)
    private void activeragdoll$renderBody(LivingEntity entity, float yaw, float tickDelta, MatrixStack matrices,
                                          VertexConsumerProvider vertexConsumers, int light, CallbackInfo ci) {
        ClientBodies.Pose tracked = ClientBodies.get(entity.getId());
        if (tracked == null) return;
        PoseSource pose = PoseSource.sized(tracked, entity.isBaby() ? BipedSize.BABY : BipedSize.ADULT);
        ci.cancel();
        if (entity.isInvisible()) return;
        @SuppressWarnings("unchecked")
        LivingEntityRenderer<LivingEntity, ?> self = (LivingEntityRenderer<LivingEntity, ?>) (Object) this;
        Identifier texture = self.getTexture(entity);
        VertexConsumer vc = vertexConsumers.getBuffer(RenderLayer.getEntityCutout(texture));
        int overlay = LivingEntityRenderer.getOverlay(entity, 0.0f);
        PoseRenderer.draw(pose, entity, tickDelta, matrices, vc, light, overlay);
        EquipmentRenderer.draw(pose, entity, tickDelta, matrices, vertexConsumers, light);
        PoseRenderer.drawArrows(pose, entity, tickDelta, matrices, vertexConsumers, light);
    }
}
