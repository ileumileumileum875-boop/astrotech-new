package com.astrotech.network;

import com.astrotech.client.TacticalWarpMapScreen;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public class MapRadarDataPacket {
    private final int centerX;
    private final int centerZ;
    private final int spanBlocks;
    private final int gridRes;
    private final int requestId;
    private final int seaLevel;
    private final int[] colors;
    private final short[] heights;

    public MapRadarDataPacket(int centerX, int centerZ, int spanBlocks, int gridRes,
                              int requestId, int seaLevel, int[] colors, short[] heights) {
        this.centerX = centerX;
        this.centerZ = centerZ;
        this.spanBlocks = spanBlocks;
        this.gridRes = gridRes;
        this.requestId = requestId;
        this.seaLevel = seaLevel;
        this.colors = colors;
        this.heights = heights;
    }

    public static void encode(MapRadarDataPacket msg, FriendlyByteBuf buf) {
        buf.writeInt(msg.centerX);
        buf.writeInt(msg.centerZ);
        buf.writeInt(msg.spanBlocks);
        buf.writeInt(msg.gridRes);
        buf.writeInt(msg.requestId);
        buf.writeInt(msg.seaLevel);
        buf.writeInt(msg.colors.length);
        for (int c : msg.colors) {
            buf.writeInt(c);
        }
        buf.writeInt(msg.heights.length);
        for (short h : msg.heights) {
            buf.writeShort(h);
        }
    }

    public static MapRadarDataPacket decode(FriendlyByteBuf buf) {
        int cx = buf.readInt();
        int cz = buf.readInt();
        int span = buf.readInt();
        int res = buf.readInt();
        int reqId = buf.readInt();
        int sea = buf.readInt();
        int cLen = buf.readInt();
        int[] cols = new int[cLen];
        for (int i = 0; i < cLen; i++) {
            cols[i] = buf.readInt();
        }
        int hLen = buf.readInt();
        short[] hts = new short[hLen];
        for (int i = 0; i < hLen; i++) {
            hts[i] = buf.readShort();
        }
        return new MapRadarDataPacket(cx, cz, span, res, reqId, sea, cols, hts);
    }

    public static void handle(MapRadarDataPacket msg, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () ->
                TacticalWarpMapScreen.applyServerRadarData(
                        msg.centerX, msg.centerZ, msg.spanBlocks, msg.gridRes,
                        msg.requestId, msg.seaLevel, msg.colors, msg.heights
                )
        ));
        ctx.get().setPacketHandled(true);
    }
}
