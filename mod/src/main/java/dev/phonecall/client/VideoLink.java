package dev.phonecall.client;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.textures.AddressMode;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTexture;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageOutputStream;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Видео в звонке.
 *
 * Отправка: сразу после того, как игра нарисовала мир (без руки, прицела и интерфейса), середина кадра
 * в пропорциях экрана телефона копируется с видеокарты, ужимается до ширины из настроек плагина
 * (обычно 160 x 308), кодируется в JPEG
 * и уходит плагину PhoneCallVideo, а тот пересылает его тем, кто в звонке взял трубку.
 *
 * Приём: JPEG декодируется в фоне и загружается в текстуру, которая рисуется одним вызовом с плавным масштабированием.
 */
final class VideoLink {
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "phonecall-video");
        t.setDaemon(true);
        return t;
    });

    /** Текстура кадра с плавным (LINEAR) масштабированием. */
    private static final class VideoTexture extends DynamicTexture {
        final int w, h;
        long at;
        /** Последний кадр в памяти (0xRRGGBB): из него рисуется экран 3D-телефона. */
        volatile int[] rgb;

        VideoTexture(String label, int w, int h) {
            super(() -> label, w, h, true);
            this.w = w;
            this.h = h;
            this.sampler = RenderSystem.getSamplerCache().getSampler(
                    AddressMode.CLAMP_TO_EDGE, AddressMode.CLAMP_TO_EDGE, FilterMode.LINEAR, FilterMode.LINEAR, false);
        }

        void put(int[] argb) {
            NativeImage img = getPixels();
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) img.setPixel(x, y, 0xFF000000 | argb[y * w + x]);
            }
            upload();
            rgb = argb;
            at = System.currentTimeMillis();
        }
    }

    private static final Map<String, VideoTexture> REMOTE = new HashMap<>();
    private static final Map<String, Identifier> REMOTE_IDS = new HashMap<>();
    private static VideoTexture localTex = null;
    private static final Identifier LOCAL_ID = Identifier.fromNamespaceAndPath(PhoneCallClient.MOD_ID, "video/self");

    // захват
    private static volatile boolean wantCapture = false;
    private static volatile boolean capturing = false;
    private static GpuBuffer buffer = null;
    private static long bufferSize = 0;
    private static long lastCapture = 0;
    private static int[] lastSent = null;
    private static long lastSentAt = 0;
    private static boolean sentStop = true;
    private static boolean camAnnounced = false;
    private static boolean warned = false;

    static {
        ImageIO.setUseCache(false);
    }

    private VideoLink() {}

    static int res() {
        return CallSync.videoRes;
    }

    // ---------------------------------------------------------------- отправка

    static void reset() {
        Minecraft mc = Minecraft.getInstance();
        for (Identifier id : REMOTE_IDS.values()) mc.getTextureManager().release(id);
        REMOTE.clear();
        REMOTE_IDS.clear();
        if (localTex != null) {
            mc.getTextureManager().release(LOCAL_ID);
            localTex = null;
        }
        lastSent = null;
        wantCapture = false;
        sentStop = true;
        camAnnounced = false;
    }

    /** Каждый тик: решаем, нужен ли новый кадр (для звонка или для видоискателя «Камеры»). */
    static void tick() {
        boolean call = CameraApp.callCam();
        boolean finder = CameraApp.active();
        if (!call) {
            if (!sentStop) {
                sendVideo(new byte[]{Wire.V_STOP});
                sentStop = true;
            }
            if (camAnnounced) {
                CallSync.cam(false);
                camAnnounced = false;
            }
            if (!CallState.active()) dropRemote();
            if (!finder) {
                if (localTex != null) localTex.at = 0;
                wantCapture = false;
                FrontCamera.wanted = false;
                return;
            }
        } else {
            if (!camAnnounced) {
                CallSync.cam(true);
                camAnnounced = true;
            }
            sentStop = false;
        }
        long interval = call ? 1000L / Math.max(1, CallSync.videoFps) : 1000L / FINDER_FPS;
        if (!capturing && System.currentTimeMillis() - lastCapture >= interval) {
            if (CameraApp.frontNow() && FrontCamera.available()) {
                FrontCamera.wanted = true;
            } else {
                wantCapture = true;
            }
        }
    }

    /** Видоискатель «Камеры» вне звонка: кадров в секунду и ширина кадра (подробнее, чем видео звонка). */
    private static final int FINDER_FPS = 12, FINDER_W = 224;

    private static void dropRemote() {
        if (REMOTE.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        for (Identifier id : REMOTE_IDS.values()) mc.getTextureManager().release(id);
        REMOTE.clear();
        REMOTE_IDS.clear();
    }

    /**
     * Вызывается из LevelRenderEvents.END_MAIN: мир нарисован, руки и интерфейса ещё нет.
     * В проходе фронтальной камеры снимаем её кадр, иначе (основная камера) обычный кадр игрока.
     */
    static void onWorldRendered() {
        boolean front = FrontCamera.inPass;
        boolean backMode = !CameraApp.frontNow() || !FrontCamera.available();
        if (!front) {
            if (!backMode || (!wantCapture && !CameraApp.photoWanted)) return;
            wantCapture = false;
        }
        if (capturing) return;
        final boolean photo = CameraApp.photoWanted;
        if (photo) CameraApp.photoWanted = false; // один снимок на одно нажатие
        final boolean call = CameraApp.callCam();
        try {
            Minecraft mc = Minecraft.getInstance();
            RenderTarget target = mc.gameRenderer.mainRenderTarget();
            GpuTexture tex = target.getColorTexture();
            if (tex == null) return;
            int w = target.width, h = target.height;
            // вертикальный кадр из центра с пропорциями экрана телефона (14:27), чтобы видео заполняло экран
            // собеседника целиком, без обрезки и лишнего растяжения
            float part = front ? 0.98f : (call && !photo ? Settings.crop() : 1.0f);
            int srcH = Math.max(32, Math.min(h, (int) (h * part)));
            int srcW = Math.min(w, srcH * FRAME_W / FRAME_H);
            int x0 = (w - srcW) / 2, y0 = (h - srcH) / 2;
            int block = tex.getFormat().blockSize();
            long need = (long) srcW * srcH * block;
            if (buffer == null || bufferSize != need) {
                if (buffer != null) buffer.close();
                buffer = RenderSystem.getDevice().createBuffer(() -> "PhoneCall video", GpuBuffer.USAGE_MAP_READ | GpuBuffer.USAGE_COPY_DST, need);
                bufferSize = need;
            }
            final GpuBuffer buf = buffer;
            // ширина кадра задаётся сервером (config.yml, resolution), высота по пропорциям экрана;
            // снимок «Камеры» сразу в размере обоев, видоискатель вне звонка подробнее видео
            final int outW = photo ? CameraApp.PHOTO_W : (call ? res() : FINDER_W) & ~1;
            final int outH = photo ? CameraApp.PHOTO_H : (outW * FRAME_H / FRAME_W) & ~1;
            capturing = true;
            lastCapture = System.currentTimeMillis();
            RenderSystem.getDevice().createCommandEncoder().copyTextureToBuffer(tex, buf, 0L, () -> {
                try (GpuBufferSlice.MappedView read = buf.map(true, false)) {
                    if (photo) {
                        // большой снимок обрабатываем в фоне, чтобы игра не подвисала: копируем пиксели
                        ByteBuffer src = read.data();
                        byte[] copy = new byte[src.remaining()];
                        src.duplicate().get(copy);
                        java.nio.ByteOrder order = src.order();
                        WORKER.execute(() -> {
                            int[] rgb = PhoneLens.process(ByteBuffer.wrap(copy).order(order), srcW, srcH, block, outW, outH, front);
                            CameraApp.onPhoto(rgb, outW, outH);
                        });
                    } else {
                        int[] rgb = PhoneLens.process(read.data(), srcW, srcH, block, outW, outH, front);
                        afterCapture(rgb, outW, outH, front);
                    }
                } catch (RuntimeException e) {
                    warnOnce("capture", e);
                } finally {
                    capturing = false;
                }
            }, 0, x0, y0, srcW, srcH);
        } catch (RuntimeException e) {
            capturing = false;
            warnOnce("capture", e);
        }
    }

    private static boolean localMirrored = false;

    private static void afterCapture(int[] rgb, int w, int h, boolean front) {
        // своё превью (фронтальная камера показывается зеркально, как на телефоне)
        Minecraft mc = Minecraft.getInstance();
        if (localTex == null || localTex.w != w || localTex.h != h) {
            if (localTex != null) mc.getTextureManager().release(LOCAL_ID);
            localTex = new VideoTexture("phonecall self", w, h);
            mc.getTextureManager().register(LOCAL_ID, localTex);
        }
        localTex.put(rgb);
        localMirrored = front;
        debugDump(rgb, w, h, front);
        if (DevTest.loopback()) { // самотест: свой кадр как видео собеседника
            String peer = DevTest.loopbackPeer();
            if (peer != null) showRemote(peer.toLowerCase(Locale.ROOT), rgb, w, h);
        }

        // собеседнику только во время звонка с включённой камерой (видоискатель «Камеры» никуда не уходит)
        if (!CallSync.videoAvailable() || !CameraApp.callCam()) return;
        // одинаковые кадры не шлём, но раз в секунду всё равно (чтобы у собеседника картинка не «протухла»)
        long now = System.currentTimeMillis();
        if (lastSent != null && now - lastSentAt < 1000 && similar(lastSent, rgb)) return;
        lastSent = rgb;
        lastSentAt = now;
        WORKER.execute(() -> {
            byte[] jpeg = null;
            for (float q : new float[]{0.86f, 0.74f, 0.6f, 0.45f}) {
                jpeg = encode(rgb, w, h, q);
                if (jpeg == null || jpeg.length <= MAX_FRAME_BYTES) break;
            }
            if (jpeg == null || jpeg.length > MAX_FRAME_BYTES) return;
            byte[] pkt = new byte[jpeg.length + 1];
            pkt[0] = Wire.V_FRAME;
            System.arraycopy(jpeg, 0, pkt, 1, jpeg.length);
            Minecraft.getInstance().execute(() -> sendVideo(pkt));
        });
    }

    private static long lastDump = 0;

    /** Для отладки: если в папке игры есть файл phonecall-debug.flag, раз в 2 с сохраняем кадр в phonecall-frame-*.png. */
    private static long debugCheckedAt = 0;
    private static boolean debugOn = false;
    private static long debugLogAt = 0;

    /** Отладка включена файлом phonecall-debug.flag в папке игры; для лога камеры не чаще раза в 2 с. */
    static boolean debugEnabled() {
        long now = System.currentTimeMillis();
        if (now - debugCheckedAt > 5000) {
            debugCheckedAt = now;
            debugOn = java.nio.file.Files.exists(Minecraft.getInstance().gameDirectory.toPath().resolve("phonecall-debug.flag"));
        }
        if (!debugOn || now - debugLogAt < 2000) return false;
        debugLogAt = now;
        return true;
    }

    private static void debugDump(int[] rgb, int w, int h, boolean front) {
        long now = System.currentTimeMillis();
        if (now - lastDump < 2000) return;
        lastDump = now;
        java.nio.file.Path dir = Minecraft.getInstance().gameDirectory.toPath();
        if (!java.nio.file.Files.exists(dir.resolve("phonecall-debug.flag"))) return;
        WORKER.execute(() -> {
            try {
                BufferedImage bi = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
                bi.setRGB(0, 0, w, h, rgb, 0, w);
                ImageIO.write(bi, "png", dir.resolve("phonecall-frame-" + (front ? "front" : "back") + ".png").toFile());
            } catch (Exception e) {
                warnOnce("debug", e);
            }
        });
    }

    /** Пропорции кадра видео: как экран телефона (140 x 270 в меню, 252 x 486 на 3D-телефоне). */
    static final int FRAME_W = 14, FRAME_H = 27;

    /** Пакет от клиента к серверу в Minecraft не больше 32 КБ, оставляем запас. */
    static final int MAX_FRAME_BYTES = 30_000;

    private static boolean similar(int[] a, int[] b) {
        if (a.length != b.length) return false;
        long diff = 0;
        for (int i = 0; i < a.length; i += 3) {
            int x = a[i], y = b[i];
            diff += Math.abs(((x >> 16) & 0xFF) - ((y >> 16) & 0xFF)) + Math.abs(((x >> 8) & 0xFF) - ((y >> 8) & 0xFF))
                    + Math.abs((x & 0xFF) - (y & 0xFF));
        }
        return diff / (a.length / 3 + 1) < 3;
    }

    private static byte[] encode(int[] rgb, int w, int h, float quality) {
        try {
            BufferedImage bi = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
            bi.setRGB(0, 0, w, h, rgb, 0, w);
            ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
            ImageWriteParam prm = writer.getDefaultWriteParam();
            prm.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            prm.setCompressionQuality(quality);
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            try (ImageOutputStream ios = ImageIO.createImageOutputStream(bos)) {
                writer.setOutput(ios);
                writer.write(null, new IIOImage(bi, null, null), prm);
            } finally {
                writer.dispose();
            }
            return bos.toByteArray();
        } catch (Exception e) {
            warnOnce("encode", e);
            return null;
        }
    }

    private static void sendVideo(byte[] data) {
        try {
            if (Minecraft.getInstance().getConnection() == null || !ClientPlayNetworking.canSend(VideoPacket.TYPE)) return;
            ClientPlayNetworking.send(new VideoPacket(data));
        } catch (RuntimeException e) {
            warnOnce("send", e);
        }
    }

    private static void warnOnce(String where, Exception e) {
        if (!warned) {
            warned = true;
            PhoneCallClient.LOGGER.warn("PhoneCall video: " + where + " failed (further errors are hidden)", e);
        }
    }

    // ---------------------------------------------------------------- приём

    /** Пакет от плагина. Вызывается в основном потоке, декодирование уходит в фон. */
    static void onPacket(byte[] d) {
        if (d.length < 3) return;
        int type = d[0];
        int len = d[1] & 0xFF;
        if (len < 1 || 2 + len > d.length) return;
        String name = new String(d, 2, len, StandardCharsets.UTF_8);
        String key = name.toLowerCase(Locale.ROOT);
        if (type == Wire.V_STOP) {
            VideoTexture t = REMOTE.get(key);
            if (t != null) t.at = 0;
            return;
        }
        if (type != Wire.V_FRAME || !CallState.has(name)) return; // видео только от участников нашего звонка
        byte[] jpeg = Arrays.copyOfRange(d, 2 + len, d.length);
        WORKER.execute(() -> {
            try {
                BufferedImage bi = ImageIO.read(new ByteArrayInputStream(jpeg));
                if (bi == null) return;
                int w = bi.getWidth(), h = bi.getHeight();
                if (w < 8 || h < 8 || w > 640 || h > 640) return;
                int[] rgb = bi.getRGB(0, 0, w, h, null, 0, w);
                Minecraft.getInstance().execute(() -> showRemote(key, rgb, w, h));
            } catch (Exception e) {
                warnOnce("decode", e);
            }
        });
    }

    private static void showRemote(String key, int[] rgb, int w, int h) {
        if (!CallState.has(key)) return;
        Minecraft mc = Minecraft.getInstance();
        VideoTexture t = REMOTE.get(key);
        if (t == null || t.w != w || t.h != h) {
            Identifier id = REMOTE_IDS.computeIfAbsent(key,
                    k -> Identifier.fromNamespaceAndPath(PhoneCallClient.MOD_ID, "video/" + Integer.toHexString(k.hashCode())));
            if (t != null) mc.getTextureManager().release(id);
            t = new VideoTexture("phonecall " + key, w, h);
            mc.getTextureManager().register(id, t);
            REMOTE.put(key, t);
        }
        t.put(rgb);
    }

    // ---------------------------------------------------------------- рисование

    /** Кадр для экрана 3D-телефона: пиксели 0xRRGGBB, размер и надо ли отражать (своё селфи). */
    record Frame(int[] rgb, int w, int h, boolean mirrored) {}

    /** Свежий кадр собеседника или null. */
    static Frame remoteFrame(String nick) {
        VideoTexture t = REMOTE.get(nick.toLowerCase(Locale.ROOT));
        if (t == null || t.rgb == null || System.currentTimeMillis() - t.at > 2500) return null;
        return new Frame(t.rgb, t.w, t.h, false);
    }

    /** Свежий свой кадр или null. */
    static Frame localFrame() {
        VideoTexture t = localTex;
        if (t == null || t.rgb == null || System.currentTimeMillis() - t.at > 2500) return null;
        return new Frame(t.rgb, t.w, t.h, localMirrored);
    }

    static boolean hasRemote(String nick) {
        VideoTexture t = REMOTE.get(nick.toLowerCase(Locale.ROOT));
        return t != null && System.currentTimeMillis() - t.at < 2500;
    }

    static boolean drawRemote(GuiGraphicsExtractor g, String nick, int x1, int y1, int x2, int y2) {
        return drawRemote(g, nick, x1, y1, x2, y2, 0);
    }

    /** radius: скругление углов кадра в единицах интерфейса (0 — прямые углы). */
    static boolean drawRemote(GuiGraphicsExtractor g, String nick, int x1, int y1, int x2, int y2, int radius) {
        String key = nick.toLowerCase(Locale.ROOT);
        VideoTexture t = REMOTE.get(key);
        if (t == null || System.currentTimeMillis() - t.at > 2500) return false;
        cover(g, REMOTE_IDS.get(key), t.w, t.h, x1, y1, x2, y2, false, radius);
        return true;
    }

    static boolean drawLocal(GuiGraphicsExtractor g, int x1, int y1, int x2, int y2) {
        return drawLocal(g, x1, y1, x2, y2, 0);
    }

    static boolean drawLocal(GuiGraphicsExtractor g, int x1, int y1, int x2, int y2, int radius) {
        VideoTexture t = localTex;
        if (t == null || System.currentTimeMillis() - t.at > 2500) return false;
        cover(g, LOCAL_ID, t.w, t.h, x1, y1, x2, y2, localMirrored, radius);
        return true;
    }

    private static void cover(GuiGraphicsExtractor g, Identifier id, int tw, int th, int x1, int y1, int x2, int y2,
                              boolean mirror, int radius) {
        Tex.cover(g, id, tw, th, x1, y1, x2, y2, mirror, radius);
    }
}
