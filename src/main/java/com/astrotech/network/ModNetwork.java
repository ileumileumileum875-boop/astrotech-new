package com.astrotech.network;

import com.astrotech.AstroTechMod;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;

public class ModNetwork {
    private static final String PROTOCOL_VERSION = "1";
    public static SimpleChannel CHANNEL;
    private static boolean registered = false;

    public static void register() {
        if (registered) return;
        registered = true;
        CHANNEL = NetworkRegistry.newSimpleChannel(
                new ResourceLocation(AstroTechMod.MODID, "main"),
                () -> PROTOCOL_VERSION,
                PROTOCOL_VERSION::equals,
                PROTOCOL_VERSION::equals
        );
        int id = 0;
        CHANNEL.registerMessage(id++, BoostStatePacket.class,
                BoostStatePacket::encode, BoostStatePacket::decode, BoostStatePacket::handle);
        CHANNEL.registerMessage(id++, WarpShockwavePacket.class,
                WarpShockwavePacket::encode, WarpShockwavePacket::decode, WarpShockwavePacket::handle);
        CHANNEL.registerMessage(id++, CoreStatePacket.class,
                CoreStatePacket::encode, CoreStatePacket::decode, CoreStatePacket::handle);
        CHANNEL.registerMessage(id++, ClawStatePacket.class,
                ClawStatePacket::encode, ClawStatePacket::decode, ClawStatePacket::handle);
        CHANNEL.registerMessage(id++, DetainerBeamPacket.class,
                DetainerBeamPacket::encode, DetainerBeamPacket::decode, DetainerBeamPacket::handle);
        CHANNEL.registerMessage(id++, EmergencyPurgePacket.class,
                EmergencyPurgePacket::encode, EmergencyPurgePacket::decode, EmergencyPurgePacket::handle);
        CHANNEL.registerMessage(id++, MapWarpPacket.class,
                MapWarpPacket::encode, MapWarpPacket::decode, MapWarpPacket::handle);
        CHANNEL.registerMessage(id++, MapRadarRequestPacket.class,
                MapRadarRequestPacket::encode, MapRadarRequestPacket::decode, MapRadarRequestPacket::handle);
        CHANNEL.registerMessage(id++, MapRadarDataPacket.class,
                MapRadarDataPacket::encode, MapRadarDataPacket::decode, MapRadarDataPacket::handle);
    }
}
