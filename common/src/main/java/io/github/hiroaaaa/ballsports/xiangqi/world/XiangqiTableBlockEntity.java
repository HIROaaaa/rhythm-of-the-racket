package io.github.hiroaaaa.ballsports.xiangqi.world;

import io.github.hiroaaaa.ballsports.BallSportsMod;
import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;
import io.github.hiroaaaa.ballsports.core.registry.ModBlocks;
import io.github.hiroaaaa.ballsports.xiangqi.ai.XiangqiAi;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiBoard;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiMoveEvent;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiRules;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiSide;
import java.security.SecureRandom;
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
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.state.property.Properties;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

/**
 * Authoritative 2-seat Xiangqi table BlockEntity managing seats, host transfer,
 * anti-duplication item escrow, 5-tier AI moves, turn timer, and Stage-2 event hooks.
 */
public class XiangqiTableBlockEntity extends BlockEntity {

    public static final Identifier ACTION = BallSportsMod.id("xiangqi_action");
    public static final Identifier SYNC = BallSportsMod.id("xiangqi_sync");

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

    /** Stage-2 UI hooks populated on client initialization. */
    public static Consumer<XiangqiTableBlockEntity> openGame;
    public static Consumer<XiangqiTableBlockEntity> openSettings;
    /** Stage-2 move event listener hook (voices / VFX / subtitles). */
    public static EventListener eventListener;

    public interface EventListener {
        void onMoveEvent(XiangqiTableBlockEntity table, XiangqiMoveEvent event);
    }

    /** Optional maid bridge (Stage-2 TLM 1.5.4 integration, zero hard dependency). */
    public interface MaidBridge {
        void onMaidRelease(ServerWorld world, UUID maidId);
    }

    public static MaidBridge maidBridge;

    private static final SecureRandom RANDOM = new SecureRandom();

    public final XiangqiRules rules = new XiangqiRules();
    private final XiangqiBoard board = new XiangqiBoard();
    private final XiangqiSeats seatState = new XiangqiSeats();
    private final XiangqiVault vault = new XiangqiVault();

    private final UUID[] owners = new UUID[2];
    private final UUID[] maids = new UUID[2];
    private final String[] maidNames = {"", ""};

    private ItemStack stake = new ItemStack(Items.EMERALD);
    private boolean playing;
    private boolean recover;
    private boolean firstTick = true;
    private int readyMask;
    private int absentMask;
    private int revision;
    private long turnDeadlineTick;
    private long aiThinkAtTick;
    private int drawOfferMask;
    private int undoOfferMask;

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
            server.execute(() -> {
                World w = player.getWorld();
                if (!player.isAlive() || player.isSpectator() || !w.isChunkLoaded(pos)
                        || player.squaredDistanceTo(pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D) > 36.0D) {
                    return;
                }
                BlockEntity be = w.getBlockEntity(pos);
                if (be instanceof XiangqiTableBlockEntity) {
                    ((XiangqiTableBlockEntity) be).handleAction(player, version, action, a, b, c, d);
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

    public int revision() {
        return revision;
    }

    public UUID occupant(int seat) {
        if (seat < 0 || seat >= 2) return null;
        return maids[seat] != null ? maids[seat] : owners[seat];
    }

    public boolean isMaidSeat(int seat) {
        return seat >= 0 && seat < 2 && maids[seat] != null;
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

    public void broken() {
        if (world instanceof ServerWorld) {
            for (int i = 0; i < 2; i++) {
                releaseSeat(i);
            }
            bindings().clearTable(pos);
            deliver(vault.refund());
        }
        seatState.clear();
        owners[0] = owners[1] = null;
        maids[0] = maids[1] = null;
        playing = false;
        readyMask = absentMask = drawOfferMask = undoOfferMask = 0;
    }

    void join(ServerPlayerEntity player, Vec3d hitPos) {
        if (recover || player.isSpectator() || !player.isAlive() || !(world instanceof ServerWorld)) {
            return;
        }
        int existing = seatOf(player.getUuid());
        if (existing >= 0) {
            if (XiangqiSeatEntity.mount(this, existing, player)) {
                absentMask &= ~(1 << existing);
                seatState.reconcile(owners, playing ? absentMask : 0);
                sync();
            }
            return;
        }
        if (playing) {
            return;
        }
        int chosen = -1;
        double bestDist = Double.MAX_VALUE;
        for (int i = 0; i < 2; i++) {
            if (occupant(i) != null) continue;
            double d = chairPos(i).squaredDistanceTo(hitPos);
            if (d < bestDist) {
                bestDist = d;
                chosen = i;
            }
        }
        if (chosen >= 0 && XiangqiSeatEntity.mount(this, chosen, player)) {
            owners[chosen] = player.getUuid();
            seatState.recordJoin(chosen, player.getUuid());
            seatState.reconcile(owners, 0);
            sync();
        } else {
            player.sendMessage(Text.translatable("xiangqi.ballsports.full"), true);
        }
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
                absentMask |= (1 << seat);
                seatState.reconcile(owners, absentMask);
                sync();
            } else {
                owners[seat] = null;
                readyMask &= ~(1 << seat);
                int refunded = vault.refundOne(id);
                seatState.reconcile(owners, 0);
                if (refunded > 0) {
                    deliver(java.util.Collections.singletonMap(id, Integer.valueOf(refunded)));
                } else {
                    sync();
                }
            }
        }
    }

    public boolean bindMaid(int seat, UUID maidId, String name, UUID keeper) {
        if (playing || seat < 0 || seat >= 2 || maidId == null || owners[seat] != null
                || !(world instanceof ServerWorld)) {
            return false;
        }
        if (!bindings().bind(pos, seat, maidId, keeper)) {
            return false;
        }
        maids[seat] = maidId;
        maidNames[seat] = name == null ? "" : name;
        readyMask &= ~(1 << seat);
        sync();
        return true;
    }

    private void handleAction(ServerPlayerEntity player, int version, int action, int a, int b, int c, int d) {
        if (recover || !(world instanceof ServerWorld)) {
            return;
        }
        if (action == ACT_JOIN) {
            join(player, player.getPos());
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
        if (action == ACT_STOP && (playing || vault.locked())) {
            if (seat >= 0 || player.isCreative() || player.hasPermissionLevel(2)) {
                abortAndRefund();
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
                XiangqiSeats.swap(maids, from, to);
                XiangqiSeats.swapStrings(maidNames, from, to);
                readyMask = XiangqiSeats.swapBits(readyMask, from, to);
                bindings().swapSeats(pos, from, to);
                ServerWorld sw = (ServerWorld) world;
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
            if (vault.locked()) return;
            ItemStack item = player.getInventory().getStack(action - ACT_SET_STAKE_BASE);
            if (!item.isEmpty() && XiangqiVault.safe(
                    Registries.ITEM.getId(item.getItem()).toString(),
                    !item.getComponentChanges().isEmpty())) {
                stake = item.copyWithCount(1);
                sync();
            }
            return;
        }
        if (!playing && !vault.locked() && handleRuleAction(action)) {
            sync();
            return;
        }

        if (!playing) {
            if (action == ACT_READY && seat >= 0) {
                if (isReady(seat)) {
                    readyMask &= ~(1 << seat);
                    int ref = vault.refundOne(player.getUuid());
                    if (ref > 0) {
                        deliver(java.util.Collections.singletonMap(player.getUuid(), Integer.valueOf(ref)));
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
                tryStartMatch(player);
            }
            return;
        }

        // In-match actions
        if (seat < 0 || !mounted(player)) {
            return;
        }
        XiangqiSide playerSide = XiangqiSide.byId(seat);
        if (action == ACT_MOVE) {
            if (board.turn() != playerSide) return;
            XiangqiMoveEvent ev = board.applyMove(a, b, c, d, false, rules);
            if (ev != null) {
                afterMoveApplied(ev);
            }
        } else if (action == ACT_RESIGN) {
            XiangqiMoveEvent ev = board.resign(playerSide);
            if (ev != null) {
                afterMoveApplied(ev);
            }
        } else if (action == ACT_DRAW) {
            if (isMaidSeat(seat ^ 1)) {
                // Against AI: allow draw offer only when natural moves >= 20 and eval near equal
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
            if (isMaidSeat(seat ^ 1)) {
                int plies = board.turn() == playerSide ? 2 : 1;
                XiangqiMoveEvent ev = board.undoPlies(plies, playerSide);
                if (ev != null) {
                    resetTurnClocks();
                    dispatchEvent(ev);
                    sync();
                }
            } else {
                undoOfferMask |= (1 << seat);
                if (undoOfferMask == 3) {
                    int plies = board.turn() == playerSide ? 2 : 1;
                    XiangqiMoveEvent ev = board.undoPlies(plies, playerSide);
                    undoOfferMask = 0;
                    if (ev != null) {
                        resetTurnClocks();
                        dispatchEvent(ev);
                    }
                    sync();
                } else {
                    sync();
                }
            }
        }
    }

    private void removeOccupant(int target) {
        ServerWorld server = (ServerWorld) world;
        releaseSeat(target);
        if (owners[target] != null) {
            UUID kicked = owners[target];
            owners[target] = null;
            readyMask &= ~(1 << target);
            int ref = vault.refundOne(kicked);
            seatState.reconcile(owners, 0);
            if (ref > 0) deliver(java.util.Collections.singletonMap(kicked, Integer.valueOf(ref)));
            else sync();
        } else if (maids[target] != null) {
            UUID maidId = maids[target];
            maids[target] = null;
            maidNames[target] = "";
            readyMask &= ~(1 << target);
            bindings().remove(pos, maidId);
            if (maidBridge != null) maidBridge.onMaidRelease(server, maidId);
            sync();
        }
    }

    private boolean secureWager(ServerPlayerEntity player) {
        String id = Registries.ITEM.getId(stake.getItem()).toString();
        if (!XiangqiVault.safe(id, !stake.getComponentChanges().isEmpty()) || player.isCreative()) {
            return false;
        }
        int wanted = XiangqiVault.stakeAmount(rules.getStakeMultiplier());
        int totalOwned = 0;
        for (int i = 0; i < 36; i++) {
            ItemStack st = player.getInventory().getStack(i);
            if (ItemStack.areItemsAndComponentsEqual(stake, st)) {
                totalOwned += st.getCount();
            }
        }
        if (totalOwned < wanted || !vault.deposit(player.getUuid(), wanted)) {
            return false;
        }
        int rem = wanted;
        for (int i = 0; i < 36 && rem > 0; i++) {
            ItemStack st = player.getInventory().getStack(i);
            if (!ItemStack.areItemsAndComponentsEqual(stake, st)) continue;
            int take = Math.min(rem, st.getCount());
            st.decrement(take);
            rem -= take;
        }
        player.getInventory().markDirty();
        markDirty();
        return true;
    }

    private boolean handleRuleAction(int action) {
        switch (action) {
            case ACT_CYCLE_DIFFICULTY: rules.cycleMaidDifficulty(); return true;
            case ACT_CYCLE_SPEED: rules.cycleMaidSpeed(); return true;
            case ACT_TOGGLE_UNDO: rules.setUndoEnabled(!rules.isUndoEnabled()); return true;
            case ACT_TOGGLE_NATURAL_LIMIT: rules.setNaturalLimitEnabled(!rules.isNaturalLimitEnabled()); return true;
            case ACT_CYCLE_NATURAL_MOVES: rules.cycleNaturalLimitMoves(); return true;
            case ACT_TOGGLE_PERPETUAL_CHECK: rules.setPerpetualCheckLoss(!rules.isPerpetualCheckLoss()); return true;
            case ACT_CYCLE_TURN_TIME: rules.cycleTurnTimeSeconds(); return true;
            case ACT_TOGGLE_SWAP_SIDES: rules.setSwapSides(!rules.isSwapSides()); return true;
            case ACT_TOGGLE_WAGERING: rules.setWagering(!rules.isWagering()); return true;
            case ACT_CYCLE_MULTIPLIER: rules.cycleStakeMultiplier(); return true;
            case ACT_TOGGLE_SOUNDS: rules.setSounds(!rules.isSounds()); return true;
            case ACT_TOGGLE_VOICES: rules.setVoices(!rules.isVoices()); return true;
            default: return false;
        }
    }

    private void tryStartMatch(ServerPlayerEntity requester) {
        int humanCount = 0;
        for (int i = 0; i < 2; i++) {
            if (occupant(i) == null) {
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
        if (rules.isSwapSides()) {
            XiangqiSeats.swap(owners, 0, 1);
            XiangqiSeats.swap(maids, 0, 1);
            XiangqiSeats.swapStrings(maidNames, 0, 1);
            bindings().swapSeats(pos, 0, 1);
            ServerWorld sw = (ServerWorld) world;
            if (occupant(0) != null) XiangqiSeatEntity.relocate(this, 0, sw.getEntity(occupant(0)));
            if (occupant(1) != null) XiangqiSeatEntity.relocate(this, 1, sw.getEntity(occupant(1)));
            rules.setSwapSides(false);
        }
        if (rules.isWagering() && !vault.start(humanCount)) {
            requester.sendMessage(Text.translatable("xiangqi.ballsports.deposit_failed"), true);
            return;
        }
        board.resetStandard();
        playing = true;
        readyMask = absentMask = drawOfferMask = undoOfferMask = 0;
        resetTurnClocks();
        dispatchEvent(XiangqiMoveEvent.simple(XiangqiMoveEvent.Type.START, XiangqiSide.RED, null, "start"));
        sync();
    }

    private void afterMoveApplied(XiangqiMoveEvent ev) {
        drawOfferMask = 0;
        undoOfferMask = 0;
        if (rules.isSounds() && world != null) {
            world.playSound(null, pos,
                    ev.hasTag(XiangqiMoveEvent.Type.CAPTURE)
                            ? SoundEvents.BLOCK_WOOD_PLACE
                            : SoundEvents.BLOCK_BAMBOO_WOOD_PLACE,
                    SoundCategory.BLOCKS, 0.72F,
                    ev.hasTag(XiangqiMoveEvent.Type.CHECK) ? 1.35F : 1.05F);
        }
        dispatchEvent(ev);
        if (!board.isOngoing()) {
            playing = false;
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

    private void resetTurnClocks() {
        if (world == null) return;
        long now = world.getTime();
        int sec = rules.getTurnTimeSeconds();
        turnDeadlineTick = sec > 0 ? now + sec * 20L : 0L;
        int activeSeat = board.turn().id;
        aiThinkAtTick = isMaidSeat(activeSeat) ? now + rules.maidSpeed().delayTicks(RANDOM) : 0L;
    }

    private void dispatchEvent(XiangqiMoveEvent ev) {
        if (eventListener != null && ev != null) {
            eventListener.onMoveEvent(this, ev);
        }
    }

    private void abortAndRefund() {
        playing = false;
        readyMask = absentMask = drawOfferMask = undoOfferMask = 0;
        turnDeadlineTick = 0L;
        aiThinkAtTick = 0L;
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

    public static void serverTick(World world, BlockPos pos, BlockState state, XiangqiTableBlockEntity table) {
        if (!(world instanceof ServerWorld)) {
            return;
        }
        if (table.firstTick) {
            XiangqiTableBlock.placeParts(world, pos);
            table.firstTick = false;
        }
        if (table.recover) {
            table.recover = false;
            table.abortAndRefund();
            return;
        }
        if (!table.playing || !table.board.isOngoing()) {
            return;
        }
        long now = world.getTime();
        int activeSeat = table.board.turn().id;
        if (table.isMaidSeat(activeSeat) && table.aiThinkAtTick > 0L && now >= table.aiThinkAtTick) {
            XiangqiAi.SearchResult res = XiangqiAi.search(table.board, table.rules.maidDifficulty(), RANDOM);
            if (res != null) {
                XiangqiMoveEvent ev = table.board.applyMove(
                        res.fromCol, res.fromRow, res.toCol, res.toRow, res.goodMove, table.rules);
                if (ev != null) {
                    table.afterMoveApplied(ev);
                    return;
                }
            }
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
            world.updateListeners(pos, getCachedState(), getCachedState(), 3);
        }
    }

    @Override
    protected void writeNbt(NbtCompound tag, RegistryWrapper.WrapperLookup lookup) {
        super.writeNbt(tag, lookup);
        rules.write(tag);
        board.writeNbt(tag);
        vault.write(tag);
        tag.put("xqStake", stake.encode(lookup));
        tag.putBoolean("xqPlaying", playing);
        tag.putInt("xqReady", readyMask);
        for (int i = 0; i < 2; i++) {
            if (owners[i] != null) tag.putUuid("xqOwner" + i, owners[i]);
            if (maids[i] != null) tag.putUuid("xqMaid" + i, maids[i]);
            if (maidNames[i] != null && !maidNames[i].isEmpty()) tag.putString("xqMaidName" + i, maidNames[i]);
        }
        if (seatState.host() != null) tag.putUuid("xqHost", seatState.host());
    }

    @Override
    protected void readNbt(NbtCompound tag, RegistryWrapper.WrapperLookup lookup) {
        super.readNbt(tag, lookup);
        rules.read(tag);
        board.readNbt(tag);
        vault.read(tag);
        if (tag.contains("xqStake")) {
            ItemStack.fromNbt(lookup, tag.getCompound("xqStake")).ifPresent(s -> stake = s);
        }
        boolean wasPlaying = tag.getBoolean("xqPlaying");
        playing = false;
        recover = wasPlaying || vault.locked();
        readyMask = tag.getInt("xqReady");
        for (int i = 0; i < 2; i++) {
            owners[i] = tag.containsUuid("xqOwner" + i) ? tag.getUuid("xqOwner" + i) : null;
            maids[i] = tag.containsUuid("xqMaid" + i) ? tag.getUuid("xqMaid" + i) : null;
            maidNames[i] = tag.contains("xqMaidName" + i) ? tag.getString("xqMaidName" + i) : "";
        }
        seatState.setHost(tag.containsUuid("xqHost") ? tag.getUuid("xqHost") : null);
    }

    @Override
    public NbtCompound toInitialChunkDataNbt(RegistryWrapper.WrapperLookup lookup) {
        NbtCompound tag = new NbtCompound();
        rules.write(tag);
        board.writeNbt(tag);
        tag.putBoolean("xqPlaying", playing);
        tag.putInt("xqReady", readyMask);
        tag.putInt("xqRevision", revision);
        return tag;
    }

    @Override
    public Packet<ClientPlayPacketListener> toUpdatePacket() {
        return BlockEntityUpdateS2CPacket.create(this);
    }
}
