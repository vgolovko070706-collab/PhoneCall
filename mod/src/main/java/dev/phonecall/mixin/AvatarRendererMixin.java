package dev.phonecall.mixin;

import dev.phonecall.client.PhonePose;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.entity.Avatar;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Пока в руке телефон, обычный предмет в этой руке не рисуется: рука занята. */
@Mixin(AvatarRenderer.class)
public abstract class AvatarRendererMixin {
    @Inject(method = "extractRenderState(Lnet/minecraft/world/entity/Avatar;Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;F)V",
            at = @At("TAIL"))
    private void phonecall$hidePhoneHandItem(Avatar entity, AvatarRenderState state, float partialTicks, CallbackInfo ci) {
        if (!PhonePose.holdsPhone(state.id)) return;
        if (PhonePose.phoneInRightHand(state)) state.rightHandItemState.clear();
        else state.leftHandItemState.clear();
    }
}
