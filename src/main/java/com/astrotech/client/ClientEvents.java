package com.astrotech.client;

import com.astrotech.AstroTechMod;
import com.astrotech.event.AstroFlightHandler;
import com.astrotech.init.ModParticles;
import com.astrotech.network.BoostStatePacket;
import com.astrotech.network.ModNetwork;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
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
        }
    }

    @Mod.EventBusSubscriber(modid = AstroTechMod.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
    public static class ForgeBusEvents {
        private static boolean lastBoostState = false;

        @SubscribeEvent
        public static void onClientTick(TickEvent.ClientTickEvent event) {
            if (event.phase != TickEvent.Phase.END) return;
            Minecraft mc = Minecraft.getInstance();
            Player player = mc.player;
            if (player == null) return;

            boolean wearing = AstroFlightHandler.isWearingSuit(player);
            boolean altDown = false;

            if (wearing && mc.screen == null && mc.getWindow() != null) {
                long window = mc.getWindow().getWindow();
                altDown = InputConstants.isKeyDown(window, GLFW.GLFW_KEY_LEFT_ALT)
                       || InputConstants.isKeyDown(window, GLFW.GLFW_KEY_RIGHT_ALT);
            }

            player.getPersistentData().putBoolean("astrotech_boost", altDown);

            if (altDown != lastBoostState && mc.getConnection() != null && ModNetwork.CHANNEL != null) {
                lastBoostState = altDown;
                try {
                    ModNetwork.CHANNEL.sendToServer(new BoostStatePacket(altDown));
                } catch (Throwable ignored) {
                }
            }
        }
    }
}
