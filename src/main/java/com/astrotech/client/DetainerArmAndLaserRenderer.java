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

    private static class FpArmSmoothState {
        float lowerMix = 0.0F;
        float gripperTurnMix = 0.0F;
        float guardMix = 0.0F;
        float yawOffset = 0.0F;
        float pitchOffset = 0.0F;
        float rollAngle = 0.0F;
        long lastNano = 0L;
        boolean initialized = false;
    }

    private static final Map<Integer, ContinuousDualBeamState> ACTIVE_PLAYER_BEAMS = new HashMap<>();
    private static final FpArmSmoothState FP_LEFT_STATE = new FpArmSmoothState();
    private static final FpArmSmoothState FP_RIGHT_STATE = new FpArmSmoothState();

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

        // 0) High-detail SF 1st-person multi-joint mechanical arms matching the exact 3rd-person "ㄷ" claw design
        if (AstroFlightHandler.SUIT_DETAINER_ARMS_ENABLED && isFirstPerson && mc.player.isAlive() && !mc.player.isSpectator()
                && AstroFlightHandler.isWearingSuit(mc.player)) {
            var pData = mc.player.getPersistentData();
            boolean groggy = AstroFlightHandler.isCoreOverheated(mc.player);
            boolean aimMode = !groggy && !pData.getBoolean("astrotech_boost") && pData.getBoolean("astrotech_claw_aim");
            boolean charging = aimMode && pData.getBoolean("astrotech_claw_charging");
            int chargeTicks = pData.getInt("astrotech_claw_charge_ticks");
            boolean firing = aimMode && pData.getBoolean("astrotech_claw_firing");
            boolean absorbing = aimMode && pData.getBoolean("astrotech_claw_absorbing");
            boolean braceGuard = !groggy && !firing && !absorbing && AstroFlightHandler.isBraceGuarding(mc.player);

            if (aimMode || braceGuard) {
                poseStack.pushPose();
                poseStack.translate(-camPos.x, -camPos.y, -camPos.z);
                VertexConsumer solidConsumer = bufferSource.getBuffer(RenderType.entityCutoutNoCull(SUIT_TEXTURE));
                renderHighDetailFirstPersonArms(solidConsumer, poseStack.last(), mc.player, partialTicks,
                        elapsedSec, charging, chargeTicks, firing, absorbing, braceGuard);
                poseStack.popPose();
                bufferSource.endBatch(RenderType.entityCutoutNoCull(SUIT_TEXTURE));
            }
        }

        poseStack.pushPose();
        poseStack.translate(-camPos.x, -camPos.y, -camPos.z);
        Matrix4f matrix = poseStack.last().pose();
        VertexConsumer consumer = bufferSource.getBuffer(RenderType.lightning());

        // 1) Render 2.0s Charging Sphere, Dual Continuous Firing Laser Beams (2 beams!), & Absorption Field
        for (Player player : mc.level.players()) {
            if (!player.isAlive() || player.isSpectator() || !AstroFlightHandler.hasAstroSystemActive(player)) {
                continue;
            }
            boolean isLocal = (player == mc.player);
            renderPlayerDetainerEffects(consumer, matrix, player, partialTicks, elapsedSec, isLocal && isFirstPerson && !AstroFlightHandler.isRidingDetainerClaw(player));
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
     * Renders the 1st-person Detainer mechanical arms matching the approved concept sketch and 3rd-person model:
     * - Heavy armored hydraulic forearms with dual parallel silver piston rods, end caps, and collar clamps
     * - Multi-layered rotary wrist hub with outward horizontal stabilizer prong
     * - Large C-shaped ("ㄷ") claw grippers with circular emitter discs and inner glowing orange cores
     * - Fixed left/right width during Right-Click absorption while lowering smoothly and turning ONLY
     *   the gripper joint 90 degrees inward to frame a clean square ("□") around the center crosshair.
     */
    private static void renderHighDetailFirstPersonArms(VertexConsumer consumer, PoseStack.Pose pose,
                                                      Player player, float partialTicks,
                                                      double elapsedSec, boolean charging,
                                                      int chargeTicks, boolean firing, boolean absorbing, boolean braceGuard) {
        long nowNano = System.nanoTime();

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

        float yawRate = Mth.wrapDegrees(player.yHeadRot - player.yHeadRotO) * Mth.DEG_TO_RAD;
        float pitchVal = player.getXRot() * Mth.DEG_TO_RAD;

        float chargeRatio = charging
                ? Mth.clamp((chargeTicks + partialTicks) / (float) AstroFlightHandler.CLAW_CHARGE_REQUIRED_TICKS, 0.0F, 1.0F)
                : (firing ? 1.0F : 0.0F);

        int fullLight = LightTexture.FULL_BRIGHT;

        // Exact texture UV coordinates from astro_suit.png (128x128):
        float uDark = 2.0F / 128.0F, vDark = 26.0F / 128.0F;     // dark_metal
        float uSteel = 30.0F / 128.0F, vSteel = 26.0F / 128.0F;   // metal
        float uRod = 91.0F / 128.0F, vRod = 25.0F / 128.0F;       // steel_rod
        float uCore = 59.0F / 128.0F, vCore = 49.0F / 128.0F;     // copper_glow

        for (int sideSign : new int[]{-1, 1}) {
            // sideSign = -1 -> Left (-lookRight), sideSign = +1 -> Right (+lookRight)
            FpArmSmoothState st = (sideSign < 0) ? FP_LEFT_STATE : FP_RIGHT_STATE;
            float dt = st.initialized
                    ? Mth.clamp((nowNano - st.lastNano) / 1_000_000_000.0F, 0.0005F, 0.05F)
                    : 0.016F;
            st.lastNano = nowNano;
            float smooth = 1.0F - (float) Math.exp(-16.0F * dt);

            float targetLower = absorbing ? 1.0F : 0.0F;
            float targetGripperTurn = absorbing ? Mth.clamp((st.lowerMix - 0.25F) / 0.75F, 0.0F, 1.0F) : 0.0F;
            float targetGuard = braceGuard ? 1.0F : 0.0F;
            float targetYawOff = (absorbing || braceGuard) ? 0.0F : Mth.clamp(-yawRate * 0.20F, -0.12F, 0.12F);
            float targetPitchOff = (absorbing || braceGuard) ? 0.0F : Mth.clamp(-pitchVal * 0.07F, -0.08F, 0.08F);

            if (!st.initialized) {
                st.lowerMix = targetLower;
                st.gripperTurnMix = targetGripperTurn;
                st.guardMix = targetGuard;
                st.yawOffset = targetYawOff;
                st.pitchOffset = targetPitchOff;
                st.initialized = true;
            } else {
                st.lowerMix = Mth.lerp(smooth, st.lowerMix, targetLower);
                st.gripperTurnMix = Mth.lerp(smooth, st.gripperTurnMix, targetGripperTurn);
                st.guardMix = Mth.lerp(smooth, st.guardMix, targetGuard);
                st.yawOffset = Mth.lerp(smooth, st.yawOffset, targetYawOff);
                st.pitchOffset = Mth.lerp(smooth, st.pitchOffset, targetPitchOff);
            }

            if (braceGuard) {
                float targetRoll = sideSign * 0.55F;
                float diff = Mth.wrapDegrees((targetRoll - st.rollAngle) * Mth.RAD_TO_DEG) * Mth.DEG_TO_RAD;
                st.rollAngle += diff * smooth;
            } else if (absorbing) {
                float diff = Mth.wrapDegrees((0.0F - st.rollAngle) * Mth.RAD_TO_DEG) * Mth.DEG_TO_RAD;
                st.rollAngle += diff * smooth;
            } else {
                double spinVel = firing ? 14.0 : (charging ? (3.5 + 24.0 * chargeRatio) : 1.75);
                st.rollAngle = (float) ((st.rollAngle + spinVel * dt * -sideSign) % (Math.PI * 2.0));
            }

            float breathX = (float) Math.sin(elapsedSec * 2.6 + sideSign) * 0.004F;
            float breathY = (float) Math.cos(elapsedSec * 2.1 + sideSign) * 0.004F;
            if (firing) {
                breathX += (float) Math.sin(elapsedSec * 62.0) * 0.005F;
                breathY += (float) Math.cos(elapsedSec * 68.0) * 0.005F;
            }

            // Fixed horizontal spacing for normal & absorption; crossed inward guard frame when holding Shift on ground!
            double baseOut = Mth.lerp(st.guardMix, 0.96, 0.28);
            double outDist = baseOut + st.yawOffset + breathX;
            double fwdDist = Mth.lerp(st.lowerMix, 1.02, 1.06) - st.guardMix * (sideSign < 0 ? 0.14 : 0.04);
            double yOff = Mth.lerp(st.lowerMix, -0.06, -0.14) - st.guardMix * 0.16 + st.pitchOffset + breathY;

            // Joint 3 (Wrist Hub Center)
            Vec3 wristPos = new Vec3(px, py, pz)
                    .add(look.scale(fwdDist))
                    .add(lookRight.scale(sideSign * outDist))
                    .add(lookUp.scale(yOff));

            // Joint 2 & Joint 1 angled down toward the lower-left and lower-right corners of the screen
            Vec3 armAxisBack = look.scale(-0.70)
                    .add(lookRight.scale(sideSign * 0.62))
                    .add(lookUp.scale(-0.26))
                    .normalize();

            Vec3 joint2Pos = wristPos.add(armAxisBack.scale(0.46));
            Vec3 joint1Pos = joint2Pos.add(armAxisBack.scale(0.44));
            Vec3 shoulderRoot = joint1Pos.add(armAxisBack.scale(0.42));

            Vec3 armForwardDir = wristPos.subtract(joint2Pos).normalize();
            Vec3 armUp = armForwardDir.cross(lookRight.scale(-sideSign));
            if (armUp.lengthSqr() < 1.0E-5) {
                armUp = lookUp;
            } else {
                armUp = armUp.normalize();
            }
            Vec3 armSide = armForwardDir.cross(armUp).normalize();

            // 1) Joint 1 -> Joint 2: Heavy stepped dark-gunmetal rear armor housing & side plates
            drawTexturedBox(consumer, pose, shoulderRoot, joint1Pos, armUp, armSide, 0.084F, 0.078F, uDark, vDark, 0.74F, fullLight);
            drawTexturedBox(consumer, pose, joint1Pos, joint2Pos, armUp, armSide, 0.074F, 0.068F, uSteel, vSteel, 0.84F, fullLight);

            // Chamfered side armor cheek plates on rear housing
            Vec3 cheekStart = shoulderRoot.lerp(joint2Pos, 0.15);
            Vec3 cheekEnd = shoulderRoot.lerp(joint2Pos, 0.85);
            drawTexturedBox(consumer, pose, cheekStart.add(armSide.scale(0.078)), cheekEnd.add(armSide.scale(0.068)),
                    armUp, armSide, 0.016F, 0.048F, uDark, vDark, 0.88F, fullLight);
            drawTexturedBox(consumer, pose, cheekStart.subtract(armSide.scale(0.078)), cheekEnd.subtract(armSide.scale(0.068)),
                    armUp, armSide, 0.016F, 0.048F, uDark, vDark, 0.88F, fullLight);

            // Joint 2 heavy elbow drum collar
            drawTexturedBox(consumer, pose, joint2Pos.subtract(armForwardDir.scale(0.038)), joint2Pos.add(armForwardDir.scale(0.038)),
                    armUp, armSide, 0.086F, 0.082F, uDark, vDark, 0.88F, fullLight);

            // 2) Joint 2 -> Joint 3: Segmented hydraulic barrel + dual parallel silver piston rods + 2 collar clamps
            Vec3 forearmStart = joint2Pos.add(armForwardDir.scale(0.038));
            Vec3 forearmEnd = wristPos.subtract(armForwardDir.scale(0.062));

            drawTexturedBox(consumer, pose, forearmStart, forearmEnd, armUp, armSide, 0.048F, 0.048F, uDark, vDark, 0.80F, fullLight);

            // Dual parallel silver hydraulic piston rods (top & bottom) + metallic end bushings
            Vec3 rodTopS = forearmStart.add(armUp.scale(0.062));
            Vec3 rodTopE = forearmEnd.add(armUp.scale(0.062));
            Vec3 rodBotS = forearmStart.subtract(armUp.scale(0.062));
            Vec3 rodBotE = forearmEnd.subtract(armUp.scale(0.062));
            drawTexturedBox(consumer, pose, rodTopS, rodTopE, armUp, armSide, 0.020F, 0.017F, uRod, vRod, 1.08F, fullLight);
            drawTexturedBox(consumer, pose, rodBotS, rodBotE, armUp, armSide, 0.020F, 0.017F, uRod, vRod, 1.08F, fullLight);

            // Two heavy hydraulic collar clamps along the forearm
            for (double tClamp : new double[]{0.34, 0.72}) {
                Vec3 cCenter = forearmStart.lerp(forearmEnd, tClamp);
                drawTexturedBox(consumer, pose, cCenter.subtract(armForwardDir.scale(0.026)), cCenter.add(armForwardDir.scale(0.026)),
                        armUp, armSide, 0.078F, 0.074F, uSteel, vSteel, 0.92F, fullLight);
            }

            // 3) Joint 3: Multi-tiered Rotary Wrist Hub + Exact 3rd-person "ㄷ" Claw Gripper!
            Vec3 normalGripDir = look;
            Vec3 inwardGripDir = lookRight.scale(-sideSign);
            Vec3 guardGripDir = look.scale(0.55).add(lookRight.scale(-sideSign * 0.80)).add(lookUp.scale(0.22)).normalize();
            Vec3 gripDir = normalGripDir
                    .lerp(inwardGripDir, st.gripperTurnMix)
                    .lerp(guardGripDir, st.guardMix)
                    .normalize();

            Vec3 gripUp = lookUp.subtract(gripDir.scale(lookUp.dot(gripDir)));
            if (gripUp.lengthSqr() < 1.0E-5) {
                gripUp = new Vec3(0.0, 1.0, 0.0);
            } else {
                gripUp = gripUp.normalize();
            }
            Vec3 gripSide = gripDir.cross(gripUp).normalize();

            double cosR = Math.cos(st.rollAngle);
            double sinR = Math.sin(st.rollAngle);
            Vec3 rotUp = gripUp.scale(cosR).add(gripSide.scale(sinR)).normalize();
            Vec3 rotSide = gripSide.scale(cosR).subtract(gripUp.scale(sinR)).normalize();

            double s = 0.050;

            // Multi-layered rotary wrist hub + metallic bearing collar ring
            Vec3 hubBack = wristPos.subtract(gripDir.scale(1.8 * s));
            Vec3 hubFront = wristPos.add(gripDir.scale(1.6 * s));
            drawTexturedBox(consumer, pose, hubBack, hubFront, rotUp, rotSide,
                    (float) (1.75 * s), (float) (1.85 * s), uDark, vDark, 0.88F, fullLight);
            drawTexturedBox(consumer, pose, wristPos.subtract(gripDir.scale(0.9 * s)), wristPos.add(gripDir.scale(0.5 * s)),
                    rotUp, rotSide, (float) (2.05 * s), (float) (2.15 * s), uSteel, vSteel, 0.94F, fullLight);

            // Outer horizontal stabilizer prong extending cleanly outward from the rotary hub
            Vec3 prongStart = wristPos.add(rotSide.scale(sideSign * 1.6 * s)).subtract(gripDir.scale(0.2 * s));
            Vec3 prongEnd = prongStart.add(rotSide.scale(sideSign * 4.2 * s));
            drawTexturedBox(consumer, pose, prongStart, prongEnd, rotUp, gripDir,
                    (float) (0.95 * s), (float) (0.72 * s), uSteel, vSteel, 0.96F, fullLight);

            double verticalSpan = (5.8 + 0.8 * chargeRatio) * s;
            double jawForwardLen = 5.0 * s;

            // --- UPPER HALF OF "ㄷ" ---
            Vec3 topStrutStart = wristPos.add(rotUp.scale(1.3 * s));
            Vec3 topStrutEnd = wristPos.add(rotUp.scale(verticalSpan));
            drawTexturedBox(consumer, pose, topStrutStart, topStrutEnd, gripDir, rotSide,
                    (float) (1.15 * s), (float) (1.05 * s), uSteel, vSteel, 0.94F, fullLight);

            // Chamfered elbow joint block at upper corner of "ㄷ"
            drawTexturedBox(consumer, pose, topStrutEnd.subtract(rotUp.scale(0.9 * s)).subtract(gripDir.scale(1.1 * s)),
                    topStrutEnd.add(rotUp.scale(0.3 * s)).add(gripDir.scale(0.6 * s)),
                    rotUp, rotSide, (float) (1.28 * s), (float) (1.18 * s), uDark, vDark, 0.86F, fullLight);

            Vec3 topArmStart = topStrutEnd.subtract(rotUp.scale(0.65 * s)).subtract(gripDir.scale(0.7 * s));
            Vec3 topArmEnd = topArmStart.add(gripDir.scale(jawForwardLen));
            drawTexturedBox(consumer, pose, topArmStart, topArmEnd, rotUp, rotSide,
                    (float) (1.12 * s), (float) (0.76 * s), uSteel, vSteel, 0.96F, fullLight);

            // Upper wide circular emitter disc ([4.4, 1.1, 4.4])
            Vec3 topDiscCenter = topArmEnd.subtract(gripDir.scale(1.3 * s)).subtract(rotUp.scale(0.2 * s));
            drawTexturedBox(consumer, pose, topDiscCenter.subtract(gripDir.scale(2.2 * s)), topDiscCenter.add(gripDir.scale(2.2 * s)),
                    rotUp, rotSide, (float) (2.2 * s), (float) (0.56 * s), uDark, vDark, 0.86F, fullLight);

            // Upper glowing copper-orange emitter core on INNER (bottom) face of upper disc
            Vec3 topCoreCenter = topDiscCenter.subtract(rotUp.scale(0.76 * s));
            drawTexturedBox(consumer, pose, topCoreCenter.subtract(gripDir.scale(1.25 * s)), topCoreCenter.add(gripDir.scale(1.25 * s)),
                    rotUp, rotSide, (float) (1.25 * s), (float) (0.46 * s), uCore, vCore, 1.20F, fullLight);

            // --- LOWER HALF OF "ㄷ" ---
            Vec3 botStrutStart = wristPos.subtract(rotUp.scale(1.3 * s));
            Vec3 botStrutEnd = wristPos.subtract(rotUp.scale(verticalSpan));
            drawTexturedBox(consumer, pose, botStrutStart, botStrutEnd, gripDir, rotSide,
                    (float) (1.15 * s), (float) (1.05 * s), uSteel, vSteel, 0.94F, fullLight);

            // Chamfered elbow joint block at lower corner of "ㄷ"
            drawTexturedBox(consumer, pose, botStrutEnd.subtract(rotUp.scale(0.3 * s)).subtract(gripDir.scale(1.1 * s)),
                    botStrutEnd.add(rotUp.scale(0.9 * s)).add(gripDir.scale(0.6 * s)),
                    rotUp, rotSide, (float) (1.28 * s), (float) (1.18 * s), uDark, vDark, 0.86F, fullLight);

            Vec3 botArmStart = botStrutEnd.add(rotUp.scale(0.65 * s)).subtract(gripDir.scale(0.7 * s));
            Vec3 botArmEnd = botArmStart.add(gripDir.scale(jawForwardLen));
            drawTexturedBox(consumer, pose, botArmStart, botArmEnd, rotUp, rotSide,
                    (float) (1.12 * s), (float) (0.76 * s), uSteel, vSteel, 0.96F, fullLight);

            // Lower wide circular emitter disc ([4.4, 1.1, 4.4])
            Vec3 botDiscCenter = botArmEnd.subtract(gripDir.scale(1.3 * s)).add(rotUp.scale(0.2 * s));
            drawTexturedBox(consumer, pose, botDiscCenter.subtract(gripDir.scale(2.2 * s)), botDiscCenter.add(gripDir.scale(2.2 * s)),
                    rotUp, rotSide, (float) (2.2 * s), (float) (0.56 * s), uDark, vDark, 0.86F, fullLight);

            // Lower glowing copper-orange emitter core on INNER (top) face of lower disc
            Vec3 botCoreCenter = botDiscCenter.add(rotUp.scale(0.76 * s));
            drawTexturedBox(consumer, pose, botCoreCenter.subtract(gripDir.scale(1.25 * s)), botCoreCenter.add(gripDir.scale(1.25 * s)),
                    rotUp, rotSide, (float) (1.25 * s), (float) (0.46 * s), uCore, vCore, 1.20F, fullLight);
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
        boolean aimMode = !groggy && !data.getBoolean("astrotech_boost") && data.getBoolean("astrotech_claw_aim");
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

        // In 1st-person view: render 2 converging laser beams when firing, or subtle emitter-to-emitter
        // energy sparks inside each "ㄷ" claw when Right-Click absorbing!
        if (firstPersonLocal) {
            if (firing) {
                Vec3 eyeStart = new Vec3(px, py + player.getEyeHeight(), pz);
                Vec3 rightMuzzle = eyeStart.subtract(lookUp.scale(0.06)).add(lookRight.scale(0.96)).add(look.scale(1.02));
                Vec3 leftMuzzle  = eyeStart.subtract(lookUp.scale(0.06)).subtract(lookRight.scale(0.96)).add(look.scale(1.02));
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
            if (absorbing) {
                Vec3 eyeStart = new Vec3(px, py + player.getEyeHeight(), pz);
                for (int sideSign : new int[]{-1, 1}) {
                    Vec3 emitterAxis = eyeStart
                            .add(look.scale(1.06))
                            .add(lookRight.scale(sideSign * 0.78))
                            .subtract(lookUp.scale(0.14));
                    Vec3 topEmitter = emitterAxis.add(lookUp.scale(0.24));
                    Vec3 botEmitter = emitterAxis.subtract(lookUp.scale(0.24));
                    float sparkPulse = 0.75F + 0.25F * (float) Math.sin(elapsedSec * 34.0 + sideSign);
                    renderThickBeam(consumer, matrix, topEmitter, botEmitter, 0.014F * sparkPulse, 1.0F, 0.68F, 0.18F, 0.45F);
                    renderGlowingEnergySphere(consumer, matrix, topEmitter.subtract(lookUp.scale(0.04)), 0.032F * sparkPulse, 1.0F, 0.72F, 0.20F, 0.65F);
                    renderGlowingEnergySphere(consumer, matrix, botEmitter.add(lookUp.scale(0.04)), 0.032F * sparkPulse, 1.0F, 0.72F, 0.20F, 0.65F);
                }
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

        // 3) Right-Click Energy Absorption core locked inside the chest-center square ("□") double-claw frame
        if (absorbing) {
            float bodyYaw = Mth.rotLerp(partialTicks, player.yBodyRotO, player.yBodyRot);
            float bodyYawRad = bodyYaw * Mth.DEG_TO_RAD;
            Vec3 bodyForward = new Vec3(-Mth.sin(bodyYawRad), 0.0, Mth.cos(bodyYawRad)).normalize();

            Vec3 lowBase = new Vec3(px, py + (player.isCrouching() ? 0.78 : 0.96), pz);
            Vec3 trapCenter = lowBase.add(bodyForward.scale(0.55));
            float corePulse = 0.92F + 0.14F * (float) Math.sin(elapsedSec * 28.0);
            renderGlowingEnergySphere(consumer, matrix, trapCenter, 0.22F * corePulse, 0.15F, 0.62F, 1.0F, 0.50F);
            renderGlowingEnergySphere(consumer, matrix, trapCenter, 0.12F * corePulse, 0.72F, 0.92F, 1.0F, 0.85F);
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
