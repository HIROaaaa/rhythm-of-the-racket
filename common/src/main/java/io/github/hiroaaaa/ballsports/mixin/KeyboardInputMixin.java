package io.github.hiroaaaa.ballsports.mixin;

import io.github.hiroaaaa.ballsports.sport.baseball.client.BattingClient;
import io.github.hiroaaaa.ballsports.sport.billiards.client.BilliardsAimController;
import net.minecraft.client.input.Input;
import net.minecraft.client.input.KeyboardInput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Intercepts WASD while in billiards bridge stance so A/D orbits aim around the cue ball
 * without drifting away from the table.
 */
@Mixin(KeyboardInput.class)
public class KeyboardInputMixin {

	@Inject(method = "tick", at = @At("TAIL"))
	private void ballsports$onKeyboardInputTick(boolean slowDown, float slowDownFactor, CallbackInfo ci) {
		if (io.github.hiroaaaa.ballsports.moleroulette.client.MoleRouletteClient.freeMovement(
				net.minecraft.client.MinecraftClient.getInstance())) return;
		io.github.hiroaaaa.ballsports.sport.volleyball.client.VolleyClient.keyboard((Input)(Object)this);
		BattingClient.keyboard((Input) (Object) this);
		BilliardsAimController.onKeyboardInput((Input) (Object) this);
		io.github.hiroaaaa.ballsports.card.client.AirClient.keyboard((Input)(Object)this);
		if (io.github.hiroaaaa.ballsports.sport.hockey.client.HockeyClient.movementLocked
				|| io.github.hiroaaaa.ballsports.sport.soccer.client.SoccerClient.isPreMatchMovementLocked(
				net.minecraft.client.MinecraftClient.getInstance())) {
			Input input = (Input) (Object) this;
			input.movementForward = 0.0F;
			input.movementSideways = 0.0F;
			input.pressingForward = false;
			input.pressingBack = false;
			input.pressingLeft = false;
			input.pressingRight = false;
			input.jumping = false;
			input.sneaking = false;
			return;
		}
		if (io.github.hiroaaaa.ballsports.moleroulette.client.MoleRouletteClient.externalCamera()) {
			Input input = (Input)(Object)this;
			if (io.github.hiroaaaa.ballsports.moleroulette.client.MoleRouletteClient.isSpectating()) {
				io.github.hiroaaaa.ballsports.moleroulette.client.MoleRouletteClient.onSpectatorOrbitKeys(
						input.pressingLeft, input.pressingRight);
			}
			input.movementForward = input.movementSideways = 0;
			input.pressingForward = input.pressingBack = input.pressingLeft = input.pressingRight = false;
			input.jumping = input.sneaking = false;
		}
	}
}
