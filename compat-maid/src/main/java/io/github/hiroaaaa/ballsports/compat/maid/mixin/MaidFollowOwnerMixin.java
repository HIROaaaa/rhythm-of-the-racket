package io.github.hiroaaaa.ballsports.compat.maid.mixin;

import com.github.tartaricacid.touhoulittlemaid.entity.ai.brain.task.MaidFollowOwnerTask;
import com.github.tartaricacid.touhoulittlemaid.entity.ai.brain.task.MaidFollowOwnerVehicleTask;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import io.github.hiroaaaa.ballsports.compat.maid.MaidSportsMovement;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = {MaidFollowOwnerTask.class, MaidFollowOwnerVehicleTask.class}, remap = false)
public abstract class MaidFollowOwnerMixin {
	@Inject(method = "maidStateConditions", at = @At("HEAD"), cancellable = true)
	private void ballsports$pauseFollowing(EntityMaid maid, CallbackInfoReturnable<Boolean> cir) {
		if (MaidSportsMovement.controlsMovement(maid)) {
			cir.setReturnValue(false);
		}
	}
}
