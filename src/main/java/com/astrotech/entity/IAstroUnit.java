package com.astrotech.entity;

import net.minecraft.world.entity.Entity;

public interface IAstroUnit {
    static boolean isAstroUnit(Entity entity) {
        return entity instanceof IAstroUnit;
    }
}
