package dev.phonecall.client;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.util.ArrayList;
import java.util.List;

/** Всё, что видно во время игры: баннер входящего звонка, окно звонка и короткие сообщения. */
final class CallHud {
    private CallHud() {}

    static void render(GuiGraphicsExtractor g, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.gui.screen() != null) return; // при открытом телефоне он рисует себя сам

        boolean banner = drawBanner(g);
        if (!banner) drawToast(g);

        if (!CallState.active() || !Settings.hud) return;
        if (PhoneDisplay.shown()) return; // звонок виден на 3D-телефоне в руке
        List<CallState.Member> ms = new ArrayList<>(CallState.members.values());
        if (CallState.type == CallState.Type.DIRECT && ms.size() == 2) {
            drawDirect(g, ms.get(1));
        } else {
            drawList(g, ms);
        }
    }

    // ---------------------------------------------------------------- баннер и сообщения

    private static boolean drawBanner(GuiGraphicsExtractor g) {
        Incoming.Invite inv = Incoming.pending();
        if (inv == null) return false;
        int w = 190, h = 40;
        int x = (g.guiWidth() - w) / 2, y = 8;
        // лёгкое покачивание, как у вибрации
        long t = System.currentTimeMillis() % 2000;
        if (t < 300) x += (int) Math.round(Math.sin(t / 300.0 * Math.PI * 6) * 2);

        Gfx.shadow(g, x, y + 2, x + w, y + h + 2, 6, 0x90000000);
        Gfx.rounded(g, x, y, x + w, y + h, 12, 0xF21B1C20);
        Gfx.rounded(g, x + 1, y + 1, x + w - 1, y + h / 2, 11, 0x10FFFFFF);
        if (Contacts.validNick(inv.from)) {
            Faces.draw(g, inv.from, x + 9, y + 9, 22);
        } else {
            Gfx.avatar(g, "?", x + 9, y + 9, 22);
        }
        g.nextStratum();
        Gfx.text(g, Gfx.fit(Contacts.displayName(inv.from), w - 104), x + 38, y + 9, Gfx.WHITE);
        Gfx.text(g, inv.members.size() > 2 ? "Групповой звонок" : "Входящий звонок", x + 38, y + 21, Gfx.GRAY);
        Gfx.circle(g, x + w - 48, y + h / 2, 22, Gfx.GREEN);
        Icons.drawCentered(g, "call", x + w - 48, y + h / 2, 12, Gfx.WHITE);
        Gfx.circle(g, x + w - 20, y + h / 2, 22, Gfx.RED);
        Icons.drawCentered(g, "hangup", x + w - 20, y + h / 2, 12, Gfx.WHITE);
        Gfx.centered(g, "Y принять  ·  N отклонить", x + w / 2, y + h + 5, 0xCCFFFFFF);
        return true;
    }

    private static void drawToast(GuiGraphicsExtractor g) {
        String s = Toast.current();
        if (s == null) return;
        int w = Math.min(g.guiWidth() - 20, Gfx.width(s) + 16);
        int x = (g.guiWidth() - w) / 2, y = 10;
        Gfx.rounded(g, x, y, x + w, y + 16, 8, 0xE61B1C20);
        Gfx.centered(g, Gfx.fit(s, w - 10), g.guiWidth() / 2, y + 4, Gfx.WHITE);
    }

    // ---------------------------------------------------------------- личный звонок

    /**
     * Личный звонок во время игры, как FaceTime на телефоне: собеседник на весь экран,
     * сверху имя и время, справа сверху вы, внизу кнопки (во время игры это подсказка: K открывает телефон).
     */
    private static void drawDirect(GuiGraphicsExtractor g, CallState.Member other) {
        final int w = 104, h = 176;
        int x = Settings.left ? 8 : g.guiWidth() - w - 8;
        int y = (g.guiHeight() - h) / 2 - 10;
        boolean ending = CallState.ending();
        boolean[] seen = new boolean[2]; // [0] идёт видео, [1] собеседник рядом (видна модель)

        Gfx.phoneBody(g, x, y, w, h, Settings.wallpaper, ending ? 0xFF5A5E68 : 0xFF2F8F57, (fx, fy, fw, fh) -> {
            seen[0] = VideoLink.drawRemote(g, other.nick, fx, fy, fx + fw, fy + fh);
            if (!seen[0]) {
                g.fillGradient(fx, fy, fx + fw, fy + fh, 0xFF26303F, 0xFF07090C);
                seen[1] = Selfie.draw(g, other.nick, fx, fy + 26, fx + fw, fy + fh - 30);
                if (!seen[1]) Faces.draw(g, other.nick, fx + fw / 2 - 18, fy + fh / 2 - 24, 36);
            }
        });
        int sx = x + Gfx.INSET, sy = y + Gfx.INSET, sw = w - 2 * Gfx.INSET, sh = h - 2 * Gfx.INSET;
        boolean cam = CallState.camMode != CallState.CamMode.OFF && !ending;
        int iw = 24, ih = 32;

        // затемнение сверху и снизу
        g.fillGradient(sx, sy, sx + sw, sy + 36, 0xB4000000, 0x00000000);
        g.fillGradient(sx, sy + sh - 36, sx + sw, sy + sh, 0x00000000, 0xB4000000);

        // имя и состояние
        int nameW = sw - 2 * (cam ? iw + 3 : 6);
        Gfx.centered(g, Gfx.fit(Contacts.displayName(other.nick), nameW), x + w / 2, sy + 12, Gfx.WHITE);
        int col;
        String st;
        if (ending) {
            st = CallState.endText;
            col = Gfx.RED;
        } else {
            switch (other.st) {
                case RINGING -> {
                    st = "Набираем...";
                    col = Gfx.YELLOW;
                }
                case IN_CALL -> {
                    st = CallState.elapsed() + (seen[0] ? "" : (seen[1] ? "  рядом" : ""));
                    col = 0xFFD8F5E0;
                }
                default -> {
                    st = CallState.statusLine(other);
                    col = other.st == CallState.St.DECLINED || other.st == CallState.St.BUSY ? Gfx.RED : Gfx.GRAY;
                }
            }
        }
        Gfx.smallCentered(g, st, x + w / 2, sy + 22, nameW, col);

        // вы, справа сверху; красная точка: видео уходит собеседнику
        if (cam) {
            int ix = sx + sw - iw - 3, iy = sy + 11;
            Gfx.shadow(g, ix + 1, iy + 2, ix + iw - 1, iy + ih + 2, 3, 0x55000000);
            Gfx.rounded(g, ix - 1, iy - 1, ix + iw + 1, iy + ih + 1, 4, 0xE6FFFFFF);
            Gfx.rounded(g, ix, iy, ix + iw, iy + ih, 3, 0xFF0F2A3A);
            g.nextStratum();
            if (!VideoLink.drawLocal(g, ix, iy, ix + iw, iy + ih, 3)) {
                Selfie.draw(g, Faces.self(), ix, iy, ix + iw, iy + ih);
            }
            g.nextStratum();
            if (CallSync.videoAvailable()) Gfx.rounded(g, ix + iw - 6, iy + 2, ix + iw - 2, iy + 6, 2, Gfx.RED);
        }

        // кнопки внизу (во время игры это подсказка: нажмите K, чтобы открыть телефон)
        if (!ending) {
            int cy = sy + sh - 17;
            Gfx.circle(g, x + w / 2 - 16, cy, 18, cam ? Gfx.GREEN : 0xCC3A3D44);
            Icons.drawCentered(g, "camera", x + w / 2 - 16, cy, 10, Gfx.WHITE);
            Gfx.circle(g, x + w / 2 + 16, cy, 18, Gfx.RED);
            Icons.drawCentered(g, "hangup", x + w / 2 + 16, cy, 10, Gfx.WHITE);
            Gfx.smallCentered(g, "K  телефон", x + w / 2, cy - 21, sw, 0xCCFFFFFF);
        }
    }

    // ---------------------------------------------------------------- список участников

    private static void drawList(GuiGraphicsExtractor g, List<CallState.Member> ms) {
        int rows = Math.min(ms.size(), 6);
        final int w = 108;
        int h = 44 + rows * 18 + 16;
        boolean right = !Settings.left;
        int x = right ? g.guiWidth() - w - 8 : 8;
        int y = (g.guiHeight() - h) / 2;
        boolean ending = CallState.ending();

        Gfx.phoneBody(g, x, y, w, h, Settings.wallpaper, ending ? 0xFF5A5E68 : 0xFF2F8F57);
        int sx = x + Gfx.INSET, sy = y + Gfx.INSET, sw = w - 2 * Gfx.INSET, sh = h - 2 * Gfx.INSET;
        Gfx.rounded(g, sx, sy, sx + sw, sy + sh, 7, 0xC80E0F12);
        String head = ending ? Gfx.fit(CallState.endText, w - 20) : CallState.elapsed();
        Gfx.centered(g, head, x + w / 2, y + 17, ending ? Gfx.WHITE : Gfx.GREEN);

        for (int i = 0; i < rows; i++) {
            CallState.Member m = ms.get(i);
            int ry = y + 31 + i * 18;
            if (m.speaking) Gfx.rounded(g, x + 9, ry - 1, x + 27, ry + 17, 3, Gfx.GREEN);
            Faces.draw(g, m.nick, x + 10, ry, 16);
            String name = i == 0 ? "Вы" : Contacts.displayName(m.nick);
            Gfx.text(g, Gfx.fit(name, w - 58), x + 31, ry + 4, m.active() ? Gfx.WHITE : Gfx.DIM);
            int dot = switch (m.st) {
                case IN_CALL -> Gfx.GREEN;
                case RINGING -> Gfx.YELLOW;
                case DECLINED, BUSY -> Gfx.RED;
                default -> Gfx.DIM;
            };
            if (m.cam && i > 0) Icons.draw(g, "camera", x + w - 26, ry + 4, 8, Gfx.RED);
            Gfx.rounded(g, x + w - 16, ry + 5, x + w - 10, ry + 11, 3, dot);
        }
        if (ms.size() > rows) Gfx.text(g, "+" + (ms.size() - rows), x + w - 22, y + h - 30, Gfx.GRAY);
        Gfx.centered(g, "K: телефон", x + w / 2, y + h - 19, Gfx.GRAY);
    }
}
