package io.github.hiroaaaa.ballsports.card;

import io.github.hiroaaaa.ballsports.compat.maid.MaidPingPongDifficulty;
import java.util.*;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import static io.github.hiroaaaa.ballsports.card.CardRound.Action.*;
import static io.github.hiroaaaa.ballsports.card.CardRoundTest.round;
import static io.github.hiroaaaa.ballsports.card.CardRoundTest.rules;
import static io.github.hiroaaaa.ballsports.card.CardRules.Game.*;
import static io.github.hiroaaaa.ballsports.card.CardRules.Rule.*;
import static org.junit.jupiter.api.Assertions.*;

class CardUpgradeTest {
    @Test
    void maidDifficultyDefaultsPersistsAndFallsBack() {
        CardRules r = new CardRules();
        assertEquals(MaidPingPongDifficulty.NORMAL, r.maidDifficulty());
        assertEquals(1, r.maidTier());

        for (MaidPingPongDifficulty d : MaidPingPongDifficulty.values()) {
            boolean changed = r.selectMaidDifficulty(d);
            assertEquals(d != MaidPingPongDifficulty.NORMAL || r.maidDifficulty() == d, true);
            assertFalse(r.selectMaidDifficulty(d));
            NbtCompound tag = new NbtCompound();
            r.write(tag);
            CardRules loaded = new CardRules();
            loaded.read(tag);
            assertEquals(d, loaded.maidDifficulty());
            assertEquals(d.id, loaded.maidTier());
            assertTrue(changed || d == MaidPingPongDifficulty.NORMAL);
        }

        NbtCompound bad = new NbtCompound();
        bad.putString("maidDifficulty", "NON_EXISTENT");
        r.read(bad);
        assertEquals(MaidPingPongDifficulty.NORMAL, r.maidDifficulty());

        r.selectMaidDifficulty(MaidPingPongDifficulty.GODLIKE);
        r.read(new NbtCompound());
        assertEquals(MaidPingPongDifficulty.NORMAL, r.maidDifficulty());
    }

    @Test
    void settingsMenuDifficultySubmenuAndSiblingSwitching() {
        CardSettingsMenu menu = new CardSettingsMenu();
        int dx = 100, dy = 50;
        assertEquals(5, CardSettingsMenu.difficultyOptions().size());
        assertTrue(menu.toggle(CardSettingsMenu.Kind.DIFFICULTY, true));
        assertTrue(menu.blocksUnderlyingInput());

        CardSettingsMenu.Rect godlikeRow = menu.rowRect(dx, dy, UNO, MaidPingPongDifficulty.GODLIKE.id);
        CardSettingsMenu.Selection sel = menu.handleClick(
                godlikeRow.x + 8, godlikeRow.y + 4, 0, dx, dy, UNO, 4, false, true);
        assertEquals(CardSettingsMenu.Outcome.SELECT_DIFFICULTY, sel.outcome);
        assertEquals(MaidPingPongDifficulty.GODLIKE, sel.difficulty);
        assertFalse(menu.isOpen());

        // Switching from GAME to DIFFICULTY and back when both are editable.
        assertTrue(menu.toggle(CardSettingsMenu.Kind.GAME, true));
        CardSettingsMenu.Rect diffBtn = CardSettingsMenu.difficultyButtonRect(dx, dy);
        assertEquals(CardSettingsMenu.Outcome.CONSUMED_SWITCH,
                menu.handleClick(diffBtn.x + 6, diffBtn.y + 4, 0, dx, dy, UNO, 4, true, true).outcome);
        assertEquals(CardSettingsMenu.Kind.DIFFICULTY, menu.active());

        // ESC closes submenu cleanly.
        assertTrue(menu.onEscape());
        assertFalse(menu.isOpen());
    }

    @ParameterizedTest
    @EnumSource(value=CardRules.Game.class,mode=EnumSource.Mode.EXCLUDE,names={"AEROPLANE","MONOPOLY","STARLIGHT","SPIRIT_FOLIOS"})
    void allSixModesConsumeRulesDifficultyAndCompleteLegally(CardRules.Game game) {
        for (MaidPingPongDifficulty difficulty : MaidPingPongDifficulty.values()) {
            CardRules r = rules(game, game == DOU_DIZHU ? 3 : 4);
            r.selectMaidDifficulty(difficulty);
            CardRound round = round(r, 17 + difficulty.id);
            Random rng = new Random(404 + difficulty.id);
            while (!round.done()) {
                int actor = round.actor();
                CardAi.Move move = new CardAi(r, round.view(actor), rng).decide();
                assertTrue(move.apply(round, actor), game + " " + difficulty + " " + move.action);
            }
            assertEquals(0, Arrays.stream(round.net).sum());
        }
    }

    @Test
    void allSixModesHaveDistinctBehaviorAcrossDifficultyTiers() {
        // 1. Blackjack: tier 4 never blunders basic strategy; tier 0 blunders often (standing on 14 vs 10).
        CardRules bjEasy = rules(BLACKJACK, 3, DOUBLE);
        bjEasy.selectMaidDifficulty(MaidPingPongDifficulty.EASY);
        CardRules bjGod = rules(BLACKJACK, 3, DOUBLE);
        bjGod.selectMaidDifficulty(MaidPingPongDifficulty.GODLIKE);
        CardRound.View bjView = new CardRound.View();
        bjView.turn = 1;
        bjView.hands = new int[][]{{8, -1}, {10, 2}, {-1, -1}};
        bjView.mask = 1 << HIT.ordinal() | 1 << STAND.ordinal();
        int easyStands = 0, godStands = 0;
        Random bjEasyRng = new Random(101), bjGodRng = new Random(101);
        for (int i = 0; i < 120; i++) {
            if (new CardAi(bjEasy, bjView, bjEasyRng).decide().action == STAND) easyStands++;
            if (new CardAi(bjGod, bjView, bjGodRng).decide().action == STAND) godStands++;
        }
        assertEquals(0, godStands);
        assertTrue(easyStands > 30, "easyStands=" + easyStands);

        // 2. Eleven Points: tier 4 deterministically follows ElevenStrategy while tier 0 is noisy around 7 points.
        CardRules elEasy = rules(ELEVEN_POINTS, 3);
        elEasy.selectMaidDifficulty(MaidPingPongDifficulty.EASY);
        CardRules elGod = rules(ELEVEN_POINTS, 3);
        elGod.selectMaidDifficulty(MaidPingPongDifficulty.GODLIKE);
        CardRound.View elView = new CardRound.View();
        elView.turn = 1;
        elView.points = 14;
        elView.paid = new int[]{0, 1, 1};
        elView.hands = new int[][]{{-1}, {5}, {-1}};
        elView.mask = 1 << HIT.ordinal() | 1 << STAND.ordinal();
        int easyElHits = 0, godElHits = 0;
        Random elEasyRng = new Random(202), elGodRng = new Random(202);
        for (int i = 0; i < 80; i++) {
            if (new CardAi(elEasy, elView, elEasyRng).decide().action == HIT) easyElHits++;
            if (new CardAi(elGod, elView, elGodRng).decide().action == HIT) godElHits++;
        }
        assertTrue(godElHits == 0 || godElHits == 80, "godElHits=" + godElHits);
        assertTrue(easyElHits > 15 && easyElHits < 65, "easyElHits=" + easyElHits);

        // 3. UNO: tier 4 always remembers SHOUT; tier 0 forgets sometimes.
        UnoRound uno = (UnoRound) round(rules(UNO, 2), 13);
        int unoSeat = uno.actor();
        uno.hands.set(unoSeat, new ArrayList<>(Arrays.asList(52, 1)));
        uno.price = 0;
        CardRules unoEasy = rules(UNO, 2);
        unoEasy.selectMaidDifficulty(MaidPingPongDifficulty.EASY);
        CardRules unoGod = rules(UNO, 2);
        unoGod.selectMaidDifficulty(MaidPingPongDifficulty.GODLIKE);
        int easyForget = 0, godForget = 0;
        Random unoEasyRng = new Random(303), unoGodRng = new Random(303);
        for (int i = 0; i < 120; i++) {
            if (new CardAi(unoEasy, uno.view(unoSeat), unoEasyRng).decide().action != SHOUT) easyForget++;
            if (new CardAi(unoGod, uno.view(unoSeat), unoGodRng).decide().action != SHOUT) godForget++;
        }
        assertEquals(0, godForget);
        assertTrue(easyForget > 10, "easyForget=" + easyForget);

        // 4. Dou Dizhu: tier 4 passes for partner; tier 0 plays over partner.
        CardRules ddzEasy = rules(DOU_DIZHU, 3);
        ddzEasy.selectMaidDifficulty(MaidPingPongDifficulty.EASY);
        CardRules ddzGod = rules(DOU_DIZHU, 3);
        ddzGod.selectMaidDifficulty(MaidPingPongDifficulty.GODLIKE);
        CardRound.View ddzView = new CardRound.View();
        ddzView.turn = 1;
        ddzView.leader = 0;
        ddzView.flags = new int[]{0, 0, 1};
        ddzView.hands = new int[][]{{-1, -1}, {0, 3, 5}, {-1}};
        ddzView.hint = new int[]{0};
        ddzView.board = new int[]{12};
        assertEquals(PLAY, new CardAi(ddzEasy, ddzView, new Random(5)).decide().action);
        assertEquals(PASS, new CardAi(ddzGod, ddzView, new Random(5)).decide().action);

        // 5. Texas Hold'em: tier 4 vs tier 0 differentiates bluff / tight-call rate.
        CardRules pkEasy = rules(TEXAS_HOLDEM, 3, BLIND);
        pkEasy.selectMaidDifficulty(MaidPingPongDifficulty.EASY);
        CardRules pkGod = rules(TEXAS_HOLDEM, 3, BLIND);
        pkGod.selectMaidDifficulty(MaidPingPongDifficulty.GODLIKE);
        CardRound.View pkView = new CardRound.View();
        pkView.turn = 2;
        pkView.button = 0;
        pkView.price = 2;
        pkView.toCall = 2;
        pkView.min = 3;
        pkView.max = 40;
        pkView.paid = new int[]{2, 2, 0};
        pkView.hands = new int[][]{{-1, -1}, {-1, -1}, {0, 1}};
        pkView.board = new int[]{3, 5, 20}; // high-card 4-to-flush draw
        pkView.mask = 1 << CALL.ordinal() | 1 << FOLD.ordinal() | 1 << RAISE.ordinal();
        int easyRaises = 0, godRaises = 0;
        Random pkEasyRng = new Random(404), pkGodRng = new Random(404);
        for (int i = 0; i < 120; i++) {
            if (new CardAi(pkEasy, pkView, pkEasyRng).decide().action == RAISE) easyRaises++;
            if (new CardAi(pkGod, pkView, pkGodRng).decide().action == RAISE) godRaises++;
        }
        assertEquals(0, easyRaises);
        assertTrue(godRaises > 10, "godRaises=" + godRaises);

        // 6. Zha Jin Hua: blind rate scales with tier while remaining independent of hidden hand.
        CardRules zjhEasy = rules(ZHA_JIN_HUA, 4, DARK);
        zjhEasy.selectMaidDifficulty(MaidPingPongDifficulty.EASY);
        CardRules zjhGod = rules(ZHA_JIN_HUA, 4, DARK);
        zjhGod.selectMaidDifficulty(MaidPingPongDifficulty.GODLIKE);
        CardRound.View zjhView = new CardRound.View();
        zjhView.turn = 0;
        zjhView.price = 2;
        zjhView.min = 3;
        zjhView.max = 8;
        zjhView.paid = new int[]{1, 1, 1, 1};
        zjhView.flags = new int[]{0, 0, 0, 0};
        zjhView.hands = new int[][]{{-1, -1, -1}, {-1, -1, -1}, {-1, -1, -1}, {-1, -1, -1}};
        zjhView.mask = 1 << LOOK.ordinal() | 1 << CALL.ordinal() | 1 << RAISE.ordinal();
        int easyLooks = 0, godLooks = 0;
        Random zjhEasyRng = new Random(505), zjhGodRng = new Random(505);
        for (int i = 0; i < 200; i++) {
            if (new CardAi(zjhEasy, zjhView, zjhEasyRng).decide().action == LOOK) easyLooks++;
            if (new CardAi(zjhGod, zjhView, zjhGodRng).decide().action == LOOK) godLooks++;
        }
        assertTrue(easyLooks > godLooks + 20, "easyLooks=" + easyLooks + " godLooks=" + godLooks);
    }

    @Test
    void hostAssignmentTransferAndEmptyTableClear() {
        CardSeats seats = new CardSeats();
        UUID[] owners = new UUID[8];
        UUID[] maids = new UUID[8];

        // Empty table or maids only never assigns a host.
        maids[0] = UUID.randomUUID();
        maids[1] = UUID.randomUUID();
        assertFalse(seats.reconcile(owners, 4, 0).changed);
        assertNull(seats.host());

        // First human becomes host; second human does not steal host.
        UUID p1 = UUID.randomUUID();
        UUID p2 = UUID.randomUUID();
        UUID p3 = UUID.randomUUID();
        owners[2] = p1;
        seats.recordJoin(p1);
        CardSeats.Transfer t1 = seats.reconcile(owners, 4, 0);
        assertTrue(t1.changed);
        assertEquals(p1, seats.host());

        owners[1] = p2;
        seats.recordJoin(p2);
        owners[3] = p3;
        seats.recordJoin(p3);
        assertFalse(seats.reconcile(owners, 4, 0).changed);
        assertEquals(p1, seats.host());

        // Host disconnect/absent during round transfers host by join order (p2 before p3).
        CardSeats.Transfer t2 = seats.reconcile(owners, 4, 1 << 2);
        assertTrue(t2.changed);
        assertEquals(p1, t2.previous);
        assertEquals(p2, t2.current);

        // Shrinking table below p2's seat or clearing p2 transfers to p3.
        owners[2] = null;
        owners[1] = null;
        CardSeats.Transfer t3 = seats.reconcile(owners, 4, 0);
        assertTrue(t3.changed);
        assertEquals(p3, t3.current);

        // Last human leaves -> host becomes null; new joiner becomes new host.
        owners[3] = null;
        CardSeats.Transfer t4 = seats.reconcile(owners, 4, 0);
        assertTrue(t4.changed);
        assertNull(seats.host());

        UUID p4 = UUID.randomUUID();
        owners[0] = p4;
        seats.recordJoin(p4);
        assertTrue(seats.reconcile(owners, 4, 0).changed);
        assertEquals(p4, seats.host());
    }

    @Test
    void seatPermissionsMenuStateMachineAndDataIntegrity() {
        CardSeats seats = new CardSeats();
        UUID[] owners = new UUID[8];
        UUID[] maids = new UUID[8];
        UUID host = UUID.randomUUID();
        UUID guest = UUID.randomUUID();
        UUID maidA = UUID.randomUUID();
        UUID maidB = UUID.randomUUID();
        UUID keeper = UUID.randomUUID();
        owners[0] = host;
        owners[1] = guest;
        maids[2] = maidA;
        maids[3] = maidB;
        seats.recordJoin(host);
        seats.recordJoin(guest);
        seats.reconcile(owners, 6, 0);

        // Non-host can move to empty seat, cannot move onto occupied seat or move another occupant.
        assertEquals(CardSeats.OpResult.MOVED,
                seats.validate(guest, 1, false, 6, 1, 4, owners, maids));
        assertEquals(CardSeats.OpResult.REJECT_OCCUPIED,
                seats.validate(guest, 1, false, 6, 1, 0, owners, maids));
        assertEquals(CardSeats.OpResult.REJECT_OCCUPIED,
                seats.validate(guest, 1, false, 6, 1, 2, owners, maids));
        assertEquals(CardSeats.OpResult.REJECT_NOT_HOST,
                seats.validate(guest, 1, false, 6, 2, 4, owners, maids));

        // Playing blocks all seat operations.
        assertEquals(CardSeats.OpResult.REJECT_PLAYING,
                seats.validate(host, 0, true, 6, 0, 4, owners, maids));

        // Host supports: self -> empty, human <-> human, human <-> maid, maid <-> maid, maid -> empty.
        assertEquals(CardSeats.OpResult.MOVED,
                seats.validate(host, 0, false, 6, 0, 4, owners, maids));
        assertEquals(CardSeats.OpResult.SWAPPED,
                seats.validate(host, 0, false, 6, 0, 1, owners, maids));
        assertEquals(CardSeats.OpResult.SWAPPED,
                seats.validate(host, 0, false, 6, 1, 2, owners, maids));
        assertEquals(CardSeats.OpResult.SWAPPED,
                seats.validate(host, 0, false, 6, 2, 3, owners, maids));
        assertEquals(CardSeats.OpResult.MOVED,
                seats.validate(host, 0, false, 6, 2, 5, owners, maids));

        // CardSeatMenu UI state machine: non-host & host flows, ESC layered cancel, click interception.
        CardSeatMenu menu = new CardSeatMenu();
        boolean[] occ = {true, true, true, true, false, false};
        CardSettingsMenu.Rect panel = new CardSettingsMenu.Rect(10, 10, CardSeatMenu.PANEL_WIDTH, 160);
        assertTrue(menu.toggle(true));
        panel = menu.panelRect(10, 10, 400, 300, 6);

        // Non-host clicking occupied seat -> DENIED_OCCUPIED, menu stays open.
        CardSettingsMenu.Rect r0 = menu.rowRect(panel, 6, 0);
        assertEquals(CardSeatMenu.Outcome.DENIED_OCCUPIED,
                menu.handleClick(r0.x + 5, r0.y + 4, 0, panel, null, 6, 1, false, false, occ).outcome);
        assertTrue(menu.isOpen());

        // Non-host clicking empty seat 4 -> MOVE_OR_SWAP(1 -> 4).
        CardSettingsMenu.Rect r4 = menu.rowRect(panel, 6, 4);
        CardSeatMenu.Action guestMove = menu.handleClick(
                r4.x + 5, r4.y + 4, 0, panel, null, 6, 1, false, false, occ);
        assertEquals(CardSeatMenu.Outcome.MOVE_OR_SWAP, guestMove.outcome);
        assertEquals(1, guestMove.fromSeat);
        assertEquals(4, guestMove.toSeat);

        // Host clicking empty seat 5 directly -> MOVE_OR_SWAP(0 -> 5).
        CardSettingsMenu.Rect r5 = menu.rowRect(panel, 6, 5);
        CardSeatMenu.Action hostDirect = menu.handleClick(
                r5.x + 5, r5.y + 4, 0, panel, null, 6, 0, true, false, occ);
        assertEquals(CardSeatMenu.Outcome.MOVE_OR_SWAP, hostDirect.outcome);
        assertEquals(0, hostDirect.fromSeat);
        assertEquals(5, hostDirect.toSeat);

        // Host clicking occupied seat 2 -> SELECT_SOURCE(2); ESC cancels selection first, second ESC closes menu.
        CardSettingsMenu.Rect r2 = menu.rowRect(panel, 6, 2);
        assertEquals(CardSeatMenu.Outcome.SELECT_SOURCE,
                menu.handleClick(r2.x + 5, r2.y + 4, 0, panel, null, 6, 0, true, false, occ).outcome);
        assertEquals(2, menu.selectedSeat());
        assertTrue(menu.onEscape());
        assertTrue(menu.isOpen());
        assertEquals(-1, menu.selectedSeat());
        assertTrue(menu.onEscape());
        assertFalse(menu.isOpen());

        // Host selects seat 2, clicks seat 2 again -> CLEAR_SOURCE; selects seat 2, clicks seat 3 -> MOVE_OR_SWAP(2, 3).
        assertTrue(menu.toggle(true));
        panel = menu.panelRect(10, 10, 400, 300, 6);
        r2 = menu.rowRect(panel, 6, 2);
        CardSettingsMenu.Rect r3 = menu.rowRect(panel, 6, 3);
        assertEquals(CardSeatMenu.Outcome.SELECT_SOURCE,
                menu.handleClick(r2.x + 5, r2.y + 4, 0, panel, null, 6, 0, true, false, occ).outcome);
        assertEquals(CardSeatMenu.Outcome.CLEAR_SOURCE,
                menu.handleClick(r2.x + 5, r2.y + 4, 0, panel, null, 6, 0, true, false, occ).outcome);
        assertEquals(CardSeatMenu.Outcome.SELECT_SOURCE,
                menu.handleClick(r2.x + 5, r2.y + 4, 0, panel, null, 6, 0, true, false, occ).outcome);
        CardSeatMenu.Action swap = menu.handleClick(
                r3.x + 5, r3.y + 4, 0, panel, null, 6, 0, true, false, occ);
        assertEquals(CardSeatMenu.Outcome.MOVE_OR_SWAP, swap.outcome);
        assertEquals(2, swap.fromSeat);
        assertEquals(3, swap.toSeat);

        // Persistent bindings, ready bitmask, and vault integrity across swaps.
        CardBindings bindings = new CardBindings();
        assertTrue(bindings.bind(BlockPos.ORIGIN, 2, maidA, keeper));
        assertTrue(bindings.bind(BlockPos.ORIGIN, 3, maidB, keeper));
        CardVault vault = new CardVault();
        assertTrue(vault.deposit(host, 8, 6));
        assertTrue(vault.deposit(guest, 8, 6));

        int ready = (1 << 0); // host ready at seat 0
        CardSeats.swap(owners, 0, 2);
        CardSeats.swap(maids, 0, 2);
        ready = CardSeats.swapBits(ready, 0, 2);
        bindings.swapSeats(BlockPos.ORIGIN, 0, 2);

        assertEquals(maidA, maids[0]);
        assertEquals(host, owners[2]);
        assertEquals(1 << 2, ready);
        assertFalse(seats.reconcile(owners, 6, 0).changed);
        assertEquals(host, seats.host());
        assertEquals(8, vault.amount(host));
        assertEquals(8, vault.amount(guest));

        CardBindings reloaded = CardBindings.read(bindings.writeNbt(new NbtCompound(), null), null);
        UUID[] mirror = new UUID[8];
        reloaded.refresh(BlockPos.ORIGIN, mirror, 6);
        assertEquals(maidA, mirror[0]);
        assertEquals(maidB, mirror[3]);
        assertNull(mirror[2]);
    }

    @Test
    void hostSeatRemovalMenuPermissionsVaultRefundAndMaidUnbind() {
        CardSeats seats = new CardSeats();
        UUID[] owners = new UUID[8];
        UUID[] maids = new UUID[8];
        UUID host = UUID.randomUUID();
        UUID guest = UUID.randomUUID();
        UUID maid = UUID.randomUUID();
        UUID keeper = UUID.randomUUID();
        owners[0] = host;
        owners[1] = guest;
        maids[2] = maid;
        seats.recordJoin(host);
        seats.recordJoin(guest);
        seats.reconcile(owners, 4, 0);

        // Server-side validation: non-host, playing, empty, self, unseated all rejected.
        assertEquals(CardSeats.RemoveResult.REJECT_NOT_HOST,
                seats.validateRemove(guest, 1, false, 4, 2, owners, maids));
        assertEquals(CardSeats.RemoveResult.REJECT_PLAYING,
                seats.validateRemove(host, 0, true, 4, 1, owners, maids));
        assertEquals(CardSeats.RemoveResult.REJECT_SELF,
                seats.validateRemove(host, 0, false, 4, 0, owners, maids));
        assertEquals(CardSeats.RemoveResult.REJECT_EMPTY,
                seats.validateRemove(host, 0, false, 4, 3, owners, maids));
        assertEquals(CardSeats.RemoveResult.REJECT_NOT_SEATED,
                seats.validateRemove(UUID.randomUUID(), -1, false, 4, 1, owners, maids));
        assertEquals(CardSeats.RemoveResult.REMOVED,
                seats.validateRemove(host, 0, false, 4, 1, owners, maids));
        assertEquals(CardSeats.RemoveResult.REMOVED,
                seats.validateRemove(host, 0, false, 4, 2, owners, maids));

        // CardSeatMenu footer button & anti-misclick checks.
        CardSeatMenu menu = new CardSeatMenu();
        boolean[] occ = {true, true, true, false};
        assertTrue(menu.toggle(true));
        CardSettingsMenu.Rect hostPanel = menu.panelRect(20, 20, 400, 300, 4, true);
        CardSettingsMenu.Rect guestPanel = menu.panelRect(20, 20, 400, 300, 4, false);
        assertEquals(guestPanel.h + CardSeatMenu.FOOTER_HEIGHT, hostPanel.h);

        CardSettingsMenu.Rect removeBtn = menu.removeButtonRect(hostPanel, 4, true);
        // No selection -> button disabled, click stays inside without emitting REMOVE_SEAT.
        assertFalse(menu.canRemove(4, 0, true, false, occ));
        assertEquals(CardSeatMenu.Outcome.CONSUMED_INSIDE,
                menu.handleClick(removeBtn.x + 10, removeBtn.y + 4, 0, hostPanel, null, 4, 0, true, false, occ).outcome);

        // Selecting host's own seat -> still disabled!
        CardSettingsMenu.Rect r0 = menu.rowRect(hostPanel, 4, 0);
        assertEquals(CardSeatMenu.Outcome.SELECT_SOURCE,
                menu.handleClick(r0.x + 5, r0.y + 4, 0, hostPanel, null, 4, 0, true, false, occ).outcome);
        assertFalse(menu.canRemove(4, 0, true, false, occ));
        assertEquals(CardSeatMenu.Outcome.CONSUMED_INSIDE,
                menu.handleClick(removeBtn.x + 10, removeBtn.y + 4, 0, hostPanel, null, 4, 0, true, false, occ).outcome);

        // Clear selection first, then select guest (seat 1) -> remove enabled and emits REMOVE_SEAT(1), clearing selection.
        assertEquals(CardSeatMenu.Outcome.CLEAR_SOURCE,
                menu.handleClick(r0.x + 5, r0.y + 4, 0, hostPanel, null, 4, 0, true, false, occ).outcome);
        CardSettingsMenu.Rect r1 = menu.rowRect(hostPanel, 4, 1);
        assertEquals(CardSeatMenu.Outcome.SELECT_SOURCE,
                menu.handleClick(r1.x + 5, r1.y + 4, 0, hostPanel, null, 4, 0, true, false, occ).outcome);
        assertTrue(menu.canRemove(4, 0, true, false, occ));
        CardSeatMenu.Action kickGuest = menu.handleClick(
                removeBtn.x + 10, removeBtn.y + 4, 0, hostPanel, null, 4, 0, true, false, occ);
        assertEquals(CardSeatMenu.Outcome.REMOVE_SEAT, kickGuest.outcome);
        assertEquals(1, kickGuest.fromSeat);
        assertEquals(-1, menu.selectedSeat());

        // Vault single-player lobby refund leaves host deposit intact; blocked once round starts.
        CardVault vault = new CardVault();
        assertTrue(vault.deposit(host, 8, 4));
        assertTrue(vault.deposit(guest, 8, 4));
        assertEquals(8, vault.refundOne(guest));
        assertEquals(0, vault.refundOne(guest));
        assertEquals(8, vault.amount(host));
        assertTrue(vault.start(1));
        assertEquals(0, vault.refundOne(host));

        // Maid unbind removes maid from CardBindings persistently.
        CardBindings bindings = new CardBindings();
        assertTrue(bindings.bind(BlockPos.ORIGIN, 2, maid, keeper));
        bindings.remove(BlockPos.ORIGIN, maid);
        CardBindings reloadedBindings = CardBindings.read(bindings.writeNbt(new NbtCompound(), null), null);
        UUID[] mirrorAfter = new UUID[8];
        reloadedBindings.refresh(BlockPos.ORIGIN, mirrorAfter, 4);
        assertNull(mirrorAfter[2]);
    }
}
