package com.astrotech.event;

import com.astrotech.AstroTechMod;
import com.astrotech.init.ModItems;
import com.astrotech.init.ModParticles;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.List;
import java.util.Optional;

@Mod.EventBusSubscriber(modid = AstroTechMod.MODID)
public class AstroFlightHandler {

    // 500 HP Warden / (5.0 sec * 20 ticks/sec) = 5.0 damage per tick (100 DPS)
    public static final float EAR_LASER_DAMAGE_PER_TICK = 5.0F;
    public static final double EAR_LASER_RANGE = 64.0;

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

    public static Vec3 getCoreCenterPos(Player player) {
        float bodyYawRad = player.yBodyRot * Mth.DEG_TO_RAD;
        Vec3 forward = new Vec3(-Mth.sin(bodyYawRad), 0.0, Mth.cos(bodyYawRad)).normalize();
        double yOffset = player.isCrouching() ? 0.98 : 1.175;
        return new Vec3(player.getX(), player.getY() + yOffset, player.getZ()).add(forward.scale(0.26));
    }

    public static class LaserRayResult {
        public final Vec3 hitPos;
        public final Entity hitEntity;

        public LaserRayResult(Vec3 hitPos, Entity hitEntity) {
            this.hitPos = hitPos;
            this.hitEntity = hitEntity;
        }
    }

    public static LaserRayResult traceEarLaser(Player player, float partialTicks) {
        Level level = player.level();
        Vec3 eyePos = player.getEyePosition(partialTicks);
        Vec3 lookVec = player.getViewVector(partialTicks).normalize();
        Vec3 endPos = eyePos.add(lookVec.scale(EAR_LASER_RANGE));

        BlockHitResult blockHit = level.clip(new ClipContext(
                eyePos, endPos, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        Vec3 closestHitPos = blockHit.getType() != HitResult.Type.MISS ? blockHit.getLocation() : endPos;
        double closestDistSqr = eyePos.distanceToSqr(closestHitPos);
        Entity closestEntity = null;

        AABB searchBox = player.getBoundingBox().expandTowards(lookVec.scale(EAR_LASER_RANGE)).inflate(1.2);
        List<Entity> candidates = level.getEntities(player, searchBox,
                e -> e.isPickable() && e.isAlive() && !e.isSpectator() && e != player.getVehicle());

        for (Entity candidate : candidates) {
            AABB entityBox = candidate.getBoundingBox().inflate(0.42);
            Optional<Vec3> clipPt = entityBox.clip(eyePos, closestHitPos);
            if (entityBox.contains(eyePos)) {
                closestEntity = candidate;
                closestHitPos = eyePos;
                closestDistSqr = 0.0;
            } else if (clipPt.isPresent()) {
                double dSqr = eyePos.distanceToSqr(clipPt.get());
                if (dSqr < closestDistSqr) {
                    closestDistSqr = dSqr;
                    closestHitPos = clipPt.get();
                    closestEntity = candidate;
                }
            }
        }

        return new LaserRayResult(closestHitPos, closestEntity);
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
            boolean laserFiring = player.getPersistentData().getBoolean("astrotech_laser");

            if (player.getAbilities().flying && accelMode) {
                applySmooth25xZeroInertiaFlight(player);
            }

            if (!player.level().isClientSide && player.level() instanceof ServerLevel serverLevel) {
                spawnCoreOnlyParticles(serverLevel, player, accelMode);
                if (laserFiring) {
                    processEarLaserServerTick(serverLevel, player);
                }
            }
        } else {
            if (!player.isCreative() && !player.isSpectator() && player.getAbilities().mayfly) {
                player.getAbilities().mayfly = false;
                player.getAbilities().flying = false;
                player.getPersistentData().putBoolean("astrotech_boost", false);
                player.getPersistentData().putBoolean("astrotech_laser", false);
                if (!player.level().isClientSide) {
                    player.onUpdateAbilities();
                }
            }
        }
    }

    private static void processEarLaserServerTick(ServerLevel level, Player player) {
        try {
            LaserRayResult hit = traceEarLaser(player, 1.0F);
            Vec3 hitPos = hit.hitPos;

            // Rapid laser hum / buzz sound ("드르르르륵")
            if (player.tickCount % 2 == 0) {
                level.playSound(null, player.getX(), player.getY() + 1.4, player.getZ(),
                        SoundEvents.BEACON_AMBIENT, SoundSource.PLAYERS, 0.55F, 1.95F);
            }

            if (hit.hitEntity != null) {
                Entity target = hit.hitEntity;
                Vec3 prevMotion = target.getDeltaMovement();

                // Remove invulnerability frames BEFORE & AFTER hit so laser shreds every single tick (20 hits/sec)!
                target.invulnerableTime = 0;
                if (target instanceof LivingEntity living) {
                    living.invulnerableTime = 0;
                }

                boolean damaged = target.hurt(player.damageSources().indirectMagic(player, player), EAR_LASER_DAMAGE_PER_TICK);

                target.invulnerableTime = 0;
                if (target instanceof LivingEntity living) {
                    living.invulnerableTime = 0;
                }

                // Prevent excessive knockback launch so target stays locked inside the continuous beam
                if (damaged) {
                    target.setDeltaMovement(prevMotion.x * 0.45, Math.min(prevMotion.y, 0.12), prevMotion.z * 0.45);
                    target.hurtMarked = true;

                    if (player.tickCount % 2 == 0) {
                        level.playSound(null, hitPos.x, hitPos.y, hitPos.z,
                                SoundEvents.GENERIC_BURN, SoundSource.PLAYERS, 0.45F, 1.85F);
                    }
                }
            }

            // Spawn glowing orange-gold impact sparks at the laser hit point
            ParticleOptions spark = ModParticles.ASTRO_SPARK.isPresent()
                    ? ModParticles.ASTRO_SPARK.get()
                    : ParticleTypes.FLAME;
            level.sendParticles(spark, hitPos.x, hitPos.y, hitPos.z, 4, 0.12, 0.12, 0.12, 0.08);
            level.sendParticles(ParticleTypes.FLAME, hitPos.x, hitPos.y, hitPos.z, 2, 0.08, 0.08, 0.08, 0.04);
        } catch (Throwable ignored) {
        }
    }

    public static void applySmooth25xZeroInertiaFlight(Player player) {
        float forwardInput = player.zza;
        float strafeInput = player.xxa;
        boolean ascending = player.getPersistentData().getBoolean("astrotech_up");
        boolean descending = player.isShiftKeyDown();

        boolean hasInput = Math.abs(forwardInput) > 0.05F
                || Math.abs(strafeInput) > 0.05F
                || ascending
                || descending;

        if (!hasInput) {
            if (player.getDeltaMovement().lengthSqr() > 1.0E-5) {
                player.setDeltaMovement(Vec3.ZERO);
                player.hurtMarked = true;
            }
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
        }
    }

    private static void spawnCoreOnlyParticles(ServerLevel level, Player player, boolean accelMode) {
        try {
            ParticleOptions coreSpark = ModParticles.ASTRO_SPARK.isPresent()
                    ? ModParticles.ASTRO_SPARK.get()
                    : ParticleTypes.FLAME;

            RandomSource rand = player.getRandom();
            float bodyYawRad = player.yBodyRot * Mth.DEG_TO_RAD;
            Vec3 forward = new Vec3(-Mth.sin(bodyYawRad), 0.0, Mth.cos(bodyYawRad)).normalize();
            Vec3 right = new Vec3(-forward.z, 0.0, forward.x);

            Vec3 corePos = getCoreCenterPos(player);
            int coreCount = accelMode ? 5 : 2;
            for (int i = 0; i < coreCount; i++) {
                double angle = rand.nextDouble() * Math.PI * 2.0;
                double radius = 0.08 + rand.nextDouble() * 0.11;
                Vec3 offset = right.scale(Math.cos(angle) * radius).add(0.0, Math.sin(angle) * radius, 0.0);
                Vec3 p = corePos.add(offset);
                level.sendParticles(coreSpark,
                        p.x, p.y, p.z, 1,
                        (rand.nextDouble() - 0.5) * 0.015,
                        (rand.nextDouble() - 0.5) * 0.015,
                        (rand.nextDouble() - 0.5) * 0.015,
                        0.005);
            }
        } catch (Throwable ignored) {
        }
    }
}
