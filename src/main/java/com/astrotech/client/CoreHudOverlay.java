package com.astrotech.client;

import com.astrotech.AstroTechMod;
import com.astrotech.event.AstroFlightHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import net.minecraftforge.client.gui.overlay.IGuiOverlay;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = AstroTechMod.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public class CoreHudOverlay {

    private static float displayedRatio = 1.0F;
    private static float displayedExtraRatio = 0.0F;

    public static final IGuiOverlay CORE_BATTERY_OVERLAY = (gui, guiGraphics, partialTick, screenWidth, screenHeight) -> {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.options.hideGui) return;
        if (!AstroFlightHandler.hasAstroSystemActive(mc.player)) {
            displayedRatio = 1.0F;
            displayedExtraRatio = 0.0F;
            return;
        }

        float targetRatio = ClientEvents.ForgeBusEvents.getClientCoreEnergyRatio();
        float targetExtraRatio = ClientEvents.ForgeBusEvents.getClientExtraEnergyRatio();
        boolean overheated = ClientEvents.ForgeBusEvents.isClientCoreOverheated();
        int overheatTicks = ClientEvents.ForgeBusEvents.getClientOverheatTicks();
        boolean hitFlash = ClientEvents.ForgeBusEvents.isClientCoreHitFlash();
        boolean accelMode = mc.player.getPersistentData().getBoolean("astrotech_boost");
        boolean clawAim = !overheated && !accelMode && mc.player.getPersistentData().getBoolean("astrotech_claw_aim");
        boolean absorbing = clawAim && mc.player.getPersistentData().getBoolean("astrotech_claw_absorbing");

        if (overheated) {
            displayedRatio = 0.0F;
        } else {
            displayedRatio = Mth.lerp(0.28F, displayedRatio, targetRatio);
        }
        displayedExtraRatio = Mth.lerp(0.28F, displayedExtraRatio, targetExtraRatio);

        // Battery dimensions positioned to the right of the vanilla hotbar
        int bodyW = 82;
        int bodyH = 18;
        int capW = 4;
        int capH = 8;

        int badgeW = 58;
        int badgeH = 18;
        int totalRightWidth = bodyW + capW + 6 + badgeW;

        int baseX;
        int badgeX;
        int badgeY;
        int coreY = screenHeight - 23;
        int extraY = coreY - bodyH - 4; // Blue Extra Energy battery stacked directly ABOVE CORE battery

        if ((screenWidth / 2) + 100 + totalRightWidth <= screenWidth - 4) {
            // Place battery to the right of hotbar and "기계팔 ON/OFF" badge directly to the right of the battery UI
            baseX = (screenWidth / 2) + 100;
            badgeX = baseX + bodyW + capW + 6;
            badgeY = coreY;
        } else {
            // Compact screen fallback: keep battery right-aligned and place badge directly above top battery
            baseX = Math.max((screenWidth / 2) + 94, screenWidth - bodyW - capW - 6);
            badgeX = baseX;
            badgeY = extraY - badgeH - 3;
        }

        int coreX = baseX;
        if (hitFlash || (overheated && overheatTicks > AstroFlightHandler.CORE_OVERHEAT_DURATION_TICKS - 15)) {
            int shake = (mc.player.tickCount % 2 == 0) ? 1 : -1;
            coreX += shake;
        }

        // =========================================================================
        // A) TOP BLUE BATTERY: "추가 에너지" / "출력증폭" (Extra Absorbed Energy)
        // =========================================================================
        int extraFrameColor = absorbing ? 0xFF40C4FF : (targetExtraRatio > 0.01F ? 0xFF2196F3 : 0xFF3E4C63);
        guiGraphics.fill(baseX - 1, extraY - 1, baseX + bodyW + 1, extraY + bodyH + 1, 0xCC090B10);
        guiGraphics.fill(baseX, extraY, baseX + bodyW, extraY + bodyH, extraFrameColor);
        guiGraphics.fill(baseX + 2, extraY + 2, baseX + bodyW - 2, extraY + bodyH - 2, 0xEE0A101D);

        int extraCapX = baseX + bodyW;
        int extraCapY = extraY + (bodyH - capH) / 2;
        guiGraphics.fill(extraCapX, extraCapY - 1, extraCapX + capW + 1, extraCapY + capH + 1, 0xCC090B10);
        guiGraphics.fill(extraCapX, extraCapY, extraCapX + capW, extraCapY + capH, extraFrameColor);

        int extraInnerX = baseX + 3;
        int extraInnerY = extraY + 3;
        int innerMaxW = bodyW - 6;
        int innerH = bodyH - 6;

        int extraFillW = Math.round(innerMaxW * Mth.clamp(displayedExtraRatio, 0.0F, 1.0F));
        if (extraFillW > 0) {
            guiGraphics.fill(extraInnerX, extraInnerY, extraInnerX + extraFillW, extraInnerY + innerH, 0xFF1565C0);
            guiGraphics.fill(extraInnerX, extraInnerY, extraInnerX + extraFillW, extraInnerY + 3, 0x8882B1FF);
        }
        for (int i = 1; i < 5; i++) {
            int divX = extraInnerX + (innerMaxW * i) / 5;
            guiGraphics.fill(divX, extraInnerY, divX + 1, extraInnerY + innerH, 0x88090B10);
        }
        int extraPct = Mth.clamp(Math.round(targetExtraRatio * 100.0F), 0, 100);
        String extraText = (targetExtraRatio > 0.01F) ? ("출력증폭 " + extraPct + "%") : ("추가 에너지 " + extraPct + "%");
        drawCenteredLabel(guiGraphics, mc, extraText, baseX + bodyW / 2, extraY + 5, 0xFFE3F2FD);

        // =========================================================================
        // B) BOTTOM ORANGE BATTERY: "CORE"
        // =========================================================================
        int frameColor = 0xFF5C6475;
        if (hitFlash && (mc.player.tickCount % 4 < 2)) {
            frameColor = 0xFFFF3B30;
        } else if (overheated) {
            frameColor = (mc.player.tickCount % 10 < 5) ? 0xFFFF3B30 : 0xFF8A1C1C;
        } else if (targetRatio <= 0.25F) {
            frameColor = 0xFFD9534F;
        } else if (accelMode) {
            frameColor = 0xFFFF9E2C;
        }

        guiGraphics.fill(coreX - 1, coreY - 1, coreX + bodyW + 1, coreY + bodyH + 1, 0xCC090B10);
        guiGraphics.fill(coreX, coreY, coreX + bodyW, coreY + bodyH, frameColor);
        guiGraphics.fill(coreX + 2, coreY + 2, coreX + bodyW - 2, coreY + bodyH - 2, 0xEE0D1017);

        int capX = coreX + bodyW;
        int capY = coreY + (bodyH - capH) / 2;
        guiGraphics.fill(capX, capY - 1, capX + capW + 1, capY + capH + 1, 0xCC090B10);
        guiGraphics.fill(capX, capY, capX + capW, capY + capH, frameColor);

        int innerX = coreX + 3;
        int innerY = coreY + 3;

        if (overheated) {
            float coolRatio = Mth.clamp(overheatTicks / (float) AstroFlightHandler.CORE_OVERHEAT_DURATION_TICKS, 0.0F, 1.0F);
            int coolW = Math.round(innerMaxW * coolRatio);

            guiGraphics.fill(innerX, innerY, innerX + innerMaxW, innerY + innerH, 0xFF260B0B);
            if (coolW > 0) {
                guiGraphics.fill(innerX, innerY, innerX + coolW, innerY + innerH, 0xFFD32F2F);
                guiGraphics.fill(innerX, innerY, innerX + coolW, innerY + 3, 0x66FF8A80);
            }

            float remainSec = overheatTicks / 20.0F;
            String label = String.format("GROGGY %.1fs", remainSec);
            drawCenteredLabel(guiGraphics, mc, label, coreX + bodyW / 2, coreY + 5, 0xFFFFCDD2);
        } else {
            int fillW = Math.round(innerMaxW * Mth.clamp(displayedRatio, 0.0F, 1.0F));

            int mainColor;
            int topGlossColor;
            if (targetRatio <= 0.25F) {
                mainColor = 0xFFE53935;
                topGlossColor = 0x66FF8A80;
            } else if (targetRatio <= 0.50F) {
                mainColor = 0xFFFF9800;
                topGlossColor = 0x66FFE082;
            } else if (accelMode) {
                mainColor = 0xFFFF5722;
                topGlossColor = 0x88FFCC80;
            } else {
                mainColor = 0xFFFF6D00;
                topGlossColor = 0x77FFD180;
            }

            if (fillW > 0) {
                guiGraphics.fill(innerX, innerY, innerX + fillW, innerY + innerH, mainColor);
                guiGraphics.fill(innerX, innerY, innerX + fillW, innerY + 3, topGlossColor);
            }

            for (int i = 1; i < 5; i++) {
                int divX = innerX + (innerMaxW * i) / 5;
                guiGraphics.fill(divX, innerY, divX + 1, innerY + innerH, 0x88090B10);
            }

            String label = (targetExtraRatio > 0.01F) ? "CORE MAX+" : "CORE MAX";
            drawCenteredLabel(guiGraphics, mc, label, coreX + bodyW / 2, coreY + 5, 0xFFFFFFFF);
        }

        // =========================================================================
        // C) MECHANICAL ARM STATUS BADGE NEXT TO BATTERY UI: "가드 태세" / "기계팔 ON" / "기계팔 OFF"
        // =========================================================================
        boolean braceGuard = !overheated && !accelMode && mc.player.getPersistentData().getBoolean("astrotech_brace_guard");
        int badgeBorder = braceGuard ? 0xFF40C4FF : (clawAim ? 0xFFFF9800 : 0xFF4A5364);
        int badgeBg = braceGuard ? 0xEE0A1C2E : (clawAim ? 0xEE1F1307 : 0xEE0D1017);
        int badgeTextColor = braceGuard ? 0xFFE1F5FE : (clawAim ? 0xFFFFD54F : 0xFF9AA5B8);
        String armStatusText = braceGuard ? "가드 태세" : (clawAim ? "기계팔 ON" : "기계팔 OFF");

        guiGraphics.fill(badgeX - 1, badgeY - 1, badgeX + badgeW + 1, badgeY + badgeH + 1, 0xCC090B10);
        guiGraphics.fill(badgeX, badgeY, badgeX + badgeW, badgeY + badgeH, badgeBorder);
        guiGraphics.fill(badgeX + 2, badgeY + 2, badgeX + badgeW - 2, badgeY + badgeH - 2, badgeBg);
        drawCenteredLabel(guiGraphics, mc, armStatusText, badgeX + badgeW / 2, badgeY + 5, badgeTextColor);

        // =========================================================================
        // D) CENTER-SCREEN LASER CHARGING ("- 차징중 -") & ABSORPTION ("- 흡수중 -")
        // =========================================================================
        boolean clawCharging = clawAim && mc.player.getPersistentData().getBoolean("astrotech_claw_charging");
        int cx = screenWidth / 2;
        int cy = (screenHeight / 2) + 14;

        if (overheated && targetExtraRatio > 0.01F) {
            int purgePct = Mth.clamp(Math.round(targetExtraRatio * 100.0F), 1, 100);
            int purgeColor = (mc.player.tickCount % 6 < 3) ? 0xFF40C4FF : 0xFFE1F5FE;
            drawCenteredLabel(guiGraphics, mc, "[R] 방열 해제 -" + purgePct + "%", cx, cy, purgeColor);
        } else if (clawCharging) {
            int chargeTicks = mc.player.getPersistentData().getInt("astrotech_claw_charge_ticks");
            float chargeRatio = Mth.clamp(
                    (chargeTicks + partialTick) / (float) AstroFlightHandler.CLAW_CHARGE_REQUIRED_TICKS,
                    0.0F, 1.0F
            );

            int textColor = (mc.player.tickCount % 4 < 2) ? 0xFFFFB300 : 0xFFFFF59D;
            drawCenteredLabel(guiGraphics, mc, "- 차징중 -", cx, cy, textColor);

            int barW = 64;
            int barH = 4;
            int bx = cx - barW / 2;
            int by = cy + 11;
            guiGraphics.fill(bx - 1, by - 1, bx + barW + 1, by + barH + 1, 0xCC090B10);
            guiGraphics.fill(bx, by, bx + barW, by + barH, 0xAA1E2430);
            int filled = Math.round(barW * chargeRatio);
            if (filled > 0) {
                guiGraphics.fill(bx, by, bx + filled, by + barH, 0xFFFF6D00);
                guiGraphics.fill(bx, by, bx + filled, by + 1, 0xFFFFE082);
            }
        } else if (absorbing) {
            int absorbColor = (mc.player.tickCount % 4 < 2) ? 0xFF40C4FF : 0xFFE1F5FE;
            drawCenteredLabel(guiGraphics, mc, "- 흡수중 -", cx, cy, absorbColor);

            int barW = 64;
            int barH = 4;
            int bx = cx - barW / 2;
            int by = cy + 11;
            guiGraphics.fill(bx - 1, by - 1, bx + barW + 1, by + barH + 1, 0xCC090B10);
            guiGraphics.fill(bx, by, bx + barW, by + barH, 0xAA0B1D33);
            int filled = Math.round(barW * Mth.clamp(displayedExtraRatio, 0.0F, 1.0F));
            if (filled > 0) {
                guiGraphics.fill(bx, by, bx + filled, by + barH, 0xFF2196F3);
                guiGraphics.fill(bx, by, bx + filled, by + 1, 0xFF82B1FF);
            }
        }
    };

    private static void drawCenteredLabel(GuiGraphics guiGraphics, Minecraft mc, String text, int centerX, int y, int color) {
        int textW = mc.font.width(text);
        guiGraphics.drawString(mc.font, text, centerX - textW / 2, y, color, true);
    }

    @SubscribeEvent
    public static void onRegisterGuiOverlays(RegisterGuiOverlaysEvent event) {
        event.registerAbove(VanillaGuiOverlay.HOTBAR.id(), "astro_core_battery", CORE_BATTERY_OVERLAY);
    }
}
