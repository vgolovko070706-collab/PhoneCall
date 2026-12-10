package dev.phonecall.client;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Состояние звонка на нашей стороне.
 * С плагином на сервере статусы приходят от него (applyServer), без плагина определяются по сообщениям аддона в чате.
 */
final class CallState {
    enum Type { NONE, DIRECT, GROUP }

    /** Порядок совпадает с плагином (номер статуса в пакете STATE). */
    enum St { RINGING, IN_CALL, LEFT, DECLINED, NO_ANSWER, BUSY }

    /** OFF: видео не передаётся, FRONT: фронтальная камера (селфи из руки), BACK: основная камера (то, что вы видите). */
    enum CamMode { OFF, FRONT, BACK }

    record Remote(String nick, St st, boolean cam) {}

    static final class Member {
        final String nick;
        St st;
        boolean speaking;
        boolean seenOnline;
        boolean cam;
        long since;

        Member(String nick, St st) {
            this.nick = nick;
            this.st = st;
            this.since = System.currentTimeMillis();
        }

        void set(St s) {
            if (st != s) {
                st = s;
                since = System.currentTimeMillis();
            }
            if (s != St.IN_CALL) {
                speaking = false;
                cam = false;
            }
        }

        boolean active() {
            return st == St.RINGING || st == St.IN_CALL;
        }
    }

    static Type type = Type.NONE;
    static long startMs;
    static long connectedMs;            // когда кто-то впервые взял трубку (для длительности)
    static CamMode camMode = CamMode.OFF;
    static int serverId = -1;           // номер звонка на сервере (если есть плагин)
    static boolean outgoing = true;     // мы звонили (для истории)
    static long endAt = 0;              // звонок завершён: показываем итог и закрываем в это время
    static String endText = "";
    private static long aloneSince = 0;
    static final Map<String, Member> members = new LinkedHashMap<>(); // первый = вы

    private CallState() {}

    private static String key(String nick) {
        return nick.toLowerCase(Locale.ROOT);
    }

    static boolean active() {
        return type != Type.NONE;
    }

    /** Звонок закончился, на экране ещё показывается итог. */
    static boolean ending() {
        return active() && endAt > 0;
    }

    static boolean has(String nick) {
        return members.containsKey(key(nick));
    }

    static Member get(String nick) {
        return members.get(key(nick));
    }

    /** У участника звонка сейчас включена камера (по данным плагина). */
    static boolean camOn(String nick) {
        Member m = get(nick);
        return m != null && m.cam && m.st == St.IN_CALL;
    }

    /** Участник сейчас в звонке или ему набирают. */
    static boolean busy(String nick) {
        Member m = get(nick);
        return m != null && m.active();
    }

    static void start(String self, List<String> invited, boolean outgoingCall) {
        members.clear();
        members.put(key(self), new Member(self, St.IN_CALL));
        for (String n : invited) {
            if (!n.equalsIgnoreCase(self)) members.put(key(n), new Member(n, outgoingCall ? St.RINGING : St.IN_CALL));
        }
        type = members.size() <= 2 ? Type.DIRECT : Type.GROUP;
        startMs = System.currentTimeMillis();
        connectedMs = outgoingCall ? 0 : startMs;
        camMode = CamMode.OFF;
        serverId = -1;
        outgoing = outgoingCall;
        endAt = 0;
        endText = "";
        aloneSince = 0;
    }

    static void invite(String nick) {
        Member m = get(nick);
        if (m == null) members.put(key(nick), new Member(nick, St.RINGING));
        else m.set(St.RINGING);
        if (members.size() > 2) type = Type.GROUP;
    }

    /** Окончательно сбросить звонок (без записи в историю). */
    static void end() {
        type = Type.NONE;
        members.clear();
        camMode = CamMode.OFF;
        serverId = -1;
        endAt = 0;
        endText = "";
    }

    /**
     * Положить трубку: история, выход из голосовой группы, сообщение плагину.
     * После этого 2 секунды показывается «Звонок завершён».
     */
    static void hangup(String why) {
        if (!active() || ending()) return;
        record();
        CallSync.hangup();
        PhoneCallClient.cancelInvites(null);
        PhoneCallClient.schedule("groups leave", 0);
        ChatWatcher.noteCommand();
        if (camMode != CamMode.OFF) CallSync.cam(false);
        camMode = CamMode.OFF;
        serverId = -1;
        finishSoon(why);
        Sounds.hangup();
    }

    private static void finishSoon(String why) {
        endText = why == null ? "Звонок завершён" : why;
        endAt = System.currentTimeMillis() + 2200;
        for (Member m : members.values()) m.speaking = false;
    }

    private static void record() {
        List<String> others = others();
        if (others.isEmpty()) return;
        char dir = outgoing ? 'O' : 'I';
        boolean anyone = connectedMs > 0;
        if (outgoing && !anyone) dir = 'N'; // никто не ответил
        Recents.add(new Recents.Entry(System.currentTimeMillis(), others.size() > 1, others,
                anyone ? (int) ((System.currentTimeMillis() - connectedMs) / 1000) : 0, dir));
    }

    /** Все, кроме вас. */
    static List<String> others() {
        List<String> out = new ArrayList<>();
        boolean first = true;
        for (Member m : members.values()) {
            if (first) {
                first = false;
                continue;
            }
            out.add(m.nick);
        }
        return out;
    }

    static List<Member> otherMembers() {
        List<Member> out = new ArrayList<>();
        boolean first = true;
        for (Member m : members.values()) {
            if (first) {
                first = false;
                continue;
            }
            out.add(m);
        }
        return out;
    }

    static String title() {
        List<String> o = others();
        if (type == Type.DIRECT && !o.isEmpty()) return Contacts.displayName(o.get(0));
        return "Группа (" + members.size() + ")";
    }

    static void setSpeaking(String nick, boolean v) {
        Member m = get(nick);
        if (m != null && m.st == St.IN_CALL) m.speaking = v;
    }

    static void markConnected() {
        if (connectedMs == 0) {
            connectedMs = System.currentTimeMillis();
            Sounds.connected();
        }
    }

    static String elapsed() {
        if (connectedMs == 0) return "00:00";
        long s = Math.max(0, (System.currentTimeMillis() - connectedMs) / 1000);
        return s >= 3600 ? String.format("%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60)
                : String.format("%02d:%02d", s / 60, s % 60);
    }

    // ---------------------------------------------------------------- данные с сервера

    /** Пакет STATE от плагина: полный список участников и их статусы. */
    static void applyServer(int id, List<Remote> list) {
        String self = Faces.self();
        boolean meIn = false;
        for (Remote r : list) {
            if (r.nick().equalsIgnoreCase(self) && r.st() == St.IN_CALL) meIn = true;
        }
        if (!meIn) return;
        if (ending()) return;
        if (!active()) {
            // звонок на сервере есть, а у нас нет (например, приняли с другого экрана): собираем заново
            List<String> others = new ArrayList<>();
            for (Remote r : list) if (!r.nick().equalsIgnoreCase(self)) others.add(r.nick());
            start(self, others, false);
        }
        serverId = id;

        Map<String, Member> next = new LinkedHashMap<>();
        Member me = members.get(key(self));
        if (me == null) me = new Member(self, St.IN_CALL);
        next.put(key(self), me);
        for (Remote r : list) {
            if (r.nick().equalsIgnoreCase(self)) {
                continue;
            }
            Member m = members.get(key(r.nick()));
            if (m == null) m = new Member(r.nick(), r.st());
            St before = m.st;
            m.set(r.st());
            m.cam = r.cam() && r.st() == St.IN_CALL;
            if (r.st() == St.IN_CALL && before != St.IN_CALL) markConnected();
            next.put(key(r.nick()), m);
        }
        members.clear();
        members.putAll(next);
        if (type != Type.GROUP) type = members.size() <= 2 ? Type.DIRECT : Type.GROUP;
    }

    /** Пакет ENDED от плагина: звонок для нас закончился (все вышли, отклонили или не ответили). */
    static void serverEnded(int id, int reason) {
        if (!active() || ending()) return;
        if (serverId != -1 && serverId != id) return;
        String why = switch (reason) {
            case Wire.END_ALONE -> {
                Member other = type == Type.DIRECT && !otherMembers().isEmpty() ? otherMembers().get(0) : null;
                if (other != null && other.st == St.DECLINED) yield "Отклонил звонок";
                if (other != null && other.st == St.NO_ANSWER) yield "Нет ответа";
                if (other != null && other.st == St.BUSY) yield "Занят";
                if (otherMembers().isEmpty() || (other != null && other.st == St.RINGING)) yield "Не дозвонились";
                yield "Все вышли";
            }
            case Wire.END_TIMEOUT -> "Нет ответа";
            default -> "Звонок завершён";
        };
        record();
        PhoneCallClient.cancelInvites(null);
        PhoneCallClient.schedule("groups leave", 0);
        ChatWatcher.noteCommand();
        camMode = CamMode.OFF;
        serverId = -1;
        finishSoon(why);
        Sounds.hangup();
    }

    /** Раз в секунду: закрыть завершённый звонок, «нет ответа» и «вышел с сервера» без плагина. */
    static void tick() {
        if (!active()) return;
        long now = System.currentTimeMillis();
        if (endAt > 0) {
            if (now >= endAt) end();
            return;
        }
        boolean server = serverId != -1 && CallSync.available();
        boolean anyActive = false;
        for (Member m : otherMembers()) {
            if (!server) {
                if (Faces.isOnline(m.nick)) m.seenOnline = true;
                if (m.st == St.RINGING && now - m.since > 60_000) m.set(St.NO_ANSWER);
                if (m.active() && m.seenOnline && Faces.hasData() && !Faces.isOnline(m.nick)) m.set(St.LEFT);
            }
            if (m.st == St.IN_CALL) markConnected();
            if (m.active()) anyActive = true;
        }
        // все остальные вышли, отклонили или не ответили: через 3 секунды кладём трубку сами
        if (!anyActive && !otherMembers().isEmpty()) {
            if (aloneSince == 0) aloneSince = now;
            else if (now - aloneSince > 3000) hangup(type == Type.DIRECT ? statusLine(otherMembers().get(0)) : "Все вышли");
        } else {
            aloneSince = 0;
        }
    }

    static String statusLine(Member m) {
        return switch (m.st) {
            case RINGING -> "Набираем...";
            case IN_CALL -> "В звонке";
            case LEFT -> "Вышел из звонка";
            case DECLINED -> "Отклонил звонок";
            case NO_ANSWER -> "Нет ответа";
            case BUSY -> "Занят";
        };
    }
}
