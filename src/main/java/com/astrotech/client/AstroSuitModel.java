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

    private static class ArmAnimState {
        float mountX, mountY, mountZ;
        float boomX, boomY;
        float elbowX, elbowY;
        float forearmX;
        float gimbalX, gimbalY, gimbalZ;
        float wristRoll;
        float jawOpen;
        float jawTipAngle;
        float sideProngAngle;
        long lastNano = 0L;
        boolean initialized = false;
    }

    private static final Map<UUID, ArmAnimState> RIGHT_ARM_STATES = new HashMap<>();
    private static final Map<UUID, ArmAnimState> LEFT_ARM_STATES = new HashMap<>();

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
        boolean overheated = false;
        float energyRatio = 1.0F;
        boolean clawAim = false;
        boolean clawCharging = false;
        int chargeTicks = 0;
        boolean clawFiring = false;
        boolean clawAbsorbing = false;
        float headPitchRad = 0.0F;
        UUID playerUuid = new UUID(0L, 0L);

        if (entity instanceof Player player) {
            playerUuid = player.getUUID();
            var data = player.getPersistentData();
            accelMode = data.getBoolean("astrotech_boost");
            overheated = AstroFlightHandler.isCoreOverheated(player);
            energyRatio = AstroFlightHandler.getCoreEnergy(player) / AstroFlightHandler.CORE_MAX_ENERGY;
            clawAim = data.getBoolean("astrotech_claw_aim");
            clawCharging = clawAim && data.getBoolean("astrotech_claw_charging");
            chargeTicks = data.getInt("astrotech_claw_charge_ticks");
            clawFiring = clawAim && data.getBoolean("astrotech_claw_firing");
            clawAbsorbing = clawAim && data.getBoolean("astrotech_claw_absorbing");
            headPitchRad = Mth.clamp(player.getXRot(), -75.0F, 75.0F) * Mth.DEG_TO_RAD;
        }

        long nowNano = System.nanoTime();
        double elapsedSec = nowNano / 1_000_000_000.0;
        float twoPi = (float) (Math.PI * 2.0);

        CoreGeoBone frontCore = this.getAnimationProcessor().getBone("front_core_spinner");
        if (frontCore != null) {
            float speed;
            if (overheated) {
                speed = 0.45F;
            } else if (accelMode) {
                speed = 4.5F + 5.5F * energyRatio;
            } else {
                speed = 1.1F + 1.9F * energyRatio;
            }
            frontCore.setRotZ((float) ((elapsedSec * speed) % twoPi));
        }

        CoreGeoBone backEnergy = this.getAnimationProcessor().getBone("back_orange_energy");
        if (backEnergy != null) {
            float speed = overheated ? 1.1F : (accelMode ? 8.0F : 2.2F);
            backEnergy.setRotZ(-(float) ((elapsedSec * speed) % twoPi));
        }

        CoreGeoBone backLines = this.getAnimationProcessor().getBone("back_energy_lines");
        if (backLines != null) {
            float speed = overheated ? 1.4F : (accelMode ? 11.5F : 3.2F);
            backLines.setRotZ((float) ((elapsedSec * speed) % twoPi));
        }

        ArmAnimState rightState = RIGHT_ARM_STATES.computeIfAbsent(playerUuid, k -> new ArmAnimState());
        ArmAnimState leftState = LEFT_ARM_STATES.computeIfAbsent(playerUuid, k -> new ArmAnimState());

        animateTallBackpackDetainerArm("right", -1, rightState, nowNano, elapsedSec, twoPi,
                clawAim, clawCharging, chargeTicks, clawFiring, clawAbsorbing, headPitchRad);
        animateTallBackpackDetainerArm("left", 1, leftState, nowNano, elapsedSec, twoPi,
                clawAim, clawCharging, chargeTicks, clawFiring, clawAbsorbing, headPitchRad);
    }

    private void animateTallBackpackDetainerArm(String side, int sign, ArmAnimState st,
                                                long nowNano, double elapsedSec, float twoPi,
                                                boolean clawAim, boolean clawCharging, int chargeTicks,
                                                boolean clawFiring, boolean clawAbsorbing, float headPitchRad) {
        CoreGeoBone mount = this.getAnimationProcessor().getBone(side + "_detainer_mount");
        CoreGeoBone boom = this.getAnimationProcessor().getBone(side + "_detainer_boom");
        CoreGeoBone elbow = this.getAnimationProcessor().getBone(side + "_detainer_elbow");
        CoreGeoBone forearm = this.getAnimationProcessor().getBone(side + "_detainer_forearm");
        CoreGeoBone wristGimbal = this.getAnimationProcessor().getBone(side + "_detainer_wrist_gimbal");
        CoreGeoBone wrist = this.getAnimationProcessor().getBone(side + "_detainer_wrist");
        CoreGeoBone jawTop = this.getAnimationProcessor().getBone(side + "_detainer_jaw_top");
        CoreGeoBone jawTopTip = this.getAnimationProcessor().getBone(side + "_detainer_jaw_top_tip");
        CoreGeoBone jawBottom = this.getAnimationProcessor().getBone(side + "_detainer_jaw_bottom");
        CoreGeoBone jawBottomTip = this.getAnimationProcessor().getBone(side + "_detainer_jaw_bottom_tip");
        CoreGeoBone jawSide = this.getAnimationProcessor().getBone(side + "_detainer_jaw_side");

        if (mount == null || wrist == null) return;

        float dt = st.initialized ? Mth.clamp((nowNano - st.lastNano) / 1_000_000_000.0F, 0.001F, 0.08F) : 0.05F;
        st.lastNano = nowNano;
        // Smooth organic damping so lowering down beside the body and rising back up is fluid
        float blend = 1.0F - (float) Math.exp(-8.5F * dt);

        float targetMountX, targetMountY, targetMountZ;
        float targetBoomX, targetBoomY;
        float targetElbowX, targetElbowY;
        float targetForearmX;
        float targetGimbalX, targetGimbalY, targetGimbalZ;
        float spinAngularVel;
        float targetJawOpen;
        float targetJawTip;
        float targetSideProng;

        if (!clawAim) {
            // R OFF: Mounted on back backpack, rising vertically above head with the 2 grippers
            // pointing straight forward (exact silhouette from concept drawing), ZERO rotation!
            targetMountX = 0.0F;
            targetMountY = 0.0F;
            targetMountZ = 0.0F;
            targetBoomX = 0.0F;
            targetBoomY = 0.0F;
            targetElbowX = 0.0F;
            targetElbowY = 0.0F;
            targetForearmX = 0.0F;
            targetGimbalX = 0.0F;
            targetGimbalY = 0.0F;
            targetGimbalZ = 0.0F;
            spinAngularVel = 0.0F; // No rotation when R is OFF
            targetJawOpen = 0.0F;
            targetJawTip = 0.0F;
            targetSideProng = -sign * 0.35F;
        } else if (clawAbsorbing) {
            // R ON + Right-Click Hold:
            // Smoothly lowers down from above the head to BESIDE THE BODY ("부드럽게 몸 옆까지 내려와서")
            // while keeping wide spacing between the two arms and bending both "ㄷ" grippers
            // 90 degrees sideways ("⊏" + "⊐") to form a square ("정사각형 모양")!
            targetMountX = -0.34F - headPitchRad * 0.25F;
            targetMountY = 0.0F;
            targetMountZ = sign * 0.14F; // Flair slightly outward so arms clear shoulders cleanly as they lower
            targetBoomX = -0.36F;
            targetBoomY = 0.0F;
            targetElbowX = 0.42F;
            targetElbowY = 0.0F;
            targetForearmX = 0.28F;
            targetGimbalX = -headPitchRad * 0.35F;
            targetGimbalY = -sign * ((float) (Math.PI * 0.5)); // +/-90 deg sideways turn -> Square ("□") shape!
            targetGimbalZ = -sign * 0.14F; // Counter-tilt so the square stays upright and level
            spinAngularVel = 0.0F;
            targetJawOpen = 0.0F;
            targetJawTip = 0.0F;
            targetSideProng = -sign * 0.50F;
        } else if (clawFiring) {
            // R ON + Firing continuous laser beam until Left-Click release
            float jitter = (float) Math.sin(elapsedSec * 55.0 + sign) * 0.020F;
            targetMountX = -headPitchRad * 0.35F + jitter;
            targetMountY = -sign * 0.05F;
            targetMountZ = 0.0F;
            targetBoomX = -0.06F;
            targetBoomY = 0.0F;
            targetElbowX = 0.06F;
            targetElbowY = 0.0F;
            targetForearmX = 0.0F;
            targetGimbalX = -headPitchRad * 0.65F;
            targetGimbalY = sign * 0.06F;
            targetGimbalZ = 0.0F;
            spinAngularVel = 13.5F * -sign;
            targetJawOpen = 0.22F;
            targetJawTip = -0.14F;
            targetSideProng = -sign * 0.42F;
        } else if (clawCharging) {
            // R ON + Left-Click 2.0s Charging: arms track look direction & spin wrists rapidly
            float chargeRatio = Mth.clamp(chargeTicks / (float) AstroFlightHandler.CLAW_CHARGE_REQUIRED_TICKS, 0.0F, 1.0F);
            targetMountX = -headPitchRad * 0.35F;
            targetMountY = -sign * 0.06F;
            targetMountZ = 0.0F;
            targetBoomX = -0.08F;
            targetBoomY = 0.0F;
            targetElbowX = 0.08F;
            targetElbowY = 0.0F;
            targetForearmX = 0.0F;
            targetGimbalX = -headPitchRad * 0.65F;
            targetGimbalY = sign * 0.08F;
            targetGimbalZ = 0.0F;
            spinAngularVel = (3.5F + 24.0F * chargeRatio) * -sign;
            targetJawOpen = 0.12F + 0.18F * chargeRatio;
            targetJawTip = -0.08F - 0.10F * chargeRatio;
            targetSideProng = -sign * 0.40F;
        } else {
            // R ON (Active Aim Switch):
            // High above head/shoulders, tracks player's look direction ("내가 보는 방향 따라보면서")
            // and rotates continuously ("회전하게")!
            float subtleBreath = (float) Math.sin(elapsedSec * 2.2 + sign) * 0.03F;
            targetMountX = -headPitchRad * 0.35F + subtleBreath;
            targetMountY = -sign * 0.04F;
            targetMountZ = 0.0F;
            targetBoomX = -0.05F - subtleBreath * 0.5F;
            targetBoomY = 0.0F;
            targetElbowX = 0.05F + subtleBreath * 0.5F;
            targetElbowY = 0.0F;
            targetForearmX = 0.0F;
            targetGimbalX = -headPitchRad * 0.65F;
            targetGimbalY = sign * 0.04F;
            targetGimbalZ = 0.0F;
            spinAngularVel = 1.65F * -sign;
            targetJawOpen = 0.06F;
            targetJawTip = -0.04F;
            targetSideProng = -sign * 0.36F;
        }

        if (!st.initialized) {
            st.mountX = targetMountX;
            st.mountY = targetMountY;
            st.mountZ = targetMountZ;
            st.boomX = targetBoomX;
            st.boomY = targetBoomY;
            st.elbowX = targetElbowX;
            st.elbowY = targetElbowY;
            st.forearmX = targetForearmX;
            st.gimbalX = targetGimbalX;
            st.gimbalY = targetGimbalY;
            st.gimbalZ = targetGimbalZ;
            st.jawOpen = targetJawOpen;
            st.jawTipAngle = targetJawTip;
            st.sideProngAngle = targetSideProng;
            st.initialized = true;
        } else {
            st.mountX = Mth.lerp(blend, st.mountX, targetMountX);
            st.mountY = Mth.lerp(blend, st.mountY, targetMountY);
            st.mountZ = Mth.lerp(blend, st.mountZ, targetMountZ);
            st.boomX = Mth.lerp(blend, st.boomX, targetBoomX);
            st.boomY = Mth.lerp(blend, st.boomY, targetBoomY);
            st.elbowX = Mth.lerp(blend, st.elbowX, targetElbowX);
            st.elbowY = Mth.lerp(blend, st.elbowY, targetElbowY);
            st.forearmX = Mth.lerp(blend, st.forearmX, targetForearmX);
            st.gimbalX = Mth.lerp(blend, st.gimbalX, targetGimbalX);
            st.gimbalY = Mth.lerp(blend, st.gimbalY, targetGimbalY);
            st.gimbalZ = Mth.lerp(blend, st.gimbalZ, targetGimbalZ);
            st.jawOpen = Mth.lerp(blend, st.jawOpen, targetJawOpen);
            st.jawTipAngle = Mth.lerp(blend, st.jawTipAngle, targetJawTip);
            st.sideProngAngle = Mth.lerp(blend, st.sideProngAngle, targetSideProng);
        }

        if (clawAbsorbing) {
            float diff = Mth.wrapDegrees((0.0F - st.wristRoll) * Mth.RAD_TO_DEG) * Mth.DEG_TO_RAD;
            st.wristRoll += diff * blend;
        } else if (Math.abs(spinAngularVel) > 0.001F) {
            st.wristRoll = (st.wristRoll + spinAngularVel * dt) % twoPi;
        }

        mount.setRotX(st.mountX);
        mount.setRotY(st.mountY);
        mount.setRotZ(st.mountZ);
        if (boom != null) {
            boom.setRotX(st.boomX);
            boom.setRotY(st.boomY);
        }
        if (elbow != null) {
            elbow.setRotX(st.elbowX);
            elbow.setRotY(st.elbowY);
        }
        if (forearm != null) {
            forearm.setRotX(st.forearmX);
        }
        if (wristGimbal != null) {
            wristGimbal.setRotX(st.gimbalX);
            wristGimbal.setRotY(st.gimbalY);
            wristGimbal.setRotZ(st.gimbalZ);
        }
        wrist.setRotZ(st.wristRoll);

        if (jawTop != null) jawTop.setRotX(st.jawOpen);
        if (jawTopTip != null) jawTopTip.setRotX(st.jawTipAngle);
        if (jawBottom != null) jawBottom.setRotX(-st.jawOpen);
        if (jawBottomTip != null) jawBottomTip.setRotX(-st.jawTipAngle);
        if (jawSide != null) jawSide.setRotY(st.sideProngAngle);
    }
}
