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
import java.util.Arrays;
import java.util.List;

/**
 * 国标麻将 (MCR) 规则引擎：
 * - 144 张牌池（含 8 张花牌，摸花自动补花且每花计 1 番，不计入 8 番起和门槛）；
 * - 支持可配置 8 番起和开关（默认开启，关闭时 0~7 番亦可和牌）；
 * - 覆盖常见 1~88 番役种与边张/嵌张/单钓将并应用不重复原则，提供前后端一致的听牌资格分类。
 */
public final class McrRule implements MahjongRule {

    public static final int MIN_FAN = 8;
    public static final int BASE_POINTS = 8;
    public static final int SCORE_MULTIPLIER = 5;

    public static final int WAIT_INVALID = 0;
    public static final int WAIT_TSUMO_ONLY = 1;
    public static final int WAIT_RON_AND_TSUMO = 2;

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
        return true;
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
        boolean requireEightFan = (game == null || game.getRuleSettings() == null
            || game.getRuleSettings().isMcrEightFanMinimum());
        return evaluateHandStatic(
            closed,
            hand.getMelds(),
            hand.getFlowerCount(),
            game.getSeatWind(seat),
            game.getPrevalentWind(),
            requireEightFan,
            winningTile,
            tsumo,
            isRinshan,
            isRobbingKong,
            isLastTile,
            !isRobbingKong && publicCopies(game, winningTile, !tsumo) == 3
        );
    }
    public static int publicCopies(MahjongGame game, int tile, boolean excludeDiscard) {
        if (game == null) return 0;
        int copies = 0;
        for (int seat = 0; seat < 4; seat++) {
            List<Integer> river = game.getRiver(seat);
            int size = river.size();
            if (excludeDiscard && seat == game.getLastDiscardSeat() && size > 0 && river.get(size - 1) == tile) size--;
            for (int i = 0; i < size; i++) if (river.get(i) == tile) copies++;
            for (Meld meld : game.getHand(seat).getMelds()) {
                if (meld.getType() == MeldType.AN_GANG) continue;
                for (int t : meld.getTiles()) if (t == tile) copies++;
            }
        }
        return copies;
    }

    /**
     * 分类 13 张听牌状态下单张待牌的国标胡牌资格（前后端共用）：
     * - WAIT_RON_AND_TSUMO：点炮（及自摸）均满足番数门槛；
     * - WAIT_TSUMO_ONLY：仅自摸满足 8 番门槛，他人点炮不足 8 番（仅在开启 8 番起和时可能出现）；
     * - WAIT_INVALID：自摸与点炮均不足 8 番门槛或牌型非法。
     */
    public static int classifyWaitEligibility(int[] closed13,
                                              List<Meld> melds,
                                              int flowerCount,
                                              int seatWind,
                                              int prevalentWind,
                                              boolean requireEightFan,
                                              int waitTile) {
        return classifyWaitEligibility(closed13, melds, flowerCount, seatWind, prevalentWind,
            requireEightFan, waitTile, false);
    }

    public static int classifyWaitEligibility(int[] closed13, List<Meld> melds, int flowerCount,
                                              int seatWind, int prevalentWind, boolean requireEightFan,
                                              int waitTile, boolean lastCopy) {
        if (closed13 == null || closed13.length < MahjongTile.BASIC_TILE_KIND_COUNT
            || !MahjongTile.isValidBasicId(waitTile) || closed13[waitTile] >= 4) {
            return WAIT_INVALID;
        }
        int[] closed14 = Arrays.copyOf(closed13, MahjongTile.BASIC_TILE_KIND_COUNT);
        closed14[waitTile]++;

        WinEvaluation ronEval = evaluateHandStatic(
            closed14, melds, flowerCount, seatWind, prevalentWind, requireEightFan,
            waitTile, false, false, false, false, lastCopy);
        if (ronEval.isValid()) {
            return WAIT_RON_AND_TSUMO;
        }
        if (!requireEightFan) {
            return WAIT_INVALID;
        }
        WinEvaluation tsumoEval = evaluateHandStatic(
            closed14, melds, flowerCount, seatWind, prevalentWind, true,
            waitTile, true, false, false, false, lastCopy);
        return tsumoEval.isValid() ? WAIT_TSUMO_ONLY : WAIT_INVALID;
    }

    public static WinEvaluation evaluateHandStatic(int[] closed,
                                                   List<Meld> melds,
                                                   int flowerCount,
                                                   int seatWind,
                                                   int prevalentWind,
                                                   boolean requireEightFan,
                                                   int winningTile,
                                                   boolean tsumo,
                                                   boolean isRinshan,
                                                   boolean isRobbingKong,
                                                   boolean isLastTile) {
        return evaluateHandStatic(closed, melds, flowerCount, seatWind, prevalentWind, requireEightFan,
            winningTile, tsumo, isRinshan, isRobbingKong, isLastTile, false);
    }

    private static WinEvaluation evaluateHandStatic(int[] closed, List<Meld> melds, int flowerCount,
                                                    int seatWind, int prevalentWind, boolean requireEightFan,
                                                    int winningTile, boolean tsumo, boolean isRinshan,
                                                    boolean isRobbingKong, boolean isLastTile, boolean lastCopy) {
        if (!MahjongTile.isValidBasicId(winningTile) || closed == null
            || closed.length < MahjongTile.BASIC_TILE_KIND_COUNT || closed[winningTile] <= 0) {
            return WinEvaluation.invalid();
        }
        List<Meld> safeMelds = melds == null ? java.util.Collections.<Meld>emptyList() : melds;
        List<AgariHelper.WinDecomposition> decomps = AgariHelper.findAllDecompositions(
            closed, safeMelds.size(), true, true, true, true, true);
        if (decomps.isEmpty()) {
            return WinEvaluation.invalid();
        }

        int[] closed13 = Arrays.copyOf(closed, MahjongTile.BASIC_TILE_KIND_COUNT);
        closed13[winningTile]--;
        boolean isSingleWait = UkeireHelper.findTenpaiWaits(
            closed13, safeMelds.size(), true, true, true, true, true, true).size() == 1;
        boolean menzen = true;
        for (Meld m : safeMelds) {
            if (m.getType() != MeldType.AN_GANG) {
                menzen = false;
                break;
            }
        }

        WinEvaluation best = WinEvaluation.invalid();
        for (AgariHelper.WinDecomposition dec : decomps) {
            WinEvaluation ev = scoreDecompositionStatic(
                safeMelds, menzen, flowerCount, seatWind, prevalentWind, requireEightFan,
                isSingleWait, closed, dec, winningTile, tsumo, isRobbingKong, isRinshan, isLastTile, lastCopy);
            if (ev.isValid() && (!best.isValid() || ev.getFan() > best.getFan())) {
                best = ev;
            }
        }
        return best;
    }

    private static WinEvaluation scoreDecompositionStatic(List<Meld> melds,
                                                          boolean menzen,
                                                          int flowerCount,
                                                          int seatWindTile,
                                                          int prevalentWindTile,
                                                          boolean requireEightFan,
                                                          boolean isSingleWait,
                                                          int[] closed,
                                                          AgariHelper.WinDecomposition dec,
                                                          int winningTile,
                                                          boolean tsumo,
                                                          boolean isRobbingKong,
                                                          boolean isRinshan,
                                                          boolean isLastTile,
                                                          boolean lastCopy) {
        List<String> yaku = new ArrayList<String>();
        int baseFan = 0;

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
            if (tsumo && !isLastTile && !isRinshan) {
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
            for (int t = 0; t < MahjongTile.BASIC_TILE_KIND_COUNT; t++) {
                if (closed[t] == 4) {
                    baseFan += 2;
                    yaku.add("四归一(2)");
                }
            }
            if (tsumo && !isLastTile && !isRinshan) {
                baseFan += 1;
                yaku.add("自摸(1)");
            }
        } else if (dec.getShape() == AgariHelper.WinShape.COMBINATION_DRAGON) {
            baseFan += 12;
            yaku.add("组合龙(12)");
            if (menzen) {
                if (tsumo) {
                    baseFan += 4;
                    yaku.add("不求人(4)");
                } else {
                    baseFan += 2;
                    yaku.add("门前清(2)");
                }
            } else if (tsumo && !isLastTile && !isRinshan) {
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

            int seatWindIdx = (seatWindTile - 27) & 3;
            int prevWindIdx = (prevalentWindTile - 27) & 3;
            if (!bigFourWinds) {
                if (windTrips[prevWindIdx] > 0) {
                    baseFan += 2;
                    yaku.add("圈风刻(2)");
                }
                if (windTrips[seatWindIdx] > 0) {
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
            } else if (suits == 2) {
                baseFan += 1;
                yaku.add("缺一门(1)");
            }

            if (suits == 3 && hasAnyWind(closed, melds) && hasAnyDragon(closed, melds)) {
                baseFan += 6;
                yaku.add("五门齐(6)");
            }

            if (!hasHonors[0] && suits > 1 && !isAllSequenceWithNumberedPair(dec, melds)
                && !RuleEvalUtil.isTanyao(closed, melds)) {
                baseFan += 1;
                yaku.add("无字(1)");
            }

            boolean quanQiuRen = !tsumo && melds.size() == 4 && countMeldsOfType(melds, MeldType.AN_GANG) == 0;
            if (quanQiuRen) {
                baseFan += 6;
                yaku.add("全求人(6)");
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

            int[][] tripRankSuits = collectTripletRankSuits(dec, melds);
            for (int r = 0; r < 9; r++) {
                int distinctSuits = (tripRankSuits[r][0] > 0 ? 1 : 0)
                    + (tripRankSuits[r][1] > 0 ? 1 : 0)
                    + (tripRankSuits[r][2] > 0 ? 1 : 0);
                if (distinctSuits == 3) {
                    baseFan += 16;
                    yaku.add("三同刻(16)");
                } else if (distinctSuits == 2) {
                    baseFan += 2;
                    yaku.add("双同刻(2)");
                }
            }

            int[][] seqCounts = collectSequenceCounts(dec, melds);
            boolean pureStraight = hasPureStraight(seqCounts);
            if (pureStraight) {
                baseFan += 16;
                yaku.add("清龙(16)");
            } else if (hasMixedStraight(seqCounts)) {
                baseFan += 8;
                yaku.add("花龙(8)");
            }

            boolean pureTripleSameSeq = false;
            for (int s = 0; s < 3; s++) {
                for (int r = 0; r < 7; r++) {
                    if (seqCounts[s][r] >= 3) {
                        pureTripleSameSeq = true;
                        baseFan += 24;
                        yaku.add("一色三同顺(24)");
                    }
                }
            }

            boolean[] rankMixedTriple = new boolean[7];
            for (int r = 0; r < 7; r++) {
                if (seqCounts[0][r] > 0 && seqCounts[1][r] > 0 && seqCounts[2][r] > 0) {
                    rankMixedTriple[r] = true;
                    baseFan += 8;
                    yaku.add("三色三同顺(8)");
                }
            }

            if (!pureTripleSameSeq) {
                for (int s = 0; s < 3; s++) {
                    for (int r = 0; r < 7; r++) {
                        if (seqCounts[s][r] >= 2) {
                            baseFan += 1;
                            yaku.add("一般高(1)");
                        }
                    }
                }
            }

            for (int r = 0; r < 7; r++) {
                if (!rankMixedTriple[r]) {
                    int suitsAtRank = (seqCounts[0][r] > 0 ? 1 : 0)
                        + (seqCounts[1][r] > 0 ? 1 : 0)
                        + (seqCounts[2][r] > 0 ? 1 : 0);
                    if (suitsAtRank == 2) {
                        baseFan += 1;
                        yaku.add("喜相逢(1)");
                    }
                }
            }

            if (!pureStraight) {
                for (int s = 0; s < 3; s++) {
                    for (int r = 0; r <= 3; r++) {
                        if (seqCounts[s][r] > 0 && seqCounts[s][r + 3] > 0) {
                            baseFan += 1;
                            yaku.add("连六(1)");
                            break;
                        }
                    }
                    if (seqCounts[s][0] > 0 && seqCounts[s][6] > 0) {
                        baseFan += 1;
                        yaku.add("老少副(1)");
                    }
                }
            }

            if (!allHonors && !allTerminals && !allTermOrHonor && isOutsideHand(dec, melds)) {
                baseFan += 4;
                yaku.add("全带幺(4)");
            }

            if (!allHonors && !allTerminals && !allTermOrHonor && !bigFourWinds && !smallFourWinds) {
                int[] terminals = {0, 8, 9, 17, 18, 26};
                for (int term : terminals) {
                    if (countTriplet(dec, melds, term) > 0) {
                        baseFan += 1;
                        yaku.add("幺九刻(1)");
                    }
                }
                for (int w = 0; w < 4; w++) {
                    if (w != seatWindIdx && w != prevWindIdx && windTrips[w] > 0) {
                        baseFan += 1;
                        yaku.add("幺九刻(1)");
                    }
                }
            }

            int[] nonKongTotal = Arrays.copyOf(closed, MahjongTile.BASIC_TILE_KIND_COUNT);
            for (Meld m : melds) {
                if (m.getType() == MeldType.CHI || m.getType() == MeldType.PENG) {
                    for (int t : m.getTiles()) {
                        if (MahjongTile.isValidBasicId(t)) {
                            nonKongTotal[t]++;
                        }
                    }
                }
            }
            for (int t = 0; t < MahjongTile.BASIC_TILE_KIND_COUNT; t++) {
                if (nonKongTotal[t] == 4) {
                    baseFan += 2;
                    yaku.add("四归一(2)");
                }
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
            } else if (tsumo && !isLastTile && !isRinshan) {
                baseFan += 1;
                yaku.add("自摸(1)");
            }

            if (isSingleWait) {
                if (!quanQiuRen && dec.getPairTile() == winningTile) {
                    baseFan += 1;
                    yaku.add("单钓将(1)");
                } else {
                    boolean addedWait = false;
                    for (AgariHelper.ClosedGroup g : dec.getClosedGroups()) {
                        if (!g.isSequence()) {
                            continue;
                        }
                        int st = g.getStartTile();
                        int sr = st % 9;
                        if ((sr == 0 && winningTile == st + 2) || (sr == 6 && winningTile == st)) {
                            baseFan += 1;
                            yaku.add("边张(1)");
                            addedWait = true;
                            break;
                        }
                    }
                    if (!addedWait) {
                        for (AgariHelper.ClosedGroup g : dec.getClosedGroups()) {
                            if (g.isSequence() && winningTile == g.getStartTile() + 1) {
                                baseFan += 1;
                                yaku.add("嵌张(1)");
                                break;
                            }
                        }
                    }
                }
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

        if (lastCopy) {
            baseFan += 4;
            yaku.add("和绝张(4)");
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

        // 开启 8 番起和时花牌不计入 8 番门槛；关闭 8 番起和时允许 0~7 番直接按 (8 + 番数) 计分和牌
        if (requireEightFan && baseFan < MIN_FAN) {
            return WinEvaluation.invalid();
        }
        if (yaku.isEmpty()) {
            yaku.add("无番(0)");
        }

        if (flowerCount > 0) {
            yaku.add("花牌x" + flowerCount);
        }
        int totalFan = baseFan + flowerCount;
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
        boolean ronSkipped = RuleEvalUtil.canCompleteSequence(dec, winningTile);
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

    private static boolean hasPureStraight(int[][] seq) {
        for (int s = 0; s < 3; s++) {
            if (seq[s][0] > 0 && seq[s][3] > 0 && seq[s][6] > 0) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasMixedStraight(int[][] seq) {
        int[][] perms = {{0, 1, 2}, {0, 2, 1}, {1, 0, 2}, {1, 2, 0}, {2, 0, 1}, {2, 1, 0}};
        for (int[] p : perms) {
            if (seq[p[0]][0] > 0 && seq[p[1]][3] > 0 && seq[p[2]][6] > 0) {
                return true;
            }
        }
        return false;
    }

    private static int[][] collectSequenceCounts(AgariHelper.WinDecomposition dec, List<Meld> melds) {
        int[][] seq = new int[3][7];
        for (Meld m : melds) {
            if (m.getType() == MeldType.CHI) {
                int st = m.getFirstTile();
                seq[st / 9][st % 9]++;
            }
        }
        for (AgariHelper.ClosedGroup g : dec.getClosedGroups()) {
            if (g.isSequence()) {
                int st = g.getStartTile();
                seq[st / 9][st % 9]++;
            }
        }
        return seq;
    }

    private static int[][] collectTripletRankSuits(AgariHelper.WinDecomposition dec, List<Meld> melds) {
        int[][] trip = new int[9][3];
        for (Meld m : melds) {
            if (m.getType() != MeldType.CHI && m.getFirstTile() < 27) {
                int t = m.getFirstTile();
                trip[t % 9][t / 9]++;
            }
        }
        for (AgariHelper.ClosedGroup g : dec.getClosedGroups()) {
            if (!g.isSequence() && g.getStartTile() < 27) {
                int t = g.getStartTile();
                trip[t % 9][t / 9]++;
            }
        }
        return trip;
    }

    private static boolean hasAnyWind(int[] closed, List<Meld> melds) {
        for (int t = 27; t <= 30; t++) {
            if (closed[t] > 0) {
                return true;
            }
        }
        for (Meld m : melds) {
            for (int t : m.getTiles()) {
                if (t >= 27 && t <= 30) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean hasAnyDragon(int[] closed, List<Meld> melds) {
        for (int t = 31; t <= 33; t++) {
            if (closed[t] > 0) {
                return true;
            }
        }
        for (Meld m : melds) {
            for (int t : m.getTiles()) {
                if (t >= 31 && t <= 33) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean isOutsideHand(AgariHelper.WinDecomposition dec, List<Meld> melds) {
        if (!MahjongTile.isTerminalOrHonor(dec.getPairTile())) {
            return false;
        }
        for (Meld m : melds) {
            boolean hasYaoJiu = false;
            for (int t : m.getTiles()) {
                if (MahjongTile.isTerminalOrHonor(t)) {
                    hasYaoJiu = true;
                    break;
                }
            }
            if (!hasYaoJiu) {
                return false;
            }
        }
        for (AgariHelper.ClosedGroup g : dec.getClosedGroups()) {
            int st = g.getStartTile();
            if (g.isSequence()) {
                int sr = st % 9;
                if (sr != 0 && sr != 6) {
                    return false;
                }
            } else if (!MahjongTile.isTerminalOrHonor(st)) {
                return false;
            }
        }
        return true;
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
            int per = game.scaleScore(base + scaledFan);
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
            int loserPay = game.scaleScore(base + scaledFan);
            int otherPay = game.scaleScore(base);
            for (int s = 0; s < 4; s++) {
                if (s == winnerSeat) {
                    continue;
                }
                int pay = (s == loserSeat) ? loserPay : otherPay;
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
        int[] closed13 = hand.getClosedCountsCopy();
        List<Integer> rawWaits = UkeireHelper.findTenpaiWaits(
            closed13, hand.getMeldCount(),
            true, true, true, true, true, true);
        if (rawWaits.isEmpty()) {
            return rawWaits;
        }
        boolean requireEightFan = (game == null || game.getRuleSettings() == null
            || game.getRuleSettings().isMcrEightFanMinimum());
        List<Meld> melds = hand.getMelds();
        int flowerCount = hand.getFlowerCount();
        int seatWind = game != null ? game.getSeatWind(seat) : 27;
        int prevWind = game != null ? game.getPrevalentWind() : 27;
        List<Integer> valid = new ArrayList<Integer>();
        for (int w : rawWaits) {
            if (classifyWaitEligibility(closed13, melds, flowerCount, seatWind, prevWind, requireEightFan,
                w, publicCopies(game, w, false) == 3) != WAIT_INVALID) {
                valid.add(w);
            }
        }
        return valid;
    }

    @Override
    public TileSuit getLackSuit(MahjongGame game, int seat) {
        return null;
    }
}
