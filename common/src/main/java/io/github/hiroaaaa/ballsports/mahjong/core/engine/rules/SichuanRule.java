package io.github.hiroaaaa.ballsports.mahjong.core.engine.rules;

import io.github.hiroaaaa.ballsports.mahjong.core.algo.AgariHelper;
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
 * 四川麻将 · 血战到底规则引擎：
 * - 108 张纯万条饼；
 * - 开局换三张 + 强制选一门定缺（有缺门牌必须优先打缺门）；
 * - 刮风下雨即时计分，荒庄未听牌者全额退税；
 * - 查花猪（顶格赔付全部听牌者）与查叫（未听牌按最大可能番型赔付听牌者）；
 * - 支持一炮多响与血战继续，直到存活 <= 1 人或牌墙耗尽。
 */
public final class SichuanRule implements MahjongRule {

    public static final int MAX_FAN_CAP = 4;
    public static final int BASE_UNIT = 50;
    public static final int MAX_PENALTY_POINTS = (1 << MAX_FAN_CAP) * BASE_UNIT;

    @Override
    public String getRuleId() {
        return "sichuan";
    }

    @Override
    public String getDisplayName() {
        return "四川麻将 · 血战到底";
    }

    @Override
    public int getInitialScore() {
        return 1000;
    }

    @Override
    public int getTotalTileCount() {
        return 108;
    }

    @Override
    public boolean includesHonors() {
        return false;
    }

    @Override
    public boolean includesFlowers() {
        return false;
    }

    @Override
    public int getDeadWallSize() {
        return 0;
    }

    @Override
    public boolean allowsChi() {
        return false;
    }

    @Override
    public boolean allowsMultiWin() {
        return true;
    }

    @Override
    public boolean continuesAfterWin() {
        return true;
    }

    @Override
    public boolean allowsSevenPairs() {
        return true;
    }

    @Override
    public boolean allowsQuadSevenPairs() {
        return true;
    }

    @Override
    public boolean allowsThirteenOrphans() {
        return false;
    }

    @Override
    public boolean allowsAllUnrelated() {
        return false;
    }

    @Override
    public boolean hasExchangePhase() {
        return true;
    }

    @Override
    public boolean hasLackSelectionPhase() {
        return true;
    }

    @Override
    public boolean supportsRiichi() {
        return false;
    }

    @Override
    public boolean canDiscard(MahjongGame game, int seat, int tileId) {
        if (!MahjongTile.isValidBasicId(tileId) || tileId >= 27) {
            return false;
        }
        TileSuit lack = game.getLackSuit(seat);
        if (lack == null) {
            return true;
        }
        PlayerHand hand = game.getHand(seat);
        if (hand.hasClosedSuit(lack)) {
            return MahjongTile.suitOf(tileId) == lack;
        }
        return true;
    }

    @Override
    public boolean canClaimTile(MahjongGame game, int seat, int tileId) {
        if (!MahjongTile.isValidBasicId(tileId) || tileId >= 27) {
            return false;
        }
        TileSuit lack = game.getLackSuit(seat);
        return lack != null && MahjongTile.suitOf(tileId) != lack;
    }

    @Override
    public boolean canDeclareSelfKong(MahjongGame game, int seat, int tileId, boolean isAnGang) {
        return canClaimTile(game, seat, tileId);
    }

    @Override
    public boolean canDeclareRiichi(MahjongGame game, int seat, int discardTileId) {
        return false;
    }

    @Override
    public WinEvaluation evaluateWin(MahjongGame game,
                                     int seat,
                                     int winningTile,
                                     boolean tsumo,
                                     boolean isRobbingKong,
                                     boolean isRinshan,
                                     boolean isLastTile) {
        if (!MahjongTile.isValidBasicId(winningTile) || winningTile >= 27) {
            return WinEvaluation.invalid();
        }
        if (!tsumo && game.isSameTurnFuriten(seat)) {
            return WinEvaluation.invalid();
        }
        TileSuit lack = game.getLackSuit(seat);
        if (lack == null) {
            return WinEvaluation.invalid();
        }
        PlayerHand hand = game.getHand(seat);
        if (hand.hasAnySuit(lack) || MahjongTile.suitOf(winningTile) == lack) {
            return WinEvaluation.invalid();
        }
        int[] closed = RuleEvalUtil.buildClosedCountsForWin(hand, winningTile, tsumo);
        if (closed == null) {
            return WinEvaluation.invalid();
        }
        return evaluateClosedWin(hand, closed, tsumo, isRobbingKong, isRinshan, isLastTile);
    }

    private WinEvaluation evaluateClosedWin(PlayerHand hand,
                                            int[] closed,
                                            boolean tsumo,
                                            boolean isRobbingKong,
                                            boolean isRinshan,
                                            boolean isLastTile) {
        List<AgariHelper.WinDecomposition> decomps = AgariHelper.findAllDecompositions(
            closed, hand.getMeldCount(), true, true, false, false);
        if (decomps.isEmpty()) {
            return WinEvaluation.invalid();
        }

        WinEvaluation best = WinEvaluation.invalid();
        for (AgariHelper.WinDecomposition dec : decomps) {
            WinEvaluation candidate = scoreDecomposition(hand, closed, dec, tsumo, isRobbingKong, isRinshan, isLastTile);
            if (!best.isValid() || candidate.getPoints() > best.getPoints()) {
                best = candidate;
            }
        }
        return best;
    }

    private WinEvaluation scoreDecomposition(PlayerHand hand,
                                             int[] closed,
                                             AgariHelper.WinDecomposition dec,
                                             boolean tsumo,
                                             boolean isRobbingKong,
                                             boolean isRinshan,
                                             boolean isLastTile) {
        int fan = 0;
        List<String> yaku = new ArrayList<String>();
        List<Meld> melds = hand.getMelds();

        int roots = countTotalRoots(closed, melds);
        if (dec.getShape() == AgariHelper.WinShape.SEVEN_PAIRS) {
            if (roots > 0) {
                fan += 2 + roots;
                yaku.add("龙七对");
            } else {
                fan += 2;
                yaku.add("七对");
            }
        } else {
            boolean allTriplets = isAllTriplets(dec, melds);
            if (allTriplets) {
                if (isAllTwoFiveEight(closed, melds)) {
                    fan += 3;
                    yaku.add("将对");
                } else {
                    fan += 1;
                    yaku.add("对对胡");
                }
            }
            if (isAllTakeYao(dec, melds)) {
                fan += 2;
                yaku.add("带幺九");
            }
            if (hand.getMeldCount() == 4) {
                fan += 1;
                yaku.add("金钩钓");
            }
            if (roots > 0) {
                fan += roots;
                yaku.add("根x" + roots);
            }
            if (yaku.isEmpty()) {
                yaku.add("平胡");
            }
        }

        if (RuleEvalUtil.countUsedNumberedSuits(closed, melds, null) == 1) {
            fan += 2;
            yaku.add("清一色");
        }
        if (isRinshan) {
            fan += 1;
            yaku.add("杠上开花");
        }
        if (isRobbingKong) {
            fan += 1;
            yaku.add("抢杠胡");
        }
        if (isLastTile) {
            fan += 1;
            yaku.add(tsumo ? "海底捞月" : "海底炮");
        }

        int cappedFan = Math.min(MAX_FAN_CAP, fan);
        int points = (1 << cappedFan) * BASE_UNIT;
        if (tsumo) {
            points += BASE_UNIT; // 自摸加底
            yaku.add("自摸加底");
        }
        return WinEvaluation.valid(fan, 0, points, yaku);
    }

    private static int countTotalRoots(int[] closed, List<Meld> melds) {
        int[] total = new int[27];
        for (int i = 0; i < 27; i++) {
            total[i] = closed[i];
        }
        for (Meld m : melds) {
            for (int t : m.getTiles()) {
                if (t < 27) {
                    total[t]++;
                }
            }
        }
        int roots = 0;
        for (int t = 0; t < 27; t++) {
            if (total[t] == 4) {
                roots++;
            }
        }
        return roots;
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

    private static boolean isAllTwoFiveEight(int[] closed, List<Meld> melds) {
        for (int i = 0; i < 27; i++) {
            if (closed[i] > 0) {
                int r = (i % 9) + 1;
                if (r != 2 && r != 5 && r != 8) {
                    return false;
                }
            }
        }
        for (Meld m : melds) {
            for (int t : m.getTiles()) {
                int r = (t % 9) + 1;
                if (r != 2 && r != 5 && r != 8) {
                    return false;
                }
            }
        }
        return true;
    }

    private static boolean isAllTakeYao(AgariHelper.WinDecomposition dec, List<Meld> melds) {
        if (!MahjongTile.isTerminalOrHonor(dec.getPairTile())) {
            return false;
        }
        for (Meld m : melds) {
            boolean hasYao = false;
            for (int t : m.getTiles()) {
                if (MahjongTile.isTerminalOrHonor(t)) {
                    hasYao = true;
                    break;
                }
            }
            if (!hasYao) {
                return false;
            }
        }
        for (AgariHelper.ClosedGroup g : dec.getClosedGroups()) {
            boolean hasYao = false;
            for (int k = 0; k < 3; k++) {
                if (MahjongTile.isTerminalOrHonor(g.getTile(k))) {
                    hasYao = true;
                    break;
                }
            }
            if (!hasYao) {
                return false;
            }
        }
        return true;
    }

    @Override
    public void settleWin(MahjongGame game,
                          int winnerSeat,
                          int loserSeat,
                          boolean tsumo,
                          WinEvaluation eval,
                          int[] scoreDeltas,
                          List<String> logs) {
        int pts = game.scaleScore(eval.getPoints());
        if (tsumo) {
            for (int s = 0; s < 4; s++) {
                if (s == winnerSeat || game.isWon(s)) {
                    continue;
                }
                game.addScore(s, -pts);
                game.addScore(winnerSeat, pts);
                scoreDeltas[s] -= pts;
                scoreDeltas[winnerSeat] += pts;
            }
            logs.add("座位" + winnerSeat + " 自摸 " + eval.getYakuNames() + " (" + pts + "分/家)");
        } else {
            game.addScore(loserSeat, -pts);
            game.addScore(winnerSeat, pts);
            scoreDeltas[loserSeat] -= pts;
            scoreDeltas[winnerSeat] += pts;
            logs.add("座位" + winnerSeat + " 荣和 座位" + loserSeat + " " + eval.getYakuNames() + " (" + pts + "分)");
        }
    }

    @Override
    public void onKongDeclared(MahjongGame game,
                               int seat,
                               MeldType kongType,
                               int targetSeat,
                               int[] scoreDeltas,
                               List<String> logs) {
        if (kongType == MeldType.AN_GANG) {
            int pay = game.scaleScore(2 * BASE_UNIT);
            for (int s = 0; s < 4; s++) {
                if (s == seat || game.isWon(s)) {
                    continue;
                }
                game.addScore(s, -pay);
                game.addScore(seat, pay);
                scoreDeltas[s] -= pay;
                scoreDeltas[seat] += pay;
            }
            logs.add("座位" + seat + " 暗杠下雨（每家" + pay + "分）");
        } else if (kongType == MeldType.MIN_GANG) {
            int pay = game.scaleScore(2 * BASE_UNIT);
            if (targetSeat >= 0 && targetSeat != seat && !game.isWon(targetSeat)) {
                game.addScore(targetSeat, -pay);
                game.addScore(seat, pay);
                scoreDeltas[targetSeat] -= pay;
                scoreDeltas[seat] += pay;
                logs.add("座位" + seat + " 直杠刮风（座位" + targetSeat + "付" + pay + "分）");
            }
        } else if (kongType == MeldType.JIA_GANG) {
            int pay = game.scaleScore(BASE_UNIT);
            for (int s = 0; s < 4; s++) {
                if (s == seat || game.isWon(s)) {
                    continue;
                }
                game.addScore(s, -pay);
                game.addScore(seat, pay);
                scoreDeltas[s] -= pay;
                scoreDeltas[seat] += pay;
            }
            logs.add("座位" + seat + " 加杠刮风（每家" + pay + "分）");
        }
    }

    @Override
    public void settleRyukyoku(MahjongGame game,
                               String reason,
                               int[] scoreDeltas,
                               List<String> logs) {
        // 1. 识别存活玩家的听牌、未听牌与花猪身份
        boolean[] active = new boolean[4];
        boolean[] huazhu = new boolean[4];
        boolean[] tenpai = new boolean[4];
        int[] maxTenpaiPoints = new int[4];

        for (int s = 0; s < 4; s++) {
            if (game.isWon(s)) {
                continue;
            }
            active[s] = true;
            PlayerHand hand = game.getHand(s);
            TileSuit lack = game.getLackSuit(s);
            if (lack != null && hand.hasAnySuit(lack)) {
                huazhu[s] = true;
                continue;
            }
            List<Integer> waits = getValidTenpaiWaits(game, s, hand);
            if (!waits.isEmpty()) {
                tenpai[s] = true;
                int maxPts = BASE_UNIT;
                int[] baseClosed = hand.getClosedCountsCopy();
                for (int w : waits) {
                    baseClosed[w]++;
                    WinEvaluation ev = evaluateClosedWin(hand, baseClosed, false, false, false, false);
                    if (ev.isValid() && ev.getPoints() > maxPts) {
                        maxPts = ev.getPoints();
                    }
                    baseClosed[w]--;
                }
                maxTenpaiPoints[s] = Math.min(MAX_PENALTY_POINTS, maxPts);
            }
        }

        // 2. 退税：荒庄后未听牌者（含花猪）退回本局所收全部刮风下雨所得
        for (MahjongGame.GangTaxRecord rec : game.getGangTaxRecords()) {
            int recv = rec.getReceiverSeat();
            if (active[recv] && !tenpai[recv]) {
                int[] orig = rec.getDeltas();
                for (int s = 0; s < 4; s++) {
                    if (orig[s] != 0) {
                        game.addScore(s, -orig[s]);
                        scoreDeltas[s] -= orig[s];
                    }
                }
                logs.add("退税：座位" + recv + " 未听牌退回杠分");
            }
        }

        // 3. 查花猪：手里留有定缺花色者，顶格(16分)赔付全部已听牌玩家
        int huazhuPenalty = game.scaleScore(MAX_PENALTY_POINTS);
        for (int s = 0; s < 4; s++) {
            if (!active[s] || !huazhu[s]) {
                continue;
            }
            for (int t = 0; t < 4; t++) {
                if (active[t] && tenpai[t]) {
                    game.addScore(s, -huazhuPenalty);
                    game.addScore(t, huazhuPenalty);
                    scoreDeltas[s] -= huazhuPenalty;
                    scoreDeltas[t] += huazhuPenalty;
                    logs.add("查花猪：座位" + s + " 赔付听牌座位" + t + " " + huazhuPenalty + "分");
                }
            }
        }

        // 4. 查叫：未听牌（非花猪）赔付已听牌者最大可能番型分值
        for (int s = 0; s < 4; s++) {
            if (!active[s] || huazhu[s] || tenpai[s]) {
                continue;
            }
            for (int t = 0; t < 4; t++) {
                if (active[t] && tenpai[t]) {
                    int pen = game.scaleScore(maxTenpaiPoints[t]);
                    game.addScore(s, -pen);
                    game.addScore(t, pen);
                    scoreDeltas[s] -= pen;
                    scoreDeltas[t] += pen;
                    logs.add("查叫：座位" + s + " 赔付听牌座位" + t + " " + pen + "分");
                }
            }
        }
    }

    @Override
    public String checkSpecialRyukyoku(MahjongGame game) {
        return null;
    }

    @Override
    public List<Integer> getValidTenpaiWaits(MahjongGame game, int seat, PlayerHand hand) {
        TileSuit lack = game.getLackSuit(seat);
        if (lack == null || hand.hasAnySuit(lack)) {
            return java.util.Collections.emptyList();
        }
        List<Integer> raw = UkeireHelper.findTenpaiWaits(
            hand, true, true, false, false, false);
        List<Integer> filtered = new ArrayList<Integer>();
        for (int w : raw) {
            if (MahjongTile.suitOf(w) != lack) {
                filtered.add(w);
            }
        }
        return filtered;
    }

    @Override
    public TileSuit getLackSuit(MahjongGame game, int seat) {
        return game.getLackSuit(seat);
    }
}
