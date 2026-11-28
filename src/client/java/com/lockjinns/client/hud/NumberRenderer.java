package com.lockjinns.client.hud;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;

import java.io.InputStream;
import java.util.Optional;
import java.util.stream.IntStream;

public class NumberRenderer {
    private static final Identifier TINY_NUMBERS_LOCATION =
            Identifier.fromNamespaceAndPath("lock-hud", "textures/gui/font/tiny_numbers.png");

    private static int cachedTexWidth = -1;
    private static int cachedTexHeight = -1;

    @SuppressWarnings("rawtypes")
    private static void ensureTextureDimensions() {
        if (cachedTexWidth > 0 && cachedTexHeight > 0) return;
        try {
            Optional res = Minecraft.getInstance().getResourceManager().getResource(TINY_NUMBERS_LOCATION);
            if (res.isPresent()) {
                Resource resource = (Resource) res.get();
                try (InputStream in = resource.open(); NativeImage img = NativeImage.read(in)) {
                    cachedTexWidth = img.getWidth();
                    cachedTexHeight = img.getHeight();
                    return;
                }
            }
        } catch (Exception ignored) {
        }
        cachedTexWidth = 256;
        cachedTexHeight = 256;
    }

    /**
     * Draws a crisp 3x5 bordered multiplier badge (e.g., "2x", "3x") using tiny_numbers.png.
     */
    public static void drawMultiplier(GuiGraphicsExtractor graphics, int posX, int posY, int barValue, boolean left, int textColor) {
        if (barValue <= 20) return;

        ensureTextureDimensions();

        int multiplier = Mth.ceil((float) barValue / 20.0f);
        int[] digits = IntStream.iterate(multiplier, i -> i > 0, i -> i / 10)
                .map(i -> i % 10)
                .toArray();

        int drawX = posX;
        if (left) {
            drawX -= 7;
        } else {
            drawX += 4 * digits.length;
        }

        int opaqueColor = ARGB.opaque(textColor);

        for (int i = 0; i < digits.length; i++) {
            drawBorderedSprite(graphics, 3, 5, drawX - 4 * i, posY + 2, 5 * digits[i], 0, opaqueColor);
        }

        // Draw 'x' character at UV (0, 7)
        drawBorderedSprite(graphics, 3, 5, drawX + 4, posY + 2, 0, 7, opaqueColor);
    }

    /**
     * Draws a single integer centered horizontally around centerX using tiny_numbers.png (3x5 digits).
     */
    public static void drawTinyNumberCentered(GuiGraphicsExtractor graphics, int centerX, int posY, int value, int textColor) {
        ensureTextureDimensions();

        String str = String.valueOf(Math.max(0, value));
        int totalWidth = str.length() * 4 - 1;
        int cursorX = centerX - (totalWidth / 2);
        int opaqueColor = ARGB.opaque(textColor);

        for (int i = 0; i < str.length(); i++) {
            int digit = str.charAt(i) - '0';
            drawBorderedSprite(graphics, 3, 5, cursorX, posY, 5 * digit, 0, opaqueColor);
            cursorX += 4;
        }
    }

    /**
     * Draws a single integer right-aligned so its rightmost pixel ends at rightEdgeX using tiny_numbers.png (3x5 digits).
     */
    public static int drawTinyNumberRightAligned(GuiGraphicsExtractor graphics, int rightEdgeX, int posY, int value, int textColor) {
        ensureTextureDimensions();

        String str = String.valueOf(Math.max(0, value));
        int totalWidth = str.length() * 4 - 1;
        int cursorX = rightEdgeX - totalWidth;
        int opaqueColor = ARGB.opaque(textColor);

        for (int i = 0; i < str.length(); i++) {
            int digit = str.charAt(i) - '0';
            drawBorderedSprite(graphics, 3, 5, cursorX, posY, 5 * digit, 0, opaqueColor);
            cursorX += 4;
        }

        return totalWidth;
    }

    /**
     * Draws an integer followed by '%' (e.g., "97%") left-aligned starting at startX using tiny_numbers.png.
     */
    public static int drawTinyPercentLeftAligned(GuiGraphicsExtractor graphics, int startX, int posY, int percent, int textColor) {
        ensureTextureDimensions();

        String str = String.valueOf(Math.max(0, percent));
        int cursorX = startX;
        int opaqueColor = ARGB.opaque(textColor);

        for (int i = 0; i < str.length(); i++) {
            int digit = str.charAt(i) - '0';
            drawBorderedSprite(graphics, 3, 5, cursorX, posY, 5 * digit, 0, opaqueColor);
            cursorX += 4;
        }

        // Crisp 3x5 '%' glyph
        drawPixelWithOutline(graphics, cursorX, posY, opaqueColor, 0xFF000000);
        drawPixelWithOutline(graphics, cursorX + 2, posY + 1, opaqueColor, 0xFF000000);
        drawPixelWithOutline(graphics, cursorX + 1, posY + 2, opaqueColor, 0xFF000000);
        drawPixelWithOutline(graphics, cursorX, posY + 3, opaqueColor, 0xFF000000);
        drawPixelWithOutline(graphics, cursorX + 2, posY + 4, opaqueColor, 0xFF000000);
        graphics.fill(cursorX, posY, cursorX + 1, posY + 1, opaqueColor);
        graphics.fill(cursorX + 2, posY + 1, cursorX + 3, posY + 2, opaqueColor);
        graphics.fill(cursorX + 1, posY + 2, cursorX + 2, posY + 3, opaqueColor);
        graphics.fill(cursorX, posY + 3, cursorX + 1, posY + 4, opaqueColor);
        graphics.fill(cursorX + 2, posY + 4, cursorX + 3, posY + 5, opaqueColor);

        return (cursorX + 3) - startX;
    }

    /**
     * Draws "x" followed by an integer (e.g., "x3") using tiny_numbers.png.
     */
    public static int drawTinyMultiplierLeftAligned(GuiGraphicsExtractor graphics, int startX, int posY, int count, int textColor) {
        ensureTextureDimensions();

        String str = String.valueOf(Math.max(0, count));
        int cursorX = startX;
        int opaqueColor = ARGB.opaque(textColor);

        // Draw 'x' character at UV (0, 7)
        drawBorderedSprite(graphics, 3, 5, cursorX, posY, 0, 7, opaqueColor);
        cursorX += 4;

        for (int i = 0; i < str.length(); i++) {
            int digit = str.charAt(i) - '0';
            drawBorderedSprite(graphics, 3, 5, cursorX, posY, 5 * digit, 0, opaqueColor);
            cursorX += 4;
        }

        return (cursorX - 1) - startX;
    }

    /**
     * Draws a tiny fraction (e.g. "36/20" or "25/35") right-aligned to rightEdgeX using tiny_numbers.png digits
     * and a crisp 3x3 pixel-art '/' aligned to the bottom baseline with a 1px black outline.
     *
     * @return total pixel width drawn
     */
    public static int drawTinyFraction(GuiGraphicsExtractor graphics, int rightEdgeX, int posY, int numerator, int denominator, int textColor) {
        ensureTextureDimensions();

        String numStr = String.valueOf(Math.max(0, numerator));
        String denStr = String.valueOf(Math.max(0, denominator));

        int totalGlyphs = numStr.length() + 1 + denStr.length();
        int totalWidth = totalGlyphs * 4 - 1;

        int cursorX = rightEdgeX - totalWidth;
        int glyphY = posY + 2;
        int opaqueColor = ARGB.opaque(textColor);

        for (int i = 0; i < numStr.length(); i++) {
            int digit = numStr.charAt(i) - '0';
            drawBorderedSprite(graphics, 3, 5, cursorX, glyphY, 5 * digit, 0, opaqueColor);
            cursorX += 4;
        }

        // Crisp 3x3 pixel-art '/' aligned to the bottom baseline
        drawBorderedSlash3x3(graphics, cursorX, glyphY + 2, opaqueColor);
        cursorX += 4;

        for (int i = 0; i < denStr.length(); i++) {
            int digit = denStr.charAt(i) - '0';
            drawBorderedSprite(graphics, 3, 5, cursorX, glyphY, 5 * digit, 0, opaqueColor);
            cursorX += 4;
        }

        return totalWidth;
    }

    private static void drawBorderedSlash3x3(GuiGraphicsExtractor graphics, int x, int y, int color) {
        int outline = 0xFF000000;

        drawPixelWithOutline(graphics, x + 2, y, color, outline);
        drawPixelWithOutline(graphics, x + 1, y + 1, color, outline);
        drawPixelWithOutline(graphics, x, y + 2, color, outline);

        graphics.fill(x + 2, y, x + 3, y + 1, color);
        graphics.fill(x + 1, y + 1, x + 2, y + 2, color);
        graphics.fill(x, y + 2, x + 1, y + 3, color);
    }

    private static void drawPixelWithOutline(GuiGraphicsExtractor graphics, int px, int py, int color, int outline) {
        graphics.fill(px - 1, py, px, py + 1, outline);
        graphics.fill(px + 1, py, px + 2, py + 1, outline);
        graphics.fill(px, py - 1, px + 1, py, outline);
        graphics.fill(px, py + 1, px + 1, py + 2, outline);
        graphics.fill(px, py, px + 1, py + 1, color);
    }

    private static void drawBorderedSprite(GuiGraphicsExtractor graphics, int width, int height, int posX, int posY, int textureX, int textureY, int textColor) {
        int outlineColor = ARGB.opaque(0x000000);
        int tw = cachedTexWidth;
        int th = cachedTexHeight;

        graphics.blit(RenderPipelines.GUI_TEXTURED, TINY_NUMBERS_LOCATION, posX - 1, posY, (float) textureX, (float) textureY, width, height, tw, th, outlineColor);
        graphics.blit(RenderPipelines.GUI_TEXTURED, TINY_NUMBERS_LOCATION, posX + 1, posY, (float) textureX, (float) textureY, width, height, tw, th, outlineColor);
        graphics.blit(RenderPipelines.GUI_TEXTURED, TINY_NUMBERS_LOCATION, posX, posY - 1, (float) textureX, (float) textureY, width, height, tw, th, outlineColor);
        graphics.blit(RenderPipelines.GUI_TEXTURED, TINY_NUMBERS_LOCATION, posX, posY + 1, (float) textureX, (float) textureY, width, height, tw, th, outlineColor);
        graphics.blit(RenderPipelines.GUI_TEXTURED, TINY_NUMBERS_LOCATION, posX, posY, (float) textureX, (float) textureY, width, height, tw, th, textColor);
    }
}
