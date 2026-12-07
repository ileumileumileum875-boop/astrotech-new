package com.astrotech.client;

import com.astrotech.event.AstroFlightHandler;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

@OnlyIn(Dist.CLIENT)
public class AstroCoreFlowParticle extends TextureSheetParticle {
    private final Player owner;
    private final SpriteSet sprites;
    private double orbitAngle;
    private double orbitRadius;
    private double axialOffset;
    private final double angularSpeed;
    private final double radialSpeed;
    private final double axialDrift;
    private final float baseAlpha;

    public AstroCoreFlowParticle(ClientLevel level, Player owner,
                                 double initAngle, double initRadius, double initAxialOffset,
                                 boolean accelMode, float energyRatio, SpriteSet sprites) {
        super(level, owner.getX(), owner.getY() + 1.175, owner.getZ(), 0.0, 0.0, 0.0);
        this.owner = owner;
        this.sprites = sprites;
        this.orbitAngle = initAngle;
        this.orbitRadius = initRadius;
        this.axialOffset = initAxialOffset;

        float powerScale = 0.45F + 0.55F * Mth.clamp(energyRatio, 0.0F, 1.0F);
        double dirSign = this.random.nextBoolean() ? 1.0 : -1.0;
        this.angularSpeed = dirSign * ((accelMode ? 0.34 : 0.20) + this.random.nextDouble() * 0.12) * powerScale;
        this.radialSpeed = ((accelMode ? 0.008 : 0.004) + this.random.nextDouble() * 0.004) * powerScale;
        this.axialDrift = (this.random.nextDouble() - 0.5) * 0.008;
        this.baseAlpha = 0.40F + 0.52F * Mth.clamp(energyRatio, 0.0F, 1.0F);

        this.friction = 1.0F;
        this.gravity = 0.0F;
        this.hasPhysics = false;
        this.quadSize = (0.042F + 0.014F * powerScale) + this.random.nextFloat() * 0.024F;
        this.lifetime = accelMode ? (9 + this.random.nextInt(5)) : (11 + this.random.nextInt(5));
        this.rCol = 1.0F;
        this.gCol = 0.52F + 0.28F * powerScale + this.random.nextFloat() * 0.14F;
        this.bCol = 0.12F + 0.10F * powerScale;

        updatePositionAroundCore(1.0F);
        this.xo = this.x;
        this.yo = this.y;
        this.zo = this.z;

        if (this.sprites != null) {
            try {
                this.setSpriteFromAge(this.sprites);
            } catch (Throwable ignored) {
            }
        }
    }

    private void updatePositionAroundCore(float partialTicks) {
        Vec3 coreCenter = AstroFlightHandler.getExactCoreCenter(this.owner, partialTicks);
        float bodyYaw = Mth.rotLerp(partialTicks, this.owner.yBodyRotO, this.owner.yBodyRot);
        float bodyYawRad = bodyYaw * Mth.DEG_TO_RAD;
        Vec3 forward = new Vec3(-Mth.sin(bodyYawRad), 0.0, Mth.cos(bodyYawRad)).normalize();
        Vec3 right = new Vec3(-forward.z, 0.0, forward.x);

        Vec3 radial = right.scale(Math.cos(this.orbitAngle) * this.orbitRadius)
                .add(0.0, Math.sin(this.orbitAngle) * this.orbitRadius, 0.0);
        Vec3 pos = coreCenter.add(radial).add(forward.scale(this.axialOffset));
        this.setPos(pos.x, pos.y, pos.z);
    }

    @Override
    public void tick() {
        this.xo = this.x;
        this.yo = this.y;
        this.zo = this.z;

        if (this.age++ >= this.lifetime || this.owner == null || !this.owner.isAlive()
                || !AstroFlightHandler.isWearingSuit(this.owner)
                || AstroFlightHandler.isCoreOverheated(this.owner)) {
            this.remove();
            return;
        }

        this.orbitAngle += this.angularSpeed;
        this.orbitRadius += this.radialSpeed;
        this.axialOffset += this.axialDrift;

        updatePositionAroundCore(1.0F);

        if (this.sprites != null) {
            try {
                this.setSpriteFromAge(this.sprites);
            } catch (Throwable ignored) {
            }
        }

        float lifeRatio = (float) this.age / (float) this.lifetime;
        if (lifeRatio < 0.18F) {
            this.alpha = (lifeRatio / 0.18F) * this.baseAlpha;
        } else {
            this.alpha = (1.0F - (lifeRatio - 0.18F) / 0.82F) * this.baseAlpha;
        }
    }

    @Override
    public void render(VertexConsumer buffer, Camera camera, float partialTicks) {
        if (this.sprite == null) {
            return;
        }
        super.render(buffer, camera, partialTicks);
    }

    @Override
    public int getLightColor(float partialTick) {
        return 15728880;
    }

    @Override
    public ParticleRenderType getRenderType() {
        return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
    }
}
