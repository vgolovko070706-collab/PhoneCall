package dev.phonecall.video;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Звонки на сервере. Сервер хранит, кто в каком звонке и с каким статусом, и рассылает это всем участникам,
 * поэтому телефоны у всех показывают одно и то же. Голос по-прежнему идёт через Plasmo Voice и /groups.
 */
final class Calls {
    enum St { RINGING, IN_CALL, LEFT, DECLINED, NO_ANSWER, BUSY }

    static final class Member {
        final UUID id;
        final String name;
        St st;
        boolean cam;
        long since;

        Member(UUID id, String name, St st) {
            this.id = id;
            this.name = name;
            this.st = st;
            this.since = System.currentTimeMillis();
        }

        boolean active() {
            return st == St.RINGING || st == St.IN_CALL;
        }

        void set(St s) {
            if (st != s) {
                st = s;
                since = System.currentTimeMillis();
            }
            if (s != St.IN_CALL) cam = false;
        }
    }

    static final class Call {
        final int id;
        final long created = System.currentTimeMillis();
        final Map<UUID, Member> members = new LinkedHashMap<>(); // первый = кто позвонил

        Call(int id) {
            this.id = id;
        }

        int count(St s) {
            int n = 0;
            for (Member m : members.values()) if (m.st == s) n++;
            return n;
        }

        int activeCount() {
            int n = 0;
            for (Member m : members.values()) if (m.active()) n++;
            return n;
        }
    }

    private final PhoneCallVideo plugin;
    private final Map<Integer, Call> calls = new HashMap<>();
    private final Map<UUID, Integer> activeCall = new HashMap<>(); // игрок -> звонок, где он RINGING или IN_CALL
    private int nextId = 1;

    Calls(PhoneCallVideo plugin) {
        this.plugin = plugin;
    }

    // ---------------------------------------------------------------- запросы игроков

    void start(Player p, List<String> names) {
        Call cur = callOf(p.getUniqueId());
        if (cur != null) {
            Member me = cur.members.get(p.getUniqueId());
            if (me != null && me.st == St.IN_CALL) {
                invite(p, names);
                return;
            }
            // ему самому звонили, а он набирает другим: считаем, что входящий он отклонил
            decline(p, cur.id);
        }
        Call c = new Call(nextId++);
        calls.put(c.id, c);
        c.members.put(p.getUniqueId(), new Member(p.getUniqueId(), p.getName(), St.IN_CALL));
        activeCall.put(p.getUniqueId(), c.id);
        for (String n : names) addTarget(c, p, n);
        broadcast(c);
        checkEnd(c);
    }

    void invite(Player p, List<String> names) {
        Call c = callOf(p.getUniqueId());
        if (c == null) {
            start(p, names);
            return;
        }
        Member me = c.members.get(p.getUniqueId());
        if (me == null || me.st != St.IN_CALL) return;
        for (String n : names) addTarget(c, p, n);
        broadcast(c);
    }

    private void addTarget(Call c, Player inviter, String name) {
        if (!Proto.validNick(name)) return;
        Player t = Bukkit.getPlayerExact(name);
        if (t == null) {
            plugin.sendError(inviter, Proto.ERR_OFFLINE, name);
            return;
        }
        if (t.getUniqueId().equals(inviter.getUniqueId())) return;
        Member old = c.members.get(t.getUniqueId());
        if (old != null && old.active()) return;
        if (!t.hasPermission("phonecall.call")) {
            plugin.sendError(inviter, Proto.ERR_NO_PERMISSION, t.getName());
            return;
        }
        if (c.activeCount() >= plugin.cfg().maxMembers) {
            plugin.sendError(inviter, Proto.ERR_FULL, t.getName());
            return;
        }
        Integer other = activeCall.get(t.getUniqueId());
        if (other != null && other != c.id) {
            Member busy = new Member(t.getUniqueId(), t.getName(), St.BUSY);
            c.members.put(t.getUniqueId(), busy);
            plugin.sendError(inviter, Proto.ERR_BUSY, t.getName());
            return;
        }
        Member m = new Member(t.getUniqueId(), t.getName(), St.RINGING);
        c.members.put(t.getUniqueId(), m);
        activeCall.put(t.getUniqueId(), c.id);
        if (plugin.hasMod(t)) {
            plugin.sendCall(t, ring(c, inviter.getName()));
        } else {
            // у игрока нет мода: он увидит только приглашение аддона в чате
            plugin.sendError(inviter, Proto.ERR_NO_MOD, t.getName());
        }
    }

    void accept(Player p, int callId) {
        Call c = calls.get(callId);
        Member m = c == null ? null : c.members.get(p.getUniqueId());
        if (m == null || m.st != St.RINGING) {
            plugin.sendCall(p, ended(callId, Proto.END_CANCELLED));
            return;
        }
        m.set(St.IN_CALL);
        broadcast(c);
    }

    void decline(Player p, int callId) {
        Call c = calls.get(callId);
        Member m = c == null ? null : c.members.get(p.getUniqueId());
        if (m == null || m.st != St.RINGING) return;
        m.set(St.DECLINED);
        activeCall.remove(p.getUniqueId());
        plugin.sendCall(p, ended(c.id, Proto.END_DECLINED));
        broadcast(c);
        checkEnd(c);
    }

    void hangup(Player p) {
        leave(p.getUniqueId(), true);
    }

    void quit(Player p) {
        leave(p.getUniqueId(), false);
    }

    private void leave(UUID id, boolean notify) {
        Call c = callOf(id);
        if (c == null) return;
        Member m = c.members.get(id);
        if (m == null) return;
        boolean wasRinging = m.st == St.RINGING;
        m.set(wasRinging ? St.DECLINED : St.LEFT);
        activeCall.remove(id);
        plugin.videoStopped(c, m);
        if (notify) {
            Player p = Bukkit.getPlayer(id);
            if (p != null) plugin.sendCall(p, ended(c.id, Proto.END_NORMAL));
        }
        broadcast(c);
        checkEnd(c);
    }

    void cam(Player p, boolean on) {
        Call c = callOf(p.getUniqueId());
        if (c == null) return;
        Member m = c.members.get(p.getUniqueId());
        if (m == null || m.st != St.IN_CALL || m.cam == on) return;
        m.cam = on;
        if (!on) plugin.videoStopped(c, m);
        broadcast(c);
    }

    // ---------------------------------------------------------------- таймер

    /** Раз в секунду: «нет ответа» тем, кто не взял трубку. */
    void tick() {
        long now = System.currentTimeMillis();
        long timeout = plugin.cfg().ringTimeoutSec * 1000L;
        for (Call c : new ArrayList<>(calls.values())) {
            boolean changed = false;
            for (Member m : c.members.values()) {
                if (m.st == St.RINGING && now - m.since > timeout) {
                    m.set(St.NO_ANSWER);
                    activeCall.remove(m.id);
                    Player p = Bukkit.getPlayer(m.id);
                    if (p != null) plugin.sendCall(p, ended(c.id, Proto.END_TIMEOUT));
                    changed = true;
                }
            }
            if (changed) {
                broadcast(c);
                checkEnd(c);
            }
        }
    }

    /** Звонок заканчивается, когда в нём не осталось двоих, или когда никто не на линии. */
    private void checkEnd(Call c) {
        int inCall = c.count(St.IN_CALL);
        int active = c.activeCount();
        if (active >= 2 && inCall >= 1) return;
        for (Member m : c.members.values()) {
            if (!m.active()) continue;
            Player p = Bukkit.getPlayer(m.id);
            if (p != null) plugin.sendCall(p, ended(c.id, m.st == St.RINGING ? Proto.END_CANCELLED : Proto.END_ALONE));
            if (m.st == St.IN_CALL) m.set(St.LEFT);
            else m.set(St.NO_ANSWER);
            activeCall.remove(m.id);
            plugin.videoStopped(c, m);
        }
        calls.remove(c.id);
    }

    void clear() {
        for (Call c : new ArrayList<>(calls.values())) {
            for (Member m : c.members.values()) {
                if (!m.active()) continue;
                Player p = Bukkit.getPlayer(m.id);
                if (p != null) plugin.sendCall(p, ended(c.id, Proto.END_NORMAL));
            }
        }
        calls.clear();
        activeCall.clear();
    }

    // ---------------------------------------------------------------- данные

    Call callOf(UUID id) {
        Integer cid = activeCall.get(id);
        return cid == null ? null : calls.get(cid);
    }

    /** Кому отправлять видео игрока: остальным, кто на линии в том же звонке. */
    List<Player> videoTargets(Player from) {
        List<Player> out = new ArrayList<>();
        Call c = callOf(from.getUniqueId());
        if (c == null) return out;
        Member me = c.members.get(from.getUniqueId());
        if (me == null || me.st != St.IN_CALL) return out;
        for (Member m : c.members.values()) {
            if (m.id.equals(from.getUniqueId()) || m.st != St.IN_CALL) continue;
            Player p = Bukkit.getPlayer(m.id);
            if (p != null) out.add(p);
        }
        return out;
    }

    void markCam(Player p) {
        Call c = callOf(p.getUniqueId());
        if (c == null) return;
        Member m = c.members.get(p.getUniqueId());
        if (m != null && m.st == St.IN_CALL && !m.cam) {
            m.cam = true;
            broadcast(c);
        }
    }

    int callCount() {
        return calls.size();
    }

    List<String> describe() {
        List<String> out = new ArrayList<>();
        for (Call c : calls.values()) {
            StringBuilder sb = new StringBuilder("#" + c.id + " (" + (System.currentTimeMillis() - c.created) / 1000 + " c): ");
            Iterator<Member> it = c.members.values().iterator();
            while (it.hasNext()) {
                Member m = it.next();
                sb.append(m.name).append(' ').append(m.st.name().toLowerCase());
                if (m.cam) sb.append(" [cam]");
                if (it.hasNext()) sb.append(", ");
            }
            out.add(sb.toString());
        }
        return out;
    }

    // ---------------------------------------------------------------- пакеты

    private byte[] ring(Call c, String caller) {
        Proto.Out o = new Proto.Out(Proto.S_RING).i32(c.id).str(caller);
        List<Member> list = new ArrayList<>(c.members.values());
        int n = Math.min(list.size(), 32);
        o.u8(n);
        for (int i = 0; i < n; i++) o.str(list.get(i).name);
        return o.done();
    }

    private byte[] state(Call c) {
        Proto.Out o = new Proto.Out(Proto.S_STATE).i32(c.id);
        List<Member> list = new ArrayList<>(c.members.values());
        int n = Math.min(list.size(), 32);
        o.u8(n);
        for (int i = 0; i < n; i++) {
            Member m = list.get(i);
            o.str(m.name).u8(m.st.ordinal()).u8(m.cam ? 1 : 0);
        }
        return o.done();
    }

    static byte[] ended(int id, int reason) {
        return new Proto.Out(Proto.S_ENDED).i32(id).u8(reason).done();
    }

    /** Состояние звонка всем, кто на линии. */
    private void broadcast(Call c) {
        byte[] pkt = state(c);
        for (Member m : c.members.values()) {
            if (m.st != St.IN_CALL) continue;
            Player p = Bukkit.getPlayer(m.id);
            if (p != null) plugin.sendCall(p, pkt);
        }
    }
}
