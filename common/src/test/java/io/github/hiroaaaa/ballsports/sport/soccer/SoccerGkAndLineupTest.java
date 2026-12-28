package io.github.hiroaaaa.ballsports.sport.soccer;

import io.github.hiroaaaa.ballsports.core.match.ScoreboardBlockEntity;
import io.github.hiroaaaa.ballsports.sport.soccer.client.SoccerAnimationState;
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerFieldSpec;
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerTrajectoryGuard;
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerMatchMode;
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerPhysics;
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerPossessionState;
import io.github.hiroaaaa.ballsports.sport.soccer.entity.SoccerBallEntity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

public class SoccerGkAndLineupTest {

    @org.junit.jupiter.api.BeforeAll
    static void initializeTrackedData() throws Exception {
        // Entity tracked data reads the vanilla registries even in a headless soccer-only test run.
        net.minecraft.SharedConstants.createGameVersion();
        java.lang.reflect.Field initialized = net.minecraft.Bootstrap.class.getDeclaredField("initialized");
        initialized.setAccessible(true);
        initialized.setBoolean(null, true);
    }

    private static Path resolveRepoFile(String rel) {
        Path p = Paths.get(rel);
        return Files.exists(p) ? p : Paths.get("..").resolve(p);
    }

    @Test
    void parriesAndMaidOutletsStayInPlayThroughTheLastBounce() {
        SoccerTrajectoryGuard.Scratch guard = new SoccerTrajectoryGuard.Scratch();
        SoccerPhysics.Scratch scratch = new SoccerPhysics.Scratch();
        List<SoccerPhysics.Event> events = new ArrayList<>();
        for (SoccerFieldSpec f : new SoccerFieldSpec[]{SoccerFieldSpec.localDefault(),SoccerFieldSpec.standard5v5(0,0,0,false)})
            for (int team : new int[]{-1,1}) for (int side : new int[]{-1,1}) for (int kind=0;kind<3;kind++) {
                SoccerPhysics.BallState b = new SoccerPhysics.BallState();
                b.setPosition(team*(f.halfLength-1),1.5,side*(kind==0 ? 2.4 : 6));
                double out = SoccerFieldSpec.attackSign(team);
                if (kind == 0) {
                    double[] v = new double[3];
                    SoccerBallEntity.computeSafeParryVelocity(b.w,0,out,42,3,v);
                    b.setVelocity(v[0],v[2],v[1]);
                } else {
                    SoccerPossessionState pos = new SoccerPossessionState();
                    UUID id = UUID.randomUUID();
                    assertTrue(pos.enterGkHold(id,team,false,48,b,10));
                    assertTrue(kind==1 ? pos.executeGkThrow(id,1,out*.42,side,-8,b,20,b.u,b.w)
                            : pos.executeGkPunt(id,1,out*.42,side,-9,b,20,b.u,b.w));
                }
                SoccerTrajectoryGuard.keepKeeperOutletInPlay(f,b,out,guard);
                assertTrue(b.vu*out>0);
                for (int t=0;t<240;t++) {
                    SoccerPhysics.stepTick(b,f,true,true,events,scratch);
                    assertTrue(Math.abs(b.w)<f.halfWidth && Math.abs(b.u)<f.halfLength);
                }
            }
    }

    @Test
    void customSoccerDurationClampsParsesPacks3600sWithoutTruncationAndCountsDownToZero() {
        // Boundary clamping & non-digit rejection
        assertEquals(30, ScoreboardBlockEntity.clampSoccerDurationSeconds(0));
        assertEquals(30, ScoreboardBlockEntity.clampSoccerDurationSeconds(29));
        assertEquals(30, ScoreboardBlockEntity.clampSoccerDurationSeconds(30));
        assertEquals(900, ScoreboardBlockEntity.clampSoccerDurationSeconds(900));
        assertEquals(3600, ScoreboardBlockEntity.clampSoccerDurationSeconds(3600));
        assertEquals(3600, ScoreboardBlockEntity.clampSoccerDurationSeconds(9999));

        assertEquals(30, ScoreboardBlockEntity.parseSoccerDurationSeconds("10", 120));
        assertEquals(900, ScoreboardBlockEntity.parseSoccerDurationSeconds("900", 120));
        assertEquals(3600, ScoreboardBlockEntity.parseSoccerDurationSeconds("3600", 120));
        assertEquals(3600, ScoreboardBlockEntity.parseSoccerDurationSeconds("5000", 120));
        assertEquals(120, ScoreboardBlockEntity.parseSoccerDurationSeconds("abc", 120));
        assertEquals(120, ScoreboardBlockEntity.parseSoccerDurationSeconds("12a", 120));
        assertEquals(120, ScoreboardBlockEntity.parseSoccerDurationSeconds("-50", 120));
        assertEquals(120, ScoreboardBlockEntity.parseSoccerDurationSeconds("", 120));

        assertEquals("00:30", ScoreboardBlockEntity.formatSoccerDurationClock(30));
        assertEquals("15:00", ScoreboardBlockEntity.formatSoccerDurationClock(900));
        assertEquals("60:00", ScoreboardBlockEntity.formatSoccerDurationClock(3600));

        // SoccerMatchMode 3600s (72,000 ticks) pack/unpack without 11-bit (2047) truncation & full countdown to 0!
        SoccerMatchMode m = new SoccerMatchMode();
        m.startMatch5v5(3600);
        assertEquals(SoccerMatchMode.Phase.INTRO_TOSS, m.phase());
        for (int t = 0; t < SoccerMatchMode.INTRO_TOSS_TICKS + SoccerMatchMode.INTRO_COUNTDOWN_TICKS; t++) {
            m.tick();
        }
        assertEquals(3600, m.remainingSeconds());
        assertEquals(72000, m.remainingTicks());
        int packed3600 = m.packHudMeta();
        assertEquals(3600, SoccerMatchMode.unpackTimerOrRound(packed3600),
                "3600s must NOT truncate to 2047 in packHudMeta");
        assertEquals(SoccerMatchMode.Phase.KICKOFF_HOLD, SoccerMatchMode.unpackPhase(packed3600));

        m.releaseKickoffHold();
        assertEquals(SoccerMatchMode.Phase.PLAYING, m.phase());
        int packedMid = m.packHudMeta();
        assertEquals(3600, SoccerMatchMode.unpackTimerOrRound(packedMid));

        // Tick down all 72,000 ticks cleanly to FINISHED with 00:00 remaining!
        SoccerMatchMode.TickEvent lastEv = SoccerMatchMode.TickEvent.NONE;
        for (int t = 0; t < 72000; t++) {
            lastEv = m.tick();
            if (t == 54000) {
                assertEquals(900, SoccerMatchMode.unpackTimerOrRound(m.packHudMeta()));
            }
        }
        assertEquals(SoccerMatchMode.TickEvent.MATCH_FINISHED, lastEv);
        assertEquals(SoccerMatchMode.Phase.FINISHED, m.phase());
        assertEquals(0, m.remainingSeconds());
        assertEquals(0, SoccerMatchMode.unpackTimerOrRound(m.packHudMeta()));
    }

    @Test
    void gkHoldImmunityThrowPuntGradedDiveAndThreeDedicatedGkAnimationsWork() {
        SoccerFieldSpec field = SoccerFieldSpec.localDefault();
        SoccerPossessionState pos = new SoccerPossessionState();
        SoccerPhysics.BallState ball = new SoccerPhysics.BallState();
        ball.setPosition(-20.5, 0.5, 0.0);
        ball.setVelocity(-15.0, 0.5, 1.0);

        UUID gk = UUID.randomUUID();
        UUID striker = UUID.randomUUID();

        // Save grading: controllable shot <= 17 m/s catches cleanly; rocket > 17 m/s parries wide!
        assertTrue(SoccerBallEntity.shouldCatchIntoGkHold(13.5));
        assertTrue(SoccerBallEntity.shouldCatchIntoGkHold(17.0));
        assertFalse(SoccerBallEntity.shouldCatchIntoGkHold(17.01));
        assertFalse(SoccerBallEntity.shouldCatchIntoGkHold(24.0));

        double[] parry = new double[3];
        SoccerBallEntity.computeSafeParryVelocity(1.2, 0.0, 1.0, -26.0, 3.0, parry);
        assertTrue(parry[0] > 5.0, "Parry must clear away from RED goal line (+U)");
        assertTrue(parry[1] > 6.0, "Parry must push wide toward sideline away from goal mouth");
        assertTrue(parry[2] >= 2.4, "Parry must lift ball cleanly");

        // Enter GK_HOLD: ball velocity zeros, packedMode == 5, 100% immune to steal/tackle/kick!
        assertTrue(pos.enterGkHold(gk, SoccerFieldSpec.TEAM_RED, true, 80, ball, 100L));
        assertTrue(pos.isGkHeld());
        assertEquals((byte) 5, pos.packedSyncMode());
        assertEquals(0.0, ball.speed(), 1.0e-9);
        assertFalse(pos.canAcquire(striker, 120L));
        assertFalse(pos.canStealNow(striker, 120L));
        assertFalse(pos.tryAcquire(striker, 0, 0, false, false, true, 0.4, 0.5, ball, 120L));
        assertFalse(pos.executeKick(striker, SoccerPossessionState.KickAction.SHOOT, 1.0F, 1, 0, 0, 0, ball, 120L));
        assertEquals(SoccerPossessionState.TackleOutcome.OUT_OF_RANGE,
                pos.tryPlayerTackle(striker, -20.0, 0.0, 0, 0, -1, 0, 0.5, false, ball, 120L));

        // GK_THROW releases cleanly forward with low/mid counter arc.
        assertTrue(pos.executeGkThrow(gk, 0.7F, 1.0, 0.1, -4.0, ball, 130L));
        assertFalse(pos.isGkHeld());
        assertTrue(ball.vu > 10.0 && ball.vy > 1.5 && ball.speed() <= SoccerPossessionState.MAX_KICK_SPEED);

        // Re-enter GK_HOLD (advance past 28-tick anti-rehold window) and test GK_PUNT soaring upfield drop-kick!
        assertTrue(pos.enterGkHold(gk, SoccerFieldSpec.TEAM_RED, true, 80, ball, 200L));
        assertTrue(pos.executeGkPunt(gk, 1.0F, 1.0, 0.0, -10.0, ball, 220L));
        assertTrue(ball.speed() >= 22.0 && ball.speed() <= SoccerPossessionState.MAX_KICK_SPEED);
        assertTrue(ball.vy > 8.0);

        // Verify all 3 dedicated GK animations + DRIBBLE_GOAL skeletal pose curves!
        SoccerAnimationState.Tracker tracker = new SoccerAnimationState.Tracker();
        SoccerAnimationState.Pose pose = new SoccerAnimationState.Pose();

        // 1. GK_DIVE left vs right: dramatic ~80 deg horizontal roll (opposite signs) + pivot drop + overhead arms!
        tracker.trigger(1, SoccerAnimationState.Action.GK_DIVE, 1.0F, 1, 10.0);
        assertTrue(tracker.sample(1, 16.0, pose));
        float rightRoll = pose.bodyRoll;
        assertTrue(rightRoll > 1.25F && pose.hasPivotDrop && pose.bodyDropY > 6.0F);
        assertTrue(pose.rightArmPitch < -2.3F && pose.leftArmPitch < -2.3F);

        tracker.trigger(2, SoccerAnimationState.Action.GK_DIVE, 1.0F, -1, 10.0);
        assertTrue(tracker.sample(2, 16.0, pose));
        assertTrue(pose.bodyRoll < -1.25F && Math.signum(pose.bodyRoll) == -Math.signum(rightRoll));

        // 2. GK_HOLD continuous cradling state + left/right scanning head, cleared cleanly on GK_THROW!
        tracker.setGkHold(3, true, 100.0);
        assertEquals(SoccerAnimationState.Action.GK_HOLD, tracker.currentAction(3, 120.0));
        assertTrue(tracker.sample(3, 110.0, pose));
        assertTrue(pose.rightArmPitch < -1.0F && pose.leftArmPitch < -1.0F);
        assertTrue(pose.rightArmYaw < -0.3F && pose.leftArmYaw > 0.3F);
        assertTrue(pose.hasHeadOverride);

        // 3. GK_THROW two-phase: windup (progress ~0.30) coils back, release (progress ~0.70) whips forward!
        tracker.trigger(3, SoccerAnimationState.Action.GK_THROW, 1.0F, 1, 130.0);
        assertEquals(SoccerAnimationState.Action.GK_THROW, tracker.currentAction(3, 134.0));
        assertTrue(tracker.sample(3, 134.0, pose));
        float windupBodyYaw = pose.bodyYaw;
        float windupArmPitch = pose.rightArmPitch;
        assertTrue(windupBodyYaw > 0.35F && windupArmPitch < -1.8F, "Windup must coil torso & arm back");
        assertTrue(tracker.sample(3, 140.0, pose));
        assertTrue(pose.bodyYaw < 0.0F && pose.rightArmPitch > windupArmPitch + 1.5F,
                "Release phase must Explosively whip torso & arm forward");

        // 4. DRIBBLE_GOAL animation plays cleanly and expires!
        tracker.trigger(4, SoccerAnimationState.Action.DRIBBLE_GOAL, 1.0F, 1, 200.0);
        assertTrue(tracker.sample(4, 205.0, pose));
        assertTrue(pose.rightLegPitch < -0.7F);
        assertFalse(tracker.sample(4, 220.0, pose));
    }

    @Test
    void ballOnlyTrueSlowMoScalesServerPhysicsWithoutTouchingServerTickRateManager() throws Exception {
        SoccerFieldSpec field = SoccerFieldSpec.localDefault();
        SoccerPhysics.BallState fastBall = new SoccerPhysics.BallState();
        fastBall.setPosition(0.0, 0.35, 0.0);
        fastBall.setVelocity(24.0, 2.0, 0.0);

        SoccerPhysics.BallState slowBall = fastBall.copy();
        List<SoccerPhysics.Event> evs = new ArrayList<SoccerPhysics.Event>();
        SoccerPhysics.Scratch sc = new SoccerPhysics.Scratch();

        SoccerPhysics.stepTickScaled(fastBall, field, true, true, 1.0, evs, sc);
        SoccerPhysics.stepTickScaled(slowBall, field, true, true, 0.24, evs, sc);

        assertTrue(slowBall.u < fastBall.u * 0.32 && slowBall.u > fastBall.u * 0.18,
                "0.24x ball-only tick must advance ~24% of 1.0x distance, slow=" + slowBall.u + " fast=" + fastBall.u);

        assertEquals(0.24, SoccerBallEntity.computeBallSlowMoScale(0, 34, 7, 0.24), 1.0e-6);
        assertEquals(0.24, SoccerBallEntity.computeBallSlowMoScale(15, 34, 7, 0.24), 1.0e-6);
        double ramp = SoccerBallEntity.computeBallSlowMoScale(37, 34, 7, 0.24);
        assertTrue(ramp > 0.24 && ramp < 1.0);
        assertEquals(1.0, SoccerBallEntity.computeBallSlowMoScale(41, 34, 7, 0.24), 1.0e-6);

        // Hard architectural guardrail: NEVER touch ServerTickRateManager anywhere in soccer package!
        String ballSrc = new String(Files.readAllBytes(resolveRepoFile(
                "common/src/main/java/io/github/hiroaaaa/ballsports/sport/soccer/entity/SoccerBallEntity.java")),
                StandardCharsets.UTF_8);
        assertFalse(ballSrc.contains("ServerTickRateManager"), "Must NEVER modify ServerTickRateManager");
        assertFalse(ballSrc.contains("setTickRate"), "Must NEVER alter global server tick rate");
    }

    @Test
    void soccerLineupSlotLayoutSwapAutoFillPruningAndCustomDurationNbtRoundtripWork() {
        // Verify slot layouts per mode (0=3v3, 1=5v5, 2=Penalty)
        assertArrayEquals(new String[]{"GK", "DF", "FW"},
                ScoreboardBlockEntity.soccerLineupSlotsForMode(0));
        assertArrayEquals(new String[]{"GK", "LDF", "RDF", "LMF", "RMF"},
                ScoreboardBlockEntity.soccerLineupSlotsForMode(1));
        assertArrayEquals(new String[]{"GK", "PEN_KICKER"},
                ScoreboardBlockEntity.soccerLineupSlotsForMode(2));

        // Direct runtime execution of autoFill, atomic conflict swap, invalid-key rejection, NBT roundtrip, and pruning!
        UUID player = UUID.randomUUID();
        UUID maid1 = UUID.randomUUID();
        UUID maid2 = UUID.randomUUID();
        List<UUID> roster3 = new ArrayList<UUID>();
        roster3.add(maid1);
        roster3.add(player);
        roster3.add(maid2);
        java.util.Set<UUID> playerIds = new java.util.HashSet<UUID>();
        playerIds.add(player);
        java.util.Map<String, UUID> lineup = new java.util.LinkedHashMap<String, UUID>();

        ScoreboardBlockEntity.autoFillSoccerTeamLineup(0, roster3, playerIds, lineup);
        assertEquals(player, lineup.get("FW"), "Auto-fill must prioritize human player to FW");
        assertEquals(maid1, lineup.get("DF"));
        assertEquals(maid2, lineup.get("GK"), "Auto-fill must place maid in GK");

        // Atomic swap: assigning maid2 (currently GK) to FW swaps player cleanly into GK with zero duplicates!
        assertTrue(ScoreboardBlockEntity.applySoccerLineupSlot(0, roster3, lineup, "FW", maid2));
        assertEquals(maid2, lineup.get("FW"));
        assertEquals(player, lineup.get("GK"), "Conflict assignment must atomically swap previous holder");
        assertEquals(maid1, lineup.get("DF"));
        assertEquals(3, new java.util.HashSet<UUID>(lineup.values()).size());

        // Reject invalid slot key or non-member UUID!
        assertFalse(ScoreboardBlockEntity.applySoccerLineupSlot(0, roster3, lineup, "LDF", maid1));
        assertFalse(ScoreboardBlockEntity.applySoccerLineupSlot(0, roster3, lineup, "DF", UUID.randomUUID()));

        // NBT serialization roundtrip of lineup map & custom durations (900s & 3600s)!
        NbtCompound nbt = new NbtCompound();
        nbt.putInt("SoccerDuration", 900);
        nbt.put("SoccerRedLineup", ScoreboardBlockEntity.writeLineupMap(lineup));
        assertEquals(900, ScoreboardBlockEntity.clampSoccerDurationSeconds(nbt.getInt("SoccerDuration")));
        java.util.Map<String, UUID> restored = new java.util.LinkedHashMap<String, UUID>();
        ScoreboardBlockEntity.readLineupMap(nbt, "SoccerRedLineup", restored);
        assertEquals(lineup, restored);

        nbt.putInt("SoccerDuration", 3600);
        assertEquals(3600, ScoreboardBlockEntity.clampSoccerDurationSeconds(nbt.getInt("SoccerDuration")));

        // Pruning on member removal & mode change (3v3 -> 5v5 drops DF/FW while keeping GK!)
        roster3.remove(maid1);
        ScoreboardBlockEntity.pruneSoccerTeamLineup(0, roster3, restored);
        assertFalse(restored.containsKey("DF"), "Removed member must be pruned from lineup");
        assertEquals(player, restored.get("GK"));

        ScoreboardBlockEntity.pruneSoccerTeamLineup(1, roster3, restored);
        assertFalse(restored.containsKey("FW"), "Mode switch 3v3->5v5 must prune invalid FW slot");
        assertEquals(player, restored.get("GK"), "Valid GK slot must survive mode switch");

        // Verify field helper invariants for box / bounds checks
        SoccerFieldSpec spec = SoccerFieldSpec.localDefault();
        assertTrue(spec.isStrictlyInBounds(0.0, 0.0, 1.5));
        assertFalse(spec.isStrictlyInBounds(0.0, spec.halfWidth + 0.5, 1.5));
        assertFalse(spec.isStrictlyInBounds(0.0, spec.halfWidth - 0.8, 1.5));
        assertTrue(spec.isInsideOwnPenaltyBox(-spec.halfLength + 2.0, 0.0, SoccerFieldSpec.TEAM_RED));
        assertFalse(spec.isInsideOwnPenaltyBox(0.0, 0.0, SoccerFieldSpec.TEAM_RED));
        assertTrue(spec.isInsideOwnGoalBox(spec.halfLength - 1.5, 0.0, SoccerFieldSpec.TEAM_BLUE));

        // Verify SoccerLineupScreen candidate-pool uniqueness filter, 'x' clear recovery, and Player/Maid tagging!
        java.util.Map<String, UUID> uiLineup = new java.util.LinkedHashMap<String, UUID>();
        List<UUID> fullRoster = java.util.Arrays.asList(player, maid1, maid2);
        assertEquals(3, io.github.hiroaaaa.ballsports.sport.soccer.client.SoccerLineupScreen
                .availableCandidates(fullRoster, uiLineup).size());

        // Assign player to GK -> player disappears immediately from candidate pool for all other slots!
        assertTrue(ScoreboardBlockEntity.applySoccerLineupSlot(0, fullRoster, uiLineup, "GK", player));
        List<UUID> afterGk = io.github.hiroaaaa.ballsports.sport.soccer.client.SoccerLineupScreen
                .availableCandidates(fullRoster, uiLineup);
        assertEquals(2, afterGk.size());
        assertFalse(afterGk.contains(player), "Assigned member must immediately vanish from candidate pool");
        assertTrue(afterGk.contains(maid1) && afterGk.contains(maid2));

        // Assign remaining two -> candidate pool becomes empty ("暂无未分配队员")!
        assertTrue(ScoreboardBlockEntity.applySoccerLineupSlot(0, fullRoster, uiLineup, "DF", maid1));
        assertTrue(ScoreboardBlockEntity.applySoccerLineupSlot(0, fullRoster, uiLineup, "FW", maid2));
        assertTrue(io.github.hiroaaaa.ballsports.sport.soccer.client.SoccerLineupScreen
                .availableCandidates(fullRoster, uiLineup).isEmpty());

        // Clear GK via 'x' (null) -> player immediately returns to candidate pool!
        assertTrue(ScoreboardBlockEntity.applySoccerLineupSlot(0, fullRoster, uiLineup, "GK", null));
        List<UUID> afterClear = io.github.hiroaaaa.ballsports.sport.soccer.client.SoccerLineupScreen
                .availableCandidates(fullRoster, uiLineup);
        assertEquals(1, afterClear.size());
        assertEquals(player, afterClear.get(0), "Cleared member must immediately return to candidate pool");

        // Identity tagging helper: accurately identifies players even when board sync set is stale!
        assertTrue(io.github.hiroaaaa.ballsports.sport.soccer.client.SoccerLineupScreen.resolveIsPlayer(true, false));
        assertTrue(io.github.hiroaaaa.ballsports.sport.soccer.client.SoccerLineupScreen.resolveIsPlayer(false, true));
        assertFalse(io.github.hiroaaaa.ballsports.sport.soccer.client.SoccerLineupScreen.resolveIsPlayer(false, false));
    }

    @Test
    void gkThrowAndPuntNeverReholdAcross20PhysicsTicksAndResetImmediatelyOnOpponentRebound() {
        SoccerFieldSpec field = SoccerFieldSpec.localDefault();
        UUID gk = UUID.randomUUID();
        List<SoccerPhysics.Event> evs = new ArrayList<SoccerPhysics.Event>();
        SoccerPhysics.Scratch sc = new SoccerPhysics.Scratch();

        // 1. Test BOTH GK_THROW and GK_PUNT from GK_HOLD with real SoccerPhysics stepping 1..20 ticks!
        for (boolean isPunt : new boolean[] { false, true }) {
            SoccerPossessionState pos = new SoccerPossessionState();
            SoccerPhysics.BallState ball = new SoccerPhysics.BallState();
            double gkU = -field.halfLength + 1.5; // RED GK at -20.5
            double gkW = 0.0;
            ball.setPosition(gkU + 0.46, 1.0, gkW);
            assertTrue(pos.enterGkHold(gk, SoccerFieldSpec.TEAM_RED, false, 48, ball, 100L));

            boolean released = isPunt
                    ? pos.executeGkPunt(gk, 0.80F, 1.0, 0.15, -10.0, ball, 110L, gkU, gkW)
                    : pos.executeGkThrow(gk, 0.65F, 1.0, 0.12, -4.0, ball, 110L, gkU, gkW);
            assertTrue(released);
            assertFalse(pos.isGkHeld());
            // Release point must be pushed cleanly forward 0.85..1.0m ahead of GK center!
            double releaseDist = Math.hypot(ball.u - gkU, ball.w - gkW);
            assertTrue(releaseDist >= 0.85 && releaseDist <= 1.05,
                    "Ball must release 0.85..1.0m ahead of GK center, got " + releaseDist);
            assertTrue(ball.vu > 8.0, "Ball must immediately receive outward velocity");
            assertTrue(SoccerPossessionState.shouldSkipGkBoxPickup(ball.vu, SoccerFieldSpec.TEAM_RED, SoccerFieldSpec.TEAM_RED),
                    "Fast outward own-team ball (> 4.5 m/s) must skip small-box active pickup");

            double prevU = ball.u;
            for (int t = 1; t <= 20; t++) {
                long tick = 110L + t;
                pos.tickClock(tick);
                SoccerPhysics.stepTick(ball, field, true, true, evs, sc);
                assertTrue(ball.u > prevU, "Ball must keep flying outward away from GK on tick " + t);
                prevU = ball.u;
                assertTrue(pos.isGkReholdIgnored(gk, tick), "GK must remain in 28-tick rehold ignore window on tick " + t);
                assertFalse(pos.enterGkHold(gk, SoccerFieldSpec.TEAM_RED, false, 48, ball, tick),
                        "GK MUST NEVER re-capture own throw/punt into GK_HOLD on tick " + t);
                assertFalse(pos.canAcquire(gk, tick),
                        "GK MUST NEVER re-acquire own throw/punt on tick " + t);
            }

            // 2. Opponent intercepts & shoots rebound back during ignore window -> clears immediately & GK catches!
            pos.clearGkReholdIgnoreOnOpponentTouch(SoccerFieldSpec.TEAM_BLUE);
            assertFalse(pos.isGkReholdIgnored(gk, 120L),
                    "Opponent touch/deflection must immediately clear GK rehold ignore window");
            ball.setPosition(gkU + 0.8, 0.7, 0.0);
            ball.setVelocity(-12.0, 0.4, 0.0);
            assertFalse(SoccerPossessionState.shouldSkipGkBoxPickup(ball.vu, SoccerFieldSpec.TEAM_RED, SoccerFieldSpec.TEAM_BLUE));
            assertTrue(pos.enterGkHold(gk, SoccerFieldSpec.TEAM_RED, false, 48, ball, 121L),
                    "GK must immediately be able to save & catch an opponent rebound!");
        }
    }

    @Test
    void soccerPlayerJoinsAndKickoffRespectTheSelectedTeamSize() throws Exception {
        assertFalse(ScoreboardBlockEntity.exceedsSoccerTeamLimit(0, 3));
        assertTrue(ScoreboardBlockEntity.exceedsSoccerTeamLimit(0, 4));
        assertTrue(ScoreboardBlockEntity.exceedsSoccerTeamLimit(0, 5));
        assertFalse(ScoreboardBlockEntity.exceedsSoccerTeamLimit(1, 5));
        assertTrue(ScoreboardBlockEntity.exceedsSoccerTeamLimit(1, 6));
        assertFalse(ScoreboardBlockEntity.exceedsSoccerTeamLimit(2, 5));
        String board = new String(Files.readAllBytes(resolveRepoFile(
                "common/src/main/java/io/github/hiroaaaa/ballsports/core/match/ScoreboardBlockEntity.java")),
                StandardCharsets.UTF_8);
        String join = board.substring(board.indexOf("private void toggleSoccerPlayer("),
                board.indexOf("public static double[] soccerScanHalfExtents("));
        assertTrue(join.contains("exceedsSoccerTeamLimit(this.matchMode, targetIds.size() + 1)"),
                "The 3v3 join path must reject a fourth member before transferring them");
        String start = board.substring(board.indexOf("private boolean tryStartSoccerMatch("),
                board.indexOf("private void removeFromSoccerTeam("));
        assertTrue(start.contains("isSoccerRosterOverCapacity()"),
                "Both ready buttons and commands must reject an oversized roster after changing mode");
    }

    @Test
    void syncedModeChangeClosesPickerAndRebuildsTheLineup() throws Exception {
        String screen = new String(Files.readAllBytes(resolveRepoFile(
                "common/src/main/java/io/github/hiroaaaa/ballsports/sport/soccer/client/SoccerLineupScreen.java")),
                StandardCharsets.UTF_8);
        int changed = screen.indexOf("this.layoutMode != this.board.getMatchMode()");
        assertTrue(changed >= 0, "Lineup rows must track mode changes while the screen is open");
        int close = screen.indexOf("closePicker();", changed);
        assertTrue(close > changed && screen.indexOf("soccerLineupSlotsForMode(", changed) > close,
                "Dismiss the stale picker before rebuilding the mode-specific widgets");
        assertTrue(screen.contains("clearAndInit();"));
        assertTrue(screen.substring(screen.indexOf("public void render("),
                screen.indexOf("private void renderSlotTooltips(")).contains("refreshLayoutIfChanged();"));
    }

    @Test
    void scoreboardDurationAndLineupNbtAndInputGuardContractsHold() throws Exception {
        String boardSrc = new String(Files.readAllBytes(resolveRepoFile(
                "common/src/main/java/io/github/hiroaaaa/ballsports/core/match/ScoreboardBlockEntity.java")),
                StandardCharsets.UTF_8);
        assertTrue(boardSrc.contains("\"SoccerRedLineup\""), "Must persist SoccerRedLineup to NBT");
        assertTrue(boardSrc.contains("\"SoccerBlueLineup\""), "Must persist SoccerBlueLineup to NBT");
        assertTrue(boardSrc.contains("\"SoccerPlayerIds\""), "Must sync SoccerPlayerIds for [Player]/[Maid] badges");
        assertTrue(boardSrc.contains("RULE_SOCCER_DURATION"), "Must handle custom soccer duration via C2S rule channel");
        assertTrue(boardSrc.contains("clampSoccerDurationSeconds(nbt.getInt(\"SoccerDuration\"))"),
                "Must read exact [30..3600] SoccerDuration from NBT without enum truncation");

        String screenSrc = new String(Files.readAllBytes(resolveRepoFile(
                "common/src/main/java/io/github/hiroaaaa/ballsports/core/client/ScoreboardScreen.java")),
                StandardCharsets.UTF_8);
        assertTrue(screenSrc.contains("soccerDurationField"), "ScoreboardScreen must host numeric duration TextFieldWidget");
        assertTrue(screenSrc.contains("soccerLineupOpener"), "ScoreboardScreen must stay decoupled via opener callback");
        assertFalse(screenSrc.contains("sport.soccer"), "ScoreboardScreen in core/ must NEVER import sport.soccer.*");
        assertTrue(screenSrc.contains("GLFW.GLFW_KEY_ENTER"), "Duration input must commit on Enter");
        assertTrue(screenSrc.contains("isDigitsOnly"), "Duration input must reject non-digit characters");

        // Verify NbtCompound roundtrip helper directly (pure MC NBT class works headless without registry bootstrap)
        NbtCompound nbt = new NbtCompound();
        nbt.putInt("SoccerDuration", 3600);
        assertEquals(3600, ScoreboardBlockEntity.clampSoccerDurationSeconds(nbt.getInt("SoccerDuration")));
        nbt.putInt("SoccerDuration", 900);
        assertEquals(900, ScoreboardBlockEntity.clampSoccerDurationSeconds(nbt.getInt("SoccerDuration")));
    }

    @Test
    void pickerFlushesBackgroundThenDrawsTheEntireModalOnItsOwnLayer() throws Exception {
        String src = new String(Files.readAllBytes(resolveRepoFile(
                "common/src/main/java/io/github/hiroaaaa/ballsports/sport/soccer/client/SoccerLineupScreen.java")),
                StandardCharsets.UTF_8);
        int last = src.indexOf("public void render(");
        for (String draw : new String[]{"super.render(context, bgMouseX, bgMouseY", "context.draw();",
                "getMatrices().push()", "translate(0.0F, 0.0F, 400.0F)", "renderPickerOverlay(context,",
                "context.draw();", "getMatrices().pop()", "else", "renderSlotTooltips(context,"}) {
            int next = src.indexOf(draw, last + 1);
            assertTrue(next > last, "Missing or misordered modal rendering step " + draw);
            last = next;
        }
    }
}
