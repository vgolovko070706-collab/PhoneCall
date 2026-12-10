package dev.phonecall.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * Экранная клавиатура телефона (как на смартфоне): русская ЙЦУКЕН, английская QWERTY, цифры и знаки, Shift,
 * стереть, пробел, Enter и «спрятать». Появляется сама, когда на сайте нажали в поле ввода или редактируется
 * адресная строка, и по кнопке с клавиатурой внизу браузера.
 */
final class PhoneKeyboard {
    /** Куда печатать: поле на сайте или адресная строка. */
    interface Target {
        void type(String text);

        void backspace();

        void enter();
    }

    /** Добавить нажимаемую область (PhoneScreen.hit). */
    interface Hits {
        void add(int x, int y, int w, int h, Runnable action);
    }

    static final int HEIGHT = 66;
    private static final String[][] RU = {{"й", "ц", "у", "к", "е", "н", "г", "ш", "щ", "з", "х"},
            {"ф", "ы", "в", "а", "п", "р", "о", "л", "д", "ж", "э"}, {"я", "ч", "с", "м", "и", "т", "ь", "б", "ю"}};
    private static final String[][] EN = {{"q", "w", "e", "r", "t", "y", "u", "i", "o", "p"},
            {"a", "s", "d", "f", "g", "h", "j", "k", "l"}, {"z", "x", "c", "v", "b", "n", "m"}};
    private static final String[][] SYM = {{"1", "2", "3", "4", "5", "6", "7", "8", "9", "0"},
            {"-", "/", ":", ";", "(", ")", "&", "@", "\""}, {".", ",", "?", "!", "'", "#", "%", "+"}};

    private static boolean ru = true, shift = false, symbols = false;
    /** Спрятана кнопкой «⌄» до следующего поля ввода. */
    private static boolean hidden = false;
    /** Показана кнопкой внизу браузера, даже если поле на сайте не определилось. */
    private static boolean forced = false;
    private static boolean lastEditing = false;

    private PhoneKeyboard() {}

    /** Показывать ли клавиатуру сейчас. */
    static boolean visible(boolean editing) {
        if (editing != lastEditing) {
            lastEditing = editing;
            if (editing) hidden = false;
        }
        return forced || (editing && !hidden);
    }

    static void toggle() {
        if (forced || (lastEditing && !hidden)) {
            forced = false;
            hidden = true;
        } else {
            forced = true;
            hidden = false;
        }
    }

    static void reset() {
        forced = false;
        hidden = false;
        shift = false;
    }

    /** Печать на страницу браузера: символы как набранные, Backspace и Enter как клавиши. */
    static final Target PAGE = new Target() {
        @Override
        public void type(String text) {
            text.codePoints().forEach(cp -> WebBrowser.charTyped(new net.minecraft.client.input.CharacterEvent(cp)));
        }

        @Override
        public void backspace() {
            press(InputConstants.KEY_BACKSPACE);
        }

        @Override
        public void enter() {
            press(InputConstants.KEY_RETURN);
        }

        private void press(int key) {
            var e = new net.minecraft.client.input.KeyEvent(key, 0, 0);
            WebBrowser.key(e, true);
            WebBrowser.key(e, false);
        }
    };

    /** Нарисовать клавиатуру в прямоугольнике (x, y, w, HEIGHT) и добавить нажатия. */
    static void draw(GuiGraphicsExtractor g, int x, int y, int w, int mx, int my, Hits hits, Target t) {
        Gfx.fill(g, x, y, x + w, y + HEIGHT, 0xF21C1C1E);
        String[][] rows = symbols ? SYM : (ru ? RU : EN);
        int pad = 2, gap = 2, kh = 13;
        int ky = y + pad;
        int maxKeys = rows[0].length;
        int kw = (w - 2 * pad - (maxKeys - 1) * gap) / maxKeys;
        for (int r = 0; r < 3; r++) {
            String[] row = rows[r];
            int special = r == 2 ? 1 : 0; // в третьем ряду слева Shift (или ничего у знаков), справа «стереть»
            int sideW = (w - 2 * pad - row.length * (kw + gap) - gap) / 2;
            int rowW = row.length * kw + (row.length - 1) * gap;
            int kx = x + (w - rowW) / 2;
            if (special == 1) {
                // Shift слева и «стереть» справа на свободных краях
                int sw = Math.max(12, sideW);
                if (!symbols) {
                    key(g, x + pad, ky, sw, kh, shift ? "⇧" : "⇧", shift ? 0xFFE5E5EA : 0xFF3A3A3C,
                            shift ? 0xFF000000 : Gfx.WHITE, mx, my, hits, () -> shift = !shift);
                }
                key(g, x + w - pad - sw, ky, sw, kh, "←", 0xFF3A3A3C, Gfx.WHITE, mx, my, hits, t::backspace);
            }
            for (String s : row) {
                String label = shift && !symbols ? s.toUpperCase() : s;
                final String out = label;
                key(g, kx, ky, kw, kh, label, 0xFF5A5A5E, Gfx.WHITE, mx, my, hits, () -> {
                    t.type(out);
                    if (shift) shift = false; // как на телефоне: заглавная только одна
                });
                kx += kw + gap;
            }
            ky += kh + gap;
        }
        // нижний ряд: 123/АБВ, язык, пробел, Enter, спрятать
        int bx = x + pad;
        int small = 20, enterW = 22, hideW = 14;
        int spaceW = w - 2 * pad - small * 2 - enterW - hideW - gap * 4;
        key(g, bx, ky, small, kh, symbols ? (ru ? "АБВ" : "ABC") : "123", 0xFF3A3A3C, Gfx.WHITE, mx, my, hits,
                () -> symbols = !symbols);
        bx += small + gap;
        key(g, bx, ky, small, kh, ru ? "RU" : "EN", 0xFF3A3A3C, Gfx.WHITE, mx, my, hits, () -> {
            ru = !ru;
            symbols = false;
        });
        bx += small + gap;
        key(g, bx, ky, spaceW, kh, ru ? "пробел" : "space", 0xFF5A5A5E, 0xFFB0B0B5, mx, my, hits, () -> t.type(" "));
        bx += spaceW + gap;
        key(g, bx, ky, enterW, kh, "⏎", 0xFF0A84FF, Gfx.WHITE, mx, my, hits, t::enter);
        bx += enterW + gap;
        key(g, bx, ky, hideW, kh, "⌄", 0xFF3A3A3C, Gfx.WHITE, mx, my, hits, PhoneKeyboard::toggle);
    }

    private static void key(GuiGraphicsExtractor g, int x, int y, int w, int h, String label, int color, int text,
                            int mx, int my, Hits hits, Runnable action) {
        boolean hov = mx >= x && mx < x + w && my >= y && my < y + h;
        Gfx.rounded(g, x, y, x + w, y + h, 3, hov ? Gfx.lighten(color, 30) : color);
        Gfx.centered(g, Gfx.fit(label, w - 2), x + w / 2, y + (h - 8) / 2, text);
        hits.add(x, y, w, h, action);
    }
}
