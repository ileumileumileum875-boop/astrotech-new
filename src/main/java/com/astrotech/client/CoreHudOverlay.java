package com.astrotech.client;

import com.astrotech.AstroTechMod;
import com.astrotech.event.AstroFlightHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import net.minecraftforge.client.gui.overlay.IGuiOverlay;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = AstroTechMod.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public class CoreHudOverlay {

    private static float displayedRatio = 1.0F;

    public static final IGuiOverlay CORE_BATTERY_OVERLAY = (gui, guiGraphics, partialTick, screenWidth, screenHeight) -> {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.options.hideGui) return;
        if (!AstroFlightHandler.isWearingSuit(mc.player)) {
            displayedRatio = 1.0F;
            return;
        }

        float targetRatio = ClientEvents.ForgeBusEvents.getClientCoreEnergyRatio();
        boolean overheated = ClientEvents.ForgeBusEvents.isClientCoreOverheated();
        int overheatTicks = ClientEvents.ForgeBusEvents.getClientOverheatTicks();
        boolean hitFlash = ClientEvents.ForgeBusEvents.isClientCoreHitFlash();
        boolean accelMode = mc.player.getPersistentData().getBoolean("astrotech_boost");

        if (overheated) {
            displayedRatio = 0.0F;
        } else {
            displayedRatio = Mth.lerp(0.28F, displayedRatio, targetRatio);
        }

        int bodyW = 78;
        int bodyH = 18;
        int capW = 4;
        int capH = 8;

        int x = Math.min(screenWidth - bodyW - capW - 8, (screenWidth / 2) + 100);
        int y = screenHeight - 23;

        if (hitFlash || (overheated && overheatTicks > AstroFlightHandler.CORE_OVERHEAT_DURATION_TICKS - 15)) {
            int shake = (mc.player.tickCount % 2 == 0) ? 1 : -1;
            x += shake;
        }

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

        // 1) Outer dark shadow + metallic casing + dark inner cavity
        guiGraphics.fill(x - 1, y - 1, x + bodyW + 1, y + bodyH + 1, 0xCC090B10);
        guiGraphics.fill(x, y, x + bodyW, y + bodyH, frameColor);
        guiGraphics.fill(x + 2, y + 2, x + bodyW - 2, y + bodyH - 2, 0xEE0D1017);

        // 2) Positive (+) battery terminal cap on the right
        int capX = x + bodyW;
        int capY = y + (bodyH - capH) / 2;
        guiGraphics.fill(capX, capY - 1, capX + capW + 1, capY + capH + 1, 0xCC090B10);
        guiGraphics.fill(capX, capY, capX + capW, capY + capH, frameColor);

        int innerX = x + 3;
        int innerY = y + 3;
        int innerMaxW = bodyW - 6;
        int innerH = bodyH - 6;

        if (overheated) {
            float coolRatio = Mth.clamp(overheatTicks / (float) AstroFlightHandler.CORE_OVERHEAT_DURATION_TICKS, 0.0F, 1.0F);
            int coolW = Math.round(innerMaxW * coolRatio);

            guiGraphics.fill(innerX, innerY, innerX + innerMaxW, innerY + innerH, 0xFF260B0B);
            if (coolW > 0) {
                guiGraphics.fill(innerX, innerY, innerX + coolW, innerY + innerH, 0xFFD32F2F);
                guiGraphics.fill(innerX, innerY, innerX + coolW, innerY + 3, 0x66FF8A80);
            }

            float remainSec = overheatTicks / 20.0F;
            String label = String.format("OVERHEAT %.1fs", remainSec);
            drawCenteredLabel(guiGraphics, mc, label, x + bodyW / 2, y + 5, 0xFFFFCDD2);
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

            int pct = Mth.clamp(Math.round(targetRatio * 100.0F), 0, 100);
            String label = "CORE " + pct + "%";
            drawCenteredLabel(guiGraphics, mc, label, x + bodyW / 2, y + 5, 0xFFFFFFFF);
        }

        // 3) Locked-On Target Plate right above the CORE battery when Alt Lock-On is active
        LivingEntity lockedTarget = ClientEvents.ForgeBusEvents.getLockedTargetEntity();
        if (lockedTarget != null && lockedTarget.isAlive() && !overheated) {
            int lockW = bodyW + capW;
            int lockH = 16;
            int lockX = x;
            int lockY = y - lockH - 4;

            guiGraphics.fill(lockX - 1, lockY - 1, lockX + lockW + 1, lockY + lockH + 1, 0xCC090B10);
            guiGraphics.fill(lockX, lockY, lockX + lockW, lockY + lockH, 0xFFFF8F00);
            guiGraphics.fill(lockX + 1, lockY + 1, lockX + lockW - 1, lockY + lockH - 1, 0xEE11131A);

            float maxHp = Math.max(1.0F, lockedTarget.getMaxHealth());
            float hpRatio = Mth.clamp(lockedTarget.getHealth() / maxHp, 0.0F, 1.0F);
            int hpBarMaxW = lockW - 4;
            int hpBarW = Math.round(hpBarMaxW * hpRatio);
            guiGraphics.fill(lockX + 2, lockY + lockH - 4, lockX + 2 + hpBarMaxW, lockY + lockH - 2, 0xFF2B1212);
            if (hpBarW > 0) {
                guiGraphics.fill(lockX + 2, lockY + lockH - 4, lockX + 2 + hpBarW, lockY + lockH - 2, 0xFFFF5252);
            }

            int distBlocks = Math.round(mc.player.distanceTo(lockedTarget));
            String rawName = lockedTarget.getName().getString();
            if (rawName.length() > 7) {
                rawName = rawName.substring(0, 7);
            }
            String lockText = "LOCK " + rawName + " " + distBlocks + "m";
            drawCenteredLabel(guiGraphics, mc, lockText, lockX + lockW / 2, lockY + 2, 0xFFFFD54F);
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
