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
    private final int requestId;

    public MapRadarRequestPacket(int centerX, int centerZ, int spanBlocks, int gridRes, int requestId) {
        this.centerX = centerX;
        this.centerZ = centerZ;
        this.spanBlocks = spanBlocks;
        this.gridRes = gridRes;
        this.requestId = requestId;
    }

    public static void encode(MapRadarRequestPacket msg, FriendlyByteBuf buf) {
        buf.writeInt(msg.centerX);
        buf.writeInt(msg.centerZ);
        buf.writeInt(msg.spanBlocks);
        buf.writeInt(msg.gridRes);
        buf.writeInt(msg.requestId);
    }

    public static MapRadarRequestPacket decode(FriendlyByteBuf buf) {
        return new MapRadarRequestPacket(
                buf.readInt(),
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
            int res = Mth.clamp(msg.gridRes, 32, 128);
            int span = Mth.clamp(msg.spanBlocks, 200, 3000);
            int half = span / 2;
            int total = res * res;
            int[] rgbColors = new int[total];
            short[] heights = new short[total];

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
                        int rgb = (mcCol != null && mcCol != MapColor.NONE) ? mcCol.col : 0x355C48;
                        rgbColors[idx] = rgb & 0x00FFFFFF;
                        heights[idx] = (short) Mth.clamp(hy, Short.MIN_VALUE, Short.MAX_VALUE);
                    } else {
                        try {
                            int qx = wx >> 2;
                            int qz = wz >> 2;
                            Holder<Biome> biomeHolder = biomeSource.getNoiseBiome(qx, seaLevel >> 2, qz, sampler);
                            Biome biome = biomeHolder.value();
                            String path = biomeHolder.unwrapKey().map(k -> k.location().getPath()).orElse("");
                            int hy = generator.getBaseHeight(wx, wz, Heightmap.Types.WORLD_SURFACE_WG, level, level.getChunkSource().randomState());
                            if (hy < seaLevel) {
                                float depth = Mth.clamp((seaLevel - hy) / 36.0F, 0.0F, 1.0F);
                                int r = Mth.lerpInt(depth, 38, 12);
                                int g = Mth.lerpInt(depth, 108, 48);
                                int b = Mth.lerpInt(depth, 178, 108);
                                rgbColors[idx] = (r << 16) | (g << 8) | b;
                                heights[idx] = (short) Mth.clamp(hy, Short.MIN_VALUE, Short.MAX_VALUE);
                            } else {
                                rgbColors[idx] = estimateBiomeColor(path, biome) & 0x00FFFFFF;
                                heights[idx] = (short) Mth.clamp(hy, Short.MIN_VALUE, Short.MAX_VALUE);
                            }
                        } catch (Throwable ignored) {
                            rgbColors[idx] = 0x1A3350;
                            heights[idx] = (short) seaLevel;
                        }
                    }
                }
            }

            if (ModNetwork.CHANNEL != null) {
                ModNetwork.CHANNEL.send(
                        PacketDistributor.PLAYER.with(() -> player),
                        new MapRadarDataPacket(msg.centerX, msg.centerZ, span, res, msg.requestId, seaLevel, rgbColors, heights)
                );
            }
        });
        ctx.get().setPacketHandled(true);
    }

    private static int estimateBiomeColor(String path, Biome biome) {
        if (path.contains("deep_ocean")) return 0x144B8A;
        if (path.contains("ocean")) return 0x1F63AB;
        if (path.contains("river")) return 0x2C7DC4;
        if (path.contains("desert")) return 0xC8B478;
        if (path.contains("beach")) return 0xD2C48C;
        if (path.contains("badlands") || path.contains("mesa")) return 0xB0623E;
        if (path.contains("snow") || path.contains("ice") || path.contains("frozen") || path.contains("peaks")) return 0xC4DEF2;
        if (path.contains("jungle") || path.contains("bamboo")) return 0x3A7E32;
        if (path.contains("swamp") || path.contains("mangrove")) return 0x4A6340;
        if (path.contains("savanna")) return 0x969148;
        if (path.contains("dark_forest")) return 0x2C542A;
        if (path.contains("forest") || path.contains("taiga") || path.contains("grove")) return 0x3A6E3E;
        if (path.contains("cherry")) return 0xC484AB;
        if (path.contains("meadow") || path.contains("plains")) return 0x628E46;
        if (path.contains("mountain") || path.contains("windswept") || path.contains("stony")) return 0x737F8A;
        int f = biome.getFoliageColor();
        return f != 0 ? f : 0x52824A;
    }
}
