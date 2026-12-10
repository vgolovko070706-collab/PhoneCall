package dev.phonecall.client;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Входящие звонки. Источники два, и они сливаются в один баннер:
 *  1) плагин на сервере присылает RING (точно знаем, кто звонит и номер звонка);
 *  2) аддон pv-addon-groups присылает в чат «X пригласил(а) вас в группу [...]» и отдельной строкой
 *     кнопку «→ Присоединиться» с командой /groups join &lt;UUID&gt;. Эта команда нужна, чтобы попасть в голосовую группу.
 */
final class Incoming {
    static final class Invite {
        String from;
        int callId = -1;
        String command;          // /groups join <uuid> из чата (может прийти позже RING)
        List<String> members = new ArrayList<>();
        final long at = System.currentTimeMillis();

        Invite(String from) {
            this.from = from;
        }
    }

    private static final long RING_MS = 45_000;

    private static Invite pending = null;
    private static Invite acceptedWaiting = null; // приняли, а команды /groups join ещё нет
    private static long acceptedAt = 0;
    private static long suppressUntil = 0;
    private static String lastInviteFrom = null;
    private static long lastInviteAt = 0;

    private Incoming() {}

    /** После /groups browse в чат приходят кнопки «Присоединиться» без приглашения: их не считать звонком. */
    static void suppress() {
        suppressUntil = System.currentTimeMillis() + 8_000;
    }

    static Invite pending() {
        if (pending != null && System.currentTimeMillis() - pending.at > RING_MS) {
            missed(pending);
            pending = null;
        }
        return pending;
    }

    private static void missed(Invite inv) {
        if (Contacts.validNick(inv.from)) {
            List<String> names = inv.members.isEmpty() ? List.of(inv.from) : others(inv);
            Recents.add(new Recents.Entry(System.currentTimeMillis(), names.size() > 1, names, 0, 'M'));
            Toast.show("Пропущенный звонок: " + Contacts.displayName(inv.from));
        }
    }

    private static List<String> others(Invite inv) {
        List<String> out = new ArrayList<>();
        String self = Faces.self();
        for (String n : inv.members) if (!n.equalsIgnoreCase(self) && Contacts.validNick(n)) out.add(n);
        if (out.isEmpty() && Contacts.validNick(inv.from)) out.add(inv.from);
        return out;
    }

    // ---------------------------------------------------------------- от плагина

    static void onRing(int id, String caller, List<String> members) {
        if (CallState.active() && !CallState.ending() && CallState.serverId == id) return;
        Invite cur = pending();
        if (cur == null || !cur.from.equalsIgnoreCase(caller)) {
            cur = new Invite(caller);
            pending = cur;
        }
        cur.from = caller;
        cur.callId = id;
        cur.members = new ArrayList<>(members);
    }

    /** ENDED от плагина. true, если это был наш входящий (он отменён или истёк). */
    static boolean onServerEnded(int id, int reason) {
        if (pending != null && pending.callId == id) {
            if (reason != Wire.END_DECLINED) missed(pending);
            pending = null;
            return true;
        }
        return false;
    }

    // ---------------------------------------------------------------- из чата

    /** Строка «X пригласил(а) вас в группу [...]»: запоминаем, от кого. Кнопка придёт следующей строкой. */
    static void noteInviteText(String nick) {
        lastInviteFrom = nick;
        lastInviteAt = System.currentTimeMillis();
    }

    static void check(Component msg, String text) {
        String cmd = findJoin(msg);
        if (cmd == null) return;
        long now = System.currentTimeMillis();

        // приняли раньше, чем пришла команда: выполняем сразу
        if (acceptedWaiting != null && now - acceptedAt < 15_000) {
            run(cmd);
            acceptedWaiting = null;
            return;
        }

        boolean invited = now - lastInviteAt < 3_000;
        String sender = invited ? lastInviteFrom : ChatWatcher.inviteSender(text);
        if (sender == null && now < suppressUntil) return; // это список /groups browse, а не приглашение
        if (sender == null) sender = guessSender(text);

        Invite cur = pending();
        if (cur != null && (cur.from.equalsIgnoreCase(sender) || cur.command == null && !Contacts.validNick(sender))) {
            cur.command = cmd;
            return;
        }
        if (cur != null && cur.command != null && cur.command.equals(cmd)) return;
        Invite inv = new Invite(sender);
        inv.command = cmd;
        pending = inv;
    }

    private static String findJoin(Component msg) {
        final String[] found = {null};
        msg.visit((style, s) -> {
            if (found[0] == null) {
                ClickEvent ev = style.getClickEvent();
                String cmd = null;
                if (ev instanceof ClickEvent.RunCommand rc) cmd = rc.command();
                else if (ev instanceof ClickEvent.SuggestCommand sc) cmd = sc.command();
                if (cmd != null) {
                    String low = cmd.toLowerCase(Locale.ROOT).trim();
                    if (low.startsWith("/groups join") || low.startsWith("groups join")) found[0] = cmd.trim();
                }
            }
            return Optional.empty();
        }, Style.EMPTY);
        return found[0];
    }

    private static String guessSender(String text) {
        String low = text.toLowerCase(Locale.ROOT);
        for (String n : Faces.online()) {
            if (low.contains(n.toLowerCase(Locale.ROOT))) return n;
        }
        return "Неизвестный";
    }

    // ---------------------------------------------------------------- действия

    private static void run(String command) {
        String cmd = command.startsWith("/") ? command.substring(1) : command;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) mc.player.connection.sendCommand(cmd);
        ChatWatcher.noteCommand();
    }

    static void accept() {
        Invite inv = pending();
        if (inv == null) return;
        pending = null;
        if (CallState.active() && !CallState.ending()) {
            // уже в другом звонке: сначала выходим из него
            CallState.hangup("Переключились на новый звонок");
        }
        if (CallState.ending()) CallState.end();

        CallSync.accept(inv.callId);
        if (inv.command != null) {
            run(inv.command);
        } else {
            acceptedWaiting = inv;
            acceptedAt = System.currentTimeMillis();
        }

        String self = Faces.self();
        List<String> others = others(inv);
        CallState.start(self, others, false);
        CallState.serverId = inv.callId;
        CallState.Member m = Contacts.validNick(inv.from) ? CallState.get(inv.from) : null;
        if (m != null) m.set(CallState.St.IN_CALL);
        CallState.markConnected();
    }

    static void decline() {
        Invite inv = pending();
        if (inv == null) return;
        pending = null;
        CallSync.decline(inv.callId);
        if (Contacts.validNick(inv.from)) {
            List<String> names = others(inv);
            Recents.add(new Recents.Entry(System.currentTimeMillis(), names.size() > 1, names, 0, 'X'));
        }
    }

    static void reset() {
        pending = null;
        acceptedWaiting = null;
        lastInviteFrom = null;
    }
}
