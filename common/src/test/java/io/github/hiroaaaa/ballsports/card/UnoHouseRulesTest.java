package io.github.hiroaaaa.ballsports.card;

import net.minecraft.nbt.NbtCompound;
import org.junit.jupiter.api.Test;

import java.util.*;

import static io.github.hiroaaaa.ballsports.card.CardRound.Action.*;
import static io.github.hiroaaaa.ballsports.card.CardRules.Game.UNO;
import static io.github.hiroaaaa.ballsports.card.CardRules.Rule.*;
import static org.junit.jupiter.api.Assertions.*;

public class UnoHouseRulesTest {

    private static CardRules unoRules(int seats) {
        CardRules r = new CardRules();
        while (r.game() != UNO) r.cycle(0);
        while (r.seats() != seats) r.cycle(1);
        return r;
    }

    private static UnoRound unoRound(CardRules rules, long seed) {
        return new UnoRound(rules, new Random(seed), 0);
    }

    @Test
    public void defaultsOnAndBackwardCompatibleNbt() {
        CardRules r = unoRules(4);
        assertEquals(1, r.value(JUMP_IN));
        assertEquals(1, r.value(DRAW_PLAY));
        assertEquals(1, r.value(BLUFF_FOUR));

        // Toggle off all three via cycle(action) and persist round-trip.
        r.cycle(5);  // index 2 -> JUMP_IN
        r.cycle(20); // index 3 -> DRAW_PLAY
        r.cycle(21); // index 4 -> BLUFF_FOUR
        assertEquals(0, r.value(JUMP_IN));
        assertEquals(0, r.value(DRAW_PLAY));
        assertEquals(0, r.value(BLUFF_FOUR));

        NbtCompound tag = new NbtCompound();
        r.write(tag);
        CardRules loaded = new CardRules();
        loaded.read(tag);
        assertEquals(UNO, loaded.game());
        assertEquals(0, loaded.value(JUMP_IN));
        assertEquals(0, loaded.value(DRAW_PLAY));
        assertEquals(0, loaded.value(BLUFF_FOUR));

        // Legacy NBT with shorter UNO array keeps new rules defaulted ON (1).
        NbtCompound legacy = new NbtCompound();
        legacy.putInt("game", UNO.ordinal());
        legacy.putInt("seats", 4);
        legacy.putIntArray("rule" + UNO.ordinal(), new int[]{0, 0});
        CardRules migrated = new CardRules();
        migrated.read(legacy);
        assertEquals(1, migrated.value(JUMP_IN));
        assertEquals(1, migrated.value(DRAW_PLAY));
        assertEquals(1, migrated.value(BLUFF_FOUR));
    }

    @Test
    public void jumpInAllowsExactMatchAndAppliesActionEffects() {
        CardRules r = unoRules(4);
        UnoRound g = unoRound(r, 11);
        g.turn = 0;
        g.direction = 1;
        g.price = 0;
        g.color = 0; // Red
        g.board.set(0, 5); // Red 5
        g.hands.get(2).clear();
        g.hands.get(2).add(5);
        g.hands.get(2).add(18);
        g.hands.get(1).clear();
        g.hands.get(1).add(6); // Red 6 (wrong value)
        g.hands.get(3).clear();
        g.hands.get(3).add(52); // Wild (cannot jump in)

        assertTrue(g.legal(2).contains(JUMP));
        assertFalse(g.legal(1).contains(JUMP));
        assertFalse(g.legal(3).contains(JUMP));
        assertFalse(g.legal(0).contains(JUMP)); // Current turn cannot jump in

        assertTrue(g.act(2, JUMP, 0));
        assertEquals(3, g.turn); // Continues from jumper seat 2 -> 3
        assertEquals(1, g.hands.get(2).size());
        assertEquals(2, g.view(-1).lastSeat);
        assertEquals(JUMP, g.view(-1).lastAction);

        // Reverse jump-in flips direction and advances from jumper.
        g.board.set(0, 11); // Red Reverse
        g.color = 0;
        g.direction = 1;
        g.turn = 3;
        g.hands.get(1).clear();
        g.hands.get(1).add(11);
        g.hands.get(1).add(15);
        assertTrue(g.act(1, JUMP, 0));
        assertEquals(-1, g.direction);
        assertEquals(0, g.turn);

        // Skip jump-in skips next player.
        g.board.set(0, 10); // Red Skip
        g.color = 0;
        g.direction = 1;
        g.turn = 0;
        g.hands.get(2).clear();
        g.hands.get(2).add(10);
        g.hands.get(2).add(15);
        assertTrue(g.act(2, JUMP, 0));
        assertEquals(0, g.turn); // 2 + 2 = 0 (skips 3)

        // +2 jump-in stacks price to 2 and hands turn to next seat.
        g.board.set(0, 12); // Red +2
        g.color = 0;
        g.direction = 1;
        g.turn = 0;
        g.price = 0;
        g.hands.get(1).clear();
        g.hands.get(1).add(12);
        g.hands.get(1).add(15);
        assertTrue(g.act(1, JUMP, 0));
        assertEquals(2, g.price);
        assertEquals(2, g.turn);

        // Disabled rule rejects JUMP.
        CardRules off = unoRules(4);
        off.cycle(5); // JUMP_IN off
        UnoRound g2 = unoRound(off, 11);
        g2.turn = 0;
        g2.board.set(0, 5);
        g2.color = 0;
        g2.hands.get(2).clear();
        g2.hands.get(2).add(5);
        assertFalse(g2.legal(2).contains(JUMP));
    }

    @Test
    public void drawAndPlayHandlesPlayKeepUnplayableAndPrivacy() {
        CardRules r = unoRules(3);
        UnoRound g = unoRound(r, 22);
        g.turn = 0;
        g.direction = 1;
        g.price = 0;
        g.color = 0;
        g.board.set(0, 2); // Red 2
        g.hands.get(0).clear();
        g.hands.get(0).add(15); // Yellow 2? No, 15 is Yellow 2 -> use 16 (Yellow 3)
        g.hands.get(0).set(0, 16);
        g.hands.get(0).add(29); // Green 3
        // Place playable Red 7 on top of deck.
        g.deck.add(7);
        assertTrue(g.act(0, DRAW, 0));
        assertEquals(0, g.turn);
        assertTrue(g.legal(0).contains(PLAY));
        assertTrue(g.legal(0).contains(PASS));
        assertFalse(g.legal(0).contains(DRAW));
        assertArrayEquals(new int[]{2}, g.view(0).hint);
        assertEquals(0, g.view(-1).hint.length, "Drawn card index must not leak in public view");

        // Playing an older card is rejected while Draw & Play is pending.
        assertFalse(g.act(0, PLAY, 0, 0));
        // Playing the drawn card succeeds and advances turn.
        assertTrue(g.act(0, PLAY, 0, 2));
        assertEquals(7, g.board.get(0));
        assertEquals(1, g.turn);

        // Keep & pass branch.
        g.turn = 0;
        g.color = 0;
        g.board.set(0, 2);
        g.hands.get(0).clear();
        g.hands.get(0).add(16);
        g.deck.add(8); // Red 8 (playable)
        assertTrue(g.act(0, DRAW, 0));
        assertEquals(0, g.turn);
        assertTrue(g.act(0, PASS, 0));
        assertEquals(1, g.turn);
        assertTrue(g.hands.get(0).contains(8));

        // Unplayable draw advances turn immediately.
        g.turn = 0;
        g.color = 0;
        g.board.set(0, 2);
        g.hands.get(0).clear();
        g.hands.get(0).add(16);
        g.deck.add(30); // Green 4 (unplayable)
        assertTrue(g.act(0, DRAW, 0));
        assertEquals(1, g.turn);
    }

    @Test
    public void wildDrawFourBluffChallengeAndAcceptWorkEndToEnd() {
        CardRules r = unoRules(4);

        // Case 1: Bluff + Challenge succeeds -> offender draws 4, challenger plays normally.
        UnoRound g1 = unoRound(r, 33);
        g1.turn = 0;
        g1.direction = 1;
        g1.price = 0;
        g1.color = 0;
        g1.board.set(0, 3);
        g1.hands.get(0).clear();
        g1.hands.get(0).add(53); // +4
        g1.hands.get(0).add(4);  // Red 4 (illegal match -> bluff!)
        g1.hands.get(1).clear();
        g1.hands.get(1).add(16);
        assertTrue(g1.act(0, PLAY, 2, 0)); // Pick Green
        assertEquals(1, g1.turn);
        assertEquals(0, g1.challengeFrom);
        assertEquals(1, g1.challengeTarget);
        assertEquals(0, g1.challengeColor);
        assertTrue(g1.legal(1).contains(CHALLENGE));
        assertTrue(g1.legal(1).contains(DRAW));
        assertFalse(g1.legal(1).contains(PLAY));
        assertFalse(g1.legal(2).contains(JUMP));

        // Wire round-trip keeps public challenge info without exposing bluff truth.
        CardRound.View decoded = CardSnapshot.decode(CardSnapshot.encode(g1.view(-1)));
        assertNotNull(decoded);
        assertEquals(0, decoded.challengeFrom);
        assertEquals(1, decoded.challengeTarget);
        assertEquals(0, decoded.challengeColor);

        int beforeOffender = g1.hands.get(0).size();
        assertTrue(g1.act(1, CHALLENGE, 0));
        assertEquals(beforeOffender + 4, g1.hands.get(0).size());
        assertEquals(1, g1.turn); // Challenger plays normally
        assertEquals(0, g1.price);
        assertEquals(2, g1.color);

        // Case 2: Legal +4 + Challenge fails -> challenger draws 6 and skips turn.
        UnoRound g2 = unoRound(r, 44);
        g2.turn = 0;
        g2.direction = 1;
        g2.price = 0;
        g2.color = 0;
        g2.board.set(0, 3);
        g2.hands.get(0).clear();
        g2.hands.get(0).add(53); // +4
        g2.hands.get(0).add(16); // Yellow 3 (no red -> legal!)
        g2.hands.get(1).clear();
        g2.hands.get(1).add(16);
        assertTrue(g2.act(0, PLAY, 3, 0)); // Pick Blue
        int beforeChallenger = g2.hands.get(1).size();
        assertTrue(g2.act(1, CHALLENGE, 0));
        assertEquals(beforeChallenger + 6, g2.hands.get(1).size());
        assertEquals(2, g2.turn); // Challenger skipped

        // Case 3: Accept +4 draws 4 and skips turn.
        UnoRound g3 = unoRound(r, 55);
        g3.turn = 0;
        g3.direction = 1;
        g3.price = 0;
        g3.color = 0;
        g3.board.set(0, 3);
        g3.hands.get(0).clear();
        g3.hands.get(0).add(53);
        g3.hands.get(0).add(16);
        g3.hands.get(1).clear();
        g3.hands.get(1).add(16);
        assertTrue(g3.act(0, PLAY, 1, 0));
        assertTrue(g3.act(1, DRAW, 0));
        assertEquals(5, g3.hands.get(1).size());
        assertEquals(2, g3.turn);

        // Case 4: Disabled BLUFF_FOUR blocks playing +4 with matching color.
        CardRules off = unoRules(4);
        off.cycle(21);
        UnoRound g4 = unoRound(off, 66);
        g4.turn = 0;
        g4.color = 0;
        g4.price = 0;
        g4.board.set(0, 3);
        g4.hands.get(0).clear();
        g4.hands.get(0).add(53);
        g4.hands.get(0).add(4);
        assertFalse(g4.playable(53));
    }

    @Test
    public void aiCompletesFullMatchesAcrossAllTiersWithNewRulesEnabled() {
        for (int tier = 0; tier <= 4; tier++) {
            CardRules r = unoRules(4);
            UnoRound g = unoRound(r, 100 + tier);
            Random rng = new Random(200 + tier);
            int steps = 0;
            while (!g.done() && steps < 800) {
                int s = g.actor();
                CardAi.Move m = new CardAi(r, g.view(s), tier, rng).decide();
                assertTrue(m.apply(g, s), "AI move rejected at tier " + tier + " step " + steps + ": " + m.action);
                steps++;
            }
            assertTrue(g.done(), "UNO AI match stalled at tier " + tier);
        }
    }
}
