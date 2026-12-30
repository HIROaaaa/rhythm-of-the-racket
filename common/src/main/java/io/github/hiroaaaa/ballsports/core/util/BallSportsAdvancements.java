package io.github.hiroaaaa.ballsports.core.util;

import io.github.hiroaaaa.ballsports.BallSportsMod;
import net.minecraft.advancement.AdvancementEntry;
import net.minecraft.advancement.AdvancementProgress;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.Identifier;

import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 模组进度成就触发工具：通过原版 {@code AdvancementTracker} 按标识符授予指定条件，
 * 并基于已完成成就自动判定「方庭全能王」跨玩法进度。
 */
public final class BallSportsAdvancements {

	public static final String ROOT_ID = "root";
	public static final String ALL_ROUNDER_ID = "all_rounder";
	public static final int ALL_ROUNDER_THRESHOLD = 4;

	/**
	 * 参与全能王计数的 10 个互不重叠玩法家族及其成就 ID（不包含乒乓/羽毛球共用的通用成就）。
	 */
	public static final Map<String, List<String>> MODE_FAMILIES;

	static {
		Map<String, List<String>> families = new LinkedHashMap<String, List<String>>();
		families.put("badminton", unmodifiable("badminton_first_serve", "badminton_win"));
		families.put("volleyball", unmodifiable("volleyball_first_action", "volleyball_win", "beach_volleyball_win"));
		families.put("billiards", unmodifiable("billiards_first_pot", "billiards_trick_shot", "billiards_win"));
		families.put("xiangqi", unmodifiable("xiangqi_check", "xiangqi_win"));
		families.put("card", unmodifiable("card_landlord_win", "card_blackjack_win", "card_uno_win"));
		families.put("aeroplane", unmodifiable("aeroplane_first_action", "aeroplane_win"));
		families.put("monopoly", unmodifiable("monopoly_estate", "monopoly_win"));
		families.put("party", unmodifiable("party_first_star", "party_minigame_win", "party_superstar"));
		families.put("mahjong", unmodifiable("mahjong_riichi_or_win", "mahjong_win_match"));
		families.put("spirit_riichi", unmodifiable("spirit_skill_cast", "spirit_riichi_win"));
		MODE_FAMILIES = Collections.unmodifiableMap(families);
	}

	private BallSportsAdvancements() {
	}

	private static List<String> unmodifiable(String... ids) {
		return Collections.unmodifiableList(Arrays.asList(ids));
	}

	public static void grant(ServerPlayerEntity player, String idPath) {
		if (player == null || idPath == null || idPath.isEmpty()) {
			return;
		}
		MinecraftServer server = player.getServer();
		if (server == null) {
			return;
		}
		Identifier id = BallSportsMod.id(idPath);
		AdvancementEntry advancement = server.getAdvancementLoader().get(id);
		if (advancement == null) {
			return;
		}
		if (!ROOT_ID.equals(idPath)) {
			// Ensure the root tab unlocks silently when a player starts with non-pingpong modes.
			grantSingle(player, server, ROOT_ID);
		}
		grantAdvancement(player, advancement);
		if (!ROOT_ID.equals(idPath) && !ALL_ROUNDER_ID.equals(idPath)) {
			checkAndGrantAllRounder(player, server);
		}
	}

	private static void grantSingle(ServerPlayerEntity player, MinecraftServer server, String idPath) {
		AdvancementEntry advancement = server.getAdvancementLoader().get(BallSportsMod.id(idPath));
		if (advancement != null) {
			grantAdvancement(player, advancement);
		}
	}

	private static void grantAdvancement(ServerPlayerEntity player, AdvancementEntry advancement) {
		AdvancementProgress progress = player.getAdvancementTracker().getProgress(advancement);
		if (progress.isDone()) {
			return;
		}
		for (String criterion : progress.getUnobtainedCriteria()) {
			player.getAdvancementTracker().grantCriterion(advancement, criterion);
		}
	}

	private static void checkAndGrantAllRounder(ServerPlayerEntity player, MinecraftServer server) {
		AdvancementEntry allRounder = server.getAdvancementLoader().get(BallSportsMod.id(ALL_ROUNDER_ID));
		if (allRounder == null || player.getAdvancementTracker().getProgress(allRounder).isDone()) {
			return;
		}
		Set<String> completed = new HashSet<String>();
		for (List<String> ids : MODE_FAMILIES.values()) {
			for (int i = 0; i < ids.size(); i++) {
				String advId = ids.get(i);
				AdvancementEntry entry = server.getAdvancementLoader().get(BallSportsMod.id(advId));
				if (entry != null && player.getAdvancementTracker().getProgress(entry).isDone()) {
					completed.add(advId);
				}
			}
		}
		if (qualifiesForAllRounder(completed)) {
			grantAdvancement(player, allRounder);
		}
	}

	/** 统计已完成成就覆盖的不同核心玩法家族数量。 */
	public static int countDistinctGameplayModes(Collection<String> completedIdPaths) {
		if (completedIdPaths == null || completedIdPaths.isEmpty()) {
			return 0;
		}
		int count = 0;
		for (List<String> ids : MODE_FAMILIES.values()) {
			boolean hit = false;
			for (int i = 0; i < ids.size(); i++) {
				if (completedIdPaths.contains(ids.get(i))) {
					hit = true;
					break;
				}
			}
			if (hit) {
				count++;
			}
		}
		return count;
	}

	public static boolean qualifiesForAllRounder(Collection<String> completedIdPaths) {
		return countDistinctGameplayModes(completedIdPaths) >= ALL_ROUNDER_THRESHOLD;
	}

	public static boolean isUnoWinEligible(boolean isUnoGame, int netScore, boolean shoutedInRound) {
		return isUnoGame && netScore > 0 && shoutedInRound;
	}

	public static boolean isAeroplaneFirstAction(int fromPos, int endPos, int die, boolean flyShortcut, int victimsMask) {
		return fromPos < 0 || flyShortcut || victimsMask != 0 || (fromPos >= 0 && die > 0 && endPos - fromPos > die);
	}

	public static boolean isMonopolyEstateAction(int actionCode, int claimCode, int buildBase, int sellBase, int housesAfterBuild) {
		return actionCode == claimCode || (actionCode >= buildBase && actionCode < sellBase && housesAfterBuild >= 5);
	}
}
