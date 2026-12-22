package com.astrotech.network;

import com.astrotech.event.AstroFlightHandler;
import com.astrotech.init.ModParticles;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.PacketDistributor;

import java.util.function.Supplier;

public class MapWarpPacket {
    private final int targetX;
    private final int targetZ;

    public MapWarpPacket(int targetX, int targetZ) {
        this.targetX = targetX;
        this.targetZ = targetZ;
    }

    public static void encode(MapWarpPacket msg, FriendlyByteBuf buf) {
        buf.writeInt(msg.targetX);
        buf.writeInt(msg.targetZ);
    }

    public static MapWarpPacket decode(FriendlyByteBuf buf) {
        return new MapWarpPacket(buf.readInt(), buf.readInt());
    }

    public static void handle(MapWarpPacket msg, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer player = ctx.get().getSender();
            if (player == null || !AstroFlightHandler.isWearingSuit(player)) {
                return;
            }

            ServerLevel level = player.serverLevel();
            WorldBorder border = level.getWorldBorder();
            int tx = Mth.clamp(msg.targetX, Mth.floor(border.getMinX()) + 4, Mth.floor(border.getMaxX()) - 4);
            int tz = Mth.clamp(msg.targetZ, Mth.floor(border.getMinZ()) + 4, Mth.floor(border.getMaxZ()) - 4);

            // Calculate approach direction from departure to target
            double dx = (tx + 0.5) - player.getX();
            double dz = (tz + 0.5) - player.getZ();
            double dist = Math.hypot(dx, dz);
            double dirX = dist > 1.0 ? dx / dist : -Mth.sin(player.getYRot() * Mth.DEG_TO_RAD);
            double dirZ = dist > 1.0 ? dz / dist : Mth.cos(player.getYRot() * Mth.DEG_TO_RAD);

            // Departure shockwave & particles
            Vec3 oldPos = player.position().add(0.0, 1.0, 0.0);
            ParticleOptions spark = ModParticles.ASTRO_SPARK.isPresent()
                    ? ModParticles.ASTRO_SPARK.get()
                    : ParticleTypes.FLAME;
            level.sendParticles(spark, oldPos.x, oldPos.y, oldPos.z, 26, 0.6, 0.6, 0.6, 0.28);
            if (ModNetwork.CHANNEL != null) {
                ModNetwork.CHANNEL.send(
                        PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> player),
                        new WarpShockwavePacket(oldPos.x, oldPos.y, oldPos.z, 6.2F, 14, true)
                );
            }

            // Ensure target chunk is loaded for safe surface Y calculation
            level.getChunk(tx >> 4, tz >> 4);
            int surfaceY = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, tx, tz);
            int safeY = Math.max(surfaceY + 22, level.getMinBuildHeight() + 80);
            safeY = Math.min(safeY, level.getMaxBuildHeight() - 8);

            // Hyperspace staging point: spawn ~40 blocks behind the target along the approach line
            // and rocket rapidly into the chosen coordinates so it feels like a real hyperspace leap!
            double approachDist = Math.min(40.0, Math.max(12.0, dist * 0.45));
            double stageX = (tx + 0.5) - dirX * approachDist;
            double stageZ = (tz + 0.5) - dirZ * approachDist;
            stageX = Mth.clamp(stageX, border.getMinX() + 4.0, border.getMaxX() - 4.0);
            stageZ = Mth.clamp(stageZ, border.getMinZ() + 4.0, border.getMaxZ() - 4.0);

            float targetYaw = (float) (Math.atan2(-dirX, dirZ) * Mth.RAD_TO_DEG);
            player.fallDistance = 0.0F;
            player.teleportTo(level, stageX, safeY + 2.0, stageZ, targetYaw, 6.0F);
            player.getAbilities().mayfly = true;
            player.getAbilities().flying = true;
            player.onUpdateAbilities();

            // 8-tick hyperspace dash velocity straight to target
            double dashSpeed = approachDist / 8.0;
            Vec3 dashVel = new Vec3(dirX * dashSpeed, -0.25, dirZ * dashSpeed);
            player.setDeltaMovement(dashVel);
            player.hurtMarked = true;

            var pData = player.getPersistentData();
            pData.putInt("astrotech_hyperspace_ticks", 8);
            pData.putDouble("astrotech_hs_vx", dashVel.x);
            pData.putDouble("astrotech_hs_vy", dashVel.y);
            pData.putDouble("astrotech_hs_vz", dashVel.z);

            // Staging shockwave ring & particles
            Vec3 stagePos = new Vec3(stageX, safeY + 3.0, stageZ);
            level.sendParticles(spark, stagePos.x, stagePos.y, stagePos.z, 34, 0.85, 0.85, 0.85, 0.35);
            if (ModNetwork.CHANNEL != null) {
                ModNetwork.CHANNEL.send(
                        PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> player),
                        new WarpShockwavePacket(stagePos.x, stagePos.y, stagePos.z, 8.2F, 18, true)
                );
            }
        });
        ctx.get().setPacketHandled(true);
    }
}
