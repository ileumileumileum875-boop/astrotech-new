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

    /**
     * Exact world-space dead-center of the back anti-gravity disc's rear face.
     * In astro_suit.geo.json:
     * - Y center = 18.5 / 16.0 = 1.15625 blocks above player Y (adjusted when crouching)
     * - Z back face of hub/energy disc = 8.96 / 16.0 = 0.56 blocks behind player body center
     */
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
        double yOffset = player.isCrouching() ? 0.96 : 1.15625;
        return new Vec3(player.getX(), player.getY() + yOffset, player.getZ()).add(forward.scale(0.28));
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
                spawnCoreOnlyParticles(serverLevel, player, accelMode);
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

    private static void spawnCoreOnlyParticles(ServerLevel level, Player player, boolean accelMode) {
        try {
            ParticleOptions coreSpark = ModParticles.ASTRO_SPARK.isPresent()
                    ? ModParticles.ASTRO_SPARK.get()
                    : ParticleTypes.FLAME;

            RandomSource rand = player.getRandom();
            float bodyYawRad = player.yBodyRot * Mth.DEG_TO_RAD;
            Vec3 forward = new Vec3(-Mth.sin(bodyYawRad), 0.0, Mth.cos(bodyYawRad)).normalize();
            Vec3 right = new Vec3(-forward.z, 0.0, forward.x);

            // Front chest core sparks only (hovering tightly near the front core)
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
