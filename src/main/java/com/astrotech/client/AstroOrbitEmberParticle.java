package com.astrotech.client;

import com.astrotech.init.ModItems;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.*;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

@OnlyIn(Dist.CLIENT)
public class AstroOrbitEmberParticle extends TextureSheetParticle {
    private final SpriteSet sprites;
    private double orbitAngle;
    private final double orbitRadius;
    private final double depthOffset;
    private final double tiltX;
    private final double tiltY;
    private final float baseAngularSpeed;

    protected AstroOrbitEmberParticle(ClientLevel level, double x, double y, double z,
                                      double initAngle, double radius, double depth, SpriteSet sprites) {
        super(level, x, y, z, 0.0, 0.0, 0.0);
        this.sprites = sprites;
        this.orbitAngle = initAngle;
        this.orbitRadius = radius > 0.2 ? radius : 1.15;
        this.depthOffset = depth;
        this.tiltX = (this.random.nextDouble() - 0.5) * 0.45;
        this.tiltY = (this.random.nextDouble() - 0.5) * 0.45;
        this.baseAngularSpeed = 0.25F + this.random.nextFloat() * 0.10F;

        this.friction = 1.0F;
        this.gravity = 0.0F;
        this.hasPhysics = false;
        this.quadSize = 0.048F + this.random.nextFloat() * 0.032F;
        this.lifetime = 16 + this.random.nextInt(10);
        this.rCol = 1.0F;
        this.gCol = 0.78F + this.random.nextFloat() * 0.20F;
        this.bCol = 0.22F;

        if (this.sprites != null) {
            try {
                this.setSpriteFromAge(this.sprites);
            } catch (Throwable ignored) {
            }
        }
    }

    private boolean isWearingAstroSuit(Player player) {
        return player != null && player.getItemBySlot(EquipmentSlot.CHEST).is(ModItems.ASTRO_CHESTPLATE.get());
    }

    @Override
    public void tick() {
        this.xo = this.x;
        this.yo = this.y;
        this.zo = this.z;

        if (this.age++ >= this.lifetime) {
            this.remove();
            return;
        }

        Player player = Minecraft.getInstance().player;
        if (player == null || !isWearingAstroSuit(player)) {
            this.remove();
            return;
        }

        boolean accelMode = player.getPersistentData().getBoolean("astrotech_boost");
        if (!player.getAbilities().flying && !accelMode) {
            this.remove();
            return;
        }

        float speedMult = accelMode ? 2.4F : 1.0F;
        this.orbitAngle -= this.baseAngularSpeed * speedMult;

        Vec3 wheelCenter = AstroOrbitParticle.getInterpolatedWheelCenter(player, 1.0F);
        Vec3 forward = AstroOrbitParticle.getInterpolatedForward(player, 1.0F);
        Vec3 right = new Vec3(-forward.z, 0.0, forward.x);
        Vec3 pos = AstroOrbitParticle.computeTiltedOrbitPoint(wheelCenter, forward, right,
                this.orbitAngle, this.orbitRadius, this.depthOffset, this.tiltX, this.tiltY);
        this.setPos(pos.x, pos.y, pos.z);

        if (this.sprites != null) {
            try {
                this.setSpriteFromAge(this.sprites);
            } catch (Throwable ignored) {
            }
        }

        float lifeRatio = (float) this.age / (float) this.lifetime;
        this.alpha = lifeRatio < 0.15F ? (lifeRatio / 0.15F) : (1.0F - (lifeRatio - 0.15F) / 0.85F);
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
            return new AstroOrbitEmberParticle(level, x, y, z, xd, yd, zd, this.sprites);
        }
    }
}
