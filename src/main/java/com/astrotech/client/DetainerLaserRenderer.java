package com.astrotech.client;

import com.astrotech.AstroTechMod;
import com.astrotech.event.AstroFlightHandler;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;

@Mod.EventBusSubscriber(modid = AstroTechMod.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public class DetainerLaserRenderer {

    @SubscribeEvent
    public static void onRenderLevelStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
            return;
        }

        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return;
        }

        float partialTicks = event.getPartialTick();
        Vec3 camPos = event.getCamera().getPosition();
        PoseStack poseStack = event.getPoseStack();
        MultiBufferSource.BufferSource bufferSource = mc.renderBuffers().bufferSource();

        boolean drewAny = false;

        for (Player player : mc.level.players()) {
            if (!AstroFlightHandler.isWearingSuit(player)) {
                continue;
            }
            if (!player.getPersistentData().getBoolean("astrotech_claw_laser")) {
                continue;
            }

            AstroFlightHandler.LaserRayResult hit = AstroFlightHandler.traceClawLaser(player, partialTicks);
            Vec3 targetPos = hit.hitPos;

            // Exact centers of the Right (-1) and Left (+1) 3-pronged Detainer Claws
            Vec3 rightClawPos = AstroFlightHandler.getDetainerClawCenter(player, -1, partialTicks);
            Vec3 leftClawPos = AstroFlightHandler.getDetainerClawCenter(player, 1, partialTicks);

            poseStack.pushPose();
            poseStack.translate(-camPos.x, -camPos.y, -camPos.z);
            Matrix4f matrix = poseStack.last().pose();

            VertexConsumer consumer = bufferSource.getBuffer(RenderType.lightning());

            float pulse = 1.0F + 0.16F * Mth.sin((player.tickCount + partialTicks) * 1.5F);

            // Render dual thick orange-gold Detainer Claw energy beams
            renderVolumetricBeam(consumer, matrix, rightClawPos, targetPos, 0.085F * pulse, 1.0F, 0.48F, 0.02F, 0.68F);
            renderVolumetricBeam(consumer, matrix, rightClawPos, targetPos, 0.036F * pulse, 1.0F, 0.95F, 0.62F, 0.98F);

            renderVolumetricBeam(consumer, matrix, leftClawPos, targetPos, 0.085F * pulse, 1.0F, 0.48F, 0.02F, 0.68F);
            renderVolumetricBeam(consumer, matrix, leftClawPos, targetPos, 0.036F * pulse, 1.0F, 0.95F, 0.62F, 0.98F);

            poseStack.popPose();
            drewAny = true;
        }

        if (drewAny) {
            bufferSource.endBatch(RenderType.lightning());
        }
    }

    private static void renderVolumetricBeam(VertexConsumer consumer, Matrix4f matrix,
                                             Vec3 start, Vec3 end, float radius,
                                             float r, float g, float b, float a) {
        Vec3 dir = end.subtract(start);
        double len = dir.length();
        if (len < 0.05) {
            return;
        }
        Vec3 forward = dir.scale(1.0 / len);
        Vec3 ref = Math.abs(forward.y) > 0.95 ? new Vec3(1.0, 0.0, 0.0) : new Vec3(0.0, 1.0, 0.0);
        Vec3 sideA = forward.cross(ref).normalize().scale(radius);
        Vec3 sideB = forward.cross(sideA).normalize().scale(radius);

        drawDoubleSidedQuad(consumer, matrix, start, end, sideA, r, g, b, a);
        drawDoubleSidedQuad(consumer, matrix, start, end, sideB, r, g, b, a);
    }

    private static void drawDoubleSidedQuad(VertexConsumer consumer, Matrix4f matrix,
                                            Vec3 start, Vec3 end, Vec3 offset,
                                            float r, float g, float b, float a) {
        float x1a = (float) (start.x + offset.x), y1a = (float) (start.y + offset.y), z1a = (float) (start.z + offset.z);
        float x1b = (float) (start.x - offset.x), y1b = (float) (start.y - offset.y), z1b = (float) (start.z - offset.z);
        float x2a = (float) (end.x + offset.x),   y2a = (float) (end.y + offset.y),   z2a = (float) (end.z + offset.z);
        float x2b = (float) (end.x - offset.x),   y2b = (float) (end.y - offset.y),   z2b = (float) (end.z - offset.z);

        consumer.vertex(matrix, x1a, y1a, z1a).color(r, g, b, a).endVertex();
        consumer.vertex(matrix, x1b, y1b, z1b).color(r, g, b, a).endVertex();
        consumer.vertex(matrix, x2b, y2b, z2b).color(r, g, b, a).endVertex();
        consumer.vertex(matrix, x2a, y2a, z2a).color(r, g, b, a).endVertex();

        consumer.vertex(matrix, x2a, y2a, z2a).color(r, g, b, a).endVertex();
        consumer.vertex(matrix, x2b, y2b, z2b).color(r, g, b, a).endVertex();
        consumer.vertex(matrix, x1b, y1b, z1b).color(r, g, b, a).endVertex();
        consumer.vertex(matrix, x1a, y1a, z1a).color(r, g, b, a).endVertex();
    }
}
