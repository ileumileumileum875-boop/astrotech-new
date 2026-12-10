package com.astrotech.client;

import com.astrotech.AstroTechMod;
import com.astrotech.entity.AstroDetainerClawVehicleEntity;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import software.bernie.geckolib.core.animatable.model.CoreGeoBone;
import software.bernie.geckolib.core.animation.AnimationState;
import software.bernie.geckolib.model.GeoModel;

public class AstroDetainerClawModel extends GeoModel<AstroDetainerClawVehicleEntity> {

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

        double elapsedSec = System.nanoTime() / 1_000_000_000.0;

        // Subtle, independent hydraulic breathing on each of the 3 mechanical arms
        // so all 3 arms hold their iconic reference silhouette while demonstrating independent joint articulation!
        CoreGeoBone topLower = this.getAnimationProcessor().getBone("top_arm_lower");
        CoreGeoBone topForearm = this.getAnimationProcessor().getBone("top_arm_forearm");
        CoreGeoBone topClaw = this.getAnimationProcessor().getBone("top_arm_claw_head");
        if (topLower != null) {
            topLower.setRotX((float) Math.sin(elapsedSec * 1.6) * 0.035F);
        }
        if (topForearm != null) {
            topForearm.setRotX((float) Math.cos(elapsedSec * 1.6) * 0.035F);
        }
        if (topClaw != null) {
            topClaw.setRotY((float) Math.sin(elapsedSec * 1.2) * 0.05F);
        }

        CoreGeoBone leftUpper = this.getAnimationProcessor().getBone("left_arm_upper");
        CoreGeoBone leftJawU = this.getAnimationProcessor().getBone("left_claw_jaw_upper");
        CoreGeoBone leftJawL = this.getAnimationProcessor().getBone("left_claw_jaw_lower");
        if (leftUpper != null) {
            leftUpper.setRotZ((float) Math.sin(elapsedSec * 1.8 + 0.8) * 0.04F);
        }
        if (leftJawU != null) {
            leftJawU.setRotZ((float) Math.sin(elapsedSec * 2.2) * 0.06F);
        }
        if (leftJawL != null) {
            leftJawL.setRotZ(-(float) Math.sin(elapsedSec * 2.2) * 0.06F);
        }

        CoreGeoBone rightUpper = this.getAnimationProcessor().getBone("right_arm_upper");
        CoreGeoBone rightJawU = this.getAnimationProcessor().getBone("right_claw_jaw_upper");
        CoreGeoBone rightJawL = this.getAnimationProcessor().getBone("right_claw_jaw_lower");
        if (rightUpper != null) {
            rightUpper.setRotZ((float) Math.cos(elapsedSec * 1.8 + 1.6) * 0.04F);
        }
        if (rightJawU != null) {
            rightJawU.setRotZ((float) Math.cos(elapsedSec * 2.2) * 0.06F);
        }
        if (rightJawL != null) {
            rightJawL.setRotZ(-(float) Math.cos(elapsedSec * 2.2) * 0.06F);
        }
    }
}
