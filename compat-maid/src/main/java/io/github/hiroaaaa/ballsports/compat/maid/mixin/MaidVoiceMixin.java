package io.github.hiroaaaa.ballsports.compat.maid.mixin;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import io.github.hiroaaaa.ballsports.card.CardVoice;
import io.github.hiroaaaa.ballsports.compat.maid.MaidPingPongCompat;
import io.github.hiroaaaa.ballsports.core.match.MaidNewVoice;
import io.github.hiroaaaa.ballsports.core.match.MaidSpeech;
import io.github.hiroaaaa.ballsports.core.registry.ModSounds;
import io.github.hiroaaaa.ballsports.mahjong.world.MahjongSeatEntity;
import io.github.hiroaaaa.ballsports.moleroulette.MoleRouletteServer;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleVoice;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiVoice;
import net.minecraft.entity.Entity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(EntityMaid.class)
public abstract class MaidVoiceMixin {
	// TLM also sends task voices directly, without asking for an ambient sound.
	@Inject(method = "playSound(Lnet/minecraft/sound/SoundEvent;FF)V", at = @At("HEAD"), cancellable = true, require = 1)
	private void ballsports$guardVoice(SoundEvent sound, float volume, float pitch, CallbackInfo ci) {
		Entity maid = (Entity) (Object) this;
		if (!(maid.getWorld() instanceof ServerWorld)) {
			return;
		}
		if (MoleRouletteServer.isMaidBoundToAnyMachine(maid.getUuid())) {
			if (sound == null || sound.getId() == null || !MoleVoice.isWhitelistedSound(sound.getId())) {
				ci.cancel();
			}
			return;
		}
		if (!MaidPingPongCompat.isMaidEligibleForModVoice(maid)) {
			return;
		}
		if (MaidPingPongCompat.isMaidInActiveCardRound(maid)) {
			if (sound == null || sound.getId() == null
					|| (!CardVoice.isWhitelistedSound(sound.getId())
					&& !MaidNewVoice.isWhitelistedSound(sound.getId()))) {
				ci.cancel();
			}
			return;
		}
		if (MaidPingPongCompat.isMaidInActiveXiangqiRound(maid)) {
			if (sound == null || sound.getId() == null || !XiangqiVoice.isWhitelistedSound(sound.getId())) {
				ci.cancel();
			}
			return;
		}
		if (maid.getVehicle() instanceof MahjongSeatEntity) {
			if (sound != null && sound.getId() != null
					&& (ModSounds.isMahjongVoiceSound(sound.getId())
					|| (MaidNewVoice.isWhitelistedSound(sound.getId()) && sound.getId().getPath().startsWith("spirit.")))) {
				return;
			}
		}
		if (sound != null && sound.getId() != null && sound.getId().getPath().startsWith("maid")
				&& !MaidSpeech.allowNative((ServerWorld) maid.getWorld(), maid.getUuid())) {
			ci.cancel();
		}
	}
}
