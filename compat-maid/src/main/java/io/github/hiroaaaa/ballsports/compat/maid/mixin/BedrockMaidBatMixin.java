package io.github.hiroaaaa.ballsports.compat.maid.mixin;

import com.github.tartaricacid.touhoulittlemaid.client.model.bedrock.BedrockModel;
import com.github.tartaricacid.touhoulittlemaid.client.renderer.entity.layer.LayerMaidHeldItem;
import io.github.hiroaaaa.ballsports.compat.maid.client.MaidBatRenderer;
import io.github.hiroaaaa.ballsports.compat.maid.client.MaidMoleMalletHelper;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.feature.FeatureRenderer;
import net.minecraft.client.render.model.json.ModelTransformationMode;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.util.Arm;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LayerMaidHeldItem.class)
public abstract class BedrockMaidBatMixin {
	@Inject(method = "renderArmWithItem", at = @At("HEAD"), cancellable = true, remap = false)
	private void ballsports$maidBat(MobEntity entity, ItemStack stack, ModelTransformationMode mode,
			Arm arm, MatrixStack matrices, VertexConsumerProvider buffers, int light, CallbackInfo ci) {
		if (!MaidBatRenderer.applies(entity, arm, stack)) return;
		BedrockModel<?> model = (BedrockModel<?>) ((FeatureRenderer<?, ?>) (Object) this).getContextModel();
		MaidBatRenderer.bedrock(entity, model, matrices, buffers, light);
		ci.cancel();
	}

	@Inject(method = "render(Lnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/VertexConsumerProvider;ILnet/minecraft/entity/mob/MobEntity;FFFFFF)V",
			at = @At("RETURN"))
	private void ballsports$moleWinnerMallet(MatrixStack matrices, VertexConsumerProvider buffers, int light,
			MobEntity entity, float limbSwing, float limbSwingAmount, float partialTicks,
			float ageInTicks, float netHeadYaw, float headPitch, CallbackInfo ci) {
		BedrockModel<?> model = (BedrockModel<?>) ((FeatureRenderer<?, ?>) (Object) this).getContextModel();
		MaidMoleMalletHelper.bedrock(entity, model, matrices, buffers, light);
	}
}
