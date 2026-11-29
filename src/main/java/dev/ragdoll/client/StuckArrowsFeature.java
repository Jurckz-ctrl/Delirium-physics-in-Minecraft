package dev.ragdoll.client;

import dev.ragdoll.physics.Skeleton;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.feature.FeatureRenderer;
import net.minecraft.client.render.entity.feature.FeatureRendererContext;
import net.minecraft.client.render.entity.model.BipedEntityModel;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.LivingEntity;

import java.util.List;

/** Our real-hit-point arrows on a mob drawn by its vanilla animation (not ragdolled). */
public class StuckArrowsFeature<T extends LivingEntity, M extends BipedEntityModel<T>> extends FeatureRenderer<T, M> {
    public StuckArrowsFeature(FeatureRendererContext<T, M> context) {
        super(context);
    }

    @Override
    public void render(MatrixStack matrices, VertexConsumerProvider vcp, int light, T entity,
                       float limbAngle, float limbDistance, float tickDelta, float animationProgress, float headYaw, float headPitch) {
        List<float[]> arrows = ClientWounds.get(entity.getId());
        if (arrows == null) return;
        M model = getContextModel();
        for (float[] a : arrows) {
            int box = (int) a[0];
            ModelPart part = ClientWounds.vanillaPart(model, box);
            double[] pv = Skeleton.PIVOT[box];
            matrices.push();
            part.rotate(matrices);
            // the arrow is stored in absolute model px; the part's own pivot is already applied
            matrices.translate(-pv[0] / 16f, -pv[1] / 16f, -pv[2] / 16f);
            ClientWounds.drawArrow(matrices, vcp, light, entity, a, tickDelta);
            matrices.pop();
        }
    }
}
