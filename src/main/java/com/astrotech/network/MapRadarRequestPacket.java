package com.astrotech.network;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.MapColor;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.PacketDistributor;

import java.util.function.Supplier;

public class MapRadarRequestPacket {
    private final int centerX;
    private final int centerZ;
    private final int spanBlocks;
    private final int gridRes;

    public MapRadarRequestPacket(int centerX, int centerZ, int spanBlocks, int gridRes) {
        this.centerX = centerX;
        this.centerZ = centerZ;
        this.spanBlocks = spanBlocks;
        this.gridRes = gridRes;
    }

    public static void encode(MapRadarRequestPacket msg, FriendlyByteBuf buf) {
        buf.writeInt(msg.centerX);
        buf.writeInt(msg.centerZ);
        buf.writeInt(msg.spanBlocks);
        buf.writeInt(msg.gridRes);
    }

    public static MapRadarRequestPacket decode(FriendlyByteBuf buf) {
        return new MapRadarRequestPacket(
                buf.readInt(),
                buf.readInt(),
                buf.readInt(),
                buf.readInt()
        );
    }

    public static void handle(MapRadarRequestPacket msg, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer player = ctx.get().getSender();
            if (player == null) return;

            ServerLevel level = player.serverLevel();
            int res = Mth.clamp(msg.gridRes, 16, 48);
            int span = Mth.clamp(msg.spanBlocks, 256, 3200);
            int half = span / 2;
            int[] colors = new int[res * res];

            ChunkGenerator generator = level.getChunkSource().getGenerator();
            BiomeSource biomeSource = generator.getBiomeSource();
            Climate.Sampler sampler = level.getChunkSource().randomState().sampler();
            int seaLevel = level.getSeaLevel();
            BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();

            for (int gy = 0; gy < res; gy++) {
                int wz = msg.centerZ - half + Math.round(((gy + 0.5F) / res) * span);
                for (int gx = 0; gx < res; gx++) {
                    int wx = msg.centerX - half + Math.round(((gx + 0.5F) / res) * span);
                    int idx = gy * res + gx;

                    if (level.hasChunk(wx >> 4, wz >> 4)) {
                        int hy = level.getHeight(Heightmap.Types.WORLD_SURFACE, wx, wz);
                        cursor.set(wx, Math.max(level.getMinBuildHeight(), hy - 1), wz);
                        BlockState state = level.getBlockState(cursor);
                        MapColor mcCol = state.getMapColor(level, cursor);
                        int rgb = (mcCol != null && mcCol != MapColor.NONE) ? mcCol.col : 0x26415E;
                        float hBias = Mth.clamp((hy - seaLevel) / 110.0F, -0.30F, 0.42F);
                        colors[idx] = tintHologramColor(rgb, hBias, 0xD4);
                    } else {
                        // Sample unloaded/unvisited chunk using biome & noise height (no chunk generation lag!)
                        try {
                            int qx = wx >> 2;
                            int qz = wz >> 2;
                            Holder<Biome> biomeHolder = biomeSource.getNoiseBiome(qx, seaLevel >> 2, qz, sampler);
                            Biome biome = biomeHolder.value();
                            int baseRgb = estimateBiomeColor(biomeHolder.unwrapKey().map(k -> k.location().getPath()).orElse(""), biome);
                            int hy = generator.getBaseHeight(wx, wz, Heightmap.Types.WORLD_SURFACE_WG, level, level.getChunkSource().randomState());
                            if (hy < seaLevel) {
                                // Underwater ocean / river tint
                                float depth = Mth.clamp((seaLevel - hy) / 36.0F, 0.0F, 1.0F);
                                int r = Mth.lerpInt(depth, 30, 10);
                                int g = Mth.lerpInt(depth, 96, 42);
                                int b = Mth.lerpInt(depth, 168, 98);
                                colors[idx] = 0xCC000000 | (r << 16) | (g << 8) | b;
                            } else {
                                float hBias = Mth.clamp((hy - seaLevel) / 110.0F, -0.25F, 0.45F);
                                colors[idx] = tintHologramColor(baseRgb, hBias, 0xC6);
                            }
                        } catch (Throwable ignored) {
                            colors[idx] = 0x99122A44;
                        }
                    }
                }
            }

            if (ModNetwork.CHANNEL != null) {
                ModNetwork.CHANNEL.send(
                        PacketDistributor.PLAYER.with(() -> player),
                        new MapRadarDataPacket(msg.centerX, msg.centerZ, span, res, colors)
                );
            }
        });
        ctx.get().setPacketHandled(true);
    }

    private static int tintHologramColor(int rgb, float hBias, int alpha) {
        int r = Mth.clamp((int) (((rgb >> 16) & 0xFF) * (0.60F + hBias * 0.45F) + 14), 0, 255);
        int g = Mth.clamp((int) (((rgb >> 8) & 0xFF) * (0.76F + hBias * 0.45F) + 32), 0, 255);
        int b = Mth.clamp((int) ((rgb & 0xFF) * (0.94F + hBias * 0.35F) + 52), 0, 255);
        return (alpha << 24) | (r << 16) | (g << 8) | b;
    }

    private static int estimateBiomeColor(String path, Biome biome) {
        if (path.contains("ocean") || path.contains("river")) return 0x1B5E9E;
        if (path.contains("desert") || path.contains("beach")) return 0xC2B278;
        if (path.contains("badlands") || path.contains("mesa")) return 0xA85B38;
        if (path.contains("snow") || path.contains("ice") || path.contains("frozen") || path.contains("peaks")) return 0xB8D8EE;
        if (path.contains("jungle") || path.contains("bamboo")) return 0x3D7A32;
        if (path.contains("swamp") || path.contains("mangrove")) return 0x465C3E;
        if (path.contains("savanna")) return 0x8F8A44;
        if (path.contains("forest") || path.contains("taiga") || path.contains("grove")) return 0x35693A;
        if (path.contains("cherry")) return 0xB87AA0;
        if (path.contains("mountain") || path.contains("windswept") || path.contains("stony")) return 0x6F7A84;
        return biome.getFoliageColor() != 0 ? biome.getFoliageColor() : 0x4A7C4A;
    }
}
