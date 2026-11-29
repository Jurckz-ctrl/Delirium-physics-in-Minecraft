package dev.ragdoll.client;

import dev.ragdoll.RagdollMod;
import dev.ragdoll.entity.RagdollEntity;
import dev.ragdoll.physics.Skeleton;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientEntityEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.EntityModelLayerRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.minecraft.entity.Entity;

public class RagdollModClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        EntityRendererRegistry.register(RagdollMod.RAGDOLL, RagdollRenderer::new);
        EntityModelLayerRegistry.registerModelLayer(HumanoidModel.LAYER, HumanoidModel::create);

        ClientPlayNetworking.registerGlobalReceiver(RagdollMod.STATE_PACKET, (client, handler, buf, sender) -> {
            int id = buf.readVarInt();
            double[] state = new double[RagdollEntity.STATE_FLOATS];
            for (int p = 0; p < Skeleton.PARTS; p++) {
                int o = p * 7;
                state[o] = buf.readDouble();
                state[o + 1] = buf.readDouble();
                state[o + 2] = buf.readDouble();
                for (int i = 3; i < 7; i++) state[o + i] = buf.readFloat();
            }
            client.execute(() -> {
                if (client.world == null) return;
                Entity e = client.world.getEntityById(id);
                if (e instanceof RagdollEntity r) r.receiveState(state);   // corpse
                else ClientBodies.receive(id, state);                    // living body, possibly before spawn
            });
        });

        ClientPlayNetworking.registerGlobalReceiver(RagdollMod.DROP_PACKET, (client, handler, buf, sender) -> {
            int id = buf.readVarInt();
            client.execute(() -> ClientBodies.remove(id));
        });

        ClientPlayNetworking.registerGlobalReceiver(RagdollMod.WOUNDS_PACKET, (client, handler, buf, sender) -> {
            int id = buf.readVarInt();
            int n = buf.readVarInt();
            java.util.List<float[]> arrows = new java.util.ArrayList<>();
            for (int i = 0; i < n; i++) {
                float[] a = new float[7];
                a[0] = buf.readByte();
                for (int k = 1; k < 7; k++) a[k] = buf.readFloat();
                arrows.add(a);
            }
            client.execute(() -> ClientWounds.set(id, arrows));
        });

        // our arrows on mobs drawn by their vanilla animation
        net.fabricmc.fabric.api.client.rendering.v1.LivingEntityFeatureRendererRegistrationCallback.EVENT.register(
                (entityType, renderer, helper, context) -> {
                    if (dev.ragdoll.body.BodyManager.HOST_TYPES.contains(entityType)
                            && renderer.getModel() instanceof net.minecraft.client.render.entity.model.BipedEntityModel<?>) {
                        @SuppressWarnings({"unchecked", "rawtypes"})
                        StuckArrowsFeature feature = new StuckArrowsFeature(renderer);
                        helper.register(feature);
                    }
                });

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (client.world != null && !client.isPaused()) ClientBodies.tick(client.world);
        });
        ClientEntityEvents.ENTITY_UNLOAD.register((entity, world) -> ClientBodies.remove(entity.getId()));
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> { ClientBodies.clear(); ClientWounds.clear(); });
    }
}
