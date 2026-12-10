package dev.phonecall.client;

import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * История звонков: config/phonecall-recents.txt (последние 40).
 * Строка: время, G/D (группа или личный), ники через запятую, секунды, направление.
 * Направление добавлено в 0.8.0 и в старых строках отсутствует (тогда считается «исходящий»).
 */
final class Recents {
    /**
     * dir: O исходящий, I входящий (ответили), N исходящий без ответа, M пропущенный, X вы отклонили.
     */
    record Entry(long time, boolean group, List<String> names, int seconds, char dir) {
        boolean missed() {
            return dir == 'M';
        }
    }

    private static final List<Entry> LIST = new ArrayList<>(); // новые в конце
    private static boolean loaded = false;
    private static int unseenMissed = 0;

    private Recents() {}

    private static Path file() {
        return FabricLoader.getInstance().getConfigDir().resolve("phonecall-recents.txt");
    }

    static List<Entry> all() {
        load();
        return LIST;
    }

    static void add(Entry e) {
        load();
        LIST.add(e);
        while (LIST.size() > 40) LIST.remove(0);
        if (e.missed()) unseenMissed++;
        save();
    }

    /** Пропущенные, которые ещё не смотрели (значок на «Истории»). */
    static int unseenMissed() {
        return unseenMissed;
    }

    static void markSeen() {
        unseenMissed = 0;
    }

    static void clear() {
        load();
        LIST.clear();
        unseenMissed = 0;
        save();
    }

    private static void load() {
        if (loaded) return;
        loaded = true;
        try {
            Path f = file();
            if (!Files.exists(f)) return;
            for (String line : Files.readAllLines(f, StandardCharsets.UTF_8)) {
                String[] p = line.split("\t");
                if (p.length < 4) continue;
                try {
                    char dir = p.length > 4 && !p[4].isEmpty() ? p[4].charAt(0) : 'O';
                    LIST.add(new Entry(Long.parseLong(p[0]), "G".equals(p[1]),
                            new ArrayList<>(Arrays.asList(p[2].split(","))), Integer.parseInt(p[3]), dir));
                } catch (NumberFormatException ignored) {
                    // битая строка, пропускаем
                }
            }
        } catch (IOException e) {
            PhoneCallClient.LOGGER.warn("Cannot read recents", e);
        }
    }

    private static void save() {
        try {
            List<String> lines = new ArrayList<>();
            for (Entry e : LIST) {
                lines.add(e.time() + "\t" + (e.group() ? "G" : "D") + "\t" + String.join(",", e.names()) + "\t"
                        + e.seconds() + "\t" + e.dir());
            }
            Files.write(file(), lines, StandardCharsets.UTF_8);
        } catch (IOException e) {
            PhoneCallClient.LOGGER.warn("Cannot save recents", e);
        }
    }
}
