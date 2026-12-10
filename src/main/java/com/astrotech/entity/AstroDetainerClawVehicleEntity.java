package com.astrotech.entity;

import com.astrotech.event.AstroFlightHandler;
import com.astrotech.init.ModParticles;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.core.animation.AnimationController;
import software.bernie.geckolib.core.animation.RawAnimation;
import software.bernie.geckolib.core.object.PlayState;
import software.bernie.geckolib.util.GeckoLibUtil;

import java.util.Comparator;
import java.util.List;

public class AstroDetainerClawVehicleEntity extends Mob implements GeoEntity {

    private static final EntityDataAccessor<Boolean> DATA_BOOST_ACTIVE =
            SynchedEntityData.defineId(AstroDetainerClawVehicleEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> DATA_CLAW_AIM =
            SynchedEntityData.defineId(AstroDetainerClawVehicleEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> DATA_CLAW_CHARGING =
            SynchedEntityData.defineId(AstroDetainerClawVehicleEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> DATA_CLAW_FIRING =
            SynchedEntityData.defineId(AstroDetainerClawVehicleEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> DATA_CLAW_ABSORBING =
            SynchedEntityData.defineId(AstroDetainerClawVehicleEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> DATA_GROGGY =
            SynchedEntityData.defineId(AstroDetainerClawVehicleEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Integer> DATA_GRABBED_ENTITY_ID =
            SynchedEntityData.defineId(AstroDetainerClawVehicleEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Float> DATA_PILOT_PITCH =
            SynchedEntityData.defineId(AstroDetainerClawVehicleEntity.class, EntityDataSerializers.FLOAT);

    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);

    public AstroDetainerClawVehicleEntity(EntityType<? extends Mob> type, Level level) {
        super(type, level);
        this.setNoGravity(true);
        this.setPersistenceRequired();
        this.setMaxUpStep(1.2F);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 350.0)
                .add(Attributes.MOVEMENT_SPEED, 0.35)
                .add(Attributes.ARMOR, 14.0)
                .add(Attributes.KNOCKBACK_RESISTANCE, 1.0);
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        this.entityData.define(DATA_BOOST_ACTIVE, false);
        this.entityData.define(DATA_CLAW_AIM, false);
        this.entityData.define(DATA_CLAW_CHARGING, false);
        this.entityData.define(DATA_CLAW_FIRING, false);
        this.entityData.define(DATA_CLAW_ABSORBING, false);
        this.entityData.define(DATA_GROGGY, false);
        this.entityData.define(DATA_GRABBED_ENTITY_ID, -1);
        this.entityData.define(DATA_PILOT_PITCH, 0.0F);
    }

    @Override
    protected void registerGoals() {
        // Controlled exclusively by the mounted player pilot (no autonomous AI goals).
    }

    public boolean isBoostActive() {
        return this.entityData.get(DATA_BOOST_ACTIVE);
    }

    public boolean isClawAim() {
        return this.entityData.get(DATA_CLAW_AIM);
    }

    public boolean isClawCharging() {
        return this.entityData.get(DATA_CLAW_CHARGING);
    }

    public boolean isClawFiring() {
        return this.entityData.get(DATA_CLAW_FIRING);
    }

    public boolean isClawAbsorbing() {
        return this.entityData.get(DATA_CLAW_ABSORBING);
    }

    public boolean isGroggy() {
        return this.entityData.get(DATA_GROGGY);
    }

    public int getGrabbedEntityId() {
        return this.entityData.get(DATA_GRABBED_ENTITY_ID);
    }

    public float getPilotPitch() {
        return this.entityData.get(DATA_PILOT_PITCH);
    }

    @Nullable
    public Player getPilotPlayer() {
        Entity passenger = this.getFirstPassenger();
        return (passenger instanceof Player player) ? player : null;
    }

    @Nullable
    @Override
    public LivingEntity getControllingPassenger() {
        Entity passenger = this.getFirstPassenger();
        return (passenger instanceof LivingEntity living) ? living : null;
    }

    @Override
    protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        if (!this.isVehicle() && !player.isPassenger()) {
            if (!this.level().isClientSide) {
                player.setYRot(this.getYRot());
                player.setXRot(0.0F);
                player.startRiding(this);
                this.level().playSound(null, this.getX(), this.getY() + 1.0, this.getZ(),
                        SoundEvents.PISTON_EXTEND, SoundSource.PLAYERS, 0.95F, 1.35F);
                this.level().playSound(null, this.getX(), this.getY() + 1.0, this.getZ(),
                        SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 0.70F, 1.65F);
            }
            return InteractionResult.sidedSuccess(this.level().isClientSide);
        }
        return super.mobInteract(player, hand);
    }

    @Override
    public boolean shouldRiderSit() {
        return true;
    }

    @Override
    protected void positionRider(Entity passenger, Entity.MoveFunction callback) {
        if (!this.hasPassenger(passenger)) return;
        float yawRad = this.getYRot() * Mth.DEG_TO_RAD;
        Vec3 forward = new Vec3(-Mth.sin(yawRad), 0.0, Mth.cos(yawRad));
        // Pilot sits securely inside the armored dorsal harness cradle behind the turret
        Vec3 seatPos = this.position().subtract(forward.scale(0.32)).add(0.0, 0.42, 0.0);
        callback.accept(passenger, seatPos.x, seatPos.y, seatPos.z);
    }

    @Override
    public void onPassengerTurned(Entity passenger) {
        if (passenger instanceof Player player) {
            this.setYRot(player.getYRot());
            this.yBodyRot = player.getYRot();
            this.yHeadRot = player.getYRot();
        }
    }

    @Override
    public void tick() {
        super.tick();
        this.setNoGravity(true);
        this.fallDistance = 0.0F;

        Player pilot = this.getPilotPlayer();
        if (pilot != null && pilot.isAlive()) {
            float targetYaw = pilot.getYRot();
            this.setYRot(targetYaw);
            this.yRotO = targetYaw;
            this.yBodyRot = targetYaw;
            this.yHeadRot = targetYaw;
            pilot.fallDistance = 0.0F;

            if (!this.level().isClientSide) {
                var pData = pilot.getPersistentData();
                boolean groggy = AstroFlightHandler.isCoreOverheated(pilot);
                boolean boost = !groggy && pData.getBoolean("astrotech_boost");
                boolean clawAim = !groggy && !boost && pData.getBoolean("astrotech_claw_aim");
                boolean charging = clawAim && pData.getBoolean("astrotech_claw_charging");
                boolean firing = clawAim && pData.getBoolean("astrotech_claw_firing");
                boolean absorbing = clawAim && pData.getBoolean("astrotech_claw_absorbing");

                this.entityData.set(DATA_GROGGY, groggy);
                this.entityData.set(DATA_BOOST_ACTIVE, boost);
                this.entityData.set(DATA_CLAW_AIM, clawAim);
                this.entityData.set(DATA_CLAW_CHARGING, charging);
                this.entityData.set(DATA_CLAW_FIRING, firing);
                this.entityData.set(DATA_CLAW_ABSORBING, absorbing);
                this.entityData.set(DATA_PILOT_PITCH, Mth.clamp(pilot.getXRot(), -75.0F, 75.0F));

                tickGrabbedTarget();
            }
        } else {
            // Unpiloted hover stabilization
            this.setDeltaMovement(this.getDeltaMovement().scale(0.80));
            if (!this.level().isClientSide) {
                this.entityData.set(DATA_BOOST_ACTIVE, false);
                this.entityData.set(DATA_CLAW_AIM, false);
                this.entityData.set(DATA_CLAW_CHARGING, false);
                this.entityData.set(DATA_CLAW_FIRING, false);
                this.entityData.set(DATA_CLAW_ABSORBING, false);
                this.entityData.set(DATA_GROGGY, false);
                if (this.getGrabbedEntityId() != -1) {
                    this.entityData.set(DATA_GRABBED_ENTITY_ID, -1);
                }
            }
        }
    }

    public Vec3 getClawMuzzlePos(float partialTicks) {
        Player pilot = this.getPilotPlayer();
        Vec3 look = (pilot != null) ? pilot.getViewVector(partialTicks).normalize() : this.getLookAngle().normalize();
        double vx = Mth.lerp(partialTicks, this.xo, this.getX());
        double vy = Mth.lerp(partialTicks, this.yo, this.getY()) + 1.55;
        double vz = Mth.lerp(partialTicks, this.zo, this.getZ());
        return new Vec3(vx, vy, vz).add(look.scale(2.15));
    }

    private void tickGrabbedTarget() {
        int grabbedId = this.getGrabbedEntityId();
        if (grabbedId == -1) return;

        Entity target = this.level().getEntity(grabbedId);
        if (target == null || !target.isAlive() || target == this || target == this.getPilotPlayer() || this.isGroggy()) {
            this.entityData.set(DATA_GRABBED_ENTITY_ID, -1);
            return;
        }

        Vec3 holdPos = this.getClawMuzzlePos(1.0F).subtract(0.0, target.getBbHeight() * 0.45, 0.0);
        target.setDeltaMovement(Vec3.ZERO);
        target.teleportTo(holdPos.x, holdPos.y, holdPos.z);
        target.fallDistance = 0.0F;
    }

    public void toggleGrabOrThrow(ServerPlayer pilot) {
        if (this.level().isClientSide || isGroggy()) return;
        ServerLevel serverLevel = (ServerLevel) this.level();

        int grabbedId = this.getGrabbedEntityId();
        if (grabbedId != -1) {
            Entity held = serverLevel.getEntity(grabbedId);
            this.entityData.set(DATA_GRABBED_ENTITY_ID, -1);
            if (held != null && held.isAlive()) {
                Vec3 throwDir = pilot.getLookAngle().normalize();
                held.setDeltaMovement(throwDir.scale(2.85).add(0.0, 0.45, 0.0));
                held.hurtMarked = true;
                if (held instanceof LivingEntity living) {
                    living.invulnerableTime = 0;
                    living.hurt(pilot.damageSources().indirectMagic(pilot, pilot), 24.0F);
                }
                Vec3 pos = held.position().add(0.0, held.getBbHeight() * 0.5, 0.0);
                serverLevel.playSound(null, pos.x, pos.y, pos.z, SoundEvents.WARDEN_SONIC_BOOM, SoundSource.PLAYERS, 1.2F, 1.35F);
                ParticleOptions spark = ModParticles.ASTRO_SPARK.isPresent() ? ModParticles.ASTRO_SPARK.get() : ParticleTypes.FLAME;
                serverLevel.sendParticles(spark, pos.x, pos.y, pos.z, 20, 0.4, 0.4, 0.4, 0.22);
            }
            return;
        }

        Vec3 look = pilot.getLookAngle().normalize();
        Vec3 muzzle = this.getClawMuzzlePos(1.0F);
        AABB searchBox = new AABB(muzzle.subtract(2.2, 2.2, 2.2), muzzle.add(look.scale(4.5)).add(2.2, 2.2, 2.2));
        List<LivingEntity> candidates = serverLevel.getEntitiesOfClass(
                LivingEntity.class,
                searchBox,
                e -> e != this && e != pilot && e.isAlive() && !e.isSpectator() && !e.isAlliedTo(pilot)
        );
        candidates.sort(Comparator.comparingDouble(e -> e.distanceToSqr(muzzle)));

        if (!candidates.isEmpty()) {
            LivingEntity target = candidates.get(0);
            this.entityData.set(DATA_GRABBED_ENTITY_ID, target.getId());
            target.invulnerableTime = 0;
            target.hurt(pilot.damageSources().indirectMagic(pilot, pilot), 10.0F);
            Vec3 pos = target.position().add(0.0, target.getBbHeight() * 0.5, 0.0);
            serverLevel.playSound(null, pos.x, pos.y, pos.z, SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 0.95F, 1.35F);
            serverLevel.playSound(null, pos.x, pos.y, pos.z, SoundEvents.PISTON_CONTRACT, SoundSource.PLAYERS, 1.0F, 0.85F);
            ParticleOptions spark = ModParticles.ASTRO_SPARK.isPresent() ? ModParticles.ASTRO_SPARK.get() : ParticleTypes.FLAME;
            serverLevel.sendParticles(spark, pos.x, pos.y, pos.z, 14, 0.3, 0.3, 0.3, 0.15);
        } else {
            // Empty-hand clamp snap sound
            serverLevel.playSound(null, muzzle.x, muzzle.y, muzzle.z, SoundEvents.PISTON_CONTRACT, SoundSource.PLAYERS, 0.90F, 1.15F);
        }
    }

    @Override
    public void travel(Vec3 travelVector) {
        Player pilot = this.getPilotPlayer();
        if (pilot != null && pilot.isAlive()) {
            this.setYRot(pilot.getYRot());
            this.yRotO = this.getYRot();
            this.yBodyRot = this.getYRot();
            this.yHeadRot = this.getYRot();

            boolean groggy = AstroFlightHandler.isCoreOverheated(pilot);
            boolean accelMode = !groggy && pilot.getPersistentData().getBoolean("astrotech_boost");
            boolean ctrlSprint = pilot.getPersistentData().getBoolean("astrotech_ctrl");

            AstroFlightHandler.applyVehicleAntiGravityFlight(this, pilot, accelMode, ctrlSprint);
            this.move(MoverType.SELF, this.getDeltaMovement());
            this.calculateEntityAnimation(false);
        } else {
            this.move(MoverType.SELF, this.getDeltaMovement());
        }
    }

    @Override
    public boolean causeFallDamage(float fallDistance, float multiplier, DamageSource source) {
        return false;
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return SoundEvents.IRON_GOLEM_HURT;
    }

    @Override
    protected SoundEvent getDeathSound() {
        return SoundEvents.IRON_GOLEM_DEATH;
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "main_controller", 4, event -> {
            event.getController().setAnimation(RawAnimation.begin().thenLoop("animation.astro_detainer_claw.idle"));
            return PlayState.CONTINUE;
        }));
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return this.cache;
    }
}
