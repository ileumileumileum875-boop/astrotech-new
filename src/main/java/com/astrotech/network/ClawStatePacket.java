package com.astrotech.network;

import com.astrotech.event.AstroFlightHandler;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public class ClawStatePacket {
    private final boolean aimMode;
    private final boolean charging;
    private final int chargeTicks;
    private final boolean absorbing;
    private final boolean fireLaserNow;

    public ClawStatePacket(boolean aimMode, boolean charging, int chargeTicks, boolean absorbing, boolean fireLaserNow) {
        this.aimMode = aimMode;
        this.charging = charging;
        this.chargeTicks = chargeTicks;
        this.absorbing = absorbing;
        this.fireLaserNow = fireLaserNow;
    }

    public static void encode(ClawStatePacket msg, FriendlyByteBuf buf) {
        buf.writeBoolean(msg.aimMode);
        buf.writeBoolean(msg.charging);
        buf.writeInt(msg.chargeTicks);
        buf.writeBoolean(msg.absorbing);
        buf.writeBoolean(msg.fireLaserNow);
    }

    public static ClawStatePacket decode(FriendlyByteBuf buf) {
        return new ClawStatePacket(
                buf.readBoolean(),
                buf.readBoolean(),
                buf.readInt(),
                buf.readBoolean(),
                buf.readBoolean()
        );
    }

    public static void handle(ClawStatePacket msg, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer player = ctx.get().getSender();
            if (player != null && AstroFlightHandler.isWearingSuit(player)) {
                var data = player.getPersistentData();
                data.putBoolean("astrotech_claw_aim", msg.aimMode);
                data.putBoolean("astrotech_claw_charging", msg.charging);
                data.putInt("astrotech_claw_charge_ticks", Math.max(0, msg.chargeTicks));
                data.putBoolean("astrotech_claw_absorbing", msg.absorbing);

                if (msg.fireLaserNow) {
                    AstroFlightHandler.fireChargedDetainerLaser(player);
                }
            }
        });
        ctx.get().setPacketHandled(true);
    }
}
