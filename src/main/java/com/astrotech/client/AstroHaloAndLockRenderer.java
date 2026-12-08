package com.astrotech.client;

import com.astrotech.AstroTechMod;
import com.astrotech.event.AstroFlightHandler;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;

@Mod.EventBusSubscriber(modid = AstroTechMod.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public class AstroHaloAndLockRenderer {

    @SubscribeEvent
    public static void onRenderLevelStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
            return;
        }

        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            return;
        }

        float partialTicks = event.getPartialTick();
        Vec3 camPos = event.getCamera().getPosition();
        PoseStack poseStack = event.getPoseStack();
        MultiBufferSource.BufferSource bufferSource = mc.renderBuffers().bufferSource();

        poseStack.pushPose();
        poseStack.translate(-camPos.x, -camPos.y, -camPos.z);
        Matrix4f matrix = poseStack.last().pose();
        VertexConsumer consumer = bufferSource.getBuffer(RenderType.lightning());

        double elapsedSec = System.nanoTime() / 1_000_000_000.0;
        boolean isFirstPerson = mc.options.getCameraType().isFirstPerson();

        // 1) Render 3-Stripe Astro Halo above all players wearing the Astro Chestplate
        for (Player player : mc.level.players()) {
            if (!player.isAlive() || player.isSpectator() || !AstroFlightHandler.isWearingSuit(player)) {
                continue;
            }
            if (player == mc.player && isFirstPerson) {
                continue;
            }
            renderThreeStripeAstroHalo(consumer, matrix, player, partialTicks, elapsedSec);
        }

        // 2) Render 3D Target Lock-On Reticle around the locked-on entity (activated via Alt)
        LivingEntity lockedTarget = ClientEvents.ForgeBusEvents.getLockedTargetEntity();
        if (lockedTarget != null && lockedTarget.isAlive()) {
            renderTargetLockOnReticle(consumer, matrix, camPos, lockedTarget, partialTicks, elapsedSec);
        }

        poseStack.popPose();
        bufferSource.endBatch(RenderType.lightning());
    }

    /**
     * Renders the signature 3-stripe / 3-ring rotating orange energy halo above the wearer's head.
     */
    private static void renderThreeStripeAstroHalo(VertexConsumer consumer, Matrix4f matrix,
                                                   Player player, float partialTicks, double elapsedSec) {
        boolean accelMode = player.getPersistentData().getBoolean("astrotech_boost");
        boolean overheated = AstroFlightHandler.isCoreOverheated(player);
        float energyRatio = AstroFlightHandler.getCoreEnergy(player) / AstroFlightHandler.CORE_MAX_ENERGY;

        Vec3 haloCenter = AstroFlightHandler.getExactHeadHaloCenter(player, partialTicks);
        float headYaw = Mth.rotLerp(partialTicks, player.yHeadRotO, player.yHeadRot);
        float headYawRad = headYaw * Mth.DEG_TO_RAD;

        // Forward and right axes aligned with head yaw, tilted back by 14 degrees like an Astro halo
        Vec3 forward = new Vec3(-Mth.sin(headYawRad), 0.0, Mth.cos(headYawRad)).normalize();
        Vec3 right = new Vec3(-forward.z, 0.0, forward.x);
        float tiltRad = 14.0F * Mth.DEG_TO_RAD;
        Vec3 haloNormal = new Vec3(0.0, Math.cos(tiltRad), 0.0).subtract(forward.scale(Math.sin(tiltRad))).normalize();
        Vec3 planeU = right;
        Vec3 planeV = haloNormal.cross(planeU).normalize();

        float alphaBase;
        float rOuter, gOuter, bOuter;
        float rMid, gMid, bMid;
        float rInner, gInner, bInner;

        if (overheated) {
            float pulse = 0.25F + 0.15F * (float) Math.sin(elapsedSec * 14.0);
            alphaBase = pulse;
            rOuter = 0.85F; gOuter = 0.12F; bOuter = 0.08F;
            rMid = 0.70F;   gMid = 0.10F;   bMid = 0.06F;
            rInner = 0.95F; gInner = 0.25F; bInner = 0.15F;
        } else {
            alphaBase = (accelMode ? 0.92F : 0.78F) * (0.55F + 0.45F * energyRatio);
            rOuter = 1.0F; gOuter = 0.44F; bOuter = 0.02F;
            rMid = 1.0F;   gMid = 0.65F;   bMid = 0.08F;
            rInner = 1.0F; gInner = 0.92F; bInner = 0.55F;
        }

        float scaleBoost = accelMode ? 1.12F : 1.0F;
        float speedMult = overheated ? 0.35F : (accelMode ? 2.4F : 1.0F);

        // Stripe 1 (Outer wide segmented orange energy ring, 3-arc Astro pattern)
        Vec3 pos1 = haloCenter;
        float rot1 = (float) (elapsedSec * 1.45 * speedMult);
        renderSegmentedRing3D(consumer, matrix, pos1, haloNormal, planeU, planeV,
                0.56F * scaleBoost, 0.052F, 0.022F, rot1, 3, 0.78F,
                rOuter, gOuter, bOuter, alphaBase * 0.86F);

        // Stripe 2 (Middle counter-rotating fiery orange-gold ring, 3-arc pattern)
        Vec3 pos2 = haloCenter.add(haloNormal.scale(0.055));
        float rot2 = (float) (-elapsedSec * 2.15 * speedMult);
        renderSegmentedRing3D(consumer, matrix, pos2, haloNormal, planeU, planeV,
                0.43F * scaleBoost, 0.044F, 0.020F, rot2, 3, 0.84F,
                rMid, gMid, bMid, alphaBase * 0.94F);

        // Stripe 3 (Inner top continuous bright gold-white core stripe)
        Vec3 pos3 = haloCenter.add(haloNormal.scale(0.110));
        float rot3 = (float) (elapsedSec * 3.10 * speedMult);
        renderSegmentedRing3D(consumer, matrix, pos3, haloNormal, planeU, planeV,
                0.30F * scaleBoost, 0.036F, 0.018F, rot3, 1, 1.0F,
                rInner, gInner, bInner, alphaBase);
    }

    /**
     * Renders a crisp 3D Astro Target Lock-On Reticle around the locked entity:
     * - Camera-facing rotating diamond reticle with 4 corner lock-on brackets
     * - Horizontal tactical ring encircling the target's torso
     */
    private static void renderTargetLockOnReticle(VertexConsumer consumer, Matrix4f matrix, Vec3 camPos,
                                                  LivingEntity target, float partialTicks, double elapsedSec) {
        double tx = Mth.lerp(partialTicks, target.xo, target.getX());
        double ty = Mth.lerp(partialTicks, target.yo, target.getY());
        double tz = Mth.lerp(partialTicks, target.zo, target.getZ());
        float height = target.getBbHeight();
        float width = target.getBbWidth();

        Vec3 targetCenter = new Vec3(tx, ty + height * 0.52, tz);

        int lockAge = ClientEvents.ForgeBusEvents.getLockOnAgeTicks();
        float snapProgress = Mth.clamp((lockAge + partialTicks) / 7.0F, 0.0F, 1.0F);
        float snapScale = Mth.lerp(1.0F - (1.0F - snapProgress) * (1.0F - snapProgress), 1.65F, 1.0F);

        float baseRadius = Math.max(0.68F, Math.max(width * 0.85F, height * 0.42F)) * snapScale;

        // Camera-facing billboard basis
        Vec3 toCam = camPos.subtract(targetCenter);
        if (toCam.lengthSqr() < 1.0E-4) {
            toCam = new Vec3(0.0, 0.0, 1.0);
        } else {
            toCam = toCam.normalize();
        }
        Vec3 upRef = Math.abs(toCam.y) > 0.94 ? new Vec3(1.0, 0.0, 0.0) : new Vec3(0.0, 1.0, 0.0);
        Vec3 billU = upRef.cross(toCam).normalize();
        Vec3 billV = toCam.cross(billU).normalize();

        float pulse = 0.85F + 0.15F * (float) Math.sin(elapsedSec * 10.0);

        // 1) 4-corner rotating orange lock-on brackets facing the player
        float bracketRot = (float) (elapsedSec * 1.6);
        renderSegmentedRing3D(consumer, matrix, targetCenter, toCam, billU, billV,
                baseRadius, 0.065F, 0.025F, bracketRot, 4, 0.48F,
                1.0F, 0.42F, 0.02F, 0.95F * pulse);

        // 2) Inner crisp gold-white diamond targeting ring
        float innerRot = (float) (-elapsedSec * 2.4);
        renderSegmentedRing3D(consumer, matrix, targetCenter, toCam, billU, billV,
                baseRadius * 0.68F, 0.042F, 0.020F, innerRot, 4, 0.65F,
                1.0F, 0.92F, 0.55F, 0.95F);

        // 3) Horizontal tactical ring around the target's torso so position is clear from any angle
        Vec3 worldUp = new Vec3(0.0, 1.0, 0.0);
        Vec3 worldX = new Vec3(1.0, 0.0, 0.0);
        Vec3 worldZ = new Vec3(0.0, 0.0, 1.0);
        float horizRad = Math.max(0.65F, width * 0.88F) * snapScale;
        renderSegmentedRing3D(consumer, matrix, targetCenter, worldUp, worldX, worldZ,
                horizRad, 0.055F, 0.035F, (float) (elapsedSec * 2.2), 3, 0.72F,
                1.0F, 0.52F, 0.05F, 0.78F * pulse);
    }

    private static void renderSegmentedRing3D(VertexConsumer consumer, Matrix4f matrix,
                                            Vec3 center, Vec3 normal, Vec3 u, Vec3 v,
                                            float radius, float radialWidth, float axialDepth,
                                            float startAngle, int arcCount, float fillFraction,
                                            float r, float g, float b, float a) {
        if (radius < 0.02F || a <= 0.01F) return;

        int totalSegments = 36;
        float rOuter = radius + radialWidth * 0.5F;
        float rInner = Math.max(0.02F, radius - radialWidth * 0.5F);
        Vec3 halfAxial = normal.scale(axialDepth * 0.5F);

        double arcSpan = (Math.PI * 2.0) / Math.max(1, arcCount);

        for (int i = 0; i < totalSegments; i++) {
            double midFrac = ((i + 0.5) / (double) totalSegments) * Math.PI * 2.0;
            if (fillFraction < 0.999F) {
                double localPhase = (midFrac % arcSpan) / arcSpan;
                if (localPhase > fillFraction) {
                    continue;
                }
            }

            double a0 = startAngle + (i / (double) totalSegments) * Math.PI * 2.0;
            double a1 = startAngle + ((i + 1) / (double) totalSegments) * Math.PI * 2.0;

            float cos0 = (float) Math.cos(a0), sin0 = (float) Math.sin(a0);
            float cos1 = (float) Math.cos(a1), sin1 = (float) Math.sin(a1);

            Vec3 dir0 = u.scale(cos0).add(v.scale(sin0));
            Vec3 dir1 = u.scale(cos1).add(v.scale(sin1));

            Vec3 pOut0 = center.add(dir0.scale(rOuter));
            Vec3 pIn0 = center.add(dir0.scale(rInner));
            Vec3 pIn1 = center.add(dir1.scale(rInner));
            Vec3 pOut1 = center.add(dir1.scale(rOuter));

            // Double-sided radial face
            consumer.vertex(matrix, (float) pOut0.x, (float) pOut0.y, (float) pOut0.z).color(r, g, b, a).endVertex();
            consumer.vertex(matrix, (float) pIn0.x, (float) pIn0.y, (float) pIn0.z).color(r, g, b, a).endVertex();
            consumer.vertex(matrix, (float) pIn1.x, (float) pIn1.y, (float) pIn1.z).color(r, g, b, a).endVertex();
            consumer.vertex(matrix, (float) pOut1.x, (float) pOut1.y, (float) pOut1.z).color(r, g, b, a).endVertex();

            consumer.vertex(matrix, (float) pOut1.x, (float) pOut1.y, (float) pOut1.z).color(r, g, b, a).endVertex();
            consumer.vertex(matrix, (float) pIn1.x, (float) pIn1.y, (float) pIn1.z).color(r, g, b, a).endVertex();
            consumer.vertex(matrix, (float) pIn0.x, (float) pIn0.y, (float) pIn0.z).color(r, g, b, a).endVertex();
            consumer.vertex(matrix, (float) pOut0.x, (float) pOut0.y, (float) pOut0.z).color(r, g, b, a).endVertex();

            // Double-sided outer rim thickness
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
}
