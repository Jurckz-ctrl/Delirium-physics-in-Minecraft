package dev.ragdoll.forge.client;

import dev.ragdoll.forge.RagdollForge;
import dev.ragdoll.forge.body.BodyManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Client registration: the corpse renderer, the 10 part model, stuck arrows on vanilla-drawn hosts. */
public final class ClientSetup {
    private ClientSetup() {}

    @Mod.EventBusSubscriber(modid = RagdollForge.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
    public static final class ModEvents {
        private ModEvents() {}

        @SubscribeEvent
        public static void renderers(EntityRenderersEvent.RegisterRenderers event) {
            event.registerEntityRenderer(RagdollForge.RAGDOLL.get(), RagdollRenderer::new);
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
                if (renderer instanceof LivingEntityRenderer<?, ?> living && living.getModel() instanceof HumanoidModel<?>) {
                    ((LivingEntityRenderer) living).addLayer(new StuckArrowsLayer((LivingEntityRenderer) living));
                }
            }
        }
    }

    @Mod.EventBusSubscriber(modid = RagdollForge.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
    public static final class GameEvents {
        private GameEvents() {}

        @SubscribeEvent
        public static void tick(TickEvent.ClientTickEvent event) {
            if (event.phase != TickEvent.Phase.END) return;
            Minecraft mc = Minecraft.getInstance();
            if (mc.level != null && !mc.isPaused()) {
                ClientBodies.tick(mc.level);
                for(var entity:mc.level.entitiesForRendering()) if(dev.ragdoll.forge.body.BodyManager.animatedLocomotion() && entity instanceof LivingEntity living && ClientBodies.get(entity.getId())==null && dev.ragdoll.forge.body.HostTypes.eligible(entity)) RunPose.tick(living,AnimatedPose.base(living,1));
            }
        }

        @SubscribeEvent
        public static void leave(EntityLeaveLevelEvent event) {
            if (event.getLevel().isClientSide()) { ClientBodies.remove(event.getEntity().getId());
                
                if(event.getEntity() instanceof LivingEntity living) {RunPose.remove(living);AnimatedPose.remove(living);}
            }
        }

        @SubscribeEvent
        public static void loggedOut(ClientPlayerNetworkEvent.LoggingOut event) {
            ClientBodies.clear();
            CombatPose.clear();
            AnimatedPose.clear();
            ClientWounds.clear();
        }
    }

    /** Keeps the generic signature honest for the layer above. */
    static <T extends LivingEntity> void unused(T t) {}
}
