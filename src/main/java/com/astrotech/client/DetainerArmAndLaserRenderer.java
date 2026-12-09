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

    private static class ContinuousDualBeamState {
        Vec3 rightStart;
        Vec3 leftStart;
        Vec3 end;
        int ttlTicks;

        ContinuousDualBeamState(Vec3 rightStart, Vec3 leftStart, Vec3 end, int ttlTicks) {
            this.rightStart = rightStart;
            this.leftStart = leftStart;
            this.end = end;
            this.ttlTicks = ttlTicks;
        }
    }

    private static final Map<Integer, ContinuousDualBeamState> ACTIVE_PLAYER_BEAMS = new HashMap<>();

    public static void updateContinuousDualBeam(int shooterId, boolean active,
                                                double rsx, double rsy, double rsz,
                                                double lsx, double lsy, double lsz,
                                                double ex, double ey, double ez) {
        synchronized (ACTIVE_PLAYER_BEAMS) {
            if (!active) {
                ACTIVE_PLAYER_BEAMS.remove(shooterId);
            } else {
                ACTIVE_PLAYER_BEAMS.put(shooterId, new ContinuousDualBeamState(
                        new Vec3(rsx, rsy, rsz), new Vec3(lsx, lsy, lsz), new Vec3(ex, ey, ez), 4
                ));
            }
        }
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        synchronized (ACTIVE_PLAYER_BEAMS) {
            Iterator<Map.Entry<Integer, ContinuousDualBeamState>> it = ACTIVE_PLAYER_BEAMS.entrySet().iterator();
            while (it.hasNext()) {
                Map.Entry<Integer, ContinuousDualBeamState> entry = it.next();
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

        // 1) Render 2.0s Charging Sphere, Dual Continuous Firing Laser Beams (2 beams!), & Absorption Core
        for (Player player : mc.level.players()) {
            if (!player.isAlive() || player.isSpectator() || !AstroFlightHandler.isWearingSuit(player)) {
                continue;
            }
            boolean isLocal = (player == mc.player);
            renderPlayerDetainerEffects(consumer, matrix, player, partialTicks, elapsedSec, isLocal && isFirstPerson);
        }

        // 2) Render Remote Players' Dual Continuous Beams from synced state
        synchronized (ACTIVE_PLAYER_BEAMS) {
            for (Map.Entry<Integer, ContinuousDualBeamState> entry : ACTIVE_PLAYER_BEAMS.entrySet()) {
                if (entry.getKey() == mc.player.getId()) {
                    continue;
                }
                Entity shooter = mc.level.getEntity(entry.getKey());
                if (shooter == null || !shooter.isAlive()) continue;
                ContinuousDualBeamState b = entry.getValue();
                float pulse = 0.88F + 0.18F * (float) Math.sin(elapsedSec * 60.0);
                renderVolumetricDetainerBeam(consumer, matrix, b.rightStart, b.end, pulse);
                renderVolumetricDetainerBeam(consumer, matrix, b.leftStart, b.end, pulse);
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

        if (!aimMode) {
            return;
        }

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

        // In 1st-person view: render 2 converging laser beams (Left & Right mechanical arms) when firing!
        if (firstPersonLocal) {
            if (firing) {
                Vec3 eyeStart = new Vec3(px, py + player.getEyeHeight(), pz);
                Vec3 rightMuzzle = eyeStart.add(lookUp.scale(0.14)).add(lookRight.scale(0.36)).add(look.scale(0.55));
                Vec3 leftMuzzle  = eyeStart.add(lookUp.scale(0.14)).subtract(lookRight.scale(0.36)).add(look.scale(0.55));
                Vec3 rayEnd = eyeStart.add(look.scale(52.0));
                BlockHitResult blockHit = player.level().clip(new ClipContext(
                        eyeStart, rayEnd, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player
                ));
                Vec3 actualEnd = blockHit.getType() != HitResult.Type.MISS ? blockHit.getLocation() : rayEnd;

                boolean overcharged = AstroFlightHandler.getExtraEnergy(player) > 0.05F;
                float beamPulse = (overcharged ? 1.25F : 0.88F) + 0.18F * (float) Math.sin(elapsedSec * 62.0);
                renderVolumetricDetainerBeam(consumer, matrix, rightMuzzle, actualEnd, beamPulse);
                renderVolumetricDetainerBeam(consumer, matrix, leftMuzzle, actualEnd, beamPulse);
            }
            return;
        }

        // 3rd-person view (F5 & other players):
        // High gripper positions above the head/shoulders mounted on the enlarged backpack
        Vec3 highBase = new Vec3(px, py + (player.isCrouching() ? 1.96 : 2.22), pz);
        Vec3 rightClawCenter = highBase.add(look.scale(0.64)).add(lookRight.scale(0.56));
        Vec3 leftClawCenter  = highBase.add(look.scale(0.64)).subtract(lookRight.scale(0.56));

        // 1) Left-Click 2.0s Charging: Growing Spherical Laser Orb between the two mechanical claws
        if (charging && chargeTicks > 0) {
            float chargeProgress = Mth.clamp((chargeTicks + partialTicks) / (float) AstroFlightHandler.CLAW_CHARGE_REQUIRED_TICKS, 0.0F, 1.0F);
            Vec3 orbCenter = rightClawCenter.lerp(leftClawCenter, 0.5);

            float spherePulse = 1.0F + 0.12F * (float) Math.sin(elapsedSec * (18.0 + 30.0 * chargeProgress));
            float outerRadius = Mth.lerp(chargeProgress, 0.05F, 0.42F) * spherePulse;
            float innerRadius = outerRadius * 0.58F;

            renderGlowingEnergySphere(consumer, matrix, orbCenter, outerRadius, 1.0F, 0.44F, 0.02F, 0.80F);
            renderGlowingEnergySphere(consumer, matrix, orbCenter, innerRadius, 1.0F, 0.96F, 0.68F, 0.98F);
        }

        // 2) Continuous Firing: 2 Volumetric Laser Beams (one from Right claw, one from Left claw!)
        if (firing) {
            Vec3 eyeStart = new Vec3(px, py + player.getEyeHeight(), pz);
            Vec3 rayEnd = eyeStart.add(look.scale(52.0));
            BlockHitResult blockHit = player.level().clip(new ClipContext(
                    eyeStart, rayEnd, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player
            ));
            Vec3 actualEnd = blockHit.getType() != HitResult.Type.MISS ? blockHit.getLocation() : rayEnd;

            boolean overcharged = AstroFlightHandler.getExtraEnergy(player) > 0.05F;
                float beamPulse = (overcharged ? 1.25F : 0.88F) + 0.18F * (float) Math.sin(elapsedSec * 62.0);
            renderVolumetricDetainerBeam(consumer, matrix, rightClawCenter, actualEnd, beamPulse);
            renderVolumetricDetainerBeam(consumer, matrix, leftClawCenter, actualEnd, beamPulse);
            renderGlowingEnergySphere(consumer, matrix, rightClawCenter, 0.20F * beamPulse, 1.0F, 0.85F, 0.25F, 0.95F);
            renderGlowingEnergySphere(consumer, matrix, leftClawCenter, 0.20F * beamPulse, 1.0F, 0.85F, 0.25F, 0.95F);
        }

        // 3) Right-Click Energy Absorption core locked inside the square ("□") double-claw frame
        if (absorbing) {
            float bodyYaw = Mth.rotLerp(partialTicks, player.yBodyRotO, player.yBodyRot);
            float bodyYawRad = bodyYaw * Mth.DEG_TO_RAD;
            Vec3 bodyForward = new Vec3(-Mth.sin(bodyYawRad), 0.0, Mth.cos(bodyYawRad)).normalize();

            Vec3 lowBase = new Vec3(px, py + (player.isCrouching() ? 0.94 : 1.14), pz);
            Vec3 trapCenter = lowBase.add(bodyForward.scale(0.75));
            float corePulse = 0.92F + 0.14F * (float) Math.sin(elapsedSec * 28.0);
            renderGlowingEnergySphere(consumer, matrix, trapCenter, 0.24F * corePulse, 0.15F, 0.62F, 1.0F, 0.55F);
            renderGlowingEnergySphere(consumer, matrix, trapCenter, 0.13F * corePulse, 0.72F, 0.92F, 1.0F, 0.90F);
        }
    }

    private static void renderVolumetricDetainerBeam(VertexConsumer consumer, Matrix4f matrix,
                                                     Vec3 start, Vec3 end, float pulse) {
        renderThickBeam(consumer, matrix, start, end, 0.36F * pulse, 1.0F, 0.45F, 0.02F, 0.65F);
        renderThickBeam(consumer, matrix, start, end, 0.20F * pulse, 1.0F, 0.84F, 0.14F, 0.88F);
        renderThickBeam(consumer, matrix, start, end, 0.085F * pulse, 1.0F, 0.98F, 0.72F, 0.98F);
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
