package dev.ragdoll.forge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.ragdoll.entity.PoseSource;
import dev.ragdoll.physics.Skeleton;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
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
                            PoseStack poseStack, VertexConsumer vc, int light, int overlay) {
        draw(pose, entity, tickDelta, false, poseStack, vc, light, overlay);
    }

    /** `slim`: drawn as a skeleton (its head, torso and 2 px limbs on the 64x32 skin). */
    public static void draw(PoseSource pose, Entity entity, float tickDelta, boolean slim,
                            PoseStack poseStack, VertexConsumer vc, int light, int overlay) {
        boolean piglin=entity instanceof net.minecraft.world.entity.monster.piglin.AbstractPiglin || entity instanceof dev.ragdoll.forge.entity.RagdollEntity corpse && corpse.piglinSkin();
        ModelPart[] parts = piglin?RagdollModel.piglinParts():RagdollModel.parts(slim);
        double ex = Mth.lerp(tickDelta, entity.xOld, entity.getX());
        double ey = Mth.lerp(tickDelta, entity.yOld, entity.getY());
        double ez = Mth.lerp(tickDelta, entity.zOld, entity.getZ());
        double[] t = new double[3];
        Quaternionf q = new Quaternionf();
        // head and torso: rigid boxes
        for (int p : new int[]{Skeleton.HEAD, Skeleton.BODY}) {
            pose.lerpPart(p, tickDelta, t, q);
            poseStack.pushPose();
            poseStack.translate(t[0] - ex, t[1] - ey, t[2] - ez);
            poseStack.mulPose(q);
            float scale = (float) pose.size().part(p);
            poseStack.scale(-scale, -scale, scale);
            drawPart(parts[p], PIVOTS[p], poseStack, vc, light, overlay);
            if (p == Skeleton.HEAD && !piglin) drawPart(RagdollModel.hat(slim), PIVOTS[p], poseStack, vc, light, overlay);
            if(p==Skeleton.BODY && !slim && !piglin)drawPart(RagdollModel.jacket(),PIVOTS[p],poseStack,vc,light,overlay);
            poseStack.popPose();
        }
        // arms and legs: one bendable mesh each
        if(piglin)LimbMesh.drawPiglin(pose,tickDelta,ex,ey,ez,poseStack,vc,light,overlay);
        else LimbMesh.draw(pose, tickDelta, ex, ey, ez, poseStack, vc, light, overlay, slim);
        if(!slim)LimbMesh.drawOuter(pose,tickDelta,ex,ey,ez,poseStack,vc,light,overlay,piglin);
    }

    /** The arrows stuck in this entity, each riding on its body box. Call after the body is drawn. */
    public static void drawArrows(PoseSource pose, Entity entity, float tickDelta, PoseStack poseStack,
                                  MultiBufferSource buffers, int light) {
        java.util.List<float[]> arrows = ClientWounds.get(entity.getId());
        if (arrows == null) return;
        double ex = Mth.lerp(tickDelta, entity.xOld, entity.getX());
        double ey = Mth.lerp(tickDelta, entity.yOld, entity.getY());
        double ez = Mth.lerp(tickDelta, entity.zOld, entity.getZ());
        double[] t = new double[3];
        Quaternionf q = new Quaternionf();
        for (float[] a : arrows) {
            pose.lerpPart((int) a[0], tickDelta, t, q);
            poseStack.pushPose();
            poseStack.translate(t[0] - ex, t[1] - ey, t[2] - ez);
            poseStack.mulPose(q);
            float scale = (float) pose.size().part((int) a[0]);
            poseStack.scale(-scale, -scale, scale);
            ClientWounds.drawArrow(poseStack, buffers, light, entity, a, tickDelta);
            poseStack.popPose();
        }
    }

    private static void drawPart(ModelPart part, float[] pivot, PoseStack poseStack, VertexConsumer vc, int light, int overlay) {
        part.setPos(pivot[0], pivot[1], pivot[2]);
        part.setRotation(0, 0, 0);
        part.render(poseStack, vc, light, overlay);
    }
}
