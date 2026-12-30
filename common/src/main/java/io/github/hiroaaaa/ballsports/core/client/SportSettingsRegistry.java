package io.github.hiroaaaa.ballsports.core.client;

import io.github.hiroaaaa.ballsports.core.match.SportType;
import io.github.hiroaaaa.ballsports.core.registry.ModItems;
import net.minecraft.item.ItemStack;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 运动设置二级菜单统一注册表（长期扩展模板）。
 *
 * <h3>以后如何新增一项运动（如网球）到设置系统：</h3>
 * <ol>
 *   <li>在 {@link SportType} 新增枚举常量（会自动在 {@code config/ballsports-match.json} 生成独立节区）；</li>
 *   <li>在 {@link io.github.hiroaaaa.ballsports.core.match.MatchRuleRegistry} 为该运动专属规则声明 {@code SportScope}；</li>
 *   <li>在本类中调用 {@link #register(SportSettingsEntry)} 注册该运动的图标、操控项与菜单标题，
 *       主设置界面 {@link BallSportsSettingsScreen} 与通用二级菜单 {@link SportSettingsScreen} 会自动渲染入口与完整页面，无需修改界面骨架代码。</li>
 * </ol>
 */
public final class SportSettingsRegistry {

	private static final List<SportSettingsEntry> ENTRIES = new ArrayList<SportSettingsEntry>();
	private static final Map<SportType, SportSettingsEntry> BY_SPORT = new LinkedHashMap<SportType, SportSettingsEntry>();
	private static volatile java.util.function.Supplier<ItemStack> soccerIconSupplier = () -> ItemStack.EMPTY;
	private static volatile java.util.function.Supplier<ItemStack> hockeyIconSupplier = () -> ItemStack.EMPTY;

	static {
		registerPingPong();
		registerBadminton();
		registerVolleyball();
		registerSoccer();
		registerHockey();
	}

	public static void setSoccerIconSupplier(java.util.function.Supplier<ItemStack> supplier) {
		soccerIconSupplier = supplier != null ? supplier : () -> ItemStack.EMPTY;
	}

	public static void setHockeyIconSupplier(java.util.function.Supplier<ItemStack> supplier) {
		hockeyIconSupplier = supplier != null ? supplier : () -> ItemStack.EMPTY;
	}

	private SportSettingsRegistry() {
	}

	public static boolean opensSettings(boolean defaultKey, boolean controlDown) {
		return defaultKey && controlDown;
	}

	private static void registerPingPong() {
		List<SportSettingsEntry.ControlDescriptor> controls = new ArrayList<SportSettingsEntry.ControlDescriptor>();
		controls.add(SportSettingsEntry.ControlDescriptor.toggle(
				"gui.ballsports.settings.label.serve_mode",
				"gui.ballsports.settings.tip.serve_mode",
				() -> onOffBadge(BallSportsClientSettings.isServeMode()),
				BallSportsClientSettings::toggleServeMode));
		controls.add(SportSettingsEntry.ControlDescriptor.cycle(
				"gui.ballsports.settings.label.paddle_speed",
				"gui.ballsports.settings.tip.paddle_speed",
				() -> {
					int lvl = BallSportsClientSettings.getPaddleSpeedLevel();
					return lvl == 0
							? Text.translatable("gui.ballsports.settings.speed_off").formatted(Formatting.GRAY)
							: Text.translatable("gui.ballsports.settings.speed_lvl", lvl).formatted(Formatting.AQUA);
				},
				BallSportsClientSettings::cyclePaddleSpeedLevel));
		controls.add(SportSettingsEntry.ControlDescriptor.toggle(
				"gui.ballsports.settings.label.pingpong_ball_trail",
				"gui.ballsports.settings.tip.pingpong_ball_trail",
				() -> onOffBadge(BallSportsClientSettings.isPingPongBallTrailEnabled()),
				BallSportsClientSettings::togglePingPongBallTrail));
		controls.add(SportSettingsEntry.ControlDescriptor.toggle(
				"gui.ballsports.settings.label.pingpong_hit_particles",
				"gui.ballsports.settings.tip.pingpong_hit_particles",
				() -> onOffBadge(BallSportsClientSettings.isPingPongHitParticlesEnabled()),
				BallSportsClientSettings::togglePingPongHitParticles));
		controls.add(SportSettingsEntry.ControlDescriptor.subscreen(
				"gui.ballsports.settings.label.auto_menu",
				"gui.ballsports.settings.tip.auto_menu",
				() -> Text.translatable("gui.ballsports.settings.open_auto"),
				BallSportsAutoSettingsScreen::new));

		register(new SportSettingsEntry(
				SportType.PINGPONG,
				"gui.ballsports.settings.sport_entry.pingpong",
				"gui.ballsports.settings.sport_title.pingpong",
				"gui.ballsports.settings.sport_summary.pingpong",
				0xFF38BDF8,
				() -> ModItems.PINGPONG_PADDLE != null ? new ItemStack(ModItems.PINGPONG_PADDLE) : ItemStack.EMPTY,
				controls));
	}

	private static void registerVolleyball() {
		List<SportSettingsEntry.ControlDescriptor> controls = new ArrayList<SportSettingsEntry.ControlDescriptor>();
		controls.add(SportSettingsEntry.ControlDescriptor.toggle(
				"gui.ballsports.settings.label.volleyball_glow",
				"gui.ballsports.settings.tip.volleyball_glow",
				() -> onOffBadge(BallSportsClientSettings.volleyballGlow()),
				BallSportsClientSettings::toggleVolleyballGlow));
		controls.add(SportSettingsEntry.ControlDescriptor.toggle(
				"gui.ballsports.settings.label.volleyball_dive",
				"gui.ballsports.settings.tip.volleyball_dive",
				() -> onOffBadge(BallSportsClientSettings.diveEnabled()),
				BallSportsClientSettings::toggleDive));
		register(new SportSettingsEntry(
				SportType.VOLLEYBALL,
				"gui.ballsports.settings.sport_entry.volleyball",
				"gui.ballsports.settings.sport_title.volleyball",
				"gui.ballsports.settings.sport_summary.volleyball",
				0xFFFFCC40,
				() -> ModItems.VOLLEYBALL != null ? new ItemStack(ModItems.VOLLEYBALL) : ItemStack.EMPTY,
				controls));
	}

	private static void registerBadminton() {
		List<SportSettingsEntry.ControlDescriptor> controls = new ArrayList<SportSettingsEntry.ControlDescriptor>();
		controls.add(SportSettingsEntry.ControlDescriptor.cycle(
				"gui.ballsports.settings.label.badminton_speed",
				"gui.ballsports.settings.tip.badminton_speed",
				() -> {
					int lvl = BallSportsClientSettings.getBadmintonSpeedLevel();
					return lvl == 0
							? Text.translatable("gui.ballsports.settings.speed_off").formatted(Formatting.GRAY)
							: Text.translatable("gui.ballsports.settings.badminton_speed_lvl", lvl).formatted(Formatting.GREEN);
				},
				BallSportsClientSettings::cycleBadmintonSpeedLevel));

		register(new SportSettingsEntry(
				SportType.BADMINTON,
				"gui.ballsports.settings.sport_entry.badminton",
				"gui.ballsports.settings.sport_title.badminton",
				"gui.ballsports.settings.sport_summary.badminton",
				0xFF4ADE80,
				() -> ModItems.BADMINTON_RACKET != null ? new ItemStack(ModItems.BADMINTON_RACKET) : ItemStack.EMPTY,
				controls));
	}

	private static void registerSoccer() {
		List<SportSettingsEntry.ControlDescriptor> controls = new ArrayList<SportSettingsEntry.ControlDescriptor>();
		controls.add(SportSettingsEntry.ControlDescriptor.toggle(
				"gui.ballsports.settings.label.soccer_goal_closeup",
				"gui.ballsports.settings.tip.soccer_goal_closeup",
				() -> onOffBadge(BallSportsClientSettings.isSoccerGoalCloseupEnabled()),
				BallSportsClientSettings::toggleSoccerGoalCloseupEnabled));
		controls.add(SportSettingsEntry.ControlDescriptor.toggle(
				"gui.ballsports.settings.label.soccer_goal_closeup_slowmo",
				"gui.ballsports.settings.tip.soccer_goal_closeup_slowmo",
				() -> onOffBadge(BallSportsClientSettings.isSoccerGoalCloseupSlowMoEnabled()),
				BallSportsClientSettings::toggleSoccerGoalCloseupSlowMoEnabled));
		controls.add(SportSettingsEntry.ControlDescriptor.toggle(
				"gui.ballsports.settings.label.soccer_teammate_glow",
				"gui.ballsports.settings.tip.soccer_teammate_glow",
				() -> onOffBadge(BallSportsClientSettings.isSoccerTeammateGlowEnabled()),
				BallSportsClientSettings::toggleSoccerTeammateGlowEnabled));

		register(new SportSettingsEntry(
				SportType.SOCCER,
				"gui.ballsports.settings.sport_entry.soccer",
				"gui.ballsports.settings.sport_title.soccer",
				"gui.ballsports.settings.sport_summary.soccer",
				0xFF22C55E,
				() -> soccerIconSupplier.get(),
				controls));
	}

	private static void registerHockey() {
		List<SportSettingsEntry.ControlDescriptor> controls = new ArrayList<SportSettingsEntry.ControlDescriptor>();
		controls.add(SportSettingsEntry.ControlDescriptor.toggle(
				"gui.ballsports.settings.label.hockey_goal_closeup",
				"gui.ballsports.settings.tip.hockey_goal_closeup",
				() -> onOffBadge(BallSportsClientSettings.isHockeyGoalCloseupEnabled()),
				BallSportsClientSettings::toggleHockeyGoalCloseupEnabled));
		controls.add(SportSettingsEntry.ControlDescriptor.toggle(
				"gui.ballsports.settings.label.hockey_goal_closeup_slowmo",
				"gui.ballsports.settings.tip.hockey_goal_closeup_slowmo",
				() -> onOffBadge(BallSportsClientSettings.isHockeyGoalCloseupSlowMoEnabled()),
				BallSportsClientSettings::toggleHockeyGoalCloseupSlowMoEnabled));
		controls.add(SportSettingsEntry.ControlDescriptor.toggle(
				"gui.ballsports.settings.label.soccer_teammate_glow",
				"gui.ballsports.settings.tip.soccer_teammate_glow",
				() -> onOffBadge(BallSportsClientSettings.isSoccerTeammateGlowEnabled()),
				BallSportsClientSettings::toggleSoccerTeammateGlowEnabled));

		register(new SportSettingsEntry(
				SportType.HOCKEY,
				"gui.ballsports.settings.sport_entry.hockey",
				"gui.ballsports.settings.sport_title.hockey",
				"gui.ballsports.settings.sport_summary.hockey",
				0xFF38BDF8,
				() -> hockeyIconSupplier.get(),
				controls));
	}

	public static SportSettingsEntry register(SportSettingsEntry entry) {
		if (entry == null || entry.sportType == null || BY_SPORT.containsKey(entry.sportType)) {
			throw new IllegalArgumentException("Duplicate or null SportSettingsEntry: "
					+ (entry == null ? "null" : entry.sportType));
		}
		ENTRIES.add(entry);
		BY_SPORT.put(entry.sportType, entry);
		return entry;
	}

	public static List<SportSettingsEntry> allEntries() {
		return Collections.unmodifiableList(ENTRIES);
	}

	public static SportSettingsEntry bySport(SportType sport) {
		return sport != null ? BY_SPORT.get(sport) : null;
	}

	private static Text onOffBadge(boolean on) {
		return Text.translatable(on ? "hud.ballsports.short.on" : "hud.ballsports.short.off")
				.formatted(on ? Formatting.GREEN : Formatting.RED);
	}
}
