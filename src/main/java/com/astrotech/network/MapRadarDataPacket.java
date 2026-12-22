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
    private final int[] colors;

    public MapRadarDataPacket(int centerX, int centerZ, int spanBlocks, int gridRes, int[] colors) {
        this.centerX = centerX;
        this.centerZ = centerZ;
        this.spanBlocks = spanBlocks;
        this.gridRes = gridRes;
        this.colors = colors;
    }

    public static void encode(MapRadarDataPacket msg, FriendlyByteBuf buf) {
        buf.writeInt(msg.centerX);
        buf.writeInt(msg.centerZ);
        buf.writeInt(msg.spanBlocks);
        buf.writeInt(msg.gridRes);
        buf.writeInt(msg.colors.length);
        for (int c : msg.colors) {
            buf.writeInt(c);
        }
    }

    public static MapRadarDataPacket decode(FriendlyByteBuf buf) {
        int cx = buf.readInt();
        int cz = buf.readInt();
        int span = buf.readInt();
        int res = buf.readInt();
        int len = buf.readInt();
        int[] cols = new int[len];
        for (int i = 0; i < len; i++) {
            cols[i] = buf.readInt();
        }
        return new MapRadarDataPacket(cx, cz, span, res, cols);
    }

    public static void handle(MapRadarDataPacket msg, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () ->
                TacticalWarpMapScreen.applyServerRadarData(msg.centerX, msg.centerZ, msg.spanBlocks, msg.gridRes, msg.colors)
        ));
        ctx.get().setPacketHandled(true);
    }
}
