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
    private final double rsx, rsy, rsz;
    private final double lsx, lsy, lsz;
    private final double ex, ey, ez;

    public DetainerBeamPacket(int shooterId, boolean active,
                              double rsx, double rsy, double rsz,
                              double lsx, double lsy, double lsz,
                              double ex, double ey, double ez) {
        this.shooterId = shooterId;
        this.active = active;
        this.rsx = rsx;
        this.rsy = rsy;
        this.rsz = rsz;
        this.lsx = lsx;
        this.lsy = lsy;
        this.lsz = lsz;
        this.ex = ex;
        this.ey = ey;
        this.ez = ez;
    }

    public static void encode(DetainerBeamPacket msg, FriendlyByteBuf buf) {
        buf.writeInt(msg.shooterId);
        buf.writeBoolean(msg.active);
        buf.writeDouble(msg.rsx);
        buf.writeDouble(msg.rsy);
        buf.writeDouble(msg.rsz);
        buf.writeDouble(msg.lsx);
        buf.writeDouble(msg.lsy);
        buf.writeDouble(msg.lsz);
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
                buf.readDouble(),
                buf.readDouble(),
                buf.readDouble(),
                buf.readDouble()
        );
    }

    public static void handle(DetainerBeamPacket msg, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () ->
                DetainerArmAndLaserRenderer.updateContinuousDualBeam(
                        msg.shooterId, msg.active,
                        msg.rsx, msg.rsy, msg.rsz,
                        msg.lsx, msg.lsy, msg.lsz,
                        msg.ex, msg.ey, msg.ez)
        ));
        ctx.get().setPacketHandled(true);
    }
}
