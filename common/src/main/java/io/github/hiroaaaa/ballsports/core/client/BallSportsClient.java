package io.github.hiroaaaa.ballsports.core.client;


import io.github.hiroaaaa.ballsports.core.util.LoadedArea;
import io.github.hiroaaaa.ballsports.sport.baseball.client.BattingClient;
import io.github.hiroaaaa.ballsports.sport.baseball.Baseball;
import io.github.hiroaaaa.ballsports.sport.baseball.client.BaseballRenderer;
import io.github.hiroaaaa.ballsports.sport.badminton.client.ShuttlecockRenderer;
import io.github.hiroaaaa.ballsports.sport.badminton.item.BadmintonRacketItem;
import io.github.hiroaaaa.ballsports.sport.pingpong.client.PingPongBallRenderer;
import io.github.hiroaaaa.ballsports.core.registry.ModBlocks;
import io.github.hiroaaaa.ballsports.core.registry.ModEntities;
import io.github.hiroaaaa.ballsports.core.registry.ModItems;
import io.github.hiroaaaa.ballsports.sport.pingpong.item.PingPongPaddleItem;
import io.github.hiroaaaa.ballsports.core.net.ModNetworking;
import io.github.hiroaaaa.ballsports.core.platform.ClientPlatformHelper;
import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;
import io.github.hiroaaaa.ballsports.core.util.PlayerHand;
import io.github.hiroaaaa.ballsports.core.util.StrokeType;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.item.ItemStack;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import org.lwjgl.glfw.GLFW;

/**
 * 跨加载器客户端入口：实体渲染器、方块渲染层、网络接收、HUD、按键绑定、每 tick 状态更新。
 */
public final class BallSportsClient {

	/** C：切换正手/反手 */
	public static KeyBinding keySwitchHand;
	/** C：切换羽毛球发球方式（反手发球 / 正手发球） */
	public static KeyBinding keySwitchServeStyle;
	/** V：切换辅助模式 / 手动模式 */
	public static KeyBinding keyHandMode;
	/** R：激活必杀模式 */
	public static KeyBinding keySmashMode;
	/** B：球拍倒板（正手红面 <-> 反手黑面切换） */
	public static KeyBinding keyTwiddlePaddle;
	/** G：遮挡发球准备动作（侧身 + 副手挡胸隐藏发球旋转） */
	public static KeyBinding keyHiddenServe;
	/** Ctrl+]：打开设置菜单 */
	public static KeyBinding keyOpenSettings;
	/** 羽毛球 1~9 档位快捷键（默认仅 1~4 绑定 1~4 键，5~9 默认 UNBOUND 避免占用常用快捷栏） */
	public static final KeyBinding[] KEY_BADMINTON_TIERS = new KeyBinding[9];

	/** 左键是否按着（用来识别「松手」那一刻） */
	private static boolean attackKeyWasDown;
	/** 右键是否按着（搓/削） */
	private static boolean useKeyWasDown;
	/** 右键低手发球按键沿锁定，避免发球松手误触发捞球 */
	private static boolean serveKeyWasDown;
	/** 松手后的挥拍冷却，避免连点刷包（服务端还会再限流一次） */
	private static int swingCooldown;
	private static int twiddleCooldownTicks;
	/** 拍形没被服务端确认的持续 tick 数，用来决定要不要重发 */
	private static int outOfSyncTicks;
	/** 多少 tick 没确认就重发一次拍形 */
	private static final int RESYNC_TICKS = 20;
	private static byte lastBadmintonHoldState = -1;
	private static boolean lastBadmintonServeBackhand = true;
	private static float lastBadmintonHoldCharge = -1.0F;
	private static int badmintonChargeSyncCooldown = 0;
	private static float prevTrackedYaw = Float.NaN;
	private static float recentYawSwipeDeg = 0.0F;

	private static boolean initialized;

	private BallSportsClient() {
	}

	public static void init() {
		if (initialized) {
			return;
		}
		initialized = true;
		ClientPlatformHelper clientHelper = BallSportsServices.client();

		clientHelper.registerEntityRenderer(() -> Baseball.ENTITY, BaseballRenderer::new);
		clientHelper.registerEntityRenderer(() -> io.github.hiroaaaa.ballsports.sport.soccer.Soccer.BALL_ENTITY,
				io.github.hiroaaaa.ballsports.sport.soccer.client.SoccerBallRenderer::new);
		clientHelper.registerEntityRenderer(() -> io.github.hiroaaaa.ballsports.sport.hockey.Hockey.PUCK_ENTITY,
				io.github.hiroaaaa.ballsports.sport.hockey.client.HockeyPuckRenderer::new);
		clientHelper.registerEntityRenderer(() -> ModEntities.PINGPONG_BALL, PingPongBallRenderer::new);
		BallSportsClientSettings.onDiveDisabled = io.github.hiroaaaa.ballsports.sport.volleyball.client.VolleyClient::cancelDive;
		BallSportsClientSettings.onSoccerSlowMoDisabled = io.github.hiroaaaa.ballsports.sport.soccer.client.SoccerCloseupCamera::disableSlowMo;
		BallSportsClientSettings.onSoccerCloseupDisabled = io.github.hiroaaaa.ballsports.sport.soccer.client.SoccerCloseupCamera::reset;
		EntityAnimCache.volleyPose = io.github.hiroaaaa.ballsports.sport.volleyball.client.VolleyClient::animate;
		clientHelper.registerEntityRenderer(() -> ModEntities.VOLLEYBALL, io.github.hiroaaaa.ballsports.sport.volleyball.client.VolleyballRenderer::new);
		clientHelper.registerEntityRenderer(() -> ModEntities.SHUTTLECOCK, ShuttlecockRenderer::new);
		clientHelper.registerEntityRenderer(() -> ModEntities.CARD_SEAT,
				io.github.hiroaaaa.ballsports.card.client.CardSeatRenderer::new);
		clientHelper.registerEntityRenderer(() -> ModEntities.XIANGQI_SEAT,
				io.github.hiroaaaa.ballsports.xiangqi.client.XiangqiSeatRenderer::new);
		clientHelper.registerEntityRenderer(() -> ModEntities.MAHJONG_SEAT,
				io.github.hiroaaaa.ballsports.mahjong.client.MahjongSeatRenderer::new);
		clientHelper.registerBlockEntityRenderer(() -> ModBlocks.SCOREBOARD_BLOCK_ENTITY, ScoreboardBlockEntityRenderer::new);
        clientHelper.registerBlockEntityRenderer(() -> ModBlocks.CARD_TABLE_BLOCK_ENTITY,
				io.github.hiroaaaa.ballsports.card.client.CardTableRenderer::new);
		clientHelper.registerBlockEntityRenderer(() -> ModBlocks.XIANGQI_TABLE_BLOCK_ENTITY,
				io.github.hiroaaaa.ballsports.xiangqi.client.XiangqiTableRenderer::new);
		io.github.hiroaaaa.ballsports.card.client.RoundScreen.register();
		io.github.hiroaaaa.ballsports.card.client.FolioClient.register();
		io.github.hiroaaaa.ballsports.xiangqi.client.XiangqiRoundScreen.register();
		io.github.hiroaaaa.ballsports.card.CardTableBlockEntity.openSettings = table ->
				MinecraftClient.getInstance().setScreen(new io.github.hiroaaaa.ballsports.card.client.CardScreen(table));
		clientHelper.registerBlockEntityRenderer(() -> ModBlocks.MAHJONG_TABLE_BLOCK_ENTITY,
				io.github.hiroaaaa.ballsports.mahjong.client.MahjongTableRenderer::new);
		clientHelper.registerBlockEntityRenderer(() -> ModBlocks.BILLIARDS_TABLE_BLOCK_ENTITY,
				io.github.hiroaaaa.ballsports.sport.billiards.client.BilliardsTableRenderer::new);
		clientHelper.registerBlockEntityRenderer(() -> io.github.hiroaaaa.ballsports.sport.soccer.Soccer.GOAL_NET_TYPE,
				io.github.hiroaaaa.ballsports.sport.soccer.client.SoccerNetRenderer::new);
		clientHelper.registerBlockEntityRenderer(() -> io.github.hiroaaaa.ballsports.sport.hockey.Hockey.GOAL_BE_TYPE,
				io.github.hiroaaaa.ballsports.sport.hockey.client.HockeyGoalRenderer::new);
		clientHelper.registerHandledScreen(() -> io.github.hiroaaaa.ballsports.core.match.ScoreboardScreenHandler.TYPE, ScoreboardScreen::new);
		clientHelper.registerHandledScreen(
				() -> io.github.hiroaaaa.ballsports.sport.pingpong.equipment.RacketWorkbenchScreenHandler.TYPE,
				io.github.hiroaaaa.ballsports.sport.pingpong.client.RacketWorkbenchScreen::new);
		clientHelper.registerHandledScreen(
				() -> io.github.hiroaaaa.ballsports.mahjong.world.MahjongWageringScreenHandler.TYPE,
				io.github.hiroaaaa.ballsports.mahjong.client.MahjongWageringScreen::new);
		io.github.hiroaaaa.ballsports.mahjong.network.MahjongNetwork.setClientScreenOpener(view -> {
			MinecraftClient mc = MinecraftClient.getInstance();
			if (!(mc.currentScreen instanceof io.github.hiroaaaa.ballsports.mahjong.client.MahjongConfigScreen)) {
				mc.setScreen(new io.github.hiroaaaa.ballsports.mahjong.client.MahjongConfigScreen(view.getTablePos()));
			}
		});
		io.github.hiroaaaa.ballsports.mahjong.network.MahjongNetwork.setClientSyncListener(view -> {
			io.github.hiroaaaa.ballsports.mahjong.client.MahjongCrosshairController.onSyncReceived(view);
			io.github.hiroaaaa.ballsports.mahjong.client.MahjongVfxPlayer.onSyncReceived(view);
		});

		// 球网贴图带透明孔，必须走 cutout 渲染层，否则会画成一块实心白板
		clientHelper.registerBlockCutout(() -> ModBlocks.PINGPONG_TABLE);
		clientHelper.registerBlockCutout(() -> ModBlocks.GIANT_PINGPONG_NET);
		clientHelper.registerBlockCutout(() -> ModBlocks.BADMINTON_NET);
		clientHelper.registerBlockCutout(() -> ModBlocks.VOLLEY_NET);

		ModClientNetworking.register();
		MaidVoiceSubtitleOverlay.register();
		BuilderPreviewClient.register();
		BattingClient.register();
		io.github.hiroaaaa.ballsports.sport.soccer.client.SoccerClient.register();
		io.github.hiroaaaa.ballsports.sport.hockey.client.HockeyClient.register();
		io.github.hiroaaaa.ballsports.whacamole.client.WhacAMoleClient.register();
		io.github.hiroaaaa.ballsports.moleroulette.client.MoleRouletteClient.register();
		io.github.hiroaaaa.ballsports.mahjong.client.MahjongClientNetworking.register();
		io.github.hiroaaaa.ballsports.sport.billiards.client.BilliardsClientNetworking.register();
		io.github.hiroaaaa.ballsports.sport.pingpong.entity.PingPongBallEntity.setClientVfxPredicates(
				BallSportsClientSettings::isPingPongBallTrailEnabled,
				BallSportsClientSettings::isPingPongHitParticlesEnabled);
		BallSportsSettingsScreen.setBilliardsSettingsOpener(
				io.github.hiroaaaa.ballsports.sport.billiards.client.BilliardsSettingsScreen::new);
		SportSettingsRegistry.setSoccerIconSupplier(() ->
				io.github.hiroaaaa.ballsports.sport.soccer.Soccer.BALL_ITEM != null
						? new ItemStack(io.github.hiroaaaa.ballsports.sport.soccer.Soccer.BALL_ITEM)
						: ItemStack.EMPTY);
		BallSportsHud.register();
		registerThirdPartyHudDetectors();
		BallSportsClientSettings.load();
		io.github.hiroaaaa.ballsports.core.match.BallSportsMatchConfig.load();
		registerKeyBindings(clientHelper);
		registerGameHotkeys();
		clientHelper.registerItemColor(
				(stack, tintIndex) -> tintIndex == 0 && stack.getItem() instanceof PingPongPaddleItem
						? (0xFF000000 | ((PingPongPaddleItem) stack.getItem()).getColor(stack))
						: -1,
				() -> ModItems.PINGPONG_PADDLE);
		clientHelper.registerItemColor(
				io.github.hiroaaaa.ballsports.sport.pingpong.client.PaddleBakedModel::customItemColor,
				() -> io.github.hiroaaaa.ballsports.sport.pingpong.equipment.PingPongEquipmentRegistry.CUSTOM_PINGPONG_PADDLE);
		clientHelper.registerItemColor(
				(stack, tintIndex) -> tintIndex == 0 && stack.getItem() instanceof BadmintonRacketItem
						? (0xFF000000 | ((BadmintonRacketItem) stack.getItem()).getColor(stack))
						: -1,
				() -> ModItems.BADMINTON_RACKET);

		// 启动时探测 bendy-lib 与前臂辅助部件
		BallSportsModelPose.probeBendSupport();
		ForearmPart.probe();
		// 球拍模型几何替换为代码生成的 3D 烘焙模型（支持自定义多色胶皮染色）
		clientHelper.registerPaddleModelWrapper();
		io.github.hiroaaaa.ballsports.core.item.BallSportsGuidebookItem.setClientOpener(
				() -> MinecraftClient.getInstance().setScreen(new BallSportsGuidebookScreen()));
		// 游戏内诊断：/ballsports diag
		BallSportsDiagCommand.register();
		if (BallSportsServices.PLATFORM.isModLoaded("touhou_little_maid")) {
			clientHelper.initOptionalMaidClient();
		}

		clientHelper.registerEndClientTick(BallSportsClient::onEndClientTick);
		clientHelper.registerWorldRenderAfterTranslucent(BuilderPreviewClient::renderWorld);
		clientHelper.registerClientJoin(() -> {
			resetClientSessionState();
			BallSportsClientSettings.syncToServerIfConnected();
		});
		clientHelper.registerClientDisconnect(BallSportsClient::resetClientSessionState);
	}

	private static net.minecraft.world.World lastClientWorld;

	private static void clearTableKey(KeyBinding key) {
		if (key == null) return;
		key.setPressed(false);
		while (key.wasPressed()) { /* Drop pending mod clicks from the previous seat. */ }
	}

	private static void resetTables() {
		io.github.hiroaaaa.ballsports.mahjong.network.MahjongNetwork.clearClientCache();
		io.github.hiroaaaa.ballsports.mahjong.client.MahjongCrosshairController.reset();
		io.github.hiroaaaa.ballsports.xiangqi.client.XiangqiCrosshairController.reset();
		io.github.hiroaaaa.ballsports.mahjong.client.MahjongVfxPlayer.reset();
		io.github.hiroaaaa.ballsports.card.client.CardVfxPlayer.reset();
		io.github.hiroaaaa.ballsports.xiangqi.client.XiangqiVfxPlayer.reset();
		io.github.hiroaaaa.ballsports.card.client.AirClient.reset();
		io.github.hiroaaaa.ballsports.card.client.RoundScreen.resetClientState();
		io.github.hiroaaaa.ballsports.mahjong.client.MahjongTableRenderer.clearAnimations();
		io.github.hiroaaaa.ballsports.card.client.RoundScreen.clearPrivateViews();
		TableTopDownCamera.reset();
		GameHotkeyIsolator.reset();
		clearTableKeys();
	}

	private static void clearTableKeys() {
		clearTableKey(TableTopDownCamera.keyToggleTopDown);
		clearTableKey(io.github.hiroaaaa.ballsports.xiangqi.client.XiangqiCrosshairController.keyOpenMenu);
		clearTableKey(io.github.hiroaaaa.ballsports.mahjong.client.MahjongCrosshairController.keyMahjongAutoDiscard);
	}

	private static void resetClientSessionState() {
		BallSportsClientState.reset();
		PaddlePoseCache.clear();
		EntityAnimCache.clear();
		io.github.hiroaaaa.ballsports.sport.volleyball.client.VolleyClient.resetDive();
		BallSportsModelPose.clear();
		io.github.hiroaaaa.ballsports.core.match.ScoreboardMatchRegistry.clearClient();
		io.github.hiroaaaa.ballsports.core.match.BallSportsMatchConfig.reloadFromDisk();
		io.github.hiroaaaa.ballsports.sport.pingpong.physics.TableGeometry.clearClientGiantTables();
		resetTables();
		MaidVoiceSubtitleOverlay.reset();
		BuilderPreviewClient.reset();
		io.github.hiroaaaa.ballsports.whacamole.client.WhacAMoleClient.reset();
		io.github.hiroaaaa.ballsports.moleroulette.client.MoleRouletteClient.reset();
		io.github.hiroaaaa.ballsports.sport.billiards.client.BilliardsAimController.reset();
		io.github.hiroaaaa.ballsports.sport.billiards.client.BilliardsClientAnimator.clear();
		io.github.hiroaaaa.ballsports.sport.soccer.Soccer.clearClientGoals();
		io.github.hiroaaaa.ballsports.sport.soccer.client.SoccerCloseupCamera.reset();
		io.github.hiroaaaa.ballsports.sport.hockey.client.HockeyClient.reset();
		ThirdPartyHudSuppressor.forceRestore(MinecraftClient.getInstance());
		lastClientWorld = null;
		attackKeyWasDown = false;
		useKeyWasDown = false;
		swingCooldown = 0;
		twiddleCooldownTicks = 0;
		outOfSyncTicks = 0;
		prevTrackedYaw = Float.NaN;
		recentYawSwipeDeg = 0.0F;
	}

	private static void registerKeyBindings(ClientPlatformHelper clientHelper) {
		keySwitchHand = new KeyBinding(
				"key.ballsports.switch_hand", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_C, "key.categories.ballsports");
		keySwitchServeStyle = new KeyBinding(
				"key.ballsports.switch_serve_style", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_C, "key.categories.ballsports");
		keyHandMode = new KeyBinding(
				"key.ballsports.hand_mode", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_V, "key.categories.ballsports");
		keySmashMode = new KeyBinding(
				"key.ballsports.smash_mode", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_R, "key.categories.ballsports");
		keyTwiddlePaddle = new KeyBinding(
				"key.ballsports.twiddle_paddle", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_B, "key.categories.ballsports");
		keyHiddenServe = new KeyBinding(
				"key.ballsports.hidden_serve", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_G, "key.categories.ballsports");
		keyOpenSettings = new KeyBinding(
				"key.ballsports.open_settings", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_RIGHT_BRACKET, "key.categories.ballsports");
		TableTopDownCamera.keyToggleTopDown = new KeyBinding(
				"key.ballsports.toggle_topdown_view", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_U, "key.categories.ballsports");
		io.github.hiroaaaa.ballsports.xiangqi.client.XiangqiCrosshairController.keyOpenMenu = new KeyBinding(
				"key.ballsports.xiangqi_menu", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_M, "key.categories.ballsports");
		io.github.hiroaaaa.ballsports.mahjong.client.MahjongCrosshairController.keyMahjongAutoDiscard = new KeyBinding(
				"key.ballsports.mahjong_auto_discard", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_K, "key.categories.ballsports");
		clientHelper.registerKeyBinding(keySwitchHand);
		clientHelper.registerKeyBinding(keySwitchServeStyle);
		clientHelper.registerKeyBinding(keyHandMode);
		clientHelper.registerKeyBinding(keySmashMode);
		clientHelper.registerKeyBinding(keyTwiddlePaddle);
		clientHelper.registerKeyBinding(keyHiddenServe);
		clientHelper.registerKeyBinding(keyOpenSettings);
		clientHelper.registerKeyBinding(TableTopDownCamera.keyToggleTopDown);
		clientHelper.registerKeyBinding(io.github.hiroaaaa.ballsports.xiangqi.client.XiangqiCrosshairController.keyOpenMenu);
		clientHelper.registerKeyBinding(io.github.hiroaaaa.ballsports.mahjong.client.MahjongCrosshairController.keyMahjongAutoDiscard);
		for (int i = 0; i < KEY_BADMINTON_TIERS.length; i++) {
			int code = (i < 4) ? (GLFW.GLFW_KEY_1 + i) : InputUtil.UNKNOWN_KEY.getCode();
			KEY_BADMINTON_TIERS[i] = new KeyBinding(
					"key.ballsports.badminton_tier_" + (i + 1),
					InputUtil.Type.KEYSYM,
					code,
					"key.categories.ballsports");
			clientHelper.registerKeyBinding(KEY_BADMINTON_TIERS[i]);
		}
	}

	/** 持羽毛球拍且未潜行时拦截并消费绑定的 1~9 档位快捷键，同步吞掉撞键的热键栏切换。 */
	public static void processBadmintonTierHotkeys(MinecraftClient client) {
		if (client == null || client.player == null) {
			return;
		}
		for (int i = 0; i < KEY_BADMINTON_TIERS.length; i++) {
			KeyBinding kb = KEY_BADMINTON_TIERS[i];
			if (kb != null && !kb.isUnbound()) {
				while (kb.wasPressed()) {
					onBadmintonTierHotkey(client, i);
				}
			}
		}
		KeyBinding[] hotbarKeys = client.options.hotbarKeys;
		for (int h = 0; h < hotbarKeys.length; h++) {
			KeyBinding hk = hotbarKeys[h];
			if (hk != null && !hk.isUnbound() && isKeyBoundToBadmintonTier(hk)) {
				while (hk.wasPressed()) {
					// 消费掉与当前启用档位撞键的热键栏输入；未绑定的 5~9 与 Shift 组合均完全放行
				}
			}
		}
	}

	private static boolean isKeyBoundToBadmintonTier(KeyBinding hotbarKey) {
		String targetKey = hotbarKey.getBoundKeyTranslationKey();
		for (int i = 0; i < KEY_BADMINTON_TIERS.length; i++) {
			KeyBinding kb = KEY_BADMINTON_TIERS[i];
			if (kb != null && !kb.isUnbound() && targetKey.equals(kb.getBoundKeyTranslationKey())) {
				return true;
			}
		}
		return false;
	}

	private static void onBadmintonTierHotkey(MinecraftClient client, int tierIndex) {
		int tier = tierIndex + 1;
		BallSportsClientState.setBadmintonTier(tier);
		client.inGameHud.setOverlayMessage(
				Text.translatable("hud.ballsports.badminton.tier_selected", tier).formatted(Formatting.AQUA),
				false);
	}

	public static void onBadmintonScroll(double vertical) {
		int next = BallSportsClientState.adjustBadmintonTier(vertical > 0.0 ? 1 : -1);
		MinecraftClient mc = MinecraftClient.getInstance();
		if (mc.player != null) {
			mc.inGameHud.setOverlayMessage(
					Text.translatable("hud.ballsports.badminton.tier_selected", next).formatted(Formatting.AQUA),
					false);
		}
	}

	/**
	 * 左键按下（由 MinecraftClientMixin 在本回合最开头调用）：
	 * 立刻进入蓄力，力度由按住时长决定。
	 */
	public static void onAttackPressed() {
		BallSportsClientState.startCharge();
	}

	private static void onEndClientTick(MinecraftClient client) {
		ThirdPartyHudSuppressor.forceRestore(client);
		boolean live = client.world != null && client.player != null && client.player.isAlive();
		if (!live || client.world != lastClientWorld) resetTables();
		if (client.world != lastClientWorld) {
			io.github.hiroaaaa.ballsports.sport.soccer.client.SoccerCloseupCamera.reset();
			io.github.hiroaaaa.ballsports.sport.billiards.client.BilliardsAimController.reset();
			BuilderPreviewClient.reset();
			io.github.hiroaaaa.ballsports.whacamole.client.WhacAMoleClient.reset();
		io.github.hiroaaaa.ballsports.moleroulette.client.MoleRouletteClient.reset();
			MaidVoiceSubtitleOverlay.reset();
			lastClientWorld = client.world;
		}
		BuilderPreviewClient.tick(client);
		io.github.hiroaaaa.ballsports.whacamole.client.WhacAMoleClient.tick(client);
		io.github.hiroaaaa.ballsports.moleroulette.client.MoleRouletteClient.tick(client);
		BallSportsClientState.tick(client);
		PaddlePoseCache.tick();
		if (live) {
			if (TableSeatAccess.current(client) == null) clearTableKeys();
			io.github.hiroaaaa.ballsports.mahjong.client.MahjongCrosshairController.onClientTick(client);
			io.github.hiroaaaa.ballsports.card.client.AirClient.tick(client);
			io.github.hiroaaaa.ballsports.xiangqi.client.XiangqiCrosshairController.onClientTick(client);
			io.github.hiroaaaa.ballsports.mahjong.client.MahjongVfxPlayer.onClientTick(client);
			io.github.hiroaaaa.ballsports.card.client.CardVfxPlayer.onClientTick(client);
			io.github.hiroaaaa.ballsports.xiangqi.client.XiangqiVfxPlayer.onClientTick(client);
			TableTopDownCamera.onClientTick(client);
		}
		io.github.hiroaaaa.ballsports.sport.billiards.client.BilliardsAimController.onClientTick(client);

		if (client.player == null) {
			attackKeyWasDown = false;
			useKeyWasDown = false;
			serveKeyWasDown = false;
			prevTrackedYaw = Float.NaN;
			recentYawSwipeDeg = 0.0F;
			BallSportsClientState.cancelBadmintonPress();
			return;
		}

		float curYaw = client.player.getYaw();
		if (!Float.isNaN(prevTrackedYaw) && client.currentScreen == null) {
			float delta = net.minecraft.util.math.MathHelper.wrapDegrees(curYaw - prevTrackedYaw);
			recentYawSwipeDeg = net.minecraft.util.math.MathHelper.clamp(recentYawSwipeDeg * 0.58F + delta, -45.0F, 45.0F);
		} else {
			recentYawSwipeDeg = 0.0F;
		}
		prevTrackedYaw = curYaw;

		handleKeyBindings(client);
		if (client.player.getMainHandStack().getItem() instanceof BadmintonRacketItem) {
			handleBadmintonSwing(client);
			syncBadmintonPose(client);
		} else {
			BallSportsClientState.cancelBadmintonPress();
			if (lastBadmintonHoldState > 0) {
				lastBadmintonHoldState = 0;
				lastBadmintonHoldCharge = 0.0F;
				ModNetworking.sendBadmintonPose((byte) 0, lastBadmintonServeBackhand, 0.0F);
			}
			handleSwing(client);
			syncPose();
		}
	}

	/** 正反手切换 / 辅助模式切换 / 必杀与设置打开。 */
	private static void handleKeyBindings(MinecraftClient client) {
		boolean holdingPaddle = client.player.getMainHandStack().getItem() instanceof PingPongPaddleItem;
		boolean holdingBadminton = client.player.getMainHandStack().getItem() instanceof BadmintonRacketItem;
		boolean holdingShuttle = client.player.getMainHandStack().isOf(ModItems.SHUTTLECOCK)
				|| client.player.getOffHandStack().isOf(ModItems.SHUTTLECOCK);

		while (keySwitchHand.wasPressed()) {
			if (holdingPaddle) {
				triggerSwitchHand(client);
			}
		}

		while (keySwitchServeStyle.wasPressed()) {
			if (holdingBadminton || holdingShuttle) {
				triggerSwitchServeStyle(client);
			}
		}

		while (keyHandMode.wasPressed()) {
			if (holdingPaddle) {
				triggerHandMode(client);
			}
		}

		while (keySmashMode.wasPressed()) {
			if (holdingPaddle || holdingBadminton) {
				triggerSmashMode(client);
			}
		}

		if (twiddleCooldownTicks > 0) {
			twiddleCooldownTicks--;
		}
		boolean holdingCustomPaddle = client.player.getMainHandStack()
				.getItem() instanceof io.github.hiroaaaa.ballsports.sport.pingpong.item.CustomPingPongPaddleItem;
		while (keyTwiddlePaddle != null && keyTwiddlePaddle.wasPressed()) {
			if (holdingCustomPaddle) {
				triggerTwiddlePaddle(client);
			}
		}

		while (keyHiddenServe != null && keyHiddenServe.wasPressed()) {
			if (holdingPaddle && client.currentScreen == null) {
				triggerHiddenServe();
			}
		}

		while (keyOpenSettings.wasPressed()) {
			if (client.currentScreen != null) continue;
			if (SportSettingsRegistry.opensSettings(keyOpenSettings.isDefault(), Screen.hasControlDown())) {
				client.setScreen(new BallSportsSettingsScreen(null));
			}
		}
	}

	private static void triggerSwitchHand(MinecraftClient client) {
		PlayerHand hand = BallSportsClientState.switchHand();
		ModNetworking.sendHandMode(false);
		Text label = Text.translatable(hand.translationKey()).formatted(
				hand == PlayerHand.FOREHAND ? Formatting.AQUA : Formatting.LIGHT_PURPLE);
		client.inGameHud.setOverlayMessage(
				Text.translatable("hud.ballsports.hand.switched", label), false);
	}

	private static void triggerSwitchServeStyle(MinecraftClient client) {
		BallSportsClientState.BadmintonServeStyle next = BallSportsClientState.toggleBadmintonServeStyle();
		String key = next == BallSportsClientState.BadmintonServeStyle.BACKHAND
				? "hud.ballsports.badminton.serve_switched_backhand"
				: "hud.ballsports.badminton.serve_switched_forehand";
		client.inGameHud.setOverlayMessage(
				Text.translatable(key).formatted(
						next == BallSportsClientState.BadmintonServeStyle.BACKHAND ? Formatting.AQUA : Formatting.GOLD),
				true);
	}

	private static void triggerHandMode(MinecraftClient client) {
		boolean autoEnabled = BallSportsClientState.toggleAutoHandMode();
		ModNetworking.sendHandMode(autoEnabled);
		client.inGameHud.setOverlayMessage(
				Text.translatable(autoEnabled ? "hud.ballsports.autohand.on" : "hud.ballsports.autohand.off")
						.formatted(autoEnabled ? Formatting.GREEN : Formatting.GOLD), false);
	}

	private static void triggerSmashMode(MinecraftClient client) {
		if (BallSportsClientState.smashMeter() >= 0.999F && !BallSportsClientState.isSmashActive()) {
			ModNetworking.sendSmashActivate();
			client.inGameHud.setOverlayMessage(
					Text.translatable("message.ballsports.smash.activated").formatted(Formatting.RED, Formatting.BOLD),
					false);
		} else if (!BallSportsClientState.isSmashActive()) {
			client.inGameHud.setOverlayMessage(
					Text.translatable("message.ballsports.smash.not_ready",
							Math.round(BallSportsClientState.smashMeter() * 100.0F)).formatted(Formatting.YELLOW),
					false);
		}
	}

	private static void triggerTwiddlePaddle(MinecraftClient client) {
		if (twiddleCooldownTicks <= 0) {
			ModNetworking.sendTwiddlePaddle();
			twiddleCooldownTicks = 6;
		}
	}

	private static void triggerHiddenServe() {
		ModNetworking.sendHiddenServe();
	}

	/** Registers all active mod hotkeys into GameHotkeyIsolator for zero cross-mod key leakage. */
	private static void registerGameHotkeys() {
		// 1. Overhead / top-down camera toggle (default U, dynamic remap): active whenever seated at any card/board/mahjong/xiangqi table.
		GameHotkeyIsolator.registerTableRule("topdown_toggle", false, true,
				(mc, key, scan, mods) -> GameHotkeyIsolator.matchesKeyBinding(TableTopDownCamera.keyToggleTopDown, key, scan)
						&& TableTopDownCamera.isSeated(mc),
				(mc, key, scan, action, mods) -> TableTopDownCamera.toggle(mc));

		// 2. Unified table settings shortcut (default M, dynamic remap): active whenever seated at any card, board, folio, mahjong, or xiangqi table.
		GameHotkeyIsolator.registerTableRule("table_menu", false, true,
				(mc, key, scan, mods) -> {
					if (!GameHotkeyIsolator.matchesKeyBinding(
							io.github.hiroaaaa.ballsports.xiangqi.client.XiangqiCrosshairController.keyOpenMenu, key, scan)) {
						return false;
					}
					if (mc.currentScreen != null && mc.currentScreen.getFocused() instanceof net.minecraft.client.gui.widget.TextFieldWidget) {
						return false;
					}
					if (mc.currentScreen instanceof io.github.hiroaaaa.ballsports.card.client.CardScreen
							|| mc.currentScreen instanceof io.github.hiroaaaa.ballsports.mahjong.client.MahjongConfigScreen
							|| mc.currentScreen instanceof io.github.hiroaaaa.ballsports.xiangqi.client.XiangqiSettingsScreen) {
						return true;
					}
					if (mc.currentScreen instanceof io.github.hiroaaaa.ballsports.card.client.RoundScreen
							|| mc.currentScreen instanceof io.github.hiroaaaa.ballsports.card.client.FolioActionScreen
							|| mc.currentScreen instanceof io.github.hiroaaaa.ballsports.card.client.EstateScreen
							|| mc.currentScreen instanceof io.github.hiroaaaa.ballsports.mahjong.client.MahjongActionPopupScreen
							|| mc.currentScreen instanceof io.github.hiroaaaa.ballsports.xiangqi.client.XiangqiRoundScreen) {
						return true;
					}
					if (mc.currentScreen != null || mc.player == null) {
						return false;
					}
					return mc.player.getVehicle() instanceof io.github.hiroaaaa.ballsports.card.CardSeatEntity
							|| mc.player.getVehicle() instanceof io.github.hiroaaaa.ballsports.mahjong.world.MahjongSeatEntity
							|| io.github.hiroaaaa.ballsports.xiangqi.client.XiangqiCrosshairController.seatedTable(mc) != null;
				},
				(mc, key, scan, action, mods) -> {
					if (mc.currentScreen instanceof io.github.hiroaaaa.ballsports.card.client.CardScreen
							|| mc.currentScreen instanceof io.github.hiroaaaa.ballsports.mahjong.client.MahjongConfigScreen
							|| mc.currentScreen instanceof io.github.hiroaaaa.ballsports.xiangqi.client.XiangqiSettingsScreen) {
						mc.currentScreen.close();
						return true;
					}
					if (mc.player != null && mc.player.getVehicle() instanceof io.github.hiroaaaa.ballsports.card.CardSeatEntity) {
						io.github.hiroaaaa.ballsports.card.CardTableBlockEntity ct =
								((io.github.hiroaaaa.ballsports.card.CardSeatEntity) mc.player.getVehicle()).table();
						if (ct != null && !ct.isRemoved()) {
							mc.setScreen(new io.github.hiroaaaa.ballsports.card.client.CardScreen(ct));
							return true;
						}
					}
					if (mc.player != null && mc.player.getVehicle() instanceof io.github.hiroaaaa.ballsports.mahjong.world.MahjongSeatEntity) {
						net.minecraft.util.math.BlockPos mp =
								((io.github.hiroaaaa.ballsports.mahjong.world.MahjongSeatEntity) mc.player.getVehicle()).getTablePos();
						if (mp != null) {
							mc.setScreen(new io.github.hiroaaaa.ballsports.mahjong.client.MahjongConfigScreen(mp));
							return true;
						}
					}
					io.github.hiroaaaa.ballsports.xiangqi.world.XiangqiTableBlockEntity xq =
							io.github.hiroaaaa.ballsports.xiangqi.client.XiangqiCrosshairController.seatedTable(mc);
					if (xq != null) {
						mc.setScreen(new io.github.hiroaaaa.ballsports.xiangqi.client.XiangqiSettingsScreen(xq));
						return true;
					}
					return io.github.hiroaaaa.ballsports.card.client.AirClient.menu(mc);
				});

		// 3. Mahjong auto-discard toggle (default K, dynamic remap).
		GameHotkeyIsolator.registerTableRule("mahjong_auto_discard", false, true,
				(mc, key, scan, mods) -> {
					if (!GameHotkeyIsolator.matchesKeyBinding(
							io.github.hiroaaaa.ballsports.mahjong.client.MahjongCrosshairController.keyMahjongAutoDiscard, key, scan)) {
						return false;
					}
					if (mc.currentScreen != null
							&& !(mc.currentScreen instanceof io.github.hiroaaaa.ballsports.mahjong.client.MahjongActionPopupScreen)) {
						return false;
					}
					net.minecraft.util.math.BlockPos pos =
							TableSeatAccess.mahjong(mc);
					if (pos == null) return false;
					io.github.hiroaaaa.ballsports.mahjong.network.MahjongClientView view =
							io.github.hiroaaaa.ballsports.mahjong.network.MahjongNetwork.getClientView(pos);
					return io.github.hiroaaaa.ballsports.mahjong.client.MahjongCrosshairController.isAutoDiscardControlAvailable(view);
				},
				(mc, key, scan, action, mods) -> {
					if (mc.currentScreen instanceof io.github.hiroaaaa.ballsports.mahjong.client.MahjongActionPopupScreen) {
						return mc.currentScreen.keyPressed(key, scan, mods);
					}
					net.minecraft.util.math.BlockPos pos =
							TableSeatAccess.mahjong(mc);
					if (pos == null) return false;
					mc.player.playSound(net.minecraft.sound.SoundEvents.UI_BUTTON_CLICK.value(), 0.65F, 1.15F);
					io.github.hiroaaaa.ballsports.mahjong.network.MahjongNetwork.sendToServer(
							io.github.hiroaaaa.ballsports.mahjong.network.C2SMahjongActionPacket.toggleAutoDiscard(pos));
					return true;
				});

		// 4. Mahjong popup card quick-select keys 1-9.
		GameHotkeyIsolator.registerTableRule("mahjong_popup_cards", false, true,
				(mc, key, scan, mods) -> TableSeatAccess.mahjong(mc) != null && mc.currentScreen instanceof io.github.hiroaaaa.ballsports.mahjong.client.MahjongActionPopupScreen
						&& key >= GLFW.GLFW_KEY_1 && key <= GLFW.GLFW_KEY_9,
				(mc, key, scan, action, mods) -> mc.currentScreen != null && mc.currentScreen.keyPressed(key, scan, mods));

		// 5. Guidebook page navigation keys (prevent JEI/EMI grabbing A/D/Backspace).
		GameHotkeyIsolator.registerRule("guidebook_nav", true, true,
				(mc, key, scan, mods) -> mc.currentScreen instanceof BallSportsGuidebookScreen
						&& (key == GLFW.GLFW_KEY_RIGHT || key == GLFW.GLFW_KEY_LEFT
						|| key == GLFW.GLFW_KEY_A || key == GLFW.GLFW_KEY_D
						|| key == GLFW.GLFW_KEY_HOME || key == GLFW.GLFW_KEY_BACKSPACE),
				(mc, key, scan, action, mods) -> mc.currentScreen != null && mc.currentScreen.keyPressed(key, scan, mods));

		// 6. Board game overhead rotation (Q/E/R).
		GameHotkeyIsolator.registerTableRule("board_camera_keys", true, false,
				(mc, key, scan, mods) -> mc.currentScreen == null && TableTopDownCamera.boardView(mc)
						&& (key == GLFW.GLFW_KEY_Q || key == GLFW.GLFW_KEY_E || key == GLFW.GLFW_KEY_R),
				(mc, key, scan, action, mods) -> TableTopDownCamera.boardKey(mc, key, action));

		// 7. Monopoly estate / Starlight Party item toggle (I).
		GameHotkeyIsolator.registerTableRule("air_info_key", false, false,
				(mc, key, scan, mods) -> key == GLFW.GLFW_KEY_I
						&& io.github.hiroaaaa.ballsports.card.client.AirClient.isInfoKeyActive(mc),
				(mc, key, scan, action, mods) -> io.github.hiroaaaa.ballsports.card.client.AirClient.triggerInfoKey(mc));

		// 8. Mole Roulette leave combo (Shift+Enter).
		GameHotkeyIsolator.registerRule("mole_roulette_leave", false, false,
				(mc, key, scan, mods) -> mc.currentScreen == null && key == GLFW.GLFW_KEY_ENTER
						&& mc.options.sneakKey.isPressed()
						&& io.github.hiroaaaa.ballsports.moleroulette.client.MoleRouletteClient.isInActiveMatch(mc),
				(mc, key, scan, action, mods) -> io.github.hiroaaaa.ballsports.moleroulette.client.MoleRouletteClient.onKey(mc, key, action));

		// 9. Billiards contextual keys (Y/N miss decision, [ / ] power, arrows cue-ball nudge).
		GameHotkeyIsolator.registerRule("billiards_aim_keys", true, false,
				(mc, key, scan, mods) -> mc.currentScreen == null
						&& (key == GLFW.GLFW_KEY_Y || key == GLFW.GLFW_KEY_N
						|| key == GLFW.GLFW_KEY_LEFT_BRACKET || key == GLFW.GLFW_KEY_RIGHT_BRACKET
						|| key == GLFW.GLFW_KEY_UP || key == GLFW.GLFW_KEY_DOWN
						|| key == GLFW.GLFW_KEY_LEFT || key == GLFW.GLFW_KEY_RIGHT),
				(mc, key, scan, action, mods) ->
						(action == GameHotkeyIsolator.ACTION_PRESS
								&& io.github.hiroaaaa.ballsports.sport.billiards.client.BilliardsAimController.onMissDecisionKey(mc, key))
						|| io.github.hiroaaaa.ballsports.sport.billiards.client.BilliardsAimController.onPowerKey(mc, key)
						|| io.github.hiroaaaa.ballsports.sport.billiards.client.BilliardsAimController.onPlacementArrow(
								mc, key, action == GameHotkeyIsolator.ACTION_PRESS));

		// 10. Settings screen hotkey (default Ctrl+], dynamic remap).
		GameHotkeyIsolator.registerRule("open_settings", false, false,
				(mc, key, scan, mods) -> mc.currentScreen == null
						&& GameHotkeyIsolator.matchesKeyBinding(keyOpenSettings, key, scan)
						&& SportSettingsRegistry.opensSettings(keyOpenSettings.isDefault(), Screen.hasControlDown()),
				(mc, key, scan, action, mods) -> {
					mc.setScreen(new BallSportsSettingsScreen(null));
					return true;
				});

		// 11. Ping-pong / Badminton dynamic KeyBindings.
		GameHotkeyIsolator.registerRule("pingpong_switch_hand", false, false,
				(mc, key, scan, mods) -> mc.currentScreen == null
						&& mc.player.getMainHandStack().getItem() instanceof PingPongPaddleItem
						&& GameHotkeyIsolator.matchesKeyBinding(keySwitchHand, key, scan),
				(mc, key, scan, action, mods) -> {
					triggerSwitchHand(mc);
					return true;
				});
		GameHotkeyIsolator.registerRule("badminton_serve_style", false, false,
				(mc, key, scan, mods) -> mc.currentScreen == null
						&& (mc.player.getMainHandStack().getItem() instanceof BadmintonRacketItem
								|| mc.player.getMainHandStack().isOf(ModItems.SHUTTLECOCK)
								|| mc.player.getOffHandStack().isOf(ModItems.SHUTTLECOCK))
						&& GameHotkeyIsolator.matchesKeyBinding(keySwitchServeStyle, key, scan),
				(mc, key, scan, action, mods) -> {
					triggerSwitchServeStyle(mc);
					return true;
				});
		GameHotkeyIsolator.registerRule("pingpong_hand_mode", false, false,
				(mc, key, scan, mods) -> mc.currentScreen == null
						&& mc.player.getMainHandStack().getItem() instanceof PingPongPaddleItem
						&& GameHotkeyIsolator.matchesKeyBinding(keyHandMode, key, scan),
				(mc, key, scan, action, mods) -> {
					triggerHandMode(mc);
					return true;
				});
		GameHotkeyIsolator.registerRule("racket_smash_mode", false, false,
				(mc, key, scan, mods) -> mc.currentScreen == null
						&& (mc.player.getMainHandStack().getItem() instanceof PingPongPaddleItem
								|| mc.player.getMainHandStack().getItem() instanceof BadmintonRacketItem)
						&& GameHotkeyIsolator.matchesKeyBinding(keySmashMode, key, scan),
				(mc, key, scan, action, mods) -> {
					triggerSmashMode(mc);
					return true;
				});
		GameHotkeyIsolator.registerRule("custom_paddle_twiddle", false, false,
				(mc, key, scan, mods) -> mc.currentScreen == null
						&& mc.player.getMainHandStack().getItem() instanceof io.github.hiroaaaa.ballsports.sport.pingpong.item.CustomPingPongPaddleItem
						&& GameHotkeyIsolator.matchesKeyBinding(keyTwiddlePaddle, key, scan),
				(mc, key, scan, action, mods) -> {
					triggerTwiddlePaddle(mc);
					return true;
				});
		GameHotkeyIsolator.registerRule("pingpong_hidden_serve", false, false,
				(mc, key, scan, mods) -> mc.currentScreen == null
						&& mc.player.getMainHandStack().getItem() instanceof PingPongPaddleItem
						&& GameHotkeyIsolator.matchesKeyBinding(keyHiddenServe, key, scan),
				(mc, key, scan, action, mods) -> {
					triggerHiddenServe();
					return true;
				});

		// 12. Badminton / Volleyball tier hotkeys (default 1-4, dynamic remap).
		GameHotkeyIsolator.registerRule("racket_or_volley_tiers", false, false,
				(mc, key, scan, mods) -> {
					if (mc.currentScreen != null) return false;
					boolean volley = io.github.hiroaaaa.ballsports.sport.volleyball.client.VolleyClient.active();
					boolean badm = !mc.player.isSneaking()
							&& mc.player.getMainHandStack().getItem() instanceof BadmintonRacketItem;
					if (!volley && !badm) return false;
					for (int i = 0; i < KEY_BADMINTON_TIERS.length; i++) {
						if (GameHotkeyIsolator.matchesKeyBinding(KEY_BADMINTON_TIERS[i], key, scan)) {
							return true;
						}
					}
					return false;
				},
				(mc, key, scan, action, mods) -> {
					boolean volley = io.github.hiroaaaa.ballsports.sport.volleyball.client.VolleyClient.active();
					for (int i = 0; i < KEY_BADMINTON_TIERS.length; i++) {
						if (GameHotkeyIsolator.matchesKeyBinding(KEY_BADMINTON_TIERS[i], key, scan)) {
							if (volley) {
								io.github.hiroaaaa.ballsports.sport.volleyball.client.VolleyClient.selectTier(i + 1);
							} else {
								onBadmintonTierHotkey(mc, i);
							}
							return true;
						}
					}
					return false;
				});
	}

	private static void handleBadmintonSwing(MinecraftClient client) {
		boolean noScreen = client.currentScreen == null;
		boolean attackDown = client.options.attackKey.isPressed() && noScreen;
		boolean holdingShuttleOffhand = client.player.getOffHandStack().isOf(ModItems.SHUTTLECOCK);
		boolean liveRally = client.world != null
				&& io.github.hiroaaaa.ballsports.sport.badminton.item.ShuttlecockItem.hasLiveRallyShuttleNear(
				client.world, client.player.getPos());
		boolean usingItem = client.player.isUsingItem();
		boolean rawUseDown = client.options.useKey.isPressed() && noScreen
				&& !usingItem
				&& !client.player.isSneaking();
		boolean wantServe = rawUseDown && holdingShuttleOffhand && !liveRally;
		boolean useDown = rawUseDown && (!holdingShuttleOffhand || liveRally) && !serveKeyWasDown;

		if (swingCooldown > 0) {
			swingCooldown--;
		}

		if (wantServe && !serveKeyWasDown && swingCooldown <= 0) {
			serveKeyWasDown = true;
			useKeyWasDown = false;
			BallSportsClientState.startBadmintonServePress();
		} else if (serveKeyWasDown && (!rawUseDown || !holdingShuttleOffhand || liveRally)) {
			serveKeyWasDown = false;
			float visualWindup = BallSportsClientState.badmintonServeVisualChargeRatio();
			float chargedPower = BallSportsClientState.endBadmintonServePress();
			if (!liveRally && holdingShuttleOffhand) {
				io.github.hiroaaaa.ballsports.core.match.ScoreboardBlockEntity nearby =
						client.world != null
								? io.github.hiroaaaa.ballsports.core.match.ScoreboardMatchRegistry.findActiveMatchNear(client.world, client.player.getPos())
								: null;
				if (nearby != null && nearby.isIntermission() && nearby.isParticipant(client.player.getUuid())) {
					client.inGameHud.setOverlayMessage(
							Text.translatable("message.ballsports.scoreboard.intermission_serve_locked",
									nearby.getIntermissionSecondsRemaining()).formatted(Formatting.YELLOW),
							true);
					swingCooldown = 6;
					return;
				}
				boolean useCharge = chargedPower >= 0.0F;
				boolean backhand = BallSportsClientState.badmintonServeStyle() == BallSportsClientState.BadmintonServeStyle.BACKHAND;
				BallSportsClientState.BadmintonMotionType motion = backhand
						? BallSportsClientState.BadmintonMotionType.BADMINTON_SERVE_BACKHAND
						: BallSportsClientState.BadmintonMotionType.BADMINTON_SERVE_FOREHAND;
				BallSportsClientState.setLastStroke(backhand
						? StrokeType.BADMINTON_SERVE_BACKHAND
						: StrokeType.BADMINTON_SERVE_FOREHAND);
				BallSportsClientState.startBadmintonSwing(motion, visualWindup, false);
				ModNetworking.sendBadmintonServe(
						backhand, useCharge, Math.max(0.05F, chargedPower), BallSportsClientState.badmintonTier());
				swingCooldown = 8;
			}
		}

		if (attackDown && !attackKeyWasDown && swingCooldown <= 0) {
			attackKeyWasDown = true;
			BallSportsClientState.startBadmintonPress(false);
		} else if (!attackDown && attackKeyWasDown) {
			attackKeyWasDown = false;
			float visualWindup = BallSportsClientState.badmintonVisualChargeRatio();
			double p = BallSportsClientState.endBadmintonPress();
			boolean airborne = !client.player.isOnGround();
			boolean smashMotion = (airborne && p >= 0.55) || p >= 0.88;
			BallSportsClientState.BadmintonMotionType motion = smashMotion
					? BallSportsClientState.BadmintonMotionType.JUMP_SMASH
					: BallSportsClientState.BadmintonMotionType.HIGH_CLEAR_DRIVE;
			StrokeType shotStroke = smashMotion
					? StrokeType.CHOP_FOREHAND
					: (p >= 0.62 ? StrokeType.LOOP_FOREHAND : StrokeType.DRIVE_FOREHAND);
			BallSportsClientState.setLastStroke(shotStroke);
			BallSportsClientState.startBadmintonSwing(motion, visualWindup, airborne);
			ModNetworking.sendBadmintonSwing(p, false, airborne);
			swingCooldown = 3;
		} else if (!attackDown) {
			attackKeyWasDown = false;
		}

		if (useDown && !useKeyWasDown && swingCooldown <= 0) {
			useKeyWasDown = true;
			BallSportsClientState.startBadmintonPress(true);
		} else if (!useDown && useKeyWasDown) {
			useKeyWasDown = false;
			float visualWindup = BallSportsClientState.badmintonVisualChargeRatio();
			double p = BallSportsClientState.endBadmintonPress();
			boolean airborne = !client.player.isOnGround();
			BallSportsClientState.setLastStroke(StrokeType.PUSH_FOREHAND);
			BallSportsClientState.startBadmintonSwing(
					BallSportsClientState.BadmintonMotionType.UNDERHAND_SCOOP, visualWindup, airborne);
			ModNetworking.sendBadmintonSwing(p, true, airborne);
			swingCooldown = 3;
		} else if (!useDown) {
			useKeyWasDown = false;
		}
	}

	/**
	 * 松手 → 一次挥拍，力度来自蓄力时长。按住时不重复发包，松手才打出去，
	 * 这样「点一下」和「按住蓄力」的手感才分得开。
	 *
	 * 【左右键击球映射】
	 * - 左键：蓄力大 → 拉弧圈，否则 → 攻球
	 * - 右键：蓄力 ≥ 57% → 削球，否则 → 搓球
	 * 选择规则在服务端复算一遍（{@link StrokeType#select}），客户端这份只用于 HUD 预览与发包。
	 */
	private static void handleSwing(MinecraftClient client) {
		boolean holdingPaddle = PingPongPaddleItem.isPingPongPaddle(client.player.getMainHandStack());
		boolean noScreen = client.currentScreen == null;
		boolean attackDown = client.options.attackKey.isPressed() && holdingPaddle && noScreen;
		// 右键：手里拿球拍、副手没举着球时才是"搓/削"；潜行+右键仅在附近无可击打球时才留给清球
		boolean holdingBallOffhand = client.player.getOffHandStack().isOf(ModItems.PINGPONG_BALL);
		boolean allowCrouchChop = !client.player.isSneaking() || hasHittableBallNear(client);
		boolean useDown = client.options.useKey.isPressed() && holdingPaddle && noScreen
				&& !holdingBallOffhand && allowCrouchChop;

		if (swingCooldown > 0) {
			swingCooldown--;
		}

		// --- 左键：攻球 / 弧圈 ---
		if (attackDown && !attackKeyWasDown && swingCooldown <= 0) {
			attackKeyWasDown = true;
		} else if (!attackDown && attackKeyWasDown) {
			attackKeyWasDown = false;
			releaseSwing(client, false);
		} else if (!attackDown) {
			attackKeyWasDown = false;
		}

		// --- 右键：搓球 / 削球 ---
		if (useDown && !useKeyWasDown && swingCooldown <= 0) {
			useKeyWasDown = true;
		} else if (!useDown && useKeyWasDown) {
			useKeyWasDown = false;
			releaseSwing(client, true);
		} else if (!useDown) {
			useKeyWasDown = false;
		}
	}

	/** 统一处理挥拍松手：自动模式下击球瞬间（非发球）按 A/D 与球台位置联合求解上台前倾与侧偏变线。 */
	private static void releaseSwing(MinecraftClient client, boolean rightButton) {
		double windup = Math.sqrt(BallSportsClientState.chargeRatio());
		double power = BallSportsClientState.endCharge();
		BallSportsClientState.refreshAutoHand(client);
		StrokeType stroke = StrokeType.select(
				BallSportsClientState.hand() == PlayerHand.BACKHAND, rightButton, power);
		int strafeDir = (client.options.leftKey.isPressed() ? -1 : 0)
				+ (client.options.rightKey.isPressed() ? 1 : 0);
		if (BallSportsClientState.isAutoHandMode() && client.world != null && client.player != null) {
			io.github.hiroaaaa.ballsports.core.match.ScoreboardBlockEntity board =
					io.github.hiroaaaa.ballsports.core.match.ScoreboardMatchRegistry.findActiveMatchNear(client.world, client.player.getPos());
			boolean restricted = board != null && board.isParticipant(client.player.getUuid());
			boolean effTilt = BallSportsClientSettings.isAutoTilt() && (!restricted || board.isAllowAutoTilt());
			boolean effSide = BallSportsClientSettings.isAutoSideStrafe() && (!restricted || board.isAllowAutoSide());
			boolean effPower = BallSportsClientSettings.isAutoPower() && (!restricted || board.isAllowAutoPower());
			io.github.hiroaaaa.ballsports.sport.pingpong.physics.TableGeometry.SpatialContext ctx =
					io.github.hiroaaaa.ballsports.sport.pingpong.physics.TableGeometry.captureContext(client.world, client.player, null);
			if (ctx.hasBall && !ctx.isServe && (effTilt || effSide || effPower)) {
				io.github.hiroaaaa.ballsports.sport.pingpong.physics.TableGeometry.AutoAimResult aim =
						io.github.hiroaaaa.ballsports.sport.pingpong.physics.TableGeometry.solveAutoAim(
								ctx, stroke, power, BallSportsClientState.tilt(), BallSportsClientState.sideTilt(),
								strafeDir, effTilt, effSide, effPower, 1.0);
				power = aim.power;
				BallSportsClientState.applyAutoPose(aim.tilt, aim.sideTilt);
				syncPose();
			} else if (effSide && strafeDir != 0) {
				BallSportsClientState.applyAutoPose(BallSportsClientState.tilt(), strafeDir);
				syncPose();
			}
		}
		BallSportsClientState.setLastStroke(stroke);
		BallSportsClientState.startSwing(windup);
		int forwardInput = (client.options.forwardKey.isPressed() ? 1 : 0)
				- (client.options.backKey.isPressed() ? 1 : 0);
		boolean sneaking = client.player != null && client.player.isSneaking();
		float yawSwipe = recentYawSwipeDeg;
		recentYawSwipeDeg = 0.0F;
		ModNetworking.sendSwing(power, rightButton, strafeDir, forwardInput, sneaking, yawSwipe);
		swingCooldown = 4;
	}

	private static boolean hasHittableBallNear(MinecraftClient client) {
		if (client == null || client.world == null || client.player == null) {
			return false;
		}
		net.minecraft.util.math.Box search = client.player.getBoundingBox().expand(4.2);
		for (io.github.hiroaaaa.ballsports.sport.pingpong.entity.PingPongBallEntity ball : LoadedArea.entities(client.world,
				io.github.hiroaaaa.ballsports.sport.pingpong.entity.PingPongBallEntity.class, search,
				b -> !b.isRemoved() && !b.isReturning() && !b.isPointEnded())) {
			return true;
		}
		return false;
	}

	/** HUD 预览用：当前会打出哪一类击球（null = 没在蓄力）。 */
	public static StrokeType previewStroke(MinecraftClient client) {
		if (client.player == null) {
			return null;
		}
		if (client.player.getMainHandStack().getItem() instanceof BadmintonRacketItem) {
			double curPower = BallSportsClientState.isBadmintonPressed()
					? BallSportsClientState.badmintonHoldChargePower()
					: io.github.hiroaaaa.ballsports.sport.badminton.physics.BadmintonPhysics.powerForTier(BallSportsClientState.badmintonTier());
			if (useKeyWasDown) {
				return StrokeType.PUSH_FOREHAND;
			}
			if (attackKeyWasDown) {
				return (!client.player.isOnGround() && curPower >= 0.55) || curPower >= 0.88
						? StrokeType.CHOP_FOREHAND
						: (curPower >= 0.62 ? StrokeType.LOOP_FOREHAND : StrokeType.DRIVE_FOREHAND);
			}
			return null;
		}
		boolean backhand = BallSportsClientState.hand() == PlayerHand.BACKHAND;
		if (attackKeyWasDown) {
			return StrokeType.select(backhand, false, BallSportsClientState.hitPower());
		}
		if (useKeyWasDown) {
			return StrokeType.select(backhand, true, BallSportsClientState.hitPower());
		}
		return null;
	}

	/**
	 * 拍形/手型有变化就同步给服务端（服务端再转给别的玩家做第三人称渲染）。
	 *
	 * 未确认的时间超过 RESYNC_TICKS 才重发一次：发包 → 服务端广播回来 → 我们在
	 * {@code applyPose} 里标记已同步。既不会每 tick 刷包，丢包了也能自动补上。
	 */
	private static void syncPose() {
		boolean dirty = BallSportsClientState.consumePoseDirty() || BallSportsClientState.isPoseOutOfSync();
		if (!dirty) {
			outOfSyncTicks = 0;
			return;
		}
		if (outOfSyncTicks == 0 || outOfSyncTicks >= RESYNC_TICKS) {
			ModNetworking.sendPose(
					BallSportsClientState.tilt(), BallSportsClientState.sideTilt(), BallSportsClientState.hand());
			outOfSyncTicks = 1;
		} else {
			outOfSyncTicks++;
		}
	}

	private static void registerThirdPartyHudDetectors() {
		ThirdPartyHudSuppressor.registerDetector(ThirdPartyHudSuppressor.GAME_PINGPONG, mc ->
				isParticipantInSport(mc, io.github.hiroaaaa.ballsports.core.match.SportType.PINGPONG)
						|| PingPongPaddleItem.isHoldingAnyPaddle(mc.player)
						|| (mc.player.isUsingItem() && mc.player.getActiveItem().isOf(ModItems.PINGPONG_BALL)));
		ThirdPartyHudSuppressor.registerDetector(ThirdPartyHudSuppressor.GAME_BADMINTON, mc ->
				isParticipantInSport(mc, io.github.hiroaaaa.ballsports.core.match.SportType.BADMINTON)
						|| BadmintonRacketItem.isHoldingAnyRacket(mc.player)
						|| (mc.player.isUsingItem() && mc.player.getActiveItem().isOf(ModItems.SHUTTLECOCK)));
		ThirdPartyHudSuppressor.registerDetector(ThirdPartyHudSuppressor.GAME_VOLLEYBALL, mc ->
				io.github.hiroaaaa.ballsports.sport.volleyball.client.VolleyClient.active()
						|| isParticipantInSport(mc, io.github.hiroaaaa.ballsports.core.match.SportType.VOLLEYBALL));
		ThirdPartyHudSuppressor.registerDetector(ThirdPartyHudSuppressor.GAME_BASEBALL, mc ->
				BattingClient.active());
		ThirdPartyHudSuppressor.registerDetector(ThirdPartyHudSuppressor.GAME_BILLIARDS, mc ->
				io.github.hiroaaaa.ballsports.sport.billiards.client.BilliardsAimController.isInStance()
						|| io.github.hiroaaaa.ballsports.sport.billiards.client.BilliardsHudOverlay.target(mc) != null
						|| isParticipantInSport(mc, io.github.hiroaaaa.ballsports.core.match.SportType.BILLIARDS));
		ThirdPartyHudSuppressor.registerDetector(ThirdPartyHudSuppressor.GAME_SOCCER,
				io.github.hiroaaaa.ballsports.sport.soccer.client.SoccerClient::active);
		ThirdPartyHudSuppressor.registerDetector(ThirdPartyHudSuppressor.GAME_MAHJONG, mc ->
				TableSeatAccess.mahjong(mc) != null);
		ThirdPartyHudSuppressor.registerDetector(ThirdPartyHudSuppressor.GAME_CARD, mc -> {
			if (!(mc.player.getVehicle() instanceof io.github.hiroaaaa.ballsports.card.CardSeatEntity)) {
				return false;
			}
			io.github.hiroaaaa.ballsports.card.CardTableBlockEntity t =
					((io.github.hiroaaaa.ballsports.card.CardSeatEntity) mc.player.getVehicle()).table();
			return t != null && !t.isRemoved() && (!t.board() || t.rules.game() == io.github.hiroaaaa.ballsports.card.CardRules.Game.SPIRIT_FOLIOS) && t.seat(mc.player.getUuid()) >= 0;
		});
		ThirdPartyHudSuppressor.registerDetector(ThirdPartyHudSuppressor.GAME_XIANGQI, mc ->
				io.github.hiroaaaa.ballsports.xiangqi.client.XiangqiCrosshairController.seatedTable(mc) != null);
		ThirdPartyHudSuppressor.registerDetector(ThirdPartyHudSuppressor.GAME_AEROPLANE, mc -> {
			io.github.hiroaaaa.ballsports.card.CardTableBlockEntity t =
					io.github.hiroaaaa.ballsports.card.client.AirClient.seated(mc);
			return t != null && t.rules.game() == io.github.hiroaaaa.ballsports.card.CardRules.Game.AEROPLANE;
		});
		ThirdPartyHudSuppressor.registerDetector(ThirdPartyHudSuppressor.GAME_MONOPOLY, mc -> {
			io.github.hiroaaaa.ballsports.card.CardTableBlockEntity t =
					io.github.hiroaaaa.ballsports.card.client.AirClient.seated(mc);
			return t != null && (t.rules.game() == io.github.hiroaaaa.ballsports.card.CardRules.Game.MONOPOLY || t.mono != null);
		});
		ThirdPartyHudSuppressor.registerDetector(ThirdPartyHudSuppressor.GAME_STARLIGHT, mc -> {
			io.github.hiroaaaa.ballsports.card.CardTableBlockEntity t =
					io.github.hiroaaaa.ballsports.card.client.AirClient.seated(mc);
			return t != null && (t.rules.game() == io.github.hiroaaaa.ballsports.card.CardRules.Game.STARLIGHT || t.party != null);
		});
		ThirdPartyHudSuppressor.registerDetector(ThirdPartyHudSuppressor.GAME_WHACAMOLE,
				io.github.hiroaaaa.ballsports.whacamole.client.WhacAMoleClient::isPlaying);
		ThirdPartyHudSuppressor.registerDetector(ThirdPartyHudSuppressor.GAME_MOLEROULETTE,
				io.github.hiroaaaa.ballsports.moleroulette.client.MoleRouletteClient::isInActiveMatch);
	}

	/**
	 * Lightweight gate preventing unnecessary DrawContext flushes and GL depth-state toggles
	 * on frames where no mod HUD, subtitle, scoreboard banner, or active game overlay can draw.
	 */
	public static boolean hasVisibleModHud(MinecraftClient mc) {
		if (mc == null || mc.player == null || mc.world == null || mc.options.hudHidden) {
			return false;
		}
		if (ThirdPartyHudSuppressor.isCachedFrameActive()
				|| MaidVoiceSubtitleOverlay.hasActiveSubtitle(mc)
				|| !io.github.hiroaaaa.ballsports.core.match.ScoreboardMatchRegistry.trackedClientBoards().isEmpty()
				|| io.github.hiroaaaa.ballsports.sport.hockey.client.HockeyClient.prefersHockeyHud(mc)
				|| io.github.hiroaaaa.ballsports.sport.hockey.client.HockeyClient.cachedPuck(mc) != null
				|| io.github.hiroaaaa.ballsports.sport.soccer.client.SoccerClient.cachedHudBall(mc) != null
				|| io.github.hiroaaaa.ballsports.moleroulette.client.MoleRouletteClient.getHudMachine(mc) != null
				|| mc.player.getVehicle() != null
				|| PingPongPaddleItem.isHoldingAnyPaddle(mc.player)
				|| BadmintonRacketItem.isHoldingAnyRacket(mc.player)
				|| io.github.hiroaaaa.ballsports.sport.billiards.item.BilliardsCueItem.isHoldingCue(mc.player)
				|| io.github.hiroaaaa.ballsports.sport.soccer.Soccer.isSoccerItem(mc.player)
				|| mc.player.isUsingItem()) {
			return true;
		}
		if (!BallSportsClientSettings.isHideThirdPartyHudInGame() && ThirdPartyHudSuppressor.isAnyGameActive(mc)) {
			return true;
		}
		if (mc.crosshairTarget instanceof net.minecraft.util.hit.BlockHitResult) {
			net.minecraft.util.math.BlockPos hitPos = ((net.minecraft.util.hit.BlockHitResult) mc.crosshairTarget).getBlockPos();
			net.minecraft.block.Block block = io.github.hiroaaaa.ballsports.core.util.LoadedBlocks.stateOrAir(mc.world, hitPos).getBlock();
			return block instanceof io.github.hiroaaaa.ballsports.card.CardTableBlock
					|| block instanceof io.github.hiroaaaa.ballsports.card.CardTablePartBlock;
		}
		return false;
	}

	private static boolean isParticipantInSport(MinecraftClient mc, io.github.hiroaaaa.ballsports.core.match.SportType sport) {
		if (mc == null || mc.world == null || mc.player == null || sport == null) {
			return false;
		}
		io.github.hiroaaaa.ballsports.core.match.ScoreboardBlockEntity board =
				io.github.hiroaaaa.ballsports.core.match.ScoreboardMatchRegistry
						.findActiveMatchForParticipant(mc.world, mc.player.getUuid());
		return board != null && board.getSportType() == sport;
	}

	private static void syncBadmintonPose(MinecraftClient client) {
		if (client == null || client.player == null || client.world == null) {
			return;
		}
		boolean backhand = BallSportsClientState.badmintonServeStyle() == BallSportsClientState.BadmintonServeStyle.BACKHAND;
		byte holdState = 0;
		float charge = 0.0F;
		if (BallSportsClientState.isBadmintonServePressed()) {
			holdState = 2;
			charge = BallSportsClientState.badmintonServeVisualChargeRatio();
		} else if (BallSportsClientState.isBadmintonPressed()) {
			holdState = (byte) (BallSportsClientState.isBadmintonPressRight() ? 4 : 3);
			charge = BallSportsClientState.badmintonVisualChargeRatio();
		} else if (!BallSportsClientState.isBadmintonSwinging()
				&& client.player.getOffHandStack().isOf(ModItems.SHUTTLECOCK)
				&& !io.github.hiroaaaa.ballsports.sport.badminton.item.ShuttlecockItem.hasLiveRallyShuttleNear(
				client.world, client.player.getPos())) {
			holdState = 1;
			charge = backhand ? 0.42F : 0.26F;
		}

		boolean changed = holdState != lastBadmintonHoldState || backhand != lastBadmintonServeBackhand;
		if (holdState >= 2) {
			if (badmintonChargeSyncCooldown > 0) {
				badmintonChargeSyncCooldown--;
			}
			if (!changed && badmintonChargeSyncCooldown == 0 && Math.abs(charge - lastBadmintonHoldCharge) >= 0.08F) {
				changed = true;
			}
		} else {
			badmintonChargeSyncCooldown = 0;
		}
		if (changed) {
			lastBadmintonHoldState = holdState;
			lastBadmintonServeBackhand = backhand;
			lastBadmintonHoldCharge = charge;
			badmintonChargeSyncCooldown = 3;
			ModNetworking.sendBadmintonPose(holdState, backhand, charge);
		}
	}
}
