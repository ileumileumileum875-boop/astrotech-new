package com.astrotech.network;

import com.astrotech.entity.AstroDetainerClawVehicleEntity;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public class ClawVehicleActionPacket {
    public static final int ACTION_DISMOUNT_TILDE = 1;
    public static final int ACTION_GRAB_OR_THROW = 2;

    private final int action;

    public ClawVehicleActionPacket(int action) {
        this.action = action;
    }

    public static void encode(ClawVehicleActionPacket msg, FriendlyByteBuf buf) {
        buf.writeInt(msg.action);
    }

    public static ClawVehicleActionPacket decode(FriendlyByteBuf buf) {
        return new ClawVehicleActionPacket(buf.readInt());
    }

    public static void handle(ClawVehicleActionPacket msg, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer player = ctx.get().getSender();
            if (player != null && player.getVehicle() instanceof AstroDetainerClawVehicleEntity clawVehicle) {
                if (msg.action == ACTION_DISMOUNT_TILDE) {
                    player.getPersistentData().putBoolean("astrotech_tilde_dismount", true);
                    player.stopRiding();
                    player.getPersistentData().putBoolean("astrotech_tilde_dismount", false);
                } else if (msg.action == ACTION_GRAB_OR_THROW) {
                    clawVehicle.toggleGrabOrThrow(player);
                }
            }
        });
        ctx.get().setPacketHandled(true);
    }
}
