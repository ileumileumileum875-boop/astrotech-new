package com.astrotech.init;

import com.astrotech.AstroTechMod;
import com.astrotech.item.AstroArmorMaterial;
import com.astrotech.item.AstroSuitItem;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.Item;
import net.minecraftforge.common.ForgeSpawnEggItem;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public class ModItems {
    public static final DeferredRegister<Item> ITEMS =
            DeferredRegister.create(ForgeRegistries.ITEMS, AstroTechMod.MODID);

    public static final RegistryObject<Item> ASTRO_CHESTPLATE = ITEMS.register("astro_chestplate",
            () -> new AstroSuitItem(AstroArmorMaterial.ASTRO, ArmorItem.Type.CHESTPLATE, new Item.Properties().stacksTo(1)));

    public static final RegistryObject<Item> ASTRO_TOILET_SPAWN_EGG = ITEMS.register("astro_toilet_spawn_egg",
            () -> new ForgeSpawnEggItem(ModEntities.ASTRO_TOILET, 0x262B36, 0xFF6D00, new Item.Properties()));

    public static final RegistryObject<Item> ASTRO_DESTRUCTOR_SPAWN_EGG = ITEMS.register("astro_destructor_spawn_egg",
            () -> new ForgeSpawnEggItem(ModEntities.ASTRO_DESTRUCTOR, 0x1A1E26, 0xFF3D00, new Item.Properties()));

    public static final RegistryObject<Item> ASTRO_CARRIER_SPAWN_EGG = ITEMS.register("astro_carrier_spawn_egg",
            () -> new ForgeSpawnEggItem(ModEntities.ASTRO_CARRIER, 0x14171F, 0xFFD600, new Item.Properties()));

    public static final RegistryObject<Item> ASTRO_DETAINER_CLAW_SPAWN_EGG = ITEMS.register("astro_detainer_claw_spawn_egg",
            () -> new ForgeSpawnEggItem(ModEntities.ASTRO_DETAINER_CLAW, 0x20242D, 0xFF6D00, new Item.Properties()));
}
