package dev.phonecall.mixin;

import dev.phonecall.client.FrontCamera;
import dev.phonecall.client.PhoneMirror;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {
    /** Перед обычным кадром, если нужно, рисуем кадр фронтальной камеры (игрок его не видит). */
    @Inject(method = "render", at = @At("HEAD"))
    private void phonecall$frontCamera(CallbackInfo ci) {
        FrontCamera.beforeRender((GameRenderer) (Object) this);
    }

    /** Меню телефона на 3D-модели: перед интерфейсом отмечаем, что в этом кадре снимаем телефон. */
    @Inject(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/render/GuiRenderer;render()V"))
    private void phonecall$beforeGui(CallbackInfo ci) {
        PhoneMirror.beforeGui();
    }

    /** Между панелью с чатом и меню телефона: сохранить кадр вместо размытия фона. */
    @Inject(method = "processBlurEffect", at = @At("HEAD"), cancellable = true)
    private void phonecall$phoneInsteadOfBlur(CallbackInfo ci) {
        if (PhoneMirror.onBlur()) ci.cancel();
    }

    /** После интерфейса забираем экран плоского телефона в текстуру и возвращаем кадр на место. */
    @Inject(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/render/GuiRenderer;render()V",
            shift = At.Shift.AFTER))
    private void phonecall$afterGui(CallbackInfo ci) {
        PhoneMirror.afterGui();
    }

    /** В кадре фронтальной камеры без покачивания при ходьбе и наклона при уроне: телефон в руке держат ровно. */
    @Inject(method = "bobView", at = @At("HEAD"), cancellable = true)
    private void phonecall$noBobInSelfie(CallbackInfo ci) {
        if (FrontCamera.inFrontPass()) ci.cancel();
    }

    @Inject(method = "bobHurt", at = @At("HEAD"), cancellable = true)
    private void phonecall$noHurtTiltInSelfie(CallbackInfo ci) {
        if (FrontCamera.inFrontPass()) ci.cancel();
    }
}
