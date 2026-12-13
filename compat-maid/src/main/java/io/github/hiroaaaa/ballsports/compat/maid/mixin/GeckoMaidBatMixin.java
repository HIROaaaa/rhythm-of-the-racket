package io.github.hiroaaaa.ballsports.compat.maid.mixin;

import com.github.tartaricacid.touhoulittlemaid.client.renderer.entity.geckolayer.GeckoLayerMaidHeld;
import com.github.tartaricacid.touhoulittlemaid.geckolib3.geo.animated.ILocationModel;
import io.github.hiroaaaa.ballsports.compat.maid.client.MaidBatRenderer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.model.json.ModelTransformationMode;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.util.Arm;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GeckoLayerMaidHeld.class)
public abstract class GeckoMaidBatMixin {
	@Inject(method = "renderArmWithItem", at = @At("HEAD"), cancellable = true, remap = false)
	private void ballsports$maidBat(MobEntity entity, ItemStack stack, ILocationModel model, ModelTransformationMode mode,
			Arm arm, MatrixStack matrices, VertexConsumerProvider buffers, int light, CallbackInfo ci) {
		if (!MaidBatRenderer.applies(entity, arm, stack)) return;
		MaidBatRenderer.gecko(entity, model, matrices, buffers, light);
		ci.cancel();
	}
}
