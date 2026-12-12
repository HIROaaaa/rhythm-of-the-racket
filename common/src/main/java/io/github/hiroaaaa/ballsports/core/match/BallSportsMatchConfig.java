package io.github.hiroaaaa.ballsports.core.match;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.hiroaaaa.ballsports.BallSportsMod;
import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;
import net.minecraft.network.PacketByteBuf;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * 按 {@link SportType} 隔离保存与读取的比赛全局默认规则配置（{@code config/ballsports-match.json}）。
 *
 * <p>JSON 结构（v3+）：</p>
 * <pre>
 * {
 *   "configVersion": 3,
 *   "sports": {
 *     "pingpong": { ... },
 *     "badminton": { ... }
 *   }
 * }
 * </pre>
 * <p>兼容自动迁移旧版扁平配置：首次读取旧版 JSON 时，自动将旧参数写入所有已注册运动的默认配置并升级写出。</p>
 */
public final class BallSportsMatchConfig {

	public static final String RULE_DISABLE_MAID_GUI_DURING_MATCH = "disable_maid_gui_during_match";
	public static final String RULE_MAHJONG_AI_SPEED_PERCENT = "mahjong_ai_speed_percent";
	public static final String RULE_MAHJONG_MUTE_MAID_VOICE = "mahjong_mute_maid_voice";
	public static final String RULE_MAHJONG_HIDE_SPECTATOR_HANDS = "mahjong_hide_spectator_hands";
	public static final String RULE_MAHJONG_WAGERING_ENABLED = "mahjong_wagering_enabled";
	public static final String RULE_MAHJONG_SCORE_MULTIPLIER_PERCENT = "mahjong_score_multiplier_percent";
	public static final String RULE_MAHJONG_MCR_EIGHT_FAN_MIN = "mahjong_mcr_eight_fan_min";

	private static final int CURRENT_CONFIG_VERSION = 4;
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final Path CONFIG_PATH = BallSportsServices.PLATFORM.configDir().resolve("ballsports-match.json");

	private static final Map<SportType, MatchRuleSettings> SPORT_DEFAULTS =
			new EnumMap<SportType, MatchRuleSettings>(SportType.class);
	private static int billiardsMaidDifficulty = 1;
	private static boolean disableMaidGuiDuringMatch = false;
	private static int mahjongAiActionSpeedPercent =
			io.github.hiroaaaa.ballsports.mahjong.core.engine.MahjongRuleSettings.DEFAULT_AI_ACTION_SPEED_PERCENT;
	private static boolean mahjongDefaultMuteMaidVoice = true;
	private static boolean mahjongDefaultHideSpectatorHands = false;
	private static boolean mahjongWageringEnabled = false;
	private static int mahjongScoreMultiplierPercent =
			io.github.hiroaaaa.ballsports.mahjong.core.engine.MahjongRuleSettings.DEFAULT_SCORE_MULTIPLIER_PERCENT;
	private static boolean mahjongMcrEightFanMin =
			io.github.hiroaaaa.ballsports.mahjong.core.engine.MahjongRuleSettings.DEFAULT_MCR_EIGHT_FAN_MIN;
	private static boolean loaded = false;

	static {
		resetToBuiltinDefaults();
	}

	private BallSportsMatchConfig() {
	}

	private static void resetToBuiltinDefaults() {
		SportType[] sports = SportType.values();
		for (int i = 0; i < sports.length; i++) {
			SPORT_DEFAULTS.put(sports[i], MatchRuleSettings.createDefaultFor(sports[i]));
		}
		disableMaidGuiDuringMatch = false;
		billiardsMaidDifficulty = 1;
		mahjongAiActionSpeedPercent = io.github.hiroaaaa.ballsports.mahjong.core.engine.MahjongRuleSettings.DEFAULT_AI_ACTION_SPEED_PERCENT;
		mahjongDefaultMuteMaidVoice = true;
		mahjongDefaultHideSpectatorHands = false;
		mahjongWageringEnabled = false;
		mahjongScoreMultiplierPercent = io.github.hiroaaaa.ballsports.mahjong.core.engine.MahjongRuleSettings.DEFAULT_SCORE_MULTIPLIER_PERCENT;
		mahjongMcrEightFanMin = io.github.hiroaaaa.ballsports.mahjong.core.engine.MahjongRuleSettings.DEFAULT_MCR_EIGHT_FAN_MIN;
	}

	private static MatchRuleSettings profile(SportType sport) {
		SportType key = sport != null ? sport : SportType.PINGPONG;
		MatchRuleSettings s = SPORT_DEFAULTS.get(key);
		if (s == null) {
			s = MatchRuleSettings.createDefaultFor(key);
			SPORT_DEFAULTS.put(key, s);
		}
		return s;
	}

	public static synchronized void load() {
		resetToBuiltinDefaults();
		boolean shouldSaveUpgrade = false;
		if (Files.exists(CONFIG_PATH)) {
			try (BufferedReader reader = Files.newBufferedReader(CONFIG_PATH, StandardCharsets.UTF_8)) {
				JsonElement parsed = JsonParser.parseReader(reader);
				if (parsed != null && parsed.isJsonObject()) {
					JsonObject root = parsed.getAsJsonObject();
					int version = root.has("configVersion") ? root.get("configVersion").getAsInt() : 1;
					if (root.has("sports") && root.get("sports").isJsonObject()) {
						JsonObject sportsObj = root.getAsJsonObject("sports");
						SportType[] sports = SportType.values();
						for (int i = 0; i < sports.length; i++) {
							SportType st = sports[i];
							MatchRuleSettings settings = MatchRuleSettings.createDefaultFor(st);
							if (sportsObj.has(st.pathName) && sportsObj.get(st.pathName).isJsonObject()) {
								readSettingsObject(sportsObj.getAsJsonObject(st.pathName), settings);
								if (version < CURRENT_CONFIG_VERSION) {
									migrateLegacyThirtySecondDefaults(settings);
								}
							} else {
								shouldSaveUpgrade = true;
							}
							SPORT_DEFAULTS.put(st, settings);
						}
						if (version < CURRENT_CONFIG_VERSION) {
							shouldSaveUpgrade = true;
						}
					} else {
						migrateLegacyFlatJson(root, version);
						shouldSaveUpgrade = true;
					}
					if (root.has("disableMaidGuiDuringMatch")) {
						disableMaidGuiDuringMatch = readBoolOr(root, "disableMaidGuiDuringMatch", false);
					}
					billiardsMaidDifficulty = Math.max(0, Math.min(4, readIntOr(root, "billiardsMaidDifficulty", 1)));
					if (root.has("mahjong") && root.get("mahjong").isJsonObject()) {
						JsonObject mj = root.getAsJsonObject("mahjong");
						mahjongAiActionSpeedPercent = io.github.hiroaaaa.ballsports.mahjong.core.engine.MahjongRuleSettings
								.clampAiActionSpeedPercent(readIntOr(mj, "aiActionSpeedPercent",
										io.github.hiroaaaa.ballsports.mahjong.core.engine.MahjongRuleSettings.DEFAULT_AI_ACTION_SPEED_PERCENT));
						mahjongDefaultMuteMaidVoice = readBoolOr(mj, "muteMaidVoice", true);
						mahjongDefaultHideSpectatorHands = readBoolOr(mj, "hideHandsFromSpectators", false);
						mahjongWageringEnabled = readBoolOr(mj, "wageringEnabled", false);
						mahjongScoreMultiplierPercent = io.github.hiroaaaa.ballsports.mahjong.core.engine.MahjongRuleSettings
								.normalizeScoreMultiplierPercent(readIntOr(mj, "scoreMultiplierPercent",
										io.github.hiroaaaa.ballsports.mahjong.core.engine.MahjongRuleSettings.DEFAULT_SCORE_MULTIPLIER_PERCENT));
						mahjongMcrEightFanMin = readBoolOr(mj, "mcrEightFanMin",
								io.github.hiroaaaa.ballsports.mahjong.core.engine.MahjongRuleSettings.DEFAULT_MCR_EIGHT_FAN_MIN);
					}
				}
			} catch (Exception e) {
				BallSportsMod.LOGGER.warn("[ballsports] 读取比赛全局配置失败，使用默认值", e);
			}
		} else {
			shouldSaveUpgrade = true;
		}
		loaded = true;
		if (shouldSaveUpgrade) {
			save();
		}
	}

	/** 仅当来自旧版配置版本（< v4）时，将遗留默认 30 秒分别平滑迁移为 10 秒；升级至 v4 后手动设置的 30 秒将被永久保留。 */
	private static void migrateLegacyThirtySecondDefaults(MatchRuleSettings settings) {
		if (settings.getGameBreakSwitchSeconds() == 30) {
			settings.setGameBreakSwitchSeconds(MatchRuleSettings.DEFAULT_SIDE_SWITCH_SECONDS);
		}
		if (settings.getMidGameSwitchSeconds() == 30) {
			settings.setMidGameSwitchSeconds(MatchRuleSettings.DEFAULT_SIDE_SWITCH_SECONDS);
		}
	}

	private static void migrateLegacyFlatJson(JsonObject root, int version) {
		int gb = readIntOr(root, "defaultGameBreakSwitchSeconds", MatchRuleSettings.DEFAULT_SIDE_SWITCH_SECONDS);
		int mg = readIntOr(root, "defaultMidGameSwitchSeconds", MatchRuleSettings.DEFAULT_SIDE_SWITCH_SECONDS);
		if (version < CURRENT_CONFIG_VERSION) {
			if (gb == 30) {
				gb = MatchRuleSettings.DEFAULT_SIDE_SWITCH_SECONDS;
			}
			if (mg == 30) {
				mg = MatchRuleSettings.DEFAULT_SIDE_SWITCH_SECONDS;
			}
		}
		int prep = readIntOr(root, "defaultMatchStartPrepSeconds", MatchRuleSettings.DEFAULT_START_PREP_SECONDS);
		boolean stam = readBoolOr(root, "defaultStaminaEnabled", true);
		int drain = readIntOr(root, "defaultStaminaDrainPercent", MatchRuleSettings.DEFAULT_STAMINA_DRAIN_PERCENT);

		SportType[] sports = SportType.values();
		for (int i = 0; i < sports.length; i++) {
			SportType st = sports[i];
			MatchRuleSettings settings = MatchRuleSettings.createDefaultFor(st);
			settings.setGameBreakSwitchSeconds(gb);
			settings.setMidGameSwitchSeconds(mg);
			settings.setMatchStartPrepSeconds(prep);
			settings.setStaminaEnabled(stam);
			settings.setStaminaDrainPercent(drain);
			settings.setRefillStaminaBetweenGames(false);
			SPORT_DEFAULTS.put(st, settings);
		}
	}

	private static int readIntOr(JsonObject obj, String key, int defVal) {
		try {
			return obj.has(key) ? obj.get(key).getAsInt() : defVal;
		} catch (Exception ignored) {
			return defVal;
		}
	}

	private static boolean readBoolOr(JsonObject obj, String key, boolean defVal) {
		try {
			return obj.has(key) ? obj.get(key).getAsBoolean() : defVal;
		} catch (Exception ignored) {
			return defVal;
		}
	}

	private static void readSettingsObject(JsonObject obj, MatchRuleSettings target) {
		List<MatchRuleOption> all = MatchRuleRegistry.allOptions();
		for (int i = 0; i < all.size(); i++) {
			MatchRuleOption opt = all.get(i);
			if (!obj.has(opt.id)) {
				continue;
			}
			try {
				if (opt.isIntKind()) {
					opt.setInt(target, obj.get(opt.id).getAsInt());
				} else {
					opt.setBoolean(target, obj.get(opt.id).getAsBoolean());
				}
			} catch (Exception ignored) {
			}
		}
	}

	public static synchronized void save() {
		JsonObject root = new JsonObject();
		root.addProperty("billiardsMaidDifficulty", billiardsMaidDifficulty);
		root.addProperty("configVersion", CURRENT_CONFIG_VERSION);
		JsonObject sportsObj = new JsonObject();
		SportType[] sports = SportType.values();
		for (int i = 0; i < sports.length; i++) {
			SportType st = sports[i];
			MatchRuleSettings settings = profile(st);
			JsonObject sObj = new JsonObject();
			List<MatchRuleOption> opts = MatchRuleRegistry.optionsForSport(st);
			for (int j = 0; j < opts.size(); j++) {
				MatchRuleOption opt = opts.get(j);
				if (opt.isIntKind()) {
					sObj.addProperty(opt.id, opt.getInt(settings));
				} else {
					sObj.addProperty(opt.id, opt.getBoolean(settings));
				}
			}
			sportsObj.add(st.pathName, sObj);
		}
		root.add("sports", sportsObj);
		root.addProperty("disableMaidGuiDuringMatch", disableMaidGuiDuringMatch);
		JsonObject mjObj = new JsonObject();
		mjObj.addProperty("aiActionSpeedPercent", mahjongAiActionSpeedPercent);
		mjObj.addProperty("muteMaidVoice", mahjongDefaultMuteMaidVoice);
		mjObj.addProperty("hideHandsFromSpectators", mahjongDefaultHideSpectatorHands);
		mjObj.addProperty("wageringEnabled", mahjongWageringEnabled);
		mjObj.addProperty("scoreMultiplierPercent", mahjongScoreMultiplierPercent);
		mjObj.addProperty("mcrEightFanMin", mahjongMcrEightFanMin);
		root.add("mahjong", mjObj);
		try {
			Files.createDirectories(CONFIG_PATH.getParent());
			try (BufferedWriter writer = Files.newBufferedWriter(CONFIG_PATH, StandardCharsets.UTF_8)) {
				GSON.toJson(root, writer);
			}
		} catch (Exception e) {
			BallSportsMod.LOGGER.warn("[ballsports] 保存比赛全局配置失败", e);
		}
	}

	public static synchronized void reloadFromDisk() {
		loaded = false;
		load();
	}

	public static synchronized int getBilliardsMaidDifficulty() {
		ensureLoaded();
		return billiardsMaidDifficulty;
	}

	public static synchronized void setBilliardsMaidDifficulty(int difficulty) {
		ensureLoaded();
		billiardsMaidDifficulty = Math.max(0, Math.min(4, difficulty));
		save();
	}

	private static void ensureLoaded() {
		if (!loaded) {
			load();
		}
	}

	public static synchronized MatchRuleSettings defaultsCopy() {
		return defaultsCopy(SportType.PINGPONG);
	}

	public static synchronized MatchRuleSettings defaultsCopy(SportType sport) {
		ensureLoaded();
		return profile(sport).copy();
	}

	public static synchronized int getDefaultGameBreakSwitchSeconds(SportType sport) {
		ensureLoaded();
		return profile(sport).getGameBreakSwitchSeconds();
	}

	public static synchronized int getDefaultMidGameSwitchSeconds(SportType sport) {
		ensureLoaded();
		return profile(sport).getMidGameSwitchSeconds();
	}

	public static synchronized int getDefaultMatchStartPrepSeconds(SportType sport) {
		ensureLoaded();
		return profile(sport).getMatchStartPrepSeconds();
	}

	public static synchronized int getDefaultStaminaDrainPercent() {
		return getDefaultStaminaDrainPercent(SportType.PINGPONG);
	}

	public static synchronized int getDefaultStaminaDrainPercent(SportType sport) {
		ensureLoaded();
		return profile(sport).getStaminaDrainPercent();
	}

	public static synchronized int getDefaultRuleInt(String ruleId) {
		return getDefaultRuleInt(SportType.PINGPONG, ruleId);
	}

	public static synchronized int getDefaultRuleInt(SportType sport, String ruleId) {
		ensureLoaded();
		MatchRuleOption opt = MatchRuleRegistry.byId(ruleId);
		return opt != null ? opt.getInt(profile(sport)) : 0;
	}

	public static synchronized boolean setDefaultRuleInt(String ruleId, int value) {
		ensureLoaded();
		SportType[] sports = SportType.values();
		boolean changed = false;
		for (int i = 0; i < sports.length; i++) {
			if (profile(sports[i]).applyOptionInt(ruleId, value)) {
				changed = true;
			}
		}
		if (changed) {
			save();
		}
		return changed;
	}

	public static synchronized boolean setDefaultRuleInt(SportType sport, String ruleId, int value) {
		ensureLoaded();
		if (!profile(sport).applyOptionInt(ruleId, value)) {
			return false;
		}
		save();
		return true;
	}

	public static synchronized int stepDefaultRule(SportType sport, String ruleId, int direction) {
		ensureLoaded();
		MatchRuleOption opt = MatchRuleRegistry.byId(ruleId);
		if (opt == null) {
			return 0;
		}
		MatchRuleSettings s = profile(sport);
		s.stepOption(ruleId, direction);
		save();
		return opt.getInt(s);
	}

	public static synchronized int stepDefaultRule(String ruleId, int direction) {
		return stepDefaultRule(SportType.PINGPONG, ruleId, direction);
	}

	public static synchronized void writeAllToBuf(PacketByteBuf buf) {
		ensureLoaded();
		SportType[] sports = SportType.values();
		buf.writeVarInt(sports.length);
		for (int i = 0; i < sports.length; i++) {
			SportType st = sports[i];
			buf.writeVarInt(st.id);
			profile(st).writeToBuf(buf);
		}
		buf.writeBoolean(disableMaidGuiDuringMatch);
		buf.writeVarInt(mahjongAiActionSpeedPercent);
		buf.writeBoolean(mahjongDefaultMuteMaidVoice);
		buf.writeBoolean(mahjongDefaultHideSpectatorHands);
		buf.writeBoolean(mahjongWageringEnabled);
		buf.writeVarInt(mahjongScoreMultiplierPercent);
		buf.writeBoolean(mahjongMcrEightFanMin);
	}

	public static synchronized void readAllFromBuf(PacketByteBuf buf) {
		int count = buf.readVarInt();
		for (int i = 0; i < count; i++) {
			SportType st = SportType.byId(buf.readVarInt());
			MatchRuleSettings s = MatchRuleSettings.createDefaultFor(st);
			s.readFromBuf(buf);
			SPORT_DEFAULTS.put(st, s);
		}
		if (buf.isReadable()) {
			disableMaidGuiDuringMatch = buf.readBoolean();
		}
		if (buf.isReadable()) {
			mahjongAiActionSpeedPercent = io.github.hiroaaaa.ballsports.mahjong.core.engine.MahjongRuleSettings
					.clampAiActionSpeedPercent(buf.readVarInt());
		}
		if (buf.isReadable()) {
			mahjongDefaultMuteMaidVoice = buf.readBoolean();
		}
		if (buf.isReadable()) {
			mahjongDefaultHideSpectatorHands = buf.readBoolean();
		}
		if (buf.isReadable()) {
			mahjongWageringEnabled = buf.readBoolean();
		}
		if (buf.isReadable()) {
			mahjongScoreMultiplierPercent = io.github.hiroaaaa.ballsports.mahjong.core.engine.MahjongRuleSettings
					.normalizeScoreMultiplierPercent(buf.readVarInt());
		}
		if (buf.isReadable()) {
			mahjongMcrEightFanMin = buf.readBoolean();
		}
		loaded = true;
	}

	public static synchronized boolean isDisableMaidGuiDuringMatch() {
		ensureLoaded();
		return disableMaidGuiDuringMatch;
	}

	public static synchronized void setDisableMaidGuiDuringMatch(boolean disabled) {
		ensureLoaded();
		disableMaidGuiDuringMatch = disabled;
		save();
	}

	public static synchronized int getMahjongAiActionSpeedPercent() {
		ensureLoaded();
		return mahjongAiActionSpeedPercent;
	}

	public static synchronized void setMahjongAiActionSpeedPercent(int percent) {
		ensureLoaded();
		mahjongAiActionSpeedPercent = io.github.hiroaaaa.ballsports.mahjong.core.engine.MahjongRuleSettings
				.clampAiActionSpeedPercent(percent);
		save();
	}

	public static synchronized boolean isMahjongDefaultMuteMaidVoice() {
		ensureLoaded();
		return mahjongDefaultMuteMaidVoice;
	}

	public static synchronized void setMahjongDefaultMuteMaidVoice(boolean muted) {
		ensureLoaded();
		mahjongDefaultMuteMaidVoice = muted;
		save();
	}

	public static synchronized boolean isMahjongDefaultHideSpectatorHands() {
		ensureLoaded();
		return mahjongDefaultHideSpectatorHands;
	}

	public static synchronized void setMahjongDefaultHideSpectatorHands(boolean hidden) {
		ensureLoaded();
		mahjongDefaultHideSpectatorHands = hidden;
		save();
	}

	public static synchronized boolean isMahjongWageringEnabled() {
		ensureLoaded();
		return mahjongWageringEnabled;
	}

	public static synchronized void setMahjongWageringEnabled(boolean enabled) {
		ensureLoaded();
		mahjongWageringEnabled = enabled;
		save();
	}

	public static synchronized int getMahjongScoreMultiplierPercent() {
		ensureLoaded();
		return mahjongScoreMultiplierPercent;
	}

	public static synchronized void setMahjongScoreMultiplierPercent(int percent) {
		ensureLoaded();
		mahjongScoreMultiplierPercent = io.github.hiroaaaa.ballsports.mahjong.core.engine.MahjongRuleSettings
				.normalizeScoreMultiplierPercent(percent);
		save();
	}

	public static synchronized boolean isMahjongMcrEightFanMin() {
		ensureLoaded();
		return mahjongMcrEightFanMin;
	}

	public static synchronized void setMahjongMcrEightFanMin(boolean enabled) {
		ensureLoaded();
		mahjongMcrEightFanMin = enabled;
		save();
	}

	/**
	 * 统一处理全局扩展配置（比赛中禁开女仆 GUI + 麻将全局默认项）。返回 true 表示已识别并处理。
	 */
	public static synchronized boolean applyGlobalExtRule(String ruleId, boolean isStep, int valueOrDir) {
		if (RULE_DISABLE_MAID_GUI_DURING_MATCH.equals(ruleId)) {
			ensureLoaded();
			disableMaidGuiDuringMatch = isStep ? !disableMaidGuiDuringMatch : (valueOrDir != 0);
			save();
			return true;
		}
		if (RULE_MAHJONG_AI_SPEED_PERCENT.equals(ruleId)) {
			ensureLoaded();
			if (isStep) {
				int step = io.github.hiroaaaa.ballsports.mahjong.core.engine.MahjongRuleSettings.AI_ACTION_SPEED_STEP_PERCENT;
				int next = mahjongAiActionSpeedPercent + (valueOrDir >= 0 ? step : -step);
				mahjongAiActionSpeedPercent = io.github.hiroaaaa.ballsports.mahjong.core.engine.MahjongRuleSettings
						.clampAiActionSpeedPercent(next);
			} else {
				mahjongAiActionSpeedPercent = io.github.hiroaaaa.ballsports.mahjong.core.engine.MahjongRuleSettings
						.clampAiActionSpeedPercent(valueOrDir);
			}
			save();
			return true;
		}
		if (RULE_MAHJONG_MUTE_MAID_VOICE.equals(ruleId)) {
			ensureLoaded();
			mahjongDefaultMuteMaidVoice = isStep ? !mahjongDefaultMuteMaidVoice : (valueOrDir != 0);
			save();
			return true;
		}
		if (RULE_MAHJONG_HIDE_SPECTATOR_HANDS.equals(ruleId)) {
			ensureLoaded();
			mahjongDefaultHideSpectatorHands = isStep ? !mahjongDefaultHideSpectatorHands : (valueOrDir != 0);
			save();
			return true;
		}
		if (RULE_MAHJONG_WAGERING_ENABLED.equals(ruleId)) {
			ensureLoaded();
			mahjongWageringEnabled = isStep ? !mahjongWageringEnabled : (valueOrDir != 0);
			save();
			return true;
		}
		if (RULE_MAHJONG_SCORE_MULTIPLIER_PERCENT.equals(ruleId)) {
			ensureLoaded();
			if (isStep) {
				mahjongScoreMultiplierPercent = io.github.hiroaaaa.ballsports.mahjong.core.engine.MahjongRuleSettings
						.stepScoreMultiplierPercent(mahjongScoreMultiplierPercent, valueOrDir, false);
			} else {
				mahjongScoreMultiplierPercent = io.github.hiroaaaa.ballsports.mahjong.core.engine.MahjongRuleSettings
						.normalizeScoreMultiplierPercent(valueOrDir);
			}
			save();
			return true;
		}
		if (RULE_MAHJONG_MCR_EIGHT_FAN_MIN.equals(ruleId)) {
			ensureLoaded();
			mahjongMcrEightFanMin = isStep ? !mahjongMcrEightFanMin : (valueOrDir != 0);
			save();
			return true;
		}
		return false;
	}
}
