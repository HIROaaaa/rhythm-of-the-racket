package io.github.hiroaaaa.ballsports.core.match;

import io.github.hiroaaaa.ballsports.core.util.LoadedArea;
import io.github.hiroaaaa.ballsports.sport.badminton.entity.ShuttlecockEntity;
import io.github.hiroaaaa.ballsports.sport.badminton.physics.BadmintonCourtGeometry;
import io.github.hiroaaaa.ballsports.sport.pingpong.entity.PingPongBallEntity;
import io.github.hiroaaaa.ballsports.sport.pingpong.physics.TableGeometry;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

import java.util.Collections;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

/**
 * 记分牌与球台匹配的轻量注册表（两端分开追踪，避免扫描全区块）。
 */
public final class ScoreboardMatchRegistry {

	private static final double MAX_BIND_DISTANCE_SQ = 12.0 * 12.0;
	private static final double GIANT_BIND_DISTANCE_SQ = 56.0 * 56.0;

	private static final Set<ScoreboardBlockEntity> SERVER_BOARDS = ConcurrentHashMap.newKeySet();
	private static final Set<ScoreboardBlockEntity> CLIENT_BOARDS = ConcurrentHashMap.newKeySet();
	private static final Set<UUID> PENDING_MAID_SMASH_RESET = ConcurrentHashMap.newKeySet();
	private static final java.util.Map<UUID, Float> PARTICIPANT_STAMINA = new ConcurrentHashMap<>();
	private static final java.util.Map<BlockPos, FreePlayDoublesState> FREE_PLAY_DOUBLES = new ConcurrentHashMap<>();
	private static final java.util.Map<UUID, CelebrationState> CELEBRATING_ENTITIES = new ConcurrentHashMap<>();

	private static final class CelebrationState {
		final BlockPos boardPos;
		final Vec3d facePos;
		final long expireWorldTime;

		CelebrationState(BlockPos boardPos, Vec3d facePos, long expireWorldTime) {
			this.boardPos = boardPos;
			this.facePos = facePos;
			this.expireWorldTime = expireWorldTime;
		}
	}
	private static volatile Predicate<net.minecraft.entity.mob.MobEntity> maidTaskChecker;
	private static volatile Predicate<net.minecraft.entity.mob.MobEntity> maidBadmintonTaskChecker;
	private static volatile Predicate<net.minecraft.entity.mob.MobEntity> lunaticMaidChecker;
	private static volatile Predicate<net.minecraft.entity.mob.MobEntity> godlikeMaidChecker;
	private static volatile Predicate<net.minecraft.entity.Entity> maidEntityChecker;
	private static volatile MaidMatchBallBridge maidBallBridge;
	private static volatile MaidVenueBreakBridge maidVenueBreakBridge;

	/** 可选女仆联动比赛专用球检查/发球配发/回收桥接，保持 core 层零强依赖。 */
	public interface MaidMatchBallBridge {
		int countMatchBalls(LivingEntity maid, BlockPos boardPos, UUID sessionUuid);

		boolean hasAnyBallInHandOrInv(LivingEntity maid, Item expectedItem);

		boolean giveMatchBall(LivingEntity maid, ItemStack matchBall);

		int reclaimMaidMatchBalls(LivingEntity maid, BlockPos filterBoardPos, UUID filterSessionUuid,
								  boolean removeOnlyInvalid, int maxKeep);

		void reclaimNearbyMaids(ServerWorld world, Box venueBox, BlockPos filterBoardPos,
								UUID filterSessionUuid, boolean removeOnlyInvalid, UUID exemptUuid);
	}

	/** 场地方块被拆除时的女仆防传送稳定桥接。 */
	public interface MaidVenueBreakBridge {
		void onVenueBroken(ServerWorld world, Vec3d venueCenter, double radius);
	}

	private static final class FreePlayDoublesState {
		int points;
		UUID lastScoredBallUuid;
	}

	private ScoreboardMatchRegistry() {
	}

	public static void registerMaidHooks(Predicate<net.minecraft.entity.mob.MobEntity> taskChecker,
										 Predicate<net.minecraft.entity.mob.MobEntity> lunaticChecker,
										 Predicate<net.minecraft.entity.mob.MobEntity> godlikeChecker) {
		maidTaskChecker = taskChecker;
		lunaticMaidChecker = lunaticChecker;
		godlikeMaidChecker = godlikeChecker;
	}

	public static void registerBadmintonMaidHook(Predicate<net.minecraft.entity.mob.MobEntity> badmintonTaskChecker) {
		maidBadmintonTaskChecker = badmintonTaskChecker;
	}

	public static void registerMaidEntityHook(Predicate<net.minecraft.entity.Entity> entityChecker) {
		maidEntityChecker = entityChecker;
	}

	public static void registerMaidMatchBallBridge(MaidMatchBallBridge bridge) {
		maidBallBridge = bridge;
	}

	public static void registerMaidVenueBreakBridge(MaidVenueBreakBridge bridge) {
		maidVenueBreakBridge = bridge;
	}

	/**
	 * 乒乓球台/大型球台/羽毛球场地被拆除时：立刻中止受影响的记分赛，并将场地周边正在参赛或打球的女仆就地锚定，
	 * 严禁因为场地消失而触发车万女仆的远距 Home/Owner 瞬移。
	 */
	public static ScoreboardBlockEntity activeVolleyCourt(World world, Vec3d center) {
		if (!(world instanceof ServerWorld)) return null;
		for (ScoreboardBlockEntity board : SERVER_BOARDS) {
			if (board.getWorld() == world && !board.isRemoved() && board.isVolley() && board.isMatchActiveOrIntermission()
					&& board.volley.owns((ServerWorld)world, center)) return board;
		}
		return null;
	}

	public static void closeVolleyCourt(World world, Vec3d center) {
		ScoreboardBlockEntity board = activeVolleyCourt(world,center);
		if (board != null) board.resetMatch();
	}

	public static void notifyVenueBroken(World world, Vec3d venueCenter, double radius) {
		if (!(world instanceof ServerWorld) || venueCenter == null) {
			return;
		}
		ServerWorld sw = (ServerWorld) world;
		double maxSq = (radius + 14.0) * (radius + 14.0);
		for (ScoreboardBlockEntity board : SERVER_BOARDS) {
			if (board.isRemoved() || board.isBilliardsMode() || board.isSoccerMode() || board.getWorld() != sw || !board.isMatchActiveOrIntermission()) {
				continue;
			}
			if (Vec3d.ofCenter(board.getPos()).squaredDistanceTo(venueCenter) <= maxSq) {
				board.resetMatch();
			}
		}
		MaidVenueBreakBridge vb = maidVenueBreakBridge;
		if (vb != null) {
			vb.onVenueBroken(sw, venueCenter, radius);
		}
	}

	public static ScoreboardBlockEntity getLoadedActiveBoard(World world, BlockPos boardPos, UUID sessionUuid) {
		if (world == null || boardPos == null || !world.isChunkLoaded(boardPos)) {
			return null;
		}
		BlockEntity be = world.getBlockEntity(boardPos);
		if (!(be instanceof ScoreboardBlockEntity)) {
			return null;
		}
		ScoreboardBlockEntity board = (ScoreboardBlockEntity) be;
		if (board.isRemoved() || !board.isMatchActiveOrIntermission()) {
			return null;
		}
		if (sessionUuid != null && !sessionUuid.equals(board.getMatchSession())) {
			return null;
		}
		return board;
	}

	public static LivingEntity resolveActiveMatchServerEntity(World world, BlockPos boardPos, UUID sessionUuid) {
		if (!(world instanceof ServerWorld)) {
			return null;
		}
		ScoreboardBlockEntity board = getLoadedActiveBoard(world, boardPos, sessionUuid);
		return board != null ? board.resolveCurrentServerEntity((ServerWorld) world) : null;
	}

	public static int countMatchBallsForSession(LivingEntity entity, BlockPos boardPos, UUID sessionUuid) {
		if (entity == null) {
			return 0;
		}
		if (entity instanceof PlayerEntity) {
			return MatchBallHelper.countPlayerMatchBalls((PlayerEntity) entity, boardPos, sessionUuid);
		}
		MaidMatchBallBridge bridge = maidBallBridge;
		return bridge != null ? bridge.countMatchBalls(entity, boardPos, sessionUuid) : 0;
	}

	public static boolean hasMatchBallForSession(LivingEntity entity, BlockPos boardPos, UUID sessionUuid) {
		return countMatchBallsForSession(entity, boardPos, sessionUuid) > 0;
	}

	public static boolean hasAnyNormalBallInHandsOrMaid(LivingEntity entity, Item expectedItem) {
		if (entity == null || expectedItem == null) {
			return false;
		}
		if (entity instanceof PlayerEntity) {
			ItemStack off = entity.getOffHandStack();
			ItemStack main = entity.getMainHandStack();
			return (!MatchBallHelper.isMatchBall(off) && off.isOf(expectedItem))
					|| (!MatchBallHelper.isMatchBall(main) && main.isOf(expectedItem));
		}
		MaidMatchBallBridge bridge = maidBallBridge;
		return bridge != null && bridge.hasAnyBallInHandOrInv(entity, expectedItem);
	}

	public static boolean giveMatchBallToParticipant(LivingEntity entity, ItemStack matchBall) {
		if (entity == null || matchBall.isEmpty()) {
			return false;
		}
		if (entity instanceof ServerPlayerEntity) {
			return MatchBallHelper.givePlayerMatchBall((ServerPlayerEntity) entity, matchBall);
		}
		MaidMatchBallBridge bridge = maidBallBridge;
		return bridge != null && bridge.giveMatchBall(entity, matchBall);
	}

	public static void reclaimEntityMatchBalls(LivingEntity entity, BlockPos filterBoardPos, UUID filterSessionUuid,
											   boolean removeOnlyInvalid, int maxKeep) {
		if (entity == null) {
			return;
		}
		if (entity instanceof ServerPlayerEntity) {
			MatchBallHelper.reclaimPlayerMatchBalls(
					(ServerPlayerEntity) entity, filterBoardPos, filterSessionUuid, removeOnlyInvalid, maxKeep);
			return;
		}
		MaidMatchBallBridge bridge = maidBallBridge;
		if (bridge != null) {
			bridge.reclaimMaidMatchBalls(entity, filterBoardPos, filterSessionUuid, removeOnlyInvalid, maxKeep);
		}
	}

	public static void reclaimAllInvalidPlayerMatchBalls(ServerPlayerEntity player) {
		MatchBallHelper.reclaimPlayerMatchBalls(player, null, null, true, 0);
	}

	public static void reclaimAllPlayerMatchBallsUnconditionally(ServerPlayerEntity player) {
		MatchBallHelper.reclaimPlayerMatchBalls(player, null, null, false, 0);
	}

	public static void reclaimNearbyMaidsInBox(ServerWorld world, Box box, BlockPos filterBoardPos,
											   UUID filterSessionUuid, boolean removeOnlyInvalid, UUID exemptUuid) {
		MaidMatchBallBridge bridge = maidBallBridge;
		if (bridge != null && world != null && box != null) {
			bridge.reclaimNearbyMaids(world, box, filterBoardPos, filterSessionUuid, removeOnlyInvalid, exemptUuid);
		}
	}

	public static boolean isMaidInPingPongTask(net.minecraft.entity.mob.MobEntity mob) {
		Predicate<net.minecraft.entity.mob.MobEntity> checker = maidTaskChecker;
		return checker == null || checker.test(mob);
	}

	public static boolean isMaidInBadmintonTask(net.minecraft.entity.mob.MobEntity mob) {
		Predicate<net.minecraft.entity.mob.MobEntity> checker = maidBadmintonTaskChecker;
		return checker == null || checker.test(mob);
	}

	public static boolean isLunaticMaid(net.minecraft.entity.mob.MobEntity mob) {
		Predicate<net.minecraft.entity.mob.MobEntity> checker = lunaticMaidChecker;
		return checker != null && checker.test(mob);
	}

	public static boolean isGodlikeMaid(net.minecraft.entity.mob.MobEntity mob) {
		Predicate<net.minecraft.entity.mob.MobEntity> checker = godlikeMaidChecker;
		return checker != null && checker.test(mob);
	}

	/** 软依赖安全的女仆实体判定；未安装 TLM 时始终返回 false。 */
	public static boolean isMaidEntity(net.minecraft.entity.Entity entity) {
		Predicate<net.minecraft.entity.Entity> checker = maidEntityChecker;
		return checker != null && entity != null && checker.test(entity);
	}

	public static void notifyPlayerDisconnect(net.minecraft.server.MinecraftServer server,
											  net.minecraft.server.network.ServerPlayerEntity player) {
		if (player == null) {
			return;
		}
		reclaimAllPlayerMatchBallsUnconditionally(player);
		UUID uuid = player.getUuid();
		for (ScoreboardBlockEntity board : SERVER_BOARDS) {
			if (board.isRemoved()) {
				continue;
			}
			if (board.isMatchActiveOrIntermission() && board.isParticipant(uuid)) {
				board.notifyParticipantDisconnected(player.getName().getString());
			}
		}
	}

	public static void track(ScoreboardBlockEntity board) {
		if (board == null || board.getWorld() == null) {
			return;
		}
		Set<ScoreboardBlockEntity> set = board.getWorld().isClient ? CLIENT_BOARDS : SERVER_BOARDS;
		set.add(board);
	}

	public static void untrack(ScoreboardBlockEntity board) {
		SERVER_BOARDS.remove(board);
		CLIENT_BOARDS.remove(board);
	}

	public static void clearClient() {
		CLIENT_BOARDS.clear();
	}

	public static void onPlayerDisconnect(UUID playerUuid) {
		if (playerUuid == null) {
			return;
		}
		PARTICIPANT_STAMINA.remove(playerUuid);
		CELEBRATING_ENTITIES.remove(playerUuid);
		PENDING_MAID_SMASH_RESET.remove(playerUuid);
	}

	public static void onWorldUnload(ServerWorld world) {
		if (world == null) {
			return;
		}
		SERVER_BOARDS.removeIf(b -> b == null || b.isRemoved() || b.getWorld() == world);
		FREE_PLAY_DOUBLES.clear();
	}

	public static void onServerStopping() {
		SERVER_BOARDS.clear();
		PENDING_MAID_SMASH_RESET.clear();
		PARTICIPANT_STAMINA.clear();
		FREE_PLAY_DOUBLES.clear();
		CELEBRATING_ENTITIES.clear();
	}

	public static void tickServer(net.minecraft.server.MinecraftServer server) {
		if (server == null) {
			return;
		}
		for (ScoreboardBlockEntity board : SERVER_BOARDS) {
			if (board.isRemoved() || !(board.getWorld() instanceof ServerWorld)) {
				continue;
			}
			ServerWorld serverWorld = (ServerWorld) board.getWorld();
			if (board.isIntermission()) {
				board.tickIntermissionServer(serverWorld);
			}
			if (!board.isRemoved() && board.isMatchActiveOrIntermission()) {
				board.tickMatchBallOwnership(serverWorld);
			}
		}
	}

	/** 查找绑定到指定世界坐标附近球台的一块记分牌（优先正在比赛或间歇中的记分牌）。 */
	public static ScoreboardBlockEntity findBoardNear(World world, Vec3d pos) {
		if (world == null || pos == null) {
			return null;
		}
		Set<ScoreboardBlockEntity> set = world.isClient ? CLIENT_BOARDS : SERVER_BOARDS;
		if (set.isEmpty()) {
			return null;
		}
		Boolean giantAreaCached = null;
		ScoreboardBlockEntity bestPlaying = null;
		double bestPlayingDist = Double.MAX_VALUE;
		ScoreboardBlockEntity bestAny = null;
		double bestAnyDist = Double.MAX_VALUE;

		for (ScoreboardBlockEntity board : set) {
			if (board.isRemoved() || board.isBilliardsMode() || board.isSoccerMode() || board.getWorld() != world) {
				continue;
			}
			double dSq = Vec3d.ofCenter(board.getPos()).squaredDistanceTo(pos);
			double maxDistSq;
			if (board.isBadmintonMode()) {
				maxDistSq = 34.0 * 34.0;
			} else if (dSq <= MAX_BIND_DISTANCE_SQ) {
				maxDistSq = MAX_BIND_DISTANCE_SQ;
			} else if (dSq <= GIANT_BIND_DISTANCE_SQ) {
				if (giantAreaCached == null) {
					giantAreaCached = Boolean.valueOf(TableGeometry.findGiantTableNear(world, pos, 32.0) != null);
				}
				maxDistSq = giantAreaCached.booleanValue() ? GIANT_BIND_DISTANCE_SQ : MAX_BIND_DISTANCE_SQ;
			} else {
				continue;
			}
			if (dSq > maxDistSq) {
				continue;
			}
			if (board.isMatchActiveOrIntermission()) {
				if (dSq < bestPlayingDist) {
					bestPlayingDist = dSq;
					bestPlaying = board;
				}
			} else if (dSq < bestAnyDist) {
				bestAnyDist = dSq;
				bestAny = board;
			}
		}
		return bestPlaying != null ? bestPlaying : bestAny;
	}

	/** Finds the nearest soccer-configured ScoreboardBlockEntity within radius blocks. */
	public static ScoreboardBlockEntity findSoccerBoardNear(World world, Vec3d pos, double radius) {
		if (world == null || pos == null) {
			return null;
		}
		Set<ScoreboardBlockEntity> set = world.isClient ? CLIENT_BOARDS : SERVER_BOARDS;
		double maxSq = radius * radius;
		ScoreboardBlockEntity best = null;
		double bestDist = Double.MAX_VALUE;
		for (ScoreboardBlockEntity board : set) {
			if (board.isRemoved() || board.getWorld() != world || !board.isSoccerMode()) {
				continue;
			}
			double dSq = Vec3d.ofCenter(board.getPos()).squaredDistanceTo(pos);
			if (dSq <= maxSq && dSq < bestDist) {
				bestDist = dSq;
				best = board;
			}
		}
		return best;
	}

	/** 寻找距离指定位置最近、正在进行比赛或处于换边间歇的记分牌（未开赛/已结束返回 null）。 */
	public static ScoreboardBlockEntity findActiveMatchNear(World world, Vec3d pos) {
		ScoreboardBlockEntity board = findBoardNear(world, pos);
		return (board != null && board.isMatchActiveOrIntermission()) ? board : null;
	}

	public static Set<ScoreboardBlockEntity> trackedClientBoards() {
		return Collections.unmodifiableSet(CLIENT_BOARDS);
	}

	public static BlockPos findBilliardsVenuePos(World world, BlockPos board, BilliardsSeries.Rule rule) {
		if (world == null) {
			return null;
		}
		BlockPos best = null;
		double bestDistance = MAX_BIND_DISTANCE_SQ + 1.0e-6;
		for (BlockPos pos : BlockPos.iterateOutwards(board, 12, 3, 12)) {
			if (!world.isChunkLoaded(pos)) {
				continue;
			}
			BlockEntity block = world.getBlockEntity(pos);
			if (block instanceof BilliardsMatchVenue) {
				BilliardsMatchVenue venue = (BilliardsMatchVenue) block;
				double distance = board.getSquaredDistance(pos);
				if (venue.acceptsSeriesRule(rule) && distance < bestDistance) {
					best = pos.toImmutable();
					bestDistance = distance;
				}
			}
		}
		return best;
	}

	public static void notifyBilliardsRackWon(ServerWorld world, BlockPos boardPos, BlockPos tablePos,
											UUID session, int winningSide) {
		ScoreboardBlockEntity board = getLoadedActiveBoard(world, boardPos, session);
		if (board != null) {
			board.awardBilliardsRack(tablePos, session, winningSide);
		}
	}

	public static String getBilliardsMaidName(ServerWorld world, UUID maid) {
		java.util.function.BiFunction<ServerWorld, UUID, String> lookup = billiardsMaidName;
		return lookup == null ? "" : lookup.apply(world, maid);
	}

	private static volatile java.util.function.BiFunction<ServerWorld, UUID, String> billiardsMaidName;

	public static void registerBilliardsMaidLookup(java.util.function.BiFunction<ServerWorld, UUID, String> lookup) {
		billiardsMaidName = lookup;
	}

	/** 当全局默认配置变更时，刷新当前处于等待阶段且未手动覆写规则的同项目记分牌。 */
	public static void propagateGlobalConfigToWaitingBoards(SportType sport) {
		if (sport == null) {
			return;
		}
		for (ScoreboardBlockEntity board : SERVER_BOARDS) {
			if (!board.isRemoved()) {
				board.applyGlobalDefaultsIfNotCustomized(sport);
			}
		}
	}

	/** 在记分赛进行中判断球拍击球/回合结束时的裁判逻辑。 */
	public static void notifyPointWon(PingPongBallEntity ball, int winnerTableSideSign, String reasonKey) {
		if (ball == null || ball.getWorld().isClient) {
			return;
		}
		if (winnerTableSideSign == 0) {
			logJudge("丢弃 " + reasonKey + "：胜方侧符号为 0（球没有落在球台坐标系里）");
			return;
		}
		BlockPos tablePos = TableGeometry.findTable(ball.getWorld(), ball.getPos());
		Vec3d ref = tablePos != null ? TableGeometry.centerOf(ball.getWorld(), tablePos) : ball.getPos();
		ScoreboardBlockEntity board = findJudgeBoard(ball, ref);
		if (board == null) {
			logJudge("丢弃 " + reasonKey + "：附近没有正在比赛的记分牌（球位 " + fmt(ball.getPos()) + "）");
			return;
		}
		// 【不要把发球人当唯一依据】一票否决发球人会误杀两类正常球：
		// ① 场上还有别的女仆/玩家随手抛球时，那一颗球的 serveOwner 不是参赛者，
		//    但被参赛者接打后本该照常判分；② 球被中途替换/回收过。
		// 现在只要「发球人」或「最后击球人」有任一在参赛名单里就算本场的球。
		UUID serveOwner = ball.getServeOwnerUuid();
		UUID lastHitter = ball.getLastHitterUuid();
		if (!board.isParticipant(serveOwner) && !board.isParticipant(lastHitter)) {
			logJudge("丢弃 " + reasonKey + "：发球人与最后击球人都不是本场参赛者（散球）");
			return;
		}
		if ("doubles_serve_court".equals(reasonKey) && ball.getWorld() instanceof net.minecraft.server.world.ServerWorld) {
			net.minecraft.util.math.Box msgBox = net.minecraft.util.math.Box.of(ref, 28.0, 14.0, 28.0);
			for (PlayerEntity p : LoadedArea.entities(((net.minecraft.server.world.ServerWorld) ball.getWorld()), PlayerEntity.class, msgBox, e -> !e.isSpectator())) {
				p.sendMessage(net.minecraft.text.Text.translatable("message.ballsports.scoreboard.doubles_serve_court")
						.formatted(net.minecraft.util.Formatting.RED), false);
			}
		}
		board.noteJudge(reasonKey + " 胜方侧=" + winnerTableSideSign);
		board.awardPointBySideSign(ball.getUuid(), winnerTableSideSign, reasonKey, ball.hadSmashThisShot());
	}

	/**
	 * 找本回合的裁判记分牌。
	 *
	 * <p>仅按球台中心 12 格内查找时，一旦记分牌摆得较远或球飞出十余格便会丢失判分。
	 * 因此采用四级回退策略：击球时记录的记分牌 → 球台中心附近 → 球附近 → 同世界最近的、且参赛者与这颗球有关的进行中比赛。</p>
	 */
	private static ScoreboardBlockEntity findJudgeBoard(PingPongBallEntity ball, Vec3d ref) {
		// ① 击球时记下的那块记分牌（最可靠：与球最后飞到哪里无关）
		if (ball.getMatchBoardPos() != null && ball.getWorld().isChunkLoaded(ball.getMatchBoardPos()) && ball.getWorld() instanceof net.minecraft.server.world.ServerWorld) {
			net.minecraft.block.entity.BlockEntity be =
					ball.getWorld().getBlockEntity(ball.getMatchBoardPos());
			if (be instanceof ScoreboardBlockEntity
					&& ((ScoreboardBlockEntity) be).getPhase() == ScoreboardBlockEntity.PHASE_PLAYING) {
				return (ScoreboardBlockEntity) be;
			}
		}
		// ② 球台中心附近（常规情况）
		ScoreboardBlockEntity board = findActiveMatchNear(ball.getWorld(), ref);
		if (board == null) {
			// ③ 球自己附近
			board = findActiveMatchNear(ball.getWorld(), ball.getPos());
		}
		if (board == null) {
			double best = Double.MAX_VALUE;
			for (ScoreboardBlockEntity candidate : SERVER_BOARDS) {
				if (candidate.isRemoved() || candidate.getWorld() != ball.getWorld()
						|| candidate.isBilliardsMode() || candidate.getPhase() != ScoreboardBlockEntity.PHASE_PLAYING) {
					continue;
				}
				if (!candidate.isParticipant(ball.getLastHitterUuid())
						&& !candidate.isParticipant(ball.getServeOwnerUuid())) {
					continue;
				}
				double d = Vec3d.ofCenter(candidate.getPos()).squaredDistanceTo(ball.getPos());
				if (d < best) {
					best = d;
					board = candidate;
				}
			}
			if (board != null) {
				logJudge("记分牌远距兜底命中：" + fmt(Vec3d.ofCenter(board.getPos())));
			}
		}
		return board;
	}

	private static void logJudge(String message) {
		io.github.hiroaaaa.ballsports.BallSportsMod.LOGGER.info("[judge] {}", message);
	}

	private static String fmt(Vec3d v) {
		return String.format("(%.1f, %.1f, %.1f)", v.x, v.y, v.z);
	}

	public static void notifyServeLet(PingPongBallEntity ball) {
		if (ball == null || ball.getWorld().isClient) {
			return;
		}
		BlockPos tablePos = TableGeometry.findTable(ball.getWorld(), ball.getPos());
		Vec3d ref = tablePos != null ? TableGeometry.centerOf(ball.getWorld(), tablePos) : ball.getPos();
		ScoreboardBlockEntity board = findActiveMatchNear(ball.getWorld(), ref);
		if (board != null) {
			board.reportLet(ball.getUuid());
		}
	}

	/** 是否处于由记分牌托管的正式比赛，且严格限制发球必须在己台先弹跳。 */
	public static boolean isMatchServeEnforced(PingPongBallEntity ball) {
		if (ball == null || ball.getWorld().isClient) {
			return false;
		}
		BlockPos tablePos = TableGeometry.findTable(ball.getWorld(), ball.getPos());
		Vec3d ref = tablePos != null ? TableGeometry.centerOf(ball.getWorld(), tablePos) : ball.getPos();
		return findActiveMatchNear(ball.getWorld(), ref) != null;
	}

	/** 若记分赛处于换边间歇或发球人不是当前发球权拥有者，返回 false 并给出 ActionBar 提示。 */
	public static boolean checkServeAllowed(PlayerEntity player, Vec3d tableRef) {
		if (player == null || player.getWorld().isClient) {
			return true;
		}
		ScoreboardBlockEntity board = findActiveMatchNear(player.getWorld(), tableRef);
		if (board == null) {
			return true;
		}
		if (board.isIntermission() && board.isParticipant(player.getUuid())) {
			String key = board.getIntermissionReason() == MatchIntermissionReason.MATCH_START_PREP
					? "message.ballsports.scoreboard.start_prep_serve_locked"
					: "message.ballsports.scoreboard.intermission_serve_locked";
			player.sendMessage(
					net.minecraft.text.Text.translatable(key, board.getIntermissionSecondsRemaining())
							.formatted(net.minecraft.util.Formatting.YELLOW),
					true);
			return false;
		}
		if (!board.isParticipant(player.getUuid())) {
			return true;
		}
		if (board.isNoRulesMode()) {
			int mySide = board.assignedSideSign(player.getUuid());
			if (mySide != 0 && mySide != board.sideSignOfServer()) {
				player.sendMessage(
						net.minecraft.text.Text.translatable("message.ballsports.scoreboard.not_your_serve",
								board.getCurrentServerName()).formatted(net.minecraft.util.Formatting.RED),
						true);
				return false;
			}
			return true;
		}
		UUID expected = board.getCurrentServerUuid();
		if (expected != null && !expected.equals(player.getUuid())) {
			player.sendMessage(
					net.minecraft.text.Text.translatable("message.ballsports.scoreboard.not_your_serve",
							board.getCurrentServerName()).formatted(net.minecraft.util.Formatting.RED),
					true);
			return false;
		}
		if (board.isBadmintonMode()) {
			io.github.hiroaaaa.ballsports.sport.badminton.physics.BadmintonCourtGeometry.CourtSpec court =
					io.github.hiroaaaa.ballsports.sport.badminton.physics.BadmintonCourtGeometry.findCourtSpec(player.getWorld(), player.getPos());
			if (court != null) {
				int mySide = board.assignedSideSign(player.getUuid());
				if (mySide == 0) {
					mySide = court.sideSignOf(player.getPos());
				}
				boolean expectRight = board.isCurrentBadmintonServeRightCourt();
				double rightCoord = player.getPos().subtract(court.center).dotProduct(court.serviceRightAxis(mySide));
				if ((expectRight && rightCoord < -0.25) || (!expectRight && rightCoord > 0.25)) {
					player.sendMessage(
							net.minecraft.text.Text.translatable(expectRight
											? "message.ballsports.scoreboard.badminton_stand_right"
											: "message.ballsports.scoreboard.badminton_stand_left")
									.formatted(net.minecraft.util.Formatting.YELLOW),
							true);
				}
			}
		} else if (board.isDoublesMode()) {
			BlockPos tablePos = TableGeometry.findTable(player.getWorld(), player.getPos());
			if (tablePos != null && player.getWorld().isChunkLoaded(tablePos)) {
				net.minecraft.block.BlockState st = player.getWorld().getBlockState(tablePos);
				boolean alongX = !st.isOf(io.github.hiroaaaa.ballsports.core.registry.ModBlocks.PINGPONG_TABLE)
						|| st.get(io.github.hiroaaaa.ballsports.sport.pingpong.block.PingPongTableBlock.ALONG_X);
				Vec3d center = TableGeometry.centerOf(player.getWorld(), tablePos);
				Vec3d uAxis = alongX ? new Vec3d(1.0, 0.0, 0.0) : new Vec3d(0.0, 0.0, 1.0);
				int mySide = board.assignedSideSign(player.getUuid());
				if (mySide != 0) {
					Vec3d serverOppDir = uAxis.multiply(-mySide);
					Vec3d serverRight = serverOppDir.crossProduct(new Vec3d(0.0, 1.0, 0.0)).normalize();
					double rightPos = player.getPos().subtract(center).dotProduct(serverRight);
					if (rightPos < -0.25) {
						player.sendMessage(
								net.minecraft.text.Text.translatable("message.ballsports.scoreboard.doubles_stand_right")
										.formatted(net.minecraft.util.Formatting.YELLOW),
								true);
					}
				}
			}
		}
		return true;
	}

	/** 记分赛回合结束后返回当前轮到发球的选手实体（玩家或女仆），供乒乓球自动飞回其身上。 */
	public static net.minecraft.entity.LivingEntity resolveActiveMatchServerEntity(World world, Vec3d ballPos) {
		if (!(world instanceof net.minecraft.server.world.ServerWorld) || ballPos == null) {
			return null;
		}
		BlockPos tablePos = TableGeometry.findTable(world, ballPos);
		Vec3d ref = tablePos != null ? TableGeometry.centerOf(world, tablePos) : ballPos;
		ScoreboardBlockEntity board = findActiveMatchNear(world, ref);
		if (board == null) {
			return null;
		}
		return board.resolveCurrentServerEntity((net.minecraft.server.world.ServerWorld) world);
	}

	/**
	 * 用「本回合记住的记分牌」解析当前发球人。
	 *
	 * <p>必杀把球打飞十几格后，球的落点附近既没有球台也没有记分牌，
	 * 按位置查会返回 null → 球就回给"最近的玩家"（回错人、还打乱发球轮换）。
	 * 这个方法只看球上记下的那块记分牌，与球飞多远无关。</p>
	 */
	public static net.minecraft.entity.LivingEntity resolveMatchServerEntityForBoard(PingPongBallEntity ball) {
		if (ball == null || !(ball.getWorld() instanceof net.minecraft.server.world.ServerWorld)) {
			return null;
		}
		BlockPos boardPos = ball.getMatchBoardPos();
		if (boardPos == null) {
			return null;
		}
		net.minecraft.block.entity.BlockEntity be = ball.getWorld().isChunkLoaded(boardPos) ? ball.getWorld().getBlockEntity(boardPos) : null;
		if (!(be instanceof ScoreboardBlockEntity)) {
			return null;
		}
		ScoreboardBlockEntity board = (ScoreboardBlockEntity) be;
		if (board.getPhase() != ScoreboardBlockEntity.PHASE_PLAYING) {
			return null;
		}
		return board.resolveCurrentServerEntity((net.minecraft.server.world.ServerWorld) ball.getWorld());
	}

	/** 自由双打（未开记分牌时）记录回合结束并按每 2 分轮换发球顺位（0..3：负1→正1→负2→正2）。 */
	public static void recordFreePlayPoint(World world, BlockPos tablePos, UUID ballUuid) {
		if (world == null || world.isClient || tablePos == null || ballUuid == null) {
			return;
		}
		if (!world.isChunkLoaded(tablePos)) return;
		net.minecraft.block.BlockState state = world.getBlockState(tablePos);
		BlockPos origin = state.isOf(io.github.hiroaaaa.ballsports.core.registry.ModBlocks.PINGPONG_TABLE)
				? io.github.hiroaaaa.ballsports.sport.pingpong.block.PingPongTableBlock.originOf(tablePos, state)
				: tablePos;
		FreePlayDoublesState st = FREE_PLAY_DOUBLES.computeIfAbsent(origin, k -> new FreePlayDoublesState());
		if (ballUuid.equals(st.lastScoredBallUuid)) {
			return;
		}
		st.lastScoredBallUuid = ballUuid;
		st.points++;
		if (world instanceof net.minecraft.server.world.ServerWorld && findActiveMatchNear(world, Vec3d.ofCenter(origin)) == null) {
			net.minecraft.util.math.Box nearBox = net.minecraft.util.math.Box.of(Vec3d.ofCenter(origin), 16.0, 8.0, 16.0);
			int paddleHolders = LoadedArea.entities(world, net.minecraft.entity.LivingEntity.class, nearBox,
					e -> e.isAlive() && io.github.hiroaaaa.ballsports.sport.pingpong.item.PingPongPaddleItem.isPingPongPaddle(e.getMainHandStack())).size();
			if (paddleHolders >= 3 && (st.points & 1) == 0) {
				int turn = (st.points / 2) & 3;
				String sideKey = (turn == 0 || turn == 2) ? "gui.ballsports.scoreboard.team_red" : "gui.ballsports.scoreboard.team_blue";
				int playerNum = (turn / 2) + 1;
				for (PlayerEntity p : LoadedArea.entities(world, PlayerEntity.class, nearBox, e -> !e.isSpectator())) {
					p.sendMessage(net.minecraft.text.Text.translatable(
							"message.ballsports.freeplay.doubles_serve_turn",
							net.minecraft.text.Text.translatable(sideKey), playerNum)
							.formatted(net.minecraft.util.Formatting.AQUA), true);
				}
			}
		}
	}

	/** 自由双打当前发球轮次索引（0=负队1号, 1=正队1号, 2=负队2号, 3=正队2号），每 2 分换发。 */
	public static int freePlayServeTurn(World world, BlockPos tablePos) {
		if (world == null || tablePos == null) {
			return 0;
		}
		if (!world.isChunkLoaded(tablePos)) return 0;
		net.minecraft.block.BlockState state = world.getBlockState(tablePos);
		BlockPos origin = state.isOf(io.github.hiroaaaa.ballsports.core.registry.ModBlocks.PINGPONG_TABLE)
				? io.github.hiroaaaa.ballsports.sport.pingpong.block.PingPongTableBlock.originOf(tablePos, state)
				: tablePos;
		FreePlayDoublesState st = FREE_PLAY_DOUBLES.get(origin);
		return st == null ? 0 : ((st.points / 2) & 3);
	}

	/** 是否处于由记分牌托管的双打正式比赛（需执行对角发球区与轮流击球次序）。 */
	public static boolean isDoublesMatchEnforced(PingPongBallEntity ball) {
		if (ball == null || ball.getWorld().isClient) {
			return false;
		}
		BlockPos tablePos = TableGeometry.findTable(ball.getWorld(), ball.getPos());
		Vec3d ref = tablePos != null ? TableGeometry.centerOf(ball.getWorld(), tablePos) : ball.getPos();
		ScoreboardBlockEntity board = findActiveMatchNear(ball.getWorld(), ref);
		return board != null && board.isDoublesMode();
	}

	/** 记分赛中记录一次实际击球（统计多拍与球速），双打模式下额外校验轮流击球次序。 */
	public static boolean onMatchBallHit(PingPongBallEntity ball, net.minecraft.entity.LivingEntity hitter, boolean wasServe) {
		if (ball == null || hitter == null || ball.getWorld().isClient) {
			return true;
		}
		BlockPos tablePos = TableGeometry.findTable(ball.getWorld(), ball.getPos());
		Vec3d ref = tablePos != null ? TableGeometry.centerOf(ball.getWorld(), tablePos) : ball.getPos();
		ScoreboardBlockEntity board = findActiveMatchNear(ball.getWorld(), ref);
		if (board == null) {
			return true;
		}
		// 【关键】击球瞬间球一定还在球台旁边，这时把裁判记分牌记到球上：
		// 之后哪怕必杀把球打飞十几格，回合结束时也能凭这块记分牌判分，不再依赖落点附近有没有球台。
		if (board.isParticipant(hitter.getUuid())) {
			ball.setMatchBoardPos(board.getPos());
		}
		double speedBps = ball.getPhysicsVelocity().length() * 20.0;
		board.recordMatchHit(speedBps);
		if (!board.isDoublesMode() || !board.isParticipant(hitter.getUuid())) {
			return true;
		}
		return board.handleDoublesBallHit(ball, hitter.getUuid(), wasServe);
	}

	/** 清空参赛选手（玩家或女仆）的必杀蓄力条与激活状态，并立即同步玩家 HUD。 */
	public static void clearParticipantSmash(net.minecraft.server.world.ServerWorld world, UUID participantUuid) {
		if (participantUuid == null) {
			return;
		}
		io.github.hiroaaaa.ballsports.core.server.PaddlePoseTracker.State pose = io.github.hiroaaaa.ballsports.core.server.PaddlePoseTracker.get(participantUuid);
		if (pose != null) {
			pose.smashMeter = 0.0F;
			pose.smashActive = false;
		}
		if (world != null && world.getServer() != null) {
			net.minecraft.server.network.ServerPlayerEntity player = world.getServer().getPlayerManager().getPlayer(participantUuid);
			if (player != null) {
				io.github.hiroaaaa.ballsports.core.server.PaddlePoseTracker.State live = io.github.hiroaaaa.ballsports.core.server.PaddlePoseTracker.get(player);
				live.smashMeter = 0.0F;
				live.smashActive = false;
				io.github.hiroaaaa.ballsports.core.server.PaddlePoseTracker.broadcast(world.getServer(), player, true);
				return;
			}
		}
		// Only enqueue non-player sports maid UUIDs (never human players or ambient mobs).
		if (world != null) {
			net.minecraft.entity.Entity ent = world.getEntity(participantUuid);
			if (ent instanceof net.minecraft.entity.mob.MobEntity && isEligibleSmashResetMaid((net.minecraft.entity.mob.MobEntity) ent)) {
				PENDING_MAID_SMASH_RESET.add(participantUuid);
			}
		}
	}

	private static boolean isEligibleSmashResetMaid(net.minecraft.entity.mob.MobEntity mob) {
		if (mob == null || !mob.isAlive()) {
			return false;
		}
		Predicate<net.minecraft.entity.mob.MobEntity> pp = maidTaskChecker;
		Predicate<net.minecraft.entity.mob.MobEntity> bd = maidBadmintonTaskChecker;
		if ((pp != null && pp.test(mob)) || (bd != null && bd.test(mob))) {
			return true;
		}
		Predicate<net.minecraft.entity.Entity> me = maidEntityChecker;
		return me != null && me.test(mob);
	}

	/** 清空某位置附近全部玩家与女仆的必杀累计条（用于每一分/每一小局刷新）。 */
	public static void clearRallySmashNear(World world, Vec3d center) {
		if (!(world instanceof net.minecraft.server.world.ServerWorld) || center == null) {
			return;
		}
		net.minecraft.server.world.ServerWorld serverWorld = (net.minecraft.server.world.ServerWorld) world;
		TableGeometry.TableSpec giant = TableGeometry.findGiantTableNear(world, center, 42.0);
		net.minecraft.util.math.Box box = giant != null
				? net.minecraft.util.math.Box.of(giant.center, 96.0, 18.0, 96.0)
				: net.minecraft.util.math.Box.of(center, 24.0, 10.0, 24.0);
		for (net.minecraft.server.network.ServerPlayerEntity player : LoadedArea.entities(serverWorld,
				net.minecraft.server.network.ServerPlayerEntity.class, box, p -> !p.isSpectator())) {
			clearParticipantSmash(serverWorld, player.getUuid());
		}
		for (net.minecraft.entity.mob.MobEntity mob : LoadedArea.entities(serverWorld,
				net.minecraft.entity.mob.MobEntity.class, box, ScoreboardMatchRegistry::isEligibleSmashResetMaid)) {
			PENDING_MAID_SMASH_RESET.add(mob.getUuid());
		}
	}

	/** 女仆 AI 消费一次来自记分牌的必杀清零标记。 */
	public static boolean consumeMaidSmashReset(UUID maidUuid) {
		return maidUuid != null && PENDING_MAID_SMASH_RESET.remove(maidUuid);
	}

	// ==================================================================
	// 羽毛球比赛裁判 / 记分 / 发球权解析
	// ==================================================================

	public static ScoreboardBlockEntity findMatchBoardForShuttle(ShuttlecockEntity shuttle) {
		if (shuttle == null || shuttle.getWorld() == null) {
			return null;
		}
		if (shuttle.getMatchBoardPos() != null && shuttle.getWorld().isChunkLoaded(shuttle.getMatchBoardPos())) {
			net.minecraft.block.entity.BlockEntity be = shuttle.getWorld().getBlockEntity(shuttle.getMatchBoardPos());
			if (be instanceof ScoreboardBlockEntity) {
				ScoreboardBlockEntity board = (ScoreboardBlockEntity) be;
				if (!board.isBilliardsMode() && board.getPhase() == ScoreboardBlockEntity.PHASE_PLAYING) {
					return board;
				}
			}
		}
		BadmintonCourtGeometry.CourtSpec court = BadmintonCourtGeometry.findCourtSpec(shuttle.getWorld(), shuttle.getPos());
		Vec3d ref = court != null ? court.center : shuttle.getPos();
		ScoreboardBlockEntity board = findActiveMatchNear(shuttle.getWorld(), ref);
		if (board == null) {
			board = findActiveMatchNear(shuttle.getWorld(), shuttle.getPos());
		}
		return board;
	}

	public static ScoreboardBlockEntity findJudgeBoardForBadminton(ShuttlecockEntity shuttle, Vec3d ref) {
		if (shuttle == null || shuttle.getWorld().isClient) {
			return null;
		}
		if (shuttle.getMatchBoardPos() != null && shuttle.getWorld().isChunkLoaded(shuttle.getMatchBoardPos())) {
			net.minecraft.block.entity.BlockEntity be = shuttle.getWorld().getBlockEntity(shuttle.getMatchBoardPos());
			if (be instanceof ScoreboardBlockEntity
					&& ((ScoreboardBlockEntity) be).getPhase() == ScoreboardBlockEntity.PHASE_PLAYING) {
				return (ScoreboardBlockEntity) be;
			}
		}
		ScoreboardBlockEntity board = findActiveMatchNear(shuttle.getWorld(), ref != null ? ref : shuttle.getPos());
		if (board == null) {
			board = findActiveMatchNear(shuttle.getWorld(), shuttle.getPos());
		}
		if (board == null) {
			double best = Double.MAX_VALUE;
			for (ScoreboardBlockEntity candidate : SERVER_BOARDS) {
				if (candidate.isRemoved() || candidate.getWorld() != shuttle.getWorld()
						|| candidate.isBilliardsMode() || candidate.getPhase() != ScoreboardBlockEntity.PHASE_PLAYING) {
					continue;
				}
				if (!candidate.isParticipant(shuttle.getLastHitterUuid())
						&& !candidate.isParticipant(shuttle.getServeOwnerUuid())) {
					continue;
				}
				double d = Vec3d.ofCenter(candidate.getPos()).squaredDistanceTo(shuttle.getPos());
				if (d < best) {
					best = d;
					board = candidate;
				}
			}
		}
		return board;
	}

	public static void notifyBadmintonPointWon(ShuttlecockEntity shuttle, int winnerSide, String reasonKey) {
		if (shuttle == null || shuttle.getWorld().isClient || winnerSide == 0) {
			return;
		}
		BadmintonCourtGeometry.CourtSpec court = BadmintonCourtGeometry.findCourtSpec(shuttle.getWorld(), shuttle.getPos());
		Vec3d ref = court != null ? court.center : shuttle.getPos();
		ScoreboardBlockEntity board = findJudgeBoardForBadminton(shuttle, ref);
		if (board == null) {
			return;
		}
		UUID serveOwner = shuttle.getServeOwnerUuid();
		UUID lastHitter = shuttle.getLastHitterUuid();
		if (!board.isParticipant(serveOwner) && !board.isParticipant(lastHitter)) {
			return;
		}
		if ("badminton_under_net".equals(reasonKey) || "badminton_serve_short".equals(reasonKey)
				|| "badminton_serve_long".equals(reasonKey)
				|| "badminton_serve_wrong_court".equals(reasonKey)) {
			if (shuttle.getWorld() instanceof ServerWorld) {
				net.minecraft.util.math.Box msgBox = net.minecraft.util.math.Box.of(ref, 32.0, 16.0, 32.0);
				for (PlayerEntity p : LoadedArea.entities(((ServerWorld) shuttle.getWorld()), PlayerEntity.class, msgBox, e -> !e.isSpectator())) {
					p.sendMessage(net.minecraft.text.Text.translatable("message.ballsports.scoreboard." + reasonKey)
							.formatted(net.minecraft.util.Formatting.RED), false);
				}
			}
		}
		board.noteJudge(reasonKey + " 胜方侧=" + winnerSide);
		board.awardPointBySideSign(shuttle.getUuid(), winnerSide, reasonKey, shuttle.hadSmashThisShot());
	}

	public static boolean onBadmintonShuttleHit(ShuttlecockEntity shuttle, LivingEntity hitter, boolean wasServe) {
		if (shuttle == null || hitter == null || shuttle.getWorld().isClient) {
			return true;
		}
		BadmintonCourtGeometry.CourtSpec court = BadmintonCourtGeometry.findCourtSpec(shuttle.getWorld(), shuttle.getPos());
		Vec3d ref = court != null ? court.center : shuttle.getPos();
		ScoreboardBlockEntity board = findActiveMatchNear(shuttle.getWorld(), ref);
		if (board == null) {
			return true;
		}
		if (board.isParticipant(hitter.getUuid())) {
			shuttle.setMatchBoardPos(board.getPos());
		}
		double speedBps = shuttle.getPhysicsVelocity().length() * 20.0;
		board.recordMatchHit(speedBps);
		return true;
	}

	public static LivingEntity resolveShuttleMatchServerEntity(ShuttlecockEntity shuttle) {
		if (shuttle == null || !(shuttle.getWorld() instanceof ServerWorld)) {
			return null;
		}
		ScoreboardBlockEntity board = findMatchBoardForShuttle(shuttle);
		if (board == null || board.getPhase() != ScoreboardBlockEntity.PHASE_PLAYING) {
			return null;
		}
		return board.resolveCurrentServerEntity((ServerWorld) shuttle.getWorld());
	}

	// ==================================================================
	// 比赛体力统一管理（玩家 + 车万女仆共用）
	// ==================================================================

	public static ScoreboardBlockEntity findActiveMatchForParticipant(World world, UUID uuid) {
		if (world == null || uuid == null) {
			return null;
		}
		Set<ScoreboardBlockEntity> set = world.isClient ? CLIENT_BOARDS : SERVER_BOARDS;
		for (ScoreboardBlockEntity board : set) {
			if (!board.isRemoved() && board.getWorld() == world
					&& board.isMatchActiveOrIntermission()
					&& board.isParticipant(uuid)) {
				return board;
			}
		}
		return null;
	}

	public static boolean isStaminaActiveFor(World world, UUID uuid) {
		ScoreboardBlockEntity board = findActiveMatchForParticipant(world, uuid);
		return board != null && board.isStaminaEnabled();
	}

	public static float getStaminaDrainMultiplier(World world, UUID uuid) {
		ScoreboardBlockEntity board = findActiveMatchForParticipant(world, uuid);
		int pct = board != null ? board.getStaminaDrainPercent() : BallSportsMatchConfig.getDefaultStaminaDrainPercent();
		return MatchStamina.drainMultiplier(pct);
	}

	/** 获取乒乓球「常规击球球速百分比」倍率（先查进行中记分赛规则，再回退全局乒乓球默认配置）。 */
	public static double getPingPongNormalSpeedMultiplier(World world, Vec3d pos, UUID hitterUuid) {
		int pct = resolvePingPongSpeedPercent(world, pos, hitterUuid, false);
		return PingPongSpeedConfig.multiplier(pct);
	}

	/** 获取乒乓球「必杀模式球速百分比」倍率（先查进行中记分赛规则，再回退全局乒乓球默认配置）。 */
	public static double getPingPongUltimateSpeedMultiplier(World world, Vec3d pos, UUID hitterUuid) {
		int pct = resolvePingPongSpeedPercent(world, pos, hitterUuid, true);
		return PingPongSpeedConfig.multiplier(pct);
	}

	private static int resolvePingPongSpeedPercent(World world, Vec3d pos, UUID hitterUuid, boolean ultimate) {
		ScoreboardBlockEntity board = hitterUuid != null ? findActiveMatchForParticipant(world, hitterUuid) : null;
		if (board == null && pos != null) {
			board = findActiveMatchNear(world, pos);
		}
		if (board != null && board.getSportType().isPingPong()) {
			MatchRuleSettings rules = board.getRuleSettings();
			return ultimate ? rules.getUltimateShotSpeedPercent() : rules.getNormalShotSpeedPercent();
		}
		String ruleId = ultimate
				? PingPongSpeedConfig.RULE_ULTIMATE_SPEED_PERCENT
				: PingPongSpeedConfig.RULE_NORMAL_SPEED_PERCENT;
		return PingPongSpeedConfig.clampPercent(BallSportsMatchConfig.getDefaultRuleInt(SportType.PINGPONG, ruleId));
	}

	public static float getStamina(UUID uuid) {
		if (uuid == null) {
			return MatchStamina.MAX_STAMINA;
		}
		Float val = PARTICIPANT_STAMINA.get(uuid);
		return val != null ? val.floatValue() : MatchStamina.MAX_STAMINA;
	}

	public static void setStamina(ServerWorld world, UUID uuid, float value) {
		if (uuid == null) {
			return;
		}
		float clamped = MatchStamina.clamp(value);
		PARTICIPANT_STAMINA.put(uuid, clamped);
		if (world != null && world.getServer() != null) {
			ServerPlayerEntity player = world.getServer().getPlayerManager().getPlayer(uuid);
			if (player != null) {
				io.github.hiroaaaa.ballsports.core.server.PaddlePoseTracker.State st =
						io.github.hiroaaaa.ballsports.core.server.PaddlePoseTracker.get(player);
				st.stamina = clamped;
			}
		}
	}

	public static float consumeStamina(World world, UUID uuid, float amount) {
		if (uuid == null || amount <= 0.0F || !(world instanceof ServerWorld)) {
			return getStamina(uuid);
		}
		if (!isStaminaActiveFor(world, uuid)) {
			return MatchStamina.MAX_STAMINA;
		}
		float next = MatchStamina.clamp(getStamina(uuid) - amount);
		setStamina((ServerWorld) world, uuid, next);
		return next;
	}

	public static void restoreParticipantsStaminaFull(ServerWorld world, ScoreboardBlockEntity board) {
		if (board == null) {
			return;
		}
		applyToBoardParticipants(world, board, MatchStamina.MAX_STAMINA, true);
	}

	public static void restoreParticipantsStaminaOnPoint(ServerWorld world, ScoreboardBlockEntity board) {
		if (board == null) {
			return;
		}
		applyToBoardParticipants(world, board, MatchStamina.POINT_END_BONUS, false);
	}

	private static void applyToBoardParticipants(ServerWorld world, ScoreboardBlockEntity board, float amount, boolean setAbsolute) {
		if (board.isNoRulesMode()) {
			for (UUID uid : board.getNoRulesTeamCopy(-1)) {
				updateParticipantStamina(world, uid, amount, setAbsolute);
			}
			for (UUID uid : board.getNoRulesTeamCopy(1)) {
				updateParticipantStamina(world, uid, amount, setAbsolute);
			}
			return;
		}
		updateParticipantStamina(world, board.getParticipantA(), amount, setAbsolute);
		updateParticipantStamina(world, board.getParticipantA2(), amount, setAbsolute);
		updateParticipantStamina(world, board.getParticipantB(), amount, setAbsolute);
		updateParticipantStamina(world, board.getParticipantB2(), amount, setAbsolute);
	}

	// ==================================================================
	// 胜利庆祝状态管理（记分牌结束比赛触发 120~160 tick，重开/清场/切任务立即取消）
	// ==================================================================

	public static void triggerVictoryCelebration(ServerWorld world, ScoreboardBlockEntity board, boolean aWon, int durationTicks) {
		if (world == null || board == null || durationTicks <= 0) {
			return;
		}
		long expireTime = world.getTime() + durationTicks;
		BlockPos boardPos = board.getPos().toImmutable();
		Vec3d facePos = Vec3d.ofCenter(boardPos);
		byte sportType = (byte) (board.isBadmintonMode()
				? io.github.hiroaaaa.ballsports.core.net.ModNetworking.ENTITY_ANIM_SPORT_BADMINTON
				: io.github.hiroaaaa.ballsports.core.net.ModNetworking.ENTITY_ANIM_SPORT_PINGPONG);

		java.util.List<UUID> winners = new java.util.ArrayList<UUID>();
		if (board.isNoRulesMode()) {
			int winSide = aWon ? board.getSideSignA() : -board.getSideSignA();
			winners.addAll(board.getNoRulesTeamCopy(winSide));
		} else {
			UUID u1 = aWon ? board.getParticipantA() : board.getParticipantB();
			UUID u2 = aWon ? board.getParticipantA2() : board.getParticipantB2();
			if (u1 != null) {
				winners.add(u1);
			}
			if (u2 != null) {
				winners.add(u2);
			}
		}

		for (int i = 0; i < winners.size(); i++) {
			UUID uid = winners.get(i);
			if (uid == null) {
				continue;
			}
			net.minecraft.entity.Entity e = world.getEntity(uid);
			if (e instanceof net.minecraft.entity.mob.MobEntity && e.isAlive()) {
				CELEBRATING_ENTITIES.put(uid, new CelebrationState(boardPos, facePos, expireTime));
				io.github.hiroaaaa.ballsports.core.net.ModNetworking.broadcastEntityAnim(
						world, e, sportType,
						io.github.hiroaaaa.ballsports.core.util.PlayerHand.FOREHAND,
						io.github.hiroaaaa.ballsports.core.util.StrokeType.DRIVE_FOREHAND,
						1.0F, 0, durationTicks);
			}
		}
	}

	public static Vec3d getCelebrationFacePos(World world, UUID entityUuid) {
		if (world == null || entityUuid == null) {
			return null;
		}
		CelebrationState st = CELEBRATING_ENTITIES.get(entityUuid);
		if (st == null) {
			return null;
		}
		if (world.getTime() >= st.expireWorldTime) {
			CELEBRATING_ENTITIES.remove(entityUuid, st);
			return null;
		}
		return st.facePos;
	}

	public static void clearVictoryCelebrationForBoard(ServerWorld world, ScoreboardBlockEntity board) {
		if (board == null) {
			return;
		}
		BlockPos boardPos = board.getPos();
		java.util.Iterator<java.util.Map.Entry<UUID, CelebrationState>> it = CELEBRATING_ENTITIES.entrySet().iterator();
		while (it.hasNext()) {
			java.util.Map.Entry<UUID, CelebrationState> entry = it.next();
			if (boardPos.equals(entry.getValue().boardPos)) {
				UUID uid = entry.getKey();
				it.remove();
				if (world != null) {
					net.minecraft.entity.Entity e = world.getEntity(uid);
					if (e instanceof LivingEntity && e.isAlive()) {
						io.github.hiroaaaa.ballsports.core.net.ModNetworking.broadcastEntityAnim(
								world, e, (byte) 0,
								io.github.hiroaaaa.ballsports.core.util.PlayerHand.FOREHAND,
								io.github.hiroaaaa.ballsports.core.util.StrokeType.DRIVE_FOREHAND,
								0.0F, 0, -1);
					}
				}
			}
		}
	}

	public static void clearVictoryCelebrationEntity(ServerWorld world, LivingEntity entity) {
		if (entity == null) {
			return;
		}
		CELEBRATING_ENTITIES.remove(entity.getUuid());
		if (world != null) {
			io.github.hiroaaaa.ballsports.core.net.ModNetworking.broadcastEntityAnim(
					world, entity, (byte) 0,
					io.github.hiroaaaa.ballsports.core.util.PlayerHand.FOREHAND,
					io.github.hiroaaaa.ballsports.core.util.StrokeType.DRIVE_FOREHAND,
					0.0F, 0, -1);
		}
	}

	private static void updateParticipantStamina(ServerWorld world, UUID uid, float amount, boolean setAbsolute) {
		if (uid == null) {
			return;
		}
		float target = setAbsolute ? amount : MatchStamina.clamp(getStamina(uid) + amount);
		setStamina(world, uid, target);
		if (world != null && world.getServer() != null) {
			ServerPlayerEntity player = world.getServer().getPlayerManager().getPlayer(uid);
			if (player != null) {
				io.github.hiroaaaa.ballsports.core.server.PaddlePoseTracker.broadcast(world.getServer(), player, true);
			}
		}
	}
}
