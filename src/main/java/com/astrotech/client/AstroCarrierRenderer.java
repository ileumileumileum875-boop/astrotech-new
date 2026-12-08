package com.astrotech.client;

import com.astrotech.entity.AstroCarrierEntity;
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

public class AstroCarrierRenderer extends GeoEntityRenderer<AstroCarrierEntity> {
    public AstroCarrierRenderer(EntityRendererProvider.Context renderManager) {
        super(renderManager, new AstroCarrierModel());
        this.shadowRadius = 3.2F;
    }

    @Override
    public RenderType getRenderType(AstroCarrierEntity animatable, ResourceLocation texture,
                                    MultiBufferSource bufferSource, float partialTick) {
        return RenderType.entityTranslucent(texture);
    }

    @Override
    public void render(AstroCarrierEntity entity, float entityYaw, float partialTick,
                       PoseStack poseStack, MultiBufferSource bufferSource, int packedLight) {
        super.render(entity, entityYaw, partialTick, poseStack, bufferSource, packedLight);

        // Render the 3 colossal Tri-Astro Destruction Beams + dual red-orange eye beams
        if (entity.isTriBeamActive()) {
            Vec3 beamEnd = entity.getBeamEnd();
            if (beamEnd.lengthSqr() > 1.0) {
                Vec3 entityOrigin = entity.getInterpolatedCenter(partialTick);
                Vec3[] colossalMuzzles = entity.getTriColossalCannonMuzzles(partialTick);
                Vec3[] eyeMuzzles = entity.getEyeMuzzles(partialTick);

                poseStack.pushPose();
                poseStack.translate(-entityOrigin.x, -entityOrigin.y, -entityOrigin.z);
                Matrix4f matrix = poseStack.last().pose();
                VertexConsumer consumer = bufferSource.getBuffer(RenderType.lightning());

                double elapsedSec = System.nanoTime() / 1_000_000_000.0;
                float pulse = 0.90F + 0.16F * (float) Math.sin(elapsedSec * 48.0);

                // 3 Massive Lower-Deck Cannon Beams (each beam ~1.5 blocks thick!)
                for (Vec3 start : colossalMuzzles) {
                    renderThickVolumetricBeam(consumer, matrix, start, beamEnd,
                            0.82F * pulse, 1.0F, 0.48F, 0.02F, 0.65F);
                    renderThickVolumetricBeam(consumer, matrix, start, beamEnd,
                            0.52F * pulse, 1.0F, 0.85F, 0.12F, 0.88F);
                    renderThickVolumetricBeam(consumer, matrix, start, beamEnd,
                            0.24F * pulse, 1.0F, 0.98F, 0.72F, 0.98F);
                }

                // 2 Concentrated Red-Orange Eye Beams converging on the same target
                for (Vec3 eyeStart : eyeMuzzles) {
                    renderThickVolumetricBeam(consumer, matrix, eyeStart, beamEnd,
                            0.14F * pulse, 1.0F, 0.22F, 0.02F, 0.82F);
                    renderThickVolumetricBeam(consumer, matrix, eyeStart, beamEnd,
                            0.06F * pulse, 1.0F, 0.85F, 0.45F, 0.96F);
                }

                poseStack.popPose();
            }
        }
    }

    private static void renderThickVolumetricBeam(VertexConsumer consumer, Matrix4f matrix,
                                                  Vec3 start, Vec3 end,
                                                  float radius, float r, float g, float b, float a) {
        Vec3 diff = end.subtract(start);
        if (diff.lengthSqr() < 1.0E-4) return;

        Vec3 dir = diff.normalize();
        Vec3 ref = Math.abs(dir.y) > 0.92 ? new Vec3(1.0, 0.0, 0.0) : new Vec3(0.0, 1.0, 0.0);
        Vec3 u = dir.cross(ref).normalize();
        Vec3 v = dir.cross(u).normalize();

        // 4 intersecting cross-planes (0, 45, 90, 135 deg) so the colossal beam looks cylindrical from every angle
        float diag = radius * 0.7071F;
        Vec3[] axes = new Vec3[]{
                u.scale(radius),
                v.scale(radius),
                u.scale(diag).add(v.scale(diag)),
                u.scale(diag).subtract(v.scale(diag))
        };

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
    public void renderRecursively(PoseStack poseStack, AstroCarrierEntity animatable, GeoBone bone, RenderType renderType,
                                  MultiBufferSource bufferSource, VertexConsumer buffer, boolean isReRender,
                                  float partialTick, int packedLight, int packedOverlay,
                                  float red, float green, float blue, float alpha) {
        String name = bone.getName();
        boolean combatActive = animatable.isTriBeamActive() || animatable.isCharging();

        if ("antigrav_energy_disc".equals(name)) {
            RenderType translucentType = RenderType.entityTranslucent(this.getTextureLocation(animatable));
            VertexConsumer translucentBuffer = bufferSource.getBuffer(translucentType);
            super.renderRecursively(poseStack, animatable, bone, translucentType, bufferSource, translucentBuffer, isReRender,
                    partialTick, 15728880, packedOverlay, red, green, blue, combatActive ? 0.94F : 0.78F);
        } else if ("antigrav_energy_lines".equals(name) || "chest_core_glow".equals(name)
                || "colossal_cannon_muzzles".equals(name) || "spoked_halo_ring".equals(name)
                || "face_glow_parts".equals(name)) {
            super.renderRecursively(poseStack, animatable, bone, renderType, bufferSource, buffer, isReRender,
                    partialTick, 15728880, packedOverlay, red, green, blue, alpha);
        } else {
            super.renderRecursively(poseStack, animatable, bone, renderType, bufferSource, buffer, isReRender,
                    partialTick, packedLight, packedOverlay, red, green, blue, alpha);
        }
    }
}
