package dev.ragdoll.forge.client;

import dev.ragdoll.forge.RagdollForge;
import dev.ragdoll.forge.body.GravityGun.Action;
import dev.ragdoll.forge.net.Net;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraftforge.client.event.InputEvent;

final class ClientGravityGun {
    private static boolean grabPressed;
    private static boolean attackPressed;

    private ClientGravityGun() {}

    static void input(InputEvent.InteractionKeyMappingTriggered event, Minecraft minecraft) {
        var player = minecraft.player;
        if (player == null || !equipped(player) || !(event.isUseItem() || event.isAttack())) return;
        event.setCanceled(true);
        event.setSwingHand(false);
        if (event.isAttack()) {
            if (!attackPressed) {
                attackPressed = true;
                send(player, Action.PUSH);
            }
        } else if (!grabPressed) {
            grabPressed = true;
            send(player, Action.GRAB);
        }
    }

    static void tick(Minecraft minecraft) {
        if (!minecraft.options.keyAttack.isDown()) attackPressed = false;
        if (!grabPressed) return;
        var player = minecraft.player;
        if (player == null || !equipped(player) || minecraft.screen != null || !minecraft.options.keyUse.isDown()) {
            grabPressed = false;
            if (player != null) send(player, Action.DROP);
        }
    }

    static void clear() {
        grabPressed = false;
        attackPressed = false;
    }

    private static boolean equipped(LocalPlayer player) {
        return player.getMainHandItem().is(RagdollForge.GRAVITY_GUN.get());
    }

    private static void send(LocalPlayer player, Action action) {
        if (!Net.CHANNEL.isRemotePresent(player.connection.getConnection())) return;
        // Input can arrive before this client tick sends the final look angle.
        player.connection.send(new ServerboundMovePlayerPacket.Rot(player.getYRot(), player.getXRot(), player.onGround()));
        Net.CHANNEL.sendToServer(new Net.GravityAction(action));
    }
}
