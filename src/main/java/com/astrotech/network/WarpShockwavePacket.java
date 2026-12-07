package com.astrotech.network;

import com.astrotech.client.WarpShockwaveRenderer;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public class WarpShockwavePacket {
    private final double x;
    private final double y;
    private final double z;
    private final float maxRadius;
    private final int durationTicks;
    private final boolean heavyImpact;

    public WarpShockwavePacket(double x, double y, double z, float maxRadius, int durationTicks, boolean heavyImpact) {
        this.x = x;
        this.y = y;
        this.z = z;
        this.maxRadius = maxRadius;
        this.durationTicks = durationTicks;
        this.heavyImpact = heavyImpact;
    }

    public static void encode(WarpShockwavePacket msg, FriendlyByteBuf buf) {
        buf.writeDouble(msg.x);
        buf.writeDouble(msg.y);
        buf.writeDouble(msg.z);
        buf.writeFloat(msg.maxRadius);
        buf.writeInt(msg.durationTicks);
        buf.writeBoolean(msg.heavyImpact);
    }

    public static WarpShockwavePacket decode(FriendlyByteBuf buf) {
        return new WarpShockwavePacket(
                buf.readDouble(),
                buf.readDouble(),
                buf.readDouble(),
                buf.readFloat(),
                buf.readInt(),
                buf.readBoolean()
        );
    }

    public static void handle(WarpShockwavePacket msg, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () ->
                WarpShockwaveRenderer.spawnShockwave(msg.x, msg.y, msg.z, msg.maxRadius, msg.durationTicks, msg.heavyImpact)
        ));
        ctx.get().setPacketHandled(true);
    }
}
