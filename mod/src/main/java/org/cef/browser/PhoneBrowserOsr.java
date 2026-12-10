package org.cef.browser;

import org.cef.CefClient;
import org.cef.callback.CefDragData;
import org.cef.handler.CefRenderHandler;
import org.cef.handler.CefScreenInfo;

import java.awt.Component;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.event.KeyEvent;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.awt.image.BufferedImage;
import java.nio.ByteBuffer;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/**
 * Браузер Chromium без окна для телефона PhoneCall. Лежит в пакете org.cef.browser, потому что базовый класс
 * CefBrowser_N закрыт для других пакетов. В отличие от стандартного CefBrowserOsr не нужен JOGL и окно AWT:
 * готовые кадры (BGRA) уходят в {@link Sink}, а мод сам загружает их в текстуру игры.
 */
public class PhoneBrowserOsr extends CefBrowser_N implements CefRenderHandler {
    /** Куда отдавать кадры и всплывающие списки. Вызывается в потоке Chromium. */
    public interface Sink {
        void paint(boolean popup, Rectangle[] dirtyRects, ByteBuffer buffer, int width, int height);

        void popupShow(boolean show);

        void popupSize(Rectangle rect);
    }

    private final Sink sink;
    private static int errors = 0;

    /** Ошибки в методах, которые вызывает Chromium изнутри: пишем стек (иначе их видно только как «Exception in thread»). */
    private static void report(String where, Throwable t) {
        if (errors++ < 5) {
            System.err.println("PhoneCall browser: error in " + where + ": " + t);
            t.printStackTrace();
            org.slf4j.LoggerFactory.getLogger("phonecall").warn("PhoneCall browser: error in " + where, t);
        }
    }
    private final List<Consumer<CefPaintEvent>> listeners = new CopyOnWriteArrayList<>();
    private volatile Rectangle viewRect;
    private volatile double scale;

    /** cssWidth x cssHeight: размер страницы в CSS-пикселях; scale: сколько пикселей картинки на CSS-пиксель. */
    public PhoneBrowserOsr(CefClient client, String url, CefRequestContext context, Sink sink,
                           int cssWidth, int cssHeight, double scale) {
        super(client, url, context, null, null, null);
        this.sink = sink;
        this.viewRect = new Rectangle(0, 0, cssWidth, cssHeight);
        this.scale = scale;
    }

    @Override
    public void createImmediately() {
        createBrowser(getClient(), 0, getUrl(), true, false, null, getRequestContext());
    }

    /** Пустой компонент AWT: JCEF обращается к нему при смене фокуса, null там приводит к ошибкам. */
    private final Component placeholder = new java.awt.Canvas();

    @Override
    public Component getUIComponent() {
        return placeholder;
    }

    @Override
    public CefRenderHandler getRenderHandler() {
        return this;
    }

    @Override
    protected CefBrowser_N createDevToolsBrowser(CefClient client, String url, CefRequestContext context,
                                                 CefBrowser_N parent, Point inspectAt) {
        return null;
    }

    @Override
    public CompletableFuture<BufferedImage> createScreenshot(boolean nativeResolution) {
        return CompletableFuture.failedFuture(new UnsupportedOperationException("no screenshots"));
    }

    /** Новый размер страницы (CSS-пиксели). */
    public void resize(int cssWidth, int cssHeight) {
        viewRect = new Rectangle(0, 0, cssWidth, cssHeight);
        wasResized(cssWidth, cssHeight);
    }

    public Rectangle view() {
        return viewRect;
    }

    public double scale() {
        return scale;
    }

    public void mouse(MouseEvent e) {
        sendMouseEvent(e);
    }

    public void wheel(MouseWheelEvent e) {
        sendMouseWheelEvent(e);
    }

    public void key(KeyEvent e) {
        sendKeyEvent(e);
    }

    public void repaint() {
        invalidate();
    }

    // ---------------------------------------------------------------- CefRenderHandler

    @Override
    public Rectangle getViewRect(org.cef.browser.CefBrowser browser) {
        return viewRect;
    }

    @Override
    public boolean getScreenInfo(org.cef.browser.CefBrowser browser, CefScreenInfo screenInfo) {
        try {
            Rectangle r = viewRect;
            screenInfo.Set(scale, 32, 8, false, r, r);
            return true;
        } catch (Throwable t) {
            report("getScreenInfo", t);
            return false;
        }
    }

    @Override
    public Point getScreenPoint(org.cef.browser.CefBrowser browser, Point viewPoint) {
        return new Point(viewPoint);
    }

    @Override
    public void onPopupShow(org.cef.browser.CefBrowser browser, boolean show) {
        try {
            sink.popupShow(show);
        } catch (Throwable t) {
            report("onPopupShow", t);
        }
    }

    @Override
    public void onPopupSize(org.cef.browser.CefBrowser browser, Rectangle size) {
        sink.popupSize(size);
    }

    @Override
    public void onPaint(org.cef.browser.CefBrowser browser, boolean popup, Rectangle[] dirtyRects,
                        ByteBuffer buffer, int width, int height) {
        try {
            sink.paint(popup, dirtyRects, buffer, width, height);
        } catch (Throwable t) {
            report("onPaint", t);
        }
        if (!listeners.isEmpty()) {
            CefPaintEvent e = new CefPaintEvent(browser, popup, dirtyRects, buffer, width, height);
            for (Consumer<CefPaintEvent> l : listeners) l.accept(e);
        }
    }

    @Override
    public void addOnPaintListener(Consumer<CefPaintEvent> listener) {
        listeners.add(listener);
    }

    @Override
    public void setOnPaintListener(Consumer<CefPaintEvent> listener) {
        listeners.clear();
        listeners.add(listener);
    }

    @Override
    public void removeOnPaintListener(Consumer<CefPaintEvent> listener) {
        listeners.remove(listener);
    }

    @Override
    public boolean onCursorChange(org.cef.browser.CefBrowser browser, int cursorType) {
        return true;
    }

    @Override
    public boolean startDragging(org.cef.browser.CefBrowser browser, CefDragData dragData, int mask, int x, int y) {
        return false;
    }

    @Override
    public void updateDragCursor(org.cef.browser.CefBrowser browser, int operation) {
    }
}
