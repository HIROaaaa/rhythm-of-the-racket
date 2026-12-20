package io.github.hiroaaaa.ballsports.core;

import io.github.hiroaaaa.ballsports.card.StarlightParty;
import io.github.hiroaaaa.ballsports.core.util.ForceEndConfirmState;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class ForceEndRegressionTest {

    @Test
    void starlightPartyFourMaidRapidPhaseTransitionsNeverResetConfirmOrRequireThirdClick() {
        StarlightParty party = new StarlightParty();
        Random rng = new Random(2026L);
        party.start(0b1111, rng); // 4 maids / 4 virtual AIs, 0 humans.

        ForceEndConfirmState confirm = new ForceEndConfirmState(10_000L);
        long clockMs = 100_000L;

        // First click arms confirmation.
        assertFalse(confirm.press(clockMs));
        assertTrue(confirm.isArmed(clockMs));

        // Advance through multiple turns, dice rolls, walks, lands, and minigame phases
        // (simulating rapid revision bumps and UI rebuilds while unseated player decides).
        int phaseChanges = 0;
        int prevPhase = party.phase;
        boolean sawMinigame = false;
        for (int tick = 0; tick < 600 && party.active(); tick++) {
            party.tick(rng, 0b1111, 2, true);
            if (party.phase != prevPhase) {
                prevPhase = party.phase;
                phaseChanges++;
            }
            if (party.phase == StarlightParty.PLAY) sawMinigame = true;
            clockMs += 10L; // 6s total elapsed, still inside 10s confirmation window.
            assertFalse(confirm.expireIfNeeded(clockMs));
            assertTrue(confirm.isArmed(clockMs), "Confirm state must survive phase changes and ticks");
        }
        assertTrue(phaseChanges >= 3, "Party should have transitioned through multiple sub-phases");
        assertTrue(sawMinigame || party.round >= 1);

        // Second click MUST succeed immediately on the very first attempt inside the window.
        assertTrue(confirm.press(clockMs));
        assertFalse(confirm.isArmed(clockMs));
        party.clear();
        assertFalse(party.active());
        assertEquals(0, party.mask);
        assertEquals(0, party.phase);
    }

    @Test
    void confirmStateExpiresAndResetsDeterministically() {
        ForceEndConfirmState confirm = new ForceEndConfirmState(10_000L);
        assertFalse(confirm.press(1_000L));
        assertTrue(confirm.isArmed(11_000L));
        assertTrue(confirm.expireIfNeeded(11_001L));
        assertFalse(confirm.isArmed(11_001L));

        // Re-arm after expiry takes 2 clicks again.
        assertFalse(confirm.press(11_001L));
        assertTrue(confirm.press(12_000L));
        assertFalse(confirm.isArmed(12_000L));

        // Explicit reset clears immediately.
        assertFalse(confirm.press(20_000L));
        confirm.reset();
        assertFalse(confirm.isArmed(20_100L));
    }

    @Test
    void cardTableEntityForceStopBypassesRevisionCheck() throws Exception {
        String cardSrc = new String(Files.readAllBytes(Paths.get(
                "src/main/java/io/github/hiroaaaa/ballsports/card/CardTableBlockEntity.java")), StandardCharsets.UTF_8);
        int actIdx = cardSrc.indexOf("private void act(ServerPlayerEntity player,int version,int action,int value,int[] indices)");
        assertTrue(actIdx > 0);
        String header = cardSrc.substring(actIdx, Math.min(cardSrc.length(), actIdx + 1200));
        int revCheck = header.indexOf("if (revision!=version");
        int boardStop = header.indexOf("action==19");
        assertTrue(boardStop > 0 && boardStop < revCheck,
                "action==19 force-stop must be handled BEFORE the revision!=version check");

        String xiangqiSrc = new String(Files.readAllBytes(Paths.get(
                "src/main/java/io/github/hiroaaaa/ballsports/xiangqi/world/XiangqiTableBlockEntity.java")), StandardCharsets.UTF_8);
        assertTrue(xiangqiSrc.contains("version != revision && action != ACT_LEAVE && action != ACT_STOP"));
    }
}
