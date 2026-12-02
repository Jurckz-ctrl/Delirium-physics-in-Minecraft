package dev.ragdoll.forge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.ragdoll.forge.entity.DroppedWeaponEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemDisplayContext;

public final class DroppedWeaponRenderer extends EntityRenderer<DroppedWeaponEntity> {
    private final ItemRenderer items;
    public DroppedWeaponRenderer(EntityRendererProvider.Context context) {
        super(context);items=context.getItemRenderer();shadowRadius=.25f;
    }
    @Override public void render(DroppedWeaponEntity entity,float yaw,float delta,PoseStack matrices,
                                 MultiBufferSource buffers,int light) {
        matrices.pushPose();
        try {
            // Full-size authored model, resting flat at the collision surface. No idle spin or hover.
            matrices.translate(0,.035,0);
            matrices.mulPose(Axis.YP.rotationDegrees(entity.getYRot()));
            matrices.mulPose(Axis.XP.rotationDegrees(90));
            if(!entity.onGround())matrices.mulPose(Axis.ZP.rotationDegrees((entity.tickCount+delta)*14));
            items.renderStatic(entity.getItem(),ItemDisplayContext.FIXED,light,OverlayTexture.NO_OVERLAY,
                    matrices,buffers,entity.level(),entity.getId());
        } finally {matrices.popPose();}
        super.render(entity,yaw,delta,matrices,buffers,light);
    }
    @Override public ResourceLocation getTextureLocation(DroppedWeaponEntity entity) {
        return TextureAtlas.LOCATION_BLOCKS;
    }
}
