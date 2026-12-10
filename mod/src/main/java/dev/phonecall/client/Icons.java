package dev.phonecall.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.util.HashMap;
import java.util.Map;

/**
 * Значки из атласов glyphs_hi.png (32 px) и glyphs_lo.png (16 px): белые, красятся любым цветом.
 * Порядок имён совпадает с tools/TextureGen.java (GLYPHS), по 8 в ряд.
 */
final class Icons {
    static final String[] NAMES = {
            "call", "hangup", "contacts", "group", "recents", "settings", "online", "journal",
            "camera", "plus", "cross", "pencil", "back", "up", "down", "check",
            "star", "mic", "mic_off", "bell", "chat", "speaker", "pill", "dot",
            "flip", "video", "missed", "incoming", "outgoing", "search", "trash", "info",
            "photo_cam", "notes", "photos", "folder", "music", "image", "right", "play",
            "compass", "home", "lock", "pin", "rotate"
    };
    private static final int COLS = 8, ROWS = 6;
    private static final Map<String, Integer> INDEX = new HashMap<>();

    static {
        for (int i = 0; i < NAMES.length; i++) INDEX.put(NAMES[i], i);
    }

    private Icons() {}

    /** Значок size x size (в пикселях интерфейса), левый верхний угол в (x, y). */
    static void draw(GuiGraphicsExtractor g, String name, int x, int y, int size, int color) {
        Integer idx = INDEX.get(name);
        if (idx == null || size <= 0) return;
        boolean hi = size * Tex.guiScale() > 18;
        int cell = hi ? 32 : 16;
        Tex.blit(g, hi ? "glyphs_hi" : "glyphs_lo", x, y, size, size,
                (idx % COLS) * cell, (idx / COLS) * cell, cell, cell, COLS * cell, ROWS * cell, color);
    }

    /** Значок с центром в (cx, cy). */
    static void drawCentered(GuiGraphicsExtractor g, String name, int cx, int cy, int size, int color) {
        draw(g, name, cx - size / 2, cy - size / 2, size, color);
    }

    /** Подложка значка приложения («сквиркл») цвета color. */
    static void squircle(GuiGraphicsExtractor g, int x, int y, int size, int color) {
        boolean hi = size * Tex.guiScale() > 48;
        int s = hi ? 96 : 48;
        Tex.full(g, hi ? "squircle_hi" : "squircle_lo", x, y, size, size, s, s, color);
    }

    /** Ярлык приложения: цветной «сквиркл» с белым значком. */
    static void app(GuiGraphicsExtractor g, String glyph, int x, int y, int size, int color) {
        squircle(g, x, y, size, color);
        int gs = size * 3 / 5;
        draw(g, glyph, x + (size - gs) / 2, y + (size - gs) / 2, gs, Gfx.WHITE);
    }
}
