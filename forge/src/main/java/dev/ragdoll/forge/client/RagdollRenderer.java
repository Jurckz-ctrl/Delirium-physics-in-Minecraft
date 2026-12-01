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
    private static final ResourceLocation SKELETON_TEXTURE = new ResourceLocation("textures/entity/skeleton/skeleton.png");

    public RagdollRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
        this.shadowRadius = 0.4f;
    }

    @Override
    public void render(RagdollEntity entity, float yaw, float tickDelta, PoseStack poseStack,
                       MultiBufferSource buffers, int light) {
        if (!entity.hasState()) return;
        boolean slim = entity.skeletonSkin();
        PoseRenderer.draw(entity, entity, tickDelta, slim, poseStack,
                buffers.getBuffer(RenderType.entityCutout(getTextureLocation(entity))), light, OverlayTexture.NO_OVERLAY);
        EquipmentRenderer.draw(entity, entity, tickDelta, poseStack, buffers, light);
        BodyBlood.draw(entity,entity,tickDelta,poseStack,buffers,light);
        PoseRenderer.drawArrows(entity, entity, tickDelta, poseStack, buffers, light);
        super.render(entity, yaw, tickDelta, poseStack, buffers, light);
    }

    @Override
    public boolean shouldRender(RagdollEntity entity, Frustum frustum, double x, double y, double z) {
        return entity.hasState() && entity.shouldRender(x, y, z) && frustum.isVisible(entity.getBoundingBox().inflate(0.5));
    }

    @Override
    public ResourceLocation getTextureLocation(RagdollEntity entity) {
        if(entity.skinTexture()!=null)return entity.skinTexture();
        return entity.skeletonSkin() ? SKELETON_TEXTURE : TEXTURE;
    }
}
