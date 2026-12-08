package com.astrotech.entity;

import com.astrotech.event.AstroFlightHandler;
import com.astrotech.init.ModEntities;
import net.minecraft.server.level.ServerPlayer;
import com.astrotech.init.ModParticles;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkHooks;

public class AstroLaserEntity extends Projectile {

    public static final float LASER_DAMAGE = 7.5F;
    private static final int MAX_LIFETIME_TICKS = 45;

    public AstroLaserEntity(EntityType<? extends AstroLaserEntity> type, Level level) {
        super(type, level);
        this.setNoGravity(true);
    }

    public AstroLaserEntity(Level level, LivingEntity shooter, Vec3 origin, Vec3 direction) {
        this(ModEntities.ASTRO_LASER.get(), level);
        this.setOwner(shooter);
        this.setPos(origin.x, origin.y, origin.z);
        Vec3 norm = direction.lengthSqr() > 1.0E-4 ? direction.normalize() : new Vec3(0.0, 0.0, 1.0);
        this.setDeltaMovement(norm.scale(2.45));
        this.updateRotationFromVelocity();
    }

    @Override
    protected void defineSynchedData() {
    }

    @Override
    public boolean isNoGravity() {
        return true;
    }

    private void updateRotationFromVelocity() {
        Vec3 vel = this.getDeltaMovement();
        if (vel.lengthSqr() > 1.0E-6) {
            double horiz = Math.sqrt(vel.x * vel.x + vel.z * vel.z);
            this.setYRot((float) (Math.atan2(vel.x, vel.z) * (180.0 / Math.PI)));
            this.setXRot((float) (Math.atan2(vel.y, horiz) * (180.0 / Math.PI)));
            this.yRotO = this.getYRot();
            this.xRotO = this.getXRot();
        }
    }

    @Override
    public void tick() {
        super.tick();

        if (this.tickCount >= MAX_LIFETIME_TICKS) {
            this.discard();
            return;
        }

        Vec3 vel = this.getDeltaMovement();
        Vec3 pos = this.position();
        Vec3 nextPos = pos.add(vel);

        HitResult hitResult = ProjectileUtil.getHitResultOnMoveVector(this, this::canHitEntity);
        if (hitResult.getType() != HitResult.Type.MISS) {
            this.onHit(hitResult);
            if (this.isRemoved()) {
                return;
            }
        }

        this.setPos(nextPos.x, nextPos.y, nextPos.z);
        this.updateRotationFromVelocity();

        if (this.level().isClientSide) {
            ParticleOptions spark = ModParticles.ASTRO_SPARK.isPresent()
                    ? ModParticles.ASTRO_SPARK.get()
                    : ParticleTypes.FLAME;
            this.level().addParticle(spark,
                    this.getX(), this.getY(), this.getZ(),
                    (this.random.nextDouble() - 0.5) * 0.06,
                    (this.random.nextDouble() - 0.5) * 0.06,
                    (this.random.nextDouble() - 0.5) * 0.06);
        }
    }

    @Override
    protected boolean canHitEntity(Entity target) {
        if (!super.canHitEntity(target)) {
            return false;
        }
        // Astro faction immunity: never hit other Astro units
        if (IAstroUnit.isAstroUnit(target)) {
            return false;
        }
        Entity owner = this.getOwner();
        if (owner != null && (target == owner || target.isAlliedTo(owner))) {
            return false;
        }
        return true;
    }

    @Override
    protected void onHitEntity(EntityHitResult result) {
        super.onHitEntity(result);
        if (this.level().isClientSide) return;

        Entity target = result.getEntity();
        if (IAstroUnit.isAstroUnit(target)) {
            this.discard();
            return;
        }
        if (target instanceof ServerPlayer serverPlayer
                && AstroFlightHandler.tryAbsorbIncomingLaser(serverPlayer, this.position(), 22.0F)) {
            this.discard();
            return;
        }

        // Clear invulnerability frames so all 3 rapid burst shots deal full damage
        if (target instanceof LivingEntity livingTarget) {
            livingTarget.invulnerableTime = 0;
        }

        Entity owner = this.getOwner();
        if (owner instanceof LivingEntity livingOwner) {
            target.hurt(this.damageSources().mobProjectile(this, livingOwner), LASER_DAMAGE);
        } else {
            target.hurt(this.damageSources().magic(), LASER_DAMAGE);
        }

        if (target instanceof LivingEntity livingTarget) {
            livingTarget.invulnerableTime = 0;
        }

        spawnImpactEffects(result.getLocation());
        this.discard();
    }

    @Override
    protected void onHitBlock(BlockHitResult result) {
        super.onHitBlock(result);
        if (this.level().isClientSide) return;

        spawnImpactEffects(result.getLocation());
        this.discard();
    }

    private void spawnImpactEffects(Vec3 loc) {
        if (this.level() instanceof ServerLevel serverLevel) {
            serverLevel.playSound(null, loc.x, loc.y, loc.z,
                    SoundEvents.FIREWORK_ROCKET_BLAST, SoundSource.HOSTILE, 0.85F, 1.55F);
            ParticleOptions spark = ModParticles.ASTRO_SPARK.isPresent()
                    ? ModParticles.ASTRO_SPARK.get()
                    : ParticleTypes.FLAME;
            serverLevel.sendParticles(spark, loc.x, loc.y, loc.z, 14, 0.22, 0.22, 0.22, 0.16);
            serverLevel.sendParticles(ParticleTypes.FLAME, loc.x, loc.y, loc.z, 8, 0.18, 0.18, 0.18, 0.10);
        }
    }

    @Override
    public Packet<ClientGamePacketListener> getAddEntityPacket() {
        return NetworkHooks.getEntitySpawningPacket(this);
    }
}
