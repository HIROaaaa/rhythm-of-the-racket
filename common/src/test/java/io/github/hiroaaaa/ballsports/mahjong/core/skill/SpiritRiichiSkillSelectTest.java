package io.github.hiroaaaa.ballsports.mahjong.core.skill;

import io.github.hiroaaaa.ballsports.mahjong.core.engine.GamePhase;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.MahjongGame;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.rules.RiichiRule;
import io.github.hiroaaaa.ballsports.mahjong.network.C2SMahjongActionPacket;
import io.github.hiroaaaa.ballsports.mahjong.network.MahjongClientView;
import io.github.hiroaaaa.ballsports.mahjong.network.S2CMahjongTableSyncPacket;
import io.netty.buffer.Unpooled;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Random;
import java.util.Set;

import static io.github.hiroaaaa.ballsports.mahjong.core.skill.MahjongSkill.*;
import static io.github.hiroaaaa.ballsports.mahjong.core.skill.MahjongSkillState.*;
import static org.junit.jupiter.api.Assertions.*;

class SpiritRiichiSkillSelectTest {
    private final MahjongGame game = new MahjongGame(new RiichiRule(true));
    private final MahjongSkillState skills = game.skills();
    private final Random random = new Random(9);
    private final boolean[] humans = {true, true, true, true};

    private void begin() {
        game.beginSkillSelect(humans, () -> game.startRound(123L));
        assertEquals(GamePhase.SKILL_SELECT, game.getPhase());
        assertEquals(600, skills.selectionTicks());
        assertEquals(0, skills.selectedMask());
        assertEquals(0, skills.readyMask());
        for (int s = 0; s < 4; s++) assertTrue(skills.handTiles(s).isEmpty());
    }

    private void dealt() {
        assertEquals(GamePhase.DRAW, game.getPhase());
        assertEquals(0, skills.selectionTicks());
        for (int s = 0; s < 4; s++) {
            assertEquals(13, skills.handTiles(s).size());
            assertNotEquals(RANDOM, skills.skill(s));
        }
        assertFalse(skills.chooseSkill(0, UNREADY));
    }

    @Test void readinessLocksAndLastConfirmationDealsImmediately() {
        begin();
        game.startRound(42L);
        assertEquals(GamePhase.SKILL_SELECT, game.getPhase());
        assertFalse(skills.chooseSkill(0, READY));
        assertFalse(skills.chooseSkill(-1, 1));
        assertFalse(skills.chooseSkill(0, 99));
        assertTrue(skills.chooseSkill(0, RANDOM.ordinal()));
        assertTrue(skills.chooseSkill(0, READY));
        assertFalse(skills.chooseSkill(0, ORBIT_SHIFT.ordinal()));
        assertTrue(skills.chooseSkill(0, UNREADY));
        assertTrue(skills.chooseSkill(0, ORBIT_SHIFT.ordinal()));
        for (int s = 1; s < 4; s++) {
            assertTrue(skills.chooseSkill(s, RANDOM.ordinal()));
            assertTrue(skills.chooseSkill(s, READY));
        }
        assertEquals(GamePhase.SKILL_SELECT, game.getPhase());
        assertTrue(skills.chooseSkill(0, READY));
        dealt();
        assertEquals(ORBIT_SHIFT, skills.skill(0));
        assertEquals(2, skills.charges(0));
    }

    @Test void timeoutKeepsUnconfirmedAndDefaultsOnlyMissingChoices() {
        begin();
        skills.chooseSkill(1, ECHO_STEP.ordinal());
        skills.chooseSkill(2, RANK_ASCEND.ordinal());
        skills.chooseSkill(2, READY);
        for (int i = 0; i < 599; i++) skills.tickSelection(random);
        assertEquals(1, skills.selectionTicks());
        assertEquals(GamePhase.SKILL_SELECT, game.getPhase());
        skills.tickSelection(random);
        dealt();
        assertEquals(CLEAR_MIRROR, skills.skill(0));
        assertEquals(ECHO_STEP, skills.skill(1));
        assertEquals(RANK_ASCEND, skills.skill(2));
    }

    @Test void maidsWaitThenPickDistinctSkillsAndHumanStarts() {
        humans[1] = humans[2] = humans[3] = false;
        begin();
        assertFalse(skills.chooseSkill(1, 2));
        for (int i = 0; i < 29; i++) skills.tickSelection(random);
        assertEquals(0, skills.readyMask());
        skills.tickSelection(random);
        assertEquals(14, skills.readyMask());
        Set<MahjongSkill> picked = new HashSet<>();
        for (int s = 1; s < 4; s++) assertTrue(picked.add(skills.skill(s)));
        skills.chooseSkill(0, CLEAR_MIRROR.ordinal());
        skills.chooseSkill(0, READY);
        dealt();
    }

    @Test void lastBotDealsAndRepeatHandsKeepTheRoll() {
        java.util.Arrays.fill(humans, false);
        begin();
        for (int i = 0; i < 30; i++) skills.tickSelection(random);
        dealt();
        MahjongSkill first = skills.skill(0);
        game.startRound(random, 0, 27, 1);
        dealt();
        assertEquals(first, skills.skill(0));
        game.startRound(random, 1, 27, 0);
        dealt();
        assertEquals(first, skills.skill(0));
    }

    @Test void abortClearsTimerAndAllowsFreshSelection() {
        begin();
        skills.chooseSkill(1, ECHO_STEP.ordinal());
        skills.chooseSkill(1, READY);
        game.cancelSkillSelect();
        for (int i = 0; i < 601; i++) skills.tickSelection(random);
        assertEquals(GamePhase.INIT, game.getPhase());
        assertEquals(RANDOM, skills.skill(1));
        assertEquals(0, skills.selectionTicks());
        assertFalse(skills.chooseSkill(1, READY));
        begin();
        MahjongGame classic = new MahjongGame(new RiichiRule());
        classic.beginSkillSelect(humans, () -> fail());
        assertEquals(GamePhase.INIT, classic.getPhase());
    }

    @Test void selectionAndReadyFlagsRoundTripBeforeAnyTilesExist() {
        begin();
        skills.chooseSkill(0, CLEAR_MIRROR.ordinal());
        skills.chooseSkill(0, READY);
        skills.chooseSkill(1, RANDOM.ordinal());
        PacketByteBuf buf = new PacketByteBuf(Unpooled.buffer());
        try {
            S2CMahjongTableSyncPacket.createForSeat(BlockPos.ORIGIN, game, 0, 3, "NORMAL",
                    humans, humans, new String[]{"A","B","C","D"}, false).write(buf);
            MahjongClientView v = S2CMahjongTableSyncPacket.read(buf).getView();
            assertTrue(v.ready(0));
            assertEquals(600, v.selectionTicks());
            assertEquals(CLEAR_MIRROR, v.skill(0));
            assertFalse(v.ready(1));
            assertTrue(v.selected(1));
            assertFalse(v.selected(2));
            C2SMahjongActionPacket.selectSkill(BlockPos.ORIGIN, 0, UNREADY).write(buf);
            assertEquals(UNREADY, C2SMahjongActionPacket.read(buf).skillArgs().get(0).intValue());
            assertEquals(0, buf.readableBytes());
        } finally {
            buf.release();
        }
    }
}
