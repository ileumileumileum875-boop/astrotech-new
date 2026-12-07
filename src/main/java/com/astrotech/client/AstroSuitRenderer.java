package com.astrotech.client;

import com.astrotech.item.AstroSuitItem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.renderer.GeoArmorRenderer;

public class AstroSuitRenderer extends GeoArmorRenderer<AstroSuitItem> {
    public AstroSuitRenderer() {
        super(new AstroSuitModel());
    }

    @Override
    protected void applyBoneVisibilityBySlot(EquipmentSlot currentSlot) {
        super.applyBoneVisibilityBySlot(currentSlot);
        if (currentSlot == EquipmentSlot.CHEST && this.headBone != null) {
            setBoneVisible(this.headBone, true);
        }
    }

    @Override
    public void preRender(PoseStack poseStack, AstroSuitItem animatable, BakedGeoModel model,
                          MultiBufferSource bufferSource, VertexConsumer buffer, boolean isReRender,
                          float partialTick, int packedLight, int packedOverlay,
                          float red, float green, float blue, float alpha) {
        if (this.headBone != null) {
            this.headBone.setHidden(false);
        }
        super.preRender(poseStack, animatable, model, bufferSource, buffer, isReRender,
                partialTick, packedLight, packedOverlay, red, green, blue, alpha);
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
        if ("armorHead".equals(name)) {
            bone.setHidden(false);
        }

        Entity entity = this.getCurrentEntity();
        if (entity == null) {
            entity = Minecraft.getInstance().player;
        }
        boolean accelMode = (entity instanceof Player player) && player.getPersistentData().getBoolean("astrotech_boost");
        double elapsedSec = System.nanoTime() / 1_000_000_000.0;
        float twoPi = (float) (Math.PI * 2.0);

        if ("front_core_spinner".equals(name)) {
            float speed = accelMode ? 9.5F : 2.8F;
            bone.setRotZ((float) ((elapsedSec * speed) % twoPi));
            super.renderRecursively(poseStack, animatable, bone, renderType, bufferSource, buffer, isReRender,
                    partialTick, 15728880, packedOverlay, red, green, blue, alpha);
        } else if ("back_orange_energy".equals(name)) {
            float speed = accelMode ? 8.0F : 2.2F;
            bone.setRotZ(-(float) ((elapsedSec * speed) % twoPi));
            RenderType translucentType = RenderType.entityTranslucent(this.getTextureLocation(animatable));
            VertexConsumer translucentBuffer = bufferSource.getBuffer(translucentType);
            super.renderRecursively(poseStack, animatable, bone, translucentType, bufferSource, translucentBuffer, isReRender,
                    partialTick, 15728880, packedOverlay, red, green, blue, 0.72F);
        } else if ("back_energy_lines".equals(name)) {
            float speed = accelMode ? 11.5F : 3.2F;
            bone.setRotZ((float) ((elapsedSec * speed) % twoPi));
            super.renderRecursively(poseStack, animatable, bone, renderType, bufferSource, buffer, isReRender,
                    partialTick, 15728880, packedOverlay, red, green, blue, alpha);
        } else {
            super.renderRecursively(poseStack, animatable, bone, renderType, bufferSource, buffer, isReRender,
                    partialTick, packedLight, packedOverlay, red, green, blue, alpha);
        }
    }
}
