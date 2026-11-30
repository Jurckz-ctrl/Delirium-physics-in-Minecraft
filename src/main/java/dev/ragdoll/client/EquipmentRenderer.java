package dev.ragdoll.client;

import dev.ragdoll.entity.PoseSource;
import dev.ragdoll.entity.RagdollEntity;
import dev.ragdoll.physics.Skeleton;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.model.Dilation;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.model.TexturedModelData;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.TexturedRenderLayers;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.model.ArmorEntityModel;
import net.minecraft.client.render.model.json.ModelTransformationMode;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.LivingEntity;
import net.minecraft.item.ArmorItem;
import net.minecraft.item.ArmorMaterial;
import net.minecraft.item.ArmorMaterials;
import net.minecraft.item.DyeableArmorItem;
import net.minecraft.item.ItemStack;
import net.minecraft.item.trim.ArmorTrim;
import net.minecraft.util.Arm;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.RotationAxis;
import org.joml.Quaternionf;

/** Draws worn equipment from the same interpolated pose as the body. */
public final class EquipmentRenderer {
    private EquipmentRenderer() {}

    private static final EquipmentSlot[] ARMOR = {EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET, EquipmentSlot.HEAD};
    private static final ModelPart INNER = armorModel(0.5f);
    private static final ModelPart OUTER = armorModel(1f);

    private static ModelPart armorModel(float dilation) {
        return TexturedModelData.of(ArmorEntityModel.getModelData(new Dilation(dilation)), 64, 32).createModel();
    }

    public static void draw(PoseSource pose, Entity entity, float tickDelta, MatrixStack matrices,
                            VertexConsumerProvider consumers, int light) {
        LivingEntity living = entity instanceof LivingEntity host ? host : null;
        RagdollEntity corpse = entity instanceof RagdollEntity body ? body : null;
        if (living == null && corpse == null) return;

        double x = MathHelper.lerp(tickDelta, entity.lastRenderX, entity.getX());
        double y = MathHelper.lerp(tickDelta, entity.lastRenderY, entity.getY());
        double z = MathHelper.lerp(tickDelta, entity.lastRenderZ, entity.getZ());
        for (EquipmentSlot slot : ARMOR) {
            ItemStack stack = living != null ? living.getEquippedStack(slot) : corpse.equipment(slot);
            if (stack.getItem() instanceof ArmorItem armor && armor.getSlotType() == slot) {
                drawArmor(pose, entity, tickDelta, x, y, z, matrices, consumers, light, slot, stack, armor);
            }
        }
        ItemStack main = living != null ? living.getMainHandStack() : corpse.equipment(EquipmentSlot.MAINHAND);
        ItemStack off = living != null ? living.getOffHandStack() : corpse.equipment(EquipmentSlot.OFFHAND);
        Arm hand = living != null ? living.getMainArm() : corpse.mainArm();
        drawHeld(pose, entity, living, main, hand == Arm.LEFT, tickDelta, x, y, z, matrices, consumers, light);
        drawHeld(pose, entity, living, off, hand == Arm.RIGHT, tickDelta, x, y, z, matrices, consumers, light);
    }

    private static void drawHeld(PoseSource pose, Entity entity, LivingEntity living, ItemStack stack, boolean left,
                                 float tickDelta, double x, double y, double z, MatrixStack matrices,
                                 VertexConsumerProvider consumers, int light) {
        if (stack.isEmpty()) return;
        matrices.push();
        try {
            placeHeldItem(pose, left, tickDelta, x, y, z, matrices);
            ModelTransformationMode mode = left ? ModelTransformationMode.THIRD_PERSON_LEFT_HAND
                    : ModelTransformationMode.THIRD_PERSON_RIGHT_HAND;
            MinecraftClient.getInstance().getItemRenderer().renderItem(living, stack, mode, left, matrices,
                    consumers, entity.getWorld(), light, OverlayTexture.DEFAULT_UV, entity.getId() + (left ? 1 : 0));
        } finally {
            matrices.pop();
        }
    }

    static void placeHeldItem(PoseSource pose, boolean left, float tickDelta,
                              double x, double y, double z, MatrixStack matrices) {
        placePart(pose, left ? Skeleton.L_LARM : Skeleton.R_LARM, tickDelta, x, y, z, matrices);
        // Vanilla third-person grip in absolute biped model coordinates, following the forearm.
        matrices.translate(left ? 6 / 16.0 : -6 / 16.0, 12 / 16.0, -2 / 16.0);
        matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(-90));
        matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(180));
    }

    private static void drawArmor(PoseSource pose, Entity entity, float tickDelta, double x, double y, double z,
                                  MatrixStack matrices, VertexConsumerProvider consumers, int light,
                                  EquipmentSlot slot, ItemStack stack, ArmorItem armor) {
        MinecraftClient client = MinecraftClient.getInstance();
        boolean inner = slot == EquipmentSlot.LEGS;
        ArmorMaterial material = armor.getMaterial();
        Identifier base = armorTexture(material, inner, false);
        if (base == null || (!(material instanceof ArmorMaterials) && client.getResourceManager().getResource(base).isEmpty())) return;

        int color = armor instanceof DyeableArmorItem dyeable ? dyeable.getColor(stack) : 0xffffff;
        drawArmorMesh(pose, tickDelta, x, y, z, matrices, consumers.getBuffer(RenderLayer.getArmorCutoutNoCull(base)), light, slot, color);
        if (armor instanceof DyeableArmorItem) {
            Identifier overlay = armorTexture(material, inner, true);
            if (client.getResourceManager().getResource(overlay).isPresent()) {
                drawArmorMesh(pose, tickDelta, x, y, z, matrices,
                        consumers.getBuffer(RenderLayer.getArmorCutoutNoCull(overlay)), light, slot, 0xffffff);
            }
        }
        ArmorTrim trim = ArmorTrim.getTrim(entity.getWorld().getRegistryManager(), stack).orElse(null);
        if (trim != null) {
            Identifier trimId = inner ? trim.getLeggingsModelId(material) : trim.getGenericModelId(material);
            var atlas = client.getBakedModelManager().getAtlas(TexturedRenderLayers.ARMOR_TRIMS_ATLAS_TEXTURE);
            VertexConsumer pattern = atlas.getSprite(trimId).getTextureSpecificVertexConsumer(consumers.getBuffer(TexturedRenderLayers.getArmorTrims()));
            drawArmorMesh(pose, tickDelta, x, y, z, matrices, pattern, light, slot, 0xffffff);
        }
        if (stack.hasGlint()) {
            drawArmorMesh(pose, tickDelta, x, y, z, matrices,
                    consumers.getBuffer(RenderLayer.getArmorEntityGlint()), light, slot, 0xffffff);
        }
    }

    private static Identifier armorTexture(ArmorMaterial material, boolean inner, boolean overlay) {
        Identifier name = Identifier.tryParse(material.getName());
        if (name == null) return null;
        return new Identifier(name.getNamespace(), "textures/models/armor/" + name.getPath()
                + (inner ? "_layer_2" : "_layer_1") + (overlay ? "_overlay.png" : ".png"));
    }

    private static void drawArmorMesh(PoseSource pose, float tickDelta, double x, double y, double z,
                                      MatrixStack matrices, VertexConsumer consumer, int light, EquipmentSlot slot, int color) {
        float red = ((color >> 16) & 255) / 255f;
        float green = ((color >> 8) & 255) / 255f;
        float blue = (color & 255) / 255f;
        boolean inner = slot == EquipmentSlot.LEGS;
        int overlay = OverlayTexture.DEFAULT_UV;
        if (slot != EquipmentSlot.FEET) {
            matrices.push();
            try {
                boolean head = slot == EquipmentSlot.HEAD;
                placePart(pose, head ? Skeleton.HEAD : Skeleton.BODY, tickDelta, x, y, z, matrices);
                ModelPart model = inner ? INNER : OUTER;
                model.getChild(head ? "head" : "body").render(matrices, consumer, light, overlay, red, green, blue, 1);
                if (head) model.getChild("hat").render(matrices, consumer, light, overlay, red, green, blue, 1);
            } finally {
                matrices.pop();
            }
        }
        if (slot != EquipmentSlot.HEAD) {
            LimbMesh.drawArmor(pose, tickDelta, x, y, z, matrices, consumer, light, overlay,
                    slot == EquipmentSlot.CHEST, inner, red, green, blue);
        }
    }

    private static void placePart(PoseSource pose, int part, float tickDelta,
                                  double x, double y, double z, MatrixStack matrices) {
        double[] t = new double[3];
        Quaternionf q = new Quaternionf();
        pose.lerpPart(part, tickDelta, t, q);
        matrices.translate(t[0] - x, t[1] - y, t[2] - z);
        matrices.multiply(q);
        float scale = (float) pose.size().part(part);
        matrices.scale(-scale, -scale, scale);
    }
}
