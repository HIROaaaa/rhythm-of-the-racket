package io.github.hiroaaaa.ballsports.compat.maid.client;

import io.github.hiroaaaa.ballsports.core.util.LoadedBlocks;
import com.github.tartaricacid.touhoulittlemaid.api.client.sound.ICustomSoundBuffer;
import com.github.tartaricacid.touhoulittlemaid.client.sound.CustomSoundLoader;
import com.github.tartaricacid.touhoulittlemaid.client.sound.data.MaidAISoundInstance;
import com.github.tartaricacid.touhoulittlemaid.client.sound.data.MaidSoundInstance;
import com.github.tartaricacid.touhoulittlemaid.client.sound.data.SoundCache;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import io.github.hiroaaaa.ballsports.card.CardSeatEntity;
import io.github.hiroaaaa.ballsports.card.CardTableBlockEntity;
import io.github.hiroaaaa.ballsports.card.CardVoice;
import io.github.hiroaaaa.ballsports.compat.maid.MaidSportsMovement;
import io.github.hiroaaaa.ballsports.compat.maid.mixin.MaidVoiceEntityAccessor;
import io.github.hiroaaaa.ballsports.core.client.BallSportsClientSettings;
import io.github.hiroaaaa.ballsports.core.match.MaidNewVoice;
import io.github.hiroaaaa.ballsports.core.match.MaidVanillaVoiceGuard;
import io.github.hiroaaaa.ballsports.core.match.MaidVoiceRules;
import io.github.hiroaaaa.ballsports.core.registry.ModSounds;
import io.github.hiroaaaa.ballsports.mahjong.world.MahjongSeatEntity;
import io.github.hiroaaaa.ballsports.moleroulette.client.MoleRouletteClient;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleVoice;
import io.github.hiroaaaa.ballsports.sport.soccer.client.SoccerClient;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiVoice;
import io.github.hiroaaaa.ballsports.xiangqi.world.XiangqiSeatEntity;
import io.github.hiroaaaa.ballsports.xiangqi.world.XiangqiTableBlockEntity;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.sound.MovingSoundInstance;
import net.minecraft.client.sound.OggAudioStream;
import net.minecraft.client.sound.SoundInstance;
import net.minecraft.client.sound.SoundManager;
import net.minecraft.client.sound.StaticSound;
import net.minecraft.entity.Entity;
import net.minecraft.sound.SoundCategory;
import net.minecraft.util.Identifier;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.client.event.sound.PlaySoundEvent;
import net.neoforged.neoforge.client.event.sound.PlaySoundSourceEvent;
import net.neoforged.neoforge.client.event.sound.PlayStreamingSourceEvent;
import net.neoforged.neoforge.client.event.sound.SoundEvent;
import net.neoforged.neoforge.common.NeoForge;

import java.io.IOException;
import java.io.InputStream;
import java.util.concurrent.CompletableFuture;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

final class MaidVoiceClient {
	private static final MaidVoiceRules.Channels<Entity, SoundInstance> VOICES = new MaidVoiceRules.Channels<>();
	private static final Identifier TLM_HURT_ID = Identifier.of("touhou_little_maid", "maid.ai.hurt");
	private static final String DEFAULT_PACK_ID = "touhou_little_maid";
	private static final long CRY_COOLDOWN_NANOS = 600_000_000L;
	private static final Map<String, Long> LAST_CRY_NANOS = new ConcurrentHashMap<>();

	static void register() {
		RouletteCry.preload();
		io.github.hiroaaaa.ballsports.moleroulette.client.MoleRouletteClient.voice = (actor, sound, volume) -> {
			if (!(actor instanceof EntityMaid) || actor.isSilent() || actor.isRemoved() || sound == null) {
				return false;
			}
			String path = sound.getId() != null ? sound.getId().getPath() : "maid.ai.hurt";
			String dedupKey = actor.getId() + ":" + path;
			long now = System.nanoTime();
			if (LAST_CRY_NANOS.size() > 128) {
				LAST_CRY_NANOS.entrySet().removeIf(e -> now - e.getValue() > 10_000_000_000L);
			}
			Long prev = LAST_CRY_NANOS.put(dedupKey, now);
			if (prev != null && now - prev < CRY_COOLDOWN_NANOS) {
				return true;
			}
			MinecraftClient.getInstance().getSoundManager().play(new RouletteCry(sound, (EntityMaid) actor, volume));
			return true;
		};
		// Run after TLM applies its per-maid and global frequency settings.
		NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, false, PlaySoundEvent.class, MaidVoiceClient::onPlay);
		NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, false, PlaySoundSourceEvent.class, MaidVoiceClient::onSource);
		NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, false, PlayStreamingSourceEvent.class, MaidVoiceClient::onSource);
	}

	// TLM registers empty event placeholders and supplies real audio via ICustomSoundBuffer.
	// Extend MovingSoundInstance directly to avoid Yarn SoundInstance.getId() clashing with
	// TLM's MaidSoundInstance.getId() (String sound pack id).
	private static final class RouletteCry extends MovingSoundInstance implements ICustomSoundBuffer {
		private final EntityMaid maid;
		private final Identifier eventId;
		// StaticSound owns a context-local OpenAL handle. Share decoded PCM across device reloads.
		private static final class Take {
			final java.nio.ByteBuffer samples;
			final javax.sound.sampled.AudioFormat format;

			Take(OggAudioStream stream) throws IOException {
				samples = stream.readAll();
				format = stream.getFormat();
			}
		}

		private static final CompletableFuture<Take> HURT = CompletableFuture.supplyAsync(() -> loadBuiltinTake("hurt3"));
		private static final CompletableFuture<Take> PLAYER = CompletableFuture.supplyAsync(() -> loadBuiltinTake("hurt_player6"));
		private final CompletableFuture<Take> take;

		static void preload() {
			// Class initialization dispatches both decoders without waiting for them.
		}

		RouletteCry(net.minecraft.sound.SoundEvent sound, EntityMaid maid, float gain) {
			super(sound, SoundCategory.NEUTRAL, SoundInstance.createRandom());
			this.maid = maid;
			this.eventId = sound.getId() != null ? sound.getId() : TLM_HURT_ID;
			this.volume = Math.min(0.65F, gain);
			this.x = maid.getX();
			this.y = maid.getY();
			this.z = maid.getZ();
			// Pick short original Japanese takes ("itai" / "yamete-iya") instead of sampling
			// the entire hurt_player pool (which includes long sobs and unrelated lines).
			this.take = "maid.ai.hurt".equals(this.eventId.getPath()) ? HURT : PLAYER;
		}

		@Override
		public boolean canPlay() {
			return !maid.isSilent();
		}

		@Override
		public void tick() {
			if (maid.isRemoved()) {
				setDone();
				return;
			}
			this.x = maid.getX();
			this.y = maid.getY();
			this.z = maid.getZ();
		}

		@Override
		public StaticSound getSoundBuffer() {
			String packId = maid.getSoundPackId();
			boolean defaultPack = packId == null || packId.isEmpty() || DEFAULT_PACK_ID.equals(packId);
			if (!defaultPack) {
				StaticSound custom = bufferFromPack(packId, eventId);
				if (custom != null) {
					return custom;
				}
				custom = bufferFromPack(packId, TLM_HURT_ID);
				if (custom != null) {
					return custom;
				}
			}
			Take builtin = take.getNow(null);
			if (builtin != null) {
				return new StaticSound(builtin.samples.duplicate(), builtin.format);
			}
			StaticSound packFallback = bufferFromPack(DEFAULT_PACK_ID, eventId);
			return packFallback != null ? packFallback : bufferFromPack(DEFAULT_PACK_ID, TLM_HURT_ID);
		}

		private static StaticSound bufferFromPack(String packId, Identifier soundId) {
			SoundCache cache = CustomSoundLoader.getSoundCache(packId);
			return cache != null ? cache.getBuffer(soundId) : null;
		}

		private static Take loadBuiltinTake(String name) {
			String path = "/assets/touhou_little_maid/tlm_custom_pack/touhou_little_maid-1.0.0/"
					+ "assets/touhou_little_maid/sounds/maid/ai/" + name + ".ogg";
			try (InputStream in = EntityMaid.class.getResourceAsStream(path)) {
				if (in != null) {
					try (OggAudioStream stream = new OggAudioStream(in)) {
						return new Take(stream);
					}
				}
			} catch (IOException | RuntimeException ignored) {
				// Other TLM versions may supply a different built-in sound pack layout.
			}
			return null;
		}
	}

	private static void onPlay(PlaySoundEvent event) {
		SoundInstance sound = event.getSound();
		Entity maid;
		if (sound instanceof RouletteCry) {
			maid = ((RouletteCry) sound).maid;
		} else if (sound instanceof MaidSoundInstance) {
			maid = ((MaidSoundInstance) sound).getMaid();
		} else if (sound instanceof MaidAISoundInstance && sound instanceof MaidVoiceEntityAccessor) {
			maid = ((MaidVoiceEntityAccessor) sound).ballsports$voiceEntity();
		} else {
			return;
		}
		Identifier id = sound.getId();
		boolean moleVoice = id != null && MoleVoice.isWhitelistedSound(id);
		boolean mahjongVoice = id != null && ModSounds.isMahjongVoiceSound(id);
		boolean newVoice = id != null && MaidNewVoice.isWhitelistedSound(id);
		boolean isSpiritVoice = newVoice && id.getPath().startsWith("spirit.");
		if ((mahjongVoice || isSpiritVoice) && !BallSportsClientSettings.isMahjongVoiceEnabled()) {
			event.setSound(null);
			return;
		}
		boolean allowMahjongSilent = maid instanceof EntityMaid
				&& maid.getVehicle() instanceof MahjongSeatEntity
				&& (mahjongVoice || isSpiritVoice);
		boolean allowMoleSilent = moleVoice && maid instanceof EntityMaid && !maid.isRemoved();
		if (!(maid instanceof EntityMaid) || maid.isRemoved()
				|| (maid.isSilent() && !allowMahjongSilent && !allowMoleSilent)) {
			event.setSound(null);
			return;
		}
		if (id == null) {
			return;
		}
		boolean inMoleRound = MoleRouletteClient.isTrackedParticipant(maid);
		if (inMoleRound && !moleVoice) {
			event.setSound(null);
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
		if (inCardRound && !cardVoice && !newVoice) {
			event.setSound(null);
			return;
		}
		if (inXiangqiRound && !xiangqiVoice) {
			event.setSound(null);
			return;
		}
		boolean inSoccerMatch = SoccerClient.isMatchParticipantEntity(maid.getId());
		boolean inMahjongSeat = maid.getVehicle() instanceof MahjongSeatEntity;
		boolean inActiveModMatch = io.github.hiroaaaa.ballsports.compat.maid.hockey.client.HockeyMaidClientAnimator.inMatch(maid)
				|| inSoccerMatch || inMahjongSeat || inCardRound || inXiangqiRound || inMoleRound;
		if (MaidVanillaVoiceGuard.shouldSuppressSoundId(id.getNamespace(), inActiveModMatch, sound instanceof RouletteCry)) {
			event.setSound(null);
			return;
		}
		boolean sports = sound instanceof RouletteCry || cardVoice || xiangqiVoice || newVoice || moleVoice || mahjongVoice
				|| ("ballsports".equals(id.getNamespace()) && id.getPath().startsWith("maid."));
		if (sports && BallSportsClientSettings.getMaidVoiceFrequency() <= 0) {
			event.setSound(null);
			return;
		}
		boolean inModActivity = inActiveModMatch
				|| MaidSportsMovement.hasSportsTask((EntityMaid) maid);
		if (!inModActivity && !sports) {
			return;
		}
		SoundManager manager = MinecraftClient.getInstance().getSoundManager();
		if (moleVoice) {
			MoleVoice mv = MoleVoice.bySoundPath(id.getPath());
			if (mv != null && mv.pool() == MoleVoice.Pool.START) {
				VOICES.clear(maid, manager::stop);
			}
		}
		MaidNewVoice newVoiceEntry = newVoice ? MaidNewVoice.bySoundPath(id.getPath()) : null;
		// All hockey speakers share one listener slot. Retire even a still-decoding shot
		// before an immediate goal from another maid, without moving the spatial source.
		if (newVoiceEntry != null && newVoiceEntry.hockey()) {
			Entity listener = MinecraftClient.getInstance().player;
			if (listener != null) {
				VOICES.clear(listener, manager::stop);
				VOICES.start(listener, sound, true, manager::isPlaying, manager::stop);
			}
		}
		int priority = resolvePriority(sound, id, moleVoice, mahjongVoice, cardVoice, xiangqiVoice, newVoice, sports);
		long maxDurationMs = moleVoice ? MoleVoice.maxDurationMsOfSound(id)
				: (newVoiceEntry != null && newVoiceEntry.folio() && newVoiceEntry.audioTicks() > 0)
						? (newVoiceEntry.audioTicks() * 50L + 500L)
						: MaidVoiceRules.Channels.DEFAULT_MAX_DURATION_MS;
		long nowMs = System.nanoTime() / 1_000_000L;
		// Spirit Folios maids share a priority-aware listener slot so preempting highlights
		// cleanly retire prior maid dialogue without overlapping OpenAL streams.
		if (newVoiceEntry != null && newVoiceEntry.folio()) {
			Entity listener = MinecraftClient.getInstance().player;
			if (listener != null && !VOICES.startPriority(listener, sound, priority, nowMs, maxDurationMs,
					manager::isPlaying, manager::stop)) {
				event.setSound(null);
				return;
			}
		}
		boolean accepted = (moleVoice || mahjongVoice || sound instanceof RouletteCry || inMoleRound)
				? VOICES.startPriority(maid, sound, priority, nowMs, maxDurationMs, manager::isPlaying, manager::stop)
				: VOICES.start(maid, sound, sports, manager::isPlaying, manager::stop);
		if (!accepted) {
			event.setSound(null);
		}
	}

	private static int resolvePriority(SoundInstance sound, Identifier id, boolean moleVoice,
									   boolean mahjongVoice, boolean cardVoice, boolean xiangqiVoice,
									   boolean newVoice, boolean sports) {
		if (moleVoice) {
			return MoleVoice.priorityOfSound(id);
		}
		if (mahjongVoice) {
			return ModSounds.mahjongVoicePriority(id);
		}
		if (sound instanceof RouletteCry) {
			return MoleVoice.LOW;
		}
		if (newVoice && id != null) {
			MaidNewVoice v = MaidNewVoice.bySoundPath(id.getPath());
			if (v != null) {
				return v.priority();
			}
		}
		if (cardVoice && id != null) {
			CardVoice v = CardVoice.bySoundPath(id.getPath());
			if (v != null) {
				return v.priority();
			}
		}
		if (xiangqiVoice && id != null) {
			XiangqiVoice v = XiangqiVoice.bySoundPath(id.getPath());
			if (v != null) {
				return v.priority();
			}
		}
		return sports ? MoleVoice.MEDIUM : 0;
	}

	// A superseded Ogg or TTS stream may finish decoding after SoundManager.stop.
	private static void onSource(SoundEvent.SoundSourceEvent event) {
		if (event.getSound() != null && event.getChannel() != null && VOICES.retired(event.getSound())) {
			event.getChannel().stop();
		}
	}
}
