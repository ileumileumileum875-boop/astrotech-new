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
        int age = 0;

        ShockwaveInstance(double x, double y, double z, float maxRadius, int maxAge, boolean heavyImpact) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.maxRadius = maxRadius;
            this.maxAge = Math.max(4, maxAge);
            this.heavyImpact = heavyImpact;
        }
    }

    private static final List<ShockwaveInstance> ACTIVE_WAVES = new ArrayList<>();

    public static void spawnShockwave(double x, double y, double z, float maxRadius, int durationTicks, boolean heavyImpact) {
        synchronized (ACTIVE_WAVES) {
            // Avoid stacking identical waves within 0.35 blocks on the exact same tick
            for (ShockwaveInstance w : ACTIVE_WAVES) {
                if (w.age <= 1 && Math.abs(w.x - x) < 0.35 && Math.abs(w.y - y) < 0.35 && Math.abs(w.z - z) < 0.35) {
                    return;
                }
            }
            ACTIVE_WAVES.add(new ShockwaveInstance(x, y, z, maxRadius, durationTicks, heavyImpact));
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
            // Fast initial expansion with smooth ease-out
            float eased = 1.0F - (1.0F - progress) * (1.0F - progress);
            float alpha = (1.0F - progress) * (1.0F - progress * 0.4F);

            float outerR = Mth.lerp(eased, 0.55F, wave.maxRadius);
            float outerThick = Mth.lerp(progress, wave.heavyImpact ? 0.55F : 0.32F, 0.05F);
            float outerH = Mth.lerp(progress, wave.heavyImpact ? 0.38F : 0.20F, 0.03F);

            // Outer fiery orange shockwave ring
            renderHorizontalRing(consumer, matrix, wave.x, wave.y, wave.z, outerR, outerThick, outerH,
                    1.0F, 0.48F, 0.03F, alpha * 0.85F);

            // Inner white-gold core wave ring
            float innerR = outerR * 0.78F;
            renderHorizontalRing(consumer, matrix, wave.x, wave.y + 0.04, wave.z, innerR, outerThick * 0.55F, outerH * 0.65F,
                    1.0F, 0.94F, 0.62F, alpha * 0.95F);

            if (wave.heavyImpact) {
                // Secondary upper energy crown ring for dramatic ground slam / ram impact
                renderHorizontalRing(consumer, matrix, wave.x, wave.y + 0.45 * eased, wave.z, outerR * 0.62F, outerThick * 0.45F, outerH * 0.5F,
                        1.0F, 0.72F, 0.15F, alpha * 0.75F);
            }
        }

        poseStack.popPose();
        bufferSource.endBatch(RenderType.lightning());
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

            // Flat disc ribbon (top & bottom double-sided)
            consumer.vertex(matrix, xo0, (float) cy, zo0).color(r, g, b, a).endVertex();
            consumer.vertex(matrix, xi0, (float) cy, zi0).color(r, g, b, a).endVertex();
            consumer.vertex(matrix, xi1, (float) cy, zi1).color(r, g, b, a).endVertex();
            consumer.vertex(matrix, xo1, (float) cy, zo1).color(r, g, b, a).endVertex();

            consumer.vertex(matrix, xo1, (float) cy, zo1).color(r, g, b, a).endVertex();
            consumer.vertex(matrix, xi1, (float) cy, zi1).color(r, g, b, a).endVertex();
            consumer.vertex(matrix, xi0, (float) cy, zi0).color(r, g, b, a).endVertex();
            consumer.vertex(matrix, xo0, (float) cy, zo0).color(r, g, b, a).endVertex();

            // Vertical outer wall ribbon (double-sided so clearly visible from side view)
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
