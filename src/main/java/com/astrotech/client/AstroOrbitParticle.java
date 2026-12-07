package com.astrotech.client;

import com.astrotech.event.AstroFlightHandler;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.*;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

@OnlyIn(Dist.CLIENT)
public class AstroOrbitParticle extends TextureSheetParticle {
    private final SpriteSet sprites;
    private double orbitAngle;
    private final double orbitRadius;
    private final double depthOffset;
    private final float baseAngularSpeed;

    // xd = initial orbitAngle (radians), yd = orbitRadius (blocks), zd = axial depth offset (blocks)
    protected AstroOrbitParticle(ClientLevel level, double x, double y, double z,
                                 double initAngle, double radius, double zOffset, SpriteSet sprites) {
        super(level, x, y, z, 0.0, 0.0, 0.0);
        this.sprites = sprites;
        this.orbitAngle = initAngle;
        this.orbitRadius = radius > 0.05 ? radius : 0.48;
        this.depthOffset = zOffset;
        this.baseAngularSpeed = 0.16F + this.random.nextFloat() * 0.06F;

        this.friction = 1.0F;
        this.gravity = 0.0F;
        this.hasPhysics = false;
        this.quadSize = 0.085F + this.random.nextFloat() * 0.045F;
        this.lifetime = 14 + this.random.nextInt(8);
        this.rCol = 1.0F;
        this.gCol = 0.72F + this.random.nextFloat() * 0.25F;
        this.bCol = 0.18F;
        this.roll = (float) initAngle;
        this.oRoll = this.roll;

        if (this.sprites != null) {
            try {
                this.setSpriteFromAge(this.sprites);
            } catch (Throwable ignored) {
            }
        }
    }

    @Override
    public void tick() {
        this.xo = this.x;
        this.yo = this.y;
        this.zo = this.z;
        this.oRoll = this.roll;

        if (this.age++ >= this.lifetime) {
            this.remove();
            return;
        }

        Player player = Minecraft.getInstance().player;
        if (player == null || !AstroFlightHandler.isWearingSuit(player) || !player.getAbilities().flying) {
            this.remove();
            return;
        }

        boolean accelMode = player.getPersistentData().getBoolean("astrotech_boost");
        float speedMult = accelMode ? 3.2F : 1.0F;
        // Revolve around the anti-gravity wheel center in sync with the spinning disc!
        this.orbitAngle -= this.baseAngularSpeed * speedMult;
        this.roll = (float) this.orbitAngle;

        Vec3 wheelCenter = AstroFlightHandler.getExactWheelDiscCenter(player);
        float bodyYawRad = player.yBodyRot * Mth.DEG_TO_RAD;
        Vec3 forward = new Vec3(-Mth.sin(bodyYawRad), 0.0, Mth.cos(bodyYawRad)).normalize();
        Vec3 right = new Vec3(-forward.z, 0.0, forward.x);

        Vec3 radial = right.scale(Math.cos(this.orbitAngle) * this.orbitRadius)
                .add(0.0, Math.sin(this.orbitAngle) * this.orbitRadius, 0.0);
        Vec3 targetPos = wheelCenter.add(radial).subtract(forward.scale(this.depthOffset));

        this.setPos(targetPos.x, targetPos.y, targetPos.z);

        if (this.sprites != null) {
            try {
                this.setSpriteFromAge(this.sprites);
            } catch (Throwable ignored) {
            }
        }
        float lifeRatio = (float) this.age / (float) this.lifetime;
        // Smooth fade-in and fade-out
        this.alpha = lifeRatio < 0.2F ? (lifeRatio / 0.2F) : (1.0F - (lifeRatio - 0.2F) / 0.8F);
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

    @OnlyIn(Dist.CLIENT)
    public static class Provider implements ParticleProvider<SimpleParticleType> {
        private final SpriteSet sprites;

        public Provider(SpriteSet sprites) {
            this.sprites = sprites;
        }

        @Override
        public Particle createParticle(SimpleParticleType type, ClientLevel level,
                                       double x, double y, double z, double xd, double yd, double zd) {
            return new AstroOrbitParticle(level, x, y, z, xd, yd, zd, this.sprites);
        }
    }
}
