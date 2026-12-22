package com.astrotech.client;

import com.astrotech.AstroTechMod;
import com.astrotech.event.AstroFlightHandler;
import com.astrotech.item.AstroSuitItem;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import software.bernie.geckolib.constant.DataTickets;
import software.bernie.geckolib.core.animatable.model.CoreGeoBone;
import software.bernie.geckolib.core.animation.AnimationState;
import software.bernie.geckolib.model.GeoModel;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public class AstroSuitModel extends GeoModel<AstroSuitItem> {

    private static class Arm3BendState {
        float j1X, j1Y, j1Z;
        float j2X, j2Y, j2Z;
        float j3X, j3Y;
        float lvlX, lvlY, lvlZ;
        float wristYaw, wristRoll;
        long lastNano = 0L;
        boolean initialized = false;
    }

    private static class CoreSpinState {
        float frontSpeed = 2.0F;
        float frontAngle = 0.0F;
        float backEnergySpeed = 2.2F;
        float backEnergyAngle = 0.0F;
        float backLinesSpeed = 3.2F;
        float backLinesAngle = 0.0F;
        long lastNano = 0L;
        boolean initialized = false;
    }

    private static final Map<UUID, Arm3BendState> RIGHT_ARM_STATES = new HashMap<>();
    private static final Map<UUID, Arm3BendState> LEFT_ARM_STATES = new HashMap<>();
    private static final Map<UUID, CoreSpinState> CORE_SPIN_STATES = new HashMap<>();

    @Override
    public ResourceLocation getModelResource(AstroSuitItem animatable) {
        return new ResourceLocation(AstroTechMod.MODID, "geo/astro_suit.geo.json");
    }

    @Override
    public ResourceLocation getTextureResource(AstroSuitItem animatable) {
        return new ResourceLocation(AstroTechMod.MODID, "textures/armor/astro_suit.png");
    }

    @Override
    public ResourceLocation getAnimationResource(AstroSuitItem animatable) {
        return new ResourceLocation(AstroTechMod.MODID, "animations/astro_suit.animation.json");
    }

    @Override
    public void setCustomAnimations(AstroSuitItem animatable, long instanceId, AnimationState<AstroSuitItem> animationState) {
        super.setCustomAnimations(animatable, instanceId, animationState);

        Entity entity = animationState.getData(DataTickets.ENTITY);
        if (entity == null) {
            entity = Minecraft.getInstance().player;
        }

        boolean accelMode = false;
        boolean groggy = false;
        float energyRatio = 1.0F;
        boolean clawAim = false;
        boolean clawCharging = false;
        int chargeTicks = 0;
        boolean clawFiring = false;
        boolean clawAbsorbing = false;
        boolean braceGuard = false;
        float headPitchRad = 0.0F;
        float yawTrackRad = 0.0F;
        UUID playerUuid = new UUID(0L, 0L);

        if (entity instanceof Player player) {
            playerUuid = player.getUUID();
            var data = player.getPersistentData();
            accelMode = data.getBoolean("astrotech_boost");
            groggy = AstroFlightHandler.isCoreOverheated(player);
            energyRatio = AstroFlightHandler.getCoreEnergy(player) / AstroFlightHandler.CORE_MAX_ENERGY;
            clawAim = !groggy && !accelMode && data.getBoolean("astrotech_claw_aim");
            clawCharging = clawAim && data.getBoolean("astrotech_claw_charging");
            chargeTicks = data.getInt("astrotech_claw_charge_ticks");
            clawFiring = clawAim && data.getBoolean("astrotech_claw_firing");
            clawAbsorbing = clawAim && data.getBoolean("astrotech_claw_absorbing");
            braceGuard = !groggy && !accelMode && !clawFiring && !clawAbsorbing && AstroFlightHandler.isBraceGuarding(player);

            headPitchRad = Mth.clamp(player.getXRot(), -75.0F, 75.0F) * Mth.DEG_TO_RAD;

            float headBodyDiff = Mth.wrapDegrees(player.yHeadRot - player.yBodyRot);
            float yawTurnRate = Mth.wrapDegrees(player.yHeadRot - player.yHeadRotO);
            float combinedYawDeg = Mth.clamp(headBodyDiff + yawTurnRate * 1.4F, -80.0F, 80.0F);
            yawTrackRad = -combinedYawDeg * Mth.DEG_TO_RAD;
        }

        long nowNano = System.nanoTime();
        double elapsedSec = nowNano / 1_000_000_000.0;
        float twoPi = (float) (Math.PI * 2.0);

        CoreSpinState spinState = CORE_SPIN_STATES.computeIfAbsent(playerUuid, k -> new CoreSpinState());
        float spinDt = spinState.initialized
                ? Mth.clamp((nowNano - spinState.lastNano) / 1_000_000_000.0F, 0.001F, 0.08F)
                : 0.016F;
        spinState.lastNano = nowNano;

        float targetFrontSpeed;
        if (groggy) {
            targetFrontSpeed = 0.35F;
        } else if (accelMode) {
            targetFrontSpeed = 4.5F + 5.5F * energyRatio;
        } else {
            targetFrontSpeed = 1.4F + 1.8F * energyRatio;
        }
        float targetBackEnergySpeed = groggy ? 0.8F : (accelMode ? 8.0F : 2.2F);
        float targetBackLinesSpeed = groggy ? 1.0F : (accelMode ? 11.5F : 3.2F);

        if (!spinState.initialized) {
            spinState.frontSpeed = targetFrontSpeed;
            spinState.backEnergySpeed = targetBackEnergySpeed;
            spinState.backLinesSpeed = targetBackLinesSpeed;
            spinState.initialized = true;
        } else {
            // Smooth exponential ramp-up / ramp-down of ring rotation speed
            float accelBlend = 1.0F - (float) Math.exp(-(accelMode ? 3.2F : 2.6F) * spinDt);
            spinState.frontSpeed = Mth.lerp(accelBlend, spinState.frontSpeed, targetFrontSpeed);
            spinState.backEnergySpeed = Mth.lerp(accelBlend, spinState.backEnergySpeed, targetBackEnergySpeed);
            spinState.backLinesSpeed = Mth.lerp(accelBlend, spinState.backLinesSpeed, targetBackLinesSpeed);
        }

        // Accumulate angle continuously so changing speed never causes a visual snap/jump
        spinState.frontAngle = (spinState.frontAngle + spinState.frontSpeed * spinDt) % twoPi;
        spinState.backEnergyAngle = (spinState.backEnergyAngle + spinState.backEnergySpeed * spinDt) % twoPi;
        spinState.backLinesAngle = (spinState.backLinesAngle + spinState.backLinesSpeed * spinDt) % twoPi;

        CoreGeoBone frontCore = this.getAnimationProcessor().getBone("front_core_spinner");
        if (frontCore != null) {
            frontCore.setRotZ(spinState.frontAngle);
        }

        CoreGeoBone backEnergy = this.getAnimationProcessor().getBone("back_orange_energy");
        if (backEnergy != null) {
            backEnergy.setRotZ(-spinState.backEnergyAngle);
        }

        CoreGeoBone backLines = this.getAnimationProcessor().getBone("back_energy_lines");
        if (backLines != null) {
            backLines.setRotZ(spinState.backLinesAngle);
        }

        Arm3BendState rightState = RIGHT_ARM_STATES.computeIfAbsent(playerUuid, k -> new Arm3BendState());
        Arm3BendState leftState = LEFT_ARM_STATES.computeIfAbsent(playerUuid, k -> new Arm3BendState());

        animateClean3BendArm("right", -1, rightState, nowNano, elapsedSec, twoPi,
                clawAim, clawCharging, chargeTicks, clawFiring, clawAbsorbing, braceGuard, groggy, headPitchRad, yawTrackRad);
        animateClean3BendArm("left", 1, leftState, nowNano, elapsedSec, twoPi,
                clawAim, clawCharging, chargeTicks, clawFiring, clawAbsorbing, braceGuard, groggy, headPitchRad, yawTrackRad);
    }

    private void animateClean3BendArm(String side, int sign, Arm3BendState st,
                                      long nowNano, double elapsedSec, float twoPi,
                                      boolean clawAim, boolean clawCharging, int chargeTicks,
                                      boolean clawFiring, boolean clawAbsorbing, boolean braceGuard, boolean groggy,
                                      float headPitchRad, float yawTrackRad) {
        CoreGeoBone joint1 = this.getAnimationProcessor().getBone(side + "_detainer_joint1");
        CoreGeoBone joint2 = this.getAnimationProcessor().getBone(side + "_detainer_joint2");
        CoreGeoBone joint3 = this.getAnimationProcessor().getBone(side + "_detainer_joint3");
        CoreGeoBone wristLevel = this.getAnimationProcessor().getBone(side + "_detainer_wrist_level");
        CoreGeoBone wristRoll = this.getAnimationProcessor().getBone(side + "_detainer_wrist_roll");

        if (joint1 == null || joint2 == null || joint3 == null || wristLevel == null || wristRoll == null) return;

        float dt = st.initialized ? Mth.clamp((nowNano - st.lastNano) / 1_000_000_000.0F, 0.001F, 0.08F) : 0.05F;
        st.lastNano = nowNano;
        float blend = 1.0F - (float) Math.exp(-11.0F * dt);

        // Outward Curve from Backpack when viewed from behind (3rd-person back):
        // +sign * Z flares outward away from spine; -sign * Z on joint2 & wristLevel curves smoothly back upright!
        float baseJ1X = 26.0F * Mth.DEG_TO_RAD;
        float baseJ1Z = sign * 26.0F * Mth.DEG_TO_RAD;
        float baseJ2X = -62.0F * Mth.DEG_TO_RAD;
        float baseJ2Z = -sign * 14.0F * Mth.DEG_TO_RAD;
        float baseJ3X = 22.0F * Mth.DEG_TO_RAD;
        float baseLvlX = 14.0F * Mth.DEG_TO_RAD;
        float baseLvlY = 0.0F;
        float baseLvlZ = -sign * 12.0F * Mth.DEG_TO_RAD;

        float targetJ1X, targetJ1Y, targetJ1Z;
        float targetJ2X, targetJ2Y, targetJ2Z;
        float targetJ3X, targetJ3Y;
        float targetLvlX, targetLvlY, targetLvlZ;
        float targetWristYaw;
        float spinAngularVel;

        if (groggy) {
            // Groggy state (frontal core hit): arms droop limp behind backpack
            targetJ1X = 38.0F * Mth.DEG_TO_RAD;
            targetJ1Y = 0.0F;
            targetJ1Z = sign * 30.0F * Mth.DEG_TO_RAD;
            targetJ2X = -48.0F * Mth.DEG_TO_RAD;
            targetJ2Y = 0.0F;
            targetJ2Z = -sign * 16.0F * Mth.DEG_TO_RAD;
            targetJ3X = 35.0F * Mth.DEG_TO_RAD;
            targetJ3Y = 0.0F;
            targetLvlX = 10.0F * Mth.DEG_TO_RAD;
            targetLvlY = 0.0F;
            targetLvlZ = -sign * 14.0F * Mth.DEG_TO_RAD;
            targetWristYaw = 0.0F;
            spinAngularVel = 0.0F;
        } else if (braceGuard) {
            // Grounded Shift Brace Guard Stance:
            // Both mechanical arms wrap around the outer shoulders and cross diagonally in front of the chest
            // like an armored X-shield, reducing all incoming damage by 85%!
            float layerOffset = (sign < 0) ? -3.0F : 3.0F;
            targetJ1X = (-80.0F + layerOffset) * Mth.DEG_TO_RAD;
            targetJ1Y = sign * 28.0F * Mth.DEG_TO_RAD;
            targetJ1Z = 0.0F;
            targetJ2X = -40.0F * Mth.DEG_TO_RAD;
            targetJ2Y = -sign * 30.0F * Mth.DEG_TO_RAD;
            targetJ2Z = 0.0F;
            targetJ3X = -20.0F * Mth.DEG_TO_RAD;
            targetJ3Y = -sign * 30.0F * Mth.DEG_TO_RAD;
            targetLvlX = (30.0F - layerOffset) * Mth.DEG_TO_RAD;
            targetLvlY = 0.0F;
            targetLvlZ = 0.0F;
            targetWristYaw = -sign * 20.0F * Mth.DEG_TO_RAD;
            spinAngularVel = 0.0F;
        } else if (!clawAim) {
            // R OFF: Curved outward from backpack when viewed from behind, ZERO rotation
            targetJ1X = baseJ1X;
            targetJ1Y = 0.0F;
            targetJ1Z = baseJ1Z;
            targetJ2X = baseJ2X;
            targetJ2Y = 0.0F;
            targetJ2Z = baseJ2Z;
            targetJ3X = baseJ3X;
            targetJ3Y = 0.0F;
            targetLvlX = baseLvlX;
            targetLvlY = baseLvlY;
            targetLvlZ = baseLvlZ;
            targetWristYaw = 0.0F;
            spinAngularVel = 0.0F;
        } else if (clawAbsorbing) {
            // R ON + Right-Click Hold:
            // Keep exact Y height (15.35) unchanged, flare left/right arms outward (+sign * 34 deg Y)
            // so both wrist hubs spread wide apart (X = +/-13.1), and turn ONLY the gripper joint inward
            // (+sign * 56 deg Y -> exact +/-90 deg inward facing) to form a spacious SQUARE ("□")!
            targetJ1X = -90.0F * Mth.DEG_TO_RAD;
            targetJ1Y = sign * 34.0F * Mth.DEG_TO_RAD;
            targetJ1Z = 0.0F;
            targetJ2X = -22.0F * Mth.DEG_TO_RAD;
            targetJ2Y = 0.0F;
            targetJ2Z = 0.0F;
            targetJ3X = 22.0F * Mth.DEG_TO_RAD;
            targetJ3Y = 0.0F;
            targetLvlX = 90.0F * Mth.DEG_TO_RAD;
            targetLvlY = 0.0F;
            targetLvlZ = 0.0F;
            targetWristYaw = -sign * 124.0F * Mth.DEG_TO_RAD;
            spinAngularVel = 0.0F;
        } else if (clawFiring) {
            float jitter = (float) Math.sin(elapsedSec * 55.0 + sign) * 0.016F;
            targetJ1X = baseJ1X - headPitchRad * 0.30F + jitter;
            targetJ1Y = yawTrackRad * 0.58F;
            targetJ1Z = baseJ1Z;
            targetJ2X = baseJ2X - headPitchRad * 0.35F;
            targetJ2Y = yawTrackRad * 0.24F;
            targetJ2Z = baseJ2Z;
            targetJ3X = baseJ3X - headPitchRad * 0.35F;
            targetJ3Y = yawTrackRad * 0.18F;
            targetLvlX = baseLvlX;
            targetLvlY = baseLvlY;
            targetLvlZ = baseLvlZ;
            targetWristYaw = 0.0F;
            spinAngularVel = 14.0F * -sign;
        } else if (clawCharging) {
            float chargeRatio = Mth.clamp(chargeTicks / (float) AstroFlightHandler.CLAW_CHARGE_REQUIRED_TICKS, 0.0F, 1.0F);
            targetJ1X = baseJ1X - headPitchRad * 0.30F;
            targetJ1Y = yawTrackRad * 0.58F;
            targetJ1Z = baseJ1Z;
            targetJ2X = baseJ2X - headPitchRad * 0.35F;
            targetJ2Y = yawTrackRad * 0.24F;
            targetJ2Z = baseJ2Z;
            targetJ3X = baseJ3X - headPitchRad * 0.35F;
            targetJ3Y = yawTrackRad * 0.18F;
            targetLvlX = baseLvlX;
            targetLvlY = baseLvlY;
            targetLvlZ = baseLvlZ;
            targetWristYaw = 0.0F;
            spinAngularVel = (3.5F + 24.0F * chargeRatio) * -sign;
        } else {
            // R ON (Active Aim Switch):
            // Curved outward above shoulders, tracks left/right & up/down gaze, rotates continuously
            float subtleBreath = (float) Math.sin(elapsedSec * 2.2 + sign) * 0.022F;
            targetJ1X = baseJ1X - headPitchRad * 0.30F + subtleBreath;
            targetJ1Y = yawTrackRad * 0.60F;
            targetJ1Z = baseJ1Z;
            targetJ2X = baseJ2X - headPitchRad * 0.35F - subtleBreath * 0.5F;
            targetJ2Y = yawTrackRad * 0.22F;
            targetJ2Z = baseJ2Z;
            targetJ3X = baseJ3X - headPitchRad * 0.35F;
            targetJ3Y = yawTrackRad * 0.18F;
            targetLvlX = baseLvlX;
            targetLvlY = baseLvlY;
            targetLvlZ = baseLvlZ;
            targetWristYaw = 0.0F;
            spinAngularVel = 1.75F * -sign;
        }

        if (!st.initialized) {
            st.j1X = targetJ1X;
            st.j1Y = targetJ1Y;
            st.j1Z = targetJ1Z;
            st.j2X = targetJ2X;
            st.j2Y = targetJ2Y;
            st.j2Z = targetJ2Z;
            st.j3X = targetJ3X;
            st.j3Y = targetJ3Y;
            st.lvlX = targetLvlX;
            st.lvlY = targetLvlY;
            st.lvlZ = targetLvlZ;
            st.wristYaw = targetWristYaw;
            st.initialized = true;
        } else {
            st.j1X = Mth.lerp(blend, st.j1X, targetJ1X);
            st.j1Y = Mth.lerp(blend, st.j1Y, targetJ1Y);
            st.j1Z = Mth.lerp(blend, st.j1Z, targetJ1Z);
            st.j2X = Mth.lerp(blend, st.j2X, targetJ2X);
            st.j2Y = Mth.lerp(blend, st.j2Y, targetJ2Y);
            st.j2Z = Mth.lerp(blend, st.j2Z, targetJ2Z);
            st.j3X = Mth.lerp(blend, st.j3X, targetJ3X);
            st.j3Y = Mth.lerp(blend, st.j3Y, targetJ3Y);
            st.lvlX = Mth.lerp(blend, st.lvlX, targetLvlX);
            st.lvlY = Mth.lerp(blend, st.lvlY, targetLvlY);
            st.lvlZ = Mth.lerp(blend, st.lvlZ, targetLvlZ);
            st.wristYaw = Mth.lerp(blend, st.wristYaw, targetWristYaw);
        }

        if (braceGuard) {
            float targetGuardRoll = sign * 35.0F * Mth.DEG_TO_RAD;
            float diff = Mth.wrapDegrees((targetGuardRoll - st.wristRoll) * Mth.RAD_TO_DEG) * Mth.DEG_TO_RAD;
            st.wristRoll += diff * blend;
        } else if (clawAbsorbing || groggy) {
            float diff = Mth.wrapDegrees((0.0F - st.wristRoll) * Mth.RAD_TO_DEG) * Mth.DEG_TO_RAD;
            st.wristRoll += diff * blend;
        } else if (Math.abs(spinAngularVel) > 0.001F) {
            st.wristRoll = (st.wristRoll + spinAngularVel * dt) % twoPi;
        }

        joint1.setRotX(st.j1X);
        joint1.setRotY(st.j1Y);
        joint1.setRotZ(st.j1Z);

        joint2.setRotX(st.j2X);
        joint2.setRotY(st.j2Y);
        joint2.setRotZ(st.j2Z);

        joint3.setRotX(st.j3X);
        joint3.setRotY(st.j3Y);

        wristLevel.setRotX(st.lvlX);
        wristLevel.setRotY(st.lvlY);
        wristLevel.setRotZ(st.lvlZ);

        wristRoll.setRotY(st.wristYaw);
        wristRoll.setRotZ(st.wristRoll);
    }
}
