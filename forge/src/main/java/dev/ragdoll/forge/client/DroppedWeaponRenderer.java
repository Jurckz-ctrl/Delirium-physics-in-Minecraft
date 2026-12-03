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
            var stack = entity.getItem();
            var transforms = items.getModel(stack, entity.level(), null, entity.getId()).getTransforms();
            var ratio = heldScale(stack);
            if (ratio == null) ratio = ratio(transforms.thirdPersonRightHand.scale, transforms.fixed.scale);
            matrices.scale(ratio.x, ratio.y, ratio.z);
            items.renderStatic(stack,ItemDisplayContext.FIXED,light,OverlayTexture.NO_OVERLAY,
                    matrices,buffers,entity.level(),entity.getId());
        } finally {matrices.popPose();}
        super.render(entity,yaw,delta,matrices,buffers,light);
    }
    private static org.joml.Vector3f ratio(org.joml.Vector3f hand, org.joml.Vector3f fixed) {
        if (fixed.x == 0 || fixed.y == 0 || fixed.z == 0) return new org.joml.Vector3f(1);
        return new org.joml.Vector3f(hand).div(fixed);
    }

    private record GunScale(java.lang.reflect.Method display, java.lang.reflect.Method transform,
                            java.lang.reflect.Method scale, java.lang.reflect.Method hand, java.lang.reflect.Method fixed) {}
    private static final GunScale GUN_SCALE = findGunScale();

    private static GunScale findGunScale() {
        if (!net.minecraftforge.fml.ModList.get().isLoaded("tacz")) return null;
        try {
            var display = Class.forName("com.tacz.guns.api.TimelessAPI").getMethod("getGunDisplay", net.minecraft.world.item.ItemStack.class);
            var transform = Class.forName("com.tacz.guns.client.resource.GunDisplayInstance").getMethod("getTransform");
            var scale = transform.getReturnType().getMethod("getScale");
            return new GunScale(display, transform, scale, scale.getReturnType().getMethod("getThirdPerson"),
                    scale.getReturnType().getMethod("getFixed"));
        } catch (ReflectiveOperationException e) { return null; }
    }

    private static org.joml.Vector3f heldScale(net.minecraft.world.item.ItemStack stack) {
        if (GUN_SCALE == null) return null;
        try {
            var gun = (java.util.Optional<?>) GUN_SCALE.display.invoke(null, stack);
            if (gun.isEmpty()) return null;
            var transform = GUN_SCALE.transform.invoke(gun.get());
            if (transform == null) return null;
            var scale = GUN_SCALE.scale.invoke(transform);
            if (scale == null) return null;
            var hand = (org.joml.Vector3f) GUN_SCALE.hand.invoke(scale);
            var fixed = (org.joml.Vector3f) GUN_SCALE.fixed.invoke(scale);
            return hand == null || fixed == null ? null : ratio(hand, fixed);
        } catch (ReflectiveOperationException e) { return null; }
    }

    @Override public ResourceLocation getTextureLocation(DroppedWeaponEntity entity) {
        return TextureAtlas.LOCATION_BLOCKS;
    }
}
