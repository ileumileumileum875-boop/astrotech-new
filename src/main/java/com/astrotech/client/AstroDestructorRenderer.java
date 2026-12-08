package com.astrotech.client;

import com.astrotech.entity.AstroDestructorEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.renderer.GeoEntityRenderer;

public class AstroDestructorRenderer extends GeoEntityRenderer<AstroDestructorEntity> {
    public AstroDestructorRenderer(EntityRendererProvider.Context renderManager) {
        super(renderManager, new AstroDestructorModel());
        this.shadowRadius = 1.05F;
    }

    @Override
    public RenderType getRenderType(AstroDestructorEntity animatable, ResourceLocation texture,
                                    MultiBufferSource bufferSource, float partialTick) {
        return RenderType.entityTranslucent(texture);
    }

    @Override
    public void render(AstroDestructorEntity entity, float entityYaw, float partialTick,
                       PoseStack poseStack, MultiBufferSource bufferSource, int packedLight) {
        super.render(entity, entityYaw, partialTick, poseStack, bufferSource, packedLight);

        // Render 4 continuous sustained orange-white laser beams ("드르르르륵") from the 4 wing cannons to the target
        if (entity.isBeamActive()) {
            Vec3 beamEnd = entity.getBeamEnd();
            if (beamEnd.lengthSqr() > 1.0) {
                Vec3 entityOrigin = entity.getInterpolatedCenter(partialTick);
                Vec3[] muzzles = entity.getQuadCannonMuzzles(partialTick);

                poseStack.pushPose();
                poseStack.translate(-entityOrigin.x, -entityOrigin.y, -entityOrigin.z);
                Matrix4f matrix = poseStack.last().pose();
                VertexConsumer consumer = bufferSource.getBuffer(RenderType.lightning());

                double elapsedSec = System.nanoTime() / 1_000_000_000.0;
                float pulse = 0.85F + 0.25F * (float) Math.sin(elapsedSec * 55.0);

                for (Vec3 start : muzzles) {
                    renderContinuousLaserBeam(consumer, matrix, start, beamEnd,
                            0.12F * pulse, 1.0F, 0.38F, 0.02F, 0.72F);
                    renderContinuousLaserBeam(consumer, matrix, start, beamEnd,
                            0.048F * pulse, 1.0F, 0.94F, 0.60F, 0.98F);
                }

                poseStack.popPose();
            }
        }
    }

    private static void renderContinuousLaserBeam(VertexConsumer consumer, Matrix4f matrix,
                                                  Vec3 start, Vec3 end,
                                                  float halfWidth, float r, float g, float b, float a) {
        Vec3 diff = end.subtract(start);
        if (diff.lengthSqr() < 1.0E-4) return;

        Vec3 dir = diff.normalize();
        Vec3 ref = Math.abs(dir.y) > 0.92 ? new Vec3(1.0, 0.0, 0.0) : new Vec3(0.0, 1.0, 0.0);
        Vec3 u = dir.cross(ref).normalize();
        Vec3 v = dir.cross(u).normalize();

        Vec3[] axes = new Vec3[]{u.scale(halfWidth), v.scale(halfWidth)};
        for (Vec3 axis : axes) {
            Vec3 s0 = start.subtract(axis);
            Vec3 s1 = start.add(axis);
            Vec3 e1 = end.add(axis);
            Vec3 e0 = end.subtract(axis);

            consumer.vertex(matrix, (float) s0.x, (float) s0.y, (float) s0.z).color(r, g, b, a).endVertex();
            consumer.vertex(matrix, (float) s1.x, (float) s1.y, (float) s1.z).color(r, g, b, a).endVertex();
            consumer.vertex(matrix, (float) e1.x, (float) e1.y, (float) e1.z).color(r, g, b, a).endVertex();
            consumer.vertex(matrix, (float) e0.x, (float) e0.y, (float) e0.z).color(r, g, b, a).endVertex();

            consumer.vertex(matrix, (float) e0.x, (float) e0.y, (float) e0.z).color(r, g, b, a).endVertex();
            consumer.vertex(matrix, (float) e1.x, (float) e1.y, (float) e1.z).color(r, g, b, a).endVertex();
            consumer.vertex(matrix, (float) s1.x, (float) s1.y, (float) s1.z).color(r, g, b, a).endVertex();
            consumer.vertex(matrix, (float) s0.x, (float) s0.y, (float) s0.z).color(r, g, b, a).endVertex();
        }
    }

    @Override
    public void renderRecursively(PoseStack poseStack, AstroDestructorEntity animatable, GeoBone bone, RenderType renderType,
                                  MultiBufferSource bufferSource, VertexConsumer buffer, boolean isReRender,
                                  float partialTick, int packedLight, int packedOverlay,
                                  float red, float green, float blue, float alpha) {
        String name = bone.getName();
        boolean combatActive = animatable.isBeamActive() || animatable.isCharging();

        if ("antigrav_energy_disc".equals(name)) {
            RenderType translucentType = RenderType.entityTranslucent(this.getTextureLocation(animatable));
            VertexConsumer translucentBuffer = bufferSource.getBuffer(translucentType);
            super.renderRecursively(poseStack, animatable, bone, translucentType, bufferSource, translucentBuffer, isReRender,
                    partialTick, 15728880, packedOverlay, red, green, blue, combatActive ? 0.94F : 0.78F);
        } else if ("antigrav_energy_lines".equals(name) || "front_core_spinner".equals(name)
                || "helmet_visor".equals(name) || "cannon_muzzle".equals(name) || "wing_energy_trim".equals(name)) {
            super.renderRecursively(poseStack, animatable, bone, renderType, bufferSource, buffer, isReRender,
                    partialTick, 15728880, packedOverlay, red, green, blue, alpha);
        } else {
            super.renderRecursively(poseStack, animatable, bone, renderType, bufferSource, buffer, isReRender,
                    partialTick, packedLight, packedOverlay, red, green, blue, alpha);
        }
    }
}
