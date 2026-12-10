package dev.phonecall.client;

import com.mojang.blaze3d.Blaze3D;
import net.minecraft.client.Minecraft;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

/**
 * Папки телефона в папке игры (.minecraft/phonecall): фото (gallery), свои обои (wallpapers),
 * рингтоны (ringtones), заметки (notes) и удалённое (deleted). В папках обоев и рингтонов лежит
 * «КАК ПОЛЬЗОВАТЬСЯ.txt».
 */
final class PhoneFiles {
    private PhoneFiles() {}

    static Path root() {
        return Minecraft.getInstance().gameDirectory.toPath().resolve("phonecall");
    }

    static Path gallery() {
        return ensure(root().resolve("gallery"), """
                Фото с камеры телефона (приложение «Камера»).
                Сюда можно класть и свои картинки PNG или JPG: они появятся в «Галерее».
                """);
    }

    static Path wallpapers() {
        return ensure(root().resolve("wallpapers"), """
                Свои обои для телефона.

                Положите сюда картинку PNG или JPG размером ровно %d x %d пикселей (вертикальная).
                Картинки другого размера телефон не возьмёт и покажет, какой у них размер.
                Затем в телефоне: Опции -> Свои обои -> выберите картинку.

                Фото из «Камеры» уже нужного размера: их можно поставить обоями прямо из «Галереи».
                """.formatted(Wallpapers.REQ_W, Wallpapers.REQ_H));
    }

    static Path ringtones() {
        return ensure(root().resolve("ringtones"), """
                Свои рингтоны для входящих звонков.

                Положите сюда звуки в формате .ogg (Ogg Vorbis).
                Файл mp3 сначала переведите в ogg (например, в программе Audacity:
                Файл -> Экспорт -> Ogg Vorbis, или любым онлайн-конвертером mp3 -> ogg).
                Затем в телефоне: Опции -> Рингтон -> выберите звук.
                """);
    }

    static Path notes() {
        return ensure(root().resolve("notes"), null);
    }

    static Path deleted() {
        return ensure(root().resolve("deleted"), null);
    }

    /** Создать папку (и подсказку в ней), если её нет. */
    private static Path ensure(Path dir, String readme) {
        try {
            Files.createDirectories(dir);
            if (readme != null) {
                Path help = dir.resolve("КАК ПОЛЬЗОВАТЬСЯ.txt");
                if (!Files.exists(help)) Files.writeString(help, readme.replace("\n", "\r\n"), StandardCharsets.UTF_8);
            }
        } catch (IOException e) {
            PhoneCallClient.LOGGER.warn("PhoneCall: cannot create " + dir, e);
        }
        return dir;
    }

    /** Открыть папку в проводнике. */
    static void open(Path dir) {
        try {
            Blaze3D.openPath(dir);
        } catch (RuntimeException e) {
            PhoneCallClient.LOGGER.warn("PhoneCall: cannot open " + dir, e);
            Toast.show("Не удалось открыть папку");
        }
    }

    /** Файлы с такими расширениями, новые сверху. */
    static List<Path> list(Path dir, String... exts) {
        List<Path> out = new ArrayList<>();
        try (Stream<Path> s = Files.list(dir)) {
            s.filter(Files::isRegularFile).filter(f -> hasExt(f, exts)).forEach(out::add);
        } catch (IOException e) {
            return out;
        }
        out.sort(Comparator.comparingLong(PhoneFiles::modified).reversed());
        return out;
    }

    static boolean hasExt(Path f, String... exts) {
        String n = f.getFileName().toString().toLowerCase(Locale.ROOT);
        for (String e : exts) {
            if (n.endsWith(e)) return true;
        }
        return false;
    }

    static long modified(Path f) {
        try {
            return Files.getLastModifiedTime(f).toMillis();
        } catch (IOException e) {
            return 0L;
        }
    }

    /** Имя файла без расширения. */
    static String baseName(Path f) {
        String n = f.getFileName().toString();
        int dot = n.lastIndexOf('.');
        return dot > 0 ? n.substring(0, dot) : n;
    }

    /** Путь относительно папки phonecall (так он хранится в настройках). */
    static String relative(Path f) {
        try {
            return root().relativize(f).toString().replace('\\', '/');
        } catch (IllegalArgumentException e) {
            return f.toString();
        }
    }

    static Path fromRelative(String rel) {
        return root().resolve(rel);
    }

    /** Убрать файл в папку deleted (не стирать насовсем). */
    static boolean moveToDeleted(Path f) {
        try {
            Path to = deleted().resolve(f.getFileName().toString());
            if (Files.exists(to)) to = deleted().resolve(System.currentTimeMillis() + "-" + f.getFileName());
            Files.move(f, to, StandardCopyOption.REPLACE_EXISTING);
            return true;
        } catch (IOException e) {
            PhoneCallClient.LOGGER.warn("PhoneCall: cannot delete " + f, e);
            return false;
        }
    }
}
