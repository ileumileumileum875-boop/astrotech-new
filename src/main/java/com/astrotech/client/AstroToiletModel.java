package com.astrotech.client;

import com.astrotech.AstroTechMod;
import com.astrotech.entity.AstroToiletEntity;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import software.bernie.geckolib.core.animatable.model.CoreGeoBone;
import software.bernie.geckolib.core.animation.AnimationState;
import software.bernie.geckolib.model.GeoModel;

public class AstroToiletModel extends GeoModel<AstroToiletEntity> {
    @Override
    public ResourceLocation getModelResource(AstroToiletEntity animatable) {
        return new ResourceLocation(AstroTechMod.MODID, "geo/astro_toilet.geo.json");
    }

    @Override
    public ResourceLocation getTextureResource(AstroToiletEntity animatable) {
        return new ResourceLocation(AstroTechMod.MODID, "textures/entity/astro_toilet.png");
    }

    @Override
    public ResourceLocation getAnimationResource(AstroToiletEntity animatable) {
        return new ResourceLocation(AstroTechMod.MODID, "animations/astro_toilet.animation.json");
    }

    @Override
    public void setCustomAnimations(AstroToiletEntity entity, long instanceId, AnimationState<AstroToiletEntity> animationState) {
        super.setCustomAnimations(entity, instanceId, animationState);

        double elapsedSec = System.nanoTime() / 1_000_000_000.0;
        float twoPi = (float) (Math.PI * 2.0);
        boolean firing = entity.isFiringLaser();

        // Rotate horizontal anti-gravity ring and energy lines beneath the Astro Toilet
        CoreGeoBone outerRing = this.getAnimationProcessor().getBone("antigrav_ring_outer");
        if (outerRing != null) {
            float speed = firing ? 3.5F : 1.6F;
            outerRing.setRotY((float) ((elapsedSec * speed) % twoPi));
        }

        CoreGeoBone energyDisc = this.getAnimationProcessor().getBone("antigrav_energy_disc");
        if (energyDisc != null) {
            float speed = firing ? 8.5F : 4.2F;
            energyDisc.setRotY(-(float) ((elapsedSec * speed) % twoPi));
        }

        CoreGeoBone energyLines = this.getAnimationProcessor().getBone("antigrav_energy_lines");
        if (energyLines != null) {
            float speed = firing ? 11.0F : 5.5F;
            energyLines.setRotY((float) ((elapsedSec * speed) % twoPi));
        }

        // Dynamic flight banking & pitch lean based on velocity
        CoreGeoBone rootBody = this.getAnimationProcessor().getBone("astro_root");
        if (rootBody != null) {
            Vec3 vel = entity.getDeltaMovement();
            float bodyYawRad = entity.yBodyRot * Mth.DEG_TO_RAD;
            Vec3 forward = new Vec3(-Mth.sin(bodyYawRad), 0.0, Mth.cos(bodyYawRad));
            Vec3 right = new Vec3(-forward.z, 0.0, forward.x);

            float fwdSpeed = (float) vel.dot(forward);
            float sideSpeed = (float) vel.dot(right);

            float pitchLean = Mth.clamp(-fwdSpeed * 0.45F, -0.32F, 0.32F);
            float rollBank = Mth.clamp(-sideSpeed * 0.55F, -0.35F, 0.35F);
            rootBody.setRotX(pitchLean);
            rootBody.setRotZ(rollBank);
        }

        // Head look pitch
        CoreGeoBone headBone = this.getAnimationProcessor().getBone("head_turret");
        if (headBone != null) {
            float headPitchRad = -entity.getXRot() * Mth.DEG_TO_RAD;
            headBone.setRotX(Mth.clamp(headPitchRad, -0.45F, 0.45F));
        }
    }
}
