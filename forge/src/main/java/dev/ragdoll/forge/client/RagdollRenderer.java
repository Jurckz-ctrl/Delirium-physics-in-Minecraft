package dev.ragdoll.forge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.ragdoll.forge.entity.RagdollEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;

/** Renders passive ragdolls (dead bodies). Texture: the test host's (zombie) skin for now. */
public class RagdollRenderer extends EntityRenderer<RagdollEntity> {
    private static final ResourceLocation TEXTURE = new ResourceLocation("textures/entity/zombie/zombie.png");

    public RagdollRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
        this.shadowRadius = 0.4f;
    }

    @Override
    public void render(RagdollEntity entity, float yaw, float tickDelta, PoseStack poseStack,
                       MultiBufferSource buffers, int light) {
        if (!entity.hasState()) return;
        PoseRenderer.draw(entity, entity, tickDelta, poseStack,
                buffers.getBuffer(RenderType.entityCutoutNoCull(TEXTURE)), light, OverlayTexture.NO_OVERLAY);
        EquipmentRenderer.draw(entity, entity, tickDelta, poseStack, buffers, light);
        PoseRenderer.drawArrows(entity, entity, tickDelta, poseStack, buffers, light);
        super.render(entity, yaw, tickDelta, poseStack, buffers, light);
    }

    @Override
    public boolean shouldRender(RagdollEntity entity, Frustum frustum, double x, double y, double z) {
        return entity.hasState() && entity.shouldRender(x, y, z) && frustum.isVisible(entity.getBoundingBox().inflate(0.5));
    }

    @Override
    public ResourceLocation getTextureLocation(RagdollEntity entity) {
        return TEXTURE;
    }
}
