package com.astrotech.entity;

import com.astrotech.event.AstroFlightHandler;
import com.astrotech.init.ModEntities;
import com.astrotech.init.ModParticles;
import com.astrotech.network.ModNetwork;
import com.astrotech.network.WarpShockwavePacket;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.BossEvent;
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

public class AstroCarrierEntity extends Monster implements GeoEntity, IAstroUnit {

    private static final EntityDataAccessor<Boolean> DATA_TRI_BEAM_ACTIVE =
            SynchedEntityData.defineId(AstroCarrierEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> DATA_CHARGING =
            SynchedEntityData.defineId(AstroCarrierEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Float> DATA_BEAM_END_X =
            SynchedEntityData.defineId(AstroCarrierEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_BEAM_END_Y =
            SynchedEntityData.defineId(AstroCarrierEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_BEAM_END_Z =
            SynchedEntityData.defineId(AstroCarrierEntity.class, EntityDataSerializers.FLOAT);

    public static final float TRI_LASER_TICK_DAMAGE = 5.5F; // Applied every 2 ticks with invulnerableTime = 0

    private final AnimatableInstanceCache geoCache = GeckoLibUtil.createInstanceCache(this);
    private final ServerBossEvent bossEvent = new ServerBossEvent(
            this.getDisplayName(),
            BossEvent.BossBarColor.YELLOW,
            BossEvent.BossBarOverlay.NOTCHED_10
    );

    public AstroCarrierEntity(EntityType<? extends Monster> type, Level level) {
        super(type, level);
        this.moveControl = new FlyingMoveControl(this, 16, true);
        this.setNoGravity(true);
        this.xpReward = 250;
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes()
                .add(Attributes.MAX_HEALTH, 850.0D)
                .add(Attributes.MOVEMENT_SPEED, 0.28D)
                .add(Attributes.FLYING_SPEED, 0.44D)
                .add(Attributes.ATTACK_DAMAGE, 18.0D)
                .add(Attributes.ARMOR, 20.0D)
                .add(Attributes.ARMOR_TOUGHNESS, 8.0D)
                .add(Attributes.KNOCKBACK_RESISTANCE, 0.95D)
                .add(Attributes.FOLLOW_RANGE, 80.0D);
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        this.entityData.define(DATA_TRI_BEAM_ACTIVE, false);
        this.entityData.define(DATA_CHARGING, false);
        this.entityData.define(DATA_BEAM_END_X, 0.0F);
        this.entityData.define(DATA_BEAM_END_Y, 0.0F);
        this.entityData.define(DATA_BEAM_END_Z, 0.0F);
    }

    public boolean isTriBeamActive() {
        return this.entityData.get(DATA_TRI_BEAM_ACTIVE);
    }

    public void setTriBeamActive(boolean active) {
        this.entityData.set(DATA_TRI_BEAM_ACTIVE, active);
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
    public void setCustomName(@Nullable Component name) {
        super.setCustomName(name);
        this.bossEvent.setName(this.getDisplayName());
    }

    @Override
    public void startSeenByPlayer(ServerPlayer player) {
        super.startSeenByPlayer(player);
        this.bossEvent.addPlayer(player);
    }

    @Override
    public void stopSeenByPlayer(ServerPlayer player) {
        super.stopSeenByPlayer(player);
        this.bossEvent.removePlayer(player);
    }

    @Override
    protected void customServerAiStep() {
        super.customServerAiStep();
        this.bossEvent.setProgress(this.getHealth() / this.getMaxHealth());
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
        this.goalSelector.addGoal(1, new CarrierFortressCombatGoal(this));
        this.goalSelector.addGoal(2, new WaterAvoidingRandomFlyingGoal(this, 0.85D));
        this.goalSelector.addGoal(3, new LookAtPlayerGoal(this, Player.class, 32.0F));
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
     * World-space muzzle centers of the 3 colossal lower-deck laser cannons
     * (Left-Lower, Right-Lower, and Center-Bottom triangular layout matching the reference).
     */
    public Vec3[] getTriColossalCannonMuzzles(float partialTicks) {
        Vec3 base = getInterpolatedCenter(partialTicks);
        float yaw = Mth.rotLerp(partialTicks, this.yBodyRotO, this.yBodyRot);
        float yawRad = yaw * Mth.DEG_TO_RAD;
        Vec3 forward = new Vec3(-Mth.sin(yawRad), 0.0, Mth.cos(yawRad)).normalize();
        Vec3 right = new Vec3(-forward.z, 0.0, forward.x);

        Vec3 leftCannon   = base.add(0.0, 2.35, 0.0).add(forward.scale(3.45)).subtract(right.scale(3.15));
        Vec3 rightCannon  = base.add(0.0, 2.35, 0.0).add(forward.scale(3.45)).add(right.scale(3.15));
        Vec3 bottomCannon = base.add(0.0, 0.95, 0.0).add(forward.scale(3.65));

        return new Vec3[]{leftCannon, rightCannon, bottomCannon};
    }

    /**
     * World-space eye positions for secondary red-orange eye laser beams.
     */
    public Vec3[] getEyeMuzzles(float partialTicks) {
        Vec3 base = getInterpolatedCenter(partialTicks);
        float yaw = Mth.rotLerp(partialTicks, this.yBodyRotO, this.yBodyRot);
        float yawRad = yaw * Mth.DEG_TO_RAD;
        Vec3 forward = new Vec3(-Mth.sin(yawRad), 0.0, Mth.cos(yawRad)).normalize();
        Vec3 right = new Vec3(-forward.z, 0.0, forward.x);

        Vec3 leftEye  = base.add(0.0, 6.45, 0.0).add(forward.scale(1.95)).subtract(right.scale(0.55));
        Vec3 rightEye = base.add(0.0, 6.45, 0.0).add(forward.scale(1.95)).add(right.scale(0.55));
        return new Vec3[]{leftEye, rightEye};
    }

    @Override
    public void aiStep() {
        super.aiStep();

        if (!this.level().isClientSide) {
            if (this.tickCount % 22 == 0) {
                this.level().playSound(null, this.getX(), this.getY() + 2.5, this.getZ(),
                        SoundEvents.BEACON_AMBIENT, SoundSource.HOSTILE, 1.35F, 0.62F);
            }
            if (this.getTarget() == null && this.getDeltaMovement().lengthSqr() < 0.02) {
                double hoverBob = Math.sin(this.tickCount * 0.07) * 0.016;
                this.setDeltaMovement(this.getDeltaMovement().x * 0.88, hoverBob, this.getDeltaMovement().z * 0.88);
            }
        } else {
            // Massive underbelly anti-gravity plasma ring particles
            int count = (this.isTriBeamActive() || this.isCharging()) ? 6 : 3;
            for (int i = 0; i < count; i++) {
                double angle = this.random.nextDouble() * Math.PI * 2.0;
                double rad = 1.6 + this.random.nextDouble() * 2.2;
                double px = this.getX() + Math.cos(angle) * rad;
                double py = this.getY() + 0.35;
                double pz = this.getZ() + Math.sin(angle) * rad;

                ParticleOptions ember = ModParticles.ASTRO_EMBER.isPresent()
                        ? ModParticles.ASTRO_EMBER.get()
                        : ParticleTypes.FLAME;
                this.level().addParticle(ember, px, py, pz,
                        (this.random.nextDouble() - 0.5) * 0.08,
                        -0.08 - this.random.nextDouble() * 0.06,
                        (this.random.nextDouble() - 0.5) * 0.08);
            }

            if (this.isTriBeamActive()) {
                Vec3 end = this.getBeamEnd();
                if (end.lengthSqr() > 1.0) {
                    ParticleOptions spark = ModParticles.ASTRO_SPARK.isPresent()
                            ? ModParticles.ASTRO_SPARK.get()
                            : ParticleTypes.FLAME;
                    for (int s = 0; s < 6; s++) {
                        this.level().addParticle(spark,
                                end.x + (this.random.nextDouble() - 0.5) * 1.4,
                                end.y + (this.random.nextDouble() - 0.5) * 1.4,
                                end.z + (this.random.nextDouble() - 0.5) * 1.4,
                                (this.random.nextDouble() - 0.5) * 0.45,
                                this.random.nextDouble() * 0.35,
                                (this.random.nextDouble() - 0.5) * 0.45);
                    }
                    this.level().addParticle(ParticleTypes.EXPLOSION,
                            end.x + (this.random.nextDouble() - 0.5) * 1.2,
                            end.y + 0.3,
                            end.z + (this.random.nextDouble() - 0.5) * 1.2,
                            0.0, 0.0, 0.0);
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
            state.getController().setAnimation(RawAnimation.begin().thenLoop("animation.astro_carrier.idle"));
            return PlayState.CONTINUE;
        }));
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return this.geoCache;
    }

    /**
     * AI Goal for Astro Carrier:
     * 1) Hovers majestically above the battlefield like an orbital warship.
     * 2) Fires 3 colossal scorching beams + eye lasers simultaneously with rapid no-iframe multi-hit damage
     *    and scorching ground explosions.
     * 3) Deploys Astro Toilet Interceptors from its side hangars when escorts are low.
     */
    private static class CarrierFortressCombatGoal extends Goal {
        private final AstroCarrierEntity carrier;
        private int beamCooldown = 36;
        private int chargeTicks = 0;
        private int beamTicksLeft = 0;
        private int deployCooldown = 60;
        private int strafeDir = 1;
        private int strafeTimer = 0;
        private Vec3 aimPos = null;

        CarrierFortressCombatGoal(AstroCarrierEntity carrier) {
            this.carrier = carrier;
            this.setFlags(EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK));
        }

        @Override
        public boolean canUse() {
            LivingEntity target = this.carrier.getTarget();
            return target != null && target.isAlive() && !IAstroUnit.isAstroUnit(target);
        }

        @Override
        public void stop() {
            this.carrier.setTriBeamActive(false);
            this.carrier.setCharging(false);
            this.chargeTicks = 0;
            this.beamTicksLeft = 0;
            this.aimPos = null;
        }

        @Override
        public void tick() {
            LivingEntity target = this.carrier.getTarget();
            if (target == null || !target.isAlive() || IAstroUnit.isAstroUnit(target)) {
                stop();
                return;
            }

            this.carrier.getLookControl().setLookAt(target, 22.0F, 22.0F);
            Vec3 toTarget = target.position().subtract(this.carrier.position());
            double dist = toTarget.length();
            Vec3 horizTo = new Vec3(toTarget.x, 0.0, toTarget.z);
            Vec3 horizNorm = horizTo.lengthSqr() > 1.0E-4 ? horizTo.normalize() : new Vec3(0.0, 0.0, 1.0);
            Vec3 right = new Vec3(-horizNorm.z, 0.0, horizNorm.x);

            this.strafeTimer--;
            if (this.strafeTimer <= 0) {
                this.strafeTimer = 45 + this.carrier.getRandom().nextInt(35);
                this.strafeDir = this.carrier.getRandom().nextBoolean() ? 1 : -1;
            }

            // Carrier hovers high above the target (around +8.5 blocks altitude)
            double desiredY = target.getY() + 8.5;
            double dy = Mth.clamp((desiredY - this.carrier.getY()) * 0.10, -0.25, 0.28);

            // Maintain broadside bombardment distance (20..34 blocks)
            double forwardFactor = 0.0;
            if (dist > 34.0) {
                forwardFactor = 0.32;
            } else if (dist < 18.0) {
                forwardFactor = -0.22;
            }

            Vec3 desiredVel = horizNorm.scale(forwardFactor)
                    .add(right.scale(this.strafeDir * 0.18))
                    .add(0.0, dy, 0.0);
            this.carrier.setDeltaMovement(this.carrier.getDeltaMovement().lerp(desiredVel, 0.18));

            float targetYaw = (float) (Mth.atan2(horizNorm.z, horizNorm.x) * Mth.RAD_TO_DEG) - 90.0F;
            float currentYaw = this.carrier.getYRot();
            float smoothYaw = Mth.rotLerp(0.14F, currentYaw, targetYaw);
            this.carrier.setYRot(smoothYaw);
            this.carrier.yBodyRot = smoothYaw;
            this.carrier.yHeadRot = smoothYaw;

            // Hangar Interceptor Deployment
            if (this.deployCooldown > 0) {
                this.deployCooldown--;
            } else if (this.carrier.level() instanceof ServerLevel serverLevel && dist <= 72.0) {
                deployAstroInterceptors(serverLevel, target, right);
                this.deployCooldown = 260; // Every 13 seconds if escorts < 4
            }

            Vec3 trueTargetCenter = target.position().add(0.0, target.getBbHeight() * 0.5, 0.0);
            if (this.aimPos == null) {
                this.aimPos = trueTargetCenter;
            }

            boolean canSee = this.carrier.getSensing().hasLineOfSight(target);

            if (this.beamTicksLeft > 0) {
                this.beamTicksLeft--;
                this.carrier.setCharging(false);
                this.carrier.setTriBeamActive(true);

                // Heavy sweeping beam tracks the target smoothly
                this.aimPos = this.aimPos.lerp(trueTargetCenter, 0.24);
                fireTriColossalBeamsStep(this.aimPos);

                if (this.beamTicksLeft <= 0) {
                    this.carrier.setTriBeamActive(false);
                    this.beamCooldown = 50;
                }
            } else if (this.chargeTicks > 0) {
                this.chargeTicks--;
                this.carrier.setCharging(true);
                this.carrier.setTriBeamActive(false);
                this.aimPos = this.aimPos.lerp(trueTargetCenter, 0.35);

                if (this.chargeTicks <= 0) {
                    this.carrier.setCharging(false);
                    this.beamTicksLeft = 56; // 2.8 seconds of colossal Tri-Laser devastation
                    this.carrier.setTriBeamActive(true);
                    if (this.carrier.level() instanceof ServerLevel sl) {
                        sl.playSound(null, this.carrier.getX(), this.carrier.getY() + 2.5, this.carrier.getZ(),
                                SoundEvents.WARDEN_SONIC_BOOM, SoundSource.HOSTILE, 2.2F, 0.55F);
                    }
                }
            } else {
                this.carrier.setCharging(false);
                this.carrier.setTriBeamActive(false);
                if (this.beamCooldown > 0) {
                    this.beamCooldown--;
                } else if (canSee && dist <= 72.0) {
                    this.chargeTicks = 22;
                    this.aimPos = trueTargetCenter;
                    this.carrier.setCharging(true);
                    this.carrier.level().playSound(null,
                            this.carrier.getX(), this.carrier.getY() + 2.5, this.carrier.getZ(),
                            SoundEvents.BEACON_ACTIVATE, SoundSource.HOSTILE, 1.65F, 0.85F);
                }
            }
        }

        private void deployAstroInterceptors(ServerLevel level, LivingEntity target, Vec3 right) {
            List<AstroToiletEntity> nearbyEscorts = level.getEntitiesOfClass(
                    AstroToiletEntity.class,
                    this.carrier.getBoundingBox().inflate(48.0)
            );
            if (nearbyEscorts.size() >= 4) {
                return;
            }

            level.playSound(null, this.carrier.getX(), this.carrier.getY() + 2.5, this.carrier.getZ(),
                    SoundEvents.WARDEN_SONIC_BOOM, SoundSource.HOSTILE, 1.5F, 1.25F);

            for (int side : new int[]{-1, 1}) {
                Vec3 spawnPos = this.carrier.position()
                        .add(0.0, 2.2, 0.0)
                        .add(right.scale(side * 4.8));

                AstroToiletEntity interceptor = ModEntities.ASTRO_TOILET.get().create(level);
                if (interceptor != null) {
                    interceptor.moveTo(spawnPos.x, spawnPos.y, spawnPos.z, this.carrier.getYRot(), 0.0F);
                    interceptor.setDeltaMovement(right.scale(side * 0.65).add(0.0, -0.15, 0.0));
                    interceptor.setTarget(target);
                    level.addFreshEntity(interceptor);

                    if (ModNetwork.CHANNEL != null) {
                        ModNetwork.CHANNEL.send(
                                PacketDistributor.TRACKING_ENTITY.with(() -> this.carrier),
                                new WarpShockwavePacket(spawnPos.x, spawnPos.y, spawnPos.z, 3.2F, 10, false)
                        );
                    }
                }
            }
        }

        private void fireTriColossalBeamsStep(Vec3 desiredAim) {
            if (!(this.carrier.level() instanceof ServerLevel serverLevel)) {
                return;
            }

            Vec3 origin = this.carrier.position().add(0.0, 2.2, 0.0);
            Vec3 toAim = desiredAim.subtract(origin);
            double maxRange = 76.0;
            Vec3 dir = toAim.lengthSqr() > 1.0E-4 ? toAim.normalize() : this.carrier.getLookAngle().normalize();
            Vec3 rayEnd = origin.add(dir.scale(maxRange));

            BlockHitResult blockHit = serverLevel.clip(new ClipContext(
                    origin, rayEnd, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this.carrier
            ));
            Vec3 actualEnd = blockHit.getType() != HitResult.Type.MISS ? blockHit.getLocation() : rayEnd;

            // Wide cylindrical beam sweep (radius ~2.2 blocks) hitting all non-Astro entities along the path
            AABB searchBox = new AABB(origin, actualEnd).inflate(2.6);
            List<LivingEntity> candidates = serverLevel.getEntitiesOfClass(
                    LivingEntity.class,
                    searchBox,
                    e -> e != this.carrier && e.isAlive() && !e.isSpectator() && !IAstroUnit.isAstroUnit(e)
            );

            Vec3 closestEntityHit = null;
            double closestDistSq = origin.distanceToSqr(actualEnd);

            for (LivingEntity cand : candidates) {
                AABB expandedBox = cand.getBoundingBox().inflate(1.55);
                Optional<Vec3> hitPt = expandedBox.clip(origin, actualEnd);
                if (hitPt.isPresent()) {
                    double dSq = origin.distanceToSqr(hitPt.get());
                    if (dSq < closestDistSq) {
                        closestDistSq = dSq;
                        closestEntityHit = hitPt.get();
                    }
                }
            }

            if (closestEntityHit != null) {
                actualEnd = closestEntityHit;
            }

            this.carrier.setBeamEnd(actualEnd);

            // Rapid multi-hit scorch & explosion every 2 ticks with invulnerableTime = 0
            if (this.carrier.tickCount % 2 == 0) {
                serverLevel.playSound(null, origin.x, origin.y, origin.z,
                        SoundEvents.GUARDIAN_ATTACK, SoundSource.HOSTILE, 1.45F, 0.72F);
                serverLevel.playSound(null, actualEnd.x, actualEnd.y, actualEnd.z,
                        SoundEvents.GENERIC_EXPLODE, SoundSource.HOSTILE, 0.95F, 1.15F);

                ParticleOptions spark = ModParticles.ASTRO_SPARK.isPresent()
                        ? ModParticles.ASTRO_SPARK.get()
                        : ParticleTypes.FLAME;
                serverLevel.sendParticles(spark, actualEnd.x, actualEnd.y, actualEnd.z, 22, 0.85, 0.85, 0.85, 0.28);
                serverLevel.sendParticles(ParticleTypes.FLAME, actualEnd.x, actualEnd.y, actualEnd.z, 14, 0.75, 0.75, 0.75, 0.16);
                serverLevel.sendParticles(ParticleTypes.EXPLOSION, actualEnd.x, actualEnd.y + 0.3, actualEnd.z, 2, 0.45, 0.45, 0.45, 0.02);

                // Damage all non-Astro targets inside the impact zone AND along the beam cylinder
                AABB impactZone = new AABB(actualEnd, actualEnd).inflate(2.8);
                List<LivingEntity> victims = serverLevel.getEntitiesOfClass(
                        LivingEntity.class,
                        impactZone,
                        e -> e != this.carrier && e.isAlive() && !e.isSpectator() && !IAstroUnit.isAstroUnit(e)
                );

                for (LivingEntity victim : victims) {
                    if (victim instanceof ServerPlayer sp
                            && AstroFlightHandler.tryAbsorbIncomingLaser(sp, origin, 14.0F)) {
                        continue;
                    }
                    victim.invulnerableTime = 0;
                    victim.hurt(this.carrier.damageSources().mobAttack(this.carrier), TRI_LASER_TICK_DAMAGE);
                    victim.invulnerableTime = 0;
                }
            }
        }
    }
}
