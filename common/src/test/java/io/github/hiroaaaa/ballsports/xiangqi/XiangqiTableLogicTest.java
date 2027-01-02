package io.github.hiroaaaa.ballsports.xiangqi;

import io.github.hiroaaaa.ballsports.core.util.TablePartOffset;
import net.minecraft.util.math.BlockPos;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiBoard;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiMoveEvent;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiPiece;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiPieceType;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiRules;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiSide;
import io.github.hiroaaaa.ballsports.xiangqi.world.XiangqiSeats;
import io.github.hiroaaaa.ballsports.xiangqi.world.XiangqiVault;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

public class XiangqiTableLogicTest {
    @Test void centerAndEveryRimOffsetShareMiningProtection() {
        BlockPos center = new BlockPos(16, 64, -16);
        XiangqiVault vault = new XiangqiVault();
        assertTrue(vault.deposit(UUID.randomUUID(), 2));
        assertTrue(vault.start(1));
        Map<BlockPos, XiangqiVault> tables = java.util.Collections.singletonMap(center, vault);
        for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) {
            BlockPos pos = center.add(x, 0, z);
            BlockPos anchor = pos.equals(center) ? pos : TablePartOffset.center(pos,
                    x + 1, z + 1);
            assertTrue(tables.get(anchor).blocksMining(false));
            assertFalse(tables.get(anchor).blocksMining(true));
        }
        assertTrue(vault.refund().isEmpty());
    }


    @Test
    void lobbyAndLiveRemovalAcrossReload() {
        UUID id = UUID.randomUUID();
        XiangqiVault vault = new XiangqiVault();
        assertTrue(vault.deposit(id, 4));
        assertFalse(vault.blocksMining(false));
        assertEquals(4, vault.refund().get(id));
        assertTrue(vault.refund().isEmpty());
        assertTrue(vault.deposit(id, 4));
        assertTrue(vault.start(1));
        net.minecraft.nbt.NbtCompound saved = new net.minecraft.nbt.NbtCompound();
        vault.write(saved);
        vault = new XiangqiVault();
        vault.read(saved);
        assertTrue(vault.blocksMining(false));
        assertFalse(vault.blocksMining(true));
        assertEquals(0, vault.refundOne(id));
        assertTrue(vault.refund().isEmpty());
        assertFalse(vault.locked());
        assertTrue(vault.deposit(id, 4));
        assertTrue(vault.start(1));
        assertTrue(vault.finish(new UUID[]{id, null}, XiangqiSide.BLACK).isEmpty());
    }

    @Test
    void hostAssignmentTransferSwapAndRemoveValidation() {
        XiangqiSeats seats = new XiangqiSeats();
        UUID p1 = UUID.randomUUID();
        UUID p2 = UUID.randomUUID();
        UUID maid = UUID.randomUUID();
        UUID[] owners = new UUID[]{p1, p2};
        UUID[] maids = new UUID[2];

        seats.recordJoin(0, p1);
        seats.recordJoin(1, p2);
        XiangqiSeats.Transfer init = seats.reconcile(owners, 0);
        assertEquals(p1, init.current);
        assertTrue(seats.isHost(p1));
        assertFalse(seats.isHost(p2));

        // Leave seat 0 -> host transfers to seat 1 (p2)
        owners[0] = null;
        XiangqiSeats.Transfer xfer = seats.reconcile(owners, 0);
        assertTrue(xfer.changed);
        assertEquals(p2, xfer.current);

        // Seat swap & move checks
        owners[0] = p1;
        maids[1] = maid;
        owners[1] = null;
        seats.setHost(p1);
        assertEquals(XiangqiSeats.OpResult.REJECT_PLAYING, seats.validateSwap(p1, 0, true, 0, 1, owners, maids));
        assertEquals(XiangqiSeats.OpResult.SWAPPED, seats.validateSwap(p1, 0, false, 0, 1, owners, maids));

        // Remove validation (host only, not self, not while playing)
        assertEquals(XiangqiSeats.RemoveResult.REJECT_SELF, seats.validateRemove(p1, 0, false, 0, owners, maids));
        assertEquals(XiangqiSeats.RemoveResult.REJECT_NOT_HOST, seats.validateRemove(p2, -1, false, 1, owners, maids));
        assertEquals(XiangqiSeats.RemoveResult.REMOVED, seats.validateRemove(p1, 0, false, 1, owners, maids));
    }

    @Test
    void antiDupeEscrowPaysWinnerRefundsDrawAndPreventsMaidMinting() {
        assertTrue(XiangqiVault.safe("minecraft:emerald", false));
        assertFalse(XiangqiVault.safe("minecraft:emerald", true));
        assertFalse(XiangqiVault.safe("minecraft:nether_star", false));

        UUID p1 = UUID.randomUUID();
        UUID p2 = UUID.randomUUID();
        UUID[] owners = new UUID[]{p1, p2};

        // 2-human win pot
        XiangqiVault pvp = new XiangqiVault();
        assertTrue(pvp.deposit(p1, 4));
        assertFalse(pvp.deposit(p1, 4)); // duplicate deposit rejected
        assertFalse(pvp.deposit(p2, 2)); // mismatched stake rejected
        assertTrue(pvp.deposit(p2, 4));
        assertTrue(pvp.start(2));
        Map<UUID, Integer> winClaims = pvp.finish(owners, XiangqiSide.RED);
        assertEquals(8, winClaims.get(p1).intValue());
        assertEquals(0, winClaims.get(p2).intValue());
        assertFalse(pvp.locked());

        // Draw refunds exact principal
        XiangqiVault drawVault = new XiangqiVault();
        assertTrue(drawVault.deposit(p1, 3));
        assertTrue(drawVault.deposit(p2, 3));
        assertTrue(drawVault.start(2));
        Map<UUID, Integer> drawClaims = drawVault.finish(owners, null);
        assertEquals(3, drawClaims.get(p1).intValue());
        assertEquals(3, drawClaims.get(p2).intValue());

        // Human vs Maid never mints extra items on human win
        XiangqiVault pve = new XiangqiVault();
        UUID[] pveOwners = new UUID[]{p1, null};
        assertTrue(pve.deposit(p1, 5));
        assertTrue(pve.start(1));
        Map<UUID, Integer> pveClaims = pve.finish(pveOwners, XiangqiSide.RED);
        assertEquals(5, pveClaims.get(p1).intValue());

        // Lobby kick refundOne
        XiangqiVault lobby = new XiangqiVault();
        assertTrue(lobby.deposit(p1, 6));
        assertEquals(6, lobby.refundOne(p1));
        assertFalse(lobby.contains(p1));
    }

    @Test
    void moveEventClassifiesMajorAndCannonCapturesCorrectly() {
        XiangqiRules rules = new XiangqiRules();
        XiangqiBoard b = new XiangqiBoard();
        b.clear();
        b.setPiece(4, 0, XiangqiPiece.of(XiangqiSide.RED, XiangqiPieceType.GENERAL));
        b.setPiece(3, 9, XiangqiPiece.of(XiangqiSide.BLACK, XiangqiPieceType.GENERAL));
        b.setPiece(2, 2, XiangqiPiece.of(XiangqiSide.RED, XiangqiPieceType.CHARIOT));
        b.setPiece(2, 6, XiangqiPiece.of(XiangqiSide.BLACK, XiangqiPieceType.HORSE));
        b.setTurn(XiangqiSide.RED);
        b.recomputeHash();

        XiangqiMoveEvent ev = b.applyMove(2, 2, 2, 6, false, rules);
        assertNotNull(ev);
        assertTrue(ev.hasTag(XiangqiMoveEvent.Type.CAPTURE));
        assertTrue(ev.hasTag(XiangqiMoveEvent.Type.CAPTURE_MAJOR));
        assertFalse(ev.hasTag(XiangqiMoveEvent.Type.CANNON_CAPTURE));
    }
}
