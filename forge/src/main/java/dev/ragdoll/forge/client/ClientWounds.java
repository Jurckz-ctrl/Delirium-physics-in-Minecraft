package dev.ragdoll.forge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.ragdoll.physics.Skeleton;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.IllagerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Arrow;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Client copy of the arrows stuck in entities, and their drawing (vanilla's stuck-arrow way). */
public final class ClientWounds {
    private ClientWounds() {}

    /** part, px, py, pz (absolute model px), dx, dy, dz (model space flight direction). */
    private static final Map<Integer, List<float[]>> ARROWS = new HashMap<>();
    private static Arrow cachedArrow;

    public static void set(int id, List<float[]> arrows) {
        if (arrows.isEmpty()) ARROWS.remove(id);
        else ARROWS.put(id, arrows);
    }

    public static List<float[]> get(int id) {
        return ARROWS.get(id);
    }

    public static void remove(int id) {
        ARROWS.remove(id);
    }

    public static void clear() {
        ARROWS.clear();
        cachedArrow = null;
    }

    /** Draws one arrow in the current model space (absolute model px space of its box, /16 already applied). */
    static void drawArrow(PoseStack poseStack, MultiBufferSource buffers, int light, Entity owner, float[] a, float tickDelta) {
        poseStack.pushPose();
        poseStack.translate(a[1] / 16f, a[2] / 16f, a[3] / 16f);
        float dx = a[4], dy = a[5], dz = a[6];      // vanilla's stuck arrows take the flight direction (into the body)
        float h = Mth.sqrt(dx * dx + dz * dz);
        if (cachedArrow == null || cachedArrow.level() != owner.level()) {
            cachedArrow = new Arrow(owner.level(), owner.getX(), owner.getY(), owner.getZ());
        } else {
            cachedArrow.setPosRaw(owner.getX(), owner.getY(), owner.getZ());
        }
        cachedArrow.setYRot((float) (Math.atan2(dx, dz) * 57.2957763671875));
        cachedArrow.setXRot((float) (Math.atan2(dy, h) * 57.2957763671875));
        cachedArrow.yRotO = cachedArrow.getYRot();
        cachedArrow.xRotO = cachedArrow.getXRot();
        Minecraft.getInstance().getEntityRenderDispatcher().render(cachedArrow, 0, 0, 0, 0, tickDelta, poseStack, buffers, light);
        poseStack.popPose();
    }

    /** For the vanilla-animated body: the vanilla part a render box belongs to. */
    static ModelPart vanillaPart(EntityModel<?> model, int box) {
        if (model instanceof IllagerModel<?> illager) {
            return illager.root().getChild(switch (box) {
                case Skeleton.HEAD -> "head";
                case Skeleton.BODY -> "body";
                case Skeleton.R_UARM, Skeleton.R_LARM -> "right_arm";
                case Skeleton.L_UARM, Skeleton.L_LARM -> "left_arm";
                case Skeleton.R_THIGH, Skeleton.R_SHIN -> "right_leg";
                default -> "left_leg";
            });
        }
        HumanoidModel<?> m = (HumanoidModel<?>) model;
        return switch (box) {
            case Skeleton.HEAD -> m.head;
            case Skeleton.BODY -> m.body;
            case Skeleton.R_UARM, Skeleton.R_LARM -> m.rightArm;
            case Skeleton.L_UARM, Skeleton.L_LARM -> m.leftArm;
            case Skeleton.R_THIGH, Skeleton.R_SHIN -> m.rightLeg;
            default -> m.leftLeg;
        };
    }
}
