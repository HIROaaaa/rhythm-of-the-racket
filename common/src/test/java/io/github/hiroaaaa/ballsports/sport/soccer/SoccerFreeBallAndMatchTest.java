package io.github.hiroaaaa.ballsports.sport.soccer;

import io.github.hiroaaaa.ballsports.core.match.ScoreboardBlock;
import io.github.hiroaaaa.ballsports.core.match.ScoreboardBlockEntity;
import io.github.hiroaaaa.ballsports.sport.soccer.block.SoccerGoalNetBlock;
import io.github.hiroaaaa.ballsports.sport.soccer.client.SoccerClient;
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerFieldSpec;
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerFreeBallCollision;
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerMatchMode;
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerPhysics;
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerPossessionState;
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerSpeedPolicy;
import net.minecraft.block.Block;
import net.minecraft.block.ChestBlock;
import net.minecraft.block.CraftingTableBlock;
import net.minecraft.block.DoorBlock;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

public class SoccerFreeBallAndMatchTest {
    @Test
    void restoredScoreUsesTheBoardsTeamSigns() {
        assertEquals(SoccerFieldSpec.TEAM_RED, SoccerMatchMode.winnerFromScore(4, 2));
        assertEquals(SoccerFieldSpec.TEAM_BLUE, SoccerMatchMode.winnerFromScore(0, 1));
        assertEquals(SoccerFieldSpec.TEAM_NONE, SoccerMatchMode.winnerFromScore(3, 3));
    }

    @Test
    void playerOnlyKickoffReservesManualRolesAndUsesDistinctSlots() {
        List<UUID> team = new ArrayList<>();
        for (int i = 0; i < 5; i++) team.add(UUID.randomUUID());
        java.util.Map<String, UUID> slots = new java.util.LinkedHashMap<>();
        SoccerFieldSpec field = SoccerFieldSpec.forPreset(SoccerFieldSpec.Preset.STANDARD_5V5, 0, 64, 0, true);
        java.util.Map<UUID, Integer> roles = SoccerFieldSpec.playerKickoffRoles(team, slots, true);
        java.util.Set<String> points = new java.util.HashSet<>();
        for (int i = 0; i < team.size(); i++) {
            SoccerFieldSpec.FormationPoint fp = field.computeKickoffSlot(
                    SoccerFieldSpec.TEAM_BLUE, roles.get(team.get(i)), i, false);
            assertTrue(points.add(fp.u + "," + fp.w));
        }
        assertEquals(SoccerFieldSpec.ROLE_GK, roles.get(team.get(4)).intValue());
        slots.put("GK", team.get(0));
        slots.put("LDF", team.get(1));
        slots.put("RMF", UUID.randomUUID());
        roles = SoccerFieldSpec.playerKickoffRoles(team, slots, true);
        assertEquals(SoccerFieldSpec.ROLE_GK, roles.get(team.get(0)).intValue());
        assertEquals(SoccerFieldSpec.ROLE_LDF, roles.get(team.get(1)).intValue());
        assertEquals(5, new java.util.HashSet<>(roles.values()).size());
        slots.clear();
        slots.put("FW", team.get(1));
        roles = SoccerFieldSpec.playerKickoffRoles(team.subList(0, 3), slots, false);
        assertEquals(SoccerFieldSpec.ROLE_DF, roles.get(team.get(0)).intValue());
        assertEquals(SoccerFieldSpec.ROLE_FW, roles.get(team.get(1)).intValue());
        assertEquals(SoccerFieldSpec.ROLE_GK, roles.get(team.get(2)).intValue());
    }

    @Test
    void penaltySelectionOnlyUsesLivePlayersAndReservesTheOtherRole() {
        UUID gk = UUID.randomUUID(), kicker = UUID.randomUUID();
        List<UUID> team = java.util.Arrays.asList(gk, kicker);
        java.util.Map<String, UUID> slots = new java.util.LinkedHashMap<>();
        slots.put("GK", gk);
        slots.put("PEN_KICKER", UUID.randomUUID());
        assertEquals(kicker, SoccerFieldSpec.playerPenaltyRole(team, slots, false));
        assertEquals(gk, SoccerFieldSpec.playerPenaltyRole(team, slots, true));
        assertEquals(gk, SoccerFieldSpec.playerPenaltyRole(team.subList(0, 1), slots, false));
        assertNull(SoccerFieldSpec.playerPenaltyRole(team.subList(0, 0), slots, true));
    }

    @Test
    void rosteredMatchesRejectOutsideTouchesAndOnlyAllowTheCurrentPenaltyPair() {
        SoccerMatchMode m = new SoccerMatchMode();
        UUID a = UUID.randomUUID(), b = UUID.randomUUID();
        int red = SoccerFieldSpec.TEAM_RED, blue = SoccerFieldSpec.TEAM_BLUE;
        assertTrue(m.allowsBallContact(a, SoccerFieldSpec.TEAM_NONE, false));
        m.startTeamMatch(SoccerMatchMode.Mode.MATCH_3V3, 120, red);
        assertFalse(m.allowsBallContact(a, red, true));
        for (int i = 0; i < SoccerMatchMode.INTRO_TOSS_TICKS + SoccerMatchMode.INTRO_COUNTDOWN_TICKS; i++) m.tick();
        assertTrue(m.allowsBallContact(a, red, true));
        assertFalse(m.allowsBallContact(b, blue, true));
        assertFalse(m.allowsBallContact(b, SoccerFieldSpec.TEAM_NONE, true));
        m.startPenaltyShootout(3);
        m.setPenaltyParticipants(a, b);
        assertTrue(m.allowsBallContact(a, red, true));
        assertFalse(m.allowsBallContact(b, blue, true));
        assertFalse(m.allowsBallContact(UUID.randomUUID(), red, true));
        assertFalse(m.allowsPenaltySave(b));
        assertTrue(m.markPenaltyKicked());
        assertFalse(m.allowsBallContact(a, red, true));
        assertTrue(m.allowsPenaltySave(b));
        assertFalse(m.allowsPenaltySave(a));
        m.startPenaltyShootout(1);
        assertTrue(m.allowsBallContact(a, SoccerFieldSpec.TEAM_NONE, false));
    }


    private static Path resolveRepoFile(String rel) {
        Path p = Paths.get(rel);
        return Files.exists(p) ? p : Paths.get("..").resolve(p);
    }

    @Test
    void flatGridFreeBallDribbleMovesForwardAcrossBlockSeamsAtWorldY64AndMinus60() {
        double[] heights = new double[]{64.0, -60.0};
        for (double groundY : heights) {
            double r = SoccerFieldSpec.DEFAULT_BALL_RADIUS;
            // Realistic Minecraft 1x1x1 solid block grid (NOT one giant merged slab).
            SoccerFreeBallCollision.BoxQuery blockGrid = (minX, minY, minZ, maxX, maxY, maxZ, out) -> {
                int x0 = (int) Math.floor(minX);
                int x1 = (int) Math.floor(maxX);
                int z0 = (int) Math.floor(minZ);
                int z1 = (int) Math.floor(maxZ);
                int by = (int) Math.floor(groundY - 1.0);
                if (minY <= groundY && maxY >= by) {
                    for (int bx = x0; bx <= x1; bx++) {
                        for (int bz = z0; bz <= z1; bz++) {
                            out.add(new SoccerFreeBallCollision.ObstacleBox(
                                    bx, by, bz, bx + 1.0, by + 1.0, bz + 1.0,
                                    SoccerFreeBallCollision.RESTITUTION_TURF,
                                    SoccerFreeBallCollision.ROLL_DECEL_TURF,
                                    SoccerFreeBallCollision.SLIDE_FRICTION_TURF));
                        }
                    }
                }
            };

            SoccerPhysics.BallState ball = new SoccerPhysics.BallState();
            ball.setPosition(0.5, groundY + r, 0.5);
            ball.onGround = true;
            SoccerPossessionState pos = new SoccerPossessionState();
            UUID player = UUID.randomUUID();
            List<SoccerFreeBallCollision.ObstacleBox> scratch = new ArrayList<SoccerFreeBallCollision.ObstacleBox>();
            List<SoccerPhysics.Event> events = new ArrayList<SoccerPhysics.Event>();

            double px = 0.0;
            double pSpeed = 5.2; // Speed I walking speed
            for (int t = 0; t < 40; t++) {
                px += pSpeed * SoccerPhysics.TICK_DT;
                double localY = ball.y - groundY;
                double dist = Math.hypot(ball.u - px, ball.w - 0.5);
                if (pos.carrierId() == null) {
                    pos.tryAcquire(player, pSpeed, 0.0, false, false, true, dist, localY, ball, t);
                }
                if (player.equals(pos.carrierId())) {
                    pos.applyDribbleTouch(ball, localY, px, 0.5, pSpeed, 0.0, 1.0, 0.0, false, false, t);
                }
                SoccerFreeBallCollision.stepTick(ball, r, blockGrid, scratch, events);
                for (SoccerPhysics.Event ev : events) {
                    assertNotEquals(SoccerPhysics.EventKind.WALL_HIT, ev.kind,
                            "Flat 1x1 block seam at groundY=" + groundY + " must never trigger WALL_HIT");
                }
            }
            assertTrue(ball.u > 9.0, "Free ball at groundY=" + groundY + " must roll smoothly many blocks forward under Speed I, got u=" + ball.u);
            assertTrue(ball.vu >= 0.0, "Free ball velocity must stay forward, got vu=" + ball.vu);
        }
    }

    @Test
    void expanded3v3And5v5PresetsCustomBoundsAndScoreboardScanRangesCoverAllCorners() {
        SoccerFieldSpec p3 = SoccerFieldSpec.forPreset(SoccerFieldSpec.Preset.SMALL_3V3, 0, 64, 0, true);
        SoccerFieldSpec p5 = SoccerFieldSpec.forPreset(SoccerFieldSpec.Preset.STANDARD_5V5, 0, 64, 0, true);
        assertEquals(44.0, p3.length);
        assertEquals(28.0, p3.width);
        assertEquals(5.6, p3.goalWidth);
        assertEquals(2.9, p3.goalHeight);
        assertEquals(2.2, p3.goalDepth);
        assertEquals(7.5, p3.penaltyAreaDepth);
        assertEquals(15.0, p3.penaltyAreaWidth);
        assertEquals(4.2, p3.centerCircleRadius);
        assertFalse(p3.is5v5());
        assertEquals(SoccerFieldSpec.Preset.SMALL_3V3, SoccerFieldSpec.Preset.infer(44.0));

        assertEquals(64.0, p5.length);
        assertEquals(40.0, p5.width);
        assertEquals(6.8, p5.goalWidth);
        assertEquals(3.2, p5.goalHeight);
        assertEquals(2.6, p5.goalDepth);
        assertEquals(10.5, p5.penaltyAreaDepth);
        assertEquals(21.0, p5.penaltyAreaWidth);
        assertEquals(5.8, p5.centerCircleRadius);
        assertTrue(p5.is5v5());
        assertEquals(SoccerFieldSpec.Preset.STANDARD_5V5, SoccerFieldSpec.Preset.infer(64.0));

        // Custom field spec supports 20..80 x 14..52 cleanly.
        SoccerFieldSpec bigCustom = SoccerFieldSpec.custom(0, 64, 0, true, 80.0, 52.0);
        assertEquals(80.0, bigCustom.length);
        assertEquals(52.0, bigCustom.width);
        SoccerFieldSpec clampedCustom = SoccerFieldSpec.custom(0, 64, 0, false, 10.0, 99.0);
        assertEquals(SoccerFieldSpec.CUSTOM_MIN_LENGTH, clampedCustom.length);
        assertEquals(SoccerFieldSpec.CUSTOM_MAX_WIDTH, clampedCustom.width);

        // Scoreboard scan extents cover every corner + goal pocket of 44x28 and 64x40 pitches.
        double[] ext3X = ScoreboardBlockEntity.soccerScanHalfExtents(0, true, true);
        assertTrue(ext3X[0] >= p3.halfLength + p3.goalDepth + 8.0);
        assertTrue(ext3X[1] >= p3.halfWidth + 8.0);

        double[] ext5X = ScoreboardBlockEntity.soccerScanHalfExtents(1, true, true);
        assertTrue(ext5X[0] >= p5.halfLength + p5.goalDepth + 10.0);
        assertTrue(ext5X[1] >= p5.halfWidth + 10.0);

        double[] ext5Z = ScoreboardBlockEntity.soccerScanHalfExtents(1, false, true);
        assertTrue(ext5Z[0] >= p5.halfWidth + 10.0);
        assertTrue(ext5Z[1] >= p5.halfLength + p5.goalDepth + 10.0);

        double[] fallbackExt = ScoreboardBlockEntity.soccerScanHalfExtents(1, true, false);
        assertTrue(fallbackExt[0] >= 54.0 && fallbackExt[1] >= 54.0);

        SoccerMatchMode m = new SoccerMatchMode();
        m.startMatch5v5(180);
        for (int t = 0; t < SoccerMatchMode.INTRO_TOSS_TICKS + SoccerMatchMode.INTRO_COUNTDOWN_TICKS; t++) {
            m.tick();
        }
        assertEquals(SoccerMatchMode.Mode.MATCH_5V5, m.mode());
        assertTrue(m.mode().isTeamMatch());
        assertEquals(180, m.remainingSeconds());
        assertTrue(m.recordMatchGoal(SoccerFieldSpec.TEAM_BLUE));
        assertEquals(1, m.scoreBlue());
        assertEquals(SoccerMatchMode.Phase.GOAL_LOCK, m.phase());
    }

    @Test
    void speedIPolicyAppliesGentlyPreservesStrongerPotionsAndCleansUpOnExit() {
        assertEquals(1, SoccerSpeedPolicy.SPEED_AMPLIFIER, "Soccer speed boost must be upgraded to Speed II");
        assertTrue(SoccerSpeedPolicy.SPEED_DURATION_TICKS >= 35 && SoccerSpeedPolicy.SPEED_DURATION_TICKS <= 45);

        // Fresh active play -> grant Speed II.
        assertTrue(SoccerSpeedPolicy.shouldApplySpeed(true, false, -1, 0));
        // Lower-tier Speed I -> upgrade to Speed II.
        assertTrue(SoccerSpeedPolicy.shouldApplySpeed(true, true, 0, 35));
        // Managed Speed II getting low -> refresh.
        assertTrue(SoccerSpeedPolicy.shouldApplySpeed(true, true, 1, 20));
        // Managed Speed II still fresh -> skip redundant re-apply.
        assertFalse(SoccerSpeedPolicy.shouldApplySpeed(true, true, 1, 35));
        // Player has Speed III+ -> NEVER overwrite!
        assertFalse(SoccerSpeedPolicy.shouldApplySpeed(true, true, 2, 10));
        assertFalse(SoccerSpeedPolicy.shouldApplySpeed(true, true, 3, 500));
        // Player has longer Speed II potion -> NEVER shorten!
        assertFalse(SoccerSpeedPolicy.shouldApplySpeed(true, true, 1, 200));

        // Leaving pitch / stopping match / disconnect -> clear ONLY managed short Speed II.
        assertTrue(SoccerSpeedPolicy.shouldClearManagedSpeed(false, true, true, 1, 35));
        assertFalse(SoccerSpeedPolicy.shouldClearManagedSpeed(false, true, true, 2, 35));
        assertFalse(SoccerSpeedPolicy.shouldClearManagedSpeed(false, true, true, 1, 200));
        assertFalse(SoccerSpeedPolicy.shouldClearManagedSpeed(false, false, true, 1, 35));
        assertFalse(SoccerSpeedPolicy.shouldClearManagedSpeed(true, true, true, 1, 35));
    }

    @Test
    void scoreboardAndInteractableBlocksAlwaysPassThroughBeforeDuringAndAfterMatch() {
        assertTrue(SoccerClient.shouldPassThroughBlockClass(ScoreboardBlock.class, true));
        assertTrue(SoccerClient.shouldPassThroughBlockClass(CraftingTableBlock.class, false));
        assertTrue(SoccerClient.shouldPassThroughBlockClass(ChestBlock.class, true));
        assertTrue(SoccerClient.shouldPassThroughBlockClass(DoorBlock.class, false));
        assertFalse(SoccerClient.shouldPassThroughBlockClass(SoccerGoalNetBlock.class, true));
        assertFalse(SoccerClient.shouldPassThroughBlockClass(Block.class, false));

        // Active 3v3 & 5v5 match: off-ball context call blocked during pre-match intro, works on turf once live, NEVER on scoreboard.
        SoccerMatchMode m3 = new SoccerMatchMode();
        m3.startMatch3v3(30);
        assertFalse(SoccerClient.shouldInterceptContextCall(m3.mode().id, m3.packHudMeta(), false),
                "Pre-match intro must not trigger off-ball context call");
        for (int t = 0; t < SoccerMatchMode.INTRO_TOSS_TICKS + SoccerMatchMode.INTRO_COUNTDOWN_TICKS; t++) {
            m3.tick();
        }
        int playingMeta3 = m3.packHudMeta();
        assertTrue(SoccerClient.shouldInterceptContextCall(m3.mode().id, playingMeta3, false));
        assertFalse(SoccerClient.shouldInterceptContextCall(m3.mode().id, playingMeta3, true));

        // After 3v3 match finishes (Phase.FINISHED): bare-hand RMB must NEVER intercept context calls!
        int guard = 0;
        while (m3.phase() != SoccerMatchMode.Phase.FINISHED && guard++ < 1000) {
            m3.tick();
        }
        assertEquals(SoccerMatchMode.Phase.FINISHED, m3.phase());
        int finishedMeta3 = m3.packHudMeta();
        assertFalse(SoccerClient.shouldInterceptContextCall(m3.mode().id, finishedMeta3, false),
                "Finished 3v3 match must not intercept bare-hand RMB");
        assertFalse(SoccerClient.shouldInterceptContextCall(m3.mode().id, finishedMeta3, true));

        // After 5v5 match finishes (Phase.FINISHED): same guarantee!
        SoccerMatchMode m5 = new SoccerMatchMode();
        m5.startMatch5v5(30);
        guard = 0;
        while (m5.phase() != SoccerMatchMode.Phase.FINISHED && guard++ < 1000) {
            m5.tick();
        }
        assertEquals(SoccerMatchMode.Phase.FINISHED, m5.phase());
        assertFalse(SoccerClient.shouldInterceptContextCall(m5.mode().id, m5.packHudMeta(), false),
                "Finished 5v5 match must not intercept bare-hand RMB");
    }

    @Test
    void soccerContractsEnforceNoAutoSummonFreeBallPickupAndSpeedIPolicy() throws Exception {
        String coord = new String(Files.readAllBytes(resolveRepoFile(
                "compat-maid/src/main/java/io/github/hiroaaaa/ballsports/compat/maid/soccer/SoccerMaidCoordinator.java")),
                StandardCharsets.UTF_8);
        assertFalse(coord.contains("new EntityMaid"), "Must never auto-summon temporary maids");
        assertFalse(coord.contains("SpawnReason"), "Must never spawn wild/temporary maids");
        assertFalse(coord.contains("MODEL_WINE_FOX"), "Must never hardcode temporary red maid model");
        assertFalse(coord.contains("MODEL_SNOW_FOX"), "Must never hardcode temporary blue maid model");
        assertFalse(coord.contains(".discard()"), "Must never discard player-brought maids on match end/stop");
        assertTrue(coord.contains("maid.isTamed()"), "Must strictly recruit tamed player-owned maids");
        assertTrue(coord.contains("cleanupSession(s)"), "Match finish must cleanly release maids");

        String ballSrc = new String(Files.readAllBytes(resolveRepoFile(
                "common/src/main/java/io/github/hiroaaaa/ballsports/sport/soccer/entity/SoccerBallEntity.java")),
                StandardCharsets.UTF_8);
        assertTrue(ballSrc.contains("public boolean canHit()"), "SoccerBallEntity must override canHit() for direct pickup");
        assertTrue(ballSrc.contains("cannot_pickup_in_match"), "Active match balls must refuse casual sneak-pickup");
        assertTrue(ballSrc.contains("carrierLocalY = fieldBound ? sim.y : (sim.y - carrier.getY())"),
                "Free ball dribble must pass localY relative to carrier feet");
        assertTrue(ballSrc.contains("SoccerMatchMode.unpackPhase(matchHudMeta())"),
                "Client isMatchActive() must check Phase.FINISHED");

        String soccerSrc = new String(Files.readAllBytes(resolveRepoFile(
                "common/src/main/java/io/github/hiroaaaa/ballsports/sport/soccer/Soccer.java")),
                StandardCharsets.UTF_8);
        assertTrue(soccerSrc.contains("SoccerSpeedPolicy"), "Must grant mild Speed I via SoccerSpeedPolicy");
        assertTrue(soccerSrc.contains("StatusEffects.SPEED"), "Must apply Speed I status effect");
        assertFalse(soccerSrc.contains("soccer_dribble_pace"), "Legacy -0.16 dribble slowdown modifier must stay removed");
        assertFalse(soccerSrc.contains("StatusEffects.SLOWNESS"), "Must never apply vanilla Slowness potion (FOV distortion)");
    }

    @Test
    void freeBallSweepBoxStaysMinimalAndSurfaceMaterialsDifferentiateBounceAndRoll() {
        double[] bounds = new double[6];
        double r = SoccerFieldSpec.DEFAULT_BALL_RADIUS;
        SoccerFreeBallCollision.computeSweepBounds(10.0, 64.2, -5.0, 10.6, 64.1, -4.8, r, bounds);
        assertTrue(bounds[3] - bounds[0] < 1.2, "X query span must stay tiny, got " + (bounds[3] - bounds[0]));
        assertTrue(bounds[4] - bounds[1] < 1.0, "Y query span must stay tiny, got " + (bounds[4] - bounds[1]));
        assertTrue(bounds[5] - bounds[2] < 1.0, "Z query span must stay tiny, got " + (bounds[5] - bounds[2]));

        double grassApex = simulateDropApex(SoccerFreeBallCollision.RESTITUTION_TURF,
                SoccerFreeBallCollision.ROLL_DECEL_TURF, SoccerFreeBallCollision.SLIDE_FRICTION_TURF);
        double stoneApex = simulateDropApex(SoccerFreeBallCollision.RESTITUTION_STONE,
                SoccerFreeBallCollision.ROLL_DECEL_STONE, SoccerFreeBallCollision.SLIDE_FRICTION_STONE);
        double sandApex = simulateDropApex(SoccerFreeBallCollision.RESTITUTION_SAND,
                SoccerFreeBallCollision.ROLL_DECEL_SAND, SoccerFreeBallCollision.SLIDE_FRICTION_SAND);
        assertTrue(stoneApex > grassApex && grassApex > sandApex,
                "Expected stone > turf > sand bounce apex, got " + stoneApex + ", " + grassApex + ", " + sandApex);

        double grassRoll = simulateRollDistance(SoccerFreeBallCollision.RESTITUTION_TURF,
                SoccerFreeBallCollision.ROLL_DECEL_TURF, SoccerFreeBallCollision.SLIDE_FRICTION_TURF);
        double stoneRoll = simulateRollDistance(SoccerFreeBallCollision.RESTITUTION_STONE,
                SoccerFreeBallCollision.ROLL_DECEL_STONE, SoccerFreeBallCollision.SLIDE_FRICTION_STONE);
        assertTrue(stoneRoll > grassRoll, "Ball must roll farther on stone than grass");
    }

    @Test
    void freeBallReboundsOffLowWallAndSlabAndRidesOverThinLip() {
        double r = SoccerFieldSpec.DEFAULT_BALL_RADIUS;
        List<SoccerFreeBallCollision.ObstacleBox> scratch = new ArrayList<SoccerFreeBallCollision.ObstacleBox>();
        List<SoccerPhysics.Event> events = new ArrayList<SoccerPhysics.Event>();

        // Ground slab at y=[63..64] + low wall / half-slab at x=[3..4], y=[64..64.5].
        SoccerFreeBallCollision.BoxQuery wallQuery = (minX, minY, minZ, maxX, maxY, maxZ, out) -> {
            if (minY <= 64.0 && maxY >= 63.0) {
                out.add(new SoccerFreeBallCollision.ObstacleBox(-10, 63, -10, 10, 64, 10,
                        SoccerFreeBallCollision.RESTITUTION_TURF,
                        SoccerFreeBallCollision.ROLL_DECEL_TURF,
                        SoccerFreeBallCollision.SLIDE_FRICTION_TURF));
            }
            if (maxX >= 3.0 && minX <= 4.0 && maxY >= 64.0 && minY <= 64.5) {
                out.add(new SoccerFreeBallCollision.ObstacleBox(3.0, 64.0, -5.0, 4.0, 64.5, 5.0,
                        SoccerFreeBallCollision.RESTITUTION_STONE,
                        SoccerFreeBallCollision.ROLL_DECEL_STONE,
                        SoccerFreeBallCollision.SLIDE_FRICTION_STONE));
            }
        };

        SoccerPhysics.BallState ball = new SoccerPhysics.BallState();
        ball.setPosition(2.0, 64.0 + r, 0.0);
        ball.setVelocity(18.0, 0.0, 0.0);
        ball.onGround = true;
        boolean hitWall = false;
        for (int t = 0; t < 6; t++) {
            SoccerFreeBallCollision.stepTick(ball, r, wallQuery, scratch, events);
            for (SoccerPhysics.Event e : events) {
                if (e.kind == SoccerPhysics.EventKind.WALL_HIT) hitWall = true;
            }
        }
        assertTrue(hitWall, "Fast rolling ball must rebound off 0.5-block slab/wall face");
        assertTrue(ball.vu < 0.0, "Ball velocity must reverse X after hitting wall");
        assertTrue(ball.u < 3.0, "Ball must never tunnel through slab/wall");

        // Thin carpet lip (height 0.0625) should be stepped over smoothly without reversing.
        SoccerFreeBallCollision.BoxQuery carpetQuery = (minX, minY, minZ, maxX, maxY, maxZ, out) -> {
            out.add(new SoccerFreeBallCollision.ObstacleBox(-10, 63, -10, 10, 64, 10,
                    SoccerFreeBallCollision.RESTITUTION_TURF,
                    SoccerFreeBallCollision.ROLL_DECEL_TURF,
                    SoccerFreeBallCollision.SLIDE_FRICTION_TURF));
            if (maxX >= 1.0 && minX <= 2.0) {
                out.add(new SoccerFreeBallCollision.ObstacleBox(1.0, 64.0, -2.0, 2.0, 64.0625, 2.0,
                        SoccerFreeBallCollision.RESTITUTION_TURF,
                        SoccerFreeBallCollision.ROLL_DECEL_TURF,
                        SoccerFreeBallCollision.SLIDE_FRICTION_TURF));
            }
        };
        SoccerPhysics.BallState carpetBall = new SoccerPhysics.BallState();
        carpetBall.setPosition(0.5, 64.0 + r, 0.0);
        carpetBall.setVelocity(8.0, 0.0, 0.0);
        carpetBall.onGround = true;
        for (int t = 0; t < 5; t++) {
            SoccerFreeBallCollision.stepTick(carpetBall, r, carpetQuery, scratch, events);
        }
        assertTrue(carpetBall.u > 1.2 && carpetBall.vu > 0.0, "Ball must roll smoothly across thin carpet");
    }

    @Test
    void penaltyShootoutHandlesEarlyClinchSuddenDeathTimeoutAndHudMeta() {
        SoccerMatchMode m = new SoccerMatchMode();
        m.startPenaltyShootout(5);
        assertEquals(SoccerMatchMode.Mode.PENALTY_SHOOTOUT, m.mode());
        assertEquals(SoccerMatchMode.Phase.PENALTY_AIMING, m.phase());
        assertEquals(SoccerFieldSpec.TEAM_RED, m.currentTurnTeam());
        assertEquals(SoccerFieldSpec.TEAM_BLUE, m.currentPenaltyDefendingGoalSide());

        // Early clinch: RED scores 3, BLUE misses 3 -> RED leads 3-0 with only 2 BLUE attempts remaining!
        for (int i = 0; i < 3; i++) {
            assertTrue(m.markPenaltyKicked());
            assertTrue(m.resolvePenaltyAttempt(SoccerMatchMode.PenaltyOutcome.GOAL));
            advanceToNextKick(m);
            assertTrue(m.markPenaltyKicked());
            assertTrue(m.resolvePenaltyAttempt(SoccerMatchMode.PenaltyOutcome.SAVED));
            if (i < 2) {
                assertEquals(SoccerFieldSpec.TEAM_NONE, m.winnerTeam());
                assertEquals(SoccerMatchMode.TickEvent.NEXT_PENALTY_KICK, advanceToNextKick(m));
            }
        }
        assertEquals(SoccerFieldSpec.TEAM_RED, m.winnerTeam());
        assertEquals(SoccerMatchMode.TickEvent.MATCH_FINISHED, advanceToNextKick(m));
        assertEquals(SoccerMatchMode.Phase.FINISHED, m.phase());

        // Roundtrip HUD metadata packing.
        int meta = m.packHudMeta();
        assertEquals(SoccerMatchMode.Phase.FINISHED, SoccerMatchMode.unpackPhase(meta));
        assertEquals(SoccerFieldSpec.TEAM_RED, SoccerMatchMode.unpackWinnerTeam(meta));

        // Sudden death after 5-5 draw.
        m.startPenaltyShootout(5);
        for (int r = 0; r < 5; r++) {
            assertTrue(m.markPenaltyKicked());
            assertTrue(m.resolvePenaltyAttempt(SoccerMatchMode.PenaltyOutcome.GOAL));
            advanceToNextKick(m);
            assertTrue(m.markPenaltyKicked());
            assertTrue(m.resolvePenaltyAttempt(SoccerMatchMode.PenaltyOutcome.GOAL));
            assertEquals(SoccerFieldSpec.TEAM_NONE, m.winnerTeam());
            advanceToNextKick(m);
        }
        assertTrue(m.isSuddenDeath(), "After 5-5 tie shootout must enter sudden death");
        assertTrue(m.markPenaltyKicked());
        assertTrue(m.resolvePenaltyAttempt(SoccerMatchMode.PenaltyOutcome.GOAL));
        // Must NOT end before BLUE takes its equal sudden-death attempt!
        assertEquals(SoccerFieldSpec.TEAM_NONE, m.winnerTeam());
        advanceToNextKick(m);
        // Simulate AFK aiming timeout miss for BLUE -> RED wins!
        SoccerMatchMode.TickEvent timeoutEv = SoccerMatchMode.TickEvent.NONE;
        for (int t = 0; t < SoccerMatchMode.PENALTY_AIM_TIMEOUT_TICKS + 2; t++) {
            SoccerMatchMode.TickEvent e = m.tick();
            if (e != SoccerMatchMode.TickEvent.NONE) {
                timeoutEv = e;
                break;
            }
        }
        assertEquals(SoccerMatchMode.TickEvent.PENALTY_TIMEOUT_MISS, timeoutEv);
        assertEquals(SoccerFieldSpec.TEAM_RED, m.winnerTeam());
        assertEquals(SoccerMatchMode.TickEvent.MATCH_FINISHED, advanceToNextKick(m));

        // Cleanup back to sandbox.
        m.resetToSandbox();
        assertEquals(SoccerMatchMode.Mode.SANDBOX, m.mode());
        assertEquals(0, m.scoreRed());
        assertEquals(0, m.scoreBlue());
        assertFalse(m.isActive());
    }

    @Test
    void match3v3HandlesGoalLockKickoffResetAndTimerSettlement() {
        SoccerMatchMode m = new SoccerMatchMode();
        m.startMatch3v3(30);
        for (int t = 0; t < SoccerMatchMode.INTRO_TOSS_TICKS + SoccerMatchMode.INTRO_COUNTDOWN_TICKS; t++) {
            m.tick();
        }
        assertEquals(SoccerMatchMode.Mode.MATCH_3V3, m.mode());
        assertEquals(30, m.remainingSeconds());

        assertTrue(m.recordMatchGoal(SoccerFieldSpec.TEAM_RED));
        assertFalse(m.recordMatchGoal(SoccerFieldSpec.TEAM_BLUE)); // blocked during goal lock
        assertEquals(1, m.scoreRed());
        assertEquals(SoccerMatchMode.Phase.GOAL_LOCK, m.phase());

        SoccerMatchMode.TickEvent ev = SoccerMatchMode.TickEvent.NONE;
        for (int i = 0; i < SoccerMatchMode.GOAL_LOCK_TICKS; i++) {
            ev = m.tick();
        }
        assertEquals(SoccerMatchMode.TickEvent.KICKOFF_RESET, ev);
        assertEquals(SoccerMatchMode.Phase.KICKOFF_HOLD, m.phase());
        assertEquals(SoccerFieldSpec.TEAM_BLUE, m.kickoffTeam());
        for (int i = 0; i < SoccerMatchMode.KICKOFF_HOLD_TICKS; i++) {
            ev = m.tick();
        }
        assertEquals(SoccerMatchMode.Phase.PLAYING, m.phase());

        // Advance full remaining match duration -> RED wins 1:0.
        int guard = 0;
        while (ev != SoccerMatchMode.TickEvent.MATCH_FINISHED && guard++ < 1000) {
            ev = m.tick();
        }
        assertEquals(SoccerMatchMode.TickEvent.MATCH_FINISHED, ev);
        assertEquals(SoccerMatchMode.Phase.FINISHED, m.phase());
        assertEquals(SoccerFieldSpec.TEAM_RED, m.winnerTeam());
    }

    private static SoccerMatchMode.TickEvent advanceToNextKick(SoccerMatchMode m) {
        for (int i = 0; i < SoccerMatchMode.PENALTY_RESULT_PAUSE_TICKS + 2; i++) {
            SoccerMatchMode.TickEvent e = m.tick();
            if (e != SoccerMatchMode.TickEvent.NONE) {
                return e;
            }
        }
        return SoccerMatchMode.TickEvent.NONE;
    }

    private static double simulateDropApex(double rest, double rollDecel, double slide) {
        double r = SoccerFieldSpec.DEFAULT_BALL_RADIUS;
        List<SoccerFreeBallCollision.ObstacleBox> scratch = new ArrayList<SoccerFreeBallCollision.ObstacleBox>();
        SoccerFreeBallCollision.BoxQuery floor = (minX, minY, minZ, maxX, maxY, maxZ, out) ->
                out.add(new SoccerFreeBallCollision.ObstacleBox(-10, -1, -10, 10, 0, 10, rest, rollDecel, slide));
        SoccerPhysics.BallState b = new SoccerPhysics.BallState();
        b.setPosition(0, 3.0, 0);
        boolean bounced = false;
        double apex = 0.0;
        for (int t = 0; t < 60; t++) {
            double prevVy = b.vy;
            SoccerFreeBallCollision.stepTick(b, r, floor, scratch, null);
            if (!bounced && prevVy < 0.0 && b.vy > 0.0) bounced = true;
            if (bounced && b.y > apex) apex = b.y;
        }
        return apex;
    }

    private static double simulateRollDistance(double rest, double rollDecel, double slide) {
        double r = SoccerFieldSpec.DEFAULT_BALL_RADIUS;
        List<SoccerFreeBallCollision.ObstacleBox> scratch = new ArrayList<SoccerFreeBallCollision.ObstacleBox>();
        SoccerFreeBallCollision.BoxQuery floor = (minX, minY, minZ, maxX, maxY, maxZ, out) ->
                out.add(new SoccerFreeBallCollision.ObstacleBox(-100, -1, -10, 100, 0, 10, rest, rollDecel, slide));
        SoccerPhysics.BallState b = new SoccerPhysics.BallState();
        b.setPosition(0, r, 0);
        b.setVelocity(10.0, 0.0, 0.0);
        b.onGround = true;
        for (int t = 0; t < 120; t++) {
            SoccerFreeBallCollision.stepTick(b, r, floor, scratch, null);
        }
        return b.u;
    }
}
