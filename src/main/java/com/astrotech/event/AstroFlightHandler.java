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
                    applyWarpAccelerationFlight(player);
                    if (!player.level().isClientSide && player.level() instanceof ServerLevel serverLevel) {
                        spawnLaserAndSparkParticles(serverLevel, player, true);
                    }
                } else {
                    if (!player.level().isClientSide && player.level() instanceof ServerLevel serverLevel) {
                        if (player.tickCount % 2 == 0) {
                            spawnLaserAndSparkParticles(serverLevel, player, false);
                        }
                    }
                }
            } else if (accelMode) {
                // Even while standing/walking, Acceleration Mode generates intense orange laser sparks!
                if (!player.level().isClientSide && player.level() instanceof ServerLevel serverLevel) {
                    spawnLaserAndSparkParticles(serverLevel, player, true);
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

    public static void applyWarpAccelerationFlight(Player player) {
        float forwardInput = player.zza;
        float strafeInput = player.xxa;
        boolean ascending = player.getPersistentData().getBoolean("astrotech_up");
        boolean descending = player.isShiftKeyDown();

        boolean hasInput = Math.abs(forwardInput) > 0.05F
                || Math.abs(strafeInput) > 0.05F
                || ascending
                || descending;

        if (!hasInput) {
            // Instant dead stop: completely eliminates vanilla creative flight sliding!
            if (player.getDeltaMovement().lengthSqr() > 1.0E-5) {
                player.setDeltaMovement(Vec3.ZERO);
                player.hurtMarked = true;
            }
            return;
        }

        // High-speed staccato warp-step bursts (teleport-like snappy movement)
        int cycle = player.tickCount % 3;
        if (cycle == 0) {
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
                // Moving forward follows full 3D look angle (including pitch up/down)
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
                // High speed burst (3.1 blocks/tick peak)
                player.setDeltaMovement(moveDir.scale(3.1));
                player.hurtMarked = true;
            }
        } else {
            // Hard brake between bursts -> crisp, stutter-step teleport feel with zero drift
            player.setDeltaMovement(Vec3.ZERO);
            player.hurtMarked = true;
        }
    }

    private static void spawnLaserAndSparkParticles(ServerLevel level, Player player, boolean intense) {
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

            // 1. Front Core Particles
            int coreCount = intense ? 8 : 2;
            for (int i = 0; i < coreCount; i++) {
                double angle = rand.nextDouble() * Math.PI * 2.0;
                double radius = intense ? 0.32 : 0.16;
                Vec3 offset = right.scale(Math.cos(angle) * radius).add(0, Math.sin(angle) * radius, 0);
                Vec3 p = corePos.add(offset);
                level.sendParticles(spark,
                        p.x, p.y, p.z, 1,
                        forward.x * 0.16, (rand.nextDouble() - 0.5) * 0.12, forward.z * 0.16,
                        intense ? 0.10 : 0.03);
            }

            // 2. Back Anti-Gravity Wheel Particles + Radial Orange Laser Beams in Acceleration Mode
            int wheelCount = intense ? 24 : 4;
            for (int i = 0; i < wheelCount; i++) {
                double angle = rand.nextDouble() * Math.PI * 2.0;
                double radius = intense ? (0.35 + rand.nextDouble() * 0.75) : (0.50 + rand.nextDouble() * 0.40);
                Vec3 radialDir = right.scale(Math.cos(angle)).add(0, Math.sin(angle), 0);
                Vec3 p = backPos.add(radialDir.scale(radius));

                level.sendParticles(spark,
                        p.x, p.y, p.z, 1,
                        radialDir.x * (intense ? 0.35 : 0.06) - forward.x * 0.15,
                        radialDir.y * (intense ? 0.35 : 0.06),
                        radialDir.z * (intense ? 0.35 : 0.06) - forward.z * 0.15,
                        intense ? 0.15 : 0.03);
            }

            // 3. Laser Streaks radiating outward from the wheel when Acceleration Mode is ON
            if (intense) {
                for (int beam = 0; beam < 4; beam++) {
                    double bAngle = rand.nextDouble() * Math.PI * 2.0;
                    Vec3 bDir = right.scale(Math.cos(bAngle)).add(0, Math.sin(bAngle), 0);
                    for (int step = 1; step <= 4; step++) {
                        Vec3 lp = backPos.add(bDir.scale(0.35 + step * 0.22));
                        level.sendParticles(spark, lp.x, lp.y, lp.z, 1, 0, 0, 0, 0.01);
                        if (step % 2 == 0) {
                            level.sendParticles(ParticleTypes.FLAME, lp.x, lp.y, lp.z, 1, 0, 0, 0, 0.01);
                        }
                    }
                }
            }
        } catch (Throwable ignored) {
        }
    }
}
