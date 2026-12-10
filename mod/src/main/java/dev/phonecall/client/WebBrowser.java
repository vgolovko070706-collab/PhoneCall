package dev.phonecall.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.AddressMode;
import com.mojang.renderpearl.api.textures.FilterMode;
import me.friwi.jcefmaven.CefAppBuilder;
import me.friwi.jcefmaven.EnumProgress;
import me.friwi.jcefmaven.UnsupportedPlatformException;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.resources.Identifier;
import org.cef.CefApp;
import org.cef.CefClient;
import org.cef.CefSettings;
import org.cef.browser.CefBrowser;
import org.cef.browser.CefDevToolsClient;
import org.cef.browser.CefFrame;
import org.cef.browser.PhoneBrowserOsr;
import org.cef.callback.CefJSDialogCallback;
import org.cef.handler.CefDisplayHandlerAdapter;
import org.cef.handler.CefJSDialogHandler;
import org.cef.handler.CefJSDialogHandlerAdapter;
import org.cef.handler.CefLifeSpanHandlerAdapter;
import org.cef.handler.CefLoadHandlerAdapter;
import org.cef.misc.BoolRef;

import java.awt.Canvas;
import java.awt.Component;
import java.awt.Rectangle;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.net.URLEncoder;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.IntBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.Locale;

/**
 * Настоящий браузер (Chromium через JCEF) в телефоне.
 *
 * Chromium (≈162 МБ) скачивается один раз с Maven Central в папку пользователя ~/.phonecall/browser и общий для всех
 * сборок игры. Страница рисуется без окна (PhoneBrowserOsr): каждый кадр Chromium отдаёт пиксели BGRA, они
 * переставляются в RGBA и одним вызовом writeToTexture загружаются в текстуру phonecall:dynamic/browser.
 * PhoneScreen рисует эту текстуру на экране телефона и передаёт сюда мышь и клавиатуру (координаты страницы в CSS-пикселях).
 */
final class WebBrowser {
    enum State { IDLE, INSTALLING, READY, FAILED }

    static final String HOME = "https://www.google.com/";
    private static final String SEARCH = "https://www.google.com/search?q=";
    /** Мобильная версия сайтов: экран телефона узкий. */
    private static final String USER_AGENT = "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 "
            + "(KHTML, like Gecko) Chrome/146.0.0.0 Mobile Safari/537.36";
    private static final String MIRROR =
            "https://repo1.maven.org/maven2/me/friwi/jcef-natives-{platform}/{tag}/jcef-natives-{platform}-{tag}.jar";
    /** Ширина страницы в CSS-пикселях (как у телефона). */
    static final int CSS_WIDTH = 360;

    /** Игрок печатает в поле ввода на странице (тогда клавиши движения уходят в текст, а не в ходьбу). */
    private static volatile boolean pageEditing = false;
    /** Страница сейчас во весь экран (видео). */
    private static volatile boolean fullscreen = false;
    private static final String EDIT_MARK = "__phonecall_edit:";
    /** Сообщения самотеста со страницы (console.log) — всегда в лог игры. */
    static final String TEST_MARK = "__phonecall_test:";

    /** Для разработки: файлы в папке игры отключают части браузера (чтобы найти, что мешает сайту). */
    private static boolean devFlag(String name) {
        try {
            return java.nio.file.Files.exists(Minecraft.getInstance().gameDirectory.toPath().resolve("phonecall-dev-" + name + ".flag"));
        } catch (RuntimeException e) {
            return false;
        }
    }

    private static boolean noTouch, noVolume, noUaOverride;
    /** Скрипт на каждой странице: сообщает в консоль, когда фокус в поле ввода и когда вышел из него. */
    private static final String FOCUS_JS = "(function(){if(window.__phonecallFocus)return;window.__phonecallFocus=1;"
            + "function ed(e){if(!e)return false;if(e.isContentEditable)return true;var t=(e.tagName||'').toLowerCase();"
            + "if(t=='textarea'||t=='select')return true;if(t!='input')return false;var y=(e.type||'text').toLowerCase();"
            + "return ['text','search','email','password','url','tel','number','date','time'].indexOf(y)>=0;}"
            + "var last=-1;function r(){var v=ed(document.activeElement)?1:0;if(v!==last){last=v;"
            + "console.log('" + "__phonecall_edit:" + "'+v);}}"
            + "document.addEventListener('focusin',r,true);"
            + "document.addEventListener('focusout',function(){setTimeout(r,0);},true);"
            + "setInterval(r,300);r();})();";
    private static int consoleLogged = 0;

    static boolean pageEditing() {
        return pageEditing;
    }

    /** Выйти из режима «во весь экран» на странице (когда игрок сам повернул телефон обратно). */
    static void exitFullscreen() {
        if (fullscreen) executeJs("if(document.fullscreenElement)document.exitFullscreen();");
        fullscreen = false;
    }
    static final Identifier TEXTURE_ID = Identifier.fromNamespaceAndPath(PhoneCallClient.MOD_ID, "dynamic/browser");

    private static volatile State state = State.IDLE;
    private static volatile String status = "";
    private static volatile float percent = -1f;
    private static volatile String url = HOME;
    private static volatile String title = "";
    private static volatile boolean loading = false, canBack = false, canForward = false;

    private static CefApp app;
    private static CefClient client;
    private static volatile PhoneBrowserOsr browser;
    /** Вкладка уже создана внутри Chromium (до этого loadURL не работает). */
    private static volatile boolean created = false;
    private static volatile String pendingUrl = null;

    // кадр от Chromium (RGBA, строки сверху вниз)
    private static final Object LOCK = new Object();
    private static ByteBuffer frame;
    private static int frameW, frameH;
    private static boolean dirty;
    private static int[] popupPixels;
    private static int popupW, popupH;
    private static volatile Rectangle popupRect;
    private static volatile boolean popupShown;

    private static BrowserTexture texture;
    private static long lastVisible = 0;

    /**
     * Громкость сайтов (Опции → Громкость → Браузер, умноженная на общую громкость игры). У Chromium нет своей
     * ручки громкости, поэтому скрипт подменяет свойство volume у видео и аудио: сайт видит и ставит свою громкость
     * как обычно, а на самом деле звучит она × множитель. Ставится в каждый фрейм при загрузке и раз в 2 с.
     */
    private static volatile double volume = 1.0;
    private static double appliedVolume = -1;
    private static long lastVolumeJs = 0;

    /**
     * Громкость без подмены свойств страницы: звук видео идёт через Web Audio (GainNode). Свойство volume сайт видит
     * настоящее. Только для своего или blob:-видео (YouTube и т. п. через MSE): чужое без CORS Web Audio глушит.
     */
    private static String volumeJsAudio(double f) {
        return "(function(f){try{var s=window.__pcVol;if(!s){var C=window.AudioContext||window.webkitAudioContext;if(!C)return;"
                + "s=window.__pcVol={f:1,c:null,g:null,w:new WeakSet(),a:function(e){if(s.w.has(e)||s.f>0.999&&!s.c)return;"
                + "var u=e.currentSrc||e.src||'';if(!u)return;var ok=u.indexOf('blob:')==0||u.indexOf('data:')==0||e.crossOrigin!=null;"
                + "if(!ok){try{ok=new URL(u,location.href).origin==location.origin;}catch(x){}}s.w.add(e);if(!ok)return;"
                + "if(!s.c){s.c=new C();s.g=s.c.createGain();s.g.gain.value=s.f;s.g.connect(s.c.destination);}"
                + "try{s.c.createMediaElementSource(e).connect(s.g);}catch(x){}if(s.c.state=='suspended')s.c.resume();}};"
                + "['play','playing'].forEach(function(n){document.addEventListener(n,function(ev){"
                + "if(ev.target instanceof HTMLMediaElement)s.a(ev.target);},true);});}"
                + "s.f=f;if(s.g)s.g.gain.value=f;document.querySelectorAll('video,audio').forEach(function(e){if(!e.paused)s.a(e);});"
                + "}catch(e){}})(" + String.format(java.util.Locale.ROOT, "%.4f", f) + ");";
    }

    private static boolean webAudio;

    private static String volumeJs(double f) {
        if (webAudio) return volumeJsAudio(f);
        return "(function(f){try{var s=window.__pcVol;if(!s){var P=HTMLMediaElement.prototype,"
                + "d=Object.getOwnPropertyDescriptor(P,'volume');if(!d||!d.set)return;var m=new WeakMap();"
                + "s=window.__pcVol={f:1,r:function(e){return d.get.call(e);},a:function(e){var v=m.get(e);if(v===undefined){v=d.get.call(e);m.set(e,v);}"
                + "var t=Math.max(0,Math.min(1,v*s.f));if(Math.abs(d.get.call(e)-t)>0.0005)d.set.call(e,t);}};"
                + "Object.defineProperty(P,'volume',{configurable:true,enumerable:true,"
                + "get:function(){var v=m.get(this);return v===undefined?d.get.call(this):v;},"
                + "set:function(v){v=+v;if(!(v>=0&&v<=1)){d.set.call(this,v);return;}m.set(this,v);"
                + "d.set.call(this,Math.max(0,Math.min(1,v*s.f)));}});"
                + "['play','playing','loadstart'].forEach(function(n){document.addEventListener(n,function(ev){"
                + "if(ev.target instanceof HTMLMediaElement)s.a(ev.target);},true);});}"
                + "s.f=f;document.querySelectorAll('video,audio').forEach(s.a);}catch(e){}})("
                + String.format(java.util.Locale.ROOT, "%.4f", f) + ");";
    }

    /** Громкость во все фреймы страницы (вызывать на потоке AWT, там работает Chromium). */
    private static void applyVolume(CefBrowser br) {
        if (br == null || noVolume) return;
        String js = volumeJs(volume);
        try {
            for (String id : br.getFrameIdentifiers()) {
                CefFrame f = br.getFrameByIdentifier(id);
                if (f == null) continue;
                try {
                    if (f.isValid()) f.executeJavaScript(js, f.getURL(), 0);
                } finally {
                    f.dispose();
                }
            }
        } catch (Throwable t) {
            br.executeJavaScript(js, br.getURL(), 0);
        }
    }

    /** Множитель громкости сайтов сейчас: настройка браузера × общая громкость игры. */
    private static double wantedVolume() {
        double master = 1.0;
        try {
            master = Minecraft.getInstance().options.getFinalSoundSourceVolume(net.minecraft.sounds.SoundSource.MASTER);
        } catch (RuntimeException ignored) {
        }
        return Math.max(0, Math.min(1, master)) * Settings.browserVolume / 100.0;
    }
    private static int frameRate = 0;
    private static Component source;

    private WebBrowser() {}

    /** Текстура с плавным масштабированием. */
    private static final class BrowserTexture extends DynamicTexture {
        final int w, h;

        BrowserTexture(int w, int h) {
            super(() -> "phonecall browser", w, h, true);
            this.w = w;
            this.h = h;
            this.sampler = RenderSystem.getSamplerCache().getSampler(
                    AddressMode.CLAMP_TO_EDGE, AddressMode.CLAMP_TO_EDGE, FilterMode.LINEAR, FilterMode.LINEAR, false);
        }
    }

    // ---------------------------------------------------------------- состояние

    static State state() {
        return state;
    }

    static boolean ready() {
        return state == State.READY && browser != null;
    }

    static String status() {
        return status;
    }

    /** 0..100 во время загрузки, иначе меньше нуля. */
    static float percent() {
        return percent;
    }

    static String url() {
        return url;
    }

    static String title() {
        return title;
    }

    static boolean loading() {
        return loading;
    }

    static boolean canBack() {
        return canBack;
    }

    static boolean canForward() {
        return canForward;
    }

    static Path installDir() {
        return Paths.get(System.getProperty("user.home"), ".phonecall", "browser", "jcef-146.0.10");
    }

    /** Chromium уже скачан и распакован. */
    static boolean installed() {
        return Files.exists(installDir().resolve("install.lock"));
    }

    static boolean supportedPlatform() {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        String arch = System.getProperty("os.arch", "").toLowerCase(Locale.ROOT);
        return os.contains("win") && (arch.contains("amd64") || arch.contains("x86_64"));
    }

    // ---------------------------------------------------------------- запуск

    /** Скачать (если нужно) и запустить Chromium в фоне. */
    static synchronized void start() {
        if (state == State.INSTALLING || state == State.READY) return;
        if (!supportedPlatform()) {
            state = State.FAILED;
            status = "Браузер пока есть только для Windows 64 бит";
            return;
        }
        state = State.INSTALLING;
        percent = -1f;
        status = installed() ? "Запускаю браузер..." : "Скачиваю браузер...";
        Path cache = Minecraft.getInstance().gameDirectory.toPath().resolve("phonecall").resolve("browser-cache");
        Thread t = new Thread(() -> init(cache), "phonecall-browser-init");
        t.setDaemon(true);
        t.start();
    }

    /**
     * Очередь событий AWT, которая не даёт ошибкам убить поток: в нём работает цикл Chromium (таймеры Swing),
     * и если поток умирает, страница перестаёт обновляться, а игра не может закрыться.
     */
    private static final class SafeQueue extends java.awt.EventQueue {
        private int errors = 0;

        @Override
        protected void dispatchEvent(java.awt.AWTEvent event) {
            try {
                super.dispatchEvent(event);
            } catch (Throwable t) {
                if (errors++ < 5) PhoneCallClient.LOGGER.warn("PhoneCall browser: error in AWT thread", t);
            }
        }
    }

    private static void init(Path cache) {
        try {
            java.awt.Toolkit.getDefaultToolkit().getSystemEventQueue().push(new SafeQueue());
            Path dir = installDir();
            Files.createDirectories(dir);
            Files.createDirectories(cache);
            CefAppBuilder b = new CefAppBuilder();
            b.setInstallDir(dir.toFile());
            b.setMirrors(List.of(MIRROR));
            b.setProgressHandler((st, p) -> {
                percent = st == EnumProgress.DOWNLOADING ? p : -1f;
                status = switch (st) {
                    case LOCATING -> "Ищу браузер...";
                    case DOWNLOADING -> p >= 0 ? String.format(Locale.ROOT, "Скачиваю браузер: %.0f%%", p)
                            : "Скачиваю браузер...";
                    case EXTRACTING -> "Распаковываю...";
                    case INSTALL -> "Устанавливаю...";
                    case INITIALIZING -> "Запускаю браузер...";
                    case INITIALIZED -> "Готово";
                };
            });
            CefSettings s = b.getCefSettings();
            s.windowless_rendering_enabled = true;
            if (!devFlag("desktopua")) s.user_agent = USER_AGENT;
            s.locale = "ru";
            s.cache_path = cache.toAbsolutePath().toString();
            s.persist_session_cookies = true;
            s.log_severity = CefSettings.LogSeverity.LOGSEVERITY_WARNING;
            s.log_file = dir.resolve("cef.log").toAbsolutePath().toString();
            b.addJcefArgs("--autoplay-policy=no-user-gesture-required");
            noTouch = devFlag("notouch");
            noVolume = devFlag("novolume");
            noUaOverride = devFlag("nouaoverride");
            webAudio = devFlag("webaudio");
            if (devFlag("swdecode")) b.addJcefArgs("--disable-accelerated-video-decode");
            PhoneCallClient.LOGGER.info("PhoneCall browser: dev flags notouch=" + noTouch + " novolume=" + noVolume
                    + " webaudio=" + webAudio);

            app = b.build();
            client = app.createClient();
            client.addDisplayHandler(new CefDisplayHandlerAdapter() {
                @Override
                public void onAddressChange(CefBrowser br, CefFrame fr, String u) {
                    if (fr == null || fr.isMain()) url = u;
                }

                @Override
                public void onTitleChange(CefBrowser br, String t) {
                    title = t == null ? "" : t;
                }

                // сообщения от нашего скрипта на странице: игрок печатает в поле ввода или нет
                @Override
                public boolean onConsoleMessage(CefBrowser br, CefSettings.LogSeverity level, String message,
                                                String source, int line) {
                    if (consoleLogged < 8 && VideoLink.debugEnabled()) {
                        consoleLogged++;
                        PhoneCallClient.LOGGER.info("PhoneCall browser console: " + message);
                    }
                    if (message != null && message.startsWith(TEST_MARK)) {
                        PhoneCallClient.LOGGER.info("PhoneCall browser page: " + message.substring(TEST_MARK.length()));
                        return true;
                    }
                    if (message != null && message.startsWith(EDIT_MARK)) {
                        pageEditing = message.endsWith("1");
                        return true;
                    }
                    return false;
                }

                // кнопка «во весь экран» на сайте (например, у видео): телефон поворачивается горизонтально
                @Override
                public void onFullscreenModeChange(CefBrowser br, boolean on) {
                    fullscreen = on;
                    Minecraft.getInstance().execute(() -> PhoneScreen.setLandscape(on));
                }
            });
            client.addLoadHandler(new CefLoadHandlerAdapter() {
                @Override
                public void onLoadingStateChange(CefBrowser br, boolean isLoading, boolean back, boolean fwd) {
                    loading = isLoading;
                    canBack = back;
                    canForward = fwd;
                    if (isLoading) pageEditing = false;
                }

                @Override
                public void onLoadEnd(CefBrowser br, CefFrame frame, int httpStatusCode) {
                    if (frame != null && frame.isMain()) br.executeJavaScript(FOCUS_JS, br.getURL(), 0);
                    if (frame != null && !noVolume) frame.executeJavaScript(volumeJs(volume), frame.getURL(), 0);
                    if (frame != null && frame.isMain()) touchMode(br);
                }
            });
            // новые окна (target=_blank, window.open) открываем здесь же: у телефона одна вкладка
            client.addLifeSpanHandler(new CefLifeSpanHandlerAdapter() {
                @Override
                public void onAfterCreated(CefBrowser br) {
                    created = true;
                    touchMode(br);
                    String p = pendingUrl;
                    pendingUrl = null;
                    if (p != null) br.loadURL(p);
                }

                @Override
                public boolean onBeforePopup(CefBrowser br, CefFrame fr, String target, String frameName) {
                    if (target != null && !target.isEmpty()) br.loadURL(target);
                    return true;
                }
            });
            // alert/confirm/prompt без отдельных окон: сразу «OK»
            client.addJSDialogHandler(new CefJSDialogHandlerAdapter() {
                @Override
                public boolean onJSDialog(CefBrowser br, String origin, CefJSDialogHandler.JSDialogType type,
                                          String text, String defaultPrompt, CefJSDialogCallback cb, BoolRef suppress) {
                    cb.Continue(true, defaultPrompt == null ? "" : defaultPrompt);
                    return true;
                }
            });
            state = State.READY;
            status = "";
            PhoneCallClient.LOGGER.info("PhoneCall browser: Chromium ready in " + dir);
        } catch (UnsupportedPlatformException e) {
            state = State.FAILED;
            status = "Эта система не поддерживается";
        } catch (Throwable e) {
            state = State.FAILED;
            status = "Не удалось запустить браузер";
            PhoneCallClient.LOGGER.warn("PhoneCall browser: start failed", e);
        }
    }

    /**
     * Создать вкладку при первом показе страницы (или поменять её размер).
     * cssHeight: высота страницы в CSS-пикселях; scale: пикселей картинки на CSS-пиксель.
     */
    static void ensureBrowser(int cssWidth, int cssHeight, double scale) {
        if (state != State.READY || client == null) return;
        PhoneBrowserOsr b = browser;
        if (b == null) {
            b = new PhoneBrowserOsr(client, url, null, new Sink(), cssWidth, cssHeight, scale);
            b.createImmediately();
            b.setFocus(true);
            browser = b;
            frameRate = 0;
        } else if (b.view().width != cssWidth || b.view().height != cssHeight) {
            b.resize(cssWidth, cssHeight); // поворот телефона или другой размер экрана
        }
    }

    // ---------------------------------------------------------------- кадры

    private static final class Sink implements PhoneBrowserOsr.Sink {
        @Override
        public void paint(boolean popup, Rectangle[] dirtyRects, ByteBuffer buffer, int width, int height) {
            IntBuffer src = buffer.order(ByteOrder.LITTLE_ENDIAN).asIntBuffer();
            synchronized (LOCK) {
                if (popup) {
                    int n = width * height;
                    if (popupPixels == null || popupPixels.length != n) popupPixels = new int[n];
                    for (int i = 0; i < n; i++) popupPixels[i] = swap(src.get(i));
                    popupW = width;
                    popupH = height;
                    if (frame != null) composePopup();
                } else {
                    int n = width * height;
                    if (frame == null || frameW != width || frameH != height) {
                        frame = ByteBuffer.allocateDirect(n * 4).order(ByteOrder.LITTLE_ENDIAN);
                        frameW = width;
                        frameH = height;
                    }
                    IntBuffer dst = frame.asIntBuffer();
                    for (int i = 0; i < n; i++) dst.put(i, swap(src.get(i)));
                    if (popupShown && popupPixels != null) composePopup();
                }
                dirty = true;
            }
        }

        @Override
        public void popupShow(boolean show) {
            popupShown = show;
            if (!show) {
                synchronized (LOCK) {
                    popupPixels = null;
                }
                PhoneBrowserOsr b = browser;
                if (b != null) b.repaint();
            }
        }

        @Override
        public void popupSize(Rectangle rect) {
            popupRect = rect;
        }
    }

    /** Всплывающий список (select) поверх страницы: координаты в CSS-пикселях, картинка в пикселях. */
    private static void composePopup() {
        Rectangle r = popupRect;
        PhoneBrowserOsr b = browser;
        if (r == null || b == null || popupPixels == null) return;
        double s = b.scale();
        int x0 = (int) Math.round(r.x * s), y0 = (int) Math.round(r.y * s);
        IntBuffer dst = frame.asIntBuffer();
        for (int y = 0; y < popupH; y++) {
            int fy = y0 + y;
            if (fy < 0 || fy >= frameH) continue;
            for (int x = 0; x < popupW; x++) {
                int fx = x0 + x;
                if (fx < 0 || fx >= frameW) continue;
                dst.put(fy * frameW + fx, popupPixels[y * popupW + x]);
            }
        }
    }

    /** BGRA (как читается целым числом: 0xAARRGGBB) в RGBA (0xAABBGGRR). */
    private static int swap(int v) {
        return (v & 0xFF00FF00) | ((v & 0xFF) << 16) | ((v >>> 16) & 0xFF);
    }

    /** Из отрисовки интерфейса: загрузить свежий кадр в текстуру. Возвращает {ширина, высота} или null. */
    static int[] upload() {
        synchronized (LOCK) {
            if (frame == null) return null;
            if (dirty) {
                Minecraft mc = Minecraft.getInstance();
                if (texture == null || texture.w != frameW || texture.h != frameH) {
                    if (texture != null) mc.getTextureManager().release(TEXTURE_ID);
                    texture = new BrowserTexture(frameW, frameH);
                    mc.getTextureManager().register(TEXTURE_ID, texture);
                }
                frame.rewind();
                RenderSystem.getDevice().createCommandEncoder()
                        .writeToTexture(texture.getTexture(), frame, 0, 0, 0, 0, frameW, frameH);
                dirty = false;
            }
            return texture == null ? null : new int[]{texture.w, texture.h};
        }
    }

    /** Страницу сейчас видно: рисуем 30 кадров в секунду (иначе 1, звук при этом продолжает играть). */
    private static long lastInject = 0;

    static void visible() {
        long now = System.currentTimeMillis();
        lastVisible = now;
        setFrameRate(30);
        // скрипт фокуса ставится при загрузке страницы; на всякий случай раз в 2 с (второй раз он ничего не делает)
        if (now - lastInject > 2000 && created && browser != null) {
            lastInject = now;
            browser.executeJavaScript(FOCUS_JS, url, 0);
        }
    }

    /** Каждый тик клиента. */
    static void tick() {
        long now = System.currentTimeMillis();
        if (browser != null && now - lastVisible > 1500) setFrameRate(1);
        if (browser != null) swipeTick(browser);
        // громкость: сразу при изменении настройки, иначе раз в 2 с (новые видео и фреймы)
        double want = wantedVolume();
        volume = want;
        PhoneBrowserOsr b = browser;
        if (b != null && created && (Math.abs(want - appliedVolume) > 0.001 || now - lastVolumeJs > 2000)) {
            appliedVolume = want;
            lastVolumeJs = now;
            java.awt.EventQueue.invokeLater(() -> applyVolume(b));
        }
    }

    private static void setFrameRate(int fps) {
        PhoneBrowserOsr b = browser;
        if (b == null || frameRate == fps) return;
        frameRate = fps;
        b.setWindowlessFrameRate(fps);
    }

    // ---------------------------------------------------------------- навигация

    /** Адрес или поисковый запрос из адресной строки. */
    static void navigate(String input) {
        String s = input == null ? "" : input.trim();
        if (s.isEmpty()) return;
        String target;
        if (s.matches("(?i)^[a-z][a-z0-9+.-]*://.*") || s.startsWith("about:")) {
            target = s;
        } else if (!s.contains(" ") && s.contains(".") && !s.endsWith(".")) {
            target = "https://" + s;
        } else {
            target = SEARCH + URLEncoder.encode(s, StandardCharsets.UTF_8);
        }
        url = target;
        PhoneBrowserOsr b = browser;
        if (b != null && created) {
            b.loadURL(target);
        } else {
            pendingUrl = target; // откроется, как только вкладка создастся
        }
    }

    /** Выполнить JavaScript на странице (для самотеста). */
    static void executeJs(String code) {
        PhoneBrowserOsr b = browser;
        if (b != null && created) b.executeJavaScript(code, url, 0);
    }

    static void back() {
        PhoneBrowserOsr b = browser;
        if (b != null && b.canGoBack()) b.goBack();
    }

    static void forward() {
        PhoneBrowserOsr b = browser;
        if (b != null && b.canGoForward()) b.goForward();
    }

    static void reloadOrStop() {
        PhoneBrowserOsr b = browser;
        if (b == null) return;
        if (loading) b.stopLoad();
        else b.reload();
    }

    static void home() {
        navigate(HOME);
    }

    /** Короткий адрес для строки: домен без www. */
    static String shortUrl() {
        String u = url;
        try {
            String host = java.net.URI.create(u).getHost();
            if (host != null) return host.startsWith("www.") ? host.substring(4) : host;
        } catch (IllegalArgumentException ignored) {
        }
        return u;
    }

    static boolean secure() {
        return url.startsWith("https://");
    }

    // ---------------------------------------------------------------- ввод

    private static Component src() {
        if (source == null) source = new Canvas();
        return source;
    }

    private static int awtMods(int sdlMods) {
        int m = 0;
        if ((sdlMods & 0x3) != 0) m |= InputEvent.SHIFT_DOWN_MASK;
        if ((sdlMods & 0xC0) != 0) m |= InputEvent.CTRL_DOWN_MASK;
        if ((sdlMods & 0x300) != 0) m |= InputEvent.ALT_DOWN_MASK;
        return m;
    }

    /** Кнопки мыши в 26.3 (SDL3): 1 левая, 2 средняя, 3 правая. */
    private static int awtButton(int button) {
        return switch (button) {
            case 3 -> MouseEvent.BUTTON3;
            case 2 -> MouseEvent.BUTTON2;
            default -> MouseEvent.BUTTON1;
        };
    }

    private static int buttonMask(int awtButton) {
        return switch (awtButton) {
            case MouseEvent.BUTTON3 -> InputEvent.BUTTON3_DOWN_MASK;
            case MouseEvent.BUTTON2 -> InputEvent.BUTTON2_DOWN_MASK;
            default -> InputEvent.BUTTON1_DOWN_MASK;
        };
    }

    private static int pressedButton = 0;

    /** Нажатие или отпускание кнопки мыши в точке страницы (CSS-пиксели). */
    static void mouseButton(int x, int y, int button, boolean down, int clicks, int sdlMods) {
        PhoneBrowserOsr b = browser;
        if (b == null || swipeStep >= 0) return; // идёт свайп колесом
        int ab = awtButton(button);
        int mods = awtMods(sdlMods) | (down ? buttonMask(ab) : 0);
        pressedButton = down ? ab : 0;
        if (down) b.setFocus(true);
        b.mouse(new MouseEvent(src(), down ? MouseEvent.MOUSE_PRESSED : MouseEvent.MOUSE_RELEASED,
                System.currentTimeMillis(), mods, x, y, Math.max(1, clicks), false, ab));
    }

    /** Движение мыши (с зажатой кнопкой — перетаскивание). */
    static void mouseMove(int x, int y) {
        PhoneBrowserOsr b = browser;
        if (b == null || swipeStep >= 0) return; // идёт свайп колесом
        boolean drag = pressedButton != 0;
        b.mouse(new MouseEvent(src(), drag ? MouseEvent.MOUSE_DRAGGED : MouseEvent.MOUSE_MOVED,
                System.currentTimeMillis(), drag ? buttonMask(pressedButton) : 0, x, y, 0, false,
                drag ? pressedButton : MouseEvent.NOBUTTON));
    }

    // ---------------------------------------------------------------- сенсорный экран

    /** Протокол DevTools этой вкладки (режим сенсорного экрана, свайпы). */
    private static volatile CefDevToolsClient devtools;
    private static long lastSwipe = 0;

    /**
     * Страница считает экран сенсорным, как у телефона: мышь с зажатой кнопкой даёт касание и свайп
     * (как «режим устройства» в DevTools Chrome). Без этого мобильные сайты, которые листаются только пальцем
     * (YouTube Shorts, карусели), не листаются. Вызывать на потоке Chromium (AWT).
     */
    /**
     * Полная маскировка под Android-телефон. Одной строки User-Agent мало: Chromium всё равно сообщает сайтам
     * «Windows» (navigator.platform, navigator.userAgentData и заголовки Sec-CH-UA), и защита YouTube от ботов
     * из-за этого обрывает каждое видео на 59-й секунде («Что-то пошло не так», проверено 2026-12-11).
     */
    private static final String UA_OVERRIDE = "{\"userAgent\":\"" + USER_AGENT + "\","
            + "\"acceptLanguage\":\"ru-RU,ru;q=0.9,en;q=0.8\",\"platform\":\"Linux armv81\","
            + "\"userAgentMetadata\":{\"brands\":[{\"brand\":\"Chromium\",\"version\":\"146\"},"
            + "{\"brand\":\"Google Chrome\",\"version\":\"146\"},{\"brand\":\"Not-A.Brand\",\"version\":\"24\"}],"
            + "\"fullVersionList\":[{\"brand\":\"Chromium\",\"version\":\"146.0.7680.179\"},"
            + "{\"brand\":\"Google Chrome\",\"version\":\"146.0.7680.179\"},{\"brand\":\"Not-A.Brand\",\"version\":\"24.0.0.0\"}],"
            + "\"fullVersion\":\"146.0.7680.179\",\"platform\":\"Android\",\"platformVersion\":\"14.0.0\","
            + "\"architecture\":\"\",\"model\":\"Pixel 8\",\"mobile\":true,\"bitness\":\"\",\"wow64\":false}}";

    private static void touchMode(CefBrowser br) {
        try {
            CefDevToolsClient d = devtools;
            if (d == null || d.isClosed()) devtools = d = br.getDevToolsClient();
            if (d == null) return;
            if (!noUaOverride) devtoolsCall(d, "Emulation.setUserAgentOverride", UA_OVERRIDE);
            if (noTouch) return;
            devtoolsCall(d, "Emulation.setTouchEmulationEnabled", "{\"enabled\":true,\"maxTouchPoints\":5}");
            devtoolsCall(d, "Emulation.setEmitTouchEventsForMouse", "{\"enabled\":true,\"configuration\":\"mobile\"}");
        } catch (Throwable t) {
            PhoneCallClient.LOGGER.warn("PhoneCall browser: touch mode failed", t);
        }
    }

    private static int devtoolsErrors = 0;

    private static void devtoolsCall(CefDevToolsClient d, String method, String params) {
        d.executeDevToolsMethod(method, params).exceptionally(e -> {
            if (devtoolsErrors++ < 5) PhoneCallClient.LOGGER.warn("PhoneCall browser: " + method + " failed: " + e);
            return null;
        });
    }

    /** На YouTube Shorts колесо мыши листает видео свайпом (обычная прокрутка там не работает). */
    private static boolean swipePage() {
        String u = url;
        return u != null && u.contains("youtube.com/shorts");
    }

    /**
     * Свайп «пальцем» для колеса на Shorts: зажатая кнопка мыши тянется по странице за несколько тиков, а режим
     * сенсорного экрана превращает это в настоящий свайп. (Input.synthesizeScrollGesture с касанием в этой сборке CEF
     * без окна не работает: «Touch events not supported for this browser».)
     */
    private static final int SWIPE_STEPS = 6;
    private static int swipeStep = -1, swipeX, swipeY0, swipeY1;

    private static void startSwipe(PhoneBrowserOsr b, int x, boolean next) {
        int h = b.view().height;
        swipeX = x;
        swipeY0 = (int) (h * (next ? 0.78 : 0.22));
        swipeY1 = (int) (h * (next ? 0.22 : 0.78));
        swipeStep = 0;
        b.mouse(new MouseEvent(src(), MouseEvent.MOUSE_MOVED, System.currentTimeMillis(), 0, swipeX, swipeY0, 0, false,
                MouseEvent.NOBUTTON));
        b.mouse(new MouseEvent(src(), MouseEvent.MOUSE_PRESSED, System.currentTimeMillis(), InputEvent.BUTTON1_DOWN_MASK,
                swipeX, swipeY0, 1, false, MouseEvent.BUTTON1));
    }

    /** Следующий шаг свайпа (каждый тик), на последнем кнопка отпускается. */
    private static void swipeTick(PhoneBrowserOsr b) {
        if (swipeStep < 0) return;
        swipeStep++;
        int y = swipeY0 + (swipeY1 - swipeY0) * swipeStep / SWIPE_STEPS;
        long now = System.currentTimeMillis();
        if (swipeStep < SWIPE_STEPS) {
            b.mouse(new MouseEvent(src(), MouseEvent.MOUSE_DRAGGED, now, InputEvent.BUTTON1_DOWN_MASK, swipeX, y, 0, false,
                    MouseEvent.BUTTON1));
        } else {
            b.mouse(new MouseEvent(src(), MouseEvent.MOUSE_DRAGGED, now, InputEvent.BUTTON1_DOWN_MASK, swipeX, y, 0, false,
                    MouseEvent.BUTTON1));
            b.mouse(new MouseEvent(src(), MouseEvent.MOUSE_RELEASED, now, 0, swipeX, y, 1, false, MouseEvent.BUTTON1));
            swipeStep = -1;
        }
    }

    /** Колесо: amount больше нуля — прокрутка вверх. */
    static void wheel(int x, int y, double amount) {
        PhoneBrowserOsr b = browser;
        if (b == null || amount == 0) return;
        if (swipePage()) {
            long now = System.currentTimeMillis();
            if (swipeStep >= 0 || pressedButton != 0 || now - lastSwipe < 700) return; // один щелчок колеса = одно видео
            lastSwipe = now;
            startSwipe(b, x, amount < 0);
            return;
        }
        // «блочная» прокрутка: эта версия JCEF берёт число как есть (в пикселях, плюс значит вверх, знак не
        // переворачивает), 120 на щелчок колеса, как в Windows. Обычная (UNIT) дала бы всего 3 пикселя на щелчок.
        int rotation = (int) Math.round(amount * 120);
        if (rotation == 0) rotation = amount > 0 ? 1 : -1;
        b.wheel(new MouseWheelEvent(src(), MouseEvent.MOUSE_WHEEL, System.currentTimeMillis(), 0, x, y, 0, false,
                MouseWheelEvent.WHEEL_BLOCK_SCROLL, 1, rotation));
    }

    /** Клавиша нажата или отпущена (коды SDL3 из InputConstants). */
    static void key(net.minecraft.client.input.KeyEvent e, boolean down) {
        PhoneBrowserOsr b = browser;
        if (b == null) return;
        int vk = vk(e.key());
        if (vk == KeyEvent.VK_UNDEFINED) return;
        long now = System.currentTimeMillis();
        int mods = awtMods(e.modifiers());
        // у управляющих клавиш, как в настоящей Java, в событии есть и символ
        char ch = switch (vk) {
            case KeyEvent.VK_ENTER -> '\n';
            case KeyEvent.VK_BACK_SPACE -> '\b';
            case KeyEvent.VK_TAB -> '\t';
            case KeyEvent.VK_SPACE -> ' ';
            case KeyEvent.VK_ESCAPE -> (char) 27;
            case KeyEvent.VK_DELETE -> (char) 127;
            default -> KeyEvent.CHAR_UNDEFINED;
        };
        KeyEvent ev = new KeyEvent(src(), down ? KeyEvent.KEY_PRESSED : KeyEvent.KEY_RELEASED, now, mods, vk, ch,
                e.key() == 88 ? KeyEvent.KEY_LOCATION_NUMPAD : KeyEvent.KEY_LOCATION_STANDARD);
        setScancode(ev, scancode(e.key()));
        b.key(ev);
        // Enter, Backspace и Tab дают ещё и «напечатанный» символ: игра для них charTyped не присылает
        if (down && (vk == KeyEvent.VK_ENTER || vk == KeyEvent.VK_BACK_SPACE || vk == KeyEvent.VK_TAB)) {
            b.key(new KeyEvent(src(), KeyEvent.KEY_TYPED, now, mods, KeyEvent.VK_UNDEFINED, ch));
        }
    }

    /** Напечатанный символ (с учётом раскладки, в том числе русские буквы). */
    static void charTyped(CharacterEvent e) {
        PhoneBrowserOsr b = browser;
        if (b == null) return;
        long now = System.currentTimeMillis();
        for (char c : Character.toChars(e.codepoint())) {
            b.key(new KeyEvent(src(), KeyEvent.KEY_TYPED, now, 0, KeyEvent.VK_UNDEFINED, c));
        }
    }

    // JCEF под Windows берёт код нажатой клавиши из скрытого поля KeyEvent.scancode (аппаратный код клавиши),
    // а не из getKeyCode. Поле закрыто модулем java.desktop, поэтому пишем его через sun.misc.Unsafe.
    private static sun.misc.Unsafe unsafe;
    private static long scancodeOffset = -1;

    static {
        try {
            java.lang.reflect.Field f = sun.misc.Unsafe.class.getDeclaredField("theUnsafe");
            f.setAccessible(true);
            unsafe = (sun.misc.Unsafe) f.get(null);
            scancodeOffset = unsafe.objectFieldOffset(KeyEvent.class.getDeclaredField("scancode"));
        } catch (Throwable t) {
            PhoneCallClient.LOGGER.warn("PhoneCall browser: cannot set key scancodes, some keys will not work", t);
        }
    }

    private static void setScancode(KeyEvent e, int scancode) {
        if (unsafe != null && scancodeOffset >= 0 && scancode > 0) unsafe.putLong(e, scancodeOffset, scancode);
    }

    /** Код клавиши SDL3 (это коды USB HID) в аппаратный код клавиатуры PC (набор 1), как его видит Windows. */
    private static int scancode(int k) {
        final int[] letters = {0x1E, 0x30, 0x2E, 0x20, 0x12, 0x21, 0x22, 0x23, 0x17, 0x24, 0x25, 0x26, 0x32,
                0x31, 0x18, 0x19, 0x10, 0x13, 0x1F, 0x14, 0x16, 0x2F, 0x11, 0x2D, 0x15, 0x2C};
        if (k >= 4 && k <= 29) return letters[k - 4];
        if (k >= 30 && k <= 39) return 0x02 + (k - 30);           // 1..9, 0
        if (k >= 58 && k <= 67) return 0x3B + (k - 58);           // F1..F10
        return switch (k) {
            case 40, 88 -> 0x1C;                                    // Enter
            case 41 -> 0x01;                                        // Esc
            case 42 -> 0x0E;                                        // Backspace
            case 43 -> 0x0F;                                        // Tab
            case 44 -> 0x39;                                        // пробел
            case 45 -> 0x0C;
            case 46 -> 0x0D;
            case 47 -> 0x1A;
            case 48 -> 0x1B;
            case 49 -> 0x2B;
            case 51 -> 0x27;
            case 52 -> 0x28;
            case 53 -> 0x29;
            case 54 -> 0x33;
            case 55 -> 0x34;
            case 56 -> 0x35;
            case 68 -> 0x57;                                        // F11
            case 69 -> 0x58;                                        // F12
            case 73 -> 0x52;                                        // Insert
            case 74 -> 0x47;                                        // Home
            case 75 -> 0x49;                                        // PageUp
            case 76 -> 0x53;                                        // Delete
            case 77 -> 0x4F;                                        // End
            case 78 -> 0x51;                                        // PageDown
            case 79 -> 0x4D;                                        // вправо
            case 80 -> 0x4B;                                        // влево
            case 81 -> 0x50;                                        // вниз
            case 82 -> 0x48;                                        // вверх
            case 224, 228 -> 0x1D;                                  // Ctrl
            case 225 -> 0x2A;                                       // левый Shift
            case 229 -> 0x36;                                       // правый Shift
            case 226, 230 -> 0x38;                                  // Alt
            default -> 0;
        };
    }

    /** Код клавиши SDL3 (InputConstants) в код AWT. */
    private static int vk(int k) {
        if (k >= 4 && k <= 29) return KeyEvent.VK_A + (k - 4);
        if (k >= 30 && k <= 38) return KeyEvent.VK_1 + (k - 30);
        if (k >= 58 && k <= 69) return KeyEvent.VK_F1 + (k - 58);
        return switch (k) {
            case 39 -> KeyEvent.VK_0;
            case 40, 88 -> KeyEvent.VK_ENTER;
            case 41 -> KeyEvent.VK_ESCAPE;
            case 42 -> KeyEvent.VK_BACK_SPACE;
            case 43 -> KeyEvent.VK_TAB;
            case 44 -> KeyEvent.VK_SPACE;
            case 45 -> KeyEvent.VK_MINUS;
            case 46 -> KeyEvent.VK_EQUALS;
            case 47 -> KeyEvent.VK_OPEN_BRACKET;
            case 48 -> KeyEvent.VK_CLOSE_BRACKET;
            case 49 -> KeyEvent.VK_BACK_SLASH;
            case 51 -> KeyEvent.VK_SEMICOLON;
            case 52 -> KeyEvent.VK_QUOTE;
            case 53 -> KeyEvent.VK_BACK_QUOTE;
            case 54 -> KeyEvent.VK_COMMA;
            case 55 -> KeyEvent.VK_PERIOD;
            case 56 -> KeyEvent.VK_SLASH;
            case 73 -> KeyEvent.VK_INSERT;
            case 74 -> KeyEvent.VK_HOME;
            case 75 -> KeyEvent.VK_PAGE_UP;
            case 76 -> KeyEvent.VK_DELETE;
            case 77 -> KeyEvent.VK_END;
            case 78 -> KeyEvent.VK_PAGE_DOWN;
            case 79 -> KeyEvent.VK_RIGHT;
            case 80 -> KeyEvent.VK_LEFT;
            case 81 -> KeyEvent.VK_DOWN;
            case 82 -> KeyEvent.VK_UP;
            case 224, 228 -> KeyEvent.VK_CONTROL;
            case 225, 229 -> KeyEvent.VK_SHIFT;
            case 226, 230 -> KeyEvent.VK_ALT;
            default -> KeyEvent.VK_UNDEFINED;
        };
    }

    // ---------------------------------------------------------------- выход из игры

    /**
     * Выход из игры: закрыть Chromium и подождать до 4 секунд. Пока Chromium работает, его таймеры не дают
     * потоку AWT завершиться, и Java не может выйти (сработал бы аварийный «сторож» игры). Если Chromium так и не
     * закрылся, игра завершается сама, но только после того, как её главный поток полностью закончил работу
     * (мир сохранён).
     */
    static void shutdown() {
        if (app == null) return;
        try {
            PhoneCallClient.LOGGER.info("PhoneCall browser: closing Chromium");
            browser = null;
            CefDevToolsClient d = devtools;
            devtools = null;
            if (d != null) {
                try {
                    d.close();
                } catch (Throwable ignored) {
                }
            }
            if (client != null) client.dispose(); // закрывает и вкладку
            app.dispose();
            long until = System.currentTimeMillis() + 4000;
            while (CefApp.getState() != CefApp.CefAppState.TERMINATED && System.currentTimeMillis() < until) {
                Thread.sleep(50);
            }
            PhoneCallClient.LOGGER.info("PhoneCall browser: Chromium state " + CefApp.getState());
        } catch (Throwable e) {
            PhoneCallClient.LOGGER.warn("PhoneCall browser: shutdown failed", e);
        }
        if (CefApp.getState() == CefApp.CefAppState.TERMINATED) return;
        Thread game = Thread.currentThread();
        Thread guard = new Thread(() -> {
            try {
                game.join();
                Thread.sleep(1500);
            } catch (InterruptedException ignored) {
            }
            PhoneCallClient.LOGGER.info("PhoneCall browser: Chromium still running, exiting");
            Thread halt = new Thread(() -> {
                try {
                    Thread.sleep(3000);
                } catch (InterruptedException ignored) {
                }
                Runtime.getRuntime().halt(0);
            }, "phonecall-browser-halt");
            halt.setDaemon(true);
            halt.start();
            System.exit(0);
        }, "phonecall-browser-exit");
        guard.setDaemon(true);
        guard.start();
    }
}
