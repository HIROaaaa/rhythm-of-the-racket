package io.github.hiroaaaa.ballsports.mahjong.client;

import io.github.hiroaaaa.ballsports.core.client.TableSeatAccess;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.MahjongMode;
import io.github.hiroaaaa.ballsports.core.client.TableTopDownCamera;
import io.github.hiroaaaa.ballsports.mahjong.core.algo.UkeireHelper;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.GamePhase;
import io.github.hiroaaaa.ballsports.mahjong.core.skill.MahjongSkillState;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.rules.McrRule;
import io.github.hiroaaaa.ballsports.mahjong.core.model.ActionType;
import io.github.hiroaaaa.ballsports.mahjong.core.model.MahjongTile;
import io.github.hiroaaaa.ballsports.mahjong.core.model.Meld;
import io.github.hiroaaaa.ballsports.mahjong.core.model.MeldType;
import io.github.hiroaaaa.ballsports.mahjong.core.model.PlayerAction;
import io.github.hiroaaaa.ballsports.mahjong.network.C2SMahjongActionPacket;
import io.github.hiroaaaa.ballsports.mahjong.network.MahjongClientView;
import io.github.hiroaaaa.ballsports.mahjong.network.MahjongNetwork;
import io.github.hiroaaaa.ballsports.mahjong.world.MahjongSeatEntity;
import io.github.hiroaaaa.ballsports.mahjong.world.MahjongTableLayout;
import io.github.hiroaaaa.ballsports.mahjong.world.TableAnimState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 3D 准心直接选牌、联机槽位同步与全规则按需听牌/立直控制器：
 * - 实时射线拾取本地立牌/中央骰盘，节流向服务端同步悬停槽位索引（-1..13，绝不传牌面 ID）；
 * - 右键交互触发主手挥手动画与原版点击音效；
 * - 四套规则全部支持听牌/立直弹窗入口与实时听牌牌对预览。
 */
public final class MahjongCrosshairController {

    public static final class TenpaiPreview {
        private final List<Integer> waitTiles;
        private final List<Integer> remainingCounts;
        private final List<Boolean> tsumoOnlyFlags;
        private final boolean furitenRisk;

        public TenpaiPreview(List<Integer> waitTiles, List<Integer> remainingCounts, boolean furitenRisk) {
            this(waitTiles, remainingCounts, Collections.<Boolean>emptyList(), furitenRisk);
        }

        public TenpaiPreview(List<Integer> waitTiles,
                             List<Integer> remainingCounts,
                             List<Boolean> tsumoOnlyFlags,
                             boolean furitenRisk) {
            this.waitTiles = Collections.unmodifiableList(waitTiles);
            this.remainingCounts = Collections.unmodifiableList(remainingCounts);
            List<Boolean> flags = new ArrayList<Boolean>(waitTiles.size());
            for (int i = 0; i < waitTiles.size(); i++) {
                boolean tOnly = tsumoOnlyFlags != null && i < tsumoOnlyFlags.size()
                    && Boolean.TRUE.equals(tsumoOnlyFlags.get(i));
                flags.add(Boolean.valueOf(tOnly));
            }
            this.tsumoOnlyFlags = Collections.unmodifiableList(flags);
            this.furitenRisk = furitenRisk;
        }

        public List<Integer> getWaitTiles() { return waitTiles; }
        public List<Integer> getRemainingCounts() { return remainingCounts; }
        public List<Boolean> getTsumoOnlyFlags() { return tsumoOnlyFlags; }
        public boolean isWaitTsumoOnly(int index) {
            return index >= 0 && index < tsumoOnlyFlags.size() && Boolean.TRUE.equals(tsumoOnlyFlags.get(index));
        }
        public boolean hasAnyTsumoOnlyWait() {
            for (int i = 0; i < tsumoOnlyFlags.size(); i++) {
                if (Boolean.TRUE.equals(tsumoOnlyFlags.get(i))) {
                    return true;
                }
            }
            return false;
        }
        public boolean areAllWaitsTsumoOnly() {
            if (waitTiles.isEmpty()) {
                return false;
            }
            for (int i = 0; i < waitTiles.size(); i++) {
                if (!isWaitTsumoOnly(i)) {
                    return false;
                }
            }
            return true;
        }
        public boolean isFuritenRisk() { return furitenRisk; }
    }

    public static final class TenpaiCutCandidate {
        private final int cutTile;
        private final TenpaiPreview preview;
        private final PlayerAction riichiAction;
        private final PlayerAction discardAction;

        public TenpaiCutCandidate(int cutTile,
                                  TenpaiPreview preview,
                                  PlayerAction riichiAction,
                                  PlayerAction discardAction) {
            this.cutTile = cutTile;
            this.preview = preview;
            this.riichiAction = riichiAction;
            this.discardAction = discardAction;
        }

        public int getCutTile() { return cutTile; }
        public TenpaiPreview getPreview() { return preview; }
        public PlayerAction getRiichiAction() { return riichiAction; }
        public PlayerAction getDiscardAction() { return discardAction; }
    }

    public static KeyBinding keyMahjongAutoDiscard;

    private static BlockPos activeTablePos;
    private static MahjongTableLayout.RaycastHit currentHit = MahjongTableLayout.RaycastHit.none();
    private static int hoveredTileId = -1;
    private static int hoveredCacheTileId = -999;
    private static int hoveredCacheSeq = -1;
    private static TenpaiPreview cachedTenpai;

    private static final List<Integer> SELECTED_EXCHANGE_SLOTS = new ArrayList<Integer>();
    private static boolean pendingRiichiMode = false;
    private static boolean rightClickLatch = false;
    private static boolean manualPopupRequested = false;
    private static String dismissedPromptKey = "";
    private static String lastOfferedTenpaiSig = "";
    private static int uiHoveredDiscardTileId = -1;
    private static int lastSyncedHoverSlot = -1;
    private static long lastHoverSyncMs = 0L;
    private static BlockPos noticeTablePos;
    private static int lastPublicNoticeSeq = -1;
    private static int lastPrivateNoticeSeq = -1;
    private static String noticeToastText = "";
    private static int noticeToastColor = 0xFFFFE588;
    private static long noticeToastExpireMs = 0L;

    private MahjongCrosshairController() {
    }

    public static void reset() {
        SpiritFeedback.reset();
        activeTablePos = null;
        currentHit = MahjongTableLayout.RaycastHit.none();
        hoveredTileId = -1;
        hoveredCacheTileId = -999;
        hoveredCacheSeq = -1;
        cachedTenpai = null;
        SELECTED_EXCHANGE_SLOTS.clear();
        pendingRiichiMode = false;
        rightClickLatch = false;
        manualPopupRequested = false;
        dismissedPromptKey = "";
        lastOfferedTenpaiSig = "";
        uiHoveredDiscardTileId = -1;
        lastSyncedHoverSlot = -1;
        lastHoverSyncMs = 0L;
        noticeTablePos = null;
        lastPublicNoticeSeq = -1;
        lastPrivateNoticeSeq = -1;
        noticeToastText = "";
        noticeToastExpireMs = 0L;
    }

    public static String getActiveNoticeToast() {
        if (noticeToastText == null || noticeToastText.isEmpty() || System.currentTimeMillis() > noticeToastExpireMs) {
            return "";
        }
        return noticeToastText;
    }

    public static int getActiveNoticeToastColor() {
        return noticeToastColor;
    }

    public static BlockPos getActiveTablePos() {
        return activeTablePos;
    }

    public static MahjongTableLayout.RaycastHit getCurrentHit() {
        return currentHit;
    }

    public static int getHoveredTileId() {
        return hoveredTileId;
    }

    /**
     * Returns the canonical tile ID currently selected or hovered by the local seated player,
     * used only for highlighting matching public river and face-up open meld tiles.
     */
    public static int getSelectedHighlightTileId(BlockPos pos, MahjongClientView view) {
        if (pos == null || view == null || !pos.equals(activeTablePos)) {
            return -1;
        }
        int viewerSeat = view.getViewerSeat();
        GamePhase phase = view.getPhase();
        if (viewerSeat < 0 || viewerSeat >= 4
                || phase == GamePhase.INIT
                || phase == GamePhase.AGARI
                || phase == GamePhase.RYUKYOKU
                || view.getAnimState().isAnimatingStart()) {
            return -1;
        }
        if (hoveredTileId >= 0) {
            return hoveredTileId;
        }
        if (uiHoveredDiscardTileId >= 0) {
            return uiHoveredDiscardTileId;
        }
        if (phase == GamePhase.EXCHANGE && !SELECTED_EXCHANGE_SLOTS.isEmpty()) {
            int lastSlot = SELECTED_EXCHANGE_SLOTS.get(SELECTED_EXCHANGE_SLOTS.size() - 1).intValue();
            List<Integer> closed = view.getClosedTiles(viewerSeat);
            if (lastSlot >= 0 && lastSlot < closed.size()) {
                return closed.get(lastSlot).intValue();
            }
            if (view.hasDrawnTile(viewerSeat) && lastSlot == closed.size()) {
                return view.getDrawnTile(viewerSeat);
            }
        }
        return -1;
    }

    public static boolean isPendingRiichiMode() {
        return pendingRiichiMode;
    }

    public static void setPendingRiichiMode(boolean pending) {
        pendingRiichiMode = pending;
    }

    public static List<Integer> getSelectedExchangeSlots() {
        return SELECTED_EXCHANGE_SLOTS;
    }

    public static void clearManualPopupRequest() {
        manualPopupRequested = false;
    }

    public static boolean isAutoDiscardControlAvailable(MahjongClientView view) {
        if (view == null || view.getAnimState().isAnimatingStart() || view.isWageringWindowActive()) {
            return false;
        }
        if (view.isViewerFolded()) {
            return false;
        }
        int seat = view.getViewerSeat();
        if (seat < 0 || seat >= 4 || view.isWon(seat)) {
            return false;
        }
        GamePhase phase = view.getPhase();
        if (phase != GamePhase.DRAW && phase != GamePhase.DISCARD && phase != GamePhase.WAIT_ACTION) {
            return false;
        }
        return view.isViewerAutoDiscard() || view.isViewerAutoDiscardEligible();
    }

    public static void markPromptDismissed(String key, String tenpaiSig) {
        dismissedPromptKey = key == null ? "" : key;
        if (tenpaiSig != null && !tenpaiSig.isEmpty()) {
            lastOfferedTenpaiSig = tenpaiSig;
        }
    }

    public static void setUiHoveredDiscardTile(int tileId) {
        uiHoveredDiscardTileId = tileId;
    }

    public static int getUiHoveredDiscardTile() {
        return uiHoveredDiscardTileId;
    }

    public static boolean isConsoleHovered(BlockPos pos) {
        return activeTablePos != null && activeTablePos.equals(pos)
            && currentHit.getKind() == MahjongTableLayout.HitKind.CENTER_CONSOLE;
    }

    public static boolean isTileHovered(BlockPos pos, int handSlotIndex, boolean isDrawn) {
        if (activeTablePos == null || !activeTablePos.equals(pos)) {
            return false;
        }
        if (isDrawn) {
            return currentHit.getKind() == MahjongTableLayout.HitKind.DRAWN_TILE;
        }
        return currentHit.getKind() == MahjongTableLayout.HitKind.CLOSED_TILE
            && currentHit.getHandIndex() == handSlotIndex;
    }

    public static boolean isExchangeSelected(BlockPos pos, int handSlotIndex, boolean isDrawn) {
        if (activeTablePos == null || !activeTablePos.equals(pos) || SELECTED_EXCHANGE_SLOTS.isEmpty()) {
            return false;
        }
        MahjongClientView view = MahjongNetwork.getClientView(pos);
        if (view == null || view.getPhase() != GamePhase.EXCHANGE) {
            return false;
        }
        int slot = isDrawn ? view.getClosedCount(view.getViewerSeat()) : handSlotIndex;
        return SELECTED_EXCHANGE_SLOTS.contains(Integer.valueOf(slot));
    }

    public static void onClientTick(MinecraftClient mc) {
        if (mc == null || mc.player == null) {
            reset();
            return;
        }
        if (!mc.options.useKey.isPressed()) {
            rightClickLatch = false;
        }
        if (TableSeatAccess.mahjong(mc) == null) {
            if (activeTablePos != null) {
                reset();
            }
            return;
        }
        MahjongSeatEntity seatEnt = (MahjongSeatEntity) mc.player.getVehicle();
        BlockPos tablePos = seatEnt.getTablePos();
        if (!tablePos.equals(activeTablePos)) {
            SELECTED_EXCHANGE_SLOTS.clear();
            pendingRiichiMode = false;
            manualPopupRequested = false;
            dismissedPromptKey = "";
            lastOfferedTenpaiSig = "";
            hoveredCacheSeq = -1;
            uiHoveredDiscardTileId = -1;
            lastSyncedHoverSlot = -1;
        }
        activeTablePos = tablePos;

        MahjongClientView view = MahjongNetwork.getClientView(tablePos);
        if (view == null) {
            currentHit = MahjongTableLayout.RaycastHit.none();
            hoveredTileId = -1;
            return;
        }
        if (!view.waiting.isEmpty()) return;
        if (view.getPhase() != GamePhase.EXCHANGE && !SELECTED_EXCHANGE_SLOTS.isEmpty()) {
            SELECTED_EXCHANGE_SLOTS.clear();
        }
        if (pendingRiichiMode && (view.getPhase() != GamePhase.DISCARD || !hasLegalActionType(view, ActionType.RIICHI))) {
            pendingRiichiMode = false;
        }

        if (mc.currentScreen == null && manualPopupRequested) {
            manualPopupRequested = false;
        }
        if (mc.currentScreen == null && io.github.hiroaaaa.ballsports.xiangqi.client.XiangqiCrosshairController.keyOpenMenu != null) {
            while (io.github.hiroaaaa.ballsports.xiangqi.client.XiangqiCrosshairController.keyOpenMenu.wasPressed()) {
                mc.setScreen(new MahjongConfigScreen(tablePos));
            }
        }
        while (keyMahjongAutoDiscard != null && keyMahjongAutoDiscard.wasPressed()) {
            if (mc.currentScreen == null && isAutoDiscardControlAvailable(view)) {
                mc.player.playSound(SoundEvents.UI_BUTTON_CLICK.value(), 0.65F, 1.15F);
                MahjongNetwork.sendToServer(C2SMahjongActionPacket.toggleAutoDiscard(tablePos));
            }
        }

        refreshHover(mc, 1.0F);
        syncHoveredSlotThrottled(tablePos, view);
        maybeAutoOpenActionPopup(mc, view);
    }

    private static void syncHoveredSlotThrottled(BlockPos tablePos, MahjongClientView view) {
        int seat = view.getViewerSeat();
        if (seat < 0 || seat >= 4 || view.getPhase() == GamePhase.INIT || view.getAnimState().isAnimatingStart()) {
            return;
        }
        int effectiveSlot = -1;
        if (uiHoveredDiscardTileId >= 0) {
            effectiveSlot = findSlotForTileId(view, seat, uiHoveredDiscardTileId);
        } else if (currentHit.getKind() == MahjongTableLayout.HitKind.CLOSED_TILE) {
            effectiveSlot = currentHit.getHandIndex();
        } else if (currentHit.getKind() == MahjongTableLayout.HitKind.DRAWN_TILE) {
            effectiveSlot = view.getClosedTiles(seat).size();
        }

        if (effectiveSlot < -1 || effectiveSlot > 13) {
            effectiveSlot = -1;
        }
        if (effectiveSlot != lastSyncedHoverSlot) {
            long now = System.currentTimeMillis();
            if (now - lastHoverSyncMs >= 100L) {
                lastSyncedHoverSlot = effectiveSlot;
                lastHoverSyncMs = now;
                MahjongNetwork.sendToServer(C2SMahjongActionPacket.hoverTile(tablePos, effectiveSlot));
            }
        }
    }

    private static int findSlotForTileId(MahjongClientView view, int seat, int tileId) {
        List<Integer> closed = view.getClosedTiles(seat);
        for (int i = 0; i < closed.size(); i++) {
            if (closed.get(i) == tileId) {
                return i;
            }
        }
        if (view.hasDrawnTile(seat) && view.getDrawnTile(seat) == tileId) {
            return closed.size();
        }
        return -1;
    }

    public static void onSyncReceived(MahjongClientView view) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc == null || mc.player == null || view == null) {
            return;
        }
        MahjongNetwork.pruneDistantClientViews(mc.player.getX(), mc.player.getZ());
        handleNoticeAudioAndBanner(mc, view);
        if (TableSeatAccess.mahjong(mc) == null) {
            return;
        }
        BlockPos seatedPos = ((MahjongSeatEntity) mc.player.getVehicle()).getTablePos();
        if (!seatedPos.equals(view.getTablePos())) {
            return;
        }
        maybeAutoOpenActionPopup(mc, view);
    }

    private static void handleNoticeAudioAndBanner(MinecraftClient mc, MahjongClientView view) {
        BlockPos tablePos = view.getTablePos();
        if (noticeTablePos == null || !noticeTablePos.equals(tablePos)) {
            noticeTablePos = tablePos;
            lastPublicNoticeSeq = view.getPublicNoticeSeq();
            lastPrivateNoticeSeq = view.getPrivateNoticeSeq();
            return;
        }
        boolean seated = (mc.player.getVehicle() instanceof MahjongSeatEntity)
            && tablePos.equals(((MahjongSeatEntity) mc.player.getVehicle()).getTablePos());
        int viewerSeat = view.getViewerSeat();
        boolean isSichuan = "sichuan".equals(view.getRuleId());

        int pubSeq = view.getPublicNoticeSeq();
        if (pubSeq != lastPublicNoticeSeq) {
            lastPublicNoticeSeq = pubSeq;
            int pubKind = view.getPublicNoticeKind();
            int pubSeat = view.getPublicNoticeSeat();
            if (pubKind == MahjongClientView.NOTICE_RIICHI && pubSeat >= 0 && pubSeat < 4) {
                mc.getSoundManager().play(PositionedSoundInstance.master(SoundEvents.BLOCK_NOTE_BLOCK_PLING.value(), 1.50F, 1.00F));
                mc.getSoundManager().play(PositionedSoundInstance.master(SoundEvents.ENTITY_EXPERIENCE_ORB_PICKUP, 1.35F, 0.72F));
                String seatTag = seatShortDisplay(view, pubSeat);
                String msg = Text.translatable("message.ballsports.mahjong.notice_riichi", seatTag).getString();
                showNoticeBanner(mc, seated, msg, 0xFFFFD868);
            } else if (pubKind == MahjongClientView.NOTICE_TENPAI_FIRST && pubSeat >= 0 && pubSeat < 4) {
                if (pubSeat == viewerSeat) {
                    mc.getSoundManager().play(PositionedSoundInstance.master(SoundEvents.BLOCK_NOTE_BLOCK_CHIME.value(), 1.26F, 0.90F));
                    mc.getSoundManager().play(PositionedSoundInstance.master(SoundEvents.ENTITY_EXPERIENCE_ORB_PICKUP, 1.48F, 0.65F));
                    String key;
                    if (!view.isAllowTenpaiChange()) {
                        key = "message.ballsports.mahjong.notice_self_tenpai_locked";
                    } else {
                        key = isSichuan
                            ? "message.ballsports.mahjong.notice_self_tenpai_sichuan"
                            : "message.ballsports.mahjong.notice_self_tenpai";
                    }
                    showNoticeBanner(mc, seated, Text.translatable(key).getString(), 0xFF8BEEC4);
                } else {
                    mc.getSoundManager().play(PositionedSoundInstance.master(SoundEvents.BLOCK_NOTE_BLOCK_BELL.value(), 1.18F, 0.85F));
                    mc.getSoundManager().play(PositionedSoundInstance.master(SoundEvents.BLOCK_NOTE_BLOCK_CHIME.value(), 0.95F, 0.45F));
                    String seatTag = seatShortDisplay(view, pubSeat);
                    String key = isSichuan
                        ? "message.ballsports.mahjong.notice_opp_tenpai_sichuan"
                        : "message.ballsports.mahjong.notice_opp_tenpai";
                    showNoticeBanner(mc, seated, Text.translatable(key, seatTag).getString(), 0xFFFFC978);
                }
            }
        }

        int privSeq = view.getPrivateNoticeSeq();
        if (privSeq != lastPrivateNoticeSeq) {
            lastPrivateNoticeSeq = privSeq;
            int privKind = view.getPrivateNoticeKind();
            if (privKind == MahjongClientView.NOTICE_DAMATEN) {
                mc.getSoundManager().play(PositionedSoundInstance.master(SoundEvents.BLOCK_NOTE_BLOCK_CHIME.value(), 1.05F, 0.45F));
                showNoticeBanner(mc, seated, Text.translatable("message.ballsports.mahjong.notice_self_damaten").getString(), 0xFF9CE8C8);
            } else if (privKind == MahjongClientView.NOTICE_WAIT_SWITCH) {
                mc.getSoundManager().play(PositionedSoundInstance.master(SoundEvents.BLOCK_NOTE_BLOCK_CHIME.value(), 1.58F, 0.68F));
                mc.getSoundManager().play(PositionedSoundInstance.master(SoundEvents.UI_BUTTON_CLICK.value(), 1.42F, 0.35F));
                showNoticeBanner(mc, seated, Text.translatable("message.ballsports.mahjong.notice_wait_switched").getString(), 0xFF8CE8FF);
            }
        }
    }

    private static void showNoticeBanner(MinecraftClient mc, boolean seated, String msg, int color) {
        noticeToastText = msg;
        noticeToastColor = color;
        noticeToastExpireMs = System.currentTimeMillis() + 3000L;
        if (!seated && mc.inGameHud != null) {
            mc.inGameHud.setOverlayMessage(Text.literal(msg), false);
        }
    }

    private static String seatShortDisplay(MahjongClientView view, int seat) {
        String name = view.getSeatName(seat);
        if (name != null && !name.isEmpty()) {
            return name;
        }
        String[] winds = {"东家", "南家", "西家", "北家"};
        int windIdx = view.getPhase() != GamePhase.INIT
            ? ((seat - view.getDealerSeat() + 4) & 3)
            : (seat & 3);
        return winds[windIdx];
    }

    public static void refreshHover(MinecraftClient mc, float tickDelta) {
        if (mc == null || mc.player == null || TableSeatAccess.mahjong(mc) == null) {
            currentHit = MahjongTableLayout.RaycastHit.none();
            hoveredTileId = -1;
            return;
        }
        MahjongSeatEntity seatEnt = (MahjongSeatEntity) mc.player.getVehicle();
        BlockPos pos = seatEnt.getTablePos();
        activeTablePos = pos;

        MahjongClientView view = MahjongNetwork.getClientView(pos);
        if (view == null) {
            currentHit = MahjongTableLayout.RaycastHit.none();
            hoveredTileId = -1;
            return;
        }
        int viewerSeat = view.getViewerSeat();
        if (viewerSeat < 0 || viewerSeat >= 4) {
            viewerSeat = seatEnt.getSeatIndex();
        }
        TableAnimState animState = view.getAnimState();
        if (animState.isAnimatingStart()) {
            currentHit = MahjongTableLayout.RaycastHit.none();
            hoveredTileId = -1;
            return;
        }

        Vec3d eye;
        Vec3d dir;
        if (TableTopDownCamera.isTopDownOrBlending()) {
            eye = TableTopDownCamera.getActiveAimOrigin(mc, tickDelta);
            dir = TableTopDownCamera.getActiveAimDirection(mc, tickDelta);
        } else {
            eye = mc.player.getCameraPosVec(tickDelta);
            dir = mc.player.getRotationVec(tickDelta);
        }
        int closedCount = view.getPhase() == GamePhase.INIT ? 0 : view.getClosedTiles(viewerSeat).size();
        boolean hasDrawn = view.getPhase() != GamePhase.INIT && view.hasDrawnTile(viewerSeat);
        float handShiftX = MahjongTableLayout.computeHandShiftX(closedCount, hasDrawn, view.getMeldLayout(viewerSeat));
        boolean allowConsole = (view.getPhase() == GamePhase.INIT
            || view.getPhase() == GamePhase.AGARI
            || view.getPhase() == GamePhase.RYUKYOKU
            || view.getPhase() == GamePhase.DISCARD
            || view.getPhase() == GamePhase.WAIT_ACTION
            || isAutoDiscardControlAvailable(view)
            || (view.isWageringWindowActive() && view.needsViewerWager()));

        currentHit = MahjongTableLayout.raycastTableTarget(
            pos.getX() + 0.5D, pos.getY(), pos.getZ() + 0.5D,
            viewerSeat,
            eye.x, eye.y, eye.z,
            dir.x, dir.y, dir.z,
            closedCount, hasDrawn, handShiftX, allowConsole
        );

        hoveredTileId = resolveHoveredTileId(view, viewerSeat, currentHit);
        if (hoveredTileId != hoveredCacheTileId || view.getActionEventSeq() != hoveredCacheSeq) {
            hoveredCacheTileId = hoveredTileId;
            hoveredCacheSeq = view.getActionEventSeq();
            cachedTenpai = computeTenpaiForDiscard(view, viewerSeat, hoveredTileId);
        }
    }

    public static TenpaiPreview getHoveredTenpaiPreview() {
        return cachedTenpai;
    }

    public static TenpaiPreview computeTenpaiForDiscard(MahjongClientView view, int seat, int discardTile) {
        return computeTenpaiForHoveredDiscard(view, seat, discardTile);
    }

    public static List<TenpaiCutCandidate> computeAllTenpaiCutOptions(MahjongClientView view, int seat) {
        if (view == null || seat < 0 || seat >= 4 || view.getPhase() != GamePhase.DISCARD
            || view.getCurrentSeat() != seat) {
            return Collections.emptyList();
        }
        boolean[] seen = new boolean[MahjongTile.BASIC_TILE_KIND_COUNT];
        List<Integer> unique = new ArrayList<Integer>();
        for (int t : view.getClosedTiles(seat)) {
            if (t >= 0 && t < 34 && !seen[t]) {
                seen[t] = true;
                unique.add(t);
            }
        }
        if (view.hasDrawnTile(seat)) {
            int dt = view.getDrawnTile(seat);
            if (dt >= 0 && dt < 34 && !seen[dt]) {
                seen[dt] = true;
                unique.add(dt);
            }
        }

        List<TenpaiCutCandidate> out = new ArrayList<TenpaiCutCandidate>();
        for (int cut : unique) {
            PlayerAction riichiAct = findActionForTile(view.getLegalActions(), ActionType.RIICHI, cut);
            PlayerAction discardAct = findActionForTile(view.getLegalActions(), ActionType.DISCARD, cut);
            if (riichiAct == null && discardAct == null) {
                continue;
            }
            TenpaiPreview tp = computeTenpaiForDiscard(view, seat, cut);
            if (tp != null && !tp.getWaitTiles().isEmpty()) {
                out.add(new TenpaiCutCandidate(cut, tp, riichiAct, discardAct));
            }
        }
        return out;
    }

    public static TenpaiPreview computeCurrentTenpai(MahjongClientView view, int seat) {
        if (view == null || seat < 0 || seat >= 4 || view.getPhase() == GamePhase.INIT) {
            return null;
        }
        List<Integer> closed = view.getClosedTiles(seat);
        if (closed.size() % 3 != 1) {
            return null;
        }
        int[] counts = new int[MahjongTile.BASIC_TILE_KIND_COUNT];
        for (int t : closed) {
            if (t >= 0 && t < 34) {
                counts[t]++;
            } else if (t < 0) {
                return null;
            }
        }
        return evaluateWaitsFrom13Counts(view, seat, counts, -1);
    }

    private static int resolveHoveredTileId(MahjongClientView view, int seat, MahjongTableLayout.RaycastHit hit) {
        if (seat < 0 || seat >= 4 || hit == null || !hit.isHit()) {
            return -1;
        }
        if (hit.getKind() == MahjongTableLayout.HitKind.DRAWN_TILE) {
            return view.getDrawnTile(seat);
        }
        if (hit.getKind() == MahjongTableLayout.HitKind.CLOSED_TILE) {
            List<Integer> closed = view.getClosedTiles(seat);
            int idx = hit.getHandIndex();
            if (idx >= 0 && idx < closed.size()) {
                return closed.get(idx);
            }
        }
        return -1;
    }

    /**
     * 拦截入座状态下的鼠标右键点击：触发主手挥手与原版点击音效，直接转化为出牌/换三张/按骰动作。
     */
    public static boolean tryConsumeRightClick(MinecraftClient mc) {
        if (mc == null || mc.player == null || mc.currentScreen != null || mc.player.isSneaking()) {
            return false;
        }
        if (TableSeatAccess.mahjong(mc) == null) {
            return false;
        }
        if (rightClickLatch) {
            return true;
        }
        rightClickLatch = true;

        MahjongSeatEntity seatEnt = (MahjongSeatEntity) mc.player.getVehicle();
        BlockPos tablePos = seatEnt.getTablePos();
        MahjongClientView view = MahjongNetwork.getClientView(tablePos);
        if (view != null && !view.waiting.isEmpty()) {
            mc.setScreen(new MahjongConfigScreen(tablePos));
            return true;
        }
        if (view == null || view.getAnimState().isAnimatingStart()) {
            return true;
        }
        refreshHover(mc, 1.0F);
        if (!currentHit.isHit()) {
            return true;
        }

        if (currentHit.getKind() == MahjongTableLayout.HitKind.CENTER_CONSOLE) {
            mc.player.swingHand(Hand.MAIN_HAND);
            mc.player.playSound(SoundEvents.UI_BUTTON_CLICK.value(), 0.65F, 1.18F);
            if (view.isWageringWindowActive() && view.needsViewerWager()) {
                MahjongNetwork.sendToServer(C2SMahjongActionPacket.openWagerScreen(tablePos));
            } else if (view.getPhase() == GamePhase.INIT) {
                MahjongNetwork.sendToServer(C2SMahjongActionPacket.startGame(tablePos));
            } else if (view.getPhase() == GamePhase.AGARI || view.getPhase() == GamePhase.RYUKYOKU) {
                MahjongNetwork.sendToServer(C2SMahjongActionPacket.restartGame(tablePos));
            } else if (view.getPhase() == GamePhase.DRAW || view.getPhase() == GamePhase.DISCARD || view.getPhase() == GamePhase.WAIT_ACTION) {
                dismissedPromptKey = "";
                manualPopupRequested = true;
                maybeAutoOpenActionPopup(mc, view);
            }
            return true;
        }

        int seat = view.getViewerSeat();
        if (seat < 0 || seat >= 4 || hoveredTileId < 0) {
            return true;
        }

        if (view.getPhase() == GamePhase.EXCHANGE && hasLegalActionType(view, ActionType.EXCHANGE)) {
            mc.player.swingHand(Hand.MAIN_HAND);
            mc.player.playSound(SoundEvents.UI_BUTTON_CLICK.value(), 0.45F, 1.22F);
            handleExchangeTileClick(mc, tablePos, view, seat);
            return true;
        }

        if ((view.getPhase() == GamePhase.DISCARD || view.getPhase() == GamePhase.DRAW)
            && view.getCurrentSeat() == seat) {
            if (pendingRiichiMode) {
                boolean legalRiichiTile = isTileLegalFor(view, ActionType.RIICHI, hoveredTileId);
                if (!legalRiichiTile) {
                    mc.player.playSound(SoundEvents.UI_BUTTON_CLICK.value(), 0.4F, 0.75F);
                    mc.inGameHud.setOverlayMessage(
                        Text.translatable("message.ballsports.mahjong.riichi_invalid_tile").formatted(Formatting.RED), true);
                    return true;
                }
                pendingRiichiMode = false;
                mc.player.swingHand(Hand.MAIN_HAND);
                mc.player.playSound(SoundEvents.UI_BUTTON_CLICK.value(), 0.5F, 1.25F);
                mc.player.playSound(SoundEvents.BLOCK_BAMBOO_PLACE, 0.75F, 1.35F);
                MahjongNetwork.sendToServer(
                    C2SMahjongActionPacket.gameAction(tablePos, PlayerAction.riichi(seat, hoveredTileId)));
                return true;
            }

            if (isTileLegalFor(view, ActionType.DISCARD, hoveredTileId)) {
                mc.player.swingHand(Hand.MAIN_HAND);
                mc.player.playSound(SoundEvents.UI_BUTTON_CLICK.value(), 0.48F, 1.15F);
                mc.player.playSound(SoundEvents.BLOCK_BAMBOO_PLACE, 0.72F, 1.18F);
                MahjongNetwork.sendToServer(
                    C2SMahjongActionPacket.gameAction(tablePos, PlayerAction.discard(seat, hoveredTileId)));
            } else if (view.getLackSuitOrdinal(seat) >= 0) {
                mc.player.playSound(SoundEvents.UI_BUTTON_CLICK.value(), 0.4F, 0.80F);
                mc.inGameHud.setOverlayMessage(
                    Text.translatable("message.ballsports.mahjong.must_discard_lack").formatted(Formatting.YELLOW), true);
            }
        }
        return true;
    }

    private static void handleExchangeTileClick(MinecraftClient mc, BlockPos tablePos, MahjongClientView view, int seat) {
        int slot = (currentHit.getKind() == MahjongTableLayout.HitKind.DRAWN_TILE)
            ? view.getClosedCount(seat)
            : currentHit.getHandIndex();
        if (SELECTED_EXCHANGE_SLOTS.contains(Integer.valueOf(slot))) {
            SELECTED_EXCHANGE_SLOTS.remove(Integer.valueOf(slot));
            return;
        }
        if (hoveredTileId >= 27) {
            mc.inGameHud.setOverlayMessage(
                Text.translatable("message.ballsports.mahjong.exchange_same_suit").formatted(Formatting.YELLOW), true);
            return;
        }
        int clickedSuit = hoveredTileId / 9;
        if (!SELECTED_EXCHANGE_SLOTS.isEmpty()) {
            int firstTile = tileAtSlot(view, seat, SELECTED_EXCHANGE_SLOTS.get(0));
            if (firstTile < 0 || firstTile / 9 != clickedSuit) {
                SELECTED_EXCHANGE_SLOTS.clear();
            }
        }
        SELECTED_EXCHANGE_SLOTS.add(Integer.valueOf(slot));

        if (SELECTED_EXCHANGE_SLOTS.size() >= 3) {
            List<Integer> pickedTiles = new ArrayList<Integer>(3);
            for (int i = 0; i < 3; i++) {
                pickedTiles.add(Integer.valueOf(tileAtSlot(view, seat, SELECTED_EXCHANGE_SLOTS.get(i))));
            }
            SELECTED_EXCHANGE_SLOTS.clear();
            MahjongNetwork.sendToServer(
                C2SMahjongActionPacket.gameAction(tablePos, PlayerAction.exchange(seat, pickedTiles)));
        }
    }

    private static int tileAtSlot(MahjongClientView view, int seat, int slot) {
        List<Integer> closed = view.getClosedTiles(seat);
        if (slot >= 0 && slot < closed.size()) {
            return closed.get(slot);
        }
        if (slot == closed.size() && view.hasDrawnTile(seat)) {
            return view.getDrawnTile(seat);
        }
        return -1;
    }

    public static void maybeAutoOpenActionPopup(MinecraftClient mc, MahjongClientView view) {
        if (mc == null || view == null || !view.waiting.isEmpty() || view.getAnimState().isAnimatingStart() || view.isWageringWindowActive()) {
            return;
        }
        if (view.getViewerSeat() < 0 && view.getPhase() != GamePhase.AGARI && view.getPhase() != GamePhase.RYUKYOKU) {
            return;
        }
        if (view.getPhase() == GamePhase.SKILL_SELECT) {
            if (!(mc.currentScreen instanceof MahjongSkillScreen) && (mc.currentScreen == null
                    || view.selectionTicks() == MahjongSkillState.SELECT_TICKS
                    || mc.currentScreen instanceof MahjongConfigScreen || mc.currentScreen instanceof MahjongActionPopupScreen)) {
                mc.setScreen(new MahjongSkillScreen(view.getTablePos()));
            }
            return;
        }
        if (mc.currentScreen instanceof MahjongConfigScreen || mc.currentScreen instanceof MahjongActionPopupScreen) {
            return;
        }
        if (mc.currentScreen != null) {
            return;
        }
        String promptKey = buildSpecialPromptKey(view);
        if (promptKey == null || promptKey.equals(dismissedPromptKey)) {
            return;
        }
        mc.setScreen(new MahjongActionPopupScreen(view.getTablePos(), promptKey));
    }

    public static String buildTenpaiSignature(List<TenpaiCutCandidate> candidates) {
        if (candidates == null || candidates.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < candidates.size(); i++) {
            TenpaiCutCandidate c = candidates.get(i);
            if (i > 0) sb.append(';');
            sb.append(c.getCutTile()).append(':').append(c.getPreview().getWaitTiles());
        }
        return sb.toString();
    }

    public static String buildSpecialPromptKey(MahjongClientView view) {
        if (view == null || view.getAnimState().isAnimatingStart() || view.isWageringWindowActive()) {
            return null;
        }
        GamePhase phase = view.getPhase();
        if (phase == GamePhase.AGARI || phase == GamePhase.RYUKYOKU) {
            return "END|" + view.getTablePos() + "|" + view.getActionEventSeq();
        }
        if (view.isViewerFolded()) {
            return null;
        }
        int seat = view.getViewerSeat();
        if (seat < 0) {
            return null;
        }
        if (view.isViewerAutoDiscard() && !manualPopupRequested) {
            return null;
        }
        boolean hasSpecial = view.skillAvailable();
        for (PlayerAction act : view.getLegalActions()) {
            ActionType t = act.getType();
            if (t == ActionType.CHI || t == ActionType.PENG || t == ActionType.GANG
                || t == ActionType.AN_GANG || t == ActionType.JIA_GANG
                || t == ActionType.HU || t == ActionType.RIICHI || t == ActionType.SELECT_LACK) {
                hasSpecial = true;
                break;
            }
        }
        boolean selfLocked = view.isRiichi(seat) || (!view.isAllowTenpaiChange() && view.isTenpaiLocked(seat));
        if (!hasSpecial && !selfLocked && phase == GamePhase.DISCARD && view.getCurrentSeat() == seat) {
            List<TenpaiCutCandidate> tenpaiOpts = computeAllTenpaiCutOptions(view, seat);
            if (!tenpaiOpts.isEmpty()) {
                if (!view.isAllowTenpaiChange() && !MahjongMode.isRiichi(view.getRuleId())) {
                    hasSpecial = true;
                } else {
                    TenpaiPreview curTenpai = computeCurrentTenpai(view, seat);
                    String sig = buildTenpaiSignature(tenpaiOpts);
                    if (curTenpai == null || !sig.equals(lastOfferedTenpaiSig)) {
                        hasSpecial = true;
                    }
                }
            }
        }
        String autoTag = (view.isViewerAutoDiscard() ? "A1" : "A0")
            + (view.isViewerAutoDiscardEligible() ? "E1" : "E0");
        if (hasSpecial && !(pendingRiichiMode && !hasLegalActionType(view, ActionType.HU))) {
            return phase.name() + "|" + view.getTablePos() + "|" + view.getActionEventSeq()
                + "|" + view.getCurrentSeat() + "|" + autoTag;
        }
        if (manualPopupRequested && isAutoDiscardControlAvailable(view)) {
            return "MANUAL|" + phase.name() + "|" + view.getTablePos() + "|" + view.getActionEventSeq()
                + "|" + view.getCurrentSeat() + "|" + autoTag;
        }
        return null;
    }

    public static boolean hasLegalActionType(MahjongClientView view, ActionType type) {
        for (PlayerAction a : view.getLegalActions()) {
            if (a.getType() == type) {
                return true;
            }
        }
        return false;
    }

    public static boolean isTileLegalFor(MahjongClientView view, ActionType type, int tileId) {
        return findActionForTile(view.getLegalActions(), type, tileId) != null;
    }

    private static PlayerAction findActionForTile(List<PlayerAction> legal, ActionType type, int tileId) {
        for (PlayerAction a : legal) {
            if (a.getType() == type && a.getTile() == tileId) {
                return a;
            }
        }
        return null;
    }

    private static TenpaiPreview computeTenpaiForHoveredDiscard(MahjongClientView view, int seat, int discardTile) {
        if (seat < 0 || seat >= 4 || discardTile < 0 || discardTile >= 34) {
            return null;
        }
        if (view.getPhase() != GamePhase.DISCARD || view.getCurrentSeat() != seat) {
            return null;
        }
        int[] counts = new int[MahjongTile.BASIC_TILE_KIND_COUNT];
        for (int t : view.getClosedTiles(seat)) {
            if (t >= 0 && t < 34) {
                counts[t]++;
            }
        }
        if (view.hasDrawnTile(seat)) {
            int dt = view.getDrawnTile(seat);
            if (dt >= 0 && dt < 34) {
                counts[dt]++;
            }
        }
        if (counts[discardTile] <= 0) {
            return null;
        }
        counts[discardTile]--;
        return evaluateWaitsFrom13Counts(view, seat, counts, discardTile);
    }

    private static TenpaiPreview evaluateWaitsFrom13Counts(MahjongClientView view, int seat, int[] counts,
                                                            int plannedDiscard) {
        int lackOrdinal = view.getLackSuitOrdinal(seat);
        if (lackOrdinal >= 0) {
            for (int t = 0; t < 27; t++) {
                if (counts[t] > 0 && MahjongTile.fromId(t).getSuit().ordinal() == lackOrdinal) {
                    return null;
                }
            }
        }

        int meldCount = view.getMelds(seat).size();
        boolean isSichuan = "sichuan".equals(view.getRuleId());
        boolean isMcr = "guobiao".equals(view.getRuleId());
        boolean allow7 = !"hk".equals(view.getRuleId());
        boolean allow13 = !isSichuan;
        boolean includeHonors = !isSichuan;

        List<Integer> rawWaits = UkeireHelper.findTenpaiWaits(
            counts, meldCount, allow7, isSichuan || isMcr, allow13, isMcr, isMcr, includeHonors);
        if (rawWaits.isEmpty()) {
            return null;
        }

        int[] visible = new int[MahjongTile.BASIC_TILE_KIND_COUNT];
        for (int i = 0; i < 34; i++) {
            visible[i] = counts[i];
        }
        int[] exposed = new int[34];
        List<Integer> riverSelf = new ArrayList<Integer>(view.getRiver(seat));
        if (plannedDiscard >= 0) {
            visible[plannedDiscard]++;
            exposed[plannedDiscard]++;
            riverSelf.add(plannedDiscard);
        } else if (view.hasDrawnTile(seat)) {
            int dt = view.getDrawnTile(seat);
            if (dt >= 0 && dt < 34) visible[dt]++;
        }
        for (int d : view.getDoraIndicators()) {
            if (d >= 0 && d < 34) {
                visible[d]++;
            }
        }
        for (int s = 0; s < 4; s++) {
            for (int t : view.getRiver(s)) {
                if (t >= 0 && t < 34) {
                    visible[t]++;
                    exposed[t]++;
                }
            }
            for (MahjongClientView.MeldView mv : view.getMelds(s)) {
                // The two public faces of a riichi concealed kong account for all four copies.
                if (mv.getType() == MeldType.AN_GANG && mv.getTiles().get(1) >= 0) {
                    visible[mv.getTiles().get(1)] = 4;
                    continue;
                }
                if (s != seat && mv.getTargetSeat() == seat && mv.getCalledTile() >= 0) {
                    riverSelf.add(mv.getCalledTile());
                }
                for (int t : mv.getTiles()) {
                    if (t >= 0 && t < 34) {
                        visible[t]++;
                        if (mv.getType() != MeldType.AN_GANG) exposed[t]++;
                    }
                }
            }
        }

        List<Meld> coreMelds = Collections.emptyList();
        int flowerCount = 0;
        int seatWind = 27;
        int prevalentWind = 27;
        boolean requireMcrEightFan = true;
        if (isMcr) {
            List<MahjongClientView.MeldView> viewMelds = view.getMelds(seat);
            coreMelds = new ArrayList<Meld>(viewMelds.size());
            for (MahjongClientView.MeldView mv : viewMelds) {
                coreMelds.add(new Meld(mv.getType(), mv.getTiles(), mv.getTargetSeat(),
                    mv.getCalledTile()));
            }
            flowerCount = view.getFlowerCount(seat);
            seatWind = 27 + ((seat - view.getDealerSeat() + 4) & 3);
            prevalentWind = view.getPrevalentWind();
            requireMcrEightFan = view.isMcrEightFanMinimum();
        }

        boolean furiten = false;
        List<Integer> finalWaits = new ArrayList<Integer>();
        List<Integer> rems = new ArrayList<Integer>();
        List<Boolean> tsumoOnly = new ArrayList<Boolean>();
        for (int w : rawWaits) {
            if (lackOrdinal >= 0 && w < 27 && MahjongTile.fromId(w).getSuit().ordinal() == lackOrdinal) {
                continue;
            }
            boolean isTsumoOnly = false;
            if (isMcr) {
                int eligibility = McrRule.classifyWaitEligibility(
                    counts, coreMelds, flowerCount, seatWind, prevalentWind, requireMcrEightFan, w, exposed[w] == 3);
                if (eligibility == McrRule.WAIT_INVALID) {
                    continue;
                }
                isTsumoOnly = (eligibility == McrRule.WAIT_TSUMO_ONLY);
            }
            finalWaits.add(Integer.valueOf(w));
            rems.add(Integer.valueOf(Math.max(0, 4 - visible[w])));
            tsumoOnly.add(Boolean.valueOf(isTsumoOnly));
            if (MahjongMode.isRiichi(view.getRuleId()) && (riverSelf.contains(Integer.valueOf(w)) || view.previouslyDiscarded(w))) {
                furiten = true;
            }
        }
        if (finalWaits.isEmpty()) {
            return null;
        }
        return new TenpaiPreview(finalWaits, rems, tsumoOnly, furiten);
    }
}
