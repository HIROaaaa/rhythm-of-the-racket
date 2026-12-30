package io.github.hiroaaaa.ballsports.core.match;

import io.github.hiroaaaa.ballsports.core.match.MaidVoiceRules.Game;
import io.github.hiroaaaa.ballsports.core.match.MaidVoiceRules.Line;
import io.github.hiroaaaa.ballsports.core.registry.ModSounds;
import net.minecraft.entity.Entity;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundEvent;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.BlockPos;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.Consumer;
import java.util.function.Function;

/** Server-only routing. The optional maid integration supplies the participant lookup. */
public final class MaidSpeech {
	public interface VoiceBridge {
		Consumer<ServerPlayerEntity> prepare(Entity entity, SoundEvent line);
	}

	private static VoiceBridge voice = (entity, line) -> null;
	private static Function<Entity, MaidVoiceProfile> lookup = entity -> null;
	private static final Map<ServerWorld, MaidSpeech> WORLDS = new WeakHashMap<ServerWorld, MaidSpeech>();
	private final MaidVoiceRules rules = new MaidVoiceRules();
	private final Map<String, Pending> pending = new HashMap<String, Pending>();

	public static final class MaidVoiceProfile {
		public final boolean business;
		public final int tier;
		public final boolean eligible;

		public MaidVoiceProfile(boolean business, int tier) {
			this(business, tier, true);
		}

		public MaidVoiceProfile(boolean business, int tier, boolean eligible) {
			this.business = business;
			this.tier = tier;
			this.eligible = eligible;
		}
	}

	public static void register(Function<Entity, MaidVoiceProfile> resolver, VoiceBridge bridge) {
		lookup = resolver;
		voice = bridge;
	}

	public static int difficulty(Entity entity) {
		MaidVoiceProfile profile=entity==null?null:lookup.apply(entity);
		return profile==null?1:profile.tier;
	}

	public static boolean allowNative(ServerWorld world, UUID maid) {
		return WORLDS.computeIfAbsent(world, w -> new MaidSpeech()).rules.allowNative(maid, world.getTime());
	}

	/** Prefer a winning maid, then a losing opponent. Only one speaker per result. */
	public static void result(ServerWorld world, BlockPos pos, Game game, Iterable<UUID> winners,
							  Iterable<UUID> losers, boolean finale) {
		result(world, pos, game, winners, losers, finale, null);
	}

	public static void result(ServerWorld world, BlockPos pos, Game game, Iterable<UUID> winners,
							  Iterable<UUID> losers, boolean finale, Collection<UUID> participants) {
		if (world == null || pos == null || game == null || winners == null || losers == null) return;
		List<UUID> effective = new ArrayList<UUID>();
		if (participants != null) {
			effective.addAll(participants);
		} else {
			for (UUID id : winners) if (id != null) effective.add(id);
			for (UUID id : losers) if (id != null) effective.add(id);
		}
		boolean humanLost = hasPlayer(world, losers);
		boolean humanWon = hasPlayer(world, winners);
		if (humanLost && react(world, pos, game, winners, true, finale, effective)) return;
		if (humanWon) react(world, pos, game, losers, false, finale, effective);
	}

	private static boolean hasPlayer(ServerWorld world, Iterable<UUID> team) {
		for (UUID id : team) {
			if (id != null && world.getEntity(id) instanceof ServerPlayerEntity) return true;
		}
		return false;
	}

	private static boolean react(ServerWorld world, BlockPos pos, Game game, Iterable<UUID> team,
								 boolean won, boolean finale, Collection<UUID> participants) {
		for (UUID id : team) {
			Entity maid = id == null ? null : world.getEntity(id);
			if (maid == null || !maid.isAlive()) continue;
			MaidVoiceProfile profile = lookup.apply(maid);
			if (profile == null || !profile.eligible) continue;
			boolean business = game == Game.PINGPONG && profile.business;
			Line line = MaidVoiceRules.result(business, won, finale);
			double chance = business ? 0.38 : 0.06 + 0.035 * profile.tier;
			if (line != null && (finale || world.random.nextDouble() < chance)) {
				say(world, pos, game, maid, line, finale, null, participants);
			}
			return true;
		}
		return false;
	}

	public static void say(ServerWorld world, BlockPos pos, Game game, Entity maid, Line line, boolean finale) {
		say(world, pos, game, maid, line, finale, null, null);
	}

	public static void say(ServerWorld world, BlockPos pos, Game game, Entity maid, Line line, boolean finale, String caption) {
		say(world, pos, game, maid, line, finale, caption, null);
	}

	public static void say(ServerWorld world, BlockPos pos, Game game, Entity maid, Line line,
						   boolean finale, String caption, Collection<UUID> participants) {
		if (world == null || pos == null || game == null || maid == null || !maid.isAlive() || line == null) return;
		MaidVoiceProfile profile = lookup.apply(maid);
		if (profile == null || !profile.eligible) return;
		Set<UUID> participantSet = MaidVoiceSubtitleRouter.toParticipantSet(participants);
		if (world.getPlayers().stream().noneMatch(p -> game.volume(p.squaredDistanceTo(maid)) > 0
				|| participantSet.contains(p.getUuid()))) return;
		MaidSpeech state = WORLDS.computeIfAbsent(world, w -> new MaidSpeech());
		String venue = game.name() + pos.asLong();
		long now = world.getTime();
		long wait = state.rules.delay(maid.getUuid(), venue, now, finale);
		if (wait > 0) {
			if (finale) state.pending.put(venue, new Pending(maid.getUuid(), game, line, caption, now + wait, participantSet));
			return;
		}
		if (!finale && state.pending.containsKey(venue)) return;
		state.pending.remove(venue);
		state.play(world, venue, maid, game, line, caption, participantSet);
	}

	public static void returnedSmash(ServerWorld world, BlockPos pos, Game game, Entity maid, UUID hitter) {
		returnedSmash(world, pos, game, maid, hitter, null);
	}

	public static void returnedSmash(ServerWorld world, BlockPos pos, Game game, Entity maid, UUID hitter,
									 Collection<UUID> participants) {
		if (world == null || pos == null || game == null || maid == null || !maid.isAlive()) return;
		if (hitter == null || !(world.getEntity(hitter) instanceof ServerPlayerEntity)) return;
		MaidVoiceProfile profile = lookup.apply(maid);
		if (profile == null || !profile.eligible || (game == Game.PINGPONG && profile.business)) return;
		Collection<UUID> effective = participants != null ? participants : Collections.singletonList(hitter);
		if (world.random.nextDouble() < 0.06 + 0.035 * profile.tier) {
			say(world, pos, game, maid, Line.TAUNT, false, null, effective);
		}
	}

	static Text chat(Text name, int id, Line line, String slot) {
		return Text.literal("[").formatted(Formatting.valueOf(MaidVoiceRules.NAME_COLOR))
				.append(name.copy().formatted(Formatting.valueOf(MaidVoiceRules.NAME_COLOR)))
				.append(Text.literal(MaidVoiceRules.idSuffix(id)).formatted(Formatting.valueOf(MaidVoiceRules.ID_COLOR)))
				.append(Text.translatable("voice.ballsports.maid_" + slot).formatted(Formatting.valueOf(line.color)));
	}

	private void play(ServerWorld world, String venue, Entity maid, Game game, Line line, String caption,
					  Set<UUID> participants) {
		String slot = line.slot(world.random.nextInt(line.count));
		SoundEvent sound = ModSounds.maidLine(slot);
		if (sound == null) return;
		Consumer<ServerPlayerEntity> send = null;
		String speaker = MaidVoiceSubtitleRouter.maidDisplayName(maid);
		Text speakerComponent = MaidVoiceSubtitleRouter.maidDisplayNameText(maid);
		int speakerEntityId = maid.getId();
		String captionKey = "voice.ballsports.maid_" + (caption == null ? slot : caption);
		Map<UUID, Double> distMap = new HashMap<UUID, Double>();
		Map<UUID, ServerPlayerEntity> byUuid = new HashMap<UUID, ServerPlayerEntity>();
		int freqPriority = (line == Line.CONGRATS || line == Line.HAPPY || line == Line.LOSE)
				? MaidVoiceFrequency.PRIORITY_HIGH
				: (line == Line.RALLY || line == Line.SERVE
				? MaidVoiceFrequency.PRIORITY_LOW
				: MaidVoiceFrequency.PRIORITY_MEDIUM);
		int baseCd = freqPriority >= MaidVoiceFrequency.PRIORITY_HIGH ? 40 : 120;
		long now = world.getTime();
		for (ServerPlayerEntity player : world.getPlayers()) {
			if (player == null || player.isDisconnected()) continue;
			double distSq = player.squaredDistanceTo(maid);
			boolean inRange = game.volume(distSq) > 0;
			boolean isParticipant = participants != null && participants.contains(player.getUuid());
			if (!inRange && !isParticipant) continue;
			if (!MaidVoiceFrequency.acceptForPlayer(player.getUuid(), speakerEntityId, freqPriority,
					now, baseCd, world.random.nextDouble())) {
				continue;
			}
			if (send == null) {
				try {
					send = voice.prepare(maid, sound);
				} catch (Throwable err) {
					io.github.hiroaaaa.ballsports.BallSportsMod.LOGGER.warn("[MaidSpeech] 语音准备异常，已跳过: {}", err.toString());
					return;
				}
				if (send == null) return;
				rules.record(maid.getUuid(), venue, now);
			}
			if (inRange) {
				try {
					send.accept(player);
				} catch (Throwable err) {
					io.github.hiroaaaa.ballsports.BallSportsMod.LOGGER.warn("[MaidSpeech] 语音发包异常，已跳过: {}", err.toString());
					continue;
				}
			}
			distMap.put(player.getUuid(), Double.valueOf(distSq));
			byUuid.put(player.getUuid(), player);
		}
		if (send == null || distMap.isEmpty()) return;
		boolean directChatOnly = MaidVoiceSubtitleRouter.isSportGame(game);
		MaidVoiceSubtitleRouter.RouteResult route =
				MaidVoiceSubtitleRouter.route(distMap, participants, game.radius, false, directChatOnly);
		for (UUID uiId : route.uiRecipients) {
			MaidVoiceSubtitleRouter.sendToParticipant(byUuid.get(uiId), speaker, captionKey, speakerEntityId);
		}
		if (!route.chatRecipients.isEmpty()) {
			byte chatKind = directChatOnly
					? MaidVoiceSubtitleRouter.KIND_DIRECT_CHAT
					: MaidVoiceSubtitleRouter.KIND_SPECTATOR_CHAT;
			for (UUID chatId : route.chatRecipients) {
				ServerPlayerEntity sp = byUuid.get(chatId);
				if (sp != null && !sp.isDisconnected()) {
					MaidVoiceSubtitleRouter.sendToPlayer(sp, speaker, captionKey, speakerEntityId, chatKind);
				}
			}
		}
	}

	public static void tick(MinecraftServer server) {
		if (server == null) return;
		for (ServerWorld world : server.getWorlds()) {
			MaidSpeech state = WORLDS.get(world);
			if (state == null || state.pending.isEmpty()) continue;
			Iterator<Map.Entry<String, Pending>> it = state.pending.entrySet().iterator();
			while (it.hasNext()) {
				Map.Entry<String, Pending> entry = it.next();
				Pending p = entry.getValue();
				if (world.getTime() < p.due) continue;
				Entity maid = world.getEntity(p.maid);
				if (maid != null && maid.isAlive()) {
					MaidVoiceProfile profile = lookup.apply(maid);
					if (profile == null || !profile.eligible) {
						it.remove();
						continue;
					}
					if (state.rules.delay(p.maid, entry.getKey(), world.getTime(), true) > 0) continue;
					state.play(world, entry.getKey(), maid, p.game, p.line, p.caption, p.participants);
				}
				it.remove();
			}
		}
	}

	private static final class Pending {
		final UUID maid;
		final Game game;
		final Line line;
		final String caption;
		final long due;
		final Set<UUID> participants;

		Pending(UUID maid, Game game, Line line, String caption, long due, Set<UUID> participants) {
			this.maid = maid;
			this.game = game;
			this.line = line;
			this.caption = caption;
			this.due = due;
			this.participants = participants == null ? new HashSet<UUID>() : new HashSet<UUID>(participants);
		}
	}
}
