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
    private final boolean firingBeam;
    private final boolean absorbing;

    public ClawStatePacket(boolean aimMode, boolean charging, int chargeTicks, boolean firingBeam, boolean absorbing) {
        this.aimMode = aimMode;
        this.charging = charging;
        this.chargeTicks = chargeTicks;
        this.firingBeam = firingBeam;
        this.absorbing = absorbing;
    }

    public static void encode(ClawStatePacket msg, FriendlyByteBuf buf) {
        buf.writeBoolean(msg.aimMode);
        buf.writeBoolean(msg.charging);
        buf.writeInt(msg.chargeTicks);
        buf.writeBoolean(msg.firingBeam);
        buf.writeBoolean(msg.absorbing);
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
            if (player != null && AstroFlightHandler.hasAstroSystemActive(player)) {
                var data = player.getPersistentData();
                // R switch MUST be ON for charging, continuous beam firing, or absorption to work!
                boolean activeSwitch = msg.aimMode;
                data.putBoolean("astrotech_claw_aim", activeSwitch);
                data.putBoolean("astrotech_claw_charging", activeSwitch && msg.charging);
                data.putInt("astrotech_claw_charge_ticks", activeSwitch ? Math.max(0, msg.chargeTicks) : 0);
                data.putBoolean("astrotech_claw_firing", activeSwitch && msg.firingBeam);
                data.putBoolean("astrotech_claw_absorbing", activeSwitch && msg.absorbing);
            }
        });
        ctx.get().setPacketHandled(true);
    }
}
