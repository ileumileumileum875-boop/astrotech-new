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
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

@Mod.EventBusSubscriber(modid = AstroTechMod.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public class DetainerArmAndLaserRenderer {

    private static class FiredBeamInstance {
        final Vec3 start;
        final Vec3 end;
        final int maxAge;
        int age = 0;

        FiredBeamInstance(Vec3 start, Vec3 end, int maxAge) {
            this.start = start;
            this.end = end;
            this.maxAge = Math.max(6, maxAge);
        }
    }

    private static final List<FiredBeamInstance> FIRED_BEAMS = new ArrayList<>();

    public static void spawnFiredBeam(double sx, double sy, double sz, double ex, double ey, double ez, int durationTicks) {
        synchronized (FIRED_BEAMS) {
            FIRED_BEAMS.add(new FiredBeamInstance(new Vec3(sx, sy, sz), new Vec3(ex, ey, ez), durationTicks));
        }
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        synchronized (FIRED_BEAMS) {
            Iterator<FiredBeamInstance> it = FIRED_BEAMS.iterator();
            while (it.hasNext()) {
                FiredBeamInstance b = it.next();
                b.age++;
                if (b.age > b.maxAge) {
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

        // 1) Render Detainer Claw Laser Lines, Growing Charge Sphere, Absorption Shield & 1st-Person Claws
        for (Player player : mc.level.players()) {
            if (!player.isAlive() || player.isSpectator() || !AstroFlightHandler.isWearingSuit(player)) {
                continue;
            }
            boolean isLocal = (player == mc.player);
            renderPlayerDetainerEffects(consumer, matrix, player, partialTicks, elapsedSec, isLocal && isFirstPerson);
        }

        // 2) Render Fired Charged Detainer Plasma Beams
        List<FiredBeamInstance> beamSnapshot;
        synchronized (FIRED_BEAMS) {
            beamSnapshot = new ArrayList<>(FIRED_BEAMS);
        }
        for (FiredBeamInstance beam : beamSnapshot) {
            float progress = Mth.clamp((beam.age + partialTicks) / (float) beam.maxAge, 0.0F, 1.0F);
            float fade = (1.0F - progress) * (1.0F - progress * 0.2F);
            float pulse = 0.90F + 0.18F * (float) Math.sin(elapsedSec * 52.0);

            renderThickBeam(consumer, matrix, beam.start, beam.end,
                    0.56F * fade * pulse, 1.0F, 0.45F, 0.02F, 0.68F * fade);
            renderThickBeam(consumer, matrix, beam.start, beam.end,
                    0.32F * fade * pulse, 1.0F, 0.82F, 0.14F, 0.88F * fade);
            renderThickBeam(consumer, matrix, beam.start, beam.end,
                    0.14F * fade * pulse, 1.0F, 0.98F, 0.72F, 0.98F * fade);
        }

        poseStack.popPose();
        bufferSource.endBatch(RenderType.lightning());
    }

    private static void renderPlayerDetainerEffects(VertexConsumer consumer, Matrix4f matrix,
                                                    Player player, float partialTicks,
                                                    double elapsedSec, boolean firstPersonLocal) {
        var data = player.getPersistentData();
        boolean aimMode = data.getBoolean("astrotech_claw_aim");
        boolean charging = data.getBoolean("astrotech_claw_charging");
        int chargeTicks = data.getInt("astrotech_claw_charge_ticks");
        boolean absorbing = data.getBoolean("astrotech_claw_absorbing");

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

        float bodyYaw = Mth.rotLerp(partialTicks, player.yBodyRotO, player.yBodyRot);
        float bodyYawRad = bodyYaw * Mth.DEG_TO_RAD;
        Vec3 bodyForward = new Vec3(-Mth.sin(bodyYawRad), 0.0, Mth.cos(bodyYawRad)).normalize();
        Vec3 bodyRight = new Vec3(-bodyForward.z, 0.0, bodyForward.x);

        Vec3 rightClawCenter;
        Vec3 leftClawCenter;
        Vec3 rightTopDome, rightBotDome;
        Vec3 leftTopDome, leftBotDome;

        if (absorbing) {
            // Deployed directly IN FRONT of the player with claws spread wide!
            Vec3 base = firstPersonLocal
                    ? new Vec3(px, py + player.getEyeHeight() - 0.14, pz)
                    : new Vec3(px, py + (player.isCrouching() ? 1.05 : 1.28), pz);
            double fwdDist = firstPersonLocal ? 1.25 : 1.20;
            double sideSpread = firstPersonLocal ? 0.44 : 0.46;
            double jawHalfGap = 0.46; // Wide open claws

            rightClawCenter = base.add(look.scale(fwdDist)).add(lookRight.scale(sideSpread));
            leftClawCenter  = base.add(look.scale(fwdDist)).subtract(lookRight.scale(sideSpread));

            rightTopDome = rightClawCenter.add(lookUp.scale(jawHalfGap));
            rightBotDome = rightClawCenter.subtract(lookUp.scale(jawHalfGap));
            leftTopDome  = leftClawCenter.add(lookUp.scale(jawHalfGap));
            leftBotDome  = leftClawCenter.subtract(lookUp.scale(jawHalfGap));
        } else if (charging || aimMode) {
            // Deployed forward flanking the player, following look pitch!
            Vec3 base = firstPersonLocal
                    ? new Vec3(px, py + player.getEyeHeight() - 0.18, pz)
                    : new Vec3(px, py + (player.isCrouching() ? 1.02 : 1.25), pz);
            double fwdDist = firstPersonLocal ? 1.22 : 1.15;
            double sideSpread = firstPersonLocal ? 0.56 : 0.68;

            float chargeRatio = charging ? Mth.clamp((chargeTicks + partialTicks) / 70.0F, 0.0F, 1.0F) : 0.0F;
            double jawHalfGap = 0.28 + 0.12 * chargeRatio;

            rightClawCenter = base.add(look.scale(fwdDist)).add(lookRight.scale(sideSpread));
            leftClawCenter  = base.add(look.scale(fwdDist)).subtract(lookRight.scale(sideSpread));

            // Rotate upper & lower emitter domes around the forward axis when charging!
            double spinAngle = charging ? (elapsedSec * (4.0 + 22.0 * chargeRatio)) : 0.0;
            Vec3 rOffset = lookUp.scale(Math.cos(spinAngle) * jawHalfGap).add(lookRight.scale(Math.sin(spinAngle) * jawHalfGap));
            Vec3 lOffset = lookUp.scale(Math.cos(-spinAngle) * jawHalfGap).add(lookRight.scale(Math.sin(-spinAngle) * jawHalfGap));

            rightTopDome = rightClawCenter.add(rOffset);
            rightBotDome = rightClawCenter.subtract(rOffset);
            leftTopDome  = leftClawCenter.add(lOffset);
            leftBotDome  = leftClawCenter.subtract(lOffset);
        } else {
            // Stowed / Idle beside upper shoulders
            if (firstPersonLocal) {
                return;
            }
            Vec3 shoulderBase = new Vec3(px, py + (player.isCrouching() ? 1.12 : 1.35), pz);
            rightClawCenter = shoulderBase.subtract(bodyForward.scale(0.18)).add(bodyRight.scale(0.66));
            leftClawCenter  = shoulderBase.subtract(bodyForward.scale(0.18)).subtract(bodyRight.scale(0.66));

            rightTopDome = rightClawCenter.add(0.0, 0.26, 0.0);
            rightBotDome = rightClawCenter.subtract(0.0, 0.26, 0.0);
            leftTopDome  = leftClawCenter.add(0.0, 0.26, 0.0);
            leftBotDome  = leftClawCenter.subtract(0.0, 0.26, 0.0);
        }

        // Render 1st-Person Mechanical Claw Struts & Emitter Discs when active in 1st person
        if (firstPersonLocal && (aimMode || charging || absorbing)) {
            renderFirstPersonClawSilhouette(consumer, matrix, look, lookRight, lookUp,
                    rightClawCenter, rightTopDome, rightBotDome,
                    leftClawCenter, leftTopDome, leftBotDome);
        }

        // 1) Laser lines visible between the mechanical arms and between each claw's jaws!
        float pulse = 0.85F + 0.15F * (float) Math.sin(elapsedSec * 22.0);
        float lineAlpha = (charging || absorbing || aimMode) ? 0.90F * pulse : 0.58F * pulse;

        // Vertical laser lines inside each claw (top emitter <-> bottom emitter)
        renderThinLaserLine(consumer, matrix, rightTopDome, rightBotDome, 0.022F, 1.0F, 0.52F, 0.05F, lineAlpha);
        renderThinLaserLine(consumer, matrix, rightTopDome, rightBotDome, 0.009F, 1.0F, 0.94F, 0.65F, lineAlpha);

        renderThinLaserLine(consumer, matrix, leftTopDome, leftBotDome, 0.022F, 1.0F, 0.52F, 0.05F, lineAlpha);
        renderThinLaserLine(consumer, matrix, leftTopDome, leftBotDome, 0.009F, 1.0F, 0.94F, 0.65F, lineAlpha);

        // Horizontal laser tether line bridging between the Right & Left mechanical arms!
        if (aimMode || charging || absorbing) {
            renderThinLaserLine(consumer, matrix, rightClawCenter, leftClawCenter, 0.024F, 1.0F, 0.48F, 0.04F, lineAlpha * 0.92F);
            renderThinLaserLine(consumer, matrix, rightClawCenter, leftClawCenter, 0.010F, 1.0F, 0.95F, 0.68F, lineAlpha);
        }

        // 2) Left-Click 3.5s Charging: Growing Spherical Laser Orb ("동그란 레이저") between the laser lines!
        if (charging && chargeTicks > 0) {
            float chargeProgress = Mth.clamp((chargeTicks + partialTicks) / 70.0F, 0.0F, 1.0F);
            Vec3 orbCenter = rightClawCenter.lerp(leftClawCenter, 0.5);

            // Cross-laced energy lines feeding from all 4 claw emitters into the growing center sphere
            renderThinLaserLine(consumer, matrix, rightTopDome, orbCenter, 0.018F, 1.0F, 0.62F, 0.08F, 0.85F);
            renderThinLaserLine(consumer, matrix, rightBotDome, orbCenter, 0.018F, 1.0F, 0.62F, 0.08F, 0.85F);
            renderThinLaserLine(consumer, matrix, leftTopDome, orbCenter, 0.018F, 1.0F, 0.62F, 0.08F, 0.85F);
            renderThinLaserLine(consumer, matrix, leftBotDome, orbCenter, 0.018F, 1.0F, 0.62F, 0.08F, 0.85F);

            // Sphere radius grows smoothly over 3.5 seconds from 0.05 to 0.48 blocks
            float spherePulse = 1.0F + 0.12F * (float) Math.sin(elapsedSec * (16.0 + 28.0 * chargeProgress));
            float outerRadius = Mth.lerp(chargeProgress, 0.05F, 0.46F) * spherePulse;
            float innerRadius = outerRadius * 0.58F;

            // Outer fiery orange plasma sphere
            renderGlowingEnergySphere(consumer, matrix, orbCenter, outerRadius,
                    1.0F, 0.44F, 0.02F, 0.78F);
            // Inner blazing white-yellow laser core sphere
            renderGlowingEnergySphere(consumer, matrix, orbCenter, innerRadius,
                    1.0F, 0.96F, 0.68F, 0.98F);
        }

        // 3) Right-Click Absorption: Energy Catch Web & Vortex between the front spread claws!
        if (absorbing) {
            Vec3 shieldCenter = rightClawCenter.lerp(leftClawCenter, 0.5);
            renderThinLaserLine(consumer, matrix, rightTopDome, leftTopDome, 0.020F, 0.25F, 0.72F, 1.0F, 0.82F);
            renderThinLaserLine(consumer, matrix, rightBotDome, leftBotDome, 0.020F, 0.25F, 0.72F, 1.0F, 0.82F);
            renderThinLaserLine(consumer, matrix, rightTopDome, leftBotDome, 0.018F, 1.0F, 0.55F, 0.08F, 0.78F);
            renderThinLaserLine(consumer, matrix, leftTopDome, rightBotDome, 0.018F, 1.0F, 0.55F, 0.08F, 0.78F);

            float shieldPulse = 0.92F + 0.10F * (float) Math.sin(elapsedSec * 18.0);
            renderGlowingEnergySphere(consumer, matrix, shieldCenter, 0.22F * shieldPulse,
                    0.18F, 0.68F, 1.0F, 0.55F);
        }
    }

    private static void renderFirstPersonClawSilhouette(VertexConsumer consumer, Matrix4f matrix,
                                                        Vec3 look, Vec3 right, Vec3 up,
                                                        Vec3 rCenter, Vec3 rTop, Vec3 rBot,
                                                        Vec3 lCenter, Vec3 lTop, Vec3 lBot) {
        Vec3 rBack = rCenter.subtract(look.scale(0.85)).add(right.scale(0.18)).subtract(up.scale(0.14));
        Vec3 lBack = lCenter.subtract(look.scale(0.85)).subtract(right.scale(0.18)).subtract(up.scale(0.14));

        // Hydraulic forearm booms
        renderThickBeam(consumer, matrix, rBack, rCenter, 0.055F, 0.24F, 0.27F, 0.34F, 0.92F);
        renderThickBeam(consumer, matrix, lBack, lCenter, 0.055F, 0.24F, 0.27F, 0.34F, 0.92F);

        // Claw jaw brackets
        renderThickBeam(consumer, matrix, rCenter, rTop, 0.042F, 0.30F, 0.34F, 0.42F, 0.92F);
        renderThickBeam(consumer, matrix, rCenter, rBot, 0.042F, 0.30F, 0.34F, 0.42F, 0.92F);
        renderThickBeam(consumer, matrix, lCenter, lTop, 0.042F, 0.30F, 0.34F, 0.42F, 0.92F);
        renderThickBeam(consumer, matrix, lCenter, lBot, 0.042F, 0.30F, 0.34F, 0.42F, 0.92F);

        // Glowing copper-orange emitter domes at tips
        renderGlowingEnergySphere(consumer, matrix, rTop, 0.055F, 1.0F, 0.48F, 0.08F, 0.95F);
        renderGlowingEnergySphere(consumer, matrix, rBot, 0.055F, 1.0F, 0.48F, 0.08F, 0.95F);
        renderGlowingEnergySphere(consumer, matrix, lTop, 0.055F, 1.0F, 0.48F, 0.08F, 0.95F);
        renderGlowingEnergySphere(consumer, matrix, lBot, 0.055F, 1.0F, 0.48F, 0.08F, 0.95F);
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
