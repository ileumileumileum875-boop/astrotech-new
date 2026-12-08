package com.astrotech.network;

import com.astrotech.client.DetainerArmAndLaserRenderer;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public class DetainerBeamPacket {
    private final double sx;
    private final double sy;
    private final double sz;
    private final double ex;
    private final double ey;
    private final double ez;
    private final int durationTicks;

    public DetainerBeamPacket(double sx, double sy, double sz, double ex, double ey, double ez, int durationTicks) {
        this.sx = sx;
        this.sy = sy;
        this.sz = sz;
        this.ex = ex;
        this.ey = ey;
        this.ez = ez;
        this.durationTicks = durationTicks;
    }

    public static void encode(DetainerBeamPacket msg, FriendlyByteBuf buf) {
        buf.writeDouble(msg.sx);
        buf.writeDouble(msg.sy);
        buf.writeDouble(msg.sz);
        buf.writeDouble(msg.ex);
        buf.writeDouble(msg.ey);
        buf.writeDouble(msg.ez);
        buf.writeInt(msg.durationTicks);
    }

    public static DetainerBeamPacket decode(FriendlyByteBuf buf) {
        return new DetainerBeamPacket(
                buf.readDouble(),
                buf.readDouble(),
                buf.readDouble(),
                buf.readDouble(),
                buf.readDouble(),
                buf.readDouble(),
                buf.readInt()
        );
    }

    public static void handle(DetainerBeamPacket msg, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () ->
                DetainerArmAndLaserRenderer.spawnFiredBeam(
                        msg.sx, msg.sy, msg.sz, msg.ex, msg.ey, msg.ez, msg.durationTicks)
        ));
        ctx.get().setPacketHandled(true);
    }
}
