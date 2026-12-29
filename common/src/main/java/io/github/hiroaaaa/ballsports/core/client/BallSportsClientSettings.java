package io.github.hiroaaaa.ballsports.core.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import io.github.hiroaaaa.ballsports.BallSportsMod;
import io.github.hiroaaaa.ballsports.core.net.ModNetworking;
import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * 模组客户端独立设置（保存在 config/ballsports-client.json，按每个玩家客户端独立生效）。
 */
public final class BallSportsClientSettings {

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	public static final class Data {
		public boolean serveMode = true;
		public boolean autoHandSwitch = true;
		public boolean autoTilt = true;
		public boolean autoSideStrafe = true;
		public boolean autoPower = false;
		public int paddleSpeedLevel = 1;
		public int badmintonSpeedLevel = 2;
		public boolean enableVolleyballGlow = false;
		public boolean enableVolleyballDiveSave = true;
		public boolean showStaminaHud = true;
		public boolean pingPongBallTrailEnabled = false;
		public boolean baseballHudTrajectory = true;
		public boolean baseballWorldTrajectory = false;
		public boolean pingPongHitParticlesEnabled = false;
		public boolean mahjongParticleEffectsEnabled = true;
		public boolean mahjongVoiceEnabled = true;
		public boolean billiardsAimGuideEnabled = false;
		public int billiardsMaidDifficulty = 1;
		public boolean soccerGoalCloseupEnabled = true;
		public boolean soccerGoalCloseupSlowMoEnabled = true;
		public boolean hockeyGoalCloseupEnabled = true;
		public boolean hockeyGoalCloseupSlowMoEnabled = true;
		public boolean soccerTeammateGlowEnabled = true;
		public boolean tableRenderCullingEnabled = true;
		public double tableRenderCullingMultiplier = 1.0D;
		public boolean hideThirdPartyHudInGame = true;
		public java.util.List<String> thirdPartyHudAllowNamespaces = new java.util.ArrayList<String>();
		public String maidDialogueDisplayMode = MaidDialogueDisplayMode.Mode.DEFAULT.name();
		public int maidVoiceFrequency = io.github.hiroaaaa.ballsports.core.match.MaidVoiceFrequency.DEFAULT_PERCENT;
		public java.util.Map<String, Double> ysmSeatYOffsets = new java.util.LinkedHashMap<String, Double>();

		public void toggleGlow() {
			enableVolleyballGlow = !enableVolleyballGlow;
		}

		public void toggleDive() {
			enableVolleyballDiveSave = !enableVolleyballDiveSave;
		}

		public boolean trajectory(boolean world) {
			return world ? baseballWorldTrajectory : baseballHudTrajectory;
		}

		public void toggleTrajectory(boolean world) {
			if (world) baseballWorldTrajectory = !baseballWorldTrajectory;
			else baseballHudTrajectory = !baseballHudTrajectory;
		}
	}

	private static Data data = new Data();
	private static volatile java.util.Set<String> cachedHudAllowNamespaces = java.util.Collections.emptySet();
	static Runnable onDiveDisabled = () -> {};
	static Runnable onSoccerCloseupDisabled = () -> {};
	static Runnable onSoccerSlowMoDisabled = () -> {};
	private static volatile Runnable onHockeyCloseupDisabled = () -> {};
	private static volatile Runnable onHockeySlowMoDisabled = () -> {};

	public static void setHockeyCloseupCallbacks(Runnable onDisabled, Runnable onSlowMoDisabled) {
		onHockeyCloseupDisabled = onDisabled != null ? onDisabled : () -> {};
		onHockeySlowMoDisabled = onSlowMoDisabled != null ? onSlowMoDisabled : () -> {};
	}

	private BallSportsClientSettings() {
	}

	private static Path configPath() {
		return BallSportsServices.PLATFORM != null
				? BallSportsServices.PLATFORM.configDir().resolve("ballsports-client.json")
				: null;
	}

	public static void load() {
		Path path = configPath();
		if (path == null) {
			return;
		}
		if (Files.exists(path)) {
			try (BufferedReader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
				Data loaded = GSON.fromJson(reader, Data.class);
				if (loaded != null) {
					loaded.ysmSeatYOffsets = io.github.hiroaaaa.ballsports.core.util.YsmSeatOffsetConfig.sanitize(loaded.ysmSeatYOffsets);
					if (loaded.thirdPartyHudAllowNamespaces == null) {
						loaded.thirdPartyHudAllowNamespaces = new java.util.ArrayList<String>();
					}
					loaded.maidDialogueDisplayMode =
							MaidDialogueDisplayMode.Mode.parseOrDefault(loaded.maidDialogueDisplayMode).name();
					loaded.maidVoiceFrequency =
							io.github.hiroaaaa.ballsports.core.match.MaidVoiceFrequency.normalize(loaded.maidVoiceFrequency);
					data = loaded;
				}
			} catch (Exception e) {
				BallSportsMod.LOGGER.warn("[ballsports] 读取客户端配置失败，使用默认值", e);
			}
		} else {
			save();
		}
		cachedHudAllowNamespaces = ThirdPartyHudSuppressor.normalizeAllowNamespaces(data.thirdPartyHudAllowNamespaces);
		io.github.hiroaaaa.ballsports.core.util.YsmSeatOffsetConfig.setOverrides(data.ysmSeatYOffsets);
	}

	public static void save() {
		Path path = configPath();
		if (path == null) {
			return;
		}
		try {
			Files.createDirectories(path.getParent());
			try (BufferedWriter writer = Files.newBufferedWriter(path, StandardCharsets.UTF_8)) {
				GSON.toJson(data, writer);
			}
		} catch (Exception e) {
			BallSportsMod.LOGGER.warn("[ballsports] 保存客户端配置失败", e);
		}
	}

	public static void syncToServerIfConnected() {
		if (net.minecraft.client.MinecraftClient.getInstance().getNetworkHandler() != null) {
			ModNetworking.sendPlayerSettings(
					data.serveMode,
					data.autoHandSwitch,
					data.autoTilt,
					data.autoSideStrafe,
					data.autoPower,
					data.paddleSpeedLevel,
					data.showStaminaHud,
					data.badmintonSpeedLevel,
					getMaidVoiceFrequency());
		}
	}

	public static boolean isServeMode() {
		return data.serveMode;
	}

	public static void toggleServeMode() {
		data.serveMode = !data.serveMode;
		save();
		syncToServerIfConnected();
	}

	public static boolean isAutoHandSwitch() {
		return data.autoHandSwitch;
	}

	public static void toggleAutoHandSwitch() {
		data.autoHandSwitch = !data.autoHandSwitch;
		save();
		syncToServerIfConnected();
	}

	public static boolean isAutoTilt() {
		return data.autoTilt;
	}

	public static void toggleAutoTilt() {
		data.autoTilt = !data.autoTilt;
		save();
		syncToServerIfConnected();
	}

	public static boolean isAutoSideStrafe() {
		return data.autoSideStrafe;
	}

	public static void toggleAutoSideStrafe() {
		data.autoSideStrafe = !data.autoSideStrafe;
		save();
		syncToServerIfConnected();
	}

	public static boolean isAutoPower() {
		return data.autoPower;
	}

	public static void toggleAutoPower() {
		data.autoPower = !data.autoPower;
		save();
		syncToServerIfConnected();
	}

	public static int getPaddleSpeedLevel() {
		return Math.max(0, Math.min(4, data.paddleSpeedLevel));
	}

	public static void cyclePaddleSpeedLevel() {
		data.paddleSpeedLevel = (getPaddleSpeedLevel() + 1) % 5;
		save();
		syncToServerIfConnected();
	}

	public static boolean volleyballGlow() {
		return data.enableVolleyballGlow;
	}

	public static void toggleVolleyballGlow() {
		data.toggleGlow();
		save();
	}

	public static boolean diveEnabled() {
		return data.enableVolleyballDiveSave;
	}

	public static void toggleDive() {
		data.toggleDive();
		if (!diveEnabled()) onDiveDisabled.run();
		save();
	}

	public static boolean isShowStaminaHud() {
		return data.showStaminaHud;
	}

	public static void toggleShowStaminaHud() {
		data.showStaminaHud = !data.showStaminaHud;
		save();
		syncToServerIfConnected();
	}

	public static boolean baseballTrajectory(boolean world) {
		return data.trajectory(world);
	}

	public static void toggleBaseballTrajectory(boolean world) {
		data.toggleTrajectory(world);
		save();
	}

	public static boolean isPingPongBallTrailEnabled() {
		return data.pingPongBallTrailEnabled;
	}

	public static void togglePingPongBallTrail() {
		data.pingPongBallTrailEnabled = !data.pingPongBallTrailEnabled;
		save();
	}

	public static boolean isPingPongHitParticlesEnabled() {
		return data.pingPongHitParticlesEnabled;
	}

	public static void togglePingPongHitParticles() {
		data.pingPongHitParticlesEnabled = !data.pingPongHitParticlesEnabled;
		save();
	}

	public static boolean isMahjongParticleEffectsEnabled() {
		return data.mahjongParticleEffectsEnabled;
	}

	public static void toggleMahjongParticleEffects() {
		data.mahjongParticleEffectsEnabled = !data.mahjongParticleEffectsEnabled;
		save();
	}

	public static boolean isMahjongVoiceEnabled() {
		return data.mahjongVoiceEnabled;
	}

	public static void toggleMahjongVoiceEnabled() {
		data.mahjongVoiceEnabled = !data.mahjongVoiceEnabled;
		save();
	}

	public static int getBadmintonSpeedLevel() {
		return Math.max(0, Math.min(10, data.badmintonSpeedLevel));
	}

	public static void cycleBadmintonSpeedLevel() {
		data.badmintonSpeedLevel = (getBadmintonSpeedLevel() + 1) % 11;
		save();
		syncToServerIfConnected();
	}

	public static boolean isBilliardsAimGuideEnabled() {
		return data.billiardsAimGuideEnabled;
	}

	public static void toggleBilliardsAimGuideEnabled() {
		data.billiardsAimGuideEnabled = !data.billiardsAimGuideEnabled;
		save();
	}

	public static void setBilliardsAimGuideEnabled(boolean enabled) {
		data.billiardsAimGuideEnabled = enabled;
		save();
	}

	public static int getBilliardsMaidDifficulty() {
		return Math.max(0, Math.min(4, data.billiardsMaidDifficulty));
	}

	public static void setBilliardsMaidDifficulty(int difficulty) {
		data.billiardsMaidDifficulty = Math.max(0, Math.min(4, difficulty));
		save();
	}

	public static boolean isSoccerGoalCloseupEnabled() {
		return data.soccerGoalCloseupEnabled;
	}

	public static void setSoccerGoalCloseupEnabled(boolean enabled) {
		data.soccerGoalCloseupEnabled = enabled;
		if (!enabled) {
			onSoccerCloseupDisabled.run();
		}
		save();
	}

	public static void toggleSoccerGoalCloseupEnabled() {
		setSoccerGoalCloseupEnabled(!data.soccerGoalCloseupEnabled);
	}

	public static boolean isSoccerGoalCloseupSlowMoEnabled() {
		return data.soccerGoalCloseupSlowMoEnabled;
	}

	public static void setSoccerGoalCloseupSlowMoEnabled(boolean enabled) {
		data.soccerGoalCloseupSlowMoEnabled = enabled;
		if (!enabled) onSoccerSlowMoDisabled.run();
		save();
	}

	public static void toggleSoccerGoalCloseupSlowMoEnabled() {
		setSoccerGoalCloseupSlowMoEnabled(!data.soccerGoalCloseupSlowMoEnabled);
	}

	public static boolean isHockeyGoalCloseupEnabled() {
		return data.hockeyGoalCloseupEnabled;
	}

	public static void setHockeyGoalCloseupEnabled(boolean enabled) {
		data.hockeyGoalCloseupEnabled = enabled;
		if (!enabled) {
			onHockeyCloseupDisabled.run();
		}
		save();
	}

	public static void toggleHockeyGoalCloseupEnabled() {
		setHockeyGoalCloseupEnabled(!data.hockeyGoalCloseupEnabled);
	}

	public static boolean isHockeyGoalCloseupSlowMoEnabled() {
		return data.hockeyGoalCloseupSlowMoEnabled;
	}

	public static void setHockeyGoalCloseupSlowMoEnabled(boolean enabled) {
		data.hockeyGoalCloseupSlowMoEnabled = enabled;
		if (!enabled) {
			onHockeySlowMoDisabled.run();
		}
		save();
	}

	public static void toggleHockeyGoalCloseupSlowMoEnabled() {
		setHockeyGoalCloseupSlowMoEnabled(!data.hockeyGoalCloseupSlowMoEnabled);
	}

	public static boolean isSoccerTeammateGlowEnabled() {
		return data.soccerTeammateGlowEnabled;
	}

	public static void setSoccerTeammateGlowEnabled(boolean enabled) {
		data.soccerTeammateGlowEnabled = enabled;
		save();
	}

	public static void toggleSoccerTeammateGlowEnabled() {
		setSoccerTeammateGlowEnabled(!data.soccerTeammateGlowEnabled);
	}

	private static final double[] CULLING_PRESETS = {0.75D, 1.0D, 1.5D, 2.0D, 3.0D};

	public static boolean isTableCullingEnabled() {
		return data.tableRenderCullingEnabled;
	}

	public static void toggleTableCullingEnabled() {
		data.tableRenderCullingEnabled = !data.tableRenderCullingEnabled;
		save();
	}

	public static double getTableCullingMultiplier() {
		return TableRenderCulling.sanitizeMultiplier(data.tableRenderCullingMultiplier);
	}

	public static void setTableCullingMultiplier(double multiplier) {
		data.tableRenderCullingMultiplier = TableRenderCulling.sanitizeMultiplier(multiplier);
		save();
	}

	public static void cycleTableCullingMultiplier() {
		double current = getTableCullingMultiplier();
		int nextIdx = 0;
		for (int i = 0; i < CULLING_PRESETS.length; i++) {
			if (current < CULLING_PRESETS[i] - 0.01D) {
				nextIdx = i;
				break;
			}
		}
		data.tableRenderCullingMultiplier = CULLING_PRESETS[nextIdx];
		save();
	}

	public static boolean isHideThirdPartyHudInGame() {
		return data.hideThirdPartyHudInGame;
	}

	public static void toggleHideThirdPartyHudInGame() {
		data.hideThirdPartyHudInGame = !data.hideThirdPartyHudInGame;
		save();
	}

	public static java.util.Set<String> getThirdPartyHudAllowNamespaces() {
		return cachedHudAllowNamespaces;
	}

	public static void setThirdPartyHudAllowNamespaces(java.util.Collection<String> namespaces) {
		java.util.Set<String> normalized = ThirdPartyHudSuppressor.normalizeAllowNamespaces(namespaces);
		data.thirdPartyHudAllowNamespaces = new java.util.ArrayList<String>(normalized);
		cachedHudAllowNamespaces = normalized;
		save();
	}

	public static MaidDialogueDisplayMode.Mode getMaidDialogueDisplayMode() {
		return MaidDialogueDisplayMode.Mode.parseOrDefault(data.maidDialogueDisplayMode);
	}

	public static void setMaidDialogueDisplayMode(MaidDialogueDisplayMode.Mode mode) {
		MaidDialogueDisplayMode.Mode safe = mode == null ? MaidDialogueDisplayMode.Mode.DEFAULT : mode;
		data.maidDialogueDisplayMode = safe.name();
		save();
	}

	public static void cycleMaidDialogueDisplayMode() {
		setMaidDialogueDisplayMode(getMaidDialogueDisplayMode().next());
	}

	public static int getMaidVoiceFrequency() {
		return io.github.hiroaaaa.ballsports.core.match.MaidVoiceFrequency.normalize(data.maidVoiceFrequency);
	}

	public static void setMaidVoiceFrequency(int percent) {
		data.maidVoiceFrequency = io.github.hiroaaaa.ballsports.core.match.MaidVoiceFrequency.normalize(percent);
		save();
		syncToServerIfConnected();
	}

	public static void cycleMaidVoiceFrequency() {
		setMaidVoiceFrequency(io.github.hiroaaaa.ballsports.core.match.MaidVoiceFrequency.next(getMaidVoiceFrequency()));
	}

	public static java.util.Map<String, Double> getYsmSeatYOffsets() {
		return io.github.hiroaaaa.ballsports.core.util.YsmSeatOffsetConfig.snapshot();
	}

	public static void setYsmSeatYOffset(String modelId, Double offset) {
		String key = io.github.hiroaaaa.ballsports.core.util.YsmSeatOffsetConfig.normalizeKey(modelId);
		if (key.isEmpty()) {
			return;
		}
		java.util.Map<String, Double> next = io.github.hiroaaaa.ballsports.core.util.YsmSeatOffsetConfig.sanitize(data.ysmSeatYOffsets);
		if (offset == null || !Double.isFinite(offset.doubleValue())) {
			next.remove(key);
		} else {
			next.put(key, Double.valueOf(io.github.hiroaaaa.ballsports.core.util.YsmSeatOffsetConfig.clampOffset(offset.doubleValue())));
		}
		data.ysmSeatYOffsets = next;
		io.github.hiroaaaa.ballsports.core.util.YsmSeatOffsetConfig.setOverrides(next);
		save();
	}
}
