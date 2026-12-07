package com.astrotech.client;

import com.astrotech.AstroTechMod;
import com.astrotech.event.AstroFlightHandler;
import com.astrotech.init.ModParticles;
import com.astrotech.network.BoostStatePacket;
import com.astrotech.network.ModNetwork;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterParticleProvidersEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

public class ClientEvents {

    @Mod.EventBusSubscriber(modid = AstroTechMod.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static class ModBusEvents {
        @SubscribeEvent
        public static void registerParticles(RegisterParticleProvidersEvent event) {
            if (ModParticles.ASTRO_SPARK.isPresent()) {
                event.registerSpriteSet(ModParticles.ASTRO_SPARK.get(), AstroSparkParticle.Provider::new);
            }
            if (ModParticles.ASTRO_STREAK.isPresent()) {
                event.registerSpriteSet(ModParticles.ASTRO_STREAK.get(), AstroStreakParticle.Provider::new);
            }
        }
    }

    @Mod.EventBusSubscriber(modid = AstroTechMod.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
    public static class ForgeBusEvents {
        private static boolean accelMode = false;
        private static boolean prevAltPressed = false;
        private static boolean lastSyncedState = false;

        @SubscribeEvent
        public static void onClientTick(TickEvent.ClientTickEvent event) {
            if (event.phase != TickEvent.Phase.END) return;
            Minecraft mc = Minecraft.getInstance();
            Player player = mc.player;
            if (player == null) return;

            boolean wearing = AstroFlightHandler.isWearingSuit(player);
            if (!wearing) {
                accelMode = false;
                prevAltPressed = false;
                player.getPersistentData().putBoolean("astrotech_boost", false);
                return;
            }

            boolean altCurrentlyDown = false;
            boolean spaceDown = false;
            if (mc.screen == null && mc.getWindow() != null) {
                long window = mc.getWindow().getWindow();
                altCurrentlyDown = InputConstants.isKeyDown(window, GLFW.GLFW_KEY_LEFT_ALT)
                                || InputConstants.isKeyDown(window, GLFW.GLFW_KEY_RIGHT_ALT);
                spaceDown = mc.options.keyJump.isDown();
            }

            if (altCurrentlyDown && !prevAltPressed) {
                accelMode = !accelMode;
                if (accelMode) {
                    player.playSound(SoundEvents.BEACON_ACTIVATE, 0.7F, 1.6F);
                    player.displayClientMessage(
                            Component.literal("⚡ 아스트로 가속 모드: ON").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD),
                            true
                    );
                } else {
                    player.playSound(SoundEvents.BEACON_DEACTIVATE, 0.7F, 1.2F);
                    player.displayClientMessage(
                            Component.literal("아스트로 가속 모드: OFF").withStyle(ChatFormatting.GRAY),
                            true
                    );
                }
            }
            prevAltPressed = altCurrentlyDown;

            player.getPersistentData().putBoolean("astrotech_boost", accelMode);
            player.getPersistentData().putBoolean("astrotech_up", spaceDown);

            if (accelMode != lastSyncedState && mc.getConnection() != null && ModNetwork.CHANNEL != null) {
                lastSyncedState = accelMode;
                try {
                    ModNetwork.CHANNEL.sendToServer(new BoostStatePacket(accelMode));
                } catch (Throwable ignored) {
                }
            }
        }
    }
}
