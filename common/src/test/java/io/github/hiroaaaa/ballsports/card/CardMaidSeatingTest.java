package io.github.hiroaaaa.ballsports.card;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Pure-logic contract tests for Card Table maid seat binding, dismount/reload
 * re-seat reconciliation triggers, and clean seat release.
 */
class CardMaidSeatingTest {

    @Test
    void maidSeatReconciliationTriggersWhenBoundAliveUnmountedAndWithinReach() {
        UUID maidId = UUID.randomUUID();
        double reach = CardTableBlockEntity.SEAT_REACH;

        // Bound, alive, unmounted (e.g. just bound or post-reload), within reach -> must mount
        assertTrue(CardSeats.shouldMountBoundMaid(maidId, true, false, 0.0D, reach));
        assertTrue(CardSeats.shouldMountBoundMaid(maidId, true, false, 25.0D, reach));
        assertTrue(CardSeats.shouldMountBoundMaid(maidId, true, false, reach * reach, reach));

        // Already mounted on table -> no remount needed
        assertFalse(CardSeats.shouldMountBoundMaid(maidId, true, true, 0.0D, reach));

        // Out of reach -> do not yank distant maid
        assertFalse(CardSeats.shouldMountBoundMaid(maidId, true, false, (reach + 0.1D) * (reach + 0.1D), reach));

        // Unbound or dead/unloaded -> do not mount
        assertFalse(CardSeats.shouldMountBoundMaid(null, true, false, 0.0D, reach));
        assertFalse(CardSeats.shouldMountBoundMaid(maidId, false, false, 0.0D, reach));
        assertFalse(CardSeats.shouldMountBoundMaid(maidId, true, false, 0.0D, 0.0D));
    }

    @Test
    void unbindAndKickClearMaidSeatMetadataAndReadyBit() {
        UUID[] owners = new UUID[8];
        UUID[] maids = new UUID[8];
        int[] tiers = new int[8];
        String[] names = new String[8];
        int[] itemNet = new int[8];

        UUID host = UUID.randomUUID();
        UUID maid = UUID.randomUUID();
        owners[0] = host;
        maids[1] = maid;
        tiers[1] = 3;
        names[1] = "Sakuya";
        itemNet[1] = 4;
        int readyMask = (1 << 0) | (1 << 1);

        CardSeats seats = new CardSeats();
        seats.recordJoin(host);
        seats.reconcile(owners, 4, 0);

        // Host can kick bound maid before round starts
        assertEquals(CardSeats.RemoveResult.REMOVED,
                seats.validateRemove(host, 0, false, 4, 1, owners, maids));

        readyMask = CardSeats.clearMaidSeatSlot(maids, tiers, names, itemNet, readyMask, 1);
        assertNull(maids[1]);
        assertEquals(0, tiers[1]);
        assertEquals("", names[1]);
        assertEquals(0, itemNet[1]);
        assertEquals(1 << 0, readyMask);
        assertEquals(-1, CardSeats.seatOf(maid, owners, maids, 4));
    }

    @Test
    void maidSeatCanMoveOrSwapBeforeRoundAndBlocksDuringPlay() {
        UUID[] owners = new UUID[8];
        UUID[] maids = new UUID[8];
        UUID host = UUID.randomUUID();
        UUID maid = UUID.randomUUID();
        owners[0] = host;
        maids[2] = maid;

        CardSeats seats = new CardSeats();
        seats.recordJoin(host);
        seats.reconcile(owners, 4, 0);

        assertEquals(CardSeats.OpResult.MOVED,
                seats.validate(host, 0, false, 4, 2, 3, owners, maids));
        assertEquals(CardSeats.OpResult.SWAPPED,
                seats.validate(host, 0, false, 4, 2, 0, owners, maids));
        assertEquals(CardSeats.OpResult.REJECT_PLAYING,
                seats.validate(host, 0, true, 4, 2, 3, owners, maids));
    }
}
