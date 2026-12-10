package com.astrotech.init;

import com.astrotech.AstroTechMod;
import com.astrotech.entity.AstroCarrierEntity;
import com.astrotech.entity.AstroDetainerClawVehicleEntity;
import com.astrotech.entity.AstroDestructorEntity;
import com.astrotech.entity.AstroLaserEntity;
import com.astrotech.entity.AstroToiletEntity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraftforge.event.entity.EntityAttributeCreationEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

@Mod.EventBusSubscriber(modid = AstroTechMod.MODID, bus = Mod.EventBusSubscriber.Bus.MOD)
public class ModEntities {
    public static final DeferredRegister<EntityType<?>> ENTITIES =
            DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, AstroTechMod.MODID);

    public static final RegistryObject<EntityType<AstroToiletEntity>> ASTRO_TOILET =
            ENTITIES.register("astro_toilet", () -> EntityType.Builder.<AstroToiletEntity>of(
                            AstroToiletEntity::new, MobCategory.MONSTER)
                    .sized(1.15F, 1.85F)
                    .clientTrackingRange(10)
                    .updateInterval(2)
                    .build("astro_toilet"));

    public static final RegistryObject<EntityType<AstroDestructorEntity>> ASTRO_DESTRUCTOR =
            ENTITIES.register("astro_destructor", () -> EntityType.Builder.<AstroDestructorEntity>of(
                            AstroDestructorEntity::new, MobCategory.MONSTER)
                    .sized(1.65F, 2.35F)
                    .clientTrackingRange(12)
                    .updateInterval(2)
                    .build("astro_destructor"));

    public static final RegistryObject<EntityType<AstroCarrierEntity>> ASTRO_CARRIER =
            ENTITIES.register("astro_carrier", () -> EntityType.Builder.<AstroCarrierEntity>of(
                            AstroCarrierEntity::new, MobCategory.MONSTER)
                    .sized(5.8F, 7.6F)
                    .clientTrackingRange(16)
                    .updateInterval(2)
                    .build("astro_carrier"));

    public static final RegistryObject<EntityType<AstroDetainerClawVehicleEntity>> ASTRO_DETAINER_CLAW =
            ENTITIES.register("astro_detainer_claw", () -> EntityType.Builder.<AstroDetainerClawVehicleEntity>of(
                            AstroDetainerClawVehicleEntity::new, MobCategory.MISC)
                    .sized(2.1F, 2.2F)
                    .clientTrackingRange(16)
                    .updateInterval(1)
                    .build("astro_detainer_claw"));

    public static final RegistryObject<EntityType<AstroLaserEntity>> ASTRO_LASER =
            ENTITIES.register("astro_laser", () -> EntityType.Builder.<AstroLaserEntity>of(
                            AstroLaserEntity::new, MobCategory.MISC)
                    .sized(0.35F, 0.35F)
                    .clientTrackingRange(8)
                    .updateInterval(1)
                    .build("astro_laser"));

    @SubscribeEvent
    public static void onRegisterAttributes(EntityAttributeCreationEvent event) {
        event.put(ASTRO_TOILET.get(), AstroToiletEntity.createAttributes().build());
        event.put(ASTRO_DESTRUCTOR.get(), AstroDestructorEntity.createAttributes().build());
        event.put(ASTRO_CARRIER.get(), AstroCarrierEntity.createAttributes().build());
        event.put(ASTRO_DETAINER_CLAW.get(), AstroDetainerClawVehicleEntity.createAttributes().build());
    }
}
