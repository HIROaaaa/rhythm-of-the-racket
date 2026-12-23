package io.github.hiroaaaa.ballsports.compat.maid.mixin;

import com.github.tartaricacid.touhoulittlemaid.client.model.bedrock.BedrockModel;
import io.github.hiroaaaa.ballsports.compat.maid.client.MaidBoneAnimHelper;
import net.minecraft.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The Mob path returns immediately after playMaidAnimation, before the final chair return.
 */
@Mixin(BedrockModel.class)
public abstract class BedrockMaidModelMixin {

	@Inject(method = "setupAnim(Lnet/minecraft/entity/LivingEntity;FFFFF)V", at = @At("RETURN"))
	private void ballsports$applyBedrockMaidAnim(LivingEntity entity, float limbSwing, float limbSwingAmount,
												 float ageInTicks, float netHeadYaw, float headPitch,
												 CallbackInfo ci) {
		MaidBoneAnimHelper.applyToBedrock((BedrockModel<?>) (Object) this, entity);
	}
}
