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
        Entity entity = this.getCurrentEntity();
        if (entity == null) {
            entity = Minecraft.getInstance().player;
        }
        boolean accelMode = false;
        if (entity instanceof Player player) {
            accelMode = player.getPersistentData().getBoolean("astrotech_boost");
        }

        float ticks = (System.currentTimeMillis() % 1000000L) / 50.0F;

        if ("front_core_spinner".equals(name)) {
            // Fast base spin (0.38) -> Ultra-fast spin in Acceleration Mode (1.35)
            float speed = accelMode ? 1.35F : 0.38F;
            float angle = (ticks * speed) % ((float) (Math.PI * 2.0));
            bone.setRotZ(angle);
        } else if ("back_antigrav_wheel".equals(name)) {
            float speed = accelMode ? 1.25F : 0.35F;
            float angle = (ticks * speed) % ((float) (Math.PI * 2.0));
            bone.setRotZ(-angle);
        } else if ("back_energy_vortex".equals(name)) {
            // Counter-rotating & pulsing orange plasma energy inside the wheel!
            float speed = accelMode ? 2.10F : 0.62F;
            float angle = (ticks * speed) % ((float) (Math.PI * 2.0));
            bone.setRotZ(angle);
            float pulseFreq = accelMode ? 0.55F : 0.22F;
            float pulseScale = 1.0F + (float) Math.sin(ticks * pulseFreq) * (accelMode ? 0.08F : 0.04F);
            bone.setScaleX(pulseScale);
            bone.setScaleY(pulseScale);
        }

        super.renderRecursively(poseStack, animatable, bone, renderType, bufferSource, buffer, isReRender,
                partialTick, packedLight, packedOverlay, red, green, blue, alpha);
    }
}
