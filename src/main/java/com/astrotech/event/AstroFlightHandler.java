package com.astrotech.event;

import com.astrotech.AstroTechMod;
import com.astrotech.entity.AstroDetainerClawVehicleEntity;
import com.astrotech.entity.AstroLaserEntity;
import net.minecraftforge.event.entity.EntityMountEvent;
import com.astrotech.init.ModItems;
import com.astrotech.init.ModParticles;
import com.astrotech.network.CoreStatePacket;
import com.astrotech.network.DetainerBeamPacket;
import com.astrotech.network.ModNetwork;
import com.astrotech.network.WarpShockwavePacket;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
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

    // Infinite Self-Generating Core & Absorbed Overcharge Energy Constants
    public static final float CORE_MAX_ENERGY = 100.0F;
    public static final float EXTRA_MAX_ENERGY = 100.0F;
    public static final int CORE_OVERHEAT_DURATION_TICKS = 150; // 7.5 seconds Groggy restriction on frontal core hit
    public static final float CORE_RECHARGE_PER_TICK = 2.0F;
    public static final float DRAIN_WARP_MOVING_PER_TICK = 0.0F; // Infinite core energy!
    public static final float DRAIN_WARP_HOVER_PER_TICK = 0.0F;
    public static final float COST_JET_BURST = 0.0F;
    public static final float COST_WARP_RAM_PER_HIT = 0.0F;
    public static final float COST_LANDING_SHOCKWAVE = 0.0F;
    public static final float COST_TERRAIN_BREAK_PER_BLOCK = 0.0F;
    public static final float MAX_TERRAIN_BREAK_HARDNESS = 12.0F;

    // Detainer Mechanical Claw Constants
    public static final int CLAW_CHARGE_REQUIRED_TICKS = 40;      // 2.0 seconds (40 ticks)
    public static final float CLAW_BEAM_BASE_DAMAGE = 6.5F;       // Base damage per 2-tick pulse (infinite core)
    public static final float CLAW_BEAM_OVERCHARGE_DAMAGE = 11.5F; // Boosted firepower when Extra Energy > 0
    public static final float EXTRA_ENERGY_BEAM_DRAIN_PER_TICK = 0.45F; // Drains Extra Energy when breaking blocks/overcharging
    public static final float EXTRA_ENERGY_BOOST_DRAIN_PER_TICK = 0.14F;
    public static final boolean SUIT_DETAINER_ARMS_ENABLED = false;      // Temporarily detached until major overhaul
    public static final float BRACE_GUARD_DAMAGE_MULTIPLIER = 0.15F;     // 85% damage reduction during grounded Shift Brace Guard

    private static final Map<UUID, Map<UUID, Long>> DETAINER_RAM_COOLDOWNS = new HashMap<>();

    public static boolean isWearingSuit(Player player) {
        return player != null && player.getItemBySlot(EquipmentSlot.CHEST).is(ModItems.ASTRO_CHESTPLATE.get());
    }

    public static boolean isRidingDetainerClaw(Player player) {
        return player != null && player.getVehicle() instanceof AstroDetainerClawVehicleEntity;
    }

    public static boolean hasAstroSystemActive(Player player) {
        return isWearingSuit(player) || isRidingDetainerClaw(player);
    }

    public static boolean isClawAimActive(Player player) {
        if (!SUIT_DETAINER_ARMS_ENABLED && !isRidingDetainerClaw(player)) return false;
        return hasAstroSystemActive(player)
                && !isCoreOverheated(player)
                && !player.getPersistentData().getBoolean("astrotech_boost")
                && player.getPersistentData().getBoolean("astrotech_claw_aim");
    }

    @SubscribeEvent
    public static void onEntityMount(EntityMountEvent event) {
        if (event.isDismounting()
                && event.getEntityBeingMounted() instanceof AstroDetainerClawVehicleEntity vehicle
                && event.getEntityMounting() instanceof Player player) {
            if (player.isAlive() && vehicle.isAlive() && !player.getPersistentData().getBoolean("astrotech_tilde_dismount")) {
                event.setCanceled(true);
            }
        }
    }

    public static boolean isClawAbsorbing(Player player) {
        return isClawAimActive(player) && player.getPersistentData().getBoolean("astrotech_claw_absorbing");
    }

    /**
     * Mechanical Arm Brace Guard Stance:
     * Active ONLY when standing on the ground (not airborne/flying), holding Shift,
     * with Alt warp boost OFF and not in Groggy state.
     */
    public static boolean isBraceGuarding(Player player) {
        if (!isWearingSuit(player) || isCoreOverheated(player)) {
            return false;
        }
        var data = player.getPersistentData();
        if (data.getBoolean("astrotech_boost")) {
            return false;
        }
        if (!player.onGround() || player.getAbilities().flying) {
            return false;
        }
        if (!player.isShiftKeyDown()) {
            return false;
        }
        if (data.getBoolean("astrotech_claw_firing") || data.getBoolean("astrotech_claw_absorbing")) {
            return false;
        }
        return true;
    }

    @SubscribeEvent
    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (isClawAimActive(event.getEntity())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onRightClickItem(PlayerInteractEvent.RightClickItem event) {
        if (isClawAimActive(event.getEntity())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onEntityInteract(PlayerInteractEvent.EntityInteract event) {
        if (isClawAimActive(event.getEntity())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onEntityInteractSpecific(PlayerInteractEvent.EntityInteractSpecific event) {
        if (isClawAimActive(event.getEntity())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onLeftClickBlock(PlayerInteractEvent.LeftClickBlock event) {
        if (isClawAimActive(event.getEntity())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onAttackEntity(AttackEntityEvent event) {
        if (isClawAimActive(event.getEntity())) {
            event.setCanceled(true);
        }
    }

    public static float getCoreEnergy(Player player) {
        var data = player.getPersistentData();
        if (!data.getBoolean("astrotech_core_init")) {
            data.putBoolean("astrotech_core_init", true);
            data.putFloat("astrotech_core_energy", CORE_MAX_ENERGY);
            data.putFloat("astrotech_extra_energy", 0.0F);
            data.putInt("astrotech_core_overheat", 0);
            data.putInt("astrotech_core_hit_alert", 0);
        }
        if (isCoreOverheated(player)) {
            return 0.0F;
        }
        // Infinite self-sustaining core always stays at 100% unless in Groggy state!
        data.putFloat("astrotech_core_energy", CORE_MAX_ENERGY);
        return CORE_MAX_ENERGY;
    }

    public static float getExtraEnergy(Player player) {
        var data = player.getPersistentData();
        if (!data.getBoolean("astrotech_core_init")) {
            getCoreEnergy(player);
        }
        return Mth.clamp(data.getFloat("astrotech_extra_energy"), 0.0F, EXTRA_MAX_ENERGY);
    }

    public static void addExtraEnergy(ServerPlayer player, float gain) {
        if (player == null || gain <= 0.0F) return;
        float cur = getExtraEnergy(player);
        float next = Mth.clamp(cur + gain, 0.0F, EXTRA_MAX_ENERGY);
        player.getPersistentData().putFloat("astrotech_extra_energy", next);
        syncCoreStateToClient(player, isCoreOverheated(player));
    }

    public static int getCoreOverheatTicks(Player player) {
        return Math.max(0, player.getPersistentData().getInt("astrotech_core_overheat"));
    }

    public static boolean isCoreOverheated(Player player) {
        return getCoreOverheatTicks(player) > 0;
    }

    public static void syncCoreStateToClient(ServerPlayer player, boolean forceDisableBoost) {
        if (ModNetwork.CHANNEL != null && player != null) {
            float energy = getCoreEnergy(player);
            float extra = getExtraEnergy(player);
            int overheat = getCoreOverheatTicks(player);
            int hitAlert = Math.max(0, player.getPersistentData().getInt("astrotech_core_hit_alert"));
            ModNetwork.CHANNEL.send(
                    PacketDistributor.PLAYER.with(() -> player),
                    new CoreStatePacket(energy, extra, overheat, hitAlert, forceDisableBoost)
            );
        }
    }

    /**
     * Triggered when the exposed chest core takes a heavy frontal hit:
     * Enters a 7.5-second Groggy state restricting warp flight, movement speed, and weapon output.
     */
    public static void triggerCoreGroggy(ServerPlayer player) {
        var data = player.getPersistentData();
        data.putFloat("astrotech_core_energy", 0.0F);
        data.putInt("astrotech_core_overheat", CORE_OVERHEAT_DURATION_TICKS);
        data.putBoolean("astrotech_boost", false);
        data.putBoolean("astrotech_claw_charging", false);
        data.putBoolean("astrotech_claw_firing", false);
        data.putBoolean("astrotech_claw_absorbing", false);
        data.putInt("astrotech_jet_launch_ticks", 0);

        player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, CORE_OVERHEAT_DURATION_TICKS, 1, false, false, true));
        player.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, CORE_OVERHEAT_DURATION_TICKS, 0, false, false, true));

        ServerLevel level = player.serverLevel();
        Vec3 corePos = getExactCoreCenter(player, 1.0F);
        level.playSound(null, corePos.x, corePos.y, corePos.z,
                SoundEvents.BEACON_DEACTIVATE, SoundSource.PLAYERS, 1.25F, 0.60F);
        level.playSound(null, corePos.x, corePos.y, corePos.z,
                SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 1.05F, 1.15F);
        level.sendParticles(ParticleTypes.LARGE_SMOKE, corePos.x, corePos.y, corePos.z, 18, 0.26, 0.26, 0.26, 0.04);

        syncCoreStateToClient(player, true);
    }

    /**
     * Emergency Core Purge (R key during Groggy state):
     * Consumes 100% of current Extra Energy ("추가 에너지") and reduces the Groggy cooldown
     * by that exact percentage (e.g., 100% -> 0.0s immediate recovery, 75% -> 75% shorter cooldown).
     */
    public static void performEmergencyCorePurge(ServerPlayer player) {
        if (player == null || !hasAstroSystemActive(player) || !isCoreOverheated(player)) {
            return;
        }
        float extra = getExtraEnergy(player);
        if (extra <= 0.05F) {
            return;
        }

        float extraRatio = Mth.clamp(extra / EXTRA_MAX_ENERGY, 0.0F, 1.0F);
        int curTicks = getCoreOverheatTicks(player);
        int nextTicks = (extraRatio >= 0.995F)
                ? 0
                : Math.max(0, Math.round(curTicks * (1.0F - extraRatio)));

        var data = player.getPersistentData();
        data.putFloat("astrotech_extra_energy", 0.0F);
        data.putInt("astrotech_core_overheat", nextTicks);
        data.putBoolean("astrotech_claw_aim", false);
        data.putBoolean("astrotech_claw_charging", false);
        data.putInt("astrotech_claw_charge_ticks", 0);
        data.putBoolean("astrotech_claw_firing", false);
        data.putBoolean("astrotech_claw_absorbing", false);

        player.removeEffect(MobEffects.MOVEMENT_SLOWDOWN);
        player.removeEffect(MobEffects.WEAKNESS);

        ServerLevel level = player.serverLevel();
        Vec3 corePos = getExactCoreCenter(player, 1.0F);

        if (nextTicks <= 0) {
            data.putFloat("astrotech_core_energy", CORE_MAX_ENERGY);
            level.playSound(null, corePos.x, corePos.y, corePos.z,
                    SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 1.25F, 1.65F);
            level.playSound(null, corePos.x, corePos.y, corePos.z,
                    SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 1.05F, 1.45F);
            ParticleOptions spark = ModParticles.ASTRO_SPARK.isPresent()
                    ? ModParticles.ASTRO_SPARK.get()
                    : ParticleTypes.FLAME;
            level.sendParticles(spark, corePos.x, corePos.y, corePos.z, 26, 0.32, 0.32, 0.32, 0.20);
            level.sendParticles(ParticleTypes.CLOUD, corePos.x, corePos.y, corePos.z, 14, 0.25, 0.25, 0.25, 0.08);
            syncCoreStateToClient(player, false);
        } else {
            player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, nextTicks, 1, false, false, true));
            player.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, nextTicks, 0, false, false, true));
            level.playSound(null, corePos.x, corePos.y, corePos.z,
                    SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 1.10F, 1.55F);
            level.sendParticles(ParticleTypes.CLOUD, corePos.x, corePos.y, corePos.z, 12, 0.22, 0.22, 0.22, 0.06);
            syncCoreStateToClient(player, true);
        }
    }

    /**
     * Main CORE energy is infinite (never depleted by actions); only Extra Energy is consumed when overcharging!
     */
    public static void consumeCoreEnergy(ServerPlayer player, float amount, boolean syncImmediately) {
        if (amount <= 0.001F) return;
        float extra = getExtraEnergy(player);
        if (extra > 0.0F) {
            float usedExtra = Math.min(extra, amount);
            player.getPersistentData().putFloat("astrotech_extra_energy", extra - usedExtra);
            if (syncImmediately) {
                syncCoreStateToClient(player, isCoreOverheated(player));
            }
        }
    }

    public static boolean tryAbsorbIncomingLaser(ServerPlayer player, Vec3 sourcePos, float energyGain) {
        if (!isClawAbsorbing(player)) {
            return false;
        }

        Vec3 look = player.getLookAngle().normalize();
        if (sourcePos != null) {
            Vec3 toSource = sourcePos.subtract(player.getEyePosition());
            if (toSource.lengthSqr() > 1.0E-4) {
                if (look.dot(toSource.normalize()) < -0.20) {
                    return false;
                }
            }
        }

        addExtraEnergy(player, energyGain);

        ServerLevel level = player.serverLevel();
        Vec3 catchPos = player.getEyePosition().add(look.scale(1.15)).subtract(0.0, 0.12, 0.0);

        int lastSound = player.getPersistentData().getInt("astrotech_last_absorb_sound");
        if (player.tickCount - lastSound >= 3) {
            player.getPersistentData().putInt("astrotech_last_absorb_sound", player.tickCount);
            level.playSound(null, catchPos.x, catchPos.y, catchPos.z,
                    SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 0.90F, 1.85F);
            level.playSound(null, catchPos.x, catchPos.y, catchPos.z,
                    SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.PLAYERS, 0.80F, 1.45F);
        }

        ParticleOptions spark = ModParticles.ASTRO_SPARK.isPresent()
                ? ModParticles.ASTRO_SPARK.get()
                : ParticleTypes.FLAME;
        level.sendParticles(spark, catchPos.x, catchPos.y, catchPos.z, 10, 0.25, 0.25, 0.25, 0.12);
        level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, catchPos.x, catchPos.y, catchPos.z, 6, 0.22, 0.22, 0.22, 0.06);

        return true;
    }

    /**
     * Rapid multi-hit continuous Detainer Dual-Laser Barrage ("드르르르륵"):
     * - Uses infinite CORE power so it never runs out of base energy
     * - When Extra Energy ("추가 에너지") > 0, boosts beam damage AND shatters/breaks blocks along the beam!
     */
    public static void tickContinuousDetainerBeam(ServerLevel level, ServerPlayer player) {
        if (!hasAstroSystemActive(player)) return;
        var data = player.getPersistentData();
        boolean active = !isCoreOverheated(player)
                && !data.getBoolean("astrotech_boost")
                && data.getBoolean("astrotech_claw_aim")
                && data.getBoolean("astrotech_claw_firing");

        if (!active) {
            if (data.getBoolean("astrotech_was_firing_beam")) {
                data.putBoolean("astrotech_was_firing_beam", false);
                if (ModNetwork.CHANNEL != null) {
                    ModNetwork.CHANNEL.send(
                            PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> player),
                            new DetainerBeamPacket(player.getId(), false, 0, 0, 0, 0, 0, 0, 0, 0, 0)
                    );
                }
            }
            return;
        }

        data.putBoolean("astrotech_was_firing_beam", true);

        float extraBefore = getExtraEnergy(player);
        boolean overcharged = extraBefore > 0.05F;

        Vec3 look = player.getLookAngle().normalize();
        Vec3 worldUp = new Vec3(0.0, 1.0, 0.0);
        Vec3 lookRight = look.cross(worldUp);
        if (lookRight.lengthSqr() < 1.0E-4) {
            lookRight = new Vec3(1.0, 0.0, 0.0);
        } else {
            lookRight = lookRight.normalize();
        }

        Vec3 eyeStart = player.getEyePosition();
        Vec3 rightStart;
        Vec3 leftStart;
        if (player.getVehicle() instanceof AstroDetainerClawVehicleEntity) {
            Vec3 highBase = player.position().add(0.0, 2.35, 0.0);
            rightStart = highBase.add(look.scale(0.95)).add(lookRight.scale(0.65));
            leftStart  = highBase.add(look.scale(0.95)).subtract(lookRight.scale(0.65));
        } else {
            Vec3 highBase = player.position().add(0.0, player.isCrouching() ? 1.96 : 2.22, 0.0);
            rightStart = highBase.add(look.scale(0.64)).add(lookRight.scale(0.56));
            leftStart  = highBase.add(look.scale(0.64)).subtract(lookRight.scale(0.56));
        }

        double range = overcharged ? 64.0 : 52.0;
        Vec3 rayEnd = eyeStart.add(look.scale(range));

        BlockHitResult blockHit = level.clip(new ClipContext(
                eyeStart, rayEnd, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player
        ));
        Vec3 actualEnd = blockHit.getType() != HitResult.Type.MISS ? blockHit.getLocation() : rayEnd;

        // When Extra Energy ("추가 에너지") is charged, the laser also shatters blocks along the beam & impact point!
        if (overcharged) {
            breakBlocksAlongOverchargedLaser(level, player, eyeStart, actualEnd, blockHit);
            consumeCoreEnergy(player, EXTRA_ENERGY_BEAM_DRAIN_PER_TICK, true);
        }

        AABB searchBox = new AABB(eyeStart, actualEnd).inflate(1.50);
        List<LivingEntity> candidates = level.getEntitiesOfClass(
                LivingEntity.class,
                searchBox,
                e -> e != player && e.isAlive() && !e.isSpectator() && e != player.getVehicle() && !e.isAlliedTo(player)
        );

        LivingEntity hitEntity = null;
        double bestDistSq = eyeStart.distanceToSqr(actualEnd);

        for (LivingEntity cand : candidates) {
            AABB expanded = cand.getBoundingBox().inflate(0.75);
            Optional<Vec3> hitPt = expanded.clip(eyeStart, actualEnd);
            if (hitPt.isPresent()) {
                double dSq = eyeStart.distanceToSqr(hitPt.get());
                if (dSq < bestDistSq) {
                    bestDistSq = dSq;
                    hitEntity = cand;
                    actualEnd = hitPt.get();
                }
            }
        }

        float tickDamage = overcharged ? CLAW_BEAM_OVERCHARGE_DAMAGE : CLAW_BEAM_BASE_DAMAGE;

        if (player.tickCount % 2 == 0) {
            level.playSound(null, eyeStart.x, eyeStart.y, eyeStart.z,
                    SoundEvents.GUARDIAN_ATTACK, SoundSource.PLAYERS, overcharged ? 1.45F : 1.20F, overcharged ? 1.65F : 1.85F);
            level.playSound(null, actualEnd.x, actualEnd.y, actualEnd.z,
                    overcharged ? SoundEvents.GENERIC_EXPLODE : SoundEvents.BLAZE_SHOOT,
                    SoundSource.PLAYERS, overcharged ? 0.85F : 0.75F, overcharged ? 1.35F : 1.95F);

            ParticleOptions spark = ModParticles.ASTRO_SPARK.isPresent()
                    ? ModParticles.ASTRO_SPARK.get()
                    : ParticleTypes.FLAME;
            level.sendParticles(spark, actualEnd.x, actualEnd.y, actualEnd.z, overcharged ? 16 : 11, 0.35, 0.35, 0.35, 0.22);
            level.sendParticles(ParticleTypes.FLAME, actualEnd.x, actualEnd.y, actualEnd.z, overcharged ? 10 : 7, 0.25, 0.25, 0.25, 0.14);
            if (overcharged) {
                level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, actualEnd.x, actualEnd.y, actualEnd.z, 6, 0.28, 0.28, 0.28, 0.12);
            }

            if (hitEntity != null) {
                hitEntity.invulnerableTime = 0;
                hitEntity.hurt(player.damageSources().indirectMagic(player, player), tickDamage);
                hitEntity.invulnerableTime = 0;

                double knockScale = overcharged ? 0.65 : 0.45;
                hitEntity.setDeltaMovement(
                        hitEntity.getDeltaMovement().x * 0.5 + look.x * knockScale,
                        Math.max(0.12, hitEntity.getDeltaMovement().y * 0.5 + look.y * 0.35),
                        hitEntity.getDeltaMovement().z * 0.5 + look.z * knockScale
                );
                hitEntity.hurtMarked = true;
            }
        }

        if (ModNetwork.CHANNEL != null && player.tickCount % 2 == 0) {
            ModNetwork.CHANNEL.send(
                    PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> player),
                    new DetainerBeamPacket(player.getId(), true,
                            rightStart.x, rightStart.y, rightStart.z,
                            leftStart.x, leftStart.y, leftStart.z,
                            actualEnd.x, actualEnd.y, actualEnd.z)
            );
        }
    }

    private static void breakBlocksAlongOverchargedLaser(ServerLevel level, ServerPlayer player,
                                                         Vec3 start, Vec3 end, BlockHitResult blockHit) {
        int broken = 0;
        if (blockHit.getType() == HitResult.Type.BLOCK) {
            BlockPos centerPos = blockHit.getBlockPos();
            for (int dx = -1; dx <= 1; dx++) {
                for (int dy = -1; dy <= 1; dy++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        if (Math.abs(dx) + Math.abs(dy) + Math.abs(dz) > 2) continue;
                        BlockPos pos = centerPos.offset(dx, dy, dz);
                        BlockState state = level.getBlockState(pos);
                        if (state.isAir() || !state.getFluidState().isEmpty()) continue;
                        float hardness = state.getDestroySpeed(level, pos);
                        if (hardness < 0.0F || hardness > MAX_TERRAIN_BREAK_HARDNESS) continue;
                        if (!level.mayInteract(player, pos)) continue;
                        if (level.destroyBlock(pos, false, player)) {
                            broken++;
                        }
                    }
                }
            }
        }
        if (broken > 0 && player.tickCount % 3 == 0) {
            level.playSound(null, end.x, end.y, end.z,
                    SoundEvents.ZOMBIE_ATTACK_IRON_DOOR, SoundSource.PLAYERS, 0.70F, 0.85F);
        }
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

    /**
     * Frontal Core Vulnerability (Disadvantage of Core-Equipped Suit):
     * Taking a frontal hit strikes the exposed chest reactor core and triggers a 7.5-second Groggy state!
     */
    @SubscribeEvent
    public static void onPlayerHurt(LivingHurtEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        if (!hasAstroSystemActive(player)) return;

        float dmg = event.getAmount();
        if (dmg <= 0.0F) return;

        DamageSource source = event.getSource();

        // Grounded Shift Brace Guard Stance: reduces ALL incoming damage by 85% and shields the chest core!
        if (isBraceGuarding(player) && !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            event.setAmount(dmg * BRACE_GUARD_DAMAGE_MULTIPLIER);

            ServerLevel level = player.serverLevel();
            float bodyYawRad = player.yBodyRot * Mth.DEG_TO_RAD;
            Vec3 bodyForward = new Vec3(-Mth.sin(bodyYawRad), 0.0, Mth.cos(bodyYawRad)).normalize();
            Vec3 guardPos = getExactCoreCenter(player, 1.0F).add(bodyForward.scale(0.32));

            level.playSound(null, guardPos.x, guardPos.y, guardPos.z,
                    SoundEvents.SHIELD_BLOCK, SoundSource.PLAYERS, 1.15F, 1.25F);
            level.playSound(null, guardPos.x, guardPos.y, guardPos.z,
                    SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 0.45F, 1.75F);

            ParticleOptions spark = ModParticles.ASTRO_SPARK.isPresent()
                    ? ModParticles.ASTRO_SPARK.get()
                    : ParticleTypes.FLAME;
            level.sendParticles(spark, guardPos.x, guardPos.y, guardPos.z, 14, 0.28, 0.28, 0.28, 0.16);
            return;
        }

        if (dmg < 1.5F) return;
        Vec3 sourcePos = source.getSourcePosition();
        if (sourcePos == null) {
            Entity attacker = source.getDirectEntity() != null ? source.getDirectEntity() : source.getEntity();
            if (attacker != null) {
                sourcePos = attacker.position().add(0.0, attacker.getBbHeight() * 0.5, 0.0);
            }
        }

        // If Right-Click Detainer Claw Absorption is active and attack is from the front, absorb it!
        if (isClawAbsorbing(player) && (source.isIndirect() || source.getDirectEntity() instanceof Projectile)) {
            if (tryAbsorbIncomingLaser(player, sourcePos, 4.0F)) {
                event.setCanceled(true);
                return;
            }
        }

        if (sourcePos == null) return;

        Vec3 toAttacker = sourcePos.subtract(player.position());
        Vec3 horizToAttacker = new Vec3(toAttacker.x, 0.0, toAttacker.z);
        if (horizToAttacker.lengthSqr() < 1.0E-4) return;
        horizToAttacker = horizToAttacker.normalize();

        float bodyYawRad = player.yBodyRot * Mth.DEG_TO_RAD;
        Vec3 bodyForward = new Vec3(-Mth.sin(bodyYawRad), 0.0, Mth.cos(bodyYawRad)).normalize();

        double dot = bodyForward.dot(horizToAttacker);
        if (dot > 0.32) {
            ServerLevel level = player.serverLevel();
            Vec3 corePos = getExactCoreCenter(player, 1.0F);
            player.getPersistentData().putInt("astrotech_core_hit_alert", 24);

            level.playSound(null, corePos.x, corePos.y, corePos.z,
                    SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 0.95F, 1.45F);
            level.playSound(null, corePos.x, corePos.y, corePos.z,
                    SoundEvents.ZOMBIE_ATTACK_IRON_DOOR, SoundSource.PLAYERS, 0.90F, 1.30F);

            ParticleOptions spark = ModParticles.ASTRO_SPARK.isPresent()
                    ? ModParticles.ASTRO_SPARK.get()
                    : ParticleTypes.FLAME;
            level.sendParticles(spark, corePos.x, corePos.y, corePos.z, 18, 0.25, 0.25, 0.25, 0.16);
            level.sendParticles(ParticleTypes.SMOKE, corePos.x, corePos.y, corePos.z, 10, 0.18, 0.18, 0.18, 0.04);

            // Frontal core impact triggers 7.5s Groggy state!
            if (!isCoreOverheated(player) && dmg >= 3.0F) {
                triggerCoreGroggy(player);
            } else {
                syncCoreStateToClient(player, isCoreOverheated(player));
            }
        }
    }

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Player player = event.player;
        if (player == null) return;

        boolean wearing = isWearingSuit(player);
        boolean ridingClaw = isRidingDetainerClaw(player);

        if (wearing || ridingClaw) {
            if (wearing && !player.getAbilities().mayfly) {
                player.getAbilities().mayfly = true;
                if (!player.level().isClientSide) {
                    player.onUpdateAbilities();
                }
            }
            player.fallDistance = 0.0F;

            boolean groggy = isCoreOverheated(player);
            boolean accelMode = !groggy && player.getPersistentData().getBoolean("astrotech_boost");
            boolean ctrlSprint = player.getPersistentData().getBoolean("astrotech_ctrl");
            boolean braceGuard = isBraceGuarding(player);
            player.getPersistentData().putBoolean("astrotech_brace_guard", braceGuard);

            if (groggy) {
                player.getPersistentData().putBoolean("astrotech_boost", false);
                player.getPersistentData().putInt("astrotech_jet_launch_ticks", 0);
            }

            if (ridingClaw) {
                // Vehicle handles its own travel() using applyVehicleAntiGravityFlight!
            } else if (player.getAbilities().flying) {
                applyAstroAntiGravityFlight(player, accelMode, ctrlSprint);
            } else {
                player.getPersistentData().putDouble("astrotech_cur_speed", 0.0);
                player.getPersistentData().putBoolean("astrotech_was_moving", false);
                player.getPersistentData().putInt("astrotech_jet_launch_ticks", 0);
            }

            if (!player.level().isClientSide && player.level() instanceof ServerLevel serverLevel && player instanceof ServerPlayer serverPlayer) {
                tickContinuousDetainerBeam(serverLevel, serverPlayer);
                if (isClawAbsorbing(serverPlayer)) {
                    sweepFrontClawAbsorption(serverLevel, serverPlayer);
                }

                updateServerCoreEnergyAndGroggy(serverLevel, serverPlayer, accelMode);

                boolean activeBoostAfterTick = !isCoreOverheated(serverPlayer) && serverPlayer.getPersistentData().getBoolean("astrotech_boost");
                Entity activeMover = (serverPlayer.getVehicle() instanceof AstroDetainerClawVehicleEntity cv) ? cv : serverPlayer;
                boolean isAirborneMover = (activeMover != serverPlayer) || serverPlayer.getAbilities().flying;
                if (activeBoostAfterTick && ctrlSprint && isAirborneMover) {
                    Vec3 vel = activeMover.getDeltaMovement();
                    if (vel.length() >= 1.45) {
                        handleTerrainBreakthrough(serverLevel, serverPlayer, vel);
                        handleDetainerWarpRam(serverLevel, serverPlayer, vel);
                    }
                }
                checkLandingShockwave(serverLevel, serverPlayer, activeBoostAfterTick);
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
                player.getPersistentData().putBoolean("astrotech_claw_aim", false);
                player.getPersistentData().putBoolean("astrotech_claw_charging", false);
                player.getPersistentData().putInt("astrotech_claw_charge_ticks", 0);
                player.getPersistentData().putBoolean("astrotech_claw_firing", false);
                player.getPersistentData().putBoolean("astrotech_claw_absorbing", false);
                player.getPersistentData().putBoolean("astrotech_brace_guard", false);
                DETAINER_RAM_COOLDOWNS.remove(player.getUUID());
                if (!player.level().isClientSide) {
                    player.onUpdateAbilities();
                }
            }
        }
    }

    private static void sweepFrontClawAbsorption(ServerLevel level, ServerPlayer player) {
        Vec3 look = player.getLookAngle().normalize();
        Vec3 frontCenter = player.getEyePosition().add(look.scale(1.4));
        AABB catchBox = new AABB(frontCenter, frontCenter).inflate(2.2);

        List<Projectile> projectiles = level.getEntitiesOfClass(
                Projectile.class,
                catchBox,
                p -> p.isAlive() && p.getOwner() != player
        );

        for (Projectile proj : projectiles) {
            float gain = (proj instanceof AstroLaserEntity) ? 4.5F : 3.0F;
            if (tryAbsorbIncomingLaser(player, proj.position(), gain)) {
                proj.discard();
            }
        }
    }

    private static void updateServerCoreEnergyAndGroggy(ServerLevel level, ServerPlayer player, boolean accelMode) {
        var data = player.getPersistentData();
        int hitAlert = data.getInt("astrotech_core_hit_alert");
        if (hitAlert > 0) {
            data.putInt("astrotech_core_hit_alert", hitAlert - 1);
        }

        int groggyTicks = getCoreOverheatTicks(player);
        if (groggyTicks > 0) {
            groggyTicks--;
            data.putInt("astrotech_core_overheat", groggyTicks);
            data.putFloat("astrotech_core_energy", 0.0F);
            data.putBoolean("astrotech_boost", false);
            data.putBoolean("astrotech_claw_charging", false);
            data.putBoolean("astrotech_claw_firing", false);
            data.putBoolean("astrotech_claw_absorbing", false);

            if (player.tickCount % 2 == 0) {
                Vec3 corePos = getExactCoreCenter(player, 1.0F);
                level.sendParticles(ParticleTypes.SMOKE, corePos.x, corePos.y, corePos.z, 2, 0.14, 0.14, 0.14, 0.02);
            }
            if (groggyTicks % 15 == 0 && groggyTicks > 0) {
                Vec3 corePos = getExactCoreCenter(player, 1.0F);
                level.playSound(null, corePos.x, corePos.y, corePos.z,
                        SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 0.25F, 1.65F);
            }

            if (groggyTicks == 0) {
                // 7.5s Groggy finished -> restore full 100% infinite core output!
                data.putFloat("astrotech_core_energy", CORE_MAX_ENERGY);
                Vec3 corePos = getExactCoreCenter(player, 1.0F);
                level.playSound(null, corePos.x, corePos.y, corePos.z,
                        SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 0.75F, 1.55F);
                syncCoreStateToClient(player, false);
            } else if (player.tickCount % 2 == 0) {
                syncCoreStateToClient(player, true);
            }
            return;
        }

        // Core produces infinite energy: always keep CORE at 100%
        data.putFloat("astrotech_core_energy", CORE_MAX_ENERGY);

        // If Extra Energy ("추가 에너지") is charged and Alt boost is active, gently spend Extra Energy for overcharge speed
        if (accelMode && getExtraEnergy(player) > 0.0F) {
            consumeCoreEnergy(player, EXTRA_ENERGY_BOOST_DRAIN_PER_TICK, false);
        }

        if (player.tickCount % 2 == 0) {
            syncCoreStateToClient(player, false);
        }
    }

    public static double getTargetFlightSpeed(boolean accelMode, boolean ctrlSprint) {
        if (accelMode) {
            return ctrlSprint ? WARP_CTRL_OVERDRIVE_SPEED : WARP_ACCEL_SPEED;
        }
        return ctrlSprint ? NORMAL_CTRL_FLIGHT_SPEED : NORMAL_ASTRO_FLIGHT_SPEED;
    }

    public static double getTargetFlightSpeedForPlayer(Player player, boolean accelMode, boolean ctrlSprint) {
        if (isCoreOverheated(player)) {
            return NORMAL_ASTRO_FLIGHT_SPEED * 0.45; // Restricted flight speed during 7.5s Groggy state
        }
        double base = getTargetFlightSpeed(accelMode, ctrlSprint);
        if (getExtraEnergy(player) > 0.05F) {
            base *= 1.22; // +22% speed overcharge when Extra Energy is charged!
        }
        return base;
    }

    public static Vec3 computeLocalWishDirection(Player player) {
        float forwardInput = player.zza;
        float strafeInput = player.xxa;
        boolean ascending = player.getPersistentData().getBoolean("astrotech_up");
        boolean descending = player.isShiftKeyDown() || player.getPersistentData().getBoolean("astrotech_down");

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
            if (curSpeed > 0.06) {
                curSpeed *= 0.80;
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

            double targetSpeed = getTargetFlightSpeedForPlayer(player, accelMode, ctrlSprint);
            double prevSpeed = Math.max(curSpeed, 0.0);
            if (targetSpeed > prevSpeed) {
                // Smooth progressive acceleration when Alt warp boost or Ctrl overdrive engages
                double rampUpRate = accelMode ? (ctrlSprint ? 0.068 : 0.055) : 0.14;
                double minStep = accelMode ? 0.042 : 0.032;
                double nextSpeed = prevSpeed + Math.max((targetSpeed - prevSpeed) * rampUpRate, minStep);
                curSpeed = Math.min(nextSpeed, targetSpeed);
            } else {
                // Smooth aerodynamic deceleration when releasing Alt warp or Ctrl sprint
                double rampDownRate = accelMode ? 0.085 : 0.11;
                curSpeed = Mth.lerp(rampDownRate, prevSpeed, targetSpeed);
                if (Math.abs(curSpeed - targetSpeed) < 0.015) {
                    curSpeed = targetSpeed;
                }
            }
            data.putDouble("astrotech_cur_speed", curSpeed);

            player.setDeltaMovement(moveDir.scale(curSpeed));
            if (!player.level().isClientSide && (player.tickCount % 3 == 0 || curSpeed < targetSpeed * 0.92 || jetLaunchTicks > 0)) {
                player.hurtMarked = true;
            }
            data.putBoolean("astrotech_was_moving", true);
        }
    }

    public static void applyVehicleAntiGravityFlight(Entity vehicle, Player pilot, boolean accelMode, boolean ctrlSprint) {
        var data = pilot.getPersistentData();
        int jetLaunchTicks = data.getInt("astrotech_jet_launch_ticks");
        if (jetLaunchTicks > 0) {
            data.putInt("astrotech_jet_launch_ticks", jetLaunchTicks - 1);
        }

        Vec3 wishDir;
        boolean hasDirectionalInput;
        if (pilot.level().isClientSide) {
            wishDir = computeLocalWishDirection(pilot);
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
            if (curSpeed > 0.06) {
                curSpeed *= 0.80;
                Vec3 vel = vehicle.getDeltaMovement();
                if (vel.lengthSqr() > 1.0E-4) {
                    vehicle.setDeltaMovement(vel.normalize().scale(curSpeed));
                }
            } else {
                curSpeed = 0.0;
                if (vehicle.getDeltaMovement().lengthSqr() > 1.0E-5) {
                    vehicle.setDeltaMovement(Vec3.ZERO);
                    if (!vehicle.level().isClientSide) {
                        vehicle.hurtMarked = true;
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
            moveDir = storedJet.lengthSqr() > 1.0E-4 ? storedJet.normalize() : pilot.getLookAngle().normalize();
        } else {
            moveDir = wishDir;
        }

        if (moveDir.lengthSqr() > 1.0E-4) {
            moveDir = moveDir.normalize();
            double targetSpeed = getTargetFlightSpeedForPlayer(pilot, accelMode, ctrlSprint);
            if (accelMode && ctrlSprint && jetLaunchTicks > 0) {
                curSpeed = targetSpeed;
            } else {
                double accelRate = (accelMode || ctrlSprint) ? 0.48 : 0.55;
                curSpeed = Mth.lerp(accelRate, Math.max(curSpeed, 0.55), targetSpeed);
            }
            data.putDouble("astrotech_cur_speed", curSpeed);

            vehicle.setDeltaMovement(moveDir.scale(curSpeed));
            if (!vehicle.level().isClientSide && (vehicle.tickCount % 3 == 0 || curSpeed < targetSpeed * 0.92 || jetLaunchTicks > 0)) {
                vehicle.hurtMarked = true;
            }
            data.putBoolean("astrotech_was_moving", true);
        }
    }

    private static void handleTerrainBreakthrough(ServerLevel level, ServerPlayer player, Vec3 velocity) {
        if (isCoreOverheated(player)) return;

        Vec3 dir = velocity.normalize();
        double reach = Math.min(3.2, Math.max(1.6, velocity.length() * 0.85));
        AABB breakBox = player.getBoundingBox().expandTowards(dir.scale(reach)).inflate(0.75, 0.45, 0.75);

        int minX = Mth.floor(breakBox.minX);
        int minY = Math.max(level.getMinBuildHeight(), Mth.floor(breakBox.minY));
        int minZ = Mth.floor(breakBox.minZ);
        int maxX = Mth.floor(breakBox.maxX);
        int maxY = Math.min(level.getMaxBuildHeight() - 1, Mth.floor(breakBox.maxY));
        int maxZ = Mth.floor(breakBox.maxZ);

        int brokenCount = 0;
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();

        for (int x = minX; x <= maxX; x++) {
            for (int y = minY; y <= maxY; y++) {
                for (int z = minZ; z <= maxZ; z++) {
                    cursor.set(x, y, z);
                    BlockState state = level.getBlockState(cursor);
                    if (state.isAir() || !state.getFluidState().isEmpty()) {
                        continue;
                    }
                    float hardness = state.getDestroySpeed(level, cursor);
                    if (hardness < 0.0F || hardness > MAX_TERRAIN_BREAK_HARDNESS) {
                        continue;
                    }
                    if (!level.mayInteract(player, cursor)) {
                        continue;
                    }

                    BlockPos immutablePos = cursor.immutable();
                    if (level.destroyBlock(immutablePos, false, player)) {
                        brokenCount++;
                        if (brokenCount <= 6) {
                            ParticleOptions spark = ModParticles.ASTRO_SPARK.isPresent()
                                    ? ModParticles.ASTRO_SPARK.get()
                                    : ParticleTypes.FLAME;
                            level.sendParticles(spark,
                                    immutablePos.getX() + 0.5,
                                    immutablePos.getY() + 0.5,
                                    immutablePos.getZ() + 0.5,
                                    4, 0.35, 0.35, 0.35, 0.14);
                        }
                    }
                }
            }
        }

        if (brokenCount > 0) {
            double keepSpeed = Math.max(velocity.length(), WARP_ACCEL_SPEED);
            player.setDeltaMovement(dir.scale(keepSpeed));
            player.hurtMarked = true;

            int lastBreakSound = player.getPersistentData().getInt("astrotech_last_break_sound");
            if (player.tickCount - lastBreakSound >= 4) {
                player.getPersistentData().putInt("astrotech_last_break_sound", player.tickCount);
                level.playSound(null, player.getX(), player.getY() + 0.8, player.getZ(),
                        SoundEvents.ZOMBIE_ATTACK_IRON_DOOR, SoundSource.PLAYERS, 0.85F, 0.72F);
                level.playSound(null, player.getX(), player.getY() + 0.8, player.getZ(),
                        SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 0.45F, 1.45F);
            }
        }
    }

    private static void handleDetainerWarpRam(ServerLevel level, ServerPlayer player, Vec3 velocity) {
        if (isCoreOverheated(player)) return;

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
            float ramDmg = getExtraEnergy(player) > 0.05F ? DETAINER_RAM_DAMAGE * 1.35F : DETAINER_RAM_DAMAGE;
            target.invulnerableTime = 0;
            target.hurt(player.damageSources().indirectMagic(player, player), ramDmg);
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
            if (ModNetwork.CHANNEL != null) {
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

    private static void checkLandingShockwave(ServerLevel level, ServerPlayer player, boolean accelMode) {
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

                if (accelMode && hadBoostAirborne && !isCoreOverheated(player)
                        && dropBlocks >= WARP_LANDING_MIN_DROP_BLOCKS && !onCooldown) {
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
