package com.astrotech.entity;

import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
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
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.core.animation.AnimationController;
import software.bernie.geckolib.core.animation.RawAnimation;
import software.bernie.geckolib.core.object.PlayState;
import software.bernie.geckolib.util.GeckoLibUtil;

public class AstroDetainerClawVehicleEntity extends Mob implements GeoEntity {

    private static final EntityDataAccessor<Float> DATA_PILOT_PITCH =
            SynchedEntityData.defineId(AstroDetainerClawVehicleEntity.class, EntityDataSerializers.FLOAT);

    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);

    public AstroDetainerClawVehicleEntity(EntityType<? extends Mob> type, Level level) {
        super(type, level);
        this.setNoGravity(true);
        this.setPersistenceRequired();
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 350.0)
                .add(Attributes.MOVEMENT_SPEED, 0.0)
                .add(Attributes.ARMOR, 14.0)
                .add(Attributes.KNOCKBACK_RESISTANCE, 1.0);
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        this.entityData.define(DATA_PILOT_PITCH, 0.0F);
    }

    @Override
    protected void registerGoals() {
        // Exterior model stage: no autonomous AI or combat goals.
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
                player.startRiding(this);
                this.level().playSound(null, this.getX(), this.getY() + 1.0, this.getZ(),
                        SoundEvents.PISTON_EXTEND, SoundSource.PLAYERS, 0.90F, 1.30F);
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
        // Place the player right inside the open central head-socket cockpit!
        Vec3 seatPos = this.position().add(0.0, 0.34, 0.0);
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
        this.setDeltaMovement(Vec3.ZERO);

        Player pilot = this.getPilotPlayer();
        if (pilot != null && pilot.isAlive()) {
            float targetYaw = pilot.getYRot();
            this.setYRot(targetYaw);
            this.yRotO = targetYaw;
            this.yBodyRot = targetYaw;
            this.yHeadRot = targetYaw;
            pilot.fallDistance = 0.0F;
            if (!this.level().isClientSide) {
                this.entityData.set(DATA_PILOT_PITCH, Mth.clamp(pilot.getXRot(), -75.0F, 75.0F));
            }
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
