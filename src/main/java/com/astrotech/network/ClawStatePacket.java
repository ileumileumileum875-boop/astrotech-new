package com.astrotech.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public class ClawStatePacket {
    private final boolean deployed;
    private final boolean overdrive;
    private final boolean firing;

    public ClawStatePacket(boolean deployed, boolean overdrive, boolean firing) {
        this.deployed = deployed;
        this.overdrive = overdrive;
        this.firing = firing;
    }

    public static void encode(ClawStatePacket msg, FriendlyByteBuf buf) {
        buf.writeBoolean(msg.deployed);
        buf.writeBoolean(msg.overdrive);
        buf.writeBoolean(msg.firing);
    }

    public static ClawStatePacket decode(FriendlyByteBuf buf) {
        return new ClawStatePacket(buf.readBoolean(), buf.readBoolean(), buf.readBoolean());
    }

    public static void handle(ClawStatePacket msg, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer player = ctx.get().getSender();
            if (player != null) {
                player.getPersistentData().putBoolean("astrotech_claw_deployed", msg.deployed);
                player.getPersistentData().putBoolean("astrotech_claw_overdrive", msg.overdrive);
                player.getPersistentData().putBoolean("astrotech_claw_laser", msg.firing);
            }
        });
        ctx.get().setPacketHandled(true);
    }
}
