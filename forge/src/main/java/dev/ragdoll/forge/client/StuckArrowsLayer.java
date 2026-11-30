package dev.ragdoll.forge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.ragdoll.physics.Skeleton;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.world.entity.LivingEntity;

import java.util.List;

/** Our real-hit-point arrows on a mob drawn by its vanilla animation (not ragdolled). */
public class StuckArrowsLayer<T extends LivingEntity, M extends HumanoidModel<T>> extends RenderLayer<T, M> {
    public StuckArrowsLayer(RenderLayerParent<T, M> parent) {
        super(parent);
    }

    @Override
    public void render(PoseStack poseStack, MultiBufferSource buffers, int light, T entity,
                       float limbSwing, float limbSwingAmount, float partialTick, float ageInTicks, float netHeadYaw, float headPitch) {
        List<float[]> arrows = ClientWounds.get(entity.getId());
        if (arrows == null) return;
        M model = getParentModel();
        for (float[] a : arrows) {
            int box = (int) a[0];
            ModelPart part = ClientWounds.vanillaPart(model, box);
            double[] pv = Skeleton.PIVOT[box];
            poseStack.pushPose();
            part.translateAndRotate(poseStack);
            // the arrow is stored in absolute model px; the part's own pivot is already applied
            poseStack.translate(-pv[0] / 16f, -pv[1] / 16f, -pv[2] / 16f);
            ClientWounds.drawArrow(poseStack, buffers, light, entity, a, partialTick);
            poseStack.popPose();
        }
    }
}
