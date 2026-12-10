package dev.phonecall.mixin;

import dev.phonecall.client.PhoneLook;
import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MouseHandler.class)
public abstract class MouseHandlerMixin {
    /**
     * Пока при открытом меню телефона зажата правая кнопка мыши, движение мыши поворачивает голову игрока,
     * а позиция курсора в игре не меняется (курсор спрятан, после отпускания вернётся на место).
     */
    @Inject(method = "onMove", at = @At("HEAD"), cancellable = true)
    private void phonecall$lookWithRightButton(long handle, double xpos, double ypos, double xrel, double yrel,
                                               CallbackInfo ci) {
        if (PhoneLook.active()) {
            PhoneLook.onMove(xrel, yrel);
            ci.cancel();
        }
    }
}
