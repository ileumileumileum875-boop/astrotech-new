package com.astrotech;

import com.astrotech.init.ModEntities;
import com.astrotech.init.ModItems;
import com.astrotech.init.ModParticles;
import com.astrotech.init.ModSounds;
import com.astrotech.network.ModNetwork;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.BuildCreativeModeTabContentsEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import software.bernie.geckolib.GeckoLib;

@Mod(AstroTechMod.MODID)
public class AstroTechMod {
    public static final String MODID = "astrotech";

    public AstroTechMod() {
        GeckoLib.initialize();
        IEventBus modEventBus = FMLJavaModLoadingContext.get().getModEventBus();

        ModEntities.ENTITIES.register(modEventBus);
        ModItems.ITEMS.register(modEventBus);
        ModParticles.PARTICLE_TYPES.register(modEventBus);
        ModSounds.SOUND_EVENTS.register(modEventBus);
        ModNetwork.register();

        modEventBus.addListener(this::addCreative);

        MinecraftForge.EVENT_BUS.register(this);
    }

    private void addCreative(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.COMBAT) {
            event.accept(ModItems.ASTRO_CHESTPLATE);
            event.accept(ModItems.ASTRO_TOILET_SPAWN_EGG);
            event.accept(ModItems.ASTRO_DESTRUCTOR_SPAWN_EGG);
            event.accept(ModItems.ASTRO_CARRIER_SPAWN_EGG);
            event.accept(ModItems.ASTRO_DETAINER_CLAW_SPAWN_EGG);
        } else if (event.getTabKey() == CreativeModeTabs.SPAWN_EGGS) {
            event.accept(ModItems.ASTRO_TOILET_SPAWN_EGG);
            event.accept(ModItems.ASTRO_DESTRUCTOR_SPAWN_EGG);
            event.accept(ModItems.ASTRO_CARRIER_SPAWN_EGG);
            event.accept(ModItems.ASTRO_DETAINER_CLAW_SPAWN_EGG);
        }
    }
}
