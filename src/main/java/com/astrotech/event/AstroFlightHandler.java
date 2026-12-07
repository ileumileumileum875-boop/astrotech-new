package com.astrotech.event;

import com.astrotech.AstroTechMod;
import com.astrotech.init.ModItems;
import com.astrotech.init.ModParticles;
import com.astrotech.network.ModNetwork;
import com.astrotech.network.WarpShockwavePacket;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

import java.util.List;

@Mod.EventBusSubscriber(modid = AstroTechMod.MODID)
public class AstroFlightHandler {

    public static final double WARP_SHOCKWAVE_RADIUS = 7.5;
    public static final float WARP_SHOCKWAVE_DAMAGE = 28.0F;
    public static final int WARP_SHOCKWAVE_COOLDOWN_TICKS = 12;

    public static boolean isWearingSuit(Player player) {
        return player != null && player.getItemBySlot(EquipmentSlot.CHEST).is(ModItems.ASTRO_CHESTPLATE.get());
    }

    public static Vec3 getExactWheelDiscCenter(Player player) {
        float bodyYawRad = player.yBodyRot * Mth.DEG_TO_RAD;
        Vec3 forward = new Vec3(-Mth.sin(bodyYawRad), 0.0, Mth.cos(bodyYawRad)).normalize();
        double yOffset = player.isCrouching() ? 0.96 : 1.15625;
        double backDist = player.isCrouching() ? 0.62 : 0.56;
        return new Vec3(player.getX(), player.getY() + yOffset, player.getZ()).subtract(forward.scale(backDist));
    }

    /**
     * Exact interpolated dead-center of the G-Man 3.0 chest core in world space.
     * In astro_suit.geo.json, front_core_spinner center is [0, 18.8, -4.15] -> Y + 1.175, forward + 0.259 blocks.
     */
    public static Vec3 getExactCoreCenter(Player player, float partialTicks) {
        double px = Mth.lerp(partialTicks, player.xo, player.getX());
        double py = Mth.lerp(partialTicks, player.yo, player.getY());
        double pz = Mth.lerp(partialTicks, player.zo, player.getZ());
        float bodyYaw = Mth.rotLerp(partialTicks, player.yBodyRotO, player.yBodyRot);
        float bodyYawRad = bodyYaw * Mth.DEG_TO_RAD;
        Vec3 forward = new Vec3(-Mth.sin(bodyYawRad), 0.0, Mth.cos(bodyYawRad)).normalize();
        double yOffset = player.isCrouching() ? 0.98 : 1.175;
        return new Vec3(px, py + yOffset, pz).add(forward.scale(0.259));
    }

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Player player = event.player;
        if (player == null) return;

        boolean wearing = isWearingSuit(player);

        if (wearing) {
            if (!player.getAbilities().mayfly) {
                player.getAbilities().mayfly = true;
                if (!player.level().isClientSide) {
                    player.onUpdateAbilities();
                }
            }
            player.fallDistance = 0.0F;

            boolean accelMode = player.getPersistentData().getBoolean("astrotech_boost");

            if (player.getAbilities().flying && accelMode) {
                applySmoothZeroInertiaWarpFlight(player);
            } else {
                player.getPersistentData().putBoolean("astrotech_was_moving", false);
            }

            if (!player.level().isClientSide && player.level() instanceof ServerLevel serverLevel) {
                if (accelMode) {
                    checkCollisionAndDiveShockwave(serverLevel, player);
                } else {
                    player.getPersistentData().putBoolean("astrotech_was_diving", false);
                }
            }
        } else {
            if (!player.isCreative() && !player.isSpectator() && player.getAbilities().mayfly) {
                player.getAbilities().mayfly = false;
                player.getAbilities().flying = false;
                player.getPersistentData().putBoolean("astrotech_boost", false);
                player.getPersistentData().putBoolean("astrotech_was_moving", false);
                player.getPersistentData().putBoolean("astrotech_was_diving", false);
                if (!player.level().isClientSide) {
                    player.onUpdateAbilities();
                }
            }
        }
    }

    public static void applySmoothZeroInertiaWarpFlight(Player player) {
        float forwardInput = player.zza;
        float strafeInput = player.xxa;
        boolean ascending = player.getPersistentData().getBoolean("astrotech_up");
        boolean descending = player.isShiftKeyDown();

        boolean hasInput = Math.abs(forwardInput) > 0.05F
                || Math.abs(strafeInput) > 0.05F
                || ascending
                || descending;

        boolean wasMoving = player.getPersistentData().getBoolean("astrotech_was_moving");

        if (!hasInput) {
            // Instant dead stop: eliminates sliding inertia
            if (player.getDeltaMovement().lengthSqr() > 1.0E-5) {
                player.setDeltaMovement(Vec3.ZERO);
                player.hurtMarked = true;
            }
            // Hard-brake sonic ring when stopping from high-speed warp flight
            if (wasMoving && !player.level().isClientSide && player.level() instanceof ServerLevel serverLevel) {
                triggerSonicBurstVisual(serverLevel, player, false);
            }
            player.getPersistentData().putBoolean("astrotech_was_moving", false);
            return;
        }

        Vec3 look = player.getLookAngle().normalize();
        Vec3 horizForward = new Vec3(look.x, 0, look.z);
        if (horizForward.lengthSqr() < 1.0E-4) {
            horizForward = new Vec3(0, 0, 1);
        } else {
            horizForward = horizForward.normalize();
        }
        Vec3 left = new Vec3(horizForward.z, 0, -horizForward.x);

        Vec3 moveDir = Vec3.ZERO;
        if (Math.abs(forwardInput) > 0.05F) {
            moveDir = moveDir.add(look.scale(Math.signum(forwardInput)));
        }
        if (Math.abs(strafeInput) > 0.05F) {
            moveDir = moveDir.add(left.scale(Math.signum(strafeInput)));
        }
        if (ascending) {
            moveDir = moveDir.add(0, 1.0, 0);
        }
        if (descending) {
            moveDir = moveDir.add(0, -1.0, 0);
        }

        if (moveDir.lengthSqr() > 1.0E-4) {
            moveDir = moveDir.normalize();
            player.setDeltaMovement(moveDir.scale(3.8));
            player.hurtMarked = true;

            // Track fast downward dive for ground slam shockwave
            if (moveDir.y < -0.42) {
                player.getPersistentData().putBoolean("astrotech_was_diving", true);
            }

            // Sonic boom burst when initiating warp acceleration from hover
            if (!wasMoving && !player.level().isClientSide && player.level() instanceof ServerLevel serverLevel) {
                triggerSonicBurstVisual(serverLevel, player, true);
            }
            player.getPersistentData().putBoolean("astrotech_was_moving", true);
        }
    }

    private static void triggerSonicBurstVisual(ServerLevel level, Player player, boolean accelerating) {
        int lastBurstTick = player.getPersistentData().getInt("astrotech_last_burst_tick");
        if (player.tickCount - lastBurstTick < 8) {
            return;
        }
        player.getPersistentData().putInt("astrotech_last_burst_tick", player.tickCount);

        double cx = player.getX();
        double cy = player.getY() + 1.0;
        double cz = player.getZ();

        if (accelerating) {
            level.playSound(null, cx, cy, cz,
                    SoundEvents.WARDEN_SONIC_BOOM, SoundSource.PLAYERS, 0.55F, 1.55F);
            level.playSound(null, cx, cy, cz,
                    SoundEvents.FIREWORK_ROCKET_LAUNCH, SoundSource.PLAYERS, 0.70F, 0.85F);
        } else {
            level.playSound(null, cx, cy, cz,
                    SoundEvents.WARDEN_SONIC_BOOM, SoundSource.PLAYERS, 0.35F, 1.90F);
        }

        if (ModNetwork.CHANNEL != null && player instanceof ServerPlayer) {
            ModNetwork.CHANNEL.send(
                    PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> player),
                    new WarpShockwavePacket(cx, cy, cz, accelerating ? 3.8F : 2.6F, 9, false)
            );
        }
    }

    private static void checkCollisionAndDiveShockwave(ServerLevel level, Player player) {
        int lastWaveTick = player.getPersistentData().getInt("astrotech_last_wave_tick");
        boolean onCooldown = (player.tickCount - lastWaveTick) < WARP_SHOCKWAVE_COOLDOWN_TICKS;

        Vec3 vel = player.getDeltaMovement();
        double speed = vel.length();
        boolean isFlying = player.getAbilities().flying;
        boolean wasDiving = player.getPersistentData().getBoolean("astrotech_was_diving");

        // 1) Ground Dive Slam detection: diving fast in Acceleration Mode and hitting the ground/floor
        if (wasDiving && (player.onGround() || (!isFlying && player.verticalCollision))) {
            player.getPersistentData().putBoolean("astrotech_was_diving", false);
            if (!onCooldown) {
                detonateWarpShockwave(level, player, player.getX(), player.getY() + 0.15, player.getZ());
                return;
            }
        }

        // 2) High-speed Enemy Ram / Collision detection while warp flying
        if (isFlying && speed > 0.75 && !onCooldown) {
            AABB ramBox = player.getBoundingBox().expandTowards(vel.normalize().scale(1.35)).inflate(0.75);
            List<LivingEntity> hitTargets = level.getEntitiesOfClass(LivingEntity.class, ramBox,
                    e -> e != player && e.isAlive() && !e.isSpectator() && e != player.getVehicle());

            if (!hitTargets.isEmpty()) {
                detonateWarpShockwave(level, player, player.getX(), player.getY() + 0.85, player.getZ());
            }
        }
    }

    public static void detonateWarpShockwave(ServerLevel level, Player player, double cx, double cy, double cz) {
        player.getPersistentData().putInt("astrotech_last_wave_tick", player.tickCount);
        player.getPersistentData().putBoolean("astrotech_was_diving", false);

        // Impact sonic boom & explosion audio
        level.playSound(null, cx, cy, cz,
                SoundEvents.WARDEN_SONIC_BOOM, SoundSource.PLAYERS, 1.15F, 1.15F);
        level.playSound(null, cx, cy, cz,
                SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 0.85F, 1.35F);

        // Broadcast 3D expanding orange shockwave rings to all nearby clients
        if (ModNetwork.CHANNEL != null && player instanceof ServerPlayer) {
            ModNetwork.CHANNEL.send(
                    PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> player),
                    new WarpShockwavePacket(cx, cy, cz, (float) WARP_SHOCKWAVE_RADIUS, 12, true)
            );
        }

        // Particle burst
        ParticleOptions spark = ModParticles.ASTRO_SPARK.isPresent()
                ? ModParticles.ASTRO_SPARK.get()
                : ParticleTypes.FLAME;
        level.sendParticles(spark, cx, cy + 0.3, cz, 36, 1.8, 0.5, 1.8, 0.25);
        level.sendParticles(ParticleTypes.FLAME, cx, cy + 0.2, cz, 24, 1.6, 0.3, 1.6, 0.18);
        level.sendParticles(ParticleTypes.EXPLOSION, cx, cy + 0.4, cz, 3, 0.6, 0.3, 0.6, 0.02);

        // AoE Damage & Radial Knockback Launch (wearer is completely immune)
        AABB waveBox = new AABB(
                cx - WARP_SHOCKWAVE_RADIUS, cy - 3.0, cz - WARP_SHOCKWAVE_RADIUS,
                cx + WARP_SHOCKWAVE_RADIUS, cy + 4.5, cz + WARP_SHOCKWAVE_RADIUS
        );
        List<LivingEntity> targets = level.getEntitiesOfClass(LivingEntity.class, waveBox,
                e -> e != player && e.isAlive() && !e.isSpectator() && e != player.getVehicle());

        Vec3 center = new Vec3(cx, cy, cz);
        for (LivingEntity target : targets) {
            double dist = target.position().distanceTo(center);
            if (dist <= WARP_SHOCKWAVE_RADIUS) {
                target.invulnerableTime = 0;
                target.hurt(player.damageSources().indirectMagic(player, player), WARP_SHOCKWAVE_DAMAGE);
                target.invulnerableTime = 0;

                Vec3 pushDir = target.position().subtract(center);
                Vec3 horizPush = new Vec3(pushDir.x, 0.0, pushDir.z);
                if (horizPush.lengthSqr() < 1.0E-4) {
                    horizPush = new Vec3(1.0, 0.0, 0.0);
                } else {
                    horizPush = horizPush.normalize();
                }
                double falloff = 1.0 - (dist / (WARP_SHOCKWAVE_RADIUS + 1.5)) * 0.45;
                target.setDeltaMovement(
                        horizPush.x * 1.85 * falloff,
                        0.72 * falloff,
                        horizPush.z * 1.85 * falloff
                );
                target.hurtMarked = true;
            }
        }
    }
}
