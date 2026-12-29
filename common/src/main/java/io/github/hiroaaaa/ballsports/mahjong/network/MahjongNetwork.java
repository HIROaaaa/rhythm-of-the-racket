package io.github.hiroaaaa.ballsports.mahjong.network;

import io.github.hiroaaaa.ballsports.BallSportsMod;
import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;
import io.github.hiroaaaa.ballsports.mahjong.world.MahjongTableBlockEntity;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * 麻将专用网络通道注册、分发与客户端视图缓存。
 */
public final class MahjongNetwork {

    public static final Identifier MAHJONG_ACTION_CHANNEL = BallSportsMod.id("mahjong_action");
    public static final Identifier MAHJONG_SYNC_CHANNEL = BallSportsMod.id("mahjong_table_sync");
    public static final double SYNC_RANGE = 48.0D;
    private static final double SYNC_RANGE_SQ = SYNC_RANGE * SYNC_RANGE;

    private static final Map<BlockPos, MahjongClientView> CLIENT_VIEWS = new ConcurrentHashMap<BlockPos, MahjongClientView>();
    private static volatile Consumer<MahjongClientView> clientScreenOpener;
    private static volatile Consumer<MahjongClientView> clientSyncListener;

    private MahjongNetwork() {
    }

    public static void setClientScreenOpener(Consumer<MahjongClientView> opener) {
        clientScreenOpener = opener;
    }

    public static void setClientSyncListener(Consumer<MahjongClientView> listener) {
        clientSyncListener = listener;
    }

    public static void registerCommon() {
        BallSportsServices.PLATFORM.registerC2S(MAHJONG_ACTION_CHANNEL, (server, player, buf) -> {
            C2SMahjongActionPacket pkt = C2SMahjongActionPacket.read(buf);
            server.execute(() -> {
                if (player == null || !player.isAlive() || player.isRemoved() || player.isSpectator()) {
                    return;
                }
                BlockPos pos = pkt.getTablePos();
                if (player.getWorld().isChunkLoaded(pos)
                    && player.squaredDistanceTo(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) <= SYNC_RANGE_SQ) {
                    BlockEntity be = player.getWorld().getBlockEntity(pos);
                    if (be instanceof MahjongTableBlockEntity) {
                        ((MahjongTableBlockEntity) be).handleClientAction(player, pkt);
                    }
                }
            });
        });
    }

    public static void onClientSyncReceived(MahjongClientView view, boolean openScreen) {
        if (view == null) {
            return;
        }
        CLIENT_VIEWS.put(view.getTablePos(), view);
        if (clientSyncListener != null) {
            clientSyncListener.accept(view);
        }
        if (openScreen && clientScreenOpener != null && (!view.waiting.isEmpty() || view.selectionTicks() == 0 || view.getViewerSeat() < 0)) {
            clientScreenOpener.accept(view);
        }
    }

    public static void clearClientCache() {
        CLIENT_VIEWS.clear();
    }

    public static MahjongClientView getClientView(BlockPos pos) {
        return CLIENT_VIEWS.get(pos);
    }

    public static void sendToServer(C2SMahjongActionPacket pkt) {
        BallSportsServices.PLATFORM.sendToServer(MAHJONG_ACTION_CHANNEL, pkt::write);
    }

    public static void broadcastTableSync(MahjongTableBlockEntity table) {
        if (table == null || !(table.getWorld() instanceof ServerWorld)) {
            return;
        }
        ServerWorld sw = (ServerWorld) table.getWorld();
        BlockPos pos = table.getPos();
        for (ServerPlayerEntity player : sw.getChunkManager().threadedAnvilChunkStorage.getPlayersWatchingChunk(
                new net.minecraft.util.math.ChunkPos(pos), false)) {
            if (player.squaredDistanceTo(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) <= SYNC_RANGE_SQ) {
                sendSyncToPlayer(table, player, false);
            }
        }
    }

    public static void sendSyncToPlayer(MahjongTableBlockEntity table, ServerPlayerEntity player, boolean openScreen) {
        if (table == null || player == null || player.isDisconnected()) {
            return;
        }
        if (!BallSportsServices.PLATFORM.canSendToPlayer(player, MAHJONG_SYNC_CHANNEL)) {
            return;
        }
        int viewerSeat = table.findSeatOf(player.getUuid());
        boolean[] occupied = new boolean[4];
        boolean[] isHuman = new boolean[4];
        String[] names = new String[4];
        for (int s = 0; s < 4; s++) {
            occupied[s] = table.isSeatOccupied(s);
            isHuman[s] = table.isSeatHuman(s);
            names[s] = table.getSeatDisplayName(s);
        }
        java.util.List<io.github.hiroaaaa.ballsports.mahjong.core.wagering.WageringItemEntry> viewerDebts =
            (player.getServer() != null)
                ? io.github.hiroaaaa.ballsports.mahjong.world.MahjongLoanState.get(player.getServer()).getDebts(player.getUuid())
                : java.util.Collections.emptyList();
        S2CMahjongTableSyncPacket pkt = S2CMahjongTableSyncPacket.createForSeat(
            table.getPos(),
            table.getGame(),
            viewerSeat,
            table.getHkMinFan(),
            table.getAiDifficulty().name(),
            occupied,
            isHuman,
            names,
            table.getRiichiDiscardIndices(),
            table.getHoveredHandIndices(),
            table.getSeatTenpaiFlags(),
            table.getAnimState(),
            table.getAnimElapsedTicks(),
            table.getAnimDurationTicks(),
            table.getDice1(),
            table.getDice2(),
            table.getAnimTriggerSeat(),
            table.getActionEventSeq(),
            table.getLastEventTypeOrdinal(),
            table.getPublicNoticeSeq(),
            table.getPublicNoticeKind(),
            table.getPublicNoticeSeat(),
            table.getPrivateNoticeSeqFor(viewerSeat),
            table.getPrivateNoticeKindFor(viewerSeat),
            table.getWageringSession(),
            table.getLastWageringBanner(),
            viewerDebts,
            openScreen
        );
        pkt.getView().waiting = table.pause.waiting();
        if (pkt.getView().selectionTicks() > 0) pkt.getView().selectionHost = table.canControlTable(player)
                || table.pause.paused() && viewerSeat >= 0;
        int sentVersion = table.getSyncStateVersion();
        BallSportsServices.PLATFORM.sendToPlayer(player, MAHJONG_SYNC_CHANNEL, pkt::write);
        table.markPlayerSynced(player.getUuid(), sentVersion);
    }

    public static void pruneDistantClientViews(double px, double pz) {
        if (CLIENT_VIEWS.isEmpty()) {
            return;
        }
        CLIENT_VIEWS.entrySet().removeIf(e -> {
            BlockPos p = e.getKey();
            double dx = (p.getX() + 0.5) - px;
            double dz = (p.getZ() + 0.5) - pz;
            return (dx * dx + dz * dz) > (72.0D * 72.0D);
        });
    }
}
