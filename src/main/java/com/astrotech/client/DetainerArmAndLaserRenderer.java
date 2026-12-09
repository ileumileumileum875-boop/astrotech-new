package com.astrotech.client;

import com.astrotech.AstroTechMod;
import com.astrotech.event.AstroFlightHandler;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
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
import org.joml.Matrix3f;
import org.joml.Matrix4f;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

@Mod.EventBusSubscriber(modid = AstroTechMod.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public class DetainerArmAndLaserRenderer {

    private static final ResourceLocation SUIT_TEXTURE =
            new ResourceLocation(AstroTechMod.MODID, "textures/armor/astro_suit.png");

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

        double elapsedSec = System.nanoTime() / 1_000_000_000.0;
        boolean isFirstPerson = mc.options.getCameraType().isFirstPerson();

        // 0) 1st-Person Cockpit Edge Mechanical Claw Gripper Tips when R is ON or Right-Click Absorbing
        if (isFirstPerson && mc.player.isAlive() && !mc.player.isSpectator()
                && AstroFlightHandler.isWearingSuit(mc.player)) {
            var pData = mc.player.getPersistentData();
            boolean groggy = AstroFlightHandler.isCoreOverheated(mc.player);
            boolean aimMode = !groggy && pData.getBoolean("astrotech_claw_aim");
            if (aimMode) {
                boolean charging = pData.getBoolean("astrotech_claw_charging");
                int chargeTicks = pData.getInt("astrotech_claw_charge_ticks");
                boolean firing = pData.getBoolean("astrotech_claw_firing");
                boolean absorbing = pData.getBoolean("astrotech_claw_absorbing");

                poseStack.pushPose();
                poseStack.translate(-camPos.x, -camPos.y, -camPos.z);
                VertexConsumer solidConsumer = bufferSource.getBuffer(RenderType.entityCutoutNoCull(SUIT_TEXTURE));
                renderFirstPersonCockpitClawTips(solidConsumer, poseStack.last(), mc.player, partialTicks,
                        elapsedSec, charging, chargeTicks, firing, absorbing);
                poseStack.popPose();
                bufferSource.endBatch(RenderType.entityCutoutNoCull(SUIT_TEXTURE));
            }
        }

        poseStack.pushPose();
        poseStack.translate(-camPos.x, -camPos.y, -camPos.z);
        Matrix4f matrix = poseStack.last().pose();
        VertexConsumer consumer = bufferSource.getBuffer(RenderType.lightning());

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

    /**
     * Renders only the outer tips of the Left & Right Detainer mechanical claw grippers along the
     * far left and right edges of the 1st-person screen when R is ON or Right-Click Absorbing,
     * creating an immersive cockpit framing effect without obscuring the center crosshair.
     */
    private static void renderFirstPersonCockpitClawTips(VertexConsumer consumer, PoseStack.Pose pose,
                                                         Player player, float partialTicks,
                                                         double elapsedSec, boolean charging,
                                                         int chargeTicks, boolean firing, boolean absorbing) {
        double px = Mth.lerp(partialTicks, player.xo, player.getX());
        double py = Mth.lerp(partialTicks, player.yo, player.getY()) + player.getEyeHeight();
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

        // Subtle head-bob & motion sway so the cockpit claws feel physically mounted to the suit
        float swayX = (float) Math.sin(elapsedSec * 2.4) * 0.008F;
        float swayY = (float) Math.cos(elapsedSec * 2.0) * 0.008F;
        if (firing) {
            swayX += (float) Math.sin(elapsedSec * 58.0) * 0.006F;
            swayY += (float) Math.cos(elapsedSec * 64.0) * 0.006F;
        }

        float chargeRatio = charging
                ? Mth.clamp((chargeTicks + partialTicks) / (float) AstroFlightHandler.CLAW_CHARGE_REQUIRED_TICKS, 0.0F, 1.0F)
                : (firing ? 1.0F : 0.0F);

        int packedLight = LightTexture.FULL_BRIGHT;

        for (int sideSign : new int[]{-1, 1}) {
            // sideSign = -1 -> Left edge of screen (-lookRight), sideSign = +1 -> Right edge of screen (+lookRight)
            double edgeOut = absorbing ? 0.78 : 0.84;
            double fwdDist = absorbing ? 0.86 : 0.82;
            double yOff = absorbing ? -0.16 : -0.10;

            Vec3 wristPos = new Vec3(px, py, pz)
                    .add(look.scale(fwdDist))
                    .add(lookRight.scale(sideSign * edgeOut + swayX))
                    .add(lookUp.scale(yOff + swayY));

            Vec3 inwardDir = lookRight.scale(-sideSign);
            Vec3 armBackDir = look.scale(-0.78).add(lookRight.scale(sideSign * 0.55)).subtract(lookUp.scale(0.18)).normalize();

            // Hydraulic forearm boom entering from the lower-outer corner of the screen
            Vec3 boomTail = wristPos.add(armBackDir.scale(0.55));
            drawTexturedBox(consumer, pose, boomTail, wristPos, lookUp, inwardDir, 0.055F, 0.055F,
                    2.0F / 128.0F, 26.0F / 128.0F, 0.82F, packedLight);

            // Rotary wrist hub block at the outer screen edge
            Vec3 hubBack = wristPos.subtract(look.scale(0.06));
            Vec3 hubFront = wristPos.add(look.scale(0.07));
            drawTexturedBox(consumer, pose, hubBack, hubFront, lookUp, inwardDir, 0.075F, 0.075F,
                    30.0F / 128.0F, 26.0F / 128.0F, 0.90F, packedLight);

            if (absorbing) {
                // Right-Click Absorption: C-shaped ("ㄷ") gripper turned inward at the left/right screen edge
                // so its upper & lower emitter pads frame the outer edge of the square absorption field!
                double halfH = 0.24;
                double jawReach = 0.20;

                Vec3 topElbow = wristPos.add(lookUp.scale(halfH));
                Vec3 botElbow = wristPos.subtract(lookUp.scale(halfH));
                Vec3 topTip = topElbow.add(inwardDir.scale(jawReach));
                Vec3 botTip = botElbow.add(inwardDir.scale(jawReach));

                // Upper & lower vertical struts
                drawTexturedBox(consumer, pose, wristPos, topElbow, look, inwardDir, 0.044F, 0.044F,
                        30.0F / 128.0F, 26.0F / 128.0F, 0.92F, packedLight);
                drawTexturedBox(consumer, pose, wristPos, botElbow, look, inwardDir, 0.044F, 0.044F,
                        30.0F / 128.0F, 26.0F / 128.0F, 0.92F, packedLight);

                // Inward horizontal jaws peeking onto screen edges
                drawTexturedBox(consumer, pose, topElbow, topTip, look, lookUp, 0.040F, 0.044F,
                        30.0F / 128.0F, 26.0F / 128.0F, 0.96F, packedLight);
                drawTexturedBox(consumer, pose, botElbow, botTip, look, lookUp, 0.040F, 0.044F,
                        30.0F / 128.0F, 26.0F / 128.0F, 0.96F, packedLight);

                // Glowing copper-orange emitter core tips at the inner ends of the upper & lower jaws
                drawTexturedBox(consumer, pose, topTip.subtract(lookUp.scale(0.025)), topTip.add(lookUp.scale(0.015)),
                        look, inwardDir, 0.052F, 0.052F, 59.0F / 128.0F, 49.0F / 128.0F, 1.0F, packedLight);
                drawTexturedBox(consumer, pose, botTip.subtract(lookUp.scale(0.015)), botTip.add(lookUp.scale(0.025)),
                        look, inwardDir, 0.052F, 0.052F, 59.0F / 128.0F, 49.0F / 128.0F, 1.0F, packedLight);
            } else {
                // R ON (Aim / Charging / Firing): Grippers point forward and rotate around the wrist axis,
                // so the rotating upper & lower emitter tips periodically sweep into the screen edges!
                double spinSpeed = firing ? 14.0 : (charging ? (3.5 + 24.0 * chargeRatio) : 1.75);
                double spinAngle = elapsedSec * spinSpeed * -sideSign;
                double jawRadius = 0.21 + 0.06 * chargeRatio;
                double jawForwardLen = 0.22;

                Vec3 radialUp = lookUp.scale(Math.cos(spinAngle)).add(lookRight.scale(Math.sin(spinAngle)));
                Vec3 radialSide = lookUp.scale(-Math.sin(spinAngle)).add(lookRight.scale(Math.cos(spinAngle)));

                Vec3 topElbow = wristPos.add(radialUp.scale(jawRadius));
                Vec3 botElbow = wristPos.subtract(radialUp.scale(jawRadius));
                Vec3 topTip = topElbow.add(look.scale(jawForwardLen));
                Vec3 botTip = botElbow.add(look.scale(jawForwardLen));

                // Upper & lower C-claw brackets
                drawTexturedBox(consumer, pose, wristPos, topElbow, look, radialSide, 0.042F, 0.042F,
                        30.0F / 128.0F, 26.0F / 128.0F, 0.92F, packedLight);
                drawTexturedBox(consumer, pose, wristPos, botElbow, look, radialSide, 0.042F, 0.042F,
                        30.0F / 128.0F, 26.0F / 128.0F, 0.92F, packedLight);

                drawTexturedBox(consumer, pose, topElbow, topTip, radialUp, radialSide, 0.038F, 0.044F,
                        30.0F / 128.0F, 26.0F / 128.0F, 0.96F, packedLight);
                drawTexturedBox(consumer, pose, botElbow, botTip, radialUp, radialSide, 0.038F, 0.044F,
                        30.0F / 128.0F, 26.0F / 128.0F, 0.96F, packedLight);

                // Glowing copper-orange emitter disc pads at the tips of the jaws
                drawTexturedBox(consumer, pose, topTip.subtract(look.scale(0.04)), topTip.add(look.scale(0.02)),
                        radialUp, radialSide, 0.048F, 0.056F, 59.0F / 128.0F, 49.0F / 128.0F, 1.0F, packedLight);
                drawTexturedBox(consumer, pose, botTip.subtract(look.scale(0.04)), botTip.add(look.scale(0.02)),
                        radialUp, radialSide, 0.048F, 0.056F, 59.0F / 128.0F, 49.0F / 128.0F, 1.0F, packedLight);
            }
        }
    }

    private static void drawTexturedBox(VertexConsumer consumer, PoseStack.Pose pose,
                                        Vec3 p0, Vec3 p1, Vec3 upHint, Vec3 rightHint,
                                        float halfU, float halfV,
                                        float texU, float texV, float shade, int light) {
        Vec3 axis = p1.subtract(p0);
        if (axis.lengthSqr() < 1.0E-6) return;
        Vec3 fwd = axis.normalize();
        Vec3 u = rightHint.subtract(fwd.scale(rightHint.dot(fwd)));
        if (u.lengthSqr() < 1.0E-5) {
            u = upHint.cross(fwd);
        }
        u = u.normalize().scale(halfU);
        Vec3 v = fwd.cross(u).normalize().scale(halfV);

        Vec3 c000 = p0.subtract(u).subtract(v);
        Vec3 c100 = p0.add(u).subtract(v);
        Vec3 c110 = p0.add(u).add(v);
        Vec3 c010 = p0.subtract(u).add(v);

        Vec3 c001 = p1.subtract(u).subtract(v);
        Vec3 c101 = p1.add(u).subtract(v);
        Vec3 c111 = p1.add(u).add(v);
        Vec3 c011 = p1.subtract(u).add(v);

        Matrix4f mat = pose.pose();
        Matrix3f norm = pose.normal();

        emitQuad(consumer, mat, norm, c001, c101, c111, c011, texU, texV, shade, light);
        emitQuad(consumer, mat, norm, c100, c000, c010, c110, texU, texV, shade * 0.82F, light);
        emitQuad(consumer, mat, norm, c010, c011, c111, c110, texU, texV, shade * 1.05F, light);
        emitQuad(consumer, mat, norm, c000, c100, c101, c001, texU, texV, shade * 0.72F, light);
        emitQuad(consumer, mat, norm, c100, c110, c111, c101, texU, texV, shade * 0.92F, light);
        emitQuad(consumer, mat, norm, c001, c011, c010, c000, texU, texV, shade * 0.88F, light);
    }

    private static void emitQuad(VertexConsumer consumer, Matrix4f mat, Matrix3f norm,
                             Vec3 a, Vec3 b, Vec3 c, Vec3 d,
                             float u, float v, float shade, int light) {
        int col = Mth.clamp(Math.round(255.0F * shade), 0, 255);
        consumer.vertex(mat, (float) a.x, (float) a.y, (float) a.z)
                .color(col, col, col, 255).uv(u, v)
                .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light)
                .normal(norm, 0.0F, 1.0F, 0.0F).endVertex();
        consumer.vertex(mat, (float) b.x, (float) b.y, (float) b.z)
                .color(col, col, col, 255).uv(u, v)
                .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light)
                .normal(norm, 0.0F, 1.0F, 0.0F).endVertex();
        consumer.vertex(mat, (float) c.x, (float) c.y, (float) c.z)
                .color(col, col, col, 255).uv(u, v)
                .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light)
                .normal(norm, 0.0F, 1.0F, 0.0F).endVertex();
        consumer.vertex(mat, (float) d.x, (float) d.y, (float) d.z)
                .color(col, col, col, 255).uv(u, v)
                .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light)
                .normal(norm, 0.0F, 1.0F, 0.0F).endVertex();
    }

    private static void renderPlayerDetainerEffects(VertexConsumer consumer, Matrix4f matrix,
                                                    Player player, float partialTicks,
                                                    double elapsedSec, boolean firstPersonLocal) {
        var data = player.getPersistentData();
        boolean groggy = AstroFlightHandler.isCoreOverheated(player);
        boolean aimMode = !groggy && data.getBoolean("astrotech_claw_aim");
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

        // In 1st-person view: render 2 converging laser beams from the left & right cockpit claws when firing!
        if (firstPersonLocal) {
            if (firing) {
                Vec3 eyeStart = new Vec3(px, py + player.getEyeHeight(), pz);
                Vec3 rightMuzzle = eyeStart.subtract(lookUp.scale(0.08)).add(lookRight.scale(0.76)).add(look.scale(0.82));
                Vec3 leftMuzzle  = eyeStart.subtract(lookUp.scale(0.08)).subtract(lookRight.scale(0.76)).add(look.scale(0.82));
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

        // 3) Right-Click Energy Absorption core locked inside the wide square ("□") double-claw frame
        if (absorbing) {
            float bodyYaw = Mth.rotLerp(partialTicks, player.yBodyRotO, player.yBodyRot);
            float bodyYawRad = bodyYaw * Mth.DEG_TO_RAD;
            Vec3 bodyForward = new Vec3(-Mth.sin(bodyYawRad), 0.0, Mth.cos(bodyYawRad)).normalize();

            Vec3 lowBase = new Vec3(px, py + (player.isCrouching() ? 0.94 : 1.14), pz);
            Vec3 trapCenter = lowBase.add(bodyForward.scale(0.62));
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
