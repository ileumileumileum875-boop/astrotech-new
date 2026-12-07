package com.astrotech.client;

import com.astrotech.AstroTechMod;
import com.astrotech.item.AstroSuitItem;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import software.bernie.geckolib.constant.DataTickets;
import software.bernie.geckolib.core.animatable.model.CoreGeoBone;
import software.bernie.geckolib.core.animation.AnimationState;
import software.bernie.geckolib.model.GeoModel;

public class AstroSuitModel extends GeoModel<AstroSuitItem> {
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
        boolean accelMode = (entity instanceof Player player) && player.getPersistentData().getBoolean("astrotech_boost");
        boolean clawDeployed = (entity instanceof Player player) && player.getPersistentData().getBoolean("astrotech_claw_deployed");
        boolean clawOverdrive = (entity instanceof Player player) && player.getPersistentData().getBoolean("astrotech_claw_overdrive");

        double elapsedSec = System.nanoTime() / 1_000_000_000.0;
        float twoPi = (float) (Math.PI * 2.0);

        CoreGeoBone frontCore = this.getAnimationProcessor().getBone("front_core_spinner");
        if (frontCore != null) {
            float speed = accelMode ? 9.5F : 2.8F;
            frontCore.setRotZ((float) ((elapsedSec * speed) % twoPi));
        }

        CoreGeoBone backEnergy = this.getAnimationProcessor().getBone("back_orange_energy");
        if (backEnergy != null) {
            float speed = accelMode ? 8.0F : 2.2F;
            backEnergy.setRotZ(-(float) ((elapsedSec * speed) % twoPi));
        }

        CoreGeoBone backLines = this.getAnimationProcessor().getBone("back_energy_lines");
        if (backLines != null) {
            float speed = accelMode ? 11.5F : 3.2F;
            backLines.setRotZ((float) ((elapsedSec * speed) % twoPi));
        }

        // Aim Detainer Claw Arms in the direction the player is looking when R toggle is ON
        float armPitch = 0.22F; // Slightly raised in stowed mode
        float armYaw = 0.0F;
        if (clawDeployed && entity instanceof LivingEntity living) {
            float partialTick = animationState.getPartialTick();
            float headPitch = Mth.lerp(partialTick, living.xRotO, living.getXRot());
            float headYaw = Mth.rotLerp(partialTick, living.yHeadRotO, living.yHeadRot);
            float bodyYaw = Mth.rotLerp(partialTick, living.yBodyRotO, living.yBodyRot);
            float relYaw = Mth.wrapDegrees(headYaw - bodyYaw);

            // Pitch: -headPitch tilts forward (-Z) up/down to match crosshair elevation
            armPitch = Mth.clamp(-headPitch * Mth.DEG_TO_RAD, -1.25F, 1.25F);
            // Yaw: -relYaw turns forward (-Z) left/right to match head look direction
            armYaw = Mth.clamp(-relYaw * Mth.DEG_TO_RAD, -1.15F, 1.15F);
        }

        CoreGeoBone rightArm = this.getAnimationProcessor().getBone("right_detainer_arm");
        if (rightArm != null) {
            rightArm.setRotX(armPitch);
            rightArm.setRotY(clawDeployed ? (armYaw + 0.14F) : 0.0F);
        }

        CoreGeoBone leftArm = this.getAnimationProcessor().getBone("left_detainer_arm");
        if (leftArm != null) {
            leftArm.setRotX(armPitch);
            leftArm.setRotY(clawDeployed ? (armYaw - 0.14F) : 0.0F);
        }

        // Spin speed: 2.2 (idle) -> 6.8 (R toggle ON) -> 26.0 (R + Right-Click hold overdrive!)
        float clawSpinSpeed = clawOverdrive ? 26.0F : (clawDeployed ? 6.8F : 2.2F);

        CoreGeoBone rightClaw = this.getAnimationProcessor().getBone("right_detainer_claw");
        if (rightClaw != null) {
            rightClaw.setRotZ((float) ((elapsedSec * clawSpinSpeed) % twoPi));
        }

        CoreGeoBone leftClaw = this.getAnimationProcessor().getBone("left_detainer_claw");
        if (leftClaw != null) {
            leftClaw.setRotZ(-(float) ((elapsedSec * clawSpinSpeed) % twoPi));
        }
    }
}
