package dev.phonecall.client;

import java.nio.file.Path;
import java.util.List;

/** Галерея: фото из .minecraft/phonecall/gallery (PNG и JPG), новые сверху. */
final class Gallery {
    private static List<Path> cache = null;

    private Gallery() {}

    static List<Path> photos() {
        if (cache == null) refresh();
        return cache;
    }

    static void refresh() {
        cache = PhoneFiles.list(PhoneFiles.gallery(), ".png", ".jpg", ".jpeg");
    }

    /** Последнее фото или null. */
    static Path last() {
        List<Path> p = photos();
        return p.isEmpty() ? null : p.get(0);
    }

    /** Удалить фото (в папку deleted). Если оно стояло обоями, вернуть встроенные обои. */
    static void delete(Path f) {
        Pictures.forget(f);
        if (f.equals(Wallpapers.custom())) {
            Settings.wallpaperFile = "";
            Settings.save();
        }
        PhoneFiles.moveToDeleted(f);
        refresh();
    }
}
