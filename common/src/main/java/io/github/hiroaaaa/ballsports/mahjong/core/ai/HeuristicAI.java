package io.github.hiroaaaa.ballsports.mahjong.core.ai;

import io.github.hiroaaaa.ballsports.mahjong.core.engine.MahjongMode;
import io.github.hiroaaaa.ballsports.mahjong.core.skill.*;
import io.github.hiroaaaa.ballsports.mahjong.core.algo.ShantenHelper;
import io.github.hiroaaaa.ballsports.mahjong.core.algo.UkeireHelper;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.GamePhase;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.MahjongGame;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.MahjongRule;
import io.github.hiroaaaa.ballsports.mahjong.core.model.ActionType;
import io.github.hiroaaaa.ballsports.mahjong.core.model.MahjongTile;
import io.github.hiroaaaa.ballsports.mahjong.core.model.Meld;
import io.github.hiroaaaa.ballsports.mahjong.core.model.MeldType;
import io.github.hiroaaaa.ballsports.mahjong.core.model.PlayerAction;
import io.github.hiroaaaa.ballsports.mahjong.core.model.PlayerHand;
import io.github.hiroaaaa.ballsports.mahjong.core.model.TileSuit;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * 通用 4 级启发式麻将 AI：
 * 结合向听数（Shanten）、有效进张面（Ukeire）、规则番型倾向与危险度防守进行决策。
 */
public final class HeuristicAI implements MahjongAI {

    @Override
    public PlayerAction decideAction(MahjongGame game, int seat, AIDifficulty difficulty) {
        AIDifficulty diff = difficulty == null ? AIDifficulty.NORMAL : difficulty;
        GamePhase phase = game.getPhase();

        switch (phase) {
            case EXCHANGE:
                return decideExchange(game, seat);
            case LACK_SELECTION:
                return decideLackSuit(game, seat);
            case DRAW:
                return PlayerAction.draw(seat);
            case DISCARD:
                return decideDiscardPhase(game, seat, diff);
            case WAIT_ACTION:
                return decideWaitPhase(game, seat, diff);
            default:
                throw new IllegalStateException("AI cannot decide during phase: " + phase);
        }
    }

    private PlayerAction decideExchange(MahjongGame game, int seat) {
        PlayerHand hand = game.getHand(seat);
        int bestSuit = -1;
        int minCount = Integer.MAX_VALUE;
        for (int s = 0; s < 3; s++) {
            int cnt = 0;
            int base = s * 9;
            for (int i = 0; i < 9; i++) {
                cnt += hand.getClosedCount(base + i);
            }
            if (cnt >= 3 && cnt < minCount) {
                minCount = cnt;
                bestSuit = s;
            }
        }
        int base = bestSuit * 9;
        List<Integer> singletons = new ArrayList<Integer>();
        List<Integer> all = new ArrayList<Integer>();
        for (int i = 0; i < 9; i++) {
            int t = base + i;
            int c = hand.getClosedCount(t);
            if (c == 1) {
                singletons.add(t);
            }
            for (int k = 0; k < c; k++) {
                all.add(t);
            }
        }
        List<Integer> pick = new ArrayList<Integer>(3);
        for (int i = 0; i < singletons.size() && pick.size() < 3; i++) {
            pick.add(singletons.get(i));
        }
        for (int i = 0; i < all.size() && pick.size() < 3; i++) {
            int candidate = all.get(i);
            int already = 0;
            for (int p : pick) {
                if (p == candidate) {
                    already++;
                }
            }
            if (already < hand.getClosedCount(candidate)) {
                pick.add(candidate);
            }
        }
        return PlayerAction.exchange(seat, pick);
    }

    private PlayerAction decideLackSuit(MahjongGame game, int seat) {
        PlayerHand hand = game.getHand(seat);
        TileSuit best = TileSuit.WAN;
        int minScore = Integer.MAX_VALUE;
        for (int s = 0; s < 3; s++) {
            int base = s * 9;
            int count = 0;
            int pairs = 0;
            for (int i = 0; i < 9; i++) {
                int c = hand.getClosedCount(base + i);
                count += c;
                if (c >= 2) {
                    pairs++;
                }
            }
            int score = count * 10 + pairs * 4;
            if (score < minScore) {
                minScore = score;
                best = TileSuit.fromOrdinal(s);
            }
        }
        return PlayerAction.selectLack(seat, best);
    }

    private PlayerAction decideDiscardPhase(MahjongGame game, int seat, AIDifficulty diff) {
        List<PlayerAction> legal = game.getLegalActionsForSeat(seat);
        if (legal.isEmpty()) {
            throw new IllegalStateException("No legal discard-phase actions for seat " + seat);
        }

        // 1. 自摸和牌优先
        for (PlayerAction a : legal) {
            if (a.getType() == ActionType.HU) {
                return a;
            }
        }

        // 2. 立直锁定状态：仅处理不改听暗杠或摸切
        if (game.isRiichi(seat)) {
            for (PlayerAction a : legal) {
                if (a.getType() == ActionType.DISCARD) {
                    return a;
                }
            }
            return legal.get(0);
        }

        MahjongRule rule = game.getRule();
        PlayerHand hand = game.getHand(seat);
        int[] visible = game.getVisibleTileCountsForSeat(seat);

        // 3. 收集可立直动作（优先级高于普通出牌）
        List<PlayerAction> riichiOpts = new ArrayList<PlayerAction>();
        List<PlayerAction> discardOpts = new ArrayList<PlayerAction>();
        List<PlayerAction> kongOpts = new ArrayList<PlayerAction>();
        for (PlayerAction a : legal) {
            if (a.getType() == ActionType.RIICHI) {
                riichiOpts.add(a);
            } else if (a.getType() == ActionType.DISCARD) {
                discardOpts.add(a);
            } else if (a.getType() == ActionType.AN_GANG || a.getType() == ActionType.JIA_GANG) {
                kongOpts.add(a);
            }
        }

        if (game.skills() != null && game.skills().skill(seat) == MahjongSkill.RINSHAN_BLOOM
            && !kongOpts.isEmpty() && !hasDangerousOpponentRiichi(game, seat)
            && shouldDeclareSelfKong(game, seat, hand, kongOpts.get(0), diff)) return kongOpts.get(0);

        if (!riichiOpts.isEmpty()) {
            boolean skipLateBadRiichi = false;
            if (diff == AIDifficulty.GODLIKE && hasDangerousOpponentRiichi(game, seat)
                    && game.getRemainingLiveWallTiles() <= 14) {
                int bestCopies = bestCandidateUkeire(hand, riichiOpts, visible, rule);
                if (bestCopies <= 2) {
                    skipLateBadRiichi = true;
                }
            }
            if (!skipLateBadRiichi) {
                PlayerAction bestRiichi = pickBestDiscardAction(game, seat, hand, riichiOpts, visible, diff);
                if (bestRiichi != null) {
                    return bestRiichi;
                }
            }
        }

        // 4. 开杠决策（不破坏听牌/安全且符合规则收益时开杠）
        if (!kongOpts.isEmpty() && shouldDeclareSelfKong(game, seat, hand, kongOpts.get(0), diff)) {
            return kongOpts.get(0);
        }

        // 5. 从合法 DISCARD 中挑选综合得分最高者
        PlayerAction bestDiscard = pickBestDiscardAction(game, seat, hand, discardOpts, visible, diff);
        return bestDiscard != null ? bestDiscard : legal.get(0);
    }

    public static boolean trySkill(MahjongGame game, int seat) {
        MahjongSkillState state = game.skills();
        if (state == null || !state.available(seat)) return false;
        for (PlayerAction a : game.getLegalActionsForSeat(seat)) {
            if (a.getType() == ActionType.HU) return false;
        }
        PlayerHand hand = game.getHand(seat);
        int shanten = game.getStandardShanten(seat);
        MahjongSkill k = state.skill(seat);
        if (k == MahjongSkill.ORBIT_SHIFT) {
            return game.tryActivateSkill(seat, -1, -1, -1);
        }
        if (k == MahjongSkill.SPIRIT_SAFEGUARD) {
            return game.anyOpponentRiichiOrTenpai(seat) && state.dangerMask(seat) != 0L && shanten >= 1
                && game.tryActivateSkill(seat, -1, -1, -1);
        }
        if (k == MahjongSkill.CELESTIAL_GLIMPSE) {
            return (game.anyOpponentRiichiOrTenpai(seat) || game.getRemainingLiveWallTiles() <= 50)
                && game.tryActivateSkill(seat, -1, -1, -1);
        }
        if (k == MahjongSkill.SEAL_RECLAIM) {
            if (game.getScore(seat) >= MahjongSkillState.OFFERING && shanten <= 2) {
                for (int i = 0; i < hand.getMeldCount(); i++) {
                    if (!hand.getMelds().get(i).isGang()) return game.tryActivateSkill(seat, i, -1, -1);
                }
            }
            return false;
        }
        if (shanten <= 0) return false;
        List<Integer> tiles = state.handTiles(seat);
        int cut = k == MahjongSkill.ANVIL_REFORGE ? state.recommendation(seat) : -1;
        int[] counts = hand.getClosedWithDrawnCopy();
        for (int i = 0; i < tiles.size(); i++) {
            int t = tiles.get(i);
            if (counts[t] != 1 || state.dora(t) || state.spendsRed(seat, t)) continue;
            if (k == MahjongSkill.ANVIL_REFORGE && t == cut) {
                return game.tryActivateSkill(seat, i, -1, -1);
            }
            counts[t]--;
            if (k == MahjongSkill.RANK_ASCEND && t < 27 && t % 9 < 6) {
                counts[t+3]++;
                int next = ShantenHelper.calculateShanten(counts, hand.getMeldCount(), true, true);
                counts[t+3]--;
                if (next < shanten && game.tryActivateSkill(seat, i, -1, -1)) return true;
            }
            if (k == MahjongSkill.RIVER_EXCHANGE) {
                for (int s = 0; s < 4; s++) if (s != seat) {
                    List<Integer> river = game.getRiver(s);
                    for (int j = 0; j < river.size(); j++) {
                        int r = river.get(j);
                        counts[r]++;
                        int next = ShantenHelper.calculateShanten(counts, hand.getMeldCount(), true, true);
                        counts[r]--;
                        if (next < shanten) return game.tryActivateSkill(seat, i, s, j);
                    }
                }
            }
            counts[t]++;
        }
        return false;
    }

    private boolean shouldDeclareSelfKong(MahjongGame game,
                                          int seat,
                                          PlayerHand hand,
                                          PlayerAction kongAction,
                                          AIDifficulty diff) {
        if (diff != AIDifficulty.CASUAL && hasDangerousOpponentRiichi(game, seat)) {
            return false;
        }
        MahjongRule rule = game.getRule();
        int tile = kongAction.getTile();
        int[] before = hand.getClosedWithDrawnCopy();
        int shantenBefore = ShantenHelper.calculateShanten(
            before, hand.getMeldCount(), rule.allowsSevenPairs(), rule.allowsQuadSevenPairs(), rule.allowsThirteenOrphans());

        int[] after = hand.getClosedWithDrawnCopy();
        int removeCount = kongAction.getType() == ActionType.AN_GANG ? 4 : 1;
        if (after[tile] < removeCount) {
            return false;
        }
        after[tile] -= removeCount;
        int newMeldCount = kongAction.getType() == ActionType.AN_GANG
            ? hand.getMeldCount() + 1
            : hand.getMeldCount();
        int shantenAfter = ShantenHelper.calculateShanten(
            after, newMeldCount, rule.allowsSevenPairs(), rule.allowsQuadSevenPairs(), rule.allowsThirteenOrphans());
        return shantenAfter <= shantenBefore;
    }

    private static int bestCandidateUkeire(PlayerHand hand,
                                           List<PlayerAction> candidates,
                                           int[] visible,
                                           MahjongRule rule) {
        int[] baseClosed = hand.getClosedWithDrawnCopy();
        int meldCount = hand.getMeldCount();
        int best = 0;
        for (PlayerAction action : candidates) {
            int t = action.getTile();
            if (t < 0 || t >= baseClosed.length || baseClosed[t] <= 0) {
                continue;
            }
            baseClosed[t]--;
            UkeireHelper.UkeireResult uk = UkeireHelper.calculateUkeire(
                baseClosed, meldCount, visible,
                rule.allowsSevenPairs(), rule.allowsQuadSevenPairs(),
                rule.allowsThirteenOrphans(), rule.includesHonors());
            baseClosed[t]++;
            if (uk.getShanten() == 0 && uk.getTotalRemainingCopies() > best) {
                best = uk.getTotalRemainingCopies();
            }
        }
        return best;
    }

    private PlayerAction pickBestDiscardAction(MahjongGame game,
                                               int seat,
                                               PlayerHand hand,
                                               List<PlayerAction> candidates,
                                               int[] visible,
                                               AIDifficulty diff) {
        if (candidates.isEmpty()) {
            return null;
        }
        MahjongRule rule = game.getRule();
        int[] baseClosed = hand.getClosedWithDrawnCopy();
        int meldCount = hand.getMeldCount();
        int shantenBefore = ShantenHelper.calculateShanten(
            baseClosed, meldCount, rule.allowsSevenPairs(), rule.allowsQuadSevenPairs(), rule.allowsThirteenOrphans());
        boolean anyOppRiichi = hasDangerousOpponentRiichi(game, seat);
        List<Integer> doraTiles = computeDoraTargets(game);
        double ukeireWeight = diff == AIDifficulty.CASUAL ? 55.0
            : (diff == AIDifficulty.NORMAL ? 120.0
            : (diff == AIDifficulty.HARD ? 145.0 : 165.0));

        PlayerAction bestAction = null;
        double bestScore = -1e18;

        for (PlayerAction action : candidates) {
            int t = action.getTile();
            if (baseClosed[t] <= 0) {
                continue;
            }
            baseClosed[t]--;
            UkeireHelper.UkeireResult uk = UkeireHelper.calculateUkeire(
                baseClosed,
                meldCount,
                visible,
                rule.allowsSevenPairs(),
                rule.allowsQuadSevenPairs(),
                rule.allowsThirteenOrphans(),
                rule.includesHonors()
            );
            baseClosed[t]++;

            double score = -10000.0 * uk.getShanten() + ukeireWeight * uk.getTotalRemainingCopies();

            MahjongSkillState state = game.skills();
            if (state != null) {
                switch (state.skill(seat)) {
                    case CLEAR_MIRROR: score += 80 * uk.getTotalRemainingCopies(); break;
                    case TWIN_PATROL: if (state.parity(t)) score -= 45; break;
                    case CRIMSON_HOARD: if (state.dora(t) || state.spendsRed(seat, t)) score -= 350; break;
                    case SPIRIT_SAFEGUARD:
                        if (anyOppRiichi && (state.dangerMask(seat) & (1L << t)) != 0L && uk.getShanten() >= 1) {
                            score -= diff == AIDifficulty.CASUAL ? 400 : 1200;
                        }
                        break;
                    case CELESTIAL_GLIMPSE:
                        if (state.glimpseTurnsLeft(seat) > 0) {
                            for (int peek : state.glimpseHandTiles(seat)) {
                                if (peek == t) score -= 90;
                                else if (t < 27 && peek < 27 && t / 9 == peek / 9 && Math.abs(t - peek) <= 2) score -= 35;
                            }
                        }
                        break;
                    default: break;
                }
            }

            // 高起和门槛做牌倾向（香港清章 3 番、国标 8 番）：全难度均启用轻量混一色/对对胡/役牌路线引导
            score += evaluateHighThresholdPlanBonus(game, seat, hand, t, diff);

            // 规则与番型倾向（HARD / GODLIKE）
            if (diff == AIDifficulty.HARD || diff == AIDifficulty.GODLIKE) {
                score += evaluateRuleShapeBonus(game, seat, hand, t, doraTiles, diff);
            }

            // 防守安全度加权（CASUAL 不防守；HARD/GODLIKE 面对危险立直可果断 betaori 弃胡保现物）
            if (diff != AIDifficulty.CASUAL && anyOppRiichi) {
                score += evaluateDefenseBonus(game, seat, t, visible, shantenBefore, uk.getShanten(), diff);
            } else if (diff != AIDifficulty.CASUAL) {
                // 日常轻度保留安牌与先打孤张字/边张
                if (MahjongTile.isHonor(t)) {
                    score += 8.0;
                } else {
                    int num = MahjongTile.rankOf(t);
                    if (num == 1 || num == 9) {
                        score += 4.0;
                    }
                }
            }

            if (score > bestScore) {
                bestScore = score;
                bestAction = action;
            }
        }
        return bestAction;
    }

    private double evaluateRuleShapeBonus(MahjongGame game,
                                          int seat,
                                          PlayerHand hand,
                                          int discardTile,
                                          List<Integer> doraTiles,
                                          AIDifficulty diff) {
        double bonus = 0.0;
        double weight = (diff == AIDifficulty.GODLIKE) ? 1.5 : 1.0;

        // 保留宝牌
        for (int d : doraTiles) {
            if (discardTile == d) {
                bonus -= 180.0 * weight;
            }
        }

        // 保留役牌对子
        if (discardTile >= 31 || discardTile == game.getSeatWind(seat) || discardTile == game.getPrevalentWind()) {
            if (hand.getTotalHeldCount(discardTile) >= 2) {
                bonus -= 160.0 * weight;
            }
        }

        // 四川/香港/国标清一色倾向：当某花色密度明显占优时，鼓励保留该主花色
        int[] closed = hand.getClosedWithDrawnCopy();
        int[] suitCounts = new int[3];
        for (int i = 0; i < 27; i++) {
            suitCounts[i / 9] += closed[i];
        }
        for (Meld m : hand.getMelds()) {
            for (int mt : m.getTiles()) {
                if (mt < 27) {
                    suitCounts[mt / 9]++;
                }
            }
        }
        int dominantSuit = 0;
        for (int s = 1; s < 3; s++) {
            if (suitCounts[s] > suitCounts[dominantSuit]) {
                dominantSuit = s;
            }
        }
        if (suitCounts[dominantSuit] >= 8 && discardTile < 27 && (discardTile / 9) == dominantSuit) {
            bonus -= 90.0 * weight;
        }

        // 防止在四川等非字牌或需要保留听牌面的牌型中乱拆对子
        if (hand.getTotalHeldCount(discardTile) == 2 && diff == AIDifficulty.GODLIKE) {
            bonus -= 20.0;
        }

        return bonus;
    }

    private double evaluateHighThresholdPlanBonus(MahjongGame game,
                                                  int seat,
                                                  PlayerHand hand,
                                                  int discardTile,
                                                  AIDifficulty diff) {
        MahjongRule rule = game.getRule();
        String id = rule.getRuleId();
        boolean isHk = "hk".equals(id);
        boolean isMcr = "guobiao".equals(id)
            && (game.getRuleSettings() == null || game.getRuleSettings().isMcrEightFanMinimum());
        if (!isHk && !isMcr) {
            return 0.0;
        }
        if (isHk && rule instanceof io.github.hiroaaaa.ballsports.mahjong.core.engine.rules.HongKongRule) {
            if (((io.github.hiroaaaa.ballsports.mahjong.core.engine.rules.HongKongRule) rule).getMinFan() < 3) {
                return 0.0;
            }
        }

        int[] closed = hand.getClosedWithDrawnCopy();
        int[] suitCounts = new int[3];
        int honorCount = 0;
        int totalPairsOrTrips = 0;
        for (int i = 0; i < 27; i++) {
            suitCounts[i / 9] += closed[i];
            if (closed[i] >= 2) {
                totalPairsOrTrips++;
            }
        }
        for (int i = 27; i < 34; i++) {
            honorCount += closed[i];
            if (closed[i] >= 2) {
                totalPairsOrTrips++;
            }
        }

        boolean[] meldSuits = new boolean[3];
        boolean hasChiMeld = false;
        int meldSuitKindCount = 0;
        for (Meld m : hand.getMelds()) {
            if (m.getType() == MeldType.CHI) {
                hasChiMeld = true;
            } else {
                totalPairsOrTrips++;
            }
            for (int mt : m.getTiles()) {
                if (mt < 27) {
                    int s = mt / 9;
                    if (!meldSuits[s]) {
                        meldSuits[s] = true;
                        meldSuitKindCount++;
                    }
                    suitCounts[s]++;
                } else {
                    honorCount++;
                }
            }
        }

        int lockedSuit = -1;
        if (meldSuitKindCount == 1) {
            for (int s = 0; s < 3; s++) {
                if (meldSuits[s]) {
                    lockedSuit = s;
                    break;
                }
            }
        }

        int bestSuit = lockedSuit >= 0 ? lockedSuit : 0;
        if (lockedSuit < 0) {
            for (int s = 1; s < 3; s++) {
                if (suitCounts[s] > suitCounts[bestSuit]) {
                    bestSuit = s;
                }
            }
        }

        boolean flushPossible = meldSuitKindCount <= 1;
        boolean toitoiPossible = !hasChiMeld;
        int flushTotal = suitCounts[bestSuit] + honorCount;

        double strength = (diff == AIDifficulty.CASUAL) ? 0.85 : 1.15;
        double bonus = 0.0;

        // 强力保护役牌对子/刻子（中发白/场风/自风）
        if (discardTile >= 31 || discardTile == game.getSeatWind(seat) || discardTile == game.getPrevalentWind()) {
            if (hand.getTotalHeldCount(discardTile) >= 2) {
                bonus -= 6000.0 * strength;
            }
        }

        // 方案 A：对对胡路线（4 组以上对子/刻子且未吃牌）
        if (toitoiPossible && totalPairsOrTrips >= 4 && (!flushPossible || totalPairsOrTrips >= 5 || flushTotal < 9)) {
            if (hand.getTotalHeldCount(discardTile) >= 2) {
                bonus -= 5500.0 * strength;
            } else {
                bonus += 3200.0 * strength;
            }
            return bonus;
        }

        // 方案 B：混一色 / 清一色路线（单花色+字牌 >= 7 张或副露已定色）
        if (flushPossible && (lockedSuit >= 0 || flushTotal >= 7)) {
            if (discardTile < 27) {
                int s = discardTile / 9;
                if (s != bestSuit) {
                    bonus += 6800.0 * strength;
                } else {
                    bonus -= 4200.0 * strength;
                }
            } else {
                // 字牌：对子/役牌保留，孤张客风视花色饱满度微调
                if (hand.getTotalHeldCount(discardTile) >= 2) {
                    bonus -= 3600.0 * strength;
                } else if (suitCounts[bestSuit] >= 10) {
                    bonus += 900.0 * strength; // 倾向清一色
                } else {
                    bonus -= 800.0 * strength; // 保留作混一色将牌或碰材
                }
            }
            return bonus;
        }

        return bonus;
    }

    private double evaluateDefenseBonus(MahjongGame game,
                                        int seat,
                                        int tile,
                                        int[] visible,
                                        int shantenBefore,
                                        int resultingShanten,
                                        AIDifficulty diff) {
        double safety = 0.0;
        int riichiOpponents = 0;
        int genbutsuCount = 0;

        for (int s = 0; s < 4; s++) {
            if (s == seat || !game.isRiichi(s)) {
                continue;
            }
            riichiOpponents++;
            if (game.hasEverDiscarded(s, tile)) {
                genbutsuCount++;
            }
        }

        boolean allRiichiGenbutsu = (riichiOpponents > 0 && genbutsuCount == riichiOpponents);
        int liveWall = game.getRemainingLiveWallTiles();
        int sujiStatus = evaluateSujiStatus(game, seat, tile);
        int vis = (tile >= 0 && tile < visible.length) ? visible[tile] : 0;

        if (diff == AIDifficulty.GODLIKE) {
            boolean foldMode = shantenBefore >= 2
                || (shantenBefore >= 1 && (liveWall <= 42 || riichiOpponents >= 2));
            if (foldMode) {
                if (allRiichiGenbutsu) {
                    safety += 14500.0;
                } else if (genbutsuCount > 0) {
                    safety += 3200.0;
                }
                if (MahjongTile.isHonor(tile)) {
                    if (vis >= 3) {
                        safety += 12200.0;
                    } else if (vis == 2) {
                        safety += 5200.0;
                    } else {
                        safety += 1200.0;
                    }
                } else {
                    int rank = MahjongTile.rankOf(tile);
                    if (sujiStatus == 2) {
                        safety += 6800.0;
                    } else if (sujiStatus == 1) {
                        safety += 1800.0;
                    }
                    if (rank == 1 || rank == 9) {
                        safety += 1800.0;
                    } else if (rank >= 4 && rank <= 6 && !allRiichiGenbutsu && sujiStatus == 0 && vis <= 1) {
                        safety -= 4200.0;
                    }
                }
                return safety;
            }
            // Pushing tenpai or early 1-shanten: prefer safer tenpai/efficiency discards.
            if (allRiichiGenbutsu) safety += 2800.0;
            else if (genbutsuCount > 0) safety += 900.0;
            if (MahjongTile.isHonor(tile) && vis >= 3) safety += 2100.0;
            else if (sujiStatus == 2) safety += 1100.0;
            else if (sujiStatus == 1) safety += 320.0;
            else if (!MahjongTile.isHonor(tile) && MahjongTile.rankOf(tile) >= 4 && MahjongTile.rankOf(tile) <= 6 && !allRiichiGenbutsu) {
                safety -= 900.0;
            }
            return safety;
        }

        if (diff == AIDifficulty.HARD) {
            boolean foldMode = shantenBefore >= 2 || (shantenBefore >= 1 && riichiOpponents >= 2);
            if (foldMode) {
                if (allRiichiGenbutsu) safety += 12200.0;
                else if (genbutsuCount > 0) safety += 2400.0;
                if (MahjongTile.isHonor(tile) && vis >= 3) safety += 10500.0;
                else if (MahjongTile.isHonor(tile) && vis == 2) safety += 3800.0;
                if (!MahjongTile.isHonor(tile)) {
                    int rank = MahjongTile.rankOf(tile);
                    if (sujiStatus == 2) safety += 4200.0;
                    else if (sujiStatus == 1) safety += 1100.0;
                    if (rank == 1 || rank == 9) safety += 1100.0;
                    else if (rank >= 4 && rank <= 6 && !allRiichiGenbutsu && sujiStatus == 0 && vis <= 1) {
                        safety -= 2400.0;
                    }
                }
                return safety;
            }
            if (allRiichiGenbutsu) safety += 2000.0;
            else if (genbutsuCount > 0) safety += 650.0;
            if (MahjongTile.isHonor(tile) && vis >= 3) safety += 1400.0;
            if (sujiStatus == 2) safety += 700.0;
            else if (sujiStatus == 1) safety += 200.0;
            return safety;
        }

        // NORMAL: mild safety preference among equal-shanten candidates (never full betaori).
        if (allRiichiGenbutsu) {
            safety += 1600.0;
        } else if (genbutsuCount > 0) {
            safety += 500.0;
        }
        if (MahjongTile.isHonor(tile)) {
            if (vis >= 3) safety += 1100.0;
            else if (vis == 2) safety += 350.0;
        } else {
            int rank = MahjongTile.rankOf(tile);
            if (rank == 1 || rank == 9) safety += 180.0;
            if (sujiStatus == 2) safety += 450.0;
            else if (sujiStatus == 1) safety += 120.0;
        }
        return safety;
    }

    /**
     * Evaluates suji safety against ALL currently Riichi opponents (strictly from public discards):
     * <ul>
     *   <li>{@code 2}: full suji safe against every Riichi opponent (1/2/3 via 4/5/6, 7/8/9 via 4/5/6,
     *       and middle tiles 4/5/6 only when BOTH {@code rank-3} and {@code rank+3} are discarded);</li>
     *   <li>{@code 1}: half-suji (for 4/5/6 when only one side is discarded against at least one Riichi opponent);</li>
     *   <li>{@code 0}: non-suji / dangerous, or honor tile, or no opponent in Riichi.</li>
     * </ul>
     */
    public static int evaluateSujiStatus(MahjongGame game, int seat, int tile) {
        if (game == null || tile < 0 || tile >= 27) {
            return 0;
        }
        int base = (tile / 9) * 9;
        int idx = tile % 9; // 0..8 representing 1..9 within same suit
        int worst = 2;
        int riichiCount = 0;
        for (int s = 0; s < 4; s++) {
            if (s == seat || !game.isRiichi(s)) {
                continue;
            }
            riichiCount++;
            int status;
            if (idx <= 2) {
                status = game.hasEverDiscarded(s, base + idx + 3) ? 2 : 0;
            } else if (idx >= 6) {
                status = game.hasEverDiscarded(s, base + idx - 3) ? 2 : 0;
            } else {
                boolean low = game.hasEverDiscarded(s, base + idx - 3);
                boolean high = game.hasEverDiscarded(s, base + idx + 3);
                status = (low && high) ? 2 : ((low || high) ? 1 : 0);
            }
            if (status < worst) {
                worst = status;
            }
            if (worst == 0) {
                return 0;
            }
        }
        return riichiCount > 0 ? worst : 0;
    }

    public static boolean isFullSujiSafe(MahjongGame game, int seat, int tile) {
        return evaluateSujiStatus(game, seat, tile) == 2;
    }

    private PlayerAction decideWaitPhase(MahjongGame game, int seat, AIDifficulty diff) {
        List<PlayerAction> legal = game.getLegalActionsForSeat(seat);
        if (legal.isEmpty()) {
            throw new IllegalStateException("No legal wait-phase actions for seat " + seat);
        }

        // 1. 荣和优先
        for (PlayerAction a : legal) {
            if (a.getType() == ActionType.HU) {
                return a;
            }
        }

        MahjongRule rule = game.getRule();
        PlayerHand hand = game.getHand(seat);
        int[] closed = hand.getClosedCountsCopy();
        int meldCount = hand.getMeldCount();
        int shantenBefore = ShantenHelper.calculateShanten(
            closed, meldCount, rule.allowsSevenPairs(), rule.allowsQuadSevenPairs(), rule.allowsThirteenOrphans());

        // 若场上已有他家立直，高难度下谨慎副露破门清
        boolean oppRiichi = hasDangerousOpponentRiichi(game, seat);
        if (oppRiichi && (diff == AIDifficulty.HARD || diff == AIDifficulty.GODLIKE) && shantenBefore >= 1) {
            return PlayerAction.pass(seat);
        }
        boolean isRiichiMode = MahjongMode.isRiichi(rule.getRuleId());
        if (diff == AIDifficulty.GODLIKE && isRiichiMode && meldCount == 0 && shantenBefore >= 2
                && game.getRemainingLiveWallTiles() > 36) {
            // GODLIKE keeps concealed Riichi potential early unless calling yakuhai/flush/tenpai.
            boolean onlyCheapChi = true;
            for (PlayerAction a : legal) {
                if (a.getType() == ActionType.PENG || a.getType() == ActionType.GANG) {
                    int t = a.getTile();
                    if (t >= 31 || t == game.getSeatWind(seat) || t == game.getPrevalentWind()) {
                        onlyCheapChi = false;
                        break;
                    }
                }
            }
            if (onlyCheapChi) {
                return PlayerAction.pass(seat);
            }
        }

        PlayerAction bestCall = null;
        int bestShantenAfter = shantenBefore;

        for (PlayerAction a : legal) {
            ActionType type = a.getType();
            if (type == ActionType.PASS) {
                continue;
            }
            if (!isCallYakuSafe(game, seat, hand, a)) {
                continue;
            }
            int[] probe = hand.getClosedCountsCopy();
            int called = a.getTile();
            if (type == ActionType.GANG) {
                if (probe[called] < 3) {
                    continue;
                }
                probe[called] -= 3;
            } else if (type == ActionType.PENG) {
                if (probe[called] < 2) {
                    continue;
                }
                probe[called] -= 2;
            } else if (type == ActionType.CHI) {
                boolean removedOnce = false;
                for (int t : a.getTiles()) {
                    if (!removedOnce && t == called) {
                        removedOnce = true;
                        continue;
                    }
                    probe[t]--;
                }
            } else {
                continue;
            }

            int shantenAfter = ShantenHelper.calculateShanten(
                probe, meldCount + 1, rule.allowsSevenPairs(), rule.allowsQuadSevenPairs(), rule.allowsThirteenOrphans());
            MahjongSkill skill = game.skills() == null ? null : game.skills().skill(seat);
            boolean favored = (skill == MahjongSkill.ECHO_STEP && type != ActionType.GANG)
                || (skill == MahjongSkill.SPIRIT_TALLY && a.getTile() >= 27)
                || (skill == MahjongSkill.RINSHAN_BLOOM && type == ActionType.GANG && !hasDangerousOpponentRiichi(game, seat));
            if (shantenAfter < bestShantenAfter || (favored && shantenAfter == bestShantenAfter && bestCall == null)) {
                bestShantenAfter = shantenAfter;
                bestCall = a;
            }
        }

        return bestCall != null ? bestCall : PlayerAction.pass(seat);
    }

    /**
     * 鸣牌役种约束校验：防止在立直/国标/香港规则下盲目吃碰进入无役死胡同。
     */
    private boolean isCallYakuSafe(MahjongGame game, int seat, PlayerHand hand, PlayerAction call) {
        MahjongRule rule = game.getRule();
        String id = rule.getRuleId();
        if ("sichuan".equals(id)) {
            return true;
        }
        int calledTile = call.getTile();
        if (call.getType() == ActionType.PENG || call.getType() == ActionType.GANG) {
            // 役牌碰杠永远有役（中发白/场风/自风）
            if (calledTile >= 31 || calledTile == game.getSeatWind(seat) || calledTile == game.getPrevalentWind()) {
                return true;
            }
        }
        if (MahjongMode.isRiichi(id)) {
            // 立直麻将若打破门清，必须符合断幺九或明显混一色/清一色/对对胡路线
            if (isHandTanyaoCompatibleAfterCall(hand, call)) {
                return true;
            }
            return isSingleSuitPath(hand, call);
        }
        if ("guobiao".equals(id) && game.getRuleSettings() != null && !game.getRuleSettings().isMcrEightFanMinimum()) {
            return true;
        }
        if ("hk".equals(id) || "guobiao".equals(id)) {
            // 对对胡路线禁止吃牌破型，鼓励碰出凑对对胡
            int pairs = countPairsInHand(hand);
            if (call.getType() == ActionType.PENG && pairs >= 3 && !hasAnyChiMeld(hand)) {
                return true;
            }
            // 混一色 / 清一色路线（单花色+字牌足够集中且副露未混色）
            if (isFlushCallSafe(hand, call)) {
                return true;
            }
            // 已有役牌副露时允许进一步碰/吃加速听牌（但港麻需确保仍保留成番路径）
            return hasYakuhaiMeld(game, seat, hand) && call.getType() == ActionType.PENG;
        }
        return true;
    }

    private static boolean isHandTanyaoCompatibleAfterCall(PlayerHand hand, PlayerAction call) {
        for (int t : call.getTiles()) {
            if (MahjongTile.isTerminalOrHonor(t)) {
                return false;
            }
        }
        if (call.getTile() >= 0 && MahjongTile.isTerminalOrHonor(call.getTile())) {
            return false;
        }
        for (Meld m : hand.getMelds()) {
            for (int t : m.getTiles()) {
                if (MahjongTile.isTerminalOrHonor(t)) {
                    return false;
                }
            }
        }
        int terminals = 0;
        for (int i = 0; i < MahjongTile.BASIC_TILE_KIND_COUNT; i++) {
            if (MahjongTile.isTerminalOrHonor(i)) {
                terminals += hand.getClosedCount(i);
            }
        }
        return terminals <= 1;
    }

    private static boolean isSingleSuitPath(PlayerHand hand, PlayerAction call) {
        int called = call.getTile();
        if (called >= 27) {
            return true;
        }
        int targetSuit = called / 9;
        for (Meld m : hand.getMelds()) {
            for (int t : m.getTiles()) {
                if (t < 27 && (t / 9) != targetSuit) {
                    return false;
                }
            }
        }
        int suitTiles = 0;
        int total = 0;
        for (int i = 0; i < 27; i++) {
            int c = hand.getClosedCount(i);
            total += c;
            if (i / 9 == targetSuit) {
                suitTiles += c;
            }
        }
        return total == 0 || suitTiles >= Math.max(5, total * 2 / 3);
    }

    private static boolean hasAnyChiMeld(PlayerHand hand) {
        for (Meld m : hand.getMelds()) {
            if (m.getType() == MeldType.CHI) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasYakuhaiMeld(MahjongGame game, int seat, PlayerHand hand) {
        for (Meld m : hand.getMelds()) {
            if (m.getType() == MeldType.CHI) {
                continue;
            }
            int t = m.getFirstTile();
            if (t >= 31 || t == game.getSeatWind(seat) || t == game.getPrevalentWind()) {
                return true;
            }
        }
        return false;
    }

    private static boolean isFlushCallSafe(PlayerHand hand, PlayerAction call) {
        int called = call.getTile();
        int meldSuit = -1;
        for (Meld m : hand.getMelds()) {
            for (int t : m.getTiles()) {
                if (t < 27) {
                    int s = t / 9;
                    if (meldSuit >= 0 && meldSuit != s) {
                        return false;
                    }
                    meldSuit = s;
                }
            }
        }
        int targetSuit = -1;
        if (called >= 0 && called < 27) {
            targetSuit = called / 9;
        } else if (meldSuit >= 0) {
            targetSuit = meldSuit;
        } else {
            int[] sc = new int[3];
            for (int i = 0; i < 27; i++) {
                sc[i / 9] += hand.getClosedCount(i);
            }
            targetSuit = 0;
            for (int s = 1; s < 3; s++) {
                if (sc[s] > sc[targetSuit]) {
                    targetSuit = s;
                }
            }
        }
        if (meldSuit >= 0 && targetSuit != meldSuit) {
            return false;
        }
        int suitAndHonor = 0;
        for (int i = 0; i < 27; i++) {
            if (i / 9 == targetSuit) {
                suitAndHonor += hand.getClosedCount(i);
            }
        }
        for (int i = 27; i < 34; i++) {
            suitAndHonor += hand.getClosedCount(i);
        }
        for (Meld m : hand.getMelds()) {
            suitAndHonor += 3;
        }
        return suitAndHonor >= 8;
    }

    private static int countPairsInHand(PlayerHand hand) {
        int pairs = 0;
        for (int i = 0; i < MahjongTile.BASIC_TILE_KIND_COUNT; i++) {
            if (hand.getClosedCount(i) >= 2) {
                pairs++;
            }
        }
        return pairs;
    }

    private boolean hasDangerousOpponentRiichi(MahjongGame game, int seat) {
        for (int s = 0; s < 4; s++) {
            if (s != seat && game.isRiichi(s)) {
                return true;
            }
        }
        return false;
    }

    private List<Integer> computeDoraTargets(MahjongGame game) {
        List<Integer> indicators = game.getRevealedDoraIndicators();
        if (indicators.isEmpty()) {
            return Collections.emptyList();
        }
        List<Integer> doras = new ArrayList<Integer>(indicators.size());
        for (int ind : indicators) {
            if (ind < 27) {
                int base = (ind / 9) * 9;
                doras.add(base + ((ind - base + 1) % 9));
            } else if (ind <= 30) {
                doras.add(27 + ((ind - 27 + 1) % 4));
            } else {
                doras.add(31 + ((ind - 31 + 1) % 3));
            }
        }
        return doras;
    }
}
