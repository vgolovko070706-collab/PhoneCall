package dev.phonecall.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Самотест браузера для разработки: файл phonecall-browsertest.flag в папке игры (у игроков его нет).
 * Открывает «Браузер», при необходимости скачивает Chromium, открывает Википедию, нажимает по странице (меню «Войти»),
 * крутит колесо, прокручивает скриптом, печатает запрос в Google с клавиатуры и жмёт Enter, делает снимки и закрывает игру.
 */
final class BrowserTest {
    private static boolean checked = false, enabled = false;
    private static int t = 0;
    private static int readyAt = -1;

    private BrowserTest() {}

    /** true, если самотест браузера идёт (тогда обычный самотест не запускается). */
    static boolean tick(Minecraft mc) {
        if (!checked) {
            checked = true;
            enabled = Files.exists(flag(mc));
            if (enabled) PhoneCallClient.LOGGER.info("PhoneCall browser test: enabled");
        }
        if (!enabled || mc.player == null) return enabled;
        t++;
        if (t == 40) {
            mc.gui.hud.getChat().clearMessages(false);
            mc.player.setXRot(0.0F);
            mc.gui.setScreen(PhoneScreen.openOn("BROWSER"));
            if (WebBrowser.state() == WebBrowser.State.IDLE) WebBrowser.start();
        }
        if (t > 40 && readyAt < 0) {
            if (t % 100 == 0) {
                PhoneCallClient.LOGGER.info("PhoneCall browser test: " + WebBrowser.state() + " " + WebBrowser.status());
            }
            if (WebBrowser.state() == WebBrowser.State.FAILED || t > 40 + 20 * 600) {
                PhoneCallClient.LOGGER.info("PhoneCall browser test: failed: " + WebBrowser.status());
                finish(mc);
                return true;
            }
            if (WebBrowser.ready()) {
                readyAt = t;
                PhoneCallClient.LOGGER.info("PhoneCall browser test: ready after " + (t - 40) / 20 + " s");
                WebBrowser.navigate("https://ru.wikipedia.org/wiki/Minecraft");
            }
            return true;
        }
        if (readyAt < 0) return true;
        int r = t - readyAt;
        switch (r) {
            case 240 -> {
                log();
                shot(mc);                                   // 1: Википедия загружена
            }
            case 242 -> {
                mark("click search icon");
                WebBrowser.mouseMove(318, 26);
                WebBrowser.mouseButton(318, 26, 1, true, 1, 0);
                WebBrowser.mouseButton(318, 26, 1, false, 1, 0);
                mark("click done");
            }
            case 280 -> {
                log();
                shot(mc);                                   // 2: после нажатия на лупу
            }
            case 282 -> WebBrowser.navigate("https://ru.wikipedia.org/wiki/Minecraft");
            case 360 -> {
                mark("wheel");
                WebBrowser.mouseMove(180, 300);
                for (int i = 0; i < 5; i++) WebBrowser.wheel(180, 300, -1);
                mark("wheel done");
            }
            case 390 -> {
                log();
                shot(mc);                                   // 3: после колеса
            }
            case 392 -> {
                mark("js scroll");
                WebBrowser.executeJs("window.scrollBy(0, 600);");
            }
            case 420 -> {
                log();
                shot(mc);                                   // 4: после прокрутки скриптом
            }
            case 422 -> WebBrowser.home();
            case 500 -> WebBrowser.executeJs("var q=document.querySelector('textarea[name=q],input[name=q]');if(q)q.focus();");
            case 506 -> {
                mark("text input on=" + textInputOn(mc) + " pageEditing=" + WebBrowser.pageEditing());
                shot(mc);                                   // экранная клавиатура после нажатия в поле
            }
            case 510 -> {
                for (int cp : "minecraft телефон".codePoints().toArray()) {
                    WebBrowser.charTyped(new net.minecraft.client.input.CharacterEvent(cp));
                }
            }
            case 520 -> {
                mark("enter");
                var enter = new net.minecraft.client.input.KeyEvent(com.mojang.blaze3d.platform.InputConstants.KEY_RETURN, 0, 0);
                WebBrowser.key(enter, true);
                WebBrowser.key(enter, false);
                mark("enter done");
            }
            case 620 -> {
                log();
                shot(mc);                                   // 5: после Enter
            }
            case 622 -> WebBrowser.executeJs("var v=document.createElement('video');document.title='codecs'"
                    + "+' h264='+v.canPlayType('video/mp4; codecs=\\\"avc1.42E01E\\\"')"
                    + "+' aac='+v.canPlayType('audio/mp4; codecs=\\\"mp4a.40.2\\\"')"
                    + "+' mp3='+v.canPlayType('audio/mpeg')"
                    + "+' vp9='+v.canPlayType('video/webm; codecs=\\\"vp9\\\"')"
                    + "+' av1='+v.canPlayType('video/mp4; codecs=\\\"av01.0.05M.08\\\"')"
                    + "+' mse_h264='+(window.MediaSource&&MediaSource.isTypeSupported('video/mp4; codecs=\\\"avc1.42E01E\\\"'));");
            case 640 -> PhoneCallClient.LOGGER.info("PhoneCall browser test: " + WebBrowser.title());
            // горизонтальный телефон и закрепление
            case 645 -> PhoneScreen.setLandscape(true);
            case 680 -> {
                mark("landscape in menu");
                shot(mc);                                   // 6: горизонтально, меню открыто
            }
            case 685 -> PhonePin.toggle();                  // закрепить: меню закрывается, телефон остаётся
            case 720 -> {
                mark("pinned landscape, screen=" + mc.gui.screen());
                shot(mc);                                   // 7: закреплён горизонтально, игра
            }
            case 725 -> PhoneScreen.setLandscape(false);
            case 760 -> {
                mark("pinned portrait");
                shot(mc);                                   // 8: закреплён вертикально
            }
            case 765 -> {
                PhonePin.toggle();                          // убрать
                mc.gui.setScreen(PhoneScreen.openOn("HOME"));
            }
            case 795 -> shot(mc);                           // 9: главная с булавкой
            case 800 -> mc.gui.setScreen(PhoneScreen.openOn("PHONE_POS"));
            case 815 -> shot(mc);                           // 10: страница «Положение телефона»
            case 818 -> {
                Settings.phoneDx = 8;
                Settings.phoneDy = 3;
                Settings.phoneDist = -4;
            }
            case 835 -> shot(mc);                           // 11: телефон правее, выше и крупнее
            case 840 -> {
                Settings.phoneDx = 0;
                Settings.phoneDy = 0;
                Settings.phoneDist = 0;
                Settings.save();
            }
            // YouTube Shorts: колесо и свайп мышью (режим сенсорного экрана), громкость сайтов
            case 845 -> {
                mc.gui.setScreen(PhoneScreen.openOn("BROWSER"));
                WebBrowser.navigate("https://m.youtube.com/shorts");
            }
            case 1045 -> {
                log();
                mark("shorts wheel");
                shot(mc);                                   // 12: Shorts открыт
                WebBrowser.mouseMove(180, 300);
                WebBrowser.wheel(180, 300, -1);
            }
            case 1105 -> {
                log();                                      // адрес должен смениться на другое видео
                shot(mc);                                   // 13: после колеса
                mark("shorts drag");
                WebBrowser.mouseMove(180, 520);
                WebBrowser.mouseButton(180, 520, 1, true, 1, 0);
            }
            case 1106, 1107, 1108, 1109, 1110, 1111 -> WebBrowser.mouseMove(180, 520 - (r - 1105) * 60);
            case 1112 -> WebBrowser.mouseButton(180, 160, 1, false, 1, 0);
            case 1170 -> {
                log();                                      // и ещё раз другое видео
                shot(mc);                                   // 14: после свайпа мышью
                mark("shorts wheel up");
                WebBrowser.wheel(180, 300, 1);              // назад к предыдущему
            }
            case 1230 -> {
                log();
                Settings.browserVolume = 50;
            }
            case 1236 -> WebBrowser.executeJs("var e=document.querySelector('video');"
                    + "document.title='vol f='+(window.__pcVol?window.__pcVol.f:'none')"
                    + "+' touch='+navigator.maxTouchPoints+' '+('ontouchstart' in window)"
                    + "+' videos='+document.querySelectorAll('video').length"
                    + "+' site='+(e?e.volume:'-')+' real='+(e&&window.__pcVol?window.__pcVol.r(e):'-');");
            case 1240 -> {
                mark("volume check: " + WebBrowser.title());
                Settings.browserVolume = 100;
                mc.gui.setScreen(PhoneScreen.openOn("VOLUME"));
            }
            case 1260 -> shot(mc);                          // 15: страница «Громкость»
            case 1265 -> finish(mc);
            default -> { }
        }
        return true;
    }

    /** Включён ли в игре ввод текста (SDL), без него буквы с клавиатуры не приходят. */
    private static boolean textInputOn(Minecraft mc) {
        try {
            var f = mc.textInputManager().getClass().getDeclaredField("textInputEnabled");
            f.setAccessible(true);
            return f.getBoolean(mc.textInputManager());
        } catch (Exception e) {
            return false;
        }
    }

    private static void mark(String what) {
        PhoneCallClient.LOGGER.info("PhoneCall browser test: MARK " + what);
    }

    private static void log() {
        PhoneCallClient.LOGGER.info("PhoneCall browser test: url=" + WebBrowser.url() + " title=" + WebBrowser.title()
                + " loading=" + WebBrowser.loading());
    }

    private static void finish(Minecraft mc) {
        enabled = false;
        mc.gui.setScreen(null);
        try {
            Files.deleteIfExists(flag(mc));
        } catch (Exception ignored) {
        }
        PhoneCallClient.LOGGER.info("PhoneCall browser test: done");
        mc.stop();
    }

    private static Path flag(Minecraft mc) {
        return mc.gameDirectory.toPath().resolve("phonecall-browsertest.flag");
    }

    private static void shot(Minecraft mc) {
        Screenshot.grab(mc.gameDirectory, mc.gameRenderer.mainRenderTarget(),
                msg -> PhoneCallClient.LOGGER.info("PhoneCall browser test: " + msg.getString()));
    }
}
