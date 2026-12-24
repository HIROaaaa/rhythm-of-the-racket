package io.github.hiroaaaa.ballsports.compat.maid.mixin;

import com.github.tartaricacid.touhoulittlemaid.client.sound.data.MaidSoundInstance;
import io.github.hiroaaaa.ballsports.card.CardVoice;
import io.github.hiroaaaa.ballsports.core.client.BallSportsClientSettings;
import io.github.hiroaaaa.ballsports.core.match.MaidNewVoice;
import io.github.hiroaaaa.ballsports.core.registry.ModSounds;
import io.github.hiroaaaa.ballsports.mahjong.world.MahjongSeatEntity;
import io.github.hiroaaaa.ballsports.moleroulette.client.MoleRouletteClient;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleVoice;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiVoice;
import net.minecraft.client.sound.SoundInstance;
import net.minecraft.entity.Entity;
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
				|| XiangqiVoice.isWhitelistedSound(instance.getId())
				|| MaidNewVoice.isWhitelistedSound(instance.getId())
				|| ModSounds.isMahjongVoiceSound(instance.getId())
				|| MoleVoice.isWhitelistedSound(instance.getId()))) {
			cir.setReturnValue(true);
		}
	}

	@Inject(method = "canPlaySound", at = @At("HEAD"), cancellable = true, require = 1)
	private void ballsports$allowSpiritRiichiVoiceWhenIdleMuted(CallbackInfoReturnable<Boolean> cir) {
		MaidSoundInstance self = (MaidSoundInstance) (Object) this;
		net.minecraft.util.Identifier soundId = ((SoundInstance) (Object) this).getId();
		if (soundId == null) {
			return;
		}
		Entity maid = self.getMaid();
		if (MoleVoice.isWhitelistedSound(soundId) && maid != null && !maid.isRemoved()) {
			cir.setReturnValue(true);
			return;
		}
		if (maid != null && MoleRouletteClient.isTrackedParticipant(maid)) {
			cir.setReturnValue(false);
			return;
		}
		boolean mahjongEventVoice = ModSounds.isMahjongVoiceSound(soundId);
		boolean spiritVoice = MaidNewVoice.isWhitelistedSound(soundId) && soundId.getPath().startsWith("spirit.");
		if (!mahjongEventVoice && !spiritVoice) {
			return;
		}
		if (!BallSportsClientSettings.isMahjongVoiceEnabled()) {
			cir.setReturnValue(false);
			return;
		}
		if (maid != null && !maid.isRemoved() && maid.getVehicle() instanceof MahjongSeatEntity) {
			cir.setReturnValue(true);
		}
	}
}
