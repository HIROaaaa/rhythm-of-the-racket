package io.github.hiroaaaa.ballsports.mixin;

import io.github.hiroaaaa.ballsports.sport.baseball.client.BattingRenderer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.feature.HeldItemFeatureRenderer;
import net.minecraft.client.render.model.json.ModelTransformationMode;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.LivingEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.util.Arm;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(HeldItemFeatureRenderer.class)
public class BaseballHeldItemMixin {
	@Inject(method = "renderItem", at = @At("HEAD"), cancellable = true)
	private void ballsports$bat(LivingEntity player, ItemStack stack, ModelTransformationMode mode,
			Arm arm, MatrixStack matrices, VertexConsumerProvider buffers, int light, CallbackInfo ci) {
		if (io.github.hiroaaaa.ballsports.moleroulette.client.MoleRouletteClientAnimator.performing(player.getId())
				|| BattingRenderer.third(player, stack, arm, matrices, buffers, light)) ci.cancel();
	}
}
