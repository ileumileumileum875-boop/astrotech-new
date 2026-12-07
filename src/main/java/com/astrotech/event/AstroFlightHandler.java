package com.astrotech.event;

import com.astrotech.AstroTechMod;
import com.astrotech.init.ModItems;
import com.astrotech.init.ModParticles;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = AstroTechMod.MODID)
public class AstroFlightHandler {

    public static boolean isWearingSuit(Player player) {
        return player != null && player.getItemBySlot(EquipmentSlot.CHEST).is(ModItems.ASTRO_CHESTPLATE.get());
    }

    public static Vec3 getWheelCenterPos(Player player) {
        float bodyYawRad = player.yBodyRot * Mth.DEG_TO_RAD;
        Vec3 forward = new Vec3(-Mth.sin(bodyYawRad), 0.0, Mth.cos(bodyYawRad)).normalize();
        return new Vec3(player.getX(), player.getY() + 1.15, player.getZ()).subtract(forward.scale(0.48));
    }

    public static Vec3 getCoreCenterPos(Player player) {
        float bodyYawRad = player.yBodyRot * Mth.DEG_TO_RAD;
        Vec3 forward = new Vec3(-Mth.sin(bodyYawRad), 0.0, Mth.cos(bodyYawRad)).normalize();
        return new Vec3(player.getX(), player.getY() + 1.15, player.getZ()).add(forward.scale(0.28));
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
                applySmooth25xZeroInertiaFlight(player);
            }

            if (!player.level().isClientSide && player.level() instanceof ServerLevel serverLevel) {
                spawnSuitParticles(serverLevel, player, accelMode);
            }
        } else {
            if (!player.isCreative() && !player.isSpectator() && player.getAbilities().mayfly) {
                player.getAbilities().mayfly = false;
                player.getAbilities().flying = false;
                player.getPersistentData().putBoolean("astrotech_boost", false);
                if (!player.level().isClientSide) {
                    player.onUpdateAbilities();
                }
            }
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
            player.setDeltaMovement(moveDir.scale(1.35));
            player.hurtMarked = true;
        }
    }

    private static void spawnSuitParticles(ServerLevel level, Player player, boolean accelMode) {
        try {
            ParticleOptions coreSpark = ModParticles.ASTRO_SPARK.isPresent()
                    ? ModParticles.ASTRO_SPARK.get()
                    : ParticleTypes.FLAME;

            ParticleOptions wheelStreak = ModParticles.ASTRO_STREAK.isPresent()
                    ? ModParticles.ASTRO_STREAK.get()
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

            Vec3 wheelCenter = getWheelCenterPos(player);
            double wheelSpeed = accelMode ? 0.85 : 0.28;
            double wheelAngle = -(player.tickCount * wheelSpeed);

            int hubPoints = accelMode ? 6 : 4;
            double hubRadius = accelMode ? 0.10 : 0.07;
            for (int i = 0; i < hubPoints; i++) {
                double a = wheelAngle + (i * (Math.PI * 2.0 / hubPoints));
                Vec3 radial = right.scale(Math.cos(a) * hubRadius).add(0.0, Math.sin(a) * hubRadius, 0.0);
                Vec3 sp = wheelCenter.add(radial);
                Vec3 tangent = right.scale(-Math.sin(a) * 0.03).add(0.0, Math.cos(a) * 0.03, 0.0);
                level.sendParticles(wheelStreak,
                        sp.x, sp.y, sp.z, 1,
                        tangent.x, tangent.y, tangent.z,
                        0.01);
            }

            double prevX = player.getPersistentData().getDouble("astrotech_prev_wx");
            double prevY = player.getPersistentData().getDouble("astrotech_prev_wy");
            double prevZ = player.getPersistentData().getDouble("astrotech_prev_wz");
            boolean hasPrev = player.getPersistentData().getBoolean("astrotech_has_prev_w");

            if (hasPrev) {
                Vec3 prevPos = new Vec3(prevX, prevY, prevZ);
                double dist = wheelCenter.distanceTo(prevPos);
                if (dist > 0.02 && dist < 8.0) {
                    int steps = Math.min(24, Math.max(3, (int) (dist * 14.0)));
                    for (int s = 0; s <= steps; s++) {
                        double t = (double) s / (double) steps;
                        Vec3 linePt = prevPos.lerp(wheelCenter, t);
                        level.sendParticles(wheelStreak,
                                linePt.x, linePt.y, linePt.z, 1,
                                0.0, 0.0, 0.0,
                                0.0);
                    }
                }
            }

            player.getPersistentData().putDouble("astrotech_prev_wx", wheelCenter.x);
            player.getPersistentData().putDouble("astrotech_prev_wy", wheelCenter.y);
            player.getPersistentData().putDouble("astrotech_prev_wz", wheelCenter.z);
            player.getPersistentData().putBoolean("astrotech_has_prev_w", true);
        } catch (Throwable ignored) {
        }
    }
}
