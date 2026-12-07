package io.github.hiroaaaa.ballsports.mahjong.world;

import io.github.hiroaaaa.ballsports.core.registry.ModBlocks;
import io.github.hiroaaaa.ballsports.core.registry.ModEntities;
import io.github.hiroaaaa.ballsports.mahjong.core.ai.AIDifficulty;
import io.github.hiroaaaa.ballsports.mahjong.core.ai.HeuristicAI;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.GamePhase;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.GameResult;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.MahjongGame;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.MahjongRule;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.MahjongRuleSettings;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.rules.HongKongRule;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.rules.McrRule;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.rules.RiichiRule;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.rules.SichuanRule;
import io.github.hiroaaaa.ballsports.mahjong.core.model.ActionType;
import io.github.hiroaaaa.ballsports.mahjong.core.model.PlayerAction;
import io.github.hiroaaaa.ballsports.mahjong.core.model.PlayerHand;
import io.github.hiroaaaa.ballsports.mahjong.network.C2SMahjongActionPacket;
import io.github.hiroaaaa.ballsports.mahjong.network.MahjongClientView;
import io.github.hiroaaaa.ballsports.mahjong.network.MahjongNetwork;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.network.packet.Packet;
import net.minecraft.network.listener.ClientPlayPacketListener;
import net.minecraft.network.packet.s2c.play.BlockEntityUpdateS2CPacket;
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

    private static final int AI_MIN_THINK_TICKS = 10;
    private static final int AI_MAX_THINK_TICKS = 18;
    private static final int AI_SETUP_THINK_TICKS = 4;
    private static final int HUMAN_OFFLINE_FALLBACK_TICKS = 20 * 25;

    private static final Set<MahjongTableBlockEntity> SERVER_TABLES = ConcurrentHashMap.newKeySet();
    private boolean initializedFromNbt = false;

    private final HeuristicAI ai = new HeuristicAI();
    private final Random random = new Random();

    private String ruleId = "sichuan";
    private MahjongRuleSettings ruleSettings = MahjongRuleSettings.defaults();
    private int hkMinFan = ruleSettings.getHkMinFan();
    private AIDifficulty aiDifficulty = ruleSettings.getAiDifficulty();
    private MahjongGame game;

    private final UUID[] seatOccupants = new UUID[4];
    private final String[] seatNames = new String[4];
    private final boolean[] seatIsHuman = new boolean[4];
    private final int[] seatEntityIds = new int[]{-1, -1, -1, -1};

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

    public MahjongTableBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlocks.MAHJONG_TABLE_BLOCK_ENTITY, pos, state);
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
                    io.github.hiroaaaa.ballsports.core.match.BallSportsMatchConfig.getMahjongAiActionSpeedPercent()
                );
                if (this.game != null) {
                    this.game.setRuleSettings(ruleSettings);
                }
            }
        }
    }

    @Override
    public void markRemoved() {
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
        boolean updateSpeed = io.github.hiroaaaa.ballsports.core.match.BallSportsMatchConfig.RULE_MAHJONG_AI_SPEED_PERCENT.equals(changedRuleId);
        boolean updateMute = io.github.hiroaaaa.ballsports.core.match.BallSportsMatchConfig.RULE_MAHJONG_MUTE_MAID_VOICE.equals(changedRuleId);
        boolean updateHide = io.github.hiroaaaa.ballsports.core.match.BallSportsMatchConfig.RULE_MAHJONG_HIDE_SPECTATOR_HANDS.equals(changedRuleId);
        if (!updateSpeed && !updateMute && !updateHide) {
            return;
        }
        for (MahjongTableBlockEntity table : SERVER_TABLES) {
            if (table.isRemoved() || !(table.getWorld() instanceof ServerWorld)) {
                continue;
            }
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
        if ("riichi".equals(ruleId)) {
            return new RiichiRule();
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

    public boolean isSeatHuman(int seat) {
        return seat >= 0 && seat < 4 && seatIsHuman[seat];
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
            ensureMountedOnSeatEntity(entity, existing);
            return existing;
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
            ensureMountedOnSeatEntity(entity, existing);
            return existing;
        }
        int bestSeat = findClosestEmptySeat(hitPos != null ? hitPos : entity.getPos());
        if (bestSeat < 0) {
            return -1;
        }
        return bindEntityToSeat(entity, bestSeat);
    }

    private int bindEntityToSeat(LivingEntity entity, int seat) {
        seatOccupants[seat] = entity.getUuid();
        seatIsHuman[seat] = (entity instanceof PlayerEntity);
        seatNames[seat] = seatIsHuman[seat]
            ? entity.getName().getString()
            : MahjongMaidBridge.tryGetDisplayName(entity);
        ensureMountedOnSeatEntity(entity, seat);
        if (!seatIsHuman[seat]) {
            MahjongMaidBridge.notifySeated(entity, this.pos, seat);
            MahjongMaidBridge.trySetMaidVoiceMuted(entity, ruleSettings.isMuteMaidVoice());
        }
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

    private void ensureMountedOnSeatEntity(LivingEntity entity, int seat) {
        if (!(this.world instanceof ServerWorld) || ModEntities.MAHJONG_SEAT == null) {
            return;
        }
        if (entity.getVehicle() instanceof MahjongSeatEntity) {
            MahjongSeatEntity cur = (MahjongSeatEntity) entity.getVehicle();
            if (this.pos.equals(cur.getTablePos()) && cur.getSeatIndex() == seat) {
                seatEntityIds[seat] = cur.getId();
                return;
            }
        }
        Entity old = seatEntityIds[seat] >= 0 ? this.world.getEntityById(seatEntityIds[seat]) : null;
        if (old instanceof MahjongSeatEntity) {
            old.discard();
        }
        MahjongSeatEntity seatEntity = MahjongSeatEntity.create(ModEntities.MAHJONG_SEAT, this.world, this.pos, seat);
        this.world.spawnEntity(seatEntity);
        seatEntityIds[seat] = seatEntity.getId();
        entity.startRiding(seatEntity, true);
    }

    void onSeatEntityEmpty(int seat, int entityId) {
        if (seat < 0 || seat >= 4) {
            return;
        }
        if (seatEntityIds[seat] == entityId) {
            seatEntityIds[seat] = -1;
        }
    }

    void onOccupantDismounted(int seat, UUID uuid) {
        if (seat < 0 || seat >= 4) {
            return;
        }
        if (uuid != null && uuid.equals(seatOccupants[seat])) {
            if (!seatIsHuman[seat] && this.world instanceof ServerWorld) {
                Entity ent = ((ServerWorld) this.world).getEntity(uuid);
                MahjongMaidBridge.notifyDismounted(ent);
            }
            seatOccupants[seat] = null;
            seatNames[seat] = null;
            seatIsHuman[seat] = false;
            seatEntityIds[seat] = -1;
            hoveredHandIndices[seat] = -1;
            markDirtyAndSync(false, null);
        }
    }

    public void leaveSeat(LivingEntity entity) {
        if (entity == null) {
            return;
        }
        int s = findSeatOf(entity.getUuid());
        if (s >= 0) {
            boolean wasHuman = seatIsHuman[s];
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
            markDirtyAndSync(false, null);
        }
    }

    public void dismountAllSeats() {
        dismountAllSeats(false);
    }

    public void dismountAllSeats(boolean safeStayInPlace) {
        if (this.world == null || this.world.isClient) {
            return;
        }
        ServerWorld sw = this.world instanceof ServerWorld ? (ServerWorld) this.world : null;
        for (int s = 0; s < 4; s++) {
            boolean wasHuman = seatIsHuman[s];
            UUID occupantUuid = seatOccupants[s];
            Entity seatEnt = seatEntityIds[s] >= 0 ? this.world.getEntityById(seatEntityIds[s]) : null;
            Entity rider = seatEnt != null ? seatEnt.getFirstPassenger() : null;
            if (rider == null && occupantUuid != null && sw != null) {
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
        }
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
                if (!this.world.getBlockState(c.down()).getCollisionShape(this.world, c.down()).isEmpty()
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
        if (this.world == null || this.world.isClient) {
            return;
        }
        switch (packet.getOperation()) {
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
                setRuleConfig(packet);
                break;
            case C2SMahjongActionPacket.OP_START_GAME:
                if (game.getPhase() == GamePhase.INIT || game.isRoundOver()) {
                    triggerDiceStart(findSeatOf(player.getUuid()));
                }
                break;
            case C2SMahjongActionPacket.OP_RESTART_GAME:
                if (game.isRoundOver()) {
                    triggerNextRoundWithAnim(findSeatOf(player.getUuid()));
                }
                break;
            case C2SMahjongActionPacket.OP_GAME_ACTION:
                handleGameAction(player, packet);
                break;
            case C2SMahjongActionPacket.OP_HOVER_TILE:
                handleHoverTile(player, packet.getHoverSlot());
                break;
            case C2SMahjongActionPacket.OP_INVITE_MAIDS:
                inviteNearbyMaids(player);
                break;
            case C2SMahjongActionPacket.OP_DISMISS_MAIDS:
                dismissSeatedMaids(player);
                break;
            case C2SMahjongActionPacket.OP_DECLARE_TENPAI:
                handleDeclareTenpai(player, packet.getDeclaredTenpaiTile());
                break;
            case C2SMahjongActionPacket.OP_FORCE_END_ROUND:
                forceEndRound(player);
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
        List<LivingEntity> candidates = sw.getEntitiesByClass(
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
                break;
            }
        }
        if (invited > 0) {
            requester.sendMessage(Text.translatable("message.ballsports.mahjong.maids_invited", invited).formatted(Formatting.GREEN), true);
        } else if (candidates.isEmpty()) {
            requester.sendMessage(Text.translatable("message.ballsports.mahjong.no_nearby_maids").formatted(Formatting.YELLOW), true);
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
        boolean idleOrBetween = (game.getPhase() == GamePhase.INIT || game.isRoundOver());
        AIDifficulty nextDiff = this.aiDifficulty;
        try {
            if (packet.getAiDifficulty() != null && !packet.getAiDifficulty().isEmpty()) {
                nextDiff = AIDifficulty.valueOf(packet.getAiDifficulty());
            }
        } catch (IllegalArgumentException ignored) {
        }
        MahjongRuleSettings nextSettings = new MahjongRuleSettings(
            MahjongRuleSettings.DealerRule.fromOrdinal(packet.getDealerRuleOrdinal()),
            packet.isAllowTenpaiChange(),
            idleOrBetween ? packet.getHkMinFan() : ruleSettings.getHkMinFan(),
            idleOrBetween ? packet.isSichuanExchangeTiles() : ruleSettings.isSichuanExchangeTiles(),
            nextDiff,
            packet.isMuteMaidVoice(),
            packet.isHideHandsFromSpectators(),
            packet.getAiActionSpeedPercent()
        );
        this.ruleSettings = nextSettings;
        this.aiDifficulty = nextSettings.getAiDifficulty();
        this.hkMinFan = nextSettings.getHkMinFan();
        if (idleOrBetween) {
            String nextRuleId = packet.getRuleId();
            if ("sichuan".equals(nextRuleId) || "riichi".equals(nextRuleId)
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
            boolean allowed = findSeatOf(requester.getUuid()) >= 0
                || requester.squaredDistanceTo(this.pos.getX() + 0.5D, this.pos.getY() + 0.5D, this.pos.getZ() + 0.5D) <= 144.0D
                || requester.hasPermissionLevel(2);
            if (!allowed) {
                return;
            }
        }
        if (game.getPhase() == GamePhase.INIT) {
            if (requester != null) {
                MahjongNetwork.sendSyncToPlayer(this, requester, false);
            }
            return;
        }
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
        int seat = findSeatOf(player.getUuid());
        if (seat < 0) {
            player.sendMessage(Text.translatable("message.ballsports.mahjong.not_seated").formatted(Formatting.RED), true);
            return;
        }
        boolean wasRiichi = game.isRiichi(seat);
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
        markDirtyAndSync(false, null);
    }

    public void triggerDiceStart(int triggerSeat) {
        if (animState.isAnimatingStart()) {
            return;
        }
        this.animTriggerSeat = triggerSeat;
        startNewRound();
    }

    public void triggerNextRoundWithAnim(int triggerSeat) {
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

    public void startNewRound() {
        boolean hadPrev = (game.getPhase() != GamePhase.INIT);
        this.dice1 = 1 + random.nextInt(6);
        this.dice2 = 1 + random.nextInt(6);
        dealerSeat = ruleSettings.resolveNextDealerSeat(true, 0, this.dice1 + this.dice2, null);
        prevalentWind = 27;
        honba = 0;
        rebuildGame();
        game.startRound(random, dealerSeat, prevalentWind, honba);
        idleWaitTicks = 0;
        aiThinkCooldown = setupThinkDelay();
        beginOpeningMechanicalSequence(hadPrev, false);
        markDirtyAndSync(false, null);
    }

    public void startNextRound() {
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
        game.startRound(random, dealerSeat, prevalentWind, honba);
        idleWaitTicks = 0;
        aiThinkCooldown = setupThinkDelay();
        beginOpeningMechanicalSequence(true, false);
        markDirtyAndSync(false, null);
    }

    private MahjongGame.ActionResult applyActionTracked(PlayerAction act) {
        int s = act.getSeat();
        boolean wasRiichi = s >= 0 && s < 4 && game.isRiichi(s);
        MahjongGame.ActionResult res = game.applyAction(act);
        if (res.isAccepted()) {
            if (s >= 0 && s < 4) {
                hoveredHandIndices[s] = -1;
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
            updateTenpaiAndWaitTracking(s, wasRiichi);
            triggerMaidActionReactions(s, act.getType());
            actionEventSeq++;
            lastEventTypeOrdinal = act.getType().ordinal();
            playActionSound(act.getType());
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
        if ((game.getPhase() == GamePhase.AGARI || game.isRoundOver()) && game.getResult() != null) {
            for (GameResult.WinRecord wr : game.getResult().getWinRecords()) {
                Entity winnerEnt = findSeatedNonHumanEntity(wr.getWinnerSeat());
                if (winnerEnt != null) {
                    MahjongMaidBridge.notifyReaction(winnerEnt, MahjongMaidBridge.MahjongMaidEvent.HU, "");
                }
                if (!wr.isTsumo() && wr.getLoserSeat() >= 0 && wr.getLoserSeat() < 4) {
                    Entity loserEnt = findSeatedNonHumanEntity(wr.getLoserSeat());
                    if (loserEnt != null) {
                        MahjongMaidBridge.notifyReaction(loserEnt, MahjongMaidBridge.MahjongMaidEvent.DEAL_IN, "");
                    }
                }
            }
        }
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
        boolean isRiichiRule = "riichi".equals(game.getRule().getRuleId());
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
                    Entity maid = findSeatedNonHumanEntity(s);
                    if (maid != null) {
                        MahjongMaidBridge.notifyReaction(maid, MahjongMaidBridge.MahjongMaidEvent.TENPAI, "");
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

    private void handleGameAction(ServerPlayerEntity player, C2SMahjongActionPacket packet) {
        if (animState.isAnimatingStart()) {
            MahjongNetwork.sendSyncToPlayer(this, player, false);
            return;
        }
        int seat = findSeatOf(player.getUuid());
        if (seat < 0) {
            player.sendMessage(Text.translatable("message.ballsports.mahjong.not_seated").formatted(Formatting.RED), true);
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
        be.tickServer((ServerWorld) world);
    }

    private void tickServer(ServerWorld serverWorld) {
        // 清理离线真人或被传送/离座/死亡的女仆占用；世界重载或区块重加载后自动自愈重绑定女仆坐姿与动作桥接
        boolean seatChanged = false;
        seatReconcileTicker++;
        if (postLoadMaidGraceTicks > 0 || seatReconcileTicker >= 20) {
            seatReconcileTicker = 0;
            Box tableSeatBox = new Box(this.pos).expand(2.5D, 1.5D, 2.5D);
            List<MahjongSeatEntity> nearbySeats = serverWorld.getEntitiesByClass(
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
                if (sp == null || sp.isRemoved()) {
                    seatOccupants[s] = null;
                    seatNames[s] = null;
                    seatIsHuman[s] = false;
                    seatEntityIds[s] = -1;
                    seatChanged = true;
                }
            } else {
                Entity maid = serverWorld.getEntity(seatOccupants[s]);
                if (maid instanceof LivingEntity && maid.isAlive()) {
                    if (!(maid.getVehicle() instanceof MahjongSeatEntity)) {
                        ensureMountedOnSeatEntity((LivingEntity) maid, s);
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
            markDirtyAndSync(false, null);
        }

        // 所有阶段（含 INIT 未开局、进行中、结算摊牌）统一向 48 格内新近靠近或刚加载区块的玩家补发完整视图（未入座亦可实时观看）
        catchupCheckTicks++;
        if (catchupCheckTicks >= 10) {
            catchupCheckTicks = 0;
            double maxSq = MahjongNetwork.SYNC_RANGE * MahjongNetwork.SYNC_RANGE;
            double pruneSq = 56.0D * 56.0D;
            double cx = this.pos.getX() + 0.5D;
            double cz = this.pos.getZ() + 0.5D;
            for (ServerPlayerEntity sp : serverWorld.getPlayers()) {
                double dx = sp.getX() - cx;
                double dz = sp.getZ() - cz;
                double dSq = dx * dx + dz * dz;
                if (dSq <= maxSq) {
                    Integer ver = syncedPlayerVersions.get(sp.getUuid());
                    if (ver == null || ver.intValue() != syncStateVersion) {
                        MahjongNetwork.sendSyncToPlayer(this, sp, false);
                    }
                } else if (dSq > pruneSq) {
                    syncedPlayerVersions.remove(sp.getUuid());
                }
            }
            if (syncedPlayerVersions.size() > 64) {
                Iterator<Map.Entry<UUID, Integer>> it = syncedPlayerVersions.entrySet().iterator();
                while (it.hasNext()) {
                    Map.Entry<UUID, Integer> e = it.next();
                    if (serverWorld.getServer().getPlayerManager().getPlayer(e.getKey()) == null) {
                        it.remove();
                    }
                }
            }
        }

        GamePhase phase = game.getPhase();
        if (phase == GamePhase.INIT) {
            animState = TableAnimState.IDLE;
            return;
        }

        if (animState.isAnimatingStart()) {
            tickOpeningAnimation();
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
                        if (game.isWaitingForAction(s)) {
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
            idleWaitTicks++;
            if (idleWaitTicks >= HUMAN_OFFLINE_FALLBACK_TICKS) {
                PlayerAction act = ai.decideAction(game, activeSeat, aiDifficulty);
                if (applyActionTracked(act).isAccepted()) {
                    idleWaitTicks = 0;
                    aiThinkCooldown = randomThinkDelay();
                    markDirtyAndSync(false, null);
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
        return seatOccupants[seat] != null && seatIsHuman[seat];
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

    @Override
    public NbtCompound toInitialChunkDataNbt() {
        return createNbt();
    }

    /** Forge 1.20.1 IForgeBlockEntity#getRenderBoundingBox：覆盖 3x3 桌体与四向座椅，防止边缘转头视锥剔除。 */
    public Box getRenderBoundingBox() {
        BlockPos pos = this.getPos();
        return new Box(
            pos.getX() - 2.6D,
            pos.getY() - 0.1D,
            pos.getZ() - 2.6D,
            pos.getX() + 3.6D,
            pos.getY() + 2.6D,
            pos.getZ() + 3.6D
        );
    }

    @Override
    public Packet<ClientPlayPacketListener> toUpdatePacket() {
        return BlockEntityUpdateS2CPacket.create(this);
    }

    @Override
    protected void writeNbt(NbtCompound nbt) {
        super.writeNbt(nbt);
        nbt.putString("RuleId", ruleId);
        nbt.putInt("HkMinFan", hkMinFan);
        nbt.putString("AiDiff", aiDifficulty.name());
        nbt.putInt("DealerRule", ruleSettings.getDealerRule().ordinal());
        nbt.putBoolean("AllowTenpaiChange", ruleSettings.isAllowTenpaiChange());
        nbt.putBoolean("ScExchange", ruleSettings.isSichuanExchangeTiles());
        nbt.putBoolean("MuteMaidVoice", ruleSettings.isMuteMaidVoice());
        nbt.putBoolean("HideSpectatorHands", ruleSettings.isHideHandsFromSpectators());
        nbt.putInt("AiSpeedPct", ruleSettings.getAiActionSpeedPercent());
        nbt.putInt("Dealer", dealerSeat);
        nbt.putInt("PrevWind", prevalentWind);
        nbt.putInt("Honba", honba);
        for (int s = 0; s < 4; s++) {
            if (seatOccupants[s] != null) {
                nbt.putUuid("SeatOcc" + s, seatOccupants[s]);
                nbt.putBoolean("SeatHum" + s, seatIsHuman[s]);
                if (seatNames[s] != null) {
                    nbt.putString("SeatName" + s, seatNames[s]);
                }
            }
        }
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
        if (nbt.contains("RuleId")) {
            ruleId = nbt.getString("RuleId");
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
        ruleSettings = new MahjongRuleSettings(loadedDealerRule, loadedTenpaiChg, loadedHk, loadedScEx,
            loadedDiff, loadedMuteMaid, loadedHideSpectators, loadedAiSpeed);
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
        for (int s = 0; s < 4; s++) {
            if (nbt.containsUuid("SeatOcc" + s)) {
                seatOccupants[s] = nbt.getUuid("SeatOcc" + s);
                seatIsHuman[s] = nbt.getBoolean("SeatHum" + s);
                seatNames[s] = nbt.contains("SeatName" + s) ? nbt.getString("SeatName" + s) : null;
            }
        }
        postLoadMaidGraceTicks = 40;
        syncStateVersion++;
        rebuildGame();
    }
}
