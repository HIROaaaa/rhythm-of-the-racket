package io.github.hiroaaaa.ballsports.mahjong.core.engine;

import io.github.hiroaaaa.ballsports.mahjong.core.skill.*;
import io.github.hiroaaaa.ballsports.mahjong.core.algo.AgariHelper;
import io.github.hiroaaaa.ballsports.mahjong.core.algo.ShantenHelper;
import io.github.hiroaaaa.ballsports.mahjong.core.algo.UkeireHelper;
import io.github.hiroaaaa.ballsports.mahjong.core.model.ActionType;
import io.github.hiroaaaa.ballsports.mahjong.core.model.MahjongTile;
import io.github.hiroaaaa.ballsports.mahjong.core.model.Meld;
import io.github.hiroaaaa.ballsports.mahjong.core.model.MeldType;
import io.github.hiroaaaa.ballsports.mahjong.core.model.PlayerAction;
import io.github.hiroaaaa.ballsports.mahjong.core.model.PlayerHand;
import io.github.hiroaaaa.ballsports.mahjong.core.model.TileSuit;
import io.github.hiroaaaa.ballsports.mahjong.core.vfx.MahjongVfxCatalog;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Random;

/**
 * 麻将牌桌核心状态机：
 * 1) 零 MC 依赖，确定性可回放（支持自定义 Random 种子）；
 * 2) 严格保证牌张守恒与零和分值守恒；
 * 3) 头跳截胡顺位严格按 (lastDiscardSeat + 1) % 4 依次仲裁；
 * 4) 暗牌与副露彻底隔离，防止各种假胡/越界/相公漏洞。
 */
public final class MahjongGame {

    public static final class ActionResult {
        private final boolean accepted;
        private final String error;

        private ActionResult(boolean accepted, String error) {
            this.accepted = accepted;
            this.error = error;
        }

        public static ActionResult ok() {
            return new ActionResult(true, null);
        }

        public static ActionResult rejected(String error) {
            return new ActionResult(false, error);
        }

        public boolean isAccepted() {
            return accepted;
        }

        public String getError() {
            return error;
        }
    }

    public static final class GangTaxRecord {
        private final int receiverSeat;
        private final int[] deltas;

        public GangTaxRecord(int receiverSeat, int[] deltas) {
            this.receiverSeat = receiverSeat;
            this.deltas = Arrays.copyOf(deltas, 4);
        }

        public int getReceiverSeat() {
            return receiverSeat;
        }

        public int[] getDeltas() {
            return Arrays.copyOf(deltas, 4);
        }
    }

    private final MahjongRule rule;
    private final PlayerHand[] hands = new PlayerHand[4];
    @SuppressWarnings("unchecked")
    private final List<Integer>[] rivers = new List[4];
    private final boolean[][] everDiscarded = new boolean[4][MahjongTile.BASIC_TILE_KIND_COUNT];
    private final int[] scores = new int[4];
    private final int[] initialRoundScores = new int[4];
    private final boolean[] wonFlags = new boolean[4];

    // 四川定缺 & 换三张暂存
    private final TileSuit[] lackSuits = new TileSuit[4];
    @SuppressWarnings("unchecked")
    private final List<Integer>[] pendingExchanges = new List[4];

    // 日本立直、锁听、食替与振听状态机
    private final boolean[] riichiFlags = new boolean[4];
    private final boolean[] tenpaiLocked = new boolean[4];
    private final boolean[] doubleRiichiFlags = new boolean[4];
    private final boolean[] ippatsuFlags = new boolean[4];
    private final boolean[] sameTurnFuriten = new boolean[4];
    private final boolean[] riichiFuriten = new boolean[4];
    private final boolean[] autoDiscardAfterTenpai = new boolean[4];
    private int pendingRiichiSeat = -1;
    private final boolean[] kuikaeForbidden = new boolean[MahjongTile.BASIC_TILE_KIND_COUNT];
    private final List<GangTaxRecord> gangTaxRecords = new ArrayList<GangTaxRecord>();

    // 牌墙与王牌区
    private final List<Integer> liveWall = new ArrayList<Integer>();
    private final List<Integer> deadWall = new ArrayList<Integer>();
    private final MahjongSkillState skills;

    public MahjongSkillState skills() { return skills; }

    public boolean tryActivateSkill(int seat, int slot, int opponent, int riverIndex) {
        if (skills == null || !skills.activate(seat, slot, opponent, riverIndex)) return false;
        if (skills.mustDiscard(seat)) {
            everDiscarded[opponent][rivers[opponent].get(riverIndex)] = true;
        }
        clearAutoDiscard(seat);
        return true;
    }

    private int receive(int seat, Integer tile) {
        return skills == null ? tile : skills.receive(seat, tile);
    }

    private int revealedDoraCount = 0;

    // 回合与阶段
    private GamePhase phase = GamePhase.INIT;
    private int dealerSeat = 0;
    private int prevalentWind = 27; // 27 = 东
    private int currentSeat = 0;
    private int pot = 0;
    private int honba = 0;
    private int turnCount = 0;
    private int stepCount = 0;
    private boolean firstTurnUninterrupted = true;
    private final List<Integer> firstRoundDiscards = new ArrayList<Integer>();

    // 响应窗口状态 (普通弃牌 / 抢加杠 / 抢暗杠)
    private int lastDiscardSeat = -1;
    private int lastDiscardTile = -1;
    private boolean lastDrawWasRinshan = false;
    private boolean lastDrawWasLastTile = false;
    private boolean waitRobKong = false;
    private boolean waitRobAnGang = false;
    private int pendingKongSeat = -1;
    private int pendingKongTile = -1;

    private final boolean[] eligibleClaimants = new boolean[4];
    private final PlayerAction[] pendingClaims = new PlayerAction[4];

    // 结算记录
    private final List<GameResult.WinRecord> winRecords = new ArrayList<GameResult.WinRecord>();
    private final List<String> settlementLogs = new ArrayList<String>();
    private GameResult result;
    private MahjongRuleSettings ruleSettings;
    private long nextVfxSeq = 1L;
    private final List<MahjongVfxCatalog.VfxEvent> recentVfxEvents =
        new ArrayList<MahjongVfxCatalog.VfxEvent>(MahjongVfxCatalog.MAX_RECENT_EVENTS);

    public MahjongGame(MahjongRule rule) {
        this(rule, MahjongRuleSettings.defaultForRule(rule != null ? rule.getRuleId() : "sichuan"));
    }

    public MahjongGame(MahjongRule rule, MahjongRuleSettings settings) {
        this.rule = Objects.requireNonNull(rule, "rule");
        skills = MahjongMode.SPIRIT_RIICHI.id().equals(rule.getRuleId())
            ? new MahjongSkillState(this, liveWall, deadWall, rivers) : null;
        this.ruleSettings = settings == null
            ? MahjongRuleSettings.defaultForRule(rule.getRuleId()) : settings;
        for (int s = 0; s < 4; s++) {
            hands[s] = new PlayerHand();
            rivers[s] = new ArrayList<Integer>();
            scores[s] = rule.getInitialScore();
        }
    }

    public MahjongRuleSettings getRuleSettings() {
        return ruleSettings;
    }

    public void setRuleSettings(MahjongRuleSettings settings) {
        if (settings != null) {
            this.ruleSettings = settings;
        }
    }

    public int getScoreMultiplierPercent() {
        return ruleSettings != null
            ? ruleSettings.getScoreMultiplierPercent()
            : MahjongRuleSettings.DEFAULT_SCORE_MULTIPLIER_PERCENT;
    }

    public int scaleScore(int baseAmount) {
        if (baseAmount == 0) {
            return 0;
        }
        int mult = getScoreMultiplierPercent();
        if (mult == 100) {
            return baseAmount;
        }
        int sign = baseAmount < 0 ? -1 : 1;
        return sign * Math.round(Math.abs(baseAmount) * mult / 100.0F);
    }

    public void beginSkillSelect(boolean[] humans, Runnable deal) {
        if (skills == null || phase != GamePhase.INIT) return;
        skills.beginSelection(humans, Objects.requireNonNull(deal));
        phase = GamePhase.SKILL_SELECT;
    }

    public void cancelSkillSelect() {
        if (phase != GamePhase.SKILL_SELECT) return;
        skills.clearSelection();
        phase = GamePhase.INIT;
    }

    public void startRound(long seed) {
        startRound(new Random(seed), 0, 27, 0);
    }

    public void startRound(Random random, int dealerSeat, int prevalentWind, int honba) {
        if (phase == GamePhase.SKILL_SELECT && !skills.selectionComplete()) return;
        if (dealerSeat < 0 || dealerSeat > 3) {
            throw new IllegalArgumentException("Invalid dealerSeat: " + dealerSeat);
        }
        this.dealerSeat = dealerSeat;
        this.prevalentWind = prevalentWind;
        this.honba = honba;

        for (int s = 0; s < 4; s++) {
            hands[s].clear();
            rivers[s].clear();
            Arrays.fill(everDiscarded[s], false);
            wonFlags[s] = false;
            lackSuits[s] = null;
            pendingExchanges[s] = null;
            riichiFlags[s] = false;
            tenpaiLocked[s] = false;
            doubleRiichiFlags[s] = false;
            ippatsuFlags[s] = false;
            sameTurnFuriten[s] = false;
            riichiFuriten[s] = false;
            autoDiscardAfterTenpai[s] = false;
            eligibleClaimants[s] = false;
            pendingClaims[s] = null;
            initialRoundScores[s] = scores[s];
        }

        pendingRiichiSeat = -1;
        Arrays.fill(kuikaeForbidden, false);
        liveWall.clear();
        deadWall.clear();
        gangTaxRecords.clear();
        winRecords.clear();
        settlementLogs.clear();
        firstRoundDiscards.clear();
        recentVfxEvents.clear();
        result = null;
        revealedDoraCount = 0;
        lastDiscardSeat = -1;
        lastDiscardTile = -1;
        lastDrawWasRinshan = false;
        lastDrawWasLastTile = false;
        waitRobKong = false;
        waitRobAnGang = false;
        pendingKongSeat = -1;
        pendingKongTile = -1;
        turnCount = 0;
        stepCount = 0;
        firstTurnUninterrupted = true;

        // 构造并洗牌
        List<Integer> deck = buildDeck();
        Collections.shuffle(deck, random);

        int deadSize = rule.getDeadWallSize();
        for (int i = 0; i < deadSize; i++) {
            deadWall.add(deck.remove(deck.size() - 1));
        }
        liveWall.addAll(deck);
        if (skills != null) skills.onRoundStart(random);

        if (deadSize > 0) {
            revealedDoraCount = 1;
        }

        // 发牌：各 13 张（含花牌规则需按顺序补花，但花牌补花在进入摸牌或发牌阶段执行）
        for (int i = 0; i < 13; i++) {
            for (int offset = 0; offset < 4; offset++) {
                int s = (dealerSeat + offset) % 4;
                if (skills != null) skills.onOpeningDeal(s);
                int tile = drawRawFromLiveWall(s);
                while (tile >= MahjongTile.BASIC_TILE_KIND_COUNT) {
                    hands[s].addFlower(tile);
                    if (liveWall.isEmpty()) {
                        finishRyukyoku("发牌阶段补花耗尽牌墙");
                        return;
                    }
                    tile = drawRawFromLiveWall(s);
                }
                hands[s].addClosedTile(tile);
            }
        }

        currentSeat = dealerSeat;
        if (rule.hasExchangePhase() && ruleSettings.isSichuanExchangeTiles()) {
            phase = GamePhase.EXCHANGE;
        } else if (rule.hasLackSelectionPhase()) {
            phase = GamePhase.LACK_SELECTION;
        } else {
            phase = GamePhase.DRAW;
        }
        emitVfx(MahjongVfxCatalog.VfxType.ROUND_START, dealerSeat, -1, 0xF,
            MahjongVfxCatalog.WinTier.NORMAL, false);
    }

    private List<Integer> buildDeck() {
        List<Integer> deck = new ArrayList<Integer>(rule.getTotalTileCount());
        int basicKinds = rule.includesHonors() ? MahjongTile.BASIC_TILE_KIND_COUNT : 27;
        for (int id = 0; id < basicKinds; id++) {
            for (int k = 0; k < 4; k++) {
                deck.add(id);
            }
        }
        if (rule.includesFlowers()) {
            for (int f = MahjongTile.BASIC_TILE_KIND_COUNT; f < MahjongTile.ALL_TILE_KIND_COUNT; f++) {
                deck.add(f);
            }
        }
        if (deck.size() != rule.getTotalTileCount()) {
            throw new IllegalStateException("Deck size mismatch: " + deck.size() + " vs " + rule.getTotalTileCount());
        }
        return deck;
    }

    private int drawRawFromLiveWall(int seat) {
        return receive(seat, liveWall.remove(liveWall.size() - 1));
    }

    public ActionResult applyAction(PlayerAction action) {
        if (action == null) {
            return ActionResult.rejected("动作不能为空");
        }
        if (phase == GamePhase.INIT || phase == GamePhase.SKILL_SELECT || phase == GamePhase.AGARI || phase == GamePhase.RYUKYOKU) {
            return ActionResult.rejected("当前对局阶段不接受动作: " + phase);
        }
        int seat = action.getSeat();
        if (seat < 0 || seat > 3) {
            return ActionResult.rejected("无效座位号: " + seat);
        }
        if (wonFlags[seat]) {
            return ActionResult.rejected("该玩家已胡牌离桌");
        }

        stepCount++;

        switch (phase) {
            case EXCHANGE:
                return handleExchange(action);
            case LACK_SELECTION:
                return handleLackSelection(action);
            case DRAW:
                return handleDrawPhase(action);
            case DISCARD:
                return handleDiscardPhase(action);
            case WAIT_ACTION:
                return handleWaitActionPhase(action);
            default:
                return ActionResult.rejected("未知阶段: " + phase);
        }
    }

    private ActionResult handleExchange(PlayerAction action) {
        if (action.getType() != ActionType.EXCHANGE) {
            return ActionResult.rejected("当前为换三张阶段");
        }
        int seat = action.getSeat();
        if (pendingExchanges[seat] != null) {
            return ActionResult.rejected("你已提交换三张");
        }
        List<Integer> tiles = action.getTiles();
        if (tiles.size() != 3) {
            return ActionResult.rejected("换三张必须选择恰好 3 张牌");
        }
        TileSuit suit = null;
        int[] need = new int[MahjongTile.BASIC_TILE_KIND_COUNT];
        for (int t : tiles) {
            if (!MahjongTile.isValidBasicId(t)) {
                return ActionResult.rejected("换三张牌编号越界: " + t);
            }
            TileSuit s = MahjongTile.suitOf(t);
            if (!s.isNumbered()) {
                return ActionResult.rejected("换三张仅支持数牌");
            }
            if (suit == null) {
                suit = s;
            } else if (suit != s) {
                return ActionResult.rejected("换三张必须选择同一花色");
            }
            need[t]++;
            if (hands[seat].getClosedCount(t) < need[t]) {
                return ActionResult.rejected("手牌不足以换三张");
            }
        }
        pendingExchanges[seat] = new ArrayList<Integer>(tiles);

        for (int s = 0; s < 4; s++) {
            if (pendingExchanges[s] == null) {
                return ActionResult.ok();
            }
        }
        // 4 家全部选好：先扣除再顺时针换给下家 (seat + 1) % 4
        for (int s = 0; s < 4; s++) {
            for (int t : pendingExchanges[s]) {
                hands[s].removeClosedTile(t);
            }
        }
        for (int s = 0; s < 4; s++) {
            int next = (s + 1) % 4;
            for (int t : pendingExchanges[s]) {
                hands[next].addClosedTile(t);
            }
            pendingExchanges[s] = null;
        }
        emitVfx(MahjongVfxCatalog.VfxType.SICHUAN_SWAP_THREE, -1, -1, 0xF,
            MahjongVfxCatalog.WinTier.NORMAL, false);
        if (rule.hasLackSelectionPhase()) {
            phase = GamePhase.LACK_SELECTION;
        } else {
            currentSeat = dealerSeat;
            phase = GamePhase.DRAW;
        }
        return ActionResult.ok();
    }

    private ActionResult handleLackSelection(PlayerAction action) {
        if (action.getType() != ActionType.SELECT_LACK) {
            return ActionResult.rejected("当前为定缺阶段");
        }
        int seat = action.getSeat();
        if (lackSuits[seat] != null) {
            return ActionResult.rejected("你已选定缺门");
        }
        int suitOrd = action.getTile();
        if (suitOrd < 0 || suitOrd >= 3) {
            return ActionResult.rejected("定缺花色无效: " + suitOrd);
        }
        lackSuits[seat] = TileSuit.fromOrdinal(suitOrd);

        for (int s = 0; s < 4; s++) {
            if (lackSuits[s] == null) {
                return ActionResult.ok();
            }
        }
        currentSeat = dealerSeat;
        phase = GamePhase.DRAW;
        emitVfx(MahjongVfxCatalog.VfxType.SICHUAN_VOID_LOCKED, -1, -1, 0xF,
            MahjongVfxCatalog.WinTier.NORMAL, false);
        return ActionResult.ok();
    }

    private ActionResult handleDrawPhase(PlayerAction action) {
        if (action.getType() != ActionType.DRAW) {
            return ActionResult.rejected("当前阶段必须先摸牌");
        }
        int seat = action.getSeat();
        if (seat != currentSeat) {
            return ActionResult.rejected("还未轮到你摸牌");
        }
        if (liveWall.isEmpty()) {
            finishRyukyoku("牌墙耗尽流局");
            return ActionResult.ok();
        }
        // 一发资格保留到下一次舍牌，包含本次自摸。
        sameTurnFuriten[seat] = false;
        lastDrawWasRinshan = false;
        Arrays.fill(kuikaeForbidden, false);

        int drawn = drawTileWithFlowerReplacement(seat);
        if (drawn < 0) {
            // 补花时牌墙耗尽
            return ActionResult.ok();
        }
        hands[seat].setDrawnTile(drawn);
        lastDrawWasLastTile = liveWall.isEmpty();
        turnCount++;
        phase = GamePhase.DISCARD;
        if (skills != null) skills.onDiscardPhaseStart(seat, turnCount);
        return ActionResult.ok();
    }

    private int drawTileWithFlowerReplacement(int seat) {
        while (!liveWall.isEmpty()) {
            if (skills != null) skills.onBeforeDraw(seat);
            int t = drawRawFromLiveWall(seat);
            if (t >= MahjongTile.BASIC_TILE_KIND_COUNT) {
                hands[seat].addFlower(t);
                emitVfx(MahjongVfxCatalog.VfxType.FLOWER_REPLACE, seat, -1,
                    MahjongVfxCatalog.seatBit(seat), MahjongVfxCatalog.WinTier.NORMAL, false);
                continue;
            }
            return t;
        }
        finishRyukyoku("补花耗尽牌墙流局");
        return -1;
    }

    private ActionResult handleDiscardPhase(PlayerAction action) {
        int seat = action.getSeat();
        if (seat != currentSeat) {
            return ActionResult.rejected("还未轮到你操作");
        }
        ActionType type = action.getType();

        if (skills != null && skills.mustDiscard(seat) && type != ActionType.DISCARD) {
            return ActionResult.rejected("换河后须先打牌");
        }
        if (type == ActionType.HU) {
            // 严格防漏洞：只有当玩家手上存在刚摸入的牌（drawnTile >= 0）才允许自摸！
            // 吃/碰后 drawnTile == -1，绝不能调用 HU 自摸！
            int drawn = hands[seat].getDrawnTile();
            if (drawn < 0) {
                return ActionResult.rejected("吃碰后未摸牌，禁止自摸");
            }
            MahjongRule.WinEvaluation eval = rule.evaluateWin(
                this, seat, drawn, true, false, lastDrawWasRinshan, lastDrawWasLastTile);
            if (!eval.isValid()) {
                return ActionResult.rejected("未满足自摸胡牌条件");
            }
            if (skills != null && lastDrawWasRinshan) skills.rinshanWin(seat);
            executeSingleWin(seat, -1, true, drawn, eval);
            return ActionResult.ok();
        }

        if ((type == ActionType.AN_GANG || type == ActionType.JIA_GANG)
            && !ruleSettings.isAllowTenpaiChange() && tenpaiLocked[seat] && !riichiFlags[seat]) {
            if (type == ActionType.JIA_GANG || !MahjongTile.isValidBasicId(action.getTile())
                || !preservesWaitsAfterAnGang(seat, action.getTile(), rule.getValidTenpaiWaits(this, seat, hands[seat]))) {
                return ActionResult.rejected("报听后不可改变听牌");
            }
        }
        if (type == ActionType.AN_GANG) {
            int tile = action.getTile();
            if (!MahjongTile.isValidBasicId(tile)) {
                return ActionResult.rejected("暗杠牌编号越界: " + tile);
            }
            if (rule.getDeadWallSize() > 0 && getTotalKongCount() >= 4) {
                return ActionResult.rejected("本局最多只能开 4 次杠，禁止第 5 杠");
            }
            if (liveWall.isEmpty()) {
                return ActionResult.rejected("牌墙已空，无法开杠");
            }
            if (hands[seat].getTotalHeldCount(tile) < 4) {
                return ActionResult.rejected("暗杠需要 4 张相同的牌");
            }
            if (!rule.canDeclareSelfKong(this, seat, tile, true)) {
                return ActionResult.rejected("当前规则不允许暗杠此牌");
            }
            return executeAnGang(seat, tile);
        }

        if (type == ActionType.JIA_GANG) {
            int tile = action.getTile();
            if (!MahjongTile.isValidBasicId(tile)) {
                return ActionResult.rejected("加杠牌编号越界: " + tile);
            }
            if (rule.getDeadWallSize() > 0 && getTotalKongCount() >= 4) {
                return ActionResult.rejected("本局最多只能开 4 次杠，禁止第 5 杠");
            }
            if (liveWall.isEmpty()) {
                return ActionResult.rejected("牌墙已空，无法加杠");
            }
            int pengIdx = findPengMeldIndex(seat, tile);
            if (pengIdx < 0 || hands[seat].getTotalHeldCount(tile) < 1) {
                return ActionResult.rejected("没有对应的碰牌或第 4 张牌");
            }
            if (!rule.canDeclareSelfKong(this, seat, tile, false)) {
                return ActionResult.rejected("当前规则不允许加杠此牌");
            }
            return executeJiaGang(seat, tile);
        }

        if (type == ActionType.RIICHI) {
            int tile = action.getTile();
            if (!MahjongTile.isValidBasicId(tile)) {
                return ActionResult.rejected("立直弃牌编号越界: " + tile);
            }
            if (hands[seat].getTotalHeldCount(tile) <= 0) {
                return ActionResult.rejected("你没有这张牌可以打出");
            }
            if (!canDiscardTile(seat, tile) || !rule.canDeclareRiichi(this, seat, tile)) {
                return ActionResult.rejected("不满足立直条件（需门清、>=1000点且打出后听牌）");
            }
            // 立直供托暂挂：若宣言牌被荣和则立直不成立（不扣 1000 点）
            pendingRiichiSeat = seat;
            return executeDiscard(seat, tile);
        }

        if (type == ActionType.DISCARD) {
            int tile = action.getTile();
            if (!MahjongTile.isValidBasicId(tile)) {
                return ActionResult.rejected("出牌编号越界: " + tile);
            }
            if (hands[seat].getTotalHeldCount(tile) <= 0) {
                return ActionResult.rejected("你没有这张牌可以打出");
            }
            if (!canDiscardTile(seat, tile)) {
                return ActionResult.rejected("当前规则禁止打出该牌（定缺、食替或听牌锁定限制）");
            }
            // 立直者若自摸可和牌却选择模切，触发永久立直振听
            if (rule.supportsRiichi() && riichiFlags[seat]) {
                int drawn = hands[seat].getDrawnTile();
                if (drawn >= 0 && AgariHelper.canWin(hands[seat], rule.allowsSevenPairs(),
                    rule.allowsQuadSevenPairs(), rule.allowsThirteenOrphans(), rule.allowsAllUnrelated())) {
                    riichiFuriten[seat] = true;
                }
            }
            return executeDiscard(seat, tile);
        }

        return ActionResult.rejected("DISCARD 阶段不支持动作: " + type);
    }

    private ActionResult executeDiscard(int seat, int tile) {
        boolean isRiichiTurn = (pendingRiichiSeat == seat);
        ippatsuFlags[seat] = false;
        Arrays.fill(kuikaeForbidden, false);
        hands[seat].discardTile(tile);
        rivers[seat].add(tile);
        if (skills != null) skills.onAfterDiscard(seat, tile);
        everDiscarded[seat][tile] = true;
        lastDiscardSeat = seat;
        lastDiscardTile = tile;
        lastDrawWasRinshan = false;

        if (firstTurnUninterrupted) {
            firstRoundDiscards.add(tile);
        }

        // 牌型吻合但不可荣和只标记同巡振听，立直振听须实际放弃和牌机会
        if (rule.supportsRiichi()) {
            for (int offset = 1; offset <= 3; offset++) {
                int s = (seat + offset) % 4;
                if (wonFlags[s]) {
                    continue;
                }
                if (isShapeMatchOnDiscard(s, tile) && !canHuOnLastDiscard(s)) {
                    sameTurnFuriten[s] = true;
                }
            }
        }

        // 检查是否有其他存活玩家可以吃/碰/明杠/荣和
        waitRobKong = false;
        waitRobAnGang = false;
        Arrays.fill(eligibleClaimants, false);
        Arrays.fill(pendingClaims, null);

        boolean anyEligible = false;
        for (int offset = 1; offset <= 3; offset++) {
            int s = (seat + offset) % 4;
            if (wonFlags[s]) {
                continue;
            }
            if (hasAnyDiscardClaimOption(s, seat, tile)) {
                eligibleClaimants[s] = true;
                anyEligible = true;
            }
        }

        if (anyEligible) {
            phase = GamePhase.WAIT_ACTION;
            return ActionResult.ok();
        }

        // 无人荣和，立直正式成立并扣 1000 点供托
        if (skills != null) skills.clearSafeguardActive(seat);
        finalizePendingRiichi();
        if (finishSpecialDrawAfterRon()) return ActionResult.ok();

        // 若四家均已立直（且立直宣言牌未放铳）判四家立直流局
        if (isRiichiTurn) {
            String postRiichiDraw = checkPostDiscardRiichiDraw();
            if (postRiichiDraw != null) {
                finishRyukyoku(postRiichiDraw);
                return ActionResult.ok();
            }
        }

        advanceTurnToNextActive(seat);
        return ActionResult.ok();
    }

    private boolean finishSpecialDrawAfterRon() {
        String reason = rule.checkSpecialRyukyoku(this);
        if (reason == null) return false;
        finishRyukyoku(reason);
        return true;
    }
    private boolean isShapeMatchOnDiscard(int seat, int tile) {
        if (hands[seat].getDrawnTile() >= 0 || !MahjongTile.isValidBasicId(tile)) {
            return false;
        }
        int[] closed = hands[seat].getClosedCountsCopy();
        if (closed[tile] >= 4) {
            return false;
        }
        closed[tile]++;
        return AgariHelper.canWin(closed, hands[seat].getMeldCount(),
            rule.allowsSevenPairs(), rule.allowsQuadSevenPairs(),
            rule.allowsThirteenOrphans(), rule.allowsAllUnrelated());
    }

    private void finalizePendingRiichi() {
        if (pendingRiichiSeat >= 0 && pendingRiichiSeat < 4) {
            int rs = pendingRiichiSeat;
            pendingRiichiSeat = -1;
            scores[rs] -= 1000;
            pot += 1000;
            riichiFlags[rs] = true;
            tenpaiLocked[rs] = true;
            ippatsuFlags[rs] = true;
            if (skills != null) {
                autoDiscardAfterTenpai[rs] = true;
                skills.onRiichiDeclared(rs);
            }
            boolean doubleRiichi = firstTurnUninterrupted && rivers[rs].size() <= 1 && turnCount <= 4;
            doubleRiichiFlags[rs] = doubleRiichi;
            emitVfx(
                doubleRiichi ? MahjongVfxCatalog.VfxType.DOUBLE_RIICHI : MahjongVfxCatalog.VfxType.RIICHI,
                rs, -1, MahjongVfxCatalog.seatBit(rs), MahjongVfxCatalog.WinTier.NORMAL, doubleRiichi
            );
        }
    }

    private ActionResult executeAnGang(int seat, int tile) {
        clearAllIppatsu();
        firstTurnUninterrupted = false;
        // 响应期间保留原手牌，待抢杠结果确定后再移动牌张。
        pendingKongTile = tile;
        if (rule.supportsRiichi() && rule.allowsThirteenOrphans()) {
            waitRobKong = false;
            waitRobAnGang = true;
            pendingKongSeat = seat;
            Arrays.fill(eligibleClaimants, false);
            Arrays.fill(pendingClaims, null);
            boolean anyRob = false;
            for (int offset = 1; offset <= 3; offset++) {
                int s = (seat + offset) % 4;
                if (wonFlags[s]) {
                    continue;
                }
                if (canRobAnGangWithThirteenOrphans(s, tile)) {
                    eligibleClaimants[s] = true;
                    anyRob = true;
                }
            }
            if (anyRob) {
                phase = GamePhase.WAIT_ACTION;
                return ActionResult.ok();
            }
        }

        finishKongAndDrawReplacement(seat, MeldType.AN_GANG, seat);
        return ActionResult.ok();
    }

    private ActionResult executeJiaGang(int seat, int tile) {
        clearAllIppatsu();
        firstTurnUninterrupted = false;

        // 检查抢加杠
        waitRobKong = true;
        waitRobAnGang = false;
        pendingKongSeat = seat;
        pendingKongTile = tile;
        Arrays.fill(eligibleClaimants, false);
        Arrays.fill(pendingClaims, null);

        boolean anyRob = false;
        for (int offset = 1; offset <= 3; offset++) {
            int s = (seat + offset) % 4;
            if (wonFlags[s]) {
                continue;
            }
            if (rule.evaluateWin(this, s, tile, false, true, false, false).isValid()) {
                eligibleClaimants[s] = true;
                anyRob = true;
            }
        }

        if (anyRob) {
            phase = GamePhase.WAIT_ACTION;
            return ActionResult.ok();
        }

        finishKongAndDrawReplacement(seat, MeldType.JIA_GANG, seat);
        return ActionResult.ok();
    }

    private void finishKongAndDrawReplacement(int seat, MeldType kongType, int targetSeat) {
        if (kongType == MeldType.JIA_GANG) {
            hands[seat].discardTile(pendingKongTile);
            int index = findPengMeldIndex(seat, pendingKongTile);
            hands[seat].replaceMeld(index, hands[seat].getMelds().get(index).upgradeToJiaGang());
            if (skills != null) skills.onAfterMeld(seat, index);
        } else if (kongType == MeldType.AN_GANG) {
            int tile = pendingKongTile;
            hands[seat].discardTile(tile);
            for (int i = 0; i < 3; i++) hands[seat].removeClosedTile(tile);
            hands[seat].addMeld(new Meld(kongType, Arrays.asList(tile, tile, tile, tile), seat, tile));
            if (skills != null) skills.onAfterMeld(seat, hands[seat].getMeldCount() - 1);
        }
        pendingKongSeat = pendingKongTile = -1;
        waitRobKong = waitRobAnGang = false;
        emitVfx(
            kongType == MeldType.AN_GANG
                ? MahjongVfxCatalog.VfxType.KAN_CONCEALED
                : MahjongVfxCatalog.VfxType.KAN_OPEN,
            seat, targetSeat, MahjongVfxCatalog.seatBit(seat), MahjongVfxCatalog.WinTier.NORMAL, false
        );
        int[] taxDeltas = new int[4];
        List<String> taxLogs = new ArrayList<String>();
        rule.onKongDeclared(this, seat, kongType, targetSeat, taxDeltas, taxLogs);
        if (hasAnyNonZero(taxDeltas)) {
            gangTaxRecords.add(new GangTaxRecord(seat, taxDeltas));
            settlementLogs.addAll(taxLogs);
            int taxMask = 0;
            for (int s = 0; s < 4; s++) {
                if (taxDeltas[s] < 0) {
                    taxMask |= (1 << s);
                }
            }
            emitVfx(MahjongVfxCatalog.VfxType.SICHUAN_RAIN, seat, targetSeat, taxMask,
                MahjongVfxCatalog.WinTier.NORMAL, kongType != MeldType.AN_GANG);
        }

        // 从王牌区岭上摸牌（deadWall[0..3]），并从牌山尾补入索引 3，严禁左移 [4..13] 宝牌/里宝牌指示区！
        int replacement;
        if (rule.getDeadWallSize() > 0) {
            if (liveWall.isEmpty()) {
                finishRyukyoku("开杠补牌耗尽牌墙流局");
                return;
            }
            if (skills != null) skills.onBeforeKanDraw(seat);
            replacement = receive(seat, deadWall.remove(0));
            Integer refill = liveWall.remove(0);
            int insertPos = Math.min(3, deadWall.size());
            deadWall.add(insertPos, refill);
            if (revealedDoraCount < 5) {
                if (skills != null) skills.onBeforeRevealDora(revealedDoraCount);
                revealedDoraCount++;
                emitVfx(MahjongVfxCatalog.VfxType.DORA_REVEAL, seat, -1,
                    MahjongVfxCatalog.seatBit(seat), MahjongVfxCatalog.WinTier.NORMAL, false);
            }
        } else {
            replacement = drawTileWithFlowerReplacement(seat);
            if (replacement < 0) {
                return;
            }
        }

        hands[seat].setDrawnTile(replacement);
        lastDrawWasRinshan = true;
        lastDrawWasLastTile = rule.getDeadWallSize() == 0 && liveWall.isEmpty();
        currentSeat = seat;
        phase = GamePhase.DISCARD;
    }

    private ActionResult handleWaitActionPhase(PlayerAction action) {
        int seat = action.getSeat();
        if (!eligibleClaimants[seat]) {
            return ActionResult.rejected("你当前没有可响应的操作");
        }
        if (pendingClaims[seat] != null) {
            return ActionResult.rejected("你已提交过响应");
        }

        ActionType type = action.getType();
        if (waitRobKong || waitRobAnGang) {
            if (type == ActionType.PASS) {
                markPassedHuPunishment(seat);
                pendingClaims[seat] = action;
            } else if (type == ActionType.HU) {
                boolean legalRob = waitRobAnGang
                    ? canRobAnGangWithThirteenOrphans(seat, pendingKongTile)
                    : rule.evaluateWin(this, seat, pendingKongTile, false, true, false, false).isValid();
                if (!legalRob) {
                    return ActionResult.rejected("不满足抢杠胡条件");
                }
                pendingClaims[seat] = action;
            } else {
                return ActionResult.rejected("抢杠窗口仅支持 HU 或 PASS");
            }
        } else {
            // 普通弃牌响应窗口
            if (type == ActionType.PASS) {
                pendingClaims[seat] = action;
            } else if (type == ActionType.HU) {
                if (!canHuOnLastDiscard(seat)) {
                    return ActionResult.rejected("不满足荣和条件");
                }
                pendingClaims[seat] = action;
            } else if (type == ActionType.GANG) {
                if (!canMinGang(seat, lastDiscardSeat, lastDiscardTile)) {
                    return ActionResult.rejected("不能明杠此牌");
                }
                pendingClaims[seat] = action;
            } else if (type == ActionType.PENG) {
                if (!canPeng(seat, lastDiscardSeat, lastDiscardTile)) {
                    return ActionResult.rejected("不能碰此牌");
                }
                pendingClaims[seat] = action;
            } else if (type == ActionType.CHI) {
                if (!canChi(seat, lastDiscardSeat, lastDiscardTile, action.getTiles())) {
                    return ActionResult.rejected("吃牌组合不合法");
                }
                pendingClaims[seat] = action;
            } else {
                return ActionResult.rejected("等待响应阶段不支持动作: " + type);
            }
            if (type != ActionType.HU && rule.supportsRiichi() && canHuOnLastDiscard(seat)) {
                markPassedHuPunishment(seat);
            }
        }

        // 检查所有有资格的玩家是否都已响应
        for (int s = 0; s < 4; s++) {
            if (eligibleClaimants[s] && pendingClaims[s] == null) {
                return ActionResult.ok();
            }
        }

        resolvePendingClaims();
        return ActionResult.ok();
    }

    private void resolvePendingClaims() {
        if (waitRobKong || waitRobAnGang) {
            resolveRobKongClaims();
            return;
        }

        // 1. 胡牌仲裁：严格从放铳者下家 (lastDiscardSeat + 1) % 4 顺时针顺序扫描！
        List<Integer> winners = new ArrayList<Integer>();
        for (int offset = 1; offset <= 3; offset++) {
            int s = (lastDiscardSeat + offset) % 4;
            if (pendingClaims[s] != null && pendingClaims[s].getType() == ActionType.HU) {
                winners.add(s);
                if (!rule.allowsMultiWin()) {
                    break;
                }
            }
        }

        if (!winners.isEmpty()) {
            // 若放铳者开启了灵犀避铳，取消荣和、将该牌改为安全弃牌并支付供托、本局禁立直
            if (skills != null && skills.tryInterceptRon(lastDiscardSeat)) {
                pendingRiichiSeat = -1;
                Arrays.fill(eligibleClaimants, false);
                Arrays.fill(pendingClaims, null);
                advanceTurnToNextActive(lastDiscardSeat);
                return;
            }
            // 若立直宣言牌被荣和，立直不成立，不扣除 1000 点供托
            pendingRiichiSeat = -1;
            executeRonWinners(winners, lastDiscardSeat, lastDiscardTile, false);
            return;
        }

        // 无人荣和：若开启了灵犀避铳则不扣分不惩罚，仅消耗本次使用次数；挂起的立直正式成立并扣 1000 点
        if (skills != null) skills.clearSafeguardActive(lastDiscardSeat);
        boolean hadPendingRiichi = (pendingRiichiSeat >= 0);
        finalizePendingRiichi();
        if (finishSpecialDrawAfterRon()) return;

        // 2. 碰 / 大明杠（优先级次于胡，优于吃）
        for (int offset = 1; offset <= 3; offset++) {
            int s = (lastDiscardSeat + offset) % 4;
            PlayerAction pa = pendingClaims[s];
            if (pa == null) {
                continue;
            }
            if (pa.getType() == ActionType.GANG) {
                executeMinGangClaim(s);
                return;
            }
            if (pa.getType() == ActionType.PENG) {
                executePengClaim(s);
                return;
            }
        }

        // 3. 吃（仅下家）
        for (int offset = 1; offset <= 3; offset++) {
            int s = (lastDiscardSeat + offset) % 4;
            PlayerAction pa = pendingClaims[s];
            if (pa != null && pa.getType() == ActionType.CHI) {
                executeChiClaim(s, pa.getTiles());
                return;
            }
        }

        // 4. 全部选择 PASS
        if (hadPendingRiichi) {
            String postRiichiDraw = checkPostDiscardRiichiDraw();
            if (postRiichiDraw != null) {
                finishRyukyoku(postRiichiDraw);
                return;
            }
        }
        advanceTurnToNextActive(lastDiscardSeat);
    }

    private void resolveRobKongClaims() {
        List<Integer> winners = new ArrayList<Integer>();
        for (int offset = 1; offset <= 3; offset++) {
            int s = (pendingKongSeat + offset) % 4;
            if (pendingClaims[s] != null && pendingClaims[s].getType() == ActionType.HU) {
                winners.add(s);
                if (!rule.allowsMultiWin()) {
                    break;
                }
            }
        }
        if (!winners.isEmpty()) {
            int kongSeat = pendingKongSeat;
            int kongTile = pendingKongTile;
            waitRobKong = false;
            waitRobAnGang = false;
            pendingKongSeat = -1;
            pendingKongTile = -1;
            hands[kongSeat].discardTile(kongTile);
            rivers[kongSeat].add(kongTile);
            executeRonWinners(winners, kongSeat, kongTile, true);
            return;
        }

        // 无人抢杠：完成补牌与杠分结算
        MeldType kType = waitRobAnGang ? MeldType.AN_GANG : MeldType.JIA_GANG;
        waitRobKong = false;
        waitRobAnGang = false;
        finishKongAndDrawReplacement(pendingKongSeat, kType, pendingKongSeat);
    }

    private void executeMinGangClaim(int claimer) {
        clearAllIppatsu();
        firstTurnUninterrupted = false;
        sameTurnFuriten[claimer] = false;

        removeLastDiscardFromRiver();
        for (int k = 0; k < 3; k++) {
            hands[claimer].removeClosedTile(lastDiscardTile);
        }
        List<Integer> tiles = Arrays.asList(lastDiscardTile, lastDiscardTile, lastDiscardTile, lastDiscardTile);
        hands[claimer].addMeld(new Meld(MeldType.MIN_GANG, tiles, lastDiscardSeat, lastDiscardTile));
        if (skills != null) skills.onAfterMeld(claimer, hands[claimer].getMeldCount() - 1);

        int sourceSeat = lastDiscardSeat;
        lastDiscardSeat = -1;
        lastDiscardTile = -1;
        finishKongAndDrawReplacement(claimer, MeldType.MIN_GANG, sourceSeat);
    }

    private void executePengClaim(int claimer) {
        clearAllIppatsu();
        firstTurnUninterrupted = false;
        sameTurnFuriten[claimer] = false;
        Arrays.fill(kuikaeForbidden, false);
        kuikaeForbidden[lastDiscardTile] = true;

        removeLastDiscardFromRiver();
        for (int k = 0; k < 2; k++) {
            hands[claimer].removeClosedTile(lastDiscardTile);
        }
        List<Integer> tiles = Arrays.asList(lastDiscardTile, lastDiscardTile, lastDiscardTile);
        int sourceSeat = lastDiscardSeat;
        hands[claimer].addMeld(new Meld(MeldType.PENG, tiles, sourceSeat, lastDiscardTile));
        if (skills != null) skills.onAfterMeld(claimer, hands[claimer].getMeldCount() - 1);

        lastDiscardSeat = -1;
        lastDiscardTile = -1;
        currentSeat = claimer;
        // 碰后 drawnTile 保持 -1，必须打出一张牌
        phase = GamePhase.DISCARD;
        emitVfx(MahjongVfxCatalog.VfxType.PON, claimer, sourceSeat,
            MahjongVfxCatalog.seatBit(claimer), MahjongVfxCatalog.WinTier.NORMAL, false);
    }

    private void executeChiClaim(int claimer, List<Integer> meldTiles) {
        clearAllIppatsu();
        firstTurnUninterrupted = false;
        sameTurnFuriten[claimer] = false;
        Arrays.fill(kuikaeForbidden, false);
        int called = lastDiscardTile;
        kuikaeForbidden[called] = true;
        List<Integer> sorted = new ArrayList<Integer>(meldTiles);
        Collections.sort(sorted);
        int minT = sorted.get(0);
        int maxT = sorted.get(sorted.size() - 1);
        if (called == minT && (minT % 9) + 3 < 9) {
            kuikaeForbidden[minT + 3] = true;
        } else if (called == maxT && (minT % 9) - 1 >= 0) {
            kuikaeForbidden[minT - 1] = true;
        }

        removeLastDiscardFromRiver();
        boolean removedCalledOnce = false;
        for (int t : meldTiles) {
            if (!removedCalledOnce && t == lastDiscardTile) {
                removedCalledOnce = true;
                continue;
            }
            hands[claimer].removeClosedTile(t);
        }
        int sourceSeat = lastDiscardSeat;
        hands[claimer].addMeld(new Meld(MeldType.CHI, meldTiles, sourceSeat, lastDiscardTile));
        if (skills != null) skills.onAfterMeld(claimer, hands[claimer].getMeldCount() - 1);

        lastDiscardSeat = -1;
        lastDiscardTile = -1;
        currentSeat = claimer;
        // 吃后 drawnTile 保持 -1，必须打出一张牌
        phase = GamePhase.DISCARD;
        emitVfx(MahjongVfxCatalog.VfxType.CHI, claimer, sourceSeat,
            MahjongVfxCatalog.seatBit(claimer), MahjongVfxCatalog.WinTier.NORMAL, false);
    }

    private void removeLastDiscardFromRiver() {
        List<Integer> river = rivers[lastDiscardSeat];
        if (river.isEmpty() || river.get(river.size() - 1) != lastDiscardTile) {
            throw new IllegalStateException("Discard river mismatch at seat " + lastDiscardSeat);
        }
        river.remove(river.size() - 1);
    }

    private void executeSingleWin(int winner, int loser, boolean tsumo, int winTile, MahjongRule.WinEvaluation eval) {
        boolean firstDraw = firstTurnUninterrupted && turnCount <= 4;
        boolean specialBonus = lastDrawWasRinshan || lastDrawWasLastTile || firstDraw;
        MahjongVfxCatalog.WinTier winTier = MahjongVfxCatalog.classifyWinTier(
            rule, eval.getFan(), eval.getFu(), firstDraw && tsumo);
        MahjongVfxCatalog.WinVoiceTier voiceTier = MahjongVfxCatalog.classifyWinVoiceTier(
            rule, eval.getFan(), eval.getFu(), firstDraw && tsumo);
        MahjongVfxCatalog.SpecialWinCallout specialCallout = MahjongVfxCatalog.classifySpecialWinCallout(
            lastDrawWasRinshan, false, lastDrawWasLastTile);
        int[] deltas = new int[4];
        List<String> logs = new ArrayList<String>();
        rule.settleWin(this, winner, loser, tsumo, eval, deltas, logs);
        winRecords.add(new GameResult.WinRecord(
            winner, loser, tsumo, winTile, eval.getFan(), eval.getFu(), scaleScore(eval.getPoints()), eval.getYakuNames()));
        settlementLogs.addAll(logs);

        wonFlags[winner] = true;
        riichiFlags[winner] = false;
        ippatsuFlags[winner] = false;
        autoDiscardAfterTenpai[winner] = false;

        boolean continuesBlood = rule.continuesAfterWin() && countActivePlayers() > 1;
        if (continuesBlood && (ruleSettings == null || !ruleSettings.isAllowTenpaiChange())) {
            Arrays.fill(autoDiscardAfterTenpai, false);
        }
        emitVfx(
            tsumo ? MahjongVfxCatalog.VfxType.TSUMO : MahjongVfxCatalog.VfxType.RON,
            winner, loser, MahjongVfxCatalog.seatBit(winner), winTier, specialBonus, voiceTier, specialCallout
        );
        if (continuesBlood) {
            emitVfx(MahjongVfxCatalog.VfxType.SICHUAN_BLOOD_WIN, winner, -1,
                MahjongVfxCatalog.seatBit(winner), winTier, false);
        }

        if (!continuesBlood) {
            finishAgari("胡牌结束");
            return;
        }
        advanceTurnToNextActive(winner);
    }

    private void executeRonWinners(List<Integer> winners, int loser, int winTile, boolean robbingKong) {
        int[] totalDeltas = new int[4];
        int winnerMask = 0;
        MahjongVfxCatalog.WinTier bestTier = MahjongVfxCatalog.WinTier.NORMAL;
        MahjongVfxCatalog.WinVoiceTier bestVoiceTier = MahjongVfxCatalog.WinVoiceTier.NONE;
        boolean lastTile = !robbingKong && liveWall.isEmpty();
        boolean specialBonus = robbingKong || lastTile || (firstTurnUninterrupted && turnCount <= 4);
        MahjongVfxCatalog.SpecialWinCallout specialCallout = MahjongVfxCatalog.classifySpecialWinCallout(
            false, robbingKong, lastTile);
        for (int w : winners) {
            MahjongRule.WinEvaluation eval = rule.evaluateWin(
                this, w, winTile, false, robbingKong, false, lastTile);
            bestTier = MahjongVfxCatalog.WinTier.max(bestTier,
                MahjongVfxCatalog.classifyWinTier(rule, eval.getFan(), eval.getFu(), false));
            bestVoiceTier = MahjongVfxCatalog.WinVoiceTier.max(bestVoiceTier,
                MahjongVfxCatalog.classifyWinVoiceTier(rule, eval.getFan(), eval.getFu(), false));
            winnerMask |= MahjongVfxCatalog.seatBit(w);
            int[] deltas = new int[4];
            List<String> logs = new ArrayList<String>();
            rule.settleWin(this, w, loser, false, eval, deltas, logs);
            for (int s = 0; s < 4; s++) {
                totalDeltas[s] += deltas[s];
            }
            winRecords.add(new GameResult.WinRecord(
                w, loser, false, winTile, eval.getFan(), eval.getFu(), scaleScore(eval.getPoints()), eval.getYakuNames()));
            settlementLogs.addAll(logs);
            wonFlags[w] = true;
            riichiFlags[w] = false;
            ippatsuFlags[w] = false;
            autoDiscardAfterTenpai[w] = false;
        }

        boolean continuesBlood = rule.continuesAfterWin() && countActivePlayers() > 1;
        if (continuesBlood && (ruleSettings == null || !ruleSettings.isAllowTenpaiChange())) {
            Arrays.fill(autoDiscardAfterTenpai, false);
        }
        if (!winners.isEmpty()) {
            emitVfx(MahjongVfxCatalog.VfxType.RON, winners.get(0), loser, winnerMask, bestTier, specialBonus,
                bestVoiceTier, specialCallout);
            if (continuesBlood) {
                emitVfx(MahjongVfxCatalog.VfxType.SICHUAN_BLOOD_WIN, winners.get(0), -1, winnerMask, bestTier, false);
            }
        }

        if (!continuesBlood) {
            lastDiscardSeat = -1;
            lastDiscardTile = -1;
            finishAgari(winners.size() > 1 ? "一炮多响结束" : "荣和结束");
            return;
        }
        lastDiscardSeat = -1;
        lastDiscardTile = -1;
        advanceTurnToNextActive(loser);
    }

    private void finishAgari(String reason) {
        Arrays.fill(autoDiscardAfterTenpai, false);
        phase = GamePhase.AGARI;
        int[] deltas = new int[4];
        for (int s = 0; s < 4; s++) {
            deltas[s] = scores[s] - initialRoundScores[s];
        }
        result = new GameResult(GamePhase.AGARI, reason, winRecords, deltas, scores, settlementLogs);
    }

    private void finishRyukyoku(String reason) {
        Arrays.fill(autoDiscardAfterTenpai, false);
        int[] deltas = new int[4];
        List<String> logs = new ArrayList<String>();
        rule.settleRyukyoku(this, reason, deltas, logs);
        settlementLogs.addAll(logs);
        if ("sichuan".equals(rule.getRuleId()) && hasAnyNonZero(deltas)) {
            int deltaMask = 0;
            for (int s = 0; s < 4; s++) {
                if (deltas[s] != 0) {
                    deltaMask |= (1 << s);
                }
            }
            emitVfx(MahjongVfxCatalog.VfxType.SICHUAN_END_SETTLE, -1, -1, deltaMask,
                MahjongVfxCatalog.WinTier.NORMAL, false);
        }
        emitVfx(MahjongVfxCatalog.VfxType.EXHAUSTIVE_DRAW, -1, -1, 0xF,
            MahjongVfxCatalog.WinTier.NORMAL, false);
        phase = GamePhase.RYUKYOKU;
        int[] totalDeltas = new int[4];
        for (int s = 0; s < 4; s++) {
            totalDeltas[s] = scores[s] - initialRoundScores[s];
        }
        result = new GameResult(GamePhase.RYUKYOKU, reason, winRecords, totalDeltas, scores, settlementLogs);
    }

    private void advanceTurnToNextActive(int fromSeat) {
        if (liveWall.isEmpty()) {
            finishRyukyoku("牌墙耗尽流局");
            return;
        }
        int next = fromSeat;
        for (int i = 0; i < 4; i++) {
            next = (next + 1) % 4;
            if (!wonFlags[next]) {
                currentSeat = next;
                phase = GamePhase.DRAW;
                return;
            }
        }
        finishAgari("存活玩家不足，对局结束");
    }

    private void markPassedHuPunishment(int seat) {
        if (!rule.supportsRiichi()) {
            return;
        }
        sameTurnFuriten[seat] = true;
        if (riichiFlags[seat]) {
            riichiFuriten[seat] = true;
        }
    }

    private void clearAllIppatsu() {
        Arrays.fill(ippatsuFlags, false);
    }

    private String checkPostDiscardRiichiDraw() {
        if (!rule.supportsRiichi()) {
            return null;
        }
        for (int s = 0; s < 4; s++) {
            if (!riichiFlags[s]) {
                return null;
            }
        }
        return "四家立直流局";
    }

    // ---------------- 合法动作探测与供外部/AI 调用接口 ----------------

    public List<PlayerAction> getLegalActionsForSeat(int seat) {
        if (seat < 0 || seat > 3 || wonFlags[seat]) {
            return Collections.emptyList();
        }
        List<PlayerAction> out = new ArrayList<PlayerAction>();
        switch (phase) {
            case EXCHANGE:
                if (pendingExchanges[seat] == null) {
                    List<Integer> autoThree = findFirstSameSuitThree(seat);
                    if (autoThree != null) {
                        out.add(PlayerAction.exchange(seat, autoThree));
                    }
                }
                break;
            case LACK_SELECTION:
                if (lackSuits[seat] == null) {
                    out.add(PlayerAction.selectLack(seat, TileSuit.WAN));
                    out.add(PlayerAction.selectLack(seat, TileSuit.TIAO));
                    out.add(PlayerAction.selectLack(seat, TileSuit.BING));
                }
                break;
            case DRAW:
                if (seat == currentSeat) {
                    out.add(PlayerAction.draw(seat));
                }
                break;
            case DISCARD:
                if (seat == currentSeat) {
                    int drawn = hands[seat].getDrawnTile();
                    boolean mustCut = skills != null && skills.mustDiscard(seat);
                    if (!mustCut && drawn >= 0 && rule.evaluateWin(this, seat, drawn, true, false, lastDrawWasRinshan, lastDrawWasLastTile).isValid()) {
                        out.add(PlayerAction.hu(seat));
                    }
                    if (!mustCut && !liveWall.isEmpty() && (rule.getDeadWallSize() == 0 || getTotalKongCount() < 4)) {
                        boolean strictTenpaiLock = !riichiFlags[seat]
                            && !ruleSettings.isAllowTenpaiChange() && tenpaiLocked[seat];
                        List<Integer> lockedWaits = strictTenpaiLock
                            ? rule.getValidTenpaiWaits(this, seat, hands[seat])
                            : Collections.<Integer>emptyList();
                        for (int t = 0; t < MahjongTile.BASIC_TILE_KIND_COUNT; t++) {
                            if (hands[seat].getTotalHeldCount(t) == 4 && rule.canDeclareSelfKong(this, seat, t, true)) {
                                if (!strictTenpaiLock || preservesWaitsAfterAnGang(seat, t, lockedWaits)) {
                                    out.add(PlayerAction.anGang(seat, t));
                                }
                            }
                            if (!riichiFlags[seat] && !strictTenpaiLock
                                && findPengMeldIndex(seat, t) >= 0 && hands[seat].getTotalHeldCount(t) >= 1
                                && rule.canDeclareSelfKong(this, seat, t, false)) {
                                out.add(PlayerAction.jiaGang(seat, t));
                            }
                        }
                    }
                    if (riichiFlags[seat]) {
                        // 立直锁定后仅允许摸切
                        if (drawn >= 0) {
                            out.add(PlayerAction.discard(seat, drawn));
                        }
                    } else {
                        for (int t = 0; t < MahjongTile.BASIC_TILE_KIND_COUNT; t++) {
                            if (hands[seat].getTotalHeldCount(t) <= 0) {
                                continue;
                            }
                            if (canDiscardTile(seat, t)) {
                                if (!mustCut && rule.canDeclareRiichi(this, seat, t)) {
                                    out.add(PlayerAction.riichi(seat, t));
                                }
                                out.add(PlayerAction.discard(seat, t));
                            }
                        }
                    }
                }
                break;
            case WAIT_ACTION:
                if (eligibleClaimants[seat] && pendingClaims[seat] == null) {
                    if (waitRobKong || waitRobAnGang) {
                        boolean canRob = waitRobAnGang
                            ? canRobAnGangWithThirteenOrphans(seat, pendingKongTile)
                            : rule.evaluateWin(this, seat, pendingKongTile, false, true, false, false).isValid();
                        if (canRob) {
                            out.add(PlayerAction.hu(seat));
                        }
                        out.add(PlayerAction.pass(seat));
                    } else {
                        if (canHuOnLastDiscard(seat)) {
                            out.add(PlayerAction.hu(seat));
                        }
                        if (canMinGang(seat, lastDiscardSeat, lastDiscardTile)) {
                            out.add(PlayerAction.gang(seat, lastDiscardTile));
                        }
                        if (canPeng(seat, lastDiscardSeat, lastDiscardTile)) {
                            out.add(PlayerAction.peng(seat, lastDiscardTile));
                        }
                        for (List<Integer> chiCombo : getChiOptions(seat, lastDiscardSeat, lastDiscardTile)) {
                            out.add(PlayerAction.chi(seat, lastDiscardTile, chiCombo));
                        }
                        out.add(PlayerAction.pass(seat));
                    }
                }
                break;
            default:
                break;
        }
        return out;
    }

    private List<Integer> findFirstSameSuitThree(int seat) {
        for (int s = 0; s < 3; s++) {
            int base = s * 9;
            List<Integer> collected = new ArrayList<Integer>(3);
            for (int i = 0; i < 9 && collected.size() < 3; i++) {
                int c = hands[seat].getClosedCount(base + i);
                for (int k = 0; k < c && collected.size() < 3; k++) {
                    collected.add(base + i);
                }
            }
            if (collected.size() == 3) {
                return collected;
            }
        }
        return null;
    }

    public boolean hasAnyDiscardClaimOption(int seat, int discarder, int tile) {
        if (canHuOnLastDiscard(seat)) {
            return true;
        }
        if (canPeng(seat, discarder, tile)) {
            return true;
        }
        if (canMinGang(seat, discarder, tile)) {
            return true;
        }
        return !getChiOptions(seat, discarder, tile).isEmpty();
    }

    public boolean canHuOnLastDiscard(int seat) {
        if (lastDiscardTile < 0 || lastDiscardSeat == seat || wonFlags[seat]) {
            return false;
        }
        return rule.evaluateWin(
            this, seat, lastDiscardTile, false, false, false, liveWall.isEmpty()).isValid();
    }

    public boolean canRobAnGangWithThirteenOrphans(int seat, int tile) {
        if (!rule.supportsRiichi() || !rule.allowsThirteenOrphans() || !hands[seat].isMenzen() || hands[seat].getDrawnTile() >= 0
            || !MahjongTile.isValidBasicId(tile)) {
            return false;
        }
        int[] probe = hands[seat].getClosedCountsCopy();
        if (probe[tile] >= 4) {
            return false;
        }
        probe[tile]++;
        return AgariHelper.isThirteenOrphans(probe, 0)
            && rule.evaluateWin(this, seat, tile, false, true, false, false).isValid();
    }

    public boolean canPeng(int seat, int discarder, int tile) {
        if (riichiFlags[seat] || wonFlags[seat] || seat == discarder || !MahjongTile.isValidBasicId(tile)) {
            return false;
        }
        if (liveWall.isEmpty()) {
            return false;
        }
        return rule.canClaimTile(this, seat, tile) && hands[seat].getClosedCount(tile) >= 2;
    }

    public boolean canMinGang(int seat, int discarder, int tile) {
        if (riichiFlags[seat] || wonFlags[seat] || seat == discarder || !MahjongTile.isValidBasicId(tile)) {
            return false;
        }
        if (rule.getDeadWallSize() > 0 && getTotalKongCount() >= 4) {
            return false;
        }
        if (liveWall.isEmpty()) {
            return false;
        }
        return rule.canClaimTile(this, seat, tile) && hands[seat].getClosedCount(tile) >= 3;
    }

    public boolean isKuikaeForbidden(int tileId) {
        return MahjongTile.isValidBasicId(tileId) && kuikaeForbidden[tileId];
    }

    public List<List<Integer>> getChiOptions(int seat, int discarder, int tile) {
        if (!rule.allowsChi() || riichiFlags[seat] || wonFlags[seat] || !MahjongTile.isValidBasicId(tile)) {
            return Collections.emptyList();
        }
        if (liveWall.isEmpty()) {
            return Collections.emptyList();
        }
        if (seat != nextActiveSeat(discarder) || tile >= 27) {
            return Collections.emptyList();
        }
        if (!rule.canClaimTile(this, seat, tile)) {
            return Collections.emptyList();
        }
        int base = (tile / 9) * 9;
        int idx = tile % 9;
        List<List<Integer>> options = new ArrayList<List<Integer>>();
        for (int start = idx - 2; start <= idx; start++) {
            if (start < 0 || start > 6) {
                continue;
            }
            int a = base + start;
            int b = a + 1;
            int c = a + 2;
            boolean ok = true;
            if (a != tile && hands[seat].getClosedCount(a) == 0) {
                ok = false;
            }
            if (b != tile && hands[seat].getClosedCount(b) == 0) {
                ok = false;
            }
            if (c != tile && hands[seat].getClosedCount(c) == 0) {
                ok = false;
            }
            if (ok) {
                options.add(Arrays.asList(a, b, c));
            }
        }
        return options;
    }

    public boolean canChi(int seat, int discarder, int tile, List<Integer> meldTiles) {
        if (meldTiles == null || meldTiles.size() != 3) {
            return false;
        }
        List<Integer> sorted = new ArrayList<Integer>(meldTiles);
        Collections.sort(sorted);
        for (List<Integer> opt : getChiOptions(seat, discarder, tile)) {
            if (opt.equals(sorted)) {
                return true;
            }
        }
        return false;
    }

    public int findPengMeldIndex(int seat, int tile) {
        List<Meld> melds = hands[seat].getMelds();
        for (int i = 0; i < melds.size(); i++) {
            Meld m = melds.get(i);
            if (m.getType() == MeldType.PENG && m.getFirstTile() == tile) {
                return i;
            }
        }
        return -1;
    }

    public int nextActiveSeat(int fromSeat) {
        int next = fromSeat;
        for (int i = 0; i < 4; i++) {
            next = (next + 1) % 4;
            if (!wonFlags[next]) {
                return next;
            }
        }
        return -1;
    }

    public int countActivePlayers() {
        int active = 0;
        for (boolean w : wonFlags) {
            if (!w) {
                active++;
            }
        }
        return active;
    }

    public int[] getVisibleTileCountsForSeat(int observerSeat) {
        int[] vis = new int[MahjongTile.BASIC_TILE_KIND_COUNT];
        int[] own = hands[observerSeat].getClosedWithDrawnCopy();
        for (int i = 0; i < vis.length; i++) {
            vis[i] += own[i];
        }
        for (int s = 0; s < 4; s++) {
            for (Meld m : hands[s].getMelds()) {
                if (m.getType() == MeldType.AN_GANG && s != observerSeat) {
                    continue;
                }
                for (int t : m.getTiles()) {
                    vis[t]++;
                }
            }
            for (int t : rivers[s]) {
                vis[t]++;
            }
        }
        for (int d : getRevealedDoraIndicators()) {
            vis[d]++;
        }
        return vis;
    }

    public List<Integer> getRevealedDoraIndicators() {
        if (deadWall.isEmpty() || revealedDoraCount <= 0) {
            return Collections.emptyList();
        }
        int limit = Math.min(revealedDoraCount, deadWall.size());
        List<Integer> indicators = new ArrayList<Integer>(limit);
        for (int i = 0; i < limit; i++) {
            // 王牌区尾部倒序或固定偶数位放宝牌指示牌
            indicators.add(deadWall.get(deadWall.size() - 1 - 2 * i));
        }
        return indicators;
    }

    public List<Integer> getRevealedUradoraIndicators() {
        if (deadWall.isEmpty() || revealedDoraCount <= 0) {
            return Collections.emptyList();
        }
        int limit = Math.min(revealedDoraCount, deadWall.size());
        List<Integer> indicators = new ArrayList<Integer>(limit);
        for (int i = 0; i < limit; i++) {
            int idx = deadWall.size() - 2 - 2 * i;
            if (idx >= 0) {
                indicators.add(deadWall.get(idx));
            }
        }
        return indicators;
    }

    // ---------------- 状态 Getter & 分值/守恒校验辅助 ----------------

    public MahjongRule getRule() {
        return rule;
    }

    public GamePhase getPhase() {
        return phase;
    }

    public boolean isRoundOver() {
        return phase == GamePhase.AGARI || phase == GamePhase.RYUKYOKU;
    }

    public PlayerHand getHand(int seat) {
        return hands[seat];
    }

    public List<Integer> getRiver(int seat) {
        return Collections.unmodifiableList(rivers[seat]);
    }

    public boolean hasEverDiscarded(int seat, int tileId) {
        return MahjongTile.isValidBasicId(tileId) && everDiscarded[seat][tileId];
    }

    public int getScore(int seat) {
        return scores[seat];
    }

    public void addScore(int seat, int delta) {
        scores[seat] += delta;
    }

    public int[] getScoresCopy() {
        return Arrays.copyOf(scores, 4);
    }

    public void setScoresForRestore(int[] restoredScores) {
        if (restoredScores == null || restoredScores.length < 4) {
            return;
        }
        for (int s = 0; s < 4; s++) {
            this.scores[s] = restoredScores[s];
            this.initialRoundScores[s] = restoredScores[s];
        }
    }

    public int getPot() {
        return pot;
    }

    public void addToPot(int amount) {
        this.pot += amount;
    }

    public int claimPot() {
        int p = this.pot;
        this.pot = 0;
        return p;
    }

    public int getHonba() {
        return honba;
    }

    public int getDealerSeat() {
        return dealerSeat;
    }

    public int getPrevalentWind() {
        return prevalentWind;
    }

    public int getSeatWind(int seat) {
        int offset = (seat - dealerSeat + 4) % 4;
        return 27 + offset;
    }

    public int getCurrentSeat() {
        return currentSeat;
    }

    public boolean isWon(int seat) {
        return wonFlags[seat];
    }

    public TileSuit getLackSuit(int seat) {
        return lackSuits[seat];
    }

    public boolean isDoubleRiichi(int seat) {
        return riichiFlags[seat] && doubleRiichiFlags[seat];
    }
    public boolean isRiichi(int seat) {
        return riichiFlags[seat];
    }

    public boolean isTenpaiLocked(int seat) {
        return seat >= 0 && seat < 4 && (tenpaiLocked[seat] || riichiFlags[seat]);
    }

    public void setTenpaiLockedForTest(int seat, boolean locked) {
        if (seat >= 0 && seat < 4) {
            this.tenpaiLocked[seat] = locked;
        }
    }

    /**
     * 在「禁止换听」模式下确认报听并打出指定切牌，成功后永久锁定该座位直至本局结束。
     */
    public ActionResult applyLockedTenpaiDiscard(int seat, int tile) {
        if (seat < 0 || seat >= 4 || phase != GamePhase.DISCARD || seat != currentSeat || wonFlags[seat]
                || rule.supportsRiichi() || ruleSettings.isAllowTenpaiChange() || tenpaiLocked[seat]) {
            return ActionResult.rejected("当前不可报听出牌");
        }
        if (!MahjongTile.isValidBasicId(tile) || hands[seat].getTotalHeldCount(tile) <= 0) {
            return ActionResult.rejected("手牌中没有该报听切牌");
        }
        if (!canDiscardTile(seat, tile)) {
            return ActionResult.rejected("当前规则禁止打出该牌");
        }
        int[] afterCounts = hands[seat].getClosedWithDrawnCopy();
        afterCounts[tile]--;
        List<Integer> waits = computeValidWaitsFromCounts(seat, afterCounts);
        if (waits.isEmpty()) {
            return ActionResult.rejected("打出该牌后未构成有效听牌，无法报听锁牌");
        }
        tenpaiLocked[seat] = true;
        emitVfx(MahjongVfxCatalog.VfxType.TENPAI_LOCK, seat, -1,
            MahjongVfxCatalog.seatBit(seat), MahjongVfxCatalog.WinTier.NORMAL, false);
        return executeDiscard(seat, tile);
    }

    public boolean isIppatsuEligible(int seat) {
        return ippatsuFlags[seat];
    }

    public boolean isSameTurnFuriten(int seat) {
        return sameTurnFuriten[seat];
    }

    public boolean isRiichiBanned(int seat) {
        return skills != null && skills.riichiBanned(seat);
    }

    public boolean anyOpponentRiichiOrTenpai(int seat) {
        for (int o = 0; o < 4; o++) {
            if (o != seat && !wonFlags[o] && (riichiFlags[o] || isTenpai(o))) {
                return true;
            }
        }
        return false;
    }

    /** Bitmask of tile IDs (0..33) in seat's hand that would directly deal in to an active opponent's Ron. */
    public long dealInDangerMask(int seat) {
        if (seat < 0 || seat >= 4) return 0L;
        int[] mine = hands[seat].getClosedWithDrawnCopy();
        long mask = 0L;
        for (int t = 0; t < MahjongTile.BASIC_TILE_KIND_COUNT; t++) {
            if (mine[t] <= 0) continue;
            for (int o = 0; o < 4; o++) {
                if (o == seat || wonFlags[o] || (!riichiFlags[o] && !isTenpai(o))) continue;
                if (isFuriten(o) || hands[o].getDrawnTile() >= 0) continue;
                int[] oppClosed = hands[o].getClosedCountsCopy();
                if (oppClosed[t] >= 4) continue;
                if (rule.evaluateWin(this, o, t, false, false, false, false).isValid()) {
                    mask |= 1L << t;
                    break;
                }
            }
        }
        return mask;
    }

    public boolean isRiichiFuriten(int seat) {
        return riichiFuriten[seat];
    }

    public void setSameTurnFuritenForTest(int seat, boolean value) {
        this.sameTurnFuriten[seat] = value;
    }

    public void setRiichiForTest(int seat, boolean value) {
        this.riichiFlags[seat] = value;
    }

    public void setRiichiFuritenForTest(int seat, boolean value) {
        this.riichiFuriten[seat] = value;
    }

    public void recordDiscardHistoryForTest(int seat, int tileId) {
        everDiscarded[seat][tileId] = true;
    }

    public boolean isFuriten(int seat) {
        if (!rule.supportsRiichi()) {
            return false;
        }
        if (sameTurnFuriten[seat] || riichiFuriten[seat]) {
            return true;
        }
        List<Integer> waits = UkeireHelper.findTenpaiWaits(
            hands[seat],
            rule.allowsSevenPairs(),
            rule.allowsQuadSevenPairs(),
            rule.allowsThirteenOrphans(),
            rule.allowsAllUnrelated(),
            rule.includesHonors()
        );
        for (int w : waits) {
            if (everDiscarded[seat][w]) {
                return true;
            }
        }
        return false;
    }

    public boolean isFirstTurnUninterrupted() {
        return firstTurnUninterrupted;
    }

    public List<Integer> getFirstRoundDiscards() {
        return Collections.unmodifiableList(firstRoundDiscards);
    }

    private void emitVfx(MahjongVfxCatalog.VfxType type,
                         int actorSeat,
                         int sourceSeat,
                         int actorMask,
                         MahjongVfxCatalog.WinTier winTier,
                         boolean specialBonus) {
        emitVfx(type, actorSeat, sourceSeat, actorMask, winTier, specialBonus,
            MahjongVfxCatalog.WinVoiceTier.NONE, MahjongVfxCatalog.SpecialWinCallout.NONE);
    }

    private void emitVfx(MahjongVfxCatalog.VfxType type,
                         int actorSeat,
                         int sourceSeat,
                         int actorMask,
                         MahjongVfxCatalog.WinTier winTier,
                         boolean specialBonus,
                         MahjongVfxCatalog.WinVoiceTier winVoiceTier,
                         MahjongVfxCatalog.SpecialWinCallout specialWinCallout) {
        if (recentVfxEvents.size() >= MahjongVfxCatalog.MAX_RECENT_EVENTS) {
            recentVfxEvents.remove(0);
        }
        recentVfxEvents.add(new MahjongVfxCatalog.VfxEvent(
            nextVfxSeq++, type, actorSeat, sourceSeat, actorMask, winTier, specialBonus,
            winVoiceTier, specialWinCallout));
    }

    public List<MahjongVfxCatalog.VfxEvent> getRecentVfxEvents() {
        return Collections.unmodifiableList(new ArrayList<MahjongVfxCatalog.VfxEvent>(recentVfxEvents));
    }

    public long getNextVfxSeq() {
        return nextVfxSeq;
    }

    public void setNextVfxSeq(long nextVfxSeq) {
        if (nextVfxSeq > 0L) {
            this.nextVfxSeq = nextVfxSeq;
        }
    }

    public int getTotalKongCount() {
        int count = 0;
        for (int s = 0; s < 4; s++) {
            for (Meld m : hands[s].getMelds()) {
                if (m.isGang()) {
                    count++;
                }
            }
        }
        return count;
    }

    public int getKongPlayersCount() {
        int players = 0;
        for (int s = 0; s < 4; s++) {
            for (Meld m : hands[s].getMelds()) {
                if (m.isGang()) {
                    players++;
                    break;
                }
            }
        }
        return players;
    }

    public List<GangTaxRecord> getGangTaxRecords() {
        return Collections.unmodifiableList(gangTaxRecords);
    }

    public int getRemainingLiveWallTiles() {
        return liveWall.size();
    }

    public int getDeadWallSize() {
        return deadWall.size();
    }

    public int getRemainingWallTiles() {
        return liveWall.size() + deadWall.size();
    }

    public int getTotalPlayerClosedTiles() {
        int sum = 0;
        for (int s = 0; s < 4; s++) {
            sum += hands[s].getClosedTileCount();
        }
        return sum;
    }

    public int getTotalMeldTiles() {
        int sum = 0;
        for (int s = 0; s < 4; s++) {
            sum += hands[s].getMeldTileCount();
        }
        return sum;
    }

    public int getTotalDiscardTiles() {
        int sum = 0;
        for (int s = 0; s < 4; s++) {
            sum += rivers[s].size();
        }
        return sum;
    }

    public int getTotalFlowerTiles() {
        int sum = 0;
        for (int s = 0; s < 4; s++) {
            sum += hands[s].getFlowerCount();
        }
        return sum;
    }

    public int getStepCount() {
        return stepCount;
    }

    public int getTurnCount() {
        return turnCount;
    }

    public int getLastDiscardSeat() {
        return lastDiscardSeat;
    }

    public int getLastDiscardTile() {
        return lastDiscardTile;
    }

    public boolean isWaitingForAction(int seat) {
        return phase == GamePhase.WAIT_ACTION && eligibleClaimants[seat] && pendingClaims[seat] == null;
    }

    public boolean isWaitRobKong() {
        return waitRobKong;
    }

    public boolean isWaitRobAnGang() {
        return waitRobAnGang;
    }

    public int getPendingKongTile() {
        return pendingKongTile;
    }

    public boolean isLastDrawWasRinshan() {
        return lastDrawWasRinshan;
    }

    public boolean isLastDrawWasLastTile() {
        return lastDrawWasLastTile;
    }

    public GameResult getResult() {
        return result;
    }

    private static boolean hasAnyNonZero(int[] arr) {
        for (int v : arr) {
            if (v != 0) {
                return true;
            }
        }
        return false;
    }

    public static final class TenpaiCutOption {
        private final int discardTile;
        private final List<Integer> waits;

        public TenpaiCutOption(int discardTile, List<Integer> waits) {
            this.discardTile = discardTile;
            this.waits = Collections.unmodifiableList(new ArrayList<Integer>(waits));
        }

        public int getDiscardTile() {
            return discardTile;
        }

        public List<Integer> getWaits() {
            return waits;
        }
    }

    /**
     * 综合规则策略与自定义开关判定指定座位当前能否打出该牌（含定缺、食替、立直锁定与「听牌后不可换听」开关）。
     */
    public boolean canDiscardTile(int seat, int tileId) {
        if (!rule.canDiscard(this, seat, tileId)) {
            return false;
        }
        if (riichiFlags[seat] && phase == GamePhase.DISCARD && seat == currentSeat) {
            return tileId == hands[seat].getDrawnTile();
        }
        if (!ruleSettings.isAllowTenpaiChange()
            && tenpaiLocked[seat]
            && phase == GamePhase.DISCARD
            && seat == currentSeat) {
            PlayerHand hand = hands[seat];
            if (hand.getDrawnTile() >= 0 && hand.getClosedTileCount() % 3 == 2) {
                List<Integer> oldWaits = rule.getValidTenpaiWaits(this, seat, hand);
                if (!oldWaits.isEmpty()) {
                    if (tileId == hand.getDrawnTile()) {
                        return true;
                    }
                    int[] afterCounts = hand.getClosedWithDrawnCopy();
                    if (tileId < 0 || tileId >= afterCounts.length || afterCounts[tileId] <= 0) {
                        return false;
                    }
                    afterCounts[tileId]--;
                    List<Integer> newWaits = computeValidWaitsFromCounts(seat, afterCounts);
                    return !newWaits.isEmpty() && newWaits.equals(oldWaits);
                }
            }
        }
        return true;
    }

    private boolean preservesWaitsAfterAnGang(int seat, int kongTile, List<Integer> oldWaits) {
        if (oldWaits == null || oldWaits.isEmpty()) {
            return true;
        }
        int[] counts = hands[seat].getClosedWithDrawnCopy();
        if (kongTile < 0 || kongTile >= counts.length || counts[kongTile] < 4) {
            return false;
        }
        counts[kongTile] -= 4;
        boolean isMcr = "guobiao".equals(rule.getRuleId());
        List<Integer> waitsAfter = UkeireHelper.findTenpaiWaits(
            counts,
            hands[seat].getMeldCount() + 1,
            rule.allowsSevenPairs(),
            rule.allowsQuadSevenPairs(),
            rule.allowsThirteenOrphans(),
            rule.allowsAllUnrelated(),
            isMcr,
            rule.includesHonors()
        );
        return !waitsAfter.isEmpty() && waitsAfter.equals(oldWaits);
    }

    private List<Integer> computeValidWaitsFromCounts(int seat, int[] counts13) {
        TileSuit lack = rule.getLackSuit(this, seat);
        if (lack != null) {
            for (int c = lack.getStartId(); c < lack.getStartId() + 9; c++) {
                if (counts13[c] > 0) {
                    return Collections.emptyList();
                }
            }
            for (Meld m : hands[seat].getMelds()) {
                for (int mt : m.getTiles()) {
                    if (MahjongTile.suitOf(mt) == lack) {
                        return Collections.emptyList();
                    }
                }
            }
        }
        boolean isMcr = "guobiao".equals(rule.getRuleId());
        List<Integer> rawWaits = UkeireHelper.findTenpaiWaits(
            counts13, hands[seat].getMeldCount(),
            rule.allowsSevenPairs(),
            rule.allowsQuadSevenPairs(),
            rule.allowsThirteenOrphans(),
            rule.allowsAllUnrelated(),
            isMcr,
            rule.includesHonors()
        );
        if (isMcr) {
            boolean requireEightFan = (ruleSettings == null || ruleSettings.isMcrEightFanMinimum());
            List<Meld> melds = hands[seat].getMelds();
            int flowerCount = hands[seat].getFlowerCount();
            int seatWind = getSeatWind(seat);
            List<Integer> filtered = new ArrayList<Integer>();
            for (int w : rawWaits) {
                if (io.github.hiroaaaa.ballsports.mahjong.core.engine.rules.McrRule.classifyWaitEligibility(
                    counts13, melds, flowerCount, seatWind, prevalentWind, requireEightFan, w,
                    io.github.hiroaaaa.ballsports.mahjong.core.engine.rules.McrRule.publicCopies(this, w, false) == 3)
                    != io.github.hiroaaaa.ballsports.mahjong.core.engine.rules.McrRule.WAIT_INVALID) {
                    filtered.add(w);
                }
            }
            return filtered;
        }
        if (lack == null) {
            return rawWaits;
        }
        List<Integer> waits = new ArrayList<Integer>();
        for (int w : rawWaits) {
            if (MahjongTile.suitOf(w) != lack) {
                waits.add(w);
            }
        }
        return waits;
    }

    /**
     * 计算指定座位当前出牌阶段全部合法可听切牌及对应听牌列表（适配四套全部规则）。
     */
    public List<TenpaiCutOption> getTenpaiDiscardCandidates(int seat) {
        if (seat < 0 || seat > 3 || wonFlags[seat] || riichiFlags[seat]
            || phase != GamePhase.DISCARD || seat != currentSeat) {
            return Collections.emptyList();
        }
        int[] base = hands[seat].getClosedWithDrawnCopy();
        List<TenpaiCutOption> out = new ArrayList<TenpaiCutOption>();

        for (int t = 0; t < MahjongTile.BASIC_TILE_KIND_COUNT; t++) {
            if (base[t] <= 0 || !canDiscardTile(seat, t)) {
                continue;
            }
            base[t]--;
            List<Integer> waits = computeValidWaitsFromCounts(seat, base);
            if (!waits.isEmpty()) {
                out.add(new TenpaiCutOption(t, waits));
            }
            base[t]++;
        }
        return out;
    }

    /**
     * 供规则校验工具使用的简化听牌判断（自动传入当前手牌 13 张并检查是否至少有一个有效等待牌）。
     */
    public boolean isTenpai(int seat) {
        return !rule.getValidTenpaiWaits(this, seat, hands[seat]).isEmpty();
    }

    public int getStandardShanten(int seat) {
        return ShantenHelper.calculateShanten(
            hands[seat],
            rule.allowsSevenPairs(),
            rule.allowsQuadSevenPairs(),
            rule.allowsThirteenOrphans()
        );
    }

    public boolean isAutoDiscard(int seat) {
        return seat >= 0 && seat < 4 && autoDiscardAfterTenpai[seat];
    }

    public boolean isAutoDiscardEligible(int seat) {
        if (seat < 0 || seat > 3 || wonFlags[seat]) {
            return false;
        }
        if (phase == GamePhase.INIT || phase == GamePhase.SKILL_SELECT || phase == GamePhase.EXCHANGE
            || phase == GamePhase.LACK_SELECTION || isRoundOver()) {
            return false;
        }
        return riichiFlags[seat] || tenpaiLocked[seat] || isTenpai(seat);
    }

    public ActionResult setAutoDiscard(int seat, boolean enabled) {
        if (seat < 0 || seat > 3) {
            return ActionResult.rejected("无效座位");
        }
        if (!enabled) {
            autoDiscardAfterTenpai[seat] = false;
            return ActionResult.ok();
        }
        if (!isAutoDiscardEligible(seat)) {
            return ActionResult.rejected("仅在已听牌或立直后可开启自动出牌");
        }
        autoDiscardAfterTenpai[seat] = true;
        return ActionResult.ok();
    }

    public void clearAutoDiscard(int seat) {
        if (seat >= 0 && seat < 4) {
            autoDiscardAfterTenpai[seat] = false;
        }
    }

    public void clearAllAutoDiscard() {
        Arrays.fill(autoDiscardAfterTenpai, false);
    }

    /**
     * 为开启「听牌/立直后自动出牌」的座位决策下一步自动动作：
     * - 常规四模式：存在合法和牌（自摸/荣和/抢杠）时优先执行 HU；WAIT_ACTION 无荣和时 PASS；DISCARD 阶段摸切。
     * - 灵韵立直（{@code skills != null}）安全打断：
     *   1) 灵犀避铳触发放铳预警（{@code dangerMask != 0}）时立即返回 null 交还操作权；
     *   2) 摸到可自摸（Tsumo）、他人打出可荣和（Ron）、或可暗杠/加杠时立即返回 null 暂停自动出牌并交还玩家；
     *   3) 其余情形安全摸切刚摸入的牌 / WAIT_ACTION 自动 PASS，维持 136 张牌与立直/振听状态严格守恒。
     */
    public PlayerAction decideAutoDiscardAction(int seat) {
        if (!isAutoDiscard(seat) || wonFlags[seat] || isRoundOver()) {
            return null;
        }
        List<PlayerAction> legal = getLegalActionsForSeat(seat);
        if (legal.isEmpty()) {
            return null;
        }
        if (skills != null) {
            if (phase == GamePhase.DISCARD && currentSeat == seat && skills.dangerMask(seat) != 0L) {
                return null;
            }
            for (int i = 0; i < legal.size(); i++) {
                ActionType t = legal.get(i).getType();
                if (t == ActionType.HU) {
                    return null;
                }
                if (phase == GamePhase.DISCARD && currentSeat == seat
                    && (t == ActionType.AN_GANG || t == ActionType.JIA_GANG)) {
                    return null;
                }
            }
        } else {
            for (int i = 0; i < legal.size(); i++) {
                PlayerAction act = legal.get(i);
                if (act.getType() == ActionType.HU) {
                    return act;
                }
            }
        }
        if (phase == GamePhase.WAIT_ACTION) {
            for (int i = 0; i < legal.size(); i++) {
                PlayerAction act = legal.get(i);
                if (act.getType() == ActionType.PASS) {
                    return act;
                }
            }
            return null;
        }
        if (phase == GamePhase.DISCARD && currentSeat == seat) {
            int drawn = hands[seat].getDrawnTile();
            if (drawn >= 0 && canDiscardTile(seat, drawn)) {
                return PlayerAction.discard(seat, drawn);
            }
        }
        return null;
    }
}
