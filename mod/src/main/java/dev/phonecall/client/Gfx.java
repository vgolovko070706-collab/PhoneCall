package dev.phonecall.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

/** Вся отрисовка в одном месте: если в какой-то версии поменяются названия методов, чинить только здесь. */
final class Gfx {
    static final int INSET = 5;
    static final int RED = 0xFFED4245;
    static final int GREEN = 0xFF23A55A;
    static final int BLURPLE = 0xFF5865F2;
    static final int YELLOW = 0xFFFAA61A;
    static final int WHITE = 0xFFFFFFFF;
    static final int GRAY = 0xFFB5BAC1;
    static final int DIM = 0xFF80848E;
    static final int PANEL = 0xFF2B2D31;
    static final int PANEL2 = 0xFF383A40;
    static final int BUTTON = 0xFF4A4D55;
    static final int DARK_BUTTON = 0xFF3C3F45;

    private static final int[] AVATAR_COLORS = {
            0xFF5865F2, 0xFF23A55A, 0xFFEB459E, 0xFFFAA61A, 0xFF3BA5C3, 0xFF9B59B6, 0xFFE67E22
    };

    private Gfx() {}

    // ---------- базовые вызовы игры ----------

    static void fill(GuiGraphicsExtractor g, int x1, int y1, int x2, int y2, int color) {
        g.fill(x1, y1, x2, y2, color);
    }

    static void text(GuiGraphicsExtractor g, String s, int x, int y, int color) {
        g.text(Minecraft.getInstance().font, Component.literal(s), x, y, color);
    }

    static void centered(GuiGraphicsExtractor g, String s, int cx, int y, int color) {
        g.centeredText(Minecraft.getInstance().font, Component.literal(s), cx, y, color);
    }

    static int width(String s) {
        return Minecraft.getInstance().font.width(s);
    }

    /**
     * Масштаб «мелкого» шрифта: при крупности интерфейса 3 и больше буквы на одну ступень меньше
     * (3 → 2/3, 4 → 3/4), но каждая точка шрифта по-прежнему ложится на целые пиксели экрана.
     */
    static float smallScale() {
        int gs = Tex.guiScale();
        return gs >= 3 ? (gs - 1f) / gs : 1f;
    }

    /** Подпись мелким шрифтом по центру, не шире maxW (в единицах интерфейса). */
    static void smallCentered(GuiGraphicsExtractor g, String s, int cx, int y, int maxW, int color) {
        float k = smallScale();
        String t = fit(s, (int) Math.floor(maxW / k));
        g.pose().pushMatrix();
        g.pose().translate(cx, y);
        g.pose().scale(k, k);
        text(g, t, -(width(t) / 2), 0, color);
        g.pose().popMatrix();
    }

    static String fit(String s, int maxW) {
        Font f = Minecraft.getInstance().font;
        if (f.width(s) <= maxW) return s;
        return f.plainSubstrByWidth(s, Math.max(0, maxW - f.width("…"))) + "…";
    }

    // ---------- цвета ----------

    static int lighten(int c, int a) {
        int r = Math.min(255, ((c >> 16) & 0xFF) + a);
        int gr = Math.min(255, ((c >> 8) & 0xFF) + a);
        int b = Math.min(255, (c & 0xFF) + a);
        return (c & 0xFF000000) | (r << 16) | (gr << 8) | b;
    }

    static int darker(int c) {
        int r = ((c >> 16) & 0xFF) * 6 / 10;
        int gr = ((c >> 8) & 0xFF) * 6 / 10;
        int b = (c & 0xFF) * 6 / 10;
        return (c & 0xFF000000) | (r << 16) | (gr << 8) | b;
    }

    static int mix(int c1, int c2, float t) {
        int r = (int) (((c1 >> 16) & 0xFF) * (1 - t) + ((c2 >> 16) & 0xFF) * t);
        int gr = (int) (((c1 >> 8) & 0xFF) * (1 - t) + ((c2 >> 8) & 0xFF) * t);
        int b = (int) ((c1 & 0xFF) * (1 - t) + (c2 & 0xFF) * t);
        return 0xFF000000 | (r << 16) | (gr << 8) | b;
    }

    static int alpha(int c, int a) {
        return (a << 24) | (c & 0xFFFFFF);
    }

    // ---------- формы (сглаженные, из текстур) ----------

    /** Прямоугольник со скруглёнными углами радиуса r. Цвет может быть полупрозрачным. */
    static void rounded(GuiGraphicsExtractor g, int x1, int y1, int x2, int y2, int r, int color) {
        if (x2 <= x1 || y2 <= y1) return;
        if (r <= 0) {
            g.fill(x1, y1, x2, y2, color);
            return;
        }
        int phys = r * Tex.guiScale();
        int tr = phys <= 5 ? 4 : phys <= 10 ? 8 : phys <= 20 ? 16 : 32;
        Tex.nine(g, "round" + tr, tr * 2 + 2, tr, x1, y1, x2, y2, r, color);
    }

    /** Мягкая тень под прямоугольником: blur пикселей размытия. */
    static void shadow(GuiGraphicsExtractor g, int x1, int y1, int x2, int y2, int blur, int color) {
        Tex.nine(g, "shadow", 50, 24, x1 - blur, y1 - blur, x2 + blur, y2 + blur, blur * 3 / 2, color);
    }

    /** Кнопка: цветная подложка с бликом сверху. */
    static void button(GuiGraphicsExtractor g, int x, int y, int w, int h, int r, int color) {
        rounded(g, x, y + 1, x + w, y + h + 1, r, 0x55000000);
        rounded(g, x, y, x + w, y + h, r, color);
        rounded(g, x + 1, y + 1, x + w - 1, y + h / 2, Math.max(1, r - 1), 0x1FFFFFFF);
    }

    /** Круглая кнопка (как на экране звонка). */
    static void circle(GuiGraphicsExtractor g, int cx, int cy, int d, int color) {
        int x = cx - d / 2, y = cy - d / 2;
        rounded(g, x, y + 1, x + d, y + d + 1, d / 2, 0x55000000);
        rounded(g, x, y, x + d, y + d, d / 2, color);
    }

    /**
     * Объёмный корпус телефона: мягкая тень, металлическая кромка (цвет rim), чёрная рамка, обои, «чёлка» с камерой.
     * Экран начинается с отступом INSET от (x, y).
     */
    static void phoneBody(GuiGraphicsExtractor g, int x, int y, int w, int h, int wallpaper, int rim) {
        phoneBody(g, x, y, w, h, wallpaper, rim, null);
    }

    /** Что положить на экран телефона вместо обоев (например, видео собеседника на весь экран). */
    @FunctionalInterface
    interface ScreenFill {
        void draw(int sx, int sy, int sw, int sh);
    }

    /** То же, но вместо обоев рисуется fill: рамка ложится сверху и скругляет углы, как у настоящего экрана. */
    static void phoneBody(GuiGraphicsExtractor g, int x, int y, int w, int h, int wallpaper, int rim, ScreenFill fill) {
        shadow(g, x - 1, y + 3, x + w + 1, y + h + 5, 8, 0x80000000);
        // боковые кнопки (под кромкой)
        int btn = darker(rim);
        rounded(g, x - 4, y + 46, x, y + 62, 1, btn);
        rounded(g, x - 4, y + 68, x, y + 84, 1, btn);
        rounded(g, x + w, y + 58, x + w + 4, y + 88, 1, btn);
        // обои (или картинка) под рамкой: края заходят под неё, углы скругляет рамка
        int fx = x + INSET - 1, fy = y + INSET - 1, fw = w - 2 * INSET + 2, fh = h - 2 * INSET + 2;
        if (fill == null) {
            Wallpapers.draw(g, wallpaper, fx, fy, fw, fh);
        } else {
            g.fill(fx, fy, fx + fw, fy + fh, 0xFF0A0C10);
            fill.draw(fx, fy, fw, fh);
            g.nextStratum();
        }
        Tex.nine(g, "phone_rim", 192, 64, x - 2, y - 2, x + w + 2, y + h + 2, 16, rim);
        Tex.nine(g, "phone_bezel", 192, 64, x - 2, y - 2, x + w + 2, y + h + 2, 16, WHITE);
        // «чёлка» с камерой
        int cx = x + w / 2, sy = y + INSET;
        rounded(g, cx - 11, sy + 2, cx + 11, sy + 9, 3, 0xFF000000);
        Icons.draw(g, "dot", cx + 4, sy + 3, 5, 0xFF1B2A4A);
    }

    /** Заглушка вместо скина: цветной квадрат с первой буквой ника. */
    static void avatar(GuiGraphicsExtractor g, String name, int x, int y, int size) {
        int color = AVATAR_COLORS[Math.floorMod(name.toLowerCase().hashCode(), AVATAR_COLORS.length)];
        rounded(g, x, y, x + size, y + size, Math.max(2, size / 5), color);
        String letter = name.isEmpty() ? "?" : name.substring(0, 1).toUpperCase();
        centered(g, letter, x + size / 2, y + size / 2 - 4, WHITE);
    }

    /** Красный кружок с числом (непрочитанные, пропущенные). */
    static void badge(GuiGraphicsExtractor g, int cx, int cy, int n) {
        String s = n > 9 ? "9+" : String.valueOf(n);
        int w = Math.max(9, width(s) + 4);
        rounded(g, cx - w / 2 - 1, cy - 5, cx + w / 2 + 1, cy + 5, 5, 0xFF000000);
        rounded(g, cx - w / 2, cy - 4, cx + w / 2, cy + 4, 4, RED);
        centered(g, s, cx, cy - 4, WHITE);
    }
}
