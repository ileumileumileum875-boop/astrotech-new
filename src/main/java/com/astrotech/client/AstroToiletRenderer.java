package com.astrotech.client;

import com.astrotech.entity.AstroToiletEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.renderer.GeoEntityRenderer;

public class AstroToiletRenderer extends GeoEntityRenderer<AstroToiletEntity> {
    public AstroToiletRenderer(EntityRendererProvider.Context renderManager) {
        super(renderManager, new AstroToiletModel());
        this.shadowRadius = 0.75F;
    }

    @Override
    public RenderType getRenderType(AstroToiletEntity animatable, ResourceLocation texture,
                                    MultiBufferSource bufferSource, float partialTick) {
        return RenderType.entityTranslucent(texture);
    }

    @Override
    public void renderRecursively(PoseStack poseStack, AstroToiletEntity animatable, GeoBone bone, RenderType renderType,
                                  MultiBufferSource bufferSource, VertexConsumer buffer, boolean isReRender,
                                  float partialTick, int packedLight, int packedOverlay,
                                  float red, float green, float blue, float alpha) {
        String name = bone.getName();
        boolean firing = animatable.isFiringLaser();

        if ("antigrav_energy_disc".equals(name)) {
            RenderType translucentType = RenderType.entityTranslucent(this.getTextureLocation(animatable));
            VertexConsumer translucentBuffer = bufferSource.getBuffer(translucentType);
            super.renderRecursively(poseStack, animatable, bone, translucentType, bufferSource, translucentBuffer, isReRender,
                    partialTick, 15728880, packedOverlay, red, green, blue, firing ? 0.92F : 0.76F);
        } else if ("antigrav_energy_lines".equals(name) || "helmet_visor".equals(name) || "laser_muzzle".equals(name)) {
            super.renderRecursively(poseStack, animatable, bone, renderType, bufferSource, buffer, isReRender,
                    partialTick, 15728880, packedOverlay, red, green, blue, alpha);
        } else {
            super.renderRecursively(poseStack, animatable, bone, renderType, bufferSource, buffer, isReRender,
                    partialTick, packedLight, packedOverlay, red, green, blue, alpha);
        }
    }
}
