package com.astrotech.client;

import com.astrotech.entity.AstroDetainerClawVehicleEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.renderer.GeoEntityRenderer;

public class AstroDetainerClawRenderer extends GeoEntityRenderer<AstroDetainerClawVehicleEntity> {

    public AstroDetainerClawRenderer(EntityRendererProvider.Context renderManager) {
        super(renderManager, new AstroDetainerClawModel());
        this.shadowRadius = 1.15F;
    }

    @Override
    public RenderType getRenderType(AstroDetainerClawVehicleEntity animatable, ResourceLocation texture,
                                    MultiBufferSource bufferSource, float partialTick) {
        return RenderType.entityCutoutNoCull(texture);
    }
}
