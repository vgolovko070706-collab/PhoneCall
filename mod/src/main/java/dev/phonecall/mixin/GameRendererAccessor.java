package dev.phonecall.mixin;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.GlobalSettingsUniform;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(GameRenderer.class)
public interface GameRendererAccessor {
    @Invoker("extractCamera")
    void phonecall$extractCamera(DeltaTracker deltaTracker, float worldPartialTicks);

    @Accessor("globalSettingsUniform")
    GlobalSettingsUniform phonecall$globals();
}
