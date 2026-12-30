package io.github.hiroaaaa.ballsports.core.match;
import io.github.hiroaaaa.ballsports.core.util.BlockEntityRenderBounds;
import io.github.hiroaaaa.ballsports.core.util.LoadedArea;
import io.github.hiroaaaa.ballsports.sport.volleyball.*;
import io.github.hiroaaaa.ballsports.core.match.volleyball.VolleyballRuleConfig;
import io.github.hiroaaaa.ballsports.sport.volleyball.core.VolleyballMatchLogic;

import io.github.hiroaaaa.ballsports.sport.badminton.entity.ShuttlecockEntity;
import io.github.hiroaaaa.ballsports.sport.badminton.item.BadmintonRacketItem;
import io.github.hiroaaaa.ballsports.sport.badminton.physics.BadmintonCourtGeometry;
import io.github.hiroaaaa.ballsports.sport.pingpong.block.GiantPingPongTableBlock;
import io.github.hiroaaaa.ballsports.core.registry.ModBlocks;
import io.github.hiroaaaa.ballsports.sport.pingpong.block.PingPongTableBlock;
import io.github.hiroaaaa.ballsports.sport.pingpong.entity.PingPongBallEntity;
import io.github.hiroaaaa.ballsports.core.registry.ModItems;
import io.github.hiroaaaa.ballsports.sport.pingpong.item.PingPongPaddleItem;
import io.github.hiroaaaa.ballsports.sport.pingpong.physics.TableGeometry;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.block.entity.BlockEntityType;
import net.minecraft.entity.Entity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;
import net.minecraft.nbt.NbtString;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.network.listener.ClientPlayPacketListener;
import net.minecraft.network.packet.Packet;
import net.minecraft.network.packet.s2c.play.BlockEntityUpdateS2CPacket;
import net.minecraft.screen.NamedScreenHandlerFactory;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 记分牌方块实体：权威保存并同步正式乒乓球赛状态，支持：
 * - 单打 / 双打（严格遵循 ITFF 11 分制、10 平后每球换发、双打发球对角线与轮流击球）；
 * - 无规则大乱斗模式（支持 A/B 队无限人数混编 50v50+、按半场批量绑定、可选 11/21/50 目标分、取消轮转限制）。
 */
public class ScoreboardBlockEntity extends BlockEntity implements NamedScreenHandlerFactory {

	public static final int PHASE_WAITING = 0;
	public static final int PHASE_PLAYING = 1;
	public static final int PHASE_MATCH_OVER = 2;
	public static final int PHASE_INTERMISSION = 3;

	public static final int MODE_SINGLES = ScoreboardMatchMode.SINGLES;
	public static final int MODE_DOUBLES = ScoreboardMatchMode.DOUBLES;
	public static final int MODE_NO_RULES = ScoreboardMatchMode.NO_RULES;

	/** 记分牌 NBT 规则架构版本号（< 2 的旧存档若残留旧默认 30 秒，仅首次迁移回 10 秒，之后保留玩家手动修改）。 */
	public static final int CURRENT_RULE_SCHEMA_VERSION = 2;

	private UUID participantA;
	private String nameA = "";
	private boolean aIsMaid;
	private UUID participantA2;
	private String nameA2 = "";
	private boolean a2IsMaid;
	private boolean readyA;

	private UUID participantB;
	private String nameB = "";
	private boolean bIsMaid;
	private UUID participantB2;
	private String nameB2 = "";
	private boolean b2IsMaid;
	private boolean readyB;

	private boolean doublesMode = false;
	private int matchMode = MODE_SINGLES;
	private SportType sportType = SportType.PINGPONG;
	private BilliardsSeries.Rule billiardsRule = BilliardsSeries.Rule.EIGHT_BALL;
	private boolean billiardsWinnerBreaks;
	private BlockPos billiardsTablePos;
	private int targetPoints = 11;
	private final MatchRuleSettings ruleSettings = MatchRuleSettings.fromGlobalDefaults(SportType.PINGPONG);
	private boolean customRuleOverrides = false;
	private int lastPointWinnerIndex = -1;
	private UUID doublesServerUuid;
	private UUID doublesReceiverUuid;
	private UUID doublesExpectedHitterUuid;
	/** 羽毛球双打左右发球区成员快照（偶数分由 right 发/接，奇数分由 left 发/接；仅发球方得分对调，接发方得分不对调）。 */
	private UUID badmintonRightA;
	private UUID badmintonLeftA;
	private UUID badmintonRightB;
	private UUID badmintonLeftB;

	/** 无规则模式动态队伍成员列表与 O(1) 查找索引（支持 50v50+ 百人同台）。 */
	private final List<UUID> noRulesTeamA = new ArrayList<UUID>();
	private final List<UUID> noRulesTeamB = new ArrayList<UUID>();
	private final Set<UUID> noRulesSetA = new HashSet<UUID>();
	private final Set<UUID> noRulesSetB = new HashSet<UUID>();
	private final Map<UUID, Integer> noRulesIndexA = new HashMap<UUID, Integer>();
	private final Map<UUID, Integer> noRulesIndexB = new HashMap<UUID, Integer>();
	private final List<UUID> noRulesPlayersA = new ArrayList<UUID>();
	private final List<UUID> noRulesPlayersB = new ArrayList<UUID>();
	private final List<String> noRulesPreviewA = new ArrayList<String>();
	private final List<String> noRulesPreviewB = new ArrayList<String>();
	private int noRulesCountA;
	private int noRulesCountB;
	private int noRulesServeCursorA;
	private int noRulesServeCursorB;
	/** 当前回合锁定好的无规则模式唯一发球人 UUID（发球完成前不再随查询轮转切换）。 */
	private UUID noRulesLockedServerUuid;

	private int scoreA;
	private int scoreB;
	private int gamesA;
	private int gamesB;
	private int bestOf = 3;
	private int phase = PHASE_WAITING;
	private MatchIntermissionReason intermissionReason = MatchIntermissionReason.NONE;
	private int intermissionTicksRemaining = 0;
	private int lastBroadcastWholeSecond = -1;
	private int gameInitialServer = 0;
	private int matchInitialServer = 0;
	/** A 方当前在本桌长轴上的站位符号（-1 或 +1），局间和决胜局 5 分自动翻转 */
	private int sideSignA = -1;
	private boolean switchedAtFive;

	private UUID winnerUuid;
	private String winnerName = "";
	private String statusNotice = "";
	private UUID lastScoredBallUuid;
	/**
	 * 最近一次判分的来龙去脉（写入 NBT，供客户端 `/ballsports diag` 排查）。
	 *
	 * <p>由于判分链路存在多道校验闸门（裁判记分牌查找 / 发球人合法性 / 比赛进行中状态），
	 * 记录最近一次判分或丢弃原因可用于定位被哪一步拦截。</p>
	 */
	private String lastJudgeText = "";
	/** 记分赛允许使用的自动模式功能开关由 {@link #ruleSettings} 统一承载 */
	/** 实时多拍数、球速统计（m/s）与必杀制胜分 */
	private int rallyHits;
	private int maxRallyHits;
	private float lastShotSpeedBps;
	private float maxShotSpeedBps;
	private int smashScoresA;
	private int smashScoresB;
	/** Soft-dependency bridge registered by {@code sport.soccer.Soccer} so core stays decoupled. */
	public interface SoccerBoardBridge {
		boolean isEligibleTamedMaid(LivingEntity entity);
		List<LivingEntity> scanEligibleTamedMaids(ServerWorld world, Vec3d center,
												  double halfX, double halfZ, Set<UUID> excluded);
		default boolean hasNearbyWrongTaskMaid(ServerWorld world, Vec3d center, double halfX, double halfZ) {
			return false;
		}
		boolean startMatch(ServerWorld world, ScoreboardBlockEntity board,
						   BlockPos pitchCenter, boolean alongX, int presetId,
						   int matchMode, List<UUID> redIds, List<UUID> blueIds,
						   int difficulty, int durationSec, int penaltyRounds);
		default boolean startMatch(ServerWorld world, ScoreboardBlockEntity board,
								   BlockPos pitchCenter, boolean alongX, int presetId,
								   int matchMode, List<UUID> redIds, List<UUID> blueIds,
								   Map<String, UUID> redLineup, Map<String, UUID> blueLineup,
								   int difficulty, int durationSec, int penaltyRounds) {
			return startMatch(world, board, pitchCenter, alongX, presetId, matchMode,
					redIds, blueIds, difficulty, durationSec, penaltyRounds);
		}
		void stopMatch(ServerWorld world, ScoreboardBlockEntity board,
					   BlockPos pitchCenter, boolean alongX, int presetId);
		int recallBall(ServerWorld world, ScoreboardBlockEntity board, ServerPlayerEntity actor,
					   BlockPos pitchCenter, boolean alongX, int presetId);
		boolean resetBall(ServerWorld world, ScoreboardBlockEntity board,
						  BlockPos pitchCenter, boolean alongX, int presetId);
		void syncLiveStatus(ServerWorld world, ScoreboardBlockEntity board,
							BlockPos pitchCenter, boolean alongX, int presetId);
	}

	private static volatile SoccerBoardBridge soccerBoardBridge;

	public static void setSoccerBoardBridge(SoccerBoardBridge bridge) {
		soccerBoardBridge = bridge;
	}

	public static final int SOCCER_MAX_TEAM_SIZE = 5;
	public static final int SOCCER_MIN_DURATION_SECONDS = 30;
	public static final int SOCCER_MAX_DURATION_SECONDS = 3600;
	public static final String RULE_SOCCER_DURATION = "soccer_duration";

	private BlockPos soccerPitchCenter;
	private UUID soccerBallId;
	private int soccerCommandLength;
	private int soccerCommandWidth;
	private boolean soccerPitchAlongX = true;
	private int soccerPitchPreset = 0; // 0 = 3v3 (44x28), 1 = 5v5 (64x40)
	private int soccerDurationSeconds = 120;
	private int soccerPenaltyRounds = 5;
	private int soccerDifficulty = 1; // 0=EASY, 1=NORMAL, 2=HARD, 3=LUNATIC, 4=GODLIKE
	private int soccerClockSeconds = 120;
	private final List<UUID> soccerRedIds = new ArrayList<UUID>();
	private final List<UUID> soccerBlueIds = new ArrayList<UUID>();
	private final List<String> soccerRedNames = new ArrayList<String>();
	private final List<String> soccerBlueNames = new ArrayList<String>();
	private final Set<UUID> soccerPlayerIds = new HashSet<UUID>();
	private final Map<String, UUID> soccerRedLineup = new java.util.LinkedHashMap<String, UUID>();
	private final Map<String, UUID> soccerBlueLineup = new java.util.LinkedHashMap<String, UUID>();
	private int soccerStatusSyncCooldown;

	private UUID matchSession;
	private int matchBallSyncCooldown;
	private boolean pendingMigrationDirty = false;

	public ScoreboardBlockEntity(BlockPos pos, BlockState state) {
		super(ModBlocks.SCOREBOARD_BLOCK_ENTITY, pos, state);
		this.bestOf = this.ruleSettings.getDefaultBestOf();
		this.targetPoints = this.ruleSettings.getDefaultTargetPoints();
	}

	@Override
	public void setWorld(World world) {
		super.setWorld(world);
		if (this.pendingMigrationDirty && world != null && !world.isClient) {
			this.pendingMigrationDirty = false;
			this.markDirty();
		}
		ScoreboardMatchRegistry.track(this);
	}

	@Override
	public void markRemoved() {
		if (isHockey() && hockey != null && world instanceof ServerWorld) hockey.stop(this);
		if (this.world instanceof ServerWorld) {
			reclaimAllMatchBalls((ServerWorld) this.world, true);
		}
		ScoreboardMatchRegistry.untrack(this);
		super.markRemoved();
	}

	public void onBoardBroken(ServerWorld serverWorld) {
		releaseBilliardsVenue();
		if (isHockey() && hockey != null && world instanceof ServerWorld) {
			hockey.stop(this);
			hockeyOperator = hockeyPuck = null;
		}
		if (isSoccerMode() && soccerBoardBridge != null) {
			soccerBoardBridge.stopMatch(serverWorld, this, this.soccerPitchCenter, this.soccerPitchAlongX, this.soccerPitchPreset);
		}
		this.phase = PHASE_WAITING;
		reclaimAllMatchBalls(serverWorld, false);
		this.matchSession = null;
	}

	public UUID getMatchSession() {
		return this.matchSession;
	}

	@Override
	public Text getDisplayName() {
		return Text.translatable("block.ballsports.scoreboard." + this.sportType.pathName);
	}

	@Override
	public ScreenHandler createMenu(int syncId, PlayerInventory inv, PlayerEntity player) {
		return new ScoreboardScreenHandler(syncId, inv, this.pos);
	}

	/** Overrides Forge 1.20.1 IForgeBlockEntity#getRenderBoundingBox to cover the board and front/back 3D text faces. */
	public Box getRenderBoundingBox() {
		return BlockEntityRenderBounds.scoreboard(this.getPos());
	}

	@Override
	public Packet<ClientPlayPacketListener> toUpdatePacket() {
		return BlockEntityUpdateS2CPacket.create(this, be -> ((ScoreboardBlockEntity) be).createClientSyncNbt());
	}

	@Override
	public NbtCompound toInitialChunkDataNbt() {
		return this.createClientSyncNbt();
	}

	/** 供网络下发的精简同步包：无规则百人模式只发送人数、前 4 人摘要与玩家自查名单，避免 NBT 超长。 */
	public NbtCompound createClientSyncNbt() {
		NbtCompound nbt = new NbtCompound();
		writeSharedNbt(nbt, false);
		nbt.putBoolean("VolleyClient", true);
		return nbt;
	}

	@Override
	protected void writeNbt(NbtCompound nbt) {
		super.writeNbt(nbt);
		if (isVolley()) volley.save(nbt);
		writeSharedNbt(nbt, true);
	}

	private void writeSharedNbt(NbtCompound nbt, boolean fullDiskSave) {
		if (this.participantA != null) {
			nbt.putUuid("ParticipantA", this.participantA);
		}
		nbt.putString("NameA", safeStr(this.nameA));
		nbt.putBoolean("AIsMaid", this.aIsMaid);
		if (this.participantA2 != null) {
			nbt.putUuid("ParticipantA2", this.participantA2);
		}
		nbt.putString("NameA2", safeStr(this.nameA2));
		nbt.putBoolean("A2IsMaid", this.a2IsMaid);
		nbt.putBoolean("ReadyA", this.readyA);
		if (this.participantB != null) {
			nbt.putUuid("ParticipantB", this.participantB);
		}
		nbt.putString("NameB", safeStr(this.nameB));
		nbt.putBoolean("BIsMaid", this.bIsMaid);
		if (this.participantB2 != null) {
			nbt.putUuid("ParticipantB2", this.participantB2);
		}
		nbt.putString("NameB2", safeStr(this.nameB2));
		nbt.putBoolean("B2IsMaid", this.b2IsMaid);
		nbt.putBoolean("ReadyB", this.readyB);
		nbt.putBoolean("DoublesMode", this.matchMode == MODE_DOUBLES);
		nbt.putInt("MatchMode", this.matchMode);
		nbt.putInt("SportType", this.sportType.id);
		if (isBilliardsMode()) {
			nbt.putInt("BilliardsRule", this.billiardsRule.ordinal());
			nbt.putBoolean("BilliardsWinnerBreaks", this.billiardsWinnerBreaks);
			if (this.billiardsTablePos != null) {
				nbt.putLong("BilliardsTable", this.billiardsTablePos.asLong());
			}
		}
		nbt.putBoolean("BeachVolley", volleyRule == VolleyCourt.BEACH);
		nbt.putInt("TargetPoints", this.targetPoints);
		this.ruleSettings.writeToNbt(nbt);
		nbt.putBoolean("CustomRules", this.customRuleOverrides);
		nbt.putInt("RuleSchemaVersion", CURRENT_RULE_SCHEMA_VERSION);
		nbt.putInt("LastPtWinner", this.lastPointWinnerIndex);
		if (this.doublesServerUuid != null) {
			nbt.putUuid("DoublesSrv", this.doublesServerUuid);
		}
		if (this.doublesReceiverUuid != null) {
			nbt.putUuid("DoublesRcv", this.doublesReceiverUuid);
		}
		if (this.doublesExpectedHitterUuid != null) {
			nbt.putUuid("DoublesExp", this.doublesExpectedHitterUuid);
		}
		if (this.badmintonRightA != null) {
			nbt.putUuid("BadRightA", this.badmintonRightA);
		}
		if (this.badmintonLeftA != null) {
			nbt.putUuid("BadLeftA", this.badmintonLeftA);
		}
		if (this.badmintonRightB != null) {
			nbt.putUuid("BadRightB", this.badmintonRightB);
		}
		if (this.badmintonLeftB != null) {
			nbt.putUuid("BadLeftB", this.badmintonLeftB);
		}
		nbt.putInt("ScoreA", this.scoreA);
		nbt.putInt("ScoreB", this.scoreB);
		nbt.putInt("GamesA", this.gamesA);
		nbt.putInt("GamesB", this.gamesB);
		nbt.putInt("BestOf", this.bestOf);
		nbt.putInt("Phase", this.phase);
		nbt.putInt("IntermissionReason", this.intermissionReason.id);
		nbt.putInt("IntermissionTicks", this.intermissionTicksRemaining);
		nbt.putInt("GameInitSrv", this.gameInitialServer);
		nbt.putInt("MatchInitSrv", this.matchInitialServer);
		nbt.putInt("SideSignA", this.sideSignA);
		nbt.putBoolean("SwitchedAtFive", this.switchedAtFive);
		if (this.winnerUuid != null) {
			nbt.putUuid("WinnerUuid", this.winnerUuid);
		}
		nbt.putString("WinnerName", safeStr(this.winnerName));
		nbt.putString("StatusNotice", safeStr(this.statusNotice));
		nbt.putInt("RallyHits", this.rallyHits);
		nbt.putInt("MaxRallyHits", this.maxRallyHits);
		nbt.putFloat("LastShotSpd", this.lastShotSpeedBps);
		nbt.putFloat("MaxShotSpd", this.maxShotSpeedBps);
		nbt.putInt("SmashScoresA", this.smashScoresA);
		nbt.putInt("SmashScoresB", this.smashScoresB);
		if (this.matchSession != null) {
			nbt.putUuid("MatchSession", this.matchSession);
		}
		nbt.putString("LastJudge", safeStr(this.lastJudgeText));

		int countA = this.world != null && this.world.isClient ? this.noRulesCountA : this.noRulesTeamA.size();
		int countB = this.world != null && this.world.isClient ? this.noRulesCountB : this.noRulesTeamB.size();
		nbt.putInt("NoRulesCountA", countA);
		nbt.putInt("NoRulesCountB", countB);
		nbt.put("NoRulesPreviewA", writeStringList(this.noRulesPreviewA));
		nbt.put("NoRulesPreviewB", writeStringList(this.noRulesPreviewB));
		nbt.put("NoRulesPlayersA", writeUuidList(this.noRulesPlayersA));
		nbt.put("NoRulesPlayersB", writeUuidList(this.noRulesPlayersB));
		if (this.noRulesLockedServerUuid != null) {
			nbt.putUuid("NoRulesLockedSrv", this.noRulesLockedServerUuid);
		}
		if (hasTeamLineup()) {
			if (isHockey()) {
				nbt.putBoolean("HockeyFree", hockeyFree);
				nbt.putInt("HockeyTarget", hockeyTarget);
				if (hockeyPuck != null) nbt.putUuid("HockeyPuck", hockeyPuck);
				if (hockeyOperator != null) nbt.putUuid("HockeyOperator", hockeyOperator);
			}
			reconcileSoccerPlayerIds();
			if (this.soccerPitchCenter != null) {
				nbt.putLong("SoccerPitchCenter", this.soccerPitchCenter.asLong());
			}
			nbt.putBoolean("SoccerAlongX", this.soccerPitchAlongX);
			nbt.putInt("SoccerPreset", this.soccerPitchPreset);
			if (soccerBallId != null) nbt.putUuid("SoccerBallId", soccerBallId);
			nbt.putInt("SoccerDuration", this.soccerDurationSeconds);
			nbt.putInt("SoccerPenRounds", this.soccerPenaltyRounds);
			nbt.putInt("SoccerDiff", this.soccerDifficulty);
			nbt.putInt("SoccerClock", this.soccerClockSeconds);
			nbt.put("SoccerRedIds", writeUuidList(this.soccerRedIds));
			nbt.put("SoccerBlueIds", writeUuidList(this.soccerBlueIds));
			nbt.put("SoccerRedNames", writeFullStringList(this.soccerRedNames, SOCCER_MAX_TEAM_SIZE));
			nbt.put("SoccerBlueNames", writeFullStringList(this.soccerBlueNames, SOCCER_MAX_TEAM_SIZE));
			nbt.put("SoccerPlayerIds", writeUuidSet(this.soccerPlayerIds));
			nbt.put("SoccerRedLineup", writeLineupMap(this.soccerRedLineup));
			nbt.put("SoccerBlueLineup", writeLineupMap(this.soccerBlueLineup));
		}
		if (fullDiskSave) {
			nbt.put("NoRulesTeamA", writeUuidList(this.noRulesTeamA));
			nbt.put("NoRulesTeamB", writeUuidList(this.noRulesTeamB));
		}
	}

	private static NbtList writeUuidList(List<UUID> list) {
		NbtList out = new NbtList();
		for (int i = 0; i < list.size(); i++) {
			out.add(NbtString.of(list.get(i).toString()));
		}
		return out;
	}

	private static NbtList writeUuidSet(Set<UUID> set) {
		NbtList out = new NbtList();
		for (UUID id : set) {
			if (id != null) {
				out.add(NbtString.of(id.toString()));
			}
		}
		return out;
	}

	public static NbtCompound writeLineupMap(Map<String, UUID> map) {
		NbtCompound tag = new NbtCompound();
		for (Map.Entry<String, UUID> e : map.entrySet()) {
			if (e.getKey() != null && e.getValue() != null) {
				tag.putString(e.getKey(), e.getValue().toString());
			}
		}
		return tag;
	}

	public static void readLineupMap(NbtCompound nbt, String key, Map<String, UUID> out) {
		out.clear();
		if (!nbt.contains(key, NbtElement.COMPOUND_TYPE)) {
			return;
		}
		NbtCompound tag = nbt.getCompound(key);
		for (String k : tag.getKeys()) {
			try {
				out.put(k, UUID.fromString(tag.getString(k)));
			} catch (IllegalArgumentException ignored) {
			}
		}
	}

	private static NbtList writeStringList(List<String> list) {
		return writeFullStringList(list, 4);
	}

	private static NbtList writeFullStringList(List<String> list, int maxCount) {
		NbtList out = new NbtList();
		int limit = Math.min(list.size(), maxCount);
		for (int i = 0; i < limit; i++) {
			out.add(NbtString.of(list.get(i)));
		}
		return out;
	}

	@Override
	public void readNbt(NbtCompound nbt) {
		super.readNbt(nbt);
		if (!nbt.contains("VolleyClient")) volley.load(nbt);
		this.participantA = nbt.containsUuid("ParticipantA") ? nbt.getUuid("ParticipantA") : null;
		this.nameA = nbt.getString("NameA");
		this.aIsMaid = nbt.getBoolean("AIsMaid");
		this.participantA2 = nbt.containsUuid("ParticipantA2") ? nbt.getUuid("ParticipantA2") : null;
		this.nameA2 = nbt.getString("NameA2");
		this.a2IsMaid = nbt.getBoolean("A2IsMaid");
		this.readyA = nbt.getBoolean("ReadyA");
		this.participantB = nbt.containsUuid("ParticipantB") ? nbt.getUuid("ParticipantB") : null;
		this.nameB = nbt.getString("NameB");
		this.bIsMaid = nbt.getBoolean("BIsMaid");
		this.participantB2 = nbt.containsUuid("ParticipantB2") ? nbt.getUuid("ParticipantB2") : null;
		this.nameB2 = nbt.getString("NameB2");
		this.b2IsMaid = nbt.getBoolean("B2IsMaid");
		this.readyB = nbt.getBoolean("ReadyB");
		boolean oldDoubles = nbt.getBoolean("DoublesMode");
		int storedMode = nbt.contains("MatchMode") ? nbt.getInt("MatchMode") : (oldDoubles ? MODE_DOUBLES : MODE_SINGLES);
		this.sportType = nbt.contains("SportType") ? SportType.byId(nbt.getInt("SportType")) : SportType.PINGPONG;
		this.matchMode = ScoreboardMatchMode.normalize(this.sportType, storedMode);
		this.doublesMode = (this.matchMode == MODE_DOUBLES);
		BilliardsSeries.Rule parsedRule = BilliardsSeries.Rule.byId(nbt.getInt("BilliardsRule"));
		this.billiardsRule = parsedRule == null ? BilliardsSeries.Rule.EIGHT_BALL : parsedRule;
		this.billiardsWinnerBreaks = nbt.getBoolean("BilliardsWinnerBreaks");
		this.billiardsTablePos = isBilliardsMode() && nbt.contains("BilliardsTable")
				? BlockPos.fromLong(nbt.getLong("BilliardsTable")) : null;
		boolean invalidBilliardsMode = isBilliardsMode() && this.matchMode != storedMode;
		if (invalidBilliardsMode) {
			this.readyA = false;
			this.readyB = false;
		}
		volleyRule = nbt.getBoolean("BeachVolley") ? VolleyCourt.BEACH : VolleyCourt.RULE;
		int tp = nbt.getInt("TargetPoints");
		this.targetPoints = (tp >= MatchRuleSettings.MIN_TARGET_POINTS && tp <= MatchRuleSettings.MAX_TARGET_POINTS)
				? tp : this.sportType.defaultTargetPoints;
		this.bestOf = Math.max(1, nbt.getInt("BestOf"));
		int ruleSchemaVersion = nbt.contains("RuleSchemaVersion") ? nbt.getInt("RuleSchemaVersion") : 1;
		this.ruleSettings.readFromNbt(nbt, MatchRuleSettings.fromGlobalDefaults(this.sportType));
		if (ruleSchemaVersion < CURRENT_RULE_SCHEMA_VERSION) {
			boolean migratedLegacyTimer = false;
			if (this.ruleSettings.getGameBreakSwitchSeconds() == 30) {
				this.ruleSettings.setGameBreakSwitchSeconds(MatchRuleSettings.DEFAULT_SIDE_SWITCH_SECONDS);
				migratedLegacyTimer = true;
			}
			if (this.ruleSettings.getMidGameSwitchSeconds() == 30) {
				this.ruleSettings.setMidGameSwitchSeconds(MatchRuleSettings.DEFAULT_SIDE_SWITCH_SECONDS);
				migratedLegacyTimer = true;
			}
			if (migratedLegacyTimer) {
				if (this.world != null && !this.world.isClient) {
					this.markDirty();
				} else {
					this.pendingMigrationDirty = true;
				}
			}
		}
		if (!nbt.contains(MatchRuleRegistry.DEFAULT_TARGET_POINTS.nbtKey)) {
			this.ruleSettings.setDefaultTargetPoints(this.targetPoints);
		}
		if (!nbt.contains(MatchRuleRegistry.DEFAULT_BEST_OF.nbtKey) && nbt.contains("BestOf")) {
			this.ruleSettings.setDefaultBestOf(this.bestOf);
		}
		if (isBilliardsMode()) {
			this.targetPoints = SportType.BILLIARDS.defaultTargetPoints;
		} else if (this.matchMode != MODE_NO_RULES) {
			this.targetPoints = this.ruleSettings.getDefaultTargetPoints();
		}
		this.bestOf = isBilliardsMode() ? BilliardsSeries.normalizeBestOf(nbt.getInt("BestOf"))
				: this.ruleSettings.getDefaultBestOf();
		if (isVolley()) {
			bestOf = bestOf == 5 ? 5 : 3;
			targetPoints = volleyRule.normalizeTarget(targetPoints);
			ruleSettings.setDefaultTargetPoints(targetPoints);
			ruleSettings.setDefaultBestOf(bestOf);
		}
		this.customRuleOverrides = nbt.getBoolean("CustomRules");
		this.lastPointWinnerIndex = nbt.contains("LastPtWinner") ? nbt.getInt("LastPtWinner") : -1;
		this.doublesServerUuid = nbt.containsUuid("DoublesSrv") ? nbt.getUuid("DoublesSrv") : null;
		this.doublesReceiverUuid = nbt.containsUuid("DoublesRcv") ? nbt.getUuid("DoublesRcv") : null;
		this.doublesExpectedHitterUuid = nbt.containsUuid("DoublesExp") ? nbt.getUuid("DoublesExp") : null;
		this.badmintonRightA = nbt.containsUuid("BadRightA") ? nbt.getUuid("BadRightA") : this.participantA;
		this.badmintonLeftA = nbt.containsUuid("BadLeftA") ? nbt.getUuid("BadLeftA") : this.participantA2;
		this.badmintonRightB = nbt.containsUuid("BadRightB") ? nbt.getUuid("BadRightB") : this.participantB;
		this.badmintonLeftB = nbt.containsUuid("BadLeftB") ? nbt.getUuid("BadLeftB") : this.participantB2;
		this.scoreA = nbt.getInt("ScoreA");
		this.scoreB = nbt.getInt("ScoreB");
		this.gamesA = nbt.getInt("GamesA");
		this.gamesB = nbt.getInt("GamesB");
		this.phase = invalidBilliardsMode ? PHASE_WAITING : nbt.getInt("Phase");
		this.intermissionReason = MatchIntermissionReason.byId(nbt.getInt("IntermissionReason"));
		this.intermissionTicksRemaining = Math.max(0, nbt.getInt("IntermissionTicks"));
		if (this.phase != PHASE_INTERMISSION) {
			this.intermissionReason = MatchIntermissionReason.NONE;
			this.intermissionTicksRemaining = 0;
		}
		this.gameInitialServer = nbt.getInt("GameInitSrv");
		this.matchInitialServer = nbt.getInt("MatchInitSrv");
		int s = nbt.getInt("SideSignA");
		this.sideSignA = s == 0 ? -1 : s;
		this.switchedAtFive = nbt.getBoolean("SwitchedAtFive");
		this.winnerUuid = nbt.containsUuid("WinnerUuid") ? nbt.getUuid("WinnerUuid") : null;
		this.winnerName = nbt.getString("WinnerName");
		this.statusNotice = nbt.getString("StatusNotice");
		this.rallyHits = nbt.getInt("RallyHits");
		this.maxRallyHits = nbt.getInt("MaxRallyHits");
		this.lastShotSpeedBps = nbt.getFloat("LastShotSpd");
		this.maxShotSpeedBps = nbt.getFloat("MaxShotSpd");
		this.smashScoresA = nbt.getInt("SmashScoresA");
		this.smashScoresB = nbt.getInt("SmashScoresB");
		this.matchSession = !invalidBilliardsMode && nbt.containsUuid("MatchSession") ? nbt.getUuid("MatchSession") : null;
		this.lastJudgeText = nbt.getString("LastJudge");

		this.noRulesCountA = Math.max(0, nbt.getInt("NoRulesCountA"));
		this.noRulesCountB = Math.max(0, nbt.getInt("NoRulesCountB"));
		readStringList(nbt, "NoRulesPreviewA", this.noRulesPreviewA);
		readStringList(nbt, "NoRulesPreviewB", this.noRulesPreviewB);
		readUuidList(nbt, "NoRulesPlayersA", this.noRulesPlayersA);
		readUuidList(nbt, "NoRulesPlayersB", this.noRulesPlayersB);
		this.noRulesLockedServerUuid = nbt.containsUuid("NoRulesLockedSrv") ? nbt.getUuid("NoRulesLockedSrv") : null;
		hockeyFree = nbt.getBoolean("HockeyFree");
		hockeyTarget = nbt.contains("HockeyTarget") ? Math.max(1, Math.min(99, nbt.getInt("HockeyTarget"))) : 5;
		hockeyOperator = nbt.containsUuid("HockeyOperator") ? nbt.getUuid("HockeyOperator") : null;
		hockeyPuck = nbt.containsUuid("HockeyPuck") ? nbt.getUuid("HockeyPuck") : null;
		if (isHockey()) {
			matchMode = 0;
			doublesMode = false;
		}
		this.soccerBallId = nbt.containsUuid("SoccerBallId") ? nbt.getUuid("SoccerBallId") : null;
		this.soccerPitchCenter = nbt.contains("SoccerPitchCenter") ? BlockPos.fromLong(nbt.getLong("SoccerPitchCenter")) : null;
		this.soccerPitchAlongX = !nbt.contains("SoccerAlongX") || nbt.getBoolean("SoccerAlongX");
		this.soccerPitchPreset = nbt.getInt("SoccerPreset") == 1 ? 1 : 0;
		this.soccerDurationSeconds = nbt.contains("SoccerDuration")
				? clampSoccerDurationSeconds(nbt.getInt("SoccerDuration")) : 120;
		this.soccerPenaltyRounds = nbt.contains("SoccerPenRounds") ? Math.max(1, Math.min(10, nbt.getInt("SoccerPenRounds"))) : 5;
		this.soccerDifficulty = Math.max(0, Math.min(4, nbt.getInt("SoccerDiff")));
		this.soccerClockSeconds = nbt.contains("SoccerClock") ? Math.max(0, nbt.getInt("SoccerClock")) : this.soccerDurationSeconds;
		readUuidList(nbt, "SoccerRedIds", this.soccerRedIds);
		readUuidList(nbt, "SoccerBlueIds", this.soccerBlueIds);
		readStringList(nbt, "SoccerRedNames", this.soccerRedNames);
		readStringList(nbt, "SoccerBlueNames", this.soccerBlueNames);
		this.soccerPlayerIds.clear();
		if (nbt.contains("SoccerPlayerIds", NbtElement.LIST_TYPE)) {
			List<UUID> tmpPlayers = new ArrayList<UUID>();
			readUuidList(nbt, "SoccerPlayerIds", tmpPlayers);
			this.soccerPlayerIds.addAll(tmpPlayers);
		}
		readLineupMap(nbt, "SoccerRedLineup", this.soccerRedLineup);
		readLineupMap(nbt, "SoccerBlueLineup", this.soccerBlueLineup);
		pruneSoccerLineups();
		if (nbt.contains("NoRulesTeamA")) {
			readUuidList(nbt, "NoRulesTeamA", this.noRulesTeamA);
			readUuidList(nbt, "NoRulesTeamB", this.noRulesTeamB);
			rebuildNoRulesIndices();
		} else {
			// 客户端更新包：用下发的玩家名单维持本机 Join/Leave 按钮状态
			this.noRulesTeamA.clear();
			this.noRulesTeamA.addAll(this.noRulesPlayersA);
			this.noRulesTeamB.clear();
			this.noRulesTeamB.addAll(this.noRulesPlayersB);
			rebuildNoRulesIndices();
		}
		ScoreboardMatchRegistry.track(this);
	}

	private static void readUuidList(NbtCompound nbt, String key, List<UUID> out) {
		out.clear();
		if (!nbt.contains(key, NbtElement.LIST_TYPE)) {
			return;
		}
		NbtList list = nbt.getList(key, NbtElement.STRING_TYPE);
		for (int i = 0; i < list.size(); i++) {
			try {
				out.add(UUID.fromString(list.getString(i)));
			} catch (IllegalArgumentException ignored) {
			}
		}
	}

	private static void readStringList(NbtCompound nbt, String key, List<String> out) {
		out.clear();
		if (!nbt.contains(key, NbtElement.LIST_TYPE)) {
			return;
		}
		NbtList list = nbt.getList(key, NbtElement.STRING_TYPE);
		for (int i = 0; i < list.size(); i++) {
			out.add(list.getString(i));
		}
	}

	private void rebuildNoRulesIndices() {
		this.noRulesSetA.clear();
		this.noRulesIndexA.clear();
		for (int i = 0; i < this.noRulesTeamA.size(); i++) {
			UUID uid = this.noRulesTeamA.get(i);
			this.noRulesSetA.add(uid);
			this.noRulesIndexA.put(uid, i);
		}
		this.noRulesSetB.clear();
		this.noRulesIndexB.clear();
		for (int i = 0; i < this.noRulesTeamB.size(); i++) {
			UUID uid = this.noRulesTeamB.get(i);
			this.noRulesSetB.add(uid);
			this.noRulesIndexB.put(uid, i);
		}
		if (this.world == null || !this.world.isClient) {
			this.noRulesCountA = this.noRulesTeamA.size();
			this.noRulesCountB = this.noRulesTeamB.size();
		}
	}

	public UUID getParticipantA() {
		return this.participantA;
	}

	public String getNameA() {
		return this.nameA;
	}

	public boolean isAIsMaid() {
		return this.aIsMaid;
	}

	public boolean isReadyA() {
		return this.readyA;
	}

	public UUID getParticipantB() {
		return this.participantB;
	}

	public String getNameB() {
		return this.nameB;
	}

	public boolean isBIsMaid() {
		return this.bIsMaid;
	}

	public boolean isReadyB() {
		return this.readyB;
	}

	public UUID getParticipantA2() {
		return this.participantA2;
	}

	public String getNameA2() {
		return this.nameA2;
	}

	public boolean isA2IsMaid() {
		return this.a2IsMaid;
	}

	public UUID getParticipantB2() {
		return this.participantB2;
	}

	public String getNameB2() {
		return this.nameB2;
	}

	public boolean isB2IsMaid() {
		return this.b2IsMaid;
	}

	public boolean isDoublesMode() {
		return this.matchMode == MODE_DOUBLES;
	}

	public boolean isNoRulesMode() {
		return !isBilliardsMode() && this.matchMode == MODE_NO_RULES;
	}

	/**
	 * 单一权威的羽毛球单打/双打边线宽度判定：
	 * - 1v1 单打（{@code MODE_SINGLES} 或无规则大乱斗双方各 <= 1 人）：使用单打内侧边线（5.5）；
	 * - 双打或每边 >= 2 人大乱斗（如 spawn 2 / spawn10v10）：使用双打外侧边线（6.5）。
	 */
	public boolean isEffectiveBadmintonDoubles() {
		if (this.matchMode == MODE_DOUBLES) {
			return true;
		}
		if (this.matchMode == MODE_NO_RULES) {
			return this.noRulesTeamA.size() >= 2 || this.noRulesTeamB.size() >= 2;
		}
		return false;
	}

	public boolean isSinglesBadminton() {
		return !isEffectiveBadmintonDoubles();
	}

	public int getMatchMode() {
		return this.matchMode;
	}

	public SportType getSportType() {
		return this.sportType;
	}

	public boolean isBilliardsMode() {
		return this.sportType == SportType.BILLIARDS;
	}

	public BilliardsSeries.Rule getBilliardsRule() {
		return this.billiardsRule;
	}

	public boolean usesBilliardsWinnerBreaks() {
		return this.billiardsWinnerBreaks;
	}

	public BlockPos getBilliardsTablePos() {
		return this.billiardsTablePos;
	}

	public Text getBilliardsShooter() {
		BilliardsMatchVenue venue = loadedBilliardsVenue();
		return this.phase == PHASE_INTERMISSION || venue == null
				? Text.literal(this.gameInitialServer == 0 ? getTeamLabelA() : getTeamLabelB())
				: venue.activeShooterText();
	}

	private BilliardsMatchVenue loadedBilliardsVenue() {
		if (this.world == null || this.billiardsTablePos == null || !this.world.isChunkLoaded(this.billiardsTablePos)) {
			return null;
		}
		BlockEntity block = this.world.getBlockEntity(this.billiardsTablePos);
		return block instanceof BilliardsMatchVenue ? (BilliardsMatchVenue) block : null;
	}

	private void bindNearestBilliardsVenue() {
		this.billiardsTablePos = ScoreboardMatchRegistry.findBilliardsVenuePos(this.world, this.pos, this.billiardsRule);
	}

	private boolean startBilliardsRack(UUID session, int breaker) {
		BilliardsMatchVenue venue = loadedBilliardsVenue();
		return venue != null && venue.startSeriesRack(this.pos, session, this.billiardsRule, this.doublesMode,
				new UUID[]{this.participantA, this.participantB, this.participantA2, this.participantB2},
				new boolean[]{this.aIsMaid, this.bIsMaid, this.a2IsMaid, this.b2IsMaid}, breaker);
	}

	private void releaseBilliardsVenue() {
		BilliardsMatchVenue venue = isBilliardsMode() ? loadedBilliardsVenue() : null;
		if (venue != null && this.matchSession != null && this.world instanceof ServerWorld) {
			venue.releaseSeries(this.pos, this.matchSession);
		}
	}

	public boolean isBadmintonMode() {
		return this.sportType != null && this.sportType.isBadminton();
	}

	public boolean isStaminaEnabled() {
		if (isHockey()) return !hockeyFree;
		return MatchStamina.isEnabledForSport(this.sportType, this.ruleSettings.isStaminaEnabled());
	}

	public boolean isRefillStaminaBetweenGames() {
		return this.ruleSettings.isRefillStaminaBetweenGames();
	}

	public MatchRuleSettings getRuleSettings() {
		return this.ruleSettings;
	}

	public int getGameBreakSwitchSeconds() {
		return this.ruleSettings.getGameBreakSwitchSeconds();
	}

	public int getMidGameSwitchSeconds() {
		return this.ruleSettings.getMidGameSwitchSeconds();
	}

	public int getMatchStartPrepSeconds() {
		return this.ruleSettings.getMatchStartPrepSeconds();
	}

	public int getStaminaDrainPercent() {
		return this.ruleSettings.getStaminaDrainPercent();
	}

	public boolean isIntermission() {
		return this.phase == PHASE_INTERMISSION;
	}

	public boolean isMatchActiveOrIntermission() {
		return this.phase == PHASE_PLAYING || this.phase == PHASE_INTERMISSION;
	}

	public MatchIntermissionReason getIntermissionReason() {
		return this.intermissionReason != null ? this.intermissionReason : MatchIntermissionReason.NONE;
	}

	public int getIntermissionTicksRemaining() {
		return Math.max(0, this.intermissionTicksRemaining);
	}

	public int getIntermissionSecondsRemaining() {
		if (this.phase != PHASE_INTERMISSION || this.intermissionTicksRemaining <= 0) {
			return 0;
		}
		return (this.intermissionTicksRemaining + 19) / 20;
	}

	private VolleyballRuleConfig volleyRule = VolleyCourt.RULE;
	public final VolleySession volley = new VolleySession(this);

	public boolean isVolley() { return sportType == SportType.VOLLEYBALL; }

	// Only one sport is selected at a time. Hockey shares the three-slot roster and picker.
	public interface HockeyBridge {
		boolean nearRink(ScoreboardBlockEntity board);
		boolean start(ScoreboardBlockEntity board, boolean resume);
		void stop(ScoreboardBlockEntity board);
		List<LivingEntity> candidates(ScoreboardBlockEntity board);
	}
	private static HockeyBridge hockey;
	private boolean hockeyFree;
	private int hockeyTarget = 5;
	private UUID hockeyPuck, hockeyOperator;
	private int resumeTicks;

	public static void setHockeyBridge(HockeyBridge bridge) { hockey = bridge; }
	public boolean isHockey() { return sportType == SportType.HOCKEY; }
	public boolean hasTeamLineup() { return isSoccerMode() || isHockey(); }
	public boolean isHockeyFree() { return isHockey() && hockeyFree; }
	public UUID hockeyPuck() { return hockeyPuck; }

	public void clearHockeyPuckIfMatches(UUID puckId) {
		if (puckId != null && puckId.equals(hockeyPuck) && !isMatchActiveOrIntermission()) {
			hockeyPuck = null;
			sync();
		}
	}

	public boolean configureHockey() {
		if (isMatchActiveOrIntermission() || hockey == null || !hockey.nearRink(this)) return false;
		if (!isHockey()) configureForSport(SportType.HOCKEY);
		hockeyFree = false;
		sync();
		return true;
	}

	public void bindHockey(UUID puck) {
		if (phase != PHASE_PLAYING) {
			scoreA = scoreB = 0;
			winnerName = "";
		}
		phase = PHASE_PLAYING;
		hockeyPuck = puck;
		readyA = readyB = true;
		resumeTicks = 0;
		sync();
	}

	public void hockeyScore(int red, int blue, boolean finished) {
		if (finished) hockeyOperator = hockeyPuck = null;
		updateSoccerLiveSnapshot(red, blue, 0, finished, red > blue ? -1 : 1);
	}

	public void addHockeyMaid(boolean red, LivingEntity maid) {
		if (!isHockey() || isMatchActiveOrIntermission() || getSoccerTeamCount(red) >= 3
				|| soccerRedIds.contains(maid.getUuid()) || soccerBlueIds.contains(maid.getUuid())) return;
		(red ? soccerRedIds : soccerBlueIds).add(maid.getUuid());
		(red ? soccerRedNames : soccerBlueNames).add(maid.getName().getString());
		readyA = readyB = false;
	}

	private void hockeyAction(ServerPlayerEntity actor, int action) {
		if (actor == null || actor.isSpectator() || hockey == null) return;
		if (isMatchActiveOrIntermission() && (action != 7 || (!actor.getUuid().equals(hockeyOperator)
				&& !soccerPlayerIds.contains(actor.getUuid()) && !actor.hasPermissionLevel(2)))) return;
		if (phase == PHASE_MATCH_OVER) resetMatchState();
		boolean red = action == 0 || action == 2 || action == 4 || action == 18;
		switch (action) {
			case 0: case 1:
				if (hockeyFree) return;
				if (red) readyA = !readyA;
				else readyB = !readyB;
				if (readyA && readyB) {
					hockeyOperator = actor.getUuid();
					if (hockey.start(this, false)) return;
					hockeyOperator = null;
					readyA = readyB = false;
					actor.sendMessage(Text.translatable("message.ballsports.hockey.incomplete"), true);
				}
				break;
			case 2: case 3: toggleSoccerPlayer(actor, red); return;
			case 4: case 5: case 18: case 19:
				for (LivingEntity maid : hockey.candidates(this)) {
					addHockeyMaid(red, maid);
					if (action < 18 || getSoccerTeamCount(red) >= 3) break;
				}
				break;
			case 6: hockeyTarget = hockeyTarget == 5 ? 7 : hockeyTarget == 7 ? 1 : hockeyTarget == 1 ? 3 : 5; break;
			case 7: resetMatch(); return;
			case 12: hockeyFree = !hockeyFree; break;
			case 20: clearSoccerRosters(); break;
			case 22: configureForSport(SportType.PINGPONG); return;
			case 27: soccerDifficulty = (soccerDifficulty + 1) % 5; break;
			default: return;
		}
		if (action > 1) readyA = readyB = false;
		sync();
	}

	public boolean isSoccerMode() { return sportType == SportType.SOCCER; }

	public UUID getSoccerBallId() { return soccerBallId; }
	public void bindSoccerBall(UUID id) { soccerBallId = id; }
	public int getSoccerCommandLength() { return soccerCommandLength; }
	public int getSoccerCommandWidth() { return soccerCommandWidth; }

	public int getSoccerPitchPreset() { return this.soccerPitchPreset; }

	public int getSoccerDurationSeconds() { return this.soccerDurationSeconds; }

	public static int clampSoccerDurationSeconds(int rawSeconds) {
		return Math.max(SOCCER_MIN_DURATION_SECONDS, Math.min(SOCCER_MAX_DURATION_SECONDS, rawSeconds));
	}

	/** Pure parser rejecting non-digits and clamping valid integer strings into [30, 3600] seconds. */
	public static int parseSoccerDurationSeconds(String rawText, int fallback) {
		if (rawText == null) {
			return clampSoccerDurationSeconds(fallback);
		}
		String trimmed = rawText.trim();
		if (trimmed.isEmpty() || trimmed.length() > 6) {
			return clampSoccerDurationSeconds(fallback);
		}
		for (int i = 0; i < trimmed.length(); i++) {
			char c = trimmed.charAt(i);
			if (c < '0' || c > '9') {
				return clampSoccerDurationSeconds(fallback);
			}
		}
		try {
			return clampSoccerDurationSeconds(Integer.parseInt(trimmed));
		} catch (NumberFormatException ignored) {
			return clampSoccerDurationSeconds(fallback);
		}
	}

	/** Formats seconds as MM:SS without truncating values up to 3600s (60:00). */
	public static String formatSoccerDurationClock(int seconds) {
		int safe = Math.max(0, seconds);
		int min = safe / 60;
		int sec = safe % 60;
		return (min < 10 ? "0" : "") + min + ":" + (sec < 10 ? "0" : "") + sec;
	}

	public boolean setSoccerDurationSeconds(int rawSeconds) {
		if (!isSoccerMode() || isMatchActiveOrIntermission()) {
			return false;
		}
		if (this.phase == PHASE_MATCH_OVER) {
			resetMatchState();
		}
		int clamped = clampSoccerDurationSeconds(rawSeconds);
		this.soccerDurationSeconds = clamped;
		this.soccerClockSeconds = clamped;
		sync();
		return true;
	}

	/** Authoritative position slot keys for the active soccer match mode. */
	public static String[] soccerLineupSlotsForMode(int matchMode) {
		if (matchMode == ScoreboardMatchMode.SOCCER_5V5) {
			return new String[]{"GK", "LDF", "RDF", "LMF", "RMF"};
		}
		if (matchMode == ScoreboardMatchMode.SOCCER_PENALTY) {
			return new String[]{"GK", "PEN_KICKER"};
		}
		return new String[]{"GK", "DF", "FW"};
	}

	public List<UUID> getSoccerRosterIds(boolean red) {
		return java.util.Collections.unmodifiableList(red ? this.soccerRedIds : this.soccerBlueIds);
	}

	public List<String> getSoccerRosterNames(boolean red) {
		return java.util.Collections.unmodifiableList(red ? this.soccerRedNames : this.soccerBlueNames);
	}

	public boolean isSoccerMemberPlayer(UUID id) {
		if (id == null) {
			return false;
		}
		if (this.soccerPlayerIds.contains(id)) {
			return true;
		}
		if (this.world != null) {
			if (this.world.getPlayerByUuid(id) != null) {
				return true;
			}
			if (this.world instanceof ServerWorld) {
				net.minecraft.server.MinecraftServer server = ((ServerWorld) this.world).getServer();
				if (server != null && server.getPlayerManager().getPlayer(id) != null) {
					return true;
				}
			}
		}
		return false;
	}

	/** Repairs legacy/desynced soccerPlayerIds against live server players and entities before syncing or starting. */
	public boolean reconcileSoccerPlayerIds() {
		if (!(this.world instanceof ServerWorld)) {
			return false;
		}
		ServerWorld sw = (ServerWorld) this.world;
		net.minecraft.server.MinecraftServer server = sw.getServer();
		boolean changed = false;
		for (int t = 0; t < 2; t++) {
			List<UUID> ids = (t == 0) ? this.soccerRedIds : this.soccerBlueIds;
			for (int i = 0; i < ids.size(); i++) {
				UUID uid = ids.get(i);
				if (uid == null) continue;
				boolean isLivePlayer = (server != null && server.getPlayerManager().getPlayer(uid) != null)
						|| (sw.getPlayerByUuid(uid) != null);
				if (isLivePlayer) {
					if (this.soccerPlayerIds.add(uid)) {
						changed = true;
					}
				} else {
					Entity ent = sw.getEntity(uid);
					if (ent != null && !(ent instanceof PlayerEntity)) {
						if (this.soccerPlayerIds.remove(uid)) {
							changed = true;
						}
					}
				}
			}
		}
		return changed;
	}

	public void syncSoccerState() {
		if (!hasTeamLineup() || !(this.world instanceof ServerWorld)) {
			return;
		}
		reconcileSoccerPlayerIds();
		pruneSoccerLineups();
		sync();
	}

	public String getSoccerMemberName(boolean red, UUID id) {
		if (id == null) return "";
		List<UUID> ids = red ? this.soccerRedIds : this.soccerBlueIds;
		List<String> names = red ? this.soccerRedNames : this.soccerBlueNames;
		int idx = ids.indexOf(id);
		if (idx >= 0 && idx < names.size()) {
			return safeStr(names.get(idx));
		}
		return "";
	}

	public Map<String, UUID> getSoccerLineup(boolean red) {
		return java.util.Collections.unmodifiableMap(red ? this.soccerRedLineup : this.soccerBlueLineup);
	}

	public UUID getSoccerLineupSlot(boolean isBlue, String roleKey) {
		if (roleKey == null) return null;
		return (isBlue ? this.soccerBlueLineup : this.soccerRedLineup).get(roleKey);
	}

	/** Pure atomic slot-assignment & conflict-swap helper used by ScoreboardBlockEntity and unit tests. */
	public static boolean applySoccerLineupSlot(int matchMode, List<UUID> roster, Map<String, UUID> lineup,
												String roleKey, UUID memberId) {
		if (roster == null || lineup == null || roleKey == null) {
			return false;
		}
		String[] validSlots = soccerLineupSlotsForMode(matchMode);
		boolean validKey = false;
		for (int i = 0; i < validSlots.length; i++) {
			if (validSlots[i].equals(roleKey)) {
				validKey = true;
				break;
			}
		}
		if (!validKey) {
			return false;
		}
		if (memberId != null && !roster.contains(memberId)) {
			return false;
		}
		UUID prevAtTarget = lineup.get(roleKey);
		if (memberId == null) {
			lineup.remove(roleKey);
		} else {
			String existingSlot = null;
			for (Map.Entry<String, UUID> e : lineup.entrySet()) {
				if (memberId.equals(e.getValue())) {
					existingSlot = e.getKey();
					break;
				}
			}
			if (existingSlot != null && !existingSlot.equals(roleKey)) {
				if (prevAtTarget != null) {
					lineup.put(existingSlot, prevAtTarget);
				} else {
					lineup.remove(existingSlot);
				}
			}
			lineup.put(roleKey, memberId);
		}
		return true;
	}

	/** Pure auto-fill helper assigning players forward/kicker and maids to DF/GK. */
	public static void autoFillSoccerTeamLineup(int matchMode, List<UUID> roster,
												Set<UUID> playerIds, Map<String, UUID> lineup) {
		lineup.clear();
		if (roster == null || roster.isEmpty()) {
			return;
		}
		List<UUID> ordered = new ArrayList<UUID>(roster);
		ordered.sort((a, b) -> {
			boolean pa = playerIds != null && playerIds.contains(a);
			boolean pb = playerIds != null && playerIds.contains(b);
			if (pa == pb) return 0;
			return pa ? -1 : 1;
		});
		if (matchMode == ScoreboardMatchMode.SOCCER_PENALTY) {
			lineup.put("PEN_KICKER", ordered.get(0));
			if (ordered.size() >= 2) {
				lineup.put("GK", ordered.get(ordered.size() - 1));
			}
			return;
		}
		String[] assignOrder = matchMode == ScoreboardMatchMode.SOCCER_5V5
				? new String[]{"LMF", "RMF", "LDF", "RDF", "GK"}
				: new String[]{"FW", "DF", "GK"};
		int n = ordered.size();
		if (n == 1) {
			lineup.put(assignOrder[0], ordered.get(0));
			return;
		}
		lineup.put("GK", ordered.get(n - 1));
		int slotIdx = 0;
		for (int i = 0; i < n - 1 && slotIdx < assignOrder.length - 1; i++) {
			lineup.put(assignOrder[slotIdx++], ordered.get(i));
		}
	}

	/** Pure pruning helper removing invalid mode keys or departed member UUIDs. */
	public static void pruneSoccerTeamLineup(int matchMode, List<UUID> roster, Map<String, UUID> lineup) {
		if (lineup == null || lineup.isEmpty()) return;
		String[] validSlots = soccerLineupSlotsForMode(matchMode);
		Set<String> allowed = new HashSet<String>();
		for (int i = 0; i < validSlots.length; i++) {
			allowed.add(validSlots[i]);
		}
		java.util.Iterator<Map.Entry<String, UUID>> it = lineup.entrySet().iterator();
		while (it.hasNext()) {
			Map.Entry<String, UUID> e = it.next();
			if (!allowed.contains(e.getKey()) || e.getValue() == null || roster == null || !roster.contains(e.getValue())) {
				it.remove();
			}
		}
	}

	/**
	 * Assigns {@code memberId} (or null for Auto) to {@code roleKey} on the chosen team.
	 * If {@code memberId} already occupies another slot on the same team, swaps the two slots atomically.
	 */
	public boolean setSoccerLineupSlot(boolean isBlue, String roleKey, UUID memberId) {
		if (!hasTeamLineup() || isMatchActiveOrIntermission() || roleKey == null) {
			return false;
		}
		List<UUID> roster = isBlue ? this.soccerBlueIds : this.soccerRedIds;
		Map<String, UUID> lineup = isBlue ? this.soccerBlueLineup : this.soccerRedLineup;
		if (this.phase == PHASE_MATCH_OVER) {
			resetMatchState();
		}
		if (!applySoccerLineupSlot(this.matchMode, roster, lineup, roleKey, memberId)) {
			return false;
		}
		this.readyA = false;
		this.readyB = false;
		sync();
		return true;
	}

	/** Automatically populates Red & Blue lineup slots sensibly (human players to forward/kicker, maids to DF/GK). */
	public void autoFillSoccerLineup() {
		if (!hasTeamLineup() || isMatchActiveOrIntermission()) {
			return;
		}
		if (this.phase == PHASE_MATCH_OVER) {
			resetMatchState();
		}
		autoFillSoccerTeamLineup(this.matchMode, this.soccerRedIds, this.soccerPlayerIds, this.soccerRedLineup);
		autoFillSoccerTeamLineup(this.matchMode, this.soccerBlueIds, this.soccerPlayerIds, this.soccerBlueLineup);
		this.readyA = false;
		this.readyB = false;
		sync();
	}

	private void pruneSoccerLineups() {
		pruneSoccerTeamLineup(this.matchMode, this.soccerRedIds, this.soccerRedLineup);
		pruneSoccerTeamLineup(this.matchMode, this.soccerBlueIds, this.soccerBlueLineup);
	}

	/** Test/headless helper registering a member directly into a soccer roster without requiring ServerWorld. */
	public void addSoccerMemberForTest(boolean red, UUID id, String name, boolean isPlayer) {
		if (id == null) return;
		removeFromSoccerTeam(id);
		List<UUID> ids = red ? this.soccerRedIds : this.soccerBlueIds;
		List<String> names = red ? this.soccerRedNames : this.soccerBlueNames;
		if (ids.size() < SOCCER_MAX_TEAM_SIZE) {
			ids.add(id);
			names.add(safeStr(name));
			if (isPlayer) {
				this.soccerPlayerIds.add(id);
			} else {
				this.soccerPlayerIds.remove(id);
			}
		}
		pruneSoccerLineups();
	}

	public int getSoccerPenaltyRounds() { return this.soccerPenaltyRounds; }

	public int getSoccerDifficulty() { return this.soccerDifficulty; }

	public int getSoccerClockSeconds() { return this.soccerClockSeconds; }

	public int getSoccerTeamCap() {
		return this.matchMode == ScoreboardMatchMode.SOCCER_5V5 ? 5 : 3;
	}

	/** Shootouts accept a full roster even though only two positions are assigned. */
	public static boolean exceedsSoccerTeamLimit(int matchMode, int size) {
		int limit = matchMode == ScoreboardMatchMode.SOCCER_PENALTY
				? SOCCER_MAX_TEAM_SIZE : soccerLineupSlotsForMode(matchMode).length;
		return size > limit;
	}

	public boolean isSoccerRosterOverCapacity() {
		return isSoccerRosterOverCapacity(this.matchMode);
	}

	public boolean isSoccerRosterOverCapacity(int mode) {
		return exceedsSoccerTeamLimit(mode, Math.max(this.soccerRedIds.size(), this.soccerBlueIds.size()));
	}

	public int getSoccerTeamCount(boolean red) {
		return red ? this.soccerRedIds.size() : this.soccerBlueIds.size();
	}

	public boolean isInSoccerTeam(UUID id, boolean red) {
		if (id == null) return false;
		return (red ? this.soccerRedIds : this.soccerBlueIds).contains(id);
	}

	public String getSoccerRosterPreview(boolean red, String emptyText) {
		List<String> names = red ? this.soccerRedNames : this.soccerBlueNames;
		if (names.isEmpty()) {
			return emptyText;
		}
		StringBuilder sb = new StringBuilder();
		int limit = Math.min(names.size(), 3);
		for (int i = 0; i < limit; i++) {
			if (i > 0) sb.append(", ");
			String n = safeStr(names.get(i));
			sb.append(n.length() > 6 ? n.substring(0, 6) : n);
		}
		if (names.size() > 3) {
			sb.append(" +").append(names.size() - 3);
		}
		return sb.toString();
	}

	public void configureForSoccer(BlockPos pitchCenter, boolean alongX, int presetId) {
		configureForSport(SportType.SOCCER);
		this.soccerPitchCenter = pitchCenter != null ? pitchCenter.toImmutable() : null;
		this.soccerPitchAlongX = alongX;
		this.soccerPitchPreset = presetId == 1 ? 1 : 0;
		this.matchMode = this.soccerPitchPreset == 1 ? ScoreboardMatchMode.SOCCER_5V5 : ScoreboardMatchMode.SOCCER_3V3;
		this.soccerDurationSeconds = this.soccerPitchPreset == 1 ? 180 : 120;
		this.soccerClockSeconds = this.soccerDurationSeconds;
		sync();
	}

	public void configureForSoccer() {
		configureForSport(SportType.SOCCER);
	}

	public void updateSoccerLiveSnapshot(int red, int blue, int clockSec, boolean finished, int winnerTeam) {
		boolean changed = (this.scoreA != red) || (this.scoreB != blue) || (this.soccerClockSeconds != clockSec);
		this.scoreA = Math.max(0, red);
		this.scoreB = Math.max(0, blue);
		this.soccerClockSeconds = Math.max(0, clockSec);
		if (finished && this.phase == PHASE_PLAYING) {
			this.phase = PHASE_MATCH_OVER;
			this.readyA = false;
			this.readyB = false;
			this.winnerName = winnerTeam < 0
					? Text.translatable("gui.ballsports.scoreboard.team_red").getString()
					: (winnerTeam > 0
							? Text.translatable("gui.ballsports.scoreboard.team_blue").getString()
							: Text.translatable("hud.ballsports.soccer.winner_draw").getString());
			changed = true;
		}
		if (changed) {
			sync();
		}
	}

	public void configureForVolleyball() { configureForSport(SportType.VOLLEYBALL); }

	public void configureForBadminton() {
		configureForSport(SportType.BADMINTON);
	}

	public void configureForPingPong() {
		configureForSport(SportType.PINGPONG);
	}

	public void configureForBilliards() {
		configureForSport(SportType.BILLIARDS);
	}

	private void configureForSport(SportType sport) {
		boolean resetMatch = isMatchActiveOrIntermission() || this.phase == PHASE_MATCH_OVER;
		if (resetMatch) {
			resetMatchState();
		}
		if (sport == SportType.BILLIARDS) {
			clearNoRulesRosters();
		} else if (!resetMatch && this.world instanceof ServerWorld) {
			reclaimAllMatchBalls((ServerWorld) this.world, false);
		}
		if (sport != this.sportType && (isHockey() || sport == SportType.HOCKEY)) {
			clearSoccerRosters();
			hockeyFree = false;
		}
		this.sportType = sport;
		this.matchMode = ScoreboardMatchMode.onSportSwitch(sport, this.matchMode);
		this.doublesMode = (this.matchMode == MODE_DOUBLES);
		this.readyA = false;
		this.readyB = false;
		this.billiardsTablePos = null;
		this.ruleSettings.copyFrom(BallSportsMatchConfig.defaultsCopy(sport));
		this.targetPoints = this.ruleSettings.getDefaultTargetPoints();
		this.bestOf = this.ruleSettings.getDefaultBestOf();
		this.customRuleOverrides = false;
		if (isVolley()) {
			VolleyCourt court = world == null ? null : VolleyCourt.find(world, Vec3d.ofCenter(getPos()));
			volleyRule = court == null ? VolleyCourt.RULE : court.rule;
			if (volleyRule == VolleyCourt.BEACH) {
				this.matchMode = MODE_DOUBLES;
				this.doublesMode = true;
			}
			this.ruleSettings.setDefaultTargetPoints(this.targetPoints = volleyRule.points);
			this.ruleSettings.setDefaultBestOf(this.bestOf = 3);
		}
		if (isBilliardsMode()) {
			this.bestOf = 3;
			this.targetPoints = SportType.BILLIARDS.defaultTargetPoints;
			this.ruleSettings.setGameBreakSwitchSeconds(3);
			bindNearestBilliardsVenue();
			if (this.billiardsTablePos == null) {
				this.billiardsRule = BilliardsSeries.Rule.SNOOKER;
				bindNearestBilliardsVenue();
				if (this.billiardsTablePos == null) {
					this.billiardsRule = BilliardsSeries.Rule.EIGHT_BALL;
				}
			}
		}
		if (isSoccerMode()) {
			this.matchMode = this.soccerPitchPreset == 1 ? ScoreboardMatchMode.SOCCER_5V5 : ScoreboardMatchMode.SOCCER_3V3;
			this.doublesMode = false;
			this.soccerClockSeconds = this.soccerDurationSeconds;
		}
		sync();
	}

	/** 当全局默认配置更新且当前记分牌尚未手动覆盖规则时，在等待状态下同步最新默认规则。 */
	public void applyGlobalDefaultsIfNotCustomized(SportType updatedSport) {
		if (isVolley() || isBilliardsMode() || updatedSport == null || this.sportType != updatedSport
				|| this.phase != PHASE_WAITING || this.customRuleOverrides) {
			return;
		}
		this.ruleSettings.copyFrom(BallSportsMatchConfig.defaultsCopy(updatedSport));
		if (isBilliardsMode()) {
			this.targetPoints = SportType.BILLIARDS.defaultTargetPoints;
		} else if (this.matchMode != MODE_NO_RULES) {
			this.targetPoints = this.ruleSettings.getDefaultTargetPoints();
		}
		this.bestOf = this.ruleSettings.getDefaultBestOf();
		sync();
	}

	public int getTargetPoints() {
		if (isHockey()) return hockeyTarget;
		if (isVolley()) return volleyRule.target(ruleSettings.getDefaultTargetPoints(), bestOf, gamesA, gamesB);
		if (isBilliardsMode()) {
			return SportType.BILLIARDS.defaultTargetPoints;
		}
		if (this.matchMode == MODE_NO_RULES) {
			return this.targetPoints;
		}
		return this.ruleSettings.getDefaultTargetPoints();
	}

	public int getTeamACount() {
		if (this.matchMode != MODE_NO_RULES) {
			int c = this.participantA != null ? 1 : 0;
			if (this.isDoublesMode() && this.participantA2 != null) {
				c++;
			}
			return c;
		}
		return (this.world != null && this.world.isClient) ? this.noRulesCountA : this.noRulesTeamA.size();
	}

	public int getTeamBCount() {
		if (this.matchMode != MODE_NO_RULES) {
			int c = this.participantB != null ? 1 : 0;
			if (this.isDoublesMode() && this.participantB2 != null) {
				c++;
			}
			return c;
		}
		return (this.world != null && this.world.isClient) ? this.noRulesCountB : this.noRulesTeamB.size();
	}

	/** 供 100 名女仆 O(1) 查询自己在本队阵型中的 [slotIndex, teamSize]，不在名单返回 null。 */
	public int[] getNoRulesSlotInfo(UUID uuid) {
		if (this.matchMode != MODE_NO_RULES || uuid == null) {
			return null;
		}
		Integer idxA = this.noRulesIndexA.get(uuid);
		if (idxA != null) {
			return new int[]{idxA.intValue(), this.noRulesTeamA.size()};
		}
		Integer idxB = this.noRulesIndexB.get(uuid);
		if (idxB != null) {
			return new int[]{idxB.intValue(), this.noRulesTeamB.size()};
		}
		return null;
	}

	public List<UUID> getNoRulesTeamCopy(int sideSign) {
		if (this.matchMode != MODE_NO_RULES || sideSign == 0) {
			return java.util.Collections.emptyList();
		}
		List<UUID> src = (sideSign == this.sideSignA) ? this.noRulesTeamA : this.noRulesTeamB;
		return new ArrayList<UUID>(src);
	}

	public UUID getDoublesServerUuid() {
		return this.doublesServerUuid;
	}

	public UUID getDoublesReceiverUuid() {
		return this.doublesReceiverUuid;
	}

	public UUID getDoublesExpectedHitterUuid() {
		return this.doublesExpectedHitterUuid;
	}

	/** 羽毛球单/双打通用：判断当前发球方分数奇偶以确定右区（true，偶数分）或左区（false，奇数分）。 */
	public boolean isCurrentBadmintonServeRightCourt() {
		int srvSide = getCurrentServerIndex();
		int srvScore = srvSide == 0 ? this.scoreA : this.scoreB;
		return (srvScore & 1) == 0;
	}

	/**
	 * 返回羽毛球双打选手当前所在的发球站位区：+1 = 右发球区，-1 = 左发球区，0 = 非双打或未就绪。
	 */
	public int getBadmintonDoublesBoxSign(UUID uuid) {
		if (!this.doublesMode || uuid == null) {
			return 0;
		}
		if (uuid.equals(this.badmintonRightA) || uuid.equals(this.badmintonRightB)) {
			return 1;
		}
		if (uuid.equals(this.badmintonLeftA) || uuid.equals(this.badmintonLeftB)) {
			return -1;
		}
		return isSlotOne(uuid) ? 1 : -1;
	}

	private void initBadmintonDoublesCourts() {
		this.badmintonRightA = this.participantA;
		this.badmintonLeftA = this.participantA2;
		this.badmintonRightB = this.participantB;
		this.badmintonLeftB = this.participantB2;
	}

	private void resolveDoublesServeAndReceiveForBadminton(int servingSideIdx) {
		if (this.badmintonRightA == null) {
			this.badmintonRightA = this.participantA;
		}
		if (this.badmintonLeftA == null) {
			this.badmintonLeftA = this.participantA2;
		}
		if (this.badmintonRightB == null) {
			this.badmintonRightB = this.participantB;
		}
		if (this.badmintonLeftB == null) {
			this.badmintonLeftB = this.participantB2;
		}
		int srvScore = servingSideIdx == 0 ? this.scoreA : this.scoreB;
		boolean even = (srvScore & 1) == 0;
		this.doublesServerUuid = servingSideIdx == 0
				? (even ? this.badmintonRightA : this.badmintonLeftA)
				: (even ? this.badmintonRightB : this.badmintonLeftB);
		this.doublesReceiverUuid = servingSideIdx == 0
				? (even ? this.badmintonRightB : this.badmintonLeftB)
				: (even ? this.badmintonRightA : this.badmintonLeftA);
		this.doublesExpectedHitterUuid = this.doublesServerUuid;
	}

	public String getDoublesReceiverName() {
		return nameOf(this.doublesReceiverUuid);
	}

	public String getDoublesExpectedHitterName() {
		return nameOf(this.doublesExpectedHitterUuid);
	}

	public String getTeamLabelA() {
		if (this.isNoRulesMode()) {
			int count = this.getTeamACount();
			if (count == 0) {
				return "";
			}
			if (count == 1 && !this.noRulesPreviewA.isEmpty()) {
				return safeStr(this.noRulesPreviewA.get(0));
			}
			return Text.translatable("gui.ballsports.scoreboard.team_a_count", count).getString();
		}
		String nA = safeStr(this.nameA);
		String nA2 = safeStr(this.nameA2);
		if (!this.isDoublesMode()) {
			return nA;
		}
		if (nA.isEmpty() && nA2.isEmpty()) {
			return "";
		}
		return (nA.isEmpty() ? "?" : nA) + " & " + (nA2.isEmpty() ? "?" : nA2);
	}

	public String getTeamLabelB() {
		if (this.isNoRulesMode()) {
			int count = this.getTeamBCount();
			if (count == 0) {
				return "";
			}
			if (count == 1 && !this.noRulesPreviewB.isEmpty()) {
				return safeStr(this.noRulesPreviewB.get(0));
			}
			return Text.translatable("gui.ballsports.scoreboard.team_b_count", count).getString();
		}
		String nB = safeStr(this.nameB);
		String nB2 = safeStr(this.nameB2);
		if (!this.isDoublesMode()) {
			return nB;
		}
		if (nB.isEmpty() && nB2.isEmpty()) {
			return "";
		}
		return (nB.isEmpty() ? "?" : nB) + " & " + (nB2.isEmpty() ? "?" : nB2);
	}

	public UUID getPartnerUuid(UUID uuid) {
		if (!this.doublesMode || uuid == null) {
			return null;
		}
		if (uuid.equals(this.participantA)) {
			return this.participantA2;
		}
		if (uuid.equals(this.participantA2)) {
			return this.participantA;
		}
		if (uuid.equals(this.participantB)) {
			return this.participantB2;
		}
		if (uuid.equals(this.participantB2)) {
			return this.participantB;
		}
		return null;
	}

	public boolean isSlotOne(UUID uuid) {
		return uuid != null && (uuid.equals(this.participantA) || uuid.equals(this.participantB));
	}

	private String nameOf(UUID uuid) {
		if (uuid == null) {
			return "";
		}
		if (uuid.equals(this.participantA)) {
			return safeStr(this.nameA);
		}
		if (uuid.equals(this.participantA2)) {
			return safeStr(this.nameA2);
		}
		if (uuid.equals(this.participantB)) {
			return safeStr(this.nameB);
		}
		if (uuid.equals(this.participantB2)) {
			return safeStr(this.nameB2);
		}
		return "";
	}

	public int getScoreA() {
		return this.scoreA;
	}

	public int getScoreB() {
		return this.scoreB;
	}

	public int getGamesA() {
		return this.gamesA;
	}

	public int getGamesB() {
		return this.gamesB;
	}

	public int getBestOf() {
		return this.bestOf;
	}

	public int getPhase() {
		return this.phase;
	}

	public int getSideSignA() {
		return this.sideSignA;
	}

	public String getWinnerName() {
		return this.winnerName;
	}

	public String getStatusNotice() {
		return this.statusNotice;
	}

	/** 最近一次判分的来龙去脉（供 `/ballsports diag` 与日志排查）。 */
	public String getLastJudgeText() {
		return this.lastJudgeText;
	}

	/** 记一次判分痕迹：写进字段（随 NBT 同步到客户端）+ 打日志。 */
	public void noteJudge(String text) {
		this.lastJudgeText = text;
		io.github.hiroaaaa.ballsports.BallSportsMod.LOGGER.info("[judge] {}", text);
	}

	public boolean isAllowAutoHand() {
		return this.ruleSettings.isAllowAutoHand();
	}

	public boolean isAllowAutoTilt() {
		return this.ruleSettings.isAllowAutoTilt();
	}

	public boolean isAllowAutoSide() {
		return this.ruleSettings.isAllowAutoSide();
	}

	public boolean isAllowAutoPower() {
		return this.ruleSettings.isAllowAutoPower();
	}

	public int getRallyHits() {
		return this.rallyHits;
	}

	public int getMaxRallyHits() {
		return this.maxRallyHits;
	}

	public float getLastShotSpeedBps() {
		return this.lastShotSpeedBps;
	}

	public float getMaxShotSpeedBps() {
		return this.maxShotSpeedBps;
	}

	public int getSmashScoresA() {
		return this.smashScoresA;
	}

	public int getSmashScoresB() {
		return this.smashScoresB;
	}

	public boolean isDeuce() {
		int cap = Math.max(1, getTargetPoints() - 1);
		return this.phase == PHASE_PLAYING && this.scoreA >= cap && this.scoreB >= cap;
	}

	/** 返回当前发球方队伍索引（0=A 红方，1=B 蓝方）。乒乓球赛点平分前每 2 分轮换；羽毛球每球得分者发球。 */
	public int getCurrentServerIndex() {
		if (this.doublesMode && this.doublesServerUuid != null) {
			return (this.doublesServerUuid.equals(this.participantA) || this.doublesServerUuid.equals(this.participantA2)) ? 0 : 1;
		}
		if (isVolley() || this.isBadmintonMode()) {
			return this.lastPointWinnerIndex >= 0 ? this.lastPointWinnerIndex : (this.gameInitialServer & 1);
		}
		int total = this.scoreA + this.scoreB;
		int deuceCap = Math.max(1, getTargetPoints() - 1);
		if (this.scoreA >= deuceCap && this.scoreB >= deuceCap) {
			return (this.gameInitialServer + (total - 2 * deuceCap)) & 1;
		}
		return (this.gameInitialServer + (total / 2)) & 1;
	}

	/** 当前发球权还剩几球（羽毛球固定 1，乒乓球常规 2 或 1、平分后固定 1）。 */
	public int getRemainingServes() {
		if (isVolley() || this.isBadmintonMode()) {
			return 1;
		}
		int deuceCap = Math.max(1, getTargetPoints() - 1);
		if (this.scoreA >= deuceCap && this.scoreB >= deuceCap) {
			return 1;
		}
		return 2 - ((this.scoreA + this.scoreB) & 1);
	}

	public UUID getCurrentServerUuid() {
		if (this.isNoRulesMode()) {
			if (this.noRulesLockedServerUuid != null) {
				if (this.world instanceof ServerWorld) {
					LivingEntity locked = resolveLiving((ServerWorld) this.world, this.noRulesLockedServerUuid);
					if (locked != null && locked.isAlive()) {
						return this.noRulesLockedServerUuid;
					}
					lockNoRulesServer((ServerWorld) this.world, false);
					return this.noRulesLockedServerUuid;
				}
				return this.noRulesLockedServerUuid;
			}
			List<UUID> players = getCurrentServerIndex() == 0 ? this.noRulesPlayersA : this.noRulesPlayersB;
			if (!players.isEmpty()) {
				return players.get(0);
			}
			List<UUID> team = getCurrentServerIndex() == 0 ? this.noRulesTeamA : this.noRulesTeamB;
			if (team.isEmpty()) {
				return null;
			}
			int cursor = getCurrentServerIndex() == 0 ? this.noRulesServeCursorA : this.noRulesServeCursorB;
			return team.get(Math.floorMod(cursor, team.size()));
		}
		if (this.isDoublesMode() && this.doublesServerUuid != null) {
			return this.doublesServerUuid;
		}
		return getCurrentServerIndex() == 0 ? this.participantA : this.participantB;
	}

	public LivingEntity resolveCurrentServerEntity(ServerWorld world) {
		if (world == null) {
			return null;
		}
		if (!this.isNoRulesMode()) {
			UUID uid = getCurrentServerUuid();
			return resolveLiving(world, uid);
		}
		if (this.noRulesLockedServerUuid != null) {
			LivingEntity locked = resolveLiving(world, this.noRulesLockedServerUuid);
			if (locked != null && locked.isAlive()) {
				return locked;
			}
		}
		return lockNoRulesServer(world, false);
	}

	/**
	 * 一次性选定并锁定无规则模式下当前发球方的唯一发球实体，
	 * 避免每次轮询或还球 tick 递增游标导致发球权和乒乓球在多个女仆间乱飞。
	 */
	private LivingEntity lockNoRulesServer(ServerWorld world, boolean advanceCursor) {
		boolean srvA = getCurrentServerIndex() == 0;
		List<UUID> players = srvA ? this.noRulesPlayersA : this.noRulesPlayersB;
		if (world != null) {
			for (int i = 0; i < players.size(); i++) {
				LivingEntity e = resolveLiving(world, players.get(i));
				if (e != null && e.isAlive()) {
					this.noRulesLockedServerUuid = e.getUuid();
					return e;
				}
			}
		} else if (!players.isEmpty()) {
			this.noRulesLockedServerUuid = players.get(0);
			return null;
		}
		List<UUID> team = srvA ? this.noRulesTeamA : this.noRulesTeamB;
		if (team.isEmpty()) {
			this.noRulesLockedServerUuid = null;
			return null;
		}
		int start = srvA ? this.noRulesServeCursorA : this.noRulesServeCursorB;
		if (world == null) {
			int idx = Math.floorMod(start, team.size());
			this.noRulesLockedServerUuid = team.get(idx);
			if (advanceCursor) {
				if (srvA) {
					this.noRulesServeCursorA = (idx + 1) % team.size();
				} else {
					this.noRulesServeCursorB = (idx + 1) % team.size();
				}
			}
			return null;
		}
		for (int step = 0; step < team.size(); step++) {
			int idx = Math.floorMod(start + step, team.size());
			LivingEntity e = resolveLiving(world, team.get(idx));
			if (e != null && e.isAlive()) {
				this.noRulesLockedServerUuid = e.getUuid();
				if (advanceCursor) {
					if (srvA) {
						this.noRulesServeCursorA = (idx + 1) % team.size();
					} else {
						this.noRulesServeCursorB = (idx + 1) % team.size();
					}
				}
				return e;
			}
		}
		this.noRulesLockedServerUuid = null;
		return null;
	}

	public String getCurrentServerName() {
		if (this.isNoRulesMode()) {
			return getCurrentServerIndex() == 0 ? getTeamLabelA() : getTeamLabelB();
		}
		if (this.isDoublesMode() && this.doublesServerUuid != null) {
			return safeStr(nameOf(this.doublesServerUuid));
		}
		return getCurrentServerIndex() == 0 ? safeStr(this.nameA) : safeStr(this.nameB);
	}

	/** Check before applying swing costs or judging a double hit. */
	public boolean allowsRacketContact(UUID hitter, UUID thrower, boolean awaitingServe) {
		if (this.phase != PHASE_PLAYING || !isParticipant(hitter)) return false;
		if (!awaitingServe) return true;
		if (!hitter.equals(thrower)) return false;
		return isNoRulesMode() ? assignedSideSign(hitter) == sideSignOfServer() : hitter.equals(getCurrentServerUuid());
	}

	public boolean isParticipant(UUID uuid) {
		if (uuid == null) {
			return false;
		}
		if (this.isNoRulesMode()) {
			return this.noRulesSetA.contains(uuid) || this.noRulesSetB.contains(uuid);
		}
		if (uuid.equals(this.participantA) || uuid.equals(this.participantB)) {
			return true;
		}
		return this.isDoublesMode() && (uuid.equals(this.participantA2) || uuid.equals(this.participantB2));
	}

	/** 若实体参与比赛且比赛处于进行中或换边间歇，返回其当前半区符号（-1 或 +1），否则返回 0。 */
	public int assignedSideSign(UUID uuid) {
		if (!isMatchActiveOrIntermission() || uuid == null) {
			return 0;
		}
		if (this.isNoRulesMode()) {
			if (this.noRulesSetA.contains(uuid)) {
				return this.sideSignA;
			}
			if (this.noRulesSetB.contains(uuid)) {
				return -this.sideSignA;
			}
			return 0;
		}
		if (uuid.equals(this.participantA) || (this.isDoublesMode() && uuid.equals(this.participantA2))) {
			return this.sideSignA;
		}
		if (uuid.equals(this.participantB) || (this.isDoublesMode() && uuid.equals(this.participantB2))) {
			return -this.sideSignA;
		}
		return 0;
	}

	public int sideSignOfServer() {
		return getCurrentServerIndex() == 0 ? this.sideSignA : -this.sideSignA;
	}

	public void handleGuiAction(ServerPlayerEntity actor, int action) {
		if (!(this.world instanceof ServerWorld)) {
			return;
		}
		ServerWorld serverWorld = (ServerWorld) this.world;
		if (isHockey()) {
			hockeyAction(actor, action);
			return;
		}
		if (isSoccerMode()) {
			if (action == 22 && actor != null && !actor.isSpectator() && configureHockey()) return;
			handleSoccerGuiAction(serverWorld, actor, action);
			return;
		}
		if (isBilliardsMode() && ((action >= 8 && action <= 11) || (action >= 17 && action <= 21))) {
			return;
		}
		switch (action) {
			case 0: // 准备/取消 A
				toggleReadySide(actor, true);
				break;
			case 1: // 准备/取消 B
				toggleReadySide(actor, false);
				break;
			case 2: // 玩家加入/退出 红1
				toggleJoinSide(actor, true, true);
				break;
			case 3: // 玩家加入/退出 蓝1
				toggleJoinSide(actor, false, true);
				break;
			case 4: // 绑定附近女仆到 红1
				bindNearbyMaid(serverWorld, actor, true, true);
				break;
			case 5: // 绑定附近女仆到 蓝1
				bindNearbyMaid(serverWorld, actor, false, true);
				break;
			case 6: // 切换赛制（1/3/5 局）
				if (this.phase == PHASE_MATCH_OVER) {
					resetMatch();
				}
				if (this.phase == PHASE_WAITING) {
					this.bestOf = isVolley() ? (this.bestOf == 3 ? 5 : 3) : isBilliardsMode() ? (this.bestOf == 7 ? 1 : this.bestOf + 2)
							: this.bestOf == 1 ? 3 : (this.bestOf == 3 ? 5 : 1);
					this.ruleSettings.setDefaultBestOf(this.bestOf);
					this.customRuleOverrides = true;
					sync();
				}
				break;
			case 7: // 重置比赛
				if (!isMatchActiveOrIntermission()
						|| isParticipant(actor.getUuid()) || actor.hasPermissionLevel(2)) {
					resetMatch();
				}
				break;
			case 8: // 允许/禁用自动切手
				if (!isMatchActiveOrIntermission()) {
					this.ruleSettings.stepOption(MatchRuleRegistry.ALLOW_AUTO_HAND.id, 1);
					this.customRuleOverrides = true;
					sync();
				}
				break;
			case 9: // 允许/禁用自动倾角
				if (!isMatchActiveOrIntermission()) {
					this.ruleSettings.stepOption(MatchRuleRegistry.ALLOW_AUTO_TILT.id, 1);
					this.customRuleOverrides = true;
					sync();
				}
				break;
			case 10: // 允许/禁用自动 A/D 变线
				if (!isMatchActiveOrIntermission()) {
					this.ruleSettings.stepOption(MatchRuleRegistry.ALLOW_AUTO_SIDE.id, 1);
					this.customRuleOverrides = true;
					sync();
				}
				break;
			case 11: // 允许/禁用自动调力度
				if (!isMatchActiveOrIntermission()) {
					this.ruleSettings.stepOption(MatchRuleRegistry.ALLOW_AUTO_POWER.id, 1);
					this.customRuleOverrides = true;
					sync();
				}
				break;
			case 12: // 切换 单打 -> 双打 -> 无规则 模式
				if (this.phase == PHASE_MATCH_OVER) {
					resetMatch();
				}
				if (this.phase == PHASE_WAITING) {
					this.matchMode = ScoreboardMatchMode.nextMode(this.sportType, this.matchMode);
					this.doublesMode = (this.matchMode == MODE_DOUBLES);
					if (this.matchMode != MODE_DOUBLES) {
						this.participantA2 = null;
						this.nameA2 = "";
						this.a2IsMaid = false;
						this.participantB2 = null;
						this.nameB2 = "";
						this.b2IsMaid = false;
						this.doublesServerUuid = null;
						this.doublesReceiverUuid = null;
						this.doublesExpectedHitterUuid = null;
						this.badmintonRightA = null;
						this.badmintonLeftA = null;
						this.badmintonRightB = null;
						this.badmintonLeftB = null;
					}
					this.readyA = false;
					this.readyB = false;
					sync();
				}
				break;
			case 13: // 玩家加入/退出 红2
				toggleJoinSide(actor, true, false);
				break;
			case 14: // 玩家加入/退出 蓝2
				toggleJoinSide(actor, false, false);
				break;
			case 15: // 绑定附近女仆到 红2
				bindNearbyMaid(serverWorld, actor, true, false);
				break;
			case 16: // 绑定附近女仆到 蓝2
				bindNearbyMaid(serverWorld, actor, false, false);
				break;
			case 17:
				if (isVolley() && this.phase == PHASE_WAITING) {
					targetPoints = volleyRule.nextTarget(targetPoints);
					ruleSettings.setDefaultTargetPoints(targetPoints);
					customRuleOverrides = true;
					sync();
					break;
				}
				// 无规则模式切换目标分 11 -> 21 -> 50
				if (this.phase == PHASE_MATCH_OVER) {
					resetMatch();
				}
				if (this.phase == PHASE_WAITING && this.matchMode == MODE_NO_RULES) {
					this.targetPoints = this.targetPoints == 11 ? 21 : (this.targetPoints == 21 ? 50 : 11);
					this.customRuleOverrides = true;
					sync();
				}
				break;
			case 18: // 无规则：按半场一键绑定红队
				batchBindHalfCourt(serverWorld, actor, true);
				break;
			case 19: // 无规则：按半场一键绑定蓝队
				batchBindHalfCourt(serverWorld, actor, false);
				break;
			case 20: // 无规则：清空双方动态名单
				if (!isMatchActiveOrIntermission() && this.matchMode == MODE_NO_RULES) {
					clearNoRulesRosters();
					sync();
				}
				break;
			case 21: // 规则开关：启用/关闭比赛体力机制
				if (!isMatchActiveOrIntermission()) {
					this.ruleSettings.stepOption(MatchRuleRegistry.STAMINA_ENABLED.id, 1);
					this.customRuleOverrides = true;
					sync();
				}
				break;
			case 22: // 切换比赛项目
				if (this.phase == PHASE_WAITING || this.phase == PHASE_MATCH_OVER) {
					configureForSport(ScoreboardMatchMode.nextSport(this.sportType));
				}
				break;
			case 23: // 跳过当前换边间歇倒计时，立即继续比赛
				if (!isMatchActiveOrIntermission()
						|| isParticipant(actor.getUuid()) || actor.hasPermissionLevel(2)) {
					skipIntermission(serverWorld);
				}
				break;
			case 24:
			case 25:
			case 26:
				if (isBilliardsMode() && this.phase == PHASE_WAITING) {
					if (action == 24) {
						this.billiardsRule = this.billiardsRule.next();
					} else if (action == 25) {
						this.billiardsWinnerBreaks = !this.billiardsWinnerBreaks;
					}
					if (action != 25) {
						bindNearestBilliardsVenue();
					}
					this.readyA = false;
					this.readyB = false;
					sync();
				}
				break;
			default:
				break;
		}
	}

	private static boolean isLiveAdjustableIntermissionRule(MatchRuleOption opt) {
		return opt == MatchRuleRegistry.GAME_BREAK_SWITCH_SECONDS
				|| opt == MatchRuleRegistry.MID_GAME_SWITCH_SECONDS
				|| opt == MatchRuleRegistry.MATCH_START_PREP_SECONDS;
	}

	/**
	 * 通用声明式比赛规则项设置入口（由记分牌面板步进、指令或配置同步统一调用，单场实时生效）。
	 */
	public boolean applyRuleOptionInt(String ruleId, int rawValue) {
		if (RULE_SOCCER_DURATION.equals(ruleId)) {
			return setSoccerDurationSeconds(rawValue);
		}
		if (isBilliardsMode() && !MatchRuleRegistry.GAME_BREAK_SWITCH_SECONDS.id.equals(ruleId)) {
			return false;
		}
		MatchRuleOption opt = MatchRuleRegistry.byId(ruleId);
		if (isVolley() && (opt == MatchRuleRegistry.DEFAULT_TARGET_POINTS || opt == MatchRuleRegistry.DEFAULT_BEST_OF)) return false;
		if (opt == null) {
			return false;
		}
		if (isMatchActiveOrIntermission() && !isLiveAdjustableIntermissionRule(opt)) {
			return false;
		}
		int prevInt = opt.getInt(this.ruleSettings);
		if (!this.ruleSettings.applyOptionInt(ruleId, rawValue)) {
			return false;
		}
		this.customRuleOverrides = true;
		syncDerivedRuleFields(opt);
		onRuleOptionChangedLive(opt, prevInt);
		sync();
		return true;
	}

	public boolean stepRuleOption(String ruleId, int direction) {
		if (isBilliardsMode() && !MatchRuleRegistry.GAME_BREAK_SWITCH_SECONDS.id.equals(ruleId)) {
			return false;
		}
		MatchRuleOption opt = MatchRuleRegistry.byId(ruleId);
		if (isVolley() && (opt == MatchRuleRegistry.DEFAULT_TARGET_POINTS || opt == MatchRuleRegistry.DEFAULT_BEST_OF)) return false;
		if (opt == null) {
			return false;
		}
		if (isMatchActiveOrIntermission() && !isLiveAdjustableIntermissionRule(opt)) {
			return false;
		}
		int prevInt = opt.getInt(this.ruleSettings);
		this.ruleSettings.stepOption(ruleId, direction);
		this.customRuleOverrides = true;
		syncDerivedRuleFields(opt);
		onRuleOptionChangedLive(opt, prevInt);
		sync();
		return true;
	}

	private void syncDerivedRuleFields(MatchRuleOption opt) {
		if (opt == MatchRuleRegistry.DEFAULT_BEST_OF) {
			this.bestOf = this.ruleSettings.getDefaultBestOf();
		} else if (opt == MatchRuleRegistry.DEFAULT_TARGET_POINTS && this.matchMode != MODE_NO_RULES) {
			this.targetPoints = this.ruleSettings.getDefaultTargetPoints();
		}
	}

	private void onRuleOptionChangedLive(MatchRuleOption opt, int prevSec) {
		if (this.phase != PHASE_INTERMISSION || !(this.world instanceof ServerWorld)) {
			return;
		}
		boolean matchesActive = ((this.intermissionReason == MatchIntermissionReason.BETWEEN_GAMES_SIDE_SWITCH
				|| this.intermissionReason == MatchIntermissionReason.BETWEEN_BILLIARDS_RACKS)
				&& opt == MatchRuleRegistry.GAME_BREAK_SWITCH_SECONDS)
				|| (this.intermissionReason == MatchIntermissionReason.MID_GAME_SIDE_SWITCH
				&& opt == MatchRuleRegistry.MID_GAME_SWITCH_SECONDS)
				|| (this.intermissionReason == MatchIntermissionReason.MATCH_START_PREP
				&& opt == MatchRuleRegistry.MATCH_START_PREP_SECONDS);
		if (!matchesActive) {
			return;
		}
		int newSec = opt.getInt(this.ruleSettings);
		if (newSec <= 0) {
			finishIntermission((ServerWorld) this.world);
		} else {
			int deltaTicks = (newSec - prevSec) * 20;
			int updated = Math.max(1, Math.min(newSec * 20, this.intermissionTicksRemaining + deltaTicks));
			this.intermissionTicksRemaining = updated;
			this.lastBroadcastWholeSecond = (updated + 19) / 20;
		}
	}

	public void tickIntermissionServer(ServerWorld serverWorld) {
		if (this.phase != PHASE_INTERMISSION || serverWorld == null) {
			return;
		}
		this.intermissionTicksRemaining--;
		if (this.intermissionTicksRemaining <= 0) {
			finishIntermission(serverWorld);
			return;
		}
		int wholeSec = (this.intermissionTicksRemaining + 19) / 20;
		if (wholeSec != this.lastBroadcastWholeSecond) {
			this.lastBroadcastWholeSecond = wholeSec;
			if (wholeSec >= 1 && wholeSec <= 3) {
				playTableSound(SoundEvents.BLOCK_NOTE_BLOCK_HAT.value(), 1.15F + 0.14F * (4 - wholeSec));
			}
			sync();
		}
	}

	public void skipIntermission(ServerWorld serverWorld) {
		if (this.phase == PHASE_INTERMISSION && serverWorld != null) {
			finishIntermission(serverWorld);
		}
	}

	private void enterIntermission(ServerWorld serverWorld, MatchIntermissionReason reason, int seconds) {
		if (!isBilliardsMode()) {
			clearVenueLiveProjectiles(serverWorld);
		}
		if (seconds <= 0) {
			return;
		}
		this.phase = PHASE_INTERMISSION;
		this.intermissionReason = reason;
		this.intermissionTicksRemaining = seconds * 20;
		this.lastBroadcastWholeSecond = seconds;
		this.statusNotice = "message.ballsports.scoreboard.intermission_started";
		String msgKey;
		if (reason == MatchIntermissionReason.BETWEEN_GAMES_SIDE_SWITCH) {
			msgKey = "message.ballsports.scoreboard.intermission_game_break";
		} else if (reason == MatchIntermissionReason.MID_GAME_SIDE_SWITCH) {
			msgKey = "message.ballsports.scoreboard.intermission_mid_game";
		} else {
			msgKey = "message.ballsports.scoreboard.intermission_start_prep";
		}
		broadcastNearby(Text.translatable(msgKey, seconds).formatted(Formatting.AQUA));
		playTableSound(SoundEvents.BLOCK_NOTE_BLOCK_BELL.value(), 1.05F);
	}

	private void finishIntermission(ServerWorld serverWorld) {
		if (isBilliardsMode()) {
			if (this.billiardsTablePos != null && !serverWorld.isChunkLoaded(this.billiardsTablePos)) {
				this.intermissionTicksRemaining = 20;
				return;
			}
			if (!startBilliardsRack(this.matchSession, this.gameInitialServer)) {
				resetMatch();
				return;
			}
		} else {
			clearVenueLiveProjectiles(serverWorld);
		}
		this.phase = PHASE_PLAYING;
		this.intermissionReason = MatchIntermissionReason.NONE;
		this.intermissionTicksRemaining = 0;
		this.lastBroadcastWholeSecond = -1;
		this.statusNotice = "message.ballsports.scoreboard.intermission_resumed";
		broadcastNearby(Text.translatable("message.ballsports.scoreboard.intermission_resumed").formatted(Formatting.GREEN));
		playTableSound(SoundEvents.BLOCK_NOTE_BLOCK_CHIME.value(), 1.25F);
		syncMatchBallOwnership(serverWorld);
		sync();
	}

	private void clearVenueLiveProjectiles(ServerWorld serverWorld) {
		if (isVolley()) return;
		VenueBounds venue = findVenueBounds(serverWorld);
		Vec3d center = venue != null ? venue.center : Vec3d.ofCenter(this.pos);
		double rx = venue != null ? venue.halfAlong + 28.0 : 28.0;
		double rz = venue != null ? venue.halfAcross + 24.0 : 24.0;
		Box clearBox = Box.of(center, rx * 2.0, 96.0, rz * 2.0);
		List<ShuttlecockEntity> shuttles = LoadedArea.entities(serverWorld, ShuttlecockEntity.class, clearBox, s -> true);
		for (int i = 0; i < shuttles.size(); i++) {
			shuttles.get(i).discardFromMatchCleanup();
		}
		List<PingPongBallEntity> balls = LoadedArea.entities(serverWorld, PingPongBallEntity.class, clearBox, b -> true);
		for (int i = 0; i < balls.size(); i++) {
			balls.get(i).discardFromMatchCleanup();
		}
		List<ItemEntity> drops = LoadedArea.entities(serverWorld, ItemEntity.class, clearBox, d -> MatchBallHelper.isMatchBall(d.getStack()));
		for (int i = 0; i < drops.size(); i++) {
			MatchBallHelper.discardIfMatchBallItemEntity(drops.get(i));
		}
		List<ServerPlayerEntity> players = LoadedArea.entities(serverWorld, ServerPlayerEntity.class, clearBox, p -> !p.isSpectator());
		for (int i = 0; i < players.size(); i++) {
			io.github.hiroaaaa.ballsports.core.server.PaddlePoseTracker.get(players.get(i)).pendingBadmintonServeTicks = 0;
		}
	}

	private void clearNoRulesRosters() {
		if (this.world instanceof ServerWorld) {
			ScoreboardMatchRegistry.clearVictoryCelebrationForBoard((ServerWorld) this.world, this);
			reclaimAllMatchBalls((ServerWorld) this.world, false);
		}
		this.noRulesTeamA.clear();
		this.noRulesTeamB.clear();
		this.noRulesPlayersA.clear();
		this.noRulesPlayersB.clear();
		this.noRulesPreviewA.clear();
		this.noRulesPreviewB.clear();
		this.noRulesCountA = 0;
		this.noRulesCountB = 0;
		this.noRulesServeCursorA = 0;
		this.noRulesServeCursorB = 0;
		this.noRulesLockedServerUuid = null;
		this.readyA = false;
		this.readyB = false;
		rebuildNoRulesIndices();
	}

	private void pruneDeadNoRulesMembers(ServerWorld world) {
		if (world == null) {
			return;
		}
		pruneSideList(world, this.noRulesTeamA, this.noRulesPlayersA, this.noRulesPreviewA);
		pruneSideList(world, this.noRulesTeamB, this.noRulesPlayersB, this.noRulesPreviewB);
		rebuildNoRulesIndices();
	}

	private static void pruneSideList(ServerWorld world, List<UUID> team, List<UUID> players, List<String> preview) {
		team.removeIf(uid -> {
			net.minecraft.entity.Entity e = world.getEntity(uid);
			return !(e instanceof LivingEntity) || !e.isAlive();
		});
		players.removeIf(uid -> !team.contains(uid));
		if (preview.isEmpty() && !team.isEmpty()) {
			for (int i = 0; i < team.size() && preview.size() < 4; i++) {
				net.minecraft.entity.Entity e = world.getEntity(team.get(i));
				if (e != null) {
					preview.add(e.getDisplayName().getString());
				}
			}
		}
	}

	private void addToNoRulesTeam(UUID uid, String name, boolean isPlayer, boolean isA) {
		if (uid == null) {
			return;
		}
		clearSlotIfMatch(uid);
		List<UUID> team = isA ? this.noRulesTeamA : this.noRulesTeamB;
		List<UUID> players = isA ? this.noRulesPlayersA : this.noRulesPlayersB;
		List<String> preview = isA ? this.noRulesPreviewA : this.noRulesPreviewB;
		team.add(uid);
		if (isPlayer && !players.contains(uid)) {
			players.add(uid);
		}
		if (preview.size() < 4 && name != null && !name.isEmpty()) {
			preview.add(name);
		}
		rebuildNoRulesIndices();
	}

	private void clearSlotIfMatch(UUID uid) {
		if (uid == null) {
			return;
		}
		if (this.world instanceof ServerWorld) {
			reclaimParticipantUidMatchBalls((ServerWorld) this.world, uid, 0);
		}
		if (this.noRulesSetA.contains(uid) || this.noRulesSetB.contains(uid)) {
			this.noRulesTeamA.remove(uid);
			this.noRulesTeamB.remove(uid);
			this.noRulesPlayersA.remove(uid);
			this.noRulesPlayersB.remove(uid);
			rebuildNoRulesIndices();
		}
		if (uid.equals(this.participantA)) {
			this.participantA = null;
			this.nameA = "";
			this.aIsMaid = false;
			this.readyA = false;
		}
		if (uid.equals(this.participantA2)) {
			this.participantA2 = null;
			this.nameA2 = "";
			this.a2IsMaid = false;
			this.readyA = false;
		}
		if (uid.equals(this.participantB)) {
			this.participantB = null;
			this.nameB = "";
			this.bIsMaid = false;
			this.readyB = false;
		}
		if (uid.equals(this.participantB2)) {
			this.participantB2 = null;
			this.nameB2 = "";
			this.b2IsMaid = false;
			this.readyB = false;
		}
	}

	private void toggleJoinSide(ServerPlayerEntity player, boolean isA, boolean slotOne) {
		if (isMatchActiveOrIntermission()) {
			return;
		}
		UUID uid = player.getUuid();
		if (this.isNoRulesMode()) {
			boolean alreadyInSide = isA ? this.noRulesSetA.contains(uid) : this.noRulesSetB.contains(uid);
			if (alreadyInSide) {
				clearSlotIfMatch(uid);
			} else {
				addToNoRulesTeam(uid, player.getName().getString(), true, isA);
			}
			this.readyA = false;
			this.readyB = false;
			sync();
			return;
		}
		UUID current = isA ? (slotOne ? this.participantA : this.participantA2) : (slotOne ? this.participantB : this.participantB2);
		if (uid.equals(current)) {
			clearSlotIfMatch(uid);
		} else {
			clearSlotIfMatch(uid);
			String pname = player.getName().getString();
			if (isA) {
				if (slotOne) {
					this.participantA = uid;
					this.nameA = pname;
					this.aIsMaid = false;
				} else {
					this.participantA2 = uid;
					this.nameA2 = pname;
					this.a2IsMaid = false;
				}
				this.readyA = false;
			} else {
				if (slotOne) {
					this.participantB = uid;
					this.nameB = pname;
					this.bIsMaid = false;
				} else {
					this.participantB2 = uid;
					this.nameB2 = pname;
					this.b2IsMaid = false;
				}
				this.readyB = false;
			}
		}
		sync();
	}

	private void toggleReadySide(ServerPlayerEntity actor, boolean isA) {
		if (this.phase == PHASE_MATCH_OVER) {
			resetMatch();
		}
		if (this.phase != PHASE_WAITING) {
			return;
		}
		if (this.isNoRulesMode()) {
			if (this.world instanceof ServerWorld) {
				pruneDeadNoRulesMembers((ServerWorld) this.world);
			}
			List<UUID> team = isA ? this.noRulesTeamA : this.noRulesTeamB;
			if (team.isEmpty()) {
				toggleJoinSide(actor, isA, true);
			}
			if (!team.isEmpty()) {
				if (isA) {
					this.readyA = !this.readyA;
				} else {
					this.readyB = !this.readyB;
				}
			}
			tryStartMatch();
			sync();
			return;
		}
		if (isA) {
			if (this.participantA == null && !actor.getUuid().equals(this.participantA2)) {
				toggleJoinSide(actor, true, true);
			} else if (this.doublesMode && this.participantA2 == null
					&& !actor.getUuid().equals(this.participantA)) {
				toggleJoinSide(actor, true, false);
			}
			if (this.doublesMode && (this.participantA == null || this.participantA2 == null)) {
				actor.sendMessage(Text.translatable("message.ballsports.scoreboard.need_two_players").formatted(Formatting.YELLOW), true);
				return;
			}
			if (actor.getUuid().equals(this.participantA) || actor.getUuid().equals(this.participantA2)
					|| this.aIsMaid || this.a2IsMaid) {
				this.readyA = !this.readyA;
			}
		} else {
			if (this.participantB == null && !actor.getUuid().equals(this.participantB2)) {
				toggleJoinSide(actor, false, true);
			} else if (this.doublesMode && this.participantB2 == null
					&& !actor.getUuid().equals(this.participantB)) {
				toggleJoinSide(actor, false, false);
			}
			if (this.doublesMode && (this.participantB == null || this.participantB2 == null)) {
				actor.sendMessage(Text.translatable("message.ballsports.scoreboard.need_two_players").formatted(Formatting.YELLOW), true);
				return;
			}
			if (actor.getUuid().equals(this.participantB) || actor.getUuid().equals(this.participantB2)
					|| this.bIsMaid || this.b2IsMaid) {
				this.readyB = !this.readyB;
			}
		}
		tryStartMatch();
		sync();
	}

	private static final class VenueBounds {
		final Vec3d center;
		final boolean alongX;
		final double halfAlong;
		final double halfAcross;
		final boolean isGiant;

		VenueBounds(Vec3d center, boolean alongX, double halfAlong, double halfAcross, boolean isGiant) {
			this.center = center;
			this.alongX = alongX;
			this.halfAlong = halfAlong;
			this.halfAcross = halfAcross;
			this.isGiant = isGiant;
		}
	}

	private VenueBounds findVenueBounds(ServerWorld world) {
		if (isVolley()) {
			VolleyCourt c = volley.court(world);
			return c == null ? null : new VenueBounds(c.center, c.x, c.rule.length * .5, c.rule.width * .5, false);
		}
		Vec3d boardPos = Vec3d.ofCenter(this.pos);
		if (isBilliardsMode()) {
			return loadedBilliardsVenue() == null ? null
					: new VenueBounds(Vec3d.ofCenter(this.billiardsTablePos), true, 3.5, 2.5, false);
		}
		if (this.phase != PHASE_WAITING) {
			if (this.isBadmintonMode()) {
				BadmintonCourtGeometry.CourtSpec court = BadmintonCourtGeometry.findCourtSpec(world, boardPos);
				return court != null
						? new VenueBounds(court.center, court.alongX, court.halfAlong, court.halfAcrossDoubles, false)
						: null;
			}
			TableGeometry.TableSpec table = TableGeometry.findTableSpec(world, boardPos);
			return table != null
					? new VenueBounds(table.center, table.alongX, table.halfAlong, table.halfAcross, table.isGiant)
					: null;
		}
		BadmintonCourtGeometry.CourtSpec court = BadmintonCourtGeometry.findCourtSpec(world, boardPos);
		TableGeometry.TableSpec table = TableGeometry.findTableSpec(world, boardPos);
		if (this.isBadmintonMode()) {
			if (court != null) {
				return new VenueBounds(court.center, court.alongX, court.halfAlong, court.halfAcrossDoubles, false);
			}
		} else if (court != null && table == null && this.phase == PHASE_WAITING) {
			return new VenueBounds(court.center, court.alongX, court.halfAlong, court.halfAcrossDoubles, false);
		} else if (court != null && table != null && this.phase == PHASE_WAITING
				&& court.center.squaredDistanceTo(boardPos) < table.center.squaredDistanceTo(boardPos)) {
			return new VenueBounds(court.center, court.alongX, court.halfAlong, court.halfAcrossDoubles, false);
		}
		if (table != null) {
			return new VenueBounds(table.center, table.alongX, table.halfAlong, table.halfAcross, table.isGiant);
		}
		if (court != null) {
			return new VenueBounds(court.center, court.alongX, court.halfAlong, court.halfAcrossDoubles, false);
		}
		return null;
	}

	private void bindNearbyMaid(ServerWorld world, ServerPlayerEntity actor, boolean isA, boolean slotOne) {
		if (isMatchActiveOrIntermission()) {
			return;
		}
		if (this.phase == PHASE_MATCH_OVER) {
			resetMatch();
		}
		VenueBounds venue = findVenueBounds(world);
		double rx = venue != null ? (venue.halfAlong + 18.0) * 2.0 : 36.0;
		double rz = venue != null ? (venue.halfAcross + 16.0) * 2.0 : 36.0;
		Box search = Box.of(venue != null ? venue.center : Vec3d.ofCenter(this.pos), rx, 12.0, rz);
		UUID targetCur = isA ? (slotOne ? this.participantA : this.participantA2) : (slotOne ? this.participantB : this.participantB2);
		List<MobEntity> candidates = LoadedArea.entities(world, MobEntity.class, search,
				e -> e.isAlive()
						&& (isBilliardsMode()
						? isBilliardsMaid(world, e)
						: (isVolley()
						? VolleySession.isMaid(e)
						: (isMobHoldingPaddle(e) && (!ScoreboardMatchRegistry.isMaidEntity(e)
						|| (isBadmintonMode()
						? ScoreboardMatchRegistry.isMaidInBadmintonTask(e)
						: ScoreboardMatchRegistry.isMaidInPingPongTask(e))))))
						&& (!isParticipant(e.getUuid()) || e.getUuid().equals(targetCur)));
		if (candidates.isEmpty()) {
			boolean hasWrongTaskMaid = !LoadedArea.entities(world, MobEntity.class, search,
					e -> e.isAlive() && ScoreboardMatchRegistry.isMaidEntity(e)
							&& !(isBadmintonMode()
							? ScoreboardMatchRegistry.isMaidInBadmintonTask(e)
							: ScoreboardMatchRegistry.isMaidInPingPongTask(e))).isEmpty();
			actor.sendMessage(Text.translatable(hasWrongTaskMaid
					? "message.ballsports.maid.wrong_task_hint"
					: "message.ballsports.scoreboard.no_maid").formatted(Formatting.YELLOW), true);
			return;
		}
		MobEntity best = candidates.get(0);
		double bestDist = best.squaredDistanceTo(Vec3d.ofCenter(this.pos));
		for (MobEntity m : candidates) {
			if (m.getUuid().equals(targetCur)) {
				continue;
			}
			double d = m.squaredDistanceTo(Vec3d.ofCenter(this.pos));
			if (best.getUuid().equals(targetCur) || d < bestDist) {
				bestDist = d;
				best = m;
			}
		}
		UUID uid = best.getUuid();
		String mname = best.getDisplayName().getString();
		clearSlotIfMatch(uid);
		if (isA) {
			if (slotOne) {
				this.participantA = uid;
				this.nameA = mname;
				this.aIsMaid = true;
			} else {
				this.participantA2 = uid;
				this.nameA2 = mname;
				this.a2IsMaid = true;
			}
			this.readyA = false;
		} else {
			if (slotOne) {
				this.participantB = uid;
				this.nameB = mname;
				this.bIsMaid = true;
			} else {
				this.participantB2 = uid;
				this.nameB2 = mname;
				this.b2IsMaid = true;
			}
			this.readyB = false;
		}
		actor.sendMessage(Text.translatable("message.ballsports.scoreboard.bound_maid", mname).formatted(Formatting.GREEN), true);
		boolean wrongTask = !isBilliardsMode() && (this.isBadmintonMode()
				? !ScoreboardMatchRegistry.isMaidInBadmintonTask(best)
				: !ScoreboardMatchRegistry.isMaidInPingPongTask(best));
		if (wrongTask) {
			actor.sendMessage(Text.translatable("message.ballsports.scoreboard.maid_wrong_task", mname).formatted(Formatting.GOLD), false);
		}
		sync();
	}

	private static boolean isBilliardsMaid(ServerWorld world, MobEntity maid) {
		return !ScoreboardMatchRegistry.getBilliardsMaidName(world, maid.getUuid()).isEmpty()
				&& (maid.getMainHandStack().isOf(ModItems.BILLIARDS_CUE)
				|| maid.getOffHandStack().isOf(ModItems.BILLIARDS_CUE)
				|| maid.getMainHandStack().isOf(ModItems.BILLIARDS_REST_CUE)
				|| maid.getOffHandStack().isOf(ModItems.BILLIARDS_REST_CUE));
	}

	/** 按半场一键批量绑定：扫描当前球台/羽毛球场对应半区外延内所有持拍玩家与女仆，无上限全部绑定。 */
	public int batchBindHalfCourt(ServerWorld world, ServerPlayerEntity actor, boolean isA) {
		if (world == null || isMatchActiveOrIntermission() || isBilliardsMode()) {
			return 0;
		}
		if (this.phase == PHASE_MATCH_OVER) {
			resetMatch();
		}
		if (this.matchMode != MODE_NO_RULES) {
			this.matchMode = MODE_NO_RULES;
			this.doublesMode = false;
		}
		pruneDeadNoRulesMembers(world);
		VenueBounds venue = findVenueBounds(world);
		Vec3d center = venue != null ? venue.center : Vec3d.ofCenter(this.pos);
		boolean alongX = venue == null || venue.alongX;
		Vec3d uAxis = alongX ? new Vec3d(1.0, 0.0, 0.0) : new Vec3d(0.0, 0.0, 1.0);
		double halfAlong = venue != null ? venue.halfAlong : 2.5;
		double halfAcross = venue != null ? venue.halfAcross : 1.5;
		double sideSign = isA ? this.sideSignA : -this.sideSignA;
		if (sideSign == 0) {
			sideSign = isA ? -1 : 1;
		}

		Box search = Box.of(center, (halfAlong + 34.0) * 2.0, 12.0, (halfAcross + 26.0) * 2.0);
		List<LivingEntity> all = LoadedArea.entities(world, LivingEntity.class, search,
				e -> e.isAlive() && !e.isSpectator() && isEntityHoldingAnyPaddle(e));
		int added = 0;
		boolean skippedWrongTaskMaid = false;
		for (int i = 0; i < all.size(); i++) {
			LivingEntity e = all.get(i);
			double relU = e.getPos().subtract(center).dotProduct(uAxis);
			if (relU * sideSign > 0.20) {
				boolean isPlayer = e instanceof PlayerEntity;
				if (!isPlayer && e instanceof MobEntity && ScoreboardMatchRegistry.isMaidEntity(e)) {
					MobEntity mob = (MobEntity) e;
					boolean rightTask = isBadmintonMode()
							? ScoreboardMatchRegistry.isMaidInBadmintonTask(mob)
							: ScoreboardMatchRegistry.isMaidInPingPongTask(mob);
					if (!rightTask) {
						skippedWrongTaskMaid = true;
						continue;
					}
				}
				addToNoRulesTeam(e.getUuid(), e.getDisplayName().getString(), isPlayer, isA);
				added++;
			}
		}
		if (isA) {
			this.readyA = false;
		} else {
			this.readyB = false;
		}
		if (actor != null) {
			if (added == 0 && skippedWrongTaskMaid) {
				actor.sendMessage(Text.translatable("message.ballsports.maid.wrong_task_hint")
						.formatted(Formatting.YELLOW), true);
			} else {
				actor.sendMessage(Text.translatable(
						isA ? "message.ballsports.scoreboard.batch_bound_red" : "message.ballsports.scoreboard.batch_bound_blue",
						added).formatted(added > 0 ? Formatting.GREEN : Formatting.YELLOW), true);
			}
		}
		sync();
		return added;
	}

	/** 供指令绑定 1v1 单打选手并直接开赛（严格启用单打内线判界）。 */
	public void setSinglesPairAndStart(ServerWorld world, LivingEntity pA, LivingEntity pB,
									   int sideSignForA, boolean startImmediately) {
		resetMatch();
		this.matchMode = MODE_SINGLES;
		this.doublesMode = false;
		clearNoRulesRosters();
		if (sideSignForA != 0) {
			this.sideSignA = sideSignForA;
		}
		if (pA != null && pA.isAlive()) {
			this.participantA = pA.getUuid();
			this.nameA = pA.getDisplayName().getString();
			this.aIsMaid = !(pA instanceof PlayerEntity);
		}
		if (pB != null && pB.isAlive()) {
			this.participantB = pB.getUuid();
			this.nameB = pB.getDisplayName().getString();
			this.bIsMaid = !(pB instanceof PlayerEntity);
		}
		if (startImmediately && this.participantA != null && this.participantB != null) {
			this.readyA = true;
			this.readyB = true;
			tryStartMatch();
		}
		sync();
	}

	/** 供导演指令批量写入无规则 50v50 名单并直接准备开赛。 */
	public void setNoRulesRostersAndStart(ServerWorld world, List<LivingEntity> teamA, List<LivingEntity> teamB,
										   int sideSignForA, boolean startImmediately) {
		if (isBilliardsMode()) {
			return;
		}
		resetMatch();
		this.matchMode = MODE_NO_RULES;
		this.doublesMode = false;
		clearNoRulesRosters();
		if (sideSignForA != 0) {
			this.sideSignA = sideSignForA;
		}
		for (int i = 0; i < teamA.size(); i++) {
			LivingEntity e = teamA.get(i);
			if (e != null && e.isAlive()) {
				addToNoRulesTeam(e.getUuid(), e.getDisplayName().getString(), e instanceof PlayerEntity, true);
			}
		}
		for (int i = 0; i < teamB.size(); i++) {
			LivingEntity e = teamB.get(i);
			if (e != null && e.isAlive()) {
				addToNoRulesTeam(e.getUuid(), e.getDisplayName().getString(), e instanceof PlayerEntity, false);
			}
		}
		if (startImmediately && !this.noRulesTeamA.isEmpty() && !this.noRulesTeamB.isEmpty()) {
			this.readyA = true;
			this.readyB = true;
			tryStartMatch();
		}
		sync();
	}

	public void switchToNoRulesMode(int preferredTargetPoints) {
		if (isBilliardsMode()) {
			return;
		}
		this.matchMode = MODE_NO_RULES;
		this.doublesMode = false;
		if (preferredTargetPoints == 11 || preferredTargetPoints == 21 || preferredTargetPoints == 50) {
			this.targetPoints = preferredTargetPoints;
		}
		sync();
	}

	private static boolean isEntityHoldingAnyPaddle(LivingEntity entity) {
		return isPaddleStack(entity.getMainHandStack()) || isPaddleStack(entity.getOffHandStack());
	}

	private static boolean isMobHoldingPaddle(MobEntity entity) {
		return isPaddleStack(entity.getMainHandStack()) || isPaddleStack(entity.getOffHandStack());
	}

	private static boolean isPaddleStack(net.minecraft.item.ItemStack stack) {
		return !stack.isEmpty() && (PingPongPaddleItem.isPingPongPaddle(stack)
				|| BadmintonRacketItem.isAnyRacket(stack));
	}

	private void tryStartMatch() {
		if (this.isNoRulesMode()) {
			if (this.noRulesTeamA.isEmpty() || this.noRulesTeamB.isEmpty()) {
				return;
			}
		} else {
			if (this.participantA == null || this.participantB == null || this.participantA.equals(this.participantB)) {
				return;
			}
			if (this.isDoublesMode() && (this.participantA2 == null || this.participantB2 == null)) {
				return;
			}
		}
		if (!this.readyA || !this.readyB) {
			return;
		}
		if (isVolley() && world instanceof ServerWorld && !volley.canStart((ServerWorld)world)) {
			broadcastNearby(Text.translatable("volley.no_court"));
			return;
		}
		if (isBilliardsMode()) {
			tryStartBilliardsSeries();
			return;
		}
		if (this.world instanceof ServerWorld) {
			reclaimAllMatchBalls((ServerWorld) this.world, false);
		}
		this.matchSession = UUID.randomUUID();
		this.matchBallSyncCooldown = 0;
		this.phase = PHASE_PLAYING;
		this.intermissionReason = MatchIntermissionReason.NONE;
		this.intermissionTicksRemaining = 0;
		this.lastBroadcastWholeSecond = -1;
		this.scoreA = 0;
		this.scoreB = 0;
		this.gamesA = 0;
		this.gamesB = 0;
		this.matchInitialServer = 0;
		this.gameInitialServer = 0;
		this.lastPointWinnerIndex = -1;
		this.switchedAtFive = false;
		this.lastPointWinnerIndex = -1;
		this.winnerUuid = null;
		this.winnerName = "";
		this.lastScoredBallUuid = null;
		this.doublesServerUuid = isVolley() && doublesMode
				? volley.open((ServerWorld)world,true) : this.participantA;
		this.doublesReceiverUuid = this.participantB;
		this.doublesExpectedHitterUuid = this.participantA;
		initBadmintonDoublesCourts();
		this.rallyHits = 0;
		this.maxRallyHits = 0;
		this.lastShotSpeedBps = 0.0F;
		this.maxShotSpeedBps = 0.0F;
		this.smashScoresA = 0;
		this.smashScoresB = 0;
		calibrateInitialSideSign();
		if (this.isNoRulesMode() && this.world instanceof ServerWorld) {
			this.noRulesServeCursorA = 0;
			this.noRulesServeCursorB = 0;
			lockNoRulesServer((ServerWorld) this.world, true);
		}
		clearParticipantsSmash();
		if (this.world instanceof ServerWorld) {
			ScoreboardMatchRegistry.restoreParticipantsStaminaFull((ServerWorld) this.world, this);
		}
		this.statusNotice = "message.ballsports.scoreboard.started";
		broadcastNearby(Text.translatable("message.ballsports.scoreboard.started",
				getTeamLabelA(), getTeamLabelB(), this.bestOf).formatted(Formatting.GOLD));
		playTableSound(SoundEvents.BLOCK_NOTE_BLOCK_CHIME.value(), 1.2F);
		if (this.world instanceof ServerWorld) {
			int prepSec = getMatchStartPrepSeconds();
			if (prepSec > 0) {
				enterIntermission((ServerWorld) this.world, MatchIntermissionReason.MATCH_START_PREP, prepSec);
			}
			syncMatchBallOwnership((ServerWorld) this.world);
		}
	}

	private void tryStartBilliardsSeries() {
		if (!(this.world instanceof ServerWorld) || !BilliardsSeries.acceptsMode(this.matchMode)) {
			return;
		}
		ServerWorld serverWorld = (ServerWorld) this.world;
		boolean[] maids = {this.aIsMaid, this.bIsMaid, this.a2IsMaid, this.b2IsMaid};
		UUID[] seats = {this.participantA, this.participantB, this.participantA2, this.participantB2};
		for (int i = 0; i < (this.doublesMode ? 4 : 2); i++) {
			LivingEntity entity = resolveLiving(serverWorld, seats[i]);
			boolean ready = entity != null && entity.isAlive() && (maids[i]
					? entity instanceof MobEntity && isBilliardsMaid(serverWorld, (MobEntity) entity)
							&& ScoreboardMatchRegistry.isMaidInPingPongTask((MobEntity) entity)
					: entity instanceof ServerPlayerEntity && !entity.isSpectator());
			if (!ready) {
				this.readyA = false;
				this.readyB = false;
				this.statusNotice = "message.ballsports.scoreboard.billiards_roster_unavailable";
				broadcastNearby(Text.translatable(this.statusNotice).formatted(Formatting.YELLOW));
				return;
			}
		}
		if (loadedBilliardsVenue() == null) {
			bindNearestBilliardsVenue();
		}
		UUID session = UUID.randomUUID();
		int breaker = BilliardsSeries.firstBreakingSeat(maids, this.doublesMode);
		if (!startBilliardsRack(session, breaker)) {
			this.readyA = false;
			this.readyB = false;
			this.statusNotice = "message.ballsports.scoreboard.billiards_unavailable";
			broadcastNearby(Text.translatable(this.statusNotice).formatted(Formatting.YELLOW));
			return;
		}
		this.matchSession = session;
		this.phase = PHASE_PLAYING;
		this.gamesA = 0;
		this.gamesB = 0;
		this.scoreA = 0;
		this.scoreB = 0;
		this.winnerUuid = null;
		this.winnerName = "";
		this.sideSignA = -1;
		this.matchInitialServer = breaker % 2;
		this.gameInitialServer = breaker % 2;
		this.statusNotice = "message.ballsports.scoreboard.started";
		broadcastNearby(Text.translatable(this.statusNotice, getTeamLabelA(), getTeamLabelB(), this.bestOf)
				.formatted(Formatting.GOLD));
		playTableSound(SoundEvents.BLOCK_NOTE_BLOCK_CHIME.value(), 1.2F);
		ScoreboardMatchRegistry.restoreParticipantsStaminaFull((ServerWorld) this.world, this);
		sync();
	}

	public void awardBilliardsRack(BlockPos table, UUID session, int winner) {
		if (!isBilliardsMode() || this.phase != PHASE_PLAYING || !(this.world instanceof ServerWorld)
				|| !table.equals(this.billiardsTablePos) || session == null || !session.equals(this.matchSession)
				|| winner < 0 || winner > 1) {
			return;
		}
		ServerWorld world = (ServerWorld) this.world;
		BilliardsSeries.Result result = BilliardsSeries.awardRack(this.gamesA, this.gamesB, this.bestOf,
				this.gameInitialServer, winner, this.billiardsWinnerBreaks);
		this.gamesA = result.a;
		this.gamesB = result.b;
		String name = winner == 0 ? getTeamLabelA() : getTeamLabelB();
		if (result.finished) {
			this.phase = PHASE_MATCH_OVER;
			this.winnerUuid = winner == 0 ? this.participantA : this.participantB;
			this.winnerName = name;
			this.readyA = false;
			this.readyB = false;
			this.statusNotice = "message.ballsports.scoreboard.match_won";
			Text notice = Text.translatable(this.statusNotice, name, this.gamesA, this.gamesB).formatted(Formatting.GOLD);
			broadcastNearby(notice);
			broadcastChatNearby(notice);
			playTableSound(SoundEvents.BLOCK_NOTE_BLOCK_CHIME.value(), 0.55F, 1.19F);
			playTableSound(SoundEvents.BLOCK_NOTE_BLOCK_HARP.value(), 0.48F, 1.50F);
			spawnCelebrationEffects(world, true);
			ScoreboardMatchRegistry.triggerVictoryCelebration(world, this, winner == 0, 140);
			grantMatchWinAdvancements(world, winner == 0);
			releaseBilliardsVenue();
			this.matchSession = null;
		} else {
			this.gameInitialServer = result.nextBreaker;
			this.statusNotice = "message.ballsports.scoreboard.billiards_rack_won";
			broadcastNearby(Text.translatable(this.statusNotice, name, this.gamesA, this.gamesB,
					this.gameInitialServer == 0 ? getTeamLabelA() : getTeamLabelB()).formatted(Formatting.GREEN));
			playTableSound(SoundEvents.BLOCK_NOTE_BLOCK_BELL.value(), 1.1F);
			this.phase = PHASE_INTERMISSION;
			this.intermissionReason = MatchIntermissionReason.BETWEEN_BILLIARDS_RACKS;
			this.intermissionTicksRemaining = Math.max(1, getGameBreakSwitchSeconds() * 20);
			this.lastBroadcastWholeSecond = -1;
		}
		sync();
	}

	private void calibrateInitialSideSign() {
		if (!(this.world instanceof ServerWorld)) {
			return;
		}
		ServerWorld serverWorld = (ServerWorld) this.world;
		VenueBounds venue = findVenueBounds(serverWorld);
		if (venue == null) {
			this.sideSignA = -1;
			return;
		}
		Vec3d center = venue.center;
		Vec3d uAxis = venue.alongX ? new Vec3d(1.0, 0.0, 0.0) : new Vec3d(0.0, 0.0, 1.0);
		UUID sampleA = this.isNoRulesMode()
				? (this.noRulesTeamA.isEmpty() ? null : this.noRulesTeamA.get(0))
				: this.participantA;
		UUID sampleB = this.isNoRulesMode()
				? (this.noRulesTeamB.isEmpty() ? null : this.noRulesTeamB.get(0))
				: this.participantB;
		LivingEntity entA = resolveLiving(serverWorld, sampleA);
		LivingEntity entB = resolveLiving(serverWorld, sampleB);
		if (entA != null) {
			double uA = entA.getPos().subtract(center).dotProduct(uAxis);
			if (Math.abs(uA) > 0.25) {
				this.sideSignA = uA >= 0.0 ? 1 : -1;
				return;
			}
		}
		if (entB != null) {
			double uB = entB.getPos().subtract(center).dotProduct(uAxis);
			if (Math.abs(uB) > 0.25) {
				this.sideSignA = uB >= 0.0 ? -1 : 1;
				return;
			}
		}
		this.sideSignA = -1;
	}

	private static LivingEntity resolveLiving(ServerWorld world, UUID uuid) {
		if (uuid == null) {
			return null;
		}
		net.minecraft.entity.Entity e = world.getEntity(uuid);
		return e instanceof LivingEntity ? (LivingEntity) e : null;
	}

	public void resetMatch() {
		resetMatchState();
		sync();
	}

	private void handleSoccerGuiAction(ServerWorld serverWorld, ServerPlayerEntity actor, int action) {
		if (actor == null) return;
		// A maid-only match still needs a human to operate the board.
		if ((action == 7 || action == 28 || action == 29) && isMatchActiveOrIntermission()
				&& !soccerPlayerIds.isEmpty() && !isInSoccerTeam(actor.getUuid(), true)
				&& !isInSoccerTeam(actor.getUuid(), false) && !actor.hasPermissionLevel(2)) return;
		switch (action) {
			case 0: // Ready Red
				toggleSoccerReady(serverWorld, actor, true);
				break;
			case 1: // Ready Blue
				toggleSoccerReady(serverWorld, actor, false);
				break;
			case 2: // Join/Leave Red
				toggleSoccerPlayer(actor, true);
				break;
			case 3: // Join/Leave Blue
				toggleSoccerPlayer(actor, false);
				break;
			case 4: // Recruit 1 player-brought tamed maid to Red
				recruitOneSoccerMaid(serverWorld, actor, true);
				break;
			case 5: // Recruit 1 player-brought tamed maid to Blue
				recruitOneSoccerMaid(serverWorld, actor, false);
				break;
			case 6: // Cycle duration presets (60/120/180/300/600/900s) or penalty rounds (3/5)
				if (this.phase == PHASE_MATCH_OVER) resetMatch();
				if (this.phase == PHASE_WAITING) {
					if (this.matchMode == ScoreboardMatchMode.SOCCER_PENALTY) {
						this.soccerPenaltyRounds = this.soccerPenaltyRounds == 5 ? 3 : 5;
					} else {
						int cur = this.soccerDurationSeconds;
						this.soccerDurationSeconds = cur < 120 ? 120
								: (cur < 180 ? 180
								: (cur < 300 ? 300
								: (cur < 600 ? 600
								: (cur < 900 ? 900 : 60))));
						this.soccerClockSeconds = this.soccerDurationSeconds;
					}
					sync();
				}
				break;
			case 7: // Stop / Reset match (releases maids without discarding)
				resetMatch();
				break;
			case 12: // Cycle soccer mode: 3v3 -> 5v5 -> Penalty
				if (this.phase == PHASE_MATCH_OVER) resetMatch();
				if (this.phase == PHASE_WAITING) {
					this.matchMode = ScoreboardMatchMode.nextMode(SportType.SOCCER, this.matchMode);
					this.doublesMode = false;
					this.readyA = false;
					this.readyB = false;
					pruneSoccerLineups();
					sync();
				}
				break;
			case 18: // Scan players & tamed maids into Red
				batchBindSoccerPlayersAndMaids(serverWorld, actor, true);
				break;
			case 19: // Scan players & tamed maids into Blue
				batchBindSoccerPlayersAndMaids(serverWorld, actor, false);
				break;
			case 20: // Clear soccer rosters
				if (!isMatchActiveOrIntermission()) {
					if (this.phase == PHASE_MATCH_OVER) {
						resetMatchState();
					}
					clearSoccerRosters();
					sync();
				}
				break;
			case 22: // Cycle sport type
				if (this.phase == PHASE_WAITING || this.phase == PHASE_MATCH_OVER) {
					configureForSport(ScoreboardMatchMode.nextSport(this.sportType));
				}
				break;
			case 27: // Cycle AI difficulty
				if (this.phase == PHASE_MATCH_OVER) {
					resetMatchState();
				}
				if (this.phase == PHASE_WAITING) {
					this.soccerDifficulty = (this.soccerDifficulty + 1) % 5;
					sync();
				}
				break;
			case 28: { // Recall soccer ball to actor (safely stops match first)
				if (isMatchActiveOrIntermission() || this.phase == PHASE_MATCH_OVER) {
					resetMatchState();
				}
				SoccerBoardBridge bridge = soccerBoardBridge;
				int removed = bridge != null
						? bridge.recallBall(serverWorld, this, actor, this.soccerPitchCenter, this.soccerPitchAlongX, this.soccerPitchPreset)
						: 0;
				if (actor != null) {
					actor.sendMessage(Text.translatable(
							removed > 0 ? "message.ballsports.soccer.ball_recalled" : "message.ballsports.soccer.no_ball_nearby")
							.formatted(removed > 0 ? Formatting.GREEN : Formatting.GRAY), true);
				}
				sync();
				break;
			}
			case 29: { // Reset kickoff ball on pitch
				if (this.phase == PHASE_MATCH_OVER) {
					resetMatchState();
				}
				SoccerBoardBridge bridge = soccerBoardBridge;
				boolean ok = bridge != null && bridge.resetBall(
						serverWorld, this, this.soccerPitchCenter, this.soccerPitchAlongX, this.soccerPitchPreset);
				if (actor != null) {
					actor.sendMessage(Text.translatable(
							ok ? "message.ballsports.soccer.ball_reset" : "message.ballsports.soccer.no_ball_nearby")
							.formatted(ok ? Formatting.GREEN : Formatting.YELLOW), true);
				}
				sync();
				break;
			}
			default:
				break;
		}
	}

	private void toggleSoccerPlayer(ServerPlayerEntity player, boolean red) {
		if (player == null || isMatchActiveOrIntermission()) return;
		if (this.phase == PHASE_MATCH_OVER) resetMatchState();
		UUID uid = player.getUuid();
		List<UUID> targetIds = red ? this.soccerRedIds : this.soccerBlueIds;
		List<String> targetNames = red ? this.soccerRedNames : this.soccerBlueNames;
		if (targetIds.contains(uid)) {
			removeFromSoccerTeam(uid);
		} else {
			if (exceedsSoccerTeamLimit(this.matchMode, targetIds.size() + 1)) {
				player.sendMessage(Text.translatable("message.ballsports.soccer.team_full").formatted(Formatting.YELLOW), true);
				return;
			}
			removeFromSoccerTeam(uid);
			targetIds.add(uid);
			targetNames.add(player.getName().getString());
			this.soccerPlayerIds.add(uid);
		}
		pruneSoccerLineups();
		this.readyA = false;
		this.readyB = false;
		sync();
	}

	/**
	 * Computes generous horizontal half-extents (halfX, halfZ) for scanning players and tamed maids
	 * around a soccer pitch so even the farthest corner of a 64x40 pitch + goal pockets is never missed.
	 */
	public static double[] soccerScanHalfExtents(int presetId, boolean alongX, boolean hasPitchCenter) {
		if (!hasPitchCenter) {
			return new double[]{56.0, 56.0};
		}
		boolean is5v5 = (presetId == 1);
		double halfAlong = is5v5 ? (32.0 + 2.6 + 16.0) : (22.0 + 2.2 + 14.0);
		double halfAcross = is5v5 ? (20.0 + 16.0) : (14.0 + 14.0);
		return alongX ? new double[]{halfAlong, halfAcross} : new double[]{halfAcross, halfAlong};
	}

	private void recruitOneSoccerMaid(ServerWorld world, ServerPlayerEntity actor, boolean red) {
		if (isMatchActiveOrIntermission()) return;
		if (this.phase == PHASE_MATCH_OVER) resetMatchState();
		SoccerBoardBridge bridge = soccerBoardBridge;
		if (bridge == null) {
			if (actor != null) {
				actor.sendMessage(Text.translatable("message.ballsports.soccer.no_tamed_maid").formatted(Formatting.YELLOW), true);
			}
			return;
		}
		List<UUID> targetIds = red ? this.soccerRedIds : this.soccerBlueIds;
		List<String> targetNames = red ? this.soccerRedNames : this.soccerBlueNames;
		int cap = getSoccerTeamCap();
		if (targetIds.size() >= cap) {
			if (actor != null) {
				actor.sendMessage(Text.translatable("message.ballsports.soccer.team_full").formatted(Formatting.YELLOW), true);
			}
			return;
		}
		Set<UUID> excluded = new HashSet<UUID>();
		excluded.addAll(this.soccerRedIds);
		excluded.addAll(this.soccerBlueIds);
		boolean hasCenter = this.soccerPitchCenter != null;
		Vec3d center = hasCenter ? Vec3d.ofCenter(this.soccerPitchCenter) : Vec3d.ofCenter(this.pos);
		double[] extents = soccerScanHalfExtents(this.soccerPitchPreset, this.soccerPitchAlongX, hasCenter);
		List<LivingEntity> maids = bridge.scanEligibleTamedMaids(world, center, extents[0], extents[1], excluded);
		if (maids.isEmpty()) {
			if (actor != null) {
				boolean wrongTask = bridge.hasNearbyWrongTaskMaid(world, center, extents[0], extents[1]);
				actor.sendMessage(Text.translatable(wrongTask
						? "message.ballsports.maid.wrong_task_hint"
						: "message.ballsports.soccer.no_tamed_maid").formatted(Formatting.YELLOW), true);
			}
			return;
		}
		LivingEntity chosen = maids.get(0);
		double bestDist = chosen.squaredDistanceTo(Vec3d.ofCenter(this.pos));
		for (int i = 1; i < maids.size(); i++) {
			double d = maids.get(i).squaredDistanceTo(Vec3d.ofCenter(this.pos));
			if (d < bestDist) {
				bestDist = d;
				chosen = maids.get(i);
			}
		}
		targetIds.add(chosen.getUuid());
		targetNames.add(chosen.getDisplayName().getString());
		this.soccerPlayerIds.remove(chosen.getUuid());
		reconcileSoccerPlayerIds();
		pruneSoccerLineups();
		if (red) this.readyA = false;
		else this.readyB = false;
		if (actor != null) {
			actor.sendMessage(Text.translatable("message.ballsports.scoreboard.bound_maid",
					chosen.getDisplayName().getString()).formatted(Formatting.GREEN), true);
		}
		sync();
	}

	public int batchBindSoccerPlayersAndMaids(ServerWorld world, ServerPlayerEntity actor, boolean red) {
		if (world == null || isMatchActiveOrIntermission()) return 0;
		if (this.phase == PHASE_MATCH_OVER) resetMatchState();
		List<UUID> targetIds = red ? this.soccerRedIds : this.soccerBlueIds;
		List<String> targetNames = red ? this.soccerRedNames : this.soccerBlueNames;
		int cap = getSoccerTeamCap();
		int added = 0;

		boolean hasCenter = this.soccerPitchCenter != null;
		Vec3d center = hasCenter ? Vec3d.ofCenter(this.soccerPitchCenter) : Vec3d.ofCenter(this.pos);
		double[] extents = soccerScanHalfExtents(this.soccerPitchPreset, this.soccerPitchAlongX, hasCenter);

		if (red && actor != null && !this.soccerRedIds.contains(actor.getUuid())
				&& !this.soccerBlueIds.contains(actor.getUuid()) && targetIds.size() < cap) {
			targetIds.add(actor.getUuid());
			targetNames.add(actor.getName().getString());
			this.soccerPlayerIds.add(actor.getUuid());
			added++;
		}
		if (targetIds.size() < cap) {
			Box playerBox = new Box(
					center.x - extents[0], center.y - 8.0, center.z - extents[1],
					center.x + extents[0], center.y + 10.0, center.z + extents[1]);
			List<ServerPlayerEntity> nearbyPlayers = LoadedArea.entities(world, ServerPlayerEntity.class, playerBox,
					p -> p != null && p.isAlive() && !p.isSpectator()
							&& !this.soccerRedIds.contains(p.getUuid())
							&& !this.soccerBlueIds.contains(p.getUuid()));
			for (int i = 0; i < nearbyPlayers.size() && targetIds.size() < cap; i++) {
				ServerPlayerEntity p = nearbyPlayers.get(i);
				if (actor != null && !red && p.getUuid().equals(actor.getUuid())) {
					continue;
				}
				targetIds.add(p.getUuid());
				targetNames.add(p.getName().getString());
				this.soccerPlayerIds.add(p.getUuid());
				added++;
			}
		}
		SoccerBoardBridge bridge = soccerBoardBridge;
		if (bridge != null && targetIds.size() < cap) {
			Set<UUID> excluded = new HashSet<UUID>();
			excluded.addAll(this.soccerRedIds);
			excluded.addAll(this.soccerBlueIds);
			List<LivingEntity> maids = bridge.scanEligibleTamedMaids(world, center, extents[0], extents[1], excluded);
			for (int i = 0; i < maids.size() && targetIds.size() < cap; i++) {
				LivingEntity m = maids.get(i);
				targetIds.add(m.getUuid());
				targetNames.add(m.getDisplayName().getString());
				this.soccerPlayerIds.remove(m.getUuid());
				added++;
			}
		}
		reconcileSoccerPlayerIds();
		pruneSoccerLineups();
		if (red) this.readyA = false;
		else this.readyB = false;
		if (actor != null) {
			if (added == 0 && bridge != null && bridge.hasNearbyWrongTaskMaid(world, center, extents[0], extents[1])) {
				actor.sendMessage(Text.translatable("message.ballsports.maid.wrong_task_hint")
						.formatted(Formatting.YELLOW), true);
			} else {
				actor.sendMessage(Text.translatable(
						red ? "message.ballsports.scoreboard.batch_bound_red" : "message.ballsports.scoreboard.batch_bound_blue",
						added).formatted(added > 0 ? Formatting.GREEN : Formatting.YELLOW), true);
			}
		}
		sync();
		return added;
	}

	private void toggleSoccerReady(ServerWorld world, ServerPlayerEntity actor, boolean red) {
		if (this.phase == PHASE_MATCH_OVER) {
			resetMatchState();
		}
		if (this.phase != PHASE_WAITING) return;
		if (red) {
			this.readyA = !this.readyA;
		} else {
			this.readyB = !this.readyB;
		}
		if (this.readyA && this.readyB) {
			if (!tryStartSoccerMatch(world)) {
				this.readyA = false;
				this.readyB = false;
				if (actor != null) {
					actor.sendMessage(Text.translatable(isSoccerRosterOverCapacity()
							? "message.ballsports.soccer.team_full" : "message.ballsports.soccer.roster_empty")
							.formatted(Formatting.YELLOW), true);
				}
			}
		}
		sync();
	}

	public boolean startSoccerFromCommand(ServerWorld world, ServerPlayerEntity actor,
										  int soccerMode, int durationSec, int penaltyRounds) {
		return startSoccerFromCommand(world, actor, soccerMode, durationSec, penaltyRounds, 0, 0);
	}

	public boolean startSoccerFromCommand(ServerWorld world, ServerPlayerEntity actor,
			int soccerMode, int durationSec, int penaltyRounds, int length, int width) {
		if (world == null || !isSoccerMode()) return false;
		int target = ScoreboardMatchMode.normalize(SportType.SOCCER, soccerMode);
		// A rejected mode change must leave the current game and its manual slots intact.
		if (isSoccerRosterOverCapacity(target)) return false;
		boolean autoRecruit = soccerRedIds.isEmpty() && soccerBlueIds.isEmpty();
		if (!autoRecruit && !hasLiveSoccerMember(world)) return false;
		if (isMatchActiveOrIntermission() || this.phase == PHASE_MATCH_OVER) resetMatchState();
		this.matchMode = target;
		if (autoRecruit) batchBindSoccerPlayersAndMaids(world, actor, true);
		this.soccerCommandLength = length;
		this.soccerCommandWidth = width;
		this.soccerDurationSeconds = clampSoccerDurationSeconds(durationSec);
		this.soccerPenaltyRounds = Math.max(1, Math.min(10, penaltyRounds));
		pruneSoccerLineups();
		this.readyA = true;
		this.readyB = true;
		boolean ok;
		try {
			ok = tryStartSoccerMatch(world);
		} finally {
			soccerCommandLength = 0;
			soccerCommandWidth = 0;
		}
		if (!ok) {
			this.readyA = false;
			this.readyB = false;
		}
		sync();
		return ok;
	}

	private boolean hasLiveSoccerMember(ServerWorld world) {
		if (soccerBoardBridge == null) return false;
		return hasLiveSoccerMember(world, soccerRedIds) || hasLiveSoccerMember(world, soccerBlueIds);
	}

	private boolean hasLiveSoccerMember(ServerWorld world, List<UUID> roster) {
		for (UUID id : roster) {
			ServerPlayerEntity player = world.getServer().getPlayerManager().getPlayer(id);
			if (player != null) {
				if (player.getWorld() == world && player.isAlive() && !player.isSpectator()) return true;
			} else {
				LivingEntity candidate = resolveLiving(world, id);
				if (candidate != null && candidate.isAlive() && soccerBoardBridge.isEligibleTamedMaid(candidate)) return true;
			}
		}
		return false;
	}

	private boolean tryStartSoccerMatch(ServerWorld world) {
		if (isSoccerRosterOverCapacity() || !hasLiveSoccerMember(world)) {
			return false;
		}
		SoccerBoardBridge bridge = soccerBoardBridge;
		if (bridge == null) {
			return false;
		}
		reconcileSoccerPlayerIds();
		pruneSoccerLineups();
		boolean started = bridge.startMatch(world, this, this.soccerPitchCenter, this.soccerPitchAlongX,
				this.soccerPitchPreset, this.matchMode,
				new ArrayList<UUID>(this.soccerRedIds), new ArrayList<UUID>(this.soccerBlueIds),
				new java.util.LinkedHashMap<String, UUID>(this.soccerRedLineup),
				new java.util.LinkedHashMap<String, UUID>(this.soccerBlueLineup),
				this.soccerDifficulty, this.soccerDurationSeconds, this.soccerPenaltyRounds);
		if (!started) {
			return false;
		}
		this.matchSession = UUID.randomUUID();
		this.phase = PHASE_PLAYING;
		this.scoreA = 0;
		this.scoreB = 0;
		this.gamesA = 0;
		this.gamesB = 0;
		this.winnerUuid = null;
		this.winnerName = "";
		this.soccerClockSeconds = this.soccerDurationSeconds;
		this.soccerStatusSyncCooldown = 10;
		playTableSound(SoundEvents.BLOCK_NOTE_BLOCK_CHIME.value(), 0.55F, 1.18F);
		return true;
	}

	private void removeFromSoccerTeam(UUID uid) {
		int idxR = this.soccerRedIds.indexOf(uid);
		if (idxR >= 0) {
			this.soccerRedIds.remove(idxR);
			if (idxR < this.soccerRedNames.size()) this.soccerRedNames.remove(idxR);
		}
		int idxB = this.soccerBlueIds.indexOf(uid);
		if (idxB >= 0) {
			this.soccerBlueIds.remove(idxB);
			if (idxB < this.soccerBlueNames.size()) this.soccerBlueNames.remove(idxB);
		}
		this.soccerPlayerIds.remove(uid);
		pruneSoccerLineups();
	}

	private void clearSoccerRosters() {
		this.soccerRedIds.clear();
		this.soccerRedNames.clear();
		this.soccerBlueIds.clear();
		this.soccerBlueNames.clear();
		this.soccerPlayerIds.clear();
		this.soccerRedLineup.clear();
		this.soccerBlueLineup.clear();
		this.readyA = false;
		this.readyB = false;
	}

	private void resetMatchState() {
		releaseBilliardsVenue();
		if (isHockey() && hockey != null && world instanceof ServerWorld) {
			hockey.stop(this);
			hockeyOperator = hockeyPuck = null;
		}
		if (isSoccerMode() && this.world instanceof ServerWorld && soccerBoardBridge != null) {
			soccerBoardBridge.stopMatch((ServerWorld) this.world, this,
					this.soccerPitchCenter, this.soccerPitchAlongX, this.soccerPitchPreset);
			this.soccerBallId = null;
		}
		if (this.world instanceof ServerWorld) {
			ScoreboardMatchRegistry.clearVictoryCelebrationForBoard((ServerWorld) this.world, this);
			ScoreboardMatchRegistry.restoreParticipantsStaminaFull((ServerWorld) this.world, this);
			reclaimAllMatchBalls((ServerWorld) this.world, false);
		}
		this.matchSession = null;
		this.phase = PHASE_WAITING;
		this.intermissionReason = MatchIntermissionReason.NONE;
		this.intermissionTicksRemaining = 0;
		this.lastBroadcastWholeSecond = -1;
		this.readyA = false;
		this.readyB = false;
		this.scoreA = 0;
		this.scoreB = 0;
		this.gamesA = 0;
		this.gamesB = 0;
		this.switchedAtFive = false;
		this.lastPointWinnerIndex = -1;
		this.winnerUuid = null;
		this.winnerName = "";
		this.statusNotice = "";
		this.lastScoredBallUuid = null;
		this.doublesServerUuid = null;
		this.doublesReceiverUuid = null;
		this.doublesExpectedHitterUuid = null;
		this.badmintonRightA = null;
		this.badmintonLeftA = null;
		this.badmintonRightB = null;
		this.badmintonLeftB = null;
		this.noRulesLockedServerUuid = null;
		this.rallyHits = 0;
		this.maxRallyHits = 0;
		this.lastShotSpeedBps = 0.0F;
		this.maxShotSpeedBps = 0.0F;
		this.smashScoresA = 0;
		this.smashScoresB = 0;
		clearParticipantsSmash();
	}

	public void recordMatchHit(double speedBps) {
		if (this.phase != PHASE_PLAYING) {
			return;
		}
		this.rallyHits++;
		if (this.rallyHits > this.maxRallyHits) {
			this.maxRallyHits = this.rallyHits;
		}
		float spd = (float) Math.max(0.0, speedBps);
		this.lastShotSpeedBps = spd;
		if (spd > this.maxShotSpeedBps) {
			this.maxShotSpeedBps = spd;
		}
		sync();
	}

	public void notifyParticipantDisconnected(String playerName) {
		if (this.phase != PHASE_PLAYING) {
			return;
		}
		broadcastNearby(Text.translatable("message.ballsports.scoreboard.player_left", playerName).formatted(Formatting.RED));
		playTableSound(SoundEvents.BLOCK_NOTE_BLOCK_BASS.value(), 0.85F);
	}

	private void clearParticipantsSmash() {
		if (!(this.world instanceof ServerWorld)) {
			return;
		}
		ServerWorld serverWorld = (ServerWorld) this.world;
		if (this.isNoRulesMode()) {
			for (int i = 0; i < this.noRulesTeamA.size(); i++) {
				ScoreboardMatchRegistry.clearParticipantSmash(serverWorld, this.noRulesTeamA.get(i));
			}
			for (int i = 0; i < this.noRulesTeamB.size(); i++) {
				ScoreboardMatchRegistry.clearParticipantSmash(serverWorld, this.noRulesTeamB.get(i));
			}
			return;
		}
		ScoreboardMatchRegistry.clearParticipantSmash(serverWorld, this.participantA);
		ScoreboardMatchRegistry.clearParticipantSmash(serverWorld, this.participantB);
		if (this.isDoublesMode()) {
			ScoreboardMatchRegistry.clearParticipantSmash(serverWorld, this.participantA2);
			ScoreboardMatchRegistry.clearParticipantSmash(serverWorld, this.participantB2);
		}
	}

	/** 由球裁判触发：本回合无异议分出胜负。 */
	public void awardPointBySideSign(UUID ballUuid, int winnerTableSideSign, String reasonKey) {
		awardPointBySideSign(ballUuid, winnerTableSideSign, reasonKey, false);
	}

	public List<UUID> collectParticipantUuids() {
		List<UUID> ids = new ArrayList<UUID>();
		if (isNoRulesMode()) {
			for (UUID id : noRulesTeamA) if (id != null) ids.add(id);
			for (UUID id : noRulesTeamB) if (id != null) ids.add(id);
		} else {
			if (participantA != null) ids.add(participantA);
			if (participantB != null) ids.add(participantB);
			if (doublesMode && participantA2 != null) ids.add(participantA2);
			if (doublesMode && participantB2 != null) ids.add(participantB2);
		}
		return ids;
	}

	private void emitVolleyResultVoice(ServerWorld serverWorld, List<UUID> winners, List<UUID> losers, boolean finale) {
		Entity winMaid = findVolleyMaid(serverWorld, winners);
		Entity loseMaid = findVolleyMaid(serverWorld, losers);
		List<UUID> participants = new ArrayList<UUID>();
		if (winners != null) participants.addAll(winners);
		if (losers != null) participants.addAll(losers);
		if (finale) {
			if (winMaid != null) {
				MaidNewVoice.emit(serverWorld, winMaid, MaidNewVoice.VOLLEY_WIN, volley.voiceTracker, false, true, participants);
			} else if (loseMaid != null) {
				MaidNewVoice.emit(serverWorld, loseMaid, MaidNewVoice.VOLLEY_LOSE, volley.voiceTracker, false, true, participants);
			}
			return;
		}
		if (winMaid != null && serverWorld.random.nextDouble() < 0.65) {
			MaidNewVoice.emit(serverWorld, winMaid, MaidNewVoice.VOLLEY_POINT, volley.voiceTracker, false, true, participants);
		} else if (loseMaid != null && serverWorld.random.nextDouble() < 0.50) {
			MaidNewVoice.emit(serverWorld, loseMaid, MaidNewVoice.VOLLEY_MISS, volley.voiceTracker, false, true, participants);
		}
	}

	private static Entity findVolleyMaid(ServerWorld serverWorld, List<UUID> ids) {
		for (UUID id : ids) {
			if (id == null) continue;
			Entity e = serverWorld.getEntity(id);
			if (e instanceof LivingEntity && io.github.hiroaaaa.ballsports.sport.volleyball.VolleySession.isMaid((LivingEntity) e)) {
				return e;
			}
		}
		return null;
	}

	/** 由球裁判触发：本回合无异议分出胜负（可记录是否必杀得分并触发战报/成就/特效）。 */
	public void awardPointBySideSign(UUID ballUuid, int winnerTableSideSign, String reasonKey, boolean fromSmash) {
		if (isBilliardsMode()) {
			return;
		}
		if (isVolley() && (ballUuid == null || reasonKey == null || !reasonKey.startsWith("volley.") || !java.util.Objects.equals(volley.live, ballUuid))) return;
		if (this.phase != PHASE_PLAYING || !(this.world instanceof ServerWorld) || winnerTableSideSign == 0) {
			// 记录判分拦截原因（日志 + NBT），便于排查丢分条件。
			noteJudge("丢弃 " + reasonKey + " → phase=" + this.phase + " playing=" + PHASE_PLAYING
					+ " 胜方侧=" + winnerTableSideSign);
			return;
		}
		if (ballUuid != null && ballUuid.equals(this.lastScoredBallUuid)) {
			noteJudge("丢弃 " + reasonKey + " → 同一颗球已经判过分了");
			return;
		}
		this.lastScoredBallUuid = ballUuid;
		ServerWorld serverWorld = (ServerWorld) this.world;

		boolean pointToA = (winnerTableSideSign == this.sideSignA);
		if (isVolley()) {
			volley.live = null;
			boolean gain = getCurrentServerIndex() != (pointToA ? 0 : 1);
			if (doublesMode) doublesServerUuid = volley.server(pointToA,gain);
			volley.pauseUntil = serverWorld.getTime() + 16;
			broadcastNearby(Text.translatable(reasonKey));
		}
		this.lastPointWinnerIndex = pointToA ? 0 : 1;
		if (pointToA) {
			this.scoreA++;
			if (fromSmash) {
				this.smashScoresA++;
			}
		} else {
			this.scoreB++;
			if (fromSmash) {
				this.smashScoresB++;
			}
		}
		this.rallyHits = 0;
		if (fromSmash) {
			grantTeamAdvancement(serverWorld, pointToA, "smash_score");
		}
		String scorerName = pointToA ? getTeamLabelA() : getTeamLabelB();
		this.statusNotice = "message.ballsports.scoreboard.point";
		noteJudge("判分 " + reasonKey + " 胜方侧=" + winnerTableSideSign
				+ " → " + scorerName + "（A 侧=" + this.sideSignA + "）"
				+ " 比分 " + this.scoreA + ":" + this.scoreB);
		playTableSound(SoundEvents.ENTITY_EXPERIENCE_ORB_PICKUP, pointToA ? 1.15F : 1.0F);

		int winPts = this.getTargetPoints();
		int targetGames = (this.bestOf + 1) / 2;
		boolean decidingGame = (this.gamesA == targetGames - 1 && this.gamesB == targetGames - 1);
		boolean wonByLead = isVolley() ? VolleyballMatchLogic.won(scoreA, scoreB, winPts) : (this.scoreA >= winPts || this.scoreB >= winPts) && Math.abs(this.scoreA - this.scoreB) >= 2;
		boolean wonByBadmintonCap = this.isBadmintonMode() && winPts <= 21
				&& (this.scoreA >= SportType.BADMINTON.winPointsCap || this.scoreB >= SportType.BADMINTON.winPointsCap)
				&& this.scoreA != this.scoreB;
		boolean finalPoint = (wonByLead || wonByBadmintonCap) && (pointToA ? gamesA : gamesB) + 1 >= targetGames;
		List<UUID> sideA = isNoRulesMode() ? noRulesTeamA : java.util.Arrays.asList(participantA, doublesMode ? participantA2 : null);
		List<UUID> sideB = isNoRulesMode() ? noRulesTeamB : java.util.Arrays.asList(participantB, doublesMode ? participantB2 : null);
		try {
			if (isVolley()) {
				emitVolleyResultVoice(serverWorld, pointToA ? sideA : sideB, pointToA ? sideB : sideA, finalPoint);
			} else {
				List<UUID> allMatchParticipants = new ArrayList<UUID>();
				allMatchParticipants.addAll(sideA);
				allMatchParticipants.addAll(sideB);
				MaidSpeech.result(serverWorld, this.pos, isBadmintonMode() ? MaidVoiceRules.Game.BADMINTON : MaidVoiceRules.Game.PINGPONG,
						pointToA ? sideA : sideB, pointToA ? sideB : sideA, finalPoint, allMatchParticipants);
			}
		} catch (Throwable err) {
			io.github.hiroaaaa.ballsports.BallSportsMod.LOGGER.warn("[judge] 忽略女仆语音回调异常: {}", err.toString());
		}
		if (wonByLead || wonByBadmintonCap) {
			boolean aWonGame = this.scoreA > this.scoreB;
			if (aWonGame) {
				this.gamesA++;
			} else {
				this.gamesB++;
			}
			String gameWinner = aWonGame ? getTeamLabelA() : getTeamLabelB();
			if (this.gamesA >= targetGames || this.gamesB >= targetGames) {
				this.phase = PHASE_MATCH_OVER;
				this.winnerUuid = aWonGame
						? (this.isNoRulesMode() && !this.noRulesTeamA.isEmpty() ? this.noRulesTeamA.get(0) : this.participantA)
						: (this.isNoRulesMode() && !this.noRulesTeamB.isEmpty() ? this.noRulesTeamB.get(0) : this.participantB);
				this.winnerName = gameWinner;
				this.readyA = false;
				this.readyB = false;
				this.statusNotice = "message.ballsports.scoreboard.match_won";
				clearParticipantsSmash();
				broadcastNearby(Text.translatable("message.ballsports.scoreboard.match_won",
						gameWinner, this.gamesA, this.gamesB).formatted(Formatting.GOLD));
				broadcastChatNearby(Text.translatable("message.ballsports.scoreboard.match_stats",
						this.maxRallyHits, String.format("%.1f", this.maxShotSpeedBps),
						this.smashScoresA + this.smashScoresB).formatted(Formatting.AQUA));
				playTableSound(SoundEvents.BLOCK_NOTE_BLOCK_CHIME.value(), 0.55F, 1.19F);
				playTableSound(SoundEvents.BLOCK_NOTE_BLOCK_HARP.value(), 0.48F, 1.50F);
				spawnCelebrationEffects(serverWorld, true);
				ScoreboardMatchRegistry.triggerVictoryCelebration(serverWorld, this, aWonGame, 140);
				grantMatchWinAdvancements(serverWorld, aWonGame);
				reclaimAllMatchBalls(serverWorld, false);
				this.matchSession = null;
			} else {
				broadcastNearby(Text.translatable("message.ballsports.scoreboard.game_won",
						gameWinner, this.scoreA, this.scoreB, this.gamesA, this.gamesB).formatted(Formatting.GREEN));
				this.scoreA = 0;
				this.scoreB = 0;
				this.switchedAtFive = false;
				this.lastPointWinnerIndex = -1;
				this.sideSignA = -this.sideSignA;
				this.gameInitialServer = this.isBadmintonMode() ? (aWonGame ? 0 : 1)
						: VolleyballMatchLogic.openingTeam(matchInitialServer,gamesA+gamesB);
				if (isVolley() && doublesMode) doublesServerUuid = volley.open(serverWorld,gameInitialServer==0);
				if (isRefillStaminaBetweenGames()) {
					ScoreboardMatchRegistry.restoreParticipantsStaminaFull(serverWorld, this);
				}
				if (this.isBadmintonMode()) {
					broadcastNearby(Text.translatable("message.ballsports.scoreboard.badminton_switch_sides").formatted(Formatting.AQUA));
				}
				if (this.doublesMode && !isVolley()) {
					if (this.isBadmintonMode()) {
						initBadmintonDoublesCourts();
						resolveDoublesServeAndReceiveForBadminton(this.gameInitialServer);
					} else {
						this.doublesServerUuid = (this.gameInitialServer == 0) ? this.participantA : this.participantB;
						this.doublesReceiverUuid = (this.gameInitialServer == 0) ? this.participantB : this.participantA;
						this.doublesExpectedHitterUuid = this.doublesServerUuid;
					}
				}
				if (this.isNoRulesMode()) {
					lockNoRulesServer(serverWorld, true);
				}
				clearParticipantsSmash();
				this.statusNotice = "message.ballsports.scoreboard.game_won";
				playTableSound(SoundEvents.BLOCK_NOTE_BLOCK_BELL.value(), 1.1F);
				spawnCelebrationEffects(serverWorld, false);
				enterIntermission(serverWorld, MatchIntermissionReason.BETWEEN_GAMES_SIDE_SWITCH, getGameBreakSwitchSeconds());
			}
		} else {
			if (this.doublesMode && !isVolley()) {
				if (this.isBadmintonMode()) {
					int prevSrvSide = (this.doublesServerUuid != null
							&& (this.doublesServerUuid.equals(this.participantA) || this.doublesServerUuid.equals(this.participantA2))) ? 0 : 1;
					int winnerSideIdx = pointToA ? 0 : 1;
					if (winnerSideIdx == prevSrvSide) {
						// BWF 21 分制双打规则：仅原发球方得分时由发球方两人对调左右发球区（接发球方不动）
						if (winnerSideIdx == 0) {
							UUID tmp = this.badmintonRightA;
							this.badmintonRightA = this.badmintonLeftA;
							this.badmintonLeftA = tmp;
						} else {
							UUID tmp = this.badmintonRightB;
							this.badmintonRightB = this.badmintonLeftB;
							this.badmintonLeftB = tmp;
						}
					}
					resolveDoublesServeAndReceiveForBadminton(winnerSideIdx);
				} else {
					int total = this.scoreA + this.scoreB;
					int deuceTotal = 2 * Math.max(1, winPts - 1);
					boolean serviceChanged = (total > deuceTotal) || (total % 2 == 0);
					if (serviceChanged) {
						UUID oldServer = this.doublesServerUuid;
						this.doublesServerUuid = this.doublesReceiverUuid;
						this.doublesReceiverUuid = getPartnerUuid(oldServer);
					}
				}
			}
			int badSwitch = (winPts == 21) ? 11 : Math.max(1, (int) Math.ceil(winPts / 2.0));
			int ppSwitch = (winPts == 11) ? 5 : Math.max(1, (int) Math.ceil(winPts / 2.0));
			boolean doPingPongSwitch = !isVolley() && decidingGame && !this.switchedAtFive && !this.isBadmintonMode()
					&& (this.scoreA == ppSwitch || this.scoreB == ppSwitch);
			boolean doBadmintonSwitch = decidingGame && !this.switchedAtFive && this.isBadmintonMode()
					&& (this.scoreA == badSwitch || this.scoreB == badSwitch);
			boolean midGameSwitched = false;
			if (doPingPongSwitch || doBadmintonSwitch) {
				this.switchedAtFive = true;
				this.sideSignA = -this.sideSignA;
				midGameSwitched = true;
				if (this.isBadmintonMode()) {
					broadcastNearby(Text.translatable("message.ballsports.scoreboard.badminton_switch_sides").formatted(Formatting.AQUA));
				} else if (this.doublesMode) {
					// 国际乒联双打规则：决胜局先到换边分后，接发球方对调接发球次序
					UUID swappedRcv = getPartnerUuid(this.doublesReceiverUuid);
					if (swappedRcv != null) {
						this.doublesReceiverUuid = swappedRcv;
					}
					broadcastNearby(Text.translatable("message.ballsports.scoreboard.doubles_switch_at_five").formatted(Formatting.AQUA));
				} else {
					broadcastNearby(Text.translatable("message.ballsports.scoreboard.switch_at_five").formatted(Formatting.AQUA));
				}
			}
			if (this.doublesMode) {
				this.doublesExpectedHitterUuid = this.doublesServerUuid;
			}
			if (this.isNoRulesMode()) {
				lockNoRulesServer(serverWorld, true);
			}
			// 每一小局（每一分）结束都立即刷新双方必杀累计条
			clearParticipantsSmash();
			broadcastNearby(Text.translatable("message.ballsports.scoreboard.point",
					scorerName, this.scoreA, this.scoreB, getCurrentServerName(), getRemainingServes())
					.formatted(Formatting.WHITE));
			if (midGameSwitched) {
				enterIntermission(serverWorld, MatchIntermissionReason.MID_GAME_SIDE_SWITCH, getMidGameSwitchSeconds());
			}
		}
		if (this.phase == PHASE_PLAYING || this.phase == PHASE_INTERMISSION) {
			syncMatchBallOwnership(serverWorld);
		}
		sync();
	}

	/** 擦网重发（Let）：发球擦网后仍落入对方半台，记重发不计分。 */
	public void reportLet(UUID ballUuid) {
		if (isVolley()) return;
		if (this.phase != PHASE_PLAYING || (ballUuid != null && ballUuid.equals(this.lastScoredBallUuid))) {
			return;
		}
		this.lastScoredBallUuid = ballUuid;
		if (this.doublesMode) {
			this.doublesExpectedHitterUuid = this.doublesServerUuid;
		}
		this.statusNotice = "message.ballsports.scoreboard.let";
		broadcastNearby(Text.translatable("message.ballsports.scoreboard.let").formatted(Formatting.YELLOW));
		playTableSound(SoundEvents.BLOCK_NOTE_BLOCK_PLING.value(), 1.35F);
		sync();
	}

	private void grantTeamAdvancement(ServerWorld world, boolean teamA, String advId) {
		if (this.isNoRulesMode()) {
			List<UUID> players = teamA ? this.noRulesPlayersA : this.noRulesPlayersB;
			for (int i = 0; i < players.size(); i++) {
				grantIfPlayer(world, players.get(i), advId);
			}
			return;
		}
		UUID u1 = teamA ? this.participantA : this.participantB;
		UUID u2 = teamA ? this.participantA2 : this.participantB2;
		grantIfPlayer(world, u1, advId);
		grantIfPlayer(world, u2, advId);
	}

	private static void grantIfPlayer(ServerWorld world, UUID uuid, String advId) {
		if (uuid == null || world.getServer() == null) {
			return;
		}
		ServerPlayerEntity player = world.getServer().getPlayerManager().getPlayer(uuid);
		if (player != null) {
			io.github.hiroaaaa.ballsports.core.util.BallSportsAdvancements.grant(player, advId);
		}
	}

	private void grantMatchWinAdvancements(ServerWorld world, boolean aWon) {
		grantTeamAdvancement(world, aWon, "win_match");
		if (this.doublesMode) {
			grantTeamAdvancement(world, aWon, "win_doubles");
		}
		if (this.isBadmintonMode()) {
			grantTeamAdvancement(world, aWon, "badminton_win");
		} else if (this.isVolley()) {
			grantTeamAdvancement(world, aWon, "volleyball_win");
			if (this.volleyRule != null
					&& this.volleyRule.variant == io.github.hiroaaaa.ballsports.core.match.volleyball.VolleyballCourtVariant.BEACH) {
				grantTeamAdvancement(world, aWon, "beach_volleyball_win");
			}
		} else if (this.isBilliardsMode()) {
			grantTeamAdvancement(world, aWon, "billiards_win");
		}
		UUID loser1 = aWon ? this.participantB : this.participantA;
		UUID loser2 = aWon ? this.participantB2 : this.participantA2;
		boolean beatLunatic = isLunaticEntity(world, loser1) || isLunaticEntity(world, loser2);
		if (beatLunatic) {
			grantTeamAdvancement(world, aWon, "defeat_lunatic_maid");
		}
		boolean beatGodlike = isGodlikeEntity(world, loser1) || isGodlikeEntity(world, loser2);
		if (beatGodlike) {
			grantTeamAdvancement(world, aWon, "defeat_godlike_maid");
		}
		if (hasMaidParticipant(world)) {
			grantTeamAdvancement(world, true, "maid_sparring");
			grantTeamAdvancement(world, false, "maid_sparring");
		}
	}

	private boolean hasMaidParticipant(ServerWorld world) {
		if (this.isNoRulesMode()) {
			for (int i = 0; i < this.noRulesTeamA.size(); i++) {
				if (isMaidUuid(world, this.noRulesTeamA.get(i))) return true;
			}
			for (int i = 0; i < this.noRulesTeamB.size(); i++) {
				if (isMaidUuid(world, this.noRulesTeamB.get(i))) return true;
			}
			return false;
		}
		return isMaidUuid(world, this.participantA) || isMaidUuid(world, this.participantA2)
				|| isMaidUuid(world, this.participantB) || isMaidUuid(world, this.participantB2);
	}

	private static boolean isMaidUuid(ServerWorld world, UUID uuid) {
		if (uuid == null) {
			return false;
		}
		return ScoreboardMatchRegistry.isMaidEntity(world.getEntity(uuid));
	}

	private static boolean isLunaticEntity(ServerWorld world, UUID uuid) {
		if (uuid == null) {
			return false;
		}
		net.minecraft.entity.Entity entity = world.getEntity(uuid);
		return entity instanceof MobEntity && ScoreboardMatchRegistry.isLunaticMaid((MobEntity) entity);
	}

	private static boolean isGodlikeEntity(ServerWorld world, UUID uuid) {
		if (uuid == null) {
			return false;
		}
		net.minecraft.entity.Entity entity = world.getEntity(uuid);
		return entity instanceof MobEntity && ScoreboardMatchRegistry.isGodlikeMaid((MobEntity) entity);
	}

	private void spawnCelebrationEffects(ServerWorld world, boolean matchOver) {
		VenueBounds venue = findVenueBounds(world);
		Vec3d center = venue != null
				? venue.center.add(0.0, venue.isGiant ? 2.2 : 1.1, 0.0)
				: Vec3d.ofCenter(this.pos).add(0.0, 1.1, 0.0);
		double spread = venue != null && (venue.isGiant || this.isBadmintonMode()) ? 4.5 : 1.4;
		world.spawnParticles(net.minecraft.particle.ParticleTypes.FIREWORK,
				center.x, center.y, center.z, matchOver ? 42 : 18, spread, 0.9, spread, 0.08);
		world.spawnParticles(net.minecraft.particle.ParticleTypes.HAPPY_VILLAGER,
				this.pos.getX() + 0.5, this.pos.getY() + 1.1, this.pos.getZ() + 0.5,
				matchOver ? 24 : 10, 0.6, 0.5, 0.6, 0.04);
	}

	private void broadcastChatNearby(Text message) {
		if (!(this.world instanceof ServerWorld)) {
			return;
		}
		Box box = Box.of(Vec3d.ofCenter(this.pos), 28.0, 14.0, 28.0);
		for (PlayerEntity p : LoadedArea.entities(((ServerWorld) this.world), PlayerEntity.class, box, e -> !e.isSpectator())) {
			p.sendMessage(message, false);
		}
	}

	/**
	 * 双打回合击球顺序裁判（严格遵循 发球人 → 接发球人 → 发球人同伴 → 接发球人同伴 循环）。
	 * 返回 true 表示合法击球并推进轮次；返回 false 表示次序违例且已判对方得分。
	 */
	public boolean handleDoublesBallHit(io.github.hiroaaaa.ballsports.sport.pingpong.entity.PingPongBallEntity ball, UUID hitterUuid, boolean wasServe) {
		if (this.phase != PHASE_PLAYING || !this.doublesMode || hitterUuid == null || !isParticipant(hitterUuid)) {
			return true;
		}
		if (wasServe) {
			this.doublesExpectedHitterUuid = this.doublesReceiverUuid;
			sync();
			return true;
		}
		if (this.doublesExpectedHitterUuid != null && !hitterUuid.equals(this.doublesExpectedHitterUuid)) {
			int hitterSide = assignedSideSign(hitterUuid);
			broadcastNearby(Text.translatable("message.ballsports.scoreboard.doubles_order_fault",
					nameOf(hitterUuid), getDoublesExpectedHitterName()).formatted(Formatting.RED));
			if (hitterSide != 0) {
				awardPointBySideSign(ball != null ? ball.getUuid() : null, -hitterSide, "doubles_order");
			}
			return false;
		}
		if (hitterUuid.equals(this.doublesServerUuid)) {
			this.doublesExpectedHitterUuid = this.doublesReceiverUuid;
		} else if (hitterUuid.equals(this.doublesReceiverUuid)) {
			this.doublesExpectedHitterUuid = getPartnerUuid(this.doublesServerUuid);
		} else if (hitterUuid.equals(getPartnerUuid(this.doublesServerUuid))) {
			this.doublesExpectedHitterUuid = getPartnerUuid(this.doublesReceiverUuid);
		} else {
			this.doublesExpectedHitterUuid = this.doublesServerUuid;
		}
		sync();
		return true;
	}

	private void broadcastNearby(Text message) {
		if (!(this.world instanceof ServerWorld)) {
			return;
		}
		Box box = Box.of(Vec3d.ofCenter(this.pos), 28.0, 14.0, 28.0);
		for (PlayerEntity p : LoadedArea.entities(((ServerWorld) this.world), PlayerEntity.class, box, e -> !e.isSpectator())) {
			p.sendMessage(message, true);
		}
	}

	private void playTableSound(net.minecraft.sound.SoundEvent sound, float pitch) {
		playTableSound(sound, 0.75F, pitch);
	}

	private void playTableSound(net.minecraft.sound.SoundEvent sound, float volume, float pitch) {
		if (this.world != null && sound != null && Float.isFinite(volume) && Float.isFinite(pitch)) {
			float safeVol = Math.max(0.0F, Math.min(2.0F, volume));
			float safePitch = Math.max(0.5F, Math.min(2.0F, pitch));
			this.world.playSound(null, this.pos, sound, SoundCategory.BLOCKS, safeVol, safePitch);
		}
	}

	private static String safeStr(String s) {
		return s == null ? "" : s;
	}

	public void tickMatchBallOwnership(ServerWorld serverWorld) {
		if (isHockey()) {
			if (phase == PHASE_PLAYING && hockey != null && !hockey.start(this, true) && ++resumeTicks >= 200) resetMatch();
			return;
		}
		if (isSoccerMode()) {
			if (this.phase == PHASE_PLAYING && soccerBoardBridge != null) {
				if (this.soccerStatusSyncCooldown > 0) {
					this.soccerStatusSyncCooldown--;
				} else {
					this.soccerStatusSyncCooldown = 10;
					soccerBoardBridge.syncLiveStatus(serverWorld, this,
							this.soccerPitchCenter, this.soccerPitchAlongX, this.soccerPitchPreset);
				}
			}
			return;
		}
		if (isVolley() && isMatchActiveOrIntermission() && !volley.tick(serverWorld)) {
			resetMatch();
			return;
		}
		if (serverWorld == null || !isMatchActiveOrIntermission()) {
			return;
		}
		if (isBilliardsMode()) {
			if (this.billiardsTablePos == null || (serverWorld.isChunkLoaded(this.billiardsTablePos)
					&& (loadedBilliardsVenue() == null
					|| !loadedBilliardsVenue().ownsSeries(this.pos, this.matchSession)))) {
				resetMatch();
			}
			return;
		}
		if (this.matchBallSyncCooldown > 0) {
			this.matchBallSyncCooldown--;
			return;
		}
		this.matchBallSyncCooldown = 10;
		syncMatchBallOwnership(serverWorld);
	}

	/**
	 * 维护整场比赛单球配发上限与发球权切换防堆积：
	 * 1) 回收所有非当前发球手的多余/过期比赛专用球；
	 * 2) 当前发球手在无场上活球且未自带普通球时维持最多 1 颗带本场标记的比赛专用球。
	 */
	public void syncMatchBallOwnership(ServerWorld serverWorld) {
		if (isBilliardsMode() || serverWorld == null || !isMatchActiveOrIntermission() || this.matchSession == null) {
			return;
		}
		if (isVolley() && (phase!=PHASE_PLAYING || serverWorld.getTime() < volley.pauseUntil)) return;
		Item expectedItem = isVolley() ? ModItems.VOLLEYBALL : this.isBadmintonMode() ? ModItems.SHUTTLECOCK : ModItems.PINGPONG_BALL;
		Box venueBox = buildVenueMatchCleanupBox(serverWorld);
		boolean liveMatchBallInVenue = isVolley() ? volley.live != null : hasLiveMatchProjectile(serverWorld, venueBox);
		LivingEntity currentServer = resolveCurrentServerEntity(serverWorld);
		UUID serverUuid = currentServer != null ? currentServer.getUuid() : null;
		int serverKeepCap = liveMatchBallInVenue ? 0 : 1;

		List<UUID> participants = new ArrayList<UUID>();
		collectParticipantUuids(participants);
		for (int i = 0; i < participants.size(); i++) {
			UUID uid = participants.get(i);
			Entity ent = resolveLoadedParticipantEntity(serverWorld, uid);
			if (ent instanceof LivingEntity) {
				int maxKeep = (serverUuid != null && serverUuid.equals(uid)) ? serverKeepCap : 0;
				try {
					ScoreboardMatchRegistry.reclaimEntityMatchBalls(
							(LivingEntity) ent, this.pos, this.matchSession, false, maxKeep);
				} catch (Throwable err) {
					io.github.hiroaaaa.ballsports.BallSportsMod.LOGGER.warn("[judge] 忽略参赛者回收异常: {}", err.toString());
				}
			}
		}
		// Reclaim stray balls from nearby non-participant players in the venue box (non-participants
		// outside the venue are already cleaned every 10 ticks by BallSportsMod's single server loop).
		for (ServerPlayerEntity p : LoadedArea.entities(serverWorld, ServerPlayerEntity.class, venueBox,
				pl -> pl != null && pl.isAlive() && !pl.isSpectator())) {
			int maxKeep = (serverUuid != null && serverUuid.equals(p.getUuid())) ? serverKeepCap : 0;
			MatchBallHelper.reclaimPlayerMatchBalls(p, this.pos, this.matchSession, false, maxKeep);
		}
		try {
			ScoreboardMatchRegistry.reclaimNearbyMaidsInBox(
					serverWorld, venueBox, this.pos, this.matchSession, false,
					liveMatchBallInVenue ? null : serverUuid);
		} catch (Throwable err) {
			io.github.hiroaaaa.ballsports.BallSportsMod.LOGGER.warn("[judge] 忽略场地女仆清理异常: {}", err.toString());
		}

		boolean shouldSupply = (this.phase == PHASE_PLAYING)
				|| (this.phase == PHASE_INTERMISSION && this.intermissionReason == MatchIntermissionReason.MATCH_START_PREP);
		if (shouldSupply && !liveMatchBallInVenue && currentServer != null && currentServer.isAlive()) {
			try {
				int curCount = ScoreboardMatchRegistry.countMatchBallsForSession(currentServer, this.pos, this.matchSession);
				if (curCount == 0 && (isVolley()
						|| !ScoreboardMatchRegistry.hasAnyNormalBallInHandsOrMaid(currentServer, expectedItem))) {
					if (isVolley()) volley.reserve(currentServer);
					ItemStack matchBall = MatchBallHelper.createMatchBall(expectedItem, 1, this.pos, this.matchSession);
					boolean given = ScoreboardMatchRegistry.giveMatchBallToParticipant(currentServer, matchBall);
					if (isVolley() && currentServer instanceof ServerPlayerEntity) {
						((ServerPlayerEntity)currentServer).sendMessage(Text.translatable(given ? "volley.turn" : "volley.clear_slot"),true);
					}
				}
			} catch (Throwable err) {
				io.github.hiroaaaa.ballsports.BallSportsMod.LOGGER.warn("[judge] 忽略配球异常: {}", err.toString());
			}
		}
	}

	/**
	 * 全退出路径主动回收本场发放的所有比赛专用球（玩家含指针、女仆含背包、场上活球、地面掉落物），
	 * 严格忽略不带比赛专用标记的玩家普通球。
	 */
	public void reclaimAllMatchBalls(ServerWorld serverWorld) {
		reclaimAllMatchBalls(serverWorld, false);
	}

	private void reclaimAllMatchBalls(ServerWorld serverWorld, boolean unloadingChunk) {
		if (isVolley() && !unloadingChunk) volley.close(serverWorld);
		if (serverWorld == null || isBilliardsMode() || hasTeamLineup()) {
			return;
		}
		if (serverWorld.getServer() != null) {
			for (ServerPlayerEntity p : serverWorld.getServer().getPlayerManager().getPlayerList()) {
				MatchBallHelper.reclaimPlayerMatchBalls(p, this.pos, this.matchSession, false, 0);
			}
		}
		List<UUID> participants = new ArrayList<UUID>();
		collectParticipantUuids(participants);
		for (int i = 0; i < participants.size(); i++) {
			UUID uid = participants.get(i);
			Entity ent = resolveLoadedParticipantEntity(serverWorld, uid);
			if (ent instanceof LivingEntity) {
				ScoreboardMatchRegistry.reclaimEntityMatchBalls(
						(LivingEntity) ent, this.pos, this.matchSession, false, 0);
			}
		}
		if (unloadingChunk) {
			return;
		}
		Box venueBox = buildVenueMatchCleanupBox(serverWorld);
		ScoreboardMatchRegistry.reclaimNearbyMaidsInBox(
				serverWorld, venueBox, this.pos, this.matchSession, false, null);
		if (isVolley()) {
			for (ItemEntity drop : LoadedArea.entities(serverWorld, ItemEntity.class, venueBox,
					d -> MatchBallHelper.matchesSession(d.getStack(), pos, matchSession))) drop.discard();
			return;
		}
		List<ShuttlecockEntity> shuttles = LoadedArea.entities(serverWorld,
				ShuttlecockEntity.class, venueBox,
				s -> s != null && !s.isRemoved() && (s.isMatchBall() || this.pos.equals(s.getMatchBoardPos())));
		for (int i = 0; i < shuttles.size(); i++) {
			ShuttlecockEntity s = shuttles.get(i);
			if (s.isMatchBall()) {
				s.discard();
			}
		}
		List<PingPongBallEntity> balls = LoadedArea.entities(serverWorld,
				PingPongBallEntity.class, venueBox,
				b -> b != null && !b.isRemoved() && (b.isMatchBall() || this.pos.equals(b.getMatchBoardPos())));
		for (int i = 0; i < balls.size(); i++) {
			PingPongBallEntity b = balls.get(i);
			if (b.isMatchBall()) {
				b.discard();
			}
		}
		List<ItemEntity> drops = LoadedArea.entities(serverWorld,
				ItemEntity.class, venueBox, d -> MatchBallHelper.isMatchBall(d.getStack()));
		for (int i = 0; i < drops.size(); i++) {
			MatchBallHelper.discardIfMatchBallItemEntity(drops.get(i));
		}
	}

	private void reclaimParticipantUidMatchBalls(ServerWorld serverWorld, UUID uid, int maxKeep) {
		if (isBilliardsMode()) {
			return;
		}
		Entity ent = resolveLoadedParticipantEntity(serverWorld, uid);
		if (ent instanceof LivingEntity) {
			ScoreboardMatchRegistry.reclaimEntityMatchBalls(
					(LivingEntity) ent, this.pos, this.matchSession, false, maxKeep);
		}
	}

	private static Entity resolveLoadedParticipantEntity(ServerWorld serverWorld, UUID uid) {
		if (serverWorld == null || uid == null) {
			return null;
		}
		if (serverWorld.getServer() != null) {
			ServerPlayerEntity p = serverWorld.getServer().getPlayerManager().getPlayer(uid);
			if (p != null) {
				return p;
			}
		}
		return serverWorld.getEntity(uid);
	}

	private void collectParticipantUuids(List<UUID> out) {
		if (this.isNoRulesMode()) {
			out.addAll(this.noRulesTeamA);
			out.addAll(this.noRulesTeamB);
			return;
		}
		if (this.participantA != null) {
			out.add(this.participantA);
		}
		if (this.participantB != null) {
			out.add(this.participantB);
		}
		if (this.doublesMode) {
			if (this.participantA2 != null) {
				out.add(this.participantA2);
			}
			if (this.participantB2 != null) {
				out.add(this.participantB2);
			}
		}
	}

	private Box buildVenueMatchCleanupBox(ServerWorld serverWorld) {
		VenueBounds venue = findVenueBounds(serverWorld);
		Vec3d center = venue != null ? venue.center : Vec3d.ofCenter(this.pos);
		double rx = venue != null ? venue.halfAlong + 28.0 : 32.0;
		double rz = venue != null ? venue.halfAcross + 24.0 : 32.0;
		return Box.of(center, rx * 2.0, 96.0, rz * 2.0);
	}

	private boolean hasLiveMatchProjectile(ServerWorld serverWorld, Box venueBox) {
		List<ShuttlecockEntity> shuttles = LoadedArea.entities(serverWorld,
				ShuttlecockEntity.class, venueBox,
				s -> s != null && !s.isRemoved()
						&& (s.isMatchBall() || (!s.isPointEnded() && !s.isReturning())));
		if (!shuttles.isEmpty()) {
			return true;
		}
		List<PingPongBallEntity> balls = LoadedArea.entities(serverWorld,
				PingPongBallEntity.class, venueBox,
				b -> b != null && !b.isRemoved()
						&& (b.isMatchBall() || (!b.isPointEnded() && !b.isReturning())));
		return !balls.isEmpty();
	}

	private void sync() {
		this.markDirty();
		if (this.world != null && !this.world.isClient && this.world.isChunkLoaded(this.pos)) {
			io.github.hiroaaaa.ballsports.core.BlockEntitySync.send(this);
		}
	}
}
