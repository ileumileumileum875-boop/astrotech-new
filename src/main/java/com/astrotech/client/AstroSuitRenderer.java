package com.astrotech.client;

import com.astrotech.item.AstroSuitItem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.renderer.GeoArmorRenderer;

public class AstroSuitRenderer extends GeoArmorRenderer<AstroSuitItem> {
    public AstroSuitRenderer() {
        super(new AstroSuitModel());
    }

    @Override
    public void renderRecursively(PoseStack poseStack, AstroSuitItem animatable, GeoBone bone, RenderType renderType,
                                  MultiBufferSource bufferSource, VertexConsumer buffer, boolean isReRender,
                                  float partialTick, int packedLight, int packedOverlay,
                                  float red, float green, float blue, float alpha) {
        String name = bone.getName();
        if ("front_core_spinner".equals(name) || "back_antigrav_wheel".equals(name)) {
            Entity entity = this.getCurrentEntity();
            if (entity == null) {
                entity = Minecraft.getInstance().player;
            }
            boolean boosting = false;
            if (entity instanceof Player player) {
                boosting = player.getPersistentData().getBoolean("astrotech_boost");
            }
            float ticks = (System.currentTimeMillis() % 1000000L) / 50.0F;
            float speed = boosting ? 0.55F : 0.11F;
            float angle = (ticks * speed) % ((float) (Math.PI * 2.0));
            bone.setRotZ("front_core_spinner".equals(name) ? angle : -angle);
        }
        super.renderRecursively(poseStack, animatable, bone, renderType, bufferSource, buffer, isReRender,
                partialTick, packedLight, packedOverlay, red, green, blue, alpha);
    }
}
