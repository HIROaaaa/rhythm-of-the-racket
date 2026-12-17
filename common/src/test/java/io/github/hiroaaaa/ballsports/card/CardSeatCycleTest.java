package io.github.hiroaaaa.ballsports.card;

import java.util.Map;
import java.util.Random;
import java.util.UUID;
import io.github.hiroaaaa.ballsports.core.util.TableSeatPicker;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import static org.junit.jupiter.api.Assertions.*;
import static io.github.hiroaaaa.ballsports.card.CardRules.Game.*;

/**
 * Seat binding cycle shared by every card game: right-click an empty chair, sit, press Shift to
 * stand, then right-click the same chair again. All six modes must release the chair completely so
 * the next right-click resolves to SIT instead of running into a leftover occupant.
 */
class CardSeatCycleTest {
    private static final double AMBIGUITY_RADIUS = 0.35D;

    /** Mirrors CardTableBlockEntity.chair(index, 0) for a settled layout. */
    private static double chairX(CardRules rules, int seat) {
        CardLayout layout = rules.layout();
        double angle = layout.angle(seat, rules.seats());
        double radius = layout.radius(angle) + 0.56D;
        return radius * Math.sin(angle);
    }

    private static double chairZ(CardRules rules, int seat) {
        CardLayout layout = rules.layout();
        double angle = layout.angle(seat, rules.seats());
        double radius = layout.radius(angle) + 0.56D;
        return -radius * Math.cos(angle);
    }

    private static TableSeatPicker.Result click(CardRules rules, UUID[] owners, UUID[] maids, int seat) {
        int count = rules.seats();
        double[] sx = new double[count];
        double[] sz = new double[count];
        boolean[] occupied = new boolean[count];
        for (int i = 0; i < count; i++) {
            sx[i] = chairX(rules, i);
            sz[i] = chairZ(rules, i);
            occupied[i] = owners[i] != null || maids[i] != null;
        }
        double hitX = sx[seat];
        double hitZ = sz[seat];
        return TableSeatPicker.pickByHitPosition(hitX, hitZ, 0.0D, 0.0D,
                hitX, hitZ, sx, sz, occupied, AMBIGUITY_RADIUS);
    }

    private static CardRules rulesOf(CardRules.Game game, int seats) {
        CardRules rules = new CardRules();
        rules.selectGame(game);
        rules.resize(seats);
        return rules;
    }

    @ParameterizedTest @EnumSource(CardRules.Game.class)
    void sitStandAndSitAgainReleasesTheChair(CardRules.Game game) {
        for (int seats = game.min; seats <= game.max; seats++) {
            if (!game.accepts(seats)) continue;
            CardRules rules = rulesOf(game, seats);
            UUID[] owners = new UUID[8];
            UUID[] maids = new UUID[8];
            UUID player = UUID.randomUUID();
            for (int seat = 0; seat < seats; seat++) {
                // 1. An empty chair always resolves to SIT on that exact seat.
                TableSeatPicker.Result free = click(rules, owners, maids, seat);
                assertEquals(TableSeatPicker.Status.SIT, free.status, game + " seats=" + seats);
                assertEquals(seat, free.seatIndex, game + " seats=" + seats);

                // 2. Taking the chair blocks a second right-click on the same side.
                owners[seat] = player;
                assertEquals(seat, CardSeats.seatOf(player, owners, maids, seats));
                assertEquals(TableSeatPicker.Status.OCCUPIED,
                        click(rules, owners, maids, seat).status, game + " seats=" + seats);

                // 3. Standing up drops the binding: no ghost occupant survives the dismount.
                owners[seat] = null;
                assertEquals(-1, CardSeats.seatOf(player, owners, maids, seats));
                assertEquals(0, CardSeats.countSeatedHumans(owners, seats));

                // 4. The released chair is immediately available again.
                TableSeatPicker.Result again = click(rules, owners, maids, seat);
                assertEquals(TableSeatPicker.Status.SIT, again.status, game + " seats=" + seats);
                assertEquals(seat, again.seatIndex, game + " seats=" + seats);
            }
        }
    }

    @ParameterizedTest @EnumSource(CardRules.Game.class)
    void dismountAlsoReleasesHostAndReadyBits(CardRules.Game game) {
        CardRules rules = rulesOf(game, game.min);
        int seats = rules.seats();
        UUID[] owners = new UUID[8];
        UUID[] maids = new UUID[8];
        UUID player = UUID.randomUUID();
        CardSeats state = new CardSeats();
        owners[seats - 1] = player;
        state.recordJoin(player);
        assertTrue(state.reconcile(owners, seats, 0).changed);
        assertTrue(state.isHost(player));

        owners[seats - 1] = null;
        CardSeats.Transfer transfer = state.reconcile(owners, seats, 0);
        assertNull(state.host());
        assertTrue(transfer.changed, game + " keeps no host after the last human stands up");
        assertTrue(CardSeats.countSeatedHumans(owners, seats) == 0);
    }

    @Test void maidSeatsResolveButStayOwnedByTheirColumn() {
        UUID player = UUID.randomUUID();
        UUID maid = UUID.randomUUID();
        UUID[] owners = new UUID[8];
        UUID[] maids = new UUID[8];
        owners[1] = player;
        maids[3] = maid;
        assertEquals(1, CardSeats.seatOf(player, owners, maids, 4));
        assertEquals(3, CardSeats.seatOf(maid, owners, maids, 4));
        assertEquals(-1, CardSeats.seatOf(UUID.randomUUID(), owners, maids, 4));
        assertEquals(-1, CardSeats.seatOf(null, owners, maids, 4));
        // A maid seat is not a human seat: only owners[] blocks a right-click.
        assertEquals(1, CardSeats.countSeatedHumans(owners, 4));
        assertEquals(1, CardSeats.countSeatedMaids(owners, maids, 4));
    }

    @Test void everyModeUsesASeatCountItAccepts() {
        for (CardRules.Game game : CardRules.Game.values()) {
            CardRules rules = new CardRules();
            rules.selectGame(game);
            assertTrue(game.accepts(rules.seats()), game + " default seat count must be legal");
            for (int seats = 1; seats <= 8; seats++) {
                if (!game.accepts(seats)) continue;
                assertEquals(seats, rulesOf(game, seats).seats());
            }
        }
    }

    @ParameterizedTest @EnumSource(CardRules.Game.class)
    void forceEndWithOneToFiveMaidsAllowsHumanRejoinAcrossAllSeatCounts(CardRules.Game game) {
        int[] targetSeats = {2, 3, 4, 6};
        for (int seats : targetSeats) {
            if (!game.accepts(seats)) continue;
            CardRules rules = rulesOf(game, seats);
            UUID[] owners = new UUID[8];
            UUID[] maids = new UUID[8];
            CardSeats seatState = new CardSeats();
            UUID human = UUID.randomUUID();

            // 1. Human joins seat 0
            TableSeatPicker.Result joinPick = resolveTableClick(rules, owners, maids, 0.0D, 0.0D,
                    chairX(rules, 0), chairZ(rules, 0));
            assertEquals(TableSeatPicker.Status.SIT, joinPick.status, game + " seats=" + seats);
            owners[joinPick.seatIndex] = human;
            seatState.recordJoin(human);
            seatState.reconcile(owners, seats, 0);

            // 2. Bind 1..(seats-1) maids in remaining seats
            for (int m = 1; m < seats; m++) {
                maids[m] = UUID.randomUUID();
            }
            assertEquals(0, CardSeats.countEmptySeats(owners, maids, seats));
            assertFalse(CardSeats.isFullAllMaids(rules, owners, maids));

            // 3. Start round with 1 human + (seats - 1) maids
            int[] stacks = new int[seats];
            java.util.Arrays.fill(stacks, 64);
            CardRound round = CardRound.create(rules, new Random(17L + seats), 0, stacks);
            CardVault vault = new CardVault();
            assertTrue(vault.start(0));
            assertFalse(round.done());

            // 4. Force end (mirrors CardTableBlockEntity.stopTable(false) + CardVault.interrupt)
            Map<UUID, Integer> claims = vault.interrupt(new CardBindings(), 100L, owners);
            assertTrue(claims.isEmpty());
            seatState.clear();
            assertNull(seatState.host());
            assertFalse(vault.playing());
            assertFalse(vault.locked());

            // Maids remain cleanly bound; human seat 0 is completely clear (no ghost owner)
            assertEquals(0, CardSeats.countSeatedHumans(owners, seats));
            assertEquals(seats - 1, CardSeats.countSeatedMaids(owners, maids, seats));
            assertEquals(1, CardSeats.countEmptySeats(owners, maids, seats));
            for (int m = 1; m < seats; m++) {
                assertNotNull(maids[m], game + " maid seat " + m + " must stay bound");
            }
            assertNull(owners[0]);

            // Crucial invariant: even on 3+ seats where canStartAllMaids() is true (maids >= min),
            // emptySeatCount > 0 means isFullAllMaids() MUST be false so normal RClick seats the human.
            assertFalse(CardSeats.isFullAllMaids(rules, owners, maids),
                    game + " seats=" + seats + " has open seat 0 and must not hijack RClick as full-all-maids");

            // 5. Normal RClick on tabletop (even near a maid chair!) or on empty chair 0 re-seats human
            TableSeatPicker.Result centerClick = resolveTableClick(rules, owners, maids, 0.0D, 0.0D,
                    chairX(rules, 0), chairZ(rules, 0));
            assertEquals(TableSeatPicker.Status.SIT, centerClick.status, game + " seats=" + seats);
            assertEquals(0, centerClick.seatIndex);

            TableSeatPicker.Result nearMaidRimClick = resolveTableClick(rules, owners, maids,
                    chairX(rules, 1) * 0.45D, chairZ(rules, 1) * 0.45D,
                    chairX(rules, 0), chairZ(rules, 0));
            assertEquals(TableSeatPicker.Status.SIT, nearMaidRimClick.status,
                    game + " seats=" + seats + " tabletop click must fall back to vacant seat 0");
            assertEquals(0, nearMaidRimClick.seatIndex);

            owners[0] = human;
            seatState.recordJoin(human);
            seatState.reconcile(owners, seats, 0);
            assertTrue(seatState.isHost(human));

            // 6. Full all-maids (0 empty seats, 0 humans) triggers full-all-maid spectator mode
            owners[0] = null;
            maids[0] = UUID.randomUUID();
            assertEquals(0, CardSeats.countEmptySeats(owners, maids, seats));
            assertTrue(CardSeats.isFullAllMaids(rules, owners, maids));
        }
    }

    private static TableSeatPicker.Result resolveTableClick(CardRules rules, UUID[] owners, UUID[] maids,
                                                            double hitX, double hitZ,
                                                            double playerX, double playerZ) {
        int count = rules.seats();
        double[] sx = new double[count];
        double[] sz = new double[count];
        boolean[] occupied = new boolean[count];
        for (int i = 0; i < count; i++) {
            sx[i] = chairX(rules, i);
            sz[i] = chairZ(rules, i);
            occupied[i] = owners[i] != null || maids[i] != null;
        }
        return CardSeats.resolveJoinSeat(hitX, hitZ, 0.0D, 0.0D,
                playerX, playerZ, sx, sz, occupied, AMBIGUITY_RADIUS);
    }
}
