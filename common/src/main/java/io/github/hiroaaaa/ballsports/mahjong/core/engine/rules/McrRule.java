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
 * 国标麻将 (MCR) 规则引擎：
 * - 144 张牌池（含 8 张花牌，摸花自动补花且每花计 1 番，不计入 8 番起和门槛）；
 * - 严格 8 番起和校验；
 * - 覆盖核心经典番型（大四喜、大三元、清一色、混一色、七对、七星不靠、全不靠、碰碰和、平和、清龙、花龙等）并应用基本不重复原则。
 */
public final class McrRule implements MahjongRule {

    public static final int MIN_FAN = 8;
    public static final int BASE_POINTS = 8;
    public static final int SCORE_MULTIPLIER = 5;

    @Override
    public String getRuleId() {
        return "guobiao";
    }

    @Override
    public String getDisplayName() {
        return "国标麻将 (MCR)";
    }

    @Override
    public int getInitialScore() {
        return 1000;
    }

    @Override
    public int getTotalTileCount() {
        return 144;
    }

    @Override
    public boolean includesHonors() {
        return true;
    }

    @Override
    public boolean includesFlowers() {
        return true;
    }

    @Override
    public int getDeadWallSize() {
        return 0;
    }

    @Override
    public boolean allowsChi() {
        return true;
    }

    @Override
    public boolean allowsMultiWin() {
        return false;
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
        return true;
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
        return false;
    }

    @Override
    public boolean canDiscard(MahjongGame game, int seat, int tileId) {
        return MahjongTile.isValidBasicId(tileId);
    }

    @Override
    public boolean canClaimTile(MahjongGame game, int seat, int tileId) {
        return MahjongTile.isValidBasicId(tileId);
    }

    @Override
    public boolean canDeclareSelfKong(MahjongGame game, int seat, int tileId, boolean isAnGang) {
        return MahjongTile.isValidBasicId(tileId);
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
        if (!MahjongTile.isValidBasicId(winningTile)) {
            return WinEvaluation.invalid();
        }
        PlayerHand hand = game.getHand(seat);
        int[] closed = RuleEvalUtil.buildClosedCountsForWin(hand, winningTile, tsumo);
        if (closed == null) {
            return WinEvaluation.invalid();
        }

        List<AgariHelper.WinDecomposition> decomps = AgariHelper.findAllDecompositions(
            closed, hand.getMeldCount(), true, false, true, true, true);
        if (decomps.isEmpty()) {
            return WinEvaluation.invalid();
        }

        WinEvaluation best = WinEvaluation.invalid();
        for (AgariHelper.WinDecomposition dec : decomps) {
            WinEvaluation ev = scoreDecomposition(game, seat, hand, closed, dec, winningTile, tsumo, isRobbingKong, isRinshan, isLastTile);
            if (ev.isValid() && (!best.isValid() || ev.getFan() > best.getFan())) {
                best = ev;
            }
        }
        return best;
    }

    private WinEvaluation scoreDecomposition(MahjongGame game,
                                             int seat,
                                             PlayerHand hand,
                                             int[] closed,
                                             AgariHelper.WinDecomposition dec,
                                             int winningTile,
                                             boolean tsumo,
                                             boolean isRobbingKong,
                                             boolean isRinshan,
                                             boolean isLastTile) {
        List<String> yaku = new ArrayList<String>();
        int baseFan = 0;
        List<Meld> melds = hand.getMelds();
        boolean menzen = hand.isMenzen();

        if (dec.getShape() == AgariHelper.WinShape.THIRTEEN_ORPHANS) {
            baseFan += 88;
            yaku.add("十三幺(88)");
        } else if (dec.getShape() == AgariHelper.WinShape.ALL_UNRELATED) {
            int honorCount = 0;
            for (int i = 27; i < 34; i++) {
                honorCount += closed[i];
            }
            if (honorCount == 7) {
                baseFan += 24;
                yaku.add("七星不靠(24)");
            } else {
                baseFan += 12;
                yaku.add("全不靠(12)");
            }
            if (tsumo) {
                baseFan += 1;
                yaku.add("自摸(1)");
            }
        } else if (dec.getShape() == AgariHelper.WinShape.SEVEN_PAIRS) {
            baseFan += 24;
            yaku.add("七对(24)");
            boolean[] hasHonors = new boolean[1];
            int suits = RuleEvalUtil.countUsedNumberedSuits(closed, melds, hasHonors);
            if (suits == 0 && hasHonors[0]) {
                baseFan += 64;
                yaku.add("字一色(64)");
            } else if (suits == 1 && !hasHonors[0]) {
                baseFan += 24;
                yaku.add("清一色(24)");
            } else if (suits == 1) {
                baseFan += 6;
                yaku.add("混一色(6)");
            }
            if (RuleEvalUtil.isTanyao(closed, melds)) {
                baseFan += 2;
                yaku.add("断幺(2)");
            }
            if (tsumo) {
                baseFan += 1;
                yaku.add("自摸(1)");
            }
        } else if (dec.getShape() == AgariHelper.WinShape.COMBINATION_DRAGON) {
            baseFan += 12;
            yaku.add("组合龙(12)");
            if (RuleEvalUtil.isTanyao(closed, melds) && false) {
                // 组合龙含 1/9 不可能断幺
            }
            if (menzen) {
                if (tsumo) {
                    baseFan += 4;
                    yaku.add("不求人(4)");
                } else {
                    baseFan += 2;
                    yaku.add("门前清(2)");
                }
            } else if (tsumo) {
                baseFan += 1;
                yaku.add("自摸(1)");
            }
        } else {
            // 标准 4 面子 + 1 雀头
            int[] windTrips = new int[4];
            for (int w = 0; w < 4; w++) {
                windTrips[w] = countTriplet(dec, melds, 27 + w);
            }
            int windTripSum = windTrips[0] + windTrips[1] + windTrips[2] + windTrips[3];
            int dragonTrips = countTriplet(dec, melds, 31) + countTriplet(dec, melds, 32) + countTriplet(dec, melds, 33);

            boolean bigFourWinds = (windTripSum == 4);
            boolean smallFourWinds = (windTripSum == 3 && dec.getPairTile() >= 27 && dec.getPairTile() <= 30);
            boolean bigThreeDragons = (dragonTrips == 3);
            boolean smallThreeDragons = (dragonTrips == 2 && dec.getPairTile() >= 31 && dec.getPairTile() <= 33);

            if (bigFourWinds) {
                baseFan += 88;
                yaku.add("大四喜(88)");
            } else if (smallFourWinds) {
                baseFan += 64;
                yaku.add("小四喜(64)");
            } else if (windTripSum == 3) {
                baseFan += 12;
                yaku.add("三风刻(12)");
            }

            if (bigThreeDragons) {
                baseFan += 88;
                yaku.add("大三元(88)");
            } else if (smallThreeDragons) {
                baseFan += 64;
                yaku.add("小三元(64)");
            } else if (dragonTrips == 2) {
                baseFan += 6;
                yaku.add("双箭刻(6)");
            } else if (dragonTrips == 1) {
                baseFan += 2;
                yaku.add("箭刻(2)");
            }

            if (!bigFourWinds) {
                int seatWind = game.getSeatWind(seat) - 27;
                int prevWind = game.getPrevalentWind() - 27;
                if (windTrips[prevWind] > 0) {
                    baseFan += 2;
                    yaku.add("圈风刻(2)");
                }
                if (windTrips[seatWind] > 0) {
                    baseFan += 2;
                    yaku.add("门风刻(2)");
                }
            }

            boolean[] hasHonors = new boolean[1];
            int suits = RuleEvalUtil.countUsedNumberedSuits(closed, melds, hasHonors);
            boolean allHonors = (suits == 0 && hasHonors[0]);
            boolean allTerminals = RuleEvalUtil.isAllTerminals(closed, melds);
            boolean allTermOrHonor = RuleEvalUtil.isAllTerminalsOrHonors(closed, melds);

            if (allHonors) {
                baseFan += 64;
                yaku.add("字一色(64)");
            } else if (allTerminals) {
                baseFan += 64;
                yaku.add("清幺九(64)");
            } else if (allTermOrHonor) {
                baseFan += 32;
                yaku.add("混幺九(32)");
            }

            if (suits == 1 && !hasHonors[0]) {
                baseFan += 24;
                yaku.add("清一色(24)");
            } else if (suits == 1 && !allHonors) {
                baseFan += 6;
                yaku.add("混一色(6)");
            } else if (suits == 0 && !allHonors) {
                // impossible
            } else if (suits == 2) {
                baseFan += 1;
                yaku.add("缺一门(1)");
            }

            if (!hasHonors[0] && suits > 1) {
                baseFan += 1;
                yaku.add("无字(1)");
            }

            int concealedTrips = countConcealedTriplets(dec, melds, winningTile, tsumo);
            if (concealedTrips == 4) {
                baseFan += 64;
                yaku.add("四暗刻(64)");
            } else if (concealedTrips == 3) {
                baseFan += 16;
                yaku.add("三暗刻(16)");
            } else if (concealedTrips == 2) {
                baseFan += 2;
                yaku.add("双暗刻(2)");
            }

            boolean allTriplets = isAllTriplets(dec, melds);
            if (allTriplets && !bigFourWinds && !allHonors && !allTerminals && !allTermOrHonor && concealedTrips < 4) {
                baseFan += 6;
                yaku.add("碰碰和(6)");
            }

            if (hasPureStraight(dec, melds)) {
                baseFan += 16;
                yaku.add("清龙(16)");
            } else if (hasMixedStraight(dec, melds)) {
                baseFan += 8;
                yaku.add("花龙(8)");
            }

            if (hasMixedTripleChow(dec, melds)) {
                baseFan += 8;
                yaku.add("三色三同顺(8)");
            }

            if (isAllSequenceWithNumberedPair(dec, melds)) {
                baseFan += 2;
                yaku.add("平和(2)");
            }

            if (RuleEvalUtil.isTanyao(closed, melds)) {
                baseFan += 2;
                yaku.add("断幺(2)");
            }

            if (menzen) {
                if (tsumo) {
                    baseFan += 4;
                    yaku.add("不求人(4)");
                } else {
                    baseFan += 2;
                    yaku.add("门前清(2)");
                }
            } else if (tsumo) {
                baseFan += 1;
                yaku.add("自摸(1)");
            }

            int anGangCount = countMeldsOfType(melds, MeldType.AN_GANG);
            int openGangCount = countMeldsOfType(melds, MeldType.MIN_GANG) + countMeldsOfType(melds, MeldType.JIA_GANG);
            if (anGangCount + openGangCount == 4) {
                baseFan += 88;
                yaku.add("四杠(88)");
            } else if (anGangCount + openGangCount == 3) {
                baseFan += 32;
                yaku.add("三杠(32)");
            } else {
                if (anGangCount == 2) {
                    baseFan += 6;
                    yaku.add("双暗杠(6)");
                } else if (anGangCount == 1) {
                    baseFan += 2;
                    yaku.add("暗杠(2)");
                }
                if (openGangCount == 2) {
                    baseFan += 4;
                    yaku.add("双明杠(4)");
                } else if (openGangCount == 1) {
                    baseFan += 1;
                    yaku.add("明杠(1)");
                }
            }
        }

        if (isRinshan) {
            baseFan += 8;
            yaku.add("杠上开花(8)");
        }
        if (isRobbingKong) {
            baseFan += 8;
            yaku.add("抢杠和(8)");
        }
        if (isLastTile) {
            baseFan += 8;
            yaku.add(tsumo ? "妙手回春(8)" : "海底捞月(8)");
        }

        // 严格 8 番起和门槛：花牌不计入 8 番门槛！
        if (baseFan < MIN_FAN) {
            return WinEvaluation.invalid();
        }

        int flowerFan = hand.getFlowerCount();
        if (flowerFan > 0) {
            yaku.add("花牌x" + flowerFan);
        }
        int totalFan = baseFan + flowerFan;
        int winPoints = (tsumo ? 3 * (BASE_POINTS + totalFan) : (3 * BASE_POINTS + totalFan)) * SCORE_MULTIPLIER;
        return WinEvaluation.valid(totalFan, 0, winPoints, yaku);
    }

    private static int countTriplet(AgariHelper.WinDecomposition dec, List<Meld> melds, int tileId) {
        int c = 0;
        for (Meld m : melds) {
            if (m.getType() != MeldType.CHI && m.getFirstTile() == tileId) {
                c++;
            }
        }
        for (AgariHelper.ClosedGroup g : dec.getClosedGroups()) {
            if (!g.isSequence() && g.getStartTile() == tileId) {
                c++;
            }
        }
        return c;
    }

    private static int countConcealedTriplets(AgariHelper.WinDecomposition dec,
                                              List<Meld> melds,
                                              int winningTile,
                                              boolean tsumo) {
        int c = 0;
        for (Meld m : melds) {
            if (m.getType() == MeldType.AN_GANG) {
                c++;
            }
        }
        boolean ronSkipped = false;
        for (AgariHelper.ClosedGroup g : dec.getClosedGroups()) {
            if (g.isSequence()) {
                continue;
            }
            if (!tsumo && !ronSkipped && g.getStartTile() == winningTile) {
                ronSkipped = true;
                continue;
            }
            c++;
        }
        return c;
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

    private static boolean isAllSequenceWithNumberedPair(AgariHelper.WinDecomposition dec, List<Meld> melds) {
        if (dec.getPairTile() >= 27) {
            return false;
        }
        for (Meld m : melds) {
            if (m.getType() != MeldType.CHI) {
                return false;
            }
        }
        for (AgariHelper.ClosedGroup g : dec.getClosedGroups()) {
            if (!g.isSequence()) {
                return false;
            }
        }
        return true;
    }

    private static boolean hasPureStraight(AgariHelper.WinDecomposition dec, List<Meld> melds) {
        boolean[][] seq = collectSequences(dec, melds);
        for (int s = 0; s < 3; s++) {
            if (seq[s][0] && seq[s][3] && seq[s][6]) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasMixedStraight(AgariHelper.WinDecomposition dec, List<Meld> melds) {
        boolean[][] seq = collectSequences(dec, melds);
        int[][] perms = {{0, 1, 2}, {0, 2, 1}, {1, 0, 2}, {1, 2, 0}, {2, 0, 1}, {2, 1, 0}};
        for (int[] p : perms) {
            if (seq[p[0]][0] && seq[p[1]][3] && seq[p[2]][6]) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasMixedTripleChow(AgariHelper.WinDecomposition dec, List<Meld> melds) {
        boolean[][] seq = collectSequences(dec, melds);
        for (int r = 0; r < 7; r++) {
            if (seq[0][r] && seq[1][r] && seq[2][r]) {
                return true;
            }
        }
        return false;
    }

    private static boolean[][] collectSequences(AgariHelper.WinDecomposition dec, List<Meld> melds) {
        boolean[][] seq = new boolean[3][7];
        for (Meld m : melds) {
            if (m.getType() == MeldType.CHI) {
                int st = m.getFirstTile();
                seq[st / 9][st % 9] = true;
            }
        }
        for (AgariHelper.ClosedGroup g : dec.getClosedGroups()) {
            if (g.isSequence()) {
                int st = g.getStartTile();
                seq[st / 9][st % 9] = true;
            }
        }
        return seq;
    }

    private static int countMeldsOfType(List<Meld> melds, MeldType type) {
        int c = 0;
        for (Meld m : melds) {
            if (m.getType() == type) {
                c++;
            }
        }
        return c;
    }

    @Override
    public void settleWin(MahjongGame game,
                          int winnerSeat,
                          int loserSeat,
                          boolean tsumo,
                          WinEvaluation eval,
                          int[] scoreDeltas,
                          List<String> logs) {
        int fan = eval.getFan();
        int base = BASE_POINTS * SCORE_MULTIPLIER;
        int scaledFan = fan * SCORE_MULTIPLIER;
        if (tsumo) {
            int per = base + scaledFan;
            for (int s = 0; s < 4; s++) {
                if (s == winnerSeat) {
                    continue;
                }
                game.addScore(s, -per);
                game.addScore(winnerSeat, per);
                scoreDeltas[s] -= per;
                scoreDeltas[winnerSeat] += per;
            }
        } else {
            for (int s = 0; s < 4; s++) {
                if (s == winnerSeat) {
                    continue;
                }
                int pay = (s == loserSeat) ? (base + scaledFan) : base;
                game.addScore(s, -pay);
                game.addScore(winnerSeat, pay);
                scoreDeltas[s] -= pay;
                scoreDeltas[winnerSeat] += pay;
            }
        }
        logs.add("座位" + winnerSeat + (tsumo ? " 自摸 " : " 荣和 ") + eval.getYakuNames() + " 共" + fan + "番");
    }

    @Override
    public void onKongDeclared(MahjongGame game,
                               int seat,
                               MeldType kongType,
                               int targetSeat,
                               int[] scoreDeltas,
                               List<String> logs) {
        // 国标麻将开杠不即时算分
    }

    @Override
    public void settleRyukyoku(MahjongGame game,
                               String reason,
                               int[] scoreDeltas,
                               List<String> logs) {
        logs.add("国标流局（荒庄无罚分）");
    }

    @Override
    public String checkSpecialRyukyoku(MahjongGame game) {
        return null;
    }

    @Override
    public List<Integer> getValidTenpaiWaits(MahjongGame game, int seat, PlayerHand hand) {
        return UkeireHelper.findTenpaiWaits(
            hand.getClosedCountsCopy(), hand.getMeldCount(),
            true, false, true, true, true, true);
    }

    @Override
    public TileSuit getLackSuit(MahjongGame game, int seat) {
        return null;
    }
}
