package dev.ragdoll.forge.client;

import dev.ragdoll.forge.RagdollForge;
import dev.ragdoll.forge.body.BodyManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.IllagerModel;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.ConfigScreenHandler;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

/** Client registration: the corpse renderer, the 10 part model, stuck arrows on vanilla-drawn hosts. */
public final class ClientSetup {
    private ClientSetup() {}

    @Mod.EventBusSubscriber(modid = RagdollForge.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
    public static final class ModEvents {
        private ModEvents() {}

        @SubscribeEvent
        public static void setup(FMLClientSetupEvent event) {
            ModLoadingContext.get().registerExtensionPoint(ConfigScreenHandler.ConfigScreenFactory.class,
                    () -> new ConfigScreenHandler.ConfigScreenFactory((minecraft, parent) -> new RagdollOptionsScreen(parent)));
        }

        @SubscribeEvent
        public static void renderers(EntityRenderersEvent.RegisterRenderers event) {
            event.registerEntityRenderer(RagdollForge.RAGDOLL.get(), RagdollRenderer::new);
            event.registerEntityRenderer(RagdollForge.COW_BODY.get(), CowBodyRenderer::new);
            event.registerEntityRenderer(RagdollForge.DROPPED_WEAPON.get(), DroppedWeaponRenderer::new);
        }

        @SubscribeEvent
        public static void layers(EntityRenderersEvent.RegisterLayerDefinitions event) {
            event.registerLayerDefinition(RagdollModel.LAYER, RagdollModel::create);
            event.registerLayerDefinition(RagdollModel.SKELETON_LAYER, RagdollModel::createSkeleton);
        }

        @SubscribeEvent
        @SuppressWarnings({"unchecked", "rawtypes"})
        public static void addLayers(EntityRenderersEvent.AddLayers event) {
            for (EntityType<?> type : BodyManager.HOST_TYPES) {
                EntityRenderer<?> renderer = event.getRenderer((EntityType) type);
                if (renderer instanceof LivingEntityRenderer<?, ?> living && (living.getModel() instanceof HumanoidModel<?> || living.getModel() instanceof IllagerModel<?>)) {
                    ((LivingEntityRenderer) living).addLayer(new StuckArrowsLayer((LivingEntityRenderer) living));
                }
            }
        }
    }

    @Mod.EventBusSubscriber(modid = RagdollForge.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
    public static final class GameEvents {
        private GameEvents() {}

        @SubscribeEvent
        public static void renderBlood(net.minecraftforge.client.event.RenderLevelStageEvent event) {
            if (!ShaderPass.shadows()) ClientBlood.render(event);
        }

        @SubscribeEvent
        public static void gravityInput(InputEvent.InteractionKeyMappingTriggered event) {
            Minecraft mc = Minecraft.getInstance();
            ClientGravityGun.input(event, mc);
            if (event.isCanceled() || !event.isUseItem() || event.getHand() != net.minecraft.world.InteractionHand.MAIN_HAND
                    || !dev.ragdoll.forge.CorpseEquipmentOptions.rightClickPickup()) return;
            var player = mc.player;
            if (player == null || player.isSpectator()
                    || !dev.ragdoll.forge.net.Net.CHANNEL.isRemotePresent(player.connection.getConnection())
                    || dev.ragdoll.forge.body.ItemPickup.aimedAt(player) == null) return;
            event.setCanceled(true);
            event.setSwingHand(false);
            player.connection.send(new net.minecraft.network.protocol.game.ServerboundMovePlayerPacket.Rot(
                    player.getYRot(), player.getXRot(), player.onGround()));
            dev.ragdoll.forge.net.Net.CHANNEL.sendToServer(new dev.ragdoll.forge.net.Net.PickUpItem());
        }

        @SubscribeEvent
        public static void tick(TickEvent.ClientTickEvent event) {
            if (event.phase != TickEvent.Phase.END) return;
            Minecraft mc = Minecraft.getInstance();
            ClientGravityGun.tick(mc);
            if (mc.level != null && !mc.isPaused()) {
                ClientBodies.tick(mc.level);
                ClientNet.tickItems();
                ClientBlood.tick(mc.level);
            }
        }

        @SubscribeEvent
        public static void leave(EntityLeaveLevelEvent event) {
            if (event.getLevel().isClientSide()) { ClientBodies.remove(event.getEntity().getId());
                BodyBlood.remove(event.getEntity().getId());
                ClientWounds.remove(event.getEntity().getId());
                ClientNet.removeItem(event.getEntity().getId());
                if (event.getEntity() instanceof net.minecraft.world.entity.item.ItemEntity item) ItemModelBounds.remove(item);
                if (event.getEntity() instanceof LivingEntity living) {
                    AnimatedPose.remove(living);
                    RunPose.remove(living);
                    dev.ragdoll.forge.body.AnimationCombat.remove(living);
                }
            }
        }

        @SubscribeEvent
        public static void loggedOut(ClientPlayerNetworkEvent.LoggingOut event) {
            ClientGravityGun.clear();
            ClientBodies.clear();
            ClientNet.clearItems();
            ItemModelBounds.clear();
            AnimatedPose.clear();
            RunPose.clear();
            ClientWounds.clear();
            ClientBlood.clear();
            BodyBlood.clear();
        }
    }

    /** Keeps the generic signature honest for the layer above. */
    static <T extends LivingEntity> void unused(T t) {}

}
