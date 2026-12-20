package com.astrotech.client;

import com.astrotech.AstroTechMod;
import com.astrotech.event.AstroFlightHandler;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import net.minecraftforge.client.gui.overlay.IGuiOverlay;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;

@Mod.EventBusSubscriber(modid = AstroTechMod.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public class CoreHudOverlay {

    private static float displayedRatio = 1.0F;
    private static float displayedExtraRatio = 0.0F;
    private static float displayedSpeedKmh = 0.0F;
    private static float displayedPitchDeg = 0.0F;
    private static float displayedRollDeg = 0.0F;
    private static int cachedRalt = 0;
    private static int raltUpdateTick = -100;

    public static final IGuiOverlay CORE_BATTERY_OVERLAY = (gui, guiGraphics, partialTick, screenWidth, screenHeight) -> {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.options.hideGui) return;
        if (!AstroFlightHandler.hasAstroSystemActive(mc.player)) {
            displayedRatio = 1.0F;
            displayedExtraRatio = 0.0F;
            displayedSpeedKmh = 0.0F;
            return;
        }

        float targetRatio = ClientEvents.ForgeBusEvents.getClientCoreEnergyRatio();
        float targetExtraRatio = ClientEvents.ForgeBusEvents.getClientExtraEnergyRatio();
        boolean overheated = ClientEvents.ForgeBusEvents.isClientCoreOverheated();
        int overheatTicks = ClientEvents.ForgeBusEvents.getClientOverheatTicks();
        boolean hitFlash = ClientEvents.ForgeBusEvents.isClientCoreHitFlash();
        boolean accelMode = !overheated && mc.player.getPersistentData().getBoolean("astrotech_boost");
        boolean ctrlSprint = mc.player.getPersistentData().getBoolean("astrotech_ctrl");
        boolean isFlying = mc.player.getAbilities().flying || AstroFlightHandler.isRidingDetainerClaw(mc.player);

        if (overheated) {
            displayedRatio = 0.0F;
        } else {
            displayedRatio = Mth.lerp(0.20F, displayedRatio, targetRatio);
        }
        displayedExtraRatio = Mth.lerp(0.20F, displayedExtraRatio, targetExtraRatio);

        // Compute real-time flight velocity (blocks/tick * 20 ticks/sec * 3.6 = km/h)
        Entity mover = (mc.player.getVehicle() != null) ? mc.player.getVehicle() : mc.player;
        double velLen = mover.getDeltaMovement().length();
        float rawSpeedKmh = (float) (velLen * 72.0);
        displayedSpeedKmh = Mth.lerp(0.18F, displayedSpeedKmh, rawSpeedKmh);
        int speedInt = Math.max(0, Math.round(displayedSpeedKmh));
        // Scaled Mach readout (gives authentic SF feel across Astro flight range)
        float machVal = displayedSpeedKmh / 350.0F;

        // Attitude angles
        float targetPitch = Mth.clamp(mc.player.getXRot(), -85.0F, 85.0F);
        float targetRoll = Mth.clamp(-mc.player.xxa * (accelMode ? 18.0F : 10.0F), -30.0F, 30.0F);
        displayedPitchDeg = Mth.lerp(0.22F, displayedPitchDeg, targetPitch);
        displayedRollDeg = Mth.lerp(0.18F, displayedRollDeg, targetRoll);

        int heading = Math.floorMod(Math.round(Mth.wrapDegrees(mc.player.getYRot()) + 180.0F), 360);
        int aoaDeg = Math.round(-displayedPitchDeg);

        // Altitude (ALT) & Radar Altitude above ground (RALT)
        int altM = (int) Math.round(mover.getY());
        if (Math.abs(mc.player.tickCount - raltUpdateTick) >= 2) {
            raltUpdateTick = mc.player.tickCount;
            cachedRalt = computeRadarAltitude(mc.level, mover.blockPosition());
        }
        int raltM = cachedRalt;

        // Base layout anchored cleanly above the vanilla hotbar
        int cx = screenWidth / 2;
        int cy = screenHeight - 66;
        if (hitFlash || (overheated && overheatTicks > AstroFlightHandler.CORE_OVERHEAT_DURATION_TICKS - 15)) {
            cx += (mc.player.tickCount % 2 == 0) ? 1 : -1;
        }

        // Accent color palette matching the sleek glass-blue SF flight HUD
        int accentRgb = overheated ? 0xFF453A : (accelMode ? 0xFF9F0A : (targetExtraRatio > 0.02F ? 0x5AC8FA : 0x7FC8FF));
        int accentArgb = 0xD8000000 | accentRgb;
        int ringBgArgb = 0x55223246;
        int softWhite = 0xFFF2F7FF;
        int labelBlue = 0xCC9AD0FF;
        int pillBg = overheated ? 0x883A1212 : (accelMode ? 0x8838230A : 0x661C2E45);

        // =========================================================================
        // 1. CENTER TOP & BOTTOM STATUS PILLS (like "PUSH" / "CHUNK SKIP")
        // =========================================================================
        String topBadge = overheated ? "GROGGY" : (accelMode ? (ctrlSprint ? "OVERDRIVE" : "WARP") : (isFlying ? "CRUISE" : "STANDBY"));
        drawGlassPill(guiGraphics, mc, cx, cy - 34, 58, 13, topBadge, pillBg, accentArgb, softWhite);

        String botBadge;
        int botTextColor = labelBlue;
        if (overheated && targetExtraRatio > 0.01F) {
            botBadge = "[R] PURGE -" + Mth.clamp(Math.round(targetExtraRatio * 100.0F), 1, 100) + "%";
            botTextColor = 0xFF70D6FF;
        } else if (overheated) {
            botBadge = String.format("COOL %.1fs", overheatTicks / 20.0F);
            botTextColor = 0xFFFF9F9A;
        } else if (accelMode) {
            botBadge = "ALT BOOST ON";
            botTextColor = 0xFFFFD180;
        } else {
            botBadge = "[ALT] WARP";
        }
        drawGlassPill(guiGraphics, mc, cx, cy + 28, 68, 12, botBadge, pillBg, 0x88000000 | accentRgb, botTextColor);

        // =========================================================================
        // 2. CENTER RETICLE CIRCLE (minimal glass circle + center dot)
        // =========================================================================
        int retR = 17;
        drawArcRing(guiGraphics, cx, cy, retR, 1.3F, 0.0F, 360.0F, 0x9990B8E0);
        guiGraphics.fill(cx - 1, cy - 1, cx + 2, cy + 2, accentArgb);
        guiGraphics.fill(cx - retR - 4, cy, cx - retR + 2, cy + 1, 0x88FFFFFF);
        guiGraphics.fill(cx + retR - 1, cy, cx + retR + 5, cy + 1, 0x88FFFFFF);

        // =========================================================================
        // 3. CENTER-LEFT: CIRCULAR CORE / ENERGY GAUGE (100% + Extra Energy)
        // =========================================================================
        int energyX = cx - 50;
        int energyR = 19;
        drawFilledCircle(guiGraphics, energyX, cy, energyR, 0x3A101C2C);
        drawArcRing(guiGraphics, energyX, cy, energyR, 1.8F, 0.0F, 360.0F, ringBgArgb);

        float fillFrac = overheated
                ? Mth.clamp(overheatTicks / (float) AstroFlightHandler.CORE_OVERHEAT_DURATION_TICKS, 0.0F, 1.0F)
                : Mth.clamp(displayedRatio, 0.0F, 1.0F);
        drawArcRing(guiGraphics, energyX, cy, energyR, 2.2F, -90.0F, -90.0F + 360.0F * fillFrac, accentArgb);

        if (displayedExtraRatio > 0.01F) {
            drawArcRing(guiGraphics, energyX, cy, energyR + 3.0F, 1.6F, -90.0F,
                    -90.0F + 360.0F * Mth.clamp(displayedExtraRatio, 0.0F, 1.0F), 0xE040C4FF);
        }

        String energyPct = overheated
                ? String.format("%.0f%%", fillFrac * 100.0F)
                : (Math.round(Mth.clamp(displayedRatio, 0.0F, 1.0F) * 100.0F) + "%");
        drawCenteredScaled(guiGraphics, mc, energyPct, energyX, cy - 3, 0.85F, softWhite);
        String energySub = (targetExtraRatio > 0.01F)
                ? ("+" + Math.round(targetExtraRatio * 100.0F) + "%")
                : (overheated ? "LOCKED" : "CORE MAX");
        drawCenteredScaled(guiGraphics, mc, energySub, energyX, cy + energyR + 4, 0.70F,
                targetExtraRatio > 0.01F ? 0xFF70D6FF : labelBlue);

        // =========================================================================
        // 4. CENTER-RIGHT: CIRCULAR ATTITUDE INDICATOR (Horizon + HDG / AOA)
        // =========================================================================
        int attX = cx + 50;
        int attR = 19;
        drawFilledCircle(guiGraphics, attX, cy, attR, 0x3A101C2C);
        drawArcRing(guiGraphics, attX, cy, attR, 1.6F, 0.0F, 360.0F, 0xAA98C4EE);

        // Dynamic horizon line tilting with roll and shifting vertically with pitch
        float pitchOffset = Mth.clamp(displayedPitchDeg / 90.0F, -0.75F, 0.75F) * (attR - 4);
        drawTiltedLine(guiGraphics, attX, cy + pitchOffset, attR - 4, displayedRollDeg, 1.3F, 0xDDFFFFFF);
        // Pitch ticks above/below horizon
        drawTiltedLine(guiGraphics, attX, cy + pitchOffset - 6, 5, displayedRollDeg, 1.0F, 0x88B0D8FF);
        drawTiltedLine(guiGraphics, attX, cy + pitchOffset + 6, 5, displayedRollDeg, 1.0F, 0x88B0D8FF);
        // Fixed aircraft reference wings & center dot
        guiGraphics.fill(attX - 6, cy, attX - 2, cy + 1, accentArgb);
        guiGraphics.fill(attX + 3, cy, attX + 7, cy + 1, accentArgb);
        guiGraphics.fill(attX, cy, attX + 1, cy + 1, 0xFFFFFFFF);

        // HDG & AOA readout beneath attitude circle
        String hdgText = String.format("HDG %03d", heading);
        String aoaText = "AOA " + aoaDeg;
        drawCenteredScaled(guiGraphics, mc, hdgText, attX, cy + attR + 4, 0.72F, softWhite);
        drawCenteredScaled(guiGraphics, mc, aoaText, attX, cy + attR + 12, 0.68F, labelBlue);

        // =========================================================================
        // 5. FAR LEFT: DIGITAL SPEEDOMETER + MACH RATIO (like "1174 / 0.95")
        // =========================================================================
        int speedRightX = cx - 84;
        String speedNum = String.valueOf(speedInt);
        drawRightScaled(guiGraphics, mc, speedNum, speedRightX, cy - 11, 1.45F, accelMode ? 0xFFFFE0A0 : softWhite);
        drawLeftScaled(guiGraphics, mc, "KM/H", speedRightX + 3, cy - 6, 0.70F, labelBlue);

        String machStr = String.format("%.2f", machVal);
        drawRightScaled(guiGraphics, mc, machStr, speedRightX, cy + 4, 0.95F, softWhite);
        drawLeftScaled(guiGraphics, mc, "M", speedRightX + 3, cy + 6, 0.68F, accentArgb);

        // Subtle horizontal speed progress bar under the readout
        int sBarW = 54;
        int sBarX = speedRightX - sBarW;
        int sBarY = cy + 15;
        float speedFrac = Mth.clamp(displayedSpeedKmh / 350.0F, 0.0F, 1.0F);
        guiGraphics.fill(sBarX, sBarY, sBarX + sBarW, sBarY + 2, 0x55223246);
        int sFill = Math.round(sBarW * speedFrac);
        if (sFill > 0) {
            guiGraphics.fill(sBarX + (sBarW - sFill), sBarY, sBarX + sBarW, sBarY + 2, accentArgb);
        }

        // =========================================================================
        // 6. FAR RIGHT: RALT & ALT TELEMETRY (like "RALT 3245 M / ALT 3308 M")
        // =========================================================================
        int altX = cx + 84;
        drawLeftScaled(guiGraphics, mc, "RALT", altX, cy - 8, 0.72F, labelBlue);
        drawLeftScaled(guiGraphics, mc, raltM + " M", altX + 24, cy - 11, 1.25F, softWhite);

        drawLeftScaled(guiGraphics, mc, "ALT", altX, cy + 5, 0.72F, labelBlue);
        drawLeftScaled(guiGraphics, mc, altM + " M", altX + 24, cy + 4, 0.92F, 0xFFE6F0FF);
    };

    private static int computeRadarAltitude(Level level, BlockPos pos) {
        int minY = level.getMinBuildHeight();
        int x = pos.getX();
        int z = pos.getZ();
        int startY = Math.min(pos.getY(), level.getMaxBuildHeight() - 1);
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos(x, startY, z);
        for (int y = startY; y >= minY; y--) {
            cursor.setY(y);
            if (!level.getBlockState(cursor).isAir()) {
                return Math.max(0, startY - y);
            }
        }
        return Math.max(0, startY - minY);
    }

    private static void drawGlassPill(GuiGraphics gg, Minecraft mc, int centerX, int centerY,
                                      int w, int h, String text, int bgColor, int borderColor, int textColor) {
        int x0 = centerX - w / 2;
        int y0 = centerY - h / 2;
        int x1 = x0 + w;
        int y1 = y0 + h;
        gg.fill(x0 + 1, y0, x1 - 1, y1, bgColor);
        gg.fill(x0, y0 + 1, x1, y1 - 1, bgColor);
        gg.fill(x0 + 1, y0, x1 - 1, y0 + 1, borderColor);
        gg.fill(x0 + 1, y1 - 1, x1 - 1, y1, borderColor);
        gg.fill(x0, y0 + 1, x0 + 1, y1 - 1, borderColor);
        gg.fill(x1 - 1, y0 + 1, x1, y1 - 1, borderColor);
        drawCenteredScaled(gg, mc, text, centerX, centerY - 3, 0.72F, textColor);
    }

    private static void drawCenteredScaled(GuiGraphics gg, Minecraft mc, String text, float cx, float y, float scale, int color) {
        var pose = gg.pose();
        pose.pushPose();
        pose.translate(cx, y, 0.0F);
        pose.scale(scale, scale, 1.0F);
        int w = mc.font.width(text);
        gg.drawString(mc.font, text, -w / 2, 0, color, true);
        pose.popPose();
    }

    private static void drawRightScaled(GuiGraphics gg, Minecraft mc, String text, float rightX, float y, float scale, int color) {
        var pose = gg.pose();
        pose.pushPose();
        pose.translate(rightX, y, 0.0F);
        pose.scale(scale, scale, 1.0F);
        int w = mc.font.width(text);
        gg.drawString(mc.font, text, -w, 0, color, true);
        pose.popPose();
    }

    private static void drawLeftScaled(GuiGraphics gg, Minecraft mc, String text, float leftX, float y, float scale, int color) {
        var pose = gg.pose();
        pose.pushPose();
        pose.translate(leftX, y, 0.0F);
        pose.scale(scale, scale, 1.0F);
        gg.drawString(mc.font, text, 0, 0, color, true);
        pose.popPose();
    }

    private static void drawFilledCircle(GuiGraphics gg, float cx, float cy, float radius, int argb) {
        float a = ((argb >> 24) & 0xFF) / 255.0F;
        float r = ((argb >> 16) & 0xFF) / 255.0F;
        float g = ((argb >> 8) & 0xFF) / 255.0F;
        float b = (argb & 0xFF) / 255.0F;

        Matrix4f mat = gg.pose().last().pose();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);

        Tesselator tess = Tesselator.getInstance();
        BufferBuilder buf = tess.getBuilder();
        buf.begin(VertexFormat.Mode.TRIANGLE_FAN, DefaultVertexFormat.POSITION_COLOR);
        buf.vertex(mat, cx, cy, 0.0F).color(r, g, b, a).endVertex();
        int segs = 36;
        for (int i = 0; i <= segs; i++) {
            float rad = (float) (i * 2.0 * Math.PI / segs);
            buf.vertex(mat, cx + Mth.cos(rad) * radius, cy + Mth.sin(rad) * radius, 0.0F).color(r, g, b, a).endVertex();
        }
        tess.end();
        RenderSystem.disableBlend();
    }

    private static void drawArcRing(GuiGraphics gg, float cx, float cy, float radius, float thickness,
                                    float startDeg, float endDeg, int argb) {
        if (Math.abs(endDeg - startDeg) < 0.5F) return;
        float a = ((argb >> 24) & 0xFF) / 255.0F;
        float r = ((argb >> 16) & 0xFF) / 255.0F;
        float g = ((argb >> 8) & 0xFF) / 255.0F;
        float b = (argb & 0xFF) / 255.0F;

        float rIn = radius - thickness * 0.5F;
        float rOut = radius + thickness * 0.5F;
        int segs = Math.max(8, Math.round(Math.abs(endDeg - startDeg) / 6.0F));

        Matrix4f mat = gg.pose().last().pose();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);

        Tesselator tess = Tesselator.getInstance();
        BufferBuilder buf = tess.getBuilder();
        buf.begin(VertexFormat.Mode.TRIANGLE_STRIP, DefaultVertexFormat.POSITION_COLOR);
        for (int i = 0; i <= segs; i++) {
            float t = i / (float) segs;
            float rad = Mth.lerp(t, startDeg, endDeg) * Mth.DEG_TO_RAD;
            float cos = Mth.cos(rad);
            float sin = Mth.sin(rad);
            buf.vertex(mat, cx + cos * rOut, cy + sin * rOut, 0.0F).color(r, g, b, a).endVertex();
            buf.vertex(mat, cx + cos * rIn, cy + sin * rIn, 0.0F).color(r, g, b, a).endVertex();
        }
        tess.end();
        RenderSystem.disableBlend();
    }

    private static void drawTiltedLine(GuiGraphics gg, float cx, float cy, float halfLen,
                                       float angleDeg, float thickness, int argb) {
        float a = ((argb >> 24) & 0xFF) / 255.0F;
        float r = ((argb >> 16) & 0xFF) / 255.0F;
        float g = ((argb >> 8) & 0xFF) / 255.0F;
        float b = (argb & 0xFF) / 255.0F;

        float rad = angleDeg * Mth.DEG_TO_RAD;
        float dx = Mth.cos(rad) * halfLen;
        float dy = Mth.sin(rad) * halfLen;
        float nx = -Mth.sin(rad) * (thickness * 0.5F);
        float ny = Mth.cos(rad) * (thickness * 0.5F);

        Matrix4f mat = gg.pose().last().pose();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);

        Tesselator tess = Tesselator.getInstance();
        BufferBuilder buf = tess.getBuilder();
        buf.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        buf.vertex(mat, cx - dx - nx, cy - dy - ny, 0.0F).color(r, g, b, a).endVertex();
        buf.vertex(mat, cx + dx - nx, cy + dy - ny, 0.0F).color(r, g, b, a).endVertex();
        buf.vertex(mat, cx + dx + nx, cy + dy + ny, 0.0F).color(r, g, b, a).endVertex();
        buf.vertex(mat, cx - dx + nx, cy - dy + ny, 0.0F).color(r, g, b, a).endVertex();
        tess.end();
        RenderSystem.disableBlend();
    }

    @SubscribeEvent
    public static void onRegisterGuiOverlays(RegisterGuiOverlaysEvent event) {
        event.registerAbove(VanillaGuiOverlay.HOTBAR.id(), "astro_core_battery", CORE_BATTERY_OVERLAY);
    }
}
