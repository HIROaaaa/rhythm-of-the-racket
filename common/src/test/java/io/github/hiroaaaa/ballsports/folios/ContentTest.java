package io.github.hiroaaaa.ballsports.folios;

import io.github.hiroaaaa.ballsports.folios.api.FolioId;
import java.util.*;
import java.util.function.Predicate;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static io.github.hiroaaaa.ballsports.folios.Card.*;
import static io.github.hiroaaaa.ballsports.folios.Action.Kind.*;
import static io.github.hiroaaaa.ballsports.folios.MatchConfig.Trait.*;
import static io.github.hiroaaaa.ballsports.folios.FolioContent.Dimension.*;
import io.github.hiroaaaa.ballsports.folios.ResolverStack.Window;

/** Repartition a real deck at the first play boundary, then use only validated decisions. */
class ContentTest {
    private FolioMatch g;
    private Board b;
    private final int me = 2, next = 3, far = 0, last = 1;

    private void start(MatchConfig.Trait actor, MatchConfig.Trait victim, MatchConfig.Trait third) {
        g = new FolioMatch(0, MatchConfig.standard(third, SKELETON, actor, victim));
        b = g.b;
        assertEquals(me, g.actor());
        for (Board.Seat seat : b.seats) {
            b.draw.addAll(seat.hand);
            seat.hand.clear();
        }
        g.check();
    }

    private Card extract(Predicate<Card> condition) {
        for (int i = 0; i < b.draw.size(); i++) if (condition.test(b.draw.get(i))) return b.draw.remove(i);
        throw new AssertionError("Missing fixture card");
    }

    private Card get(FolioId kind) { return extract(c -> c.is(kind)); }

    private Card give(int seat, FolioId kind) {
        Card c = get(kind);
        b.seats[seat].hand.add(c);
        return c;
    }

    private void top(FolioId kind) { b.draw.add(get(kind)); }
    private PlayerPrivateView v() { return g.view(g.actor()); }

    private void act(Predicate<Action> condition) {
        List<Action> options = v().legal();
        for (Action a : options) {
            if (condition.test(a)) {
                g.submit(a, Action.Source.PLAYER);
                return;
            }
        }
        fail("No action in " + v().window + " " + options);
    }

    private void doAction(Action.Kind kind) { act(a -> a.kind == kind); }
    private void play(Card c, int target) { act(a -> a.kind == PLAY && a.target == target && a.card == c.instance); }
    private void pass() { doAction(PASS); }
    private void decline(Window w) {
        for (int i = 0; i < 24 && g.actor() >= 0 && v().window == w; i++) pass();
    }

    @Test void deckRegistryAndSkew() {
        List<Card> deck = MatchConfig.fixedDeck();
        assertEquals(86, deck.size());
        assertEquals(86, deck.stream().map(c -> c.instance).distinct().count());
        assertEquals(12, deck.stream().filter(c -> c.slot() != null).count());
        assertEquals(5, deck.stream().filter(Card::delayed).count());
        assertEquals(5, FolioContent.REGISTRY.creatures.require(id("warden")).health);
        assertEquals(END, FolioContent.REGISTRY.dimensions.require(id("end")));
        List<Card> invalid = new ArrayList<>(deck);
        invalid.set(0, new Card(0, ATTACK, Ore.REDSTONE));
        invalid.set(45, new Card(45, MILK, Ore.EMERALD));
        assertThrows(IllegalArgumentException.class, () -> MatchConfig.fixedDeck(invalid));
        assertThrows(UnsupportedOperationException.class, deck::clear);
    }

    @Test void rodTargetSpentLastCardCountering() {
        start(ZOMBIE, WITCH, WARDEN);
        Card rod = give(me, ROD), milk = give(next, MILK), answer = give(me, MILK);
        play(rod, next);
        pass();
        play(milk, me);
        pass();
        pass();
        pass();
        play(answer, next);
        decline(Window.MILK);
        assertEquals(Window.PLAY, v().window);
        assertEquals(0, v().handSize(next));
        assertEquals(0, v().vibration(me));
        assertEquals(1, g.log().events().stream().filter(e -> e.type.equals("counter")).count());
    }

    @Test void rodStealsEquipmentButDiscardsAtRange() {
        start(WARDEN, WITCH, VILLAGER);
        Card trident = get(TRIDENT);
        g.equip(next, trident);
        give(far, APPLE);
        play(give(me, ROD), next);
        decline(Window.MILK);
        assertTrue(v().hand.contains(trident));
        play(give(me, ROD), far);
        decline(Window.MILK);
        assertEquals(0, v().handSize(far));
        assertEquals(1, v().hand.size());
    }

    @Test void chargeAndFiveDamageBypassEnchantAndRescueOwnerLast() {
        start(CREEPER, WARDEN, WITCH);
        b.seats[me].charge = 1;
        give(me, BLOCK);
        give(far, APPLE);
        doAction(CHARGE);
        assertEquals(2, v().at(me).charge);
        assertEquals(0, b.rules.played[me]);
        assertEquals(1, v().hand.size());
        play(give(me, ENCHANT), me);
        decline(Window.MILK);
        act(a -> a.kind == DETONATE && a.target == next);
        assertEquals(next, v().target);
        assertEquals(1, v().handSize(me));
        assertEquals(0, v().hp(next));
        assertEquals(0, v().hp(me));
        for (int i = 0; i < 4; i++) pass();
        assertEquals(me, v().target);
        pass();
        assertEquals(far, g.actor());
        doAction(PLAY);
        assertTrue(v().at(me).spent);
        assertEquals(1, v().hp(me));
        assertEquals(1, v().handSize(me));
        assertFalse(v().alive(next));
    }

    @Test void passiveExplosionResolvesBeforeRescue() {
        start(WITCH, CREEPER, VILLAGER);
        b.seats[next].hp = 1;
        b.seats[next].charge = 1;
        play(give(me, ATTACK), next);
        pass();
        assertEquals(Window.PASSIVE, v().window);
        act(a -> a.kind == DETONATE && a.target == me);
        assertEquals(1, v().hp(me));
        assertTrue(v().at(next).spent);
        assertEquals(Window.RESCUE, v().window);
    }

    @Test void sonicIgnoresArmorAndDistance() {
        start(WARDEN, WITCH, ZOMBIE);
        b.rules.vibration[far] = 2;
        g.equip(far, get(PLATE));
        assertFalse(v().legal().stream().anyMatch(a -> a.kind == SONIC));
        Card cost = give(me, BLOCK);
        act(a -> a.kind == SONIC && a.option == 2 && a.card == cost.instance);
        assertEquals(3, v().hp(far));
        assertEquals(0, v().vibration(far));
        assertTrue(v().hand.isEmpty());
        assertFalse(v().legal().stream().anyMatch(a -> a.kind == SONIC));
        start(WARDEN, WITCH, ZOMBIE);
        b.rules.vibration[far] = 3;
        g.equip(far, get(PLATE));
        act(a -> a.kind == SONIC && a.option == 3 && a.card == -1);
        assertEquals(2, v().hp(far));
        assertEquals(0, v().vibration(far));
        assertFalse(v().legal().stream().anyMatch(a -> a.kind == SONIC));
    }

    @Test void guardCannotChainAndRagePaysForPunch() {
        start(WITCH, GOLEM, GOLEM);
        play(give(me, HARM), far);
        decline(Window.MILK);
        assertEquals(next, g.actor());
        doAction(GUARD);
        assertEquals(3, v().hp(next));
        assertEquals(4, v().hp(far));
        assertEquals(1, v().at(next).rage);
        assertEquals(0, v().handSize(next));
        pass();
        play(give(next, ATTACK), me);
        pass();
        int before = v().hand.size();
        doAction(PUNCH);
        decline(Window.GUARD);
        assertEquals(1, v().hp(me));
        assertEquals(0, v().at(next).rage);
        assertEquals(before, v().hand.size());
    }

    @Test void zombieRevivesOnlyAfterAllPass() {
        start(WITCH, ZOMBIE, WARDEN);
        b.seats[next].hp = 1;
        give(next, APPLE);
        play(give(me, HARM), next);
        decline(Window.MILK);
        decline(Window.RESCUE);
        doAction(REVIVE);
        assertEquals(1, v().hp(next));
        assertTrue(v().at(next).spent);
        assertEquals(0, v().handSize(next));
        play(give(me, ATTACK), next);
        pass();
        decline(Window.RESCUE);
        assertFalse(v().alive(next));
    }

    @Test void teleportOnceThenAreaCannotTeleport() {
        start(SKELETON, ENDERMAN, WARDEN);
        give(next, APPLE);
        give(next, APPLE);
        play(give(me, WEB), next);
        doAction(TELEPORT);
        assertTrue(v().at(next).status.isEmpty());
        play(give(me, ATTACK), next);
        assertEquals(Window.BLOCK, v().window);
        pass();
        assertEquals(2, v().hp(next));
        play(give(me, TNT), -1);
        decline(Window.MILK);
        assertEquals(Window.BLOCK, v().window);
    }

    @Test void moveEquipmentAndStealAreExclusive() {
        start(ENDERMAN, WITCH, WARDEN);
        g.equip(far, get(CROSSBOW));
        give(me, APPLE);
        give(far, BLOCK);
        assertTrue(v().legal().stream().anyMatch(a -> a.kind == STEAL && a.target == far));
        act(a -> a.kind == MOVE && a.target == me);
        assertEquals(3, v().remaining);
        assertFalse(v().at(far).has(CROSSBOW));
        give(me, APPLE);
        assertFalse(v().legal().stream().anyMatch(a -> a.kind == STEAL));
    }

    @Test void skeletonPiercesAndTridentRewardsRangedHit() {
        start(SKELETON, WITCH, WARDEN);
        assertEquals(4, v().at(me).maxHealth);
        g.equip(far, get(PLATE));
        play(give(me, TRIDENT), me);
        play(give(me, ATTACK), far);
        pass();
        assertEquals(4, v().hp(far));
        assertEquals(1, v().hand.size());
    }

    @Test void witchActualHealingAndHitHaveSeparateLimits() {
        start(WITCH, WITCH, WARDEN);
        play(give(me, HEALING), next);
        decline(Window.MILK);
        assertEquals(0, v().hand.size());
        assertEquals(1, v().handSize(next));
        play(give(me, HARM), next);
        decline(Window.MILK);
        assertEquals(2, v().handSize(next));
        give(me, ATTACK);
        give(me, BLOCK);
        act(a -> a.kind == POISON && a.target == next);
        assertEquals(2, v().handSize(next));
        play(give(me, HEALING), next);
        decline(Window.MILK);
        assertEquals(1, v().hand.size());
        assertEquals(2, v().hp(next));
        b.seats[me].hp = 1;
        play(give(me, APPLE), me);
        assertEquals(1, v().hand.size());
    }

    @Test void tradeChoiceIsPrivateAndSupplyIsIndependent() {
        start(VILLAGER, WITCH, WARDEN);
        Card a = give(me, ATTACK), x = give(next, APPLE);
        doAction(TRADE);
        doAction(OFFER);
        assertEquals(Window.OFFER, v().window);
        assertEquals(Collections.singletonList(a), v().hand);
        assertEquals(1, v().handSize(next));
        doAction(OFFER);
        assertEquals(Collections.singletonList(x), v().hand);
        assertEquals(1, v().at(me).coins);
        doAction(SUPPLY);
        assertEquals(2, v().hand.size());
        assertEquals(0, v().at(me).coins);
    }

    @Test void declinedTradeGrantsCoinUpToCap() {
        start(VILLAGER, WITCH, WARDEN);
        give(me, ATTACK);
        give(next, APPLE);
        doAction(TRADE);
        pass();
        assertEquals(Window.PLAY, v().window);
        assertEquals(1, v().hand.size());
        assertEquals(1, v().at(me).coins);
        start(VILLAGER, WITCH, WARDEN);
        b.seats[me].coins = 3;
        give(me, ATTACK);
        give(next, APPLE);
        doAction(TRADE);
        pass();
        assertEquals(3, v().at(me).coins);
    }

    @Test void delayedLastInFirstAndWebCompensation() {
        start(ENDERMAN, WITCH, WARDEN);
        b.seats[next].status.add(get(WEB));
        b.seats[next].status.add(get(HUNGER));
        for (int i = 0; i < 6; i++) give(next, BLOCK);
        b.draw.add(extract(c -> c.ore == Ore.REDSTONE));
        b.draw.add(extract(c -> c.ore == Ore.REDSTONE));
        pass();
        assertEquals(HUNGER, v().effect);
        for (int i = 0; i < 4; i++) pass();
        assertEquals(WEB, v().effect);
        decline(Window.MILK);
        assertEquals(Window.DISCARD, v().window);
        assertEquals(6, v().hand.size());
        doAction(DISCARD);
        assertEquals(far, g.actor());
        assertEquals(5, v().handSize(next));
    }

    @Test void stormPassesOnMissAndCannotBeTeleportedWhenPassed() {
        start(WITCH, WARDEN, ENDERMAN);
        b.seats[next].status.add(get(STORM));
        give(far, APPLE);
        top(BLOCK);
        pass();
        assertTrue(v().at(far).has(STORM));
        assertEquals(Window.PLAY, v().window);
        top(SWORD);
        pass();
        assertEquals(Window.MILK, v().window);
        decline(Window.MILK);
        assertEquals(0, v().hp(far));
        assertEquals(Window.RESCUE, v().window);
    }

    @Test void counterStormPassesAndLightningIgnites() {
        start(WITCH, WARDEN, CREEPER);
        b.seats[next].status.add(get(STORM));
        give(next, MILK);
        top(PLATE);
        pass();
        doAction(PLAY);
        decline(Window.MILK);
        assertEquals(5, v().hp(next));
        assertTrue(v().at(far).has(STORM));
        g.equip(far, get(TOTEM));
        top(SWORD);
        pass();
        decline(Window.MILK);
        assertEquals(2, v().at(far).charge);
        assertEquals(1, v().hp(far));
        assertEquals(3, v().hand.size());
        assertFalse(v().at(far).has(TOTEM));
    }

    @Test void crossbowAndPlateDoNotRefreshOnReplacement() {
        start(WITCH, WARDEN, VILLAGER);
        g.equip(next, get(PLATE));
        play(give(me, CROSSBOW), me);
        play(give(me, ATTACK), next);
        pass();
        assertEquals(5, v().hp(next));
        play(give(me, SWORD), me);
        assertEquals(0, v().remaining);
        play(give(me, CROSSBOW), me);
        assertEquals(2, v().remaining);
        play(give(me, ATTACK), next);
        pass();
        assertEquals(4, v().hp(next));
        assertEquals(1, v().remaining);
    }

    @Test void pearlOverridesCamelAndSwordBypassesPlate() {
        start(WITCH, WARDEN, VILLAGER);
        g.equip(next, get(CAMEL));
        g.equip(next, get(PLATE));
        play(give(me, SWORD), me);
        assertEquals(2, v().at(next).distance);
        play(give(me, PEARL), me);
        decline(Window.MILK);
        assertEquals(1, v().at(next).distance);
        assertEquals(1, v().hand.size());
        play(give(me, ATTACK), next);
        pass();
        assertEquals(4, v().hp(next));
    }

    private void pair(Ore ore) {
        for (int i = 0; i < 2; i++) b.seats[me].hand.add(extract(c -> c.ore == ore));
    }

    @Test void craftDoesNotFeedVibrationAndCannotRepeat() {
        start(VILLAGER, WARDEN, CREEPER);
        pair(Ore.REDSTONE);
        doAction(CRAFT);
        assertEquals(2, v().remaining);
        assertEquals(0, b.rules.played[me]);
        assertEquals(1, v().hand.size());
        pair(Ore.EMERALD);
        assertFalse(v().legal().stream().anyMatch(a -> a.kind == CRAFT));
        start(VILLAGER, WARDEN, CREEPER);
        pair(Ore.EMERALD);
        act(a -> a.kind == CRAFT && a.target == far);
        assertEquals(2, v().handSize(far));
    }

    @Test void lapisAndEnchantOnlyConsumedOnHit() {
        start(VILLAGER, WARDEN, CREEPER);
        pair(Ore.LAPIS);
        doAction(CRAFT);
        assertEquals(1, v().hand.size());
        play(give(me, ENCHANT), me);
        decline(Window.MILK);
        play(give(me, CROSSBOW), me);
        g.equip(next, get(PLATE));
        give(next, BLOCK);
        play(give(me, ATTACK), next);
        doAction(PLAY);
        assertTrue(v().pierce && v().bonus);
        play(give(me, ATTACK), next);
        pass();
        assertEquals(3, v().hp(next));
        assertFalse(v().pierce || v().bonus);
    }

    private void leave(int n) {
        while (b.draw.size() > n) b.discard.add(b.draw.remove(0));
    }

    @Test void amethystPrivateAcrossRefillAndAllOrders() {
        for (int order = 0; order < 18; order++) {
            start(VILLAGER, WARDEN, WITCH);
            pair(Ore.AMETHYST);
            leave(1);
            Card first = b.draw.get(0);
            doAction(CRAFT);
            assertEquals(OVERWORLD, v().dimension);
            assertEquals(3, v().preview.size());
            assertEquals(first, v().preview.get(0));
            assertTrue(g.view(next).preview.isEmpty());
            String otherPrompt = io.github.hiroaaaa.ballsports.folios.api.ai.LlmPromptBuilder.build(
                    g.view(next), io.github.hiroaaaa.ballsports.folios.ai.AiDifficulty.NORMAL);
            assertFalse(otherPrompt.contains("preview="));
            for (Card c : v().preview) assertFalse(otherPrompt.contains(c.instance + "/" + c.kind + "/"));
            assertTrue(g.view(next).hand.isEmpty());
            assertThrows(UnsupportedOperationException.class, () -> v().preview.clear());
            assertEquals(18, v().legal().size());
            Action choice = v().legal().get(order);
            List<Card> rest = new ArrayList<>(v().preview);
            Card take = FolioMatch.take(rest, choice.card);
            Card head = FolioMatch.take(rest, choice.other);
            Card tail = rest.get(0);
            g.submit(choice, Action.Source.PLAYER);
            assertEquals(Collections.singletonList(take), v().hand);
            assertEquals(NETHER, v().dimension);
            int top = b.draw.size() - 1;
            assertEquals(head, b.draw.get(choice.option == 0 ? 1 : top));
            assertEquals(tail, b.draw.get(choice.option == 2 ? top - 1 : 0));
        }
    }

    @Test void netherConvertsHealingButNotRescueAndSecondShuffleEntersEnd() {
        start(WITCH, WARDEN, ZOMBIE);
        give(me, CHEST);
        leave(0);
        doAction(PLAY);
        decline(Window.MILK);
        assertEquals(NETHER, v().dimension);
        b.seats[me].hp = 1;
        int size = v().hand.size();
        play(give(me, APPLE), me);
        assertEquals(1, v().hp(me));
        assertEquals(size + 1, v().hand.size());
        assertFalse(b.rules.emergency[me]);
        b.seats[next].hp = 1;
        give(me, APPLE);
        play(give(me, HARM), next);
        decline(Window.MILK);
        for (int i = 0; i < 3; i++) pass();
        doAction(PLAY);
        assertTrue(b.rules.emergency[me]);
        assertEquals(1, v().hp(next));
        Card chest = give(me, CHEST);
        leave(0);
        play(chest, me);
        decline(Window.MILK);
        assertEquals(END, v().dimension);
    }

    @Test void rodLocksDistanceBeforeTakingCamel() {
        start(WITCH, WARDEN, VILLAGER);
        Card camel = get(CAMEL);
        g.equip(next, camel);
        assertEquals(2, v().at(next).distance);
        play(give(me, ROD), next);
        decline(Window.MILK);
        assertEquals(1, v().at(next).distance);
        assertTrue(b.discard.contains(camel));
        assertFalse(v().hand.contains(camel));
    }

    @Test void milkCleansStatusAndMarksWithoutUsingSkillCosts() {
        start(VILLAGER, WARDEN, CREEPER);
        b.seats[far].charge = 2;
        b.seats[me].status.add(get(WEB));
        play(give(me, MILK), me);
        decline(Window.MILK);
        assertTrue(v().at(me).status.isEmpty());
        play(give(me, MILK), far);
        decline(Window.MILK);
        assertEquals(1, v().at(far).charge);
        assertEquals(0, v().vibration(me));
    }

    @Test void chestAndHungerAndMountedRange() {
        start(VILLAGER, WARDEN, CREEPER);
        play(give(me, HORSE), me);
        assertEquals(1, v().at(far).distance);
        play(give(me, HUNGER), next);
        decline(Window.MILK);
        Card duplicate = give(me, HUNGER);
        assertFalse(v().legal().stream().anyMatch(a -> a.card == duplicate.instance && a.target == next));
        play(give(me, CHEST), me);
        decline(Window.MILK);
        assertEquals(3, v().hand.size());
        b.draw.add(extract(c -> c.ore == Ore.REDSTONE));
        pass();
        decline(Window.MILK);
        assertEquals(0, v().hand.size());
    }

    @Test void brewingAndCaravanHealingAreNotEmergencyMedicine() {
        start(WITCH, VILLAGER, WARDEN);
        b.seats[next].hp--;
        give(me, BLOCK);
        give(me, BLOCK);
        act(a -> a.kind == BREW && a.target == next);
        assertEquals(4, v().hp(next));
        assertTrue(v().hand.isEmpty());
        assertFalse(b.rules.emergency[me]);
        b.seats[next].coins = 3;
        pass();
        act(a -> a.kind == SUPPLY && a.option == 3);
        assertEquals(6, v().hand.size());
        assertEquals(0, v().at(next).coins);
    }

    @Test void villagerSupplyTwoDrawAndThreeSelfHeal() {
        start(VILLAGER, WITCH, WARDEN);
        assertEquals(4, v().at(me).maxHealth);
        b.seats[me].coins = 2;
        act(a -> a.kind == SUPPLY && a.option == 2 && a.other == 1);
        assertEquals(2, v().hand.size());
        assertEquals(0, v().at(me).coins);
        start(VILLAGER, WITCH, WARDEN);
        b.seats[me].hp = 2;
        b.seats[me].coins = 3;
        act(a -> a.kind == SUPPLY && a.option == 3);
        assertEquals(4, v().hand.size());
        assertEquals(3, v().hp(me));
        assertEquals(0, v().at(me).coins);
    }

    @Test void wardenIgnoresOutOfTurnAndJudgeResponses() {
        start(WITCH, ZOMBIE, WARDEN);
        give(next, BLOCK);
        give(next, MILK);
        give(next, APPLE);
        play(give(me, ATTACK), next);
        doAction(PLAY);
        play(give(me, HARM), next);
        pass();
        doAction(PLAY);
        decline(Window.MILK);
        assertEquals(0, v().vibration(next));
        b.seats[next].hp = 1;
        play(give(me, HARM), next);
        decline(Window.MILK);
        doAction(PLAY);
        assertEquals(0, v().vibration(next));
        b.seats[next].status.add(get(WEB));
        give(next, MILK);
        Card strike = give(next, ATTACK);
        Card chest = give(next, CHEST);
        Card pearl = give(next, PEARL);
        Card chest2 = give(next, CHEST);
        Card pearl2 = give(next, PEARL);
        Card heal = give(next, HEALING);
        b.draw.add(extract(c -> c.ore == Ore.REDSTONE));
        pass();
        doAction(PLAY);
        decline(Window.MILK);
        assertEquals(0, b.rules.played[next]);
        assertEquals(0, v().vibration(next));
        play(strike, me);
        pass();
        pass();
        assertEquals(0, v().vibration(next));
        play(chest, next);
        decline(Window.MILK);
        assertEquals(0, v().vibration(next));
        play(pearl, next);
        decline(Window.MILK);
        assertEquals(1, v().vibration(next));
        play(chest2, next);
        decline(Window.MILK);
        play(pearl2, next);
        decline(Window.MILK);
        play(heal, next);
        decline(Window.MILK);
        assertEquals(1, v().vibration(next));
    }

    @Test void roundsFiveAndEightAdvanceDimensionsWithoutShuffle() {
        start(VILLAGER, WITCH, WARDEN);
        for (int round = 1; round <= 8; round++) {
            assertEquals(round >= 8 ? END : round >= 5 ? NETHER : OVERWORLD, v().dimension);
            if (round == 8) {
                for (int i = 0; i < 4; i++) assertEquals(v().at(i).maxHealth, v().hp(i));
            }
            for (int seat = 0; seat < 4; seat++) {
                pass();
                while (v().window == Window.DISCARD) doAction(DISCARD);
            }
        }
        assertEquals(END, v().dimension);
        assertEquals(0, g.log().events().stream().filter(e -> e.type.equals("shuffle")).count());
        for (int i = 0; i < 4; i++) assertEquals(v().at(i).maxHealth - 1, v().hp(i));
    }

    @Test void creeperChargeShufflesEmptyDeckAndDetonateSelfRescues() {
        start(CREEPER, WARDEN, WITCH);
        Card cost = give(me, BLOCK);
        Card apple = give(me, APPLE);
        leave(0);
        act(a -> a.kind == CHARGE && a.card == cost.instance);
        assertEquals(1, v().at(me).charge);
        assertEquals(2, v().hand.size());
        assertEquals(NETHER, v().dimension);
        act(a -> a.kind == DETONATE && a.target == next);
        assertEquals(Window.RESCUE, v().window);
        assertEquals(me, g.actor());
        play(apple, me);
        assertEquals(1, v().hp(me));
        assertEquals(1, v().hand.size());
        assertEquals(2, v().hp(next));
    }

    @Test void endermanStealUsesOnlyOneCostAndNoVibration() {
        start(ENDERMAN, WARDEN, CREEPER);
        Card loot = give(far, TOTEM);
        give(me, BLOCK);
        doAction(STEAL);
        assertEquals(Collections.singletonList(loot), v().hand);
        assertEquals(0, b.rules.played[me]);
        assertEquals(0, v().handSize(far));
    }

    @Test void missingAndDuplicateCardsAndInvalidMarksFailImmediately() {
        start(WITCH, WARDEN, CREEPER);
        Card missing = get(ATTACK);
        assertThrows(IllegalStateException.class, g::check);
        b.draw.add(missing);
        b.discard.add(missing);
        assertThrows(IllegalStateException.class, g::check);
        b.discard.clear();
        b.seats[far].charge = 3;
        assertThrows(IllegalStateException.class, g::check);
    }
}
