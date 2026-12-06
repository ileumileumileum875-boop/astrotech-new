package com.astrotech.event;

import com.astrotech.AstroTechMod;
import com.astrotech.init.ModItems;
import com.astrotech.init.ModParticles;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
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

            if (player.getAbilities().flying) {
                if (accelMode) {
                    applySmooth25xZeroInertiaFlight(player);
                    if (!player.level().isClientSide && player.level() instanceof ServerLevel serverLevel) {
                        spawnCustomSparks(serverLevel, player, true);
                    }
                } else {
                    if (!player.level().isClientSide && player.level() instanceof ServerLevel serverLevel) {
                        if (player.tickCount % 2 == 0) {
                            spawnCustomSparks(serverLevel, player, false);
                        }
                    }
                }
            } else if (accelMode) {
                if (!player.level().isClientSide && player.level() instanceof ServerLevel serverLevel) {
                    spawnCustomSparks(serverLevel, player, true);
                }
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
            // Instant stop: removes all creative flight sliding/inertia when keys are released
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
            // Smooth, continuous 2.5x creative flight speed (~1.35 blocks/tick) without stuttering
            player.setDeltaMovement(moveDir.scale(1.35));
            player.hurtMarked = true;
        }
    }

    private static void spawnCustomSparks(ServerLevel level, Player player, boolean intense) {
        try {
            ParticleOptions spark = ModParticles.ASTRO_SPARK.isPresent()
                    ? ModParticles.ASTRO_SPARK.get()
                    : ParticleTypes.FLAME;

            RandomSource rand = player.getRandom();
            Vec3 look = player.getLookAngle();
            Vec3 forward = new Vec3(look.x, 0, look.z);
            if (forward.lengthSqr() < 1.0E-4) {
                forward = new Vec3(0, 0, 1);
            } else {
                forward = forward.normalize();
            }
            Vec3 right = new Vec3(-forward.z, 0, forward.x);

            double chestY = player.getY() + 1.15;
            Vec3 corePos = new Vec3(player.getX(), chestY, player.getZ()).add(forward.scale(0.45));
            Vec3 backPos = new Vec3(player.getX(), chestY + 0.05, player.getZ()).subtract(forward.scale(0.42));

            // 1. Front Core Jagged Electric Sparks
            int coreCount = intense ? 8 : 2;
            for (int i = 0; i < coreCount; i++) {
                double angle = rand.nextDouble() * Math.PI * 2.0;
                double radius = intense ? 0.30 : 0.15;
                Vec3 offset = right.scale(Math.cos(angle) * radius).add(0, Math.sin(angle) * radius, 0);
                Vec3 p = corePos.add(offset);
                level.sendParticles(spark,
                        p.x, p.y, p.z, 1,
                        forward.x * 0.14 + (rand.nextDouble() - 0.5) * 0.12,
                        (rand.nextDouble() - 0.5) * 0.12,
                        forward.z * 0.14 + (rand.nextDouble() - 0.5) * 0.12,
                        intense ? 0.09 : 0.02);
            }

            // 2. Back Anti-Gravity Wheel Jagged Electric Sparks (no straight laser lines)
            int wheelCount = intense ? 24 : 4;
            for (int i = 0; i < wheelCount; i++) {
                double angle = rand.nextDouble() * Math.PI * 2.0;
                double radius = intense ? (0.35 + rand.nextDouble() * 0.72) : (0.50 + rand.nextDouble() * 0.38);
                Vec3 offset = right.scale(Math.cos(angle) * radius).add(0, Math.sin(angle) * radius, 0);
                Vec3 p = backPos.add(offset);
                level.sendParticles(spark,
                        p.x, p.y, p.z, 1,
                        -forward.x * (intense ? 0.25 : 0.05) + (rand.nextDouble() - 0.5) * 0.18,
                        (rand.nextDouble() - 0.5) * 0.22,
                        -forward.z * (intense ? 0.25 : 0.05) + (rand.nextDouble() - 0.5) * 0.18,
                        intense ? 0.12 : 0.03);
            }
        } catch (Throwable ignored) {
        }
    }
}
