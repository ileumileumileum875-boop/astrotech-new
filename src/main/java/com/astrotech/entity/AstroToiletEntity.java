package com.astrotech.entity;

import com.astrotech.init.ModParticles;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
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
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.core.animation.AnimationController;
import software.bernie.geckolib.core.animation.RawAnimation;
import software.bernie.geckolib.core.object.PlayState;
import software.bernie.geckolib.util.GeckoLibUtil;

import java.util.EnumSet;

public class AstroToiletEntity extends Monster implements GeoEntity, IAstroUnit {

    private static final EntityDataAccessor<Boolean> DATA_FIRING_LASER =
            SynchedEntityData.defineId(AstroToiletEntity.class, EntityDataSerializers.BOOLEAN);

    private final AnimatableInstanceCache geoCache = GeckoLibUtil.createInstanceCache(this);

    public AstroToiletEntity(EntityType<? extends Monster> type, Level level) {
        super(type, level);
        this.moveControl = new FlyingMoveControl(this, 24, true);
        this.setNoGravity(true);
        this.xpReward = 25;
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes()
                .add(Attributes.MAX_HEALTH, 120.0D)
                .add(Attributes.MOVEMENT_SPEED, 0.36D)
                .add(Attributes.FLYING_SPEED, 0.58D)
                .add(Attributes.ATTACK_DAMAGE, 8.0D)
                .add(Attributes.ARMOR, 8.0D)
                .add(Attributes.KNOCKBACK_RESISTANCE, 0.35D)
                .add(Attributes.FOLLOW_RANGE, 48.0D);
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        this.entityData.define(DATA_FIRING_LASER, false);
    }

    public boolean isFiringLaser() {
        return this.entityData.get(DATA_FIRING_LASER);
    }

    public void setFiringLaser(boolean firing) {
        this.entityData.set(DATA_FIRING_LASER, firing);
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
        this.goalSelector.addGoal(1, new AstroHoverAndLaserGoal(this));
        this.goalSelector.addGoal(2, new WaterAvoidingRandomFlyingGoal(this, 1.0D));
        this.goalSelector.addGoal(3, new LookAtPlayerGoal(this, Player.class, 18.0F));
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

    @Override
    public void aiStep() {
        super.aiStep();

        if (!this.level().isClientSide) {
            if (this.tickCount % 18 == 0) {
                this.level().playSound(null, this.getX(), this.getY() + 0.5, this.getZ(),
                        SoundEvents.BEACON_AMBIENT, SoundSource.HOSTILE, 0.42F, 1.35F);
            }
            if (this.getTarget() == null && this.getDeltaMovement().lengthSqr() < 0.02) {
                double hoverBob = Math.sin(this.tickCount * 0.12) * 0.018;
                this.setDeltaMovement(this.getDeltaMovement().x * 0.85, hoverBob, this.getDeltaMovement().z * 0.85);
            }
        } else {
            if (this.tickCount % 2 == 0) {
                double angle = this.random.nextDouble() * Math.PI * 2.0;
                double rad = 0.35 + this.random.nextDouble() * 0.45;
                double px = this.getX() + Math.cos(angle) * rad;
                double py = this.getY() + 0.12;
                double pz = this.getZ() + Math.sin(angle) * rad;

                ParticleOptions ember = ModParticles.ASTRO_EMBER.isPresent()
                        ? ModParticles.ASTRO_EMBER.get()
                        : ParticleTypes.FLAME;
                this.level().addParticle(ember, px, py, pz,
                        (this.random.nextDouble() - 0.5) * 0.03,
                        -0.04 - this.random.nextDouble() * 0.03,
                        (this.random.nextDouble() - 0.5) * 0.03);
            }
        }
    }

    public void fireAstroLaserAt(LivingEntity target) {
        float bodyYawRad = this.yBodyRot * Mth.DEG_TO_RAD;
        Vec3 forward = new Vec3(-Mth.sin(bodyYawRad), 0.0, Mth.cos(bodyYawRad)).normalize();
        Vec3 muzzlePos = new Vec3(this.getX(), this.getY() + 0.92, this.getZ()).add(forward.scale(0.78));

        Vec3 targetCenter = target.position().add(0.0, target.getBbHeight() * 0.52, 0.0);
        Vec3 predicted = targetCenter.add(target.getDeltaMovement().scale(3.0));
        Vec3 dir = predicted.subtract(muzzlePos);
        if (dir.lengthSqr() < 1.0E-4) {
            dir = forward;
        } else {
            dir = dir.normalize();
        }

        AstroLaserEntity laser = new AstroLaserEntity(this.level(), this, muzzlePos, dir);
        this.level().addFreshEntity(laser);

        this.level().playSound(null, muzzlePos.x, muzzlePos.y, muzzlePos.z,
                SoundEvents.GUARDIAN_ATTACK, SoundSource.HOSTILE, 1.15F, 1.55F);
        this.level().playSound(null, muzzlePos.x, muzzlePos.y, muzzlePos.z,
                SoundEvents.BLAZE_SHOOT, SoundSource.HOSTILE, 0.75F, 1.75F);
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
            state.getController().setAnimation(RawAnimation.begin().thenLoop("animation.astro_toilet.idle"));
            return PlayState.CONTINUE;
        }));
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return this.geoCache;
    }

    private static class AstroHoverAndLaserGoal extends Goal {
        private final AstroToiletEntity astro;
        private int attackCooldown = 20;
        private int burstShotsLeft = 0;
        private int burstDelay = 0;
        private int strafeDir = 1;
        private int strafeTimer = 0;

        AstroHoverAndLaserGoal(AstroToiletEntity astro) {
            this.astro = astro;
            this.setFlags(EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK));
        }

        @Override
        public boolean canUse() {
            LivingEntity target = this.astro.getTarget();
            return target != null && target.isAlive() && !IAstroUnit.isAstroUnit(target);
        }

        @Override
        public void stop() {
            this.astro.setFiringLaser(false);
            this.burstShotsLeft = 0;
        }

        @Override
        public void tick() {
            LivingEntity target = this.astro.getTarget();
            if (target == null || !target.isAlive() || IAstroUnit.isAstroUnit(target)) {
                this.astro.setFiringLaser(false);
                return;
            }

            this.astro.getLookControl().setLookAt(target, 35.0F, 35.0F);
            Vec3 toTarget = target.position().subtract(this.astro.position());
            double dist = toTarget.length();
            Vec3 horizTo = new Vec3(toTarget.x, 0.0, toTarget.z);
            Vec3 horizNorm = horizTo.lengthSqr() > 1.0E-4 ? horizTo.normalize() : new Vec3(0.0, 0.0, 1.0);
            Vec3 right = new Vec3(-horizNorm.z, 0.0, horizNorm.x);

            this.strafeTimer--;
            if (this.strafeTimer <= 0) {
                this.strafeTimer = 28 + this.astro.getRandom().nextInt(25);
                this.strafeDir = this.astro.getRandom().nextBoolean() ? 1 : -1;
            }

            double desiredY = target.getY() + 2.4;
            double dy = Mth.clamp((desiredY - this.astro.getY()) * 0.14, -0.32, 0.36);

            double forwardFactor = 0.0;
            if (dist > 19.0) {
                forwardFactor = 0.44;
            } else if (dist < 9.5) {
                forwardFactor = -0.34;
            }

            Vec3 desiredVel = horizNorm.scale(forwardFactor)
                    .add(right.scale(this.strafeDir * 0.28))
                    .add(0.0, dy, 0.0);

            Vec3 blendedVel = this.astro.getDeltaMovement().lerp(desiredVel, 0.25);
            this.astro.setDeltaMovement(blendedVel);

            float targetYaw = (float) (Mth.atan2(horizNorm.z, horizNorm.x) * Mth.RAD_TO_DEG) - 90.0F;
            this.astro.setYRot(targetYaw);
            this.astro.yBodyRot = targetYaw;
            this.astro.yHeadRot = targetYaw;

            boolean canSee = this.astro.getSensing().hasLineOfSight(target);
            if (this.burstShotsLeft > 0) {
                this.astro.setFiringLaser(true);
                if (--this.burstDelay <= 0) {
                    this.astro.fireAstroLaserAt(target);
                    this.burstShotsLeft--;
                    this.burstDelay = 4;
                    if (this.burstShotsLeft <= 0) {
                        this.astro.setFiringLaser(false);
                        this.attackCooldown = 36;
                    }
                }
            } else {
                if (this.attackCooldown > 0) {
                    this.attackCooldown--;
                    this.astro.setFiringLaser(this.attackCooldown <= 8 && canSee && dist <= 40.0);
                    if (this.attackCooldown == 8 && canSee && dist <= 40.0) {
                        this.astro.level().playSound(null, this.astro.getX(), this.astro.getY() + 0.9, this.astro.getZ(),
                                SoundEvents.BEACON_ACTIVATE, SoundSource.HOSTILE, 0.75F, 1.90F);
                    }
                } else if (canSee && dist <= 42.0) {
                    this.burstShotsLeft = 3;
                    this.burstDelay = 1;
                }
            }
        }
    }
}
