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

            // Departure shockwave & particles
            Vec3 oldPos = player.position().add(0.0, 1.0, 0.0);
            ParticleOptions spark = ModParticles.ASTRO_SPARK.isPresent()
                    ? ModParticles.ASTRO_SPARK.get()
                    : ParticleTypes.FLAME;
            level.sendParticles(spark, oldPos.x, oldPos.y, oldPos.z, 24, 0.55, 0.55, 0.55, 0.25);
            if (ModNetwork.CHANNEL != null) {
                ModNetwork.CHANNEL.send(
                        PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> player),
                        new WarpShockwavePacket(oldPos.x, oldPos.y, oldPos.z, 6.2F, 14, true)
                );
            }

            // Ensure target chunk is loaded to get safe surface Y height
            level.getChunk(tx >> 4, tz >> 4);
            int surfaceY = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, tx, tz);
            int safeY = Math.max(surfaceY + 24, level.getMinBuildHeight() + 80);
            safeY = Math.min(safeY, level.getMaxBuildHeight() - 8);

            player.fallDistance = 0.0F;
            player.setDeltaMovement(Vec3.ZERO);
            player.teleportTo(level, tx + 0.5, safeY, tz + 0.5, player.getYRot(), player.getXRot());
            player.getAbilities().mayfly = true;
            player.getAbilities().flying = true;
            player.onUpdateAbilities();
            player.hurtMarked = true;

            // Arrival shockwave & particles
            Vec3 newPos = new Vec3(tx + 0.5, safeY + 1.0, tz + 0.5);
            level.sendParticles(spark, newPos.x, newPos.y, newPos.z, 32, 0.75, 0.75, 0.75, 0.30);
            if (ModNetwork.CHANNEL != null) {
                ModNetwork.CHANNEL.send(
                        PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> player),
                        new WarpShockwavePacket(newPos.x, newPos.y, newPos.z, 7.2F, 16, true)
                );
            }
        });
        ctx.get().setPacketHandled(true);
    }
}
