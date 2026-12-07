package io.github.hiroaaaa.ballsports.mahjong.core.engine;

import io.github.hiroaaaa.ballsports.mahjong.core.model.PlayerHand;
import io.github.hiroaaaa.ballsports.mahjong.core.model.TileSuit;

import java.util.List;

/**
 * 麻将规则策略接口：定义牌池规模、副露约束、起胡番数、振听与计番算分及特殊阶段钩子。
 */
public interface MahjongRule {

    /**
     * 规则评估出的和牌结果。
     */
    final class WinEvaluation {
        private final boolean valid;
        private final int fan;
        private final int fu;
        private final int points;
        private final List<String> yakuNames;

        private WinEvaluation(boolean valid, int fan, int fu, int points, List<String> yakuNames) {
            this.valid = valid;
            this.fan = fan;
            this.fu = fu;
            this.points = points;
            this.yakuNames = yakuNames;
        }

        public static WinEvaluation invalid() {
            return new WinEvaluation(false, 0, 0, 0, java.util.Collections.<String>emptyList());
        }

        public static WinEvaluation valid(int fan, int fu, int points, List<String> yakuNames) {
            return new WinEvaluation(true, fan, fu, points,
                java.util.Collections.unmodifiableList(new java.util.ArrayList<String>(yakuNames)));
        }

        public boolean isValid() {
            return valid;
        }

        public int getFan() {
            return fan;
        }

        public int getFu() {
            return fu;
        }

        public int getPoints() {
            return points;
        }

        public List<String> getYakuNames() {
            return yakuNames;
        }
    }

    String getRuleId();

    String getDisplayName();

    int getInitialScore();

    int getTotalTileCount();

    boolean includesHonors();

    boolean includesFlowers();

    int getDeadWallSize();

    boolean allowsChi();

    boolean allowsMultiWin();

    boolean continuesAfterWin();

    boolean allowsSevenPairs();

    boolean allowsQuadSevenPairs();

    boolean allowsThirteenOrphans();

    boolean allowsAllUnrelated();

    boolean hasExchangePhase();

    boolean hasLackSelectionPhase();

    boolean supportsRiichi();

    /**
     * 校验出牌动作是否符合当前规则（如四川定缺必打缺门、立直锁定等）。
     */
    boolean canDiscard(MahjongGame game, int seat, int tileId);

    /**
     * 校验吃/碰/明杠是否符合当前规则（如四川缺门禁碰杠）。
     */
    boolean canClaimTile(MahjongGame game, int seat, int tileId);

    /**
     * 校验暗杠或加杠是否符合当前规则。
     */
    boolean canDeclareSelfKong(MahjongGame game, int seat, int tileId, boolean isAnGang);

    /**
     * 校验是否可声明立直及打出牌后是否听牌。
     */
    boolean canDeclareRiichi(MahjongGame game, int seat, int discardTileId);

    /**
     * 判定指定手牌在当前牌桌上下文下是否满足胡牌条件（含起胡番数、役种、振听、定缺校验）。
     */
    WinEvaluation evaluateWin(MahjongGame game,
                              int seat,
                              int winningTile,
                              boolean tsumo,
                              boolean isRobbingKong,
                              boolean isRinshan,
                              boolean isLastTile);

    /**
     * 结算单次和牌分值转移（保证严格零和）。
     */
    void settleWin(MahjongGame game,
                   int winnerSeat,
                   int loserSeat,
                   boolean tsumo,
                   WinEvaluation eval,
                   int[] scoreDeltas,
                   List<String> logs);

    /**
     * 杠牌即时分值结算钩子（如四川刮风下雨）。
     */
    void onKongDeclared(MahjongGame game,
                        int seat,
                        io.github.hiroaaaa.ballsports.mahjong.core.model.MeldType kongType,
                        int targetSeat,
                        int[] scoreDeltas,
                        List<String> logs);

    /**
     * 流局结算钩子（如四川退税/查花猪/查叫、日麻听牌罚符）。
     */
    void settleRyukyoku(MahjongGame game,
                        String reason,
                        int[] scoreDeltas,
                        List<String> logs);

    /**
     * 判定对局是否因特殊流局（如四风连打/四家立直/四杠散了）立即结束。
     */
    String checkSpecialRyukyoku(MahjongGame game);

    /**
     * 玩家摸牌/弃牌是否合法地使听牌等待面无视缺门等规则限制。
     */
    List<Integer> getValidTenpaiWaits(MahjongGame game, int seat, PlayerHand hand);

    /**
     * 获取玩家定缺花色（无定缺机制返回 null）。
     */
    TileSuit getLackSuit(MahjongGame game, int seat);
}
