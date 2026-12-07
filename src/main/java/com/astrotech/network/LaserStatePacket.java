package com.astrotech.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public class LaserStatePacket {
    private final boolean firing;

    public LaserStatePacket(boolean firing) {
        this.firing = firing;
    }

    public static void encode(LaserStatePacket msg, FriendlyByteBuf buf) {
        buf.writeBoolean(msg.firing);
    }

    public static LaserStatePacket decode(FriendlyByteBuf buf) {
        return new LaserStatePacket(buf.readBoolean());
    }

    public static void handle(LaserStatePacket msg, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer player = ctx.get().getSender();
            if (player != null) {
                player.getPersistentData().putBoolean("astrotech_laser", msg.firing);
            }
        });
        ctx.get().setPacketHandled(true);
    }
}
