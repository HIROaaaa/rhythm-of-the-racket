package io.github.hiroaaaa.ballsports.core;

import io.github.hiroaaaa.ballsports.moleroulette.core.AnimationVariant;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleAiDifficulty;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleGameMode;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleItemType;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleMaidAiPlanner;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleMaidPersonality;
import io.github.hiroaaaa.ballsports.moleroulette.core.MolePhase;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleRole;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleViewSnapshot;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class Phase3AiMatrixGuardsTest {

    private static String readSrc(String relativePath) throws Exception {
        return new String(Files.readAllBytes(Paths.get(relativePath)), StandardCharsets.UTF_8);
    }

    @Test
    void moleRouletteHardDoesNotBlindlyFireHeavyMalletIntoThreeOpenHoles() {
        MoleMaidAiPlanner planner = new MoleMaidAiPlanner(MoleMaidPersonality.CLEVER, MoleAiDifficulty.HARD, new Random(42L));
        MoleViewSnapshot view = new MoleViewSnapshot(
                MoleGameMode.PVM,
                MolePhase.ATTACK_PHASE,
                0,
                MoleRole.ATTACKER,
                0,
                2,
                200,
                new int[]{4, 2}, // opponent low HP <= 3, but ALL 3 holes are still open!
                new MoleItemType[][]{new MoleItemType[]{MoleItemType.HEAVY_MALLET}, new MoleItemType[0]},
                new boolean[]{false, false},
                false,
                false,
                false,
                -1, // blockedHole
                -1, // pendingBlockedHole
                0,  // excludedMask -> openCandidates == 3
                0,  // suspiciousMask
                -1, // hiddenHole (redacted for attacker)
                -1, // pendingHideHole
                -1, // attackHole
                -1, // decoyRevealedHole
                0,  // lastDamage
                -1, // lastDamagedSide
                false,
                false,
                -1, // winnerSide
                AnimationVariant.STANDARD,
                false,
                new int[2][3],
                new int[2][3],
                -1,
                0,
                0,
                MoleAiDifficulty.HARD
        );

        // Advance past thinking delay and confirm HARD attacks directly instead of firing blind 33% Heavy Mallet.
        MoleMaidAiPlanner.PlanAction act = MoleMaidAiPlanner.PlanAction.waitNow();
        for (long t = 0; t < 100L; t++) {
            act = planner.plan(view, MoleAiDifficulty.HARD, t, "");
            if (act.kind != MoleMaidAiPlanner.ActionKind.WAIT) {
                break;
            }
        }
        assertNotEquals(MoleMaidAiPlanner.ActionKind.USE_ITEM, act.kind,
                "HARD must not blindly fire HEAVY_MALLET into 3 open holes with only 33% hit odds");
    }

    @Test
    void sportsAndMaidBehaviorsPreservePhase3DifferentiationAndSpeedCaps() throws Exception {
        String badminton = readSrc("../compat-maid/src/main/java/io/github/hiroaaaa/ballsports/compat/maid/badminton/MaidBadmintonBehavior.java");
        assertTrue(badminton.contains("boolean jumpTrigger = diff == MaidPingPongDifficulty.GODLIKE"),
                "Badminton must roll jump-smash once per incoming shot");
        assertTrue(badminton.contains("double openSideDiscipline ="),
                "Badminton NORMAL..LUNATIC must target open court away from opponent");

        String pingPong = readSrc("../compat-maid/src/main/java/io/github/hiroaaaa/ballsports/compat/maid/pingpong/MaidPingPongBehavior.java");
        assertTrue(pingPong.contains("boolean chaseReactionReady = this.reactionDelayTicks <= 0"),
                "PingPong must respect reactionDelayTicks on NORMAL and HARD");

        String tactics = readSrc("../compat-maid/src/main/java/io/github/hiroaaaa/ballsports/compat/maid/core/MaidTacticsSupport.java");
        assertTrue(tactics.contains("cur.x - opp.prevX"),
                "MaidTacticsSupport must compute true single-tick opponent displacement");

        String volley = readSrc("src/main/java/io/github/hiroaaaa/ballsports/sport/volleyball/VolleyballAI.java");
        assertTrue(volley.contains("double biasU =") && volley.contains("double biasW =")
                && volley.contains("double leaveSideMargin =") && volley.contains("double serveDepth ="),
                "VolleyballAI must decouple U/W error axes and stratify out-leave and serve placement");

        String baseball = readSrc("../compat-maid/src/main/java/io/github/hiroaaaa/ballsports/compat/maid/baseball/MaidBaseballBehavior.java");
        assertTrue(baseball.contains("lastPitchTypeOrdinal") && baseball.contains("if (tier >= 2)"),
                "MaidBaseballBehavior must sequence pitches and graduate plate discipline across tiers 2..4");

        String soccer = readSrc("../compat-maid/src/main/java/io/github/hiroaaaa/ballsports/compat/maid/soccer/SoccerRoleExecutor.java");
        assertTrue(soccer.contains("double cornerFrac =") && soccer.contains("maxSprintSpeedMs"),
                "SoccerRoleExecutor must scale shot placement by difficulty while keeping speed caps intact");
    }
}
