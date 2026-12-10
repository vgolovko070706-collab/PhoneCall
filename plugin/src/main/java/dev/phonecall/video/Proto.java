package dev.phonecall.video;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;

/**
 * Протокол мода PhoneCall (версия 2). Строки: [длина u8][UTF-8], числа: big-endian int32.
 *
 * Канал phonecall:call (управление звонками)
 *   клиент -> сервер: 0 HELLO   [версия]
 *                     1 START   [n][ник]...       позвонить (если вы уже в звонке, то пригласить)
 *                     2 INVITE  [n][ник]...       пригласить в текущий звонок
 *                     3 ACCEPT  [id]              принять входящий
 *                     4 DECLINE [id]              отклонить входящий
 *                     5 HANGUP                    выйти из звонка
 *                     6 CAM     [0/1]             камера выключена / включена
 *   сервер -> клиент: 0 WELCOME [версия][флаги: 1 звонки, 2 видео][разрешение][кадров в секунду]
 *                     1 RING    [id][кто звонит][n][ник]...   входящий звонок и кто уже в нём
 *                     2 STATE   [id][n]([ник][статус][камера])...  состояние звонка (первым идёт создатель)
 *                     3 ENDED   [id][причина]   звонок для вас закончен
 *                     4 ERROR   [код][ник]
 *
 * Канал phonecall:video (кадры JPEG)
 *   клиент -> сервер: 1 FRAME [jpeg...], 2 STOP
 *   сервер -> клиент: 1 FRAME [ник][jpeg...], 2 STOP [ник]
 */
final class Proto {
    static final int VERSION = 2;
    static final String CH_CALL = "phonecall:call";
    static final String CH_VIDEO = "phonecall:video";

    // клиент -> сервер
    static final int C_HELLO = 0, C_START = 1, C_INVITE = 2, C_ACCEPT = 3, C_DECLINE = 4, C_HANGUP = 5, C_CAM = 6;
    // сервер -> клиент
    static final int S_WELCOME = 0, S_RING = 1, S_STATE = 2, S_ENDED = 3, S_ERROR = 4;
    // видео
    static final int V_FRAME = 1, V_STOP = 2;

    // причины ENDED
    static final int END_NORMAL = 0, END_DECLINED = 1, END_TIMEOUT = 2, END_ALONE = 3, END_CANCELLED = 4;
    // коды ERROR
    static final int ERR_OFFLINE = 1, ERR_BUSY = 2, ERR_NO_PERMISSION = 3, ERR_FULL = 4, ERR_DISABLED = 5,
            ERR_NO_MOD = 6;

    private Proto() {}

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

        Out bytes(byte[] b, int off, int len) {
            o.write(b, off, len);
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

    static boolean validNick(String s) {
        return s != null && s.matches("[A-Za-z0-9_]{1,16}");
    }
}
