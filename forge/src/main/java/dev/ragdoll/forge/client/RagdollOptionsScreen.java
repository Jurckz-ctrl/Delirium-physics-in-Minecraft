package dev.ragdoll.forge.client;

import dev.ragdoll.forge.RagdollOptions;
import dev.ragdoll.forge.RagdollOptions.SkeletonHitbox;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

final class RagdollOptionsScreen extends Screen {
    private final Screen parent;
    private SkeletonHitbox skeletonHitbox = RagdollOptions.skeletonHitbox();
    private boolean editable;

    RagdollOptionsScreen(Screen parent) {
        super(Component.translatable("activeragdoll.options.title"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        editable = RagdollOptions.SPEC.isLoaded()
                && (minecraft.getConnection() == null || minecraft.getSingleplayerServer() != null);
        CycleButton<SkeletonHitbox> hitbox = CycleButton.<SkeletonHitbox>builder(mode -> Component.translatable(
                        mode == SkeletonHitbox.HUMANOID ? "activeragdoll.options.humanoid" : "activeragdoll.options.slim"))
                .withValues(SkeletonHitbox.values())
                .withInitialValue(skeletonHitbox)
                .create(width / 2 - 110, height / 2 - 20, 220, 20,
                        Component.translatable("activeragdoll.options.skeleton_hitbox"),
                        (button, mode) -> skeletonHitbox = mode);
        hitbox.active = editable;
        addRenderableWidget(hitbox);
        addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, button -> {
            if (editable) RagdollOptions.saveSkeletonHitbox(skeletonHitbox);
            onClose();
        }).bounds(width / 2 - 75, height - 32, 150, 20).build());
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics);
        graphics.drawCenteredString(font, title, width / 2, height / 2 - 45, 0xffffff);
        String hint = editable ? "activeragdoll.options.hitbox_hint" : "activeragdoll.options.server_config";
        var lines = font.split(Component.translatable(hint), Math.max(80, width - 32));
        for (int i = 0; i < lines.size(); i++) {
            graphics.drawCenteredString(font, lines.get(i), width / 2, height / 2 + 10 + i * 10, 0xaaaaaa);
        }
        super.render(graphics, mouseX, mouseY, partialTick);
    }
}
