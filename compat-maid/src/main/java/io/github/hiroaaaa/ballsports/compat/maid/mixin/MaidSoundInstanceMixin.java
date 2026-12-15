package io.github.hiroaaaa.ballsports.compat.maid.mixin;

import com.github.tartaricacid.touhoulittlemaid.client.sound.data.MaidSoundInstance;
import io.github.hiroaaaa.ballsports.card.CardVoice;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiVoice;
import net.minecraft.client.sound.SoundInstance;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = MaidSoundInstance.class, remap = false)
public abstract class MaidSoundInstanceMixin {
	@Inject(method = "isTestSound", at = @At("HEAD"), cancellable = true, require = 1)
	private void ballsports$bypassFreqForCardVoices(CallbackInfoReturnable<Boolean> cir) {
		SoundInstance instance = (SoundInstance) (Object) this;
		if (instance.getId() != null && (CardVoice.isWhitelistedSound(instance.getId())
				|| XiangqiVoice.isWhitelistedSound(instance.getId()))) {
			cir.setReturnValue(true);
		}
	}
}
