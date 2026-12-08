package com.astrotech.client;

import com.astrotech.AstroTechMod;
import com.astrotech.entity.AstroCarrierEntity;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import software.bernie.geckolib.core.animatable.model.CoreGeoBone;
import software.bernie.geckolib.core.animation.AnimationState;
import software.bernie.geckolib.model.GeoModel;

public class AstroCarrierModel extends GeoModel<AstroCarrierEntity> {
    @Override
    public ResourceLocation getModelResource(AstroCarrierEntity animatable) {
        return new ResourceLocation(AstroTechMod.MODID, "geo/astro_carrier.geo.json");
    }

    @Override
    public ResourceLocation getTextureResource(AstroCarrierEntity animatable) {
        return new ResourceLocation(AstroTechMod.MODID, "textures/entity/astro_carrier.png");
    }

    @Override
    public ResourceLocation getAnimationResource(AstroCarrierEntity animatable) {
        return new ResourceLocation(AstroTechMod.MODID, "animations/astro_carrier.animation.json");
    }

    @Override
    public void setCustomAnimations(AstroCarrierEntity entity, long instanceId, AnimationState<AstroCarrierEntity> animationState) {
        super.setCustomAnimations(entity, instanceId, animationState);

        double elapsedSec = System.nanoTime() / 1_000_000_000.0;
        float twoPi = (float) (Math.PI * 2.0);
        boolean combatActive = entity.isTriBeamActive() || entity.isCharging();

        // Spoked halo wheel behind the head (seen in reference image)
        CoreGeoBone headHalo = this.getAnimationProcessor().getBone("spoked_halo_ring");
        if (headHalo != null) {
            float speed = combatActive ? 2.4F : 0.95F;
            headHalo.setRotZ((float) ((elapsedSec * speed) % twoPi));
        }

        // Underbelly colossal anti-gravity ring & energy lines
        CoreGeoBone outerRing = this.getAnimationProcessor().getBone("antigrav_ring_outer");
        if (outerRing != null) {
            float speed = combatActive ? 2.8F : 1.1F;
            outerRing.setRotY((float) ((elapsedSec * speed) % twoPi));
        }

        CoreGeoBone energyDisc = this.getAnimationProcessor().getBone("antigrav_energy_disc");
        if (energyDisc != null) {
            float speed = combatActive ? 7.5F : 3.4F;
            energyDisc.setRotY(-(float) ((elapsedSec * speed) % twoPi));
        }

        CoreGeoBone energyLines = this.getAnimationProcessor().getBone("antigrav_energy_lines");
        if (energyLines != null) {
            float speed = combatActive ? 9.5F : 4.2F;
            energyLines.setRotY((float) ((elapsedSec * speed) % twoPi));
        }

        // Subtle warship banking & pitch tilt
        CoreGeoBone rootBody = this.getAnimationProcessor().getBone("carrier_root");
        if (rootBody != null) {
            Vec3 vel = entity.getDeltaMovement();
            float bodyYawRad = entity.yBodyRot * Mth.DEG_TO_RAD;
            Vec3 forward = new Vec3(-Mth.sin(bodyYawRad), 0.0, Mth.cos(bodyYawRad));
            Vec3 right = new Vec3(-forward.z, 0.0, forward.x);

            float fwdSpeed = (float) vel.dot(forward);
            float sideSpeed = (float) vel.dot(right);

            rootBody.setRotX(Mth.clamp(-fwdSpeed * 0.30F, -0.18F, 0.18F));
            rootBody.setRotZ(Mth.clamp(-sideSpeed * 0.35F, -0.20F, 0.20F));
        }
    }
}
