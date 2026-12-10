package dev.phonecall.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Обои: встроенные wallpaper0..3.png (280x540) с миниатюрами wallthumbs.png (по 60x90, уже скруглённые)
 * и свои картинки из папки .minecraft/phonecall/wallpapers (или фото из галереи) ровно REQ_W x REQ_H.
 */
final class Wallpapers {
    static final String[] NAMES = {"Закат", "Океан", "Ночь", "Лес"};
    private static final int W = 280, H = 540;
    private static final int TW = 60, TH = 90;
    /** Размер своих обоев: пропорции экрана телефона (14:27), чётко при масштабе интерфейса до 4. */
    static final int REQ_W = 560, REQ_H = 1080;

    private Wallpapers() {}

    static int count() {
        return NAMES.length;
    }

    /** Файл своих обоев или null (тогда встроенные). */
    static Path custom() {
        String rel = Settings.wallpaperFile;
        if (rel == null || rel.isEmpty()) return null;
        Path f = PhoneFiles.fromRelative(rel);
        return Files.isRegularFile(f) ? f : null;
    }

    /** Почему картинка не подходит для обоев, или null, если подходит. */
    static String check(Path f) {
        int[] s = Pictures.size(f);
        if (s == null) return "не картинка";
        if (s[0] != REQ_W || s[1] != REQ_H) return s[0] + "×" + s[1] + ", нужно " + REQ_W + "×" + REQ_H;
        return null;
    }

    /** Обои заполняют прямоугольник целиком (лишнее по краям обрезается). Углы скругляет рамка телефона. */
    static void draw(GuiGraphicsExtractor g, int idx, int x, int y, int w, int h) {
        Path f = custom();
        if (f != null) {
            Pictures.Pic p = Pictures.get(f, REQ_H);
            if (p != null) {
                Tex.cover(g, p.id(), p.w(), p.h(), x, y, x + w, y + h, false, 0);
                return;
            }
        }
        int i = Math.floorMod(idx, NAMES.length);
        float s = Math.max(w / (float) W, h / (float) H);
        int sw = Math.min(W, Math.round(w / s)), sh = Math.min(H, Math.round(h / s));
        Tex.blit(g, "wallpaper" + i, x, y, w, h, (W - sw) / 2f, (H - sh) / 2f, sw, sh, W, H, Gfx.WHITE);
    }

    /** Миниатюра для опций. */
    static void thumb(GuiGraphicsExtractor g, int idx, int x, int y, int w, int h) {
        int i = Math.floorMod(idx, NAMES.length);
        Tex.blit(g, "wallthumbs", x, y, w, h, i * TW, 0, TW, TH, TW * NAMES.length, TH, Gfx.WHITE);
    }
}
