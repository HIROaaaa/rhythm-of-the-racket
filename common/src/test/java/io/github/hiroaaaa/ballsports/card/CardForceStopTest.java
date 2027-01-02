package io.github.hiroaaaa.ballsports.card;

import io.github.hiroaaaa.ballsports.core.util.TableSeatPicker;
import java.util.*;
import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import static org.junit.jupiter.api.Assertions.*;

class CardForceStopTest {
    @ParameterizedTest @EnumSource(value=CardRules.Game.class,mode=EnumSource.Mode.EXCLUDE,names={"AEROPLANE","MONOPOLY","STARLIGHT","SPIRIT_FOLIOS"})
    void interruptAndRestart(CardRules.Game game) {
        CardRules rules = new CardRules();
        rules.selectGame(game);
        for (int count : new int[]{2,3,4,5,6}) {
            if (!game.accepts(count)) {
                assertThrows(IllegalArgumentException.class, () -> rules.resize(count));
                continue;
            }
            rules.resize(count);
            for (int maids = 0; maids <= count; maids++) {
                for (int flags = 0; flags < 8; flags++) {
                    boolean spectator = (flags & 1) != 0;
                    if (!spectator && maids == count) continue;
                    cycle(rules, maids, spectator, (flags & 2) != 0, (flags & 4) != 0);
                }
            }
        }
    }

    private void cycle(CardRules rules, int maidCount, boolean spectator, boolean wager, boolean gui) {
        int n = rules.seats(), humans = n - maidCount;
        if (rules.wagering() != wager) rules.cycle(6);
        UUID[] owners = new UUID[8], maids = new UUID[8];
        CardBindings bindings = new CardBindings();
        CardSeats seats = new CardSeats();
        CardVault vault = new CardVault();
        UUID actor = UUID.randomUUID();
        Set<UUID> riding = new HashSet<>(), bound = new HashSet<>();
        int[] stacks = new int[n];
        Arrays.fill(stacks, 64);
        double[] x = new double[n], z = new double[n];
        for (int i = 0; i < n; i++) {
            UUID id = !spectator && i == 0 ? actor : UUID.randomUUID();
            riding.add(id);
            double angle = rules.layout().angle(i, n);
            double radius = rules.layout().radius(angle) + .56;
            x[i] = radius * Math.sin(angle);
            z[i] = -radius * Math.cos(angle);
            if (i < humans) {
                owners[i] = id;
                seats.recordJoin(id);
                if (wager) assertTrue(vault.deposit(id, 12, n));
            } else {
                assertTrue(bindings.bind(BlockPos.ORIGIN, i, id, actor));
                bound.add(id);
            }
        }
        bindings.refresh(BlockPos.ORIGIN, maids, n);
        seats.reconcile(owners, n, 0);
        assertEquals(humans == 0, CardSeats.isFullAllMaids(rules, owners, maids));
        assertTrue(vault.start(wager ? humans : 0));
        assertNotNull(CardRound.create(rules, new Random(17), 0, stacks));
        assertTrue(seats.canStop(actor, spectator ? -1 : 0, vault.playing(), owners, n, spectator && humans > 0));
        assertEquals(wager && humans > 0, vault.committed());
        seats.releaseAll(owners, maids, bindings, BlockPos.ORIGIN,
                i -> assertTrue(riding.remove(owners[i] == null ? maids[i] : owners[i])),
                id -> assertTrue(bound.remove(id)));
        assertTrue(vault.interrupt(bindings, 10, owners).isEmpty());
        assertTrue(vault.refund().isEmpty());
        assertFalse(vault.playing());
        assertFalse(vault.locked());
        assertNull(seats.host());
        assertTrue(riding.isEmpty() && bound.isEmpty());
        assertFalse(bindings.refresh(BlockPos.ORIGIN, maids, n));
        assertEquals(n, CardSeats.countEmptySeats(owners, maids, n));
        assertFalse(CardSeats.isFullAllMaids(rules, owners, maids));
        boolean[] occupied = new boolean[n];
        for (int i = 0; i < n; i++) {
            TableSeatPicker.Result pick = CardSeats.resolveJoinSeat(gui ? 0 : x[i], gui ? 0 : z[i],
                    0, 0, x[i], z[i], x, z, occupied, .35);
            assertEquals(TableSeatPicker.Status.SIT, pick.status);
            assertEquals(i, pick.seatIndex);
            occupied[i] = true;
            owners[i] = i == 0 ? actor : UUID.randomUUID();
            seats.recordJoin(owners[i]);
            if (wager) assertTrue(vault.deposit(owners[i], 12, n));
        }
        seats.reconcile(owners, n, 0);
        assertTrue(seats.isHost(actor));
        assertTrue(vault.start(wager ? n : 0));
        assertNotNull(CardRound.create(rules, new Random(21), 0, stacks));
    }

    @Test void populatedMaidTableWithOneVacancyAcceptsEveryHit() {
        CardRules rules = new CardRules();
        rules.selectGame(CardRules.Game.UNO);
        rules.resize(3);
        UUID[] owners = new UUID[8], maids = new UUID[8];
        maids[0] = UUID.randomUUID();
        maids[1] = UUID.randomUUID();
        assertTrue(CardSeats.canStartAllMaids(rules, owners, maids));
        assertFalse(CardSeats.isFullAllMaids(rules, owners, maids));
        for (int i = -20; i <= 20; i++) for (int j = -20; j <= 20; j++) {
            assertEquals(2, CardSeats.resolveJoinSeat(i*.1, j*.1, 0, 0, -2, 0,
                    new double[]{-2,0,2}, new double[]{0,2,0}, new boolean[]{true,true,false}, .35).seatIndex);
        }
    }
}
