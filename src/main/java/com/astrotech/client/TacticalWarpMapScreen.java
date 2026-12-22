package com.astrotech.client;

import com.astrotech.init.ModSounds;
import com.astrotech.network.MapRadarRequestPacket;
import com.astrotech.network.MapWarpPacket;
import com.astrotech.network.ModNetwork;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.lwjgl.glfw.GLFW;

public class TacticalWarpMapScreen extends Screen {

    // Zoom span levels in blocks (MAXIMUM is 2000 blocks)
    private static final int[] ZOOM_SPANS = {250, 500, 1000, 1500, 2000};
    private static final int MAX_SPAN_BLOCKS = 2000;
    private static final int RADAR_GRID_RES = 24;  // 24x24 ultra-fast scan (576 samples only, instant response)
    private static final int TEXTURE_RES = 128;    // 128x128 lightweight texture (16x faster than 512px)

    // Shared latest server radar data
    private static int cachedCenterX = Integer.MIN_VALUE;
    private static int cachedCenterZ = Integer.MIN_VALUE;
    private static int cachedSpan = -1;
    private static int cachedRes = -1;
    private static int cachedSeaLevel = 63;
    private static int cachedRequestId = -1;
    private static int[] cachedColors = null;
    private static short[] cachedHeights = null;
    private static int radarDataVersion = 0;

    private static int nextRequestId = 1;

    private int zoomIndex = ZOOM_SPANS.length - 1; // Default open at 2000x2000
    private int playerCenterX;
    private int playerCenterZ;
    private boolean hasTarget = false;
    private int targetX = 0;
    private int targetZ = 0;
    private long openTimeMs = 0L;
    private int lastBuiltVersion = -1;
    private boolean isScanning = false;

    // GPU DynamicTexture for crisp 1024x1024 rendering
    private DynamicTexture mapTexture = null;
    private ResourceLocation mapTextureLoc = null;

    private int mapX0, mapY0, mapSize;
    private int btnX0, btnY0, btnW, btnH;

    public TacticalWarpMapScreen() {
        super(Component.literal("Astro Tactical Warp Map"));
    }

    public static void applyServerRadarData(int cx, int cz, int span, int res,
                                            int reqId, int seaLevel, int[] colors, short[] heights) {
        if (reqId < cachedRequestId) return; // Ignore stale out-of-order response
        cachedCenterX = cx;
        cachedCenterZ = cz;
        cachedSpan = span;
        cachedRes = res;
        cachedSeaLevel = seaLevel;
        cachedRequestId = reqId;
        cachedColors = colors;
        cachedHeights = heights;
        radarDataVersion++;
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
        boolean cacheValid = cachedColors != null && cachedHeights != null
                && cachedSpan == getCurrentSpan()
                && Math.abs(playerCenterX - cachedCenterX) < 32
                && Math.abs(playerCenterZ - cachedCenterZ) < 32;
        if (cachedColors != null && cachedHeights != null) {
            rebuildHighResTexture();
        }
        if (!cacheValid) {
            requestRadarScan();
        }
    }

    private int getCurrentSpan() {
        return ZOOM_SPANS[zoomIndex];
    }

    private void requestRadarScan() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.getConnection() != null && ModNetwork.CHANNEL != null) {
            int reqId = nextRequestId++;
            isScanning = true;
            ModNetwork.CHANNEL.sendToServer(new MapRadarRequestPacket(
                    playerCenterX, playerCenterZ, getCurrentSpan(), RADAR_GRID_RES, reqId
            ));
        }
    }

    /**
     * Builds a smooth 1024x1024 NativeImage texture from the server terrain & elevation grid
     * using bilinear interpolation, NW directional hillshading, and crisp contour lines.
     */
    private void rebuildHighResTexture() {
        if (cachedColors == null || cachedHeights == null || cachedRes < 2) return;

        int res = cachedRes;
        int sea = cachedSeaLevel;
        int[] cols = cachedColors;
        short[] hts = cachedHeights;

        if (mapTexture == null) {
            mapTexture = new DynamicTexture(TEXTURE_RES, TEXTURE_RES, false);
            mapTexture.setFilter(true, false);
            mapTextureLoc = Minecraft.getInstance().getTextureManager()
                    .register("astrotech_tactical_map_hd", mapTexture);
        }

        NativeImage img = mapTexture.getPixels();
        if (img == null) return;

        float maxCoord = (float) (res - 1);
        float invTex = 1.0F / (float) (TEXTURE_RES - 1);
        // Contour spacing scales nicely with zoom level
        float contourStep = cachedSpan >= 2000 ? 16.0F : (cachedSpan >= 900 ? 10.0F : 6.0F);
        float shadeScale = cachedSpan >= 2000 ? 0.042F : (cachedSpan >= 900 ? 0.060F : 0.085F);

        for (int py = 0; py < TEXTURE_RES; py++) {
            float fy = (py * invTex) * maxCoord;
            int y0 = (int) fy;
            int y1 = Math.min(res - 1, y0 + 1);
            float ty = fy - y0;
            int row0 = y0 * res;
            int row1 = y1 * res;

            for (int px = 0; px < TEXTURE_RES; px++) {
                float fx = (px * invTex) * maxCoord;
                int x0 = (int) fx;
                int x1 = Math.min(res - 1, x0 + 1);
                float tx = fx - x0;

                int i00 = row0 + x0;
                int i10 = row0 + x1;
                int i01 = row1 + x0;
                int i11 = row1 + x1;

                // Bilinear height interpolation
                float h00 = hts[i00];
                float h10 = hts[i10];
                float h01 = hts[i01];
                float h11 = hts[i11];
                float hTop = h00 + (h10 - h00) * tx;
                float hBot = h01 + (h11 - h01) * tx;
                float h = hTop + (hBot - hTop) * ty;

                // Bilinear RGB color interpolation
                int c00 = cols[i00], c10 = cols[i10], c01 = cols[i01], c11 = cols[i11];
                float r0 = ((c00 >> 16) & 0xFF) * (1.0F - tx) + ((c10 >> 16) & 0xFF) * tx;
                float r1 = ((c01 >> 16) & 0xFF) * (1.0F - tx) + ((c11 >> 16) & 0xFF) * tx;
                float g0 = ((c00 >> 8) & 0xFF) * (1.0F - tx) + ((c10 >> 8) & 0xFF) * tx;
                float g1 = ((c01 >> 8) & 0xFF) * (1.0F - tx) + ((c11 >> 8) & 0xFF) * tx;
                float b0 = (c00 & 0xFF) * (1.0F - tx) + (c10 & 0xFF) * tx;
                float b1 = (c01 & 0xFF) * (1.0F - tx) + (c11 & 0xFF) * tx;

                float r = r0 + (r1 - r0) * ty;
                float g = g0 + (g1 - g0) * ty;
                float b = b0 + (b1 - b0) * ty;

                // Ultra-lightweight tint (just enough to clearly distinguish land vs water & biomes)
                float hBias = Mth.clamp((h - sea) / 140.0F, -0.22F, 0.25F);
                r = r * (0.85F + hBias * 0.30F) + 8.0F;
                g = g * (0.92F + hBias * 0.25F) + 16.0F;
                b = b * (1.00F + hBias * 0.20F) + 28.0F;

                int ri = Mth.clamp(Math.round(r), 0, 255);
                int gi = Mth.clamp(Math.round(g), 0, 255);
                int bi = Mth.clamp(Math.round(b), 0, 255);

                // NativeImage uses ABGR format
                int abgr = (0xE8 << 24) | (bi << 16) | (gi << 8) | ri;
                img.setPixelRGBA(px, py, abgr);
            }
        }

        mapTexture.upload();
        lastBuiltVersion = radarDataVersion;
        if (cachedSpan == getCurrentSpan()) {
            isScanning = false;
        }
    }

    @Override
    public void removed() {
        super.removed();
        releaseTexture();
    }

    private void releaseTexture() {
        if (mapTextureLoc != null) {
            Minecraft.getInstance().getTextureManager().release(mapTextureLoc);
            mapTextureLoc = null;
        }
        if (mapTexture != null) {
            mapTexture.close();
            mapTexture = null;
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private float getUnfoldProgress() {
        float t = Mth.clamp((System.currentTimeMillis() - openTimeMs) / 360.0F, 0.0F, 1.0F);
        return 1.0F - (float) Math.pow(1.0F - t, 3.0);
    }

    @Override
    public void render(GuiGraphics gg, int mouseX, int mouseY, float partialTick) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) {
            this.onClose();
            return;
        }

        if (cachedColors != null && cachedHeights != null && lastBuiltVersion != radarDataVersion) {
            rebuildHighResTexture();
        }

        float unfold = getUnfoldProgress();

        // Dark translucent backdrop
        int bgAlpha = Math.round(0x55 * unfold);
        gg.fill(0, 0, this.width, this.height, (bgAlpha << 24) | 0x040A14);

        mapSize = Math.min(this.width - 70, Math.min(this.height - 96, 260));
        if (mapSize < 120) mapSize = 120;
        int fullCx = this.width / 2;
        int fullCy = this.height / 2 - 8;

        int fullX0 = fullCx - mapSize / 2;
        int fullY0 = fullCy - mapSize / 2;
        int fullX1 = fullX0 + mapSize;
        int fullY1 = fullY0 + mapSize;

        mapX0 = fullX0;
        mapY0 = fullY0;

        // Horizontal unfold animation
        int panelPad = 10;
        int fullPanelHalfW = (mapSize / 2) + panelPad;
        int curPanelHalfW = Math.max(2, Math.round(fullPanelHalfW * unfold));
        int curPx0 = fullCx - curPanelHalfW;
        int curPx1 = fullCx + curPanelHalfW;
        int curPy0 = fullY0 - 24;
        int curPy1 = fullY1 + 36;

        gg.fill(curPx0, curPy0, curPx1, curPy1, 0xCC081322);
        drawBorder(gg, curPx0, curPy0, curPx1, curPy1, 0xDD6AC2FF);

        if (unfold < 0.99F) {
            gg.fill(curPx0, curPy0, curPx0 + 2, curPy1, 0xFF9CD4FF);
            gg.fill(curPx1 - 2, curPy0, curPx1, curPy1, 0xFF9CD4FF);
            return;
        }

        int curSpan = getCurrentSpan();

        // Title bar with live zoom span & HD indicator
        String title = String.format("ASTRO TACTICAL MAP (%dx%d)", curSpan, curSpan);
        gg.drawString(this.font, title, fullX0, fullY0 - 15, 0xFF9CD4FF, true);
        String zoomLabel = isScanning ? "SCANNING..." : "FAST 24x24";
        gg.drawString(this.font, zoomLabel, fullX1 - this.font.width(zoomLabel), fullY0 - 15,
                isScanning ? 0xFFFFD180 : 0xCC7FC8FF, true);

        // Map background
        gg.fill(fullX0, fullY0, fullX1, fullY1, 0xDD07121F);

        // Render high-resolution 1024x1024 DynamicTexture (with instant UV crop while zooming!)
        if (mapTextureLoc != null && cachedSpan > 0) {
            float u0 = 0.0F, v0 = 0.0F, u1 = 1.0F, v1 = 1.0F;
            if (curSpan != cachedSpan) {
                float ratio = (float) curSpan / (float) cachedSpan;
                float dcx = (float) (playerCenterX - cachedCenterX) / (float) cachedSpan;
                float dcz = (float) (playerCenterZ - cachedCenterZ) / (float) cachedSpan;
                float half = ratio * 0.5F;
                u0 = Mth.clamp(0.5F + dcx - half, 0.0F, 1.0F);
                u1 = Mth.clamp(0.5F + dcx + half, 0.0F, 1.0F);
                v0 = Mth.clamp(0.5F + dcz - half, 0.0F, 1.0F);
                v1 = Mth.clamp(0.5F + dcz + half, 0.0F, 1.0F);
            }
            drawTexturedQuad(gg, mapTextureLoc, fullX0, fullY0, fullX1, fullY1, u0, v0, u1, v1);
        } else {
            String scanTxt = "SCANNING TERRAIN...";
            gg.drawString(this.font, scanTxt, fullCx - this.font.width(scanTxt) / 2, fullCy - 4, 0xAA7FC8FF, true);
        }

        // Subtle radar grid & range rings
        for (int i = 1; i < 4; i++) {
            int gx = fullX0 + (mapSize * i) / 4;
            int gy = fullY0 + (mapSize * i) / 4;
            gg.fill(gx, fullY0, gx + 1, fullY1, 0x267FC8FF);
            gg.fill(fullX0, gy, fullX1, gy + 1, 0x267FC8FF);
        }
        drawCircleOutline(gg, fullCx, fullCy, mapSize * 0.25F, 0x447FC8FF);
        drawCircleOutline(gg, fullCx, fullCy, mapSize * 0.46F, 0x447FC8FF);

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
            if (sx >= fullX0 && sx <= fullX1 && sz >= fullY0 && sz <= fullY1) {
                drawLine(gg, fullCx, fullCy, sx, sz, 1.5F, 0xDDFF9F0A);
                int ix = Math.round(sx);
                int iz = Math.round(sz);
                drawCircleOutline(gg, ix, iz, 6.0F, 0xFFFFB74D);
                gg.fill(ix - 2, iz - 2, ix + 3, iz + 3, 0xFFFF6D00);
            }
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

        // (0, 0) Origin marker: show directly if inside map, or draw an edge arrow pointing to it if outside!
        float originSx = worldToScreenX(0);
        float originSz = worldToScreenZ(0);
        boolean originVisible = originSx >= fullX0 + 6 && originSx <= fullX1 - 6
                && originSz >= fullY0 + 6 && originSz <= fullY1 - 6;
        if (originVisible) {
            int ox = Math.round(originSx);
            int oz = Math.round(originSz);
            drawCircleOutline(gg, ox, oz, 5.0F, 0xFF76FF03);
            gg.fill(ox - 4, oz, ox + 5, oz + 1, 0xFF76FF03);
            gg.fill(ox, oz - 4, ox + 1, oz + 5, 0xFF76FF03);
            String oLbl = "0,0";
            gg.drawString(this.font, oLbl, ox - this.font.width(oLbl) / 2, oz - 13, 0xFFB2FF59, true);
        } else {
            float dx = originSx - fullCx;
            float dy = originSz - fullCy;
            float maxHalf = (mapSize * 0.5F) - 9.0F;
            float scale = Math.min(
                    Math.abs(dx) > 1.0E-4F ? maxHalf / Math.abs(dx) : Float.MAX_VALUE,
                    Math.abs(dy) > 1.0E-4F ? maxHalf / Math.abs(dy) : Float.MAX_VALUE
            );
            float ex = fullCx + dx * scale;
            float ey = fullCy + dy * scale;
            float ang = (float) Math.atan2(dy, dx);
            drawEdgeArrow(gg, ex, ey, ang, 0xFF76FF03);
            String oLbl = "0,0";
            int lw = this.font.width(oLbl);
            int tx = Mth.clamp(Math.round(ex - Mth.cos(ang) * 14.0F) - lw / 2, fullX0 + 3, fullX1 - lw - 3);
            int ty = Mth.clamp(Math.round(ey - Mth.sin(ang) * 14.0F) - 4, fullY0 + 3, fullY1 - 11);
            gg.drawString(this.font, oLbl, tx, ty, 0xFFB2FF59, true);
        }

        // Player marker on top of everything
        float playerSx = worldToScreenX(mc.player.getBlockX());
        float playerSz = worldToScreenZ(mc.player.getBlockZ());
        int px = Math.round(Mth.clamp(playerSx, fullX0 + 4, fullX1 - 4));
        int pz = Math.round(Mth.clamp(playerSz, fullY0 + 4, fullY1 - 4));
        float pulseR = 6.5F + (float) Math.sin(System.currentTimeMillis() / 180.0) * 1.5F;
        drawCircleOutline(gg, px, pz, pulseR, 0xFF40E0FF);
        drawPlayerArrow(gg, px, pz, mc.player.getYRot());
        gg.fill(px - 2, pz - 2, px + 3, pz + 3, 0xFFFFFFFF);
        gg.fill(px - 1, pz - 1, px + 2, pz + 2, 0xFF00E5FF);
        gg.drawString(this.font, "YOU", px - this.font.width("YOU") / 2, pz + 8, 0xFF80F0FF, true);

        // Bottom info + [WARP] button
        int infoY = fullY1 + 8;
        if (hasTarget) {
            double dist = Math.hypot(targetX - mc.player.getBlockX(), targetZ - mc.player.getBlockZ());
            String info = String.format("TARGET X:%d Z:%d (%.0fM)", targetX, targetZ, dist);
            gg.drawString(this.font, info, fullX0, infoY + 4, 0xFFFFE0A0, true);
        } else {
            gg.drawString(this.font, "WHEEL: ZOOM  |  LEFT-CLICK -> WARP", fullX0, infoY + 4, 0xCC9CD4FF, true);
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
        int span = getCurrentSpan();
        int half = span / 2;
        float norm = (float) (sx - mapX0) / mapSize;
        return playerCenterX - half + Math.round(norm * span);
    }

    private int screenToWorldZ(double sy) {
        int span = getCurrentSpan();
        int half = span / 2;
        float norm = (float) (sy - mapY0) / mapSize;
        return playerCenterZ - half + Math.round(norm * span);
    }

    private float worldToScreenX(int wx) {
        int span = getCurrentSpan();
        int half = span / 2;
        float norm = (wx - (playerCenterX - half)) / (float) span;
        return mapX0 + norm * mapSize;
    }

    private float worldToScreenZ(int wz) {
        int span = getCurrentSpan();
        int half = span / 2;
        float norm = (wz - (playerCenterZ - half)) / (float) span;
        return mapY0 + norm * mapSize;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        if (getUnfoldProgress() < 0.99F) return true;
        if (delta > 0.0 && zoomIndex > 0) {
            zoomIndex--;
            requestRadarScan();
            return true;
        } else if (delta < 0.0 && zoomIndex < ZOOM_SPANS.length - 1) {
            zoomIndex++;
            requestRadarScan();
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, delta);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (getUnfoldProgress() < 0.99F) return true;

        // ONLY Left-Click works: select target OR press [WARP] button
        if (button != 0) {
            return super.mouseClicked(mouseX, mouseY, button);
        }

        if (hasTarget && mouseX >= btnX0 && mouseX <= btnX0 + btnW && mouseY >= btnY0 && mouseY <= btnY0 + btnH) {
            executeWarp();
            return true;
        }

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
        if (keyCode == GLFW.GLFW_KEY_M || keyCode == GLFW.GLFW_KEY_ESCAPE) {
            this.onClose();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    private void executeWarp() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || !hasTarget) return;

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

    private static void drawTexturedQuad(GuiGraphics gg, ResourceLocation loc,
                                         int x0, int y0, int x1, int y1,
                                         float u0, float v0, float u1, float v1) {
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShader(GameRenderer::getPositionTexShader);
        RenderSystem.setShaderTexture(0, loc);
        Matrix4f mat = gg.pose().last().pose();
        Tesselator tess = Tesselator.getInstance();
        BufferBuilder buf = tess.getBuilder();
        buf.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
        buf.vertex(mat, x0, y1, 0.0F).uv(u0, v1).endVertex();
        buf.vertex(mat, x1, y1, 0.0F).uv(u1, v1).endVertex();
        buf.vertex(mat, x1, y0, 0.0F).uv(u1, v0).endVertex();
        buf.vertex(mat, x0, y0, 0.0F).uv(u0, v0).endVertex();
        tess.end();
        RenderSystem.disableBlend();
    }

    private static void drawEdgeArrow(GuiGraphics gg, float cx, float cy, float angleRad, int argb) {
        float a = ((argb >> 24) & 0xFF) / 255.0F;
        float r = ((argb >> 16) & 0xFF) / 255.0F;
        float g = ((argb >> 8) & 0xFF) / 255.0F;
        float b = (argb & 0xFF) / 255.0F;

        float fx = Mth.cos(angleRad);
        float fy = Mth.sin(angleRad);
        float rx = -fy;
        float ry = fx;

        float tipX = cx + fx * 6.5F;
        float tipY = cy + fy * 6.5F;
        float leftX = cx - fx * 4.5F - rx * 4.5F;
        float leftY = cy - fy * 4.5F - ry * 4.5F;
        float rightX = cx - fx * 4.5F + rx * 4.5F;
        float rightY = cy - fy * 4.5F + ry * 4.5F;

        Matrix4f mat = gg.pose().last().pose();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableCull();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        Tesselator tess = Tesselator.getInstance();
        BufferBuilder buf = tess.getBuilder();
        buf.begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);
        buf.vertex(mat, tipX, tipY, 0.0F).color(r, g, b, a).endVertex();
        buf.vertex(mat, leftX, leftY, 0.0F).color(r, g, b, a * 0.9F).endVertex();
        buf.vertex(mat, rightX, rightY, 0.0F).color(r, g, b, a * 0.9F).endVertex();
        tess.end();
        RenderSystem.enableCull();
        RenderSystem.disableBlend();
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
