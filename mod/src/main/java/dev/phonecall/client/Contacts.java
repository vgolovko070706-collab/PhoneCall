package dev.phonecall.client;

import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Друзья с вашими именами. Файл: config/phonecall-contacts.txt (ник, табуляция, имя). */
final class Contacts {
    record Contact(String nick, String alias) {
        String display() {
            return (alias == null || alias.isBlank()) ? nick : alias;
        }
    }

    private static final List<Contact> LIST = new ArrayList<>();
    private static boolean loaded = false;

    private Contacts() {}

    static boolean validNick(String s) {
        return s != null && s.matches("[A-Za-z0-9_]{3,16}");
    }

    static List<Contact> all() {
        load();
        return LIST;
    }

    static Contact get(String nick) {
        load();
        for (Contact c : LIST) if (c.nick().equalsIgnoreCase(nick)) return c;
        return null;
    }

    static boolean isFriend(String nick) {
        return get(nick) != null;
    }

    /** Имя, которое вы дали контакту, а если его нет, то ник. */
    static String displayName(String nick) {
        Contact c = get(nick);
        return c != null ? c.display() : nick;
    }

    static void add(String nick, String alias) {
        load();
        LIST.removeIf(c -> c.nick().equalsIgnoreCase(nick));
        LIST.add(new Contact(nick, clean(alias)));
        save();
    }

    static void remove(String nick) {
        load();
        LIST.removeIf(c -> c.nick().equalsIgnoreCase(nick));
        save();
    }

    private static String clean(String s) {
        return s == null ? "" : s.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ').trim();
    }

    private static Path file() {
        return FabricLoader.getInstance().getConfigDir().resolve("phonecall-contacts.txt");
    }

    private static void load() {
        if (loaded) return;
        loaded = true;
        try {
            Path f = file();
            if (!Files.exists(f)) return;
            for (String line : Files.readAllLines(f, StandardCharsets.UTF_8)) {
                String[] p = line.split("\t", 2);
                if (p.length > 0 && validNick(p[0])) {
                    LIST.add(new Contact(p[0], p.length > 1 ? p[1] : ""));
                }
            }
        } catch (IOException e) {
            PhoneCallClient.LOGGER.warn("Cannot read contacts", e);
        }
    }

    private static void save() {
        try {
            List<String> lines = new ArrayList<>();
            for (Contact c : LIST) lines.add(c.nick() + "\t" + (c.alias() == null ? "" : c.alias()));
            Files.write(file(), lines, StandardCharsets.UTF_8);
        } catch (IOException e) {
            PhoneCallClient.LOGGER.warn("Cannot save contacts", e);
        }
    }
}
