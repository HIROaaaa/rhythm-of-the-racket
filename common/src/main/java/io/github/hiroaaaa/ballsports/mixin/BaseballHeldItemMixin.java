package io.github.hiroaaaa.ballsports.mixin;

import io.github.hiroaaaa.ballsports.sport.baseball.client.BattingRenderer;
import io.github.hiroaaaa.ballsports.moleroulette.client.MoleRouletteClientAnimator;
import io.github.hiroaaaa.ballsports.moleroulette.client.MoleRouletteRenderer;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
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
	// The feature runs even with two empty stacks, before vanilla decides which hands to draw.
	@Inject(method = "render(Lnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/VertexConsumerProvider;ILnet/minecraft/entity/LivingEntity;FFFFFF)V",
			at = @At("HEAD"))
	private void ballsports$winner(MatrixStack matrices, VertexConsumerProvider buffers, int light,
			LivingEntity actor, float limb, float speed, float delta, float age, float yaw, float pitch, CallbackInfo ci) {
		if (!(actor instanceof net.minecraft.entity.player.PlayerEntity)
				|| !MoleRouletteClientAnimator.shouldDrawWinnerMallet(actor.getId())) return;
		if (!((Object)this instanceof HeldItemFeatureRenderer)) return;
		Object model = ((HeldItemFeatureRenderer<?, ?>)(Object)this).getContextModel();
		if (model instanceof PlayerEntityModel && ((PlayerEntityModel<?>)model).rightArm != null) {
			MoleRouletteRenderer.winnerMallet(actor, ((PlayerEntityModel<?>)model).rightArm, matrices, buffers, light);
		}
	}

	@Inject(
			method = "renderItem(Lnet/minecraft/entity/LivingEntity;Lnet/minecraft/item/ItemStack;Lnet/minecraft/client/render/model/json/ModelTransformationMode;Lnet/minecraft/util/Arm;Lnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/VertexConsumerProvider;I)V",
			at = @At("HEAD"),
			cancellable = true
	)
	private void ballsports$bat(LivingEntity player, ItemStack stack, ModelTransformationMode mode,
			Arm arm, MatrixStack matrices, VertexConsumerProvider buffers, int light, CallbackInfo ci) {
		if (player == null) {
			return;
		}
		if (io.github.hiroaaaa.ballsports.moleroulette.client.MoleRouletteClientAnimator.performing(player.getId())
				|| BattingRenderer.third(player, stack, arm, matrices, buffers, light)) ci.cancel();
	}
}
