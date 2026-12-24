package io.github.hiroaaaa.ballsports.mahjong.core.skill;

import io.github.hiroaaaa.ballsports.mahjong.core.engine.*;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.rules.*;
import io.github.hiroaaaa.ballsports.mahjong.core.model.*;
import io.github.hiroaaaa.ballsports.mahjong.core.algo.ShantenHelper;
import java.lang.reflect.Field;
import java.util.*;
import org.junit.jupiter.api.Test;
import static io.github.hiroaaaa.ballsports.mahjong.core.skill.MahjongSkill.*;
import static org.junit.jupiter.api.Assertions.*;

class MahjongSkillModeTest {
    private MahjongGame deal(MahjongSkill skill) {
        MahjongGame g = new MahjongGame(new RiichiRule(true));
        for (int s = 0; s < 4; s++) g.skills().select(s, s == 0 ? skill : CLEAR_MIRROR);
        g.startRound(999L);
        assertTrue(g.applyAction(PlayerAction.draw(0)).isAccepted());
        return g;
    }

    @SuppressWarnings("unchecked")
    private List<Integer> wall(MahjongGame g, String name) throws Exception {
        Field field = MahjongGame.class.getDeclaredField(name);
        field.setAccessible(true);
        return (List<Integer>) field.get(g);
    }

    private void conserved(MahjongGame g) throws Exception {
        int[] counts = new int[34];
        for (String name : Arrays.asList("liveWall", "deadWall")) for (int t : wall(g, name)) counts[t]++;
        for (int s = 0; s < 4; s++) {
            for (int t : g.skills().handTiles(s)) counts[t]++;
            for (int t : g.getRiver(s)) counts[t]++;
            for (Meld m : g.getHand(s).getMelds()) for (int t : m.getTiles()) counts[t]++;
        }
        assertEquals(136, Arrays.stream(counts).sum());
        for (int n : counts) assertEquals(4, n);
        assertEquals(4 * g.getRule().getInitialScore(), Arrays.stream(g.getScoresCopy()).sum() + g.getPot());
    }

    @Test
    void mixedHandsConserveEveryKindAndPotAtEveryStep() throws Exception {
        Random random = new Random(2121);
        List<MahjongSkill> pool = new ArrayList<MahjongSkill>(Arrays.asList(values()));
        pool.remove(RANDOM);
        Set<MahjongSkill> used = EnumSet.noneOf(MahjongSkill.class);
        int kans = 0;
        for (int round = 0; round < 48; round++) {
            MahjongGame g = new MahjongGame(new RiichiRule(true));
            if (round % 7 == 0) Collections.shuffle(pool, random);
            for (int s = 0; s < 4; s++) g.skills().select(s, pool.get((round * 4 + s) % pool.size()));
            g.startRound(random.nextLong());
            conserved(g);
            for (int step = 0; !g.isRoundOver(); step++) {
                assertTrue(step < 600);
                MahjongSkillState state = g.skills();
                state.environment(MahjongSkillState.Weather.values()[step % 3], step % 2 == 0, step / 2);
                int s = g.getCurrentSeat();
                if (g.getPhase() == GamePhase.WAIT_ACTION) {
                    s = 0;
                    while (s < 4 && !g.isWaitingForAction(s)) s++;
                    assertTrue(s < 4);
                }
                if (state.available(s)) {
                    int charges = state.charges(s);
                    for (int slot = 0; slot < 14; slot++) {
                        int other = (s + 3) % 4;
                        if (g.tryActivateSkill(s, slot, other, 0)) {
                            used.add(state.skill(s));
                            assertEquals(charges - 1, state.charges(s));
                            assertFalse(g.tryActivateSkill(s, slot, other, 0));
                            assertFalse(g.getLegalActionsForSeat(s).isEmpty());
                            assertNotEquals(0, state.feedback(s));
                            conserved(g);
                            assertFalse(state.available(s));
                            if (state.mustDiscard(s)) {
                                assertFalse(g.applyAction(PlayerAction.hu(s)).isAccepted());
                                for (PlayerAction a : g.getLegalActionsForSeat(s)) assertEquals(ActionType.DISCARD, a.getType());
                            }
                            break;
                        }
                    }
                }
                List<PlayerAction> choices = g.getLegalActionsForSeat(s);
                PlayerAction act = choices.get(0);
                if (act.getType() == ActionType.DISCARD) act = choices.get(random.nextInt(choices.size()));
                MahjongGame.ActionResult result = g.applyAction(act);
                assertTrue(result.isAccepted(), result.getError());
                conserved(g);
            }
            kans += g.getTotalKongCount();
        }
        assertTrue(kans > 0);
        assertEquals(EnumSet.of(ANVIL_REFORGE, SEAL_RECLAIM, RANK_ASCEND, RIVER_EXCHANGE, ORBIT_SHIFT,
            SPIRIT_SAFEGUARD, CELESTIAL_GLIMPSE), used);
    }

    @Test
    void activeValidationAndCharges() throws Exception {
        for (MahjongSkill k : Arrays.asList(ANVIL_REFORGE, SEAL_RECLAIM, RANK_ASCEND, RIVER_EXCHANGE, ORBIT_SHIFT,
            SPIRIT_SAFEGUARD, CELESTIAL_GLIMPSE)) {
            MahjongGame g = deal(k);
            int charges = g.skills().charges(0);
            assertFalse(g.tryActivateSkill(1, 0, 2, 0));
            g.setRiichiForTest(0, true);
            assertFalse(g.tryActivateSkill(0, 0, 2, 0));
            assertEquals(charges, g.skills().charges(0));
        }
        MahjongGame g = deal(ANVIL_REFORGE);
        List<Integer> live = wall(g, "liveWall");
        List<Integer> near = new ArrayList<Integer>(live.subList(live.size()/2, live.size()));
        assertFalse(g.tryActivateSkill(0, 14, -1, -1));
        assertTrue(g.tryActivateSkill(0, 0, -1, -1));
        assertEquals(near, live.subList(live.size()/2, live.size()));
        assertFalse(g.tryActivateSkill(0, 0, -1, -1));
        conserved(g);
        g = deal(RANK_ASCEND);
        live = wall(g, "liveWall");
        int slot = 0;
        while (g.skills().handTiles(0).get(slot) >= 27 || g.skills().handTiles(0).get(slot) % 9 >= 6
            || !live.contains(g.skills().handTiles(0).get(slot) + 3)) slot++;
        int tile = g.skills().handTiles(0).get(slot);
        int before = g.getHand(0).getTotalHeldCount(tile + 3);
        List<Integer> original = new ArrayList<Integer>(live);
        live.removeAll(Collections.singleton(tile + 3));
        assertFalse(g.tryActivateSkill(0, slot, -1, -1));
        assertEquals(4, g.skills().charges(0));
        live.clear();
        live.addAll(original);
        assertTrue(g.tryActivateSkill(0, slot, -1, -1));
        assertEquals(before + 1, g.getHand(0).getTotalHeldCount(tile + 3));
        conserved(g);
        g = deal(RIVER_EXCHANGE);
        assertFalse(g.tryActivateSkill(0, 0, 1, 0));
        assertFalse(g.tryActivateSkill(0, 0, 0, 0));
        assertEquals(3, g.skills().charges(0));
    }

    @Test
    void reclaimRefusesKanAndInsufficientFunds() {
        MahjongGame g = deal(SEAL_RECLAIM);
        PlayerHand h = g.getHand(0);
        h.addMeld(new Meld(MeldType.AN_GANG, Arrays.asList(1,1,1,1), 0));
        assertFalse(g.tryActivateSkill(0, 0, -1, -1));
        h.addMeld(new Meld(MeldType.PENG, Arrays.asList(2,2,2), 1));
        g.addScore(0, 499 - g.getScore(0));
        assertFalse(g.tryActivateSkill(0, 1, -1, -1));
        assertEquals(2, g.skills().charges(0));
        g.addScore(0, 1);
        assertTrue(g.tryActivateSkill(0, 1, -1, -1));
        assertTrue(h.isMenzen());
        assertEquals(500, g.getPot());
        assertEquals(0, g.getScore(0));
        g.startRound(123L);
        assertEquals(2, g.skills().charges(0));
    }

    @Test
    void orbitOnlyTouchesFutureIndicatorsAndExpires() throws Exception {
        MahjongGame g = deal(ORBIT_SHIFT);
        assertTrue(g.tryActivateSkill(0, -1, -1, -1));
        assertTrue(g.skills().pending(0));
        List<Integer> dead = wall(g, "deadWall");
        List<Integer> old = new ArrayList<Integer>(dead);
        g.skills().onBeforeRevealDora(1);
        for (int i = 0; i < 14; i++) if (i < 5 || i % 2 == 0 || i == 13) assertEquals(old.get(i), dead.get(i));
        assertFalse(g.skills().pending(0));
        conserved(g);
        g.startRound(17L);
        assertEquals(4, g.skills().charges(0));
        g.applyAction(PlayerAction.draw(0));
        assertTrue(g.tryActivateSkill(0, -1, -1, -1));
        g.startRound(18L);
        assertFalse(g.skills().pending(0));
        assertEquals(4, g.skills().charges(0));
    }

    @Test
    void fieldWeightsAndImmunity() throws Exception {
        int[] c = new int[34];
        c[2] = 1;
        MahjongSkillState w = deal(WEATHERCALLER).skills();
        assertTrue(w.weight(0, 1, c, true, false, false) > 10);
        w.environment(MahjongSkillState.Weather.RAIN, false, 0);
        assertTrue(w.weight(0, 27, c, false, false, false) > 10);
        w.environment(MahjongSkillState.Weather.THUNDER, false, 0);
        assertTrue(w.weight(1, 4, c, false, false, false) > 10);
        MahjongGame g = deal(LUNAR_NOCTURNE);
        w = g.skills();
        assertEquals(0, w.lunar(0));
        List<Integer> live = wall(g, "liveWall");
        live.subList(24, live.size()).clear();
        assertEquals(1, w.lunar(0));
        w.environment(MahjongSkillState.Weather.CLEAR, true, 0);
        assertEquals(3, w.lunar(0));
        assertEquals(0, w.lunar(1));
        assertTrue(w.weight(0, 2, c, true, true, false) > 10);
        assertEquals(35, w.weight(1, 2, c, true, true, false));
        w = deal(TWIN_PATROL).skills();
        assertTrue(w.parity(0));
        w.environment(MahjongSkillState.Weather.CLEAR, true, 1);
        assertFalse(w.parity(0));
        assertTrue(w.parity(10));
        assertFalse(w.parity(30));
        g = deal(EMBER_COMEBACK);
        assertEquals(0, g.skills().deficit(0));
        g.addScore(0, -6000);
        assertEquals(6000, g.skills().deficit(0));
        g.addScore(0, 7000);
        assertEquals(0, g.skills().deficit(0));
        w = deal(RINSHAN_BLOOM).skills();
        assertTrue(w.weight(0, 2, c, true, true, true) > w.weight(0, 2, c, true, false, true));
    }

    @Test
    void stacksAndExtinguishing() {
        for (MahjongSkill k : Arrays.asList(ECHO_STEP, SPIRIT_TALLY)) {
            MahjongGame g = deal(k);
            g.getHand(0).addMeld(new Meld(MeldType.PENG, Arrays.asList(31,31,31), 1));
            for (int j = 0; j < 5; j++) g.skills().onAfterMeld(0, 0);
            assertEquals(4, g.skills().stacks(0));
            g.skills().onBeforeDraw(0);
            assertEquals(k == ECHO_STEP ? 3 : 4, g.skills().stacks(0));
            g.startRound(56L);
            assertEquals(0, g.skills().stacks(0));
        }
        MahjongGame g = deal(CRIMSON_HOARD);
        g.skills().onAfterDiscard(0, RiichiRule.indicatorToDora(g.getRevealedDoraIndicators().get(0)));
        for (int i = 2; i >= 0; i--) {
            g.startRound(100L + i);
            assertEquals(0, g.skills().cooldown(0));
        }
    }

    @Test
    void riverExchangeRequiresExistingSlotAndUpdatesHistory() throws Exception {
        MahjongGame g = new MahjongGame(new RiichiRule(true));
        g.skills().select(1, RIVER_EXCHANGE);
        g.startRound(101L);
        g.applyAction(PlayerAction.draw(0));
        int discarded = g.getHand(0).getDrawnTile();
        g.applyAction(PlayerAction.discard(0, discarded));
        while (g.getPhase() == GamePhase.WAIT_ACTION) {
            for (int s = 0; s < 4; s++) if (g.isWaitingForAction(s)) g.applyAction(PlayerAction.pass(s));
        }
        g.applyAction(PlayerAction.draw(1));
        int offered = g.skills().handTiles(1).get(0);
        assertFalse(g.tryActivateSkill(1, 0, 0, 1));
        assertTrue(g.tryActivateSkill(1, 0, 0, 0));
        assertEquals(offered, g.getRiver(0).get(0).intValue());
        assertTrue(g.hasEverDiscarded(0, discarded));
        assertTrue(g.hasEverDiscarded(0, offered));
        assertTrue(g.skills().mustDiscard(1));
        assertTrue(g.applyAction(PlayerAction.discard(1, discarded)).isAccepted());
        assertFalse(g.skills().mustDiscard(1));
        conserved(g);
    }

    @Test
    void seededHoardDrawsAndRedDiscard() {
        boolean found = false;
        for (int i = 0; i < 50 && !found; i++) {
            MahjongGame g = deal(CRIMSON_HOARD);
            g.startRound(i);
            g.applyAction(PlayerAction.draw(0));
            for (int t = 4; t < 27; t += 9) if (g.skills().spendsRed(0, t) && !g.skills().dora(t)) {
                assertTrue(g.applyAction(PlayerAction.discard(0, t)).isAccepted());
                assertTrue(g.skills().cooldown(0) > 0);
                assertEquals(0, g.skills().redMask(0) & (1 << (t / 9)));
                found = true;
                break;
            }
        }
        assertTrue(found);
        assertEquals(deal(CRIMSON_HOARD).skills().handTiles(0), deal(CRIMSON_HOARD).skills().handTiles(0));
    }

    @Test
    void standardModesHaveNoSkillState() {
        for (MahjongRule rule : Arrays.asList(new SichuanRule(), new RiichiRule(), new HongKongRule(), new McrRule())) {
            MahjongGame game = new MahjongGame(rule);
            game.startRound(12L);
            assertNull(game.skills());
            assertFalse(game.tryActivateSkill(0, 0, 1, 0));
        }
    }

    @Test
    void strongestBoostsAndBoundaries() throws Exception {
        int[] c = new int[34];
        c[1] = 2;
        MahjongSkillState state = deal(WEATHERCALLER).skills();
        assertEquals(90, state.weight(0, 2, c, true, false, false));
        state.environment(MahjongSkillState.Weather.RAIN, false, 0);
        assertEquals(85, state.weight(0, 1, c, true, false, false));
        state.environment(MahjongSkillState.Weather.THUNDER, false, 0);
        assertEquals(52, state.weight(0, 27, c, true, false, false));
        MahjongGame g = deal(EMBER_COMEBACK);
        g.addScore(1, 1);
        assertEquals(28, g.skills().weight(0, 1, c, true, false, false));
        g.addScore(1, 20000);
        assertEquals(570, g.skills().weight(0, 1, c, true, true, false));
        state = deal(TWIN_PATROL).skills();
        assertEquals(100, state.weight(0, 2, c, true, false, false));
        assertEquals(10, state.weight(0, 1, c, true, false, false));
        state = deal(RINSHAN_BLOOM).skills();
        assertEquals(60, state.weight(0, 1, c, false, false, false));
        assertEquals(300, state.weight(0, 1, c, true, false, true));
        assertEquals(5000, state.weight(0, 1, c, true, true, true));
        g = deal(LUNAR_NOCTURNE);
        List<Integer> live = wall(g, "liveWall");
        live.subList(45, live.size()).clear();
        assertEquals(0, g.skills().lunar(0));
        live.remove(0);
        g.skills().environment(MahjongSkillState.Weather.CLEAR, true, 0);
        assertEquals(85, g.skills().weight(0, 1, c, true, false, false));
        assertEquals(430, g.skills().weight(0, 1, c, true, true, false));
        assertEquals(35, g.skills().weight(1, 1, c, true, false, false));
        g = deal(CLEAR_MIRROR);
        assertTrue(g.canDiscardTile(0, g.skills().recommendation(0)));
    }

    @Test
    void meldStacksAffectDrawsAndCueOnlyTheirOwner() {
        int[] c = new int[34];
        c[32] = 1;
        for (MahjongSkill k : Arrays.asList(ECHO_STEP, SPIRIT_TALLY)) {
            MahjongGame g = deal(k);
            MahjongSkillState state = g.skills();
            assertEquals(k == ECHO_STEP ? 10 : 65, state.weight(0, 32, c, true, false, false));
            g.getHand(0).addMeld(new Meld(MeldType.AN_GANG, Arrays.asList(31,31,31,31), 0));
            state.onAfterMeld(0, 0);
            assertEquals(k == ECHO_STEP ? 80 : 120, state.weight(0, 32, c, true, false, false));
            assertEquals(MahjongSkillState.STACK_GAIN, state.feedback(0) & 255);
            assertEquals(0, state.feedback(1));
        }
    }

    @Test
    void reforgeChoosesLowestShantenAndPublishesActualIncomingTile() throws Exception {
        MahjongGame g = deal(ANVIL_REFORGE);
        List<Integer> live = wall(g, "liveWall");
        int[] counts = g.getHand(0).getClosedWithDrawnCopy();
        counts[g.getHand(0).getDrawnTile()]--;
        int best = Integer.MAX_VALUE;
        for (int tile : live.subList(0, live.size() / 2)) {
            counts[tile]++;
            best = Math.min(best, ShantenHelper.calculateShanten(counts, 0, true, true));
            counts[tile]--;
        }
        assertTrue(g.tryActivateSkill(0, 13, -1, -1));
        assertEquals(best, g.getStandardShanten(0));
        assertEquals(g.getHand(0).getDrawnTile(), g.skills().effectTile(0));
        assertEquals(2, g.skills().charges(0));
        conserved(g);
        g.startRound(55L);
        assertEquals(3, g.skills().charges(0));
        assertEquals(-1, g.skills().effectTile(0));
    }

    @Test
    void orbitUsesActualDoraAndOnlyBoostsPendingDraws() throws Exception {
        MahjongGame g = deal(ORBIT_SHIFT);
        List<Integer> dead = wall(g, "deadWall");
        int[] c = g.getHand(0).getClosedWithDrawnCopy();
        int max = 0;
        for (int i = 5; i <= 11; i += 2) max = Math.max(max, c[RiichiRule.indicatorToDora(dead.get(i))]);
        assertTrue(g.tryActivateSkill(0, -1, -1, -1));
        assertEquals(55, g.skills().weight(0, 1, c, true, false, false));
        g.skills().onBeforeRevealDora(1);
        assertEquals(max, c[RiichiRule.indicatorToDora(dead.get(11))]);
        assertEquals(10, g.skills().weight(0, 1, c, true, false, false));
        assertEquals(MahjongSkillState.ORBIT_REVEAL, g.skills().feedback(0) & 255);
        conserved(g);
    }
}
