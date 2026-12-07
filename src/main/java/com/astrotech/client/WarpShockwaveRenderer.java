package com.astrotech.client;

import com.astrotech.AstroTechMod;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

@Mod.EventBusSubscriber(modid = AstroTechMod.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public class WarpShockwaveRenderer {

    private static class ShockwaveInstance {
        final double x;
        final double y;
        final double z;
        final float maxRadius;
        final int maxAge;
        final boolean heavyImpact;
        final Vec3 normalAxis; // null = horizontal ground landing ring; non-null = directional supersonic wake ring
        int age = 0;

        ShockwaveInstance(double x, double y, double z, float maxRadius, int maxAge, boolean heavyImpact, Vec3 normalAxis) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.maxRadius = maxRadius;
            this.maxAge = Math.max(4, maxAge);
            this.heavyImpact = heavyImpact;
            this.normalAxis = normalAxis;
        }
    }

    private static final List<ShockwaveInstance> ACTIVE_WAVES = new ArrayList<>();

    public static void spawnShockwave(double x, double y, double z, float maxRadius, int durationTicks, boolean heavyImpact) {
        synchronized (ACTIVE_WAVES) {
            for (ShockwaveInstance w : ACTIVE_WAVES) {
                if (w.normalAxis == null && w.age <= 1
                        && Math.abs(w.x - x) < 0.35 && Math.abs(w.y - y) < 0.35 && Math.abs(w.z - z) < 0.35) {
                    return;
                }
            }
            ACTIVE_WAVES.add(new ShockwaveInstance(x, y, z, maxRadius, durationTicks, heavyImpact, null));
        }
    }

    public static void spawnDirectionalWakeRing(Vec3 pos, Vec3 flightDir, float maxRadius, int durationTicks) {
        Vec3 norm = flightDir.lengthSqr() > 1.0E-4 ? flightDir.normalize() : new Vec3(0.0, 0.0, 1.0);
        synchronized (ACTIVE_WAVES) {
            if (ACTIVE_WAVES.size() > 42) {
                ACTIVE_WAVES.remove(0);
            }
            ACTIVE_WAVES.add(new ShockwaveInstance(pos.x, pos.y, pos.z, maxRadius, durationTicks, false, norm));
        }
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        synchronized (ACTIVE_WAVES) {
            Iterator<ShockwaveInstance> it = ACTIVE_WAVES.iterator();
            while (it.hasNext()) {
                ShockwaveInstance wave = it.next();
                wave.age++;
                if (wave.age > wave.maxAge) {
                    it.remove();
                }
            }
        }
    }

    @SubscribeEvent
    public static void onRenderLevelStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
            return;
        }

        List<ShockwaveInstance> snapshot;
        synchronized (ACTIVE_WAVES) {
            if (ACTIVE_WAVES.isEmpty()) {
                return;
            }
            snapshot = new ArrayList<>(ACTIVE_WAVES);
        }

        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;

        float partialTicks = event.getPartialTick();
        Vec3 camPos = event.getCamera().getPosition();
        PoseStack poseStack = event.getPoseStack();
        MultiBufferSource.BufferSource bufferSource = mc.renderBuffers().bufferSource();

        poseStack.pushPose();
        poseStack.translate(-camPos.x, -camPos.y, -camPos.z);
        Matrix4f matrix = poseStack.last().pose();
        VertexConsumer consumer = bufferSource.getBuffer(RenderType.lightning());

        for (ShockwaveInstance wave : snapshot) {
            float progress = Mth.clamp((wave.age + partialTicks) / (float) wave.maxAge, 0.0F, 1.0F);
            float eased = 1.0F - (1.0F - progress) * (1.0F - progress);
            float alpha = (1.0F - progress) * (1.0F - progress * 0.25F);

            if (wave.normalAxis != null) {
                // Large, thick, double-layered supersonic Mach shock ring perpendicular to flight direction
                Vec3 center = new Vec3(wave.x, wave.y, wave.z);
                float outerRadius = Mth.lerp(eased, 1.15F, wave.maxRadius);
                float outerWidth = Mth.lerp(progress, 0.42F, 0.07F);
                float depthThick = Mth.lerp(progress, 0.26F, 0.04F);

                // Outer fiery orange shock ring (3D ribbon + axial collar)
                renderOrientedRing3D(consumer, matrix, center, wave.normalAxis,
                        outerRadius, outerWidth, depthThick, 1.0F, 0.46F, 0.02F, alpha * 0.82F);

                // Inner white-gold core sonic ring slightly ahead along flight axis
                Vec3 innerCenter = center.add(wave.normalAxis.scale(0.18 * (1.0F - progress)));
                float innerRadius = outerRadius * 0.80F;
                renderOrientedRing3D(consumer, matrix, innerCenter, wave.normalAxis,
                        innerRadius, outerWidth * 0.55F, depthThick * 0.65F, 1.0F, 0.95F, 0.65F, alpha * 0.95F);
            } else {
                // Ground landing / enemy ram shockwave ring
                float outerR = Mth.lerp(eased, 0.55F, wave.maxRadius);
                float outerThick = Mth.lerp(progress, wave.heavyImpact ? 0.55F : 0.32F, 0.05F);
                float outerH = Mth.lerp(progress, wave.heavyImpact ? 0.38F : 0.20F, 0.03F);

                renderHorizontalRing(consumer, matrix, wave.x, wave.y, wave.z, outerR, outerThick, outerH,
                        1.0F, 0.48F, 0.03F, alpha * 0.85F);

                float innerR = outerR * 0.78F;
                renderHorizontalRing(consumer, matrix, wave.x, wave.y + 0.04, wave.z, innerR, outerThick * 0.55F, outerH * 0.65F,
                        1.0F, 0.94F, 0.62F, alpha * 0.95F);

                if (wave.heavyImpact) {
                    renderHorizontalRing(consumer, matrix, wave.x, wave.y + 0.45 * eased, wave.z, outerR * 0.62F, outerThick * 0.45F, outerH * 0.5F,
                            1.0F, 0.72F, 0.15F, alpha * 0.75F);
                }
            }
        }

        poseStack.popPose();
        bufferSource.endBatch(RenderType.lightning());
    }

    private static void renderOrientedRing3D(VertexConsumer consumer, Matrix4f matrix,
                                           Vec3 center, Vec3 normal,
                                           float radius, float radialWidth, float axialDepth,
                                           float r, float g, float b, float a) {
        if (radius < 0.05F || a <= 0.01F) return;

        Vec3 ref = Math.abs(normal.y) > 0.92 ? new Vec3(1.0, 0.0, 0.0) : new Vec3(0.0, 1.0, 0.0);
        Vec3 u = normal.cross(ref).normalize();
        Vec3 v = normal.cross(u).normalize();
        Vec3 halfAxial = normal.scale(axialDepth * 0.5F);

        int segments = 40;
        float rOuter = radius + radialWidth * 0.5F;
        float rInner = Math.max(0.05F, radius - radialWidth * 0.5F);

        for (int i = 0; i < segments; i++) {
            double a0 = (i / (double) segments) * Math.PI * 2.0;
            double a1 = ((i + 1) / (double) segments) * Math.PI * 2.0;

            float cos0 = (float) Math.cos(a0), sin0 = (float) Math.sin(a0);
            float cos1 = (float) Math.cos(a1), sin1 = (float) Math.sin(a1);

            Vec3 dir0 = u.scale(cos0).add(v.scale(sin0));
            Vec3 dir1 = u.scale(cos1).add(v.scale(sin1));

            Vec3 pOut0 = center.add(dir0.scale(rOuter));
            Vec3 pIn0 = center.add(dir0.scale(rInner));
            Vec3 pIn1 = center.add(dir1.scale(rInner));
            Vec3 pOut1 = center.add(dir1.scale(rOuter));

            // Radial disc face (double-sided)
            consumer.vertex(matrix, (float) pOut0.x, (float) pOut0.y, (float) pOut0.z).color(r, g, b, a).endVertex();
            consumer.vertex(matrix, (float) pIn0.x, (float) pIn0.y, (float) pIn0.z).color(r, g, b, a).endVertex();
            consumer.vertex(matrix, (float) pIn1.x, (float) pIn1.y, (float) pIn1.z).color(r, g, b, a).endVertex();
            consumer.vertex(matrix, (float) pOut1.x, (float) pOut1.y, (float) pOut1.z).color(r, g, b, a).endVertex();

            consumer.vertex(matrix, (float) pOut1.x, (float) pOut1.y, (float) pOut1.z).color(r, g, b, a).endVertex();
            consumer.vertex(matrix, (float) pIn1.x, (float) pIn1.y, (float) pIn1.z).color(r, g, b, a).endVertex();
            consumer.vertex(matrix, (float) pIn0.x, (float) pIn0.y, (float) pIn0.z).color(r, g, b, a).endVertex();
            consumer.vertex(matrix, (float) pOut0.x, (float) pOut0.y, (float) pOut0.z).color(r, g, b, a).endVertex();

            // Outer cylindrical band along flight axis (makes the ring thick & bold even from dead-side profile!)
            Vec3 fOut0 = pOut0.add(halfAxial);
            Vec3 bOut0 = pOut0.subtract(halfAxial);
            Vec3 fOut1 = pOut1.add(halfAxial);
            Vec3 bOut1 = pOut1.subtract(halfAxial);

            consumer.vertex(matrix, (float) fOut0.x, (float) fOut0.y, (float) fOut0.z).color(r, g, b, a * 0.85F).endVertex();
            consumer.vertex(matrix, (float) bOut0.x, (float) bOut0.y, (float) bOut0.z).color(r, g, b, a * 0.85F).endVertex();
            consumer.vertex(matrix, (float) bOut1.x, (float) bOut1.y, (float) bOut1.z).color(r, g, b, a * 0.85F).endVertex();
            consumer.vertex(matrix, (float) fOut1.x, (float) fOut1.y, (float) fOut1.z).color(r, g, b, a * 0.85F).endVertex();

            consumer.vertex(matrix, (float) fOut1.x, (float) fOut1.y, (float) fOut1.z).color(r, g, b, a * 0.85F).endVertex();
            consumer.vertex(matrix, (float) bOut1.x, (float) bOut1.y, (float) bOut1.z).color(r, g, b, a * 0.85F).endVertex();
            consumer.vertex(matrix, (float) bOut0.x, (float) bOut0.y, (float) bOut0.z).color(r, g, b, a * 0.85F).endVertex();
            consumer.vertex(matrix, (float) fOut0.x, (float) fOut0.y, (float) fOut0.z).color(r, g, b, a * 0.85F).endVertex();
        }
    }

    private static void renderHorizontalRing(VertexConsumer consumer, Matrix4f matrix,
                                             double cx, double cy, double cz,
                                             float radius, float radialWidth, float verticalHeight,
                                             float r, float g, float b, float a) {
        if (radius < 0.05F || a <= 0.01F) return;

        int segments = 40;
        float rOuter = radius + radialWidth * 0.5F;
        float rInner = Math.max(0.05F, radius - radialWidth * 0.5F);
        float yTop = (float) (cy + verticalHeight * 0.5F);
        float yBot = (float) (cy - verticalHeight * 0.5F);

        for (int i = 0; i < segments; i++) {
            double a0 = (i / (double) segments) * Math.PI * 2.0;
            double a1 = ((i + 1) / (double) segments) * Math.PI * 2.0;

            float cos0 = (float) Math.cos(a0), sin0 = (float) Math.sin(a0);
            float cos1 = (float) Math.cos(a1), sin1 = (float) Math.sin(a1);

            float xo0 = (float) cx + cos0 * rOuter, zo0 = (float) cz + sin0 * rOuter;
            float xi0 = (float) cx + cos0 * rInner, zi0 = (float) cz + sin0 * rInner;
            float xo1 = (float) cx + cos1 * rOuter, zo1 = (float) cz + sin1 * rOuter;
            float xi1 = (float) cx + cos1 * rInner, zi1 = (float) cz + sin1 * rInner;

            consumer.vertex(matrix, xo0, (float) cy, zo0).color(r, g, b, a).endVertex();
            consumer.vertex(matrix, xi0, (float) cy, zi0).color(r, g, b, a).endVertex();
            consumer.vertex(matrix, xi1, (float) cy, zi1).color(r, g, b, a).endVertex();
            consumer.vertex(matrix, xo1, (float) cy, zo1).color(r, g, b, a).endVertex();

            consumer.vertex(matrix, xo1, (float) cy, zo1).color(r, g, b, a).endVertex();
            consumer.vertex(matrix, xi1, (float) cy, zi1).color(r, g, b, a).endVertex();
            consumer.vertex(matrix, xi0, (float) cy, zi0).color(r, g, b, a).endVertex();
            consumer.vertex(matrix, xo0, (float) cy, zo0).color(r, g, b, a).endVertex();

            consumer.vertex(matrix, xo0, yTop, zo0).color(r, g, b, a * 0.85F).endVertex();
            consumer.vertex(matrix, xo0, yBot, zo0).color(r, g, b, a * 0.85F).endVertex();
            consumer.vertex(matrix, xo1, yBot, zo1).color(r, g, b, a * 0.85F).endVertex();
            consumer.vertex(matrix, xo1, yTop, zo1).color(r, g, b, a * 0.85F).endVertex();

            consumer.vertex(matrix, xo1, yTop, zo1).color(r, g, b, a * 0.85F).endVertex();
            consumer.vertex(matrix, xo1, yBot, zo1).color(r, g, b, a * 0.85F).endVertex();
            consumer.vertex(matrix, xo0, yBot, zo0).color(r, g, b, a * 0.85F).endVertex();
            consumer.vertex(matrix, xo0, yTop, zo0).color(r, g, b, a * 0.85F).endVertex();
        }
    }
}
