package dev.phonecall.client;

import net.minecraft.client.Minecraft;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Приложение «Камера»: видоискатель (свой кадр основной или фронтальной камеры, как в видеозвонке)
 * и снимок REQ_W x REQ_H в папку галереи. Такое фото сразу подходит и для обоев.
 * Во время звонка с включённой камерой «Камера» снимает той же камерой, что идёт в звонок.
 */
final class CameraApp {
    static final int PHOTO_W = Wallpapers.REQ_W, PHOTO_H = Wallpapers.REQ_H;
    private static final DateTimeFormatter NAME = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss");
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "phonecall-photo");
        t.setDaemon(true);
        return t;
    });

    /** Камера приложения вне звонка: фронтальная или основная. */
    static boolean front = false;
    /** Ждём кадр для снимка. */
    static volatile boolean photoWanted = false;
    /** Когда нажали на спуск (для вспышки на экране). */
    static long flashAt = 0;
    private static volatile boolean saving = false;

    private CameraApp() {}

    /** Видоискатель открыт: телефон на экране «Камера». */
    static boolean active() {
        Minecraft mc = Minecraft.getInstance();
        return mc.player != null && (mc.gui.screen() instanceof PhoneScreen || PhonePin.showing()) && PhoneScreen.cameraOpen();
    }

    /** Звонок с включённой камерой: тогда камера одна на двоих. */
    static boolean callCam() {
        return CallState.active() && !CallState.ending() && CallState.camMode != CallState.CamMode.OFF;
    }

    /** Какая камера сейчас снимает (для звонка или для приложения). */
    static boolean frontNow() {
        return callCam() ? CallState.camMode == CallState.CamMode.FRONT : front;
    }

    static void flip() {
        if (callCam()) {
            CallState.camMode = CallState.camMode == CallState.CamMode.FRONT ? CallState.CamMode.BACK : CallState.CamMode.FRONT;
        } else {
            front = !front;
        }
    }

    static void shoot() {
        if (photoWanted || saving) return;
        photoWanted = true;
        flashAt = System.currentTimeMillis();
        Sounds.shutter();
        if (frontNow() && FrontCamera.available()) FrontCamera.wanted = true;
    }

    /** Снимок готов (из VideoLink): сохраняем PNG в фоне. */
    static void onPhoto(int[] rgb, int w, int h) {
        saving = true;
        WORKER.execute(() -> {
            Path file = null;
            try {
                BufferedImage bi = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
                bi.setRGB(0, 0, w, h, rgb, 0, w);
                Path dir = PhoneFiles.gallery();
                String base = "IMG_" + LocalDateTime.now().format(NAME);
                file = dir.resolve(base + ".png");
                for (int i = 2; java.nio.file.Files.exists(file); i++) file = dir.resolve(base + "_" + i + ".png");
                ImageIO.write(bi, "png", file.toFile());
            } catch (Exception e) {
                PhoneCallClient.LOGGER.warn("PhoneCall: cannot save photo", e);
                file = null;
            }
            final Path saved = file;
            Minecraft.getInstance().execute(() -> {
                saving = false;
                Gallery.refresh();
                Toast.show(saved != null ? "Фото сохранено" : "Не удалось сохранить фото");
            });
        });
    }
}
