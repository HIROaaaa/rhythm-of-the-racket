package io.github.hiroaaaa.ballsports.mixin;

import io.github.hiroaaaa.ballsports.sport.soccer.client.SoccerClient;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Pure client-side outline tinting for soccer teammates during active matches.
 * Never mutates server glowing/team state so opponents never see teammate outlines.
 */
@Mixin(Entity.class)
public abstract class EntityOutlineColorMixin {
	@Inject(method = "getTeamColorValue", at = @At("HEAD"), cancellable = true)
	private void ballsports$soccerTeammateOutlineColor(CallbackInfoReturnable<Integer> cir) {
		Entity self = (Entity) (Object) this;
		if (self.getWorld() == null || !self.getWorld().isClient) {
			return;
		}
		int rgb = SoccerClient.teammateGlowColorRgb(self);
		if (rgb >= 0) {
			cir.setReturnValue(rgb);
		}
	}
}
