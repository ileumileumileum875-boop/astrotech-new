package com.astrotech.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public class BoostStatePacket {
    private final boolean boosting;

    public BoostStatePacket(boolean boosting) {
        this.boosting = boosting;
    }

    public static void encode(BoostStatePacket msg, FriendlyByteBuf buf) {
        buf.writeBoolean(msg.boosting);
    }

    public static BoostStatePacket decode(FriendlyByteBuf buf) {
        return new BoostStatePacket(buf.readBoolean());
    }

    public static void handle(BoostStatePacket msg, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer player = ctx.get().getSender();
            if (player != null) {
                player.getPersistentData().putBoolean("astrotech_boost", msg.boosting);
            }
        });
        ctx.get().setPacketHandled(true);
    }
}
