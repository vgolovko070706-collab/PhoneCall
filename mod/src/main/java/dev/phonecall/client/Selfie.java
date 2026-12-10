package dev.phonecall.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.entity.LivingEntity;

/**
 * «Селфи-камера»: модель игрока лицом к зрителю, крупным планом (голова и плечи).
 * Работает для вас всегда, а для собеседника только пока он рядом (его сущность есть у вас в клиенте).
 *
 * Если на экране видны ноги или пустота вместо лица, поменяйте HEAD_OFFSET (например, на -0.6f)
 * и подберите масштаб BIG / SMALL.
 */
final class Selfie {
    static final int BIG = 88;          // масштаб для большого окна (пикселей на блок)
    static final int SMALL = 46;        // масштаб для маленького «ВЫ»
    static final float HEAD_OFFSET = 0.6f;

    private Selfie() {}

    static LivingEntity find(String nick) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return null;
        if (nick.equalsIgnoreCase(mc.player.getName().getString())) return mc.player;
        for (AbstractClientPlayer p : mc.level.players()) {
            if (p.getName().getString().equalsIgnoreCase(nick)) return p;
        }
        return null;
    }

    static boolean isNear(String nick) {
        return find(nick) != null;
    }

    /** Масштаб подбирается по ширине окна: голова и плечи крупным планом. */
    static boolean draw(GuiGraphicsExtractor g, String nick, int x1, int y1, int x2, int y2) {
        return draw(g, nick, x1, y1, x2, y2, (x2 - x1) * 13 / 10);
    }

    /** Рисует модель в прямоугольник. false, если сущности нет (игрок далеко). */
    static boolean draw(GuiGraphicsExtractor g, String nick, int x1, int y1, int x2, int y2, int scale) {
        LivingEntity e = find(nick);
        if (e == null) return false;
        float cx = (x1 + x2) / 2f;
        float cy = (y1 + y2) / 2f;
        // «курсор» перед лицом: голова смотрит в камеру, взгляд вверх-вниз повторяет реальный pitch
        float lookY = cy - e.getXRot() * 0.8f - 6f;
        InventoryScreen.extractEntityInInventoryFollowsMouse(
                g, x1, y1, x2, y2, scale, HEAD_OFFSET, cx, lookY, e);
        return true;
    }
}
