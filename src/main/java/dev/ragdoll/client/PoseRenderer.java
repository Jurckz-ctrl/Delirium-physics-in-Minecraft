package dev.ragdoll.client;

import dev.ragdoll.entity.PoseSource;
import dev.ragdoll.physics.Skeleton;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.Entity;
import net.minecraft.util.math.MathHelper;
import org.joml.Quaternionf;

/**
 * Draws the 10 segment humanoid with every part placed by its physics transform.
 * Physics maps L space -> world; part geometry is in model px with a (-1,-1,1) flip, so each
 * part is drawn with translate(t) * rotate(q) * scale(-1,-1,1) and its vanilla pivot.
 */
public final class PoseRenderer {
    private PoseRenderer() {}

    private static final float[][] PIVOTS = new float[Skeleton.PARTS][3];

    static {
        for (int p = 0; p < Skeleton.PARTS; p++)
            for (int a = 0; a < 3; a++) PIVOTS[p][a] = (float) Skeleton.PIVOT[p][a];
    }

    public static void draw(PoseSource pose, Entity entity, float tickDelta,
                            MatrixStack matrices, VertexConsumer vc, int light, int overlay) {
        ModelPart[] parts = HumanoidModel.parts();
        double ex = MathHelper.lerp(tickDelta, entity.lastRenderX, entity.getX());
        double ey = MathHelper.lerp(tickDelta, entity.lastRenderY, entity.getY());
        double ez = MathHelper.lerp(tickDelta, entity.lastRenderZ, entity.getZ());
        double[] t = new double[3];
        Quaternionf q = new Quaternionf();
        // head and torso: rigid boxes
        for (int p : new int[]{Skeleton.HEAD, Skeleton.BODY}) {
            pose.lerpPart(p, tickDelta, t, q);
            matrices.push();
            matrices.translate(t[0] - ex, t[1] - ey, t[2] - ez);
            matrices.multiply(q);
            float scale = (float) pose.size().part(p);
            matrices.scale(-scale, -scale, scale);
            drawPart(parts[p], PIVOTS[p], matrices, vc, light, overlay);
            if (p == Skeleton.HEAD) drawPart(HumanoidModel.hat(), PIVOTS[p], matrices, vc, light, overlay);
            matrices.pop();
        }
        // arms and legs: one bendable mesh each
        LimbMesh.draw(pose, tickDelta, ex, ey, ez, matrices, vc, light, overlay);
    }

    /** The arrows stuck in this entity, each riding on its body box. Call after the body is drawn. */
    public static void drawArrows(PoseSource pose, Entity entity, float tickDelta, MatrixStack matrices,
                                  net.minecraft.client.render.VertexConsumerProvider vcp, int light) {
        java.util.List<float[]> arrows = ClientWounds.get(entity.getId());
        if (arrows == null) return;
        double ex = MathHelper.lerp(tickDelta, entity.lastRenderX, entity.getX());
        double ey = MathHelper.lerp(tickDelta, entity.lastRenderY, entity.getY());
        double ez = MathHelper.lerp(tickDelta, entity.lastRenderZ, entity.getZ());
        double[] t = new double[3];
        Quaternionf q = new Quaternionf();
        for (float[] a : arrows) {
            pose.lerpPart((int) a[0], tickDelta, t, q);
            matrices.push();
            matrices.translate(t[0] - ex, t[1] - ey, t[2] - ez);
            matrices.multiply(q);
            float scale = (float) pose.size().part((int) a[0]);
            matrices.scale(-scale, -scale, scale);
            ClientWounds.drawArrow(matrices, vcp, light, entity, a, tickDelta);
            matrices.pop();
        }
    }

    private static void drawPart(ModelPart part, float[] pivot, MatrixStack matrices, VertexConsumer vc, int light, int overlay) {
        part.setPivot(pivot[0], pivot[1], pivot[2]);
        part.setAngles(0, 0, 0);
        part.render(matrices, vc, light, overlay);
    }
}
