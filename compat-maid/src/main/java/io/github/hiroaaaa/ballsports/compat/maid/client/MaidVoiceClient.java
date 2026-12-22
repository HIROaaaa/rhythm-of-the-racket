package io.github.hiroaaaa.ballsports.compat.maid.client;

import io.github.hiroaaaa.ballsports.core.util.LoadedBlocks;
import com.github.tartaricacid.touhoulittlemaid.client.sound.data.MaidAISoundInstance;
import com.github.tartaricacid.touhoulittlemaid.client.sound.data.MaidSoundInstance;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import io.github.hiroaaaa.ballsports.card.CardSeatEntity;
import io.github.hiroaaaa.ballsports.card.CardTableBlockEntity;
import io.github.hiroaaaa.ballsports.card.CardVoice;
import io.github.hiroaaaa.ballsports.compat.maid.MaidSportsMovement;
import io.github.hiroaaaa.ballsports.compat.maid.mixin.MaidVoiceEntityAccessor;
import io.github.hiroaaaa.ballsports.core.match.MaidNewVoice;
import io.github.hiroaaaa.ballsports.core.match.MaidVoiceRules;
import io.github.hiroaaaa.ballsports.mahjong.world.MahjongSeatEntity;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiVoice;
import io.github.hiroaaaa.ballsports.xiangqi.world.XiangqiSeatEntity;
import io.github.hiroaaaa.ballsports.xiangqi.world.XiangqiTableBlockEntity;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.sound.SoundInstance;
import net.minecraft.client.sound.SoundManager;
import net.minecraft.entity.Entity;
import net.minecraft.util.Identifier;
import net.minecraftforge.client.event.sound.PlaySoundEvent;
import net.minecraftforge.client.event.sound.PlaySoundSourceEvent;
import net.minecraftforge.client.event.sound.PlayStreamingSourceEvent;
import net.minecraftforge.client.event.sound.SoundEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.EventPriority;

final class MaidVoiceClient {
	private static final MaidVoiceRules.Channels<Entity, SoundInstance> VOICES = new MaidVoiceRules.Channels<Entity, SoundInstance>();

	static void register() {
		// Run after TLM applies its per-maid and global frequency settings.
		MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST, false, PlaySoundEvent.class, MaidVoiceClient::onPlay);
		MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST, false, PlaySoundSourceEvent.class, MaidVoiceClient::onSource);
		MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST, false, PlayStreamingSourceEvent.class, MaidVoiceClient::onSource);
	}

	private static void onPlay(PlaySoundEvent event) {
		SoundInstance sound = event.getSound();
		Entity maid;
		if (sound instanceof MaidSoundInstance) {
			maid = ((MaidSoundInstance) sound).getMaid();
		} else if (sound instanceof MaidAISoundInstance && sound instanceof MaidVoiceEntityAccessor) {
			maid = ((MaidVoiceEntityAccessor) sound).ballsports$voiceEntity();
		} else {
			return;
		}
		Identifier id = sound.getId();
		boolean allowMahjongSilent = maid instanceof EntityMaid
				&& maid.getVehicle() instanceof MahjongSeatEntity
				&& id != null
				&& MaidNewVoice.isWhitelistedSound(id)
				&& id.getPath().startsWith("spirit.");
		if (!(maid instanceof EntityMaid) || maid.isRemoved() || (maid.isSilent() && !allowMahjongSilent)) {
			event.setSound(null);
			return;
		}
		if (id == null) {
			return;
		}
		boolean inCardRound = false;
		if (maid.getVehicle() instanceof CardSeatEntity) {
			CardTableBlockEntity table = ((CardSeatEntity) maid.getVehicle()).table();
			inCardRound = table != null && table.playing();
		}
		boolean inXiangqiRound = false;
		if (maid.getVehicle() instanceof XiangqiSeatEntity) {
			XiangqiSeatEntity xqSeat = (XiangqiSeatEntity) maid.getVehicle();
			if (maid.getWorld() != null && LoadedBlocks.entity(maid.getWorld(), xqSeat.getTablePos()) instanceof XiangqiTableBlockEntity) {
				XiangqiTableBlockEntity xqTable = (XiangqiTableBlockEntity) LoadedBlocks.entity(maid.getWorld(), xqSeat.getTablePos());
				inXiangqiRound = xqTable.playing();
			}
		}
		boolean cardVoice = CardVoice.isWhitelistedSound(id);
		boolean xiangqiVoice = XiangqiVoice.isWhitelistedSound(id);
		boolean newVoice = MaidNewVoice.isWhitelistedSound(id);
		if (inCardRound && !cardVoice && !newVoice) {
			event.setSound(null);
			return;
		}
		if (inXiangqiRound && !xiangqiVoice) {
			event.setSound(null);
			return;
		}
		boolean sports = cardVoice || xiangqiVoice || newVoice
				|| ("ballsports".equals(id.getNamespace()) && id.getPath().startsWith("maid."));
		boolean inModActivity = inCardRound
				|| inXiangqiRound
				|| (maid.getVehicle() instanceof MahjongSeatEntity)
				|| MaidSportsMovement.hasSportsTask((EntityMaid) maid);
		if (!inModActivity && !sports) {
			return;
		}
		SoundManager manager = MinecraftClient.getInstance().getSoundManager();
		if (!VOICES.start(maid, sound, sports, manager::isPlaying, manager::stop)) {
			event.setSound(null);
		}
	}

	// A superseded Ogg or TTS stream may finish decoding after SoundManager.stop.
	private static void onSource(SoundEvent.SoundSourceEvent event) {
		if (event.getSound() != null && event.getChannel() != null && VOICES.retired(event.getSound())) {
			event.getChannel().stop();
		}
	}
}
