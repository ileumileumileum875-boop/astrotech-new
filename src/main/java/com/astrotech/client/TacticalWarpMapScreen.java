package com.astrotech.client;

import com.astrotech.init.ModSounds;
import com.astrotech.network.MapRadarRequestPacket;
import com.astrotech.network.MapWarpPacket;
import com.astrotech.network.ModNetwork;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.lwjgl.glfw.GLFW;

public class TacticalWarpMapScreen extends Screen {

    // Fixed 3000x3000 block tactical map (radius 1500 blocks from player)
    private static final int MAP_SPAN_BLOCKS = 3000;
    private static final int MAP_RADIUS = MAP_SPAN_BLOCKS / 2;
    private static final int GRID_RES = 40;

    private static int cachedCenterX = Integer.MIN_VALUE;
    private static int cachedCenterZ = Integer.MIN_VALUE;
    private static int cachedSpan = -1;
    private static int cachedRes = -1;
    private static int[] cachedColors = null;

    private int playerCenterX;
    private int playerCenterZ;
    private boolean hasTarget = false;
    private int targetX = 0;
    private int targetZ = 0;
    private long openTimeMs = 0L;
    private boolean waitingRadar = false;

    private int mapX0, mapY0, mapSize;
    private int btnX0, btnY0, btnW, btnH;

    public TacticalWarpMapScreen() {
        super(Component.literal("Astro Tactical Warp Map"));
    }

    public static void applyServerRadarData(int cx, int cz, int span, int res, int[] colors) {
        cachedCenterX = cx;
        cachedCenterZ = cz;
        cachedSpan = span;
        cachedRes = res;
        cachedColors = colors;
    }

    @Override
    protected void init() {
        super.init();
        this.openTimeMs = System.currentTimeMillis();
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) {
            this.playerCenterX = mc.player.getBlockX();
            this.playerCenterZ = mc.player.getBlockZ();
        }
        requestRadarScan();
    }

    private void requestRadarScan() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.getConnection() != null && ModNetwork.CHANNEL != null) {
            waitingRadar = true;
            ModNetwork.CHANNEL.sendToServer(new MapRadarRequestPacket(
                    playerCenterX, playerCenterZ, MAP_SPAN_BLOCKS, GRID_RES
            ));
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private float getUnfoldProgress() {
        float t = Mth.clamp((System.currentTimeMillis() - openTimeMs) / 360.0F, 0.0F, 1.0F);
        // Smooth ease-out cubic hologram unfold
        return 1.0F - (float) Math.pow(1.0F - t, 3.0);
    }

    @Override
    public void render(GuiGraphics gg, int mouseX, int mouseY, float partialTick) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) {
            this.onClose();
            return;
        }

        float unfold = getUnfoldProgress();

        // Dark translucent backdrop
        int bgAlpha = Math.round(0x55 * unfold);
        gg.fill(0, 0, this.width, this.height, (bgAlpha << 24) | 0x040A14);

        mapSize = Math.min(this.width - 70, Math.min(this.height - 96, 250));
        if (mapSize < 120) mapSize = 120;
        int fullCx = this.width / 2;
        int fullCy = this.height / 2 - 8;

        int fullX0 = fullCx - mapSize / 2;
        int fullY0 = fullCy - mapSize / 2;
        int fullX1 = fullX0 + mapSize;
        int fullY1 = fullY0 + mapSize;

        mapX0 = fullX0;
        mapY0 = fullY0;

        // Horizontal unfold animation bounds (starts as a sleek glowing vertical center line and widens!)
        int panelPad = 10;
        int fullPanelHalfW = (mapSize / 2) + panelPad;
        int curPanelHalfW = Math.max(2, Math.round(fullPanelHalfW * unfold));
        int curPx0 = fullCx - curPanelHalfW;
        int curPx1 = fullCx + curPanelHalfW;
        int curPy0 = fullY0 - 24;
        int curPy1 = fullY1 + 36;

        // Outer glass hologram panel
        gg.fill(curPx0, curPy0, curPx1, curPy1, 0xCC081322);
        drawBorder(gg, curPx0, curPy0, curPx1, curPy1, 0xDD6AC2FF);

        // Glowing leading edges while unfolding
        if (unfold < 0.99F) {
            gg.fill(curPx0, curPy0, curPx0 + 2, curPy1, 0xFF9CD4FF);
            gg.fill(curPx1 - 2, curPy0, curPx1, curPy1, 0xFF9CD4FF);
            return;
        }

        // Title bar
        gg.drawString(this.font, "ASTRO TACTICAL MAP (3000x3000)", fullX0, fullY0 - 15, 0xFF9CD4FF, true);
        String posLabel = String.format("POS %d, %d", mc.player.getBlockX(), mc.player.getBlockZ());
        gg.drawString(this.font, posLabel, fullX1 - this.font.width(posLabel), fullY0 - 15, 0xCC7FC8FF, true);

        // Map background
        gg.fill(fullX0, fullY0, fullX1, fullY1, 0xDD07121F);

        // Render terrain radar (both visited & unvisited areas inside 3000x3000!)
        if (cachedColors != null && cachedRes > 0) {
            for (int gy = 0; gy < cachedRes; gy++) {
                int y0 = fullY0 + Math.floorDiv(gy * mapSize, cachedRes);
                int y1 = fullY0 + Math.floorDiv((gy + 1) * mapSize, cachedRes);
                if (y1 <= y0) y1 = y0 + 1;
                for (int gx = 0; gx < cachedRes; gx++) {
                    int x0 = fullX0 + Math.floorDiv(gx * mapSize, cachedRes);
                    int x1 = fullX0 + Math.floorDiv((gx + 1) * mapSize, cachedRes);
                    if (x1 <= x0) x1 = x0 + 1;
                    gg.fill(x0, y0, x1, y1, cachedColors[gy * cachedRes + gx]);
                }
            }
        } else {
            gg.drawString(this.font, "SCANNING TERRAIN...", fullCx - this.font.width("SCANNING TERRAIN...") / 2, fullCy - 4, 0xAA7FC8FF, true);
        }

        // Subtle horizontal hologram scanlines
        for (int sy = fullY0; sy < fullY1; sy += 6) {
            gg.fill(fullX0, sy, fullX1, sy + 1, 0x109CD4FF);
        }

        // Radar grid & range circles
        for (int i = 1; i < 4; i++) {
            int gx = fullX0 + (mapSize * i) / 4;
            int gy = fullY0 + (mapSize * i) / 4;
            gg.fill(gx, fullY0, gx + 1, fullY1, 0x337FC8FF);
            gg.fill(fullX0, gy, fullX1, gy + 1, 0x337FC8FF);
        }
        drawCircleOutline(gg, fullCx, fullCy, mapSize * 0.25F, 0x557FC8FF);
        drawCircleOutline(gg, fullCx, fullCy, mapSize * 0.46F, 0x557FC8FF);

        // Map frame & compass markers
        drawBorder(gg, fullX0, fullY0, fullX1, fullY1, 0xEE7FC8FF);
        gg.drawString(this.font, "N", fullCx - 2, fullY0 + 3, 0xFFFFFFFF, true);
        gg.drawString(this.font, "S", fullCx - 2, fullY1 - 10, 0xBB9CD4FF, true);
        gg.drawString(this.font, "W", fullX0 + 4, fullCy - 4, 0xBB9CD4FF, true);
        gg.drawString(this.font, "E", fullX1 - 9, fullCy - 4, 0xBB9CD4FF, true);

        // Selected warp target pin & trajectory line
        if (hasTarget) {
            float sx = worldToScreenX(targetX);
            float sz = worldToScreenZ(targetZ);
            drawLine(gg, fullCx, fullCy, sx, sz, 1.5F, 0xDDFF9F0A);
            int ix = Math.round(sx);
            int iz = Math.round(sz);
            drawCircleOutline(gg, ix, iz, 6.0F, 0xFFFFB74D);
            gg.fill(ix - 2, iz - 2, ix + 3, iz + 3, 0xFFFF6D00);
        }

        // Hover coordinate preview
        if (mouseX >= fullX0 && mouseX <= fullX1 && mouseY >= fullY0 && mouseY <= fullY1) {
            int hx = screenToWorldX(mouseX);
            int hz = screenToWorldZ(mouseY);
            gg.fill(mouseX - 5, mouseY, mouseX + 6, mouseY + 1, 0x77FFFFFF);
            gg.fill(mouseX, mouseY - 5, mouseX + 1, mouseY + 6, 0x77FFFFFF);
            String hoverTxt = String.format("X:%d  Z:%d", hx, hz);
            gg.drawString(this.font, hoverTxt, fullX0 + 4, fullY1 - 11, 0xEECAE8FF, true);
        }

        // Clearly visible player marker drawn LAST on top of everything!
        float playerSx = worldToScreenX(mc.player.getBlockX());
        float playerSz = worldToScreenZ(mc.player.getBlockZ());
        int px = Math.round(Mth.clamp(playerSx, fullX0 + 4, fullX1 - 4));
        int pz = Math.round(Mth.clamp(playerSz, fullY0 + 4, fullY1 - 4));
        float pulseR = 6.5F + (float) Math.sin(System.currentTimeMillis() / 180.0) * 1.5F;
        drawCircleOutline(gg, px, pz, pulseR, 0xFF40E0FF);
        drawPlayerArrow(gg, px, pz, mc.player.getYRot());
        // Crisp center dot & YOU label
        gg.fill(px - 2, pz - 2, px + 3, pz + 3, 0xFFFFFFFF);
        gg.fill(px - 1, pz - 1, px + 2, pz + 2, 0xFF00E5FF);
        gg.drawString(this.font, "YOU", px - this.font.width("YOU") / 2, pz + 8, 0xFF80F0FF, true);

        // Bottom info + [WARP] button (ONLY clickable action!)
        int infoY = fullY1 + 8;
        if (hasTarget) {
            double dist = Math.hypot(targetX - mc.player.getBlockX(), targetZ - mc.player.getBlockZ());
            String info = String.format("TARGET  X:%d  Z:%d  (%.0f M)", targetX, targetZ, dist);
            gg.drawString(this.font, info, fullX0, infoY + 4, 0xFFFFE0A0, true);
        } else {
            gg.drawString(this.font, "LEFT-CLICK MAP -> PRESS WARP", fullX0, infoY + 4, 0xCC9CD4FF, true);
        }

        btnW = 68;
        btnH = 18;
        btnX0 = fullX1 - btnW;
        btnY0 = infoY;
        boolean hoveredBtn = mouseX >= btnX0 && mouseX <= btnX0 + btnW && mouseY >= btnY0 && mouseY <= btnY0 + btnH;
        int btnBg = hasTarget ? (hoveredBtn ? 0xEEFF8F00 : 0xCCDD6C00) : 0x661C2E45;
        int btnBorder = hasTarget ? 0xFFFFD180 : 0x66557799;
        gg.fill(btnX0, btnY0, btnX0 + btnW, btnY0 + btnH, btnBg);
        drawBorder(gg, btnX0, btnY0, btnX0 + btnW, btnY0 + btnH, btnBorder);
        String btnLabel = "WARP";
        gg.drawString(this.font, btnLabel, btnX0 + (btnW - this.font.width(btnLabel)) / 2, btnY0 + 5,
                hasTarget ? 0xFFFFFFFF : 0x889AA5B8, true);

        super.render(gg, mouseX, mouseY, partialTick);
    }

    private int screenToWorldX(double sx) {
        float norm = (float) (sx - mapX0) / mapSize; // 0..1
        return playerCenterX - MAP_RADIUS + Math.round(norm * MAP_SPAN_BLOCKS);
    }

    private int screenToWorldZ(double sy) {
        float norm = (float) (sy - mapY0) / mapSize; // 0..1
        return playerCenterZ - MAP_RADIUS + Math.round(norm * MAP_SPAN_BLOCKS);
    }

    private float worldToScreenX(int wx) {
        float norm = (wx - (playerCenterX - MAP_RADIUS)) / (float) MAP_SPAN_BLOCKS;
        return mapX0 + norm * mapSize;
    }

    private float worldToScreenZ(int wz) {
        float norm = (wz - (playerCenterZ - MAP_RADIUS)) / (float) MAP_SPAN_BLOCKS;
        return mapY0 + norm * mapSize;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (getUnfoldProgress() < 0.99F) return true;

        // ONLY Left-Click works: select target OR press [WARP] button
        if (button != 0) {
            return super.mouseClicked(mouseX, mouseY, button);
        }

        // Click [WARP] button
        if (hasTarget && mouseX >= btnX0 && mouseX <= btnX0 + btnW && mouseY >= btnY0 && mouseY <= btnY0 + btnH) {
            executeWarp();
            return true;
        }

        // Left-Click inside map area: set target pin ONLY (no instant warp, no double-click warp!)
        if (mouseX >= mapX0 && mouseX <= mapX0 + mapSize && mouseY >= mapY0 && mouseY <= mapY0 + mapSize) {
            targetX = screenToWorldX(mouseX);
            targetZ = screenToWorldZ(mouseY);
            hasTarget = true;
            return true;
        }

        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        // Enter key warp intentionally removed! Only M / ESC close the map.
        if (keyCode == GLFW.GLFW_KEY_M || keyCode == GLFW.GLFW_KEY_ESCAPE) {
            this.onClose();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    private void executeWarp() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || !hasTarget) return;

        // Play custom loud warp sound ONLY when performing a Map Warp leap!
        if (ModSounds.WARP_CTRL_BURST.isPresent()) {
            for (int s = 0; s < 6; s++) {
                mc.level.playLocalSound(mc.player.getX(), mc.player.getY() + 1.0, mc.player.getZ(),
                        ModSounds.WARP_CTRL_BURST.get(), SoundSource.MASTER, 4.0F, 1.0F, false);
            }
        }

        if (mc.getConnection() != null && ModNetwork.CHANNEL != null) {
            ModNetwork.CHANNEL.sendToServer(new MapWarpPacket(targetX, targetZ));
        }
        this.onClose();
    }

    private static void drawBorder(GuiGraphics gg, int x0, int y0, int x1, int y1, int color) {
        gg.fill(x0, y0, x1, y0 + 1, color);
        gg.fill(x0, y1 - 1, x1, y1, color);
        gg.fill(x0, y0, x0 + 1, y1, color);
        gg.fill(x1 - 1, y0, x1, y1, color);
    }

    private static void drawPlayerArrow(GuiGraphics gg, float cx, float cy, float yawDeg) {
        float rad = (yawDeg + 180.0F) * Mth.DEG_TO_RAD;
        float fx = -Mth.sin(rad);
        float fz = Mth.cos(rad);
        float rx = -fz;
        float rz = fx;
        float tipX = cx + fx * 10.0F;
        float tipY = cy - fz * 10.0F;
        float leftX = cx - fx * 3.0F - rx * 4.5F;
        float leftY = cy + fz * 3.0F + rz * 4.5F;
        float rightX = cx - fx * 3.0F + rx * 4.5F;
        float rightY = cy + fz * 3.0F - rz * 4.5F;

        Matrix4f mat = gg.pose().last().pose();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableCull();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        Tesselator tess = Tesselator.getInstance();
        BufferBuilder buf = tess.getBuilder();
        buf.begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);
        buf.vertex(mat, tipX, tipY, 0.0F).color(1.0F, 1.0F, 1.0F, 1.0F).endVertex();
        buf.vertex(mat, leftX, leftY, 0.0F).color(0.25F, 0.90F, 1.0F, 0.95F).endVertex();
        buf.vertex(mat, rightX, rightY, 0.0F).color(0.25F, 0.90F, 1.0F, 0.95F).endVertex();
        tess.end();
        RenderSystem.enableCull();
        RenderSystem.disableBlend();
    }

    private static void drawCircleOutline(GuiGraphics gg, float cx, float cy, float radius, int argb) {
        float a = ((argb >> 24) & 0xFF) / 255.0F;
        float r = ((argb >> 16) & 0xFF) / 255.0F;
        float g = ((argb >> 8) & 0xFF) / 255.0F;
        float b = (argb & 0xFF) / 255.0F;

        Matrix4f mat = gg.pose().last().pose();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableCull();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        Tesselator tess = Tesselator.getInstance();
        BufferBuilder buf = tess.getBuilder();
        buf.begin(VertexFormat.Mode.DEBUG_LINE_STRIP, DefaultVertexFormat.POSITION_COLOR);
        int segs = 40;
        for (int i = 0; i <= segs; i++) {
            float ang = (float) (i * 2.0 * Math.PI / segs);
            buf.vertex(mat, cx + Mth.cos(ang) * radius, cy + Mth.sin(ang) * radius, 0.0F).color(r, g, b, a).endVertex();
        }
        tess.end();
        RenderSystem.enableCull();
        RenderSystem.disableBlend();
    }

    private static void drawLine(GuiGraphics gg, float x0, float y0, float x1, float y1, float thickness, int argb) {
        float a = ((argb >> 24) & 0xFF) / 255.0F;
        float r = ((argb >> 16) & 0xFF) / 255.0F;
        float g = ((argb >> 8) & 0xFF) / 255.0F;
        float b = (argb & 0xFF) / 255.0F;

        float dx = x1 - x0;
        float dy = y1 - y0;
        float len = (float) Math.hypot(dx, dy);
        if (len < 1.0E-3F) return;
        float nx = -dy / len * (thickness * 0.5F);
        float ny = dx / len * (thickness * 0.5F);

        Matrix4f mat = gg.pose().last().pose();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableCull();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        Tesselator tess = Tesselator.getInstance();
        BufferBuilder buf = tess.getBuilder();
        buf.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        buf.vertex(mat, x0 - nx, y0 - ny, 0.0F).color(r, g, b, a).endVertex();
        buf.vertex(mat, x1 - nx, y1 - ny, 0.0F).color(r, g, b, a).endVertex();
        buf.vertex(mat, x1 + nx, y1 + ny, 0.0F).color(r, g, b, a).endVertex();
        buf.vertex(mat, x0 + nx, y0 + ny, 0.0F).color(r, g, b, a).endVertex();
        tess.end();
        RenderSystem.enableCull();
        RenderSystem.disableBlend();
    }
}
