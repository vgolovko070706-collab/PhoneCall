package dev.phonecall.client;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Заметки, как в iPhone: каждая заметка это текстовый файл в .minecraft/phonecall/notes (UTF-8),
 * заголовок это первая непустая строка. Удалённые уходят в папку deleted.
 */
final class Notes {
    record Note(Path file, String text, long modified) {
        String title() {
            for (String line : text.split("\n", -1)) {
                String t = line.strip();
                if (!t.isEmpty()) return t;
            }
            return "Новая заметка";
        }

        /** Вторая непустая строка (под заголовком в списке). */
        String preview() {
            boolean first = true;
            for (String line : text.split("\n", -1)) {
                String t = line.strip();
                if (t.isEmpty()) continue;
                if (first) {
                    first = false;
                    continue;
                }
                return t;
            }
            return "Нет дополнительного текста";
        }
    }

    /** Не больше стольких символов в одной заметке. */
    static final int MAX_CHARS = 4000;

    private static List<Note> cache = null;

    private Notes() {}

    /** Все заметки, новые сверху (список перечитывается после refresh). */
    static List<Note> all() {
        if (cache == null) refresh();
        return cache;
    }

    static void refresh() {
        List<Note> out = new ArrayList<>();
        for (Path f : PhoneFiles.list(PhoneFiles.notes(), ".txt")) {
            try {
                String text = Files.readString(f, StandardCharsets.UTF_8).replace("\r\n", "\n");
                out.add(new Note(f, text, PhoneFiles.modified(f)));
            } catch (IOException | RuntimeException e) {
                PhoneCallClient.LOGGER.warn("PhoneCall: cannot read note " + f, e);
            }
        }
        cache = out;
    }

    /** Файл для новой заметки (создаётся при первом сохранении непустого текста). */
    static Path newFile() {
        return PhoneFiles.notes().resolve("note-" + System.currentTimeMillis() + ".txt");
    }

    static String read(Path f) {
        try {
            return Files.exists(f) ? Files.readString(f, StandardCharsets.UTF_8).replace("\r\n", "\n") : "";
        } catch (IOException | RuntimeException e) {
            return "";
        }
    }

    /** Сохранить текст; пустая заметка не сохраняется (и файл удаляется). */
    static void save(Path f, String text) {
        try {
            if (text.isBlank()) {
                Files.deleteIfExists(f);
            } else if (!text.equals(read(f))) {
                Files.writeString(f, text.replace("\n", "\r\n"), StandardCharsets.UTF_8);
            }
        } catch (IOException e) {
            PhoneCallClient.LOGGER.warn("PhoneCall: cannot save note " + f, e);
            Toast.show("Не удалось сохранить заметку");
        }
        cache = null;
    }

    static void delete(Path f) {
        if (Files.exists(f)) PhoneFiles.moveToDeleted(f);
        cache = null;
    }
}
