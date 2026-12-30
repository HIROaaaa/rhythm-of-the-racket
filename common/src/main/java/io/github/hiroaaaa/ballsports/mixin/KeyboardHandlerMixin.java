package io.github.hiroaaaa.ballsports.mixin;

import io.github.hiroaaaa.ballsports.core.client.GameHotkeyIsolator;
import net.minecraft.client.Keyboard;
import net.minecraft.client.MinecraftClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Non-exclusive keyboard entry hook isolating active Rhythm of the Racket hotkeys
 * before vanilla KeyBinding broadcast and NeoForge InputEvent.Key dispatch.
 */
@Mixin(value = Keyboard.class, priority = 900)
public class KeyboardHandlerMixin {
    @Inject(method = "onKey(JIIII)V", at = @At("HEAD"), cancellable = true)
    private void ballsports$isolateActiveHotkeys(long window, int key, int scancode, int action, int modifiers,
                                                 CallbackInfo ci) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc == null || mc.getWindow() == null || window != mc.getWindow().getHandle()) {
            return;
        }
        if (GameHotkeyIsolator.onKeyboardEvent(mc, key, scancode, action, modifiers)) {
            ci.cancel();
        }
    }
}
