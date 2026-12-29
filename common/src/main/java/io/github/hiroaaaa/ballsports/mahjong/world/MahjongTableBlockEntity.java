package io.github.hiroaaaa.ballsports.mahjong.world;

import io.github.hiroaaaa.ballsports.core.util.BlockEntityRenderBounds;
import io.github.hiroaaaa.ballsports.core.util.LoadedArea;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.MahjongMode;
import io.github.hiroaaaa.ballsports.mahjong.core.skill.*;
import io.github.hiroaaaa.ballsports.core.util.SeatSpace;
import io.github.hiroaaaa.ballsports.core.match.MaidNewVoice;
import io.github.hiroaaaa.ballsports.core.match.MaidSpeech;
import io.github.hiroaaaa.ballsports.core.match.MaidVoiceRules;
import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;
import io.github.hiroaaaa.ballsports.core.registry.ModBlocks;
import io.github.hiroaaaa.ballsports.core.registry.ModEntities;
import io.github.hiroaaaa.ballsports.mahjong.core.ai.AIDifficulty;
import io.github.hiroaaaa.ballsports.mahjong.core.ai.HeuristicAI;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.GamePhase;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.GameResult;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.MahjongGame;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.MahjongRule;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.MahjongRuleSettings;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.MahjongSeatAccess;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.rules.HongKongRule;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.rules.McrRule;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.rules.RiichiRule;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.rules.SichuanRule;
import io.github.hiroaaaa.ballsports.mahjong.core.model.ActionType;
import io.github.hiroaaaa.ballsports.mahjong.core.model.Meld;
import io.github.hiroaaaa.ballsports.mahjong.core.model.PlayerAction;
import io.github.hiroaaaa.ballsports.mahjong.core.model.PlayerHand;
import io.github.hiroaaaa.ballsports.mahjong.core.wagering.MahjongWageringSession;
import io.github.hiroaaaa.ballsports.mahjong.core.wagering.WageringFoldDistribution;
import io.github.hiroaaaa.ballsports.mahjong.core.wagering.WageringItemEntry;
import io.github.hiroaaaa.ballsports.mahjong.core.wagering.WageringLoanLedger;
import io.github.hiroaaaa.ballsports.mahjong.core.wagering.WageringMatchSettlement;
import io.github.hiroaaaa.ballsports.mahjong.core.wagering.WageringMode;
import io.github.hiroaaaa.ballsports.mahjong.core.wagering.WageringSeatRole;
import io.github.hiroaaaa.ballsports.mahjong.core.wagering.WageringStackSplitter;
import io.github.hiroaaaa.ballsports.mahjong.core.wagering.WageringValidationResult;
import io.github.hiroaaaa.ballsports.mahjong.network.C2SMahjongActionPacket;
import io.github.hiroaaaa.ballsports.mahjong.network.MahjongClientView;
import io.github.hiroaaaa.ballsports.mahjong.network.MahjongNetwork;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;
import net.minecraft.network.packet.Packet;
import net.minecraft.network.listener.ClientPlayPacketListener;
import net.minecraft.network.packet.s2c.play.BlockEntityUpdateS2CPacket;
import net.minecraft.registry.Registries;
import net.minecraft.screen.SimpleNamedScreenHandlerFactory;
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
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 麻将桌服务端 BlockEntity：
 * - 持有纯 Java 核心状态机 MahjongGame 与 4 座位（真人/女仆/虚拟 AI 补位）；
 * - 服务端 Tick 按 10..18 ticks 自然节奏推进 AI，并处理玩家掉线/离座防卡死；
 * - 所有状态变更后向周围 32 格玩家下发按座位严格裁剪的防透视同步包。
 */
public class MahjongTableBlockEntity extends BlockEntity {
    private final io.github.hiroaaaa.ballsports.core.util.PausedTables.Slot parked =
            new io.github.hiroaaaa.ballsports.core.util.PausedTables.Slot();
    public final io.github.hiroaaaa.ballsports.core.util.TablePause pause =
            new io.github.hiroaaaa.ballsports.core.util.TablePause();


    private static final int AI_MIN_THINK_TICKS = 10;
    private static final int AI_MAX_THINK_TICKS = 18;
    private static final int AI_SETUP_THINK_TICKS = 4;
    private static final int AUTO_DISCARD_DELAY_TICKS = 10;
    private static final int HUMAN_OFFLINE_FALLBACK_TICKS = 20 * 25;

    private static final Set<MahjongTableBlockEntity> SERVER_TABLES = ConcurrentHashMap.newKeySet();

    public static void onWorldUnload(ServerWorld world) {
        if (world == null) {
            return;
        }
        SERVER_TABLES.removeIf(t -> t == null || t.isRemoved() || t.getWorld() == world);
    }

    public static void onServerStopping() {
        SERVER_TABLES.clear();
    }
    private boolean initializedFromNbt = false;

    private final HeuristicAI ai = new HeuristicAI();
    private final Random random = new Random();

    private final MahjongSkill[] chosenSkills = {MahjongSkill.RANDOM, MahjongSkill.RANDOM,
        MahjongSkill.RANDOM, MahjongSkill.RANDOM};
    private String ruleId = "sichuan";
    private MahjongRuleSettings ruleSettings = MahjongRuleSettings.defaults();
    private int hkMinFan = ruleSettings.getHkMinFan();
    private AIDifficulty aiDifficulty = ruleSettings.getAiDifficulty();
    private MahjongGame game;

    private final UUID[] seatOccupants = new UUID[4];
    private final String[] seatNames = new String[4];
    private final MaidNewVoice.Tracker spiritVoiceTracker = new MaidNewVoice.Tracker();
    private long lastVoicedVfxSeq = 0L;
    private final List<PendingMaidVoice> pendingMaidVoices = new ArrayList<PendingMaidVoice>();
    private final boolean[] seatIsHuman = new boolean[4];

    private static final class PendingMaidVoice {
        final String slot;
        final int seat;
        final long playAtTick;

        PendingMaidVoice(String slot, int seat, long playAtTick) {
            this.slot = slot;
            this.seat = seat;
            this.playAtTick = playAtTick;
        }
    }
    private final int[] seatEntityIds = new int[]{-1, -1, -1, -1};
    /** Bitmask of empty seats temporarily piloted by entity-free virtual AI during an active match. */
    private int virtualAiMask = 0;
    private UUID hostUuid;
    private final List<UUID> humanJoinOrder = new ArrayList<UUID>();

    private static final int ANIM_SHUFFLE_EMPTY_TICKS = 16;
    private static final int ANIM_SHUFFLE_FULL_TICKS = 32;
    private static final int ANIM_WALL_TICKS = 34;
    private static final int ANIM_DICE_TICKS = 26;
    private static final int ANIM_DEAL_TICKS = 18;

    private int dealerSeat = 0;
    private int prevalentWind = 27;
    private int honba = 0;
    private int aiThinkCooldown = 0;
    private int idleWaitTicks = 0;
    private int syncDirtyTicks = 0;
    private int catchupCheckTicks = 9;
    private int syncStateVersion = 1;
    private final Map<UUID, Integer> syncedPlayerVersions = new HashMap<UUID, Integer>();

    private TableAnimState animState = TableAnimState.IDLE;
    private int animElapsedTicks = 0;
    private int animDurationTicks = 1;
    private int dice1 = 1;
    private int dice2 = 1;
    private int animTriggerSeat = -1;
    private int actionEventSeq = 0;
    private int lastEventTypeOrdinal = -1;
    private final int[] riichiDiscardIndices = new int[]{-1, -1, -1, -1};
    private final int[] hoveredHandIndices = new int[]{-1, -1, -1, -1};
    private final int[] autoDiscardDelayTicks = new int[4];
    private final boolean[] seatTenpai = new boolean[4];
    // 仅在服务端内存中用于判定“换听”，绝不序列化或写入任何网络包
    private final int[] seatWaitHash = new int[4];
    private int publicNoticeSeq = 0;
    private int publicNoticeKind = MahjongClientView.NOTICE_NONE;
    private int publicNoticeSeat = -1;
    private final int[] privateNoticeSeq = new int[4];
    private final int[] privateNoticeKind = new int[4];
    private PlayerAction plannedAiDiscard = null;
    private int plannedAiSeat = -1;
    private boolean preLiftTriggeredForTurn = false;
    private int postLoadMaidGraceTicks = 0;
    private int seatReconcileTicker = 0;

    private final MahjongWageringSession wageringSession = new MahjongWageringSession();
    @SuppressWarnings("unchecked")
    private final List<ItemStack>[] realSeatEscrow = new List[4];
    private final List<ItemStack> realSharedPot = new ArrayList<ItemStack>();
    private final UUID[] wageringSeatUuids = new UUID[4];
    private ItemStack benchmarkDisplayStack = ItemStack.EMPTY;
    private int wageringLastBroadcastSec = -1;
    private String lastWageringBanner = "";

    public MahjongTableBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlocks.MAHJONG_TABLE_BLOCK_ENTITY, pos, state);
        for (int s = 0; s < 4; s++) {
            realSeatEscrow[s] = new ArrayList<ItemStack>();
        }
        rebuildGame();
    }

    @Override
    public void setWorld(World world) {
        super.setWorld(world);
        if (world != null && !world.isClient) {
            SERVER_TABLES.add(this);
            if (!initializedFromNbt) {
                ruleSettings = new MahjongRuleSettings(
                    ruleSettings.getDealerRule(),
                    ruleSettings.isAllowTenpaiChange(),
                    ruleSettings.getHkMinFan(),
                    ruleSettings.isSichuanExchangeTiles(),
                    ruleSettings.getAiDifficulty(),
                    io.github.hiroaaaa.ballsports.core.match.BallSportsMatchConfig.isMahjongDefaultMuteMaidVoice(),
                    io.github.hiroaaaa.ballsports.core.match.BallSportsMatchConfig.isMahjongDefaultHideSpectatorHands(),
                    io.github.hiroaaaa.ballsports.core.match.BallSportsMatchConfig.getMahjongAiActionSpeedPercent(),
                    io.github.hiroaaaa.ballsports.core.match.BallSportsMatchConfig.isMahjongWageringEnabled(),
                    io.github.hiroaaaa.ballsports.core.match.BallSportsMatchConfig.getMahjongScoreMultiplierPercent(),
                    io.github.hiroaaaa.ballsports.core.match.BallSportsMatchConfig.isMahjongMcrEightFanMin()
                );
                if (this.game != null) {
                    this.game.setRuleSettings(ruleSettings);
                }
            }
        }
    }

    @Override
    public void markRemoved() {
        if (pause.paused()) {
            initializedFromNbt = true;
            syncedPlayerVersions.clear();
            parked.park(this);
        }
        SERVER_TABLES.remove(this);
        super.markRemoved();
    }

    public static void propagateGlobalDefaultsToAll(net.minecraft.server.MinecraftServer server, String changedRuleId) {
        if (server == null || changedRuleId == null) {
            return;
        }
        int globalSpeed = io.github.hiroaaaa.ballsports.core.match.BallSportsMatchConfig.getMahjongAiActionSpeedPercent();
        boolean globalMute = io.github.hiroaaaa.ballsports.core.match.BallSportsMatchConfig.isMahjongDefaultMuteMaidVoice();
        boolean globalHide = io.github.hiroaaaa.ballsports.core.match.BallSportsMatchConfig.isMahjongDefaultHideSpectatorHands();
        boolean globalWager = io.github.hiroaaaa.ballsports.core.match.BallSportsMatchConfig.isMahjongWageringEnabled();
        int globalScoreMult = io.github.hiroaaaa.ballsports.core.match.BallSportsMatchConfig.getMahjongScoreMultiplierPercent();
        boolean globalMcrEight = io.github.hiroaaaa.ballsports.core.match.BallSportsMatchConfig.isMahjongMcrEightFanMin();
        boolean updateSpeed = io.github.hiroaaaa.ballsports.core.match.BallSportsMatchConfig.RULE_MAHJONG_AI_SPEED_PERCENT.equals(changedRuleId);
        boolean updateMute = io.github.hiroaaaa.ballsports.core.match.BallSportsMatchConfig.RULE_MAHJONG_MUTE_MAID_VOICE.equals(changedRuleId);
        boolean updateHide = io.github.hiroaaaa.ballsports.core.match.BallSportsMatchConfig.RULE_MAHJONG_HIDE_SPECTATOR_HANDS.equals(changedRuleId);
        boolean updateWager = io.github.hiroaaaa.ballsports.core.match.BallSportsMatchConfig.RULE_MAHJONG_WAGERING_ENABLED.equals(changedRuleId);
        boolean updateScoreMult = io.github.hiroaaaa.ballsports.core.match.BallSportsMatchConfig.RULE_MAHJONG_SCORE_MULTIPLIER_PERCENT.equals(changedRuleId);
        boolean updateMcrEight = io.github.hiroaaaa.ballsports.core.match.BallSportsMatchConfig.RULE_MAHJONG_MCR_EIGHT_FAN_MIN.equals(changedRuleId);
        if (!updateSpeed && !updateMute && !updateHide && !updateWager && !updateScoreMult && !updateMcrEight) {
            return;
        }
        for (MahjongTableBlockEntity table : SERVER_TABLES) {
            if (table.isRemoved() || !(table.getWorld() instanceof ServerWorld)) {
                continue;
            }
            boolean idleOrBetween = table.game == null || table.game.getPhase() == GamePhase.INIT || table.game.isRoundOver();
            MahjongRuleSettings next = table.ruleSettings;
            if (updateSpeed) {
                next = next.withAiActionSpeedPercent(globalSpeed);
            }
            if (updateMute) {
                next = next.withMuteMaidVoice(globalMute);
            }
            if (updateHide) {
                next = next.withHideHandsFromSpectators(globalHide);
            }
            if (updateWager && !table.wageringSession.isMatchActive()) {
                next = next.withWageringEnabled(globalWager);
            }
            if (updateScoreMult && idleOrBetween) {
                next = next.withScoreMultiplierPercent(globalScoreMult);
            }
            if (updateMcrEight && idleOrBetween) {
                next = next.withMcrEightFanMinimum(globalMcrEight);
            }
            table.ruleSettings = next;
            if (table.game != null) {
                table.game.setRuleSettings(next);
            }
            if (updateMute) {
                table.applyMaidVoiceMuteStates();
            }
            table.markDirtyAndSync(false, null);
        }
    }

    private MahjongRule createRule() {
        if (MahjongMode.isRiichi(ruleId)) {
            return new RiichiRule("spirit_riichi".equals(ruleId));
        }
        if ("guobiao".equals(ruleId)) {
            return new McrRule();
        }
        if ("hk".equals(ruleId)) {
            return new HongKongRule(hkMinFan, 8);
        }
        return new SichuanRule();
    }

    private void rebuildGame() {
        long prevSeq = this.game != null ? this.game.getNextVfxSeq() : 1L;
        this.hkMinFan = ruleSettings.getHkMinFan();
        this.aiDifficulty = ruleSettings.getAiDifficulty();
        this.game = new MahjongGame(createRule(), ruleSettings);
        this.game.setNextVfxSeq(prevSeq);
        if (game.skills() != null) {
            for (int s = 0; s < 4; s++) game.skills().select(s, chosenSkills[s]);
        }
    }

    public MahjongRuleSettings getRuleSettings() {
        return ruleSettings;
    }

    public MahjongGame getGame() {
        return game;
    }

    public String getRuleId() {
        return ruleId;
    }

    public int getHkMinFan() {
        return hkMinFan;
    }

    public AIDifficulty getAiDifficulty() {
        return aiDifficulty;
    }

    public TableAnimState getAnimState() {
        return animState;
    }

    public int getAnimElapsedTicks() {
        return animElapsedTicks;
    }

    public int getAnimDurationTicks() {
        return animDurationTicks;
    }

    public int getDice1() {
        return dice1;
    }

    public int getDice2() {
        return dice2;
    }

    public int getAnimTriggerSeat() {
        return animTriggerSeat;
    }

    public int getActionEventSeq() {
        return actionEventSeq;
    }

    public int getLastEventTypeOrdinal() {
        return lastEventTypeOrdinal;
    }

    public int[] getRiichiDiscardIndices() {
        return riichiDiscardIndices;
    }

    public int[] getHoveredHandIndices() {
        return hoveredHandIndices;
    }

    public int getSyncStateVersion() {
        return syncStateVersion;
    }

    public void markPlayerSynced(UUID uuid, int version) {
        if (uuid != null) {
            syncedPlayerVersions.put(uuid, Integer.valueOf(version));
        }
    }

    public boolean[] getSeatTenpaiFlags() {
        return seatTenpai;
    }

    public int getPublicNoticeSeq() {
        return publicNoticeSeq;
    }

    public int getPublicNoticeKind() {
        return publicNoticeKind;
    }

    public int getPublicNoticeSeat() {
        return publicNoticeSeat;
    }

    public int getPrivateNoticeSeqFor(int viewerSeat) {
        return (viewerSeat >= 0 && viewerSeat < 4) ? privateNoticeSeq[viewerSeat] : 0;
    }

    public int getPrivateNoticeKindFor(int viewerSeat) {
        return (viewerSeat >= 0 && viewerSeat < 4) ? privateNoticeKind[viewerSeat] : MahjongClientView.NOTICE_NONE;
    }

    public MahjongWageringSession getWageringSession() {
        return wageringSession;
    }

    public String getLastWageringBanner() {
        return lastWageringBanner;
    }

    public boolean isWageringMatchActive() {
        return wageringSession.isMatchActive();
    }

    public boolean isWageringWindowActive() {
        return wageringSession.isWindowActive();
    }

    public boolean needsWagerConfirmation(int seat) {
        return wageringSession.needsConfirmation(seat);
    }

    public boolean isSeatHuman(int seat) {
        return seat >= 0 && seat < 4 && seatIsHuman[seat];
    }

    private boolean[] seatOccupiedMask() {
        boolean[] m = new boolean[4];
        for (int s = 0; s < 4; s++) m[s] = seatOccupants[s] != null;
        return m;
    }

    private boolean[] seatHumanMask() {
        boolean[] m = new boolean[4];
        for (int s = 0; s < 4; s++) m[s] = seatOccupants[s] != null && seatIsHuman[s];
        return m;
    }

    public int seatedHumanCount() {
        return MahjongSeatAccess.countSeatedHumans(seatOccupiedMask(), seatHumanMask());
    }

    public int seatedMaidCount() {
        return MahjongSeatAccess.countSeatedMaids(seatOccupiedMask(), seatHumanMask());
    }

    public boolean isAllFourMaids() {
        return MahjongSeatAccess.isAllFourMaids(seatOccupiedMask(), seatHumanMask());
    }

    public boolean canStartMatch() {
        return MahjongSeatAccess.canStart(seatOccupiedMask(), seatHumanMask(), animState.isAnimatingStart(), game.getPhase());
    }

    private void reconcileHost() {
        List<UUID> activeHumans = new ArrayList<UUID>(4);
        for (int s = 0; s < 4; s++) {
            if (seatOccupants[s] != null && seatIsHuman[s]) {
                activeHumans.add(seatOccupants[s]);
            }
        }
        humanJoinOrder.retainAll(activeHumans);
        for (int i = 0; i < activeHumans.size(); i++) {
            UUID id = activeHumans.get(i);
            if (!humanJoinOrder.contains(id)) {
                humanJoinOrder.add(id);
            }
        }
        if (hostUuid == null || !activeHumans.contains(hostUuid)) {
            hostUuid = humanJoinOrder.isEmpty() ? null : humanJoinOrder.get(0);
        }
    }

    public UUID getHostUuid() {
        return hostUuid;
    }

    /** When no human sits any nearby player manages the table; once any human sits only host/admin may control it. */
    public boolean canControlTable(ServerPlayerEntity player) {
        if (player == null) return false;
        boolean admin = player.isCreative() || player.hasPermissionLevel(2);
        boolean near = player.squaredDistanceTo(this.pos.getX() + 0.5D, this.pos.getY() + 0.5D, this.pos.getZ() + 0.5D) <= 64.0D;
        return MahjongSeatAccess.canControlTable(player.getUuid(), findSeatOf(player.getUuid()), this.hostUuid, admin, near,
            seatOccupiedMask(), seatHumanMask());
    }

    public boolean guardControl(ServerPlayerEntity player) {
        if (canControlTable(player)) return true;
        player.sendMessage(Text.translatable("message.ballsports.mahjong.host_only").formatted(Formatting.RED), true);
        return false;
    }

    public boolean isVirtualAiSeat(int seat) {
        return seat >= 0 && seat < 4 && (virtualAiMask & (1 << seat)) != 0 && seatOccupants[seat] == null;
    }

    public int getVirtualAiMask() {
        return virtualAiMask;
    }

    private void fillEmptySeatsWithVirtualAi() {
        int mask = 0;
        for (int s = 0; s < 4; s++) {
            if (seatOccupants[s] == null) {
                mask |= (1 << s);
            }
        }
        virtualAiMask = mask;
    }

    private void clearVirtualAi() {
        virtualAiMask = 0;
    }

    public boolean guardStart(ServerPlayerEntity player) {
        return guardControl(player);
    }

    public String getSeatDisplayName(int seat) {
        if (seat < 0 || seat >= 4) {
            return "";
        }
        if (seatOccupants[seat] != null && seatNames[seat] != null && !seatNames[seat].isEmpty()) {
            return seatNames[seat];
        }
        return "AI-" + windLabel(seat);
    }

    private static String windLabel(int seat) {
        switch (seat & 3) {
            case 0: return "东";
            case 1: return "南";
            case 2: return "西";
            default: return "北";
        }
    }

    public int findSeatOf(UUID uuid) {
        if (uuid == null) {
            return -1;
        }
        for (int s = 0; s < 4; s++) {
            if (uuid.equals(seatOccupants[s])) {
                return s;
            }
        }
        return -1;
    }

    /** 检查指定座位（0..3）是否已被真人玩家或车万女仆占用。 */
    public boolean isSeatOccupied(int seat) {
        if (seat < 0 || seat >= 4) {
            return false;
        }
        if (seatOccupants[seat] != null) {
            return true;
        }
        if (seatEntityIds[seat] >= 0 && this.world != null) {
            Entity seatEnt = this.world.getEntityById(seatEntityIds[seat]);
            if (seatEnt instanceof MahjongSeatEntity && seatEnt.isAlive() && seatEnt.hasPassengers()) {
                return true;
            }
        }
        return false;
    }

    /** 尝试让实体坐入指定的单个沙发位（occupied 时严禁抢座或顺延到空位，直接返回 -1）。 */
    public int trySeatAtSpecificSeat(LivingEntity entity, int targetSeat) {
        if (entity == null || this.world == null || this.world.isClient) {
            return -1;
        }
        int existing = findSeatOf(entity.getUuid());
        if (existing >= 0) {
            if (!LoadedArea.seat(world, entity, MahjongSeatEntity.seatWorldPos(pos, existing))) return -1;
            if (!(entity instanceof PlayerEntity) && !SeatSpace.clear(entity, pos, MahjongSeatEntity.seatWorldPos(pos, existing))) {
                leaveSeat(entity);
                return -1;
            }
            ensureMountedOnSeatEntity(entity, existing);
            if (isMountedOnSeatEntity(entity, existing)) {
                if (entity instanceof ServerPlayerEntity) {
                    updatePause(false);
                    MahjongNetwork.sendSyncToPlayer(this, (ServerPlayerEntity) entity, false);
                }
                return existing;
            }
            leaveSeat(entity);
            return -1;
        }
        if (targetSeat < 0 || targetSeat >= 4 || isSeatOccupied(targetSeat)) {
            return -1;
        }
        return bindEntityToSeat(entity, targetSeat);
    }

    /**
     * 通用实体入座接口（按坐标匹配最近空位，用于控制面板“入座”与一键邀请附近女仆）。
     */
    public int trySeatLivingEntity(LivingEntity entity, Vec3d hitPos) {
        if (entity == null || this.world == null || this.world.isClient) {
            return -1;
        }
        int existing = findSeatOf(entity.getUuid());
        if (existing >= 0) {
            if (!LoadedArea.seat(world, entity, MahjongSeatEntity.seatWorldPos(pos, existing))) return -1;
            if (!(entity instanceof PlayerEntity) && !SeatSpace.clear(entity, pos, MahjongSeatEntity.seatWorldPos(pos, existing))) {
                leaveSeat(entity);
                return -1;
            }
            ensureMountedOnSeatEntity(entity, existing);
            if (isMountedOnSeatEntity(entity, existing)) {
                if (entity instanceof ServerPlayerEntity) {
                    updatePause(false);
                    MahjongNetwork.sendSyncToPlayer(this, (ServerPlayerEntity) entity, false);
                }
                return existing;
            }
            leaveSeat(entity);
            return -1;
        }
        int bestSeat = findClosestEmptySeat(hitPos != null ? hitPos : entity.getPos());
        if (bestSeat < 0) {
            return -1;
        }
        return bindEntityToSeat(entity, bestSeat);
    }

    private int bindEntityToSeat(LivingEntity entity, int seat) {
        if (activeRound()) return -1;
        if (!LoadedArea.seat(world, entity, MahjongSeatEntity.seatWorldPos(pos, seat))) return -1;
        if (!(entity instanceof PlayerEntity) && !SeatSpace.clear(entity, pos, MahjongSeatEntity.seatWorldPos(pos, seat))) return -1;
        seatOccupants[seat] = entity.getUuid();
        seatIsHuman[seat] = (entity instanceof PlayerEntity);
        virtualAiMask &= ~(1 << seat);
        seatNames[seat] = seatIsHuman[seat]
            ? entity.getName().getString()
            : MahjongMaidBridge.tryGetDisplayName(entity);
        ensureMountedOnSeatEntity(entity, seat);
        if (!isMountedOnSeatEntity(entity, seat)) {
            leaveSeat(entity);
            return -1;
        }
        if (!seatIsHuman[seat]) {
            MahjongMaidBridge.notifySeated(entity, this.pos, seat);
            MahjongMaidBridge.trySetMaidVoiceMuted(entity, ruleSettings.isMuteMaidVoice());
        } else {
            humanJoinOrder.remove(entity.getUuid());
            humanJoinOrder.add(entity.getUuid());
        }
        reconcileHost();
        markDirtyAndSync(false, null);
        return seat;
    }

    private int findClosestEmptySeat(Vec3d refPos) {
        int best = -1;
        double bestDist = Double.MAX_VALUE;
        for (int s = 0; s < 4; s++) {
            if (isSeatOccupied(s)) {
                continue;
            }
            Vec3d sp = MahjongSeatEntity.seatWorldPos(this.pos, s);
            double d = sp.squaredDistanceTo(refPos);
            if (d < bestDist) {
                bestDist = d;
                best = s;
            }
        }
        return best;
    }

    private boolean isMountedOnSeatEntity(Entity entity, int seat) {
        if (!(entity != null && entity.getVehicle() instanceof MahjongSeatEntity)) {
            return false;
        }
        MahjongSeatEntity cur = (MahjongSeatEntity) entity.getVehicle();
        return this.pos.equals(cur.getTablePos()) && cur.getSeatIndex() == seat;
    }

    private void ensureMountedOnSeatEntity(LivingEntity entity, int seat) {
        if (!(this.world instanceof ServerWorld) || ModEntities.MAHJONG_SEAT == null) {
            return;
        }
        if (!LoadedArea.seat(world, entity, MahjongSeatEntity.seatWorldPos(pos, seat))) return;
        if (isMountedOnSeatEntity(entity, seat)) {
            MahjongSeatEntity cur = (MahjongSeatEntity) entity.getVehicle();
            seatEntityIds[seat] = cur.getId();
            return;
        }
        if (entity.hasVehicle()) {
            if (!(entity instanceof PlayerEntity)) return;
            entity.stopRiding();
        }
        Entity old = seatEntityIds[seat] >= 0 ? this.world.getEntityById(seatEntityIds[seat]) : null;
        if (old instanceof MahjongSeatEntity) {
            old.discard();
        }
        MahjongSeatEntity seatEntity = MahjongSeatEntity.create(ModEntities.MAHJONG_SEAT, this.world, this.pos, seat);
        if (!world.spawnEntity(seatEntity)) return;
        if (!(entity instanceof PlayerEntity))
            io.github.hiroaaaa.ballsports.sport.billiards.network.BilliardsMaidBridge.tryPrepareMaidForSeat((ServerWorld) world, entity.getUuid());
        if (!entity.startRiding(seatEntity, true)) {
            seatEntity.discard();
            return;
        }
        seatEntityIds[seat] = seatEntity.getId();
    }

    void onSeatEntityEmpty(int seat, int entityId) {
        if (seat < 0 || seat >= 4) {
            return;
        }
        if (seatEntityIds[seat] == entityId) {
            seatEntityIds[seat] = -1;
        }
    }

    private boolean activeRound() {
        return game != null && (game.getPhase() != GamePhase.INIT || animState.isAnimatingStart());
    }

    private boolean updatePause(boolean tick) {
        if (!activeRound()) return false;
        long now = world.getTime();
        int missing = io.github.hiroaaaa.ballsports.core.util.TablePause.missing(seatOccupants, 4, i -> seatIsHuman[i], i -> {
            ServerPlayerEntity p = world.getServer().getPlayerManager().getPlayer(seatOccupants[i]);
            return isMountedOnSeatEntity(p, i) && p.getWorld() == world && !p.isRemoved()
                    && p.isAlive() && !p.isDisconnected() && !p.isSpectator();
        });
        boolean changed = pause.update(missing, now, seatNames) >= 0;
        if (changed) {
            markDirtyAndSync(false, null);
            if (!pause.paused() && wageringSession.isWindowActive()) {
                for (int s = 0; s < 4; s++) if (seatIsHuman[s] && seatOccupants[s] != null
                        && wageringSession.needsConfirmation(s)) {
                    ServerPlayerEntity p = world.getServer().getPlayerManager().getPlayer(seatOccupants[s]);
                    if (p != null) openWageringScreenForPlayer(p);
                }
            }
        }
        if (changed || tick && pause.paused() && now % 40 == 0) {
            for (int i = 0; i < 4; i++) if (seatIsHuman[i] && seatOccupants[i] != null) {
                ServerPlayerEntity p = world.getServer().getPlayerManager().getPlayer(seatOccupants[i]);
                if (p != null && p.getWorld() == world && p.squaredDistanceTo(Vec3d.ofCenter(pos)) <= 64)
                    io.github.hiroaaaa.ballsports.core.util.TablePauseNotice.show(p, pause);
            }
        }
        return pause.paused();
    }

    void onOccupantDismounted(int seat, UUID uuid) {
        if (seat < 0 || seat >= 4) {
            return;
        }
        if (uuid != null && uuid.equals(seatOccupants[seat])) {
            if (activeRound() && (seatIsHuman[seat] || pause.paused())) {
                seatEntityIds[seat] = -1;
                updatePause(false);
                return;
            }
            game.cancelSkillSelect();
            boolean wasHuman = seatIsHuman[seat];
            if (!wasHuman && this.world instanceof ServerWorld) {
                Entity ent = ((ServerWorld) this.world).getEntity(uuid);
                MahjongMaidBridge.notifyDismounted(ent);
            }
            if (wasHuman && wageringSession.needsConfirmation(seat)) {
                executeSeatFold(seat, false);
            }
            seatOccupants[seat] = null;
            seatNames[seat] = null;
            seatIsHuman[seat] = false;
            seatEntityIds[seat] = -1;
            hoveredHandIndices[seat] = -1;
            autoDiscardDelayTicks[seat] = 0;
            game.clearAutoDiscard(seat);
            reconcileHost();
            markDirtyAndSync(false, null);
        }
    }

    public void leaveSeat(LivingEntity entity) {
        if (entity == null) {
            return;
        }
        int s = findSeatOf(entity.getUuid());
        if (s >= 0) {
            if (activeRound() && (seatIsHuman[s] || pause.paused())) {
                if (isMountedOnSeatEntity(entity, s)) entity.stopRiding();
                updatePause(false);
                return;
            }
            game.cancelSkillSelect();
            boolean wasHuman = seatIsHuman[s];
            if (wasHuman && wageringSession.needsConfirmation(s)) {
                executeSeatFold(s, false);
            }
            if (entity.getVehicle() instanceof MahjongSeatEntity) {
                entity.stopRiding();
            }
            if (!wasHuman) {
                MahjongMaidBridge.notifyDismounted(entity);
            }
            seatOccupants[s] = null;
            seatNames[s] = null;
            seatIsHuman[s] = false;
            seatEntityIds[s] = -1;
            hoveredHandIndices[s] = -1;
            autoDiscardDelayTicks[s] = 0;
            game.clearAutoDiscard(s);
            reconcileHost();
            markDirtyAndSync(false, null);
        }
    }

    public void dismountAllSeats() {
        dismountAllSeats(false);
    }

    public void dismountAllSeats(boolean safeStayInPlace) {
        pause.reset();
        if (this.world == null || this.world.isClient) {
            return;
        }
        game.cancelSkillSelect();
        ServerWorld sw = this.world instanceof ServerWorld ? (ServerWorld) this.world : null;
        for (int s = 0; s < 4; s++) {
            boolean wasHuman = seatIsHuman[s];
            UUID occupantUuid = seatOccupants[s];
            Entity seatEnt = seatEntityIds[s] >= 0 ? this.world.getEntityById(seatEntityIds[s]) : null;
            Entity rider = seatEnt != null ? seatEnt.getFirstPassenger() : null;
            if (!wasHuman && rider == null && occupantUuid != null && sw != null) {
                rider = sw.getEntity(occupantUuid);
            }

            if (safeStayInPlace) {
                Vec3d safePos = findSafeDismountPos(s);
                if (seatEnt instanceof MahjongSeatEntity) {
                    ((MahjongSeatEntity) seatEnt).suppressDismountCallback();
                }
                if (rider != null && rider.hasVehicle()) {
                    rider.stopRiding();
                }
                if (seatEnt != null) {
                    seatEnt.removeAllPassengers();
                    seatEnt.discard();
                }
                if (rider != null) {
                    rider.setVelocity(Vec3d.ZERO);
                    rider.fallDistance = 0.0F;
                    if (rider instanceof LivingEntity) {
                        ((LivingEntity) rider).requestTeleport(safePos.x, safePos.y, safePos.z);
                    } else {
                        rider.refreshPositionAndAngles(safePos.x, safePos.y, safePos.z, rider.getYaw(), rider.getPitch());
                    }
                    if (!wasHuman) {
                        MahjongMaidBridge.notifyTableBrokenLeave(rider, BlockPos.ofFloored(safePos));
                    }
                }
            } else {
                if (!wasHuman && rider != null) {
                    MahjongMaidBridge.notifyDismounted(rider);
                }
                if (seatEnt != null) {
                    seatEnt.removeAllPassengers();
                    seatEnt.discard();
                }
            }

            seatEntityIds[s] = -1;
            seatOccupants[s] = null;
            seatNames[s] = null;
            seatIsHuman[s] = false;
            hoveredHandIndices[s] = -1;
            autoDiscardDelayTicks[s] = 0;
            game.clearAutoDiscard(s);
        }
        clearVirtualAi();
        reconcileHost();
    }

    private Vec3d findSafeDismountPos(int seat) {
        int dx = 0;
        int dz = 0;
        int s = seat & 3;
        if (s == 0) {
            dz = 1;
        } else if (s == 1) {
            dx = 1;
        } else if (s == 2) {
            dz = -1;
        } else {
            dx = -1;
        }
        if (this.world != null) {
            BlockPos[] candidates = new BlockPos[] {
                this.pos.add(dx * 2, 0, dz * 2),
                this.pos.add(dx * 2, 1, dz * 2),
                this.pos.add(dx * 2, -1, dz * 2),
                this.pos.add(dx, 0, dz)
            };
            for (int i = 0; i < candidates.length; i++) {
                BlockPos c = candidates[i];
                if (this.world.isChunkLoaded(c) && !this.world.getBlockState(c.down()).getCollisionShape(this.world, c.down()).isEmpty()
                    && this.world.getBlockState(c).getCollisionShape(this.world, c).isEmpty()
                    && this.world.getBlockState(c.up()).getCollisionShape(this.world, c.up()).isEmpty()) {
                    return new Vec3d(c.getX() + 0.5D, c.getY() + 0.05D, c.getZ() + 0.5D);
                }
            }
        }
        Vec3d seatPos = MahjongSeatEntity.seatWorldPos(this.pos, s);
        return new Vec3d(seatPos.x, this.pos.getY() + 0.05D, seatPos.z);
    }

    public void openControlScreen(ServerPlayerEntity player) {
        MahjongNetwork.sendSyncToPlayer(this, player, true);
    }

    public void handleClientAction(ServerPlayerEntity player, C2SMahjongActionPacket packet) {
        if (this.world == null || this.world.isClient || player == null || !player.isAlive() || player.isSpectator()) {
            return;
        }
        int op = packet.getOperation();
        if (op != C2SMahjongActionPacket.OP_LEAVE
                && player.squaredDistanceTo(this.pos.getX() + 0.5D, this.pos.getY() + 0.5D, this.pos.getZ() + 0.5D) > 64.0D) {
            return;
        }
        if (updatePause(false) && op != C2SMahjongActionPacket.OP_LEAVE && op != C2SMahjongActionPacket.OP_SIT
                && op != C2SMahjongActionPacket.OP_FORCE_END_ROUND) return;
        if (game.getPhase() == GamePhase.SKILL_SELECT && op != C2SMahjongActionPacket.OP_SELECT_SKILL && op != C2SMahjongActionPacket.OP_SIT
                && op != C2SMahjongActionPacket.OP_LEAVE && op != C2SMahjongActionPacket.OP_FORCE_END_ROUND) return;
        switch (packet.getOperation()) {
            case C2SMahjongActionPacket.OP_SELECT_SKILL:
            case C2SMahjongActionPacket.OP_USE_SKILL:
                handleSkill(player, packet);
                break;
            case C2SMahjongActionPacket.OP_SIT:
                int sat = trySeatLivingEntity(player, player.getPos());
                if (sat < 0) {
                    player.sendMessage(Text.translatable("message.ballsports.mahjong.table_full").formatted(Formatting.RED), true);
                }
                MahjongNetwork.sendSyncToPlayer(this, player, true);
                break;
            case C2SMahjongActionPacket.OP_LEAVE:
                leaveSeat(player);
                break;
            case C2SMahjongActionPacket.OP_SET_RULE:
                if (guardControl(player)) {
                    setRuleConfig(packet);
                }
                break;
            case C2SMahjongActionPacket.OP_START_GAME:
                if (!guardStart(player) || animState.isAnimatingStart() || wageringSession.isWindowActive()) {
                    break;
                }
                if (game.getPhase() == GamePhase.INIT) {
                    triggerDiceStart(findSeatOf(player.getUuid()));
                } else if (game.isRoundOver()) {
                    if (ruleSettings.isWageringEnabled() && wageringSession.isMatchActive()) {
                        triggerNextRoundWithAnim(findSeatOf(player.getUuid()));
                    } else {
                        triggerDiceStart(findSeatOf(player.getUuid()));
                    }
                }
                break;
            case C2SMahjongActionPacket.OP_RESTART_GAME:
                if (!guardStart(player) || animState.isAnimatingStart() || wageringSession.isWindowActive()) {
                    break;
                }
                if (game.isRoundOver()) {
                    if (ruleSettings.isWageringEnabled() && !wageringSession.isMatchActive()) {
                        triggerDiceStart(findSeatOf(player.getUuid()));
                    } else {
                        triggerNextRoundWithAnim(findSeatOf(player.getUuid()));
                    }
                }
                break;
            case C2SMahjongActionPacket.OP_GAME_ACTION:
                handleGameAction(player, packet);
                break;
            case C2SMahjongActionPacket.OP_HOVER_TILE:
                handleHoverTile(player, packet.getHoverSlot());
                break;
            case C2SMahjongActionPacket.OP_INVITE_MAIDS:
                if (guardControl(player)) {
                    inviteNearbyMaids(player);
                }
                break;
            case C2SMahjongActionPacket.OP_DISMISS_MAIDS:
                if (guardControl(player)) {
                    dismissSeatedMaids(player);
                }
                break;
            case C2SMahjongActionPacket.OP_DECLARE_TENPAI:
                handleDeclareTenpai(player, packet.getDeclaredTenpaiTile());
                break;
            case C2SMahjongActionPacket.OP_FORCE_END_ROUND:
                if (pause.paused() || guardControl(player)) {
                    forceEndRound(player);
                }
                break;
            case C2SMahjongActionPacket.OP_WAGER_CONFIRM:
                handleWagerConfirm(player, packet);
                break;
            case C2SMahjongActionPacket.OP_WAGER_FOLD:
                handleWagerFold(player);
                break;
            case C2SMahjongActionPacket.OP_OPEN_WAGER_SCREEN:
                handleOpenWagerScreen(player);
                break;
            case C2SMahjongActionPacket.OP_TOGGLE_AUTO_DISCARD:
                handleToggleAutoDiscard(player);
                break;
            default:
                break;
        }
    }

    private void inviteNearbyMaids(ServerPlayerEntity requester) {
        if (!(this.world instanceof ServerWorld)) {
            return;
        }
        if (!MahjongMaidBridge.isMaidSupportAvailable()) {
            requester.sendMessage(Text.translatable("message.ballsports.mahjong.maid_unavailable").formatted(Formatting.YELLOW), true);
            return;
        }
        ServerWorld sw = (ServerWorld) this.world;
        Box area = new Box(this.pos).expand(12.0D);
        List<LivingEntity> candidates = LoadedArea.entities(sw,
            LivingEntity.class, area, e -> MahjongMaidBridge.tryCanInvite(e, requester));
        final double tx = this.pos.getX() + 0.5D;
        final double ty = this.pos.getY();
        final double tz = this.pos.getZ() + 0.5D;
        candidates.sort(Comparator.comparingDouble(e -> e.squaredDistanceTo(tx, ty, tz)));

        int invited = 0;
        for (LivingEntity maid : candidates) {
            if (trySeatLivingEntity(maid, maid.getPos()) >= 0) {
                invited++;
            } else {
                if (findClosestEmptySeat(maid.getPos()) >= 0)
                    requester.sendMessage(Text.translatable(SeatSpace.BLOCKED), true);
                break;
            }
        }
        if (invited > 0) {
            requester.sendMessage(Text.translatable("message.ballsports.mahjong.maids_invited", invited).formatted(Formatting.GREEN), true);
        } else if (candidates.isEmpty()) {
            boolean wrongTask = MahjongMaidBridge.tryHasNearbyWrongTaskMaid(sw, this.pos, requester);
            requester.sendMessage(Text.translatable(wrongTask
                    ? "message.ballsports.maid.wrong_task_hint"
                    : "message.ballsports.mahjong.no_nearby_maids").formatted(Formatting.YELLOW), true);
        } else {
            requester.sendMessage(Text.translatable("message.ballsports.mahjong.table_full").formatted(Formatting.RED), true);
        }
    }

    private void dismissSeatedMaids(ServerPlayerEntity requester) {
        if (!(this.world instanceof ServerWorld)) {
            return;
        }
        ServerWorld sw = (ServerWorld) this.world;
        int removed = 0;
        for (int s = 0; s < 4; s++) {
            if (seatOccupants[s] != null && !seatIsHuman[s]) {
                Entity ent = sw.getEntity(seatOccupants[s]);
                if (ent instanceof LivingEntity) {
                    leaveSeat((LivingEntity) ent);
                } else {
                    seatOccupants[s] = null;
                    seatNames[s] = null;
                    seatEntityIds[s] = -1;
                    hoveredHandIndices[s] = -1;
                    markDirtyAndSync(false, null);
                }
                removed++;
            }
        }
        if (removed > 0) {
            requester.sendMessage(Text.translatable("message.ballsports.mahjong.maids_dismissed", removed).formatted(Formatting.AQUA), true);
        }
    }

    private void handleHoverTile(ServerPlayerEntity player, int slotIndex) {
        int seat = findSeatOf(player.getUuid());
        if (seat < 0 || slotIndex < -1 || slotIndex > 13) {
            return;
        }
        if (hoveredHandIndices[seat] != slotIndex) {
            hoveredHandIndices[seat] = slotIndex;
            syncStateVersion++;
            MahjongNetwork.broadcastTableSync(this);
        }
    }

    private void setRuleConfig(C2SMahjongActionPacket packet) {
        boolean wagerActive = wageringSession.isMatchActive();
        if (game.getPhase() == GamePhase.INIT && wagerActive) {
            abortWageringMatch();
            wagerActive = false;
        }
        boolean idleOrBetween = (game.getPhase() == GamePhase.INIT || game.isRoundOver());
        boolean allowMatchRuleChange = idleOrBetween && !wagerActive;
        AIDifficulty nextDiff = this.aiDifficulty;
        try {
            if (packet.getAiDifficulty() != null && !packet.getAiDifficulty().isEmpty()) {
                nextDiff = AIDifficulty.valueOf(packet.getAiDifficulty());
            }
        } catch (IllegalArgumentException ignored) {
        }
        boolean nextWagering = wagerActive
            ? ruleSettings.isWageringEnabled()
            : packet.isWageringEnabled();
        MahjongRuleSettings nextSettings = new MahjongRuleSettings(
            MahjongRuleSettings.DealerRule.fromOrdinal(packet.getDealerRuleOrdinal()),
            packet.isAllowTenpaiChange(),
            allowMatchRuleChange ? packet.getHkMinFan() : ruleSettings.getHkMinFan(),
            allowMatchRuleChange ? packet.isSichuanExchangeTiles() : ruleSettings.isSichuanExchangeTiles(),
            nextDiff,
            packet.isMuteMaidVoice(),
            packet.isHideHandsFromSpectators(),
            packet.getAiActionSpeedPercent(),
            nextWagering,
            allowMatchRuleChange ? packet.getScoreMultiplierPercent() : ruleSettings.getScoreMultiplierPercent(),
            allowMatchRuleChange ? packet.isMcrEightFanMinimum() : ruleSettings.isMcrEightFanMinimum()
        );
        this.ruleSettings = nextSettings;
        this.aiDifficulty = nextSettings.getAiDifficulty();
        this.hkMinFan = nextSettings.getHkMinFan();
        if (allowMatchRuleChange) {
            String nextRuleId = packet.getRuleId();
            if ("sichuan".equals(nextRuleId) || MahjongMode.isRiichi(nextRuleId)
                || "guobiao".equals(nextRuleId) || "hk".equals(nextRuleId)) {
                this.ruleId = nextRuleId;
            }
            rebuildGame();
        } else {
            this.game.setRuleSettings(nextSettings);
        }
        applyMaidVoiceMuteStates();
        markDirtyAndSync(false, null);
    }

    /**
     * 强制安全中止当前牌局（用于卡局或重开），清空桌面手牌/牌河与动画计时器，
     * 严格保留全部已入座玩家与车万女仆的沙发座位绑定。
     */
    public void forceEndRound(ServerPlayerEntity requester) {
        if (this.world == null || this.world.isClient) {
            return;
        }
        if (requester != null) {
            if (requester.squaredDistanceTo(Vec3d.ofCenter(pos)) > 64) return;
            if (wageringSession.isMatchActive() && !requester.hasPermissionLevel(2)) {
                requester.sendMessage(Text.translatable("message.ballsports.mahjong.wager_no_force_end").formatted(Formatting.RED), true);
                return;
            }
            int hostSeat = hostUuid != null ? findSeatOf(hostUuid) : -1;
            boolean hostMounted = hostSeat >= 0 && this.world instanceof ServerWorld
                    && isMountedOnSeatEntity(((ServerWorld) this.world).getEntity(hostUuid), hostSeat);
            int reqSeat = findSeatOf(requester.getUuid());
            boolean reqMounted = reqSeat >= 0 && isMountedOnSeatEntity(requester, reqSeat);
            boolean allowed = canControlTable(requester)
                    || (pause.paused() && !hostMounted && reqMounted);
            if (!allowed) {
                return;
            }
        }
        boolean paused = pause.paused();
        pause.reset();
        if (wageringSession.isMatchActive()) {
            abortWageringMatch();
        }
        if (paused) {
            for (int i = 0; i < 4; i++) if (seatIsHuman[i] && seatOccupants[i] != null
                    && !isMountedOnSeatEntity(((ServerWorld) world).getEntity(seatOccupants[i]), i)) {
                seatOccupants[i] = null;
                seatNames[i] = null;
                seatIsHuman[i] = false;
                seatEntityIds[i] = -1;
            }
            reconcileHost();
        }
        if (!paused && game.getPhase() == GamePhase.INIT) {
            if (requester != null) {
                MahjongNetwork.sendSyncToPlayer(this, requester, false);
            }
            return;
        }
        game.cancelSkillSelect();
        dealerSeat = 0;
        prevalentWind = 27;
        honba = 0;
        plannedAiDiscard = null;
        plannedAiSeat = -1;
        preLiftTriggeredForTurn = false;
        aiThinkCooldown = 0;
        idleWaitTicks = 0;
        for (int i = 0; i < 4; i++) {
            riichiDiscardIndices[i] = -1;
            hoveredHandIndices[i] = -1;
            autoDiscardDelayTicks[i] = 0;
            seatTenpai[i] = false;
            seatWaitHash[i] = 0;
            privateNoticeKind[i] = MahjongClientView.NOTICE_NONE;
        }
        publicNoticeKind = MahjongClientView.NOTICE_NONE;
        publicNoticeSeat = -1;
        animState = TableAnimState.IDLE;
        animElapsedTicks = 0;
        animDurationTicks = 1;
        actionEventSeq++;
        lastEventTypeOrdinal = -1;
        clearVirtualAi();
        rebuildGame();
        applyMaidVoiceMuteStates();
        markDirtyAndSync(false, null);

        if (this.world instanceof ServerWorld) {
            Text msg = Text.translatable("message.ballsports.mahjong.force_ended").formatted(Formatting.GOLD);
            ServerWorld sw = (ServerWorld) this.world;
            double cx = this.pos.getX() + 0.5D;
            double cz = this.pos.getZ() + 0.5D;
            for (ServerPlayerEntity sp : sw.getPlayers()) {
                boolean isSeated = findSeatOf(sp.getUuid()) >= 0;
                double dSq = sp.squaredDistanceTo(cx, this.pos.getY() + 0.5D, cz);
                if (isSeated || dSq <= 576.0D) {
                    sp.sendMessage(msg, true);
                }
            }
        }
    }

    private void applyMaidVoiceMuteStates() {
        if (!(this.world instanceof ServerWorld) || !MahjongMaidBridge.isMaidSupportAvailable()) {
            return;
        }
        boolean mute = ruleSettings.isMuteMaidVoice();
        for (int s = 0; s < 4; s++) {
            Entity maid = findSeatedNonHumanEntity(s);
            if (maid != null) {
                MahjongMaidBridge.trySetMaidVoiceMuted(maid, mute);
            }
        }
    }

    private void handleDeclareTenpai(ServerPlayerEntity player, int tile) {
        if (animState.isAnimatingStart()) {
            MahjongNetwork.sendSyncToPlayer(this, player, false);
            return;
        }
        if (wageringSession.isWindowActive()) {
            player.sendMessage(Text.translatable("message.ballsports.mahjong.wager_wait_window").formatted(Formatting.YELLOW), true);
            MahjongNetwork.sendSyncToPlayer(this, player, false);
            return;
        }
        int seat = findSeatOf(player.getUuid());
        if (seat < 0) {
            player.sendMessage(Text.translatable("message.ballsports.mahjong.not_seated").formatted(Formatting.RED), true);
            return;
        }
        if (wageringSession.isSeatFolded(seat)) {
            player.sendMessage(Text.translatable("message.ballsports.mahjong.wager_folded_spectating").formatted(Formatting.RED), true);
            return;
        }
        boolean wasRiichi = game.isRiichi(seat);
        boolean wasOver = game.isRoundOver();
        MahjongGame.ActionResult res = game.applyLockedTenpaiDiscard(seat, tile);
        if (!res.isAccepted()) {
            if (res.getError() != null) {
                player.sendMessage(Text.literal(res.getError()).formatted(Formatting.RED), true);
            }
            MahjongNetwork.sendSyncToPlayer(this, player, false);
            return;
        }
        hoveredHandIndices[seat] = -1;
        if (seat == plannedAiSeat) {
            plannedAiDiscard = null;
            plannedAiSeat = -1;
        }
        updateTenpaiAndWaitTracking(seat, wasRiichi);
        triggerMaidActionReactions(seat, ActionType.DISCARD);
        actionEventSeq++;
        lastEventTypeOrdinal = ActionType.DISCARD.ordinal();
        playActionSound(ActionType.DISCARD);
        idleWaitTicks = 0;
        aiThinkCooldown = randomThinkDelay();
        if (!wasOver && game.isRoundOver()) {
            onRoundFinished();
        }
        markDirtyAndSync(false, null);
    }

    private boolean maidsMounted() {
        if (!(world instanceof ServerWorld)) return false;
        for (int i = 0; i < 4; i++) {
            if (!seatIsHuman[i] && seatOccupants[i] != null
                    && !isMountedOnSeatEntity(((ServerWorld) world).getEntity(seatOccupants[i]), i)) return false;
        }
        return true;
    }

    public void triggerDiceStart(int triggerSeat) {
        if (!maidsMounted()) return;
        if (animState.isAnimatingStart()) {
            return;
        }
        this.animTriggerSeat = triggerSeat;
        startNewRound();
    }

    public void triggerNextRoundWithAnim(int triggerSeat) {
        if (!maidsMounted()) return;
        if (animState.isAnimatingStart()) {
            return;
        }
        this.animTriggerSeat = triggerSeat;
        startNextRound();
    }

    private void beginOpeningMechanicalSequence(boolean hadPreviousTiles, boolean rollFreshDice) {
        if (rollFreshDice) {
            this.dice1 = 1 + random.nextInt(6);
            this.dice2 = 1 + random.nextInt(6);
        }
        this.plannedAiDiscard = null;
        this.plannedAiSeat = -1;
        this.preLiftTriggeredForTurn = false;
        for (int i = 0; i < 4; i++) {
            this.riichiDiscardIndices[i] = -1;
            this.hoveredHandIndices[i] = -1;
            this.autoDiscardDelayTicks[i] = 0;
            this.seatTenpai[i] = false;
            this.seatWaitHash[i] = 0;
            this.privateNoticeKind[i] = MahjongClientView.NOTICE_NONE;
        }
        this.publicNoticeKind = MahjongClientView.NOTICE_NONE;
        this.publicNoticeSeat = -1;
        this.animState = TableAnimState.SHUFFLING;
        this.animElapsedTicks = 0;
        this.animDurationTicks = hadPreviousTiles ? ANIM_SHUFFLE_FULL_TICKS : ANIM_SHUFFLE_EMPTY_TICKS;
        this.actionEventSeq++;
        this.lastEventTypeOrdinal = -1;
        playTableSound(SoundEvents.BLOCK_PISTON_EXTEND, 0.72F, 1.15F);
    }

    private boolean selectionSeatsValid() {
        if (!maidsMounted()) return false;
        for (int s = 0; s < 4; s++) {
            if (seatIsHuman[s] && !isMountedOnSeatEntity(((ServerWorld) world).getServer()
                    .getPlayerManager().getPlayer(seatOccupants[s]), s)) return false;
        }
        return true;
    }

    private List<UUID> collectHumanParticipantIds() {
        List<UUID> ids = new ArrayList<UUID>();
        for (int s = 0; s < 4; s++) {
            if (seatIsHuman[s] && seatOccupants[s] != null) {
                ids.add(seatOccupants[s]);
            }
        }
        return ids;
    }

    private void emitSpiritVoice(int seat, MaidNewVoice voice) {
        if (game.skills() == null || voice == null
                || !(world instanceof ServerWorld) || isVirtualAiSeat(seat)
                || seat < 0 || seat >= 4 || seatIsHuman[seat]) {
            return;
        }
        Entity actor = findSeatedMaidEntity(seat);
        if (actor == null) return;
        MaidNewVoice.emit((ServerWorld) world, actor, voice, spiritVoiceTracker, false, true, true,
                collectHumanParticipantIds());
    }

    private void tickPendingMaidVoices(ServerWorld sw) {
        if (pendingMaidVoices.isEmpty()) {
            return;
        }
        long now = sw.getTime();
        Iterator<PendingMaidVoice> it = pendingMaidVoices.iterator();
        while (it.hasNext()) {
            PendingMaidVoice pv = it.next();
            if (pv.playAtTick <= now) {
                it.remove();
                Entity maid = findSeatedMaidEntity(pv.seat);
                if (maid != null) {
                    net.minecraft.sound.SoundEvent sound = io.github.hiroaaaa.ballsports.core.registry.ModSounds.forMahjongVoiceSlot(pv.slot);
                    if (sound != null) {
                        MahjongMaidBridge.tryPlayMaidVoice(maid, sound, MahjongMaidBridge.MAHJONG_VOICE_RADIUS);
                    }
                }
            }
        }
    }

    private boolean flushVfxMaidVoices() {
        if (!(world instanceof ServerWorld) || !MahjongMaidBridge.isMaidSupportAvailable()) {
            return false;
        }
        List<io.github.hiroaaaa.ballsports.mahjong.core.vfx.MahjongVfxCatalog.VfxEvent> events = game.getRecentVfxEvents();
        if (events.isEmpty()) {
            return false;
        }
        long maxSeq = events.get(events.size() - 1).getSeq();
        if (maxSeq < lastVoicedVfxSeq) {
            lastVoicedVfxSeq = 0L;
        }
        Set<String> available = io.github.hiroaaaa.ballsports.core.registry.ModSounds.getRegisteredVoiceSlots().keySet();
        if (available.isEmpty()) {
            lastVoicedVfxSeq = maxSeq;
            return false;
        }
        long now = world.getTime();
        boolean voicedWin = false;
        for (int i = 0; i < events.size(); i++) {
            io.github.hiroaaaa.ballsports.mahjong.core.vfx.MahjongVfxCatalog.VfxEvent ev = events.get(i);
            if (ev.getSeq() <= lastVoicedVfxSeq) {
                continue;
            }
            lastVoicedVfxSeq = ev.getSeq();
            io.github.hiroaaaa.ballsports.mahjong.core.vfx.MahjongVfxCatalog.VfxType type = ev.getType();
            if (type == io.github.hiroaaaa.ballsports.mahjong.core.vfx.MahjongVfxCatalog.VfxType.TSUMO
                || type == io.github.hiroaaaa.ballsports.mahjong.core.vfx.MahjongVfxCatalog.VfxType.RON) {
                String baseSlot = io.github.hiroaaaa.ballsports.mahjong.core.vfx.MahjongVfxCatalog.resolveEventVoiceSlot(type, available);
                List<Integer> winMaidSeats = new ArrayList<Integer>(3);
                int start = (type == io.github.hiroaaaa.ballsports.mahjong.core.vfx.MahjongVfxCatalog.VfxType.RON
                    && ev.getSourceSeat() >= 0 && ev.getSourceSeat() < 4)
                    ? ((ev.getSourceSeat() + 1) & 3) : 0;
                for (int off = 0; off < 4; off++) {
                    int s = (start + off) & 3;
                    if (ev.hasActorSeatInMask(s) && findSeatedMaidEntity(s) != null) {
                        winMaidSeats.add(Integer.valueOf(s));
                    }
                }
                if (winMaidSeats.isEmpty() && findSeatedMaidEntity(ev.getActorSeat()) != null) {
                    winMaidSeats.add(Integer.valueOf(ev.getActorSeat()));
                }
                if (baseSlot != null && !winMaidSeats.isEmpty()) {
                    long lastCall = now;
                    for (int k = 0; k < winMaidSeats.size(); k++) {
                        int ws = winMaidSeats.get(k).intValue();
                        long at = now + k * 5L;
                        if (at <= now) {
                            Entity maid = findSeatedMaidEntity(ws);
                            net.minecraft.sound.SoundEvent sound = io.github.hiroaaaa.ballsports.core.registry.ModSounds.forMahjongVoiceSlot(baseSlot);
                            if (maid != null && sound != null) {
                                MahjongMaidBridge.tryPlayMaidVoice(maid, sound, MahjongMaidBridge.MAHJONG_VOICE_RADIUS);
                                voicedWin = true;
                            }
                        } else {
                            pendingMaidVoices.add(new PendingMaidVoice(baseSlot, ws, at));
                            voicedWin = true;
                        }
                        lastCall = at;
                    }
                    int primarySeat = ev.getActorSeat();
                    if (findSeatedMaidEntity(primarySeat) != null) {
                        String specialSlot = io.github.hiroaaaa.ballsports.mahjong.core.vfx.MahjongVfxCatalog
                            .resolveSpecialWinVoiceSlot(ev.getSpecialWinCallout(), available);
                        if (specialSlot != null) {
                            pendingMaidVoices.add(new PendingMaidVoice(specialSlot, primarySeat, lastCall + 13L));
                        }
                        String tierSlot = io.github.hiroaaaa.ballsports.mahjong.core.vfx.MahjongVfxCatalog
                            .resolveTierVoiceSlot(ev.getWinVoiceTier(), available);
                        if (tierSlot != null) {
                            long offset = specialSlot == null ? 14L
                                : (ev.getSpecialWinCallout() == io.github.hiroaaaa.ballsports.mahjong.core.vfx.MahjongVfxCatalog.SpecialWinCallout.RINSHAN ? 44L : 30L);
                            pendingMaidVoices.add(new PendingMaidVoice(tierSlot, primarySeat, lastCall + offset));
                        }
                    }
                }
                continue;
            }
            int actorSeat = ev.getActorSeat();
            Entity maid = findSeatedMaidEntity(actorSeat);
            if (maid == null) {
                continue;
            }
            List<String> slots = MahjongMaidBridge.resolveMaidVfxVoiceSlots(ev, available);
            for (int k = 0; k < slots.size(); k++) {
                net.minecraft.sound.SoundEvent sound = io.github.hiroaaaa.ballsports.core.registry.ModSounds.forMahjongVoiceSlot(slots.get(k));
                if (sound != null) {
                    MahjongMaidBridge.tryPlayMaidVoice(maid, sound, MahjongMaidBridge.MAHJONG_VOICE_RADIUS);
                }
            }
        }
        return voicedWin;
    }

    private void finishSelection(boolean hadPrev) {
        if (!selectionSeatsValid()) {
            game.cancelSkillSelect();
            markDirtyAndSync(false, null);
            return;
        }
        dealFirstHand(hadPrev, false);
        for (int s = 0; s < 4; s++) chosenSkills[s] = game.skills().skill(s);
        for (int s = 0; s < 4; s++) {
            if (!isVirtualAiSeat(s) && findSeatedNonHumanEntity(s) != null) {
                emitSpiritVoice(s, MaidNewVoice.SPIRIT_READY);
                break;
            }
        }
        markDirty();
    }

    public void startNewRound() {
        if (game.getPhase() == GamePhase.SKILL_SELECT) return;
        boolean hadPrev = (game.getPhase() != GamePhase.INIT);
        this.dice1 = 1 + random.nextInt(6);
        this.dice2 = 1 + random.nextInt(6);
        dealerSeat = ruleSettings.resolveNextDealerSeat(true, 0, this.dice1 + this.dice2, null);
        prevalentWind = 27;
        honba = 0;
        boolean resumingWager = wageringSession.isMatchActive();
        spiritVoiceTracker.reset();
        lastVoicedVfxSeq = 0L;
        pendingMaidVoices.clear();
        int[] preservedScores = resumingWager ? game.getScoresCopy() : null;
        int preservedPot = resumingWager && game.skills() != null ? game.getPot() : 0;
        rebuildGame();
        if (resumingWager && preservedScores != null) {
            game.setScoresForRestore(preservedScores);
            game.addToPot(preservedPot);
        }
        if (game.skills() != null && !resumingWager) {
            wageringSession.reset();
            Arrays.fill(chosenSkills, MahjongSkill.RANDOM);
            animState = TableAnimState.IDLE;
            fillEmptySeatsWithVirtualAi();
            game.beginSkillSelect(seatHumanMask(), () -> finishSelection(hadPrev));
            markDirtyAndSync(false, null);
            return;
        }
        dealFirstHand(hadPrev, resumingWager);
    }

    private void dealFirstHand(boolean hadPrev, boolean resumingWager) {
        if (ruleSettings.isWageringEnabled() && !resumingWager) {
            beginWageringMatch();
        } else if (!ruleSettings.isWageringEnabled() && !resumingWager) {
            lastWageringBanner = "";
        }
        game.clearAllAutoDiscard();
        Arrays.fill(autoDiscardDelayTicks, 0);
        pendingMaidVoices.clear();
        lastVoicedVfxSeq = 0L;
        fillEmptySeatsWithVirtualAi();
        game.startRound(random, dealerSeat, prevalentWind, honba);
        updateSpiritWorld(true);
        idleWaitTicks = 0;
        aiThinkCooldown = setupThinkDelay();
        beginOpeningMechanicalSequence(hadPrev, false);
        markDirtyAndSync(false, null);
    }

    public void startNextRound() {
        if (game.getPhase() == GamePhase.SKILL_SELECT) return;
        if ((game.skills() != null && game.getPhase() == GamePhase.INIT)
                || (ruleSettings.isWageringEnabled() && !wageringSession.isMatchActive())) {
            startNewRound();
            return;
        }
        this.dice1 = 1 + random.nextInt(6);
        this.dice2 = 1 + random.nextInt(6);
        GameResult prevResult = game.getResult();
        int nextDealer = ruleSettings.resolveNextDealerSeat(false, dealerSeat, this.dice1 + this.dice2, prevResult);
        honba = ruleSettings.resolveNextHonba(false, dealerSeat, nextDealer, honba, prevResult);
        if (nextDealer != dealerSeat && (nextDealer == 0 || nextDealer < dealerSeat)) {
            prevalentWind = 27 + ((prevalentWind - 27 + 1) % 4);
        }
        dealerSeat = nextDealer;
        game.setRuleSettings(ruleSettings);
        game.clearAllAutoDiscard();
        Arrays.fill(autoDiscardDelayTicks, 0);
        pendingMaidVoices.clear();
        lastVoicedVfxSeq = 0L;
        fillEmptySeatsWithVirtualAi();
        game.startRound(random, dealerSeat, prevalentWind, honba);
        updateSpiritWorld(true);
        idleWaitTicks = 0;
        aiThinkCooldown = setupThinkDelay();
        beginOpeningMechanicalSequence(true, false);
        markDirtyAndSync(false, null);
    }

    private MahjongGame.ActionResult applyActionTracked(PlayerAction act) {
        int s = act.getSeat();
        boolean wasRiichi = s >= 0 && s < 4 && game.isRiichi(s);
        boolean[] wasRiichiAll = new boolean[4];
        for (int i = 0; i < 4; i++) {
            wasRiichiAll[i] = game.isRiichi(i);
        }
        int prevWinCount = game.getResult() == null ? 0 : game.getResult().getWinRecords().size();
        boolean wasOver = game.isRoundOver();
        MahjongGame.ActionResult res = game.applyAction(act);
        if (res.isAccepted()) {
            if (s >= 0 && s < 4) {
                hoveredHandIndices[s] = -1;
                autoDiscardDelayTicks[s] = 0;
                if (s == plannedAiSeat) {
                    plannedAiDiscard = null;
                    plannedAiSeat = -1;
                }
                preLiftTriggeredForTurn = false;
            }
            if (s >= 0 && s < 4 && !wasRiichi && game.isRiichi(s)) {
                int riverSz = game.getRiver(s).size();
                if (riverSz > 0) {
                    riichiDiscardIndices[s] = riverSz - 1;
                }
            }
            for (int i = 0; i < 4; i++) {
                if (!wasRiichiAll[i] && game.isRiichi(i)) {
                    grantMahjongSeat(i, "mahjong_riichi_or_win");
                }
            }
            if (game.getResult() != null) {
                List<GameResult.WinRecord> records = game.getResult().getWinRecords();
                for (int i = prevWinCount; i < records.size(); i++) {
                    grantMahjongSeat(records.get(i).getWinnerSeat(), "mahjong_riichi_or_win");
                }
            }
            updateTenpaiAndWaitTracking(s, wasRiichi);
            flushSkills();
            triggerMaidActionReactions(s, act.getType());
            actionEventSeq++;
            lastEventTypeOrdinal = act.getType().ordinal();
            playActionSound(act.getType());
            if (!wasOver && game.isRoundOver()) {
                onRoundFinished();
            } else if (game.getPhase() == GamePhase.DISCARD) {
                int curSeat = game.getCurrentSeat();
                if (curSeat >= 0 && curSeat < 4 && game.getHand(curSeat).getDrawnTile() >= 0) {
                    autoDiscardDelayTicks[curSeat] = AUTO_DISCARD_DELAY_TICKS;
                }
            }
        }
        return res;
    }

    private void triggerMaidActionReactions(int actorSeat, ActionType type) {
        if (!(this.world instanceof ServerWorld) || !MahjongMaidBridge.isMaidSupportAvailable()) {
            return;
        }
        Entity actor = findSeatedNonHumanEntity(actorSeat);
        if (actor != null) {
            MahjongMaidBridge.MahjongMaidEvent ev = null;
            if (type == ActionType.DRAW) ev = MahjongMaidBridge.MahjongMaidEvent.DRAW;
            else if (type == ActionType.DISCARD) ev = MahjongMaidBridge.MahjongMaidEvent.DISCARD;
            else if (type == ActionType.CHI) ev = MahjongMaidBridge.MahjongMaidEvent.CHI;
            else if (type == ActionType.PENG) ev = MahjongMaidBridge.MahjongMaidEvent.PENG;
            else if (type == ActionType.GANG || type == ActionType.AN_GANG || type == ActionType.JIA_GANG) {
                ev = MahjongMaidBridge.MahjongMaidEvent.GANG;
            } else if (type == ActionType.RIICHI) {
                ev = MahjongMaidBridge.MahjongMaidEvent.RIICHI;
            }
            if (ev != null) {
                MahjongMaidBridge.notifyReaction(actor, ev, "");
            }
        }
        boolean vfxMaidWinVoiced = flushVfxMaidVoices();
        if ((game.getPhase() == GamePhase.AGARI || game.isRoundOver()) && game.getResult() != null) {
            List<UUID> winners = new ArrayList<UUID>();
            List<UUID> losers = new ArrayList<UUID>();
            for (GameResult.WinRecord wr : game.getResult().getWinRecords()) {
                UUID winId = seatOccupants[wr.getWinnerSeat()];
                if (winId != null) winners.add(winId);
                Entity winnerEnt = findSeatedNonHumanEntity(wr.getWinnerSeat());
                if (winnerEnt != null) {
                    MahjongMaidBridge.notifyReaction(winnerEnt, MahjongMaidBridge.MahjongMaidEvent.HU, "");
                }
                if (!wr.isTsumo() && wr.getLoserSeat() >= 0 && wr.getLoserSeat() < 4) {
                    UUID loseId = seatOccupants[wr.getLoserSeat()];
                    if (loseId != null) losers.add(loseId);
                    Entity loserEnt = findSeatedNonHumanEntity(wr.getLoserSeat());
                    if (loserEnt != null) {
                        MahjongMaidBridge.notifyReaction(loserEnt, MahjongMaidBridge.MahjongMaidEvent.DEAL_IN, "");
                    }
                }
            }
            if (!winners.isEmpty()) {
                // Prefer the discarder over other losing seats. Blood battle can have multiple winners.
                for (UUID id : seatOccupants) if (id != null && !losers.contains(id)) losers.add(id);
                losers.removeAll(winners);
                boolean spiritVoiced = false;
                if (game.skills() != null) {
                    for (GameResult.WinRecord wr : game.getResult().getWinRecords()) {
                        int ws = wr.getWinnerSeat();
                        if (!isVirtualAiSeat(ws) && findSeatedMaidEntity(ws) != null) {
                            emitSpiritVoice(ws, MaidNewVoice.SPIRIT_WIN);
                            spiritVoiced = true;
                            break;
                        }
                    }
                }
                if (!spiritVoiced && !vfxMaidWinVoiced) {
                    MaidSpeech.result((ServerWorld) world, pos, MaidVoiceRules.Game.MAHJONG, winners, losers, true,
                            collectHumanParticipantIds());
                }
            }
        }
    }

    private Entity findSeatedMaidEntity(int seat) {
        if (isVirtualAiSeat(seat)) {
            return null;
        }
        Entity ent = findSeatedNonHumanEntity(seat);
        if (ent == null) {
            return null;
        }
        return MahjongMaidBridge.shouldEmitSeatVoice(
            MahjongMaidBridge.tryIsMaid(ent), seatIsHuman[seat], isVirtualAiSeat(seat), ent.getId()) ? ent : null;
    }

    private Entity findSeatedNonHumanEntity(int seat) {
        if (seat < 0 || seat >= 4 || seatIsHuman[seat] || seatOccupants[seat] == null
            || !(this.world instanceof ServerWorld)) {
            return null;
        }
        return ((ServerWorld) this.world).getEntity(seatOccupants[seat]);
    }

    private void updateTenpaiAndWaitTracking(int triggerSeat, boolean wasRiichi) {
        GamePhase p = game.getPhase();
        if (p == GamePhase.INIT || p == GamePhase.EXCHANGE || p == GamePhase.LACK_SELECTION
            || p == GamePhase.AGARI || p == GamePhase.RYUKYOKU) {
            if (p == GamePhase.AGARI || p == GamePhase.RYUKYOKU) {
                for (int i = 0; i < 4; i++) {
                    if (game.isWon(i)) {
                        seatTenpai[i] = false;
                        seatWaitHash[i] = 0;
                    }
                }
            }
            return;
        }
        boolean isRiichiRule = MahjongMode.isRiichi(game.getRule().getRuleId());
        if (triggerSeat >= 0 && triggerSeat < 4 && !wasRiichi && game.isRiichi(triggerSeat)) {
            seatTenpai[triggerSeat] = true;
            List<Integer> waits = game.getRule().getValidTenpaiWaits(game, triggerSeat, game.getHand(triggerSeat));
            int rawHash = waits.hashCode();
            seatWaitHash[triggerSeat] = waits.isEmpty() ? 1 : (rawHash == 0 ? 1 : rawHash);
            publicNoticeSeq++;
            publicNoticeKind = MahjongClientView.NOTICE_RIICHI;
            publicNoticeSeat = triggerSeat;
            return;
        }
        for (int s = 0; s < 4; s++) {
            if (game.isWon(s)) {
                seatTenpai[s] = false;
                seatWaitHash[s] = 0;
                continue;
            }
            PlayerHand hand = game.getHand(s);
            if (hand.getDrawnTile() >= 0 || hand.getClosedTileCount() % 3 != 1) {
                continue;
            }
            List<Integer> waits = game.getRule().getValidTenpaiWaits(game, s, hand);
            boolean nowTenpai = !waits.isEmpty();
            int rawHash = nowTenpai ? waits.hashCode() : 0;
            int newHash = nowTenpai ? (rawHash == 0 ? 1 : rawHash) : 0;
            boolean prevWasTenpai = (seatWaitHash[s] != 0);
            int prevHash = seatWaitHash[s];

            if (isRiichiRule) {
                if (game.isRiichi(s)) {
                    seatTenpai[s] = true;
                    seatWaitHash[s] = newHash;
                } else {
                    // 日麻默听严禁对外广播或亮灯，仅在本家进入默听/换听时私密提醒本家
                    seatTenpai[s] = false;
                    if (nowTenpai && !prevWasTenpai && s == triggerSeat) {
                        privateNoticeSeq[s]++;
                        privateNoticeKind[s] = MahjongClientView.NOTICE_DAMATEN;
                    } else if (nowTenpai && prevWasTenpai && newHash != prevHash && s == triggerSeat) {
                        privateNoticeSeq[s]++;
                        privateNoticeKind[s] = MahjongClientView.NOTICE_WAIT_SWITCH;
                    }
                    seatWaitHash[s] = newHash;
                }
            } else {
                // 国标 / 四川 / 香港：允许摸牌后自由换听；首次听牌公开非剧透播报，换听仅本家私密提示
                if (nowTenpai && !prevWasTenpai) {
                    seatTenpai[s] = true;
                    seatWaitHash[s] = newHash;
                    publicNoticeSeq++;
                    publicNoticeKind = MahjongClientView.NOTICE_TENPAI_FIRST;
                    publicNoticeSeat = s;
                    Entity maid = findSeatedMaidEntity(s);
                    if (maid != null) {
                        MahjongMaidBridge.notifyReaction(maid, MahjongMaidBridge.MahjongMaidEvent.TENPAI, "");
                        net.minecraft.sound.SoundEvent tenpaiSound = io.github.hiroaaaa.ballsports.core.registry.ModSounds.forMahjongVoiceSlot("tenpai");
                        if (tenpaiSound != null) {
                            MahjongMaidBridge.tryPlayMaidVoice(maid, tenpaiSound, MahjongMaidBridge.MAHJONG_VOICE_RADIUS);
                        }
                    }
                } else if (nowTenpai && prevWasTenpai) {
                    seatTenpai[s] = true;
                    if (newHash != prevHash && s == triggerSeat) {
                        privateNoticeSeq[s]++;
                        privateNoticeKind[s] = MahjongClientView.NOTICE_WAIT_SWITCH;
                    }
                    seatWaitHash[s] = newHash;
                } else {
                    seatTenpai[s] = false;
                    seatWaitHash[s] = 0;
                }
            }
        }
    }

    private void playActionSound(ActionType type) {
        if (type == null) {
            return;
        }
        switch (type) {
            case DISCARD:
                playTableSound(SoundEvents.BLOCK_BAMBOO_PLACE, 0.80F, 1.18F);
                break;
            case RIICHI:
                playTableSound(SoundEvents.BLOCK_BAMBOO_PLACE, 0.90F, 1.40F);
                break;
            case CHI:
            case PENG:
            case GANG:
            case AN_GANG:
            case JIA_GANG:
                playTableSound(SoundEvents.BLOCK_WOOD_PLACE, 0.95F, 0.92F);
                break;
            case HU:
                playTableSound(SoundEvents.ENTITY_PLAYER_LEVELUP, 0.85F, 1.15F);
                break;
            default:
                break;
        }
    }

    private void playTableSound(net.minecraft.sound.SoundEvent sound, float volume, float pitch) {
        if (this.world instanceof ServerWorld) {
            this.world.playSound(null, this.pos, sound, SoundCategory.BLOCKS, volume, pitch);
        }
    }

    private void handleSkill(ServerPlayerEntity player, C2SMahjongActionPacket packet) {
        if (game.skills() == null || animState.isAnimatingStart() || wageringSession.isWindowActive()) return;
        int s = findSeatOf(player.getUuid());
        int slot = packet.skillSlot();
        List<Integer> args = packet.skillArgs();
        if (packet.getOperation() == C2SMahjongActionPacket.OP_SELECT_SKILL) {
            if (game.getPhase() != GamePhase.SKILL_SELECT || args.size() != 1 || slot != s
                    || s < 0 || !seatIsHuman[s] || !game.skills().chooseSkill(s, args.get(0))) return;
            if (game.getPhase() != GamePhase.SKILL_SELECT) return;
        } else {
            if (s < 0 || !isHumanControlled(s) || args.size() != 2) return;
            if (!game.tryActivateSkill(s, slot, args.get(0), args.get(1))) {
                String key = game.skills().skill(s) == MahjongSkill.SEAL_RECLAIM && game.getScore(s) < MahjongSkillState.OFFERING
                    ? "points" : "missing";
                player.sendMessage(Text.translatable("skill.ballsports.mahjong." + key), true);
                return;
            }
            hoveredHandIndices[s] = -1;
            autoDiscardDelayTicks[s] = 0;
            actionEventSeq++;
            lastEventTypeOrdinal = -1;
            updateTenpaiAndWaitTracking(s, false);
            flushSkills();
        }
        markDirtyAndSync(false, null);
    }

    private void announceSkill(Text text) {
        if (!(world instanceof ServerWorld)) return;
        for (ServerPlayerEntity player : ((ServerWorld) world).getPlayers()) {
            if (findSeatOf(player.getUuid()) >= 0 || player.squaredDistanceTo(pos.getX() + 0.5,
                pos.getY() + 0.5, pos.getZ() + 0.5) <= 100) player.sendMessage(text, false);
        }
    }

    private void updateSpiritWorld(boolean opening) {
        MahjongSkillState state = game.skills();
        if (state == null || !(world instanceof ServerWorld)) return;
        int old = state.environment();
        state.environment(world.isThundering() ? MahjongSkillState.Weather.THUNDER
            : world.isRaining() ? MahjongSkillState.Weather.RAIN : MahjongSkillState.Weather.CLEAR,
            world.isNight(), world.getMoonPhase());
        if (opening) {
            net.minecraft.text.MutableText names = Text.translatable("screen.ballsports.mahjong.rule.spirit_riichi");
            for (int s = 0; s < 4; s++) names.append("  " + (s + 1) + " ").append(Text.translatable(state.skill(s).key()));
            announceSkill(names);
        }
        if (opening || old != state.environment()) {
            if (world.isThundering() && state.has(MahjongSkill.WEATHERCALLER))
                spiritEffect(SoundEvents.ENTITY_LIGHTNING_BOLT_THUNDER, net.minecraft.particle.ParticleTypes.ELECTRIC_SPARK, 1.6F);
            if (world.isNight() && world.getMoonPhase() == 0 && state.has(MahjongSkill.LUNAR_NOCTURNE))
                spiritEffect(SoundEvents.BLOCK_AMETHYST_BLOCK_CHIME, net.minecraft.particle.ParticleTypes.END_ROD, 0.75F);
            syncStateVersion++;
        }
    }

    private void spiritEffect(net.minecraft.sound.SoundEvent sound, net.minecraft.particle.DefaultParticleType particle, float pitch) {
        playTableSound(sound, 0.32F, pitch);
        playTableSound(SoundEvents.BLOCK_AMETHYST_BLOCK_CHIME, 0.18F, Math.min(1.95F, pitch * 1.3F));
        ((ServerWorld) world).spawnParticles(particle, pos.getX() + 0.5, pos.getY() + 1.2, pos.getZ() + 0.5,
            12, 0.45, 0.12, 0.45, 0.035);
    }

    private void flushSkills() {
        if (game.skills() == null || !(world instanceof ServerWorld)) return;
        for (int[] ev : game.skills().drainEventDetails()) {
            int seat = ev[0], kind = ev[1], target = ev[2];
            grantMahjongSeat(seat, "spirit_skill_cast");
            MahjongSkill k = game.skills().skill(seat);
            if (kind == MahjongSkillState.EVT_SAFEGUARD_WARN) {
                emitSpiritVoice(seat, MaidNewVoice.SPIRIT_WARN);
                continue;
            }
            if (kind == MahjongSkillState.EVT_SAFEGUARD_BLOCKED) {
                emitSpiritVoice(seat, MaidNewVoice.SPIRIT_SAFEGUARD);
                announceSkill(Text.translatable("skill.ballsports.mahjong.safeguard_blocked", seat + 1));
                spiritEffect(SoundEvents.ITEM_SHIELD_BLOCK, net.minecraft.particle.ParticleTypes.HAPPY_VILLAGER, 1.1F);
                playTableSound(SoundEvents.BLOCK_AMETHYST_BLOCK_CHIME, 0.35F, 1.4F);
                continue;
            }
            if (kind == MahjongSkillState.EVT_GLIMPSE && target >= 0) {
                emitSpiritVoice(seat, MaidNewVoice.SPIRIT_GLIMPSE);
                announceSkill(Text.translatable("skill.ballsports.mahjong.glimpse_announce", seat + 1, target + 1));
                spiritEffect(SoundEvents.BLOCK_AMETHYST_BLOCK_CHIME, net.minecraft.particle.ParticleTypes.END_ROD, 1.35F);
                continue;
            }
            emitSpiritVoice(seat, MaidNewVoice.SPIRIT_CAST);
            announceSkill(Text.translatable(k == MahjongSkill.CRIMSON_HOARD
                ? "skill.ballsports.mahjong.extinguished" : "skill.ballsports.mahjong.used",
                seat + 1, Text.translatable(k.key())));
            switch (k) {
                case ANVIL_REFORGE: spiritEffect(SoundEvents.BLOCK_ANVIL_USE, net.minecraft.particle.ParticleTypes.ELECTRIC_SPARK, 1.3F); break;
                case RIVER_EXCHANGE: spiritEffect(SoundEvents.ENTITY_PLAYER_SPLASH, net.minecraft.particle.ParticleTypes.SPLASH, 0.65F); break;
                case SEAL_RECLAIM: spiritEffect(SoundEvents.BLOCK_BELL_USE, net.minecraft.particle.ParticleTypes.ENCHANT, 1.5F); break;
                case RINSHAN_BLOOM: spiritEffect(SoundEvents.ENTITY_PHANTOM_FLAP, net.minecraft.particle.ParticleTypes.CHERRY_LEAVES, 1.2F); break;
                case CRIMSON_HOARD: spiritEffect(SoundEvents.BLOCK_FIRE_EXTINGUISH, net.minecraft.particle.ParticleTypes.SMOKE, 1.1F); break;
                case SPIRIT_SAFEGUARD: spiritEffect(SoundEvents.ITEM_SHIELD_BLOCK, net.minecraft.particle.ParticleTypes.END_ROD, 1.35F); break;
                case CELESTIAL_GLIMPSE: spiritEffect(SoundEvents.BLOCK_AMETHYST_BLOCK_CHIME, net.minecraft.particle.ParticleTypes.END_ROD, 1.35F); break;
                case RANK_ASCEND:
                    playTableSound(SoundEvents.BLOCK_AMETHYST_BLOCK_CHIME, 0.25F, 1.0F);
                    spiritEffect(SoundEvents.BLOCK_AMETHYST_BLOCK_CHIME, net.minecraft.particle.ParticleTypes.HAPPY_VILLAGER, 1.6F);
                    break;
                default: spiritEffect(SoundEvents.BLOCK_AMETHYST_BLOCK_CHIME, net.minecraft.particle.ParticleTypes.END_ROD, 1.15F);
            }
        }
    }

    private void handleGameAction(ServerPlayerEntity player, C2SMahjongActionPacket packet) {
        if (animState.isAnimatingStart()) {
            MahjongNetwork.sendSyncToPlayer(this, player, false);
            return;
        }
        if (wageringSession.isWindowActive()) {
            player.sendMessage(Text.translatable("message.ballsports.mahjong.wager_wait_window").formatted(Formatting.YELLOW), true);
            MahjongNetwork.sendSyncToPlayer(this, player, false);
            return;
        }
        int seat = findSeatOf(player.getUuid());
        if (seat < 0) {
            player.sendMessage(Text.translatable("message.ballsports.mahjong.not_seated").formatted(Formatting.RED), true);
            return;
        }
        if (wageringSession.isSeatFolded(seat)) {
            player.sendMessage(Text.translatable("message.ballsports.mahjong.wager_folded_spectating").formatted(Formatting.RED), true);
            return;
        }
        PlayerAction pa = packet.toPlayerAction(seat);
        if (pa == null) {
            return;
        }
        MahjongGame.ActionResult res = applyActionTracked(pa);
        if (!res.isAccepted()) {
            if (res.getError() != null) {
                player.sendMessage(Text.literal(res.getError()).formatted(Formatting.RED), true);
            }
            MahjongNetwork.sendSyncToPlayer(this, player, false);
            return;
        }
        idleWaitTicks = 0;
        aiThinkCooldown = randomThinkDelay();
        markDirtyAndSync(false, null);
    }

    private void handleToggleAutoDiscard(ServerPlayerEntity player) {
        if (animState.isAnimatingStart()) {
            MahjongNetwork.sendSyncToPlayer(this, player, false);
            return;
        }
        if (wageringSession.isWindowActive()) {
            player.sendMessage(Text.translatable("message.ballsports.mahjong.wager_wait_window").formatted(Formatting.YELLOW), true);
            MahjongNetwork.sendSyncToPlayer(this, player, false);
            return;
        }
        int seat = findSeatOf(player.getUuid());
        if (seat < 0) {
            player.sendMessage(Text.translatable("message.ballsports.mahjong.not_seated").formatted(Formatting.RED), true);
            return;
        }
        if (wageringSession.isSeatFolded(seat)) {
            player.sendMessage(Text.translatable("message.ballsports.mahjong.wager_folded_spectating").formatted(Formatting.RED), true);
            return;
        }
        boolean next = !game.isAutoDiscard(seat);
        MahjongGame.ActionResult res = game.setAutoDiscard(seat, next);
        if (!res.isAccepted()) {
            if (res.getError() != null) {
                player.sendMessage(Text.literal(res.getError()).formatted(Formatting.RED), true);
            }
            MahjongNetwork.sendSyncToPlayer(this, player, false);
            return;
        }
        autoDiscardDelayTicks[seat] = (next && game.getPhase() == GamePhase.DISCARD && game.getCurrentSeat() == seat)
            ? AUTO_DISCARD_DELAY_TICKS : 0;
        player.sendMessage(Text.translatable(next
            ? "message.ballsports.mahjong.auto_discard_on"
            : "message.ballsports.mahjong.auto_discard_off").formatted(next ? Formatting.AQUA : Formatting.GRAY), true);
        markDirtyAndSync(false, null);
    }

    private void notifyAutoDiscardPaused(ServerWorld sw, int seat) {
        if (sw == null || seat < 0 || seat >= 4 || !seatIsHuman[seat] || seatOccupants[seat] == null) {
            return;
        }
        ServerPlayerEntity sp = sw.getServer().getPlayerManager().getPlayer(seatOccupants[seat]);
        if (sp != null && !sp.isDisconnected()) {
            sp.sendMessage(Text.translatable("message.ballsports.mahjong.auto_discard_paused")
                .formatted(Formatting.GOLD), true);
        }
    }

    private int randomThinkDelay() {
        int base = AI_MIN_THINK_TICKS + random.nextInt(AI_MAX_THINK_TICKS - AI_MIN_THINK_TICKS + 1);
        return MahjongRuleSettings.scaleAiDelayTicks(base, ruleSettings.getAiActionSpeedPercent());
    }

    private int setupThinkDelay() {
        return MahjongRuleSettings.scaleAiDelayTicks(AI_SETUP_THINK_TICKS, ruleSettings.getAiActionSpeedPercent());
    }

    public static void serverTick(World world, BlockPos pos, BlockState state, MahjongTableBlockEntity be) {
        if (!(world instanceof ServerWorld)) {
            return;
        }
        if (world.isChunkLoaded(pos) && !be.parked.restore((ServerWorld) world, be))
            be.tickServer((ServerWorld) world);
    }

    private boolean hasAnySeatedOccupant() {
        for (int s = 0; s < 4; s++) {
            if (seatOccupants[s] != null) {
                return true;
            }
        }
        return false;
    }

    private void syncCatchupWatchers(ServerWorld serverWorld) {
        double maxSq = MahjongNetwork.SYNC_RANGE * MahjongNetwork.SYNC_RANGE;
        double cx = this.pos.getX() + 0.5D;
        double cz = this.pos.getZ() + 0.5D;
        net.minecraft.util.math.ChunkPos cp = new net.minecraft.util.math.ChunkPos(this.pos);
        for (ServerPlayerEntity sp : serverWorld.getChunkManager().threadedAnvilChunkStorage.getPlayersWatchingChunk(cp, false)) {
            double dx = sp.getX() - cx;
            double dz = sp.getZ() - cz;
            if (dx * dx + dz * dz <= maxSq) {
                Integer ver = syncedPlayerVersions.get(sp.getUuid());
                if (ver == null || ver.intValue() != syncStateVersion) {
                    MahjongNetwork.sendSyncToPlayer(this, sp, false);
                }
            }
        }
        if (syncedPlayerVersions.size() > 64) {
            Iterator<Map.Entry<UUID, Integer>> it = syncedPlayerVersions.entrySet().iterator();
            while (it.hasNext()) {
                Map.Entry<UUID, Integer> e = it.next();
                ServerPlayerEntity sp = serverWorld.getServer().getPlayerManager().getPlayer(e.getKey());
                if (sp == null || sp.getWorld() != serverWorld
                        || sp.squaredDistanceTo(cx, this.pos.getY() + 0.5D, cz) > 56.0D * 56.0D) {
                    it.remove();
                }
            }
        }
    }

    private void tickServer(ServerWorld serverWorld) {
        if (updatePause(true)) {
            if (serverWorld.getTime() % 40 == 0) MahjongNetwork.broadcastTableSync(this);
            return;
        }
        long nowTick = serverWorld.getTime();
        if (game.getPhase() == GamePhase.INIT && !wageringSession.isMatchActive()
                && !animState.isAnimatingStart() && postLoadMaidGraceTicks <= 0
                && !hasAnySeatedOccupant() && pendingMaidVoices.isEmpty()) {
            animState = TableAnimState.IDLE;
            if (io.github.hiroaaaa.ballsports.core.util.ServerAiStagger.isPhaseTick(nowTick, this.pos, 40)) {
                Box tableSeatBox = new Box(this.pos).expand(2.5D, 1.5D, 2.5D);
                List<MahjongSeatEntity> nearbySeats = LoadedArea.entities(serverWorld,
                    MahjongSeatEntity.class, tableSeatBox, se -> se != null && se.isAlive() && this.pos.equals(se.getTablePos()));
                boolean rescued = false;
                for (int i = 0; i < nearbySeats.size(); i++) {
                    MahjongSeatEntity se = nearbySeats.get(i);
                    int seatIdx = se.getSeatIndex();
                    if (seatIdx >= 0 && seatIdx < 4 && se.hasPassengers()) {
                        Entity rider = se.getFirstPassenger();
                        if (rider instanceof LivingEntity && rider.isAlive()) {
                            seatOccupants[seatIdx] = rider.getUuid();
                            seatIsHuman[seatIdx] = (rider instanceof PlayerEntity);
                            seatNames[seatIdx] = seatIsHuman[seatIdx]
                                ? rider.getName().getString()
                                : MahjongMaidBridge.tryGetDisplayName(rider);
                            seatEntityIds[seatIdx] = se.getId();
                            rescued = true;
                        }
                    }
                }
                if (rescued) {
                    reconcileHost();
                    markDirtyAndSync(false, null);
                }
            }
            if (io.github.hiroaaaa.ballsports.core.util.ServerAiStagger.isPhaseTick(nowTick, this.pos, 20)) {
                syncCatchupWatchers(serverWorld);
            }
            return;
        }
        tickPendingMaidVoices(serverWorld);
        if (game.skills() != null && game.getPhase() != GamePhase.INIT
                && game.getPhase() != GamePhase.SKILL_SELECT && !game.isRoundOver()) updateSpiritWorld(false);
        // 清理离线真人或被传送/离座/死亡的女仆占用；世界重载或区块重加载后自动自愈重绑定女仆坐姿与动作桥接
        boolean seatChanged = false;
        seatReconcileTicker++;
        if (postLoadMaidGraceTicks > 0 || seatReconcileTicker >= 20) {
            seatReconcileTicker = 0;
            Box tableSeatBox = new Box(this.pos).expand(2.5D, 1.5D, 2.5D);
            List<MahjongSeatEntity> nearbySeats = LoadedArea.entities(serverWorld,
                MahjongSeatEntity.class, tableSeatBox, se -> se != null && se.isAlive() && this.pos.equals(se.getTablePos()));
            for (int i = 0; i < nearbySeats.size(); i++) {
                MahjongSeatEntity se = nearbySeats.get(i);
                int seatIdx = se.getSeatIndex();
                if (seatIdx < 0 || seatIdx >= 4 || !se.hasPassengers()) {
                    continue;
                }
                Entity rider = se.getFirstPassenger();
                if (!(rider instanceof LivingEntity) || !rider.isAlive()) {
                    continue;
                }
                if (seatOccupants[seatIdx] == null) {
                    seatOccupants[seatIdx] = rider.getUuid();
                    seatIsHuman[seatIdx] = (rider instanceof PlayerEntity);
                    seatNames[seatIdx] = seatIsHuman[seatIdx]
                        ? rider.getName().getString()
                        : MahjongMaidBridge.tryGetDisplayName(rider);
                    seatEntityIds[seatIdx] = se.getId();
                    seatChanged = true;
                } else if (seatOccupants[seatIdx].equals(rider.getUuid())) {
                    seatEntityIds[seatIdx] = se.getId();
                }
            }
        }
        for (int s = 0; s < 4; s++) {
            if (seatOccupants[s] == null) {
                continue;
            }
            if (seatIsHuman[s]) {
                ServerPlayerEntity sp = serverWorld.getServer().getPlayerManager().getPlayer(seatOccupants[s]);
                if (sp == null || sp.isRemoved() || !isMountedOnSeatEntity(sp, s)) {
                    if (wageringSession.needsConfirmation(s)) {
                        executeSeatFold(s, false);
                    }
                    seatOccupants[s] = null;
                    seatNames[s] = null;
                    seatIsHuman[s] = false;
                    seatEntityIds[s] = -1;
                    hoveredHandIndices[s] = -1;
                    autoDiscardDelayTicks[s] = 0;
                    game.clearAutoDiscard(s);
                    seatChanged = true;
                }
            } else {
                Entity maid = serverWorld.getEntity(seatOccupants[s]);
                if (!LoadedArea.seat(serverWorld, maid, MahjongSeatEntity.seatWorldPos(pos, s))) continue;
                if (maid instanceof LivingEntity && maid.isAlive()) {
                    boolean clear = SeatSpace.clear(maid, pos, MahjongSeatEntity.seatWorldPos(pos, s));
                    boolean wasMounted = isMountedOnSeatEntity(maid, s);
                    if (clear && !wasMounted) ensureMountedOnSeatEntity((LivingEntity) maid, s);
                    if (!io.github.hiroaaaa.ballsports.core.util.SeatGeometry.canSeat(!clear, isMountedOnSeatEntity(maid, s))) {
                        leaveSeat((LivingEntity) maid);
                        SeatSpace.blocked(serverWorld, pos, maid);
                        continue;
                    }
                    if (!wasMounted) {
                        MahjongMaidBridge.notifySeated(maid, this.pos, s);
                        MahjongMaidBridge.trySetMaidVoiceMuted(maid, ruleSettings.isMuteMaidVoice());
                        seatChanged = true;
                    } else if (!MahjongMaidBridge.tryIsBoundAtTable(maid, this.pos)) {
                        MahjongMaidBridge.notifySeated(maid, this.pos, s);
                        MahjongMaidBridge.trySetMaidVoiceMuted(maid, ruleSettings.isMuteMaidVoice());
                    }
                } else if (postLoadMaidGraceTicks <= 0) {
                    MahjongMaidBridge.notifyDismounted(maid);
                    seatOccupants[s] = null;
                    seatNames[s] = null;
                    seatEntityIds[s] = -1;
                    hoveredHandIndices[s] = -1;
                    seatChanged = true;
                }
            }
        }
        if (postLoadMaidGraceTicks > 0) {
            postLoadMaidGraceTicks--;
        }
        if (seatChanged) {
            game.cancelSkillSelect();
            reconcileHost();
            markDirtyAndSync(false, null);
        }

        // 所有阶段（含 INIT 未开局、进行中、结算摊牌）统一向 48 格内新近靠近或刚加载区块的玩家补发完整视图（未入座亦可实时观看）
        catchupCheckTicks++;
        if (catchupCheckTicks >= 10) {
            catchupCheckTicks = 0;
            syncCatchupWatchers(serverWorld);
        }

        GamePhase phase = game.getPhase();
        if (phase == GamePhase.SKILL_SELECT) {
            MahjongSkillState skills = game.skills();
            int before = skills.readyMask();
            skills.tickSelection(random);
            if (game.getPhase() != GamePhase.SKILL_SELECT) return;
            if (before != skills.readyMask() || skills.selectionTicks() % 20 == 0) markDirtyAndSync(false, null);
            return;
        }
        if (phase == GamePhase.INIT) {
            animState = TableAnimState.IDLE;
            return;
        }

        if (animState.isAnimatingStart()) {
            tickOpeningAnimation();
            return;
        }

        if (wageringSession.isWindowActive()) {
            List<Integer> timedOut = wageringSession.tickWindow();
            int sec = (wageringSession.getWindowTicksRemaining() + 19) / 20;
            if (sec != wageringLastBroadcastSec) {
                wageringLastBroadcastSec = sec;
                markDirtyAndSync(false, null);
            }
            if (!timedOut.isEmpty()) {
                for (int i = 0; i < timedOut.size(); i++) {
                    executeSeatFold(timedOut.get(i).intValue(), true);
                }
            }
            return;
        }

        if (game.isRoundOver()) {
            return;
        }

        // 检查当前需要行动的座位
        boolean stepped = false;
        if (phase == GamePhase.EXCHANGE || phase == GamePhase.LACK_SELECTION) {
            if (aiThinkCooldown > 0) {
                aiThinkCooldown--;
                return;
            }
            if (!io.github.hiroaaaa.ballsports.core.util.ServerAiStagger.tryAcquireHeavyAiSlot(nowTick)) {
                return;
            }
            for (int s = 0; s < 4; s++) {
                if (!game.getLegalActionsForSeat(s).isEmpty() && !isHumanControlled(s)) {
                    PlayerAction act = ai.decideAction(game, s, aiDifficulty);
                    if (applyActionTracked(act).isAccepted()) {
                        stepped = true;
                        break;
                    }
                }
            }
            if (stepped) {
                aiThinkCooldown = setupThinkDelay();
                idleWaitTicks = 0;
                markDirtyAndSync(false, null);
            }
            return;
        }

        if (phase == GamePhase.WAIT_ACTION) {
            for (int s = 0; s < 4; s++) {
                if (isHumanControlled(s) && game.isWaitingForAction(s) && game.isAutoDiscard(s)) {
                    PlayerAction autoAct = game.decideAutoDiscardAction(s);
                    if (autoAct != null) {
                        if (applyActionTracked(autoAct).isAccepted()) {
                            idleWaitTicks = 0;
                            aiThinkCooldown = randomThinkDelay();
                            markDirtyAndSync(false, null);
                            return;
                        }
                    }
                    game.clearAutoDiscard(s);
                    autoDiscardDelayTicks[s] = 0;
                    notifyAutoDiscardPaused(serverWorld, s);
                    markDirtyAndSync(false, null);
                    return;
                }
            }
            boolean anyAiWaiting = false;
            boolean anyHumanWaiting = false;
            for (int s = 0; s < 4; s++) {
                if (!game.isWaitingForAction(s)) {
                    continue;
                }
                if (isHumanControlled(s)) {
                    anyHumanWaiting = true;
                } else {
                    anyAiWaiting = true;
                }
            }
            if (anyAiWaiting) {
                if (aiThinkCooldown > 0) {
                    aiThinkCooldown--;
                    return;
                }
                if (!io.github.hiroaaaa.ballsports.core.util.ServerAiStagger.tryAcquireHeavyAiSlot(nowTick)) {
                    return;
                }
                for (int s = 0; s < 4; s++) {
                    if (game.isWaitingForAction(s) && !isHumanControlled(s)) {
                        PlayerAction act = ai.decideAction(game, s, aiDifficulty);
                        if (applyActionTracked(act).isAccepted()) {
                            stepped = true;
                            break;
                        }
                    }
                }
                if (stepped) {
                    aiThinkCooldown = randomThinkDelay();
                    idleWaitTicks = 0;
                    markDirtyAndSync(false, null);
                }
                return;
            }
            if (anyHumanWaiting) {
                idleWaitTicks++;
                if (idleWaitTicks >= HUMAN_OFFLINE_FALLBACK_TICKS) {
                    // 真人超时兜底托管，绝不卡死整桌
                    for (int s = 0; s < 4; s++) {
                        if (game.isWaitingForAction(s) && !hasHumanWinChoice(s)) {
                            applyActionTracked(ai.decideAction(game, s, aiDifficulty));
                            idleWaitTicks = 0;
                            markDirtyAndSync(false, null);
                            break;
                        }
                    }
                }
            }
            return;
        }

        // DRAW 或 DISCARD 阶段
        if (!maidsMounted()) return;
        int activeSeat = game.getCurrentSeat();
        if (activeSeat < 0 || activeSeat >= 4) {
            return;
        }
        // 真人玩家进入摸牌阶段时自动摸牌，直接切入出牌操作态（无需手点摸牌）
        if (phase == GamePhase.DRAW && isHumanControlled(activeSeat)) {
            if (applyActionTracked(PlayerAction.draw(activeSeat)).isAccepted()) {
                idleWaitTicks = 0;
                markDirtyAndSync(false, null);
            }
            return;
        }
        if (!isHumanControlled(activeSeat)) {
            if (aiThinkCooldown > 0) {
                int preLiftTrigger = Math.min(6, Math.max(1, randomThinkDelay() - 1));
                if (shouldTriggerAiPreLift(phase, aiThinkCooldown, preLiftTrigger,
                        preLiftTriggeredForTurn && plannedAiSeat == activeSeat)) {
                    if (!io.github.hiroaaaa.ballsports.core.util.ServerAiStagger.tryAcquireHeavyAiSlot(nowTick)) {
                        return;
                    }
                    // AI 出牌前先拟真抬起即将打出的牌槽位（绝不泄露牌面，基于布尔状态位+阈值在任意倍速下必触发一次）
                    preLiftTriggeredForTurn = true;
                    plannedAiSeat = activeSeat;
                    plannedAiDiscard = ai.decideAction(game, activeSeat, aiDifficulty);
                    int preSlot = resolveSlotIndexForAction(activeSeat, plannedAiDiscard);
                    if (preSlot >= 0 && hoveredHandIndices[activeSeat] != preSlot) {
                        hoveredHandIndices[activeSeat] = preSlot;
                        MahjongNetwork.broadcastTableSync(this);
                    }
                    Entity preMaid = findSeatedNonHumanEntity(activeSeat);
                    if (preMaid != null) {
                        MahjongMaidBridge.notifyReaction(preMaid, MahjongMaidBridge.MahjongMaidEvent.PRE_DISCARD, "");
                    }
                }
                aiThinkCooldown--;
                return;
            }
            boolean needsFreshAiDecision = (plannedAiSeat != activeSeat || plannedAiDiscard == null);
            if (needsFreshAiDecision && !io.github.hiroaaaa.ballsports.core.util.ServerAiStagger.tryAcquireHeavyAiSlot(nowTick)) {
                return;
            }
            if (phase == GamePhase.DISCARD && HeuristicAI.trySkill(game, activeSeat)) {
                plannedAiDiscard = null;
                flushSkills();
                updateTenpaiAndWaitTracking(activeSeat, false);
            }
            PlayerAction act = (plannedAiSeat == activeSeat && plannedAiDiscard != null)
                ? plannedAiDiscard
                : ai.decideAction(game, activeSeat, aiDifficulty);
            plannedAiDiscard = null;
            plannedAiSeat = -1;
            preLiftTriggeredForTurn = false;
            if (applyActionTracked(act).isAccepted()) {
                idleWaitTicks = 0;
                // 摸牌后立刻或极短延迟后出牌，保持流畅节奏
                aiThinkCooldown = (game.getPhase() == GamePhase.DISCARD && !isHumanControlled(game.getCurrentSeat()))
                    ? randomThinkDelay()
                    : setupThinkDelay();
                markDirtyAndSync(false, null);
            }
        } else {
            if (game.isAutoDiscard(activeSeat)) {
                PlayerAction autoAct = game.decideAutoDiscardAction(activeSeat);
                if (autoAct == null) {
                    game.clearAutoDiscard(activeSeat);
                    autoDiscardDelayTicks[activeSeat] = 0;
                    notifyAutoDiscardPaused(serverWorld, activeSeat);
                    markDirtyAndSync(false, null);
                    return;
                } else if (autoAct.getType() == ActionType.HU) {
                    if (applyActionTracked(autoAct).isAccepted()) {
                        idleWaitTicks = 0;
                        aiThinkCooldown = randomThinkDelay();
                        markDirtyAndSync(false, null);
                    } else {
                        game.clearAutoDiscard(activeSeat);
                        autoDiscardDelayTicks[activeSeat] = 0;
                        markDirtyAndSync(false, null);
                    }
                    return;
                } else {
                    idleWaitTicks = 0;
                    if (autoDiscardDelayTicks[activeSeat] > 0) {
                        autoDiscardDelayTicks[activeSeat]--;
                    } else if (applyActionTracked(autoAct).isAccepted()) {
                        aiThinkCooldown = randomThinkDelay();
                        markDirtyAndSync(false, null);
                    } else {
                        game.clearAutoDiscard(activeSeat);
                        autoDiscardDelayTicks[activeSeat] = 0;
                        markDirtyAndSync(false, null);
                    }
                    return;
                }
            } else {
                idleWaitTicks++;
                if (idleWaitTicks >= HUMAN_OFFLINE_FALLBACK_TICKS && !hasHumanWinChoice(activeSeat)) {
                    PlayerAction act = ai.decideAction(game, activeSeat, aiDifficulty);
                    if (applyActionTracked(act).isAccepted()) {
                        idleWaitTicks = 0;
                        aiThinkCooldown = randomThinkDelay();
                        markDirtyAndSync(false, null);
                    }
                }
            }
        }

        syncDirtyTicks++;
        if (syncDirtyTicks >= 40) {
            syncDirtyTicks = 0;
            MahjongNetwork.broadcastTableSync(this);
        }
    }

    private void tickOpeningAnimation() {
        animElapsedTicks++;
        if (animState == TableAnimState.SHUFFLING) {
            if (animElapsedTicks % 6 == 0) {
                playTableSound(SoundEvents.BLOCK_BAMBOO_WOOD_STEP, 0.65F, 0.90F + random.nextFloat() * 0.30F);
            }
            if (animElapsedTicks >= animDurationTicks) {
                animState = TableAnimState.WALL_RISING;
                animElapsedTicks = 0;
                animDurationTicks = ANIM_WALL_TICKS;
                playTableSound(SoundEvents.BLOCK_PISTON_EXTEND, 0.80F, 1.0F);
                markDirtyAndSync(false, null);
            }
        } else if (animState == TableAnimState.WALL_RISING) {
            if (animElapsedTicks == 9) {
                playTableSound(SoundEvents.BLOCK_PISTON_EXTEND, 0.80F, 0.96F);
            }
            if (animElapsedTicks >= animDurationTicks) {
                animState = TableAnimState.DICE_ROLLING;
                animElapsedTicks = 0;
                animDurationTicks = ANIM_DICE_TICKS;
                playTableSound(SoundEvents.BLOCK_BAMBOO_PLACE, 0.65F, 1.35F);
                playTableSound(SoundEvents.BLOCK_WOOD_PLACE, 0.70F, 1.45F);
                markDirtyAndSync(false, null);
            }
        } else if (animState == TableAnimState.DICE_ROLLING) {
            if (animElapsedTicks < 18 && animElapsedTicks % 5 == 0) {
                playTableSound(SoundEvents.UI_BUTTON_CLICK.value(), 0.45F, 1.35F + random.nextFloat() * 0.25F);
            }
            if (animElapsedTicks >= animDurationTicks) {
                animState = TableAnimState.DEALING;
                animElapsedTicks = 0;
                animDurationTicks = ANIM_DEAL_TICKS;
                playTableSound(SoundEvents.BLOCK_BAMBOO_PLACE, 0.75F, 1.25F);
                markDirtyAndSync(false, null);
            }
        } else if (animState == TableAnimState.DEALING) {
            if (animElapsedTicks % 4 == 0) {
                playTableSound(SoundEvents.BLOCK_BAMBOO_PLACE, 0.65F, 1.10F + random.nextFloat() * 0.25F);
            }
            if (animElapsedTicks >= animDurationTicks) {
                animState = TableAnimState.PLAYING;
                animElapsedTicks = 1;
                animDurationTicks = 1;
                aiThinkCooldown = setupThinkDelay();
                if (wageringSession.isMatchActive() && wageringSession.getActiveHumanCount() > 0) {
                    if (game.getPhase() == GamePhase.DRAW) {
                        int cur = game.getCurrentSeat();
                        if (cur >= 0 && cur < 4) {
                            applyActionTracked(PlayerAction.draw(cur));
                        }
                    }
                    beginWageringWindow();
                }
                markDirtyAndSync(false, null);
            }
        }
    }

    private int resolveSlotIndexForAction(int seat, PlayerAction act) {
        if (act == null || (act.getType() != ActionType.DISCARD && act.getType() != ActionType.RIICHI)) {
            return -1;
        }
        int target = act.getTile();
        io.github.hiroaaaa.ballsports.mahjong.core.model.PlayerHand hand = game.getHand(seat);
        java.util.List<Integer> closed = hand.toSortedClosedList();
        if (hand.getDrawnTile() == target) {
            return closed.size();
        }
        for (int i = 0; i < closed.size(); i++) {
            if (closed.get(i) == target) {
                return i;
            }
        }
        return -1;
    }

    private boolean isHumanControlled(int seat) {
        return seatOccupants[seat] != null && seatIsHuman[seat] && !wageringSession.isSeatFolded(seat);
    }

    public void markDirtyAndSync(boolean openScreenForTarget, ServerPlayerEntity target) {
        this.syncStateVersion++;
        this.markDirty();
        if (this.world instanceof ServerWorld) {
            if (target != null && openScreenForTarget) {
                MahjongNetwork.sendSyncToPlayer(this, target, true);
            }
            MahjongNetwork.broadcastTableSync(this);
        }
    }

    private boolean hasHumanWinChoice(int seat) {
        if (!isHumanControlled(seat) || !(world instanceof ServerWorld)
            || ((ServerWorld) world).getServer().getPlayerManager().getPlayer(seatOccupants[seat]) == null) {
            return false;
        }
        for (PlayerAction action : game.getLegalActionsForSeat(seat)) {
            if (action.getType() == ActionType.HU) {
                return true;
            }
        }
        return false;
    }

    @Override
    public NbtCompound toInitialChunkDataNbt() {
        NbtCompound data = createNbt();
        data.remove("PausedTableId");
        // Only the per-viewer table packet may expose concealed kong faces.
        for (int s = 0; s < 4; s++) {
            data.remove("Melds" + s);
            if (!seatIsHuman[s] && seatOccupants[s] != null && world instanceof ServerWorld
                    && !isMountedOnSeatEntity(((ServerWorld) world).getEntity(seatOccupants[s]), s)) {
                data.remove("SeatOcc" + s);
                data.remove("SeatName" + s);
            }
        }
        return data;
    }

    /** Forge 1.20.1 IForgeBlockEntity#getRenderBoundingBox：覆盖 3x3 桌体与四向座椅，防止边缘转头视锥剔除。 */
    public Box getRenderBoundingBox() {
        return BlockEntityRenderBounds.mahjongTable(this.getPos());
    }

    @Override
    public Packet<ClientPlayPacketListener> toUpdatePacket() {
        return BlockEntityUpdateS2CPacket.create(this);
    }

    @Override
    protected void writeNbt(NbtCompound nbt) {
        super.writeNbt(nbt);
        if (pause.paused()) parked.write(nbt);
        nbt.putString("RuleId", ruleId);
        if (game.skills() != null) {
            for (int i = 0; i < 4; i++) nbt.putInt("SpiritSkill" + i, chosenSkills[i].ordinal());
        }
        nbt.putInt("HkMinFan", hkMinFan);
        nbt.putString("AiDiff", aiDifficulty.name());
        nbt.putInt("DealerRule", ruleSettings.getDealerRule().ordinal());
        nbt.putBoolean("AllowTenpaiChange", ruleSettings.isAllowTenpaiChange());
        nbt.putBoolean("ScExchange", ruleSettings.isSichuanExchangeTiles());
        nbt.putBoolean("MuteMaidVoice", ruleSettings.isMuteMaidVoice());
        nbt.putBoolean("HideSpectatorHands", ruleSettings.isHideHandsFromSpectators());
        nbt.putInt("AiSpeedPct", ruleSettings.getAiActionSpeedPercent());
        nbt.putBoolean("WageringEnabled", ruleSettings.isWageringEnabled());
        nbt.putInt("ScoreMultPct", ruleSettings.getScoreMultiplierPercent());
        nbt.putBoolean("McrEightFanMin", ruleSettings.isMcrEightFanMinimum());
        nbt.putInt("Dealer", dealerSeat);
        nbt.putInt("PrevWind", prevalentWind);
        nbt.putInt("Honba", honba);
        nbt.putInt("VirtualAiMask", virtualAiMask);
        if (hostUuid != null) {
            nbt.putUuid("HostUuid", hostUuid);
        }
        for (int s = 0; s < 4; s++) {
            if (seatOccupants[s] != null) {
                nbt.putUuid("SeatOcc" + s, seatOccupants[s]);
                nbt.putBoolean("SeatHum" + s, seatIsHuman[s]);
                if (seatNames[s] != null) {
                    nbt.putString("SeatName" + s, seatNames[s]);
                }
            }
        }
        for (int s = 0; s < 4; s++) {
            NbtList records = new NbtList();
            for (Meld meld : game.getHand(s).getMelds()) {
                NbtCompound record = new NbtCompound();
                record.putString("Type", meld.getType().name());
                record.putIntArray("Data", meld.saveData());
                records.add(record);
            }
            if (!records.isEmpty()) nbt.put("Melds" + s, records);
        }
        writeWageringNbt(nbt);
    }

    public static boolean shouldTriggerAiPreLift(GamePhase phase,
                                                 int aiThinkCooldown,
                                                 int triggerThreshold,
                                                 boolean alreadyTriggered) {
        return phase == GamePhase.DISCARD
            && aiThinkCooldown > 0
            && aiThinkCooldown <= Math.max(1, triggerThreshold)
            && !alreadyTriggered;
    }

    @Override
    public void readNbt(NbtCompound nbt) {
        super.readNbt(nbt);
        parked.read(nbt);
        if (nbt.contains("RuleId")) {
            ruleId = nbt.getString("RuleId");
            for (int i = 0; i < 4; i++) {
                int id = nbt.getInt("SpiritSkill" + i);
                chosenSkills[i] = id >= 0 && id < MahjongSkill.values().length ? MahjongSkill.values()[id] : MahjongSkill.RANDOM;
            }
        }
        int loadedHk = nbt.contains("HkMinFan") ? nbt.getInt("HkMinFan") : hkMinFan;
        AIDifficulty loadedDiff = aiDifficulty;
        if (nbt.contains("AiDiff")) {
            try {
                loadedDiff = AIDifficulty.valueOf(nbt.getString("AiDiff"));
            } catch (IllegalArgumentException ignored) {
                loadedDiff = AIDifficulty.NORMAL;
            }
        }
        MahjongRuleSettings.DealerRule loadedDealerRule = nbt.contains("DealerRule")
            ? MahjongRuleSettings.DealerRule.fromOrdinal(nbt.getInt("DealerRule"))
            : MahjongRuleSettings.DealerRule.WINNER_DEALER;
        boolean loadedTenpaiChg = !nbt.contains("AllowTenpaiChange") || nbt.getBoolean("AllowTenpaiChange");
        boolean loadedScEx = !nbt.contains("ScExchange") || nbt.getBoolean("ScExchange");
        boolean loadedMuteMaid = nbt.contains("MuteMaidVoice")
            ? nbt.getBoolean("MuteMaidVoice")
            : io.github.hiroaaaa.ballsports.core.match.BallSportsMatchConfig.isMahjongDefaultMuteMaidVoice();
        boolean loadedHideSpectators = nbt.contains("HideSpectatorHands")
            ? nbt.getBoolean("HideSpectatorHands")
            : io.github.hiroaaaa.ballsports.core.match.BallSportsMatchConfig.isMahjongDefaultHideSpectatorHands();
        int loadedAiSpeed = nbt.contains("AiSpeedPct")
            ? nbt.getInt("AiSpeedPct")
            : io.github.hiroaaaa.ballsports.core.match.BallSportsMatchConfig.getMahjongAiActionSpeedPercent();
        boolean loadedWagering = nbt.contains("WageringEnabled")
            ? nbt.getBoolean("WageringEnabled")
            : io.github.hiroaaaa.ballsports.core.match.BallSportsMatchConfig.isMahjongWageringEnabled();
        int loadedScoreMult = nbt.contains("ScoreMultPct")
            ? nbt.getInt("ScoreMultPct")
            : io.github.hiroaaaa.ballsports.core.match.BallSportsMatchConfig.getMahjongScoreMultiplierPercent();
        boolean loadedMcrEight = nbt.contains("McrEightFanMin")
            ? nbt.getBoolean("McrEightFanMin")
            : io.github.hiroaaaa.ballsports.core.match.BallSportsMatchConfig.isMahjongMcrEightFanMin();
        ruleSettings = new MahjongRuleSettings(loadedDealerRule, loadedTenpaiChg, loadedHk, loadedScEx,
            loadedDiff, loadedMuteMaid, loadedHideSpectators, loadedAiSpeed, loadedWagering,
            loadedScoreMult, loadedMcrEight);
        initializedFromNbt = true;
        hkMinFan = ruleSettings.getHkMinFan();
        aiDifficulty = ruleSettings.getAiDifficulty();
        if (nbt.contains("Dealer")) {
            dealerSeat = nbt.getInt("Dealer") & 3;
        }
        if (nbt.contains("PrevWind")) {
            prevalentWind = nbt.getInt("PrevWind");
        }
        honba = nbt.contains("Honba") ? nbt.getInt("Honba") : honba;
        virtualAiMask = nbt.getInt("VirtualAiMask");
        hostUuid = nbt.containsUuid("HostUuid") ? nbt.getUuid("HostUuid") : null;
        for (int s = 0; s < 4; s++) {
            if (nbt.containsUuid("SeatOcc" + s)) {
                seatOccupants[s] = nbt.getUuid("SeatOcc" + s);
                seatIsHuman[s] = nbt.getBoolean("SeatHum" + s);
                seatNames[s] = nbt.contains("SeatName" + s) ? nbt.getString("SeatName" + s) : null;
            }
        }
        reconcileHost();
        postLoadMaidGraceTicks = 40;
        syncStateVersion++;
        rebuildGame();
        // INIT displays the saved table only. startRound clears all hands before dealing.
        for (int s = 0; s < 4; s++) {
            NbtList records = nbt.getList("Melds" + s, NbtElement.COMPOUND_TYPE);
            for (int i = 0; i < Math.min(4, records.size()); i++) {
                NbtCompound record = records.getCompound(i);
                Meld meld = Meld.restore(record.getString("Type"), record.getIntArray("Data"));
                if (meld != null) game.getHand(s).addMeld(meld);
            }
        }
        readWageringNbt(nbt);
    }

    // ---------------- 下注系统托管、结算、防刷与 NBT 序列化 (1.20.1) ----------------

    private static final class StackBucket {
        final ItemStack template;
        int totalCount;

        StackBucket(ItemStack template, int totalCount) {
            this.template = template;
            this.totalCount = totalCount;
        }
    }

    private void beginWageringMatch() {
        boolean[] humans = new boolean[4];
        for (int s = 0; s < 4; s++) {
            humans[s] = seatOccupants[s] != null && seatIsHuman[s];
            wageringSeatUuids[s] = humans[s] ? seatOccupants[s] : null;
            realSeatEscrow[s].clear();
        }
        realSharedPot.clear();
        benchmarkDisplayStack = ItemStack.EMPTY;
        lastWageringBanner = "";
        wageringLastBroadcastSec = -1;
        wageringSession.beginMatch(humans, MahjongWageringSession.DEFAULT_TARGET_HANDS);
    }

    private void beginWageringWindow() {
        if (!wageringSession.isMatchActive() || wageringSession.isWindowActive()) {
            return;
        }
        wageringSession.openWageringWindowForDealtHand();
        wageringLastBroadcastSec = (wageringSession.getWindowTicksRemaining() + 19) / 20;
        markDirtyAndSync(false, null);
        if (!(this.world instanceof ServerWorld)) {
            return;
        }
        ServerWorld sw = (ServerWorld) this.world;
        for (int s = 0; s < 4; s++) {
            if (wageringSession.needsConfirmation(s) && seatOccupants[s] != null) {
                ServerPlayerEntity sp = sw.getServer().getPlayerManager().getPlayer(seatOccupants[s]);
                if (sp != null) {
                    openWageringScreenForPlayer(sp);
                }
            }
        }
    }

    public void openWageringScreenForPlayer(ServerPlayerEntity player) {
        if (player == null || this.world == null || this.world.isClient) {
            return;
        }
        int seat = findSeatOf(player.getUuid());
        if (!wageringSession.needsConfirmation(seat)) {
            return;
        }
        MahjongNetwork.sendSyncToPlayer(this, player, false);
        BallSportsServices.PLATFORM.openExtendedScreen(
            player,
            new SimpleNamedScreenHandlerFactory(
                (syncId, inv, p) -> new MahjongWageringScreenHandler(syncId, inv, this.pos),
                Text.translatable("container.ballsports.mahjong_wagering")
            ),
            buf -> buf.writeBlockPos(this.pos)
        );
    }

    private void handleOpenWagerScreen(ServerPlayerEntity player) {
        openWageringScreenForPlayer(player);
    }

    private void handleWagerConfirm(ServerPlayerEntity player, C2SMahjongActionPacket packet) {
        int seat = findSeatOf(player.getUuid());
        if (seat < 0 || !wageringSession.needsConfirmation(seat)) {
            MahjongNetwork.sendSyncToPlayer(this, player, false);
            return;
        }
        if (!(player.currentScreenHandler instanceof MahjongWageringScreenHandler)) {
            return;
        }
        MahjongWageringScreenHandler handler = (MahjongWageringScreenHandler) player.currentScreenHandler;
        if (!this.pos.equals(handler.getTablePos())) {
            return;
        }
        List<ItemStack> peeked = handler.peekNonEmptyStacks();
        boolean soloDouble = wageringSession.getMode() == WageringMode.SOLO_VS_AI;
        for (int i = 0; i < peeked.size(); i++) {
            if (!MahjongLoanManager.isStackSafeForWager(peeked.get(i), soloDouble)) {
                player.sendMessage(Text.translatable("message.ballsports.mahjong.loan_err_forbidden_item").formatted(Formatting.RED), false);
                return;
            }
        }
        List<WageringItemEntry> realEntries = toWageringEntries(peeked);

        int rawLoanCount = packet != null ? packet.getLoanCount() : 0;
        int loanCount = Math.max(0, Math.min(WageringLoanLedger.MAX_SAFE_COUNT, rawLoanCount));
        List<WageringItemEntry> loanEntries = new ArrayList<WageringItemEntry>();
        String effectiveLoanItemId = "";
        if (loanCount > 0) {
            if (wageringSession.getMode() == WageringMode.MULTIPLAYER
                && !wageringSession.getBenchmarkItemId().isEmpty()) {
                effectiveLoanItemId = wageringSession.getBenchmarkItemId();
            } else if (!peeked.isEmpty()) {
                ItemStack sample = peeked.get(0);
                if (!MahjongLoanManager.isStackEligibleForLoanTemplate(sample)) {
                    player.sendMessage(Text.translatable("message.ballsports.mahjong.loan_err_forbidden_item").formatted(Formatting.RED), false);
                    return;
                }
                effectiveLoanItemId = Registries.ITEM.getId(sample.getItem()).toString();
            } else {
                effectiveLoanItemId = packet != null ? packet.getLoanItemId() : "";
            }
            if (!MahjongLoanManager.isItemIdEligibleForLoan(effectiveLoanItemId)) {
                player.sendMessage(Text.translatable("message.ballsports.mahjong.loan_err_forbidden_item").formatted(Formatting.RED), false);
                return;
            }
            loanEntries.add(new WageringItemEntry(effectiveLoanItemId, loanCount));
        }

        WageringValidationResult check = wageringSession.validateBetWithLoan(seat, realEntries, loanEntries);
        if (!check.isAccepted()) {
            sendValidationError(player, check);
            return;
        }
        List<ItemStack> extracted = handler.extractAllNonEmptyStacks();
        WageringValidationResult commit = wageringSession.submitBetWithLoan(seat, realEntries, loanEntries);
        if (!commit.isAccepted()) {
            giveOrDropItems(this.world, player, extracted, this.pos);
            sendValidationError(player, commit);
            return;
        }
        if (wageringSession.getMode() == WageringMode.MULTIPLAYER && benchmarkDisplayStack.isEmpty()) {
            if (!extracted.isEmpty()) {
                benchmarkDisplayStack = extracted.get(0).copyWithCount(1);
            } else if (!effectiveLoanItemId.isEmpty()) {
                benchmarkDisplayStack = resolveStandardStack(effectiveLoanItemId, 1);
            }
        }
        for (int i = 0; i < extracted.size(); i++) {
            addNormalizedStack(realSeatEscrow[seat], extracted.get(i));
        }
        player.closeHandledScreen();
        playTableSound(SoundEvents.ENTITY_EXPERIENCE_ORB_PICKUP, 0.75F, 1.20F);
        if (loanCount > 0) {
            broadcastTableMessage(Text.translatable("message.ballsports.mahjong.wager_confirmed_loan_chat",
                getSeatDisplayName(seat), resolveItemName(effectiveLoanItemId), loanCount).formatted(Formatting.GREEN));
        } else {
            broadcastTableMessage(Text.translatable("message.ballsports.mahjong.wager_confirmed_chat",
                getSeatDisplayName(seat)).formatted(Formatting.GREEN));
        }
        markDirtyAndSync(false, null);
    }

    private void handleWagerFold(ServerPlayerEntity player) {
        int seat = findSeatOf(player.getUuid());
        if (seat < 0 || !wageringSession.needsConfirmation(seat)) {
            player.closeHandledScreen();
            return;
        }
        player.closeHandledScreen();
        executeSeatFold(seat, false);
    }

    private void executeSeatFold(int seat, boolean timedOut) {
        if (seat < 0 || seat >= 4 || !wageringSession.isMatchActive()) {
            return;
        }
        closeWageringScreenForSeat(seat);
        List<ItemStack> foldedReal = new ArrayList<ItemStack>(realSeatEscrow[seat]);
        realSeatEscrow[seat].clear();
        List<WageringItemEntry> foldedLoans = wageringSession.drainSeatLoanEscrow(seat);

        MahjongLoanState loanState = (this.world instanceof ServerWorld)
            ? MahjongLoanState.get(((ServerWorld) this.world).getServer())
            : null;
        if (!foldedLoans.isEmpty() && loanState != null && wageringSeatUuids[seat] != null) {
            loanState.addDebts(wageringSeatUuids[seat], foldedLoans);
            notifyRecordedDebt(seat, foldedLoans);
        }

        @SuppressWarnings("unchecked")
        List<WageringItemEntry>[] preFoldSeatLoans = new List[4];
        for (int s = 0; s < 4; s++) {
            preFoldSeatLoans[s] = (s == seat)
                ? java.util.Collections.<WageringItemEntry>emptyList()
                : wageringSession.getSeatLoanEscrow(s);
        }

        WageringFoldDistribution dist = wageringSession.foldSeat(seat);
        String actorName = getSeatDisplayName(seat);

        if (wageringSession.getMode() == WageringMode.SOLO_VS_AI || dist.getActiveHumanCount() == 0) {
            wageringSession.clearAllLoanEscrows();
            clearAllEscrowsAndCloseScreens();
            lastWageringBanner = timedOut
                ? "超时未下注 · 押注物品已没收"
                : "弃注判负 · 押注物品已没收";
            broadcastTableMessage(Text.translatable(
                timedOut ? "message.ballsports.mahjong.wager_solo_timeout" : "message.ballsports.mahjong.wager_solo_fold",
                actorName).formatted(Formatting.RED));
            playTableSound(SoundEvents.ENTITY_ITEM_BREAK, 0.80F, 0.85F);
            for (int s = 0; s < 4; s++) {
                wageringSeatUuids[s] = null;
            }
            resetGameAfterWageringMatchEnded();
            markDirtyAndSync(false, null);
            return;
        }

        List<StackBucket> foldedBuckets = mergeEquivalentStacks(foldedReal);
        for (Map.Entry<Integer, List<WageringItemEntry>> e : dist.getHumanPayouts().entrySet()) {
            int targetSeat = e.getKey().intValue();
            List<ItemStack> targetRealPortion = consumeMatchingRealStacks(foldedBuckets, e.getValue());
            if (!targetRealPortion.isEmpty()) {
                deliverStandardAndRealPayout(targetSeat, toWageringEntries(targetRealPortion), targetRealPortion,
                    java.util.Collections.<WageringItemEntry>emptyList(), loanState);
            }
        }
        if (!dist.getRolledToPot().isEmpty()) {
            List<ItemStack> remReal = consumeMatchingRealStacks(foldedBuckets, dist.getRolledToPot());
            for (int i = 0; i < remReal.size(); i++) {
                addNormalizedStack(realSharedPot, remReal.get(i));
            }
        }

        if (dist.isMatchEnded() && dist.getForfeitWinnerSeat() >= 0) {
            int winner = dist.getForfeitWinnerSeat();
            List<ItemStack> allRemaining = drainAllRealEscrows();
            List<WageringItemEntry> winnerMatchLoans = preFoldSeatLoans[winner];
            wageringSession.clearAllLoanEscrows();
            closeAllWageringScreens();
            deliverStandardAndRealPayout(winner, dist.getForfeitWinnerPayout(), allRemaining, winnerMatchLoans, loanState);
            grantMahjongMatchWinAdvancements(winner);
            for (int s = 0; s < 4; s++) {
                wageringSeatUuids[s] = null;
            }
            String winName = getSeatDisplayName(winner);
            lastWageringBanner = "对手弃注 · " + winName + " 获胜通吃";
            broadcastTableMessage(Text.translatable("message.ballsports.mahjong.wager_forfeit_win",
                actorName, winName).formatted(Formatting.GOLD));
            playTableSound(SoundEvents.BLOCK_NOTE_BLOCK_CHIME.value(), 0.55F, 1.19F);
            playTableSound(SoundEvents.BLOCK_NOTE_BLOCK_HARP.value(), 0.48F, 1.50F);
            resetGameAfterWageringMatchEnded();
            markDirtyAndSync(false, null);
            return;
        }

        broadcastTableMessage(Text.translatable(
            timedOut ? "message.ballsports.mahjong.wager_mp_timeout" : "message.ballsports.mahjong.wager_mp_fold",
            actorName, dist.getActiveHumanCount(), dist.getAiCount()).formatted(Formatting.YELLOW));
        playTableSound(SoundEvents.BLOCK_WOOD_PLACE, 0.85F, 0.80F);
        markDirtyAndSync(false, null);
    }

    private void onRoundFinished() {
        game.clearAllAutoDiscard();
        Arrays.fill(autoDiscardDelayTicks, 0);
        clearVirtualAi();
        if (!wageringSession.isMatchActive()) {
            if (hasSeatedMaid()) {
                for (int s = 0; s < 4; s++) {
                    grantMahjongSeat(s, "maid_sparring");
                }
            }
            if (game.getResult() != null) {
                boolean spirit = game.skills() != null;
                for (GameResult.WinRecord wr : game.getResult().getWinRecords()) {
                    grantMahjongSeat(wr.getWinnerSeat(), "mahjong_win_match");
                    if (spirit) {
                        grantMahjongSeat(wr.getWinnerSeat(), "spirit_riichi_win");
                    }
                }
            }
            return;
        }
        if (game.getPhase() == GamePhase.RYUKYOKU) {
            wageringSession.onHandDraw();
            lastWageringBanner = "流局滚存 · 第" + wageringSession.getHandNumber() + "局奖池保留";
            broadcastTableMessage(Text.translatable("message.ballsports.mahjong.wager_draw_rollover").formatted(Formatting.AQUA));
            return;
        }
        if (game.getPhase() == GamePhase.AGARI) {
            boolean matchDone = wageringSession.onHandAgari();
            if (matchDone) {
                settleFinalMatch();
            } else {
                lastWageringBanner = "已完成 " + wageringSession.getCompletedAgariHands() + "/"
                    + wageringSession.getTargetHands() + " 局 · 奖池滚存下一局";
            }
        }
    }

    private void settleFinalMatch() {
        if (!wageringSession.isReadyForNaturalSettlement()) {
            abortWageringMatch();
            return;
        }
        boolean[] wasActiveHuman = new boolean[4];
        @SuppressWarnings("unchecked")
        List<ItemStack>[] seatCopy = new List[4];
        @SuppressWarnings("unchecked")
        List<WageringItemEntry>[] seatLoanCopy = new List[4];
        for (int s = 0; s < 4; s++) {
            wasActiveHuman[s] = (wageringSession.getSeatRole(s) == WageringSeatRole.HUMAN_ACTIVE);
            seatCopy[s] = new ArrayList<ItemStack>(realSeatEscrow[s]);
            realSeatEscrow[s].clear();
            seatLoanCopy[s] = wageringSession.drainSeatLoanEscrow(s);
        }
        List<ItemStack> sharedCopy = new ArrayList<ItemStack>(realSharedPot);
        realSharedPot.clear();
        benchmarkDisplayStack = ItemStack.EMPTY;

        MahjongLoanState loanState = (this.world instanceof ServerWorld)
            ? MahjongLoanState.get(((ServerWorld) this.world).getServer())
            : null;
        WageringMatchSettlement settlement = wageringSession.settleMatchIfCompleted(game.getScoresCopy());
        WageringMatchSettlement.Outcome outcome = settlement.getOutcome();

        if (outcome == WageringMatchSettlement.Outcome.ABORTED_REFUND) {
            for (int s = 0; s < 4; s++) {
                if (wasActiveHuman[s] && !seatCopy[s].isEmpty()) {
                    deliverItemsToSeat(s, seatCopy[s]);
                }
                wageringSeatUuids[s] = null;
            }
            lastWageringBanner = "对局已强制结束 · 已原样退还真实下注";
            broadcastTableMessage(Text.translatable("message.ballsports.mahjong.wager_force_ended_refund").formatted(Formatting.YELLOW));
            playTableSound(SoundEvents.BLOCK_WOOD_PLACE, 0.80F, 0.95F);
            return;
        }

        if (outcome == WageringMatchSettlement.Outcome.SOLO_WIN_DOUBLE
            || outcome == WageringMatchSettlement.Outcome.MULTIPLAYER_WIN_ALL) {
            int winner = settlement.getWinnerSeat();
            grantMahjongMatchWinAdvancements(winner);
            for (int s = 0; s < 4; s++) {
                if (s != winner && !seatLoanCopy[s].isEmpty() && loanState != null && wageringSeatUuids[s] != null) {
                    loanState.addDebts(wageringSeatUuids[s], seatLoanCopy[s]);
                    notifyRecordedDebt(s, seatLoanCopy[s]);
                }
            }
            List<ItemStack> combinedReal = new ArrayList<ItemStack>();
            for (int s = 0; s < 4; s++) {
                combinedReal.addAll(seatCopy[s]);
            }
            combinedReal.addAll(sharedCopy);

            List<ItemStack> finalPayouts = new ArrayList<ItemStack>();
            List<StackBucket> nonStandardBuckets = new ArrayList<StackBucket>();
            List<StackBucket> standardRealBuckets = new ArrayList<StackBucket>();
            List<StackBucket> mergedReal = mergeEquivalentStacks(combinedReal);
            int soloFactor = (outcome == WageringMatchSettlement.Outcome.SOLO_WIN_DOUBLE) ? 2 : 1;
            for (int i = 0; i < mergedReal.size(); i++) {
                StackBucket b = mergedReal.get(i);
                if (MahjongLoanManager.isStackEligibleForLoanTemplate(b.template)) {
                    int scaledCnt = WageringLoanLedger.saturatedMultiply(b.totalCount, soloFactor);
                    standardRealBuckets.add(new StackBucket(b.template, scaledCnt));
                } else {
                    int scaledCnt = WageringLoanLedger.saturatedMultiply(b.totalCount, soloFactor);
                    nonStandardBuckets.add(new StackBucket(b.template, scaledCnt));
                }
            }
            for (int i = 0; i < nonStandardBuckets.size(); i++) {
                StackBucket b = nonStandardBuckets.get(i);
                appendSplitCount(finalPayouts, b.template, b.totalCount);
            }

            List<WageringItemEntry> grossWinnerEntries = settlement.getPayoutsBySeat().get(Integer.valueOf(winner));
            List<WageringItemEntry> standardGross = filterOutNonStandardGross(grossWinnerEntries, nonStandardBuckets);
            List<ItemStack> materializedReal = new ArrayList<ItemStack>();
            for (int i = 0; i < standardRealBuckets.size(); i++) {
                StackBucket b = standardRealBuckets.get(i);
                appendSplitCount(materializedReal, b.template, b.totalCount);
            }
            if (loanState != null && wageringSeatUuids[winner] != null) {
                WageringLoanLedger.WinOffsetResult offset = loanState.settleWinnerAndOffsetDebts(
                    wageringSeatUuids[winner], standardGross, seatLoanCopy[winner]);
                finalPayouts.addAll(materializeEntriesWithRealFirst(offset.getNetPayouts(), materializedReal));
                notifyWinLoanOffset(winner, offset);
            } else {
                finalPayouts.addAll(materializeEntriesWithRealFirst(standardGross, materializedReal));
            }
            deliverItemsToSeat(winner, finalPayouts);
            String winName = getSeatDisplayName(winner);
            if (outcome == WageringMatchSettlement.Outcome.SOLO_WIN_DOUBLE) {
                lastWageringBanner = "大局完结 · " + winName + " 双倍(2x)领奖！";
                broadcastTableMessage(Text.translatable("message.ballsports.mahjong.wager_solo_win", winName).formatted(Formatting.GOLD));
                playTableSound(SoundEvents.BLOCK_NOTE_BLOCK_CHIME.value(), 0.58F, 1.26F);
                playTableSound(SoundEvents.BLOCK_NOTE_BLOCK_HARP.value(), 0.50F, 1.59F);
            } else {
                lastWageringBanner = "大局完结 · " + winName + " 胜者通吃全部奖池！";
                broadcastTableMessage(Text.translatable("message.ballsports.mahjong.wager_mp_win", winName).formatted(Formatting.GOLD));
                playTableSound(SoundEvents.BLOCK_NOTE_BLOCK_CHIME.value(), 0.56F, 1.19F);
                playTableSound(SoundEvents.BLOCK_NOTE_BLOCK_HARP.value(), 0.48F, 1.50F);
            }
        } else if (outcome == WageringMatchSettlement.Outcome.TIE_REFUND) {
            int activeHumanCount = 0;
            int aiCount = 0;
            @SuppressWarnings("unchecked")
            List<ItemStack>[] refundLists = new List[4];
            for (int s = 0; s < 4; s++) {
                refundLists[s] = new ArrayList<ItemStack>();
                if (wasActiveHuman[s]) {
                    activeHumanCount++;
                    refundLists[s].addAll(seatCopy[s]);
                } else if (wageringSeatUuids[s] == null) {
                    aiCount++;
                }
            }
            int n = Math.max(1, activeHumanCount + aiCount);
            if (!sharedCopy.isEmpty() && activeHumanCount > 0) {
                List<StackBucket> mergedShared = mergeEquivalentStacks(sharedCopy);
                for (int i = 0; i < mergedShared.size(); i++) {
                    StackBucket b = mergedShared.get(i);
                    int per = b.totalCount / n;
                    if (per > 0) {
                        for (int s = 0; s < 4; s++) {
                            if (wasActiveHuman[s]) {
                                appendSplitCount(refundLists[s], b.template, per);
                            }
                        }
                    }
                }
            }
            for (int s = 0; s < 4; s++) {
                if (!refundLists[s].isEmpty()) {
                    deliverItemsToSeat(s, refundLists[s]);
                }
            }
            lastWageringBanner = "绝对平分 · 下注物品已原路退回";
            broadcastTableMessage(Text.translatable("message.ballsports.mahjong.wager_tie_refund").formatted(Formatting.AQUA));
            playTableSound(SoundEvents.ENTITY_PLAYER_LEVELUP, 0.80F, 1.0F);
        } else {
            for (int s = 0; s < 4; s++) {
                if (!seatLoanCopy[s].isEmpty() && loanState != null && wageringSeatUuids[s] != null) {
                    loanState.addDebts(wageringSeatUuids[s], seatLoanCopy[s]);
                    notifyRecordedDebt(s, seatLoanCopy[s]);
                }
            }
            lastWageringBanner = "大局完结 · AI 获胜，奖池物品已没收";
            broadcastTableMessage(Text.translatable("message.ballsports.mahjong.wager_ai_win_confiscated").formatted(Formatting.RED));
            playTableSound(SoundEvents.ENTITY_ITEM_BREAK, 0.80F, 0.85F);
        }
        for (int s = 0; s < 4; s++) {
            wageringSeatUuids[s] = null;
        }
    }

    private ServerPlayerEntity advPlayer(int seat) {
        if (seat < 0 || seat >= 4 || !(this.world instanceof ServerWorld)) {
            return null;
        }
        UUID id = wageringSeatUuids[seat] != null
                ? wageringSeatUuids[seat]
                : (seatIsHuman[seat] ? seatOccupants[seat] : null);
        if (id == null) {
            return null;
        }
        ServerWorld sw = (ServerWorld) this.world;
        return sw.getServer() == null ? null : sw.getServer().getPlayerManager().getPlayer(id);
    }

    private void grantMahjongSeat(int seat, String advId) {
        ServerPlayerEntity player = advPlayer(seat);
        if (player != null) {
            io.github.hiroaaaa.ballsports.core.util.BallSportsAdvancements.grant(player, advId);
        }
    }

    private boolean hasSeatedMaid() {
        if (!MahjongMaidBridge.isMaidSupportAvailable()) {
            return false;
        }
        for (int s = 0; s < 4; s++) {
            if (findSeatedNonHumanEntity(s) != null) {
                return true;
            }
        }
        return false;
    }

    private void grantMahjongMatchWinAdvancements(int winnerSeat) {
        grantMahjongSeat(winnerSeat, "mahjong_win_match");
        if (game.skills() != null) {
            grantMahjongSeat(winnerSeat, "spirit_riichi_win");
        }
        if (hasSeatedMaid()) {
            for (int s = 0; s < 4; s++) {
                grantMahjongSeat(s, "maid_sparring");
            }
        }
    }

    private void resetGameAfterWageringMatchEnded() {
        dealerSeat = 0;
        prevalentWind = 27;
        honba = 0;
        plannedAiDiscard = null;
        plannedAiSeat = -1;
        preLiftTriggeredForTurn = false;
        aiThinkCooldown = 0;
        idleWaitTicks = 0;
        for (int i = 0; i < 4; i++) {
            riichiDiscardIndices[i] = -1;
            hoveredHandIndices[i] = -1;
            autoDiscardDelayTicks[i] = 0;
            seatTenpai[i] = false;
            seatWaitHash[i] = 0;
            privateNoticeKind[i] = MahjongClientView.NOTICE_NONE;
        }
        publicNoticeKind = MahjongClientView.NOTICE_NONE;
        publicNoticeSeat = -1;
        animState = TableAnimState.IDLE;
        animElapsedTicks = 0;
        animDurationTicks = 1;
        actionEventSeq++;
        lastEventTypeOrdinal = -1;
        clearVirtualAi();
        rebuildGame();
    }

    private void abortWageringMatch() {
        closeAllWageringScreens();
        boolean[] activeHuman = new boolean[4];
        int activeHumanCount = 0;
        @SuppressWarnings("unchecked")
        List<ItemStack>[] realCopy = new List[4];
        for (int s = 0; s < 4; s++) {
            activeHuman[s] = (wageringSession.getSeatRole(s) == WageringSeatRole.HUMAN_ACTIVE);
            if (activeHuman[s]) {
                activeHumanCount++;
            }
            realCopy[s] = new ArrayList<ItemStack>(realSeatEscrow[s]);
            realSeatEscrow[s].clear();
        }
        List<ItemStack> sharedCopy = new ArrayList<ItemStack>(realSharedPot);
        realSharedPot.clear();
        benchmarkDisplayStack = ItemStack.EMPTY;
        wageringSession.abortMatch();

        List<ItemStack> sharedRemainder = new ArrayList<ItemStack>();
        if (!sharedCopy.isEmpty()) {
            List<StackBucket> mergedShared = mergeEquivalentStacks(sharedCopy);
            for (int i = 0; i < mergedShared.size(); i++) {
                StackBucket b = mergedShared.get(i);
                int per = activeHumanCount > 0 ? (b.totalCount / activeHumanCount) : 0;
                int rem = activeHumanCount > 0 ? (b.totalCount % activeHumanCount) : b.totalCount;
                if (per > 0) {
                    for (int s = 0; s < 4; s++) {
                        if (activeHuman[s]) {
                            appendSplitCount(realCopy[s], b.template, per);
                        }
                    }
                }
                if (rem > 0) {
                    appendSplitCount(sharedRemainder, b.template, rem);
                }
            }
        }

        for (int s = 0; s < 4; s++) {
            if (activeHuman[s] && !realCopy[s].isEmpty()) {
                deliverItemsToSeat(s, realCopy[s]);
            }
            wageringSeatUuids[s] = null;
        }
        if (!sharedRemainder.isEmpty()) {
            giveOrDropItems(this.world, null, sharedRemainder, this.pos);
        }
        lastWageringBanner = "对局已强制结束 · 已原样退还真实下注";
        broadcastTableMessage(Text.translatable("message.ballsports.mahjong.wager_force_ended_refund").formatted(Formatting.YELLOW));
        playTableSound(SoundEvents.BLOCK_WOOD_PLACE, 0.80F, 0.95F);
        markDirtyAndSync(false, null);
    }

    public void dropWageringPotOnBreak() {
        if (this.world == null || this.world.isClient) {
            return;
        }
        closeAllWageringScreens();
        List<ItemStack> toDrop = drainAllRealEscrows();
        wageringSession.abortMatch();
        for (int s = 0; s < 4; s++) {
            wageringSeatUuids[s] = null;
        }
        lastWageringBanner = "";
        for (int i = 0; i < toDrop.size(); i++) {
            ItemStack st = toDrop.get(i);
            if (!st.isEmpty()) {
                Block.dropStack(this.world, this.pos, st);
            }
        }
    }

    private List<ItemStack> drainAllRealEscrows() {
        List<ItemStack> out = new ArrayList<ItemStack>();
        for (int s = 0; s < 4; s++) {
            out.addAll(realSeatEscrow[s]);
            realSeatEscrow[s].clear();
        }
        out.addAll(realSharedPot);
        realSharedPot.clear();
        benchmarkDisplayStack = ItemStack.EMPTY;
        return out;
    }

    private void clearAllEscrowsAndCloseScreens() {
        closeAllWageringScreens();
        for (int s = 0; s < 4; s++) {
            realSeatEscrow[s].clear();
        }
        realSharedPot.clear();
        benchmarkDisplayStack = ItemStack.EMPTY;
    }

    private void closeWageringScreenForSeat(int seat) {
        if (!(this.world instanceof ServerWorld) || seat < 0 || seat >= 4) {
            return;
        }
        UUID uuid = seatOccupants[seat] != null ? seatOccupants[seat] : wageringSeatUuids[seat];
        if (uuid == null) {
            return;
        }
        ServerPlayerEntity sp = ((ServerWorld) this.world).getServer().getPlayerManager().getPlayer(uuid);
        if (sp != null && sp.currentScreenHandler instanceof MahjongWageringScreenHandler) {
            MahjongWageringScreenHandler h = (MahjongWageringScreenHandler) sp.currentScreenHandler;
            if (this.pos.equals(h.getTablePos())) {
                sp.closeHandledScreen();
            }
        }
    }

    private void closeAllWageringScreens() {
        if (!(this.world instanceof ServerWorld)) {
            return;
        }
        ServerWorld sw = (ServerWorld) this.world;
        for (ServerPlayerEntity sp : sw.getPlayers()) {
            if (sp.currentScreenHandler instanceof MahjongWageringScreenHandler) {
                MahjongWageringScreenHandler h = (MahjongWageringScreenHandler) sp.currentScreenHandler;
                if (this.pos.equals(h.getTablePos())) {
                    sp.closeHandledScreen();
                }
            }
        }
    }

    private void sendValidationError(ServerPlayerEntity player, WageringValidationResult check) {
        if (check.getExpectedCount() > 0 && !check.getExpectedItemId().isEmpty()) {
            String itemName = resolveItemName(check.getExpectedItemId());
            player.sendMessage(Text.translatable(check.getErrorKey(), itemName, check.getExpectedCount()).formatted(Formatting.RED), false);
        } else {
            player.sendMessage(Text.translatable(check.getErrorKey()).formatted(Formatting.RED), false);
        }
    }

    private static String resolveItemName(String itemId) {
        if (!benchmarkDisplayNameHint(itemId).isEmpty()) {
            return benchmarkDisplayNameHint(itemId);
        }
        return itemId;
    }

    private static String benchmarkDisplayNameHint(String itemId) {
        net.minecraft.util.Identifier id = net.minecraft.util.Identifier.tryParse(itemId);
        if (id != null && Registries.ITEM.containsId(id)) {
            return Registries.ITEM.get(id).getName().getString();
        }
        return itemId;
    }

    private void broadcastTableMessage(Text msg) {
        if (!(this.world instanceof ServerWorld)) {
            return;
        }
        ServerWorld sw = (ServerWorld) this.world;
        double cx = this.pos.getX() + 0.5D;
        double cz = this.pos.getZ() + 0.5D;
        for (ServerPlayerEntity sp : sw.getPlayers()) {
            if (findSeatOf(sp.getUuid()) >= 0 || sp.squaredDistanceTo(cx, this.pos.getY() + 0.5D, cz) <= 576.0D) {
                sp.sendMessage(msg, false);
            }
        }
    }

    private static void appendSplitCount(List<ItemStack> target, ItemStack template, int count) {
        if (target == null || template == null || template.isEmpty() || count <= 0) {
            return;
        }
        int rem = Math.min(count, WageringLoanLedger.MAX_SAFE_COUNT);
        int maxStack = Math.max(1, template.getMaxCount());
        int guardChunks = Math.max(256, target.size() + 256);
        while (rem > 0 && target.size() < guardChunks) {
            int take = Math.min(rem, maxStack);
            target.add(template.copyWithCount(take));
            rem -= take;
        }
        if (rem > 0) {
            // Preserve huge standard counts on one virtual stack template for streaming delivery
            ItemStack tail = template.copyWithCount(rem);
            target.add(tail);
        }
    }

    private void deliverStandardAndRealPayout(int seat,
                                              List<WageringItemEntry> grossEntries,
                                              List<ItemStack> realStacks,
                                              List<WageringItemEntry> matchLoans,
                                              MahjongLoanState loanState) {
        UUID uuid = (seat >= 0 && seat < 4)
            ? (wageringSeatUuids[seat] != null ? wageringSeatUuids[seat] : seatOccupants[seat])
            : null;
        if (loanState != null && uuid != null) {
            WageringLoanLedger.WinOffsetResult offset = loanState.settleWinnerAndOffsetDebts(
                uuid, grossEntries, matchLoans);
            List<ItemStack> netStacks = materializeEntriesWithRealFirst(offset.getNetPayouts(), realStacks);
            notifyWinLoanOffset(seat, offset);
            deliverItemsToSeat(seat, netStacks);
        } else {
            deliverItemsToSeat(seat, materializeEntriesWithRealFirst(grossEntries, realStacks));
        }
    }

    private void notifyWinLoanOffset(int seat, WageringLoanLedger.WinOffsetResult offset) {
        if (offset == null || (!offset.hasAnyOffset() && offset.getUnpaidMatchLoans().isEmpty())) {
            return;
        }
        if (!(this.world instanceof ServerWorld) || seat < 0 || seat >= 4) {
            return;
        }
        UUID uuid = wageringSeatUuids[seat] != null ? wageringSeatUuids[seat] : seatOccupants[seat];
        ServerPlayerEntity sp = uuid != null ? ((ServerWorld) this.world).getServer().getPlayerManager().getPlayer(uuid) : null;
        if (sp == null) {
            return;
        }
        List<WageringItemEntry> totalOffset = new ArrayList<WageringItemEntry>();
        totalOffset.addAll(offset.getOffsetMatchLoans());
        totalOffset.addAll(offset.getOffsetPriorDebts());
        List<WageringItemEntry> mergedOffset = WageringItemEntry.mergeByItemId(totalOffset);
        if (!mergedOffset.isEmpty()) {
            sp.sendMessage(Text.translatable("message.ballsports.mahjong.loan_win_offset",
                formatEntryListSummary(mergedOffset)).formatted(Formatting.AQUA), false);
        }
        if (!offset.getUnpaidMatchLoans().isEmpty()) {
            sp.sendMessage(Text.translatable("message.ballsports.mahjong.loan_recorded_debt",
                formatEntryListSummary(offset.getUnpaidMatchLoans())).formatted(Formatting.YELLOW), false);
        }
    }

    private void notifyRecordedDebt(int seat, List<WageringItemEntry> addedDebts) {
        if (addedDebts == null || addedDebts.isEmpty() || !(this.world instanceof ServerWorld) || seat < 0 || seat >= 4) {
            return;
        }
        UUID uuid = wageringSeatUuids[seat] != null ? wageringSeatUuids[seat] : seatOccupants[seat];
        ServerPlayerEntity sp = uuid != null ? ((ServerWorld) this.world).getServer().getPlayerManager().getPlayer(uuid) : null;
        if (sp != null) {
            sp.sendMessage(Text.translatable("message.ballsports.mahjong.loan_recorded_debt",
                formatEntryListSummary(addedDebts)).formatted(Formatting.YELLOW), false);
        }
    }

    private static String formatEntryListSummary(List<WageringItemEntry> entries) {
        if (entries == null || entries.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < entries.size(); i++) {
            WageringItemEntry e = entries.get(i);
            if (sb.length() > 0) {
                sb.append(", ");
            }
            sb.append(resolveItemName(e.getItemId())).append(" x").append(e.getCount());
        }
        return sb.toString();
    }

    private static List<WageringItemEntry> filterOutNonStandardGross(List<WageringItemEntry> gross,
                                                                     List<StackBucket> nonStandardBuckets) {
        if (gross == null || gross.isEmpty() || nonStandardBuckets == null || nonStandardBuckets.isEmpty()) {
            return gross == null ? java.util.Collections.<WageringItemEntry>emptyList() : gross;
        }
        Map<String, Integer> nonStdCounts = new HashMap<String, Integer>();
        for (int i = 0; i < nonStandardBuckets.size(); i++) {
            StackBucket b = nonStandardBuckets.get(i);
            String id = Registries.ITEM.getId(b.template.getItem()).toString();
            Integer prev = nonStdCounts.get(id);
            nonStdCounts.put(id, Integer.valueOf(WageringLoanLedger.saturatedAdd(prev == null ? 0 : prev.intValue(), b.totalCount)));
        }
        List<WageringItemEntry> out = new ArrayList<WageringItemEntry>();
        for (int i = 0; i < gross.size(); i++) {
            WageringItemEntry e = gross.get(i);
            Integer deduct = nonStdCounts.get(e.getItemId());
            int rem = e.getCount();
            if (deduct != null && deduct.intValue() > 0) {
                int take = Math.min(rem, deduct.intValue());
                rem -= take;
                nonStdCounts.put(e.getItemId(), Integer.valueOf(deduct.intValue() - take));
            }
            if (rem > 0) {
                out.add(e.withCount(rem));
            }
        }
        return out;
    }

    private static List<ItemStack> consumeMatchingRealStacks(List<StackBucket> sourceBuckets,
                                                             List<WageringItemEntry> targetEntries) {
        List<ItemStack> consumed = new ArrayList<ItemStack>();
        if (sourceBuckets == null || sourceBuckets.isEmpty() || targetEntries == null || targetEntries.isEmpty()) {
            return consumed;
        }
        for (int i = 0; i < targetEntries.size(); i++) {
            WageringItemEntry req = targetEntries.get(i);
            int rem = req.getCount();
            for (int b = 0; b < sourceBuckets.size() && rem > 0; b++) {
                StackBucket bucket = sourceBuckets.get(b);
                if (bucket.totalCount <= 0) {
                    continue;
                }
                String bId = Registries.ITEM.getId(bucket.template.getItem()).toString();
                if (!req.getItemId().equals(bId)) {
                    continue;
                }
                int take = Math.min(rem, bucket.totalCount);
                bucket.totalCount -= take;
                rem -= take;
                consumed.add(bucket.template.copyWithCount(take));
            }
        }
        return consumed;
    }

    private static List<ItemStack> materializeEntriesWithRealFirst(List<WageringItemEntry> entries,
                                                                   List<ItemStack> realStacks) {
        List<ItemStack> out = new ArrayList<ItemStack>();
        if (entries == null || entries.isEmpty()) {
            return out;
        }
        List<StackBucket> realBuckets = mergeEquivalentStacks(realStacks);
        for (int i = 0; i < entries.size(); i++) {
            WageringItemEntry e = entries.get(i);
            int rem = e.getCount();
            for (int b = 0; b < realBuckets.size() && rem > 0; b++) {
                StackBucket bucket = realBuckets.get(b);
                if (bucket.totalCount <= 0) {
                    continue;
                }
                String bId = Registries.ITEM.getId(bucket.template.getItem()).toString();
                if (!e.getItemId().equals(bId)) {
                    continue;
                }
                int take = Math.min(rem, bucket.totalCount);
                bucket.totalCount -= take;
                rem -= take;
                out.add(bucket.template.copyWithCount(take));
            }
            if (rem > 0) {
                ItemStack std = resolveStandardStack(e.getItemId(), rem);
                if (!std.isEmpty()) {
                    out.add(std);
                }
            }
        }
        return out;
    }

    private static ItemStack resolveStandardStack(String itemId, int count) {
        if (itemId == null || itemId.isEmpty() || count <= 0) {
            return ItemStack.EMPTY;
        }
        net.minecraft.util.Identifier id = net.minecraft.util.Identifier.tryParse(itemId);
        if (id != null && Registries.ITEM.containsId(id)) {
            return new ItemStack(Registries.ITEM.get(id), count);
        }
        return ItemStack.EMPTY;
    }

    private void deliverItemsToSeat(int seat, List<ItemStack> stacks) {
        if (stacks == null || stacks.isEmpty() || this.world == null || this.world.isClient) {
            return;
        }
        UUID uuid = (seat >= 0 && seat < 4)
            ? (wageringSeatUuids[seat] != null ? wageringSeatUuids[seat] : seatOccupants[seat])
            : null;
        ServerPlayerEntity sp = (uuid != null && this.world instanceof ServerWorld)
            ? ((ServerWorld) this.world).getServer().getPlayerManager().getPlayer(uuid)
            : null;
        if ((sp == null || !sp.isAlive() || sp.isRemoved()) && uuid != null && this.world instanceof ServerWorld) {
            MahjongLoanState loanState = MahjongLoanState.get(((ServerWorld) this.world).getServer());
            List<StackBucket> buckets = mergeEquivalentStacks(stacks);
            List<ItemStack> immediateFallback = new ArrayList<ItemStack>();
            for (int i = 0; i < buckets.size(); i++) {
                StackBucket b = buckets.get(i);
                if (MahjongLoanManager.isStackEligibleForLoanTemplate(b.template)) {
                    String itemId = Registries.ITEM.getId(b.template.getItem()).toString();
                    loanState.addPendingDelivery(uuid, itemId, b.totalCount);
                } else {
                    immediateFallback.add(b.template.copyWithCount(b.totalCount));
                }
            }
            if (!immediateFallback.isEmpty()) {
                giveOrDropItems(this.world, null, immediateFallback, this.pos);
            }
            return;
        }
        giveOrDropItems(this.world, sp, stacks, this.pos);
    }

    /**
     * Safely delivers wagering rewards or refunds using streaming inventory insertion and capped immediate
     * ground drops (enqueuing huge standard overflows into {@link MahjongLoanState} to avoid entity spam).
     */
    public static void giveOrDropItems(World world,
                                       ServerPlayerEntity player,
                                       List<ItemStack> stacks,
                                       BlockPos fallbackTablePos) {
        if (stacks == null || stacks.isEmpty()) {
            return;
        }
        List<StackBucket> buckets = mergeEquivalentStacks(stacks);
        if (buckets.isEmpty()) {
            return;
        }

        if (player != null && !player.isRemoved() && player.isAlive()) {
            boolean overflowDropped = false;
            boolean batchedOverflow = false;
            for (int i = 0; i < buckets.size(); i++) {
                StackBucket bucket = buckets.get(i);
                int maxStack = Math.max(1, bucket.template.getMaxCount());
                while (bucket.totalCount > 0) {
                    int take = Math.min(bucket.totalCount, maxStack);
                    ItemStack chunk = bucket.template.copyWithCount(take);
                    int before = chunk.getCount();
                    player.getInventory().insertStack(chunk);
                    int inserted = before - chunk.getCount();
                    bucket.totalCount -= inserted;
                    if (!chunk.isEmpty()) {
                        break;
                    }
                }
            }
            int immediateDropsLeft = 32;
            for (int i = 0; i < buckets.size(); i++) {
                StackBucket bucket = buckets.get(i);
                int maxStack = Math.max(1, bucket.template.getMaxCount());
                while (bucket.totalCount > 0 && immediateDropsLeft > 0) {
                    int take = Math.min(bucket.totalCount, maxStack);
                    player.dropItem(bucket.template.copyWithCount(take), false);
                    bucket.totalCount -= take;
                    immediateDropsLeft--;
                    overflowDropped = true;
                }
                if (bucket.totalCount > 0) {
                    if (world instanceof ServerWorld && MahjongLoanManager.isStackEligibleForLoanTemplate(bucket.template)) {
                        String itemId = Registries.ITEM.getId(bucket.template.getItem()).toString();
                        MahjongLoanState.get(((ServerWorld) world).getServer())
                            .addPendingDelivery(player.getUuid(), itemId, bucket.totalCount);
                        bucket.totalCount = 0;
                        batchedOverflow = true;
                    } else {
                        while (bucket.totalCount > 0) {
                            int take = Math.min(bucket.totalCount, maxStack);
                            player.dropItem(bucket.template.copyWithCount(take), false);
                            bucket.totalCount -= take;
                            overflowDropped = true;
                        }
                    }
                }
            }
            if (overflowDropped) {
                player.sendMessage(
                    Text.translatable("message.ballsports.mahjong.wager_inventory_overflow").formatted(Formatting.YELLOW),
                    false
                );
            }
            if (batchedOverflow) {
                player.sendMessage(
                    Text.translatable("message.ballsports.mahjong.wager_overflow_batched").formatted(Formatting.AQUA),
                    false
                );
            }
            return;
        }

        if (world != null && !world.isClient) {
            BlockPos dropPos = (fallbackTablePos != null ? fallbackTablePos : BlockPos.ORIGIN).up();
            int dropsLeft = 64;
            for (int i = 0; i < buckets.size() && dropsLeft > 0; i++) {
                StackBucket bucket = buckets.get(i);
                int maxStack = Math.max(1, bucket.template.getMaxCount());
                while (bucket.totalCount > 0 && dropsLeft > 0) {
                    int take = Math.min(bucket.totalCount, maxStack);
                    Block.dropStack(world, dropPos, bucket.template.copyWithCount(take));
                    bucket.totalCount -= take;
                    dropsLeft--;
                }
            }
        }
    }

    private static List<WageringItemEntry> toWageringEntries(List<ItemStack> stacks) {
        List<WageringItemEntry> list = new ArrayList<WageringItemEntry>();
        for (int i = 0; i < stacks.size(); i++) {
            ItemStack st = stacks.get(i);
            if (!st.isEmpty()) {
                String id = Registries.ITEM.getId(st.getItem()).toString();
                list.add(new WageringItemEntry(id, st.getCount()));
            }
        }
        return list;
    }

    private static List<StackBucket> mergeEquivalentStacks(List<ItemStack> source) {
        List<StackBucket> buckets = new ArrayList<StackBucket>();
        for (int i = 0; i < source.size(); i++) {
            ItemStack st = source.get(i);
            if (st == null || st.isEmpty()) {
                continue;
            }
            StackBucket found = null;
            for (int b = 0; b < buckets.size(); b++) {
                if (ItemStack.canCombine(buckets.get(b).template, st)) {
                    found = buckets.get(b);
                    break;
                }
            }
            if (found != null) {
                found.totalCount = WageringLoanLedger.saturatedAdd(found.totalCount, st.getCount());
            } else {
                buckets.add(new StackBucket(st.copyWithCount(1), Math.min(st.getCount(), WageringLoanLedger.MAX_SAFE_COUNT)));
            }
        }
        return buckets;
    }

    private static void addNormalizedStack(List<ItemStack> target, ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return;
        }
        addNormalizedCount(target, stack, stack.getCount());
    }

    private static void addNormalizedCount(List<ItemStack> target, ItemStack template, int count) {
        if (template == null || template.isEmpty() || count <= 0) {
            return;
        }
        int maxStack = Math.max(1, template.getMaxCount());
        int rem = count;
        for (int i = 0; i < target.size() && rem > 0; i++) {
            ItemStack existing = target.get(i);
            if (ItemStack.canCombine(existing, template) && existing.getCount() < maxStack) {
                int space = maxStack - existing.getCount();
                int add = Math.min(space, rem);
                existing.increment(add);
                rem -= add;
            }
        }
        while (rem > 0) {
            int take = Math.min(rem, maxStack);
            target.add(template.copyWithCount(take));
            rem -= take;
        }
    }

    private void writeWageringNbt(NbtCompound nbt) {
        if (!wageringSession.isMatchActive()) {
            return;
        }
        NbtCompound ws = new NbtCompound();
        ws.putBoolean("Active", wageringSession.isMatchActive());
        ws.putInt("Mode", wageringSession.getMode().ordinal());
        ws.putInt("HandNum", wageringSession.getHandNumber());
        ws.putInt("AgariHands", wageringSession.getCompletedAgariHands());
        ws.putInt("DrawRoll", wageringSession.getDrawRolloverCount());
        ws.putInt("TargetHands", wageringSession.getTargetHands());
        ws.putBoolean("WinActive", wageringSession.isWindowActive());
        ws.putInt("WinTicks", wageringSession.getWindowTicksRemaining());
        ws.putString("BenchId", wageringSession.getBenchmarkItemId());
        ws.putInt("BenchCnt", wageringSession.getBenchmarkCount());
        ws.putString("Banner", lastWageringBanner);
        if (!benchmarkDisplayStack.isEmpty()) {
            NbtCompound benchNbt = new NbtCompound();
            benchmarkDisplayStack.copyWithCount(1).writeNbt(benchNbt);
            ws.put("BenchStack", benchNbt);
        }
        int[] scores = game.getScoresCopy();
        ws.putIntArray("MatchScores", scores);
        if (game.skills() != null) ws.putInt("SpiritPot", game.getPot());
        for (int s = 0; s < 4; s++) {
            ws.putInt("Role" + s, wageringSession.getSeatRole(s).ordinal());
            ws.putBoolean("Conf" + s, wageringSession.isSeatConfirmed(s));
            if (wageringSeatUuids[s] != null) {
                ws.putUuid("Uuid" + s, wageringSeatUuids[s]);
            }
            ws.put("Escrow" + s, writeStackListNbt(realSeatEscrow[s]));
            ws.put("SeatLoans" + s, writeLoanEntryListNbt(wageringSession.getSeatLoanEscrow(s)));
        }
        ws.put("SharedPot", writeStackListNbt(realSharedPot));
        nbt.put("WageringState", ws);
    }

    private void readWageringNbt(NbtCompound nbt) {
        wageringSession.reset();
        for (int s = 0; s < 4; s++) {
            realSeatEscrow[s].clear();
            wageringSeatUuids[s] = null;
        }
        realSharedPot.clear();
        benchmarkDisplayStack = ItemStack.EMPTY;
        lastWageringBanner = "";

        if (!nbt.contains("WageringState", NbtElement.COMPOUND_TYPE)) {
            return;
        }
        NbtCompound ws = nbt.getCompound("WageringState");
        if (!ws.getBoolean("Active")) {
            return;
        }
        WageringMode mode = WageringMode.fromOrdinal(ws.getInt("Mode"));
        int handNum = ws.getInt("HandNum");
        int agariHands = ws.getInt("AgariHands");
        int drawRoll = ws.getInt("DrawRoll");
        int targetHands = ws.contains("TargetHands") ? ws.getInt("TargetHands") : MahjongWageringSession.DEFAULT_TARGET_HANDS;
        boolean winActive = ws.getBoolean("WinActive");
        int winTicks = ws.getInt("WinTicks");
        String benchId = ws.getString("BenchId");
        int benchCnt = ws.getInt("BenchCnt");
        lastWageringBanner = ws.getString("Banner");
        if (ws.contains("BenchStack", NbtElement.COMPOUND_TYPE)) {
            benchmarkDisplayStack = ItemStack.fromNbt(ws.getCompound("BenchStack"));
        }
        if (ws.contains("MatchScores", NbtElement.INT_ARRAY_TYPE)) {
            game.setScoresForRestore(ws.getIntArray("MatchScores"));
            if (game.skills() != null) game.addToPot(ws.getInt("SpiritPot"));
        }

        WageringSeatRole[] roles = new WageringSeatRole[4];
        boolean[] conf = new boolean[4];
        @SuppressWarnings("unchecked")
        List<WageringItemEntry>[] escrows = new List[4];
        @SuppressWarnings("unchecked")
        List<WageringItemEntry>[] seatLoans = new List[4];
        for (int s = 0; s < 4; s++) {
            roles[s] = WageringSeatRole.fromOrdinal(ws.getInt("Role" + s));
            conf[s] = ws.getBoolean("Conf" + s);
            if (ws.containsUuid("Uuid" + s)) {
                wageringSeatUuids[s] = ws.getUuid("Uuid" + s);
            }
            readStackListNbt(ws.getList("Escrow" + s, NbtElement.COMPOUND_TYPE), realSeatEscrow[s]);
            seatLoans[s] = readLoanEntryListNbt(ws.getList("SeatLoans" + s, NbtElement.COMPOUND_TYPE));
            List<WageringItemEntry> combinedEntries = new ArrayList<WageringItemEntry>(toWageringEntries(realSeatEscrow[s]));
            combinedEntries.addAll(seatLoans[s]);
            escrows[s] = WageringItemEntry.mergeByItemId(combinedEntries);
        }
        readStackListNbt(ws.getList("SharedPot", NbtElement.COMPOUND_TYPE), realSharedPot);
        List<WageringItemEntry> sharedEntries = toWageringEntries(realSharedPot);

        wageringSession.restoreState(
            true, mode, handNum, agariHands, drawRoll, targetHands,
            winActive, winTicks, benchId, benchCnt,
            roles, conf, escrows, seatLoans, sharedEntries
        );
    }

    private static NbtList writeLoanEntryListNbt(List<WageringItemEntry> entries) {
        NbtList list = new NbtList();
        if (entries == null) {
            return list;
        }
        for (int i = 0; i < entries.size(); i++) {
            WageringItemEntry e = entries.get(i);
            NbtCompound c = new NbtCompound();
            c.putString("Item", e.getItemId());
            c.putInt("Count", e.getCount());
            list.add(c);
        }
        return list;
    }

    private static List<WageringItemEntry> readLoanEntryListNbt(NbtList list) {
        if (list == null || list.isEmpty()) {
            return java.util.Collections.emptyList();
        }
        List<WageringItemEntry> out = new ArrayList<WageringItemEntry>(list.size());
        for (int i = 0; i < list.size(); i++) {
            NbtCompound c = list.getCompound(i);
            String item = c.getString("Item");
            int cnt = c.getInt("Count");
            if (!item.isEmpty() && cnt > 0) {
                out.add(new WageringItemEntry(item, Math.min(cnt, WageringLoanLedger.MAX_SAFE_COUNT)));
            }
        }
        return WageringItemEntry.mergeByItemId(out);
    }

    private static NbtList writeStackListNbt(List<ItemStack> stacks) {
        NbtList list = new NbtList();
        for (int i = 0; i < stacks.size(); i++) {
            ItemStack st = stacks.get(i);
            if (st == null || st.isEmpty()) {
                continue;
            }
            NbtCompound entry = new NbtCompound();
            NbtCompound itemNbt = new NbtCompound();
            st.copyWithCount(1).writeNbt(itemNbt);
            entry.put("Item", itemNbt);
            entry.putInt("Count", st.getCount());
            list.add(entry);
        }
        return list;
    }

    private static void readStackListNbt(NbtList list, List<ItemStack> target) {
        target.clear();
        if (list == null) {
            return;
        }
        for (int i = 0; i < list.size(); i++) {
            NbtCompound entry = list.getCompound(i);
            ItemStack base = ItemStack.fromNbt(entry.getCompound("Item"));
            if (!base.isEmpty()) {
                int cnt = Math.max(1, entry.getInt("Count"));
                addNormalizedCount(target, base, cnt);
            }
        }
    }
}
