package com.astrotech.client;

import com.astrotech.init.ModSounds;
import com.astrotech.network.MapWarpPacket;
import com.astrotech.network.ModNetwork;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.MapColor;
import org.joml.Matrix4f;
import org.lwjgl.glfw.GLFW;

public class TacticalWarpMapScreen extends Screen {

    private static final float[] ZOOM_SCALES = {0.5F, 1.0F, 2.0F, 4.0F, 8.0F, 16.0F, 32.0F, 64.0F};
    private int zoomIndex = 2; // Default: 2.0 blocks per pixel

    private boolean hasTarget = false;
    private int targetX = 0;
    private int targetZ = 0;
    private long lastClickMs = 0L;

    // Cached map bounds for mouse hit testing
    private int mapX0, mapY0, mapSize;
    private int btnX0, btnY0, btnW, btnH;
    private int playerCenterX, playerCenterZ;

    // Cached terrain grid to avoid rescanning every frame
    private int cachedZoomIndex = -1;
    private int cachedCenterX = Integer.MIN_VALUE;
    private int cachedCenterZ = Integer.MIN_VALUE;
    private int[] terrainColors = null;
    private static final int GRID_RES = 64; // 64x64 cells for fast, smooth radar rendering

    public TacticalWarpMapScreen() {
        super(Component.literal("Astro Tactical Warp Map"));
    }

    @Override
    protected void init() {
        super.init();
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) {
            this.playerCenterX = mc.player.getBlockX();
            this.playerCenterZ = mc.player.getBlockZ();
        }
        rebuildTerrainCache();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private float getBlocksPerPixel() {
        return ZOOM_SCALES[zoomIndex];
    }

    private void rebuildTerrainCache() {
        Minecraft mc = Minecraft.getInstance();
        Level level = mc.level;
        if (level == null || mc.player == null) return;

        int mapDim = Math.min(this.width - 60, Math.min(this.height - 96, 260));
        if (mapDim < 120) mapDim = 120;
        float halfWorld = (mapDim * 0.5F) * getBlocksPerPixel();
        int stepWorld = Math.max(1, Math.round((halfWorld * 2.0F) / GRID_RES));

        terrainColors = new int[GRID_RES * GRID_RES];
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();

        for (int gy = 0; gy < GRID_RES; gy++) {
            int wz = playerCenterZ + Math.round(((gy + 0.5F) / GRID_RES - 0.5F) * halfWorld * 2.0F);
            for (int gx = 0; gx < GRID_RES; gx++) {
                int wx = playerCenterX + Math.round(((gx + 0.5F) / GRID_RES - 0.5F) * halfWorld * 2.0F);
                int idx = gy * GRID_RES + gx;

                if (!level.hasChunk(wx >> 4, wz >> 4)) {
                    terrainColors[idx] = 0x550C1B2E;
                    continue;
                }

                int hy = level.getHeight(Heightmap.Types.WORLD_SURFACE, wx, wz);
                cursor.set(wx, Math.max(level.getMinBuildHeight(), hy - 1), wz);
                BlockState state = level.getBlockState(cursor);
                MapColor mcCol = state.getMapColor(level, cursor);
                int rgb = (mcCol != null && mcCol != MapColor.NONE) ? mcCol.col : 0x1E334A;

                // Subtle height tint for SF hologram readability
                float hBias = Mth.clamp((hy - 64.0F) / 140.0F, -0.35F, 0.45F);
                int r = Mth.clamp((int) (((rgb >> 16) & 0xFF) * (0.62F + hBias * 0.45F) + 12), 0, 255);
                int g = Mth.clamp((int) (((rgb >> 8) & 0xFF) * (0.76F + hBias * 0.45F) + 28), 0, 255);
                int b = Mth.clamp((int) ((rgb & 0xFF) * (0.95F + hBias * 0.35F) + 46), 0, 255);
                terrainColors[idx] = 0xCC000000 | (r << 16) | (g << 8) | b;
            }
        }

        cachedZoomIndex = zoomIndex;
        cachedCenterX = playerCenterX;
        cachedCenterZ = playerCenterZ;
    }

    @Override
    public void render(GuiGraphics gg, int mouseX, int mouseY, float partialTick) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) {
            this.onClose();
            return;
        }

        // Keep center synced smoothly if player drifts
        int curPx = mc.player.getBlockX();
        int curPz = mc.player.getBlockZ();
        if (cachedZoomIndex != zoomIndex || Math.abs(curPx - cachedCenterX) > 4 || Math.abs(curPz - cachedCenterZ) > 4) {
            playerCenterX = curPx;
            playerCenterZ = curPz;
            rebuildTerrainCache();
        }

        // Slight dark vignette behind hologram frame
        gg.fill(0, 0, this.width, this.height, 0x55040A14);

        mapSize = Math.min(this.width - 60, Math.min(this.height - 96, 260));
        if (mapSize < 120) mapSize = 120;
        mapX0 = (this.width - mapSize) / 2;
        mapY0 = (this.height - mapSize) / 2 - 8;
        int mapX1 = mapX0 + mapSize;
        int mapY1 = mapY0 + mapSize;
        int mapCx = mapX0 + mapSize / 2;
        int mapCy = mapY0 + mapSize / 2;

        // Outer glass panel
        int panelPad = 10;
        gg.fill(mapX0 - panelPad, mapY0 - 24, mapX1 + panelPad, mapY1 + 36, 0xCC081322);
        drawBorder(gg, mapX0 - panelPad, mapY0 - 24, mapX1 + panelPad, mapY1 + 36, 0xAA6AC2FF);

        // Title bar
        gg.drawString(this.font, "ASTRO TACTICAL WARP MAP", mapX0, mapY0 - 15, 0xFF9CD4FF, true);
        String zoomLabel = String.format("SCALE x%.1f", getBlocksPerPixel());
        gg.drawString(this.font, zoomLabel, mapX1 - this.font.width(zoomLabel), mapY0 - 15, 0xCC7FC8FF, true);

        // Map background
        gg.fill(mapX0, mapY0, mapX1, mapY1, 0xDD07121F);

        // Draw cached terrain cells
        if (terrainColors != null) {
            float cellW = mapSize / (float) GRID_RES;
            for (int gy = 0; gy < GRID_RES; gy++) {
                int y0 = mapY0 + Math.floorDiv(gy * mapSize, GRID_RES);
                int y1 = mapY0 + Math.floorDiv((gy + 1) * mapSize, GRID_RES);
                if (y1 <= y0) y1 = y0 + 1;
                for (int gx = 0; gx < GRID_RES; gx++) {
                    int x0 = mapX0 + Math.floorDiv(gx * mapSize, GRID_RES);
                    int x1 = mapX0 + Math.floorDiv((gx + 1) * mapSize, GRID_RES);
                    if (x1 <= x0) x1 = x0 + 1;
                    gg.fill(x0, y0, x1, y1, terrainColors[gy * GRID_RES + gx]);
                }
            }
        }

        // Radar grid lines
        for (int i = 1; i < 4; i++) {
            int gx = mapX0 + (mapSize * i) / 4;
            int gy = mapY0 + (mapSize * i) / 4;
            gg.fill(gx, mapY0, gx + 1, mapY1, 0x267FC8FF);
            gg.fill(mapX0, gy, mapX1, gy + 1, 0x267FC8FF);
        }
        drawCircleOutline(gg, mapCx, mapCy, mapSize * 0.25F, 0x447FC8FF);
        drawCircleOutline(gg, mapCx, mapCy, mapSize * 0.46F, 0x447FC8FF);

        // Map border & compass labels
        drawBorder(gg, mapX0, mapY0, mapX1, mapY1, 0xD07FC8FF);
        gg.drawString(this.font, "N", mapCx - 2, mapY0 + 3, 0xDDFFFFFF, true);
        gg.drawString(this.font, "S", mapCx - 2, mapY1 - 10, 0xAA9CD4FF, true);
        gg.drawString(this.font, "W", mapX0 + 4, mapCy - 4, 0xAA9CD4FF, true);
        gg.drawString(this.font, "E", mapX1 - 9, mapCy - 4, 0xAA9CD4FF, true);

        // Player arrow at center
        drawPlayerMarker(gg, mapCx, mapCy, mc.player.getYRot());

        // Hover coordinate preview
        if (mouseX >= mapX0 && mouseX <= mapX1 && mouseY >= mapY0 && mouseY <= mapY1) {
            int hx = screenToWorldX(mouseX);
            int hz = screenToWorldZ(mouseY);
            gg.fill(mouseX - 4, mouseY, mouseX + 5, mouseY + 1, 0x66FFFFFF);
            gg.fill(mouseX, mouseY - 4, mouseX + 1, mouseY + 5, 0x66FFFFFF);
            String hoverTxt = String.format("X:%d  Z:%d", hx, hz);
            gg.drawString(this.font, hoverTxt, mapX0 + 4, mapY1 - 11, 0xCCCAE8FF, true);
        }

        // Selected warp target pin & connecting line
        if (hasTarget) {
            float sx = worldToScreenX(targetX);
            float sz = worldToScreenZ(targetZ);
            if (sx >= mapX0 && sx <= mapX1 && sz >= mapY0 && sz <= mapY1) {
                drawLine(gg, mapCx, mapCy, sx, sz, 1.2F, 0xBBFF9F0A);
                int ix = Math.round(sx);
                int iz = Math.round(sz);
                drawCircleOutline(gg, ix, iz, 5.5F, 0xFFFFB74D);
                gg.fill(ix - 2, iz - 2, ix + 3, iz + 3, 0xFFFF6D00);
            }
        }

        // Bottom readout + [WARP] button
        int infoY = mapY1 + 8;
        if (hasTarget) {
            double dist = Math.hypot(targetX - curPx, targetZ - curPz);
            String info = String.format("TARGET  X:%d  Z:%d  (%.0f M)", targetX, targetZ, dist);
            gg.drawString(this.font, info, mapX0, infoY + 4, 0xFFFFE0A0, true);
        } else {
            gg.drawString(this.font, "CLICK MAP TO SET TARGET (WHEEL: ZOOM)", mapX0, infoY + 4, 0xAA9CD4FF, true);
        }

        btnW = 68;
        btnH = 18;
        btnX0 = mapX1 - btnW;
        btnY0 = infoY;
        boolean hoveredBtn = mouseX >= btnX0 && mouseX <= btnX0 + btnW && mouseY >= btnY0 && mouseY <= btnY0 + btnH;
        int btnBg = hasTarget ? (hoveredBtn ? 0xDDFF8F00 : 0xBBCC6600) : 0x661C2E45;
        int btnBorder = hasTarget ? 0xFFFFD180 : 0x66557799;
        gg.fill(btnX0, btnY0, btnX0 + btnW, btnY0 + btnH, btnBg);
        drawBorder(gg, btnX0, btnY0, btnX0 + btnW, btnY0 + btnH, btnBorder);
        String btnLabel = "WARP";
        gg.drawString(this.font, btnLabel, btnX0 + (btnW - this.font.width(btnLabel)) / 2, btnY0 + 5,
                hasTarget ? 0xFFFFFFFF : 0x889AA5B8, true);

        super.render(gg, mouseX, mouseY, partialTick);
    }

    private int screenToWorldX(double sx) {
        int mapCx = mapX0 + mapSize / 2;
        return playerCenterX + Math.round((float) (sx - mapCx) * getBlocksPerPixel());
    }

    private int screenToWorldZ(double sy) {
        int mapCy = mapY0 + mapSize / 2;
        return playerCenterZ + Math.round((float) (sy - mapCy) * getBlocksPerPixel());
    }

    private float worldToScreenX(int wx) {
        int mapCx = mapX0 + mapSize / 2;
        return mapCx + (wx - playerCenterX) / getBlocksPerPixel();
    }

    private float worldToScreenZ(int wz) {
        int mapCy = mapY0 + mapSize / 2;
        return mapCy + (wz - playerCenterZ) / getBlocksPerPixel();
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        // Click [WARP] button
        if (button == 0 && hasTarget && mouseX >= btnX0 && mouseX <= btnX0 + btnW && mouseY >= btnY0 && mouseY <= btnY0 + btnH) {
            executeWarp();
            return true;
        }

        // Click inside map area
        if (mouseX >= mapX0 && mouseX <= mapX0 + mapSize && mouseY >= mapY0 && mouseY <= mapY0 + mapSize) {
            int clickedX = screenToWorldX(mouseX);
            int clickedZ = screenToWorldZ(mouseY);
            if (button == 0) {
                long now = System.currentTimeMillis();
                boolean doubleClick = hasTarget
                        && (now - lastClickMs) < 350L
                        && Math.abs(clickedX - targetX) <= Math.max(2, Math.round(getBlocksPerPixel() * 6))
                        && Math.abs(clickedZ - targetZ) <= Math.max(2, Math.round(getBlocksPerPixel() * 6));
                targetX = clickedX;
                targetZ = clickedZ;
                hasTarget = true;
                lastClickMs = now;
                if (doubleClick) {
                    executeWarp();
                }
                return true;
            } else if (button == 1) {
                targetX = clickedX;
                targetZ = clickedZ;
                hasTarget = true;
                executeWarp();
                return true;
            }
        }

        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        if (delta > 0 && zoomIndex > 0) {
            zoomIndex--;
            rebuildTerrainCache();
            return true;
        } else if (delta < 0 && zoomIndex < ZOOM_SCALES.length - 1) {
            zoomIndex++;
            rebuildTerrainCache();
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, delta);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_M || keyCode == GLFW.GLFW_KEY_ESCAPE) {
            this.onClose();
            return true;
        }
        if ((keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) && hasTarget) {
            executeWarp();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    private void executeWarp() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || !hasTarget) return;

        // Play custom loud warp sound locally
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

    private static void drawPlayerMarker(GuiGraphics gg, float cx, float cy, float yawDeg) {
        float rad = (yawDeg + 180.0F) * Mth.DEG_TO_RAD;
        float fx = -Mth.sin(rad);
        float fz = Mth.cos(rad);
        float rx = -fz;
        float rz = fx;
        float tipX = cx + fx * 6.0F;
        float tipY = cy - fz * 6.0F;
        float leftX = cx - fx * 3.5F - rx * 3.5F;
        float leftY = cy + fz * 3.5F + rz * 3.5F;
        float rightX = cx - fx * 3.5F + rx * 3.5F;
        float rightY = cy + fz * 3.5F - rz * 3.5F;

        Matrix4f mat = gg.pose().last().pose();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        Tesselator tess = Tesselator.getInstance();
        BufferBuilder buf = tess.getBuilder();
        buf.begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);
        buf.vertex(mat, tipX, tipY, 0.0F).color(0.45F, 0.90F, 1.0F, 1.0F).endVertex();
        buf.vertex(mat, leftX, leftY, 0.0F).color(0.25F, 0.65F, 1.0F, 0.95F).endVertex();
        buf.vertex(mat, rightX, rightY, 0.0F).color(0.25F, 0.65F, 1.0F, 0.95F).endVertex();
        tess.end();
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
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        Tesselator tess = Tesselator.getInstance();
        BufferBuilder buf = tess.getBuilder();
        buf.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        buf.vertex(mat, x0 - nx, y0 - ny, 0.0F).color(r, g, b, a).endVertex();
        buf.vertex(mat, x1 - nx, y1 - ny, 0.0F).color(r, g, b, a).endVertex();
        buf.vertex(mat, x1 + nx, y1 + ny, 0.0F).color(r, g, b, a).endVertex();
        buf.vertex(mat, x0 + nx, y0 + ny, 0.0F).color(r, g, b, a).endVertex();
        tess.end();
        RenderSystem.disableBlend();
    }
}
