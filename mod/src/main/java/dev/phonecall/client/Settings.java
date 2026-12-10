package dev.phonecall.client;

import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/** Настройки телефона: config/phonecall-settings.properties. */
final class Settings {
    static int wallpaper = 0;
    static boolean left = true;
    static boolean hud = true;
    /** Во время звонка телефон в руке от первого лица (3D) вместо плоского окна. */
    static boolean hud3d = true;
    static int zoom = 1; // 0 крупно, 1 средне, 2 широко
    static boolean sounds = true; // мелодия входящего, гудки
    /** Свои обои: путь относительно .minecraft/phonecall (например, wallpapers/кот.png); пусто — встроенные. */
    static String wallpaperFile = "";
    /** Свой рингтон: имя файла .ogg в .minecraft/phonecall/ringtones; пусто — стандартная мелодия. */
    static String ringtone = "";
    /** Положение 3D-телефона на экране (шаги): вправо (−15..15), вверх (−10..10), дальше = меньше (−6..10). */
    static int phoneDx = 0, phoneDy = 0, phoneDist = 0;
    /** Громкость в процентах (0..100): звуки телефона (мелодия, гудки, щелчки, свой рингтон) и звук сайтов в браузере. */
    static int volume = 100, browserVolume = 100;
    private static boolean loaded = false;

    private Settings() {}

    private static Path file() {
        return FabricLoader.getInstance().getConfigDir().resolve("phonecall-settings.properties");
    }

    /** Какую часть экрана (по высоте) берём в кадр: чем меньше, тем крупнее лицо. */
    static float crop() {
        return new float[]{0.55f, 0.80f, 1.0f}[Math.floorMod(zoom, 3)];
    }

    static void ensureLoaded() {
        if (loaded) return;
        loaded = true;
        try {
            Path f = file();
            if (!Files.exists(f)) return;
            Properties p = new Properties();
            try (Reader r = Files.newBufferedReader(f, StandardCharsets.UTF_8)) {
                p.load(r);
            }
            wallpaper = Math.floorMod(Integer.parseInt(p.getProperty("wallpaper", "0")), Wallpapers.count());
            left = !"right".equals(p.getProperty("side", "left"));
            hud = !"false".equals(p.getProperty("hud", "true"));
            hud3d = !"false".equals(p.getProperty("hud3d", "true"));
            zoom = Math.floorMod(Integer.parseInt(p.getProperty("zoom", "1")), 3);
            sounds = !"false".equals(p.getProperty("sounds", "true"));
            wallpaperFile = p.getProperty("wallpaper_file", "");
            ringtone = p.getProperty("ringtone", "");
            phoneDx = clamp(Integer.parseInt(p.getProperty("phone_dx", "0")), -15, 15);
            phoneDy = clamp(Integer.parseInt(p.getProperty("phone_dy", "0")), -10, 10);
            phoneDist = clamp(Integer.parseInt(p.getProperty("phone_dist", "0")), -6, 10);
            volume = clamp(Integer.parseInt(p.getProperty("volume", "100")), 0, 100);
            browserVolume = clamp(Integer.parseInt(p.getProperty("browser_volume", "100")), 0, 100);
        } catch (IOException | RuntimeException e) {
            PhoneCallClient.LOGGER.warn("Cannot read settings", e);
        }
    }

    static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    static void save() {
        try {
            Properties p = new Properties();
            p.setProperty("wallpaper", String.valueOf(wallpaper));
            p.setProperty("side", left ? "left" : "right");
            p.setProperty("hud", String.valueOf(hud));
            p.setProperty("hud3d", String.valueOf(hud3d));
            p.setProperty("zoom", String.valueOf(zoom));
            p.setProperty("sounds", String.valueOf(sounds));
            p.setProperty("wallpaper_file", wallpaperFile == null ? "" : wallpaperFile);
            p.setProperty("ringtone", ringtone == null ? "" : ringtone);
            p.setProperty("phone_dx", String.valueOf(phoneDx));
            p.setProperty("phone_dy", String.valueOf(phoneDy));
            p.setProperty("phone_dist", String.valueOf(phoneDist));
            p.setProperty("volume", String.valueOf(volume));
            p.setProperty("browser_volume", String.valueOf(browserVolume));
            try (Writer w = Files.newBufferedWriter(file(), StandardCharsets.UTF_8)) {
                p.store(w, "PhoneCall settings");
            }
        } catch (IOException e) {
            PhoneCallClient.LOGGER.warn("Cannot save settings", e);
        }
    }
}
