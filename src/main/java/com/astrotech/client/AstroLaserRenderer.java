package com.astrotech.client;

import com.astrotech.entity.AstroLaserEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

public class AstroLaserRenderer extends EntityRenderer<AstroLaserEntity> {

    private static final ResourceLocation WHITE_TEX = new ResourceLocation("minecraft", "textures/misc/white.png");

    public AstroLaserRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public ResourceLocation getTextureLocation(AstroLaserEntity entity) {
        return WHITE_TEX;
    }

    @Override
    public void render(AstroLaserEntity entity, float entityYaw, float partialTicks,
                       PoseStack poseStack, MultiBufferSource bufferSource, int packedLight) {
        Vec3 vel = entity.getDeltaMovement();
        Vec3 dir = vel.lengthSqr() > 1.0E-5 ? vel.normalize() : new Vec3(0.0, 0.0, 1.0);

        Vec3 ref = Math.abs(dir.y) > 0.92 ? new Vec3(1.0, 0.0, 0.0) : new Vec3(0.0, 1.0, 0.0);
        Vec3 u = dir.cross(ref).normalize();
        Vec3 v = dir.cross(u).normalize();

        poseStack.pushPose();
        Matrix4f matrix = poseStack.last().pose();
        VertexConsumer consumer = bufferSource.getBuffer(RenderType.lightning());

        // Outer fiery orange beam sleeve
        renderBeamPrism(consumer, matrix, dir, u, v, 0.13F, 1.65F, 1.0F, 0.42F, 0.02F, 0.78F);
        // Inner hot white-gold laser core
        renderBeamPrism(consumer, matrix, dir, u, v, 0.055F, 1.55F, 1.0F, 0.95F, 0.65F, 0.98F);

        poseStack.popPose();
        super.render(entity, entityYaw, partialTicks, poseStack, bufferSource, packedLight);
    }

    private static void renderBeamPrism(VertexConsumer consumer, Matrix4f matrix,
                                        Vec3 dir, Vec3 u, Vec3 v,
                                        float halfWidth, float halfLen,
                                        float r, float g, float b, float a) {
        Vec3 back = dir.scale(-halfLen);
        Vec3 front = dir.scale(halfLen);

        Vec3[] axes = new Vec3[]{u.scale(halfWidth), v.scale(halfWidth)};
        for (Vec3 axis : axes) {
            Vec3 b0 = back.subtract(axis);
            Vec3 b1 = back.add(axis);
            Vec3 f1 = front.add(axis);
            Vec3 f0 = front.subtract(axis);

            consumer.vertex(matrix, (float) b0.x, (float) b0.y, (float) b0.z).color(r, g, b, a).endVertex();
            consumer.vertex(matrix, (float) b1.x, (float) b1.y, (float) b1.z).color(r, g, b, a).endVertex();
            consumer.vertex(matrix, (float) f1.x, (float) f1.y, (float) f1.z).color(r, g, b, a).endVertex();
            consumer.vertex(matrix, (float) f0.x, (float) f0.y, (float) f0.z).color(r, g, b, a).endVertex();

            consumer.vertex(matrix, (float) f0.x, (float) f0.y, (float) f0.z).color(r, g, b, a).endVertex();
            consumer.vertex(matrix, (float) f1.x, (float) f1.y, (float) f1.z).color(r, g, b, a).endVertex();
            consumer.vertex(matrix, (float) b1.x, (float) b1.y, (float) b1.z).color(r, g, b, a).endVertex();
            consumer.vertex(matrix, (float) b0.x, (float) b0.y, (float) b0.z).color(r, g, b, a).endVertex();
        }
    }
}
