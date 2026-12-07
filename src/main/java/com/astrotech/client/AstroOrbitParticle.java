package com.astrotech.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.*;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import com.astrotech.init.ModItems;

@OnlyIn(Dist.CLIENT)
public class AstroOrbitParticle extends TextureSheetParticle {
    private final SpriteSet sprites;
    private double orbitAngle;
    private double prevOrbitAngle;
    private double traveledArc;
    private double prevTraveledArc;
    private final double orbitRadius;
    private final double depthOffset;
    private final float baseAngularSpeed;

    // xd = initial orbitAngle (radians), yd = orbitRadius (blocks), zd = axial depth offset (blocks)
    protected AstroOrbitParticle(ClientLevel level, double x, double y, double z,
                                 double initAngle, double radius, double zOffset, SpriteSet sprites) {
        super(level, x, y, z, 0.0, 0.0, 0.0);
        this.sprites = sprites;
        this.orbitAngle = initAngle;
        this.prevOrbitAngle = initAngle;
        this.traveledArc = 0.08;
        this.prevTraveledArc = 0.08;
        this.orbitRadius = radius > 0.05 ? radius : 0.52;
        this.depthOffset = zOffset;
        this.baseAngularSpeed = 0.22F + this.random.nextFloat() * 0.06F;

        this.friction = 1.0F;
        this.gravity = 0.0F;
        this.hasPhysics = false;
        this.quadSize = 0.06F;
        this.lifetime = 18 + this.random.nextInt(8);
        this.rCol = 1.0F;
        this.gCol = 0.72F;
        this.bCol = 0.18F;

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
        this.prevOrbitAngle = this.orbitAngle;
        this.prevTraveledArc = this.traveledArc;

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
        // Keep active when airborne OR when standing on the ground with Alt Acceleration Mode ON
        if (!player.getAbilities().flying && !accelMode) {
            this.remove();
            return;
        }

        float speedMult = accelMode ? 2.8F : 1.0F;
        double stepAngle = this.baseAngularSpeed * speedMult;

        // Orbit around the anti-gravity disc in sync with its rotation
        this.orbitAngle -= stepAngle;

        // Grow the curved glowing trail behind the particle up to a sweeping arc
        double maxArc = accelMode ? 2.55 : 1.55;
        this.traveledArc = Math.min(maxArc, this.traveledArc + stepAngle * 0.92);

        Vec3 wheelCenter = getInterpolatedWheelCenter(player, 1.0F);
        Vec3 forward = getInterpolatedForward(player, 1.0F);
        Vec3 right = new Vec3(-forward.z, 0.0, forward.x);
        Vec3 pos = computeOrbitPoint(wheelCenter, forward, right, this.orbitAngle, this.orbitRadius, this.depthOffset);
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

    private static Vec3 getInterpolatedForward(Player player, float partialTicks) {
        float bodyYaw = Mth.rotLerp(partialTicks, player.yBodyRotO, player.yBodyRot);
        float bodyYawRad = bodyYaw * Mth.DEG_TO_RAD;
        return new Vec3(-Mth.sin(bodyYawRad), 0.0, Mth.cos(bodyYawRad)).normalize();
    }

    private static Vec3 getInterpolatedWheelCenter(Player player, float partialTicks) {
        double px = Mth.lerp(partialTicks, player.xo, player.getX());
        double py = Mth.lerp(partialTicks, player.yo, player.getY());
        double pz = Mth.lerp(partialTicks, player.zo, player.getZ());
        Vec3 forward = getInterpolatedForward(player, partialTicks);
        double yOffset = player.isCrouching() ? 0.96 : 1.15625;
        double backDist = player.isCrouching() ? 0.62 : 0.56;
        return new Vec3(px, py + yOffset, pz).subtract(forward.scale(backDist));
    }

    private static Vec3 computeOrbitPoint(Vec3 center, Vec3 forward, Vec3 right,
                                          double angle, double radius, double depth) {
        Vec3 radial = right.scale(Math.cos(angle) * radius).add(0.0, Math.sin(angle) * radius, 0.0);
        return center.add(radial).subtract(forward.scale(depth));
    }

    @Override
    public void render(VertexConsumer buffer, Camera camera, float partialTicks) {
        if (this.sprite == null) {
            return;
        }
        Player player = Minecraft.getInstance().player;
        if (player == null) {
            return;
        }

        Vec3 camPos = camera.getPosition();
        Vec3 wheelCenter = getInterpolatedWheelCenter(player, partialTicks);
        Vec3 forward = getInterpolatedForward(player, partialTicks);
        Vec3 right = new Vec3(-forward.z, 0.0, forward.x);

        double headAngle = Mth.lerp(partialTicks, this.prevOrbitAngle, this.orbitAngle);
        double arcSpan = Mth.lerp(partialTicks, this.prevTraveledArc, this.traveledArc);
        if (arcSpan < 0.03) {
            return;
        }

        float u0 = this.sprite.getU0();
        float u1 = this.sprite.getU1();
        float v0 = this.sprite.getV0();
        float v1 = this.sprite.getV1();
        int light = 15728880;

        int segments = 18;
        Vec3 prevOuter = null;
        Vec3 prevInner = null;
        float prevR = 1.0F, prevG = 0.92F, prevB = 0.55F, prevA = 0.0F;

        for (int s = 0; s <= segments; s++) {
            float t = (float) s / (float) segments;
            double segAngle = headAngle + arcSpan * t;

            Vec3 centerPt = computeOrbitPoint(wheelCenter, forward, right, segAngle, this.orbitRadius, this.depthOffset)
                    .subtract(camPos);

            Vec3 radialDir = right.scale(Math.cos(segAngle)).add(0.0, Math.sin(segAngle), 0.0).normalize();

            float halfWidth = Mth.lerp(t, 0.034F, 0.003F);
            Vec3 outerPt = centerPt.add(radialDir.scale(halfWidth));
            Vec3 innerPt = centerPt.subtract(radialDir.scale(halfWidth));

            float r = 1.0F;
            float g = Mth.lerp(t, 0.92F, 0.35F);
            float b = Mth.lerp(t, 0.55F, 0.02F);
            float a = this.alpha * (1.0F - t) * (1.0F - t * 0.35F);

            if (s > 0 && prevOuter != null && prevInner != null) {
                buffer.vertex(prevOuter.x, prevOuter.y, prevOuter.z).uv(u0, v0).color(prevR, prevG, prevB, prevA).uv2(light).endVertex();
                buffer.vertex(prevInner.x, prevInner.y, prevInner.z).uv(u1, v0).color(prevR, prevG, prevB, prevA).uv2(light).endVertex();
                buffer.vertex(innerPt.x, innerPt.y, innerPt.z).uv(u1, v1).color(r, g, b, a).uv2(light).endVertex();
                buffer.vertex(outerPt.x, outerPt.y, outerPt.z).uv(u0, v1).color(r, g, b, a).uv2(light).endVertex();

                buffer.vertex(outerPt.x, outerPt.y, outerPt.z).uv(u0, v1).color(r, g, b, a).uv2(light).endVertex();
                buffer.vertex(innerPt.x, innerPt.y, innerPt.z).uv(u1, v1).color(r, g, b, a).uv2(light).endVertex();
                buffer.vertex(prevInner.x, prevInner.y, prevInner.z).uv(u1, v0).color(prevR, prevG, prevB, prevA).uv2(light).endVertex();
                buffer.vertex(prevOuter.x, prevOuter.y, prevOuter.z).uv(u0, v0).color(prevR, prevG, prevB, prevA).uv2(light).endVertex();
            }

            prevOuter = outerPt;
            prevInner = innerPt;
            prevR = r;
            prevG = g;
            prevB = b;
            prevA = a;
        }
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
