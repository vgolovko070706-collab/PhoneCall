package dev.phonecall.client;

/**
 * Где 3D-телефон стоит в руке от первого лица (для FirstPersonPhoneMixin).
 * Координаты в блоках относительно глаз после сдвига руки, как у карты: X наружу (вправо для правой руки, влево для левой),
 * Y вверх, Z вперёд со знаком минус. Углы в градусах.
 */
public final class PhoneView {
    /**
     * Где телефон: одинаково во время звонка и с открытым меню (K), чтобы телефон не менял размер.
     * Поднят, близко и почти не наклонён: удобно нажимать, картинка на экране ровная и чёткая.
     */
    public static final float X = 0.16F, Y = 0.10F, Z = -0.46F;
    /** Сдвиг руки, чтобы кулак держал нижний край телефона. */
    public static final float ARM_DX = -0.15F, ARM_DY = -0.06F;
    /** Наклон верхом от себя, поворот экраном к центру, крен. */
    public static final float TILT_X = -4.0F, TURN_Y = -7.0F, ROLL_Z = 0.0F;

    private PhoneView() {}

    public static float x() {
        return X;
    }

    public static float y() {
        return Y;
    }

    public static float z() {
        return Z;
    }

    public static float turnY() {
        return TURN_Y;
    }

    public static float tiltX() {
        return TILT_X;
    }

    public static float rollZ() {
        return ROLL_Z;
    }

    /** С какой стороны экрана телефон: как в настройке «Телефон: слева/справа» (по умолчанию слева, левой рукой). */
    public static boolean onLeft() {
        return Settings.left;
    }

    /** Виден ли сейчас 3D-телефон: идёт звонок или открыто меню (вид от первого лица, настройка «в руке»). */
    public static boolean shown() {
        return PhoneDisplay.shown() || PhoneMirror.ready();
    }
}
