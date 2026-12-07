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

    public static final double NORMAL_ASTRO_FLIGHT_SPEED = 1.15;
    public static final double NORMAL_CTRL_FLIGHT_SPEED = 1.85;
    public static final double WARP_ACCEL_SPEED = 3.45;
    public static final double WARP_CTRL_OVERDRIVE_SPEED = 4.65;

    public static final double WARP_SHOCKWAVE_RADIUS = 7.5;
    public static final float WARP_SHOCKWAVE_DAMAGE = 28.0F;
    public static final int WARP_SHOCKWAVE_COOLDOWN_TICKS = 14;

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
            boolean ctrlSprint = player.getPersistentData().getBoolean("astrotech_ctrl");

            if (player.getAbilities().flying) {
                applyAstroAntiGravityFlight(player, accelMode, ctrlSprint);
            } else {
                player.getPersistentData().putDouble("astrotech_cur_speed", 0.0);
                player.getPersistentData().putBoolean("astrotech_was_moving", false);
                player.getPersistentData().putInt("astrotech_jet_launch_ticks", 0);
            }

            if (!player.level().isClientSide && player.level() instanceof ServerLevel serverLevel) {
                checkLandingAndCollisionShockwave(serverLevel, player, accelMode);
            }
        } else {
            if (!player.isCreative() && !player.isSpectator() && player.getAbilities().mayfly) {
                player.getAbilities().mayfly = false;
                player.getAbilities().flying = false;
                player.getPersistentData().putBoolean("astrotech_boost", false);
                player.getPersistentData().putBoolean("astrotech_ctrl", false);
                player.getPersistentData().putBoolean("astrotech_was_moving", false);
                player.getPersistentData().putBoolean("astrotech_was_airborne", false);
                player.getPersistentData().putDouble("astrotech_cur_speed", 0.0);
                player.getPersistentData().putInt("astrotech_jet_launch_ticks", 0);
                if (!player.level().isClientSide) {
                    player.onUpdateAbilities();
                }
            }
        }
    }

    public static double getTargetFlightSpeed(boolean accelMode, boolean ctrlSprint) {
        if (accelMode) {
            return ctrlSprint ? WARP_CTRL_OVERDRIVE_SPEED : WARP_ACCEL_SPEED;
        }
        return ctrlSprint ? NORMAL_CTRL_FLIGHT_SPEED : NORMAL_ASTRO_FLIGHT_SPEED;
    }

    public static void applyAstroAntiGravityFlight(Player player, boolean accelMode, boolean ctrlSprint) {
        float forwardInput = player.zza;
        float strafeInput = player.xxa;
        boolean ascending = player.getPersistentData().getBoolean("astrotech_up");
        boolean descending = player.isShiftKeyDown();

        int jetLaunchTicks = player.getPersistentData().getInt("astrotech_jet_launch_ticks");
        if (jetLaunchTicks > 0) {
            player.getPersistentData().putInt("astrotech_jet_launch_ticks", jetLaunchTicks - 1);
        }

        boolean hasDirectionalInput = Math.abs(forwardInput) > 0.05F
                || Math.abs(strafeInput) > 0.05F
                || ascending
                || descending;

        // If Alt+Ctrl afterburner launch was just triggered without holding W yet, propel along look direction!
        boolean autoJetPropel = accelMode && ctrlSprint && jetLaunchTicks > 0 && !hasDirectionalInput;

        double curSpeed = player.getPersistentData().getDouble("astrotech_cur_speed");

        if (!hasDirectionalInput && !autoJetPropel) {
            if (curSpeed > 0.08) {
                curSpeed *= 0.36;
                Vec3 vel = player.getDeltaMovement();
                if (vel.lengthSqr() > 1.0E-4) {
                    player.setDeltaMovement(vel.normalize().scale(curSpeed));
                }
            } else {
                curSpeed = 0.0;
                if (player.getDeltaMovement().lengthSqr() > 1.0E-5) {
                    player.setDeltaMovement(Vec3.ZERO);
                    if (!player.level().isClientSide) {
                        player.hurtMarked = true;
                    }
                }
            }
            player.getPersistentData().putDouble("astrotech_cur_speed", curSpeed);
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
        if (autoJetPropel) {
            moveDir = look;
        } else {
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
        }

        if (moveDir.lengthSqr() > 1.0E-4) {
            moveDir = moveDir.normalize();

            double targetSpeed = getTargetFlightSpeed(accelMode, ctrlSprint);
            if (accelMode && ctrlSprint && jetLaunchTicks > 0) {
                // Instantaneous fighter-jet afterburner launch speed on Alt + Ctrl!
                curSpeed = targetSpeed;
            } else {
                double accelRate = (accelMode || ctrlSprint) ? 0.48 : 0.55;
                curSpeed = Mth.lerp(accelRate, Math.max(curSpeed, 0.55), targetSpeed);
            }
            player.getPersistentData().putDouble("astrotech_cur_speed", curSpeed);

            player.setDeltaMovement(moveDir.scale(curSpeed));
            if (!player.level().isClientSide && (player.tickCount % 3 == 0 || curSpeed < targetSpeed * 0.92 || jetLaunchTicks > 0)) {
                player.hurtMarked = true;
            }
            player.getPersistentData().putBoolean("astrotech_was_moving", true);
        }
    }

    private static void checkLandingAndCollisionShockwave(ServerLevel level, Player player, boolean accelMode) {
        int lastWaveTick = player.getPersistentData().getInt("astrotech_last_wave_tick");
        boolean onCooldown = (player.tickCount - lastWaveTick) < WARP_SHOCKWAVE_COOLDOWN_TICKS;

        boolean onGroundNow = player.onGround();
        boolean wasAirborne = player.getPersistentData().getBoolean("astrotech_was_airborne");

        if (!onGroundNow) {
            player.getPersistentData().putBoolean("astrotech_was_airborne", true);
        } else {
            if (wasAirborne) {
                player.getPersistentData().putBoolean("astrotech_was_airborne", false);
                if (accelMode && !onCooldown) {
                    detonateWarpShockwave(level, player, player.getX(), player.getY() + 0.08, player.getZ());
                    return;
                }
            }
        }

        Vec3 vel = player.getDeltaMovement();
        double speed = vel.length();
        if (accelMode && player.getAbilities().flying && !onGroundNow && speed > 1.35 && !onCooldown) {
            AABB ramBox = player.getBoundingBox().expandTowards(vel.normalize().scale(1.35)).inflate(0.70);
            List<LivingEntity> hitTargets = level.getEntitiesOfClass(LivingEntity.class, ramBox,
                    e -> e != player && e.isAlive() && !e.isSpectator() && e != player.getVehicle());

            if (!hitTargets.isEmpty()) {
                detonateWarpShockwave(level, player, player.getX(), player.getY() + 0.85, player.getZ());
            }
        }
    }

    public static void detonateWarpShockwave(ServerLevel level, Player player, double cx, double cy, double cz) {
        player.getPersistentData().putInt("astrotech_last_wave_tick", player.tickCount);

        level.playSound(null, cx, cy, cz,
                SoundEvents.WARDEN_SONIC_BOOM, SoundSource.PLAYERS, 1.15F, 1.15F);
        level.playSound(null, cx, cy, cz,
                SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 0.85F, 1.35F);

        if (ModNetwork.CHANNEL != null && player instanceof ServerPlayer) {
            ModNetwork.CHANNEL.send(
                    PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> player),
                    new WarpShockwavePacket(cx, cy, cz, (float) WARP_SHOCKWAVE_RADIUS, 12, true)
            );
        }

        ParticleOptions spark = ModParticles.ASTRO_SPARK.isPresent()
                ? ModParticles.ASTRO_SPARK.get()
                : ParticleTypes.FLAME;
        level.sendParticles(spark, cx, cy + 0.3, cz, 36, 1.8, 0.5, 1.8, 0.25);
        level.sendParticles(ParticleTypes.FLAME, cx, cy + 0.2, cz, 24, 1.6, 0.3, 1.6, 0.18);
        level.sendParticles(ParticleTypes.EXPLOSION, cx, cy + 0.4, cz, 3, 0.6, 0.3, 0.6, 0.02);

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
