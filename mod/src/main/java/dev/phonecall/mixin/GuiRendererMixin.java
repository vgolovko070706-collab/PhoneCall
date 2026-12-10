package dev.phonecall.mixin;

import com.mojang.blaze3d.pipeline.RenderTarget;
import dev.phonecall.client.PhoneMirror;
import net.minecraft.client.gui.render.GuiRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/**
 * Вторая часть интерфейса («после размытия»: открытое меню) рисуется не в кадр, а в цель PhoneMirror,
 * когда меню телефона показывается на 3D-телефоне. Первая часть (панель, чат) остаётся в кадре.
 */
@Mixin(GuiRenderer.class)
public abstract class GuiRendererMixin {
    @ModifyArg(method = "draw",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/client/gui/render/GuiRenderer;executeDrawRange(Ljava/util/function/Supplier;Lcom/mojang/blaze3d/pipeline/RenderTarget;Lcom/mojang/renderpearl/api/buffers/GpuBufferSlice;II)V",
                    ordinal = 1),
            index = 1)
    private RenderTarget phonecall$phoneMenuToTexture(RenderTarget target) {
        return PhoneMirror.redirect(target);
    }
}
