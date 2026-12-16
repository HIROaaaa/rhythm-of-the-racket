package io.github.hiroaaaa.ballsports.mixin;

import io.github.hiroaaaa.ballsports.core.client.TableTopDownCamera;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Smoothly applies tabletop scroll-zoom FOV scaling for Card and Mahjong views
 * while leaving first-person hand rendering (changingFov == false) untouched.
 */
@Mixin(GameRenderer.class)
public class GameRendererMixin {

	@Inject(method = "getFov", at = @At("RETURN"), cancellable = true)
	private void ballsports$applyTableZoomFov(Camera camera,
											  float tickDelta,
											  boolean changingFov,
											  CallbackInfoReturnable<Double> cir) {
		if (!changingFov) {
			return;
		}
		double baseFov = cir.getReturnValueD();
		double zoomed = TableTopDownCamera.applyZoomToFov(baseFov);
		if (zoomed != baseFov) {
			cir.setReturnValue(zoomed);
		}
	}
}
