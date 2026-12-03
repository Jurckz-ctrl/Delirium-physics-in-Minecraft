package dev.ragdoll.forge.client;

import com.mojang.brigadier.arguments.StringArgumentType;
import dev.ragdoll.forge.GtaExport;
import dev.ragdoll.forge.RagdollForge;
import dev.ragdoll.forge.body.BodyManager;
import dev.ragdoll.nm.NmSystem;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.io.IOException;
import java.nio.file.Path;

@Mod.EventBusSubscriber(modid = RagdollForge.MOD_ID, value = Dist.CLIENT)
public final class ClientGtaExport {
    private static final String COMMAND = "ragdoll-export";
    private static final String KEY = "activeragdoll.export.";
    private static boolean exporting;

    private ClientGtaExport() {}

    @SubscribeEvent
    public static void register(RegisterClientCommandsEvent event) {
        event.getDispatcher().register(Commands.literal(COMMAND)
                .executes(context -> showInstructions())
                .then(Commands.argument("directory", StringArgumentType.greedyString())
                        .executes(context -> start(StringArgumentType.getString(context, "directory")))));
    }

    @SubscribeEvent
    public static void joined(ClientPlayerNetworkEvent.LoggingIn event) {
        if (Minecraft.getInstance().getSingleplayerServer() == null || NmSystem.ready() || exporting) return;
        showInstructions();
    }

    private static int showInstructions() {
        if (Minecraft.getInstance().getSingleplayerServer() == null) {
            return message("singleplayer", ChatFormatting.RED, 0);
        } else if (!GtaExport.supported()) {
            post(Component.translatable(KEY + "platform").withStyle(ChatFormatting.RED));
        } else if (!GtaExport.available()) {
            post(Component.translatable(KEY + "missing").withStyle(ChatFormatting.RED));
        } else {
            Component command = Component.literal("/" + COMMAND + " ").withStyle(style -> style
                    .withColor(ChatFormatting.AQUA)
                    .withClickEvent(new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND, "/" + COMMAND + " "))
                    .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                            Component.translatable(KEY + "click"))));
            post(Component.translatable(KEY + "instructions", command).withStyle(ChatFormatting.YELLOW));
        }
        return 1;
    }

    private static int start(String rawDirectory) {
        Minecraft client = Minecraft.getInstance();
        if (client.getSingleplayerServer() == null) return message("singleplayer", ChatFormatting.RED, 0);
        if (NmSystem.ready()) return message("ready", ChatFormatting.GREEN, 1);
        if (exporting) return message("busy", ChatFormatting.YELLOW, 0);
        if (!GtaExport.supported() || !GtaExport.available()) return showInstructions();

        Path game;
        try {
            game = GtaExport.gameDirectory(rawDirectory);
        } catch (IllegalArgumentException error) {
            message("directory", ChatFormatting.RED, 0);
            showInstructions();
            return 0;
        }

        exporting = true;
        message("started", ChatFormatting.YELLOW, 1);
        Util.ioPool().execute(() -> {
            try {
                GtaExport.export(game, BodyManager.configDir());
                boolean ready = RagdollForge.enablePhysicsAfterExport();
                client.execute(() -> {
                    exporting = false;
                    message(ready ? "success" : "restart", ready ? ChatFormatting.GREEN : ChatFormatting.YELLOW, 1);
                });
            } catch (InterruptedException error) {
                Thread.currentThread().interrupt();
                client.execute(() -> failed(error, "interrupted"));
            } catch (IOException | RuntimeException error) {
                client.execute(() -> failed(error, "failed"));
            }
        });
        return 1;
    }

    private static void failed(Exception error, String key) {
        exporting = false;
        RagdollForge.LOG.warn("GTA IV export failed", error);
        String detail = error.getMessage();
        post(Component.translatable(KEY + key, detail == null ? "" : detail.lines().findFirst().orElse(""))
                .withStyle(ChatFormatting.RED));
    }

    private static int message(String key, ChatFormatting color, int code) {
        post(Component.translatable(KEY + key).withStyle(color));
        return code;
    }

    private static void post(Component text) {
        Minecraft.getInstance().gui.getChat().addMessage(text);
    }
}
