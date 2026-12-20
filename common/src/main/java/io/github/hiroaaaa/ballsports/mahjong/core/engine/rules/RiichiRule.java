package io.github.hiroaaaa.ballsports.mahjong.core.engine.rules;

import io.github.hiroaaaa.ballsports.mahjong.core.engine.MahjongMode;
import io.github.hiroaaaa.ballsports.mahjong.core.algo.AgariHelper;
import io.github.hiroaaaa.ballsports.mahjong.core.algo.ShantenHelper;
import io.github.hiroaaaa.ballsports.mahjong.core.algo.UkeireHelper;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.MahjongGame;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.MahjongRule;
import io.github.hiroaaaa.ballsports.mahjong.core.model.MahjongTile;
import io.github.hiroaaaa.ballsports.mahjong.core.model.Meld;
import io.github.hiroaaaa.ballsports.mahjong.core.model.MeldType;
import io.github.hiroaaaa.ballsports.mahjong.core.model.PlayerHand;
import io.github.hiroaaaa.ballsports.mahjong.core.model.TileSuit;

import java.util.ArrayList;
import java.util.List;

/**
 * 日本立直麻将规则引擎：
 * - 136 张牌池，王牌区严格隔离 14 张，含表宝牌与里宝牌翻开；
 * - 完整振听状态机：舍牌振听、同巡振听、立直振听均禁止荣和；
 * - 役种校验（无役严禁和牌）、符数与满贯/跳满/倍满/三倍满/役满精确算分；
 * - 支持四风连打、四家立直、四杠散了与荒牌流局听牌罚符。
 */
public final class RiichiRule implements MahjongRule {
    private final boolean spirit;

    public RiichiRule() {
        this(false);
    }

    public RiichiRule(boolean spirit) {
        this.spirit = spirit;
    }


    @Override
    public String getRuleId() {
        return spirit ? MahjongMode.SPIRIT_RIICHI.id() : "riichi";
    }

    @Override
    public String getDisplayName() {
        return spirit ? "灵韵立直" : "日本立直麻将";
    }

    @Override
    public int getInitialScore() {
        return 25000;
    }

    @Override
    public int getTotalTileCount() {
        return 136;
    }

    @Override
    public boolean includesHonors() {
        return true;
    }

    @Override
    public boolean includesFlowers() {
        return false;
    }

    @Override
    public int getDeadWallSize() {
        return 14;
    }

    @Override
    public boolean allowsChi() {
        return true;
    }

    @Override
    public boolean allowsMultiWin() {
        return false; // 头跳截胡（按放铳者下家顺位）
    }

    @Override
    public boolean continuesAfterWin() {
        return false;
    }

    @Override
    public boolean allowsSevenPairs() {
        return true;
    }

    @Override
    public boolean allowsQuadSevenPairs() {
        return false;
    }

    @Override
    public boolean allowsThirteenOrphans() {
        return true;
    }

    @Override
    public boolean allowsAllUnrelated() {
        return false;
    }

    @Override
    public boolean hasExchangePhase() {
        return false;
    }

    @Override
    public boolean hasLackSelectionPhase() {
        return false;
    }

    @Override
    public boolean supportsRiichi() {
        return true;
    }

    @Override
    public boolean canDiscard(MahjongGame game, int seat, int tileId) {
        if (!MahjongTile.isValidBasicId(tileId)) {
            return false;
        }
        if (game.isRiichi(seat)) {
            return game.getHand(seat).getDrawnTile() == tileId;
        }
        if (!game.isKuikaeForbidden(tileId)) {
            return true;
        }
        // 食替防死锁兜底：仅当手里全是非食替禁牌时禁止食替；若手里全为禁牌则放行避免相公死锁
        PlayerHand hand = game.getHand(seat);
        for (int t = 0; t < MahjongTile.BASIC_TILE_KIND_COUNT; t++) {
            if (hand.getTotalHeldCount(t) > 0 && !game.isKuikaeForbidden(t)) {
                return false;
            }
        }
        return true;
    }

    @Override
    public boolean canClaimTile(MahjongGame game, int seat, int tileId) {
        return MahjongTile.isValidBasicId(tileId) && !game.isRiichi(seat);
    }

    @Override
    public boolean canDeclareSelfKong(MahjongGame game, int seat, int tileId, boolean isAnGang) {
        if (!MahjongTile.isValidBasicId(tileId) || game.getTotalKongCount() >= 4) {
            return false;
        }
        if (!game.isRiichi(seat)) {
            return true;
        }
        // 立直后仅允许不改变听牌等待列表且不破坏原有顺子结构的暗杠
        if (!isAnGang) {
            return false;
        }
        PlayerHand hand = game.getHand(seat);
        int[] before = hand.getClosedCountsCopy();
        List<Integer> waitsBefore = UkeireHelper.findTenpaiWaits(
            before, hand.getMeldCount(), true, false, true, false, true);
        int[] after = hand.getClosedWithDrawnCopy();
        if (after[tileId] < 4) {
            return false;
        }
        after[tileId] -= 4;
        List<Integer> waitsAfter = UkeireHelper.findTenpaiWaits(
            after, hand.getMeldCount() + 1, true, false, true, false, true);
        if (waitsBefore.isEmpty() || !waitsBefore.equals(waitsAfter)) {
            return false;
        }
        // 核查所有等待牌：不能在任何顺子结构中拆掉 tileId
        for (int w : waitsBefore) {
            if (before[w] >= 4) {
                continue;
            }
            int[] probe = java.util.Arrays.copyOf(before, before.length);
            probe[w]++;
            List<AgariHelper.WinDecomposition> decs = AgariHelper.findAllDecompositions(
                probe, hand.getMeldCount(), true, false, true, false);
            for (AgariHelper.WinDecomposition d : decs) {
                for (AgariHelper.ClosedGroup g : d.getClosedGroups()) {
                    if (g.isSequence()) {
                        for (int k = 0; k < 3; k++) {
                            if (g.getTile(k) == tileId) {
                                return false;
                            }
                        }
                    }
                }
            }
        }
        return true;
    }

    @Override
    public boolean canDeclareRiichi(MahjongGame game, int seat, int discardTileId) {
        if (!MahjongTile.isValidBasicId(discardTileId)) {
            return false;
        }
        PlayerHand hand = game.getHand(seat);
        if (game.isRiichi(seat) || game.isRiichiBanned(seat) || !hand.isMenzen() || game.getScore(seat) < 1000) {
            return false;
        }
        if (game.getRemainingLiveWallTiles() < 4) {
            return false;
        }
        int[] closed = hand.getClosedWithDrawnCopy();
        if (closed[discardTileId] <= 0) {
            return false;
        }
        closed[discardTileId]--;
        // 严禁仅靠自己手里已抱 4 张的“虚听牌”宣立直
        List<Integer> waits = UkeireHelper.findTenpaiWaits(
            closed, hand.getMeldCount(), true, false, true, false, true);
        return !waits.isEmpty();
    }

    @Override
    public WinEvaluation evaluateWin(MahjongGame game,
                                     int seat,
                                     int winningTile,
                                     boolean tsumo,
                                     boolean isRobbingKong,
                                     boolean isRinshan,
                                     boolean isLastTile) {
        if (!MahjongTile.isValidBasicId(winningTile)) {
            return WinEvaluation.invalid();
        }
        // 振听检查：舍牌振听、同巡振听、立直振听任一激活即禁止荣和
        if (!tsumo && game.isFuriten(seat)) {
            return WinEvaluation.invalid();
        }
        PlayerHand hand = game.getHand(seat);
        int[] closed = RuleEvalUtil.buildClosedCountsForWin(hand, winningTile, tsumo);
        if (closed == null) {
            return WinEvaluation.invalid();
        }

        List<AgariHelper.WinDecomposition> decomps = AgariHelper.findAllDecompositions(
            closed, hand.getMeldCount(), true, false, true, false);
        if (decomps.isEmpty()) {
            return WinEvaluation.invalid();
        }

        boolean dealer = (seat == game.getDealerSeat());
        int seatWind = game.getSeatWind(seat);
        int prevalentWind = game.getPrevalentWind();
        boolean menzen = hand.isMenzen();
        boolean riichi = game.isRiichi(seat);
        boolean ippatsu = game.isIppatsuEligible(seat);

        WinEvaluation best = WinEvaluation.invalid();
        for (AgariHelper.WinDecomposition dec : decomps) {
            WinEvaluation ev = evaluateDecomposition(
                game, seat, hand, closed, dec, winningTile, tsumo, dealer, menzen,
                riichi, game.isDoubleRiichi(seat), ippatsu, isRobbingKong, isRinshan, isLastTile, seatWind, prevalentWind);
            if (ev.isValid() && (!best.isValid() || ev.getPoints() > best.getPoints()
                || (ev.getPoints() == best.getPoints() && ev.getFan() > best.getFan()))) {
                best = ev;
            }
        }
        return best;
    }

    private WinEvaluation evaluateDecomposition(MahjongGame game, int seat,
                                                PlayerHand hand,
                                                int[] closed,
                                                AgariHelper.WinDecomposition dec,
                                                int winningTile,
                                                boolean tsumo,
                                                boolean dealer,
                                                boolean menzen,
                                                boolean riichi,
                                                boolean doubleRiichi,
                                                boolean ippatsu,
                                                boolean isRobbingKong,
                                                boolean isRinshan,
                                                boolean isLastTile,
                                                int seatWind,
                                                int prevalentWind) {
        List<String> yaku = new ArrayList<String>();
        int han = 0;
        List<Meld> melds = hand.getMelds();

        // 1. 役满判定
        if (dec.getShape() == AgariHelper.WinShape.THIRTEEN_ORPHANS) {
            yaku.add("国士无双");
            int basePts = 8000;
            int totalPts = computeTotalWinningScore(basePts, dealer);
            return WinEvaluation.valid(13, 0, totalPts, yaku);
        }

        if (RuleEvalUtil.isAllHonors(closed, melds)) {
            yaku.add("字一色");
            return WinEvaluation.valid(13, 0, computeTotalWinningScore(8000, dealer), yaku);
        }
        int kongs = 0;
        for (Meld meld : melds) if (meld.isGang()) kongs++;
        if (kongs == 4) {
            yaku.add("四杠子");
            return WinEvaluation.valid(13, 0, computeTotalWinningScore(8000, dealer), yaku);
        }
        if (dec.getShape() == AgariHelper.WinShape.STANDARD) {
            if (isBigFourWinds(closed, melds)) {
                yaku.add("大四喜");
                return WinEvaluation.valid(13, 0, computeTotalWinningScore(8000, dealer), yaku);
            }
            if (isSmallFourWinds(closed, melds, dec.getPairTile())) {
                yaku.add("小四喜");
                return WinEvaluation.valid(13, 0, computeTotalWinningScore(8000, dealer), yaku);
            }
            if (isBigThreeDragons(closed, melds)) {
                yaku.add("大三元");
                return WinEvaluation.valid(13, 0, computeTotalWinningScore(8000, dealer), yaku);
            }
            if (RuleEvalUtil.isAllTerminals(closed, melds)) {
                yaku.add("清老头");
                return WinEvaluation.valid(13, 0, computeTotalWinningScore(8000, dealer), yaku);
            }
            if (countConcealedTriplets(dec, melds, winningTile, tsumo) == 4) {
                yaku.add("四暗刻");
                return WinEvaluation.valid(13, 0, computeTotalWinningScore(8000, dealer), yaku);
            }
        }

        // 2. 普通役种判定（不含宝牌）
        if (riichi) {
            han += doubleRiichi ? 2 : 1;
            yaku.add(doubleRiichi ? "两立直" : "立直");
            if (ippatsu) {
                han += 1;
                yaku.add("一发");
            }
        }
        if (menzen && tsumo) {
            han += 1;
            yaku.add("门前清自摸和");
        }
        if (RuleEvalUtil.isTanyao(closed, melds)) {
            han += 1;
            yaku.add("断幺九");
        }
        if (isRinshan) {
            han += 1;
            yaku.add("岭上开花");
        }
        if (isRobbingKong) {
            han += 1;
            yaku.add("抢杠");
        }
        if (isLastTile && !isRinshan && !isRobbingKong) {
            han += 1;
            yaku.add(tsumo ? "海底捞月" : "河底捞鱼");
        }

        if (dec.getShape() == AgariHelper.WinShape.SEVEN_PAIRS) {
            han += 2;
            yaku.add("七对子");
            if (RuleEvalUtil.isAllTerminalsOrHonors(closed, melds)) {
                han += 2;
                yaku.add("混老头");
            }
        } else {
            // 役牌：中发白 + 场风 + 自风（连风各自+1合计2番）
            int zhong = countTripletForTile(dec, melds, 31);
            int fa = countTripletForTile(dec, melds, 32);
            int bai = countTripletForTile(dec, melds, 33);
            if (zhong > 0) { han += 1; yaku.add("役牌·中"); }
            if (fa > 0) { han += 1; yaku.add("役牌·发"); }
            if (bai > 0) { han += 1; yaku.add("役牌·白"); }
            if (countTripletForTile(dec, melds, prevalentWind) > 0) {
                han += 1;
                yaku.add("场风");
            }
            if (countTripletForTile(dec, melds, seatWind) > 0) {
                han += 1;
                yaku.add("自风");
            }

            if (isPinfu(dec, melds, menzen, winningTile, seatWind, prevalentWind)) {
                han += 1;
                yaku.add("平和");
            }
            if (menzen) {
                int peikouPairs = countIipeikouPairs(dec);
                if (peikouPairs >= 2) {
                    han += 3;
                    yaku.add("二盃口");
                } else if (peikouPairs == 1) {
                    han += 1;
                    yaku.add("一杯口");
                }
            }
            if (isAllTriplets(dec, melds)) {
                han += 2;
                yaku.add("对对胡");
            }
            if (kongs == 3) {
                han += 2;
                yaku.add("三杠子");
            }
            for (int rank = 0; rank < 9; rank++) {
                if (countTripletForTile(dec, melds, rank) > 0 && countTripletForTile(dec, melds, rank + 9) > 0
                    && countTripletForTile(dec, melds, rank + 18) > 0) {
                    han += 2;
                    yaku.add("三色同刻");
                    break;
                }
            }
            if (countConcealedTriplets(dec, melds, winningTile, tsumo) >= 3) {
                han += 2;
                yaku.add("三暗刻");
            }
            if (hasSanshokuDoujun(dec, melds)) {
                int v = menzen ? 2 : 1;
                han += v;
                yaku.add("三色同顺");
            }
            if (hasIttsu(dec, melds)) {
                int v = menzen ? 2 : 1;
                han += v;
                yaku.add("一气通贯");
            }
            if (isSmallThreeDragons(closed, melds, dec.getPairTile())) {
                han += 2;
                yaku.add("小三元");
            }
            if (RuleEvalUtil.isAllTerminalsOrHonors(closed, melds)) {
                han += 2;
                yaku.add("混老头");
            } else if (isChanta(dec, melds)) {
                boolean hasHonor = hasAnyHonor(closed, melds);
                int v = hasHonor ? (menzen ? 2 : 1) : (menzen ? 3 : 2);
                han += v;
                yaku.add(hasHonor ? "混全带幺九" : "纯全带幺九");
            }
        }

        boolean[] hasHonors = new boolean[1];
        int suitCnt = RuleEvalUtil.countUsedNumberedSuits(closed, melds, hasHonors);
        if (suitCnt == 1) {
            if (!hasHonors[0]) {
                int v = menzen ? 6 : 5;
                han += v;
                yaku.add("清一色");
            } else {
                int v = menzen ? 3 : 2;
                han += v;
                yaku.add("混一色");
            }
        }

        // 无役严禁和牌（只有宝牌不算役！）
        if (han == 0) {
            return WinEvaluation.invalid();
        }

        // 3. 宝牌 / 里宝牌统计
        int dora = countDoraTiles(closed, melds, game.getRevealedDoraIndicators());
        if (spirit) dora += game.skills().redCount(seat, tsumo, winningTile, isRobbingKong);
        if (dora > 0) {
            han += dora;
            yaku.add("宝牌x" + dora);
        }
        if (riichi) {
            int ura = countDoraTiles(closed, melds, game.getRevealedUradoraIndicators());
            if (ura > 0) {
                han += ura;
                yaku.add("里宝牌x" + ura);
            }
        }

        // 4. 计算符数与基本点
        int fu = calculateFu(dec, melds, winningTile, tsumo, menzen, yaku.contains("平和"), seatWind, prevalentWind);
        int basePoints = calculateBasePoints(han, fu);
        int totalPoints = computeTotalWinningScore(basePoints, dealer);
        return WinEvaluation.valid(han, fu, totalPoints, yaku);
    }

    private static int calculateFu(AgariHelper.WinDecomposition dec,
                                   List<Meld> melds,
                                   int winningTile,
                                   boolean tsumo,
                                   boolean menzen,
                                   boolean isPinfu,
                                   int seatWind,
                                   int prevalentWind) {
        if (dec.getShape() == AgariHelper.WinShape.SEVEN_PAIRS) {
            return 25;
        }
        if (isPinfu) {
            return tsumo ? 20 : 30;
        }
        int fu = 20;
        if (menzen && !tsumo) {
            fu += 10;
        } else if (tsumo) {
            fu += 2;
        }

        int pair = dec.getPairTile();
        if (pair >= 31 || pair == seatWind || pair == prevalentWind) {
            fu += 2;
        }

        for (Meld m : melds) {
            if (m.getType() == MeldType.CHI) {
                continue;
            }
            boolean yao = MahjongTile.isTerminalOrHonor(m.getFirstTile());
            if (m.getType() == MeldType.PENG) {
                fu += yao ? 4 : 2;
            } else if (m.getType() == MeldType.AN_GANG) {
                fu += yao ? 32 : 16;
            } else {
                fu += yao ? 16 : 8;
            }
        }

        boolean ronTripletConsumed = RuleEvalUtil.canCompleteSequence(dec, winningTile);
        for (AgariHelper.ClosedGroup g : dec.getClosedGroups()) {
            if (g.isSequence()) {
                continue;
            }
            int tile = g.getStartTile();
            boolean yao = MahjongTile.isTerminalOrHonor(tile);
            boolean openTriplet = !tsumo && !ronTripletConsumed && tile == winningTile;
            if (openTriplet) {
                ronTripletConsumed = true;
                fu += yao ? 4 : 2;
            } else {
                fu += yao ? 8 : 4;
            }
        }

        // 听牌形加符：单骑 / 坎张 / 边张
        if (dec.getPairTile() == winningTile) {
            fu += 2;
        } else {
            for (AgariHelper.ClosedGroup group : dec.getClosedGroups()) {
                if (!group.isSequence()) continue;
                int start = group.getStartTile();
                if (winningTile == start + 1 || (start % 9 == 0 && winningTile == start + 2)
                    || (start % 9 == 6 && winningTile == start)) {
                    fu += 2;
                    break;
                }
            }
        }

        int rounded = ((fu + 9) / 10) * 10;
        return Math.max(30, rounded);
    }

    private static int calculateBasePoints(int han, int fu) {
        if (han >= 13) {
            return 8000;
        }
        if (han >= 11) {
            return 6000;
        }
        if (han >= 8) {
            return 4000;
        }
        if (han >= 6) {
            return 3000;
        }
        if (han == 5) {
            return 2000;
        }
        int raw = fu * (1 << (han + 2));
        return Math.min(2000, raw);
    }

    private static int computeTotalWinningScore(int basePoints, boolean dealer) {
        if (dealer) {
            return ceil100(basePoints * 6);
        }
        return ceil100(basePoints * 4);
    }

    private static int ceil100(int v) {
        return ((v + 99) / 100) * 100;
    }

    private static int countDoraTiles(int[] closed, List<Meld> melds, List<Integer> indicators) {
        if (indicators.isEmpty()) {
            return 0;
        }
        int total = 0;
        for (int ind : indicators) {
            int dora = indicatorToDora(ind);
            total += closed[dora];
            for (Meld m : melds) {
                for (int t : m.getTiles()) {
                    if (t == dora) {
                        total++;
                    }
                }
            }
        }
        return total;
    }

    public static int indicatorToDora(int ind) {
        if (ind < 27) {
            int base = (ind / 9) * 9;
            return base + ((ind - base + 1) % 9);
        }
        if (ind <= 30) {
            return 27 + ((ind - 27 + 1) % 4);
        }
        return 31 + ((ind - 31 + 1) % 3);
    }

    private static boolean isBigThreeDragons(int[] closed, List<Meld> melds) {
        return countTileTotal(closed, melds, 31) >= 3
            && countTileTotal(closed, melds, 32) >= 3
            && countTileTotal(closed, melds, 33) >= 3;
    }

    private static boolean isSmallThreeDragons(int[] closed, List<Meld> melds, int pairTile) {
        if (pairTile < 31 || pairTile > 33) {
            return false;
        }
        int dragonTrips = 0;
        for (int t = 31; t <= 33; t++) {
            if (t != pairTile && countTileTotal(closed, melds, t) >= 3) {
                dragonTrips++;
            }
        }
        return dragonTrips == 2;
    }

    private static int countTileTotal(int[] closed, List<Meld> melds, int tileId) {
        int c = closed[tileId];
        for (Meld m : melds) {
            for (int t : m.getTiles()) {
                if (t == tileId) {
                    c++;
                }
            }
        }
        return c;
    }

    private static int countTripletForTile(AgariHelper.WinDecomposition dec, List<Meld> melds, int tileId) {
        int cnt = 0;
        for (Meld m : melds) {
            if (m.getType() != MeldType.CHI && m.getFirstTile() == tileId) {
                cnt++;
            }
        }
        for (AgariHelper.ClosedGroup g : dec.getClosedGroups()) {
            if (!g.isSequence() && g.getStartTile() == tileId) {
                cnt++;
            }
        }
        return cnt;
    }

    private static int countConcealedTriplets(AgariHelper.WinDecomposition dec,
                                              List<Meld> melds,
                                              int winningTile,
                                              boolean tsumo) {
        int cnt = 0;
        for (Meld m : melds) {
            if (m.getType() == MeldType.AN_GANG) {
                cnt++;
            }
        }
        boolean ronSkipped = RuleEvalUtil.canCompleteSequence(dec, winningTile);
        for (AgariHelper.ClosedGroup g : dec.getClosedGroups()) {
            if (g.isSequence()) {
                continue;
            }
            if (!tsumo && !ronSkipped && g.getStartTile() == winningTile) {
                ronSkipped = true;
                continue;
            }
            cnt++;
        }
        return cnt;
    }

    private static boolean isPinfu(AgariHelper.WinDecomposition dec,
                                   List<Meld> melds,
                                   boolean menzen,
                                   int winningTile,
                                   int seatWind,
                                   int prevalentWind) {
        if (!menzen || !melds.isEmpty() || dec.getShape() != AgariHelper.WinShape.STANDARD) {
            return false;
        }
        int pair = dec.getPairTile();
        if (pair >= 31 || pair == seatWind || pair == prevalentWind) {
            return false;
        }
        boolean hasRyanmenWait = false;
        for (AgariHelper.ClosedGroup g : dec.getClosedGroups()) {
            if (!g.isSequence()) {
                return false;
            }
            int st = g.getStartTile();
            int r = (st % 9) + 1;
            if ((winningTile == st && r != 7) || (winningTile == st + 2 && r != 1)) {
                hasRyanmenWait = true;
            }
        }
        return hasRyanmenWait;
    }

    private static boolean isBigFourWinds(int[] closed, List<Meld> melds) {
        return countTileTotal(closed, melds, 27) >= 3
            && countTileTotal(closed, melds, 28) >= 3
            && countTileTotal(closed, melds, 29) >= 3
            && countTileTotal(closed, melds, 30) >= 3;
    }

    private static boolean isSmallFourWinds(int[] closed, List<Meld> melds, int pairTile) {
        if (pairTile < 27 || pairTile > 30) {
            return false;
        }
        int windTrips = 0;
        for (int t = 27; t <= 30; t++) {
            if (t != pairTile && countTileTotal(closed, melds, t) >= 3) {
                windTrips++;
            }
        }
        return windTrips == 3;
    }

    private static int countIipeikouPairs(AgariHelper.WinDecomposition dec) {
        List<AgariHelper.ClosedGroup> groups = dec.getClosedGroups();
        boolean[] used = new boolean[groups.size()];
        int pairs = 0;
        for (int i = 0; i < groups.size(); i++) {
            if (used[i] || !groups.get(i).isSequence()) {
                continue;
            }
            for (int j = i + 1; j < groups.size(); j++) {
                if (!used[j] && groups.get(j).isSequence()
                    && groups.get(i).getStartTile() == groups.get(j).getStartTile()) {
                    used[i] = true;
                    used[j] = true;
                    pairs++;
                    break;
                }
            }
        }
        return pairs;
    }

    private static boolean isAllTriplets(AgariHelper.WinDecomposition dec, List<Meld> melds) {
        for (Meld m : melds) {
            if (m.getType() == MeldType.CHI) {
                return false;
            }
        }
        for (AgariHelper.ClosedGroup g : dec.getClosedGroups()) {
            if (g.isSequence()) {
                return false;
            }
        }
        return true;
    }

    private static boolean hasSanshokuDoujun(AgariHelper.WinDecomposition dec, List<Meld> melds) {
        boolean[][] seqStart = new boolean[3][7];
        for (Meld m : melds) {
            if (m.getType() == MeldType.CHI) {
                int st = m.getFirstTile();
                seqStart[st / 9][st % 9] = true;
            }
        }
        for (AgariHelper.ClosedGroup g : dec.getClosedGroups()) {
            if (g.isSequence()) {
                int st = g.getStartTile();
                seqStart[st / 9][st % 9] = true;
            }
        }
        for (int r = 0; r < 7; r++) {
            if (seqStart[0][r] && seqStart[1][r] && seqStart[2][r]) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasIttsu(AgariHelper.WinDecomposition dec, List<Meld> melds) {
        boolean[][] seqStart = new boolean[3][7];
        for (Meld m : melds) {
            if (m.getType() == MeldType.CHI) {
                int st = m.getFirstTile();
                seqStart[st / 9][st % 9] = true;
            }
        }
        for (AgariHelper.ClosedGroup g : dec.getClosedGroups()) {
            if (g.isSequence()) {
                int st = g.getStartTile();
                seqStart[st / 9][st % 9] = true;
            }
        }
        for (int s = 0; s < 3; s++) {
            if (seqStart[s][0] && seqStart[s][3] && seqStart[s][6]) {
                return true;
            }
        }
        return false;
    }

    private static boolean isChanta(AgariHelper.WinDecomposition dec, List<Meld> melds) {
        if (!MahjongTile.isTerminalOrHonor(dec.getPairTile())) {
            return false;
        }
        for (Meld m : melds) {
            boolean ok = false;
            for (int t : m.getTiles()) {
                if (MahjongTile.isTerminalOrHonor(t)) {
                    ok = true;
                    break;
                }
            }
            if (!ok) {
                return false;
            }
        }
        for (AgariHelper.ClosedGroup g : dec.getClosedGroups()) {
            boolean ok = false;
            for (int k = 0; k < 3; k++) {
                if (MahjongTile.isTerminalOrHonor(g.getTile(k))) {
                    ok = true;
                    break;
                }
            }
            if (!ok) {
                return false;
            }
        }
        return true;
    }

    private static boolean hasAnyHonor(int[] closed, List<Meld> melds) {
        for (int i = 27; i < 34; i++) {
            if (closed[i] > 0) {
                return true;
            }
        }
        for (Meld m : melds) {
            for (int t : m.getTiles()) {
                if (t >= 27) {
                    return true;
                }
            }
        }
        return false;
    }

    @Override
    public void settleWin(MahjongGame game,
                          int winnerSeat,
                          int loserSeat,
                          boolean tsumo,
                          WinEvaluation eval,
                          int[] scoreDeltas,
                          List<String> logs) {
        boolean winnerIsDealer = (winnerSeat == game.getDealerSeat());
        int basePoints = calculateBasePoints(Math.max(1, eval.getFan()), Math.max(20, eval.getFu()));
        if (eval.getFan() >= 13) {
            basePoints = 8000;
        }
        int honbaBonusPerPayer = game.getHonba() * 100;

        if (tsumo) {
            for (int s = 0; s < 4; s++) {
                if (s == winnerSeat) {
                    continue;
                }
                int pay;
                if (winnerIsDealer || s == game.getDealerSeat()) {
                    pay = game.scaleScore(ceil100(basePoints * 2) + honbaBonusPerPayer);
                } else {
                    pay = game.scaleScore(ceil100(basePoints) + honbaBonusPerPayer);
                }
                game.addScore(s, -pay);
                game.addScore(winnerSeat, pay);
                scoreDeltas[s] -= pay;
                scoreDeltas[winnerSeat] += pay;
            }
        } else {
            int pay = game.scaleScore(computeTotalWinningScore(basePoints, winnerIsDealer) + game.getHonba() * 300);
            game.addScore(loserSeat, -pay);
            game.addScore(winnerSeat, pay);
            scoreDeltas[loserSeat] -= pay;
            scoreDeltas[winnerSeat] += pay;
        }

        int pot = game.claimPot();
        if (pot > 0) {
            game.addScore(winnerSeat, pot);
            scoreDeltas[winnerSeat] += pot;
        }
        logs.add("座位" + winnerSeat + (tsumo ? " 自摸 " : " 荣和 ") + eval.getYakuNames()
            + " (" + eval.getFan() + "番" + eval.getFu() + "符, 供托+" + pot + ")");
    }

    @Override
    public void onKongDeclared(MahjongGame game,
                               int seat,
                               MeldType kongType,
                               int targetSeat,
                               int[] scoreDeltas,
                               List<String> logs) {
        // 立直麻将开杠不即时扣分
    }

    @Override
    public void settleRyukyoku(MahjongGame game,
                               String reason,
                               int[] scoreDeltas,
                               List<String> logs) {
        // 仅荒牌流局执行不听罚符（3000 点严格零和）；四风/四家立直/四杠不罚符
        if (!reason.contains("牌墙") && !reason.contains("补牌")) {
            logs.add(reason + "（无罚符）");
            return;
        }
        boolean[] tenpai = new boolean[4];
        int tenpaiCount = 0;
        for (int s = 0; s < 4; s++) {
            if (!getValidTenpaiWaits(game, s, game.getHand(s)).isEmpty()) {
                tenpai[s] = true;
                tenpaiCount++;
            }
        }
        if (tenpaiCount == 0 || tenpaiCount == 4) {
            logs.add("荒牌流局（" + tenpaiCount + "家听牌，无罚符）");
            return;
        }
        int gain;
        int loss;
        if (tenpaiCount == 1) {
            loss = game.scaleScore(1000);
            gain = loss * 3;
        } else if (tenpaiCount == 2) {
            loss = game.scaleScore(1500);
            gain = loss;
        } else {
            gain = game.scaleScore(1000);
            loss = gain * 3;
        }
        for (int s = 0; s < 4; s++) {
            if (tenpai[s]) {
                game.addScore(s, gain);
                scoreDeltas[s] += gain;
            } else {
                game.addScore(s, -loss);
                scoreDeltas[s] -= loss;
            }
        }
        logs.add("荒牌流局听牌罚符（听牌" + tenpaiCount + "家各+" + gain + "）");
    }

    @Override
    public String checkSpecialRyukyoku(MahjongGame game) {
        if (game.isFirstTurnUninterrupted()) {
            List<Integer> first = game.getFirstRoundDiscards();
            if (first.size() == 4) {
                int w = first.get(0);
                if (w >= 27 && w <= 30 && first.get(1) == w && first.get(2) == w && first.get(3) == w) {
                    return "四风连打流局";
                }
            }
        }
        if (game.getTotalKongCount() >= 4 && game.getKongPlayersCount() >= 2) {
            return "四杠散了流局";
        }
        return null;
    }

    @Override
    public List<Integer> getValidTenpaiWaits(MahjongGame game, int seat, PlayerHand hand) {
        return UkeireHelper.findTenpaiWaits(
            hand, true, false, true, false, true);
    }

    @Override
    public TileSuit getLackSuit(MahjongGame game, int seat) {
        return null;
    }
}
