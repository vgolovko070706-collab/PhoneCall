package dev.phonecall.client;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.KeyEvent;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;

/**
 * «Закрепить телефон» (клавиша J или булавка на экране телефона): 3D-телефон остаётся в руке с открытым приложением
 * (видео в браузере, камера, заметки), а игрок играет как обычно — мышь и все клавиши работают. K открывает телефон
 * для нажатий, Esc возвращает к закреплённому виду, J убирает телефон.
 *
 * Пока телефон закреплён и никакой экран не открыт, экран телефона (PhoneScreen) рисуется последним элементом HUD
 * в цель PhoneMirror, ровно как при открытом меню.
 *
 * Здесь же ходьба с открытым меню телефона: клавиши движения берутся прямо с клавиатуры каждый тик,
 * кроме случаев, когда игрок печатает (заметка, адресная строка, поле ввода на сайте).
 */
final class PhonePin {
    private static boolean pinned = false;
    private static PhoneScreen screen;
    private static boolean walking = false;

    private PhonePin() {}

    static boolean pinned() {
        return pinned;
    }

    static void toggle() {
        Minecraft mc = Minecraft.getInstance();
        pinned = !pinned;
        if (pinned) {
            if (!Settings.hud || !Settings.hud3d) {
                Toast.show("Включите в опциях «Звонок в игре: в руке»");
            } else {
                Toast.show("Телефон закреплён: K нажимать, J убрать");
            }
            if (mc.gui.screen() instanceof PhoneScreen) mc.gui.setScreen(null);
        } else {
            Toast.show("Телефон убран");
            screen = null;
        }
        Sounds.click();
    }

    /** Телефон закреплён и сейчас на экране только игра (меню телефона и другие окна закрыты). */
    static boolean showing() {
        Minecraft mc = Minecraft.getInstance();
        return pinned && mc.player != null && mc.gui.screen() == null && !mc.gui.hud.isHidden();
    }

    /** Последний элемент HUD: рисуем экран телефона (он сам уходит в цель PhoneMirror). */
    static void renderHud(GuiGraphicsExtractor g, DeltaTracker delta) {
        if (!showing() || !PhoneMirror.active()) return;
        int w = g.guiWidth(), h = g.guiHeight();
        if (screen == null) {
            screen = new PhoneScreen();
            screen.init(w, h);
        } else if (screen.width != w || screen.height != h) {
            screen.init(w, h);
        }
        screen.extractRenderStateWithTooltipAndSubtitles(g, -10000, -10000, delta.getGameTimeDeltaPartialTick(false));
    }

    // ---------------------------------------------------------------- ходьба с открытым меню

    private static KeyMapping[] movement(Minecraft mc) {
        var o = mc.options;
        return new KeyMapping[]{o.keyUp, o.keyDown, o.keyLeft, o.keyRight, o.keyJump, o.keyShift, o.keySprint};
    }

    /** Это клавиша движения (её не отдаём странице и полям: ей ходят). */
    static boolean isMovementKey(KeyEvent e) {
        for (KeyMapping k : movement(Minecraft.getInstance())) {
            if (k.matches(e)) return true;
        }
        return false;
    }

    /** В начале тика клиента: пока открыто меню телефона и игрок не печатает, клавиши движения работают. */
    static void tickWalk(Minecraft mc) {
        boolean walk = mc.player != null && mc.gui.screen() instanceof PhoneScreen ps && ps.canWalk();
        if (walk) {
            for (KeyMapping k : movement(mc)) {
                InputConstants.Key key = KeyMappingHelper.getBoundKeyOf(k);
                boolean down = key.getType() == InputConstants.Type.KEYBOARD && key.getValue() >= 0
                        && InputConstants.isKeyDown(key.getValue());
                k.setDown(down);
            }
            walking = true;
        } else if (walking) {
            for (KeyMapping k : movement(mc)) k.setDown(false);
            walking = false;
        }
    }
}
