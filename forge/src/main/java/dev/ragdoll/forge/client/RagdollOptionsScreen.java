package dev.ragdoll.forge.client;

import dev.ragdoll.forge.AnimationOptions;
import dev.ragdoll.forge.BloodOptions;
import dev.ragdoll.forge.RagdollOptions;
import dev.ragdoll.forge.RagdollOptions.SkeletonHitbox;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraftforge.common.ForgeConfigSpec;

import java.util.LinkedHashMap;
import java.util.Map;

final class RagdollOptionsScreen extends Screen {
    private final Screen parent;
    private SkeletonHitbox skeletonHitbox = RagdollOptions.skeletonHitbox();
    private final Map<ForgeConfigSpec.BooleanValue, Boolean> bloodSettings = new LinkedHashMap<>();
    private Boolean animatedLocomotion;
    private boolean editable;

    RagdollOptionsScreen(Screen parent) {
        super(Component.translatable("activeragdoll.options.title"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        boolean local = minecraft.getConnection() == null || minecraft.getSingleplayerServer() != null;
        editable = RagdollOptions.SPEC.isLoaded() && local;
        CycleButton<SkeletonHitbox> hitbox = CycleButton.<SkeletonHitbox>builder(mode -> Component.translatable(
                        mode == SkeletonHitbox.HUMANOID ? "activeragdoll.options.humanoid" : "activeragdoll.options.slim"))
                .withValues(SkeletonHitbox.values())
                .withInitialValue(skeletonHitbox)
                .create(width / 2 - 122, height / 2 - 57, 244, 20,
                        Component.translatable("activeragdoll.options.skeleton_hitbox"),
                        (button, mode) -> skeletonHitbox = mode);
        hitbox.active = editable;
        hitbox.setTooltip(Tooltip.create(Component.translatable(editable
                ? "activeragdoll.options.hitbox_hint" : "activeragdoll.options.server_controlled")));
        addRenderableWidget(hitbox);

        boolean animationLoaded = AnimationOptions.SERVER.isLoaded();
        if (animatedLocomotion == null && animationLoaded) animatedLocomotion = AnimationOptions.ENABLED.get();
        CycleButton<Boolean> animation = CycleButton.onOffBuilder(Boolean.TRUE.equals(animatedLocomotion))
                .create(width / 2 - 122, height / 2 - 33, 244, 20,
                        Component.translatable("activeragdoll.options.animated_locomotion"),
                        (button, value) -> animatedLocomotion = value);
        animation.active = local && animationLoaded;
        String animationHint = animation.active ? "animated_locomotion_hint"
                : local ? "open_world" : "server_controlled";
        animation.setTooltip(Tooltip.create(Component.translatable("activeragdoll.options." + animationHint)));
        addRenderableWidget(animation);

        if (BloodOptions.CLIENT.isLoaded()) {
            int x = width / 2 - 122, y = height / 2 - 4;
            addBloodToggle("ground_blood", BloodOptions.GROUND_BLOOD, x, y);
            addBloodToggle("body_blood", BloodOptions.BODY_BLOOD, x + 124, y);
            addBloodToggle("armor_blood", BloodOptions.ARMOR_BLOOD, x, y + 23);
            addBloodToggle("wounds", BloodOptions.WOUNDS, x + 124, y + 23);
        }
        addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, button -> {
            if (editable) RagdollOptions.saveSkeletonHitbox(skeletonHitbox);
            if (animation.active && animatedLocomotion != null
                    && AnimationOptions.SERVER.isLoaded() && AnimationOptions.ENABLED.get() != animatedLocomotion) {
                AnimationOptions.ENABLED.set(animatedLocomotion);
                AnimationOptions.SERVER.save();
            }
            if (!bloodSettings.isEmpty() && BloodOptions.CLIENT.isLoaded()) {
                bloodSettings.forEach(ForgeConfigSpec.BooleanValue::set);
                BloodOptions.CLIENT.save();
                if (!BloodOptions.GROUND_BLOOD.get()) ClientBlood.clear();
            }
            onClose();
        }).bounds(width / 2 - 75, height / 2 + 45, 150, 20).build());
    }

    private void addBloodToggle(String key, ForgeConfigSpec.BooleanValue setting, int x, int y) {
        boolean selected = bloodSettings.computeIfAbsent(setting, value -> value.get());
        addRenderableWidget(CycleButton.onOffBuilder(selected).create(x, y, 120, 20,
                Component.translatable("activeragdoll.options." + key),
                (button, value) -> bloodSettings.put(setting, value)));
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics);
        graphics.drawCenteredString(font, title, width / 2, height / 2 - 74, 0xffffff);
        super.render(graphics, mouseX, mouseY, partialTick);
    }
}
