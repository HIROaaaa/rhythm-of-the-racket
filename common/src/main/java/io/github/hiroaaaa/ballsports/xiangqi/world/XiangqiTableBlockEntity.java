package io.github.hiroaaaa.ballsports.xiangqi.world;

import io.github.hiroaaaa.ballsports.core.util.BlockEntityRenderBounds;
import io.github.hiroaaaa.ballsports.core.util.LoadedArea;
import io.github.hiroaaaa.ballsports.core.util.SeatSpace;
import io.github.hiroaaaa.ballsports.BallSportsMod;
import io.github.hiroaaaa.ballsports.compat.maid.MaidPingPongDifficulty;
import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;
import io.github.hiroaaaa.ballsports.core.registry.ModBlocks;
import io.github.hiroaaaa.ballsports.core.util.TableSeatPicker;
import io.github.hiroaaaa.ballsports.xiangqi.ai.XiangqiAi;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiBoard;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiMoveEvent;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiPiece;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiPieceType;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiRules;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiSelectionHelper;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiSide;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiVfx;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiVoice;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiVoiceRouter;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiVoiceSubtitle;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.block.BlockState;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.entity.Entity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.network.listener.ClientPlayPacketListener;
import net.minecraft.network.packet.Packet;
import net.minecraft.network.packet.s2c.play.BlockEntityUpdateS2CPacket;
import net.minecraft.registry.Registries;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.state.property.Properties;
import net.minecraft.text.Text;
import net.minecraft.util.Hand;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

/**
 * Authoritative 2-seat Xiangqi table BlockEntity managing seats, host transfer,
 * anti-duplication item escrow, 5-tier AI moves, physical sounds, VFX, and TLM maid voices/subtitles.
 */
public class XiangqiTableBlockEntity extends BlockEntity {
    private final io.github.hiroaaaa.ballsports.core.util.PausedTables.Slot parked =
            new io.github.hiroaaaa.ballsports.core.util.PausedTables.Slot();
    public final io.github.hiroaaaa.ballsports.core.util.TablePause pause =
            new io.github.hiroaaaa.ballsports.core.util.TablePause();


    public static final Identifier ACTION = BallSportsMod.id("xiangqi_action");
    public static final Identifier SYNC = BallSportsMod.id("xiangqi_sync");
    public static final Identifier VOICE = BallSportsMod.id("xiangqi_voice");
    public static final Identifier VFX = BallSportsMod.id("xiangqi_vfx");
    public static final Identifier ROSTER = BallSportsMod.id("xiangqi_roster");
    public static final Identifier SEAT_VIEW = BallSportsMod.id("xiangqi_seat_view");

    public static final int ACT_JOIN = 0;
    public static final int ACT_LEAVE = 1;
    public static final int ACT_READY = 2;
    public static final int ACT_START = 3;
    public static final int ACT_MOVE = 4;
    public static final int ACT_UNDO = 5;
    public static final int ACT_DRAW = 6;
    public static final int ACT_RESIGN = 7;
    public static final int ACT_SWAP_SEATS = 8;
    public static final int ACT_REMOVE_SEAT = 9;
    public static final int ACT_SET_STAKE_BASE = 10; // 10..18 -> hotbar 0..8
    public static final int ACT_STOP = 19;
    public static final int ACT_CYCLE_DIFFICULTY = 20;
    public static final int ACT_CYCLE_SPEED = 21;
    public static final int ACT_TOGGLE_UNDO = 22;
    public static final int ACT_TOGGLE_NATURAL_LIMIT = 23;
    public static final int ACT_CYCLE_NATURAL_MOVES = 24;
    public static final int ACT_TOGGLE_PERPETUAL_CHECK = 25;
    public static final int ACT_CYCLE_TURN_TIME = 26;
    public static final int ACT_TOGGLE_SWAP_SIDES = 27;
    public static final int ACT_TOGGLE_WAGERING = 28;
    public static final int ACT_CYCLE_MULTIPLIER = 29;
    public static final int ACT_TOGGLE_SOUNDS = 30;
    public static final int ACT_TOGGLE_VOICES = 31;
    public static final int ACT_SCAN_MAIDS = 40;
    public static final int ACT_BIND_MAID = 41;
    public static final int ACT_UNBIND_MAID = 42;
    public static final int ACT_SET_DIFFICULTY = 43;
    public static final int ACT_SET_SPEED = 44;
    public static final int ACT_SELECT = 32;

    public static final int MOVE_ANIM_TICKS = 7;
    public static final int SELECT_LIFT_TICKS = 4;
    public static final int GESTURE_TICKS = 9;
    public static final int MAID_LIFT_PREVIEW_TICKS = 8;

    /** Stage-2 UI hooks populated on client initialization. */
    public static Consumer<XiangqiTableBlockEntity> openGame;
    public static Consumer<XiangqiTableBlockEntity> openSettings;
    /** Stage-2 move event listener hook. */
    public static EventListener eventListener;

    public interface EventListener {
        void onMoveEvent(XiangqiTableBlockEntity table, XiangqiMoveEvent event);
    }

    public static final class MaidRosterEntry {
        public final UUID uuid;
        public final String name;
        public final int tier;

        public MaidRosterEntry(UUID uuid, String name, int tier) {
            this.uuid = uuid;
            this.name = name;
            this.tier = tier;
        }
    }

    /** Optional maid bridge (TLM 1.5.4 integration, zero hard dependency). */
    public interface MaidBridge {
        void onMaidRelease(ServerWorld world, UUID maidId);

        default void onMaidThink(ServerWorld world, UUID maidId, BlockPos tablePos) {
        }

        default void onMaidLiftPiece(ServerWorld world, UUID maidId, BlockPos tablePos, int col, int row) {
        }

        default void onMaidMoveArm(ServerWorld world, UUID maidId, BlockPos tablePos) {
        }

        default void onMaidMoveArm(ServerWorld world, UUID maidId, BlockPos tablePos, int col, int row) {
            onMaidMoveArm(world, maidId, tablePos);
        }

        default List<MaidRosterEntry> scanNearbyMaids(ServerWorld world, BlockPos tablePos, ServerPlayerEntity requester) {
            return Collections.emptyList();
        }

        default boolean canBindMaid(ServerWorld world, UUID maidId, ServerPlayerEntity requester) {
            return false;
        }

        default String bindMaidNoticeKey() {
            return "xiangqi.ballsports.maid_unavailable";
        }

        default boolean isMaidEntity(Entity entity) {
            return false;
        }

        default double getMaidSeatYOffset(Entity entity) {
            return 0.0D;
        }

        default void prepareMaidForSeat(ServerWorld world, UUID maidId) {
        }

        default boolean hasNearbyWrongTaskMaid(ServerWorld world, BlockPos tablePos, ServerPlayerEntity requester) {
            return false;
        }
    }

    public static MaidBridge maidBridge;

    private static final SecureRandom RANDOM = new SecureRandom();

    public final XiangqiRules rules = new XiangqiRules();
    private final XiangqiBoard board = new XiangqiBoard();
    private final XiangqiSeats seatState = new XiangqiSeats();
    private final XiangqiVault vault = new XiangqiVault();
    private final XiangqiVoice.Tracker voiceTracker = new XiangqiVoice.Tracker();
    private final XiangqiVoiceSubtitle voiceSubtitle = new XiangqiVoiceSubtitle();

    private final UUID[] owners = new UUID[2];
    private final String[] ownerNames = {"", ""};
    private final UUID[] maids = new UUID[2];
    private final String[] maidNames = {"", ""};
    /** Bitmask of seats currently managed by entity-free virtual AI during an active match. */
    private int virtualAiMask;

    private ItemStack stake = new ItemStack(Items.EMERALD);
    private boolean playing;
    private boolean vaultLockedClient;
    private boolean recover;
    private boolean firstTick = true;
    private boolean partFacingsSynced = false;
    private int readyMask;
    private int absentMask;
    private int undoRequesterSeat = -1;
    private int revision;
    private int voiceSeq;
    private long turnDeadlineTick;
    private long aiThinkAtTick;
    private int drawOfferMask;
    private int undoOfferMask;

    // Move animation, server-synced selection lift & player/maid arm gesture tracking
    private int moveSeq;
    private int lastMovedPiece = XiangqiPiece.EMPTY;
    private int lastCapturedPiece = XiangqiPiece.EMPTY;
    private boolean lastWasCannon;
    private int clientAnimMoveSeq;
    private long clientAnimStartTick = -100L;

    private int selectedSeat = -1;
    private int selectedCol = -1;
    private int selectedRow = -1;
    private int selectionSeq;
    private long lastSelectServerTick = -100L;
    private int clientSelSeq;
    private long clientSelStartTick = -100L;

    private int gestureSeat = -1;
    private int gestureCol = -1;
    private int gestureRow = -1;
    private boolean gesturePlacing;
    private int gestureSeq;
    private int clientGestureSeq;
    private long clientGestureStartTick = -100L;

    private XiangqiAi.SearchResult pendingMaidMove;
    private long maidPlaceAtTick;

    public XiangqiTableBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlocks.XIANGQI_TABLE_BLOCK_ENTITY, pos, state);
    }

    public static void register() {
        BallSportsServices.PLATFORM.registerC2S(ACTION, (server, player, buf) -> {
            BlockPos pos = buf.readBlockPos();
            int version = buf.readInt();
            int action = buf.readUnsignedByte();
            int a = buf.isReadable() ? buf.readInt() : 0;
            int b = buf.isReadable() ? buf.readInt() : 0;
            int c = buf.isReadable() ? buf.readInt() : 0;
            int d = buf.isReadable() ? buf.readInt() : 0;
            UUID targetId = buf.isReadable() ? buf.readUuid() : null;
            server.execute(() -> {
                World w = player.getWorld();
                if (!player.isAlive() || player.isSpectator() || !w.isChunkLoaded(pos)
                        || player.squaredDistanceTo(pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D) > 64.0D) {
                    return;
                }
                BlockEntity be = w.getBlockEntity(pos);
                if (be instanceof XiangqiTableBlockEntity) {
                    ((XiangqiTableBlockEntity) be).handleAction(player, version, action, a, b, c, d, targetId);
                }
            });
        });
    }

    public XiangqiBoard board() {
        return board;
    }

    public boolean playing() {
        return playing;
    }

    public boolean locked() {
        return world != null && world.isClient ? vaultLockedClient : vault.locked();
    }

    public int revision() {
        return revision;
    }

    public UUID occupant(int seat) {
        if (seat < 0 || seat >= 2) return null;
        return maids[seat] != null ? maids[seat] : owners[seat];
    }

    public UUID owner(int seat) {
        return seat >= 0 && seat < 2 ? owners[seat] : null;
    }

    public UUID maidId(int seat) {
        return seat >= 0 && seat < 2 ? maids[seat] : null;
    }

    public boolean isMaidSeat(int seat) {
        return seat >= 0 && seat < 2 && maids[seat] != null;
    }

    public boolean isVirtualAiSeat(int seat) {
        return seat >= 0 && seat < 2 && (virtualAiMask & (1 << seat)) != 0 && owners[seat] == null && maids[seat] == null;
    }

    public boolean isAiSeat(int seat) {
        return isMaidSeat(seat) || isVirtualAiSeat(seat);
    }

    public int virtualAiMask() {
        return virtualAiMask;
    }

    public boolean allMaids() {
        return canStartAllMaids();
    }

    public int seatedHumanCount() {
        return XiangqiSeats.countSeatedHumans(owners);
    }

    public boolean canStartAllMaids() {
        return XiangqiSeats.canStartAllMaids(owners, maids);
    }

    public boolean canManageAsSpectator(UUID id) {
        return id != null && seatOf(id) < 0 && seatState.canSpectatorControl(id, -1, owners);
    }

    public boolean hasAnyMaid() {
        return maids[0] != null || maids[1] != null;
    }

    public String seatDisplayName(int seat) {
        if (seat < 0 || seat >= 2) return "";
        if (maids[seat] != null) {
            return maidNames[seat] != null && !maidNames[seat].isEmpty() ? maidNames[seat] : "Maid";
        }
        if (owners[seat] != null) {
            return ownerNames[seat] != null && !ownerNames[seat].isEmpty() ? ownerNames[seat] : "Player";
        }
        if (isVirtualAiSeat(seat)) {
            return "AI-" + (seat == 0 ? "R" : "B");
        }
        return "";
    }

    public String maidName(int seat) {
        return seat >= 0 && seat < 2 && maidNames[seat] != null ? maidNames[seat] : "";
    }

    public int seatOf(UUID id) {
        if (id == null) return -1;
        for (int i = 0; i < 2; i++) {
            if (id.equals(owners[i]) || id.equals(maids[i])) {
                return i;
            }
        }
        return -1;
    }

    public boolean isHost(UUID id) {
        return seatState.isHost(id);
    }

    public UUID host() {
        return seatState.host();
    }

    public boolean isReady(int seat) {
        return seat >= 0 && seat < 2 && (readyMask & (1 << seat)) != 0;
    }

    public ItemStack stakeItem() {
        return stake;
    }

    public long turnDeadlineTick() {
        return turnDeadlineTick;
    }

    public int turnRemainingSeconds(long nowTick) {
        if (!playing || turnDeadlineTick <= 0L) {
            return -1;
        }
        long rem = Math.max(0L, turnDeadlineTick - pause.time(nowTick));
        return (int) ((rem + 19L) / 20L);
    }

    public int drawOfferMask() {
        return drawOfferMask;
    }

    public int undoOfferMask() {
        return undoOfferMask;
    }

    public int lastMovedPiece() {
        return lastMovedPiece;
    }

    public int lastCapturedPiece() {
        return lastCapturedPiece;
    }

    public boolean lastWasCannon() {
        return lastWasCannon;
    }

    /** Returns 0.0 -> 1.0 interpolation progress of the most recent move animation on the client. */
    public float moveAnimProgress(long worldTime, float tickDelta) {
        if (moveSeq <= 0 || clientAnimStartTick < 0L || board.lastToCol() < 0) {
            return 1.0F;
        }
        float elapsed = (worldTime - clientAnimStartTick) + tickDelta;
        if (elapsed <= 0.0F) {
            return 0.0F;
        }
        if (elapsed >= MOVE_ANIM_TICKS) {
            return 1.0F;
        }
        return elapsed / (float) MOVE_ANIM_TICKS;
    }

    public int selectedSeat() {
        return selectedSeat;
    }

    public int selectedCol() {
        return selectedCol;
    }

    public int selectedRow() {
        return selectedRow;
    }

    public float selectLiftProgress(long worldTime, float tickDelta) {
        if (selectedSeat < 0 || selectedCol < 0 || selectedRow < 0) {
            return 0.0F;
        }
        if (clientSelStartTick < 0L) {
            return 1.0F;
        }
        float elapsed = (worldTime - clientSelStartTick) + tickDelta;
        if (elapsed <= 0.0F) {
            return 0.0F;
        }
        return Math.min(1.0F, elapsed / (float) SELECT_LIFT_TICKS);
    }

    public int gestureSeat() {
        return gestureSeat;
    }

    public int gestureCol() {
        return gestureCol;
    }

    public int gestureRow() {
        return gestureRow;
    }

    public boolean gesturePlacing() {
        return gesturePlacing;
    }

    public float gestureProgress(long worldTime, float tickDelta) {
        if (gestureSeat < 0 || clientGestureStartTick < 0L) {
            return 1.0F;
        }
        float elapsed = (worldTime - clientGestureStartTick) + tickDelta;
        if (elapsed <= 0.0F) {
            return 0.0F;
        }
        return elapsed >= GESTURE_TICKS ? 1.0F : elapsed / (float) GESTURE_TICKS;
    }

    public static void sendSeatView(ServerPlayerEntity player, BlockPos pos, int seatIndex, float yaw, float pitch) {
        if (player == null || pos == null) {
            return;
        }
        BallSportsServices.PLATFORM.sendToPlayer(player, SEAT_VIEW, buf -> {
            buf.writeBlockPos(pos);
            buf.writeByte(seatIndex & 1);
            buf.writeFloat(yaw);
            buf.writeFloat(pitch);
        });
    }

    private void clearSelectionAndPending() {
        selectedSeat = -1;
        selectedCol = -1;
        selectedRow = -1;
        lastSelectServerTick = -100L;
        pendingMaidMove = null;
        maidPlaceAtTick = 0L;
    }

    private void selectPiece(int seat, int col, int row) {
        selectedSeat = seat;
        selectedCol = col;
        selectedRow = row;
        selectionSeq++;
        lastSelectServerTick = world != null ? world.getTime() : 0L;
        gestureSeat = seat;
        gestureCol = col;
        gestureRow = row;
        gesturePlacing = false;
        gestureSeq++;
    }

    private void recordPlaceGesture(int seat, int col, int row) {
        gestureSeat = seat;
        gestureCol = col;
        gestureRow = row;
        gesturePlacing = true;
        gestureSeq++;
    }

    public XiangqiVoiceSubtitle voiceSubtitle() {
        return voiceSubtitle;
    }

    public void receiveVoiceSubtitle(int seq, int seat, String speaker, XiangqiVoice voice, long nowTick) {
        if (!rules.isVoices() || voice == null) {
            return;
        }
        voiceSubtitle.push(seq, seat, speaker, voice, nowTick);
    }

    public int capturedPieceCount(XiangqiSide loserSide) {
        if (loserSide == null) return 0;
        int alive = 0;
        for (int r = 0; r < XiangqiBoard.ROWS; r++) {
            for (int c = 0; c < XiangqiBoard.COLS; c++) {
                if (XiangqiPiece.isSide(board.pieceAt(c, r), loserSide)) {
                    alive++;
                }
            }
        }
        return Math.max(0, 16 - alive);
    }

    private Direction facing() {
        return getCachedState().contains(Properties.HORIZONTAL_FACING)
                ? getCachedState().get(Properties.HORIZONTAL_FACING)
                : Direction.SOUTH;
    }

    public Vec3d chairPos(int seat) {
        return XiangqiSeatEntity.seatWorldPos(pos, facing(), seat);
    }

    private XiangqiBindings bindings() {
        return XiangqiBindings.get((ServerWorld) world);
    }

    private ServerPlayerEntity online(int seat) {
        if (owners[seat] == null || world == null || world.getServer() == null) {
            return null;
        }
        ServerPlayerEntity p = world.getServer().getPlayerManager().getPlayer(owners[seat]);
        return p != null && p.isAlive() && !p.isSpectator() && p.getWorld() == world
                && p.squaredDistanceTo(pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D) <= 36.0D
                ? p : null;
    }

    private boolean mounted(Entity rider) {
        return rider != null && rider.getVehicle() instanceof XiangqiSeatEntity
                && ((XiangqiSeatEntity) rider.getVehicle()).getTablePos().equals(pos);
    }

    private void releaseSeat(int seat) {
        UUID id = occupant(seat);
        if (id == null || !(world instanceof ServerWorld)) {
            return;
        }
        Entity rider = ((ServerWorld) world).getEntity(id);
        if (rider != null && mounted(rider)) {
            if (rider.getVehicle() instanceof XiangqiSeatEntity) {
                ((XiangqiSeatEntity) rider.getVehicle()).suppressDismountCallback();
            }
            rider.stopRiding();
        }
    }

    public boolean blocksMining(boolean creative) { return vault.blocksMining(creative); }

    public boolean hasCommittedStake(UUID player) {
        return vault.committed() && vault.contains(player);
    }

    public void broken() {
        pause.reset();
        if (world instanceof ServerWorld) {
            ServerWorld sw = (ServerWorld) world;
            for (int i = 0; i < 2; i++) {
                UUID maid = maids[i];
                releaseSeat(i);
                if (maid != null && maidBridge != null) {
                    maidBridge.onMaidRelease(sw, maid);
                }
            }
            bindings().clearTable(pos);
            deliver(vault.refund());
        }
        seatState.clear();
        owners[0] = owners[1] = null;
        ownerNames[0] = ownerNames[1] = "";
        maids[0] = maids[1] = null;
        maidNames[0] = maidNames[1] = "";
        playing = false;
        virtualAiMask = 0;
        readyMask = absentMask = drawOfferMask = undoOfferMask = 0;
        undoRequesterSeat = -1;
        turnDeadlineTick = 0L;
        aiThinkAtTick = 0L;
        clearSelectionAndPending();
        voiceSubtitle.clear();
    }

    void join(ServerPlayerEntity player, Vec3d hitPos) {
        join(player, hitPos, -1);
    }

    void join(ServerPlayerEntity player, Vec3d hitPos, int clickedSeat) {
        if (recover || player.isSpectator() || !player.isAlive() || !(world instanceof ServerWorld)) {
            return;
        }
        int existing = seatOf(player.getUuid());
        if (existing >= 0) {
            if (XiangqiSeatEntity.mount(this, existing, player)) {
                absentMask &= ~(1 << existing);
                ownerNames[existing] = player.getName().getString();
                updatePause(false);
                seatState.reconcile(owners, 0);
                sync();
            }
            return;
        }
        if (playing) {
            return;
        }
        boolean[] occupied = new boolean[]{occupant(0) != null, occupant(1) != null};
        Vec3d c0 = chairPos(0);
        Vec3d c1 = chairPos(1);
        double[] seatX = new double[]{c0.x, c1.x};
        double[] seatZ = new double[]{c0.z, c1.z};
        Vec3d refHit = hitPos != null ? hitPos : player.getPos();
        TableSeatPicker.Result pick = clickedSeat >= 0
                ? TableSeatPicker.pickExplicitSeat(clickedSeat, occupied)
                : TableSeatPicker.pickByHitPosition(
                        refHit.x, refHit.z,
                        pos.getX() + 0.5D, pos.getZ() + 0.5D,
                        player.getX(), player.getZ(),
                        seatX, seatZ, occupied, 0.28D);
        if (pick.status == TableSeatPicker.Status.SIT && pick.seatIndex >= 0
                && XiangqiSeatEntity.mount(this, pick.seatIndex, player)) {
            int chosen = pick.seatIndex;
            owners[chosen] = player.getUuid();
            ownerNames[chosen] = player.getName().getString();
            seatState.recordJoin(chosen, player.getUuid());
            seatState.reconcile(owners, 0);
            sync();
        } else if (pick.status == TableSeatPicker.Status.OCCUPIED) {
            player.sendMessage(Text.translatable("xiangqi.ballsports.seat_occupied"), true);
        } else {
            player.sendMessage(Text.translatable("xiangqi.ballsports.full"), true);
        }
    }

    private boolean updatePause(boolean tick) {
        if (!playing) return false;
        long now = world.getTime();
        int missing = io.github.hiroaaaa.ballsports.core.util.TablePause.missing(owners, 2, i -> true, i -> {
            ServerPlayerEntity p = online(i);
            return seated(p, i) && !p.isRemoved() && !p.isDisconnected();
        });
        long elapsed = pause.update(missing, now, ownerNames);
        if (elapsed >= 0) {
            if (turnDeadlineTick > 0) turnDeadlineTick += elapsed;
            if (aiThinkAtTick > 0) aiThinkAtTick += elapsed;
            if (maidPlaceAtTick > 0) maidPlaceAtTick += elapsed;
            if (lastSelectServerTick >= 0) lastSelectServerTick += elapsed;
            sync();
        }
        if (elapsed >= 0 || tick && pause.paused() && now % 40 == 0) {
            for (int i = 0; i < 2; i++)
                io.github.hiroaaaa.ballsports.core.util.TablePauseNotice.show(online(i), pause);
        }
        return pause.paused();
    }

    void onSeatEmpty(int seat) {
        if (seat < 0 || seat >= 2) return;
        if (owners[seat] != null) {
            onOccupantDismounted(seat, owners[seat]);
        }
    }

    void onOccupantDismounted(int seat, UUID id) {
        if (seat < 0 || seat >= 2 || id == null || !(world instanceof ServerWorld)) {
            return;
        }
        if (id.equals(owners[seat])) {
            if (playing) {
                updatePause(false);
            } else {
                owners[seat] = null;
                ownerNames[seat] = "";
                readyMask &= ~(1 << seat);
                int refunded = vault.refundOne(id);
                seatState.reconcile(owners, 0);
                if (refunded > 0) {
                    deliver(Collections.singletonMap(id, Integer.valueOf(refunded)));
                } else {
                    sync();
                }
            }
        }
    }

    public boolean bindMaid(int seat, UUID maidId, String name, UUID keeper) {
        if (playing || seat < 0 || seat >= 2 || maidId == null || owners[seat] != null
                || maids[seat] != null || !(world instanceof ServerWorld)) {
            return false;
        }
        Entity candidate = ((ServerWorld) world).getEntity(maidId);
        if (candidate == null || candidate.hasVehicle() || !seatClear(candidate, seat)) return false;
        if (!bindings().bind(pos, seat, maidId, keeper)) {
            return false;
        }
        maids[seat] = maidId;
        maidNames[seat] = name == null ? "" : name;
        readyMask &= ~(1 << seat);
        ServerWorld sw = (ServerWorld) world;
        Entity maidEnt = sw.getEntity(maidId);
        if (!XiangqiSeatEntity.mount(this, seat, maidEnt)) {
            unbindMaid(seat);
            return false;
        }
        sync();
        return true;
    }

    public boolean unbindMaid(int seat) {
        if (playing || seat < 0 || seat >= 2 || maids[seat] == null || !(world instanceof ServerWorld)) {
            return false;
        }
        UUID maidId = maids[seat];
        releaseSeat(seat);
        maids[seat] = null;
        maidNames[seat] = "";
        readyMask &= ~(1 << seat);
        bindings().remove(pos, maidId);
        if (maidBridge != null) {
            maidBridge.onMaidRelease((ServerWorld) world, maidId);
        }
        sync();
        return true;
    }

    private void handleAction(ServerPlayerEntity player, int version, int action, int a, int b, int c, int d, UUID targetId) {
        if (recover || !(world instanceof ServerWorld)) {
            return;
        }
        ServerWorld sw = (ServerWorld) world;
        if (action == ACT_JOIN) {
            join(player, player.getPos());
            return;
        }
        if (action == ACT_SCAN_MAIDS) {
            List<MaidRosterEntry> list = maidBridge != null
                    ? maidBridge.scanNearbyMaids(sw, pos, player)
                    : Collections.<MaidRosterEntry>emptyList();
            if (list.isEmpty() && maidBridge != null && maidBridge.hasNearbyWrongTaskMaid(sw, pos, player)) {
                player.sendMessage(Text.translatable("message.ballsports.maid.wrong_task_hint"), true);
            }
            BallSportsServices.PLATFORM.sendToPlayer(player, ROSTER, buf -> {
                buf.writeBlockPos(pos);
                int count = Math.min(list.size(), 64);
                buf.writeVarInt(count);
                for (int i = 0; i < count; i++) {
                    MaidRosterEntry e = list.get(i);
                    buf.writeUuid(e.uuid);
                    buf.writeString(e.name);
                    buf.writeByte(e.tier);
                }
            });
            return;
        }
        if (version != revision && action != ACT_LEAVE && action != ACT_STOP) {
            player.sendMessage(Text.translatable("xiangqi.ballsports.stale"), true);
            return;
        }
        int seat = seatOf(player.getUuid());

        if (action == ACT_LEAVE && seat >= 0) {
            releaseSeat(seat);
            onOccupantDismounted(seat, player.getUuid());
            return;
        }
        if (updatePause(false)) {
            if (action == ACT_STOP) {
                boolean admin = player.hasPermissionLevel(2);
                boolean wagerActive = vault.committed();
                int hostSeat = seatState.host() != null ? seatOf(seatState.host()) : -1;
                boolean hostMounted = hostSeat >= 0 && seated(online(hostSeat), hostSeat);
                boolean reqMounted = seat >= 0 && seated(player, seat);
                boolean allowed = admin
                        || (wagerActive
                            ? (isHost(player.getUuid()) && reqMounted)
                            : (isHost(player.getUuid()) || (!hostMounted && reqMounted)));
                if (allowed) {
                    abortMatch();
                } else {
                    player.sendMessage(Text.translatable("xiangqi.ballsports.host_only"), true);
                }
            }
            return;
        }
        if (action == ACT_STOP && (playing || vault.locked() || virtualAiMask != 0)) {
            if (seatState.canStop(player.getUuid(), seat, true, owners,
                    player.isCreative() || player.hasPermissionLevel(2))) {
                abortMatch();
            } else {
                player.sendMessage(Text.translatable("xiangqi.ballsports.host_only"), true);
            }
            return;
        }
        if (action == ACT_BIND_MAID && !playing && !vault.locked() && targetId != null) {
            if (!canConfigureTable(player, seat)) {
                player.sendMessage(Text.translatable("xiangqi.ballsports.host_only"), true);
                return;
            }
            if (a >= 0 && a < 2 && maidBridge != null && maidBridge.canBindMaid(sw, targetId, player)) {
                Entity maidEnt = sw.getEntity(targetId);
                String name = maidEnt != null ? maidEnt.getDisplayName().getString() : "Maid";
                if (maidEnt != null && !seatClear(maidEnt, a)) {
                    player.sendMessage(Text.translatable(SeatSpace.BLOCKED), true);
                } else if (!bindMaid(a, targetId, name, player.getUuid())) {
                    player.sendMessage(Text.translatable("xiangqi.ballsports.full"), true);
                }
            } else if (maidBridge != null) {
                player.sendMessage(Text.translatable(maidBridge.bindMaidNoticeKey()), true);
            }
            return;
        }
        if (action == ACT_UNBIND_MAID && !playing && !vault.locked()) {
            if (a >= 0 && a < 2 && maids[a] != null) {
                if (player.isCreative() || isHost(player.getUuid()) || canManageAsSpectator(player.getUuid())
                        || bindings().mayRelease(maids[a], player.getUuid())
                        || (maidBridge != null && maidBridge.canBindMaid(sw, maids[a], player))) {
                    unbindMaid(a);
                }
            }
            return;
        }
        if (action == ACT_SWAP_SEATS && !playing) {
            int from = a;
            int to = b;
            XiangqiSeats.OpResult op = seatState.validateSwap(
                    player.getUuid(), seat, playing, from, to, owners, maids);
            if (op == XiangqiSeats.OpResult.MOVED || op == XiangqiSeats.OpResult.SWAPPED) {
                XiangqiSeats.swap(owners, from, to);
                XiangqiSeats.swapStrings(ownerNames, from, to);
                XiangqiSeats.swap(maids, from, to);
                XiangqiSeats.swapStrings(maidNames, from, to);
                readyMask = XiangqiSeats.swapBits(readyMask, from, to);
                bindings().swapSeats(pos, from, to);
                if (occupant(from) != null) XiangqiSeatEntity.relocate(this, from, sw.getEntity(occupant(from)));
                if (occupant(to) != null) XiangqiSeatEntity.relocate(this, to, sw.getEntity(occupant(to)));
                seatState.reconcile(owners, 0);
                sync();
            }
            return;
        }
        if (action == ACT_REMOVE_SEAT && !playing) {
            int target = a;
            if (seatState.validateRemove(player.getUuid(), seat, playing, target, owners, maids)
                    == XiangqiSeats.RemoveResult.REMOVED) {
                removeOccupant(target);
            }
            return;
        }
        if (!playing && action >= ACT_SET_STAKE_BASE && action <= ACT_SET_STAKE_BASE + 8) {
            if (vault.locked() || !canConfigureTable(player, seat)) return;
            ItemStack item = player.getInventory().getStack(action - ACT_SET_STAKE_BASE);
            if (!item.isEmpty() && XiangqiVault.safe(
                    Registries.ITEM.getId(item.getItem()).toString(),
                    item.hasNbt())) {
                stake = item.copyWithCount(1);
                sync();
            }
            return;
        }
        if (action == ACT_TOGGLE_SOUNDS || action == ACT_TOGGLE_VOICES) {
            if (canAdjustAi(player) && handleRuleAction(action, a)) {
                sync();
            }
            return;
        }
        if ((action == ACT_SET_DIFFICULTY || action == ACT_CYCLE_DIFFICULTY
                || action == ACT_SET_SPEED || action == ACT_CYCLE_SPEED) && canAdjustAi(player)) {
            if (handleRuleAction(action, a)) {
                sync();
            }
            return;
        }
        if (!playing && !vault.locked() && canConfigureTable(player, seat) && handleRuleAction(action, a)) {
            sync();
            return;
        }

        if (!playing) {
            if (action == ACT_READY && seat >= 0) {
                if (isReady(seat)) {
                    readyMask &= ~(1 << seat);
                    int ref = vault.refundOne(player.getUuid());
                    if (ref > 0) {
                        deliver(Collections.singletonMap(player.getUuid(), Integer.valueOf(ref)));
                        return;
                    }
                } else {
                    if (rules.isWagering() && (!secureWager(player))) {
                        player.sendMessage(Text.translatable("xiangqi.ballsports.deposit_failed"), true);
                        return;
                    }
                    readyMask |= (1 << seat);
                }
                sync();
                return;
            }
            if (action == ACT_START) {
                if (seatedHumanCount() == 0) {
                    tryStartMatch(player);
                } else if (seat >= 0 && (isHost(player.getUuid()) || host() == null)) {
                    tryStartMatch(player);
                } else {
                    player.sendMessage(Text.translatable("xiangqi.ballsports.host_only"), true);
                }
            }
            return;
        }

        // In-match actions
        if (seat < 0 || !mounted(player)) {
            return;
        }
        XiangqiSide playerSide = XiangqiSide.byId(seat);
        if (action == ACT_SELECT) {
            if (!board.isOngoing() || board.turn() != playerSide) {
                if (selectedSeat == seat) {
                    clearSelectionAndPending();
                    sync();
                }
                return;
            }
            if (a < 0 || a >= XiangqiBoard.COLS || b < 0 || b >= XiangqiBoard.ROWS) {
                if (selectedSeat == seat) {
                    clearSelectionAndPending();
                    emitSound(SoundEvents.BLOCK_WOODEN_BUTTON_CLICK_OFF, 0.35F, 1.15F);
                    sync();
                }
                return;
            }
            if (selectedSeat == seat && selectedCol == a && selectedRow == b) {
                long nowTick = world != null ? world.getTime() : 0L;
                if (XiangqiSelectionHelper.shouldIgnoreDuplicateDeselect(
                        selectedSeat, selectedCol, selectedRow, seat, a, b, lastSelectServerTick, nowTick)) {
                    return;
                }
                clearSelectionAndPending();
                emitSound(SoundEvents.BLOCK_WOODEN_BUTTON_CLICK_OFF, 0.35F, 1.15F);
                sync();
                return;
            }
            int p = board.pieceAt(a, b);
            if (!XiangqiPiece.isEmpty(p) && XiangqiPiece.sideOf(p) == playerSide) {
                selectPiece(seat, a, b);
                player.swingHand(Hand.MAIN_HAND, true);
                emitSound(SoundEvents.BLOCK_WOODEN_BUTTON_CLICK_ON, 0.38F, 1.35F);
                sync();
            } else if (selectedSeat == seat) {
                clearSelectionAndPending();
                emitSound(SoundEvents.BLOCK_WOODEN_BUTTON_CLICK_OFF, 0.35F, 1.15F);
                sync();
            }
        } else if (action == ACT_MOVE) {
            if (board.turn() != playerSide) return;
            clearSelectionAndPending();
            XiangqiMoveEvent ev = board.applyMove(a, b, c, d, false, rules);
            if (ev != null) {
                player.swingHand(Hand.MAIN_HAND, true);
                recordPlaceGesture(seat, c, d);
                afterMoveApplied(ev);
            } else {
                sync();
            }
        } else if (action == ACT_RESIGN) {
            XiangqiMoveEvent ev = board.resign(playerSide);
            if (ev != null) {
                afterMoveApplied(ev);
            }
        } else if (action == ACT_DRAW) {
            if (vault.committed() && isAiSeat(seat ^ 1)) {
                player.sendMessage(Text.translatable("xiangqi.ballsports.no_auto_draw"), true);
                return;
            }
            if (isAiSeat(seat ^ 1)) {
                XiangqiMoveEvent ev = board.agreeDraw(playerSide);
                if (ev != null) afterMoveApplied(ev);
            } else {
                drawOfferMask |= (1 << seat);
                if (drawOfferMask == 3) {
                    XiangqiMoveEvent ev = board.agreeDraw(playerSide);
                    if (ev != null) afterMoveApplied(ev);
                } else {
                    sync();
                }
            }
        } else if (action == ACT_UNDO && rules.isUndoEnabled()) {
            if (isAiSeat(seat ^ 1)) {
                int plies = board.turn() == playerSide ? 2 : 1;
                XiangqiMoveEvent ev = board.undoPlies(plies, playerSide);
                if (ev != null) {
                    afterUndoOrDraw(ev);
                }
            } else {
                if (undoOfferMask == 0) {
                    undoRequesterSeat = seat;
                }
                undoOfferMask |= (1 << seat);
                if (undoOfferMask == 3) {
                    XiangqiSide requesterSide = undoRequesterSeat >= 0
                            ? XiangqiSide.byId(undoRequesterSeat) : playerSide;
                    int plies = board.turn() == requesterSide ? 2 : 1;
                    XiangqiMoveEvent ev = board.undoPlies(plies, requesterSide);
                    undoOfferMask = 0;
                    undoRequesterSeat = -1;
                    if (ev != null) {
                        afterUndoOrDraw(ev);
                    }
                } else {
                    sync();
                }
            }
        }
    }

    private boolean canConfigureTable(ServerPlayerEntity player, int seat) {
        if (player == null) return false;
        if (player.hasPermissionLevel(2) || player.isCreative()) return true;
        if (seatedHumanCount() == 0) return canManageAsSpectator(player.getUuid());
        return seat >= 0 && (isHost(player.getUuid()) || host() == null);
    }

    private boolean canAdjustAi(ServerPlayerEntity player) {
        return !playing || seatOf(player.getUuid()) >= 0 || allMaids() || player.hasPermissionLevel(2);
    }

    private void removeOccupant(int target) {
        ServerWorld server = (ServerWorld) world;
        releaseSeat(target);
        if (owners[target] != null) {
            UUID kicked = owners[target];
            owners[target] = null;
            ownerNames[target] = "";
            readyMask &= ~(1 << target);
            int ref = vault.refundOne(kicked);
            seatState.reconcile(owners, 0);
            if (ref > 0) deliver(Collections.singletonMap(kicked, Integer.valueOf(ref)));
            else sync();
        } else if (maids[target] != null) {
            unbindMaid(target);
        }
    }

    private boolean secureWager(ServerPlayerEntity player) {
        String id = Registries.ITEM.getId(stake.getItem()).toString();
        if (!XiangqiVault.safe(id, stake.hasNbt()) || player.isCreative()) {
            return false;
        }
        int wanted = XiangqiVault.stakeAmount(rules.getStakeMultiplier());
        int totalOwned = 0;
        for (int i = 0; i < 36; i++) {
            ItemStack st = player.getInventory().getStack(i);
            if (ItemStack.canCombine(stake, st)) {
                totalOwned += st.getCount();
            }
        }
        if (totalOwned < wanted || !vault.deposit(player.getUuid(), wanted)) {
            return false;
        }
        int rem = wanted;
        for (int i = 0; i < 36 && rem > 0; i++) {
            ItemStack st = player.getInventory().getStack(i);
            if (!ItemStack.canCombine(stake, st)) continue;
            int take = Math.min(rem, st.getCount());
            st.decrement(take);
            rem -= take;
        }
        player.getInventory().markDirty();
        markDirty();
        return true;
    }

    private boolean handleRuleAction(int action, int arg) {
        switch (action) {
            case ACT_CYCLE_DIFFICULTY: rules.cycleMaidDifficulty(); return true;
            case ACT_SET_DIFFICULTY:
                rules.setMaidDifficulty(MaidPingPongDifficulty.byId(arg));
                return true;
            case ACT_CYCLE_SPEED: rules.cycleMaidSpeed(); return true;
            case ACT_SET_SPEED:
                rules.setMaidSpeed(XiangqiRules.MaidSpeed.byOrdinal(arg));
                return true;
            case ACT_TOGGLE_UNDO: rules.setUndoEnabled(!rules.isUndoEnabled()); return true;
            case ACT_TOGGLE_NATURAL_LIMIT: rules.setNaturalLimitEnabled(!rules.isNaturalLimitEnabled()); return true;
            case ACT_CYCLE_NATURAL_MOVES: rules.cycleNaturalLimitMoves(); return true;
            case ACT_TOGGLE_PERPETUAL_CHECK: rules.setPerpetualCheckLoss(!rules.isPerpetualCheckLoss()); return true;
            case ACT_CYCLE_TURN_TIME: rules.cycleTurnTimeSeconds(); return true;
            case ACT_TOGGLE_SWAP_SIDES: rules.setSwapSides(!rules.isSwapSides()); return true;
            case ACT_TOGGLE_WAGERING: rules.setWagering(!rules.isWagering()); return true;
            case ACT_CYCLE_MULTIPLIER: rules.cycleStakeMultiplier(); return true;
            case ACT_TOGGLE_SOUNDS: rules.setSounds(!rules.isSounds()); return true;
            case ACT_TOGGLE_VOICES:
                rules.setVoices(!rules.isVoices());
                if (!rules.isVoices()) voiceSubtitle.clear();
                return true;
            default: return false;
        }
    }

    private boolean seatClear(Entity ent, int i) {
        return SeatSpace.clear(ent, pos, XiangqiSeatEntity.seatWorldPos(pos,
                getCachedState().get(net.minecraft.state.property.Properties.HORIZONTAL_FACING), i));
    }

    private boolean seated(Entity ent, int i) {
        return mounted(ent) && ((XiangqiSeatEntity) ent.getVehicle()).getSeatIndex() == i;
    }

    private final int[] missingMaidChecks = new int[2];

    private void reconcileMaidSeats(ServerWorld sw) {
        if (sw == null) return;
        Vec3d center = Vec3d.ofCenter(pos);
        for (int i = 0; i < 2; i++) {
            if (maids[i] == null || owners[i] != null) continue;
            Entity ent = sw.getEntity(maids[i]);
            if (!LoadedArea.seat(sw, ent, XiangqiSeatEntity.seatWorldPos(pos,
                    getCachedState().get(net.minecraft.state.property.Properties.HORIZONTAL_FACING), i))) continue;
            boolean missing = ent == null || !ent.isAlive() || ent.isRemoved();
            if (missing && ++missingMaidChecks[i] < 20) continue;
            missingMaidChecks[i] = 0;
            boolean alreadySeated = !missing && seated(ent, i);
            if (missing || !seatClear(ent, i) || (!seated(ent, i) && (ent.squaredDistanceTo(center) > 144.0D
                    || !XiangqiSeatEntity.mount(this, i, ent)))) {
                if (playing) abortMatch();
                unbindMaid(i);
                SeatSpace.blocked(sw, pos, ent);
            } else if (!alreadySeated) sync();
        }
    }

    private void tryStartMatch(ServerPlayerEntity requester) {
        if (world instanceof ServerWorld) {
            reconcileMaidSeats((ServerWorld) world);
        }
        int humanCount = 0;
        for (int i = 0; i < 2; i++) {
            if (maids[i] != null && !seated(((ServerWorld) world).getEntity(maids[i]), i)) {
                requester.sendMessage(Text.translatable("xiangqi.ballsports.waiting"), true);
                return;
            }
            if (owners[i] != null) {
                if (!isReady(i) || !mounted(online(i))) {
                    requester.sendMessage(Text.translatable("xiangqi.ballsports.waiting"), true);
                    return;
                }
                humanCount++;
            }
        }
        int pendingVirtualAi = XiangqiSeats.planVirtualAiFill(owners, maids);
        if (rules.isSwapSides()) {
            for (int i = 0; i < 2; i++) {
                if (maids[i] != null && !seatClear(((ServerWorld) world).getEntity(maids[i]), 1-i)) {
                    requester.sendMessage(Text.translatable(SeatSpace.BLOCKED), true);
                    return;
                }
            }
            XiangqiSeats.swap(owners, 0, 1);
            XiangqiSeats.swapStrings(ownerNames, 0, 1);
            XiangqiSeats.swap(maids, 0, 1);
            XiangqiSeats.swapStrings(maidNames, 0, 1);
            pendingVirtualAi = XiangqiSeats.swapBits(pendingVirtualAi, 0, 1);
            bindings().swapSeats(pos, 0, 1);
            ServerWorld sw = (ServerWorld) world;
            if (occupant(0) != null) XiangqiSeatEntity.relocate(this, 0, sw.getEntity(occupant(0)));
            if (occupant(1) != null) XiangqiSeatEntity.relocate(this, 1, sw.getEntity(occupant(1)));
            rules.setSwapSides(false);
        }
        if (rules.isWagering() && humanCount > 0 && !vault.start(humanCount)) {
            requester.sendMessage(Text.translatable("xiangqi.ballsports.deposit_failed"), true);
            return;
        }
        virtualAiMask = pendingVirtualAi;
        board.resetStandard();
        playing = true;
        readyMask = absentMask = drawOfferMask = undoOfferMask = 0;
        undoRequesterSeat = -1;
        clearSelectionAndPending();
        gestureSeat = -1;
        lastMovedPiece = XiangqiPiece.EMPTY;
        lastCapturedPiece = XiangqiPiece.EMPTY;
        lastWasCannon = false;
        voiceTracker.reset();
        resetTurnClocks();
        XiangqiMoveEvent startEv = XiangqiMoveEvent.simple(XiangqiMoveEvent.Type.START, XiangqiSide.RED, null, "start");
        emitSound(SoundEvents.BLOCK_WOODEN_BUTTON_CLICK_ON, 0.72F, 1.15F);
        emitVoice(startEv);
        dispatchEvent(startEv);
        sync();
    }

    private void afterUndoOrDraw(XiangqiMoveEvent ev) {
        clearSelectionAndPending();
        gestureSeat = -1;
        lastMovedPiece = XiangqiPiece.EMPTY;
        lastCapturedPiece = XiangqiPiece.EMPTY;
        lastWasCannon = false;
        resetTurnClocks();
        emitSound(SoundEvents.BLOCK_NOTE_BLOCK_CHIME.value(), 0.60F, 1.18F);
        emitVoice(ev);
        dispatchEvent(ev);
        sync();
    }

    private void afterMoveApplied(XiangqiMoveEvent ev) {
        drawOfferMask = 0;
        undoOfferMask = 0;
        undoRequesterSeat = -1;
        if (ev.movedPiece != XiangqiPiece.EMPTY) {
            moveSeq++;
            lastMovedPiece = ev.movedPiece;
            lastCapturedPiece = ev.capturedPiece;
            lastWasCannon = ev.hasTag(XiangqiMoveEvent.Type.CANNON_CAPTURE);
        }
        emitMoveSounds(ev);
        emitVfx(ev);
        emitVoice(ev);
        dispatchEvent(ev);
        grantXiangqiAdvancements(ev);
        if (!board.isOngoing()) {
            playing = false;
            virtualAiMask = 0;
            turnDeadlineTick = 0L;
            aiThinkAtTick = 0L;
            if (vault.isPlaying()) {
                deliver(vault.finish(owners, board.winner()));
                return;
            }
        } else {
            resetTurnClocks();
        }
        sync();
    }

    private ServerPlayerEntity advPlayer(int seat) {
        if (seat < 0 || seat >= 2 || owners[seat] == null || !(world instanceof ServerWorld)) {
            return null;
        }
        ServerWorld sw = (ServerWorld) world;
        return sw.getServer() == null ? null : sw.getServer().getPlayerManager().getPlayer(owners[seat]);
    }

    private void grantXiangqiAdvancements(XiangqiMoveEvent ev) {
        if (!(world instanceof ServerWorld)) {
            return;
        }
        if (ev.hasTag(XiangqiMoveEvent.Type.CHECK) && ev.actor != null) {
            ServerPlayerEntity actor = advPlayer(ev.actor.id);
            if (actor != null) {
                io.github.hiroaaaa.ballsports.core.util.BallSportsAdvancements.grant(actor, "xiangqi_check");
            }
        }
        if (!board.isOngoing()) {
            if (board.winner() != null) {
                ServerPlayerEntity winner = advPlayer(board.winner().id);
                if (winner != null) {
                    io.github.hiroaaaa.ballsports.core.util.BallSportsAdvancements.grant(winner, "xiangqi_win");
                }
            }
            if (isMaidSeat(0) || isMaidSeat(1)) {
                for (int s = 0; s < 2; s++) {
                    ServerPlayerEntity player = advPlayer(s);
                    if (player != null) {
                        io.github.hiroaaaa.ballsports.core.util.BallSportsAdvancements.grant(player, "maid_sparring");
                    }
                }
            }
        }
    }

    private void emitMoveSounds(XiangqiMoveEvent ev) {
        if (!rules.isSounds() || world == null) {
            return;
        }
        if (ev.hasTag(XiangqiMoveEvent.Type.CHECKMATE) || ev.hasTag(XiangqiMoveEvent.Type.STALEMATE)
                || ev.winner != null) {
            emitSound(SoundEvents.BLOCK_NOTE_BLOCK_CHIME.value(), 0.56F, 1.19F);
            emitSound(SoundEvents.BLOCK_NOTE_BLOCK_HARP.value(), 0.48F, 1.50F);
        } else if (ev.primaryType == XiangqiMoveEvent.Type.DRAW || ev.primaryType == XiangqiMoveEvent.Type.UNDO) {
            emitSound(SoundEvents.BLOCK_NOTE_BLOCK_CHIME.value(), 0.60F, 1.18F);
        } else if (ev.hasTag(XiangqiMoveEvent.Type.CHECK)) {
            emitSound(SoundEvents.BLOCK_WOOD_PLACE, 0.80F, 0.96F);
            emitSound(SoundEvents.BLOCK_NOTE_BLOCK_BELL.value(), 0.80F, 1.45F);
        } else if (ev.hasTag(XiangqiMoveEvent.Type.CAPTURE)) {
            emitSound(SoundEvents.BLOCK_WOOD_PLACE, 0.86F, 0.84F);
            emitSound(SoundEvents.BLOCK_WOODEN_TRAPDOOR_CLOSE, 0.35F, 1.55F);
        } else {
            emitSound(SoundEvents.BLOCK_BAMBOO_WOOD_PLACE, 0.72F, 1.10F);
        }
    }

    private void emitSound(SoundEvent sound, float volume, float pitch) {
        if (!rules.isSounds() || world == null || sound == null) {
            return;
        }
        world.playSound(null, pos, sound, SoundCategory.BLOCKS, volume, pitch);
    }

    private void emitVfx(XiangqiMoveEvent ev) {
        if (!(world instanceof ServerWorld)) {
            return;
        }
        XiangqiVfx.Event vfx = XiangqiVfx.route(ev, board);
        if (vfx == null) {
            return;
        }
        ServerWorld sw = (ServerWorld) world;
        double limitSq = XiangqiVfx.SYNC_RADIUS * XiangqiVfx.SYNC_RADIUS;
        for (ServerPlayerEntity player : sw.getPlayers()) {
            if (player.squaredDistanceTo(pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D) <= limitSq) {
                BallSportsServices.PLATFORM.sendToPlayer(player, VFX, buf -> {
                    buf.writeBlockPos(pos);
                    buf.writeByte(vfx.preset.ordinal());
                    buf.writeByte(vfx.fromCol);
                    buf.writeByte(vfx.fromRow);
                    buf.writeByte(vfx.toCol);
                    buf.writeByte(vfx.toRow);
                    buf.writeByte(vfx.checkCol);
                    buf.writeByte(vfx.checkRow);
                });
            }
        }
    }

    private void emitVoice(XiangqiMoveEvent ev) {
        if (!rules.isVoices() || !(world instanceof ServerWorld) || !hasAnyMaid()) {
            return;
        }
        XiangqiVoiceRouter.Selection sel = XiangqiVoiceRouter.route(ev, isMaidSeat(0), isMaidSeat(1));
        if (sel == null || isVirtualAiSeat(sel.seat)) {
            return;
        }
        ServerWorld sw = (ServerWorld) world;
        UUID maidUuid = maids[sel.seat];
        Entity maidEnt = maidUuid == null ? null : sw.getEntity(maidUuid);
        if (maidEnt == null || !maidEnt.isAlive()) {
            return;
        }
        long now = sw.getTime();
        if (!voiceTracker.tryAcquire(sel.voice, now)) {
            return;
        }
        List<UUID> seatedIds = new ArrayList<UUID>(2);
        for (int i = 0; i < 2; i++) {
            if (owners[i] != null) seatedIds.add(owners[i]);
        }
        int baseCd = sel.voice.priority() >= XiangqiVoice.HIGH
                ? XiangqiVoice.HIGH_COOLDOWN_TICKS : XiangqiVoice.NORMAL_COOLDOWN_TICKS;
        java.util.Set<UUID> allowed = io.github.hiroaaaa.ballsports.core.match.MaidVoiceFrequency.selectRecipients(
                sw, maidEnt, seatedIds, XiangqiVoice.HEARING_RADIUS, sel.voice.priority(), baseCd);
        if (allowed.isEmpty()) {
            return;
        }
        String speaker = maidNames[sel.seat] != null && !maidNames[sel.seat].isEmpty()
                ? maidNames[sel.seat]
                : io.github.hiroaaaa.ballsports.core.match.MaidVoiceSubtitleRouter.maidDisplayName(maidEnt);
        XiangqiVoice.playNativeForRecipients(sw, maidEnt, sel.voice, XiangqiVoice.HEARING_RADIUS, allowed);

        final int seq = ++voiceSeq;
        voiceSubtitle.push(seq, sel.seat, speaker, sel.voice, now);

        final int speakerEntityId = maidEnt.getId();
        // Seated players see only the HUD subtitle strip; nearby non-seated spectators see formatted chat lines
        for (int i = 0; i < 2; i++) {
            ServerPlayerEntity seatedPlayer = online(i);
            if (seatedPlayer != null && allowed.contains(seatedPlayer.getUuid())) {
                BallSportsServices.PLATFORM.sendToPlayer(seatedPlayer, VOICE, buf -> {
                    buf.writeBlockPos(pos);
                    buf.writeInt(seq);
                    buf.writeByte(sel.seat);
                    buf.writeString(speaker);
                    buf.writeByte(sel.voice.ordinal());
                    buf.writeInt(speakerEntityId);
                });
            }
        }

        Map<UUID, Double> distMap = new HashMap<UUID, Double>();
        for (ServerPlayerEntity p : sw.getPlayers()) {
            if (!allowed.contains(p.getUuid())) continue;
            distMap.put(p.getUuid(), Double.valueOf(
                    p.squaredDistanceTo(pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D)));
        }
        List<UUID> spectators = XiangqiVoice.selectSpectatorRecipients(distMap, owners, XiangqiVoice.HEARING_RADIUS);
        if (!spectators.isEmpty()) {
            for (UUID sid : spectators) {
                ServerPlayerEntity sp = sw.getServer().getPlayerManager().getPlayer(sid);
                if (sp != null) {
                    io.github.hiroaaaa.ballsports.core.match.MaidVoiceSubtitleRouter.sendToPlayer(
                            sp, speaker, sel.voice.translationKey(), speakerEntityId,
                            io.github.hiroaaaa.ballsports.core.match.MaidVoiceSubtitleRouter.KIND_SPECTATOR_CHAT,
                            "xiangqi.ballsports.voice_chat_prefix");
                }
            }
        }
    }

    private void resetTurnClocks() {
        if (world == null) return;
        long now = world.getTime();
        int sec = rules.getTurnTimeSeconds();
        turnDeadlineTick = sec > 0 ? now + sec * 20L : 0L;
        int activeSeat = board.turn().id;
        aiThinkAtTick = isAiSeat(activeSeat) ? now + rules.maidSpeed().delayTicks(RANDOM) : 0L;
    }

    private void dispatchEvent(XiangqiMoveEvent ev) {
        if (eventListener != null && ev != null) {
            eventListener.onMoveEvent(this, ev);
        }
    }

    private void abortMatch() {
        if (vault.committed() && world instanceof ServerWorld) {
            for (ServerPlayerEntity nearby : ((ServerWorld) world).getPlayers())
                if (nearby.squaredDistanceTo(Vec3d.ofCenter(pos)) < 256)
                    nearby.sendMessage(Text.translatable("message.ballsports.mahjong.wager_forfeit"), false);
        }
        pause.reset();
        playing = false;
        virtualAiMask = 0;
        readyMask = absentMask = drawOfferMask = undoOfferMask = 0;
        undoRequesterSeat = -1;
        clearSelectionAndPending();
        gestureSeat = -1;
        lastMovedPiece = XiangqiPiece.EMPTY;
        lastCapturedPiece = XiangqiPiece.EMPTY;
        lastWasCannon = false;
        turnDeadlineTick = 0L;
        aiThinkAtTick = 0L;
        voiceTracker.reset();
        voiceSubtitle.clear();
        board.resetStandard();
        deliver(vault.refund());
    }

    private void deliver(Map<UUID, Integer> claims) {
        markDirty();
        if (world != null && world.getServer() != null) {
            for (Map.Entry<UUID, Integer> claim : claims.entrySet()) {
                ServerPlayerEntity player = world.getServer().getPlayerManager().getPlayer(claim.getKey());
                for (int left = claim.getValue().intValue(); left > 0; left -= stake.getMaxCount()) {
                    ItemStack stack = stake.copyWithCount(Math.min(left, stake.getMaxCount()));
                    if (player != null && player.isAlive() && !player.isCreative()) {
                        player.getInventory().insertStack(stack);
                    }
                    if (!stack.isEmpty()) {
                        ItemEntity drop = new ItemEntity(world, pos.getX() + 0.5D, pos.getY() + 1.25D, pos.getZ() + 0.5D, stack);
                        drop.setOwner(claim.getKey());
                        drop.setNeverDespawn();
                        drop.setInvulnerable(true);
                        world.spawnEntity(drop);
                    }
                }
            }
        }
        sync();
    }

    @Override public void markRemoved() {
        if (pause.paused()) parked.park(this);
        super.markRemoved();
    }

    public static void serverTick(World world, BlockPos pos, BlockState state, XiangqiTableBlockEntity table) {
        if (!(world instanceof ServerWorld)) {
            return;
        }
        ServerWorld sw = (ServerWorld) world;
        if (!world.isChunkLoaded(pos)) return;
        if (table.parked.restore((ServerWorld) world, table)) return;
        if ((table.firstTick || !table.partFacingsSynced)
                && LoadedArea.loaded(world, new net.minecraft.util.math.Box(pos).expand(1,0,1))) {
            if (table.firstTick) {
                XiangqiTableBlock.placeParts(world, pos);
                table.firstTick = false;
            }
            XiangqiTableBlock.syncPartFacings(world, pos, state);
            table.partFacingsSynced = true;
        }
        if (table.recover) {
            table.recover = false;
            table.abortMatch();
            return;
        }
        if (XiangqiIdle.canSleep(table.playing, table.maids, table.owners)) return;
        if (table.updatePause(true)) return;
        // Keep bound maids mounted cleanly onto their seat
        if (io.github.hiroaaaa.ballsports.core.util.ServerAiStagger.isPhaseTick(sw.getTime(), pos, 5)) {
            boolean dirty = false;
            for (int i = 0; i < 2; i++) {
                if (table.maids[i] == null) continue;
                Entity ent = sw.getEntity(table.maids[i]);
                if (ent == null || !ent.isAlive() || ent.isRemoved()) continue;
                String liveName = ent.getDisplayName().getString();
                if (!liveName.equals(table.maidNames[i])) {
                    table.maidNames[i] = liveName;
                    dirty = true;
                }
            }
            table.reconcileMaidSeats(sw);
            if (dirty) {
                table.sync();
            }
        }
        if (!table.playing || !table.board.isOngoing()) {
            if (!table.playing && io.github.hiroaaaa.ballsports.core.util.ServerAiStagger.isPhaseTick(sw.getTime(), pos, 10)) {
                boolean removed = false;
                for (int i = 0; i < 2; i++) {
                    if (table.owners[i] != null && !table.mounted(table.online(i))) {
                        table.onOccupantDismounted(i, table.owners[i]);
                        removed = true;
                    }
                }
                if (removed) {
                    table.sync();
                }
            }
            return;
        }
        long now = sw.getTime();
        int activeSeat = table.board.turn().id;
        if (table.maids[activeSeat] != null && !table.seated(sw.getEntity(table.maids[activeSeat]), activeSeat)) return;
        if (table.isAiSeat(activeSeat)) {
            if (table.maids[activeSeat] != null && maidBridge != null && now % 8 == 0) {
                maidBridge.onMaidThink(sw, table.maids[activeSeat], pos);
            }
            if (table.pendingMaidMove == null && table.aiThinkAtTick > 0L && now >= table.aiThinkAtTick) {
                if (!io.github.hiroaaaa.ballsports.core.util.ServerAiStagger.tryAcquireHeavyAiSlot(now)) {
                    return;
                }
                XiangqiAi.SearchResult res = XiangqiAi.search(table.board, table.rules.maidDifficulty(), RANDOM);
                if (res != null) {
                    table.pendingMaidMove = res;
                    table.maidPlaceAtTick = now + MAID_LIFT_PREVIEW_TICKS;
                    table.selectPiece(activeSeat, res.fromCol, res.fromRow);
                    if (table.maids[activeSeat] != null && maidBridge != null) {
                        maidBridge.onMaidLiftPiece(sw, table.maids[activeSeat], pos, res.fromCol, res.fromRow);
                    }
                    table.emitSound(SoundEvents.BLOCK_WOODEN_BUTTON_CLICK_ON, 0.38F, 1.35F);
                    table.sync();
                    return;
                }
            }
            if (table.pendingMaidMove != null && now >= table.maidPlaceAtTick) {
                XiangqiAi.SearchResult res = table.pendingMaidMove;
                table.clearSelectionAndPending();
                XiangqiMoveEvent ev = table.board.applyMove(
                        res.fromCol, res.fromRow, res.toCol, res.toRow, res.goodMove, table.rules);
                if (ev != null) {
                    table.recordPlaceGesture(activeSeat, res.toCol, res.toRow);
                    if (table.maids[activeSeat] != null && maidBridge != null) {
                        maidBridge.onMaidMoveArm(sw, table.maids[activeSeat], pos, res.toCol, res.toRow);
                    }
                    table.afterMoveApplied(ev);
                    return;
                }
                table.sync();
            }
        } else if (table.pendingMaidMove != null) {
            table.clearSelectionAndPending();
        }
        if (table.turnDeadlineTick > 0L && now >= table.turnDeadlineTick) {
            XiangqiMoveEvent ev = table.board.timeout(table.board.turn());
            if (ev != null) {
                table.afterMoveApplied(ev);
            }
        }
    }

    private void sync() {
        revision++;
        markDirty();
        if (world != null) {
            io.github.hiroaaaa.ballsports.core.BlockEntitySync.send(this);
        }
    }

    @Override
    public boolean copyItemDataRequiresOperator() {
        return true;
    }

    @Override
    protected void writeNbt(NbtCompound tag) {
        super.writeNbt(tag);
        if (pause.paused()) parked.write(tag);
        rules.write(tag);
        board.writeNbt(tag);
        vault.write(tag);
        tag.putLong("xqVaultPos", pos.asLong());
        tag.put("xqStake", stake.writeNbt(new NbtCompound()));
        tag.putBoolean("xqPlaying", playing || vault.committed());
        tag.putInt("xqReady", readyMask);
        tag.putInt("xqVirtualAi", virtualAiMask);
        for (int i = 0; i < 2; i++) {
            if (owners[i] != null) tag.putUuid("xqOwner" + i, owners[i]);
            if (ownerNames[i] != null && !ownerNames[i].isEmpty()) tag.putString("xqOwnerName" + i, ownerNames[i]);
            if (maids[i] != null) tag.putUuid("xqMaid" + i, maids[i]);
            if (maidNames[i] != null && !maidNames[i].isEmpty()) tag.putString("xqMaidName" + i, maidNames[i]);
        }
        if (seatState.host() != null) tag.putUuid("xqHost", seatState.host());
    }

    @Override
    public void readNbt(NbtCompound tag) {
        super.readNbt(tag);
        parked.read(tag);
        rules.read(tag);
        if (!rules.isVoices()) {
            voiceSubtitle.clear();
        }
        board.readNbt(tag);
        if (tag.contains("xqStake")) {
            ItemStack parsed = ItemStack.fromNbt(tag.getCompound("xqStake"));
            if (!parsed.isEmpty()) {
                stake = parsed;
            }
        }
        boolean hasVaultSave = tag.contains("xqVault") && tag.getLong("xqVaultPos") == pos.asLong();
        if (hasVaultSave) {
            vault.read(tag);
            boolean wasPlaying = tag.getBoolean("xqPlaying");
            playing = false;
            recover = wasPlaying || vault.locked();
            owners[0] = owners[1] = null;
            ownerNames[0] = ownerNames[1] = "";
            seatState.clear();
        } else {
            playing = tag.getBoolean("xqPlaying");
            vaultLockedClient = tag.getBoolean("xqVaultLocked");
            for (int i = 0; i < 2; i++) {
                owners[i] = tag.containsUuid("xqOwner" + i) ? tag.getUuid("xqOwner" + i) : null;
                ownerNames[i] = tag.contains("xqOwnerName" + i) ? tag.getString("xqOwnerName" + i) : "";
            }
            seatState.setHost(tag.containsUuid("xqHost") ? tag.getUuid("xqHost") : null);
        }
        readyMask = tag.getInt("xqReady");
        virtualAiMask = tag.getInt("xqVirtualAi");
        drawOfferMask = tag.getInt("xqDrawOffer");
        undoOfferMask = tag.getInt("xqUndoOffer");
        undoRequesterSeat = undoOfferMask == 1 ? 0 : (undoOfferMask == 2 ? 1 : -1);
        pause.receive(tag.getString("waiting"), tag.getLong("pausedAt"));
        turnDeadlineTick = tag.getLong("xqDeadline");
        if (tag.contains("xqRevision")) {
            revision = tag.getInt("xqRevision");
        }
        int incomingMoveSeq = tag.getInt("xqMoveSeq");
        lastMovedPiece = tag.contains("xqLastMoved") ? tag.getInt("xqLastMoved") : XiangqiPiece.EMPTY;
        lastCapturedPiece = tag.contains("xqLastCaptured") ? tag.getInt("xqLastCaptured") : XiangqiPiece.EMPTY;
        lastWasCannon = tag.getBoolean("xqLastCannon");
        if (world != null && world.isClient && incomingMoveSeq != clientAnimMoveSeq) {
            clientAnimMoveSeq = incomingMoveSeq;
            moveSeq = incomingMoveSeq;
            clientAnimStartTick = incomingMoveSeq > 0 ? world.getTime() : -100L;
        }
        selectedSeat = tag.contains("xqSelSeat") ? tag.getInt("xqSelSeat") : -1;
        selectedCol = tag.contains("xqSelCol") ? tag.getInt("xqSelCol") : -1;
        selectedRow = tag.contains("xqSelRow") ? tag.getInt("xqSelRow") : -1;
        int incomingSelSeq = tag.getInt("xqSelSeq");
        if (world != null && world.isClient && incomingSelSeq != clientSelSeq) {
            clientSelSeq = incomingSelSeq;
            selectionSeq = incomingSelSeq;
            clientSelStartTick = selectedSeat >= 0 ? world.getTime() : -100L;
        }
        gestureSeat = tag.contains("xqGestSeat") ? tag.getInt("xqGestSeat") : -1;
        gestureCol = tag.contains("xqGestCol") ? tag.getInt("xqGestCol") : -1;
        gestureRow = tag.contains("xqGestRow") ? tag.getInt("xqGestRow") : -1;
        gesturePlacing = tag.getBoolean("xqGestPlace");
        int incomingGestSeq = tag.getInt("xqGestSeq");
        if (world != null && world.isClient && incomingGestSeq != clientGestureSeq) {
            clientGestureSeq = incomingGestSeq;
            gestureSeq = incomingGestSeq;
            clientGestureStartTick = gestureSeat >= 0 ? world.getTime() : -100L;
        }
        for (int i = 0; i < 2; i++) {
            maids[i] = tag.containsUuid("xqMaid" + i) ? tag.getUuid("xqMaid" + i) : null;
            maidNames[i] = tag.contains("xqMaidName" + i) ? tag.getString("xqMaidName" + i) : "";
        }
    }

    @Override
    public NbtCompound toInitialChunkDataNbt() {
        NbtCompound tag = new NbtCompound();
        rules.write(tag);
        board.writeNbt(tag);
        tag.put("xqStake", stake.writeNbt(new NbtCompound()));
        tag.putBoolean("xqPlaying", playing || vault.committed());
        tag.putBoolean("xqVaultLocked", vault.locked());
        tag.putInt("xqReady", readyMask);
        tag.putInt("xqVirtualAi", virtualAiMask);
        tag.putInt("xqDrawOffer", drawOfferMask);
        tag.putInt("xqUndoOffer", undoOfferMask);
        tag.putString("waiting", pause.waiting());
        tag.putLong("pausedAt", pause.time(0));
        tag.putLong("xqDeadline", turnDeadlineTick);
        tag.putInt("xqRevision", revision);
        tag.putInt("xqMoveSeq", moveSeq);
        tag.putInt("xqLastMoved", lastMovedPiece);
        tag.putInt("xqLastCaptured", lastCapturedPiece);
        tag.putBoolean("xqLastCannon", lastWasCannon);
        tag.putInt("xqSelSeat", selectedSeat);
        tag.putInt("xqSelCol", selectedCol);
        tag.putInt("xqSelRow", selectedRow);
        tag.putInt("xqSelSeq", selectionSeq);
        tag.putInt("xqGestSeat", gestureSeat);
        tag.putInt("xqGestCol", gestureCol);
        tag.putInt("xqGestRow", gestureRow);
        tag.putBoolean("xqGestPlace", gesturePlacing);
        tag.putInt("xqGestSeq", gestureSeq);
        for (int i = 0; i < 2; i++) {
            if (owners[i] != null) tag.putUuid("xqOwner" + i, owners[i]);
            if (ownerNames[i] != null && !ownerNames[i].isEmpty()) tag.putString("xqOwnerName" + i, ownerNames[i]);
            if (maids[i] != null && world instanceof ServerWorld
                    && !seated(((ServerWorld) world).getEntity(maids[i]), i)) continue;
            if (maids[i] != null) tag.putUuid("xqMaid" + i, maids[i]);
            if (maidNames[i] != null && !maidNames[i].isEmpty()) tag.putString("xqMaidName" + i, maidNames[i]);
        }
        if (seatState.host() != null) tag.putUuid("xqHost", seatState.host());
        return tag;
    }

    /** Forge 1.20.1 IForgeBlockEntity#getRenderBoundingBox：覆盖 3x3 象棋桌与双人座椅。 */
    public Box getRenderBoundingBox() {
        return BlockEntityRenderBounds.xiangqiTable(this.getPos());
    }

    @Override
    public Packet<ClientPlayPacketListener> toUpdatePacket() {
        return BlockEntityUpdateS2CPacket.create(this, be -> ((XiangqiTableBlockEntity) be).toInitialChunkDataNbt());
    }
}
