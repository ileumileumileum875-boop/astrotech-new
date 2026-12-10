package com.astrotech.client;

import com.astrotech.AstroTechMod;
import com.astrotech.entity.AstroDetainerClawVehicleEntity;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import software.bernie.geckolib.core.animatable.model.CoreGeoBone;
import software.bernie.geckolib.core.animation.AnimationState;
import software.bernie.geckolib.model.GeoModel;

import java.util.HashMap;
import java.util.Map;

public class AstroDetainerClawModel extends GeoModel<AstroDetainerClawVehicleEntity> {

    private static class ClawAnimState {
        float pitchRad;
        float yawOffsetRad;
        float jawAngleRad;
        float wristRollRad;
        long lastNano;
        boolean init;
    }

    private static final Map<Integer, ClawAnimState> STATES = new HashMap<>();

    @Override
    public ResourceLocation getModelResource(AstroDetainerClawVehicleEntity animatable) {
        return new ResourceLocation(AstroTechMod.MODID, "geo/astro_detainer_claw.geo.json");
    }

    @Override
    public ResourceLocation getTextureResource(AstroDetainerClawVehicleEntity animatable) {
        return new ResourceLocation(AstroTechMod.MODID, "textures/entity/astro_detainer_claw.png");
    }

    @Override
    public ResourceLocation getAnimationResource(AstroDetainerClawVehicleEntity animatable) {
        return new ResourceLocation(AstroTechMod.MODID, "animations/astro_detainer_claw.animation.json");
    }

    @Override
    public void setCustomAnimations(AstroDetainerClawVehicleEntity entity, long instanceId, AnimationState<AstroDetainerClawVehicleEntity> animationState) {
        super.setCustomAnimations(entity, instanceId, animationState);

        long nowNano = System.nanoTime();
        double elapsedSec = nowNano / 1_000_000_000.0;
        float twoPi = (float) (Math.PI * 2.0);

        boolean boost = entity.isBoostActive();
        boolean clawAim = entity.isClawAim();
        boolean charging = entity.isClawCharging();
        boolean firing = entity.isClawFiring();
        boolean absorbing = entity.isClawAbsorbing();
        boolean groggy = entity.isGroggy();
        boolean hasGrabbed = entity.getGrabbedEntityId() != -1;

        ClawAnimState st = STATES.computeIfAbsent(entity.getId(), id -> new ClawAnimState());
        float dt = st.init ? Mth.clamp((nowNano - st.lastNano) / 1_000_000_000.0F, 0.001F, 0.08F) : 0.05F;
        st.lastNano = nowNano;
        float blend = 1.0F - (float) Math.exp(-12.0F * dt);

        // 1. Base Anti-Gravity Turbine Ring Rotation
        CoreGeoBone outerRing = this.getAnimationProcessor().getBone("antigrav_ring_outer");
        if (outerRing != null) {
            float speed = boost ? 4.2F : (firing ? 2.8F : 1.2F);
            outerRing.setRotY((float) ((elapsedSec * speed) % twoPi));
        }
        CoreGeoBone energyDisc = this.getAnimationProcessor().getBone("antigrav_energy_disc");
        if (energyDisc != null) {
            float speed = boost ? 9.5F : (firing ? 7.0F : 3.4F);
            energyDisc.setRotY(-(float) ((elapsedSec * speed) % twoPi));
        }
        CoreGeoBone energyLines = this.getAnimationProcessor().getBone("antigrav_energy_lines");
        if (energyLines != null) {
            float speed = boost ? 12.0F : (firing ? 9.0F : 4.6F);
            energyLines.setRotY((float) ((elapsedSec * speed) % twoPi));
        }

        // 2. Dynamic Flight Banking & Lean on Root
        CoreGeoBone root = this.getAnimationProcessor().getBone("claw_root");
        if (root != null) {
            Vec3 vel = entity.getDeltaMovement();
            float yawRad = entity.getYRot() * Mth.DEG_TO_RAD;
            Vec3 fwd = new Vec3(-Mth.sin(yawRad), 0.0, Mth.cos(yawRad));
            Vec3 right = new Vec3(-fwd.z, 0.0, fwd.x);
            float fwdSpd = (float) vel.dot(fwd);
            float sideSpd = (float) vel.dot(right);
            root.setRotX(Mth.clamp(-fwdSpd * 0.14F, -0.22F, 0.22F));
            root.setRotZ(Mth.clamp(-sideSpd * 0.20F, -0.26F, 0.26F));
        }

        // 3. Articulated Arm Pitch/Yaw Tracking & 3-Jaw Pincer Articulation
        float targetPitch = groggy ? (35.0F * Mth.DEG_TO_RAD) : (entity.getPilotPitch() * Mth.DEG_TO_RAD);
        float yawTurnRate = Mth.wrapDegrees(entity.getYRot() - entity.yRotO) * Mth.DEG_TO_RAD;
        float targetYawOff = Mth.clamp(-yawTurnRate * 0.55F, -0.32F, 0.32F);

        // Jaw hinge angle: positive = opens wide, negative = clamps shut!
        float targetJawDeg;
        if (groggy) {
            targetJawDeg = 18.0F;
        } else if (hasGrabbed) {
            targetJawDeg = -24.0F;
        } else if (absorbing) {
            targetJawDeg = 32.0F;
        } else if (firing) {
            targetJawDeg = -8.0F + (float) Math.sin(elapsedSec * 45.0) * 3.0F;
        } else if (charging) {
            targetJawDeg = -12.0F;
        } else if (clawAim) {
            targetJawDeg = 10.0F + (float) Math.sin(elapsedSec * 3.0) * 4.0F;
        } else {
            targetJawDeg = 4.0F + (float) Math.sin(elapsedSec * 2.0) * 2.5F;
        }
        float targetJawRad = targetJawDeg * Mth.DEG_TO_RAD;

        float spinVel;
        if (groggy || absorbing || hasGrabbed) {
            spinVel = 0.0F;
        } else if (firing) {
            spinVel = 15.0F;
        } else if (charging) {
            spinVel = 9.5F;
        } else if (clawAim) {
            spinVel = 2.2F;
        } else {
            spinVel = 0.0F;
        }

        if (!st.init) {
            st.pitchRad = targetPitch;
            st.yawOffsetRad = targetYawOff;
            st.jawAngleRad = targetJawRad;
            st.init = true;
        } else {
            st.pitchRad = Mth.lerp(blend, st.pitchRad, targetPitch);
            st.yawOffsetRad = Mth.lerp(blend, st.yawOffsetRad, targetYawOff);
            st.jawAngleRad = Mth.lerp(blend, st.jawAngleRad, targetJawRad);
        }

        if (Math.abs(spinVel) > 0.001F) {
            st.wristRollRad = (st.wristRollRad + spinVel * dt) % twoPi;
        } else if (hasGrabbed || absorbing) {
            float diff = Mth.wrapDegrees((0.0F - st.wristRollRad) * Mth.RAD_TO_DEG) * Mth.DEG_TO_RAD;
            st.wristRollRad += diff * blend;
        }

        CoreGeoBone turret = this.getAnimationProcessor().getBone("arm_base_turret");
        CoreGeoBone lowerBoom = this.getAnimationProcessor().getBone("arm_boom_lower");
        CoreGeoBone elbow = this.getAnimationProcessor().getBone("arm_elbow_joint");
        CoreGeoBone wristLevel = this.getAnimationProcessor().getBone("wrist_level_joint");
        CoreGeoBone wristRoll = this.getAnimationProcessor().getBone("wrist_roll_hub");

        if (turret != null) {
            turret.setRotY(st.yawOffsetRad);
        }
        if (lowerBoom != null) {
            lowerBoom.setRotX(-st.pitchRad * 0.35F);
        }
        if (elbow != null) {
            elbow.setRotX(-st.pitchRad * 0.35F);
        }
        if (wristLevel != null) {
            wristLevel.setRotX(-st.pitchRad * 0.30F);
        }
        if (wristRoll != null) {
            wristRoll.setRotZ(st.wristRollRad);
        }

        for (String jawName : new String[]{"claw_jaw_top", "claw_jaw_left", "claw_jaw_right"}) {
            CoreGeoBone jaw = this.getAnimationProcessor().getBone(jawName);
            if (jaw != null) {
                jaw.setRotX(st.jawAngleRad);
            }
        }
    }
}
