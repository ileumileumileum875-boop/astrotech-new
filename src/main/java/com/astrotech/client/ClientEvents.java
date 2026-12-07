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

        private static float currentWarpFovBonus = 0.0F;
        private static float currentCameraRoll = 0.0F;
        private static float currentCameraPitchTilt = 0.0F;
        private static float currentBodyLean = 0.0F;
        private static float currentBodyBank = 0.0F;
        private static boolean didPushPlayerFlightPose = false;

        private static Vec3 prevWheelCenter = null;

        // 1) Dynamic FOV expansion during high-speed flight
        @SubscribeEvent
        public static void onComputeFovModifier(ComputeFovModifierEvent event) {
            Player player = event.getPlayer();
            if (player == null || !AstroFlightHandler.isWearingSuit(player)) {
                currentWarpFovBonus = 0.0F;
                return;
            }

            boolean boostActive = player.getPersistentData().getBoolean("astrotech_boost");
            boolean isFlying = player.getAbilities().flying;
            double speed = player.getDeltaMovement().length();

            float targetBonus = 0.0F;
            if (isFlying && speed > 0.25) {
                if (boostActive) {
                    targetBonus = (float) Mth.clamp((speed / AstroFlightHandler.WARP_ACCEL_MAX_SPEED) * 0.26, 0.06, 0.26);
                } else {
                    targetBonus = 0.07F;
                }
            } else if (boostActive) {
                targetBonus = 0.04F;
            }

            currentWarpFovBonus = Mth.lerp(0.16F, currentWarpFovBonus, targetBonus);
            if (currentWarpFovBonus > 0.001F) {
                event.setNewFovModifier(event.getFovModifier() + currentWarpFovBonus);
            }
        }

        // 2a) First-person camera banking (roll on strafe + subtle pitch dive on warp thrust)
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
            float maxRoll = boostActive ? 11.5F : 5.5F;
            // Strafing left (xxa > 0) rolls camera left (-roll); strafing right (xxa < 0) rolls right (+roll)
            float targetRoll = -Mth.clamp(player.xxa, -1.0F, 1.0F) * maxRoll;
            float targetPitchTilt = (boostActive && player.zza > 0.1F) ? 2.2F : 0.0F;

            currentCameraRoll = Mth.lerp(0.15F, currentCameraRoll, targetRoll);
            currentCameraPitchTilt = Mth.lerp(0.15F, currentCameraPitchTilt, targetPitchTilt);

            event.setRoll(event.getRoll() + currentCameraRoll);
            event.setPitch(event.getPitch() + currentCameraPitchTilt);
        }

        // 2b) Third-person dynamic flight posture lean & bank (F5 view)
        @SubscribeEvent
        public static void onRenderPlayerPre(RenderPlayerEvent.Pre event) {
            didPushPlayerFlightPose = false;
            Player player = event.getEntity();
            if (player == null || !AstroFlightHandler.isWearingSuit(player) || !player.getAbilities().flying) {
                return;
            }

            boolean boostActive = player.getPersistentData().getBoolean("astrotech_boost");
            Vec3 vel = player.getDeltaMovement();
            double horizSpeed = Math.sqrt(vel.x * vel.x + vel.z * vel.z);

            float targetLean = 0.0F;
            float targetBank = 0.0F;
            if (horizSpeed > 0.12) {
                float speedRatio = (float) Mth.clamp(horizSpeed / (boostActive ? AstroFlightHandler.WARP_ACCEL_MAX_SPEED : AstroFlightHandler.NORMAL_ASTRO_FLIGHT_SPEED), 0.0, 1.0);
                targetLean = speedRatio * (boostActive ? 30.0F : 14.0F);
                targetBank = -Mth.clamp(player.xxa, -1.0F, 1.0F) * (boostActive ? 16.0F : 8.0F);
            }

            currentBodyLean = Mth.lerp(0.16F, currentBodyLean, targetLean);
            currentBodyBank = Mth.lerp(0.16F, currentBodyBank, targetBank);

            if (Math.abs(currentBodyLean) > 0.1F || Math.abs(currentBodyBank) > 0.1F) {
                PoseStack poseStack = event.getPoseStack();
                poseStack.pushPose();
                didPushPlayerFlightPose = true;

                float partialTick = event.getPartialTick();
                float bodyYaw = Mth.rotLerp(partialTick, player.yBodyRotO, player.yBodyRot);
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
                return;
            }

            boolean wearing = AstroFlightHandler.isWearingSuit(player);
            if (!wearing) {
                accelMode = false;
                prevAltPressed = false;
                prevWheelCenter = null;
                currentBodyLean = 0.0F;
                currentBodyBank = 0.0F;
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

            if (accelMode != lastSyncedBoostState && mc.getConnection() != null && ModNetwork.CHANNEL != null) {
                lastSyncedBoostState = accelMode;
                try {
                    ModNetwork.CHANNEL.sendToServer(new BoostStatePacket(accelMode));
                } catch (Throwable ignored) {
                }
            }

            // 1) Dead-center chest core sparks
            spawnDeadCenterCoreParticles(level, player, accelMode);

            // 2) Active flight effects: wheel particles + warp slipstream + trailing wake rings + turbine audio
            if (player.getAbilities().flying) {
                spawnActiveWheelParticles(level, player, accelMode);
                spawnWarpFlightEffectsAndSound(level, player, accelMode);
            } else if (accelMode) {
                spawnActiveWheelParticles(level, player, true);
            } else {
                prevWheelCenter = null;
            }
        }

        // 3 & 4) Continuous warp slipstream streaks, trailing 3D sonic wake rings & dynamic propulsion turbine audio
        private static void spawnWarpFlightEffectsAndSound(ClientLevel level, Player player, boolean accelMode) {
            try {
                Vec3 vel = player.getDeltaMovement();
                double speed = vel.length();
                if (speed < 0.22) {
                    return;
                }

                // 4) Anti-gravity propulsion turbine hum & wind rush scaled by speed
                int soundInterval = accelMode ? 3 : 5;
                if (player.tickCount % soundInterval == 0) {
                    float speedRatio = (float) Mth.clamp(speed / AstroFlightHandler.WARP_ACCEL_MAX_SPEED, 0.0, 1.0);
                    float turbinePitch = Mth.lerp(speedRatio, 0.85F, 1.85F);
                    float turbineVol = Mth.lerp(speedRatio, 0.16F, 0.34F);
                    level.playLocalSound(player.getX(), player.getY() + 1.0, player.getZ(),
                            SoundEvents.BEACON_AMBIENT, SoundSource.PLAYERS, turbineVol, turbinePitch, false);

                    if (accelMode && speed > 1.35 && player.tickCount % 6 == 0) {
                        level.playLocalSound(player.getX(), player.getY() + 1.0, player.getZ(),
                                SoundEvents.PHANTOM_FLAP, SoundSource.PLAYERS, 0.22F, 1.45F, false);
                    }
                }

                // 3) High-speed Warp Acceleration visual trails (slipstream streaks + trailing 3D wake rings)
                if (accelMode && speed > 1.15) {
                    Vec3 dir = vel.normalize();
                    Vec3 ref = Math.abs(dir.y) > 0.92 ? new Vec3(1.0, 0.0, 0.0) : new Vec3(0.0, 1.0, 0.0);
                    Vec3 sideU = dir.cross(ref).normalize();
                    Vec3 sideV = dir.cross(sideU).normalize();
                    RandomSource rand = player.getRandom();

                    // (a) Supersonic orange slipstream streaks rushing backward past the player's tunnel
                    if (ModParticles.ASTRO_STREAK.isPresent()) {
                        Vec3 centerAhead = new Vec3(player.getX(), player.getY() + 1.05, player.getZ()).add(dir.scale(2.8));
                        for (int i = 0; i < 4; i++) {
                            double ang = rand.nextDouble() * Math.PI * 2.0;
                            double rad = 1.05 + rand.nextDouble() * 1.45;
                            Vec3 radial = sideU.scale(Math.cos(ang) * rad).add(sideV.scale(Math.sin(ang) * rad));
                            Vec3 pPos = centerAhead.add(radial);
                            Vec3 pVel = dir.scale(-0.65 - rand.nextDouble() * 0.35);
                            level.addParticle(ModParticles.ASTRO_STREAK.get(),
                                    pPos.x, pPos.y, pPos.z,
                                    pVel.x, pVel.y, pVel.z);
                        }
                    }

                    // (b) Trailing 3D directional warp wake rings left behind in the flight path every 4 ticks
                    if (player.tickCount % 4 == 0) {
                        Vec3 wakePos = new Vec3(player.getX(), player.getY() + 1.05, player.getZ()).subtract(dir.scale(0.85));
                        WarpShockwaveRenderer.spawnDirectionalWakeRing(wakePos, dir, 2.35F, 11);
                    }
                }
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
