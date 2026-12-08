package com.astrotech.client;

import com.astrotech.AstroTechMod;
import com.astrotech.entity.AstroDestructorEntity;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import software.bernie.geckolib.core.animatable.model.CoreGeoBone;
import software.bernie.geckolib.core.animation.AnimationState;
import software.bernie.geckolib.model.GeoModel;

public class AstroDestructorModel extends GeoModel<AstroDestructorEntity> {
    @Override
    public ResourceLocation getModelResource(AstroDestructorEntity animatable) {
        return new ResourceLocation(AstroTechMod.MODID, "geo/astro_destructor.geo.json");
    }

    @Override
    public ResourceLocation getTextureResource(AstroDestructorEntity animatable) {
        return new ResourceLocation(AstroTechMod.MODID, "textures/entity/astro_destructor.png");
    }

    @Override
    public ResourceLocation getAnimationResource(AstroDestructorEntity animatable) {
        return new ResourceLocation(AstroTechMod.MODID, "animations/astro_destructor.animation.json");
    }

    @Override
    public void setCustomAnimations(AstroDestructorEntity entity, long instanceId, AnimationState<AstroDestructorEntity> animationState) {
        super.setCustomAnimations(entity, instanceId, animationState);

        double elapsedSec = System.nanoTime() / 1_000_000_000.0;
        float twoPi = (float) (Math.PI * 2.0);
        boolean activeCombat = entity.isBeamActive() || entity.isCharging();

        CoreGeoBone outerRing = this.getAnimationProcessor().getBone("antigrav_ring_outer");
        if (outerRing != null) {
            float speed = activeCombat ? 4.2F : 1.8F;
            outerRing.setRotY((float) ((elapsedSec * speed) % twoPi));
        }

        CoreGeoBone energyDisc = this.getAnimationProcessor().getBone("antigrav_energy_disc");
        if (energyDisc != null) {
            float speed = activeCombat ? 10.0F : 4.8F;
            energyDisc.setRotY(-(float) ((elapsedSec * speed) % twoPi));
        }

        CoreGeoBone energyLines = this.getAnimationProcessor().getBone("antigrav_energy_lines");
        if (energyLines != null) {
            float speed = activeCombat ? 13.0F : 6.2F;
            energyLines.setRotY((float) ((elapsedSec * speed) % twoPi));
        }

        // Front chest/prow spinning Astro core
        CoreGeoBone frontCore = this.getAnimationProcessor().getBone("front_core_spinner");
        if (frontCore != null) {
            float speed = activeCombat ? 11.0F : 4.0F;
            frontCore.setRotZ((float) ((elapsedSec * speed) % twoPi));
        }

        // Destructor X-Wing / Delta interceptor wings flare out during continuous beam attack
        float targetWingFlare = activeCombat ? 0.22F : 0.0F;
        CoreGeoBone leftUpperWing = this.getAnimationProcessor().getBone("left_wing_upper");
        CoreGeoBone rightUpperWing = this.getAnimationProcessor().getBone("right_wing_upper");
        CoreGeoBone leftLowerWing = this.getAnimationProcessor().getBone("left_wing_lower");
        CoreGeoBone rightLowerWing = this.getAnimationProcessor().getBone("right_wing_lower");

        if (leftUpperWing != null) leftUpperWing.setRotZ(-0.26F - targetWingFlare);
        if (rightUpperWing != null) rightUpperWing.setRotZ(0.26F + targetWingFlare);
        if (leftLowerWing != null) leftLowerWing.setRotZ(0.24F + targetWingFlare);
        if (rightLowerWing != null) rightLowerWing.setRotZ(-0.24F - targetWingFlare);

        CoreGeoBone rootBody = this.getAnimationProcessor().getBone("destructor_root");
        if (rootBody != null) {
            Vec3 vel = entity.getDeltaMovement();
            float bodyYawRad = entity.yBodyRot * Mth.DEG_TO_RAD;
            Vec3 forward = new Vec3(-Mth.sin(bodyYawRad), 0.0, Mth.cos(bodyYawRad));
            Vec3 right = new Vec3(-forward.z, 0.0, forward.x);

            float fwdSpeed = (float) vel.dot(forward);
            float sideSpeed = (float) vel.dot(right);

            rootBody.setRotX(Mth.clamp(-fwdSpeed * 0.42F, -0.32F, 0.32F));
            rootBody.setRotZ(Mth.clamp(-sideSpeed * 0.50F, -0.35F, 0.35F));
        }

        CoreGeoBone headBone = this.getAnimationProcessor().getBone("head_turret");
        if (headBone != null) {
            float headPitchRad = -entity.getXRot() * Mth.DEG_TO_RAD;
            headBone.setRotX(Mth.clamp(headPitchRad, -0.45F, 0.45F));
        }
    }
}
