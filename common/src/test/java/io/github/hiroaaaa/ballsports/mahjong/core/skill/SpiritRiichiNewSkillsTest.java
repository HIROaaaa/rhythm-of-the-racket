package io.github.hiroaaaa.ballsports.mahjong.core.skill;

import io.github.hiroaaaa.ballsports.mahjong.core.engine.MahjongGame;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.rules.RiichiRule;
import io.github.hiroaaaa.ballsports.mahjong.core.model.PlayerAction;
import io.github.hiroaaaa.ballsports.mahjong.core.model.PlayerHand;
import io.github.hiroaaaa.ballsports.mahjong.network.MahjongClientView;
import io.github.hiroaaaa.ballsports.mahjong.network.S2CMahjongTableSyncPacket;
import io.netty.buffer.Unpooled;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static io.github.hiroaaaa.ballsports.mahjong.core.skill.MahjongSkill.*;
import static org.junit.jupiter.api.Assertions.*;

class SpiritRiichiNewSkillsTest {
    private static void setHand(PlayerHand h, int[] closed, int drawn) {
        h.clear();
        for (int t : closed) h.addClosedTile(t);
        h.setDrawnTile(drawn);
    }

    @Test void skillPoolHasSixteenSkillsPlusRandom() {
        assertEquals(17, MahjongSkill.values().length);
        assertEquals(SPIRIT_SAFEGUARD, values()[15]);
        assertEquals(CELESTIAL_GLIMPSE, values()[16]);
    }

    @Test void safeguardWarningLimitAndShieldIntercept() {
        MahjongGame g = new MahjongGame(new RiichiRule(true));
        g.skills().select(0, SPIRIT_SAFEGUARD);
        for (int s = 1; s < 4; s++) g.skills().select(s, CLEAR_MIRROR);
        g.startRound(101L);
        g.applyAction(PlayerAction.draw(0));

        // Seat 1 is riichi waiting on 3-wan (id=2) with closed pinfu/tanyao-like hand:
        // 123m(0,1,2) wait on 3m? Build 345m 678m 123p 456p 1s waiting on 1s(18)... wait use clear yaku:
        // Riichi gives yaku! 234m(1,2,3) 567m(4,5,6) 234s(10,11,12) 567s(13,14,15) 1p(18) -> waits on 1p(18).
        setHand(g.getHand(1), new int[]{1, 2, 3, 4, 5, 6, 10, 11, 12, 13, 14, 15, 18}, -1);
        g.setRiichiForTest(1, true);
        // Seat 0 holds 1p(18) and safe tiles (e.g. east/south/west).
        setHand(g.getHand(0), new int[]{18, 27, 27, 27, 28, 28, 28, 29, 29, 29, 30, 30, 30}, 31);

        // Warning limit: at most 6 distinct turns per hand.
        for (int turn = 1; turn <= 6; turn++) {
            g.skills().onDiscardPhaseStart(0, turn);
            assertTrue((g.skills().dangerMask(0) & (1L << 18)) != 0L);
            assertEquals(turn, g.skills().safeguardWarningsUsed(0));
            assertEquals(6 - turn, g.skills().safeguardWarningsLeft(0));
        }
        // Same turn does not consume another charge.
        g.skills().onDiscardPhaseStart(0, 6);
        assertEquals(6, g.skills().safeguardWarningsUsed(0));
        assertTrue((g.skills().dangerMask(0) & (1L << 18)) != 0L);
        // 7th turn stops showing warning.
        g.skills().onDiscardPhaseStart(0, 7);
        assertEquals(0L, g.skills().dangerMask(0));
        assertEquals(0, g.skills().safeguardWarningsLeft(0));

        // Cannot activate while in riichi.
        g.setRiichiForTest(0, true);
        assertFalse(g.skills().available(0));
        g.setRiichiForTest(0, false);

        // Activate shield, discard dangerous 1p(18), opponent clicks HU -> intercepted!
        int scoreBefore = g.getScore(0);
        int potBefore = g.getPot();
        assertTrue(g.tryActivateSkill(0, -1, -1, -1));
        assertTrue(g.skills().safeguardActive(0));
        assertEquals(1, g.skills().charges(0));
        assertTrue(g.applyAction(PlayerAction.discard(0, 18)).isAccepted());
        assertTrue(g.applyAction(PlayerAction.hu(1)).isAccepted());

        assertEquals(scoreBefore - 500, g.getScore(0));
        assertEquals(potBefore + 500, g.getPot());
        assertTrue(g.isRiichiBanned(0));
        assertFalse(g.skills().safeguardActive(0));
        assertFalse(g.getRule().canDeclareRiichi(g, 0, 31));
        List<int[]> events = g.skills().drainEventDetails();
        assertTrue(events.stream().anyMatch(e -> e[0] == 0 && e[1] == MahjongSkillState.EVT_SAFEGUARD_BLOCKED));

        // Safe discard test in a fresh round: no penalty, no riichi ban.
        g.startRound(202L);
        g.applyAction(PlayerAction.draw(0));
        assertFalse(g.isRiichiBanned(0));
        assertEquals(2, g.skills().charges(0));
        int s2 = g.getScore(0);
        int p2 = g.getPot();
        setHand(g.getHand(0), new int[]{0, 1, 2, 3, 4, 5, 9, 10, 11, 18, 19, 20, 27}, 28);
        assertTrue(g.tryActivateSkill(0, -1, -1, -1));
        assertTrue(g.applyAction(PlayerAction.discard(0, 28)).isAccepted());
        assertEquals(s2, g.getScore(0));
        assertEquals(p2, g.getPot());
        assertFalse(g.isRiichiBanned(0));
        assertFalse(g.skills().safeguardActive(0));
    }

    @Test void celestialGlimpsePrivacyDurationAndTargetPriority() {
        MahjongGame g = new MahjongGame(new RiichiRule(true));
        g.skills().select(0, CELESTIAL_GLIMPSE);
        for (int s = 1; s < 4; s++) g.skills().select(s, CLEAR_MIRROR);
        g.startRound(303L);
        g.applyAction(PlayerAction.draw(0));

        // Seat 2 has highest score, but seat 3 just declared riichi -> prefers seat 3.
        g.addScore(2, 5000);
        g.setRiichiForTest(3, true);
        g.skills().onRiichiDeclared(3);

        assertTrue(g.tryActivateSkill(0, -1, -1, -1));
        assertEquals(2, g.skills().charges(0));
        assertEquals(3, g.skills().glimpseTarget(0));
        assertEquals(3, g.skills().glimpseTurnsLeft(0));
        List<Integer> handSample = g.skills().glimpseHandTiles(0);
        List<Integer> wallPeek = g.skills().glimpseWallTiles(0);
        assertEquals(6, handSample.size());
        assertEquals(4, wallPeek.size());
        assertEquals(g.skills().glimpseHandTiles(0), handSample); // fixed sample

        List<int[]> events = g.skills().drainEventDetails();
        assertTrue(events.stream().anyMatch(e -> e[0] == 0 && e[1] == MahjongSkillState.EVT_GLIMPSE && e[2] == 3));

        // Strict viewer-scoped privacy across packet codec round-trip.
        boolean[] occ = {true, true, true, true};
        String[] names = {"A", "B", "C", "D"};
        for (int viewer = -1; viewer < 4; viewer++) {
            PacketByteBuf buf = new PacketByteBuf(Unpooled.buffer());
            try {
                S2CMahjongTableSyncPacket.createForSeat(BlockPos.ORIGIN, g, viewer, 3, "NORMAL",
                        occ, occ, names, false).write(buf);
                MahjongClientView view = S2CMahjongTableSyncPacket.read(buf).getView();
                if (viewer == 0) {
                    assertEquals(g.skills().feedback(0), view.skillFeedback());
                    assertEquals(3, view.glimpseTarget());
                    assertEquals(3, view.glimpseTurnsLeft());
                    assertEquals(handSample, view.glimpseHandTiles());
                    assertEquals(wallPeek, view.glimpseWallTiles());
                } else {
                    assertEquals(0, view.skillFeedback());
                    assertEquals(-1, view.effectTile());
                    assertEquals(-1, view.glimpseTarget());
                    assertEquals(0, view.glimpseTurnsLeft());
                    assertTrue(view.glimpseHandTiles().isEmpty());
                    assertTrue(view.glimpseWallTiles().isEmpty());
                }
                assertEquals(0, buf.readableBytes());
            } finally {
                buf.release();
            }
        }

        // Expires after 3 discards by seat 0.
        g.skills().onAfterDiscard(0, 0);
        assertEquals(2, g.skills().glimpseTurnsLeft(0));
        g.skills().onAfterDiscard(0, 0);
        assertEquals(1, g.skills().glimpseTurnsLeft(0));
        assertEquals(3, g.skills().glimpseTarget(0));
        g.skills().onAfterDiscard(0, 0);
        assertEquals(0, g.skills().glimpseTurnsLeft(0));
        assertEquals(-1, g.skills().glimpseTarget(0));
        assertTrue(g.skills().glimpseHandTiles(0).isEmpty());
        assertTrue(g.skills().glimpseWallTiles(0).isEmpty());
    }
}
