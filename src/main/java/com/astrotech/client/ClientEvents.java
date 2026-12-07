package com.astrotech.client;

import com.astrotech.AstroTechMod;
import com.astrotech.event.AstroFlightHandler;
import com.astrotech.init.ModParticles;
import com.astrotech.network.BoostStatePacket;
import com.astrotech.network.ClawStatePacket;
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
import net.minecraftforge.client.event.InputEvent;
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

        private static boolean clawDeployed = false;
        private static boolean prevRPressed = false;
        private static int clawSpinCharge = 0;
        private static boolean lastSyncedDeployed = false;
        private static boolean lastSyncedOverdrive = false;
        private static boolean lastSyncedLaser = false;

        private static Vec3 prevWheelCenter = null;

        @SubscribeEvent
        public static void onInteractionTriggered(InputEvent.InteractionKeyMappingTriggered event) {
            if (!clawDeployed) return;
            Minecraft mc = Minecraft.getInstance();
            if (mc.player != null && AstroFlightHandler.isWearingSuit(mc.player)) {
                // Prevent accidental block breaking / block placing when operating the Detainer Claw Arms
                if (event.isAttack() || event.isUseItem()) {
                    event.setSwingHand(false);
                    event.setCanceled(true);
                }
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
                clawDeployed = false;
                prevRPressed = false;
                clawSpinCharge = 0;
                prevWheelCenter = null;

                player.getPersistentData().putBoolean("astrotech_boost", false);
                player.getPersistentData().putBoolean("astrotech_claw_deployed", false);
                player.getPersistentData().putBoolean("astrotech_claw_overdrive", false);
                player.getPersistentData().putBoolean("astrotech_claw_laser", false);

                if ((lastSyncedDeployed || lastSyncedOverdrive || lastSyncedLaser)
                        && mc.getConnection() != null && ModNetwork.CHANNEL != null) {
                    lastSyncedDeployed = false;
                    lastSyncedOverdrive = false;
                    lastSyncedLaser = false;
                    try {
                        ModNetwork.CHANNEL.sendToServer(new ClawStatePacket(false, false, false));
                    } catch (Throwable ignored) {
                    }
                }
                return;
            }

            boolean altCurrentlyDown = false;
            boolean spaceDown = false;
            boolean rCurrentlyDown = false;
            boolean rightMouseDown = false;
            boolean leftMouseDown = false;

            if (mc.screen == null && mc.getWindow() != null) {
                long window = mc.getWindow().getWindow();
                altCurrentlyDown = InputConstants.isKeyDown(window, GLFW.GLFW_KEY_LEFT_ALT)
                                || InputConstants.isKeyDown(window, GLFW.GLFW_KEY_RIGHT_ALT);
                spaceDown = mc.options.keyJump.isDown();
                rCurrentlyDown = InputConstants.isKeyDown(window, GLFW.GLFW_KEY_R);
                rightMouseDown = GLFW.glfwGetMouseButton(window, GLFW.GLFW_MOUSE_BUTTON_RIGHT) == GLFW.GLFW_PRESS;
                leftMouseDown = GLFW.glfwGetMouseButton(window, GLFW.GLFW_MOUSE_BUTTON_LEFT) == GLFW.GLFW_PRESS;
            }

            // 1) Alt Toggle Switch: Acceleration Mode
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

            // 2) R Toggle Switch: Detainer Claw Arms Aiming & Speed Mode
            if (rCurrentlyDown && !prevRPressed) {
                clawDeployed = !clawDeployed;
                clawSpinCharge = 0;
                if (clawDeployed) {
                    player.playSound(SoundEvents.PISTON_EXTEND, 0.85F, 1.25F);
                    player.displayClientMessage(
                            Component.literal("🦾 디테이너 집게팔 전개: ON (우클릭 가속 회전 후 좌클릭 레이저)")
                                    .withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD),
                            true
                    );
                } else {
                    player.playSound(SoundEvents.PISTON_CONTRACT, 0.85F, 1.10F);
                    player.displayClientMessage(
                            Component.literal("디테이너 집게팔 수납: OFF").withStyle(ChatFormatting.GRAY),
                            true
                    );
                }
            }
            prevRPressed = rCurrentlyDown;

            // 3) Claw Overdrive Spin (Right-Click hold) & Laser Firing (Left-Click hold AFTER Right-Click spin-up)
            boolean clawOverdrive = false;
            boolean clawLaserFiring = false;

            if (clawDeployed) {
                if (rightMouseDown) {
                    clawSpinCharge = Math.min(30, clawSpinCharge + 1);
                    if (clawSpinCharge == 3) {
                        player.playSound(SoundEvents.BEACON_POWER_SELECT, 0.75F, 1.85F);
                    }
                } else if (!leftMouseDown && clawSpinCharge > 0) {
                    clawSpinCharge = Math.max(0, clawSpinCharge - 1);
                }

                // Laser fires ONLY after Right-Click has spun up the claw arms (clawSpinCharge >= 3)
                if (leftMouseDown && clawSpinCharge >= 3) {
                    clawLaserFiring = true;
                    // Keep overdrive spin roaring while firing the laser
                    clawSpinCharge = Math.max(clawSpinCharge, 8);
                }

                clawOverdrive = rightMouseDown || clawLaserFiring || (clawSpinCharge >= 3);
            } else {
                clawSpinCharge = 0;
            }

            player.getPersistentData().putBoolean("astrotech_boost", accelMode);
            player.getPersistentData().putBoolean("astrotech_up", spaceDown);
            player.getPersistentData().putBoolean("astrotech_claw_deployed", clawDeployed);
            player.getPersistentData().putBoolean("astrotech_claw_overdrive", clawOverdrive);
            player.getPersistentData().putBoolean("astrotech_claw_laser", clawLaserFiring);

            if (accelMode != lastSyncedBoostState && mc.getConnection() != null && ModNetwork.CHANNEL != null) {
                lastSyncedBoostState = accelMode;
                try {
                    ModNetwork.CHANNEL.sendToServer(new BoostStatePacket(accelMode));
                } catch (Throwable ignored) {
                }
            }

            if ((clawDeployed != lastSyncedDeployed || clawOverdrive != lastSyncedOverdrive || clawLaserFiring != lastSyncedLaser)
                    && mc.getConnection() != null && ModNetwork.CHANNEL != null) {
                lastSyncedDeployed = clawDeployed;
                lastSyncedOverdrive = clawOverdrive;
                lastSyncedLaser = clawLaserFiring;
                try {
                    ModNetwork.CHANNEL.sendToServer(new ClawStatePacket(clawDeployed, clawOverdrive, clawLaserFiring));
                } catch (Throwable ignored) {
                }
            }

            // Spawn anti-gravity wheel particles when flying in mid-air OR when standing with Alt Acceleration Mode ON.
            if (player.getAbilities().flying || accelMode) {
                spawnActiveWheelParticles(level, player, accelMode);
            } else {
                prevWheelCenter = null;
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
