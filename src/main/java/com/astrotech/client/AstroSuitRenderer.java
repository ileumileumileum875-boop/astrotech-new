package com.astrotech.client;

import com.astrotech.event.AstroFlightHandler;
import com.astrotech.item.AstroSuitItem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.renderer.GeoArmorRenderer;

public class AstroSuitRenderer extends GeoArmorRenderer<AstroSuitItem> {
    public AstroSuitRenderer() {
        super(new AstroSuitModel());
    }

    @Override
    public RenderType getRenderType(AstroSuitItem animatable, ResourceLocation texture,
                                    MultiBufferSource bufferSource, float partialTick) {
        return RenderType.entityTranslucent(texture);
    }

    @Override
    public void renderRecursively(PoseStack poseStack, AstroSuitItem animatable, GeoBone bone, RenderType renderType,
                                  MultiBufferSource bufferSource, VertexConsumer buffer, boolean isReRender,
                                  float partialTick, int packedLight, int packedOverlay,
                                  float red, float green, float blue, float alpha) {
        String name = bone.getName();
        Entity entity = this.getCurrentEntity();
        if (entity == null) {
            entity = Minecraft.getInstance().player;
        }

        boolean accelMode = false;
        boolean overheated = false;
        float energyRatio = 1.0F;
        if (entity instanceof Player player) {
            accelMode = player.getPersistentData().getBoolean("astrotech_boost");
            overheated = AstroFlightHandler.isCoreOverheated(player);
            energyRatio = AstroFlightHandler.getCoreEnergy(player) / AstroFlightHandler.CORE_MAX_ENERGY;
        }

        double elapsedSec = System.nanoTime() / 1_000_000_000.0;
        float twoPi = (float) (Math.PI * 2.0);

        if ("front_core_spinner".equals(name)) {
            float speed = overheated ? 0.45F : (accelMode ? (4.5F + 5.5F * energyRatio) : (1.1F + 1.9F * energyRatio));
            bone.setRotZ((float) ((elapsedSec * speed) % twoPi));
            int coreLight = overheated ? packedLight : (energyRatio > 0.25F ? 15728880 : packedLight);
            float coreShade = overheated ? 0.45F : (0.65F + 0.35F * energyRatio);
            super.renderRecursively(poseStack, animatable, bone, renderType, bufferSource, buffer, isReRender,
                    partialTick, coreLight, packedOverlay, red * coreShade, green * coreShade, blue * coreShade, alpha);
        } else if ("back_orange_energy".equals(name)) {
            float speed = overheated ? 1.1F : (accelMode ? 8.0F : 2.2F);
            bone.setRotZ(-(float) ((elapsedSec * speed) % twoPi));
            RenderType translucentType = RenderType.entityTranslucent(this.getTextureLocation(animatable));
            VertexConsumer translucentBuffer = bufferSource.getBuffer(translucentType);
            super.renderRecursively(poseStack, animatable, bone, translucentType, bufferSource, translucentBuffer, isReRender,
                    partialTick, 15728880, packedOverlay, red, green, blue, 0.72F);
        } else if ("back_energy_lines".equals(name)) {
            float speed = overheated ? 1.4F : (accelMode ? 11.5F : 3.2F);
            bone.setRotZ((float) ((elapsedSec * speed) % twoPi));
            super.renderRecursively(poseStack, animatable, bone, renderType, bufferSource, buffer, isReRender,
                    partialTick, 15728880, packedOverlay, red, green, blue, alpha);
        } else if (name.contains("detainer_wrist_roll")) {
            // Fullbright glow on the Detainer claw copper-orange emitter domes
            super.renderRecursively(poseStack, animatable, bone, renderType, bufferSource, buffer, isReRender,
                    partialTick, 15728880, packedOverlay, red, green, blue, alpha);
        } else {
            super.renderRecursively(poseStack, animatable, bone, renderType, bufferSource, buffer, isReRender,
                    partialTick, packedLight, packedOverlay, red, green, blue, alpha);
        }
    }
}
