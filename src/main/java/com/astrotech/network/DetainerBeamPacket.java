package com.astrotech.network;

import com.astrotech.client.DetainerArmAndLaserRenderer;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public class DetainerBeamPacket {
    private final int shooterId;
    private final boolean active;
    private final double sx;
    private final double sy;
    private final double sz;
    private final double ex;
    private final double ey;
    private final double ez;

    public DetainerBeamPacket(int shooterId, boolean active,
                              double sx, double sy, double sz,
                              double ex, double ey, double ez) {
        this.shooterId = shooterId;
        this.active = active;
        this.sx = sx;
        this.sy = sy;
        this.sz = sz;
        this.ex = ex;
        this.ey = ey;
        this.ez = ez;
    }

    public static void encode(DetainerBeamPacket msg, FriendlyByteBuf buf) {
        buf.writeInt(msg.shooterId);
        buf.writeBoolean(msg.active);
        buf.writeDouble(msg.sx);
        buf.writeDouble(msg.sy);
        buf.writeDouble(msg.sz);
        buf.writeDouble(msg.ex);
        buf.writeDouble(msg.ey);
        buf.writeDouble(msg.ez);
    }

    public static DetainerBeamPacket decode(FriendlyByteBuf buf) {
        return new DetainerBeamPacket(
                buf.readInt(),
                buf.readBoolean(),
                buf.readDouble(),
                buf.readDouble(),
                buf.readDouble(),
                buf.readDouble(),
                buf.readDouble(),
                buf.readDouble()
        );
    }

    public static void handle(DetainerBeamPacket msg, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () ->
                DetainerArmAndLaserRenderer.updateContinuousBeam(
                        msg.shooterId, msg.active, msg.sx, msg.sy, msg.sz, msg.ex, msg.ey, msg.ez)
        ));
        ctx.get().setPacketHandled(true);
    }
}
