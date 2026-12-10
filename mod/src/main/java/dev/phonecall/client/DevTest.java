package dev.phonecall.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Самопроверка камеры для разработки, без мыши и клавиатуры.
 * Работает, только если в папке игры есть файл phonecall-autotest.flag (у игроков его нет):
 * ставит полдень, «звонит» несуществующему Friend1 и сразу считает звонок принятым, включает фронтальную камеру
 * и показывает свой кадр как видео собеседника, делает снимки экрана (окно в игре и телефон), потом основная камера,
 * завершает звонок и закрывает игру. Кадры камеры сохраняет VideoLink (phonecall-debug.flag).
 */
final class DevTest {
    private static int t = -1;
    private static boolean enabled = false;
    private static boolean checked = false;

    private DevTest() {}

    /**
     * Режим «звонок самому себе» для ручной проверки в одиночном мире: файл phonecall-solo.flag в папке игры.
     * Любой звонок сразу считается принятым, команды /groups не отправляются, а свой кадр показывается
     * как видео собеседника: видно, как вас увидит друг.
     */
    private static boolean solo = false;

    static boolean solo() {
        return solo;
    }

    /** Свой кадр показывать как видео собеседника (самотест или режим «звонок самому себе»). */
    static boolean loopback() {
        return (enabled && t >= 60) || (solo && CallState.active());
    }

    /** Кому «принадлежит» показанный свой кадр: первый собеседник в звонке. */
    static String loopbackPeer() {
        for (CallState.Member m : CallState.members.values()) {
            if (!m.nick.equalsIgnoreCase(Faces.self())) return m.nick;
        }
        return null;
    }

    static void tick(Minecraft mc) {
        if (!checked) {
            checked = true;
            enabled = Files.exists(flag(mc));
            solo = Files.exists(mc.gameDirectory.toPath().resolve("phonecall-solo.flag"));
            if (enabled) PhoneCallClient.LOGGER.info("PhoneCall autotest: enabled");
            if (solo) PhoneCallClient.LOGGER.info("PhoneCall: solo test mode (calls connect to yourself)");
        }
        if (solo && CallState.active() && !CallState.ending()) {
            for (CallState.Member m : CallState.members.values()) {
                if (m.st == CallState.St.RINGING) {
                    m.set(CallState.St.IN_CALL);
                    CallState.markConnected();
                }
            }
        }
        if (BrowserTest.tick(mc)) return; // самотест браузера (phonecall-browsertest.flag)
        if (!enabled || mc.player == null) return;
        t++;
        switch (t) {
            case 40 -> mc.player.connection.sendCommand("time set noon");
            case 60 -> {
                mc.gui.hud.getChat().clearMessages(false); // без служебной строки «Set time...» на снимках
                mc.player.setXRot(0.0F);
                CallState.start(Faces.self(), List.of("Friend1"), true);
                CallState.Member m = CallState.get("Friend1");
                if (m != null) m.set(CallState.St.IN_CALL);
                CallState.markConnected();
                CallState.camMode = CallState.CamMode.FRONT;
                PhoneCallClient.LOGGER.info("PhoneCall autotest: front camera on");
            }
            case 100 -> {
                // голова отдельно от камеры: смотрим в сторону и вверх, телефон остаётся перед телом
                mc.player.setYRot(mc.player.getYRot() + 35.0F);
                mc.player.setXRot(-15.0F);
            }
            case 120 -> shot(mc);                               // окно звонка во время игры
            case 130 -> mc.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_FRONT);
            case 140 -> shot(mc);                               // вид спереди: телефон в руке, задняя крышка
            case 145 -> mc.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_BACK);
            case 155 -> shot(mc);                               // вид сзади: экран телефона
            case 158 -> mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON);
            case 165 -> mc.gui.setScreen(PhoneScreen.onCall());
            case 200 -> shot(mc);                               // телефон, экран звонка
            case 220 -> {
                mc.gui.setScreen(null);
                CallState.camMode = CallState.CamMode.BACK;
                PhoneCallClient.LOGGER.info("PhoneCall autotest: back camera on");
            }
            case 320 -> shot(mc);
            case 340 -> {
                CallState.camMode = CallState.CamMode.OFF;
                CallState.end();
                mc.gui.setScreen(new PhoneScreen());               // меню телефона без звонка
            }
            case 380 -> {
                float[] center = PhoneMirror.debugCenterCheck();
                PhoneCallClient.LOGGER.info("PhoneCall autotest: menu on 3D phone ready=" + PhoneMirror.ready()
                        + (center == null ? " (no mapping)" : String.format(java.util.Locale.ROOT,
                        " quad center -> phone (%.1f, %.1f), expected (%.1f, %.1f)", center[0], center[1], center[2], center[3])));
                shot(mc);
            }
            // новые приложения: камера (фронтальная и основная, по снимку), галерея, заметки, опции, рингтоны, главная
            case 390 -> {
                CameraApp.front = true;
                mc.gui.setScreen(PhoneScreen.openOn("CAMERA"));
            }
            case 430 -> shot(mc);                               // видоискатель, селфи
            case 435 -> CameraApp.shoot();
            case 460 -> CameraApp.front = false;
            case 490 -> shot(mc);                               // видоискатель, основная камера
            case 495 -> CameraApp.shoot();
            case 520 -> mc.gui.setScreen(PhoneScreen.openOn("GALLERY"));
            case 545 -> shot(mc);
            case 548 -> mc.gui.setScreen(PhoneScreen.openOn("PHOTO"));
            case 570 -> shot(mc);
            case 575 -> {
                java.nio.file.Path note = Notes.newFile();
                Notes.save(note, "Список дел\nНайти алмазы\nПозвонить другу в 18:00");
                mc.gui.setScreen(PhoneScreen.openOn("NOTES"));
            }
            case 595 -> shot(mc);
            case 600 -> mc.gui.setScreen(PhoneScreen.openNote(Notes.all().isEmpty() ? Notes.newFile() : Notes.all().get(0).file()));
            case 620 -> shot(mc);
            case 625 -> mc.gui.setScreen(PhoneScreen.openOn("SETTINGS"));
            case 645 -> shot(mc);
            case 650 -> {
                mc.gui.setScreen(PhoneScreen.openOn("RINGTONES"));
                if (!Ringtones.list().isEmpty()) Ringtones.preview(Ringtones.list().get(0)); // свой .ogg, если положен
            }
            case 670 -> {
                PhoneCallClient.LOGGER.info("PhoneCall autotest: ringtones " + Ringtones.list().size()
                        + ", playing=" + (!Ringtones.list().isEmpty() && Ringtones.playing(Ringtones.list().get(0))));
                shot(mc);
            }
            case 672 -> {
                Ringtones.stop();
                mc.gui.setScreen(PhoneScreen.openOn("WALLPAPERS"));
            }
            case 690 -> shot(mc);
            case 692 -> {
                for (java.nio.file.Path f : PhoneFiles.list(PhoneFiles.wallpapers(), ".png", ".jpg")) {
                    if (Wallpapers.check(f) == null) {
                        Settings.wallpaperFile = PhoneFiles.relative(f);
                        break;
                    }
                }
                PhoneCallClient.LOGGER.info("PhoneCall autotest: custom wallpaper '" + Settings.wallpaperFile + "'");
            }
            case 695 -> mc.gui.setScreen(PhoneScreen.openOn("HOME"));
            case 715 -> shot(mc);                               // главная со своими обоями
            case 718 -> Settings.wallpaperFile = "";
            case 730 -> {
                mc.gui.setScreen(null);
                enabled = false;
                try {
                    Files.deleteIfExists(flag(mc));
                } catch (Exception ignored) {
                }
                PhoneCallClient.LOGGER.info("PhoneCall autotest: done");
                mc.stop(); // тестовая игра закрывается сама
            }
            default -> { }
        }
    }

    private static Path flag(Minecraft mc) {
        return mc.gameDirectory.toPath().resolve("phonecall-autotest.flag");
    }

    private static void shot(Minecraft mc) {
        Screenshot.grab(mc.gameDirectory, mc.gameRenderer.mainRenderTarget(),
                msg -> PhoneCallClient.LOGGER.info("PhoneCall autotest: " + msg.getString()));
    }
}
