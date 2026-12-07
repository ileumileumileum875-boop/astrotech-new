package com.astrotech.client;

import com.astrotech.AstroTechMod;
import com.astrotech.event.AstroFlightHandler;
import com.astrotech.init.ModParticles;
import com.astrotech.network.BoostStatePacket;
import com.astrotech.network.ModNetwork;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ComputeFovModifierEvent;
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
            if (ModParticles.ASTRO_ORBIT.isPresent()) {
                event.registerSpriteSet(ModParticles.ASTRO_ORBIT.get(), AstroOrbitParticle.Provider::new);
            }
            if (ModParticles.ASTRO_EMBER.isPresent()) {
                event.registerSpriteSet(ModParticles.ASTRO_EMBER.get(), AstroOrbitEmberParticle.Provider::new);
            }
        }
    }

    @Mod.EventBusSubscriber(modid = AstroTechMod.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
    public static class ForgeBusEvents {
        private static boolean accelMode = false;
        private static boolean prevAltPressed = false;
        private static boolean lastSyncedBoostState = false;
        private static float currentWarpFovBonus = 0.0F;
        private static Vec3 prevWheelCenter = null;

        @SubscribeEvent
        public static void onComputeFovModifier(ComputeFovModifierEvent event) {
            Player player = event.getPlayer();
            if (player == null || !AstroFlightHandler.isWearingSuit(player)) {
                currentWarpFovBonus = 0.0F;
                return;
            }

            boolean boostActive = player.getPersistentData().getBoolean("astrotech_boost");
            boolean isFlyingFast = boostActive && player.getAbilities().flying
                    && (Math.abs(player.zza) > 0.05F || Math.abs(player.xxa) > 0.05F
                        || player.getPersistentData().getBoolean("astrotech_up") || player.isShiftKeyDown());

            float targetBonus = isFlyingFast ? 0.28F : (boostActive ? 0.07F : 0.0F);
            currentWarpFovBonus = Mth.lerp(0.18F, currentWarpFovBonus, targetBonus);

            if (currentWarpFovBonus > 0.001F) {
                event.setNewFovModifier(event.getFovModifier() + currentWarpFovBonus);
            }
        }

        @SubscribeEvent
        public static void onClientTick(TickEvent.ClientTickEvent event) {
            if (event.phase != TickEvent.Phase.END) return;
            Minecraft mc = Minecraft.getInstance();
            Player player = mc.player;
            ClientLevel level = mc.level;
            if (player == null || level == null) {
                prevWheelCenter = null;
                return;
            }

            boolean wearing = AstroFlightHandler.isWearingSuit(player);
            if (!wearing) {
                accelMode = false;
                prevAltPressed = false;
                prevWheelCenter = null;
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

            // Alt Toggle Switch: Acceleration Mode
            if (altCurrentlyDown && !prevAltPressed) {
                accelMode = !accelMode;
                if (accelMode) {
                    player.playSound(SoundEvents.BEACON_ACTIVATE, 0.7F, 1.6F);
                    player.displayClientMessage(
                            Component.literal("⚡ 아스트로 가속 모드: ON (충돌·급강하 워프 충격파 활성)")
                                    .withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD),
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

            if (accelMode != lastSyncedBoostState && mc.getConnection() != null && ModNetwork.CHANNEL != null) {
                lastSyncedBoostState = accelMode;
                try {
                    ModNetwork.CHANNEL.sendToServer(new BoostStatePacket(accelMode));
                } catch (Throwable ignored) {
                }
            }

            // 1) Spawn Core Spark particles right at the exact dead center of the chest core (zero server lag)
            spawnDeadCenterCoreParticles(level, player, accelMode);

            // 2) Spawn anti-gravity wheel particles when flying in mid-air OR when standing with Alt Acceleration Mode ON
            if (player.getAbilities().flying || accelMode) {
                spawnActiveWheelParticles(level, player, accelMode);
            } else {
                prevWheelCenter = null;
            }
        }

        private static void spawnDeadCenterCoreParticles(ClientLevel level, Player player, boolean accelMode) {
            try {
                if (!ModParticles.ASTRO_SPARK.isPresent()) return;
                Vec3 exactCore = AstroFlightHandler.getExactCoreCenter(player, 1.0F);
                RandomSource rand = player.getRandom();
                int count = accelMode ? 3 : 1;
                for (int i = 0; i < count; i++) {
                    // Tightly locked to the dead center of the core (max offset 0.032 blocks)
                    double ox = (rand.nextDouble() - 0.5) * 0.064;
                    double oy = (rand.nextDouble() - 0.5) * 0.064;
                    double oz = (rand.nextDouble() - 0.5) * 0.064;
                    level.addParticle(ModParticles.ASTRO_SPARK.get(),
                            exactCore.x + ox, exactCore.y + oy, exactCore.z + oz,
                            (rand.nextDouble() - 0.5) * 0.006,
                            (rand.nextDouble() - 0.5) * 0.006,
                            (rand.nextDouble() - 0.5) * 0.006);
                }
            } catch (Throwable ignored) {
            }
        }

        private static void spawnActiveWheelParticles(ClientLevel level, Player player, boolean accelMode) {
            try {
                Vec3 wheelCenter = AstroFlightHandler.getExactWheelDiscCenter(player);
                float bodyYawRad = player.yBodyRot * Mth.DEG_TO_RAD;
                Vec3 forward = new Vec3(-Mth.sin(bodyYawRad), 0.0, Mth.cos(bodyYawRad)).normalize();
                Vec3 right = new Vec3(-forward.z, 0.0, forward.x);
                RandomSource rand = player.getRandom();

                if (ModParticles.ASTRO_STREAK.isPresent()) {
                    level.addParticle(ModParticles.ASTRO_STREAK.get(),
                            wheelCenter.x, wheelCenter.y, wheelCenter.z,
                            0.0, 0.0, 0.0);

                    if (prevWheelCenter != null) {
                        double dist = wheelCenter.distanceTo(prevWheelCenter);
                        if (dist > 0.025 && dist < 8.0) {
                            int steps = Math.min(20, Math.max(2, (int) (dist * 12.0)));
                            for (int s = 1; s <= steps; s++) {
                                double t = (double) s / (double) steps;
                                Vec3 linePt = prevWheelCenter.lerp(wheelCenter, t);
                                level.addParticle(ModParticles.ASTRO_STREAK.get(),
                                        linePt.x, linePt.y, linePt.z,
                                        0.0, 0.0, 0.0);
                            }
                        }
                    }
                }

                if (ModParticles.ASTRO_ORBIT.isPresent()) {
                    int ribbonCount = accelMode ? 2 : 1;
                    int interval = accelMode ? 2 : 4;
                    if (player.tickCount % interval == 0) {
                        for (int r = 0; r < ribbonCount; r++) {
                            double initAngle = rand.nextDouble() * Math.PI * 2.0;
                            double radius = 0.98 + rand.nextDouble() * 0.46;
                            double depthOffset = (rand.nextDouble() - 0.5) * 0.24;

                            Vec3 radial = right.scale(Math.cos(initAngle) * radius)
                                    .add(0.0, Math.sin(initAngle) * radius, 0.0);
                            Vec3 spawnPos = wheelCenter.add(radial).subtract(forward.scale(depthOffset));

                            level.addParticle(ModParticles.ASTRO_ORBIT.get(),
                                    spawnPos.x, spawnPos.y, spawnPos.z,
                                    initAngle, radius, depthOffset);
                        }
                    }
                }

                if (ModParticles.ASTRO_EMBER.isPresent()) {
                    int emberCount = accelMode ? 3 : 1;
                    for (int e = 0; e < emberCount; e++) {
                        double initAngle = rand.nextDouble() * Math.PI * 2.0;
                        double radius = 0.94 + rand.nextDouble() * 0.54;
                        double depthOffset = (rand.nextDouble() - 0.5) * 0.28;

                        Vec3 radial = right.scale(Math.cos(initAngle) * radius)
                                .add(0.0, Math.sin(initAngle) * radius, 0.0);
                        Vec3 spawnPos = wheelCenter.add(radial).subtract(forward.scale(depthOffset));

                        level.addParticle(ModParticles.ASTRO_EMBER.get(),
                                spawnPos.x, spawnPos.y, spawnPos.z,
                                initAngle, radius, depthOffset);
                    }
                }

                prevWheelCenter = wheelCenter;
            } catch (Throwable ignored) {
            }
        }
    }
}
