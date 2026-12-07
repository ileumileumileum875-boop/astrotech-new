package com.astrotech.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.*;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

@OnlyIn(Dist.CLIENT)
public class AstroStreakParticle extends TextureSheetParticle {
    private final SpriteSet sprites;
    private final float spinRate;

    protected AstroStreakParticle(ClientLevel level, double x, double y, double z,
                                  double xd, double yd, double zd, SpriteSet sprites) {
        super(level, x, y, z, xd, yd, zd);
        this.sprites = sprites;
        this.friction = 0.80F;
        this.gravity = 0.0F;
        this.hasPhysics = false;
        this.xd = xd;
        this.yd = yd;
        this.zd = zd;
        // Shorter & more compact size at the exact center of the anti-gravity disc
        this.quadSize = 0.085F + this.random.nextFloat() * 0.030F;
        this.lifetime = 7 + this.random.nextInt(4);
        this.rCol = 1.0F;
        this.gCol = 0.78F + this.random.nextFloat() * 0.20F;
        this.bCol = 0.25F;
        this.roll = this.random.nextFloat() * ((float) (Math.PI * 2.0));
        this.oRoll = this.roll;
        this.spinRate = 0.42F + this.random.nextFloat() * 0.28F;

        if (this.sprites != null) {
            try {
                this.setSpriteFromAge(this.sprites);
            } catch (Throwable ignored) {
            }
        }
    }

    @Override
    public void tick() {
        this.oRoll = this.roll;
        this.roll += this.spinRate;
        super.tick();
        if (!this.removed && this.sprites != null) {
            try {
                this.setSpriteFromAge(this.sprites);
            } catch (Throwable ignored) {
            }
            this.alpha = 1.0F - ((float) this.age / (float) this.lifetime);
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

    @OnlyIn(Dist.CLIENT)
    public static class Provider implements ParticleProvider<SimpleParticleType> {
        private final SpriteSet sprites;

        public Provider(SpriteSet sprites) {
            this.sprites = sprites;
        }

        @Override
        public Particle createParticle(SimpleParticleType type, ClientLevel level,
                                       double x, double y, double z, double xd, double yd, double zd) {
            return new AstroStreakParticle(level, x, y, z, xd, yd, zd, this.sprites);
        }
    }
}
