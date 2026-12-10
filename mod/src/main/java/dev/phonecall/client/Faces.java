package dev.phonecall.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.PlayerFaceExtractor;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Игроки на сервере и их скины (лица). Список обновляется раз в полсекунды. */
final class Faces {
    private static final Map<String, PlayerInfo> CACHE = new HashMap<>();
    private static final List<String> ONLINE = new ArrayList<>();

    private Faces() {}

    static String self() {
        Minecraft mc = Minecraft.getInstance();
        return mc.player != null ? mc.player.getName().getString() : "Вы";
    }

    static void refresh() {
        ONLINE.clear();
        Minecraft mc = Minecraft.getInstance();
        ClientPacketListener conn = mc.getConnection();
        if (conn == null) return;
        String me = self().toLowerCase(Locale.ROOT);
        for (PlayerInfo info : conn.getOnlinePlayers()) {
            String n = info.getProfile().name();
            CACHE.put(n.toLowerCase(Locale.ROOT), info);
            if (!n.toLowerCase(Locale.ROOT).equals(me)) ONLINE.add(n);
        }
    }

    /** Ники онлайн без вас. */
    static List<String> online() {
        return ONLINE;
    }

    static boolean hasData() {
        return !ONLINE.isEmpty();
    }

    static boolean isOnline(String nick) {
        for (String n : ONLINE) if (n.equalsIgnoreCase(nick)) return true;
        return false;
    }

    /** Лицо с настоящим скином, а если игрока ни разу не видели, то цветная заглушка. */
    static void draw(GuiGraphicsExtractor g, String nick, int x, int y, int size) {
        PlayerInfo info = CACHE.get(nick.toLowerCase(Locale.ROOT));
        if (info == null && nick.equalsIgnoreCase(self())) {
            Minecraft mc = Minecraft.getInstance();
            ClientPacketListener conn = mc.getConnection();
            if (conn != null && mc.player != null) info = conn.getPlayerInfo(mc.player.getUUID());
        }
        if (info != null) {
            PlayerFaceExtractor.extractRenderState(g, info.getSkin(), x, y, size);
        } else {
            Gfx.avatar(g, nick, x, y, size);
        }
    }
}
