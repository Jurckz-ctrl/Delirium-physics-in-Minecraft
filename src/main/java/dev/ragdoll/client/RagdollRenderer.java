package dev.ragdoll.client;

import dev.ragdoll.entity.RagdollEntity;
import net.minecraft.client.render.Frustum;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.EntityRenderer;
import net.minecraft.client.render.entity.EntityRendererFactory;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;

/** Renders passive ragdolls (dead bodies). Texture: the test host's (zombie) skin for now. */
public class RagdollRenderer extends EntityRenderer<RagdollEntity> {
    private static final Identifier TEXTURE = new Identifier("textures/entity/zombie/zombie.png");

    public RagdollRenderer(EntityRendererFactory.Context ctx) {
        super(ctx);
        this.shadowRadius = 0.4f;
    }

    @Override
    public void render(RagdollEntity entity, float yaw, float tickDelta, MatrixStack matrices,
                       VertexConsumerProvider vertexConsumers, int light) {
        if (!entity.hasState()) return;
        PoseRenderer.draw(entity, entity, tickDelta, matrices,
                vertexConsumers.getBuffer(RenderLayer.getEntityCutoutNoCull(TEXTURE)), light, OverlayTexture.DEFAULT_UV);
        EquipmentRenderer.draw(entity, entity, tickDelta, matrices, vertexConsumers, light);
        PoseRenderer.drawArrows(entity, entity, tickDelta, matrices, vertexConsumers, light);
        super.render(entity, yaw, tickDelta, matrices, vertexConsumers, light);
    }

    @Override
    public boolean shouldRender(RagdollEntity entity, Frustum frustum, double x, double y, double z) {
        return entity.hasState() && entity.shouldRender(x, y, z) && frustum.isVisible(entity.getBoundingBox().expand(0.5));
    }

    @Override
    public Identifier getTexture(RagdollEntity entity) {
        return TEXTURE;
    }
}
