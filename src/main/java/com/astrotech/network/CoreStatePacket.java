package com.astrotech.network;

import com.astrotech.client.ClientEvents;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public class CoreStatePacket {
    private final float energy;
    private final int overheatTicks;
    private final int hitAlertTicks;
    private final boolean forceDisableBoost;

    public CoreStatePacket(float energy, int overheatTicks, int hitAlertTicks, boolean forceDisableBoost) {
        this.energy = energy;
        this.overheatTicks = overheatTicks;
        this.hitAlertTicks = hitAlertTicks;
        this.forceDisableBoost = forceDisableBoost;
    }

    public static void encode(CoreStatePacket msg, FriendlyByteBuf buf) {
        buf.writeFloat(msg.energy);
        buf.writeInt(msg.overheatTicks);
        buf.writeInt(msg.hitAlertTicks);
        buf.writeBoolean(msg.forceDisableBoost);
    }

    public static CoreStatePacket decode(FriendlyByteBuf buf) {
        return new CoreStatePacket(buf.readFloat(), buf.readInt(), buf.readInt(), buf.readBoolean());
    }

    public static void handle(CoreStatePacket msg, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () ->
                ClientEvents.ForgeBusEvents.applyServerCoreState(
                        msg.energy, msg.overheatTicks, msg.hitAlertTicks, msg.forceDisableBoost)
        ));
        ctx.get().setPacketHandled(true);
    }
}
