package dev.ragdoll.client;

import dev.ragdoll.RagdollMod;
import dev.ragdoll.physics.Skeleton;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.model.Dilation;
import net.minecraft.client.model.ModelData;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.model.ModelPartBuilder;
import net.minecraft.client.model.ModelPartData;
import net.minecraft.client.model.ModelTransform;
import net.minecraft.client.model.TexturedModelData;
import net.minecraft.client.render.entity.model.EntityModelLayer;
import net.minecraft.util.Identifier;

/**
 * The 10 segment humanoid drawn from a standard 64x64 biped texture (zombie / old player
 * layout, left limbs mirrored). Each vanilla 4x12x4 limb is cut into two 4x6x4 halves; the lower
 * half samples the texture 6px further down so the skin lines up across the elbow / knee.
 */
public final class HumanoidModel {
    private HumanoidModel() {}

    public static final EntityModelLayer LAYER = new EntityModelLayer(new Identifier(RagdollMod.MOD_ID, "humanoid"), "main");

    private static final String[] NAMES = {"head", "body", "r_uarm", "r_larm", "l_uarm", "l_larm", "r_thigh", "r_shin", "l_thigh", "l_shin"};

    public static TexturedModelData create() {
        ModelData data = new ModelData();
        ModelPartData root = data.getRoot();
        root.addChild("head", ModelPartBuilder.create().uv(0, 0).cuboid(-4, -8, -4, 8, 8, 8), ModelTransform.pivot(0, 0, 0));
        root.addChild("hat", ModelPartBuilder.create().uv(32, 0).cuboid(-4, -8, -4, 8, 8, 8, new Dilation(0.5f)), ModelTransform.pivot(0, 0, 0));
        root.addChild("body", ModelPartBuilder.create().uv(16, 16).cuboid(-4, 0, -2, 8, 12, 4), ModelTransform.pivot(0, 0, 0));
        // Each half reaches OVER past the elbow / knee (the upper half 2 px down, the lower half 2 px up)
        // so a bent joint has no hollow wedge on its outside; the extra rows are the texture's own
        // neighbouring rows, so the skin stays continuous. The lower half is inset a hair (no z-fighting
        // with the upper half's faces when the limb is straight).
        final int X = 2;
        Dilation in = new Dilation(-0.03f);
        root.addChild("r_uarm", ModelPartBuilder.create().uv(40, 16).cuboid(-3, -2, -2, 4, 6 + X, 4), ModelTransform.pivot(-5, 2, 0));
        root.addChild("r_larm", ModelPartBuilder.create().uv(40, 22 - X).cuboid(-3, 4 - X, -2, 4, 6 + X, 4, in), ModelTransform.pivot(-5, 2, 0));
        root.addChild("l_uarm", ModelPartBuilder.create().uv(40, 16).mirrored().cuboid(-1, -2, -2, 4, 6 + X, 4), ModelTransform.pivot(5, 2, 0));
        root.addChild("l_larm", ModelPartBuilder.create().uv(40, 22 - X).mirrored().cuboid(-1, 4 - X, -2, 4, 6 + X, 4, in), ModelTransform.pivot(5, 2, 0));
        root.addChild("r_thigh", ModelPartBuilder.create().uv(0, 16).cuboid(-2, 0, -2, 4, 6 + X, 4), ModelTransform.pivot(-1.9f, 12, 0));
        root.addChild("r_shin", ModelPartBuilder.create().uv(0, 22 - X).cuboid(-2, 6 - X, -2, 4, 6 + X, 4, in), ModelTransform.pivot(-1.9f, 12, 0));
        root.addChild("l_thigh", ModelPartBuilder.create().uv(0, 16).mirrored().cuboid(-2, 0, -2, 4, 6 + X, 4), ModelTransform.pivot(1.9f, 12, 0));
        root.addChild("l_shin", ModelPartBuilder.create().uv(0, 22 - X).mirrored().cuboid(-2, 6 - X, -2, 4, 6 + X, 4, in), ModelTransform.pivot(1.9f, 12, 0));
        return TexturedModelData.of(data, 64, 64);
    }

    private static ModelPart[] parts;
    private static ModelPart hat;

    /** Parts in {@link Skeleton} order (baked lazily from the registered layer). */
    public static ModelPart[] parts() {
        if (parts == null) {
            ModelPart root = MinecraftClient.getInstance().getEntityModelLoader().getModelPart(LAYER);
            parts = new ModelPart[Skeleton.PARTS];
            for (int p = 0; p < Skeleton.PARTS; p++) parts[p] = root.getChild(NAMES[p]);
            hat = root.getChild("hat");
        }
        return parts;
    }

    public static ModelPart hat() {
        parts();
        return hat;
    }
}
