package com.astrotech.network;

import com.astrotech.event.AstroFlightHandler;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public class EmergencyPurgePacket {

    public EmergencyPurgePacket() {
    }

    public static void encode(EmergencyPurgePacket msg, FriendlyByteBuf buf) {
    }

    public static EmergencyPurgePacket decode(FriendlyByteBuf buf) {
        return new EmergencyPurgePacket();
    }

    public static void handle(EmergencyPurgePacket msg, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer player = ctx.get().getSender();
            if (player != null) {
                AstroFlightHandler.performEmergencyCorePurge(player);
            }
        });
        ctx.get().setPacketHandled(true);
    }
}
