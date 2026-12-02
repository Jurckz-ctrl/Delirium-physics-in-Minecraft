package dev.ragdoll.forge.client;

import dev.ragdoll.forge.AnimationOptions;
import dev.ragdoll.forge.AnimationOptions.TurnStyle;
import dev.ragdoll.forge.BloodOptions;
import dev.ragdoll.forge.BloodOptions.Style;
import dev.ragdoll.forge.DismembermentOptions;
import dev.ragdoll.forge.DismembermentOptions.Trigger;
import dev.ragdoll.forge.RagdollOptions;
import dev.ragdoll.forge.RagdollOptions.SkeletonHitbox;
import dev.ragdoll.forge.body.BodyManager;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraftforge.common.ForgeConfigSpec;

import java.util.List;
import java.util.TreeSet;
import java.util.LinkedHashMap;
import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;

final class RagdollOptionsScreen extends Screen {
    private enum MistStyle { OFF, NORMAL, SUBTLE }

    private final Screen parent;
    private SkeletonHitbox skeletonHitbox = RagdollOptions.skeletonHitbox();
    private int simulationDistance = RagdollOptions.simulationDistance();
    private final Map<ForgeConfigSpec.BooleanValue, Boolean> bloodSettings = new LinkedHashMap<>();
    private Style bloodStyle;
    private MistStyle bloodMist;
    private Boolean animatedLocomotion;
    private TurnStyle turnStyle;
    private final Map<Trigger, Boolean> dismemberment = new EnumMap<>(Trigger.class);
    private Boolean continuousBleeding;
    private Boolean skeletonBlood;
    private boolean editable;

    RagdollOptionsScreen(Screen parent) {
        super(Component.translatable("activeragdoll.options.title"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        boolean local = minecraft.getConnection() == null || minecraft.getSingleplayerServer() != null;
        editable = RagdollOptions.SPEC.isLoaded() && local;
        int left = width / 2 - 122, first = titleY() + 15, row = rowSpacing();
        CycleButton<SkeletonHitbox> hitbox = CycleButton.<SkeletonHitbox>builder(mode -> Component.translatable(
                        mode == SkeletonHitbox.HUMANOID ? "activeragdoll.options.humanoid" : "activeragdoll.options.slim"))
                .withValues(SkeletonHitbox.values())
                .withInitialValue(skeletonHitbox)
                .create(left, first, 244, 20,
                        Component.translatable("activeragdoll.options.skeleton_hitbox"),
                        (button, mode) -> skeletonHitbox = mode);
        hitbox.active = editable;
        hitbox.setTooltip(Tooltip.create(Component.translatable(editable
                ? "activeragdoll.options.hitbox_hint" : "activeragdoll.options.server_controlled")));
        addRenderableWidget(hitbox);

        boolean animationLoaded = AnimationOptions.SERVER.isLoaded();
        if (animatedLocomotion == null && animationLoaded) animatedLocomotion = AnimationOptions.ENABLED.get();
        CycleButton<Boolean> animation = CycleButton.onOffBuilder(Boolean.TRUE.equals(animatedLocomotion))
                .create(left, first + row, 244, 20,
                        Component.translatable("activeragdoll.options.animated_locomotion"),
                        (button, value) -> animatedLocomotion = value);
        animation.active = local && animationLoaded;
        String animationHint = animation.active ? "animated_locomotion_hint"
                : local ? "open_world" : "server_controlled";
        animation.setTooltip(Tooltip.create(Component.translatable("activeragdoll.options." + animationHint)));
        addRenderableWidget(animation);

        if (turnStyle == null && animationLoaded) turnStyle = AnimationOptions.TURN_STYLE.get();
        var turns = CycleButton.<TurnStyle>builder(value -> Component.translatable(value == TurnStyle.PHYSICAL
                        ? "activeragdoll.options.turn_physical" : "activeragdoll.options.turn_coordinated"))
                .withValues(TurnStyle.values()).withInitialValue(turnStyle == null ? TurnStyle.COORDINATED : turnStyle)
                .create(left, first + 2 * row, 244, 20, Component.translatable("activeragdoll.options.turn_style"),
                        (button, value) -> turnStyle = value);
        turns.active = local && animationLoaded;
        turns.setTooltip(Tooltip.create(Component.translatable("activeragdoll.options." + (turns.active
                ? "turn_style_hint" : local ? "open_world" : "server_controlled"))));
        addRenderableWidget(turns);

        var distances = new TreeSet<>(List.of(0, 16, 24, 32, 48, 64, 96, 128, 192, RagdollOptions.MAX_SIMULATION_DISTANCE));
        distances.add(simulationDistance);
        var simulation = CycleButton.<Integer>builder(distance -> distance == 0
                        ? Component.translatable("activeragdoll.options.simulation_unlimited")
                        : Component.translatable("activeragdoll.options.simulation_blocks", distance))
                .withValues(distances).withInitialValue(simulationDistance)
                .create(left, first + 8 * row, 244, 20, Component.translatable("activeragdoll.options.simulation_distance"),
                        (button, value) -> simulationDistance = value);
        simulation.active = editable;
        simulation.setTooltip(Tooltip.create(Component.translatable(editable
                ? "activeragdoll.options.simulation_distance_hint" : "activeragdoll.options.server_controlled")));
        addRenderableWidget(simulation);

        boolean dismembermentLoaded = DismembermentOptions.SERVER.isLoaded();
        boolean cutsEditable = local && dismembermentLoaded && BodyManager.detachedContactsSupported();
        for (Trigger trigger : Trigger.values()) {
            String name = "cuts_" + trigger.name().toLowerCase(Locale.ROOT);
            boolean selected = dismemberment.computeIfAbsent(trigger, DismembermentOptions::enabled);
            var cuts = CycleButton.onOffBuilder(selected).create(left + trigger.ordinal() * 82, first + 3 * row,
                    80, 20, Component.translatable("activeragdoll.options." + name),
                    (button, value) -> dismemberment.put(trigger, value));
            cuts.active = cutsEditable;
            String hint = !local ? "server_controlled" : !dismembermentLoaded ? "open_world"
                    : cutsEditable ? name + "_hint" : "dismemberment_sdk";
            cuts.setTooltip(Tooltip.create(Component.translatable("activeragdoll.options." + hint)));
            addRenderableWidget(cuts);
        }

        if (BloodOptions.CLIENT.isLoaded()) {
            int y = first + 5 * row;
            if (bloodStyle == null) bloodStyle = BloodOptions.STYLE.get();
            var style = CycleButton.<Style>builder(value -> Component.translatable(value == Style.PIXEL
                            ? "activeragdoll.options.blood_style_pixel" : "activeragdoll.options.blood_style_detailed"))
                    .withValues(Style.values()).withInitialValue(bloodStyle)
                    .create(left, y - row, 132, 20, Component.translatable("activeragdoll.options.blood_style"),
                            (button, value) -> bloodStyle = value);
            addRenderableWidget(style);
            if (bloodMist == null) {
                bloodMist = !BloodOptions.BLOOD_MIST.get() ? MistStyle.OFF
                        : BloodOptions.SUBTLE_BLOOD_MIST.get() ? MistStyle.SUBTLE : MistStyle.NORMAL;
            }
            var mist = CycleButton.<MistStyle>builder(value -> Component.translatable(switch (value) {
                        case OFF -> "options.off";
                        case NORMAL -> "activeragdoll.options.blood_mist_normal";
                        case SUBTLE -> "activeragdoll.options.blood_mist_subtle";
                    }))
                    .withValues(MistStyle.values()).withInitialValue(bloodMist)
                    .create(left + 136, y - row, 108, 20, Component.translatable("activeragdoll.options.blood_mist"),
                            (button, value) -> bloodMist = value);
            mist.setTooltip(Tooltip.create(Component.translatable("activeragdoll.options.blood_mist_hint")));
            addRenderableWidget(mist);
            addBloodToggle("ground_blood", BloodOptions.GROUND_BLOOD, left, y);
            addBloodToggle("body_blood", BloodOptions.BODY_BLOOD, left + 124, y);
            addBloodToggle("armor_blood", BloodOptions.ARMOR_BLOOD, left, y + row);
            addBloodToggle("wounds", BloodOptions.WOUNDS, left + 124, y + row);
        }
        boolean bloodServerLoaded = BloodOptions.SERVER.isLoaded();
        boolean compact = height < 215;
        if (continuousBleeding == null && bloodServerLoaded) continuousBleeding = BloodOptions.CONTINUOUS_BLEEDING.get();
        var runoff = CycleButton.onOffBuilder(Boolean.TRUE.equals(continuousBleeding))
                .create(left, first + 7 * row, 128, 20, Component.translatable("activeragdoll.options.continuous_bleeding"),
                        (button, value) -> continuousBleeding = value);
        runoff.active = local && bloodServerLoaded;
        runoff.setTooltip(Tooltip.create(Component.translatable("activeragdoll.options." + (runoff.active
                ? "continuous_bleeding_hint" : local ? "open_world" : "server_controlled"))));
        addRenderableWidget(runoff);
        if (skeletonBlood == null && bloodServerLoaded) skeletonBlood = BloodOptions.SKELETON_BLOOD.get();
        var bones = CycleButton.onOffBuilder(Boolean.TRUE.equals(skeletonBlood))
                .create(left + 132, first + 7 * row, 112, 20, Component.translatable("activeragdoll.options.skeleton_blood"),
                        (button, value) -> skeletonBlood = value);
        bones.active = local && bloodServerLoaded;
        bones.setTooltip(Tooltip.create(Component.translatable("activeragdoll.options." + (bones.active
                ? "skeleton_blood_hint" : local ? "open_world" : "server_controlled"))));
        addRenderableWidget(bones);
        addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, button -> {
            if (editable) {
                RagdollOptions.saveSkeletonHitbox(skeletonHitbox);
                RagdollOptions.saveSimulationDistance(simulationDistance);
            }
            if (AnimationOptions.SERVER.isLoaded() && local) {
                boolean animationChanged = animatedLocomotion != null && AnimationOptions.ENABLED.get() != animatedLocomotion;
                boolean turnsChanged = turnStyle != null && AnimationOptions.TURN_STYLE.get() != turnStyle;
                if (animationChanged) AnimationOptions.ENABLED.set(animatedLocomotion);
                if (turnsChanged) AnimationOptions.TURN_STYLE.set(turnStyle);
                if (animationChanged || turnsChanged) AnimationOptions.SERVER.save();
            }
            if (cutsEditable && DismembermentOptions.SERVER.isLoaded()) {
                boolean changed = false;
                for (var entry : dismemberment.entrySet()) {
                    if (entry.getValue() == DismembermentOptions.enabled(entry.getKey())) continue;
                    DismembermentOptions.setting(entry.getKey()).set(entry.getValue()
                            ? DismembermentOptions.Override.ON : DismembermentOptions.Override.OFF);
                    changed = true;
                }
                if (changed) DismembermentOptions.SERVER.save();
            }
            if (!bloodSettings.isEmpty() && BloodOptions.CLIENT.isLoaded()) {
                bloodSettings.forEach(ForgeConfigSpec.BooleanValue::set);
                BloodOptions.STYLE.set(bloodStyle);
                BloodOptions.BLOOD_MIST.set(bloodMist != MistStyle.OFF);
                if (bloodMist != MistStyle.OFF) BloodOptions.SUBTLE_BLOOD_MIST.set(bloodMist == MistStyle.SUBTLE);
                BloodOptions.CLIENT.save();
                if (!BloodOptions.GROUND_BLOOD.get()) ClientBlood.clear();
            }
            if (bloodServerLoaded && local && BloodOptions.SERVER.isLoaded()) {
                boolean runoffChanged = !continuousBleeding.equals(BloodOptions.CONTINUOUS_BLEEDING.get());
                boolean bonesChanged = !skeletonBlood.equals(BloodOptions.SKELETON_BLOOD.get());
                if (runoffChanged) BloodOptions.CONTINUOUS_BLEEDING.set(continuousBleeding);
                if (bonesChanged) BloodOptions.SKELETON_BLOOD.set(skeletonBlood);
                if (runoffChanged || bonesChanged) BloodOptions.SERVER.save();
            }
            onClose();
        }).bounds(compact ? width - 68 : width / 2 - 75, compact ? Math.max(0, titleY() - 3) : first + 9 * row,
                compact ? 64 : 150, 20).build());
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
        graphics.drawCenteredString(font, title, width / 2, titleY(), 0xffffff);
        super.render(graphics, mouseX, mouseY, partialTick);
    }

    private int rowSpacing() { return height < 233 ? 20 : 22; }

    private int titleY() { return Math.max(0, (height - (35 + (height < 215 ? 8 : 9) * rowSpacing())) / 2); }
}
