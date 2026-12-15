package io.github.hiroaaaa.ballsports.card;

import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Random;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class CardAllMaidTest {

    @Test
    void allMaidCardGamesPassStartRulesRunToCompletionAndKeepZeroEscrow() {
        UUID actor = UUID.randomUUID();

        // Dou Dizhu: 3 maids, 0 humans -> allowed & completes cleanly
        CardRules ddzRules = new CardRules();
        ddzRules.selectGame(CardRules.Game.DOU_DIZHU);
        ddzRules.resize(3);
        ddzRules.cycle(CardRules.SPECTATORS);
        UUID[] ddzOwners = new UUID[8];
        UUID[] ddzMaids = new UUID[8];
        for (int i = 0; i < 3; i++) ddzMaids[i] = UUID.randomUUID();
        assertTrue(CardSeats.canStartAllMaids(ddzRules, ddzOwners, ddzMaids));
        CardSeats ddzSeats = new CardSeats();
        assertTrue(ddzSeats.canStart(actor, -1, false, ddzRules, ddzOwners, ddzMaids, 0));

        playFullAllMaidRound(ddzRules, ddzOwners, 11L, true);

        // UNO: 4 maids -> full seat start, 3 maids on 4-seat table -> legal resize start, 1 maid -> rejected
        CardRules unoRules = new CardRules();
        unoRules.selectGame(CardRules.Game.UNO);
        unoRules.resize(4);
        UUID[] unoOwners = new UUID[8];
        UUID[] unoMaids = new UUID[8];
        unoMaids[0] = UUID.randomUUID();
        assertFalse(CardSeats.canStartAllMaids(unoRules, unoOwners, unoMaids));
        unoMaids[1] = UUID.randomUUID();
        unoMaids[2] = UUID.randomUUID();
        assertTrue(CardSeats.canStartAllMaids(unoRules, unoOwners, unoMaids));
        unoMaids[3] = UUID.randomUUID();
        assertTrue(CardSeats.canStartAllMaids(unoRules, unoOwners, unoMaids));

        playFullAllMaidRound(unoRules, unoOwners, 29L, false);
    }

    private static void playFullAllMaidRound(CardRules rules, UUID[] owners, long seed, boolean spectatorsReveal) {
        int[] stacks = new int[rules.seats()];
        for (int i = 0; i < stacks.length; i++) stacks[i] = 64;
        CardRound round = CardRound.create(rules, new Random(seed), 0, stacks);
        CardVault vault = new CardVault();
        assertTrue(vault.start(0));

        // Spectator snapshot at viewerSeat = -1 must encode and decode cleanly at every stage
        CardRound.View initSpec = CardSnapshot.decode(CardSnapshot.encode(round.recipient(-1)));
        assertNotNull(initSpec);
        assertEquals(spectatorsReveal, initSpec.spectator);
        assertEquals(!spectatorsReveal, initSpec.publicOnly);

        Random aiRng = new Random(seed + 99L);
        int steps = 0;
        while (!round.done() && steps < 600) {
            int actor = round.actor();
            assertTrue(actor >= 0 && actor < rules.seats());
            CardAi.Move move = new CardAi(rules, round.view(actor), 2, aiRng).decide();
            assertTrue(move.apply(round, actor), "AI move rejected at step " + steps);
            CardRound.View spec = CardSnapshot.decode(CardSnapshot.encode(round.recipient(-1)));
            assertNotNull(spec);
            assertEquals(spectatorsReveal, spec.spectator);
            steps++;
        }
        assertTrue(round.done(), "All-maid round did not finish within 600 steps");

        Map<UUID, Integer> claims = vault.finish(owners, round.net, rules.multiplier(), 0, null, 100L);
        assertTrue(claims.isEmpty());
        assertFalse(vault.locked());
        assertFalse(vault.playing());

        // Interrupting an active zero-human round also settles safely with zero items minted
        CardVault stopVault = new CardVault();
        assertTrue(stopVault.start(0));
        Map<UUID, Integer> stopClaims = stopVault.interrupt(new CardBindings(), 200L, new UUID[8]);
        assertTrue(stopClaims.isEmpty());
        assertFalse(stopVault.locked());
    }
}
