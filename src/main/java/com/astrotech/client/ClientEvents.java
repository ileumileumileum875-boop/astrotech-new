package com.astrotech.client;

import com.astrotech.AstroTechMod;
import com.astrotech.entity.AstroDetainerClawVehicleEntity;
import com.astrotech.event.AstroFlightHandler;
import com.astrotech.init.ModEntities;
import com.astrotech.init.ModParticles;
import com.astrotech.init.ModSounds;
import com.astrotech.network.BoostStatePacket;
import com.astrotech.network.ClawStatePacket;
import com.astrotech.network.ClawVehicleActionPacket;
import com.astrotech.network.EmergencyPurgePacket;
import com.astrotech.network.ModNetwork;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ComputeFovModifierEvent;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.EntityRenderersEvent;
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
        public static void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
            event.registerEntityRenderer(ModEntities.ASTRO_TOILET.get(), AstroToiletRenderer::new);
            event.registerEntityRenderer(ModEntities.ASTRO_DESTRUCTOR.get(), AstroDestructorRenderer::new);
            event.registerEntityRenderer(ModEntities.ASTRO_CARRIER.get(), AstroCarrierRenderer::new);
            event.registerEntityRenderer(ModEntities.ASTRO_LASER.get(), AstroLaserRenderer::new);
            event.registerEntityRenderer(ModEntities.ASTRO_DETAINER_CLAW.get(), AstroDetainerClawRenderer::new);
        }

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
        private static boolean userWantsBoost = false;
        private static boolean accelMode = false;
        private static boolean prevAltPressed = false;
        private static boolean prevCtrlPressed = false;
        private static boolean lastSyncedBoostIntent = false;
        private static boolean lastSyncedCtrlState = false;
        private static boolean lastSyncedHasWish = false;
        private static Vec3 lastSyncedWishDir = Vec3.ZERO;

        // Detainer Mechanical Claw States
        private static boolean clawAimMode = false; // Master ON/OFF switch toggled by R key
        private static boolean prevRPressed = false;
        private static boolean prevTildePressed = false;
        private static boolean prevGPressed = false;
        private static int leftHoldTicks = 0;
        private static int clawChargeTicks = 0;
        private static boolean clawFiringActive = false;
        private static boolean clawAbsorbing = false;
        private static boolean lastSyncedClawAim = false;
        private static boolean lastSyncedClawCharging = false;
        private static boolean lastSyncedClawFiring = false;
        private static boolean lastSyncedClawAbsorbing = false;

        private static float clientCoreEnergy = AstroFlightHandler.CORE_MAX_ENERGY;
        private static float clientExtraEnergy = 0.0F;
        private static int clientOverheatTicks = 0;
        private static int clientHitAlertTicks = 0;
        private static int localOverheatStartTick = -100;

        private static float currentWarpFovBonus = 0.0F;
        private static float currentCameraRoll = 0.0F;
        private static float currentCameraPitchTilt = 0.0F;
        private static float currentBodyLean = 0.0F;
        private static float currentBodyBank = 0.0F;
        private static boolean didPushPlayerFlightPose = false;

        private static Vec3 prevWheelCenter = null;

        public static float getClientCoreEnergyRatio() {
            return Mth.clamp(clientCoreEnergy / AstroFlightHandler.CORE_MAX_ENERGY, 0.0F, 1.0F);
        }

        public static float getClientExtraEnergyRatio() {
            return Mth.clamp(clientExtraEnergy / AstroFlightHandler.EXTRA_MAX_ENERGY, 0.0F, 1.0F);
        }

        public static boolean isClientCoreOverheated() {
            return clientOverheatTicks > 0;
        }

        public static int getClientOverheatTicks() {
            return clientOverheatTicks;
        }

        public static boolean isClientCoreHitFlash() {
            return clientHitAlertTicks > 0;
        }

        private static void enterLocalOverheat(Player player) {
            clientCoreEnergy = 0.0F;
            clientOverheatTicks = AstroFlightHandler.CORE_OVERHEAT_DURATION_TICKS;
            userWantsBoost = false;
            accelMode = false;
            if (player != null) {
                localOverheatStartTick = player.tickCount;
                player.getPersistentData().putBoolean("astrotech_boost", false);
                player.getPersistentData().putInt("astrotech_jet_launch_ticks", 0);
            }
        }

        public static void applyServerCoreState(float energy, float extraEnergy, int overheatTicks, int hitAlertTicks, boolean forceDisableBoost) {
            Minecraft mc = Minecraft.getInstance();
            Player player = mc.player;

            clientExtraEnergy = Mth.clamp(extraEnergy, 0.0F, AstroFlightHandler.EXTRA_MAX_ENERGY);
            clientHitAlertTicks = Math.max(0, hitAlertTicks);

            if (overheatTicks <= 0 && !forceDisableBoost && clientOverheatTicks > 0
                    && player != null && (player.tickCount - localOverheatStartTick) < 10) {
                if (player != null) {
                    player.getPersistentData().putFloat("astrotech_extra_energy", clientExtraEnergy);
                }
                return;
            }

            clientCoreEnergy = Mth.clamp(energy, 0.0F, AstroFlightHandler.CORE_MAX_ENERGY);
            clientOverheatTicks = Math.max(0, overheatTicks);

            if (clientOverheatTicks > 0) {
                clientCoreEnergy = 0.0F;
                localOverheatStartTick = -100;
            } else if (clientCoreEnergy <= 0.05F) {
                enterLocalOverheat(player);
            }

            if (player != null) {
                var data = player.getPersistentData();
                data.putBoolean("astrotech_core_init", true);
                data.putFloat("astrotech_core_energy", clientCoreEnergy);
                data.putFloat("astrotech_extra_energy", clientExtraEnergy);
                data.putInt("astrotech_core_overheat", clientOverheatTicks);
            }

            if (forceDisableBoost || clientOverheatTicks > 0 || clientCoreEnergy <= 0.05F) {
                userWantsBoost = false;
                accelMode = false;
                lastSyncedBoostIntent = false;
                if (player != null) {
                    player.getPersistentData().putBoolean("astrotech_boost", false);
                    player.getPersistentData().putInt("astrotech_jet_launch_ticks", 0);
                }
            }
        }

        // 1) Dynamic FOV expansion during high-speed & Ctrl-sprint flight
        @SubscribeEvent
        public static void onComputeFovModifier(ComputeFovModifierEvent event) {
            Player player = event.getPlayer();
            if (player == null || !AstroFlightHandler.hasAstroSystemActive(player)) {
                currentWarpFovBonus = 0.0F;
                return;
            }

            boolean boostActive = player.getPersistentData().getBoolean("astrotech_boost");
            boolean ctrlActive = player.getPersistentData().getBoolean("astrotech_ctrl");
            boolean isFlying = player.getAbilities().flying;
            double speed = player.getDeltaMovement().length();

            float targetBonus = 0.0F;
            if (isFlying && speed > 0.25) {
                if (boostActive) {
                    float base = (float) Mth.clamp((speed / AstroFlightHandler.WARP_ACCEL_SPEED) * 0.25, 0.06, 0.25);
                    targetBonus = ctrlActive ? (base + 0.10F) : base;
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

        // 2a) First-person camera banking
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
            boolean ctrlActive = player.getPersistentData().getBoolean("astrotech_ctrl");

            float maxRoll = boostActive ? (ctrlActive ? 14.5F : 11.5F) : (ctrlActive ? 8.5F : 5.5F);
            float targetRoll = -Mth.clamp(player.xxa, -1.0F, 1.0F) * maxRoll;

            float targetPitchTilt = 0.0F;
            if (player.zza < -0.1F) {
                targetPitchTilt = boostActive ? (ctrlActive ? -3.4F : -1.8F) : (ctrlActive ? -1.8F : -0.5F);
            } else if (player.zza > 0.1F || (boostActive && ctrlActive && player.getPersistentData().getInt("astrotech_jet_launch_ticks") > 0)) {
                targetPitchTilt = boostActive ? (ctrlActive ? 4.2F : 2.2F) : (ctrlActive ? 2.4F : 0.6F);
            }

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
            boolean ctrlActive = player.getPersistentData().getBoolean("astrotech_ctrl");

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
                    if (boostActive) {
                        maxLeanMag = ctrlActive ? 54.0F : 28.0F;
                    } else {
                        maxLeanMag = ctrlActive ? 36.0F : 14.0F;
                    }
                } else {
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

        // Suppress vanilla Left-Click & Right-Click interactions (doors, crafting tables, block breaking, etc.) when R is ON
        @SubscribeEvent
        public static void onInteractionKeyMappingTriggered(InputEvent.InteractionKeyMappingTriggered event) {
            Minecraft mc = Minecraft.getInstance();
            Player player = mc.player;
            if (player != null && AstroFlightHandler.hasAstroSystemActive(player) && clawAimMode) {
                if (event.isAttack() || event.isUseItem() || event.isPickBlock()) {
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
                prevCtrlPressed = false;
                prevRPressed = false;
                leftHoldTicks = 0;
                clawChargeTicks = 0;
                clawFiringActive = false;
                clawAbsorbing = false;
                return;
            }

            boolean wearing = AstroFlightHandler.hasAstroSystemActive(player);
            if (!wearing) {
                userWantsBoost = false;
                accelMode = false;
                prevAltPressed = false;
                prevCtrlPressed = false;
                prevRPressed = false;
                clawAimMode = false;
                leftHoldTicks = 0;
                clawChargeTicks = 0;
                clawFiringActive = false;
                clawAbsorbing = false;
                prevWheelCenter = null;
                currentBodyLean = 0.0F;
                currentBodyBank = 0.0F;
                clientHitAlertTicks = 0;
                var d = player.getPersistentData();
                d.putBoolean("astrotech_boost", false);
                d.putBoolean("astrotech_ctrl", false);
                d.putBoolean("astrotech_has_wish", false);
                d.putBoolean("astrotech_claw_aim", false);
                d.putBoolean("astrotech_claw_charging", false);
                d.putInt("astrotech_claw_charge_ticks", 0);
                d.putBoolean("astrotech_claw_firing", false);
                d.putBoolean("astrotech_claw_absorbing", false);
                d.putBoolean("astrotech_brace_guard", false);
                return;
            }

            if (clientHitAlertTicks > 0) {
                clientHitAlertTicks--;
            }

            // Infinite CORE Energy unless in 7.5s Groggy state; Extra Energy drains gently when overcharging!
            if (clientOverheatTicks > 0) {
                clientOverheatTicks = Math.max(0, clientOverheatTicks - 1);
                clientCoreEnergy = 0.0F;
                userWantsBoost = false;
                accelMode = false;
                clawFiringActive = false;
                clawChargeTicks = 0;
                clawAbsorbing = false;
            } else {
                clientCoreEnergy = AstroFlightHandler.CORE_MAX_ENERGY;
                if (clawFiringActive && clientExtraEnergy > 0.0F) {
                    clientExtraEnergy = Math.max(0.0F, clientExtraEnergy - AstroFlightHandler.EXTRA_ENERGY_BEAM_DRAIN_PER_TICK);
                } else if (accelMode && clientExtraEnergy > 0.0F) {
                    clientExtraEnergy = Math.max(0.0F, clientExtraEnergy - AstroFlightHandler.EXTRA_ENERGY_BOOST_DRAIN_PER_TICK);
                }
            }

            var pData = player.getPersistentData();
            pData.putBoolean("astrotech_core_init", true);
            pData.putFloat("astrotech_core_energy", clientCoreEnergy);
            pData.putFloat("astrotech_extra_energy", clientExtraEnergy);
            pData.putInt("astrotech_core_overheat", clientOverheatTicks);

            boolean altCurrentlyDown = false;
            boolean spaceDown = false;
            boolean rawShiftDown = false;
            boolean ctrlCurrentlyDown = false;
            boolean rCurrentlyDown = false;
            boolean tildeCurrentlyDown = false;
            boolean gCurrentlyDown = false;
            boolean leftMouseDown = false;
            boolean rightMouseDown = false;
            boolean ridingClawVehicle = AstroFlightHandler.isRidingDetainerClaw(player);

            if (mc.screen == null && mc.getWindow() != null) {
                long window = mc.getWindow().getWindow();
                altCurrentlyDown = InputConstants.isKeyDown(window, GLFW.GLFW_KEY_LEFT_ALT)
                                || InputConstants.isKeyDown(window, GLFW.GLFW_KEY_RIGHT_ALT);
                spaceDown = mc.options.keyJump.isDown();
                rawShiftDown = InputConstants.isKeyDown(window, GLFW.GLFW_KEY_LEFT_SHIFT)
                                || InputConstants.isKeyDown(window, GLFW.GLFW_KEY_RIGHT_SHIFT)
                                || mc.options.keyShift.isDown();
                ctrlCurrentlyDown = mc.options.keySprint.isDown()
                                || InputConstants.isKeyDown(window, GLFW.GLFW_KEY_LEFT_CONTROL)
                                || InputConstants.isKeyDown(window, GLFW.GLFW_KEY_RIGHT_CONTROL);
                rCurrentlyDown = InputConstants.isKeyDown(window, GLFW.GLFW_KEY_R);
                tildeCurrentlyDown = InputConstants.isKeyDown(window, GLFW.GLFW_KEY_GRAVE_ACCENT);
                gCurrentlyDown = InputConstants.isKeyDown(window, GLFW.GLFW_KEY_G);
                leftMouseDown = GLFW.glfwGetMouseButton(window, GLFW.GLFW_MOUSE_BUTTON_LEFT) == GLFW.GLFW_PRESS;
                rightMouseDown = GLFW.glfwGetMouseButton(window, GLFW.GLFW_MOUSE_BUTTON_RIGHT) == GLFW.GLFW_PRESS;

                // When piloting the Detainer Claw Vehicle:
                // - Suppress vanilla Shift dismount so Shift acts purely as mid-air descend!
                // - Use '~' (Grave Accent) key to dismount!
                if (ridingClawVehicle) {
                    mc.options.keyShift.setDown(false);
                    player.setShiftKeyDown(false);
                }

                if (clawAimMode) {
                    while (mc.options.keyAttack.consumeClick()) {
                    }
                    while (mc.options.keyUse.consumeClick()) {
                    }
                }
            }
            pData.putBoolean("astrotech_down", ridingClawVehicle && rawShiftDown);

            boolean tildeJustPressed = tildeCurrentlyDown && !prevTildePressed;
            prevTildePressed = tildeCurrentlyDown;
            if (ridingClawVehicle && tildeJustPressed) {
                player.playSound(SoundEvents.PISTON_CONTRACT, 0.90F, 1.15F);
                if (mc.getConnection() != null && ModNetwork.CHANNEL != null) {
                    try {
                        ModNetwork.CHANNEL.sendToServer(new ClawVehicleActionPacket(ClawVehicleActionPacket.ACTION_DISMOUNT_TILDE));
                    } catch (Throwable ignored) {
                    }
                }
            }

            boolean gJustPressed = gCurrentlyDown && !prevGPressed;
            prevGPressed = gCurrentlyDown;
            if (ridingClawVehicle && gJustPressed && clientOverheatTicks == 0) {
                if (mc.getConnection() != null && ModNetwork.CHANNEL != null) {
                    try {
                        ModNetwork.CHANNEL.sendToServer(new ClawVehicleActionPacket(ClawVehicleActionPacket.ACTION_GRAB_OR_THROW));
                    } catch (Throwable ignored) {
                    }
                }
            }

            boolean altJustPressed = altCurrentlyDown && !prevAltPressed;
            boolean ctrlJustPressed = ctrlCurrentlyDown && !prevCtrlPressed;
            boolean rJustPressed = rCurrentlyDown && !prevRPressed;

            // R key: Emergency Core Purge during Groggy state, OR Master Switch for Detainer Mechanical Arms
            if (rJustPressed) {
                if (clientOverheatTicks > 0) {
                    clawAimMode = false;
                    leftHoldTicks = 0;
                    clawChargeTicks = 0;
                    clawFiringActive = false;
                    clawAbsorbing = false;
                    if (clientExtraEnergy > 0.05F) {
                        float extraRatio = Mth.clamp(clientExtraEnergy / AstroFlightHandler.EXTRA_MAX_ENERGY, 0.0F, 1.0F);
                        int nextTicks = (extraRatio >= 0.995F)
                                ? 0
                                : Math.max(0, Math.round(clientOverheatTicks * (1.0F - extraRatio)));
                        clientExtraEnergy = 0.0F;
                        clientOverheatTicks = nextTicks;
                        if (nextTicks <= 0) {
                            clientCoreEnergy = AstroFlightHandler.CORE_MAX_ENERGY;
                            player.playSound(SoundEvents.BEACON_ACTIVATE, 0.95F, 1.65F);
                        }
                        player.playSound(SoundEvents.FIRE_EXTINGUISH, 0.95F, 1.50F);
                        if (mc.getConnection() != null && ModNetwork.CHANNEL != null) {
                            try {
                                ModNetwork.CHANNEL.sendToServer(new EmergencyPurgePacket());
                            } catch (Throwable ignored) {
                            }
                        }
                    } else {
                        player.playSound(SoundEvents.NOTE_BLOCK_BASS.value(), 0.80F, 0.65F);
                    }
                } else if (!AstroFlightHandler.SUIT_DETAINER_ARMS_ENABLED && !AstroFlightHandler.isRidingDetainerClaw(player)) {
                    clawAimMode = false;
                    leftHoldTicks = 0;
                    clawChargeTicks = 0;
                    clawFiringActive = false;
                    clawAbsorbing = false;
                } else if (accelMode || userWantsBoost) {
                    clawAimMode = false;
                    leftHoldTicks = 0;
                    clawChargeTicks = 0;
                    clawFiringActive = false;
                    clawAbsorbing = false;
                    player.playSound(SoundEvents.NOTE_BLOCK_BASS.value(), 0.75F, 0.70F);
                } else {
                    clawAimMode = !clawAimMode;
                    if (clawAimMode) {
                        player.playSound(SoundEvents.PISTON_EXTEND, 0.85F, 1.45F);
                        player.playSound(SoundEvents.BEACON_ACTIVATE, 0.45F, 1.85F);
                    } else {
                        // Turning R OFF immediately cancels charging, firing, and absorption
                        leftHoldTicks = 0;
                        clawChargeTicks = 0;
                        clawFiringActive = false;
                        clawAbsorbing = false;
                        player.playSound(SoundEvents.PISTON_CONTRACT, 0.85F, 1.25F);
                    }
                }
            }
            if (accelMode || userWantsBoost || (!AstroFlightHandler.SUIT_DETAINER_ARMS_ENABLED && !ridingClawVehicle)) {
                clawAimMode = false;
            }
            prevRPressed = rCurrentlyDown;

            boolean prevAbsorbing = clawAbsorbing;
            boolean isChargingNow = false;
            boolean isFiringNow = false;

            if (!clawAimMode || clientOverheatTicks > 0) {
                // R switch is OFF -> Laser firing and energy absorption are disabled!
                clawAbsorbing = false;
                leftHoldTicks = 0;
                clawChargeTicks = 0;
                clawFiringActive = false;
            } else {
                // R switch is ON -> Right-Click deploys front hexagonal double-claw cage for Energy Absorption
                clawAbsorbing = rightMouseDown && !player.isUsingItem();
                if (clawAbsorbing && !prevAbsorbing) {
                    player.playSound(SoundEvents.PISTON_EXTEND, 0.85F, 1.35F);
                    player.playSound(SoundEvents.BEACON_ACTIVATE, 0.50F, 1.75F);
                } else if (!clawAbsorbing && prevAbsorbing) {
                    player.playSound(SoundEvents.PISTON_CONTRACT, 0.75F, 1.20F);
                }

                // R switch is ON -> Left-Click Hold (2.0s = 40 ticks) charges growing orb -> Continuous Rapid Laser until release!
                if (clawAbsorbing) {
                    leftHoldTicks = 0;
                    clawChargeTicks = 0;
                    clawFiringActive = false;
                } else if (clawFiringActive) {
                    // Keep firing continuously until Left-Click is released or energy runs out!
                    if (!leftMouseDown || clientOverheatTicks > 0 || (clientCoreEnergy + clientExtraEnergy) <= 0.1F) {
                        clawFiringActive = false;
                        leftHoldTicks = 0;
                    } else {
                        isFiringNow = true;
                    }
                } else if (leftMouseDown) {
                    leftHoldTicks++;
                    if (leftHoldTicks >= 3) {
                        float totalAvailableEnergy = clientCoreEnergy + clientExtraEnergy;
                        if (clientOverheatTicks == 0 && totalAvailableEnergy >= 5.0F) {
                            isChargingNow = true;
                            clawChargeTicks++;

                            if (clawChargeTicks % 4 == 0) {
                                float ratio = Mth.clamp(clawChargeTicks / (float) AstroFlightHandler.CLAW_CHARGE_REQUIRED_TICKS, 0.0F, 1.0F);
                                level.playLocalSound(player.getX(), player.getY() + 1.2, player.getZ(),
                                        SoundEvents.BEACON_AMBIENT, SoundSource.PLAYERS,
                                        0.35F + 0.35F * ratio, 0.90F + 1.15F * ratio, false);
                            }

                            if (clawChargeTicks >= AstroFlightHandler.CLAW_CHARGE_REQUIRED_TICKS) {
                                // 2.0s charge complete -> fire continuously until Left-Click is released!
                                clawChargeTicks = 0;
                                isChargingNow = false;
                                clawFiringActive = true;
                                isFiringNow = true;
                                player.playSound(SoundEvents.WARDEN_SONIC_BOOM, 1.10F, 1.35F);
                            }
                        } else if (leftHoldTicks == 3) {
                            player.playSound(SoundEvents.NOTE_BLOCK_BASS.value(), 0.85F, 0.70F);
                        }
                    }
                } else {
                    if (ridingClawVehicle && leftHoldTicks > 0 && leftHoldTicks < 8 && !clawFiringActive && clientOverheatTicks == 0) {
                        if (mc.getConnection() != null && ModNetwork.CHANNEL != null) {
                            try {
                                ModNetwork.CHANNEL.sendToServer(new ClawVehicleActionPacket(ClawVehicleActionPacket.ACTION_GRAB_OR_THROW));
                            } catch (Throwable ignored) {
                            }
                        }
                    }
                    leftHoldTicks = 0;
                    clawChargeTicks = 0;
                    clawFiringActive = false;
                    isChargingNow = false;
                }
            }

            boolean shiftDown = (mc.screen == null && mc.options.keyShift.isDown()) || player.isShiftKeyDown();
            boolean braceGuardNow = clientOverheatTicks == 0
                    && !accelMode
                    && !userWantsBoost
                    && player.onGround()
                    && !player.getAbilities().flying
                    && shiftDown
                    && !isFiringNow
                    && !clawAbsorbing;

            pData.putBoolean("astrotech_claw_aim", clawAimMode);
            pData.putBoolean("astrotech_claw_charging", isChargingNow);
            pData.putInt("astrotech_claw_charge_ticks", clawChargeTicks);
            pData.putBoolean("astrotech_claw_firing", isFiringNow);
            pData.putBoolean("astrotech_claw_absorbing", clawAbsorbing);
            pData.putBoolean("astrotech_brace_guard", braceGuardNow);

            if (mc.getConnection() != null && ModNetwork.CHANNEL != null) {
                boolean clawChanged = (clawAimMode != lastSyncedClawAim)
                        || (isChargingNow != lastSyncedClawCharging)
                        || (isFiringNow != lastSyncedClawFiring)
                        || (clawAbsorbing != lastSyncedClawAbsorbing)
                        || (isChargingNow && clawChargeTicks % 4 == 0);
                if (clawChanged) {
                    lastSyncedClawAim = clawAimMode;
                    lastSyncedClawCharging = isChargingNow;
                    lastSyncedClawFiring = isFiringNow;
                    lastSyncedClawAbsorbing = clawAbsorbing;
                    try {
                        ModNetwork.CHANNEL.sendToServer(new ClawStatePacket(
                                clawAimMode, isChargingNow, clawChargeTicks, isFiringNow, clawAbsorbing
                        ));
                    } catch (Throwable ignored) {
                    }
                }
            }

            if (altJustPressed) {
                if (clientOverheatTicks > 0) {
                    userWantsBoost = false;
                    accelMode = false;
                    player.playSound(SoundEvents.NOTE_BLOCK_BASS.value(), 0.85F, 0.65F);
                } else if (!userWantsBoost && (clientCoreEnergy + clientExtraEnergy) < 5.0F) {
                    userWantsBoost = false;
                    accelMode = false;
                    player.playSound(SoundEvents.NOTE_BLOCK_BASS.value(), 0.85F, 0.75F);
                } else {
                    userWantsBoost = !userWantsBoost;
                    accelMode = userWantsBoost;
                    if (userWantsBoost) {
                        if (clawAimMode) {
                            clawAimMode = false;
                            leftHoldTicks = 0;
                            clawChargeTicks = 0;
                            clawFiringActive = false;
                            clawAbsorbing = false;
                        }
                        player.playSound(SoundEvents.BEACON_ACTIVATE, 0.75F, 1.65F);
                    } else {
                        player.playSound(SoundEvents.BEACON_DEACTIVATE, 0.75F, 1.20F);
                    }
                }
            }

            if (clientOverheatTicks > 0 || (clientCoreEnergy + clientExtraEnergy) <= 0.05F) {
                accelMode = false;
            } else {
                accelMode = userWantsBoost;
            }

            pData.putBoolean("astrotech_boost", accelMode);
            pData.putBoolean("astrotech_up", spaceDown);
            pData.putBoolean("astrotech_ctrl", ctrlCurrentlyDown);

            Vec3 wishDir = AstroFlightHandler.computeLocalWishDirection(player);
            boolean hasWish = wishDir.lengthSqr() > 1.0E-4;
            pData.putBoolean("astrotech_has_wish", hasWish);
            pData.putDouble("astrotech_wish_x", wishDir.x);
            pData.putDouble("astrotech_wish_y", wishDir.y);
            pData.putDouble("astrotech_wish_z", wishDir.z);

            boolean triggerJetBurstNow = false;
            if (player.getAbilities().flying && accelMode && ctrlCurrentlyDown && clientOverheatTicks == 0) {
                if (ctrlJustPressed || altJustPressed) {
                    if ((clientCoreEnergy + clientExtraEnergy) >= AstroFlightHandler.COST_JET_BURST) {
                        triggerJetBurstNow = true;
                        float cost = AstroFlightHandler.COST_JET_BURST;
                        if (clientExtraEnergy > 0.0F) {
                            float used = Math.min(clientExtraEnergy, cost);
                            clientExtraEnergy -= used;
                            cost -= used;
                        }
                        if (cost > 0.0F) {
                            clientCoreEnergy = Math.max(0.0F, clientCoreEnergy - cost);
                            if (clientCoreEnergy <= 0.05F) {
                                enterLocalOverheat(player);
                            }
                        }
                        pData.putFloat("astrotech_core_energy", clientCoreEnergy);
                        pData.putFloat("astrotech_extra_energy", clientExtraEnergy);
                    } else {
                        player.playSound(SoundEvents.NOTE_BLOCK_BASS.value(), 0.85F, 0.70F);
                    }
                }
            }

            // Play custom warp sound whenever Ctrl is pressed while Alt (accelMode) is active
            if (accelMode && ctrlJustPressed && clientOverheatTicks == 0 && ModSounds.WARP_CTRL_BURST.isPresent()) {
                level.playLocalSound(player.getX(), player.getY() + 1.0, player.getZ(),
                        ModSounds.WARP_CTRL_BURST.get(), SoundSource.PLAYERS, 1.0F, 1.0F, false);
            }

            prevAltPressed = altCurrentlyDown;
            prevCtrlPressed = ctrlCurrentlyDown;

            if (triggerJetBurstNow) {
                Vec3 launchDir = hasWish ? wishDir : player.getLookAngle().normalize();
                pData.putInt("astrotech_jet_launch_ticks", 10);
                pData.putDouble("astrotech_cur_speed", AstroFlightHandler.WARP_CTRL_OVERDRIVE_SPEED);
                pData.putDouble("astrotech_jet_dir_x", launchDir.x);
                pData.putDouble("astrotech_jet_dir_y", launchDir.y);
                pData.putDouble("astrotech_jet_dir_z", launchDir.z);
                fireSingleFighterJetSonicBoom(level, player, launchDir);
            }

            boolean wishChanged = (hasWish != lastSyncedHasWish)
                    || (hasWish && wishDir.distanceToSqr(lastSyncedWishDir) > 0.005);

            if (triggerJetBurstNow || userWantsBoost != lastSyncedBoostIntent || ctrlCurrentlyDown != lastSyncedCtrlState || wishChanged) {
                if (mc.getConnection() != null && ModNetwork.CHANNEL != null) {
                    lastSyncedBoostIntent = userWantsBoost;
                    lastSyncedCtrlState = ctrlCurrentlyDown;
                    lastSyncedHasWish = hasWish;
                    lastSyncedWishDir = wishDir;
                    try {
                        ModNetwork.CHANNEL.sendToServer(new BoostStatePacket(
                                userWantsBoost,
                                ctrlCurrentlyDown,
                                triggerJetBurstNow,
                                hasWish,
                                (float) wishDir.x,
                                (float) wishDir.y,
                                (float) wishDir.z
                        ));
                    } catch (Throwable ignored) {
                    }
                }
            }

            // 1) Chest core perimeter particles (or cooling smoke when overheated)
            spawnCorePerimeterParticles(level, player, accelMode);

            // 2) Active flight effects
            if (player.getAbilities().flying) {
                spawnActiveWheelParticles(level, player, accelMode || ctrlCurrentlyDown);
                spawnWarpFlightEffectsAndSound(level, player, accelMode, ctrlCurrentlyDown);
            } else if (accelMode) {
                spawnActiveWheelParticles(level, player, true);
            } else {
                prevWheelCenter = null;
            }
        }

        private static void fireSingleFighterJetSonicBoom(ClientLevel level, Player player, Vec3 launchDir) {
            try {
                Vec3 dir = launchDir.lengthSqr() > 1.0E-4 ? launchDir.normalize() : player.getLookAngle().normalize();

                level.playLocalSound(player.getX(), player.getY() + 1.0, player.getZ(),
                        SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 1.0F, 1.25F, false);
                level.playLocalSound(player.getX(), player.getY() + 1.0, player.getZ(),
                        SoundEvents.WARDEN_SONIC_BOOM, SoundSource.PLAYERS, 0.80F, 1.60F, false);
                level.playLocalSound(player.getX(), player.getY() + 1.0, player.getZ(),
                        SoundEvents.FIREWORK_ROCKET_LAUNCH, SoundSource.PLAYERS, 0.75F, 0.80F, false);

                Vec3 ringCenter = new Vec3(player.getX(), player.getY() + 1.05, player.getZ()).add(dir.scale(0.55));
                WarpShockwaveRenderer.spawnDirectionalWakeRing(ringCenter, dir, 6.8F, 18);

                Vec3 ref = Math.abs(dir.y) > 0.92 ? new Vec3(1.0, 0.0, 0.0) : new Vec3(0.0, 1.0, 0.0);
                Vec3 sideU = dir.cross(ref).normalize();
                Vec3 sideV = dir.cross(sideU).normalize();
                RandomSource rand = player.getRandom();

                if (ModParticles.ASTRO_SPARK.isPresent()) {
                    for (int i = 0; i < 24; i++) {
                        double ang = (i / 24.0) * Math.PI * 2.0;
                        Vec3 radial = sideU.scale(Math.cos(ang)).add(sideV.scale(Math.sin(ang)));
                        Vec3 pPos = ringCenter.add(radial.scale(1.15));
                        Vec3 pVel = radial.scale(0.28 + rand.nextDouble() * 0.14).subtract(dir.scale(0.25));
                        level.addParticle(ModParticles.ASTRO_SPARK.get(),
                                pPos.x, pPos.y, pPos.z,
                                pVel.x, pVel.y, pVel.z);
                    }
                }
            } catch (Throwable ignored) {
            }
        }

        private static void spawnWarpFlightEffectsAndSound(ClientLevel level, Player player, boolean accelMode, boolean ctrlSprint) {
            try {
                Vec3 vel = player.getDeltaMovement();
                double speed = vel.length();
                if (speed < 0.22) {
                    return;
                }

                int soundInterval = (accelMode || ctrlSprint) ? 3 : 5;
                if (player.tickCount % soundInterval == 0) {
                    float speedRatio = (float) Mth.clamp(speed / AstroFlightHandler.WARP_CTRL_OVERDRIVE_SPEED, 0.0, 1.0);
                    float turbinePitch = Mth.lerp(speedRatio, 0.85F, 1.90F);
                    float turbineVol = Mth.lerp(speedRatio, 0.14F, 0.28F);
                    level.playLocalSound(player.getX(), player.getY() + 1.0, player.getZ(),
                            SoundEvents.BEACON_AMBIENT, SoundSource.PLAYERS, turbineVol, turbinePitch, false);
                }

                if (!accelMode) {
                    return;
                }

                Vec3 dir = vel.normalize();

                if (speed > 1.15) {
                    if (ModParticles.ASTRO_STREAK.isPresent()) {
                        Vec3 ref = Math.abs(dir.y) > 0.92 ? new Vec3(1.0, 0.0, 0.0) : new Vec3(0.0, 1.0, 0.0);
                        Vec3 sideU = dir.cross(ref).normalize();
                        Vec3 sideV = dir.cross(sideU).normalize();
                        RandomSource rand = player.getRandom();

                        Vec3 centerAhead = new Vec3(player.getX(), player.getY() + 1.05, player.getZ()).add(dir.scale(3.0));
                        int streakCount = ctrlSprint ? 5 : 3;
                        for (int i = 0; i < streakCount; i++) {
                            double ang = rand.nextDouble() * Math.PI * 2.0;
                            double rad = 1.10 + rand.nextDouble() * 1.55;
                            Vec3 radial = sideU.scale(Math.cos(ang) * rad).add(sideV.scale(Math.sin(ang) * rad));
                            Vec3 pPos = centerAhead.add(radial);
                            Vec3 pVel = dir.scale(-0.75 - rand.nextDouble() * 0.35);
                            level.addParticle(ModParticles.ASTRO_STREAK.get(),
                                    pPos.x, pPos.y, pPos.z,
                                    pVel.x, pVel.y, pVel.z);
                        }
                    }

                    if (player.tickCount % 4 == 0) {
                        Vec3 wakePos = new Vec3(player.getX(), player.getY() + 1.05, player.getZ()).subtract(dir.scale(0.85));
                        WarpShockwaveRenderer.spawnDirectionalWakeRing(wakePos, dir, 1.95F, 10);
                    }
                }
            } catch (Throwable ignored) {
            }
        }

        private static void spawnCorePerimeterParticles(ClientLevel level, Player player, boolean accelMode) {
            try {
                RandomSource rand = player.getRandom();
                Vec3 exactCore = AstroFlightHandler.getExactCoreCenter(player, 1.0F);
                float bodyYawRad = player.yBodyRot * Mth.DEG_TO_RAD;
                Vec3 forward = new Vec3(-Mth.sin(bodyYawRad), 0.0, Mth.cos(bodyYawRad)).normalize();
                Vec3 right = new Vec3(-forward.z, 0.0, forward.x);

                if (clientOverheatTicks > 0) {
                    if (player.tickCount % 2 == 0) {
                        double ang = rand.nextDouble() * Math.PI * 2.0;
                        double rad = 0.14 + rand.nextDouble() * 0.08;
                        Vec3 offset = right.scale(Math.cos(ang) * rad).add(0.0, Math.sin(ang) * rad, 0.0);
                        Vec3 p = exactCore.add(offset);
                        level.addParticle(ParticleTypes.SMOKE, p.x, p.y, p.z, 0.0, 0.025, 0.0);
                    }
                    return;
                }

                if (!ModParticles.ASTRO_SPARK.isPresent()) return;
                float energyRatio = clientCoreEnergy / AstroFlightHandler.CORE_MAX_ENERGY;
                if (energyRatio < 0.25F && player.tickCount % 2 != 0) {
                    return;
                }

                Minecraft mc = Minecraft.getInstance();
                int count = accelMode ? 3 : 1;

                if (AstroSparkParticle.Provider.SHARED_SPRITES != null && mc.particleEngine != null) {
                    for (int i = 0; i < count; i++) {
                        double initAngle = rand.nextDouble() * Math.PI * 2.0;
                        double initRadius = 0.145 + rand.nextDouble() * 0.100;
                        double axialOffset = (rand.nextDouble() - 0.5) * 0.070;
                        mc.particleEngine.add(new AstroCoreFlowParticle(
                                level, player, initAngle, initRadius, axialOffset,
                                accelMode, energyRatio, AstroSparkParticle.Provider.SHARED_SPRITES
                        ));
                    }
                } else {
                    for (int i = 0; i < count; i++) {
                        double ang = rand.nextDouble() * Math.PI * 2.0;
                        double rad = 0.15 + rand.nextDouble() * 0.10;
                        Vec3 offset = right.scale(Math.cos(ang) * rad).add(0.0, Math.sin(ang) * rad, 0.0);
                        Vec3 p = exactCore.add(offset);
                        level.addParticle(ModParticles.ASTRO_SPARK.get(),
                                p.x, p.y, p.z,
                                (rand.nextDouble() - 0.5) * 0.015,
                                (rand.nextDouble() - 0.5) * 0.015,
                                (rand.nextDouble() - 0.5) * 0.015);
                    }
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
