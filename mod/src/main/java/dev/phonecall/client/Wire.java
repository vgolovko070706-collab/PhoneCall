package dev.phonecall.client;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;

/**
 * Запись и чтение пакетов протокола PhoneCall (версия 2, описан в плагине: dev.phonecall.video.Proto).
 * Строки: [длина u8][UTF-8], числа: big-endian int32.
 */
final class Wire {
    static final int VERSION = 2;

    // phonecall:call, клиент -> сервер
    static final int C_HELLO = 0, C_START = 1, C_INVITE = 2, C_ACCEPT = 3, C_DECLINE = 4, C_HANGUP = 5, C_CAM = 6;
    // phonecall:call, сервер -> клиент
    static final int S_WELCOME = 0, S_RING = 1, S_STATE = 2, S_ENDED = 3, S_ERROR = 4;
    // phonecall:video
    static final int V_FRAME = 1, V_STOP = 2;

    // причины ENDED
    static final int END_NORMAL = 0, END_DECLINED = 1, END_TIMEOUT = 2, END_ALONE = 3, END_CANCELLED = 4;
    // коды ERROR
    static final int ERR_OFFLINE = 1, ERR_BUSY = 2, ERR_NO_PERMISSION = 3, ERR_FULL = 4, ERR_DISABLED = 5,
            ERR_NO_MOD = 6;

    private Wire() {}

    static final class Out {
        private final ByteArrayOutputStream o = new ByteArrayOutputStream(64);

        Out(int type) {
            o.write(type);
        }

        Out u8(int v) {
            o.write(v & 0xFF);
            return this;
        }

        Out i32(int v) {
            o.write(v >>> 24);
            o.write(v >>> 16);
            o.write(v >>> 8);
            o.write(v);
            return this;
        }

        Out str(String s) {
            byte[] b = s.getBytes(StandardCharsets.UTF_8);
            int n = Math.min(b.length, 255);
            o.write(n);
            o.write(b, 0, n);
            return this;
        }

        Out bytes(byte[] b) {
            o.write(b, 0, b.length);
            return this;
        }

        byte[] done() {
            return o.toByteArray();
        }
    }

    static final class In {
        private final byte[] d;
        private int i;

        In(byte[] d, int start) {
            this.d = d;
            this.i = start;
        }

        boolean has(int n) {
            return i + n <= d.length;
        }

        int pos() {
            return i;
        }

        int u8() {
            if (!has(1)) throw new IllegalArgumentException("short packet");
            return d[i++] & 0xFF;
        }

        int i32() {
            if (!has(4)) throw new IllegalArgumentException("short packet");
            int v = ((d[i] & 0xFF) << 24) | ((d[i + 1] & 0xFF) << 16) | ((d[i + 2] & 0xFF) << 8) | (d[i + 3] & 0xFF);
            i += 4;
            return v;
        }

        String str() {
            int n = u8();
            if (!has(n)) throw new IllegalArgumentException("short packet");
            String s = new String(d, i, n, StandardCharsets.UTF_8);
            i += n;
            return s;
        }
    }
}
