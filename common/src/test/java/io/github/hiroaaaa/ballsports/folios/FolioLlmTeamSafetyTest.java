package io.github.hiroaaaa.ballsports.folios;

import io.github.hiroaaaa.ballsports.folios.ai.AiDifficulty;
import io.github.hiroaaaa.ballsports.folios.ai.DecisionRequest;
import io.github.hiroaaaa.ballsports.folios.ai.FolioAiActionFilter;
import io.github.hiroaaaa.ballsports.folios.api.ai.LlmPromptBuilder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Test;
import static io.github.hiroaaaa.ballsports.folios.MatchConfig.Trait.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Verifies the 3-layer 2v2 team-safety defense for Spirit Folios AI &amp; external LLM decisions:
 * (1) pure Java 8 action classifier/filter, (2) pre-filtered team-labeled prompts, and
 * (3) secondary response validation with safe fallback to {@link BasicAi}.
 */
class FolioLlmTeamSafetyTest {

    private static FolioMatch baseMatch(MatchConfig.Trait t0, MatchConfig.Trait t1,
                                        MatchConfig.Trait t2, MatchConfig.Trait t3) {
        return new FolioMatch(777L, MatchConfig.standard(t0, t1, t2, t3));
    }

    private static void setSeatHand(FolioMatch m, int seat, Card... cards) {
        m.b.seats[seat].hand.clear();
        m.b.seats[seat].hand.addAll(Arrays.asList(cards));
    }

    private static int findOtherAlly(PlayerPrivateView v) {
        for (int i = 0; i < 4; i++) {
            if (i != v.seat && v.alive(i) && v.ally(i)) return i;
        }
        throw new IllegalStateException("No ally");
    }

    private static int findAdjacentEnemy(PlayerPrivateView v) {
        for (int i = 0; i < 4; i++) {
            if (i != v.seat && v.alive(i) && !v.ally(i) && v.at(i).distance == 1) return i;
        }
        throw new IllegalStateException("No adjacent enemy");
    }

    @Test
    void promptAndCandidatesFilterHostilePlaysOnTeammateAndKeepFriendlyAndEnemyActions() {
        // 2v2 PAIRS: seats {0, 3} (Red) vs seats {1, 2} (Blue) — every seat has distance 1 to both its ally and 1 enemy.
        FolioMatch m = baseMatch(WARDEN, SKELETON, WITCH, VILLAGER);
        int me = m.actor();
        PlayerPrivateView init = m.view(me);
        int ally = findOtherAlly(init);
        int enemy = findAdjacentEnemy(init);
        assertEquals(1, init.at(ally).distance);
        assertEquals(1, init.at(enemy).distance);

        Card atk = new Card(500, Card.ATTACK, Card.Ore.EMERALD);
        Card harm = new Card(501, Card.HARM, Card.Ore.EMERALD);
        Card hunger = new Card(502, Card.HUNGER, Card.Ore.REDSTONE);
        Card web = new Card(503, Card.WEB, Card.Ore.LAPIS);
        Card heal = new Card(504, Card.HEALING, Card.Ore.AMETHYST);
        Card rod = new Card(505, Card.ROD, Card.Ore.REDSTONE);
        Card milk = new Card(506, Card.MILK, Card.Ore.LAPIS);
        setSeatHand(m, me, atk, harm, hunger, web, heal, rod, milk);

        // Give ally a negative WEB status and a positive PLATE gear; give enemy both too.
        Card allyWeb = new Card(601, Card.WEB, Card.Ore.REDSTONE);
        Card allyPlate = new Card(602, Card.PLATE, Card.Ore.LAPIS);
        Card enemyWeb = new Card(603, Card.WEB, Card.Ore.REDSTONE);
        Card enemyPlate = new Card(604, Card.PLATE, Card.Ore.LAPIS);
        m.b.seats[ally].status.add(allyWeb);
        m.b.seats[ally].gear.put(Card.Slot.ARMOR, allyPlate);
        m.b.seats[enemy].status.add(enemyWeb);
        m.b.seats[enemy].gear.put(Card.Slot.ARMOR, enemyPlate);

        PlayerPrivateView v = m.view(me);
        List<Action> rawLegal = v.legal();
        List<Action> filtered = LlmPromptBuilder.candidateActions(v);

        // Human LegalActions must remain untouched (still contains friendly-fire / enemy-buff options).
        Action atkAlly = new Action(Action.Kind.PLAY, me, atk.instance, ally);
        Action harmAlly = new Action(Action.Kind.PLAY, me, harm.instance, ally);
        Action hungerAlly = new Action(Action.Kind.PLAY, me, hunger.instance, ally);
        Action healEnemy = new Action(Action.Kind.PLAY, me, heal.instance, enemy);
        Action craftEnemy = new Action(Action.Kind.CRAFT, me, atk.instance, enemy, harm.instance, 0);
        Action rodAllyHand = new Action(Action.Kind.PLAY, me, rod.instance, ally, -1, 0);
        Action rodAllyGear = new Action(Action.Kind.PLAY, me, rod.instance, ally, allyPlate.instance, 0);
        Action rodEnemyDebuff = new Action(Action.Kind.PLAY, me, rod.instance, enemy, enemyWeb.instance, 0);
        Action milkEnemyDebuff = new Action(Action.Kind.PLAY, me, milk.instance, enemy, enemyWeb.instance, 0);

        assertTrue(rawLegal.contains(atkAlly));
        assertTrue(rawLegal.contains(harmAlly));
        assertTrue(rawLegal.contains(hungerAlly));
        assertTrue(rawLegal.contains(healEnemy));
        assertTrue(rawLegal.contains(craftEnemy));
        assertTrue(rawLegal.contains(rodAllyHand));
        assertTrue(rawLegal.contains(rodAllyGear));
        assertTrue(rawLegal.contains(rodEnemyDebuff));
        assertTrue(rawLegal.contains(milkEnemyDebuff));

        // AI filtered candidates must exclude every single friendly-fire / enemy-buff move.
        assertFalse(filtered.contains(atkAlly), "Must filter ATTACK on ally");
        assertFalse(filtered.contains(harmAlly), "Must filter HARM on ally");
        assertFalse(filtered.contains(hungerAlly), "Must filter HUNGER on ally");
        assertFalse(filtered.contains(healEnemy), "Must filter HEALING on enemy");
        assertFalse(filtered.contains(craftEnemy), "Must filter CRAFT on enemy");
        assertFalse(filtered.contains(rodAllyHand), "Must filter ROD stripping ally hand");
        assertFalse(filtered.contains(rodAllyGear), "Must filter ROD stripping ally gear");
        assertFalse(filtered.contains(rodEnemyDebuff), "Must filter ROD cleansing enemy debuff");
        assertFalse(filtered.contains(milkEnemyDebuff), "Must filter MILK cleansing enemy debuff");

        // Positive friendly plays and hostile enemy plays must be preserved.
        Action atkEnemy = new Action(Action.Kind.PLAY, me, atk.instance, enemy);
        Action healAlly = new Action(Action.Kind.PLAY, me, heal.instance, ally);
        Action craftAlly = new Action(Action.Kind.CRAFT, me, atk.instance, ally, harm.instance, 0);
        Action rodAllyDebuff = new Action(Action.Kind.PLAY, me, rod.instance, ally, allyWeb.instance, 0);
        Action milkAllyDebuff = new Action(Action.Kind.PLAY, me, milk.instance, ally, allyWeb.instance, 0);
        Action rodEnemyGear = new Action(Action.Kind.PLAY, me, rod.instance, enemy, enemyPlate.instance, 0);

        assertTrue(filtered.contains(atkEnemy), "Must keep ATTACK on enemy");
        assertTrue(filtered.contains(healAlly), "Must keep HEALING on ally");
        assertTrue(filtered.contains(craftAlly), "Must keep CRAFT on ally");
        assertTrue(filtered.contains(rodAllyDebuff), "Must keep ROD cleansing ally WEB");
        assertTrue(filtered.contains(milkAllyDebuff), "Must keep MILK cleansing ally WEB");
        assertTrue(filtered.contains(rodEnemyGear), "Must keep ROD disarming enemy PLATE");

        // Prompt must clearly label [自己/SELF], [队友/ALLY], [对手/ENEMY] and exclude forbidden actions.
        String prompt = LlmPromptBuilder.build(v, AiDifficulty.HARD);
        assertTrue(prompt.contains("[自己/SELF]"));
        assertTrue(prompt.contains("[队友/ALLY]"));
        assertTrue(prompt.contains("[对手/ENEMY]"));
        assertTrue(prompt.contains("2v2 Team Rule"));
        assertFalse(prompt.contains(atkAlly.toString()));
        assertFalse(prompt.contains(harmAlly.toString()));
        assertFalse(prompt.contains(healEnemy.toString()));
        assertFalse(prompt.contains(craftEnemy.toString()));
        assertTrue(prompt.contains(atkEnemy.toString()));
        assertTrue(prompt.contains(healAlly.toString()));
        assertTrue(prompt.contains(craftAlly.toString()));
        assertTrue(prompt.contains(rodAllyDebuff.toString()));
    }

    @Test
    void creatureSkillsBlockFriendlyFireAndEnemyBuffsAcrossAllTraits() {
        // 1. Creeper BLAST & DETONATE
        FolioMatch creeper = baseMatch(CREEPER, SKELETON, WITCH, VILLAGER);
        creeper.b.seats[0].charge = 2;
        PlayerPrivateView vc = creeper.view(0);
        assertEquals(FolioAiActionFilter.RejectionReason.HOSTILE_ON_ALLY,
                FolioAiActionFilter.classify(vc, new Action(Action.Kind.BLAST, 0, -1, 3)));
        assertEquals(FolioAiActionFilter.RejectionReason.ALLOWED,
                FolioAiActionFilter.classify(vc, new Action(Action.Kind.BLAST, 0, -1, 1)));
        assertEquals(FolioAiActionFilter.RejectionReason.HOSTILE_ON_ALLY,
                FolioAiActionFilter.classify(vc, new Action(Action.Kind.DETONATE, 0, -1, 3)));
        assertEquals(FolioAiActionFilter.RejectionReason.ALLOWED,
                FolioAiActionFilter.classify(vc, new Action(Action.Kind.DETONATE, 0, -1, 1)));

        // 2. Warden SONIC
        FolioMatch warden = baseMatch(WARDEN, SKELETON, WITCH, VILLAGER);
        warden.b.rules.vibration[1] = 3;
        warden.b.rules.vibration[3] = 3;
        PlayerPrivateView vw = warden.view(0);
        assertEquals(FolioAiActionFilter.RejectionReason.HOSTILE_ON_ALLY,
                FolioAiActionFilter.classify(vw, new Action(Action.Kind.SONIC, 0, -1, 3, -1, 3)));
        assertEquals(FolioAiActionFilter.RejectionReason.ALLOWED,
                FolioAiActionFilter.classify(vw, new Action(Action.Kind.SONIC, 0, -1, 1, -1, 3)));

        // 3. Witch POISON vs BREW
        FolioMatch witch = baseMatch(WITCH, SKELETON, WARDEN, VILLAGER);
        Card c1 = new Card(701, Card.ATTACK, Card.Ore.EMERALD);
        Card c2 = new Card(702, Card.BLOCK, Card.Ore.REDSTONE);
        setSeatHand(witch, 0, c1, c2);
        PlayerPrivateView vwi = witch.view(0);
        assertEquals(FolioAiActionFilter.RejectionReason.HOSTILE_ON_ALLY,
                FolioAiActionFilter.classify(vwi, new Action(Action.Kind.POISON, 0, c1.instance, 3, c2.instance, 0)));
        assertEquals(FolioAiActionFilter.RejectionReason.ALLOWED,
                FolioAiActionFilter.classify(vwi, new Action(Action.Kind.POISON, 0, c1.instance, 1, c2.instance, 0)));
        assertEquals(FolioAiActionFilter.RejectionReason.BENEFICIAL_ON_ENEMY,
                FolioAiActionFilter.classify(vwi, new Action(Action.Kind.BREW, 0, c1.instance, 1, c2.instance, 0)));
        assertEquals(FolioAiActionFilter.RejectionReason.ALLOWED,
                FolioAiActionFilter.classify(vwi, new Action(Action.Kind.BREW, 0, c1.instance, 3, c2.instance, 0)));

        // 4. Enderman STEAL & MOVE
        FolioMatch ender = baseMatch(ENDERMAN, SKELETON, WITCH, VILLAGER);
        Card cost = new Card(710, Card.BLOCK, Card.Ore.EMERALD);
        Card allyGear = new Card(711, Card.SWORD, Card.Ore.REDSTONE);
        Card enemyGear = new Card(712, Card.PLATE, Card.Ore.LAPIS);
        setSeatHand(ender, 0, cost);
        ender.b.seats[3].gear.put(Card.Slot.WEAPON, allyGear);
        ender.b.seats[1].gear.put(Card.Slot.ARMOR, enemyGear);
        PlayerPrivateView ve = ender.view(0);
        assertEquals(FolioAiActionFilter.RejectionReason.HOSTILE_ON_ALLY,
                FolioAiActionFilter.classify(ve, new Action(Action.Kind.STEAL, 0, cost.instance, 3)));
        assertEquals(FolioAiActionFilter.RejectionReason.ALLOWED,
                FolioAiActionFilter.classify(ve, new Action(Action.Kind.STEAL, 0, cost.instance, 1)));
        // Taking from ally -> forbidden; giving to enemy -> forbidden; stealing enemy gear for self/ally -> allowed
        assertEquals(FolioAiActionFilter.RejectionReason.MOVE_ALLY_GEAR,
                FolioAiActionFilter.classify(ve, new Action(Action.Kind.MOVE, 0, cost.instance, 0, allyGear.instance, 3)));
        assertEquals(FolioAiActionFilter.RejectionReason.MOVE_ALLY_GEAR,
                FolioAiActionFilter.classify(ve, new Action(Action.Kind.MOVE, 0, cost.instance, 2, enemyGear.instance, 1)));
        assertEquals(FolioAiActionFilter.RejectionReason.ALLOWED,
                FolioAiActionFilter.classify(ve, new Action(Action.Kind.MOVE, 0, cost.instance, 3, enemyGear.instance, 1)));

        // 5. Villager SUPPLY heal & Iron Golem GUARD / PUNCH
        FolioMatch vil = baseMatch(VILLAGER, SKELETON, WITCH, GOLEM);
        vil.b.seats[0].coins = 2;
        PlayerPrivateView vv = vil.view(0);
        assertEquals(FolioAiActionFilter.RejectionReason.BENEFICIAL_ON_ENEMY,
                FolioAiActionFilter.classify(vv, new Action(Action.Kind.SUPPLY, 0, -1, 1, -1, 2)));
        assertEquals(FolioAiActionFilter.RejectionReason.ALLOWED,
                FolioAiActionFilter.classify(vv, new Action(Action.Kind.SUPPLY, 0, -1, 3, -1, 2)));
        assertEquals(FolioAiActionFilter.RejectionReason.BENEFICIAL_ON_ENEMY,
                FolioAiActionFilter.classify(vv, new Action(Action.Kind.GUARD, 0, -1, 1)));
        assertEquals(FolioAiActionFilter.RejectionReason.ALLOWED,
                FolioAiActionFilter.classify(vv, new Action(Action.Kind.GUARD, 0, -1, 3)));
        assertEquals(FolioAiActionFilter.RejectionReason.HOSTILE_ON_ALLY,
                FolioAiActionFilter.classify(vv, new Action(Action.Kind.PUNCH, 0, -1, 3)));
        assertEquals(FolioAiActionFilter.RejectionReason.ALLOWED,
                FolioAiActionFilter.classify(vv, new Action(Action.Kind.PUNCH, 0, -1, 1)));
    }

    @Test
    void milkCounterRescueAndTeleportWindowsRespectTeamAndDepthParity() {
        FolioMatch m = baseMatch(ENDERMAN, SKELETON, WITCH, VILLAGER);
        Card milkCard = new Card(801, Card.MILK, Card.Ore.EMERALD);
        Card appleCard = new Card(802, Card.APPLE, Card.Ore.EMERALD);
        setSeatHand(m, 0, milkCard, appleCard);

        // 1. MILK counter window: never counter ally's Chest/Healing/Rod at depth 0; allow countering enemy's at depth 0
        ResolverStack s = new ResolverStack(e -> {});
        m.b.active = 3; // ally
        m.b.subject = 3;
        m.b.effect = Card.CHEST;
        m.b.counterDepth = 0;
        s.await(ResolverStack.Window.MILK, 0, 3, a -> {});
        PlayerPrivateView allyChest = new PlayerPrivateView(0, Phase.PLAY, m.b, s);
        assertEquals(FolioAiActionFilter.RejectionReason.COUNTER_SABOTAGE,
                FolioAiActionFilter.classify(allyChest, new Action(Action.Kind.PLAY, 0, milkCard.instance, 3)));
        // At depth 1 (enemy milked ally's Chest), countering restores ally's Chest -> allowed!
        m.b.counterDepth = 1;
        PlayerPrivateView allyChestDepth1 = new PlayerPrivateView(0, Phase.PLAY, m.b, s);
        assertEquals(FolioAiActionFilter.RejectionReason.ALLOWED,
                FolioAiActionFilter.classify(allyChestDepth1, new Action(Action.Kind.PLAY, 0, milkCard.instance, 3)));

        // Ally uses ROD on ally (cleansing ally Web) -> never counter at depth 0!
        m.b.active = 3;
        m.b.subject = 0;
        m.b.effect = Card.ROD;
        m.b.counterDepth = 0;
        PlayerPrivateView allyRodCleanse = new PlayerPrivateView(0, Phase.PLAY, m.b, s);
        assertEquals(FolioAiActionFilter.RejectionReason.COUNTER_SABOTAGE,
                FolioAiActionFilter.classify(allyRodCleanse, new Action(Action.Kind.PLAY, 0, milkCard.instance, 3)));
        // BasicAi must also PASS rather than counter ally's ROD cleanse!
        assertEquals(Action.Kind.PASS, BasicAi.choose(allyRodCleanse, AiDifficulty.HARD, 0).kind);

        // Enemy suffers HARM at depth 0 -> never milk to save enemy!
        m.b.active = 3;
        m.b.subject = 1;
        m.b.effect = Card.HARM;
        m.b.counterDepth = 0;
        PlayerPrivateView enemyHarm = new PlayerPrivateView(0, Phase.PLAY, m.b, s);
        assertEquals(FolioAiActionFilter.RejectionReason.COUNTER_SABOTAGE,
                FolioAiActionFilter.classify(enemyHarm, new Action(Action.Kind.PLAY, 0, milkCard.instance, 3)));

        // 2. RESCUE window: dying enemy seat 1 -> Golden Apple filtered out, leaving only PASS (Route.ONLY!)
        ResolverStack rescueEnemyStack = new ResolverStack(e -> {});
        rescueEnemyStack.await(ResolverStack.Window.RESCUE, 0, 1, a -> {});
        PlayerPrivateView rescueEnemy = new PlayerPrivateView(0, Phase.PLAY, m.b, rescueEnemyStack);
        List<Action> rescueChoices = LlmPromptBuilder.candidateActions(rescueEnemy);
        assertEquals(1, rescueChoices.size());
        assertEquals(Action.Kind.PASS, rescueChoices.get(0).kind);
        DecisionRequest shortCircuit = new DecisionRequest(rescueEnemy, AiDifficulty.HARD,
                prompt -> { throw new AssertionError("Should short-circuit PASS without calling LLM"); });
        assertEquals(DecisionRequest.Route.ONLY, shortCircuit.route());

        // Dying ally seat 3 -> Golden Apple rescue preserved!
        ResolverStack rescueAllyStack = new ResolverStack(e -> {});
        rescueAllyStack.await(ResolverStack.Window.RESCUE, 0, 3, a -> {});
        PlayerPrivateView rescueAlly = new PlayerPrivateView(0, Phase.PLAY, m.b, rescueAllyStack);
        assertTrue(LlmPromptBuilder.candidateActions(rescueAlly).contains(
                new Action(Action.Kind.PLAY, 0, appleCard.instance, 3)));

        // 3. TELEPORT window: teammate healing Enderman -> do not dodge teammate's heal!
        ResolverStack tpStack = new ResolverStack(e -> {});
        m.b.active = 3;
        m.b.effect = Card.HEALING;
        tpStack.await(ResolverStack.Window.TELEPORT, 0, 0, a -> {});
        PlayerPrivateView tpAllyHeal = new PlayerPrivateView(0, Phase.PLAY, m.b, tpStack);
        assertEquals(FolioAiActionFilter.RejectionReason.DODGE_ALLY_HELP,
                FolioAiActionFilter.classify(tpAllyHeal, new Action(Action.Kind.TELEPORT, 0, milkCard.instance, 0)));
    }

    @Test
    void externalLlmMaliciousChoicesAreInterceptedAndFallbackSafelyToBasicAi() {
        FolioMatch m = baseMatch(WARDEN, SKELETON, WITCH, VILLAGER);
        int me = m.actor();
        PlayerPrivateView init = m.view(me);
        int ally = findOtherAlly(init);
        int enemy = findAdjacentEnemy(init);
        Card atk = new Card(900, Card.ATTACK, Card.Ore.EMERALD);
        Card harm = new Card(901, Card.HARM, Card.Ore.EMERALD);
        setSeatHand(m, me, atk, harm);
        PlayerPrivateView v = m.view(me);
        List<Action> unfilteredLegal = v.legal();

        Action badAttackAlly = new Action(Action.Kind.PLAY, me, atk.instance, ally);
        Action badHarmAlly = new Action(Action.Kind.PLAY, me, harm.instance, ally);
        Action badCraftEnemy = new Action(Action.Kind.CRAFT, me, atk.instance, enemy, harm.instance, 0);

        List<Action> maliciousTargets = Arrays.asList(badAttackAlly, badHarmAlly, badCraftEnemy);
        for (Action malicious : maliciousTargets) {
            int rawIdx = unfilteredLegal.indexOf(malicious);
            assertTrue(rawIdx >= 0, "Expected unfiltered legal list to contain " + malicious);

            // Simulate an external LLM somehow selecting the forbidden move from an unfiltered/cached pool.
            DecisionRequest req = new DecisionRequest(v, unfilteredLegal, AiDifficulty.HARD,
                    prompt -> CompletableFuture.completedFuture("{\"actionIndex\":" + rawIdx + "}"));
            assertTrue(req.ready(false));
            assertEquals(DecisionRequest.Route.INVALID, req.route(), "Must reject forbidden action " + malicious);
            assertNotNull(req.rejectedReason());
            assertEquals(malicious, req.rejectedAction());
            assertFalse(req.rejectedSummary().isEmpty());

            Action chosen = req.choose(0);
            assertEquals(BasicAi.choose(v, AiDifficulty.HARD, 0), chosen);
            assertTrue(FolioAiActionFilter.isAllowed(v, chosen), "Fallback action must be team-safe: " + chosen);
            assertNotEquals(malicious, chosen);
        }

        // Forced-action safety fallback: if every move in a synthetic pool is rejected, filter never returns empty.
        List<Action> allBad = Collections.singletonList(badAttackAlly);
        List<Action> safeFallback = FolioAiActionFilter.filter(v, allBad);
        assertEquals(1, safeFallback.size());
        assertEquals(badAttackAlly, safeFallback.get(0));
    }

    @Test
    void basicAiNeverCommitsFriendlyFireOrEnemyBuffAcrossSimulatedMatches() {
        for (long seed = 101L; seed <= 120L; seed++) {
            FolioMatch g = new FolioMatch(seed, MatchConfig.standard(
                    CREEPER, WARDEN, WITCH, ENDERMAN));
            int steps = 0;
            while (g.result() == GameMode.Result.PLAYING && steps < 400) {
                PlayerPrivateView v = g.view(g.actor());
                AiDifficulty diff = AiDifficulty.values()[(int) ((seed + steps) % 3)];
                Action move = BasicAi.choose(v, diff, steps * 17);
                if (FolioAiActionFilter.hasAllowed(v, v.legal())) {
                    assertTrue(FolioAiActionFilter.isAllowed(v, move),
                            "BasicAi(" + diff + ") chose forbidden move " + move
                                    + " reason=" + FolioAiActionFilter.classify(v, move)
                                    + " seed=" + seed + " step=" + steps);
                }
                g.submit(move, Action.Source.AI);
                steps++;
            }
            assertTrue(steps > 0);
        }
    }
}
