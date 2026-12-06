package com.astrotech.init;

import com.astrotech.AstroTechMod;
import com.astrotech.item.AstroArmorMaterial;
import com.astrotech.item.AstroSuitItem;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.Item;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public class ModItems {
    public static final DeferredRegister<Item> ITEMS =
            DeferredRegister.create(ForgeRegistries.ITEMS, AstroTechMod.MODID);

    public static final RegistryObject<Item> ASTRO_CHESTPLATE = ITEMS.register("astro_chestplate",
            () -> new AstroSuitItem(AstroArmorMaterial.ASTRO, ArmorItem.Type.CHESTPLATE, new Item.Properties().stacksTo(1)));
}
