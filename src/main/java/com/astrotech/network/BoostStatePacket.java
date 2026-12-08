package com.astrotech.network;

import com.astrotech.event.AstroFlightHandler;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public class BoostStatePacket {
    private final boolean boosting;
    private final boolean ctrlSprinting;
    private final boolean jetBurst;
    private final boolean hasWish;
    private final float wishX;
    private final float wishY;
    private final float wishZ;
    private final int lockedTargetId;

    public BoostStatePacket(boolean boosting, boolean ctrlSprinting, boolean jetBurst,
                            boolean hasWish, float wishX, float wishY, float wishZ,
                            int lockedTargetId) {
        this.boosting = boosting;
        this.ctrlSprinting = ctrlSprinting;
        this.jetBurst = jetBurst;
        this.hasWish = hasWish;
        this.wishX = wishX;
        this.wishY = wishY;
        this.wishZ = wishZ;
        this.lockedTargetId = lockedTargetId;
    }

    public static void encode(BoostStatePacket msg, FriendlyByteBuf buf) {
        buf.writeBoolean(msg.boosting);
        buf.writeBoolean(msg.ctrlSprinting);
        buf.writeBoolean(msg.jetBurst);
        buf.writeBoolean(msg.hasWish);
        buf.writeFloat(msg.wishX);
        buf.writeFloat(msg.wishY);
        buf.writeFloat(msg.wishZ);
        buf.writeInt(msg.lockedTargetId);
    }

    public static BoostStatePacket decode(FriendlyByteBuf buf) {
        return new BoostStatePacket(
                buf.readBoolean(),
                buf.readBoolean(),
                buf.readBoolean(),
                buf.readBoolean(),
                buf.readFloat(),
                buf.readFloat(),
                buf.readFloat(),
                buf.readInt()
        );
    }

    public static void handle(BoostStatePacket msg, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer player = ctx.get().getSender();
            if (player != null) {
                var data = player.getPersistentData();
                boolean overheated = AstroFlightHandler.isCoreOverheated(player);
                float energy = AstroFlightHandler.getCoreEnergy(player);
                boolean wasBoosting = data.getBoolean("astrotech_boost");

                if (!overheated && wasBoosting && !msg.boosting && energy <= 0.25F) {
                    AstroFlightHandler.triggerCoreOverheat(player);
                    return;
                }

                boolean allowedBoost = msg.boosting && !overheated && energy > 0.05F;
                data.putBoolean("astrotech_boost", allowedBoost);
                data.putBoolean("astrotech_ctrl", msg.ctrlSprinting);
                data.putBoolean("astrotech_has_wish", msg.hasWish);
                data.putDouble("astrotech_wish_x", msg.wishX);
                data.putDouble("astrotech_wish_y", msg.wishY);
                data.putDouble("astrotech_wish_z", msg.wishZ);
                data.putInt("astrotech_locked_target", allowedBoost ? msg.lockedTargetId : -1);

                if (msg.jetBurst) {
                    if (allowedBoost && energy >= AstroFlightHandler.COST_JET_BURST) {
                        AstroFlightHandler.consumeCoreEnergy(player, AstroFlightHandler.COST_JET_BURST, false);
                        Vec3 launchDir = null;

                        // If a valid target is locked on and player is not steering away, home straight toward target!
                        if (msg.lockedTargetId >= 0) {
                            Entity locked = player.serverLevel().getEntity(msg.lockedTargetId);
                            if (locked instanceof LivingEntity living && living.isAlive()
                                    && living.distanceToSqr(player) <= 72.0 * 72.0) {
                                Vec3 targetCenter = living.position().add(0.0, living.getBbHeight() * 0.5, 0.0);
                                Vec3 toTarget = targetCenter.subtract(player.getEyePosition());
                                if (toTarget.lengthSqr() > 1.0E-4) {
                                    Vec3 normTarget = toTarget.normalize();
                                    if (!msg.hasWish) {
                                        launchDir = normTarget;
                                    } else {
                                        Vec3 w = new Vec3(msg.wishX, msg.wishY, msg.wishZ).normalize();
                                        if (w.dot(normTarget) > 0.15) {
                                            launchDir = normTarget;
                                        }
                                    }
                                }
                            }
                        }

                        if (launchDir == null) {
                            if (msg.hasWish) {
                                Vec3 w = new Vec3(msg.wishX, msg.wishY, msg.wishZ);
                                launchDir = w.lengthSqr() > 1.0E-4 ? w.normalize() : player.getLookAngle().normalize();
                            } else {
                                launchDir = player.getLookAngle().normalize();
                            }
                        }

                        data.putInt("astrotech_jet_launch_ticks", 10);
                        data.putDouble("astrotech_cur_speed", AstroFlightHandler.WARP_CTRL_OVERDRIVE_SPEED);
                        data.putDouble("astrotech_jet_dir_x", launchDir.x);
                        data.putDouble("astrotech_jet_dir_y", launchDir.y);
                        data.putDouble("astrotech_jet_dir_z", launchDir.z);
                    } else {
                        AstroFlightHandler.syncCoreStateToClient(player, overheated);
                    }
                }
            }
        });
        ctx.get().setPacketHandled(true);
    }
}
