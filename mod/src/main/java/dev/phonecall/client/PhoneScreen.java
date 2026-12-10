package dev.phonecall.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Телефон на экране: главная с ярлыками и доком, звонок, друзья, онлайн, история, журнал, опции,
 * «Камера», «Галерея», «Заметки», свои обои и рингтоны.
 */
public class PhoneScreen extends Screen {
    private enum Page { HOME, NEWCALL, CONTACTS, EDIT, CALL, RECENTS, JOURNAL, SETTINGS,
        CAMERA, GALLERY, PHOTO, NOTES, NOTE, WALLPAPERS, RINGTONES, BROWSER, PHONE_POS, VOLUME }

    private record Hit(int x, int y, int w, int h, Runnable action) {
        boolean contains(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    private record App(String label, String icon, int color, Runnable action) {}

    private static final int PW = 150;
    private static final Locale RU = Locale.of("ru");
    private static final DateTimeFormatter HM = DateTimeFormatter.ofPattern("HH:mm");
    private static final DateTimeFormatter DM = DateTimeFormatter.ofPattern("EEEE, d MMMM", RU);
    private static final DateTimeFormatter HIST_DAY = DateTimeFormatter.ofPattern("d MMM", RU);

    private static Page page = Page.HOME;
    private static boolean inviteMode = false;
    private static int tab = 0;               // 0 друзья, 1 онлайн
    private static String editNick = "";
    private static final Set<String> picked = new LinkedHashSet<>();
    /** Открытое фото в галерее. */
    private static int photoIdx = 0;
    /** Открытая заметка и её текст (текст живёт здесь, пока окно пересоздаётся). */
    private static Path notePath = null;
    private static String noteText = "";
    /** Удаление по второму нажатию: что и когда «взвели». */
    private static String deleteArmed = "";
    private static long deleteArmedAt = 0;
    /** Свои обои: подходящие файлы и неподходящие (с причиной), читаются при входе на страницу. */
    private static List<Path> wallOk = List.of();
    private static List<String> wallBad = List.of();
    /** Браузер: идёт ввод адреса в строке сверху. */
    private static boolean editingUrl = false;
    /** Браузер повёрнут горизонтально (видео). */
    private static boolean landscape = false;
    /** «Владелец» включённого ввода текста (SDL): игра присылает набранные буквы, только пока ввод включён. */
    private static final Object BROWSER_INPUT = new Object();

    private final List<Hit> hits = new ArrayList<>();
    private int scroll = 0;
    private int maxScroll = 0;

    private int px, py, ph, sx, sy, sw, sh, cx0, cw, top, bottom;
    private EditBox filterBox, aliasBox;
    private MultiLineEditBox noteBox;
    private EditBox urlBox;
    /** Где на экране телефона страница браузера (в единицах интерфейса) и зажата ли на ней кнопка мыши. */
    private int bx, by, bw, bh;
    private boolean browserPressed = false;
    private int lastCssX, lastCssY;
    /** Последней была клавиша движения: её символ (w, a, s, d, пробел) странице не отдаём. */
    private boolean skipNextChar = false;

    public PhoneScreen() {
        super(Component.literal("Телефон"));
    }

    /** Открыть сразу на экране звонка (после «Принять»). */
    static PhoneScreen onCall() {
        leave(page, Page.CALL); // например, заметка, которую печатали, когда пришёл звонок
        page = Page.CALL;
        return new PhoneScreen();
    }

    /** Для самотеста: открыть на странице по имени (CAMERA, GALLERY, NOTES...). */
    static PhoneScreen openOn(String name) {
        Page to = Page.valueOf(name);
        leave(page, to);
        page = to;
        enter(page);
        return new PhoneScreen();
    }

    /** Для самотеста: открыть заметку. */
    static PhoneScreen openNote(Path f) {
        leave(page, Page.NOTE);
        notePath = f;
        noteText = Notes.read(f);
        page = Page.NOTE;
        return new PhoneScreen();
    }

    /** Открыт видоискатель «Камеры» (для VideoLink и PhonePose). */
    static boolean cameraOpen() {
        return page == Page.CAMERA;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    // ---------------------------------------------------------------- инициализация

    @Override
    protected void init() {
        Settings.ensureLoaded();
        ph = Math.min(280, this.height - 8);
        px = Settings.left ? 10 : this.width - PW - 10;
        py = Math.max(4, (this.height - ph) / 2);
        sx = px + Gfx.INSET;
        sy = py + Gfx.INSET;
        sw = PW - 2 * Gfx.INSET;
        sh = ph - 2 * Gfx.INSET;
        cx0 = sx + 6;
        cw = sw - 12;
        top = sy + 18;
        bottom = sy + sh - 16;
        Faces.refresh();
        if (page == Page.CALL && !CallState.active()) page = Page.HOME;

        // корпус и всё содержимое рисуются первым элементом, поля ввода идут поверх
        addRenderableOnly((Renderable) (g, mx, my, pt) -> {
            // на 3D-телефоне подсветка кнопок тоже по точке на его экране
            float[] m = PhoneMirror.map(mx, my);
            if (m == null) drawPhone(g, mx, my);
            else if (Float.isNaN(m[0])) drawPhone(g, -10000, -10000);
            else drawPhone(g, (int) m[0], (int) m[1]);
        });

        if (page == Page.NEWCALL) {
            filterBox = new EditBox(this.font, cx0 + 14, sy + 38, cw - 16, 14, Component.literal("Поиск"));
            filterBox.setHint(Component.literal("Ник или поиск"));
            filterBox.setMaxLength(16);
            filterBox.setBordered(false);
            filterBox.setResponder(s -> scroll = 0);
            addRenderableWidget(filterBox);
        } else if (page == Page.EDIT) {
            aliasBox = new EditBox(this.font, cx0 + 4, sy + 96, cw - 8, 14, Component.literal("Имя"));
            aliasBox.setHint(Component.literal("Как записать"));
            aliasBox.setMaxLength(24);
            aliasBox.setBordered(false);
            Contacts.Contact c = Contacts.get(editNick);
            if (c != null && c.alias() != null) aliasBox.setValue(c.alias());
            addRenderableWidget(aliasBox);
        } else if (page == Page.NOTE) {
            int ey = sy + 46;
            noteBox = MultiLineEditBox.builder()
                    .setX(cx0)
                    .setY(ey)
                    .setShowBackground(false)
                    .setShowDecorations(false)
                    .setTextColor(0xFFF2F2F7)
                    .setCursorColor(NOTE_YELLOW)
                    .setTextShadow(false)
                    .setPlaceholder(Component.literal("Начните писать..."))
                    .build(this.font, cw, bottom - ey - 2, Component.literal("Заметка"));
            noteBox.setCharacterLimit(Notes.MAX_CHARS);
            noteBox.setValue(noteText, true);
            noteBox.setValueListener(v -> noteText = v);
            addRenderableWidget(noteBox);
            setInitialFocus(noteBox);
        } else if (page == Page.BROWSER && editingUrl) {
            urlBox = new EditBox(this.font, cx0 + 5, sy + 16, cw - 10, 10, Component.literal("Адрес"));
            urlBox.setBordered(false);
            urlBox.setMaxLength(2048);
            urlBox.setHint(Component.literal("Поиск или адрес сайта"));
            urlBox.setValue(WebBrowser.url());
            addRenderableWidget(urlBox);
            setInitialFocus(urlBox);
        }
    }

    private static final int NOTE_YELLOW = 0xFFFFD60A;

    private void go(Page p) {
        leave(page, p);
        page = p;
        scroll = 0;
        maxScroll = 0;
        enter(p);
        rebuildWidgets();
    }

    /** Уходим со страницы: заметка сохраняется, прослушивание рингтона останавливается. */
    private static void leave(Page from, Page to) {
        if (from == Page.NOTE && to != Page.NOTE) saveNote();
        if ((from == Page.RINGTONES || from == Page.VOLUME) && to != from) Ringtones.stop();
        if (from == Page.BROWSER && to != Page.BROWSER) {
            editingUrl = false;
            PhoneKeyboard.reset();
            net.minecraft.client.Minecraft.getInstance().textInputManager().stopTextInput(BROWSER_INPUT);
            if (landscape) {
                landscape = false;
                WebBrowser.exitFullscreen();
            }
        }
    }

    /** Заходим на страницу: списки файлов перечитываются. */
    private static void enter(Page p) {
        switch (p) {
            case RECENTS -> Recents.markSeen();
            case GALLERY, CAMERA -> Gallery.refresh();
            case NOTES -> Notes.refresh();
            case WALLPAPERS -> scanWallpapers();
            // Chromium уже скачан: запускаем сразу; если нет, страница спросит разрешения на загрузку
            case BROWSER -> {
                if (WebBrowser.installed() && WebBrowser.state() == WebBrowser.State.IDLE) WebBrowser.start();
            }
            default -> {
            }
        }
    }

    private static void saveNote() {
        if (notePath != null) Notes.save(notePath, noteText);
    }

    /**
     * Окно телефона закрыто: сохранить заметку, выключить прослушивание. Горизонтальный браузер не сбрасываем:
     * телефон может остаться закреплённым (J) и показывать видео дальше.
     */
    @Override
    public void removed() {
        if (page == Page.NOTE) saveNote();
        if (page == Page.RINGTONES) Ringtones.stop();
        editingUrl = false;
        net.minecraft.client.Minecraft.getInstance().textInputManager().stopTextInput(BROWSER_INPUT);
        PhoneLook.stop();
        super.removed();
    }

    /** Куда ведёт «назад» с этой страницы. */
    private static Page parent(Page p) {
        return switch (p) {
            case EDIT -> Page.CONTACTS;
            case PHOTO -> Page.GALLERY;
            case NOTE -> Page.NOTES;
            case WALLPAPERS, RINGTONES, PHONE_POS, VOLUME -> Page.SETTINGS;
            default -> Page.HOME;
        };
    }

    /** Второе нажатие подряд (за 3 с) подтверждает удаление. */
    private static boolean confirmDelete(String key) {
        long now = System.currentTimeMillis();
        if (key.equals(deleteArmed) && now - deleteArmedAt < 3000) {
            deleteArmed = "";
            return true;
        }
        deleteArmed = key;
        deleteArmedAt = now;
        Toast.show("Нажмите ещё раз, чтобы удалить");
        return false;
    }

    // ---------------------------------------------------------------- ввод

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        // правая кнопка: пока зажата, мышь поворачивает камеру (по телефону и странице она не нажимает)
        if (event.button() == InputConstants.MOUSE_BUTTON_RIGHT) {
            PhoneLook.start();
            return true;
        }
        // телефон показан на 3D-модели в руке: точку на мониторе переводим в точку на (невидимом) плоском телефоне
        float[] m = PhoneMirror.map(event.x(), event.y());
        if (m != null) {
            if (Float.isNaN(m[0])) return true; // мимо экрана телефона
            event = new MouseButtonEvent(m[0], m[1], event.buttonInfo());
        }
        double mx = event.x();
        double my = event.y();
        for (int i = hits.size() - 1; i >= 0; i--) {
            Hit h = hits.get(i);
            if (h.contains(mx, my)) {
                Sounds.click();
                h.action().run();
                return true;
            }
        }
        // нажатие по странице браузера
        if (page == Page.BROWSER && WebBrowser.ready() && inBrowser(mx, my)) {
            if (editingUrl) {
                editingUrl = false;
                rebuildWidgets();
            }
            int[] c = css(mx, my);
            WebBrowser.mouseButton(c[0], c[1], event.button(), true, doubleClick ? 2 : 1, event.modifiers());
            browserPressed = true;
            return true;
        }
        return super.mouseClicked(event, doubleClick);
    }

    // ---------------------------------------------------------------- ввод в браузер

    private boolean inBrowser(double mx, double my) {
        if (landscapeActive()) return mx >= sx && mx < sx + sw && my >= sy && my < sy + sh;
        return mx >= bx && mx < bx + bw && my >= by && my < by + bh;
    }

    // ---------------------------------------------------------------- горизонтальный телефон

    /** Повернуть телефон горизонтально (видео) или обратно. Вызывается и со страницы «во весь экран». */
    static void setLandscape(boolean on) {
        if (on && page != Page.BROWSER) return;
        landscape = on;
        if (!on) WebBrowser.exitFullscreen();
    }

    /** Сейчас на экране браузер в горизонтальном положении (для PhoneView и FirstPersonPhoneMixin). */
    static boolean landscapeActive() {
        return landscape && page == Page.BROWSER && WebBrowser.ready();
    }

    /**
     * Широкий экран рисуется повёрнутым на 90° по часовой внутри узкого экрана телефона, а сам 3D-телефон
     * поворачивается на 90° против часовой: картинка у игрока ровная. Точка интерфейса в координаты широкого экрана
     * относительно его середины.
     */
    private double[] landscapeLocal(double mx, double my) {
        double cx = sx + sw / 2.0, cy = sy + sh / 2.0;
        return new double[]{my - cy, -(mx - cx)};
    }

    /** Точка интерфейса в CSS-пиксели страницы. */
    private int[] css(double mx, double my) {
        if (landscapeActive()) {
            int lw = sh, lh = sw;
            int w = (int) Math.round(WebBrowser.CSS_WIDTH * lw / (double) lh), h = WebBrowser.CSS_WIDTH;
            double[] l = landscapeLocal(mx, my);
            lastCssX = (int) Math.max(0, Math.min(w - 1, (l[0] + lw / 2.0) * w / lw));
            lastCssY = (int) Math.max(0, Math.min(h - 1, (l[1] + lh / 2.0) * h / lh));
            return new int[]{lastCssX, lastCssY};
        }
        int w = WebBrowser.CSS_WIDTH;
        int h = Math.max(1, (int) Math.round(w * bh / (double) Math.max(1, bw)));
        lastCssX = (int) Math.max(0, Math.min(w - 1, (mx - bx) * w / Math.max(1, bw)));
        lastCssY = (int) Math.max(0, Math.min(h - 1, (my - by) * h / Math.max(1, bh)));
        return new int[]{lastCssX, lastCssY};
    }

    /** Точка мыши на мониторе в точку плоского телефона (для 3D-телефона), null: мимо экрана. */
    private static double[] phonePoint(double x, double y) {
        float[] m = PhoneMirror.map(x, y);
        if (m == null) return new double[]{x, y};
        if (Float.isNaN(m[0])) return null;
        return new double[]{m[0], m[1]};
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (event.button() == InputConstants.MOUSE_BUTTON_RIGHT) {
            PhoneLook.stop();
            return true;
        }
        if (page == Page.BROWSER && browserPressed) {
            browserPressed = false;
            double[] p = phonePoint(event.x(), event.y());
            int[] c = p != null ? css(p[0], p[1]) : new int[]{lastCssX, lastCssY};
            WebBrowser.mouseButton(c[0], c[1], event.button(), false, 1, event.modifiers());
            return true;
        }
        return super.mouseReleased(event);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (page == Page.BROWSER && browserPressed) {
            double[] p = phonePoint(event.x(), event.y());
            if (p != null) {
                int[] c = css(p[0], p[1]);
                WebBrowser.mouseMove(c[0], c[1]);
            }
            return true;
        }
        return super.mouseDragged(event, dx, dy);
    }

    @Override
    public void mouseMoved(double x, double y) {
        if (page == Page.BROWSER && WebBrowser.ready() && !browserPressed) {
            double[] p = phonePoint(x, y);
            if (p != null && inBrowser(p[0], p[1])) {
                int[] c = css(p[0], p[1]);
                WebBrowser.mouseMove(c[0], c[1]);
            }
        }
        super.mouseMoved(x, y);
    }

    /**
     * Можно ли ходить, пока открыто меню телефона: да, если игрок ничего не печатает
     * (поле ввода телефона, заметка, адресная строка, поле на сайте).
     */
    boolean canWalk() {
        if (editingUrl) return false;
        var f = getFocused();
        if (f instanceof MultiLineEditBox) return false;
        if (f instanceof EditBox eb && eb.isFocused()) return false;
        return !(page == Page.BROWSER && WebBrowser.ready() && WebBrowser.pageEditing());
    }

    @Override
    public boolean keyReleased(KeyEvent event) {
        if (canWalk() && PhonePin.isMovementKey(event)) return true;
        if (page == Page.BROWSER && !editingUrl && WebBrowser.ready()) {
            WebBrowser.key(event, false);
            return true;
        }
        return super.keyReleased(event);
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        if (skipNextChar) {
            skipNextChar = false;
            return true;
        }
        if (page == Page.BROWSER && !editingUrl && WebBrowser.ready()) {
            WebBrowser.charTyped(event);
            return true;
        }
        return super.charTyped(event);
    }

    /**
     * Телефон поверх игры: мир за ним не размывается и не затемняется. Для 3D-телефона просим игру разделить интерфейс
     * (как перед размытием): PhoneMirror на этом месте сохраняет кадр с панелью и чатом, а размытие пропускает.
     */
    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
        if (PhoneMirror.active()) graphics.blurBeforeThisStratum();
    }

    /** Esc работает как кнопка «назад»: с внутренней страницы на главную, с главной закрывает телефон. */
    @Override
    public boolean keyPressed(KeyEvent event) {
        skipNextChar = false;
        // J: закрепить телефон; клавиши движения: ходьба (их читает тик), если игрок ничего не печатает
        net.minecraft.client.KeyMapping pin = PhoneCallClient.pinKey();
        if (pin != null && pin.matches(event) && canWalk()) {
            skipNextChar = true;
            PhonePin.toggle();
            return true;
        }
        if (canWalk() && PhonePin.isMovementKey(event)) {
            skipNextChar = true;
            return true;
        }
        if (page == Page.BROWSER) {
            if (event.isEscape() && landscapeActive()) {
                setLandscape(false);
                return true;
            }
            if (editingUrl) {
                if (event.isEscape()) {
                    editingUrl = false;
                    rebuildWidgets();
                    return true;
                }
                if (event.key() == InputConstants.KEY_RETURN || event.key() == InputConstants.KEY_NUMPADENTER) {
                    WebBrowser.navigate(urlBox != null ? urlBox.getValue() : "");
                    editingUrl = false;
                    rebuildWidgets();
                    return true;
                }
                return super.keyPressed(event);
            }
            // всё, кроме Esc, уходит странице (Esc: назад на главную)
            if (!event.isEscape() && WebBrowser.ready()) {
                WebBrowser.key(event, true);
                return true;
            }
        }
        if (event.isEscape() && page != Page.HOME) {
            Sounds.click();
            go(parent(page));
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        float[] m = PhoneMirror.map(mx, my);
        if (m != null) {
            if (Float.isNaN(m[0])) return true;
            mx = m[0];
            my = m[1];
        }
        if (page == Page.BROWSER && WebBrowser.ready() && inBrowser(mx, my)) {
            int[] c = css(mx, my);
            WebBrowser.wheel(c[0], c[1], dy);
            return true;
        }
        if (mx >= px && mx < px + PW && my >= py && my < py + ph && maxScroll > 0) {
            scroll = Math.max(0, Math.min(maxScroll, scroll - (int) Math.signum(dy)));
            return true;
        }
        return super.mouseScrolled(mx, my, dx, dy);
    }

    private void hit(int x, int y, int w, int h, Runnable a) {
        hits.add(new Hit(x, y, w, h, a));
    }

    private static boolean over(int mx, int my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    // ---------------------------------------------------------------- элементы

    private void pill(GuiGraphicsExtractor g, String label, int x, int y, int w, int h, int color,
                      int mx, int my, Runnable a) {
        int c = over(mx, my, x, y, w, h) ? Gfx.lighten(color, 22) : color;
        Gfx.button(g, x, y, w, h, Math.min(6, h / 2), c);
        Gfx.centered(g, Gfx.fit(label, w - 6), x + w / 2, y + (h - 8) / 2, Gfx.WHITE);
        hit(x, y, w, h, a);
    }

    private void pillIcon(GuiGraphicsExtractor g, String icon, int x, int y, int w, int h, int color,
                          int mx, int my, Runnable a) {
        int c = over(mx, my, x, y, w, h) ? Gfx.lighten(color, 22) : color;
        Gfx.button(g, x, y, w, h, Math.min(6, h / 2), c);
        int size = h >= 20 ? 14 : 10;
        Icons.drawCentered(g, icon, x + w / 2, y + h / 2, size, Gfx.WHITE);
        hit(x, y, w, h, a);
    }

    /** Круглая кнопка со значком и подписью под ней. */
    private void roundButton(GuiGraphicsExtractor g, String icon, String label, int cx, int cy, int d, int color,
                             int mx, int my, Runnable a) {
        boolean hov = over(mx, my, cx - d / 2, cy - d / 2, d, d);
        Gfx.circle(g, cx, cy, d, hov ? Gfx.lighten(color, 22) : color);
        Icons.drawCentered(g, icon, cx, cy, d * 11 / 20, Gfx.WHITE);
        if (label != null) Gfx.centered(g, label, cx, cy + d / 2 + 3, Gfx.GRAY);
        hit(cx - d / 2, cy - d / 2, d, d, a);
    }

    private void row(GuiGraphicsExtractor g, int x, int y, int w, int h, int color, int mx, int my) {
        int c = over(mx, my, x, y, w, h) ? Gfx.lighten(color, 10) : color;
        Gfx.rounded(g, x, y, x + w, y + h, 5, c);
    }

    // ---------------------------------------------------------------- рисование

    private void drawPhone(GuiGraphicsExtractor g, int mx, int my) {
        hits.clear();
        // для 3D-телефона: где экран плоского телефона (его берут из невидимой цели)
        PhoneMirror.setSource(sx, sy, sw, sh);
        if (page == Page.CALL && !CallState.active()) {
            page = Page.HOME;
        }
        int rim = CallState.active() && !CallState.ending() ? 0xFF2F8F57 : 0xFF5A5E68;
        // личный звонок как в FaceTime: собеседник на весь экран, всё остальное поверх
        CallState.Member faceTime = page == Page.CALL ? directPeer() : null;
        // страницы на весь экран (без тёмной подложки и заголовка): FaceTime, видоискатель, просмотр фото
        Gfx.ScreenFill fill = faceTime != null ? (fx, fy, fw, fh) -> faceTimeBackdrop(g, faceTime, fx, fy, fw, fh)
                : page == Page.CAMERA ? (fx, fy, fw, fh) -> cameraBackdrop(g, fx, fy, fw, fh)
                : page == Page.PHOTO ? (fx, fy, fw, fh) -> photoBackdrop(g, fx, fy, fw, fh)
                : page == Page.BROWSER ? (fx, fy, fw, fh) -> g.fill(fx, fy, fx + fw, fy + fh, 0xFF1C1C1E)
                : null;
        Gfx.phoneBody(g, px, py, PW, ph, Settings.wallpaper, rim, fill);

        if (page != Page.HOME && fill == null) {
            Gfx.rounded(g, sx, sy, sx + sw, sy + sh, 7, page == Page.NOTES || page == Page.NOTE ? 0xF2000000 : 0xE00E0F12);
        }
        boolean wide = landscapeActive();
        if (!wide) {
            statusBar(g);
            // булавка справа от «чёлки»: закрепить телефон на экране (то же, что клавиша J)
            int pinX = sx + sw / 2 + 15, pinY = sy + 2;
            boolean pinHov = over(mx, my, pinX - 2, pinY - 1, 11, 10);
            Icons.draw(g, "pin", pinX, pinY, 7, PhonePin.pinned() ? Gfx.YELLOW : (pinHov ? Gfx.WHITE : 0xB0FFFFFF));
            hit(pinX - 2, pinY - 1, 11, 10, PhonePin::toggle);
        }
        if (page != Page.HOME && fill == null) header(g, mx, my);

        switch (page) {
            case HOME -> pageHome(g, mx, my);
            case NEWCALL -> pageNewCall(g, mx, my);
            case CONTACTS -> pageContacts(g, mx, my);
            case EDIT -> pageEdit(g, mx, my);
            case CALL -> pageCall(g, mx, my);
            case RECENTS -> pageRecents(g, mx, my);
            case JOURNAL -> pageJournal(g, mx, my);
            case SETTINGS -> pageSettings(g, mx, my);
            case CAMERA -> pageCamera(g, mx, my);
            case GALLERY -> pageGallery(g, mx, my);
            case PHOTO -> pagePhoto(g, mx, my);
            case NOTES -> pageNotes(g, mx, my);
            case NOTE -> pageNote(g, mx, my);
            case WALLPAPERS -> pageWallpapers(g, mx, my);
            case RINGTONES -> pageRingtones(g, mx, my);
            case BROWSER -> pageBrowser(g, mx, my);
            case PHONE_POS -> pagePhonePos(g, mx, my);
            case VOLUME -> pageVolume(g, mx, my);
        }

        if (wide) return; // в горизонтальном положении только страница и кнопка поворота
        // полоска «домой» внизу, как на смартфоне
        int hbx = sx + sw / 2;
        Gfx.rounded(g, hbx - 22, sy + sh - 7, hbx + 22, sy + sh - 4, 1, 0xDDFFFFFF);
        hit(hbx - 30, sy + sh - 13, 60, 12, () -> {
            if (page != Page.HOME) go(Page.HOME);
        });

        String toast = Toast.current();
        if (toast != null) {
            int tw = Math.min(sw - 10, Gfx.width(toast) + 12);
            // на страницах приложений внизу кнопки, поэтому подсказка сверху
            boolean topToast = switch (page) {
                case CAMERA, PHOTO, GALLERY, NOTES, NOTE, WALLPAPERS, RINGTONES, BROWSER -> true;
                default -> false;
            };
            int ty = topToast ? sy + 34 : sy + sh - 32;
            Gfx.rounded(g, sx + (sw - tw) / 2, ty, sx + (sw + tw) / 2, ty + 13, 6, 0xF0303238);
            Gfx.centered(g, Gfx.fit(toast, tw - 8), sx + sw / 2, ty + 3, Gfx.WHITE);
        }
    }

    private void statusBar(GuiGraphicsExtractor g) {
        Gfx.text(g, LocalTime.now().format(HM), sx + 9, sy + 3, Gfx.WHITE);
        // сеть
        int bx = sx + sw - 34;
        for (int i = 0; i < 4; i++) {
            Gfx.rounded(g, bx + i * 3, sy + 9 - (i + 1) * 2, bx + i * 3 + 2, sy + 9, 1, Gfx.WHITE);
        }
        // батарея
        int ax = sx + sw - 20;
        Gfx.rounded(g, ax, sy + 3, ax + 12, sy + 9, 2, 0x99FFFFFF);
        Gfx.rounded(g, ax + 1, sy + 4, ax + 9, sy + 8, 1, Gfx.WHITE);
        Gfx.fill(g, ax + 12, sy + 5, ax + 13, sy + 7, 0x99FFFFFF);
        if (CallState.active() && !CallState.ending()) {
            Gfx.rounded(g, sx + 36, sy + 3, sx + 44, sy + 9, 3, Gfx.GREEN);
        }
    }

    private String titleOf() {
        return switch (page) {
            case HOME -> "";
            case NEWCALL -> inviteMode ? "Пригласить" : "Новый звонок";
            case CONTACTS -> "Контакты";
            case EDIT -> "Имя контакта";
            case CALL -> CallState.type == CallState.Type.GROUP ? "Групповой звонок" : "Звонок";
            case RECENTS -> "История";
            case JOURNAL -> "Журнал аддона";
            case SETTINGS -> "Опции";
            case CAMERA -> "Камера";
            case GALLERY -> "Галерея";
            case PHOTO -> "Фото";
            case NOTES -> "Заметки";
            case NOTE -> "Заметки";
            case WALLPAPERS -> "Свои обои";
            case RINGTONES -> "Рингтон";
            case BROWSER -> "Браузер";
            case PHONE_POS -> "Положение телефона";
            case VOLUME -> "Громкость";
        };
    }

    private boolean listPage() {
        return page == Page.NEWCALL || page == Page.CONTACTS || page == Page.RECENTS || page == Page.GALLERY
                || page == Page.NOTES || page == Page.RINGTONES || page == Page.WALLPAPERS;
    }

    private void header(GuiGraphicsExtractor g, int mx, int my) {
        Page backTo = parent(page);
        boolean notes = page == Page.NOTES || page == Page.NOTE;
        pillIcon(g, "back", cx0, top, 14, 14, notes ? 0xFF2C2C2E : Gfx.DARK_BUTTON, mx, my, () -> go(backTo));
        int tw = listPage() ? cw - 18 - 32 : cw - 18;
        if (page == Page.CALL) {
            String t = CallState.ending() ? "" : CallState.elapsed();
            Gfx.text(g, t, cx0 + cw - Gfx.width(t), top + 3, Gfx.GREEN);
            tw = cw - 18 - Gfx.width(t) - 4;
        }
        Gfx.text(g, Gfx.fit(titleOf(), tw), cx0 + 18, top + 3, Gfx.WHITE);
        if (listPage() && maxScroll > 0) {
            pillIcon(g, "up", cx0 + cw - 30, top, 14, 14, Gfx.DARK_BUTTON, mx, my, () -> scroll = Math.max(0, scroll - 1));
            pillIcon(g, "down", cx0 + cw - 15, top, 14, 14, Gfx.DARK_BUTTON, mx, my,
                    () -> scroll = Math.min(maxScroll, scroll + 1));
        }
    }

    // ---------------------------------------------------------------- главная

    private void pageHome(GuiGraphicsExtractor g, int mx, int my) {
        int cxm = sx + sw / 2;
        // крупные часы
        String time = LocalTime.now().format(HM);
        g.pose().pushMatrix();
        g.pose().translate(cxm, sy + 18);
        g.pose().scale(2.5f, 2.5f);
        Gfx.centered(g, time, 0, 0, Gfx.WHITE);
        g.pose().popMatrix();
        String date = LocalDate.now().format(DM);
        date = date.substring(0, 1).toUpperCase(RU) + date.substring(1);
        Gfx.centered(g, Gfx.fit(date, cw), cxm, sy + 42, 0xFFEDEDED);

        Incoming.Invite inv = Incoming.pending();
        int gy = sy + 62;
        if (inv != null) {
            int cy = sy + 54;
            Gfx.rounded(g, cx0 - 2, cy, cx0 + cw + 2, cy + 44, 8, 0xE61B1C20);
            if (Contacts.validNick(inv.from)) Faces.draw(g, inv.from, cx0 + 4, cy + 5, 16);
            Gfx.text(g, Gfx.fit(Contacts.displayName(inv.from), cw - 26), cx0 + 24, cy + 5, Gfx.WHITE);
            Gfx.text(g, inv.members.size() > 2 ? "Групповой звонок" : "Входящий звонок", cx0 + 24, cy + 14, Gfx.GRAY);
            pill(g, "Принять", cx0 + 2, cy + 26, cw / 2 - 4, 14, Gfx.GREEN, mx, my, () -> {
                Incoming.accept();
                go(Page.CALL);
            });
            pill(g, "Отклонить", cx0 + cw / 2 + 2, cy + 26, cw / 2 - 4, 14, Gfx.RED, mx, my, Incoming::decline);
            gy = cy + 52;
        } else if (CallState.active()) {
            pill(g, (CallState.ending() ? CallState.endText : "Вернуться к звонку  " + CallState.elapsed()),
                    cx0, sy + 56, cw, 14, 0xFF2F8F57, mx, my, () -> go(Page.CALL));
            gy = sy + 78;
        }

        // сетка приложений
        List<App> apps = List.of(
                new App("Онлайн", "online", 0xFF9B59B6, () -> {
                    tab = 1;
                    go(Page.CONTACTS);
                }),
                new App("История", "recents", 0xFFF59E0B, () -> go(Page.RECENTS)),
                new App("Группы", "group", 0xFFE67E22, () -> {
                    Incoming.suppress();
                    PhoneCallClient.schedule("groups browse", 0);
                    ChatWatcher.noteCommand();
                    go(Page.JOURNAL);
                }),
                new App("Заметки", "notes", 0xFFF2B51C, () -> go(Page.NOTES)),
                new App("Галерея", "photos", Gfx.WHITE, () -> go(Page.GALLERY)),
                new App("Опции", "settings", 0xFF4B5563, () -> go(Page.SETTINGS))
        );
        // док внизу, как у iPhone: без подписей
        List<App> dock = List.of(
                new App("Звонок", "call", Gfx.GREEN, () -> {
                    inviteMode = CallState.active() && !CallState.ending();
                    picked.clear();
                    go(Page.NEWCALL);
                }),
                new App("Контакты", "contacts", Gfx.BLURPLE, () -> {
                    tab = 0;
                    go(Page.CONTACTS);
                }),
                new App("Браузер", "compass", 0xFF1E7CE0, () -> go(Page.BROWSER)),
                new App("Камера", "photo_cam", 0xFF555A64, () -> go(Page.CAMERA))
        );

        int dockY = bottom - 30;
        int cell = cw / 3;
        int size = 30;
        int rowH = 46;
        int rows = (apps.size() + 2) / 3;
        int maxY = dockY - 6 - rows * rowH;
        gy = Math.min(gy, Math.max(sy + 56, maxY));
        for (int i = 0; i < apps.size(); i++) {
            App a = apps.get(i);
            int cxCell = cx0 + (i % 3) * cell + cell / 2;
            int ix = cxCell - size / 2;
            int iy = gy + (i / 3) * rowH;
            boolean hov = over(mx, my, ix, iy, size, size + 12);
            Gfx.shadow(g, ix + 3, iy + 5, ix + size - 3, iy + size + 2, 4, 0x40000000);
            appIcon(g, a, ix, iy, size, hov);
            Gfx.smallCentered(g, a.label(), cxCell, iy + size + 3, cell - 2, Gfx.WHITE);
            if (a.icon().equals("recents") && Recents.unseenMissed() > 0) {
                Gfx.badge(g, ix + size - 1, iy + 1, Recents.unseenMissed());
            }
            hit(ix - 4, iy, size + 8, size + 12, a.action());
        }

        // док: полупрозрачная подложка и четыре значка
        Gfx.rounded(g, cx0 - 2, dockY - 3, cx0 + cw + 2, dockY + 27, 9, 0x40FFFFFF);
        int dsize = 22, dcell = (cw + 4) / dock.size();
        for (int i = 0; i < dock.size(); i++) {
            App a = dock.get(i);
            int ix = cx0 - 2 + i * dcell + (dcell - dsize) / 2;
            int iy = dockY + 1;
            boolean hov = over(mx, my, ix, iy, dsize, dsize);
            appIcon(g, a, ix, iy, dsize, hov);
            hit(ix - 2, iy - 2, dsize + 4, dsize + 4, a.action());
        }
    }

    /** Значок приложения; «Галерея» рисуется цветком из разноцветных лепестков на белом, как у iPhone. */
    private static void appIcon(GuiGraphicsExtractor g, App a, int x, int y, int size, boolean hov) {
        if (a.icon().equals("photos")) {
            Icons.squircle(g, x, y, size, hov ? 0xFFE8E8EC : Gfx.WHITE);
            int cx = x + size / 2, cy = y + size / 2;
            int[] colors = {0xE0F7B32B, 0xE0F0703A, 0xE0E2457A, 0xE09B59D0, 0xE04A90E2, 0xE03FBF6F};
            float r = size * 0.19f;
            int d = Math.max(4, Math.round(size * 0.34f));
            for (int k = 0; k < colors.length; k++) {
                double ang = Math.toRadians(k * 60 - 90);
                Gfx.circle(g, cx + (int) Math.round(r * Math.cos(ang)), cy + (int) Math.round(r * Math.sin(ang)), d, colors[k]);
            }
            return;
        }
        Icons.app(g, a.icon(), x, y, size, hov ? Gfx.lighten(a.color(), 24) : a.color());
    }

    // ---------------------------------------------------------------- новый звонок / пригласить

    private List<String> candidates() {
        String f = filterBox != null ? filterBox.getValue().trim() : "";
        List<String> out = new ArrayList<>();
        for (String n : Faces.online()) {
            if (inviteMode && CallState.busy(n)) continue;
            if (!f.isEmpty() && !n.toLowerCase(Locale.ROOT).contains(f.toLowerCase(Locale.ROOT))
                    && !Contacts.displayName(n).toLowerCase(Locale.ROOT).contains(f.toLowerCase(Locale.ROOT))) continue;
            out.add(n);
        }
        out.sort(Comparator.comparing((String n) -> !Contacts.isFriend(n)).thenComparing(String.CASE_INSENSITIVE_ORDER));
        if (Contacts.validNick(f) && out.stream().noneMatch(n -> n.equalsIgnoreCase(f)) && !CallState.busy(f)) {
            out.add(0, f);
        }
        return out;
    }

    private void pageNewCall(GuiGraphicsExtractor g, int mx, int my) {
        // поле поиска
        Gfx.rounded(g, cx0, sy + 35, cx0 + cw, sy + 51, 8, Gfx.PANEL2);
        Icons.draw(g, "search", cx0 + 4, sy + 39, 8, Gfx.DIM);

        List<String> items = candidates();
        int y0 = sy + 56;
        int rowH = 22;
        int visible = Math.max(1, (bottom - 32 - y0) / rowH);
        maxScroll = Math.max(0, items.size() - visible);
        scroll = Math.min(scroll, maxScroll);

        if (items.isEmpty()) {
            Gfx.centered(g, "Никого нет онлайн", sx + sw / 2, y0 + 10, Gfx.GRAY);
        }
        for (int i = 0; i < visible && scroll + i < items.size(); i++) {
            final String nick = items.get(scroll + i);
            int ry = y0 + i * rowH;
            boolean sel = picked.contains(nick);
            row(g, cx0, ry, cw, rowH - 2, sel ? 0xFF24432F : Gfx.PANEL, mx, my);
            Faces.draw(g, nick, cx0 + 3, ry + 2, 16);
            String name = Contacts.displayName(nick);
            boolean online = Faces.isOnline(nick);
            Gfx.text(g, Gfx.fit(name + (online ? "" : " (?)"), cw - 52), cx0 + 23, ry + 6, Gfx.WHITE);
            if (Contacts.isFriend(nick)) Icons.draw(g, "star", cx0 + cw - 30, ry + 5, 9, Gfx.YELLOW);
            // отметка
            int bx = cx0 + cw - 16, by = ry + 4;
            Gfx.rounded(g, bx, by, bx + 12, by + 12, 6, sel ? Gfx.GREEN : 0xFF6B6F78);
            if (!sel) Gfx.rounded(g, bx + 1, by + 1, bx + 11, by + 11, 5, 0xFF1E1F22);
            else Icons.draw(g, "check", bx + 2, by + 2, 8, Gfx.WHITE);
            hit(cx0, ry, cw, rowH - 2, () -> {
                if (!picked.remove(nick)) picked.add(nick);
            });
        }

        int by = bottom - 26;
        if (picked.isEmpty()) {
            pill(g, "Выберите игроков", cx0, by, cw, 20, Gfx.BUTTON, mx, my, () -> Toast.show("Отметьте игроков в списке"));
        } else {
            String label = (inviteMode ? "Пригласить" : "Позвонить") + " (" + picked.size() + ")";
            pill(g, label, cx0, by, cw, 20, Gfx.GREEN, mx, my, () -> placeCall(new ArrayList<>(picked)));
        }
    }

    // ---------------------------------------------------------------- друзья / онлайн

    private void pageContacts(GuiGraphicsExtractor g, int mx, int my) {
        // переключатель вкладок
        Gfx.rounded(g, cx0, sy + 35, cx0 + cw, sy + 51, 8, Gfx.PANEL2);
        int tw = cw / 2 - 2;
        int tx = tab == 0 ? cx0 + 1 : cx0 + cw / 2 + 1;
        Gfx.rounded(g, tx, sy + 36, tx + tw, sy + 50, 7, Gfx.BLURPLE);
        Gfx.centered(g, "Друзья", cx0 + cw / 4, sy + 39, tab == 0 ? Gfx.WHITE : Gfx.GRAY);
        Gfx.centered(g, "Онлайн (" + Faces.online().size() + ")", cx0 + cw * 3 / 4, sy + 39, tab == 1 ? Gfx.WHITE : Gfx.GRAY);
        hit(cx0, sy + 35, cw / 2, 16, () -> {
            tab = 0;
            scroll = 0;
        });
        hit(cx0 + cw / 2, sy + 35, cw / 2, 16, () -> {
            tab = 1;
            scroll = 0;
        });

        int y0 = sy + 56;
        int rowH = 22;
        int visible = Math.max(1, (bottom - 4 - y0) / rowH);

        if (tab == 0) {
            List<Contacts.Contact> list = new ArrayList<>(Contacts.all());
            list.sort(Comparator.comparing((Contacts.Contact c) -> !Faces.isOnline(c.nick()))
                    .thenComparing(c -> c.display().toLowerCase(Locale.ROOT)));
            maxScroll = Math.max(0, list.size() - visible);
            scroll = Math.min(scroll, maxScroll);
            if (list.isEmpty()) {
                Gfx.centered(g, "Друзей пока нет", sx + sw / 2, y0 + 6, Gfx.GRAY);
                Gfx.centered(g, "Добавьте их во вкладке", sx + sw / 2, y0 + 18, Gfx.DIM);
                Gfx.centered(g, "«Онлайн» кнопкой +", sx + sw / 2, y0 + 28, Gfx.DIM);
            }
            for (int i = 0; i < visible && scroll + i < list.size(); i++) {
                final Contacts.Contact c = list.get(scroll + i);
                int ry = y0 + i * rowH;
                boolean online = Faces.isOnline(c.nick());
                row(g, cx0, ry, cw, rowH - 2, Gfx.PANEL, mx, my);
                Faces.draw(g, c.nick(), cx0 + 3, ry + 2, 16);
                if (online) dotOnline(g, cx0 + 16, ry + 14);
                Gfx.text(g, Gfx.fit(c.display(), cw - 24 - 50), cx0 + 24, ry + 6, online ? Gfx.WHITE : Gfx.DIM);
                pillIcon(g, "call", cx0 + cw - 50, ry + 2, 15, 16, online ? Gfx.GREEN : Gfx.BUTTON, mx, my, () -> callOne(c.nick()));
                pillIcon(g, "pencil", cx0 + cw - 34, ry + 2, 15, 16, Gfx.BUTTON, mx, my, () -> {
                    editNick = c.nick();
                    go(Page.EDIT);
                });
                pillIcon(g, "trash", cx0 + cw - 18, ry + 2, 15, 16, 0xFF8B3A3A, mx, my, () -> {
                    Contacts.remove(c.nick());
                    Toast.show("Удалён из друзей: " + c.nick());
                });
            }
        } else {
            List<String> list = new ArrayList<>(Faces.online());
            list.sort(String.CASE_INSENSITIVE_ORDER);
            maxScroll = Math.max(0, list.size() - visible);
            scroll = Math.min(scroll, maxScroll);
            if (list.isEmpty()) Gfx.centered(g, "Никого нет онлайн", sx + sw / 2, y0 + 6, Gfx.GRAY);
            for (int i = 0; i < visible && scroll + i < list.size(); i++) {
                final String nick = list.get(scroll + i);
                int ry = y0 + i * rowH;
                row(g, cx0, ry, cw, rowH - 2, Gfx.PANEL, mx, my);
                Faces.draw(g, nick, cx0 + 3, ry + 2, 16);
                dotOnline(g, cx0 + 16, ry + 14);
                Gfx.text(g, Gfx.fit(Contacts.displayName(nick), cw - 24 - 36), cx0 + 24, ry + 6, Gfx.WHITE);
                pillIcon(g, "call", cx0 + cw - 34, ry + 2, 15, 16, Gfx.GREEN, mx, my, () -> callOne(nick));
                if (Contacts.isFriend(nick)) {
                    Icons.draw(g, "star", cx0 + cw - 15, ry + 5, 9, Gfx.YELLOW);
                } else {
                    pillIcon(g, "plus", cx0 + cw - 18, ry + 2, 15, 16, Gfx.BLURPLE, mx, my, () -> {
                        Contacts.add(nick, "");
                        Toast.show("Добавлен в друзья: " + nick);
                    });
                }
            }
        }
    }

    private static void dotOnline(GuiGraphicsExtractor g, int x, int y) {
        Gfx.rounded(g, x - 1, y - 1, x + 6, y + 6, 3, 0xFF1E1F22);
        Gfx.rounded(g, x, y, x + 5, y + 5, 2, Gfx.GREEN);
    }

    private void pageEdit(GuiGraphicsExtractor g, int mx, int my) {
        int cxm = sx + sw / 2;
        Faces.draw(g, editNick, cxm - 16, sy + 40, 32);
        Gfx.centered(g, editNick, cxm, sy + 78, Gfx.WHITE);
        Gfx.rounded(g, cx0, sy + 92, cx0 + cw, sy + 110, 8, Gfx.PANEL2);
        pill(g, "Сохранить", cx0, sy + 118, cw, 20, Gfx.GREEN, mx, my, () -> {
            String alias = aliasBox != null ? aliasBox.getValue() : "";
            Contacts.add(editNick, alias);
            go(Page.CONTACTS);
        });
        pill(g, "Отмена", cx0, sy + 142, cw, 20, Gfx.BUTTON, mx, my, () -> go(Page.CONTACTS));
    }

    // ---------------------------------------------------------------- звонок

    /** Собеседник в личном звонке (тогда звонок показывается как FaceTime), иначе null. */
    private static CallState.Member directPeer() {
        if (!CallState.active() || CallState.type != CallState.Type.DIRECT) return null;
        List<CallState.Member> ms = new ArrayList<>(CallState.members.values());
        return ms.size() == 2 ? ms.get(1) : null;
    }

    private boolean faceTimeLive = false, faceTimeNear = false;

    /** Под рамкой телефона: видео собеседника на весь экран, а без видео его лицо или модель на тёмном фоне. */
    private void faceTimeBackdrop(GuiGraphicsExtractor g, CallState.Member other, int x, int y, int w, int h) {
        faceTimeLive = VideoLink.drawRemote(g, other.nick, x, y, x + w, y + h);
        faceTimeNear = false;
        if (!faceTimeLive) {
            g.fillGradient(x, y, x + w, y + h, 0xFF26303F, 0xFF07090C);
            faceTimeNear = Selfie.draw(g, other.nick, x, y + 30, x + w, y + h - 40);
            if (!faceTimeNear) Faces.draw(g, other.nick, x + w / 2 - 24, y + h / 2 - 36, 48);
        }
    }

    private void pageCall(GuiGraphicsExtractor g, int mx, int my) {
        List<CallState.Member> ms = new ArrayList<>(CallState.members.values());
        CallState.Member peer = directPeer();
        if (peer != null) {
            pageCallDirect(g, mx, my, peer);
        } else {
            pageCallGroup(g, mx, my, ms);
        }
        if (CallState.ending()) {
            int y = sy + sh / 2 - 16;
            Gfx.rounded(g, cx0 + 4, y, cx0 + cw - 4, y + 26, 8, 0xF0202226);
            Icons.drawCentered(g, "hangup", cx0 + 16, y + 13, 12, Gfx.RED);
            Gfx.text(g, Gfx.fit(CallState.endText, cw - 34), cx0 + 26, y + 9, Gfx.WHITE);
        }
    }

    private void pageCallGroup(GuiGraphicsExtractor g, int mx, int my, List<CallState.Member> ms) {
        int cols = 2;
        int tw = (cw - 4) / cols;
        int th = 58;
        int controlsY = bottom - 34;
        int y0 = sy + 36;
        int rows = Math.max(1, (controlsY - 4 - y0) / (th + 4));
        int maxTiles = rows * cols;
        maxScroll = Math.max(0, (ms.size() - maxTiles + 1) / 2);
        scroll = Math.min(scroll, maxScroll);
        int first = scroll * cols;
        int dots = (int) ((System.currentTimeMillis() / 400) % 4);

        for (int k = 0; k < maxTiles && first + k < ms.size(); k++) {
            int i = first + k;
            CallState.Member m = ms.get(i);
            int x = cx0 + (k % cols) * (tw + 4);
            int y = y0 + (k / cols) * (th + 4);
            boolean gone = !m.active();
            boolean self = i == 0;

            if (m.speaking) Gfx.rounded(g, x - 2, y - 2, x + tw + 2, y + th + 2, 8, Gfx.GREEN);
            Gfx.rounded(g, x, y, x + tw, y + th, 7, gone ? 0xFF222327 : Gfx.PANEL2);

            boolean video = self ? CallState.camMode != CallState.CamMode.OFF && VideoLink.drawLocal(g, x, y, x + tw, y + th, 7)
                    : VideoLink.drawRemote(g, m.nick, x, y, x + tw, y + th, 7);
            if (!video) {
                Faces.draw(g, m.nick, x + (tw - 26) / 2, y + 6, 26);
                if (gone) Gfx.rounded(g, x + (tw - 26) / 2, y + 6, x + (tw - 26) / 2 + 26, y + 32, 3, 0x99000000);
            }
            g.nextStratum();

            String name = self ? "Вы" : Contacts.displayName(m.nick);
            String st;
            int col;
            switch (m.st) {
                case RINGING -> {
                    st = "Набираем" + ".".repeat(dots);
                    col = Gfx.YELLOW;
                }
                case IN_CALL -> {
                    st = m.speaking ? "Говорит" : (video || m.cam ? "Видео" : "В звонке");
                    col = Gfx.GREEN;
                }
                case LEFT -> {
                    st = "Вышел";
                    col = Gfx.DIM;
                }
                case DECLINED -> {
                    st = "Отклонил";
                    col = Gfx.RED;
                }
                case BUSY -> {
                    st = "Занят";
                    col = Gfx.RED;
                }
                default -> {
                    st = "Нет ответа";
                    col = Gfx.DIM;
                }
            }
            if (video) Gfx.rounded(g, x + 2, y + th - 22, x + tw - 2, y + th - 2, 5, 0x99000000);
            Gfx.centered(g, Gfx.fit(name, tw - 6), x + tw / 2, y + th - 21, gone ? Gfx.DIM : Gfx.WHITE);
            Gfx.centered(g, Gfx.fit(st, tw - 4), x + tw / 2, y + th - 11, col);
            if (m.cam && !self) Icons.draw(g, "camera", x + tw - 11, y + 3, 8, Gfx.RED);
        }
        if (maxScroll > 0) {
            Gfx.centered(g, (scroll + 1) + "/" + (maxScroll + 1) + "  колесо мыши", sx + sw / 2, controlsY - 9, Gfx.DIM);
        }
        callControls(g, mx, my);
    }

    private void callControls(GuiGraphicsExtractor g, int mx, int my) {
        if (CallState.ending()) return;
        int cy = bottom - 19;
        boolean camOn = CallState.camMode != CallState.CamMode.OFF;
        // как на телефоне: пригласить, камера вкл/выкл, перевернуть камеру (когда включена), сбросить
        int n = camOn ? 4 : 3;
        int step = cw / n;
        int d = camOn ? 20 : 22;
        int i = 0;
        roundButton(g, "plus", null, cx0 + step * i++ + step / 2, cy, d, Gfx.DARK_BUTTON, mx, my, () -> {
            inviteMode = true;
            picked.clear();
            go(Page.NEWCALL);
        });
        roundButton(g, "camera", null, cx0 + step * i++ + step / 2, cy, d, camOn ? Gfx.GREEN : Gfx.DARK_BUTTON, mx, my, () -> {
            if (CallState.camMode == CallState.CamMode.OFF) {
                CallState.camMode = FrontCamera.available() ? CallState.CamMode.FRONT : CallState.CamMode.BACK;
                String extra = CallSync.videoAvailable() ? "" : " (видно только вам: на сервере нет плагина)";
                Toast.show((CallState.camMode == CallState.CamMode.FRONT ? "Фронтальная камера" : "Основная камера") + extra);
            } else {
                CallState.camMode = CallState.CamMode.OFF;
                Toast.show("Камера выключена");
            }
        });
        if (camOn) {
            roundButton(g, "flip", null, cx0 + step * i++ + step / 2, cy, d, Gfx.BLURPLE, mx, my, () -> {
                if (CallState.camMode == CallState.CamMode.FRONT || !FrontCamera.available()) {
                    CallState.camMode = CallState.CamMode.BACK;
                    Toast.show("Основная камера: то, что вы видите");
                } else {
                    CallState.camMode = CallState.CamMode.FRONT;
                    Toast.show("Фронтальная камера");
                }
            });
        }
        roundButton(g, "hangup", null, cx0 + step * i + step / 2, cy, d, Gfx.RED, mx, my, this::endCall);
    }

    /**
     * Личный звонок как в FaceTime: собеседник на весь экран (рисует faceTimeBackdrop под рамкой),
     * сверху имя и время, справа сверху маленькое окно с вами, внизу круглые кнопки поверх видео.
     */
    private void pageCallDirect(GuiGraphicsExtractor g, int mx, int my, CallState.Member other) {
        boolean live = faceTimeLive, near = faceTimeNear;
        // затемнение сверху и снизу, чтобы текст и кнопки читались на любом видео
        g.fillGradient(sx, sy, sx + sw, sy + 48, 0xB4000000, 0x00000000);
        g.fillGradient(sx, bottom - 44, sx + sw, sy + sh, 0x00000000, 0xB4000000);

        // назад
        pillIcon(g, "back", cx0 - 2, sy + 14, 14, 14, 0x70000000, mx, my, () -> go(Page.HOME));

        // имя и состояние по центру сверху
        int selfW = 34, selfH = 46;
        boolean cam = CallState.camMode != CallState.CamMode.OFF;
        int nameW = cw - 2 * (cam ? selfW + 2 : 18);
        Gfx.centered(g, Gfx.fit(Contacts.displayName(other.nick), nameW), sx + sw / 2, sy + 15, Gfx.WHITE);
        String st;
        int col;
        switch (other.st) {
            case RINGING -> {
                st = "Набираем" + ".".repeat((int) ((System.currentTimeMillis() / 400) % 4));
                col = Gfx.YELLOW;
            }
            case IN_CALL -> {
                st = CallState.elapsed() + (live ? "" : (other.cam ? "  видео..." : (near ? "  рядом" : "")));
                col = 0xFFD8F5E0;
            }
            default -> {
                st = CallState.statusLine(other);
                col = other.st == CallState.St.DECLINED || other.st == CallState.St.BUSY ? Gfx.RED : Gfx.GRAY;
            }
        }
        Gfx.smallCentered(g, st, sx + sw / 2, sy + 26, nameW, col);

        // маленькое окно «вы» справа сверху, как у FaceTime
        if (cam) {
            int x2 = sx + sw - selfW - 5, y2 = sy + 13;
            // мягкая тень чуть ниже окна, белая рамка и видео со скруглёнными углами (не торчит за рамку)
            Gfx.shadow(g, x2 + 1, y2 + 3, x2 + selfW - 1, y2 + selfH + 2, 4, 0x55000000);
            Gfx.rounded(g, x2 - 1, y2 - 1, x2 + selfW + 1, y2 + selfH + 1, 6, 0xE6FFFFFF);
            Gfx.rounded(g, x2, y2, x2 + selfW, y2 + selfH, 5, 0xFF0F2A3A);
            g.nextStratum();
            if (!VideoLink.drawLocal(g, x2, y2, x2 + selfW, y2 + selfH, 5)) {
                Selfie.draw(g, Faces.self(), x2, y2, x2 + selfW, y2 + selfH);
            }
            g.nextStratum();
            if (CallSync.videoAvailable()) Gfx.rounded(g, x2 + selfW - 7, y2 + 3, x2 + selfW - 3, y2 + 7, 2, Gfx.RED);
        }

        // кнопки на полупрозрачной подложке
        if (!CallState.ending()) Gfx.rounded(g, cx0 - 2, bottom - 33, cx0 + cw + 2, bottom - 5, 14, 0x66000000);
        callControls(g, mx, my);
    }

    // ---------------------------------------------------------------- история

    private void pageRecents(GuiGraphicsExtractor g, int mx, int my) {
        List<Recents.Entry> list = new ArrayList<>(Recents.all());
        Collections.reverse(list);
        int y0 = sy + 36;
        int rowH = 24;
        int visible = Math.max(1, (bottom - 4 - y0) / rowH);
        maxScroll = Math.max(0, list.size() - visible);
        scroll = Math.min(scroll, maxScroll);

        if (list.isEmpty()) Gfx.centered(g, "История пуста", sx + sw / 2, y0 + 8, Gfx.GRAY);
        LocalDate today = LocalDate.now();
        for (int i = 0; i < visible && scroll + i < list.size(); i++) {
            final Recents.Entry e = list.get(scroll + i);
            int ry = y0 + i * rowH;
            row(g, cx0, ry, cw, rowH - 2, Gfx.PANEL, mx, my);
            String icon;
            int icol;
            switch (e.dir()) {
                case 'M' -> {
                    icon = "missed";
                    icol = Gfx.RED;
                }
                case 'X' -> {
                    icon = "hangup";
                    icol = Gfx.RED;
                }
                case 'I' -> {
                    icon = "incoming";
                    icol = Gfx.GREEN;
                }
                case 'N' -> {
                    icon = "outgoing";
                    icol = Gfx.DIM;
                }
                default -> {
                    icon = "outgoing";
                    icol = Gfx.GREEN;
                }
            }
            Icons.draw(g, icon, cx0 + 4, ry + 6, 10, icol);
            StringBuilder names = new StringBuilder();
            for (String n : e.names()) {
                if (!names.isEmpty()) names.append(", ");
                names.append(Contacts.displayName(n));
            }
            Gfx.text(g, Gfx.fit(names.toString(), cw - 18 - 22), cx0 + 18, ry + 3, e.missed() ? Gfx.RED : Gfx.WHITE);
            LocalDateTime t = LocalDateTime.ofInstant(Instant.ofEpochMilli(e.time()), ZoneId.systemDefault());
            String day = t.toLocalDate().equals(today) ? "сегодня" : t.toLocalDate().equals(today.minusDays(1)) ? "вчера"
                    : t.format(HIST_DAY);
            String what = switch (e.dir()) {
                case 'M' -> "пропущен";
                case 'X' -> "отклонён";
                case 'N' -> "без ответа";
                default -> (e.seconds() / 60) + ":" + String.format("%02d", e.seconds() % 60);
            };
            Gfx.text(g, Gfx.fit(day + " " + t.format(HM) + " · " + what, cw - 18 - 22), cx0 + 18, ry + 12, Gfx.DIM);
            pillIcon(g, "call", cx0 + cw - 18, ry + 3, 15, 16, Gfx.GREEN, mx, my, () -> placeCall(e.names()));
        }
    }

    // ---------------------------------------------------------------- журнал

    private void pageJournal(GuiGraphicsExtractor g, int mx, int my) {
        int y0 = sy + 36;
        int lines = Math.max(1, (bottom - 26 - y0) / 10);
        List<String> all = new ArrayList<>(ChatWatcher.JOURNAL);
        if (all.isEmpty()) {
            Gfx.centered(g, "Пока пусто", sx + sw / 2, y0 + 4, Gfx.GRAY);
        }
        int from = Math.max(0, all.size() - lines);
        for (int i = from; i < all.size(); i++) {
            Gfx.text(g, Gfx.fit(all.get(i), cw), cx0, y0 + (i - from) * 10, Gfx.GRAY);
        }
        Gfx.text(g, "Сообщения аддона групп", cx0, bottom - 22, Gfx.DIM);
        Gfx.text(g, CallSync.available() ? "Статусы: от плагина" : "Статусы: из чата", cx0, bottom - 12, Gfx.DIM);
    }

    // ---------------------------------------------------------------- опции

    private void pageSettings(GuiGraphicsExtractor g, int mx, int my) {
        Gfx.text(g, "Обои", cx0, sy + 36, Gfx.GRAY);
        int n = Wallpapers.count();
        int sw2 = (cw - (n - 1) * 4) / n;
        for (int i = 0; i < n; i++) {
            final int idx = i;
            int x = cx0 + i * (sw2 + 4);
            int y = sy + 47;
            boolean sel = Settings.wallpaperFile.isEmpty() && Settings.wallpaper == i;
            if (sel) Gfx.rounded(g, x - 2, y - 2, x + sw2 + 2, y + 46, 6, Gfx.WHITE);
            Wallpapers.thumb(g, i, x, y, sw2, 44);
            hit(x - 2, y - 2, sw2 + 4, 48, () -> {
                Settings.wallpaper = idx;
                Settings.wallpaperFile = "";
                Settings.save();
            });
            Gfx.smallCentered(g, Wallpapers.NAMES[i], x + sw2 / 2, y + 48, sw2 + 2, sel ? Gfx.WHITE : Gfx.DIM);
        }

        int y = sy + 104;
        int gap = 17;
        Path wf = Wallpapers.custom();
        toggle(g, "Свои обои", wf != null ? PhoneFiles.baseName(wf) : "выбрать", cx0, y, mx, my, () -> go(Page.WALLPAPERS));
        y += gap;
        toggle(g, "Рингтон", Ringtones.selectedName(), cx0, y, mx, my, () -> go(Page.RINGTONES));
        y += gap;
        toggle(g, "Телефон", Settings.left ? "слева" : "справа", cx0, y, mx, my, () -> {
            Settings.left = !Settings.left;
            Settings.save();
            rebuildWidgets();
        });
        y += gap;
        toggle(g, "Положение", "настроить", cx0, y, mx, my, () -> go(Page.PHONE_POS));
        y += gap;
        // звонок во время игры: 3D-телефон в руке, плоское окно сбоку или ничего
        toggle(g, "Звонок в игре", !Settings.hud ? "выкл" : (Settings.hud3d ? "в руке" : "окно"), cx0, y, mx, my, () -> {
            if (Settings.hud && Settings.hud3d) {
                Settings.hud3d = false;
            } else if (Settings.hud) {
                Settings.hud = false;
            } else {
                Settings.hud = true;
                Settings.hud3d = true;
            }
            Settings.save();
        });
        y += gap;
        toggle(g, "Камера", new String[]{"крупно", "средне", "широко"}[Settings.zoom], cx0, y, mx, my, () -> {
            Settings.zoom = (Settings.zoom + 1) % 3;
            Settings.save();
        });
        y += gap;
        toggle(g, "Громкость", Settings.sounds ? Settings.volume + "%" : "выкл", cx0, y, mx, my, () -> go(Page.VOLUME));
        y += gap;
        pill(g, "Очистить историю", cx0, y, cw, 16, 0xFF8B3A3A, mx, my, () -> {
            Recents.clear();
            Toast.show("История очищена");
        });
        y += gap + 4;
        String srv;
        int col;
        if (CallSync.pluginPresent()) {
            srv = "Сервер: плагин v" + CallSync.serverVersion() + (CallSync.videoAvailable() ? ", видео " + CallSync.videoRes + " px" : ", без видео");
            col = Gfx.GREEN;
        } else {
            srv = "Сервер: без плагина, только голос";
            col = Gfx.DIM;
        }
        Gfx.smallCentered(g, srv, cx0 + cw / 2, y, cw, col);
    }

    private void toggle(GuiGraphicsExtractor g, String label, String value, int x, int y, int mx, int my, Runnable a) {
        boolean hov = over(mx, my, x, y, cw, 16);
        Gfx.rounded(g, x, y, x + cw, y + 16, 6, hov ? Gfx.lighten(Gfx.PANEL2, 12) : Gfx.PANEL2);
        Gfx.text(g, label, x + 6, y + 4, Gfx.WHITE);
        String v = Gfx.fit(value, cw - 18 - Gfx.width(label));
        Gfx.text(g, v, x + cw - 6 - Gfx.width(v), y + 4, 0xFF9AA4FF);
        hit(x, y, cw, 16, a);
    }

    // ---------------------------------------------------------------- камера

    /** Под рамкой: свой кадр камеры на весь экран (фронтальная зеркально, как на телефоне). */
    private void cameraBackdrop(GuiGraphicsExtractor g, int x, int y, int w, int h) {
        g.fill(x, y, x + w, y + h, 0xFF000000);
        if (!VideoLink.drawLocal(g, x, y, x + w, y + h, 0)) {
            Gfx.centered(g, "Камера включается...", x + w / 2, y + h / 2 - 4, Gfx.GRAY);
        }
        // нижняя панель под рамкой (рамка скругляет её углы)
        g.fill(x, y + h - 59, x + w, y + h, 0xA0000000);
        // вспышка после снимка
        long dt = System.currentTimeMillis() - CameraApp.flashAt;
        if (dt < 180) {
            int a = (int) (220 * (1 - dt / 180f));
            g.nextStratum();
            g.fill(x, y, x + w, y + h, (a << 24) | 0xFFFFFF);
        }
    }

    private void pageCamera(GuiGraphicsExtractor g, int mx, int my) {
        pillIcon(g, "back", cx0, top, 14, 14, 0x80000000, mx, my, () -> go(Page.HOME));
        String mode = (CameraApp.frontNow() ? "ФРОНТАЛЬНАЯ" : "ОСНОВНАЯ") + (CameraApp.callCam() ? " · ЗВОНОК" : "");
        int mw = Gfx.width(mode) + 8;
        Gfx.rounded(g, sx + (sw - mw) / 2, top + 1, sx + (sw + mw) / 2, top + 13, 6, 0x80000000);
        Gfx.centered(g, mode, sx + sw / 2, top + 3, Gfx.WHITE);

        // нижняя панель: последнее фото, спуск, переворот камеры
        int band = sy + sh - 58;
        Gfx.centered(g, "ФОТО", sx + sw / 2, band + 4, NOTE_YELLOW);
        int cy = sy + sh - 30;
        int cx = sx + sw / 2;
        boolean hov = over(mx, my, cx - 15, cy - 15, 30, 30);
        Gfx.circle(g, cx, cy, 30, Gfx.WHITE);
        Gfx.circle(g, cx, cy, 26, 0xFF000000);
        Gfx.circle(g, cx, cy, 22, hov ? 0xFFD8D8DC : Gfx.WHITE);
        hit(cx - 15, cy - 15, 30, 30, CameraApp::shoot);

        Path last = Gallery.last();
        int tx = sx + 12, ty = cy - 10;
        Gfx.rounded(g, tx - 1, ty - 1, tx + 21, ty + 21, 5, 0xFF3A3A3C);
        if (last != null) {
            Pictures.Pic p = Pictures.get(last, 96);
            if (p != null) Tex.cover(g, p.id(), p.w(), p.h(), tx, ty, tx + 20, ty + 20, false, 4);
            hit(tx - 1, ty - 1, 22, 22, () -> {
                photoIdx = 0;
                go(Page.PHOTO);
            });
        }
        int fx = sx + sw - 22;
        boolean fh = over(mx, my, fx - 11, cy - 11, 22, 22);
        Gfx.circle(g, fx, cy, 22, fh ? 0x80FFFFFF : 0x50FFFFFF);
        Icons.drawCentered(g, "flip", fx, cy, 12, Gfx.WHITE);
        hit(fx - 11, cy - 11, 22, 22, CameraApp::flip);
    }

    // ---------------------------------------------------------------- галерея

    private void pageGallery(GuiGraphicsExtractor g, int mx, int my) {
        List<Path> photos = Gallery.photos();
        int cols = 3, gap = 3;
        int t = (cw - (cols - 1) * gap) / cols;
        int y0 = sy + 36;
        int listBottom = bottom - 22;
        int visibleRows = Math.max(1, (listBottom - y0 + gap) / (t + gap));
        int totalRows = (photos.size() + cols - 1) / cols;
        maxScroll = Math.max(0, totalRows - visibleRows);
        scroll = Math.min(scroll, maxScroll);
        if (photos.isEmpty()) {
            Icons.drawCentered(g, "image", sx + sw / 2, y0 + 30, 24, Gfx.DIM);
            Gfx.centered(g, "Пока нет фото", sx + sw / 2, y0 + 50, Gfx.WHITE);
            Gfx.smallCentered(g, "Снимите в «Камере» или положите", sx + sw / 2, y0 + 64, cw, Gfx.GRAY);
            Gfx.smallCentered(g, "PNG/JPG в папку gallery", sx + sw / 2, y0 + 73, cw, Gfx.GRAY);
        }
        for (int r = 0; r < visibleRows; r++) {
            for (int c = 0; c < cols; c++) {
                int i = (scroll + r) * cols + c;
                if (i >= photos.size()) break;
                final int idx = i;
                int x = cx0 + c * (t + gap), y = y0 + r * (t + gap);
                boolean hov = over(mx, my, x, y, t, t);
                Gfx.rounded(g, x, y, x + t, y + t, 4, hov ? 0xFF4A4D55 : 0xFF2B2D31);
                Pictures.Pic p = Pictures.get(photos.get(i), 128);
                if (p != null) Tex.cover(g, p.id(), p.w(), p.h(), x, y, x + t, y + t, false, 4);
                if (hov) {
                    g.nextStratum();
                    Gfx.rounded(g, x, y, x + t, y + t, 4, 0x30FFFFFF);
                }
                hit(x, y, t, t, () -> {
                    photoIdx = idx;
                    go(Page.PHOTO);
                });
            }
        }
        int by = bottom - 18;
        pill(g, "Камера", cx0, by, cw / 2 - 2, 16, Gfx.BUTTON, mx, my, () -> go(Page.CAMERA));
        pill(g, "Папка", cx0 + cw / 2 + 2, by, cw / 2 - 2, 16, Gfx.BUTTON, mx, my, () -> PhoneFiles.open(PhoneFiles.gallery()));
    }

    /** Под рамкой: фото целиком на чёрном фоне. */
    private void photoBackdrop(GuiGraphicsExtractor g, int x, int y, int w, int h) {
        g.fill(x, y, x + w, y + h, 0xFF000000);
        List<Path> photos = Gallery.photos();
        if (photos.isEmpty()) return;
        photoIdx = Math.max(0, Math.min(photoIdx, photos.size() - 1));
        Pictures.Pic p = Pictures.get(photos.get(photoIdx), Wallpapers.REQ_H);
        if (p != null) {
            Tex.contain(g, p.id(), p.w(), p.h(), x, y, x + w, y + h, 0);
        } else {
            Gfx.centered(g, "Загрузка...", x + w / 2, y + h / 2 - 4, Gfx.GRAY);
        }
    }

    private void pagePhoto(GuiGraphicsExtractor g, int mx, int my) {
        List<Path> photos = Gallery.photos();
        if (photos.isEmpty()) {
            go(Page.GALLERY);
            return;
        }
        final Path cur = photos.get(Math.max(0, Math.min(photoIdx, photos.size() - 1)));
        pillIcon(g, "back", cx0, top, 14, 14, 0x80000000, mx, my, () -> go(Page.GALLERY));
        String count = (photoIdx + 1) + " из " + photos.size();
        int w = Gfx.width(count) + 8;
        Gfx.rounded(g, sx + (sw - w) / 2, top + 1, sx + (sw + w) / 2, top + 13, 6, 0x80000000);
        Gfx.centered(g, count, sx + sw / 2, top + 3, Gfx.WHITE);

        int by = bottom - 20;
        Gfx.rounded(g, cx0 - 2, by - 3, cx0 + cw + 2, by + 21, 10, 0x99000000);
        int bw = 22, gapB = (cw - 4 * bw) / 3;
        int x = cx0;
        pillIcon(g, "back", x, by, bw, 18, photoIdx > 0 ? Gfx.DARK_BUTTON : 0xFF26272B, mx, my, () -> {
            if (photoIdx > 0) photoIdx--;
        });
        x += bw + gapB;
        pillIcon(g, "image", x, by, bw, 18, Gfx.BLURPLE, mx, my, () -> {
            String bad = Wallpapers.check(cur);
            if (bad != null) {
                Toast.show("Для обоев нужно " + Wallpapers.REQ_W + "×" + Wallpapers.REQ_H);
                return;
            }
            Settings.wallpaperFile = PhoneFiles.relative(cur);
            Settings.save();
            Toast.show("Обои установлены");
        });
        x += bw + gapB;
        pillIcon(g, "trash", x, by, bw, 18, 0xFF8B3A3A, mx, my, () -> {
            if (!confirmDelete("photo:" + cur)) return;
            Gallery.delete(cur);
            Toast.show("Фото удалено");
            if (Gallery.photos().isEmpty()) go(Page.GALLERY);
        });
        x += bw + gapB;
        pillIcon(g, "right", x, by, bw, 18, photoIdx < photos.size() - 1 ? Gfx.DARK_BUTTON : 0xFF26272B, mx, my, () -> {
            if (photoIdx < Gallery.photos().size() - 1) photoIdx++;
        });
    }

    // ---------------------------------------------------------------- заметки

    private static final DateTimeFormatter NOTE_DAY = DateTimeFormatter.ofPattern("d MMM", RU);

    private void pageNotes(GuiGraphicsExtractor g, int mx, int my) {
        List<Notes.Note> list = Notes.all();
        int y0 = sy + 36;
        int rowH = 27;
        int listBottom = bottom - 24;
        int visible = Math.max(1, (listBottom - y0) / rowH);
        maxScroll = Math.max(0, list.size() - visible);
        scroll = Math.min(scroll, maxScroll);
        if (list.isEmpty()) {
            Icons.drawCentered(g, "notes", sx + sw / 2, y0 + 30, 24, 0xFF6E6E73);
            Gfx.centered(g, "Нет заметок", sx + sw / 2, y0 + 50, Gfx.WHITE);
            Gfx.smallCentered(g, "Нажмите карандаш внизу", sx + sw / 2, y0 + 64, cw, Gfx.GRAY);
        }
        LocalDate today = LocalDate.now();
        for (int i = 0; i < visible && scroll + i < list.size(); i++) {
            Notes.Note n = list.get(scroll + i);
            int ry = y0 + i * rowH;
            boolean hov = over(mx, my, cx0, ry, cw, rowH - 2);
            Gfx.rounded(g, cx0, ry, cx0 + cw, ry + rowH - 2, 6, hov ? 0xFF3A3A3C : 0xFF1C1C1E);
            Gfx.text(g, Gfx.fit(n.title(), cw - 10), cx0 + 5, ry + 4, Gfx.WHITE);
            LocalDateTime t = LocalDateTime.ofInstant(Instant.ofEpochMilli(n.modified()), ZoneId.systemDefault());
            String day = t.toLocalDate().equals(today) ? t.format(HM) : t.format(NOTE_DAY);
            Gfx.text(g, day, cx0 + 5, ry + 14, 0xFF8E8E93);
            Gfx.text(g, Gfx.fit(n.preview(), cw - 14 - Gfx.width(day)), cx0 + 9 + Gfx.width(day), ry + 14, 0xFF6E6E73);
            final Path f = n.file();
            hit(cx0, ry, cw, rowH - 2, () -> {
                notePath = f;
                noteText = Notes.read(f);
                go(Page.NOTE);
            });
        }
        // внизу: число заметок и кнопка «новая заметка»
        int by = bottom - 20;
        String count = list.size() + " " + plural(list.size(), "заметка", "заметки", "заметок");
        Gfx.centered(g, count, sx + sw / 2, by + 5, 0xFF8E8E93);
        pillIcon(g, "pencil", cx0 + cw - 20, by, 20, 18, 0xFF2C2C2E, mx, my, () -> {
            notePath = Notes.newFile();
            noteText = "";
            go(Page.NOTE);
        });
    }

    private static String plural(int n, String one, String few, String many) {
        int m10 = n % 10, m100 = n % 100;
        if (m10 == 1 && m100 != 11) return one;
        if (m10 >= 2 && m10 <= 4 && (m100 < 12 || m100 > 14)) return few;
        return many;
    }

    private void pageNote(GuiGraphicsExtractor g, int mx, int my) {
        // справа в заголовке: удалить и «Готово»
        pillIcon(g, "trash", cx0 + cw - 56, top, 14, 14, 0xFF2C2C2E, mx, my, () -> {
            if (!confirmDelete("note:" + notePath)) return;
            if (notePath != null) Notes.delete(notePath);
            noteText = "";
            notePath = null;
            Toast.show("Заметка удалена");
            go(Page.NOTES);
        });
        boolean dh = over(mx, my, cx0 + cw - 32, top, 32, 14);
        Gfx.text(g, "Готово", cx0 + cw - Gfx.width("Готово"), top + 3, dh ? Gfx.lighten(NOTE_YELLOW, 30) : NOTE_YELLOW);
        hit(cx0 + cw - 32, top, 32, 14, () -> go(Page.NOTES));
        String info = noteText.length() + " / " + Notes.MAX_CHARS;
        Gfx.smallCentered(g, LocalDate.now().format(DM) + " · " + info, sx + sw / 2, sy + 36, cw, 0xFF8E8E93);
    }

    // ---------------------------------------------------------------- свои обои

    private static void scanWallpapers() {
        List<Path> ok = new ArrayList<>();
        List<String> bad = new ArrayList<>();
        for (Path f : PhoneFiles.list(PhoneFiles.wallpapers(), ".png", ".jpg", ".jpeg")) {
            String why = Wallpapers.check(f);
            if (why == null) {
                ok.add(f);
            } else {
                bad.add(f.getFileName() + ": " + why);
            }
            Pictures.forget(f); // файл могли заменить
        }
        wallOk = ok;
        wallBad = bad;
    }

    private void pageWallpapers(GuiGraphicsExtractor g, int mx, int my) {
        Gfx.smallCentered(g, "PNG или JPG ровно " + Wallpapers.REQ_W + "×" + Wallpapers.REQ_H, sx + sw / 2, sy + 35, cw, Gfx.GRAY);
        int cols = 3, gap = 4;
        int tw = (cw - (cols - 1) * gap) / cols;
        int th = tw * Wallpapers.REQ_H / Wallpapers.REQ_W;
        int y0 = sy + 46;
        int listBottom = bottom - 22 - (wallBad.isEmpty() ? 0 : 20);
        int visibleRows = Math.max(1, (listBottom - y0 + gap) / (th + gap));
        int totalRows = (wallOk.size() + cols - 1) / cols;
        maxScroll = Math.max(0, totalRows - visibleRows);
        scroll = Math.min(scroll, maxScroll);
        Path current = Wallpapers.custom();
        if (wallOk.isEmpty()) {
            Icons.drawCentered(g, "folder", sx + sw / 2, y0 + 24, 22, Gfx.DIM);
            Gfx.smallCentered(g, "Положите картинки в папку", sx + sw / 2, y0 + 42, cw, Gfx.WHITE);
            Gfx.smallCentered(g, "phonecall/wallpapers", sx + sw / 2, y0 + 51, cw, Gfx.GRAY);
            Gfx.smallCentered(g, "и откройте эту страницу снова", sx + sw / 2, y0 + 60, cw, Gfx.GRAY);
        }
        for (int r = 0; r < visibleRows; r++) {
            for (int c = 0; c < cols; c++) {
                int i = (scroll + r) * cols + c;
                if (i >= wallOk.size()) break;
                final Path f = wallOk.get(i);
                int x = cx0 + c * (tw + gap), y = y0 + r * (th + gap);
                boolean sel = f.equals(current);
                boolean hov = over(mx, my, x, y, tw, th);
                if (sel || hov) Gfx.rounded(g, x - 2, y - 2, x + tw + 2, y + th + 2, 6, sel ? Gfx.WHITE : 0x80FFFFFF);
                Gfx.rounded(g, x, y, x + tw, y + th, 4, 0xFF2B2D31);
                Pictures.Pic p = Pictures.get(f, 256);
                if (p != null) Tex.cover(g, p.id(), p.w(), p.h(), x, y, x + tw, y + th, false, 4);
                hit(x, y, tw, th, () -> {
                    Settings.wallpaperFile = PhoneFiles.relative(f);
                    Settings.save();
                    Toast.show("Обои установлены");
                });
            }
        }
        if (!wallBad.isEmpty()) {
            int yb = bottom - 40;
            Gfx.smallCentered(g, "Не подошли (" + wallBad.size() + "):", sx + sw / 2, yb, cw, 0xFFFF8A8A);
            Gfx.smallCentered(g, wallBad.get(0), sx + sw / 2, yb + 9, cw, Gfx.GRAY);
        }
        int by = bottom - 18;
        pill(g, "Папка", cx0, by, cw / 2 - 2, 16, Gfx.BUTTON, mx, my, () -> PhoneFiles.open(PhoneFiles.wallpapers()));
        pill(g, "Обновить", cx0 + cw / 2 + 2, by, cw / 2 - 2, 16, Gfx.BUTTON, mx, my, () -> {
            scanWallpapers();
            Toast.show("Найдено: " + wallOk.size());
        });
    }

    // ---------------------------------------------------------------- рингтоны

    private void pageRingtones(GuiGraphicsExtractor g, int mx, int my) {
        List<Path> files = Ringtones.list();
        int y0 = sy + 36;
        int rowH = 19;
        int listBottom = bottom - 34;
        int visible = Math.max(1, (listBottom - y0) / rowH);
        int total = files.size() + 1;
        maxScroll = Math.max(0, total - visible);
        scroll = Math.min(scroll, maxScroll);
        Path sel = Ringtones.selected();
        for (int i = 0; i < visible && scroll + i < total; i++) {
            int k = scroll + i;
            final Path f = k == 0 ? null : files.get(k - 1);
            int ry = y0 + i * rowH;
            row(g, cx0, ry, cw, rowH - 2, Gfx.PANEL, mx, my);
            boolean chosen = f == null ? sel == null : f.equals(sel);
            boolean playing = f != null && Ringtones.playing(f);
            Icons.draw(g, f == null ? "bell" : (playing ? "play" : "music"), cx0 + 4, ry + 4, 9, playing ? Gfx.GREEN : Gfx.GRAY);
            String name = f == null ? "Стандартный" : PhoneFiles.baseName(f);
            Gfx.text(g, Gfx.fit(name, cw - 34), cx0 + 17, ry + 5, Gfx.WHITE);
            if (chosen) Icons.draw(g, "check", cx0 + cw - 13, ry + 4, 9, Gfx.GREEN);
            hit(cx0, ry, cw, rowH - 2, () -> {
                Settings.ringtone = f == null ? "" : f.getFileName().toString();
                Settings.save();
                if (f == null || Ringtones.playing(f)) {
                    Ringtones.stop();
                } else {
                    Ringtones.preview(f);
                }
            });
        }
        Gfx.smallCentered(g, "Свои звуки: файлы .ogg в папке", sx + sw / 2, bottom - 32, cw, Gfx.GRAY);
        Gfx.smallCentered(g, "phonecall/ringtones (mp3 -> ogg)", sx + sw / 2, bottom - 23, cw, Gfx.DIM);
        pill(g, "Открыть папку", cx0, bottom - 13, cw, 14, Gfx.BUTTON, mx, my, () -> PhoneFiles.open(PhoneFiles.ringtones()));
    }

    // ---------------------------------------------------------------- положение телефона

    private void pagePhonePos(GuiGraphicsExtractor g, int mx, int my) {
        int y = sy + 36;
        Gfx.smallCentered(g, "Телефон в руке меняется сразу", sx + sw / 2, y, cw, Gfx.GRAY);
        y += 14;
        y = stepper(g, "Влево / вправо", Settings.phoneDx, -15, 15, y, mx, my, v -> Settings.phoneDx = v);
        y = stepper(g, "Вниз / вверх", Settings.phoneDy, -10, 10, y, mx, my, v -> Settings.phoneDy = v);
        // «Размер»: дальше = меньше, поэтому знак наоборот
        y = stepper(g, "Мельче / крупнее", -Settings.phoneDist, -10, 6, y, mx, my, v -> Settings.phoneDist = -v);
        y += 4;
        pill(g, "Как было", cx0, y, cw, 16, Gfx.BUTTON, mx, my, () -> {
            Settings.phoneDx = 0;
            Settings.phoneDy = 0;
            Settings.phoneDist = 0;
            Settings.save();
        });
        Gfx.smallCentered(g, "Закрепить на экране: клавиша J", sx + sw / 2, y + 26, cw, Gfx.DIM);
    }

    // ---------------------------------------------------------------- громкость

    private void pageVolume(GuiGraphicsExtractor g, int mx, int my) {
        int y = sy + 36;
        toggle(g, "Звуки телефона", Settings.sounds ? "вкл" : "выкл", cx0, y, mx, my, () -> {
            Settings.sounds = !Settings.sounds;
            Settings.save();
        });
        y += 20;
        y = stepper(g, "Звонок и звуки", Settings.volume, 0, 100, 10, v -> v + "%", y, mx, my, v -> Settings.volume = v);
        pill(g, "Проверить", cx0, y - 4, cw, 14, Gfx.BUTTON, mx, my, Sounds::test);
        y += 18;
        y = stepper(g, "Браузер (видео, музыка)", Settings.browserVolume, 0, 100, 10, v -> v + "%", y, mx, my,
                v -> Settings.browserVolume = v);
        Gfx.smallCentered(g, "Всё ещё зависит от общей", sx + sw / 2, y, cw, Gfx.DIM);
        Gfx.smallCentered(g, "громкости в настройках игры", sx + sw / 2, y + 9, cw, Gfx.DIM);
    }

    /** Строка «название, −, значение, +». Возвращает y следующей строки. */
    private int stepper(GuiGraphicsExtractor g, String label, int value, int min, int max, int y, int mx, int my,
                        java.util.function.IntConsumer set) {
        return stepper(g, label, value, min, max, 1, v -> (v > 0 ? "+" : "") + v, y, mx, my, set);
    }

    /** То же с шагом и своей подписью значения. */
    private int stepper(GuiGraphicsExtractor g, String label, int value, int min, int max, int step,
                        java.util.function.IntFunction<String> fmt, int y, int mx, int my,
                        java.util.function.IntConsumer set) {
        Gfx.text(g, label, cx0, y, Gfx.WHITE);
        int by0 = y + 11;
        pillIcon(g, "back", cx0, by0, 22, 16, value > min ? Gfx.BUTTON : 0xFF2B2D31, mx, my, () -> {
            if (value > min) {
                set.accept(Math.max(min, value - step));
                Settings.save();
            }
        });
        String v = fmt.apply(value);
        Gfx.centered(g, v, cx0 + cw / 2, by0 + 4, value == 0 ? Gfx.GRAY : 0xFF9AA4FF);
        pillIcon(g, "right", cx0 + cw - 22, by0, 22, 16, value < max ? Gfx.BUTTON : 0xFF2B2D31, mx, my, () -> {
            if (value < max) {
                set.accept(Math.min(max, value + step));
                Settings.save();
            }
        });
        return by0 + 24;
    }

    // ---------------------------------------------------------------- браузер

    /** Браузер горизонтально: страница на весь экран (повёрнута на 90°), в углу кнопка «повернуть обратно». */
    /** Пока браузер открыт в меню, игра должна присылать набранные буквы (в 26.3 только при включённом вводе текста). */
    private void browserTextInput() {
        if (minecraft != null && minecraft.gui.screen() == this && !editingUrl && WebBrowser.ready()) {
            minecraft.textInputManager().startTextInput(BROWSER_INPUT);
        }
    }

    private void pageBrowserLandscape(GuiGraphicsExtractor g, int mx, int my) {
        browserTextInput();
        int lw = sh, lh = sw;
        int gs = Tex.guiScale();
        int cssW = (int) Math.round(WebBrowser.CSS_WIDTH * lw / (double) lh);
        WebBrowser.ensureBrowser(cssW, WebBrowser.CSS_WIDTH, lw * gs / (double) cssW);
        WebBrowser.visible();
        int[] size = WebBrowser.upload();
        float cxF = sx + sw / 2f, cyF = sy + sh / 2f;
        int hx = lw / 2, hy = lh / 2;
        double[] m = landscapeLocal(mx, my);
        int bxL = hx - 12, byL = -hy + 12;
        boolean hov = Math.abs(m[0] - bxL) <= 8 && Math.abs(m[1] - byL) <= 8;
        g.pose().pushMatrix();
        g.pose().translate(cxF, cyF);
        g.pose().rotate((float) (Math.PI / 2));
        if (size != null) {
            g.blit(WebBrowser.TEXTURE_ID, -hx, -hy, hx, hy, 0f, 1f, 0f, 1f);
        } else {
            g.fill(-hx, -hy, hx, hy, 0xFF000000);
            Gfx.centered(g, "Загрузка...", 0, -4, Gfx.GRAY);
        }
        g.nextStratum();
        Gfx.circle(g, bxL, byL, 16, hov ? 0xB0000000 : 0x70000000);
        Icons.drawCentered(g, "rotate", bxL, byL, 10, Gfx.WHITE);
        g.pose().popMatrix();
        // та же кнопка в обычных (не повёрнутых) координатах для нажатия
        int gxB = Math.round(cxF - byL), gyB = Math.round(cyF + bxL);
        hit(gxB - 8, gyB - 8, 16, 16, () -> setLandscape(false));
    }

    private void pageBrowser(GuiGraphicsExtractor g, int mx, int my) {
        if (landscapeActive()) {
            pageBrowserLandscape(g, mx, my);
            return;
        }
        // адресная строка сверху, страница посередине, кнопки внизу (как в Safari)
        browserTextInput();
        int ay = sy + 13;
        bx = sx;
        by = sy + 30;
        bw = sw;
        WebBrowser.State st = WebBrowser.state();
        // экранная клавиатура: вместо кнопок внизу, страница становится ниже
        boolean kb = (WebBrowser.ready() || st == WebBrowser.State.READY)
                && PhoneKeyboard.visible(editingUrl || WebBrowser.pageEditing());
        int kbY = sy + sh - 10 - PhoneKeyboard.HEIGHT;
        bh = kb ? kbY - by : sh - 30 - 27;

        boolean ready = WebBrowser.ready() || st == WebBrowser.State.READY;
        if (ready) {
            int gs = Tex.guiScale();
            int cssH = (int) Math.round(WebBrowser.CSS_WIDTH * bh / (double) bw);
            WebBrowser.ensureBrowser(WebBrowser.CSS_WIDTH, cssH, bw * gs / (double) WebBrowser.CSS_WIDTH);
            WebBrowser.visible();
            int[] size = WebBrowser.upload();
            if (size != null) {
                g.blit(WebBrowser.TEXTURE_ID, bx, by, bx + bw, by + bh, 0f, 1f, 0f, 1f);
            } else {
                g.fill(bx, by, bx + bw, by + bh, 0xFFFFFFFF);
                Gfx.centered(g, "Загрузка...", sx + sw / 2, by + bh / 2 - 4, 0xFF8E8E93);
            }
            g.nextStratum();
        } else {
            browserSetup(g, mx, my, st);
        }

        // адресная строка
        boolean hovUrl = !editingUrl && over(mx, my, cx0, ay, cw, 14);
        Gfx.rounded(g, cx0, ay, cx0 + cw, ay + 14, 7, hovUrl ? 0xFF3A3A3C : 0xFF2C2C2E);
        if (!editingUrl) {
            String host = WebBrowser.shortUrl();
            boolean lock = WebBrowser.secure();
            String shown = Gfx.fit(host, cw - (lock ? 22 : 10));
            int tw = Gfx.width(shown) + (lock ? 9 : 0);
            int tx = cx0 + (cw - tw) / 2;
            if (lock) Icons.draw(g, "lock", tx, ay + 3, 7, 0xFFB0B3B8);
            Gfx.text(g, shown, tx + (lock ? 9 : 0), ay + 3, Gfx.WHITE);
            if (ready) hit(cx0, ay, cw, 14, () -> {
                editingUrl = true;
                rebuildWidgets();
            });
        }
        if (ready && WebBrowser.loading()) {
            // бегущая полоска загрузки под адресной строкой
            long tm = System.currentTimeMillis() % 1200;
            int lw = cw / 3;
            int lx = cx0 + (int) ((cw + lw) * tm / 1200f) - lw;
            int l0 = Math.max(cx0, lx), l1 = Math.min(cx0 + cw, lx + lw);
            if (l1 > l0) Gfx.fill(g, l0, ay + 15, l1, ay + 16, 0xFF0A84FF);
        }

        if (kb) {
            g.nextStratum();
            PhoneKeyboard.Target target = editingUrl ? new PhoneKeyboard.Target() {
                @Override
                public void type(String text) {
                    if (urlBox != null) urlBox.insertText(text);
                }

                @Override
                public void backspace() {
                    if (urlBox != null) urlBox.deleteChars(-1);
                }

                @Override
                public void enter() {
                    WebBrowser.navigate(urlBox != null ? urlBox.getValue() : "");
                    editingUrl = false;
                    rebuildWidgets();
                }
            } : PhoneKeyboard.PAGE;
            PhoneKeyboard.draw(g, sx, kbY, sw, mx, my, this::hit, target);
            return;
        }

        // кнопки внизу
        int ty = sy + sh - 25;
        int cell = cw / 6;
        String[] icons = {"back", "right", WebBrowser.loading() ? "cross" : "flip", "pencil", "rotate", "home"};
        boolean[] on = {ready && WebBrowser.canBack(), ready && WebBrowser.canForward(), ready, ready, ready, ready};
        Runnable[] acts = {WebBrowser::back, WebBrowser::forward, WebBrowser::reloadOrStop, PhoneKeyboard::toggle,
                () -> setLandscape(true), WebBrowser::home};
        for (int i = 0; i < 6; i++) {
            int cxI = cx0 + i * cell + cell / 2;
            boolean hov = on[i] && over(mx, my, cxI - 9, ty, 18, 14);
            if (hov) Gfx.rounded(g, cxI - 9, ty, cxI + 9, ty + 14, 6, 0xFF3A3A3C);
            Icons.drawCentered(g, icons[i], cxI, ty + 7, 10, on[i] ? 0xFF0A84FF : 0xFF4A4A4E);
            if (on[i]) hit(cxI - 9, ty, 18, 14, acts[i]);
        }
    }

    /** Пока браузер не готов: спросить про загрузку Chromium, показать прогресс или ошибку. */
    private void browserSetup(GuiGraphicsExtractor g, int mx, int my, WebBrowser.State st) {
        int cx = sx + sw / 2;
        int y = by + 22;
        Icons.app(g, "compass", cx - 16, y, 32, 0xFF1E7CE0);
        y += 40;
        Gfx.centered(g, "Браузер Chromium", cx, y, Gfx.WHITE);
        y += 14;
        switch (st) {
            case IDLE -> {
                Gfx.smallCentered(g, "Нужно один раз скачать", cx, y, cw, Gfx.GRAY);
                Gfx.smallCentered(g, "Chromium, 162 МБ (Maven Central)", cx, y + 9, cw, Gfx.GRAY);
                Gfx.smallCentered(g, "в папку .phonecall/browser", cx, y + 18, cw, Gfx.DIM);
                pill(g, "Скачать", cx0 + 14, y + 34, cw - 28, 16, 0xFF1E7CE0, mx, my, WebBrowser::start);
            }
            case INSTALLING -> {
                Gfx.smallCentered(g, WebBrowser.status(), cx, y, cw, Gfx.GRAY);
                float p = WebBrowser.percent();
                int barW = cw - 28, bx0 = cx0 + 14, byy = y + 14;
                Gfx.rounded(g, bx0, byy, bx0 + barW, byy + 4, 2, 0xFF3A3A3C);
                if (p >= 0) {
                    int fw = Math.max(4, Math.round(barW * Math.min(100f, p) / 100f));
                    Gfx.rounded(g, bx0, byy, bx0 + fw, byy + 4, 2, 0xFF0A84FF);
                } else {
                    long tm = System.currentTimeMillis() % 1200;
                    int seg = barW / 4, sx0 = bx0 + (int) ((barW - seg) * tm / 1200f);
                    Gfx.rounded(g, sx0, byy, sx0 + seg, byy + 4, 2, 0xFF0A84FF);
                }
                Gfx.smallCentered(g, "Можно закрыть телефон и играть", cx, byy + 12, cw, Gfx.DIM);
            }
            case FAILED -> {
                Gfx.smallCentered(g, WebBrowser.status(), cx, y, cw, 0xFFFF8A8A);
                pill(g, "Повторить", cx0 + 14, y + 16, cw - 28, 16, Gfx.BUTTON, mx, my, WebBrowser::start);
            }
            default -> {
            }
        }
    }

    // ---------------------------------------------------------------- действия

    private void callOne(String nick) {
        inviteMode = CallState.active() && !CallState.ending();
        placeCall(List.of(nick));
    }

    private void placeCall(List<String> nicks) {
        String self = Faces.self();
        if (CallState.ending()) CallState.end();
        List<String> valid = new ArrayList<>();
        for (String n : nicks) {
            if (!Contacts.validNick(n)) continue;
            if (n.equalsIgnoreCase(self)) continue;
            if (CallState.busy(n)) continue;
            if (valid.stream().anyMatch(v -> v.equalsIgnoreCase(n))) continue;
            valid.add(n);
        }
        if (valid.isEmpty()) {
            Toast.show("Некого звать");
            return;
        }
        int delay = 0;
        if (!CallState.active()) {
            PhoneCallClient.schedule("groups create", 0);
            delay = 20;
            CallState.start(self, valid, true);
            CallSync.start(valid);
        } else {
            for (String n : valid) CallState.invite(n);
            CallSync.invite(valid);
        }
        for (String n : valid) {
            PhoneCallClient.schedule("groups invite " + n, delay);
            delay += 10;
        }
        ChatWatcher.noteCommand();
        picked.clear();
        inviteMode = false;
        go(Page.CALL);
    }

    private void endCall() {
        CallState.hangup(null);
    }
}
