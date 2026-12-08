package com.astrotech.client;

import com.astrotech.AstroTechMod;
import com.astrotech.event.AstroFlightHandler;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

@Mod.EventBusSubscriber(modid = AstroTechMod.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public class DetainerArmAndLaserRenderer {

    private static class ContinuousBeamState {
        Vec3 start;
        Vec3 end;
        int ttlTicks;

        ContinuousBeamState(Vec3 start, Vec3 end, int ttlTicks) {
            this.start = start;
            this.end = end;
            this.ttlTicks = ttlTicks;
        }
    }

    private static final Map<Integer, ContinuousBeamState> ACTIVE_PLAYER_BEAMS = new HashMap<>();

    public static void updateContinuousBeam(int shooterId, boolean active,
                                            double sx, double sy, double sz,
                                            double ex, double ey, double ez) {
        synchronized (ACTIVE_PLAYER_BEAMS) {
            if (!active) {
                ACTIVE_PLAYER_BEAMS.remove(shooterId);
            } else {
                ACTIVE_PLAYER_BEAMS.put(shooterId, new ContinuousBeamState(
                        new Vec3(sx, sy, sz), new Vec3(ex, ey, ez), 4
                ));
            }
        }
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        synchronized (ACTIVE_PLAYER_BEAMS) {
            Iterator<Map.Entry<Integer, ContinuousBeamState>> it = ACTIVE_PLAYER_BEAMS.entrySet().iterator();
            while (it.hasNext()) {
                Map.Entry<Integer, ContinuousBeamState> entry = it.next();
                entry.getValue().ttlTicks--;
                if (entry.getValue().ttlTicks <= 0) {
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

        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;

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

        // 1) Render Detainer Claw Jaws Laser Lines (3rd-person only, strictly between the 2 jaws of each claw!)
        //    and continuous fired laser beams
        for (Player player : mc.level.players()) {
            if (!player.isAlive() || player.isSpectator() || !AstroFlightHandler.isWearingSuit(player)) {
                continue;
            }
            boolean isLocal = (player == mc.player);
            renderPlayerDetainerEffects(consumer, matrix, player, partialTicks, elapsedSec, isLocal && isFirstPerson);
        }

        // 2) Render Remote Players' Continuous Beams from synced state
        synchronized (ACTIVE_PLAYER_BEAMS) {
            for (Map.Entry<Integer, ContinuousBeamState> entry : ACTIVE_PLAYER_BEAMS.entrySet()) {
                if (entry.getKey() == mc.player.getId()) {
                    continue;
                }
                Entity shooter = mc.level.getEntity(entry.getKey());
                if (shooter == null || !shooter.isAlive()) continue;
                ContinuousBeamState b = entry.getValue();
                float pulse = 0.88F + 0.18F * (float) Math.sin(elapsedSec * 60.0);
                renderVolumetricDetainerBeam(consumer, matrix, b.start, b.end, pulse);
            }
        }

        poseStack.popPose();
        bufferSource.endBatch(RenderType.lightning());
    }

    private static void renderPlayerDetainerEffects(VertexConsumer consumer, Matrix4f matrix,
                                                    Player player, float partialTicks,
                                                    double elapsedSec, boolean firstPersonLocal) {
        var data = player.getPersistentData();
        boolean aimMode = data.getBoolean("astrotech_claw_aim");
        boolean charging = aimMode && data.getBoolean("astrotech_claw_charging");
        int chargeTicks = data.getInt("astrotech_claw_charge_ticks");
        boolean firing = aimMode && data.getBoolean("astrotech_claw_firing");
        boolean absorbing = aimMode && data.getBoolean("astrotech_claw_absorbing");

        double px = Mth.lerp(partialTicks, player.xo, player.getX());
        double py = Mth.lerp(partialTicks, player.yo, player.getY());
        double pz = Mth.lerp(partialTicks, player.zo, player.getZ());

        Vec3 look = player.getViewVector(partialTicks).normalize();
        Vec3 worldUp = new Vec3(0.0, 1.0, 0.0);
        Vec3 lookRight = look.cross(worldUp);
        if (lookRight.lengthSqr() < 1.0E-4) {
            lookRight = new Vec3(1.0, 0.0, 0.0);
        } else {
            lookRight = lookRight.normalize();
        }
        Vec3 lookUp = lookRight.cross(look).normalize();

        // In 1st-person view: DO NOT draw any claw overlays, H-bars, or floating screen symbols!
        // Only render the fired laser beam shooting out from below the crosshair when firing.
        if (firstPersonLocal) {
            if (firing) {
                Vec3 eyeStart = new Vec3(px, py + player.getEyeHeight(), pz);
                Vec3 muzzleStart = eyeStart.subtract(lookUp.scale(0.26)).add(look.scale(0.55));
                Vec3 rayEnd = eyeStart.add(look.scale(52.0));
                BlockHitResult blockHit = player.level().clip(new ClipContext(
                        eyeStart, rayEnd, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player
                ));
                Vec3 actualEnd = blockHit.getType() != HitResult.Type.MISS ? blockHit.getLocation() : rayEnd;

                float beamPulse = 0.88F + 0.18F * (float) Math.sin(elapsedSec * 62.0);
                renderVolumetricDetainerBeam(consumer, matrix, muzzleStart, actualEnd, beamPulse);
            }
            return;
        }

        // 3rd-person view (F5 & other players): render laser lines strictly between the 2 jaws of each mechanical arm!
        float bodyYaw = Mth.rotLerp(partialTicks, player.yBodyRotO, player.yBodyRot);
        float bodyYawRad = bodyYaw * Mth.DEG_TO_RAD;
        Vec3 bodyForward = new Vec3(-Mth.sin(bodyYawRad), 0.0, Mth.cos(bodyYawRad)).normalize();
        Vec3 bodyRight = new Vec3(-bodyForward.z, 0.0, bodyForward.x);

        Vec3 rightClawCenter;
        Vec3 leftClawCenter;
        Vec3 rightTopDome, rightBotDome;
        Vec3 leftTopDome, leftBotDome;

        if (!aimMode) {
            // R OFF: Claws stowed up behind the backpack/shoulders, stationary
            Vec3 backHigh = new Vec3(px, py + (player.isCrouching() ? 1.58 : 1.82), pz);
            rightClawCenter = backHigh.subtract(bodyForward.scale(0.32)).add(bodyRight.scale(0.46));
            leftClawCenter  = backHigh.subtract(bodyForward.scale(0.32)).subtract(bodyRight.scale(0.46));

            rightTopDome = rightClawCenter.add(0.0, 0.25, 0.0);
            rightBotDome = rightClawCenter.subtract(0.0, 0.25, 0.0);
            leftTopDome  = leftClawCenter.add(0.0, 0.25, 0.0);
            leftBotDome  = leftClawCenter.subtract(0.0, 0.25, 0.0);
        } else if (absorbing) {
            // R ON + Right-Click Hold:
            // Two C-shaped ("ㄷ") claws spaced apart and turned 90 deg sideways ("⊏" + "⊐") to form an open Square ("□")!
            Vec3 base = new Vec3(px, py + (player.isCrouching() ? 1.32 : 1.56), pz);
            double fwdDist = 0.92;
            double sideSpread = 0.42;
            double jawHalfGap = 0.28;

            rightClawCenter = base.add(look.scale(fwdDist)).add(lookRight.scale(sideSpread));
            leftClawCenter  = base.add(look.scale(fwdDist)).subtract(lookRight.scale(sideSpread));

            // Inner vertical laser lines along the left & right edges of the square trap
            double innerEdgeX = 0.14;
            rightTopDome = base.add(look.scale(fwdDist)).add(lookRight.scale(innerEdgeX)).add(lookUp.scale(jawHalfGap));
            rightBotDome = base.add(look.scale(fwdDist)).add(lookRight.scale(innerEdgeX)).subtract(lookUp.scale(jawHalfGap));
            leftTopDome  = base.add(look.scale(fwdDist)).subtract(lookRight.scale(innerEdgeX)).add(lookUp.scale(jawHalfGap));
            leftBotDome  = base.add(look.scale(fwdDist)).subtract(lookRight.scale(innerEdgeX)).subtract(lookUp.scale(jawHalfGap));
        } else {
            // R ON (Aim Switch Active / 2.0s Charging / Continuous Firing):
            // Rising high from the backpack over the shoulders and tracking look direction
            Vec3 base = new Vec3(px, py + (player.isCrouching() ? 1.52 : 1.78), pz);
            double fwdDist = 0.88;
            double sideSpread = 0.50;

            float chargeRatio = charging
                    ? Mth.clamp((chargeTicks + partialTicks) / (float) AstroFlightHandler.CLAW_CHARGE_REQUIRED_TICKS, 0.0F, 1.0F)
                    : (firing ? 1.0F : 0.0F);
            double jawHalfGap = 0.26 + 0.08 * chargeRatio;

            rightClawCenter = base.add(look.scale(fwdDist)).add(lookRight.scale(sideSpread));
            leftClawCenter  = base.add(look.scale(fwdDist)).subtract(lookRight.scale(sideSpread));

            double spinSpeed = firing ? 13.5 : (charging ? (3.5 + 24.0 * chargeRatio) : 1.15);
            double spinAngle = elapsedSec * spinSpeed;

            Vec3 rOffset = lookUp.scale(Math.cos(spinAngle) * jawHalfGap).add(lookRight.scale(Math.sin(spinAngle) * jawHalfGap));
            Vec3 lOffset = lookUp.scale(Math.cos(-spinAngle) * jawHalfGap).add(lookRight.scale(Math.sin(-spinAngle) * jawHalfGap));

            rightTopDome = rightClawCenter.add(rOffset);
            rightBotDome = rightClawCenter.subtract(rOffset);
            leftTopDome  = leftClawCenter.add(lOffset);
            leftBotDome  = leftClawCenter.subtract(lOffset);
        }

        // 1) Laser line strictly between the 2 jaws (top emitter <-> bottom emitter) of each mechanical arm!
        float pulse = 0.85F + 0.15F * (float) Math.sin(elapsedSec * 24.0);
        float lineAlpha = aimMode ? 0.92F * pulse : 0.65F * pulse;

        renderThinLaserLine(consumer, matrix, rightTopDome, rightBotDome, 0.022F, 1.0F, 0.50F, 0.04F, lineAlpha);
        renderThinLaserLine(consumer, matrix, rightTopDome, rightBotDome, 0.009F, 1.0F, 0.94F, 0.62F, lineAlpha);

        renderThinLaserLine(consumer, matrix, leftTopDome, leftBotDome, 0.022F, 1.0F, 0.50F, 0.04F, lineAlpha);
        renderThinLaserLine(consumer, matrix, leftTopDome, leftBotDome, 0.009F, 1.0F, 0.94F, 0.62F, lineAlpha);

        // 2) Left-Click 2.0s Charging: Growing Spherical Laser Orb ("동그란 레이저") between the claws!
        if (charging && chargeTicks > 0) {
            float chargeProgress = Mth.clamp((chargeTicks + partialTicks) / (float) AstroFlightHandler.CLAW_CHARGE_REQUIRED_TICKS, 0.0F, 1.0F);
            Vec3 orbCenter = rightClawCenter.lerp(leftClawCenter, 0.5);

            float spherePulse = 1.0F + 0.12F * (float) Math.sin(elapsedSec * (18.0 + 30.0 * chargeProgress));
            float outerRadius = Mth.lerp(chargeProgress, 0.05F, 0.42F) * spherePulse;
            float innerRadius = outerRadius * 0.58F;

            renderGlowingEnergySphere(consumer, matrix, orbCenter, outerRadius, 1.0F, 0.44F, 0.02F, 0.80F);
            renderGlowingEnergySphere(consumer, matrix, orbCenter, innerRadius, 1.0F, 0.96F, 0.68F, 0.98F);
        }

        // 3) Continuous Firing Laser Beam (3rd-person view)
        if (firing) {
            Vec3 focalOrigin = rightClawCenter.lerp(leftClawCenter, 0.5);
            Vec3 eyeStart = new Vec3(px, py + player.getEyeHeight(), pz);
            Vec3 rayEnd = eyeStart.add(look.scale(52.0));
            BlockHitResult blockHit = player.level().clip(new ClipContext(
                    eyeStart, rayEnd, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player
            ));
            Vec3 actualEnd = blockHit.getType() != HitResult.Type.MISS ? blockHit.getLocation() : rayEnd;

            float beamPulse = 0.88F + 0.18F * (float) Math.sin(elapsedSec * 62.0);
            renderVolumetricDetainerBeam(consumer, matrix, rightClawCenter, focalOrigin.add(look.scale(0.30)), beamPulse * 0.50F);
            renderVolumetricDetainerBeam(consumer, matrix, leftClawCenter, focalOrigin.add(look.scale(0.30)), beamPulse * 0.50F);
            renderVolumetricDetainerBeam(consumer, matrix, focalOrigin, actualEnd, beamPulse);
            renderGlowingEnergySphere(consumer, matrix, focalOrigin, 0.28F * beamPulse, 1.0F, 0.85F, 0.25F, 0.95F);
        }

        // 4) Right-Click Energy Absorption inside the square ("□") double-claw frame
        if (absorbing) {
            Vec3 trapCenter = rightClawCenter.lerp(leftClawCenter, 0.5);
            float corePulse = 0.92F + 0.14F * (float) Math.sin(elapsedSec * 28.0);
            renderGlowingEnergySphere(consumer, matrix, trapCenter, 0.26F * corePulse, 0.15F, 0.62F, 1.0F, 0.58F);
            renderGlowingEnergySphere(consumer, matrix, trapCenter, 0.14F * corePulse, 0.72F, 0.92F, 1.0F, 0.92F);
        }
    }

    private static void renderVolumetricDetainerBeam(VertexConsumer consumer, Matrix4f matrix,
                                                     Vec3 start, Vec3 end, float pulse) {
        renderThickBeam(consumer, matrix, start, end, 0.44F * pulse, 1.0F, 0.45F, 0.02F, 0.65F);
        renderThickBeam(consumer, matrix, start, end, 0.24F * pulse, 1.0F, 0.84F, 0.14F, 0.88F);
        renderThickBeam(consumer, matrix, start, end, 0.10F * pulse, 1.0F, 0.98F, 0.72F, 0.98F);
    }

    private static void renderGlowingEnergySphere(VertexConsumer consumer, Matrix4f matrix,
                                                  Vec3 center, float radius,
                                                  float r, float g, float b, float a) {
        if (radius <= 0.005F || a <= 0.01F) return;

        int latBands = 10;
        int lonSegs = 16;

        for (int lat = 0; lat < latBands; lat++) {
            double theta0 = (lat / (double) latBands) * Math.PI;
            double theta1 = ((lat + 1) / (double) latBands) * Math.PI;

            float y0 = (float) Math.cos(theta0) * radius;
            float y1 = (float) Math.cos(theta1) * radius;
            float r0 = (float) Math.sin(theta0) * radius;
            float r1 = (float) Math.sin(theta1) * radius;

            for (int lon = 0; lon < lonSegs; lon++) {
                double phi0 = (lon / (double) lonSegs) * Math.PI * 2.0;
                double phi1 = ((lon + 1) / (double) lonSegs) * Math.PI * 2.0;

                float x00 = (float) (center.x + Math.cos(phi0) * r0);
                float z00 = (float) (center.z + Math.sin(phi0) * r0);
                float x01 = (float) (center.x + Math.cos(phi1) * r0);
                float z01 = (float) (center.z + Math.sin(phi1) * r0);

                float x11 = (float) (center.x + Math.cos(phi1) * r1);
                float z11 = (float) (center.z + Math.sin(phi1) * r1);
                float x10 = (float) (center.x + Math.cos(phi0) * r1);
                float z10 = (float) (center.z + Math.sin(phi0) * r1);

                float cy0 = (float) (center.y + y0);
                float cy1 = (float) (center.y + y1);

                consumer.vertex(matrix, x00, cy0, z00).color(r, g, b, a).endVertex();
                consumer.vertex(matrix, x10, cy1, z10).color(r, g, b, a).endVertex();
                consumer.vertex(matrix, x11, cy1, z11).color(r, g, b, a).endVertex();
                consumer.vertex(matrix, x01, cy0, z01).color(r, g, b, a).endVertex();

                consumer.vertex(matrix, x01, cy0, z01).color(r, g, b, a).endVertex();
                consumer.vertex(matrix, x11, cy1, z11).color(r, g, b, a).endVertex();
                consumer.vertex(matrix, x10, cy1, z10).color(r, g, b, a).endVertex();
                consumer.vertex(matrix, x00, cy0, z00).color(r, g, b, a).endVertex();
            }
        }
    }

    private static void renderThinLaserLine(VertexConsumer consumer, Matrix4f matrix,
                                            Vec3 start, Vec3 end,
                                            float halfWidth, float r, float g, float b, float a) {
        Vec3 diff = end.subtract(start);
        if (diff.lengthSqr() < 1.0E-5) return;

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

    private static void renderThickBeam(VertexConsumer consumer, Matrix4f matrix,
                                        Vec3 start, Vec3 end,
                                        float radius, float r, float g, float b, float a) {
        Vec3 diff = end.subtract(start);
        if (diff.lengthSqr() < 1.0E-4) return;

        Vec3 dir = diff.normalize();
        Vec3 ref = Math.abs(dir.y) > 0.92 ? new Vec3(1.0, 0.0, 0.0) : new Vec3(0.0, 1.0, 0.0);
        Vec3 u = dir.cross(ref).normalize();
        Vec3 v = dir.cross(u).normalize();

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
}
