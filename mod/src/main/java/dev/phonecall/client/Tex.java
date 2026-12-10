package dev.phonecall.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;

import java.util.HashMap;
import java.util.Map;

/**
 * Рисование PNG из assets/phonecall/textures/gui (их делает tools/TextureGen.java).
 * У всех текстур есть .mcmeta с blur=true, поэтому они масштабируются плавно.
 */
final class Tex {
    private static final Map<String, Identifier> IDS = new HashMap<>();

    private Tex() {}

    static Identifier id(String name) {
        return IDS.computeIfAbsent(name,
                n -> Identifier.fromNamespaceAndPath(PhoneCallClient.MOD_ID, "textures/gui/" + n + ".png"));
    }

    static int guiScale() {
        return Math.max(1, Minecraft.getInstance().getWindow().getGuiScale());
    }

    /** Кусок текстуры (u, v, srcW, srcH в пикселях текстуры) в прямоугольник экрана, с окраской color (ARGB). */
    static void blit(GuiGraphicsExtractor g, String name, int x, int y, int w, int h,
                     float u, float v, int srcW, int srcH, int texW, int texH, int color) {
        if (w <= 0 || h <= 0) return;
        g.blit(RenderPipelines.GUI_TEXTURED, id(name), x, y, u, v, w, h, srcW, srcH, texW, texH, color);
    }

    /** Вся текстура в прямоугольник. */
    static void full(GuiGraphicsExtractor g, String name, int x, int y, int w, int h, int texW, int texH, int color) {
        blit(g, name, x, y, w, h, 0, 0, texW, texH, texW, texH, color);
    }

    /**
     * 9-slice: углы текстуры размером cornerPx рисуются квадратами corner x corner, края и середина растягиваются.
     * Квадратная текстура size x size.
     */
    static void nine(GuiGraphicsExtractor g, String name, int size, int cornerPx,
                     int x0, int y0, int x1, int y1, int corner, int color) {
        int w = x1 - x0, h = y1 - y0;
        if (w <= 0 || h <= 0) return;
        int c = Math.max(0, Math.min(corner, Math.min(w, h) / 2));
        int cx = w - 2 * c, cy = h - 2 * c;
        int mid = size - 2 * cornerPx;
        // углы
        blit(g, name, x0, y0, c, c, 0, 0, cornerPx, cornerPx, size, size, color);
        blit(g, name, x1 - c, y0, c, c, size - cornerPx, 0, cornerPx, cornerPx, size, size, color);
        blit(g, name, x0, y1 - c, c, c, 0, size - cornerPx, cornerPx, cornerPx, size, size, color);
        blit(g, name, x1 - c, y1 - c, c, c, size - cornerPx, size - cornerPx, cornerPx, cornerPx, size, size, color);
        // края
        blit(g, name, x0 + c, y0, cx, c, cornerPx, 0, mid, cornerPx, size, size, color);
        blit(g, name, x0 + c, y1 - c, cx, c, cornerPx, size - cornerPx, mid, cornerPx, size, size, color);
        blit(g, name, x0, y0 + c, c, cy, 0, cornerPx, cornerPx, mid, size, size, color);
        blit(g, name, x1 - c, y0 + c, c, cy, size - cornerPx, cornerPx, cornerPx, mid, size, size, color);
        // середина
        blit(g, name, x0 + c, y0 + c, cx, cy, cornerPx, cornerPx, mid, mid, size, size, color);
    }

    /**
     * Кадр заполняет окно целиком (лишнее по краям обрезается), как в видеозвонке. mirror: зеркально по горизонтали.
     * radius > 0: углы скруглены. Кадр рисуется полосками по одному пикселю экрана, у углов полоски укорачиваются
     * по дуге, поэтому видео не торчит за скруглённую рамку.
     */
    static void cover(GuiGraphicsExtractor g, Identifier id, int tw, int th, int x1, int y1, int x2, int y2,
                              boolean mirror, int radius) {
        int vw = x2 - x1, vh = y2 - y1;
        if (vw <= 0 || vh <= 0 || id == null) return;
        float s = Math.max(vw / (float) tw, vh / (float) th);
        float sw = vw / s / tw, sh = vh / s / th;          // доля текстуры, которая видна
        float u0 = (1 - sw) / 2, u1 = u0 + sw, v0 = (1 - sh) / 2, v1 = v0 + sh;
        if (mirror) {
            float t = u0;
            u0 = u1;
            u1 = t;
        }
        if (radius <= 0) {
            g.blit(id, x1, y1, x2, y2, u0, u1, v0, v1);
            return;
        }
        // в пикселях экрана: рисуем с масштабом 1/guiScale
        int gs = guiScale();
        int px1 = x1 * gs, py1 = y1 * gs, pw = vw * gs, ph = vh * gs;
        int r = Math.min(radius * gs, Math.min(pw, ph) / 2);
        g.pose().pushMatrix();
        g.pose().scale(1.0F / gs, 1.0F / gs);
        // середина одним куском, сверху и снизу полоски с укороченными краями
        g.blit(id, px1, py1 + r, px1 + pw, py1 + ph - r, u0, u1, lerp(v0, v1, r / (float) ph), lerp(v0, v1, (ph - r) / (float) ph));
        for (int i = 0; i < r; i++) {
            float dy = r - i - 0.5F;
            int dx = Math.round(r - (float) Math.sqrt(Math.max(0.0F, r * r - dy * dy)));
            float ua = lerp(u0, u1, dx / (float) pw), ub = lerp(u0, u1, (pw - dx) / (float) pw);
            int top = py1 + i, bottom = py1 + ph - 1 - i;
            g.blit(id, px1 + dx, top, px1 + pw - dx, top + 1, ua, ub,
                    lerp(v0, v1, i / (float) ph), lerp(v0, v1, (i + 1) / (float) ph));
            g.blit(id, px1 + dx, bottom, px1 + pw - dx, bottom + 1, ua, ub,
                    lerp(v0, v1, (ph - 1 - i) / (float) ph), lerp(v0, v1, (ph - i) / (float) ph));
        }
        g.pose().popMatrix();
    }

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }

    /** Картинка целиком внутри прямоугольника (по краям пусто), по центру. */
    static void contain(GuiGraphicsExtractor g, Identifier id, int tw, int th, int x1, int y1, int x2, int y2, int radius) {
        int w = x2 - x1, h = y2 - y1;
        if (w <= 0 || h <= 0 || tw <= 0 || th <= 0) return;
        float s = Math.min(w / (float) tw, h / (float) th);
        int dw = Math.max(1, Math.round(tw * s)), dh = Math.max(1, Math.round(th * s));
        int dx = x1 + (w - dw) / 2, dy = y1 + (h - dh) / 2;
        cover(g, id, tw, th, dx, dy, dx + dw, dy + dh, false, radius);
    }
}
