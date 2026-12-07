package com.astrotech.client;

import com.astrotech.AstroTechMod;
import com.astrotech.event.AstroFlightHandler;
import com.astrotech.init.ModParticles;
import com.astrotech.network.BoostStatePacket;
import com.astrotech.network.ModNetwork;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ComputeFovModifierEvent;
import net.minecraftforge.client.event.RegisterParticleProvidersEvent;
import net.minecraftforge.client.event.RenderPlayerEvent;
import net.minecraftforge.client.event.ViewportEvent;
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
        private static boolean lastSyncedCtrlState = false;
        private static boolean wasUltraHighSpeed = false;

        private static float currentWarpFovBonus = 0.0F;
        private static float currentCameraRoll = 0.0F;
        private static float currentCameraPitchTilt = 0.0F;
        private static float currentBodyLean = 0.0F;
        private static float currentBodyBank = 0.0F;
        private static boolean didPushPlayerFlightPose = false;

        private static Vec3 prevWheelCenter = null;

        // 1) Dynamic FOV expansion during high-speed & Ctrl-sprint flight
        @SubscribeEvent
        public static void onComputeFovModifier(ComputeFovModifierEvent event) {
            Player player = event.getPlayer();
            if (player == null || !AstroFlightHandler.isWearingSuit(player)) {
                currentWarpFovBonus = 0.0F;
                return;
            }

            boolean boostActive = player.getPersistentData().getBoolean("astrotech_boost");
            boolean ctrlActive = player.getPersistentData().getBoolean("astrotech_ctrl") || player.isSprinting();
            boolean isFlying = player.getAbilities().flying;
            double speed = player.getDeltaMovement().length();

            float targetBonus = 0.0F;
            if (isFlying && speed > 0.25) {
                if (boostActive) {
                    float base = (float) Mth.clamp((speed / AstroFlightHandler.WARP_ACCEL_SPEED) * 0.25, 0.06, 0.25);
                    targetBonus = ctrlActive ? (base + 0.09F) : base;
                } else {
                    targetBonus = ctrlActive ? 0.16F : 0.07F;
                }
            } else if (boostActive) {
                targetBonus = 0.04F;
            }

            currentWarpFovBonus = Mth.lerp(0.16F, currentWarpFovBonus, targetBonus);
            if (currentWarpFovBonus > 0.001F) {
                event.setNewFovModifier(event.getFovModifier() + currentWarpFovBonus);
            }
        }

        // 2a) First-person camera banking (roll on strafe + pitch dive/climb on forward/backward thrust & Ctrl)
        @SubscribeEvent
        public static void onComputeCameraAngles(ViewportEvent.ComputeCameraAngles event) {
            Minecraft mc = Minecraft.getInstance();
            Player player = mc.player;
            if (player == null || !AstroFlightHandler.isWearingSuit(player) || !player.getAbilities().flying) {
                currentCameraRoll = Mth.lerp(0.18F, currentCameraRoll, 0.0F);
                currentCameraPitchTilt = Mth.lerp(0.18F, currentCameraPitchTilt, 0.0F);
                if (Math.abs(currentCameraRoll) > 0.02F) {
                    event.setRoll(event.getRoll() + currentCameraRoll);
                }
                if (Math.abs(currentCameraPitchTilt) > 0.02F) {
                    event.setPitch(event.getPitch() + currentCameraPitchTilt);
                }
                return;
            }

            boolean boostActive = player.getPersistentData().getBoolean("astrotech_boost");
            boolean ctrlActive = player.getPersistentData().getBoolean("astrotech_ctrl") || player.isSprinting();

            float maxRoll = boostActive ? (ctrlActive ? 14.5F : 11.5F) : (ctrlActive ? 8.5F : 5.5F);
            float targetRoll = -Mth.clamp(player.xxa, -1.0F, 1.0F) * maxRoll;

            float targetPitchTilt = 0.0F;
            if (player.zza > 0.1F) {
                targetPitchTilt = boostActive ? (ctrlActive ? 4.2F : 2.2F) : (ctrlActive ? 2.4F : 0.6F);
            } else if (player.zza < -0.1F) {
                targetPitchTilt = boostActive ? (ctrlActive ? -3.4F : -1.8F) : (ctrlActive ? -1.8F : -0.5F);
            }

            currentCameraRoll = Mth.lerp(0.15F, currentCameraRoll, targetRoll);
            currentCameraPitchTilt = Mth.lerp(0.15F, currentCameraPitchTilt, targetPitchTilt);

            event.setRoll(event.getRoll() + currentCameraRoll);
            event.setPitch(event.getPitch() + currentCameraPitchTilt);
        }

        // 2b) Third-person dynamic flight posture lean & bank (F5 view):
        //     - Moving forward leans forward (+lean); moving backward leans backward (-lean)!
        //     - Holding Ctrl leans much deeper into the flight direction!
        @SubscribeEvent
        public static void onRenderPlayerPre(RenderPlayerEvent.Pre event) {
            didPushPlayerFlightPose = false;
            Player player = event.getEntity();
            if (player == null || !AstroFlightHandler.isWearingSuit(player) || !player.getAbilities().flying) {
                return;
            }

            boolean boostActive = player.getPersistentData().getBoolean("astrotech_boost");
            boolean ctrlActive = player.getPersistentData().getBoolean("astrotech_ctrl") || player.isSprinting();

            float partialTick = event.getPartialTick();
            float bodyYaw = Mth.rotLerp(partialTick, player.yBodyRotO, player.yBodyRot);
            float bodyYawRad = bodyYaw * Mth.DEG_TO_RAD;
            Vec3 bodyForward = new Vec3(-Mth.sin(bodyYawRad), 0.0, Mth.cos(bodyYawRad));

            Vec3 vel = player.getDeltaMovement();
            Vec3 horizVel = new Vec3(vel.x, 0.0, vel.z);
            double horizSpeed = horizVel.length();

            float targetLean = 0.0F;
            float targetBank = 0.0F;

            if (horizSpeed > 0.10) {
                double maxRefSpeed = AstroFlightHandler.getTargetFlightSpeed(boostActive, ctrlActive);
                float speedRatio = (float) Mth.clamp(horizSpeed / Math.max(0.5, maxRefSpeed), 0.0, 1.0);

                // Signed projection onto bodyForward: > 0 when moving forward, < 0 when moving backward
                double signedForward = horizVel.dot(bodyForward);
                float dirSign = 0.0F;
                if (signedForward > 0.04) {
                    dirSign = 1.0F;
                } else if (signedForward < -0.04) {
                    dirSign = -1.0F;
                } else if (Math.abs(player.zza) > 0.05F) {
                    dirSign = Math.signum(player.zza);
                }

                float maxLeanMag;
                if (dirSign >= 0.0F) {
                    // Forward lean: slightly tilted in normal flight (14 deg), much deeper when holding Ctrl (36..52 deg)
                    if (boostActive) {
                        maxLeanMag = ctrlActive ? 52.0F : 28.0F;
                    } else {
                        maxLeanMag = ctrlActive ? 36.0F : 14.0F;
                    }
                } else {
                    // Backward lean: leans backward when flying backward, deeper when holding Ctrl
                    if (boostActive) {
                        maxLeanMag = ctrlActive ? 46.0F : 26.0F;
                    } else {
                        maxLeanMag = ctrlActive ? 34.0F : 14.0F;
                    }
                }

                targetLean = dirSign * speedRatio * maxLeanMag;
                float maxBank = boostActive ? (ctrlActive ? 22.0F : 16.0F) : (ctrlActive ? 14.0F : 8.0F);
                targetBank = -Mth.clamp(player.xxa, -1.0F, 1.0F) * maxBank;
            }

            currentBodyLean = Mth.lerp(0.18F, currentBodyLean, targetLean);
            currentBodyBank = Mth.lerp(0.18F, currentBodyBank, targetBank);

            if (Math.abs(currentBodyLean) > 0.1F || Math.abs(currentBodyBank) > 0.1F) {
                PoseStack poseStack = event.getPoseStack();
                poseStack.pushPose();
                didPushPlayerFlightPose = true;

                poseStack.translate(0.0, 1.0, 0.0);
                poseStack.mulPose(Axis.YP.rotationDegrees(-bodyYaw));
                poseStack.mulPose(Axis.XP.rotationDegrees(currentBodyLean));
                poseStack.mulPose(Axis.ZP.rotationDegrees(currentBodyBank));
                poseStack.mulPose(Axis.YP.rotationDegrees(bodyYaw));
                poseStack.translate(0.0, -1.0, 0.0);
            }
        }

        @SubscribeEvent
        public static void onRenderPlayerPost(RenderPlayerEvent.Post event) {
            if (didPushPlayerFlightPose) {
                event.getPoseStack().popPose();
                didPushPlayerFlightPose = false;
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
                wasUltraHighSpeed = false;
                return;
            }

            boolean wearing = AstroFlightHandler.isWearingSuit(player);
            if (!wearing) {
                accelMode = false;
                prevAltPressed = false;
                prevWheelCenter = null;
                wasUltraHighSpeed = false;
                currentBodyLean = 0.0F;
                currentBodyBank = 0.0F;
                player.getPersistentData().putBoolean("astrotech_boost", false);
                player.getPersistentData().putBoolean("astrotech_ctrl", false);
                return;
            }

            boolean altCurrentlyDown = false;
            boolean spaceDown = false;
            boolean ctrlCurrentlyDown = false;

            if (mc.screen == null && mc.getWindow() != null) {
                long window = mc.getWindow().getWindow();
                altCurrentlyDown = InputConstants.isKeyDown(window, GLFW.GLFW_KEY_LEFT_ALT)
                                || InputConstants.isKeyDown(window, GLFW.GLFW_KEY_RIGHT_ALT);
                spaceDown = mc.options.keyJump.isDown();
                ctrlCurrentlyDown = mc.options.keySprint.isDown()
                                || InputConstants.isKeyDown(window, GLFW.GLFW_KEY_LEFT_CONTROL)
                                || InputConstants.isKeyDown(window, GLFW.GLFW_KEY_RIGHT_CONTROL)
                                || player.isSprinting();
            }

            if (altCurrentlyDown && !prevAltPressed) {
                accelMode = !accelMode;
                if (accelMode) {
                    player.playSound(SoundEvents.BEACON_ACTIVATE, 0.75F, 1.65F);
                    player.displayClientMessage(
                            Component.literal("⚡ 아스트로 워프 가속 모드: ON (착지·충돌 충격파 활성)")
                                    .withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD),
                            true
                    );
                } else {
                    player.playSound(SoundEvents.BEACON_DEACTIVATE, 0.75F, 1.20F);
                    player.displayClientMessage(
                            Component.literal("아스트로 워프 가속 모드: OFF").withStyle(ChatFormatting.GRAY),
                            true
                    );
                }
            }
            prevAltPressed = altCurrentlyDown;

            player.getPersistentData().putBoolean("astrotech_boost", accelMode);
            player.getPersistentData().putBoolean("astrotech_up", spaceDown);
            player.getPersistentData().putBoolean("astrotech_ctrl", ctrlCurrentlyDown);

            if ((accelMode != lastSyncedBoostState || ctrlCurrentlyDown != lastSyncedCtrlState)
                    && mc.getConnection() != null && ModNetwork.CHANNEL != null) {
                lastSyncedBoostState = accelMode;
                lastSyncedCtrlState = ctrlCurrentlyDown;
                try {
                    ModNetwork.CHANNEL.sendToServer(new BoostStatePacket(accelMode, ctrlCurrentlyDown));
                } catch (Throwable ignored) {
                }
            }

            // 1) Dead-center chest core sparks
            spawnDeadCenterCoreParticles(level, player, accelMode);

            // 2) Active flight effects: wheel particles + giant sonic rings + explosive sonic booms + turbine audio
            if (player.getAbilities().flying) {
                spawnActiveWheelParticles(level, player, accelMode || ctrlCurrentlyDown);
                spawnWarpFlightEffectsAndSound(level, player, accelMode, ctrlCurrentlyDown);
            } else if (accelMode) {
                spawnActiveWheelParticles(level, player, true);
                wasUltraHighSpeed = false;
            } else {
                prevWheelCenter = null;
                wasUltraHighSpeed = false;
            }
        }

        // 3 & 4) Explosive supersonic sonic booms + giant trailing 3D sonic rings + slipstream streaks
        private static void spawnWarpFlightEffectsAndSound(ClientLevel level, Player player, boolean accelMode, boolean ctrlSprint) {
            try {
                Vec3 vel = player.getDeltaMovement();
                double speed = vel.length();
                if (speed < 0.22) {
                    wasUltraHighSpeed = false;
                    return;
                }

                // 4a) Continuous anti-gravity turbine hum scaled by speed
                int soundInterval = (accelMode || ctrlSprint) ? 3 : 5;
                if (player.tickCount % soundInterval == 0) {
                    float speedRatio = (float) Mth.clamp(speed / AstroFlightHandler.WARP_CTRL_OVERDRIVE_SPEED, 0.0, 1.0);
                    float turbinePitch = Mth.lerp(speedRatio, 0.85F, 1.90F);
                    float turbineVol = Mth.lerp(speedRatio, 0.16F, 0.34F);
                    level.playLocalSound(player.getX(), player.getY() + 1.0, player.getZ(),
                            SoundEvents.BEACON_AMBIENT, SoundSource.PLAYERS, turbineVol, turbinePitch, false);
                }

                // 3 & 4b) Ultra-high-speed flight (Alt Warp Mode or Ctrl Sprint-Flight at high speed):
                //         Explosive sonic boom sound + GIANT 3D directional sonic rings!
                boolean ultraHighSpeed = (accelMode && speed > 1.30) || (ctrlSprint && speed > 1.45);
                if (ultraHighSpeed) {
                    Vec3 dir = vel.normalize();

                    // Explosive air-shattering sonic boom when breaking into ultra-high speed & periodically while flying
                    int boomInterval = (accelMode && ctrlSprint) ? 4 : 6;
                    if (!wasUltraHighSpeed || player.tickCount % boomInterval == 0) {
                        float boomPitch = (accelMode && ctrlSprint) ? 1.45F : 1.25F;
                        float boomVol = !wasUltraHighSpeed ? 0.85F : 0.48F;
                        level.playLocalSound(player.getX(), player.getY() + 1.0, player.getZ(),
                                SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, boomVol, boomPitch, false);
                        level.playLocalSound(player.getX(), player.getY() + 1.0, player.getZ(),
                                SoundEvents.WARDEN_SONIC_BOOM, SoundSource.PLAYERS, boomVol * 0.72F, 1.65F, false);
                    }

                    // Supersonic orange slipstream streaks rushing past the player
                    if (ModParticles.ASTRO_STREAK.isPresent()) {
                        Vec3 ref = Math.abs(dir.y) > 0.92 ? new Vec3(1.0, 0.0, 0.0) : new Vec3(0.0, 1.0, 0.0);
                        Vec3 sideU = dir.cross(ref).normalize();
                        Vec3 sideV = dir.cross(sideU).normalize();
                        RandomSource rand = player.getRandom();

                        Vec3 centerAhead = new Vec3(player.getX(), player.getY() + 1.05, player.getZ()).add(dir.scale(3.0));
                        int streakCount = (accelMode && ctrlSprint) ? 6 : 4;
                        for (int i = 0; i < streakCount; i++) {
                            double ang = rand.nextDouble() * Math.PI * 2.0;
                            double rad = 1.20 + rand.nextDouble() * 1.85;
                            Vec3 radial = sideU.scale(Math.cos(ang) * rad).add(sideV.scale(Math.sin(ang) * rad));
                            Vec3 pPos = centerAhead.add(radial);
                            Vec3 pVel = dir.scale(-0.75 - rand.nextDouble() * 0.40);
                            level.addParticle(ModParticles.ASTRO_STREAK.get(),
                                    pPos.x, pPos.y, pPos.z,
                                    pVel.x, pVel.y, pVel.z);
                        }
                    }

                    // GIANT 3D directional sonic wake rings left behind in the flight path
                    int ringInterval = (accelMode && ctrlSprint) ? 2 : 3;
                    if (!wasUltraHighSpeed || player.tickCount % ringInterval == 0) {
                        Vec3 wakePos = new Vec3(player.getX(), player.getY() + 1.05, player.getZ()).subtract(dir.scale(0.95));
                        float giantRingRadius = (accelMode && ctrlSprint) ? 6.4F : (accelMode ? 4.8F : 3.6F);
                        WarpShockwaveRenderer.spawnDirectionalWakeRing(wakePos, dir, giantRingRadius, 14);
                    }
                }
                wasUltraHighSpeed = ultraHighSpeed;
            } catch (Throwable ignored) {
            }
        }

        private static void spawnDeadCenterCoreParticles(ClientLevel level, Player player, boolean accelMode) {
            try {
                if (!ModParticles.ASTRO_SPARK.isPresent()) return;
                Vec3 exactCore = AstroFlightHandler.getExactCoreCenter(player, 1.0F);
                RandomSource rand = player.getRandom();
                int count = accelMode ? 3 : 1;
                for (int i = 0; i < count; i++) {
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
