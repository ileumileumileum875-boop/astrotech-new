package com.astrotech.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public class BoostStatePacket {
    private final boolean boosting;
    private final boolean ctrlSprinting;

    public BoostStatePacket(boolean boosting, boolean ctrlSprinting) {
        this.boosting = boosting;
        this.ctrlSprinting = ctrlSprinting;
    }

    public static void encode(BoostStatePacket msg, FriendlyByteBuf buf) {
        buf.writeBoolean(msg.boosting);
        buf.writeBoolean(msg.ctrlSprinting);
    }

    public static BoostStatePacket decode(FriendlyByteBuf buf) {
        return new BoostStatePacket(buf.readBoolean(), buf.readBoolean());
    }

    public static void handle(BoostStatePacket msg, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer player = ctx.get().getSender();
            if (player != null) {
                player.getPersistentData().putBoolean("astrotech_boost", msg.boosting);
                player.getPersistentData().putBoolean("astrotech_ctrl", msg.ctrlSprinting);
            }
        });
        ctx.get().setPacketHandled(true);
    }
}
