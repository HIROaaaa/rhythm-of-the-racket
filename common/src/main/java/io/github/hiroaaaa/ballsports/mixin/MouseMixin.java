package io.github.hiroaaaa.ballsports.mixin;
import io.github.hiroaaaa.ballsports.sport.volleyball.client.VolleyClient;

import io.github.hiroaaaa.ballsports.sport.baseball.client.BattingClient;
import io.github.hiroaaaa.ballsports.core.client.BallSportsClientState;
import io.github.hiroaaaa.ballsports.core.client.TableTopDownCamera;
import io.github.hiroaaaa.ballsports.core.registry.ModItems;
import io.github.hiroaaaa.ballsports.sport.billiards.client.BilliardsAimController;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.Mouse;
import net.minecraft.client.util.InputUtil;
import org.lwjgl.glfw.GLFW;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 拦截鼠标滚轮与台球精细微调：手持球拍时调节拍面；台球架杆态下微调瞄准偏航与滚轮调力。
 */
@Mixin(Mouse.class)
public class MouseMixin {

	@Shadow
	private double cursorDeltaX;

	@Shadow
	private double cursorDeltaY;

	@Shadow
	private boolean cursorLocked;

    @Inject(method = "onMouseButton", at = @At("HEAD"), cancellable = true)
    private void ballsports$tableButton(long window, int button, int action, int mods, CallbackInfo ci) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (button==GLFW.GLFW_MOUSE_BUTTON_RIGHT && window==mc.getWindow().getHandle()
                && TableTopDownCamera.boardButton(mc,action)) { ci.cancel(); return; }
        if (button != GLFW.GLFW_MOUSE_BUTTON_LEFT || window != mc.getWindow().getHandle()) return;
        if (action == GLFW.GLFW_RELEASE && mc.currentScreen == null) TableTopDownCamera.releaseDrag();
        if (action == GLFW.GLFW_PRESS && TableTopDownCamera.beginWorldDrag(mc)) ci.cancel();
    }

	@Inject(method = "updateMouse", at = @At("HEAD"), cancellable = true)
	private void ballsports$onUpdateMouse(double timeDelta, CallbackInfo ci) {
		MinecraftClient client = MinecraftClient.getInstance();
		if (!this.cursorLocked || client.currentScreen != null) {
			return;
		}
		if (io.github.hiroaaaa.ballsports.moleroulette.client.MoleRouletteClient.freeMovement(client)) return;
		if (io.github.hiroaaaa.ballsports.moleroulette.client.MoleRouletteClient.externalCamera()) {
			if (io.github.hiroaaaa.ballsports.moleroulette.client.MoleRouletteClient.isSpectating()) {
				io.github.hiroaaaa.ballsports.moleroulette.client.MoleRouletteClient.onSpectatorMouseDelta(cursorDeltaX);
			}
			cursorDeltaX = cursorDeltaY = 0;
			ci.cancel();
			return;
		}
		boolean orbit = TableTopDownCamera.drag(client, cursorDeltaX, cursorDeltaY);
		if (orbit || TableTopDownCamera.isOverheadAimActive(client)) {
			double dx = this.cursorDeltaX;
			double dy = this.cursorDeltaY;
			this.cursorDeltaX = 0.0;
			this.cursorDeltaY = 0.0;
			if (!orbit) TableTopDownCamera.onOverheadMouseDelta(client, dx, dy);
			ci.cancel();
			return;
		}
		if (!BilliardsAimController.isInStance()) {
			return;
		}
		double dx = this.cursorDeltaX;
		double dy = this.cursorDeltaY;
		this.cursorDeltaX = 0.0;
		this.cursorDeltaY = 0.0;
		BilliardsAimController.onMouseDelta(client, dx, dy);
		ci.cancel();
	}

	@Inject(method = "updateMouse", at = @At("RETURN"))
	private void ballsports$limitBattingLook(double timeDelta, CallbackInfo ci) {
		BattingClient.clampLook();
	}

	@Inject(method = "onMouseScroll", at = @At("HEAD"), cancellable = true)
	private void ballsports$onMouseScroll(long window, double horizontal, double vertical, CallbackInfo ci) {
		MinecraftClient client = MinecraftClient.getInstance();
		if (client.player == null || client.currentScreen != null || client.getOverlay() != null) {
			return;
		}
		if (VolleyClient.scroll(vertical) || BilliardsAimController.onMouseScroll(client, window, vertical)) {
			ci.cancel();
			return;
		}
		boolean holdingPingPong = io.github.hiroaaaa.ballsports.sport.pingpong.item.PingPongPaddleItem
				.isPingPongPaddle(client.player.getMainHandStack());
		boolean holdingBadminton = client.player.getMainHandStack().isOf(ModItems.BADMINTON_RACKET);
		boolean holdingCue = io.github.hiroaaaa.ballsports.sport.billiards.item.BilliardsCueItem
				.isHoldingCue(client.player);
		if (TableTopDownCamera.onWorldMouseScroll(client, vertical, holdingPingPong || holdingBadminton || holdingCue)) {
			ci.cancel();
			return;
		}
		if (!holdingPingPong && !holdingBadminton) {
			return;
		}
		// 潜行时交还给原版（切物品栏）
		if (client.player.isSneaking()) {
			return;
		}
		if (vertical == 0.0) {
			return;
		}

		if (holdingBadminton) {
			io.github.hiroaaaa.ballsports.core.client.BallSportsClient.onBadmintonScroll(vertical);
			ci.cancel();
			return;
		}

		boolean alt = InputUtil.isKeyPressed(window, GLFW.GLFW_KEY_LEFT_ALT)
				|| InputUtil.isKeyPressed(window, GLFW.GLFW_KEY_RIGHT_ALT);
		BallSportsClientState.onScroll(vertical, alt);

		// 吃掉这次滚动，避免同时切换快捷栏
		ci.cancel();
	}
}
