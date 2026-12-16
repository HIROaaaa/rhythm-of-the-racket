package io.github.hiroaaaa.ballsports.card;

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
}
