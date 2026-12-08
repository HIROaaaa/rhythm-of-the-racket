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
 * 香港麻将（清章）规则引擎：
 * - 136 张牌池（万条饼风箭）；
 * - 3 番起和，支持辣度封顶（默认 8 番封顶，可配置 8/10 番）；
 * - 涵盖经典番型：平胡、混一色、清一色、对对胡、大三元、小三元、大四喜、小四喜、字一色、十三幺。
 */
public final class HongKongRule implements MahjongRule {

    public static final int BASE_UNIT = 5;

    private final int minFan;
    private final int maxFanCap;

    public HongKongRule() {
        this(3, 8);
    }

    public HongKongRule(int minFan) {
        this(minFan, 8);
    }

    public HongKongRule(int minFan, int maxFanCap) {
        this.minFan = Math.max(0, minFan);
        this.maxFanCap = Math.max(3, maxFanCap);
    }

    @Override
    public String getRuleId() {
        return "hk";
    }

    @Override
    public String getDisplayName() {
        return "香港麻将（清章）";
    }

    @Override
    public int getInitialScore() {
        return 1000;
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
        return false;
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
        return false;
    }

    public int getMinFan() {
        return minFan;
    }

    public int getMaxFanCap() {
        return maxFanCap;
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
        if (!tsumo && game.isSameTurnFuriten(seat)) {
            return WinEvaluation.invalid();
        }
        PlayerHand hand = game.getHand(seat);
        int[] closed = RuleEvalUtil.buildClosedCountsForWin(hand, winningTile, tsumo);
        if (closed == null) {
            return WinEvaluation.invalid();
        }

        List<AgariHelper.WinDecomposition> decomps = AgariHelper.findAllDecompositions(
            closed, hand.getMeldCount(), false, false, true, false);
        if (decomps.isEmpty()) {
            return WinEvaluation.invalid();
        }

        WinEvaluation best = WinEvaluation.invalid();
        for (AgariHelper.WinDecomposition dec : decomps) {
            WinEvaluation ev = scoreDecomposition(game, seat, hand, closed, dec, tsumo, isRobbingKong, isRinshan, isLastTile);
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
                                             boolean tsumo,
                                             boolean isRobbingKong,
                                             boolean isRinshan,
                                             boolean isLastTile) {
        List<String> yaku = new ArrayList<String>();
        int fan = 0;
        List<Meld> melds = hand.getMelds();

        if (dec.getShape() == AgariHelper.WinShape.THIRTEEN_ORPHANS) {
            fan += 13;
            yaku.add("十三幺(13)");
        } else {
            int windTrips = 0;
            for (int w = 27; w <= 30; w++) {
                windTrips += countTriplet(dec, melds, w);
            }
            int dragonTrips = countTriplet(dec, melds, 31) + countTriplet(dec, melds, 32) + countTriplet(dec, melds, 33);

            if (windTrips == 4) {
                fan += 13;
                yaku.add("大四喜(13)");
            } else if (windTrips == 3 && dec.getPairTile() >= 27 && dec.getPairTile() <= 30) {
                fan += 6;
                yaku.add("小四喜(6)");
            }

            if (dragonTrips == 3) {
                fan += 8;
                yaku.add("大三元(8)");
            } else if (dragonTrips == 2 && dec.getPairTile() >= 31 && dec.getPairTile() <= 33) {
                fan += 5;
                yaku.add("小三元(5)");
            } else {
                if (countTriplet(dec, melds, 31) > 0) { fan += 1; yaku.add("红中(1)"); }
                if (countTriplet(dec, melds, 32) > 0) { fan += 1; yaku.add("发财(1)"); }
                if (countTriplet(dec, melds, 33) > 0) { fan += 1; yaku.add("白板(1)"); }
            }

            if (windTrips < 4) {
                if (countTriplet(dec, melds, game.getPrevalentWind()) > 0) {
                    fan += 1;
                    yaku.add("圈风(1)");
                }
                if (countTriplet(dec, melds, game.getSeatWind(seat)) > 0) {
                    fan += 1;
                    yaku.add("门风(1)");
                }
            }

            boolean[] hasHonors = new boolean[1];
            int suits = RuleEvalUtil.countUsedNumberedSuits(closed, melds, hasHonors);
            boolean allHonors = (suits == 0 && hasHonors[0]);
            if (allHonors) {
                fan += 10;
                yaku.add("字一色(10)");
            } else if (suits == 1 && !hasHonors[0]) {
                fan += 7;
                yaku.add("清一色(7)");
            } else if (suits == 1) {
                fan += 3;
                yaku.add("混一色(3)");
            }

            if (isAllTriplets(dec, melds) && windTrips < 4 && !allHonors) {
                fan += 3;
                yaku.add("对对胡(3)");
            } else if (isAllSequences(dec, melds)) {
                fan += 1;
                yaku.add("平胡(1)");
            }

            if (RuleEvalUtil.isAllTerminalsOrHonors(closed, melds) && !allHonors) {
                fan += 4;
                yaku.add("混幺九(4)");
            }

            if (tsumo) {
                fan += 1;
                yaku.add("自摸(1)");
            }
            if (isRinshan) {
                fan += 1;
                yaku.add("杠上开花(1)");
            }
            if (isRobbingKong) {
                fan += 1;
                yaku.add("抢杠(1)");
            }
            if (isLastTile) {
                fan += 1;
                yaku.add("海底捞月(1)");
            }
        }

        if (fan < minFan) {
            return WinEvaluation.invalid();
        }
        int capped = Math.min(maxFanCap, fan);
        int points = spicyPoints(capped) * BASE_UNIT;
        return WinEvaluation.valid(capped, 0, points, yaku);
    }

    private static int spicyPoints(int fan) {
        if (fan <= 0) return 1;
        if (fan == 1) return 2;
        if (fan == 2) return 4;
        if (fan == 3) return 8;
        if (fan == 4) return 16;
        if (fan == 5) return 24;
        if (fan == 6) return 32;
        if (fan == 7) return 48;
        if (fan == 8) return 64;
        if (fan == 9) return 96;
        return 128;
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

    private static boolean isAllSequences(AgariHelper.WinDecomposition dec, List<Meld> melds) {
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

    @Override
    public void settleWin(MahjongGame game,
                          int winnerSeat,
                          int loserSeat,
                          boolean tsumo,
                          WinEvaluation eval,
                          int[] scoreDeltas,
                          List<String> logs) {
        if (tsumo) {
            int pts = game.scaleScore(eval.getPoints());
            for (int s = 0; s < 4; s++) {
                if (s == winnerSeat) {
                    continue;
                }
                game.addScore(s, -pts);
                game.addScore(winnerSeat, pts);
                scoreDeltas[s] -= pts;
                scoreDeltas[winnerSeat] += pts;
            }
            logs.add("座位" + winnerSeat + " 自摸 " + eval.getYakuNames() + " (" + eval.getFan() + "番, 每家" + pts + "分)");
        } else {
            // 全铳：放铳者独付 2 * pts
            int pay = game.scaleScore(eval.getPoints() * 2);
            game.addScore(loserSeat, -pay);
            game.addScore(winnerSeat, pay);
            scoreDeltas[loserSeat] -= pay;
            scoreDeltas[winnerSeat] += pay;
            logs.add("座位" + winnerSeat + " 荣和 座位" + loserSeat + " " + eval.getYakuNames() + " (" + eval.getFan() + "番全铳" + pay + "分)");
        }
    }

    @Override
    public void onKongDeclared(MahjongGame game,
                               int seat,
                               MeldType kongType,
                               int targetSeat,
                               int[] scoreDeltas,
                               List<String> logs) {
        // 香港清章开杠不即时算分
    }

    @Override
    public void settleRyukyoku(MahjongGame game,
                               String reason,
                               int[] scoreDeltas,
                               List<String> logs) {
        logs.add("香港麻将流局（无赔付）");
    }

    @Override
    public String checkSpecialRyukyoku(MahjongGame game) {
        return null;
    }

    @Override
    public List<Integer> getValidTenpaiWaits(MahjongGame game, int seat, PlayerHand hand) {
        return UkeireHelper.findTenpaiWaits(
            hand, false, false, true, false, true);
    }

    @Override
    public TileSuit getLackSuit(MahjongGame game, int seat) {
        return null;
    }
}
