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

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Mod.EventBusSubscriber(modid = AstroTechMod.MODID)
public class AstroFlightHandler {

    public static final double NORMAL_ASTRO_FLIGHT_SPEED = 1.15;
    public static final double NORMAL_CTRL_FLIGHT_SPEED = 1.85;
    public static final double WARP_ACCEL_SPEED = 3.45;
    public static final double WARP_CTRL_OVERDRIVE_SPEED = 4.65;

    public static final double WARP_LANDING_MIN_DROP_BLOCKS = 15.0;
    public static final double WARP_SHOCKWAVE_RADIUS = 7.5;
    public static final float WARP_SHOCKWAVE_DAMAGE = 28.0F;
    public static final int WARP_SHOCKWAVE_COOLDOWN_TICKS = 14;

    public static final float DETAINER_RAM_DAMAGE = 35.0F;
    public static final long DETAINER_RAM_TARGET_COOLDOWN_TICKS = 6L;

    private static final Map<UUID, Map<UUID, Long>> DETAINER_RAM_COOLDOWNS = new HashMap<>();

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
                if (accelMode && ctrlSprint && player.getAbilities().flying) {
                    Vec3 vel = player.getDeltaMovement();
                    if (vel.length() >= 1.45) {
                        handleDetainerWarpRam(serverLevel, player, vel);
                    }
                }
                checkLandingShockwave(serverLevel, player, accelMode);
            }
        } else {
            if (!player.isCreative() && !player.isSpectator() && player.getAbilities().mayfly) {
                player.getAbilities().mayfly = false;
                player.getAbilities().flying = false;
                player.getPersistentData().putBoolean("astrotech_boost", false);
                player.getPersistentData().putBoolean("astrotech_ctrl", false);
                player.getPersistentData().putBoolean("astrotech_has_wish", false);
                player.getPersistentData().putBoolean("astrotech_was_moving", false);
                player.getPersistentData().putBoolean("astrotech_was_airborne", false);
                player.getPersistentData().putBoolean("astrotech_had_boost_airborne", false);
                player.getPersistentData().putDouble("astrotech_cur_speed", 0.0);
                player.getPersistentData().putInt("astrotech_jet_launch_ticks", 0);
                DETAINER_RAM_COOLDOWNS.remove(player.getUUID());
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

    public static Vec3 computeLocalWishDirection(Player player) {
        float forwardInput = player.zza;
        float strafeInput = player.xxa;
        boolean ascending = player.getPersistentData().getBoolean("astrotech_up");
        boolean descending = player.isShiftKeyDown();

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
            return moveDir.normalize();
        }
        return Vec3.ZERO;
    }

    public static void applyAstroAntiGravityFlight(Player player, boolean accelMode, boolean ctrlSprint) {
        var data = player.getPersistentData();
        int jetLaunchTicks = data.getInt("astrotech_jet_launch_ticks");
        if (jetLaunchTicks > 0) {
            data.putInt("astrotech_jet_launch_ticks", jetLaunchTicks - 1);
        }

        Vec3 wishDir;
        boolean hasDirectionalInput;
        if (player.level().isClientSide) {
            wishDir = computeLocalWishDirection(player);
            hasDirectionalInput = wishDir.lengthSqr() > 1.0E-4;
        } else {
            hasDirectionalInput = data.getBoolean("astrotech_has_wish");
            if (hasDirectionalInput) {
                Vec3 synced = new Vec3(
                        data.getDouble("astrotech_wish_x"),
                        data.getDouble("astrotech_wish_y"),
                        data.getDouble("astrotech_wish_z")
                );
                if (synced.lengthSqr() > 1.0E-4) {
                    wishDir = synced.normalize();
                } else {
                    wishDir = Vec3.ZERO;
                    hasDirectionalInput = false;
                }
            } else {
                wishDir = Vec3.ZERO;
            }
        }

        boolean autoJetPropel = accelMode && ctrlSprint && jetLaunchTicks > 0 && !hasDirectionalInput;
        double curSpeed = data.getDouble("astrotech_cur_speed");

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
            data.putDouble("astrotech_cur_speed", curSpeed);
            data.putBoolean("astrotech_was_moving", false);
            return;
        }

        Vec3 moveDir;
        if (autoJetPropel) {
            Vec3 storedJet = new Vec3(
                    data.getDouble("astrotech_jet_dir_x"),
                    data.getDouble("astrotech_jet_dir_y"),
                    data.getDouble("astrotech_jet_dir_z")
            );
            moveDir = storedJet.lengthSqr() > 1.0E-4 ? storedJet.normalize() : player.getLookAngle().normalize();
        } else {
            moveDir = wishDir;
        }

        if (moveDir.lengthSqr() > 1.0E-4) {
            moveDir = moveDir.normalize();

            double targetSpeed = getTargetFlightSpeed(accelMode, ctrlSprint);
            if (accelMode && ctrlSprint && jetLaunchTicks > 0) {
                curSpeed = targetSpeed;
            } else {
                double accelRate = (accelMode || ctrlSprint) ? 0.48 : 0.55;
                curSpeed = Mth.lerp(accelRate, Math.max(curSpeed, 0.55), targetSpeed);
            }
            data.putDouble("astrotech_cur_speed", curSpeed);

            player.setDeltaMovement(moveDir.scale(curSpeed));
            if (!player.level().isClientSide && (player.tickCount % 3 == 0 || curSpeed < targetSpeed * 0.92 || jetLaunchTicks > 0)) {
                player.hurtMarked = true;
            }
            data.putBoolean("astrotech_was_moving", true);
        }
    }

    private static void handleDetainerWarpRam(ServerLevel level, Player player, Vec3 velocity) {
        long gameTime = level.getGameTime();
        Map<UUID, Long> cooldowns = DETAINER_RAM_COOLDOWNS.computeIfAbsent(player.getUUID(), id -> new HashMap<>());
        cooldowns.entrySet().removeIf(entry -> gameTime - entry.getValue() > 40L);

        AABB sweptBox = player.getBoundingBox().expandTowards(velocity).inflate(1.25);
        List<LivingEntity> targets = level.getEntitiesOfClass(
                LivingEntity.class,
                sweptBox,
                e -> e != player && e.isAlive() && !e.isSpectator() && e != player.getVehicle() && !e.isAlliedTo(player)
        );

        if (targets.isEmpty()) {
            return;
        }

        Vec3 knockDir = velocity.normalize();
        boolean hitAny = false;
        Vec3 impactCenter = player.position().add(0.0, 0.9, 0.0);

        for (LivingEntity target : targets) {
            Long lastHit = cooldowns.get(target.getUUID());
            if (lastHit != null && (gameTime - lastHit) < DETAINER_RAM_TARGET_COOLDOWN_TICKS) {
                continue;
            }

            cooldowns.put(target.getUUID(), gameTime);
            target.invulnerableTime = 0;
            target.hurt(player.damageSources().indirectMagic(player, player), DETAINER_RAM_DAMAGE);
            target.invulnerableTime = 0;

            target.setDeltaMovement(
                    knockDir.x * 2.45,
                    Math.max(0.68, knockDir.y * 1.6 + 0.55),
                    knockDir.z * 2.45
            );
            target.hurtMarked = true;

            Vec3 hitPos = target.position().add(0.0, target.getBbHeight() * 0.5, 0.0);
            impactCenter = hitPos;

            ParticleOptions spark = ModParticles.ASTRO_SPARK.isPresent()
                    ? ModParticles.ASTRO_SPARK.get()
                    : ParticleTypes.FLAME;
            level.sendParticles(spark, hitPos.x, hitPos.y, hitPos.z, 26, 0.55, 0.55, 0.55, 0.28);
            level.sendParticles(ParticleTypes.FLAME, hitPos.x, hitPos.y, hitPos.z, 18, 0.50, 0.50, 0.50, 0.22);
            level.sendParticles(ParticleTypes.EXPLOSION, hitPos.x, hitPos.y, hitPos.z, 2, 0.35, 0.35, 0.35, 0.02);
            hitAny = true;
        }

        if (hitAny) {
            playDetainerWarpRamSound(level, impactCenter);
            if (ModNetwork.CHANNEL != null && player instanceof ServerPlayer) {
                ModNetwork.CHANNEL.send(
                        PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> player),
                        new WarpShockwavePacket(impactCenter.x, impactCenter.y, impactCenter.z, 4.8F, 10, true)
                );
            }
        }
    }

    private static void playDetainerWarpRamSound(ServerLevel level, Vec3 pos) {
        level.playSound(null, pos.x, pos.y, pos.z, SoundEvents.WARDEN_SONIC_BOOM, SoundSource.PLAYERS, 2.0F, 0.55F);
        level.playSound(null, pos.x, pos.y, pos.z, SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 1.40F, 0.52F);
        level.playSound(null, pos.x, pos.y, pos.z, SoundEvents.ZOMBIE_ATTACK_IRON_DOOR, SoundSource.PLAYERS, 1.45F, 0.58F);
        level.playSound(null, pos.x, pos.y, pos.z, SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 1.35F, 0.78F);
        level.playSound(null, pos.x, pos.y, pos.z, SoundEvents.TRIDENT_THUNDER, SoundSource.PLAYERS, 1.30F, 0.65F);
    }

    /**
     * Triggers the landing shockwave ONLY when descending at least 15.0 blocks from peak airborne altitude
     * while Alt Acceleration Mode is active (ignores normal jumps, walking off ledges, or < 15-block drops).
     */
    private static void checkLandingShockwave(ServerLevel level, Player player, boolean accelMode) {
        var data = player.getPersistentData();
        int lastWaveTick = data.getInt("astrotech_last_wave_tick");
        boolean onCooldown = (player.tickCount - lastWaveTick) < WARP_SHOCKWAVE_COOLDOWN_TICKS;

        boolean onGroundNow = player.onGround();
        boolean wasAirborne = data.getBoolean("astrotech_was_airborne");
        double currentY = player.getY();

        if (!onGroundNow) {
            if (!wasAirborne) {
                data.putBoolean("astrotech_was_airborne", true);
                data.putDouble("astrotech_peak_y", currentY);
                data.putBoolean("astrotech_had_boost_airborne", accelMode);
            } else {
                double peakY = data.getDouble("astrotech_peak_y");
                if (currentY > peakY) {
                    data.putDouble("astrotech_peak_y", currentY);
                }
                if (accelMode) {
                    data.putBoolean("astrotech_had_boost_airborne", true);
                }
            }
        } else {
            if (wasAirborne) {
                double peakY = data.getDouble("astrotech_peak_y");
                double dropBlocks = peakY - currentY;
                boolean hadBoostAirborne = data.getBoolean("astrotech_had_boost_airborne");

                data.putBoolean("astrotech_was_airborne", false);
                data.putBoolean("astrotech_had_boost_airborne", false);
                data.putDouble("astrotech_peak_y", currentY);

                if (accelMode && hadBoostAirborne && dropBlocks >= WARP_LANDING_MIN_DROP_BLOCKS && !onCooldown) {
                    detonateWarpShockwave(level, player, player.getX(), currentY + 0.08, player.getZ());
                }
            } else {
                data.putDouble("astrotech_peak_y", currentY);
                data.putBoolean("astrotech_had_boost_airborne", false);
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
