package com.lockjinns.core.render;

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
            Identifier.fromNamespaceAndPath("lock-core", "textures/gui/font/tiny_numbers.png");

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
            drawBorderedSprite(graphics, drawX - 4 * i, posY + 2, 5 * digits[i], 0, opaqueColor);
        }

        // Draw 'x' character at UV (0, 7)
        drawBorderedSprite(graphics, drawX + 4, posY + 2, 0, 7, opaqueColor);
    }

    /**
     * Draws a single integer centered horizontally around centerX using tiny_numbers.png (3x5 digits).
     */
    public static void drawTinyNumberCentered(GuiGraphicsExtractor graphics, int centerX, int posY, int value, int textColor) {
        ensureTextureDimensions();

        String str = String.valueOf(Math.max(0, value));
        int totalWidth = str.length() * 4 - 1;
        drawDigitString(graphics, centerX - (totalWidth / 2), posY, str, ARGB.opaque(textColor));
    }

    /**
     * Draws a single integer right-aligned so its rightmost pixel ends at rightEdgeX using tiny_numbers.png (3x5 digits).
     */
    public static void drawTinyNumberRightAligned(GuiGraphicsExtractor graphics, int rightEdgeX, int posY, int value, int textColor) {
        ensureTextureDimensions();

        String str = String.valueOf(Math.max(0, value));
        int totalWidth = str.length() * 4 - 1;
        drawDigitString(graphics, rightEdgeX - totalWidth, posY, str, ARGB.opaque(textColor));
    }

    /**
     * Draws an integer followed by '%' (e.g., "97%") left-aligned starting at startX using tiny_numbers.png.
     */
    public static void drawTinyPercentLeftAligned(GuiGraphicsExtractor graphics, int startX, int posY, int percent, int textColor) {
        ensureTextureDimensions();

        String str = String.valueOf(Math.max(0, percent));
        int opaqueColor = ARGB.opaque(textColor);
        int cursorX = drawDigitString(graphics, startX, posY, str, opaqueColor);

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
    }

    /**
     * Draws "x" followed by an integer (e.g., "x3") using tiny_numbers.png.
     */
    public static void drawTinyMultiplierLeftAligned(GuiGraphicsExtractor graphics, int startX, int posY, int count, int textColor) {
        ensureTextureDimensions();

        String str = String.valueOf(Math.max(0, count));
        int opaqueColor = ARGB.opaque(textColor);

        // Draw 'x' character at UV (0, 7)
        drawBorderedSprite(graphics, startX, posY, 0, 7, opaqueColor);
        drawDigitString(graphics, startX + 4, posY, str, opaqueColor);
    }

    /**
     * Returns pixel width of a 1-decimal multiplier string like "4.0x" rendered by drawTinyDecimalMultiplier.
     */
    public static int getTinyDecimalMultiplierWidth(double multiplier) {
        int tenths = (int) Math.round(Math.max(0.0, multiplier) * 10.0);
        String wholeStr = String.valueOf(tenths / 10);
        // whole digits (4px each) + 1px dot + 1px gap + tenths digit (4px) + 3px 'x'
        return wholeStr.length() * 4 + 9;
    }

    /**
     * Returns pixel width of a whole integer rendered by drawTinyIntLeftAligned.
     */
    public static int getTinyIntWidth(int value) {
        String str = String.valueOf(Math.max(0, value));
        return str.length() * 4 - 1;
    }

    /**
     * Draws a whole integer left-aligned starting at startX using tiny_numbers.png (3x5 digits).
     */
    public static void drawTinyIntLeftAligned(GuiGraphicsExtractor graphics, int startX, int posY, int value, int textColor) {
        ensureTextureDimensions();
        String str = String.valueOf(Math.max(0, value));
        drawDigitString(graphics, startX, posY, str, ARGB.opaque(textColor));
    }

    /**
     * Draws a 1-decimal multiplier (e.g., "4.0x") left-aligned starting at startX using tiny_numbers.png.
     */
    public static void drawTinyDecimalMultiplier(GuiGraphicsExtractor graphics, int startX, int posY, double multiplier, int textColor) {
        int opaqueColor = ARGB.opaque(textColor);
        int endX = drawTinyDecimalCore(graphics, startX, posY, multiplier, opaqueColor);
        // 'x' character at UV (0, 7)
        drawBorderedSprite(graphics, endX + 1, posY, 0, 7, opaqueColor);
    }

    /**
     * Returns pixel width of a 1-decimal number like "12.5" rendered by drawTinyDecimalLeftAligned.
     */
    public static int getTinyDecimalWidth(double value) {
        int tenths = (int) Math.round(Math.max(0.0, value) * 10.0);
        String wholeStr = String.valueOf(tenths / 10);
        // whole digits (4px each) + 1px dot + 1px gap + tenths digit (3px)
        return wholeStr.length() * 4 + 5;
    }

    /**
     * Draws a 1-decimal number (e.g., "12.5") left-aligned starting at startX using tiny_numbers.png.
     */
    public static void drawTinyDecimalLeftAligned(GuiGraphicsExtractor graphics, int startX, int posY, double value, int textColor) {
        drawTinyDecimalCore(graphics, startX, posY, value, ARGB.opaque(textColor));
    }

    private static int drawTinyDecimalCore(GuiGraphicsExtractor graphics, int startX, int posY, double value, int opaqueColor) {
        ensureTextureDimensions();

        int tenths = (int) Math.round(Math.max(0.0, value) * 10.0);
        String wholeStr = String.valueOf(tenths / 10);
        int fracDigit = tenths % 10;

        int cursorX = drawDigitString(graphics, startX, posY, wholeStr, opaqueColor);

        // Crisp 1x1 decimal dot aligned to bottom baseline with 1px black outline
        drawPixelWithOutline(graphics, cursorX, posY + 4, opaqueColor, 0xFF000000);
        graphics.fill(cursorX, posY + 4, cursorX + 1, posY + 5, opaqueColor);
        cursorX += 2;

        // Tenths digit
        drawBorderedSprite(graphics, cursorX, posY, 5 * fracDigit, 0, opaqueColor);
        return cursorX + 3;
    }

    /**
     * Draws a tiny fraction (e.g. "36/20" or "25/35") right-aligned to rightEdgeX using tiny_numbers.png digits
     * and a crisp 3x3 pixel-art '/' aligned to the bottom baseline with a 1px black outline.
     */
    public static void drawTinyFraction(GuiGraphicsExtractor graphics, int rightEdgeX, int posY, int numerator, int denominator, int textColor) {
        ensureTextureDimensions();

        String numStr = String.valueOf(Math.max(0, numerator));
        String denStr = String.valueOf(Math.max(0, denominator));

        int totalGlyphs = numStr.length() + 1 + denStr.length();
        int totalWidth = totalGlyphs * 4 - 1;

        int cursorX = rightEdgeX - totalWidth;
        int glyphY = posY + 2;
        int opaqueColor = ARGB.opaque(textColor);

        cursorX = drawDigitString(graphics, cursorX, glyphY, numStr, opaqueColor);

        // Crisp 3x3 pixel-art '/' aligned to the bottom baseline
        drawBorderedSlash3x3(graphics, cursorX, glyphY + 2, opaqueColor);
        cursorX += 4;

        drawDigitString(graphics, cursorX, glyphY, denStr, opaqueColor);
    }

    private static int drawDigitString(GuiGraphicsExtractor graphics, int startX, int posY, String digitsStr, int opaqueColor) {
        int cursorX = startX;
        for (int i = 0; i < digitsStr.length(); i++) {
            int digit = digitsStr.charAt(i) - '0';
            drawBorderedSprite(graphics, cursorX, posY, 5 * digit, 0, opaqueColor);
            cursorX += 4;
        }
        return cursorX;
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

    private static void drawBorderedSprite(GuiGraphicsExtractor graphics, int posX, int posY, int textureX, int textureY, int textColor) {
        int outlineColor = ARGB.opaque(0x000000);
        int tw = cachedTexWidth;
        int th = cachedTexHeight;

        graphics.blit(RenderPipelines.GUI_TEXTURED, TINY_NUMBERS_LOCATION, posX - 1, posY, (float) textureX, (float) textureY, 3, 5, tw, th, outlineColor);
        graphics.blit(RenderPipelines.GUI_TEXTURED, TINY_NUMBERS_LOCATION, posX + 1, posY, (float) textureX, (float) textureY, 3, 5, tw, th, outlineColor);
        graphics.blit(RenderPipelines.GUI_TEXTURED, TINY_NUMBERS_LOCATION, posX, posY - 1, (float) textureX, (float) textureY, 3, 5, tw, th, outlineColor);
        graphics.blit(RenderPipelines.GUI_TEXTURED, TINY_NUMBERS_LOCATION, posX, posY + 1, (float) textureX, (float) textureY, 3, 5, tw, th, outlineColor);
        graphics.blit(RenderPipelines.GUI_TEXTURED, TINY_NUMBERS_LOCATION, posX, posY, (float) textureX, (float) textureY, 3, 5, tw, th, textColor);
    }
}
