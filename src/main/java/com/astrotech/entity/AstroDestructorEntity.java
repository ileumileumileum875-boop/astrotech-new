package com.astrotech.entity;

import com.astrotech.event.AstroFlightHandler;
import com.astrotech.init.ModParticles;
import net.minecraft.server.level.ServerPlayer;
import com.astrotech.network.ModNetwork;
import com.astrotech.network.WarpShockwavePacket;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.control.FlyingMoveControl;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomFlyingGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.ai.navigation.FlyingPathNavigation;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.core.animation.AnimationController;
import software.bernie.geckolib.core.animation.RawAnimation;
import software.bernie.geckolib.core.object.PlayState;
import software.bernie.geckolib.util.GeckoLibUtil;

import java.util.EnumSet;
import java.util.List;
import java.util.Optional;

public class AstroDestructorEntity extends Monster implements GeoEntity, IAstroUnit {

    private static final EntityDataAccessor<Boolean> DATA_BEAM_ACTIVE =
            SynchedEntityData.defineId(AstroDestructorEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> DATA_CHARGING =
            SynchedEntityData.defineId(AstroDestructorEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Float> DATA_BEAM_END_X =
            SynchedEntityData.defineId(AstroDestructorEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_BEAM_END_Y =
            SynchedEntityData.defineId(AstroDestructorEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_BEAM_END_Z =
            SynchedEntityData.defineId(AstroDestructorEntity.class, EntityDataSerializers.FLOAT);

    public static final float CONTINUOUS_BEAM_TICK_DAMAGE = 3.2F; // Applied every 2 ticks with invulnerableTime = 0

    private final AnimatableInstanceCache geoCache = GeckoLibUtil.createInstanceCache(this);

    public AstroDestructorEntity(EntityType<? extends Monster> type, Level level) {
        super(type, level);
        this.moveControl = new FlyingMoveControl(this, 28, true);
        this.setNoGravity(true);
        this.xpReward = 65;
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes()
                .add(Attributes.MAX_HEALTH, 260.0D)
                .add(Attributes.MOVEMENT_SPEED, 0.42D)
                .add(Attributes.FLYING_SPEED, 0.72D)
                .add(Attributes.ATTACK_DAMAGE, 12.0D)
                .add(Attributes.ARMOR, 14.0D)
                .add(Attributes.KNOCKBACK_RESISTANCE, 0.65D)
                .add(Attributes.FOLLOW_RANGE, 56.0D);
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        this.entityData.define(DATA_BEAM_ACTIVE, false);
        this.entityData.define(DATA_CHARGING, false);
        this.entityData.define(DATA_BEAM_END_X, 0.0F);
        this.entityData.define(DATA_BEAM_END_Y, 0.0F);
        this.entityData.define(DATA_BEAM_END_Z, 0.0F);
    }

    public boolean isBeamActive() {
        return this.entityData.get(DATA_BEAM_ACTIVE);
    }

    public void setBeamActive(boolean active) {
        this.entityData.set(DATA_BEAM_ACTIVE, active);
    }

    public boolean isCharging() {
        return this.entityData.get(DATA_CHARGING);
    }

    public void setCharging(boolean charging) {
        this.entityData.set(DATA_CHARGING, charging);
    }

    public void setBeamEnd(Vec3 pos) {
        this.entityData.set(DATA_BEAM_END_X, (float) pos.x);
        this.entityData.set(DATA_BEAM_END_Y, (float) pos.y);
        this.entityData.set(DATA_BEAM_END_Z, (float) pos.z);
    }

    public Vec3 getBeamEnd() {
        return new Vec3(
                this.entityData.get(DATA_BEAM_END_X),
                this.entityData.get(DATA_BEAM_END_Y),
                this.entityData.get(DATA_BEAM_END_Z)
        );
    }

    @Override
    public boolean isAlliedTo(Entity other) {
        if (IAstroUnit.isAstroUnit(other)) {
            return true;
        }
        return super.isAlliedTo(other);
    }

    @Override
    public boolean canAttack(LivingEntity target) {
        if (IAstroUnit.isAstroUnit(target)) {
            return false;
        }
        return super.canAttack(target);
    }

    @Override
    public void setTarget(@Nullable LivingEntity target) {
        if (target != null && IAstroUnit.isAstroUnit(target)) {
            return;
        }
        super.setTarget(target);
    }

    @Override
    protected PathNavigation createNavigation(Level level) {
        FlyingPathNavigation nav = new FlyingPathNavigation(this, level);
        nav.setCanOpenDoors(false);
        nav.setCanFloat(true);
        nav.setCanPassDoors(true);
        return nav;
    }

    @Override
    protected void registerGoals() {
        this.goalSelector.addGoal(0, new FloatGoal(this));
        this.goalSelector.addGoal(1, new DestructorContinuousBeamGoal(this));
        this.goalSelector.addGoal(2, new WaterAvoidingRandomFlyingGoal(this, 1.0D));
        this.goalSelector.addGoal(3, new LookAtPlayerGoal(this, Player.class, 22.0F));
        this.goalSelector.addGoal(4, new RandomLookAroundGoal(this));

        this.targetSelector.addGoal(1, new HurtByTargetGoal(this) {
            @Override
            public boolean canUse() {
                if (IAstroUnit.isAstroUnit(this.mob.getLastHurtByMob())) {
                    return false;
                }
                return super.canUse();
            }
        });
        this.targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, true));
        this.targetSelector.addGoal(3, new NearestAttackableTargetGoal<>(this, IronGolem.class, true));
    }

    @Override
    public MobType getMobType() {
        return MobType.UNDEFINED;
    }

    @Override
    public boolean isNoGravity() {
        return true;
    }

    @Override
    public boolean causeFallDamage(float fallDistance, float multiplier, DamageSource source) {
        return false;
    }

    @Override
    protected void checkFallDamage(double y, boolean onGround, BlockState state, BlockPos pos) {
    }

    public Vec3 getInterpolatedCenter(float partialTicks) {
        double x = Mth.lerp(partialTicks, this.xo, this.getX());
        double y = Mth.lerp(partialTicks, this.yo, this.getY());
        double z = Mth.lerp(partialTicks, this.zo, this.getZ());
        return new Vec3(x, y, z);
    }

    /**
     * Computes world-space positions of the 4 wing-mounted laser cannon muzzles.
     */
    public Vec3[] getQuadCannonMuzzles(float partialTicks) {
        Vec3 base = getInterpolatedCenter(partialTicks);
        float yaw = Mth.rotLerp(partialTicks, this.yBodyRotO, this.yBodyRot);
        float yawRad = yaw * Mth.DEG_TO_RAD;
        Vec3 forward = new Vec3(-Mth.sin(yawRad), 0.0, Mth.cos(yawRad)).normalize();
        Vec3 right = new Vec3(-forward.z, 0.0, forward.x);

        Vec3 upperLeft  = base.add(0.0, 1.45, 0.0).add(forward.scale(1.15)).subtract(right.scale(1.05));
        Vec3 upperRight = base.add(0.0, 1.45, 0.0).add(forward.scale(1.15)).add(right.scale(1.05));
        Vec3 lowerLeft  = base.add(0.0, 0.85, 0.0).add(forward.scale(1.22)).subtract(right.scale(0.88));
        Vec3 lowerRight = base.add(0.0, 0.85, 0.0).add(forward.scale(1.22)).add(right.scale(0.88));

        return new Vec3[]{upperLeft, upperRight, lowerLeft, lowerRight};
    }

    @Override
    public void aiStep() {
        super.aiStep();

        if (!this.level().isClientSide) {
            if (this.tickCount % 16 == 0) {
                this.level().playSound(null, this.getX(), this.getY() + 0.7, this.getZ(),
                        SoundEvents.BEACON_AMBIENT, SoundSource.HOSTILE, 0.55F, 1.05F);
            }
            if (this.getTarget() == null && this.getDeltaMovement().lengthSqr() < 0.02) {
                double hoverBob = Math.sin(this.tickCount * 0.11) * 0.020;
                this.setDeltaMovement(this.getDeltaMovement().x * 0.85, hoverBob, this.getDeltaMovement().z * 0.85);
            }
        } else {
            // Heavy anti-gravity plasma ring particles beneath the Destructor
            int count = (this.isBeamActive() || this.isCharging()) ? 3 : 1;
            for (int i = 0; i < count; i++) {
                double angle = this.random.nextDouble() * Math.PI * 2.0;
                double rad = 0.55 + this.random.nextDouble() * 0.70;
                double px = this.getX() + Math.cos(angle) * rad;
                double py = this.getY() + 0.15;
                double pz = this.getZ() + Math.sin(angle) * rad;

                ParticleOptions ember = ModParticles.ASTRO_EMBER.isPresent()
                        ? ModParticles.ASTRO_EMBER.get()
                        : ParticleTypes.FLAME;
                this.level().addParticle(ember, px, py, pz,
                        (this.random.nextDouble() - 0.5) * 0.04,
                        -0.05 - this.random.nextDouble() * 0.04,
                        (this.random.nextDouble() - 0.5) * 0.04);
            }

            // Impact sparks at the end of the continuous laser beam
            if (this.isBeamActive()) {
                Vec3 end = this.getBeamEnd();
                if (end.lengthSqr() > 1.0) {
                    ParticleOptions spark = ModParticles.ASTRO_SPARK.isPresent()
                            ? ModParticles.ASTRO_SPARK.get()
                            : ParticleTypes.FLAME;
                    for (int s = 0; s < 3; s++) {
                        this.level().addParticle(spark,
                                end.x + (this.random.nextDouble() - 0.5) * 0.35,
                                end.y + (this.random.nextDouble() - 0.5) * 0.35,
                                end.z + (this.random.nextDouble() - 0.5) * 0.35,
                                (this.random.nextDouble() - 0.5) * 0.25,
                                this.random.nextDouble() * 0.18,
                                (this.random.nextDouble() - 0.5) * 0.25);
                    }
                }
            }
        }
    }

    @Override
    protected SoundEvent getAmbientSound() {
        return SoundEvents.BEACON_AMBIENT;
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return SoundEvents.IRON_GOLEM_HURT;
    }

    @Override
    protected SoundEvent getDeathSound() {
        return SoundEvents.GENERIC_EXPLODE;
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "idle_controller", 0, state -> {
            state.getController().setAnimation(RawAnimation.begin().thenLoop("animation.astro_destructor.idle"));
            return PlayState.CONTINUE;
        }));
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return this.geoCache;
    }

    /**
     * AI Goal for Astro Destructor:
     * - Aggressive aerial strafing & warp dashes
     * - Sustained continuous quad-laser barrage ("드르르르륵") that strips invulnerability frames
     *   and applies rapid continuous damage every 2 ticks!
     */
    private static class DestructorContinuousBeamGoal extends Goal {
        private final AstroDestructorEntity destructor;
        private int cooldownTicks = 22;
        private int chargeTicks = 0;
        private int beamTicksLeft = 0;
        private int strafeDir = 1;
        private int strafeTimer = 0;
        private int warpCooldown = 50;
        private Vec3 aimPos = null;

        DestructorContinuousBeamGoal(AstroDestructorEntity destructor) {
            this.destructor = destructor;
            this.setFlags(EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK));
        }

        @Override
        public boolean canUse() {
            LivingEntity target = this.destructor.getTarget();
            return target != null && target.isAlive() && !IAstroUnit.isAstroUnit(target);
        }

        @Override
        public void stop() {
            this.destructor.setBeamActive(false);
            this.destructor.setCharging(false);
            this.chargeTicks = 0;
            this.beamTicksLeft = 0;
            this.aimPos = null;
        }

        @Override
        public void tick() {
            LivingEntity target = this.destructor.getTarget();
            if (target == null || !target.isAlive() || IAstroUnit.isAstroUnit(target)) {
                stop();
                return;
            }

            this.destructor.getLookControl().setLookAt(target, 40.0F, 40.0F);
            Vec3 toTarget = target.position().subtract(this.destructor.position());
            double dist = toTarget.length();
            Vec3 horizTo = new Vec3(toTarget.x, 0.0, toTarget.z);
            Vec3 horizNorm = horizTo.lengthSqr() > 1.0E-4 ? horizTo.normalize() : new Vec3(0.0, 0.0, 1.0);
            Vec3 right = new Vec3(-horizNorm.z, 0.0, horizNorm.x);

            this.strafeTimer--;
            if (this.strafeTimer <= 0) {
                this.strafeTimer = 24 + this.destructor.getRandom().nextInt(22);
                this.strafeDir = this.destructor.getRandom().nextBoolean() ? 1 : -1;
            }

            // Short warp dash if target is very far (> 28 blocks)
            if (this.warpCooldown > 0) {
                this.warpCooldown--;
            } else if (dist > 28.0 && this.beamTicksLeft <= 0 && this.destructor.level() instanceof ServerLevel serverLevel) {
                this.warpCooldown = 70;
                Vec3 warpStart = this.destructor.position().add(0.0, 1.0, 0.0);
                Vec3 dashStep = horizNorm.scale(Math.min(11.0, dist - 15.0)).add(right.scale(this.strafeDir * 3.5));
                Vec3 warpDest = this.destructor.position().add(dashStep);
                BlockPos destBlock = BlockPos.containing(warpDest.x, warpDest.y + 1.0, warpDest.z);
                if (serverLevel.isEmptyBlock(destBlock) && serverLevel.isEmptyBlock(destBlock.above())) {
                    this.destructor.teleportTo(warpDest.x, warpDest.y, warpDest.z);
                    serverLevel.playSound(null, warpStart.x, warpStart.y, warpStart.z,
                            SoundEvents.WARDEN_SONIC_BOOM, SoundSource.HOSTILE, 1.1F, 1.35F);
                    if (ModNetwork.CHANNEL != null) {
                        ModNetwork.CHANNEL.send(
                                PacketDistributor.TRACKING_ENTITY.with(() -> this.destructor),
                                new WarpShockwavePacket(warpDest.x, warpDest.y + 0.8, warpDest.z, 3.6F, 10, false)
                        );
                    }
                }
            }

            double desiredY = target.getY() + 2.8;
            double dy = Mth.clamp((desiredY - this.destructor.getY()) * 0.16, -0.38, 0.42);

            double forwardFactor = 0.0;
            if (dist > 21.0) {
                forwardFactor = 0.52;
            } else if (dist < 10.5) {
                forwardFactor = -0.38;
            }

            Vec3 desiredVel = horizNorm.scale(forwardFactor)
                    .add(right.scale(this.strafeDir * 0.34))
                    .add(0.0, dy, 0.0);
            this.destructor.setDeltaMovement(this.destructor.getDeltaMovement().lerp(desiredVel, 0.28));

            float targetYaw = (float) (Mth.atan2(horizNorm.z, horizNorm.x) * Mth.RAD_TO_DEG) - 90.0F;
            this.destructor.setYRot(targetYaw);
            this.destructor.yBodyRot = targetYaw;
            this.destructor.yHeadRot = targetYaw;

            Vec3 trueTargetCenter = target.position().add(0.0, target.getBbHeight() * 0.52, 0.0);
            if (this.aimPos == null) {
                this.aimPos = trueTargetCenter;
            }

            boolean canSee = this.destructor.getSensing().hasLineOfSight(target);

            if (this.beamTicksLeft > 0) {
                this.beamTicksLeft--;
                this.destructor.setCharging(false);
                this.destructor.setBeamActive(true);

                // Smoothly track the target so continuous beam sweeps across the player
                this.aimPos = this.aimPos.lerp(trueTargetCenter, 0.38);
                fireContinuousBeamStep(target, this.aimPos);

                if (this.beamTicksLeft <= 0) {
                    this.destructor.setBeamActive(false);
                    this.cooldownTicks = 34;
                }
            } else if (this.chargeTicks > 0) {
                this.chargeTicks--;
                this.destructor.setCharging(true);
                this.destructor.setBeamActive(false);
                this.aimPos = this.aimPos.lerp(trueTargetCenter, 0.45);

                if (this.chargeTicks <= 0) {
                    this.destructor.setCharging(false);
                    this.beamTicksLeft = 44; // 2.2 seconds of continuous rapid-ticking laser barrage
                    this.destructor.setBeamActive(true);
                }
            } else {
                this.destructor.setCharging(false);
                this.destructor.setBeamActive(false);
                if (this.cooldownTicks > 0) {
                    this.cooldownTicks--;
                } else if (canSee && dist <= 46.0) {
                    this.chargeTicks = 14;
                    this.aimPos = trueTargetCenter;
                    this.destructor.setCharging(true);
                    this.destructor.level().playSound(null,
                            this.destructor.getX(), this.destructor.getY() + 1.1, this.destructor.getZ(),
                            SoundEvents.BEACON_ACTIVATE, SoundSource.HOSTILE, 1.05F, 1.75F);
                }
            }
        }

        private void fireContinuousBeamStep(LivingEntity primaryTarget, Vec3 desiredAim) {
            if (!(this.destructor.level() instanceof ServerLevel serverLevel)) {
                return;
            }

            Vec3 origin = this.destructor.position().add(0.0, 1.15, 0.0);
            Vec3 toAim = desiredAim.subtract(origin);
            double maxRange = 48.0;
            Vec3 dir = toAim.lengthSqr() > 1.0E-4 ? toAim.normalize() : this.destructor.getLookAngle().normalize();
            Vec3 rayEnd = origin.add(dir.scale(maxRange));

            // Check block occlusion first
            BlockHitResult blockHit = serverLevel.clip(new ClipContext(
                    origin, rayEnd, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this.destructor
            ));
            Vec3 actualEnd = blockHit.getType() != HitResult.Type.MISS ? blockHit.getLocation() : rayEnd;

            // Check entity intersection along the beam ray (ignoring all IAstroUnit allies)
            AABB searchBox = new AABB(origin, actualEnd).inflate(1.25);
            List<LivingEntity> candidates = serverLevel.getEntitiesOfClass(
                    LivingEntity.class,
                    searchBox,
                    e -> e != this.destructor && e.isAlive() && !e.isSpectator() && !IAstroUnit.isAstroUnit(e)
            );

            LivingEntity hitEntity = null;
            double bestDistSq = origin.distanceToSqr(actualEnd);

            for (LivingEntity cand : candidates) {
                AABB box = cand.getBoundingBox().inflate(0.55);
                Optional<Vec3> hitPt = box.clip(origin, actualEnd);
                if (hitPt.isPresent()) {
                    double dSq = origin.distanceToSqr(hitPt.get());
                    if (dSq < bestDistSq) {
                        bestDistSq = dSq;
                        hitEntity = cand;
                        actualEnd = hitPt.get();
                    }
                }
            }

            this.destructor.setBeamEnd(actualEnd);

            // Rapid "드르르르륵" machine-gun laser crackle sound & damage pulse every 2 ticks!
            if (this.destructor.tickCount % 2 == 0) {
                serverLevel.playSound(null, origin.x, origin.y, origin.z,
                        SoundEvents.GUARDIAN_ATTACK, SoundSource.HOSTILE, 0.90F, 1.85F);
                serverLevel.playSound(null, actualEnd.x, actualEnd.y, actualEnd.z,
                        SoundEvents.BLAZE_SHOOT, SoundSource.HOSTILE, 0.55F, 1.95F);

                ParticleOptions spark = ModParticles.ASTRO_SPARK.isPresent()
                        ? ModParticles.ASTRO_SPARK.get()
                        : ParticleTypes.FLAME;
                serverLevel.sendParticles(spark, actualEnd.x, actualEnd.y, actualEnd.z, 8, 0.22, 0.22, 0.22, 0.16);
                serverLevel.sendParticles(ParticleTypes.FLAME, actualEnd.x, actualEnd.y, actualEnd.z, 5, 0.16, 0.16, 0.16, 0.08);

                if (hitEntity != null && !IAstroUnit.isAstroUnit(hitEntity)) {
                    if (hitEntity instanceof ServerPlayer sp
                            && AstroFlightHandler.tryAbsorbIncomingLaser(sp, origin, 8.5F)) {
                        return;
                    }
                    // Strip invulnerability frames BEFORE and AFTER hurt() so continuous beam deals rapid "드르르르륵" damage!
                    hitEntity.invulnerableTime = 0;
                    hitEntity.hurt(this.destructor.damageSources().mobAttack(this.destructor), CONTINUOUS_BEAM_TICK_DAMAGE);
                    hitEntity.invulnerableTime = 0;
                }
            }
        }
    }
}
