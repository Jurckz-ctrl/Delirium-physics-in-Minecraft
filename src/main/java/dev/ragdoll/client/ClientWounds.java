package dev.ragdoll.client;

import dev.ragdoll.physics.Skeleton;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.model.BipedEntityModel;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.Entity;
import net.minecraft.entity.projectile.ArrowEntity;
import net.minecraft.util.math.MathHelper;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Client copy of the arrows stuck in entities, and their drawing (vanilla's stuck-arrow way). */
public final class ClientWounds {
    private ClientWounds() {}

    /** part, px, py, pz (absolute model px), dx, dy, dz (model space flight direction). */
    private static final Map<Integer, List<float[]>> ARROWS = new HashMap<>();

    public static void set(int id, List<float[]> arrows) {
        if (arrows.isEmpty()) ARROWS.remove(id);
        else ARROWS.put(id, arrows);
    }

    public static List<float[]> get(int id) {
        return ARROWS.get(id);
    }

    public static void clear() {
        ARROWS.clear();
    }

    /** Draws one arrow in the current model space (absolute model px space of its box, /16 already applied). */
    static void drawArrow(MatrixStack matrices, VertexConsumerProvider vcp, int light, Entity owner, float[] a, float tickDelta) {
        matrices.push();
        matrices.translate(a[1] / 16f, a[2] / 16f, a[3] / 16f);
        float dx = a[4], dy = a[5], dz = a[6];      // vanilla's stuck arrows take the flight direction (into the body)
        float h = MathHelper.sqrt(dx * dx + dz * dz);
        ArrowEntity arrow = new ArrowEntity(owner.getWorld(), owner.getX(), owner.getY(), owner.getZ());
        arrow.setYaw((float) (Math.atan2(dx, dz) * 57.2957763671875));
        arrow.setPitch((float) (Math.atan2(dy, h) * 57.2957763671875));
        arrow.prevYaw = arrow.getYaw();
        arrow.prevPitch = arrow.getPitch();
        MinecraftClient.getInstance().getEntityRenderDispatcher().render(arrow, 0, 0, 0, 0, tickDelta, matrices, vcp, light);
        matrices.pop();
    }

    /** For the vanilla-animated body: the vanilla part a render box belongs to. */
    static ModelPart vanillaPart(BipedEntityModel<?> m, int box) {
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
