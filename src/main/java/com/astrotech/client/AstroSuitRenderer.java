package com.astrotech.client;

import com.astrotech.item.AstroSuitItem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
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
        boolean accelMode = (entity instanceof Player player) && player.getPersistentData().getBoolean("astrotech_boost");
        boolean clawDeployed = (entity instanceof Player player) && player.getPersistentData().getBoolean("astrotech_claw_deployed");
        boolean clawOverdrive = (entity instanceof Player player) && player.getPersistentData().getBoolean("astrotech_claw_overdrive");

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
        } else if ("right_detainer_arm".equals(name) || "left_detainer_arm".equals(name)) {
            float armPitch = 0.22F;
            float armYaw = 0.0F;
            if (clawDeployed && entity instanceof LivingEntity living) {
                float headPitch = Mth.lerp(partialTick, living.xRotO, living.getXRot());
                float headYaw = Mth.rotLerp(partialTick, living.yHeadRotO, living.yHeadRot);
                float bodyYaw = Mth.rotLerp(partialTick, living.yBodyRotO, living.yBodyRot);
                float relYaw = Mth.wrapDegrees(headYaw - bodyYaw);
                armPitch = Mth.clamp(-headPitch * Mth.DEG_TO_RAD, -1.25F, 1.25F);
                armYaw = Mth.clamp(-relYaw * Mth.DEG_TO_RAD, -1.15F, 1.15F);
            }
            boolean isRight = "right_detainer_arm".equals(name);
            bone.setRotX(armPitch);
            bone.setRotY(clawDeployed ? (armYaw + (isRight ? 0.14F : -0.14F)) : 0.0F);
            super.renderRecursively(poseStack, animatable, bone, renderType, bufferSource, buffer, isReRender,
                    partialTick, packedLight, packedOverlay, red, green, blue, alpha);
        } else if ("right_detainer_claw".equals(name) || "left_detainer_claw".equals(name)) {
            float clawSpinSpeed = clawOverdrive ? 26.0F : (clawDeployed ? 6.8F : 2.2F);
            boolean isRight = "right_detainer_claw".equals(name);
            float angle = (float) ((elapsedSec * clawSpinSpeed) % twoPi);
            bone.setRotZ(isRight ? angle : -angle);
            super.renderRecursively(poseStack, animatable, bone, renderType, bufferSource, buffer, isReRender,
                    partialTick, clawOverdrive ? 15728880 : packedLight, packedOverlay, red, green, blue, alpha);
        } else {
            super.renderRecursively(poseStack, animatable, bone, renderType, bufferSource, buffer, isReRender,
                    partialTick, packedLight, packedOverlay, red, green, blue, alpha);
        }
    }
}
