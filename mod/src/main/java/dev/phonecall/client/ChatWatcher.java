package dev.phonecall.client;

import net.minecraft.network.chat.Component;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Читает системные сообщения аддона pv-addon-groups (точные фразы взяты из его файлов ru_ru.toml и en_us.toml)
 * и обновляет статусы участников. С плагином на сервере статусы приходят от него, а чат только пишется в «Журнал».
 */
final class ChatWatcher {
    static final Deque<String> JOURNAL = new ArrayDeque<>();
    private static long journalUntil = 0;

    private static final int F = Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE;
    // notifications.player_join / player_left / player_kicked
    private static final Pattern JOIN = Pattern.compile("^(.+?) (?:присоединился к группе|joined the group)$", F);
    private static final Pattern LEFT = Pattern.compile("^(.+?) (?:покинул группу|left the group)$", F);
    private static final Pattern KICKED = Pattern.compile("^(.+?) (?:исключён из группы|исключен из группы|was kicked out of the group)$", F);
    // format.invite
    private static final Pattern INVITE = Pattern.compile("^(.+?) (?:пригласил\\(а\\) вас в группу|invited you to join voice group) (.+)$", F);
    // command.invite.success
    private static final Pattern INVITE_SENT = Pattern.compile("^(?:Приглашение отправлено|Invitation sent to) (.+)$", F);
    // вас выгнали, заблокировали или группу удалили
    private static final Pattern GONE = Pattern.compile(
            "^(?:Вы были исключены из группы|You've been kicked out of the group|Вы были заблокированы в группе"
                    + "|You've been banned in the group|Группа удалена|Group was deleted)$", F);
    private static final Pattern NICK = Pattern.compile("[A-Za-z0-9_]{3,16}");

    private ChatWatcher() {}

    /** Вызывается при отправке команды: ближайшие 15 секунд все строки чата пишутся в журнал. */
    static void noteCommand() {
        journalUntil = System.currentTimeMillis() + 15_000;
    }

    static void onMessage(Component message) {
        if (message == null) return;
        String text = clean(message.getString());
        Matcher inv = INVITE.matcher(text);
        if (inv.matches()) {
            String from = lastNick(inv.group(1));
            if (from != null) Incoming.noteInviteText(from);
        }
        Incoming.check(message, text);
        onText(text);
    }

    /** Ник отправителя, если строка является приглашением аддона, иначе null. */
    static String inviteSender(String text) {
        Matcher m = INVITE.matcher(clean(text));
        return m.matches() ? lastNick(m.group(1)) : null;
    }

    /** Убирает переносы, лишние пробелы и коды цвета вида &a, которые аддон иногда не переводит. */
    private static String clean(String s) {
        if (s == null) return "";
        return s.replace('\n', ' ').replaceAll("[&§][0-9a-fk-or]", "").replaceAll("\\s+", " ").trim();
    }

    /** Последнее слово, похожее на ник (перед ником бывают префиксы и значки). */
    private static String lastNick(String part) {
        if (part.startsWith("&")) return null; // так аддон по-русски пишет «вы вошли в группу <название>»
        Matcher m = NICK.matcher(part);
        String last = null;
        while (m.find()) last = m.group();
        return last;
    }

    private static void onText(String text) {
        if (text.isBlank()) return;
        long now = System.currentTimeMillis();
        String low = text.toLowerCase(Locale.ROOT);
        boolean groupish = low.contains("group") || low.contains("груп") || low.contains("приглашение");

        if (now < journalUntil || (CallState.active() && groupish)) {
            JOURNAL.addLast(text);
            while (JOURNAL.size() > 40) JOURNAL.removeFirst();
        }

        if (!CallState.active() || CallState.ending()) return;

        if (GONE.matcher(text).matches()) {
            CallState.hangup("Голосовая группа закрыта");
            return;
        }
        // с плагином статусы точные, чат не нужен
        if (CallState.serverId != -1 && CallSync.available()) return;

        Matcher m;
        if ((m = JOIN.matcher(text)).matches()) {
            set(lastNick(m.group(1)), CallState.St.IN_CALL);
        } else if ((m = LEFT.matcher(text)).matches() || (m = KICKED.matcher(text)).matches()) {
            set(lastNick(m.group(1)), CallState.St.LEFT);
        } else if ((m = INVITE_SENT.matcher(text)).matches()) {
            CallState.Member mem = find(lastNick(m.group(1)));
            if (mem != null && mem.st != CallState.St.IN_CALL) mem.set(CallState.St.RINGING);
        }
    }

    private static CallState.Member find(String nick) {
        if (nick == null) return null;
        return CallState.get(nick);
    }

    private static void set(String nick, CallState.St st) {
        CallState.Member m = find(nick);
        if (m == null || nick.equalsIgnoreCase(Faces.self())) return;
        m.set(st);
        if (st == CallState.St.IN_CALL) CallState.markConnected();
    }
}
