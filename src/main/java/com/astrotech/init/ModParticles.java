package com.astrotech.init;

import com.astrotech.AstroTechMod;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public class ModParticles {
    public static final DeferredRegister<ParticleType<?>> PARTICLE_TYPES =
            DeferredRegister.create(ForgeRegistries.PARTICLE_TYPES, AstroTechMod.MODID);

    public static final RegistryObject<SimpleParticleType> ASTRO_SPARK =
            PARTICLE_TYPES.register("astro_spark", () -> new SimpleParticleType(true));

    public static final RegistryObject<SimpleParticleType> ASTRO_STREAK =
            PARTICLE_TYPES.register("astro_streak", () -> new SimpleParticleType(true));

    public static final RegistryObject<SimpleParticleType> ASTRO_ORBIT =
            PARTICLE_TYPES.register("astro_orbit", () -> new SimpleParticleType(true));

    public static final RegistryObject<SimpleParticleType> ASTRO_EMBER =
            PARTICLE_TYPES.register("astro_ember", () -> new SimpleParticleType(true));
}
