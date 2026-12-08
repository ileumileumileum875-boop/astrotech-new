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

        boolean accelMode = false;
        boolean overheated = false;
        float energyRatio = 1.0F;
        boolean clawAim = false;
        boolean clawCharging = false;
        int chargeTicks = 0;
        boolean clawAbsorbing = false;
        float headPitchRad = 0.0F;

        if (entity instanceof Player player) {
            var data = player.getPersistentData();
            accelMode = data.getBoolean("astrotech_boost");
            overheated = AstroFlightHandler.isCoreOverheated(player);
            energyRatio = AstroFlightHandler.getCoreEnergy(player) / AstroFlightHandler.CORE_MAX_ENERGY;
            clawAim = data.getBoolean("astrotech_claw_aim");
            clawCharging = data.getBoolean("astrotech_claw_charging");
            chargeTicks = data.getInt("astrotech_claw_charge_ticks");
            clawAbsorbing = data.getBoolean("astrotech_claw_absorbing");
            headPitchRad = Mth.clamp(player.getXRot(), -75.0F, 75.0F) * Mth.DEG_TO_RAD;
        }

        double elapsedSec = System.nanoTime() / 1_000_000_000.0;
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

        // Animate Left & Right Astro Detainer Mechanical Arms
        animateDetainerArm("right", -1, elapsedSec, twoPi, clawAim, clawCharging, chargeTicks, clawAbsorbing, headPitchRad);
        animateDetainerArm("left", 1, elapsedSec, twoPi, clawAim, clawCharging, chargeTicks, clawAbsorbing, headPitchRad);
    }

    private void animateDetainerArm(String side, int sign, double elapsedSec, float twoPi,
                                    boolean clawAim, boolean clawCharging, int chargeTicks,
                                    boolean clawAbsorbing, float headPitchRad) {
        CoreGeoBone mount = this.getAnimationProcessor().getBone(side + "_detainer_mount");
        CoreGeoBone boom = this.getAnimationProcessor().getBone(side + "_detainer_boom");
        CoreGeoBone forearm = this.getAnimationProcessor().getBone(side + "_detainer_forearm");
        CoreGeoBone wrist = this.getAnimationProcessor().getBone(side + "_detainer_wrist");
        CoreGeoBone jawTop = this.getAnimationProcessor().getBone(side + "_detainer_jaw_top");
        CoreGeoBone jawBottom = this.getAnimationProcessor().getBone(side + "_detainer_jaw_bottom");
        CoreGeoBone jawSide = this.getAnimationProcessor().getBone(side + "_detainer_jaw_side");

        if (mount == null || wrist == null) return;

        float mountRotX = 0.0F;
        float mountRotY = 0.0F;
        float mountRotZ = 0.0F;
        float boomRotX = 36.0F * Mth.DEG_TO_RAD;
        float forearmRotX = -36.0F * Mth.DEG_TO_RAD;
        float wristRotZ = 0.0F;
        float jawOpenRad = 0.0F;

        if (clawAbsorbing) {
            // Right-Click Absorption: swing arms directly IN FRONT of the player and open claws wide!
            mountRotX = -headPitchRad * 0.75F - 0.14F;
            mountRotY = -sign * 0.42F; // Converge inward in front of player's chest/face
            mountRotZ = -sign * 0.10F;
            boomRotX = 24.0F * Mth.DEG_TO_RAD;
            forearmRotX = -24.0F * Mth.DEG_TO_RAD;
            wristRotZ = (float) ((elapsedSec * 2.2 * -sign) % twoPi);
            jawOpenRad = 0.52F; // Claws spread wide open (~30 deg each jaw)
        } else if (clawCharging) {
            // Left-Click 3.5s Charging: aim forward along look direction and spin wrists rapidly!
            float chargeRatio = Mth.clamp(chargeTicks / 70.0F, 0.0F, 1.0F);
            mountRotX = -headPitchRad;
            mountRotY = -sign * 0.16F;
            mountRotZ = 0.0F;
            boomRotX = 28.0F * Mth.DEG_TO_RAD;
            forearmRotX = -28.0F * Mth.DEG_TO_RAD;
            float spinSpeed = 4.0F + 22.0F * chargeRatio;
            wristRotZ = (float) ((elapsedSec * spinSpeed * -sign) % twoPi);
            jawOpenRad = 0.16F + 0.18F * chargeRatio;
        } else if (clawAim) {
            // R Toggle ON: deployed forward flanking player and tracking look pitch!
            mountRotX = -headPitchRad;
            mountRotY = -sign * 0.10F;
            mountRotZ = 0.0F;
            boomRotX = 30.0F * Mth.DEG_TO_RAD;
            forearmRotX = -30.0F * Mth.DEG_TO_RAD;
            wristRotZ = (float) (Math.sin(elapsedSec * 2.0) * 0.08 * sign);
            jawOpenRad = 0.06F;
        } else {
            // Stowed / Idle: folded back beside the shoulders like Astro Detainer
            float idleHover = (float) Math.sin(elapsedSec * 2.4 + sign) * 0.03F;
            mountRotX = -0.32F + idleHover;
            mountRotY = sign * 0.48F;
            mountRotZ = sign * 0.16F;
            boomRotX = 52.0F * Mth.DEG_TO_RAD;
            forearmRotX = -46.0F * Mth.DEG_TO_RAD;
            wristRotZ = 0.0F;
            jawOpenRad = 0.0F;
        }

        mount.setRotX(mountRotX);
        mount.setRotY(mountRotY);
        mount.setRotZ(mountRotZ);
        if (boom != null) boom.setRotX(boomRotX);
        if (forearm != null) forearm.setRotX(forearmRotX);
        wrist.setRotZ(wristRotZ);

        if (jawTop != null) jawTop.setRotX(jawOpenRad);
        if (jawBottom != null) jawBottom.setRotX(-jawOpenRad);
        if (jawSide != null) jawSide.setRotY(-sign * (22.0F * Mth.DEG_TO_RAD + jawOpenRad * 0.65F));
    }
}
