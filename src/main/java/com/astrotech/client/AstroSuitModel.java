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

    private static class Arm3JointState {
        float j1X, j1Y, j1Z;
        float j2X, j2Y;
        float j3X, j3Y, j3Roll;
        long lastNano = 0L;
        boolean initialized = false;
    }

    private static final Map<UUID, Arm3JointState> RIGHT_ARM_STATES = new HashMap<>();
    private static final Map<UUID, Arm3JointState> LEFT_ARM_STATES = new HashMap<>();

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

        Arm3JointState rightState = RIGHT_ARM_STATES.computeIfAbsent(playerUuid, k -> new Arm3JointState());
        Arm3JointState leftState = LEFT_ARM_STATES.computeIfAbsent(playerUuid, k -> new Arm3JointState());

        animate3JointDetainerArm("right", -1, rightState, nowNano, elapsedSec, twoPi,
                clawAim, clawCharging, chargeTicks, clawFiring, clawAbsorbing, headPitchRad);
        animate3JointDetainerArm("left", 1, leftState, nowNano, elapsedSec, twoPi,
                clawAim, clawCharging, chargeTicks, clawFiring, clawAbsorbing, headPitchRad);
    }

    private void animate3JointDetainerArm(String side, int sign, Arm3JointState st,
                                          long nowNano, double elapsedSec, float twoPi,
                                          boolean clawAim, boolean clawCharging, int chargeTicks,
                                          boolean clawFiring, boolean clawAbsorbing, float headPitchRad) {
        CoreGeoBone joint1 = this.getAnimationProcessor().getBone(side + "_detainer_joint1");
        CoreGeoBone joint2 = this.getAnimationProcessor().getBone(side + "_detainer_joint2");
        CoreGeoBone joint3 = this.getAnimationProcessor().getBone(side + "_detainer_joint3");

        if (joint1 == null || joint2 == null || joint3 == null) return;

        float dt = st.initialized ? Mth.clamp((nowNano - st.lastNano) / 1_000_000_000.0F, 0.001F, 0.08F) : 0.05F;
        st.lastNano = nowNano;
        float blend = 1.0F - (float) Math.exp(-9.5F * dt);

        float targetJ1X, targetJ1Y, targetJ1Z;
        float targetJ2X, targetJ2Y;
        float targetJ3X, targetJ3Y;
        float spinAngularVel;

        if (!clawAim) {
            // R OFF: Mounted vertically on top of the enlarged backpack, grippers facing straight forward,
            // strictly NO rotation!
            targetJ1X = 0.0F;
            targetJ1Y = 0.0F;
            targetJ1Z = 0.0F;
            targetJ2X = 0.0F;
            targetJ2Y = 0.0F;
            targetJ3X = 0.0F;
            targetJ3Y = 0.0F;
            spinAngularVel = 0.0F;
        } else if (clawAbsorbing) {
            // R ON + Right-Click Hold:
            // Smoothly lowers Joint 1 + Joint 2 down beside the player's body with spacing between the arms,
            // and turns Joint 3 ("ㄷ" gripper) +/-90 degrees sideways ("⊏" + "⊐") to form a Square ("□")!
            targetJ1X = -0.62F - headPitchRad * 0.25F;
            targetJ1Y = 0.0F;
            targetJ1Z = sign * 0.14F;
            targetJ2X = 0.42F;
            targetJ2Y = 0.0F;
            targetJ3X = 0.0F;
            targetJ3Y = -sign * ((float) (Math.PI * 0.5)); // +/-90 deg sideways -> Square ("□") shape!
            spinAngularVel = 0.0F;
        } else if (clawFiring) {
            // R ON + Firing twin continuous laser beams until Left-Click release
            float jitter = (float) Math.sin(elapsedSec * 55.0 + sign) * 0.018F;
            targetJ1X = -headPitchRad * 0.30F + jitter;
            targetJ1Y = -sign * 0.04F;
            targetJ1Z = 0.0F;
            targetJ2X = -headPitchRad * 0.35F;
            targetJ2Y = 0.0F;
            targetJ3X = -headPitchRad * 0.35F;
            targetJ3Y = sign * 0.04F;
            spinAngularVel = 14.0F * -sign;
        } else if (clawCharging) {
            // R ON + Left-Click 2.0s Charging: arms track look direction & spin wrists rapidly
            float chargeRatio = Mth.clamp(chargeTicks / (float) AstroFlightHandler.CLAW_CHARGE_REQUIRED_TICKS, 0.0F, 1.0F);
            targetJ1X = -headPitchRad * 0.30F;
            targetJ1Y = -sign * 0.05F;
            targetJ1Z = 0.0F;
            targetJ2X = -headPitchRad * 0.35F;
            targetJ2Y = 0.0F;
            targetJ3X = -headPitchRad * 0.35F;
            targetJ3Y = sign * 0.05F;
            spinAngularVel = (3.5F + 24.0F * chargeRatio) * -sign;
        } else {
            // R ON (Active Aim Switch):
            // Tracks player's look direction across all 3 joints and rotates continuously!
            float subtleBreath = (float) Math.sin(elapsedSec * 2.2 + sign) * 0.025F;
            targetJ1X = -headPitchRad * 0.30F + subtleBreath;
            targetJ1Y = -sign * 0.03F;
            targetJ1Z = 0.0F;
            targetJ2X = -headPitchRad * 0.35F - subtleBreath * 0.5F;
            targetJ2Y = 0.0F;
            targetJ3X = -headPitchRad * 0.35F;
            targetJ3Y = sign * 0.03F;
            spinAngularVel = 1.75F * -sign;
        }

        if (!st.initialized) {
            st.j1X = targetJ1X;
            st.j1Y = targetJ1Y;
            st.j1Z = targetJ1Z;
            st.j2X = targetJ2X;
            st.j2Y = targetJ2Y;
            st.j3X = targetJ3X;
            st.j3Y = targetJ3Y;
            st.initialized = true;
        } else {
            st.j1X = Mth.lerp(blend, st.j1X, targetJ1X);
            st.j1Y = Mth.lerp(blend, st.j1Y, targetJ1Y);
            st.j1Z = Mth.lerp(blend, st.j1Z, targetJ1Z);
            st.j2X = Mth.lerp(blend, st.j2X, targetJ2X);
            st.j2Y = Mth.lerp(blend, st.j2Y, targetJ2Y);
            st.j3X = Mth.lerp(blend, st.j3X, targetJ3X);
            st.j3Y = Mth.lerp(blend, st.j3Y, targetJ3Y);
        }

        if (clawAbsorbing) {
            float diff = Mth.wrapDegrees((0.0F - st.j3Roll) * Mth.RAD_TO_DEG) * Mth.DEG_TO_RAD;
            st.j3Roll += diff * blend;
        } else if (Math.abs(spinAngularVel) > 0.001F) {
            st.j3Roll = (st.j3Roll + spinAngularVel * dt) % twoPi;
        }

        joint1.setRotX(st.j1X);
        joint1.setRotY(st.j1Y);
        joint1.setRotZ(st.j1Z);

        joint2.setRotX(st.j2X);
        joint2.setRotY(st.j2Y);

        joint3.setRotX(st.j3X);
        joint3.setRotY(st.j3Y);
        joint3.setRotZ(st.j3Roll);
    }
}
