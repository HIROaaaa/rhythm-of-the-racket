package io.github.hiroaaaa.ballsports.mixin;

import io.github.hiroaaaa.ballsports.sport.billiards.client.BilliardsAimController;
import io.github.hiroaaaa.ballsports.sport.baseball.client.BattingClient;
import net.minecraft.client.Keyboard;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import org.lwjgl.glfw.GLFW;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Keyboard.class)
public class BilliardsKeyboardMixin {
	@Inject(method = "onKey", at = @At("HEAD"), cancellable = true)
	private void ballsports$consumePlacementArrow(long window, int key, int scancode, int action, int modifiers,
												 CallbackInfo ci) {
		MinecraftClient client = MinecraftClient.getInstance();
		if (window==client.getWindow().getHandle() && action!=GLFW.GLFW_RELEASE
				&& (io.github.hiroaaaa.ballsports.moleroulette.client.MoleRouletteClient.onKey(client,key,action)
				|| io.github.hiroaaaa.ballsports.core.client.TableTopDownCamera.boardKey(client,key,action))) {
			ci.cancel();
			return;
		}
		if (key == GLFW.GLFW_KEY_ESCAPE) {
			if (action == GLFW.GLFW_PRESS && window == client.getWindow().getHandle()
					&& client.currentScreen == null && BattingClient.active()) BattingClient.leaveForMenu(client);
			return;
		}
		if (action != GLFW.GLFW_RELEASE && window == client.getWindow().getHandle()
				&& (BilliardsAimController.onMissDecisionKey(client, key)
					|| BilliardsAimController.onPowerKey(client, key)
					|| BilliardsAimController.onPlacementArrow(client, key, action == GLFW.GLFW_PRESS))) {
			KeyBinding.setKeyPressed(InputUtil.fromKeyCode(key, scancode), false);
			ci.cancel();
		}
	}
}
