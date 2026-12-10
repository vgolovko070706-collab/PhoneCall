package dev.phonecall.client;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;

import java.util.ArrayList;
import java.util.List;

/**
 * Синхронизация звонков через плагин PhoneCallVideo на сервере (канал phonecall:call).
 * Если плагина нет, мод работает как раньше: статусы берутся из сообщений аддона групп в чате.
 */
final class CallSync {
    private static boolean helloSent = false;
    private static boolean welcomed = false;
    private static int flags = 0;
    private static int serverVersion = 0;
    static int videoRes = 160;
    static int videoFps = 5;

    private CallSync() {}

    /** Плагин есть и звонки разрешены: статусы приходят с сервера. */
    static boolean available() {
        return welcomed && (flags & 1) != 0 && ClientPlayNetworking.canSend(CallPacket.TYPE);
    }

    /** Плагин есть и видео разрешено. */
    static boolean videoAvailable() {
        return welcomed && (flags & 2) != 0 && ClientPlayNetworking.canSend(VideoPacket.TYPE);
    }

    static boolean pluginPresent() {
        return welcomed;
    }

    static int serverVersion() {
        return serverVersion;
    }

    static void reset() {
        helloSent = false;
        welcomed = false;
        flags = 0;
        serverVersion = 0;
        videoRes = 160;
        videoFps = 5;
    }

    static void tick() {
        if (!helloSent && ClientPlayNetworking.canSend(CallPacket.TYPE)) {
            helloSent = send(new Wire.Out(Wire.C_HELLO).u8(Wire.VERSION).done());
        }
    }

    // ---------------------------------------------------------------- отправка

    private static boolean send(byte[] data) {
        try {
            if (Minecraft.getInstance().getConnection() == null) return false;
            ClientPlayNetworking.send(new CallPacket(data));
            return true;
        } catch (RuntimeException e) {
            PhoneCallClient.LOGGER.warn("PhoneCall: cannot send call packet", e);
            return false;
        }
    }

    private static byte[] names(int type, List<String> nicks) {
        Wire.Out o = new Wire.Out(type);
        int n = Math.min(nicks.size(), 32);
        o.u8(n);
        for (int i = 0; i < n; i++) o.str(nicks.get(i));
        return o.done();
    }

    static void start(List<String> nicks) {
        if (available()) send(names(Wire.C_START, nicks));
    }

    static void invite(List<String> nicks) {
        if (available()) send(names(Wire.C_INVITE, nicks));
    }

    static void accept(int id) {
        if (available() && id >= 0) send(new Wire.Out(Wire.C_ACCEPT).i32(id).done());
    }

    static void decline(int id) {
        if (available() && id >= 0) send(new Wire.Out(Wire.C_DECLINE).i32(id).done());
    }

    static void hangup() {
        if (available()) send(new Wire.Out(Wire.C_HANGUP).done());
    }

    static void cam(boolean on) {
        if (available()) send(new Wire.Out(Wire.C_CAM).u8(on ? 1 : 0).done());
    }

    // ---------------------------------------------------------------- приём

    static void onPacket(byte[] d) {
        if (d.length == 0) return;
        try {
            Wire.In in = new Wire.In(d, 1);
            switch (d[0]) {
                case Wire.S_WELCOME -> {
                    serverVersion = in.u8();
                    flags = in.u8();
                    videoRes = Math.max(32, Math.min(240, in.u8()));
                    videoFps = Math.max(1, Math.min(20, in.u8()));
                    welcomed = true;
                    PhoneCallClient.LOGGER.info("PhoneCall server plugin v{} (calls={}, video={}, {} px, {} fps)",
                            serverVersion, (flags & 1) != 0, (flags & 2) != 0, videoRes, videoFps);
                }
                case Wire.S_RING -> {
                    int id = in.i32();
                    String caller = in.str();
                    int n = in.u8();
                    List<String> members = new ArrayList<>();
                    for (int i = 0; i < n; i++) members.add(in.str());
                    Incoming.onRing(id, caller, members);
                }
                case Wire.S_STATE -> {
                    int id = in.i32();
                    int n = in.u8();
                    List<CallState.Remote> list = new ArrayList<>();
                    for (int i = 0; i < n; i++) {
                        String nick = in.str();
                        int st = in.u8();
                        boolean cam = in.u8() != 0;
                        CallState.St[] all = CallState.St.values();
                        list.add(new CallState.Remote(nick, all[Math.min(st, all.length - 1)], cam));
                    }
                    CallState.applyServer(id, list);
                }
                case Wire.S_ENDED -> {
                    int id = in.i32();
                    int reason = in.has(1) ? in.u8() : Wire.END_NORMAL;
                    if (!Incoming.onServerEnded(id, reason)) CallState.serverEnded(id, reason);
                }
                case Wire.S_ERROR -> {
                    int code = in.u8();
                    String nick = in.has(1) ? in.str() : "";
                    if (!nick.isEmpty() && (code == Wire.ERR_OFFLINE || code == Wire.ERR_BUSY
                            || code == Wire.ERR_NO_PERMISSION)) {
                        PhoneCallClient.cancelInvites(nick);
                    }
                    Toast.show(errorText(code, nick));
                }
                default -> { }
            }
        } catch (IllegalArgumentException e) {
            PhoneCallClient.LOGGER.warn("PhoneCall: bad packet from server");
        }
    }

    private static String errorText(int code, String nick) {
        String who = nick.isEmpty() ? "" : Contacts.displayName(nick);
        return switch (code) {
            case Wire.ERR_OFFLINE -> who + " не в сети";
            case Wire.ERR_BUSY -> who + " занят другим звонком";
            case Wire.ERR_NO_PERMISSION -> "Нет прав на звонки" + (who.isEmpty() ? "" : ": " + who);
            case Wire.ERR_FULL -> "Звонок заполнен";
            case Wire.ERR_DISABLED -> "Звонки на сервере выключены";
            case Wire.ERR_NO_MOD -> "У " + who + " нет мода: он увидит приглашение в чате";
            default -> "Ошибка сервера (" + code + ")";
        };
    }
}
