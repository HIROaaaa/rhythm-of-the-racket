package io.github.hiroaaaa.ballsports.core.match;

import io.github.hiroaaaa.ballsports.core.match.MaidVoiceRules.Game;
import io.github.hiroaaaa.ballsports.core.match.MaidVoiceRules.Line;
import io.github.hiroaaaa.ballsports.core.registry.ModSounds;
import net.minecraft.entity.Entity;
import net.minecraft.network.packet.s2c.play.PlaySoundS2CPacket;
import net.minecraft.registry.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerCommonNetworkHandler;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.BlockPos;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.Function;

/** Server-only routing. The optional maid integration supplies the participant lookup. */
public final class MaidSpeech {
	private static Function<Entity, MaidVoiceProfile> lookup = entity -> null;
	private static final Map<ServerWorld, MaidSpeech> WORLDS = new WeakHashMap<ServerWorld, MaidSpeech>();
	private final MaidVoiceRules rules = new MaidVoiceRules();
	private final Map<String, Pending> pending = new HashMap<String, Pending>();

	public static final class MaidVoiceProfile {
		public final boolean business;
		public final int tier;

		public MaidVoiceProfile(boolean business, int tier) {
			this.business = business;
			this.tier = tier;
		}
	}

	public static void register(Function<Entity, MaidVoiceProfile> resolver) {
		lookup = resolver;
	}

	/** Prefer a winning maid, then a losing opponent. Only one speaker per result. */
	public static void result(ServerWorld world, BlockPos pos, Game game, Iterable<UUID> winners,
							  Iterable<UUID> losers, boolean finale) {
		boolean humanLost = hasPlayer(world, losers);
		boolean humanWon = hasPlayer(world, winners);
		if (humanLost && react(world, pos, game, winners, true, finale)) return;
		if (humanWon) react(world, pos, game, losers, false, finale);
	}

	private static boolean hasPlayer(ServerWorld world, Iterable<UUID> team) {
		for (UUID id : team) {
			if (id != null && world.getEntity(id) instanceof ServerPlayerEntity) return true;
		}
		return false;
	}

	private static boolean react(ServerWorld world, BlockPos pos, Game game, Iterable<UUID> team,
								 boolean won, boolean finale) {
		for (UUID id : team) {
			Entity maid = id == null ? null : world.getEntity(id);
			if (maid == null || !maid.isAlive()) continue;
			MaidVoiceProfile profile = lookup.apply(maid);
			if (profile == null) continue;
			boolean business = game == Game.PINGPONG && profile.business;
			Line line = MaidVoiceRules.result(business, won, finale);
			double chance = business ? 0.38 : 0.06 + 0.035 * profile.tier;
			if (line != null && (finale || world.random.nextDouble() < chance)) {
				say(world, pos, game, maid, line, finale);
			}
			return true;
		}
		return false;
	}

	public static void say(ServerWorld world, BlockPos pos, Game game, Entity maid, Line line, boolean finale) {
		if (world.getPlayers().stream().noneMatch(p -> game.volume(p.squaredDistanceTo(maid)) > 0)) return;
		MaidSpeech state = WORLDS.computeIfAbsent(world, w -> new MaidSpeech());
		String venue = game.name() + pos.asLong();
		long now = world.getTime();
		long wait = state.rules.delay(maid.getUuid(), venue, now, finale);
		if (wait > 0) {
			if (finale) state.pending.put(venue, new Pending(maid.getUuid(), game, line, now + wait));
			return;
		}
		if (!finale && state.pending.containsKey(venue)) return;
		state.pending.remove(venue);
		state.play(world, venue, maid, game, line);
	}

	public static void returnedSmash(ServerWorld world, BlockPos pos, Game game, Entity maid, UUID hitter) {
		if (hitter == null || !(world.getEntity(hitter) instanceof ServerPlayerEntity)) return;
		MaidVoiceProfile profile = lookup.apply(maid);
		if (profile == null || (game == Game.PINGPONG && profile.business)) return;
		if (world.random.nextDouble() < 0.06 + 0.035 * profile.tier) say(world, pos, game, maid, Line.TAUNT, false);
	}

	static Text chat(Text name, int id, Line line, String slot) {
		return Text.literal("[").formatted(Formatting.valueOf(MaidVoiceRules.NAME_COLOR))
				.append(name.copy().formatted(Formatting.valueOf(MaidVoiceRules.NAME_COLOR)))
				.append(Text.literal(MaidVoiceRules.idSuffix(id)).formatted(Formatting.valueOf(MaidVoiceRules.ID_COLOR)))
				.append(Text.translatable("voice.ballsports.maid_" + slot).formatted(Formatting.valueOf(line.color)));
	}

	private void play(ServerWorld world, String venue, Entity maid, Game game, Line line) {
		String slot = line.slot(world.random.nextInt(line.count));
		SoundEvent sound = ModSounds.maidLine(slot);
		if (sound == null) return;
		Text chat = chat(maid.getName(), maid.getId(), line, slot);
		boolean heard = false;
		for (ServerPlayerEntity player : world.getPlayers()) {
			float volume = game.volume(player.squaredDistanceTo(maid));
			if (volume <= 0) continue;
			// The two-argument send has a stable name in both mappings. Vanilla passes a null callback.
			ServerCommonNetworkHandler connection = player.networkHandler;
			connection.send(new PlaySoundS2CPacket(Registries.SOUND_EVENT.getEntry(sound),
					SoundCategory.VOICE, maid.getX(), maid.getEyeY(), maid.getZ(), volume, 1F, world.random.nextLong()), null);
			player.sendMessage(chat, false);
			heard = true;
		}
		if (heard) rules.record(maid.getUuid(), venue, world.getTime());
	}

	public static void tick(MinecraftServer server) {
		for (ServerWorld world : server.getWorlds()) {
			MaidSpeech state = WORLDS.get(world);
			if (state == null || state.pending.isEmpty()) continue;
			Iterator<Map.Entry<String, Pending>> it = state.pending.entrySet().iterator();
			while (it.hasNext()) {
				Map.Entry<String, Pending> entry = it.next();
				Pending p = entry.getValue();
				if (world.getTime() < p.due) continue;
				Entity maid = world.getEntity(p.maid);
				if (maid != null && maid.isAlive() && state.rules.delay(p.maid, entry.getKey(), world.getTime(), true) == 0) {
					state.play(world, entry.getKey(), maid, p.game, p.line);
				}
				it.remove();
			}
		}
	}

	private static final class Pending {
		final UUID maid;
		final Game game;
		final Line line;
		final long due;

		Pending(UUID maid, Game game, Line line, long due) {
			this.maid = maid;
			this.game = game;
			this.line = line;
			this.due = due;
		}
	}
}
