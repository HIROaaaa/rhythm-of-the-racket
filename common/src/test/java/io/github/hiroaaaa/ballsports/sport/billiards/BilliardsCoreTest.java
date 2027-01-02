package io.github.hiroaaaa.ballsports.sport.billiards;

import io.github.hiroaaaa.ballsports.sport.billiards.core.ai.BilliardsAiSolver;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.AimState;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BallId;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BallState;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.PocketZone;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.ShotInput;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.TableDimensions;
import io.github.hiroaaaa.ballsports.sport.billiards.core.physics.BilliardsPhysics;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.BilliardsGameMode;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.BilliardsMatchEngine;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.BilliardsMatchFormat;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.DoublesTurnTracker;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.EightBallRuleEngine;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.EightBallRuleEngine.BallGroup;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.EightBallRuleEngine.FoulType;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.EightBallRuleEngine.MatchPhase;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.EightBallRuleEngine.PlayerSeat;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.EightBallRuleEngine.ShotOutcome;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.NineBallRuleEngine;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.SnookerRuleEngine;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.SnookerRuleEngine.SnookerTargetPhase;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * JUnit verification for Phase 1 pure-Java billiards physics, 8-ball rules, and AI solver.
 */
public class BilliardsCoreTest {

	private static final TableDimensions DIMS = TableDimensions.STANDARD_CHINESE_EIGHT_BALL;

	@Test
	void headOnAndObliqueCollisionsConserveMomentumAndDirections() {
		double r = DIMS.ballRadius();

		// Head-on pure elastic collision
		BallState cueHead = new BallState(BallId.CUE_BALL, -2.0 * r - 0.002, 0.0);
		cueHead.setVelocity(2.0, 0.0);
		cueHead.setSpinDirection(1.0, 0.0);
		cueHead.setSpinTop(2.0 / r);
		BallState objHead = new BallState(BallId.BALL_1, 0.0, 0.0);
		List<BallState> headList = Arrays.asList(cueHead, objHead);

		for (int i = 0; i < 6; i++) {
			BilliardsPhysics.step(headList, DIMS, 0.001, 1.0, null);
		}
		assertTrue(objHead.vx() > 1.95, "Object ball should receive nearly all forward momentum");
		assertTrue(Math.abs(cueHead.vx()) < 0.03, "Cue ball should stop cleanly on head-on elastic hit");
		assertEquals(2.0, cueHead.vx() + objHead.vx(), 0.01, "Total X momentum must be conserved");
		assertEquals(0.0, cueHead.vz() + objHead.vz(), 1.0e-6, "Total Z momentum must stay zero");

		// Oblique 30-degree cut collision (center offset z = R)
		BallState cueCut = new BallState(BallId.CUE_BALL, -0.20, 0.0);
		cueCut.setVelocity(2.4, 0.0);
		cueCut.setSpinDirection(1.0, 0.0);
		cueCut.setSpinTop(2.4 / r);
		BallState objCut = new BallState(BallId.BALL_2, 0.0, r);
		List<BallState> cutList = Arrays.asList(cueCut, objCut);

		for (int i = 0; i < 400; i++) {
			BilliardsPhysics.step(cutList, DIMS, BilliardsPhysics.DEFAULT_DT, 1.0, null);
			if (objCut.speed() > 0.2) {
				break;
			}
		}
		assertTrue(objCut.speed() > 1.5, "Cut object ball should accelerate along collision normal");
		assertTrue(cueCut.speed() > 0.8, "Cue ball should retain tangent speed");
		assertTrue(objCut.vx() > 0.0 && objCut.vz() > 0.0, "Object ball should depart into +X/+Z");
		assertTrue(cueCut.vx() > 0.0 && cueCut.vz() < 0.0, "Cue ball should deflect toward +X/-Z tangent");

		double dot = cueCut.vx() * objCut.vx() + cueCut.vz() * objCut.vz();
		double cosAngle = dot / (cueCut.speed() * objCut.speed());
		assertTrue(Math.abs(cosAngle) < 0.10, "Equal-mass elastic oblique cut must separate near 90 degrees");
		assertEquals(2.4, cueCut.vx() + objCut.vx(), 0.05, "Oblique X momentum conserved");
		assertEquals(0.0, cueCut.vz() + objCut.vz(), 0.05, "Oblique Z momentum conserved");
	}

	@Test
	void collisionTransfersOnlyNormalMomentumThenClothBuildsTargetRoll() {
		double r = DIMS.ballRadius();
		double yaw = 0.72;
		double nx = Math.cos(yaw);
		double nz = Math.sin(yaw);
		double[][] offsets = {{0.0, 0.95}, {0.0, -0.95}, {0.95, 0.0}, {-0.95, 0.0}};
		for (double[] offset : offsets) {
			BallState cue = new BallState(BallId.CUE_BALL, -2.0 * r * nx, -2.0 * r * nz);
			BallState target = new BallState(BallId.BALL_1, 0.0, 0.0);
			List<BallState> balls = Arrays.asList(cue, target);
			BilliardsPhysics.applyShot(cue, ShotInput.standard(yaw, 0.5, offset[0], offset[1]), DIMS);
			assertTrue(Math.max(Math.abs(cue.spinTop()), Math.abs(cue.spinSide())) > 50.0);

			boolean[] collided = {false};
			BilliardsPhysics.step(balls, DIMS, 0.001, new BilliardsPhysics.TraceRecorder() {
				@Override
				public void onBallCollision(BallState a, BallState b) {
					collided[0] = true;
					assertEquals(0.0, target.spinTop(), 1.0e-12);
					assertEquals(0.0, target.spinSide(), 1.0e-12);
					assertEquals(0.0, -nz * target.vx() + nx * target.vz(), 1.0e-12);
				}

				@Override
				public void onRailCollision(BallState ball) {
				}

				@Override
				public void onBallPocketed(BallState ball, PocketZone pocket) {
				}
			});
			assertTrue(collided[0]);
			assertTrue(target.speed() > 2.0);
			assertEquals(0.0, target.spinSide(), 1.0e-12);
			assertTrue(target.spinTop() * r < 0.01, "One cloth step can only induce a small amount of roll");
			for (int step = 0; step < 145; step++) {
				BilliardsPhysics.step(Collections.singletonList(target), DIMS, 0.002);
			}
			assertTrue(target.spinTop() * r > 1.0);
			assertEquals(0.0, -nz * target.spinDirX() + nx * target.spinDirZ(), 1.0e-8);
			assertEquals(1.0, target.rotationX() * target.rotationX() + target.rotationY() * target.rotationY()
					+ target.rotationZ() * target.rotationZ() + target.rotationW() * target.rotationW(), 1.0e-12);
		}
	}

	@Test
	void clearOffCenterEntriesDropWithoutReversing() {
		for (TableDimensions dims : Arrays.asList(DIMS, TableDimensions.STANDARD_SNOOKER)) {
			double r = dims.ballRadius();
			for (PocketZone pocket : dims.pockets()) {
				for (double speed : new double[]{0.28, 0.55, 1.1}) {
					for (int side : new int[]{-1, 1}) {
						double sx = Math.signum(pocket.x());
						double sz = Math.signum(pocket.z());
						boolean alongX = pocket.isCorner() && side < 0;
						double x = pocket.isCorner() ? sx * (dims.halfLength() - (alongX ? 0.06 : 0.052))
								: side * 0.012;
						double z = sz * (dims.halfWidth() - (alongX ? 0.052 : 0.06));
						BallState ball = new BallState(BallId.BALL_1, x, z);
						double angle = pocket.isCorner() ? Math.PI / 4 : Math.PI / 2;
						ball.setVelocity(sx * speed * Math.cos(angle), sz * speed * Math.sin(angle));
						ball.setSpinTop(speed / r);
						ball.setSpinDirection(ball.vx() / speed, ball.vz() / speed);
						for (int i = 0; i < 160 && !ball.isPocketed(); i++) {
							BilliardsPhysics.step(Collections.singletonList(ball), dims, BilliardsPhysics.DEFAULT_DT);
							assertTrue((alongX ? sx * ball.vx() : sz * ball.vz()) >= 0.0, pocket.name());
						}
						assertEquals(pocket.id(), ball.pocketId(), pocket.name() + " speed " + speed);
					}
				}
			}
		}
	}

	@Test
	void railHuggersAndJawGrazesStayUpButCleanLinesFindAllSixWells() {
		for (TableDimensions dims : Arrays.asList(DIMS, TableDimensions.STANDARD_SNOOKER)) {
			double r = dims.ballRadius();
			for (double side : new double[]{-1.0, 1.0}) {
				BallState sideRunner = new BallState(BallId.BALL_1, -0.30, side * (dims.halfWidth() - r));
				sideRunner.setVelocity(1.1, 0.0);
				sideRunner.setSpinTop(1.1 / r);
				for (int step = 0; step < 140; step++) {
					BilliardsPhysics.step(Collections.singletonList(sideRunner), dims, BilliardsPhysics.DEFAULT_DT);
				}
				assertTrue(sideRunner.x() > 0.20);
				assertEquals(side * (dims.halfWidth() - r), sideRunner.z(), 1.0e-7);
				assertFalse(sideRunner.isPocketed());

				double jawX = dims.cushions().get(1).start - r * 0.3;
				BallState graze = new BallState(BallId.BALL_1, jawX, side * (dims.halfWidth() - 0.09));
				graze.setVelocity(0.0, side * 1.2);
				for (int step = 0; step < 32; step++) {
					BilliardsPhysics.step(Collections.singletonList(graze), dims, BilliardsPhysics.DEFAULT_DT);
				}
				assertFalse(graze.isPocketed());
				assertTrue(graze.vz() * side < 0.0, "Pocket jaw should send the grazing ball back onto the bed");
			}
			for (PocketZone pocket : dims.pockets()) {
				double outwardX = pocket.isCorner() ? Math.signum(pocket.x()) : 0.0;
				double outwardZ = Math.signum(pocket.z());
				BallState entry = new BallState(BallId.BALL_1,
						pocket.x() - 0.24 * outwardX, pocket.z() - 0.24 * outwardZ);
				entry.setVelocity(outwardX, outwardZ);
				for (int step = 0; step < 90 && !entry.isPocketed(); step++) {
					BilliardsPhysics.step(Collections.singletonList(entry), dims, BilliardsPhysics.DEFAULT_DT);
				}
				assertTrue(entry.isPocketed(), pocket.name());
				assertEquals(pocket.id(), entry.pocketId());
				assertTrue(pocket.captures(entry.x(), entry.z()));
				assertTrue(Math.abs(entry.x()) > dims.halfLength() || Math.abs(entry.z()) > dims.halfWidth());
			}
		}
	}

	@Test
	void followAndDrawSpinDriveCueBallForwardAndBackwardAfterImpact() {
		// Shoot toward center of the side pocket so object ball pockets without rail rebound
		double yawToSideTop = -Math.PI * 0.5;

		// Follow (high topspin): cue ball follows forward past object ball's original z = -0.15
		BallState cueFollow = new BallState(BallId.CUE_BALL, 0.0, 0.15);
		BallState objFollow = new BallState(BallId.BALL_1, 0.0, -0.15);
		BilliardsPhysics.ShotTrace followTrace = BilliardsPhysics.simulateShot(
				Arrays.asList(cueFollow, objFollow), DIMS, new ShotInput(yawToSideTop, 0.35, 0.0, 0.75, false));
		assertTrue(followTrace.isSettled());
		assertTrue(objFollow.isPocketed(), "Object ball should pocket cleanly into SIDE_TOP");
		assertTrue(cueFollow.isPocketed() || cueFollow.z() < -0.25,
				"Follow topspin should drive cue ball forward past impact z=-0.15, got z=" + cueFollow.z());

		// Draw (heavy backspin): cue ball reverses back behind starting z = 0.05 without hitting rail
		BallState cueDraw = new BallState(BallId.CUE_BALL, 0.0, 0.05);
		BallState objDraw = new BallState(BallId.BALL_2, 0.0, -0.20);
		BilliardsPhysics.ShotTrace drawTrace = BilliardsPhysics.simulateShot(
				Arrays.asList(cueDraw, objDraw), DIMS, new ShotInput(yawToSideTop, 0.30, 0.0, -0.75, false));
		assertTrue(drawTrace.isSettled());
		assertTrue(objDraw.isPocketed(), "Object ball should pocket cleanly into SIDE_TOP");
		assertFalse(cueDraw.isPocketed());
		assertTrue(cueDraw.z() > 0.20,
				"Draw backspin should pull cue ball backward behind start z=0.05, got z=" + cueDraw.z());
	}

	@Test
	void cushionReboundFollowsRestitutionAndEnglishDeflection() {
		// Straight perpendicular bounce with zero English
		BallState straight = new BallState(BallId.CUE_BALL, DIMS.halfLength() - DIMS.ballRadius() - 0.04, 0.0);
		straight.setVelocity(2.5, 0.0);
		straight.setSpinDirection(1.0, 0.0);
		straight.setSpinTop(2.5 / DIMS.ballRadius());
		List<BallState> straightList = Arrays.asList(straight);
		for (int i = 0; i < 20; i++) {
			BilliardsPhysics.step(straightList, DIMS, BilliardsPhysics.DEFAULT_DT);
		}
		assertTrue(straight.vx() < -1.5, "Straight rail hit should reverse X velocity");
		assertEquals(0.0, straight.vz(), 1.0e-5, "Center rail hit should have zero Z drift");

		// Oblique rail hit preserves tangent sign and flips normal sign
		BallState oblique = new BallState(BallId.CUE_BALL, DIMS.halfLength() - DIMS.ballRadius() - 0.04, -0.20);
		oblique.setVelocity(2.0, 1.0);
		oblique.setSpinDirection(2.0, 1.0);
		List<BallState> obliqueList = Arrays.asList(oblique);
		for (int i = 0; i < 20; i++) {
			BilliardsPhysics.step(obliqueList, DIMS, BilliardsPhysics.DEFAULT_DT);
		}
		assertTrue(oblique.vx() < -1.2 && oblique.vz() > 0.7,
				"Oblique hit on +X rail should reverse vx while keeping +vz");

		// Right English vs Left English on perpendicular approach to far (+X) rail
		BallState rightEng = new BallState(BallId.CUE_BALL, 0.90, 0.0);
		BilliardsPhysics.simulateShot(Arrays.asList(rightEng), DIMS, ShotInput.standard(0.0, 0.65, 0.75, 0.0));

		BallState leftEng = new BallState(BallId.CUE_BALL, 0.90, 0.0);
		BilliardsPhysics.simulateShot(Arrays.asList(leftEng), DIMS, ShotInput.standard(0.0, 0.65, -0.75, 0.0));

		assertTrue(rightEng.z() > 0.12, "Right English should deflect +Z off far rail, got z=" + rightEng.z());
		assertTrue(leftEng.z() < -0.12, "Left English should deflect -Z off far rail, got z=" + leftEng.z());
	}

	@Test
	void initialRackAndLegalBreakWorkPerChineseEightBallRules() {
		List<BallState> rack = EightBallRuleEngine.createInitialRack(DIMS);
		assertEquals(16, rack.size());

		Set<BallId> seen = new HashSet<BallId>();
		BallState eight = null;
		for (int i = 0; i < rack.size(); i++) {
			BallState b = rack.get(i);
			seen.add(b.id());
			if (b.id() == BallId.BALL_8) {
				eight = b;
			}
		}
		assertEquals(16, seen.size(), "Rack must contain all 16 distinct balls");
		assertNotNull(eight);
		assertTrue(eight.x() > DIMS.footSpotX());
		assertEquals(0.0, eight.z(), 1.0e-6, "8-ball must sit on triangle centerline");

		double minSpacing = 2.0 * DIMS.ballRadius();
		for (int i = 0; i < rack.size(); i++) {
			for (int j = i + 1; j < rack.size(); j++) {
				BallState a = rack.get(i);
				BallState b = rack.get(j);
				assertTrue(Math.hypot(b.x() - a.x(), b.z() - a.z()) >= minSpacing - 1.0e-6,
						"Rack balls must not overlap: " + a.id() + " vs " + b.id());
			}
		}

		EightBallRuleEngine engine = new EightBallRuleEngine(DIMS);
		ShotOutcome breakOutcome = engine.playShot(ShotInput.standard(0.0, 0.98, 0.0, 0.10));
		assertFalse(breakOutcome.isFoul(), "Full-power head-on break should be legal, foul=" + breakOutcome.foulType());
		assertEquals(MatchPhase.IN_PROGRESS, engine.phase());
		assertEquals(BallGroup.OPEN, engine.groupOf(PlayerSeat.PLAYER_ONE));
	}

	@Test
	void groupAssignmentScratchFoulFreeBallAndEightBallWinLoss() {
		// 1) Open table group assignment (potting solid ball 2)
		List<BallState> openBalls = Arrays.asList(
				new BallState(BallId.CUE_BALL, 0.85, -0.35),
				new BallState(BallId.BALL_2, 1.05, -0.49),
				new BallState(BallId.BALL_10, -0.40, 0.25),
				new BallState(BallId.BALL_8, 0.0, 0.0)
		);
		EightBallRuleEngine openEngine = new EightBallRuleEngine(
				DIMS, openBalls, PlayerSeat.PLAYER_ONE, BallGroup.OPEN, BallGroup.OPEN, MatchPhase.IN_PROGRESS);
		double yawToPocket = Math.atan2(-0.49 - (-0.35), 1.05 - 0.85);
		ShotOutcome potSolid = openEngine.playShot(ShotInput.standard(yawToPocket, 0.50, 0.0, 0.0));
		assertFalse(potSolid.isFoul());
		assertTrue(potSolid.groupsAssignedNow());
		assertTrue(potSolid.turnContinues());
		assertEquals(BallGroup.SOLIDS, openEngine.groupOf(PlayerSeat.PLAYER_ONE));
		assertEquals(BallGroup.STRIPES, openEngine.groupOf(PlayerSeat.PLAYER_TWO));

		// 2) Cue ball scratch grants opponent ball-in-hand & placement validation works
		List<BallState> scratchBalls = Arrays.asList(
				new BallState(BallId.CUE_BALL, 1.05, -0.45),
				new BallState(BallId.BALL_3, -0.40, 0.0),
				new BallState(BallId.BALL_11, -0.20, 0.30),
				new BallState(BallId.BALL_8, 0.20, 0.20)
		);
		EightBallRuleEngine scratchEngine = new EightBallRuleEngine(
				DIMS, scratchBalls, PlayerSeat.PLAYER_ONE, BallGroup.SOLIDS, BallGroup.STRIPES, MatchPhase.IN_PROGRESS);
		PocketZone corner = DIMS.pockets().get(1);
		ShotOutcome scratch = scratchEngine.playShot(
				ShotInput.standard(Math.atan2(corner.z() - (-0.45), corner.x() - 1.05), 0.55, 0.0, 0.0));
		assertTrue(scratch.isFoul());
		assertEquals(FoulType.SCRATCH_CUE_BALL, scratch.foulType());
		assertTrue(scratch.isBallInHandNext());
		assertEquals(PlayerSeat.PLAYER_TWO, scratchEngine.currentShooter());
		assertEquals(MatchPhase.BALL_IN_HAND, scratchEngine.phase());
		assertFalse(scratchEngine.placeCueBall(-0.40, 0.0), "Cannot place cue ball overlapping ball 3");
		assertFalse(scratchEngine.placeCueBall(DIMS.halfLength() + 0.1, 0.0), "Cannot place out of bounds");
		assertTrue(scratchEngine.placeCueBall(-0.80, -0.20), "Valid open bed placement must succeed");
		assertEquals(MatchPhase.IN_PROGRESS, scratchEngine.phase());

		// 3) Early 8-ball pocketed while group balls remain -> instant loss
		List<BallState> earlyEightBalls = Arrays.asList(
				new BallState(BallId.CUE_BALL, 0.90, -0.35),
				new BallState(BallId.BALL_4, -0.50, 0.20),
				new BallState(BallId.BALL_8, 1.08, -0.50)
		);
		EightBallRuleEngine earlyEightEngine = new EightBallRuleEngine(
				DIMS, earlyEightBalls, PlayerSeat.PLAYER_ONE, BallGroup.SOLIDS, BallGroup.STRIPES, MatchPhase.IN_PROGRESS);
		BilliardsPhysics.ShotTrace earlyTrace = new BilliardsPhysics.ShotTrace(
				BallId.BALL_8, Arrays.asList(BallId.BALL_8), true,
				new HashSet<BallId>(), 1, 1, 1.0, true);
		ShotOutcome earlyLoss = earlyEightEngine.evaluateShotTrace(earlyTrace, false);
		assertTrue(earlyLoss.isFoul());
		assertEquals(FoulType.EARLY_EIGHT_BALL, earlyLoss.foulType());
		assertEquals(MatchPhase.FINISHED, earlyLoss.nextPhase());
		assertEquals(PlayerSeat.PLAYER_TWO, earlyLoss.winner());

		// 4) Cleared group + legal 8-ball pocketed -> win
		List<BallState> winBalls = Arrays.asList(
				new BallState(BallId.CUE_BALL, 0.90, -0.35),
				new BallState(BallId.BALL_12, -0.50, 0.20),
				new BallState(BallId.BALL_8, 1.10, -0.51)
		);
		EightBallRuleEngine winEngine = new EightBallRuleEngine(
				DIMS, winBalls, PlayerSeat.PLAYER_ONE, BallGroup.SOLIDS, BallGroup.STRIPES, MatchPhase.IN_PROGRESS);
		BilliardsPhysics.ShotTrace winTrace = new BilliardsPhysics.ShotTrace(
				BallId.BALL_8, Arrays.asList(BallId.BALL_8), true,
				new HashSet<BallId>(), 1, 1, 1.0, true);
		ShotOutcome winOutcome = winEngine.evaluateShotTrace(winTrace, true);
		assertFalse(winOutcome.isFoul());
		assertEquals(MatchPhase.FINISHED, winOutcome.nextPhase());
		assertEquals(PlayerSeat.PLAYER_ONE, winOutcome.winner());

		// 5) Cleared group + 8-ball pocketed WITH cue scratch -> loss
		EightBallRuleEngine scratchEightEngine = new EightBallRuleEngine(
				DIMS, winBalls, PlayerSeat.PLAYER_ONE, BallGroup.SOLIDS, BallGroup.STRIPES, MatchPhase.IN_PROGRESS);
		BilliardsPhysics.ShotTrace scratchEightTrace = new BilliardsPhysics.ShotTrace(
				BallId.BALL_8, Arrays.asList(BallId.BALL_8, BallId.CUE_BALL), true,
				new HashSet<BallId>(), 1, 1, 1.0, true);
		ShotOutcome scratchEightLoss = scratchEightEngine.evaluateShotTrace(scratchEightTrace, true);
		assertTrue(scratchEightLoss.isFoul());
		assertEquals(MatchPhase.FINISHED, scratchEightLoss.nextPhase());
		assertEquals(PlayerSeat.PLAYER_TWO, scratchEightLoss.winner());
	}

	@Test
	void aiSolverPotsOpenTargetsAndEscapesSnookers() {
		// Clear straight-in setup toward top-right corner
		List<BallState> clearLayout = Arrays.asList(
				new BallState(BallId.CUE_BALL, 0.60, -0.15),
				new BallState(BallId.BALL_5, 0.95, -0.40),
				new BallState(BallId.BALL_13, -0.50, 0.30),
				new BallState(BallId.BALL_8, -0.20, 0.0)
		);
		ShotInput aiPot = BilliardsAiSolver.solveShot(DIMS, clearLayout, BallGroup.SOLIDS, false);
		assertNotNull(aiPot);
		assertTrue(Double.isFinite(aiPot.yaw()) && aiPot.power() > 0.1);

		BilliardsPhysics.ShotTrace trace = BilliardsPhysics.simulateShot(clearLayout, DIMS, aiPot);
		assertEquals(BallId.BALL_5, trace.firstHitBall());
		assertTrue(trace.pocketedOrder().contains(BallId.BALL_5),
				"AI solver should pocket clear target BALL_5");

		// Heavily snookered layout (wall of opponent stripes blocking direct path to BALL_6)
		List<BallState> snookered = Arrays.asList(
				new BallState(BallId.CUE_BALL, -0.50, 0.0),
				new BallState(BallId.BALL_9, -0.20, -0.06),
				new BallState(BallId.BALL_10, -0.20, 0.0),
				new BallState(BallId.BALL_11, -0.20, 0.06),
				new BallState(BallId.BALL_6, 0.40, 0.0),
				new BallState(BallId.BALL_8, 0.70, 0.25)
		);
		ShotInput escape = BilliardsAiSolver.solveShot(DIMS, snookered, BallGroup.SOLIDS, false);
		assertNotNull(escape);
		assertTrue(Double.isFinite(escape.yaw()) && escape.power() > 0.1);

		double[] freeSpot = BilliardsAiSolver.chooseFreeBallPlacement(DIMS, snookered, BallGroup.SOLIDS, false);
		assertEquals(2, freeSpot.length);
		assertTrue(EightBallRuleEngine.isValidCueBallPlacement(DIMS, snookered, freeSpot[0], freeSpot[1], false));

		// Verify AimState defaults have aim guide disabled and rest-cue modifier wired
		AimState defaultAim = AimState.initialDefault();
		assertFalse(defaultAim.isAimGuideEnabled());
		assertFalse(defaultAim.isUsingRestCue());
		ShotInput restShot = new ShotInput(0.0, 0.80, 0.50, 0.50, true);
		assertTrue(restShot.effectivePower() < 0.80 && restShot.restReachExtension() > 0.5);
	}

	@Test
	void highSpeedCueBallAtPocketsAndJawsNeverEscapesTable() {
		List<PocketZone> pockets = DIMS.pockets();
		for (int p = 0; p < pockets.size(); p++) {
			PocketZone pocket = pockets.get(p);
			// Sweep direct pocket shot and +/-8 deg jaw offsets at extreme 12 m/s velocity
			double[] offsetAnglesDeg = new double[]{0.0, -8.0, 8.0, -16.0, 16.0};
			for (int a = 0; a < offsetAnglesDeg.length; a++) {
				double startX = pocket.x() * 0.62;
				double startZ = pocket.z() * 0.62;
				double yaw = Math.atan2(pocket.z() - startZ, pocket.x() - startX) + Math.toRadians(offsetAnglesDeg[a]);
				BallState cue = new BallState(BallId.CUE_BALL, startX, startZ);
				cue.setVelocity(12.0 * Math.cos(yaw), 12.0 * Math.sin(yaw));
				List<BallState> single = Arrays.asList(cue);
				for (int step = 0; step < 300; step++) {
					BilliardsPhysics.step(single, DIMS, BilliardsPhysics.DEFAULT_DT);
					if (!cue.isPocketed()) {
						boolean onBed = Math.abs(cue.x()) <= DIMS.halfLength() + 1.0e-6
								&& Math.abs(cue.z()) <= DIMS.halfWidth() + 1.0e-6;
						assertTrue(onBed || DIMS.isInsideAnyPocketMouth(cue.x(), cue.z()),
								"Cue ball escaped the bed and recess at " + pocket.name());
					}
				}
			}
		}

		// Also run full power=1.0 shots aimed cleanly into every corner and side pocket mouth
		for (int p = 0; p < pockets.size(); p++) {
			PocketZone pocket = pockets.get(p);
			double startX = pocket.x() * 0.55;
			double startZ = pocket.z() * 0.55;
			double yaw = Math.atan2(pocket.z() - startZ, pocket.x() - startX);
			BallState cue = new BallState(BallId.CUE_BALL, startX, startZ);
			BilliardsPhysics.simulateShot(Arrays.asList(cue), DIMS, ShotInput.standard(yaw, 1.0, 0.25, 0.25));
			assertTrue(cue.isPocketed()
							|| (Math.abs(cue.x()) <= DIMS.halfLength() - DIMS.ballRadius() + 1.0e-6
							&& Math.abs(cue.z()) <= DIMS.halfWidth() - DIMS.ballRadius() + 1.0e-6),
					"Direct full-power pocket shot must either pocket or stay strictly bounded at " + pocket.name());
		}
	}

	@Test
	void fullPowerBreakScattersRackLegallyWithoutEscapingTable() {
		EightBallRuleEngine engine = new EightBallRuleEngine(DIMS);
		List<BallState> initialRack = EightBallRuleEngine.createInitialRack(DIMS);
		ShotOutcome breakOutcome = engine.playShot(ShotInput.standard(0.0, 1.0, 0.0, 0.15));

		assertFalse(breakOutcome.isFoul(), "Full-power break should be legal, foul=" + breakOutcome.foulType());
		int scattered = 0;
		for (int i = 0; i < initialRack.size(); i++) {
			BallState orig = initialRack.get(i);
			BallState now = engine.findBall(orig.id());
			assertNotNull(now);
			if (!now.isPocketed()) {
				assertTrue(Math.abs(now.x()) <= DIMS.halfLength() - DIMS.ballRadius() + 1.0e-5,
						"Break ball X exceeded bounds: " + now.id() + " x=" + now.x());
				assertTrue(Math.abs(now.z()) <= DIMS.halfWidth() - DIMS.ballRadius() + 1.0e-5,
						"Break ball Z exceeded bounds: " + now.id() + " z=" + now.z());
			}
			if (orig.id().isObjectBall()
					&& (now.isPocketed() || Math.hypot(now.x() - orig.x(), now.z() - orig.z()) > 0.15)) {
				scattered++;
			}
		}
		assertTrue(scattered >= 8, "Full power=1.0 break must explosively scatter >= 8 object balls, got " + scattered);
	}

	@Test
	void nineBallDiamondRackLowestContactFoulAndGoldenWin() {
		List<BallState> rack = NineBallRuleEngine.createInitialRack(DIMS);
		assertEquals(10, rack.size(), "9-Ball rack must contain cue ball + 1..9");
		BallState nineSpot = null;
		for (int i = 0; i < rack.size(); i++) {
			if (rack.get(i).id() == BallId.BALL_9) {
				nineSpot = rack.get(i);
			}
		}
		assertNotNull(nineSpot);
		assertEquals(0.0, nineSpot.z(), 1.0e-6, "9-ball must sit in dead center of diamond");

		// Hitting 5-ball first when 1-ball is still on table is WRONG_FIRST_CONTACT foul + respot 9 if potted
		NineBallRuleEngine engine = new NineBallRuleEngine(DIMS, rack, PlayerSeat.PLAYER_ONE, MatchPhase.IN_PROGRESS);
		BilliardsPhysics.ShotTrace foulTrace = new BilliardsPhysics.ShotTrace(
				BallId.BALL_5,
				Arrays.asList(BallId.BALL_9),
				true,
				new LinkedHashSet<BallId>(Arrays.asList(BallId.BALL_5)),
				1, 1, 0.5, true);
		ShotOutcome foulOut = engine.evaluateShotTrace(foulTrace, BallId.BALL_1);
		assertTrue(foulOut.isFoul());
		assertEquals(FoulType.WRONG_FIRST_CONTACT, foulOut.foulType());
		assertTrue(foulOut.isBallInHandNext());
		assertEquals(PlayerSeat.PLAYER_TWO, engine.currentShooter());
		assertFalse(engine.findBall(BallId.BALL_9).isPocketed(), "9-ball potted on foul must respot");

		// Legal lowest-ball hit (1-ball) with 9-ball potted via combo/Golden-9 wins immediately
		NineBallRuleEngine winEngine = new NineBallRuleEngine(DIMS);
		BilliardsPhysics.ShotTrace legalCombo = new BilliardsPhysics.ShotTrace(
				BallId.BALL_1,
				Arrays.asList(BallId.BALL_9),
				true,
				new LinkedHashSet<BallId>(Arrays.asList(BallId.BALL_1, BallId.BALL_2, BallId.BALL_3, BallId.BALL_4)),
				5, 4, 1.0, true);
		ShotOutcome winOut = winEngine.evaluateShotTrace(legalCombo, BallId.BALL_1);
		assertFalse(winOut.isFoul());
		assertEquals(MatchPhase.FINISHED, winEngine.phase());
		assertEquals(PlayerSeat.PLAYER_ONE, winEngine.winner());
	}

	@Test
	void snookerSmallerBallsAlternatingScoringColorRespotAndClearance() {
		TableDimensions snookerDims = TableDimensions.snooker();
		assertTrue(snookerDims.ballRadius() < DIMS.ballRadius(),
				"Snooker balls must be physically smaller than pool balls");
		List<BallState> snookerRack = SnookerRuleEngine.createInitialRack(snookerDims);
		assertEquals(22, snookerRack.size(), "Snooker initial rack must contain 22 balls");

		SnookerRuleEngine engine = new SnookerRuleEngine(snookerDims);
		BallState cue = engine.findBall(BallId.CUE_BALL);
		assertTrue(snookerDims.isInsideSnookerD(cue.x(), cue.z()), "Snooker cue ball must start inside D");

		// 1. Pot Red (+1 pt) -> turn continues onto ANY_COLOR
		engine.findBall(BallId.BALL_1).markPocketed(1);
		ShotOutcome redOut = engine.evaluateShotTrace(new BilliardsPhysics.ShotTrace(
				BallId.BALL_1, Arrays.asList(BallId.BALL_1), false, Collections.<BallId>emptySet(), 1, 0, 0.4, true),
				SnookerTargetPhase.RED, 0);
		assertFalse(redOut.isFoul());
		assertTrue(redOut.turnContinues());
		assertEquals(1, engine.scoreTeamA());
		assertEquals(SnookerTargetPhase.ANY_COLOR, engine.targetPhase());

		// 2. Pot Black (+7 pts) while reds remain -> score becomes 8, Black respots automatically
		engine.findBall(BallId.SNOOKER_BLACK).markPocketed(1);
		ShotOutcome blackOut = engine.evaluateShotTrace(new BilliardsPhysics.ShotTrace(
				BallId.SNOOKER_BLACK, Arrays.asList(BallId.SNOOKER_BLACK), false, Collections.<BallId>emptySet(), 1, 0, 0.4, true),
				SnookerTargetPhase.ANY_COLOR, 0);
		assertFalse(blackOut.isFoul());
		assertTrue(blackOut.turnContinues());
		assertEquals(8, engine.scoreTeamA());
		assertEquals(SnookerTargetPhase.RED, engine.targetPhase());
		assertFalse(engine.findBall(BallId.SNOOKER_BLACK).isPocketed(), "Black must respot while reds remain");

		// 3. Foul on pink awards 6 pts to opponent Team B & respots pink
		engine.findBall(BallId.SNOOKER_PINK).markPocketed(0);
		ShotOutcome foulOut = engine.evaluateShotTrace(new BilliardsPhysics.ShotTrace(
				BallId.SNOOKER_PINK, Arrays.asList(BallId.SNOOKER_PINK, BallId.CUE_BALL), false, Collections.<BallId>emptySet(), 1, 0, 0.4, true),
				SnookerTargetPhase.RED, 0);
		assertTrue(foulOut.isFoul());
		assertEquals(6, engine.scoreTeamB());
		assertEquals(PlayerSeat.PLAYER_TWO, engine.currentShooter());
		assertFalse(engine.findBall(BallId.SNOOKER_PINK).isPocketed(), "Pink potted on foul must respot");
		assertEquals(MatchPhase.BALL_IN_HAND, engine.phase());

		// 4. Snooker AI solver & D placement return valid legal outputs
		ShotInput aiBreak = BilliardsAiSolver.solveShotForMode(
				snookerDims, snookerRack, new SnookerRuleEngine(snookerDims).legalTargetBalls(),
				BilliardsGameMode.SNOOKER, true, 1.0);
		assertEquals(1.0, aiBreak.power(), 1.0e-9);
		double[] dPos = BilliardsAiSolver.chooseFreeBallPlacementForMode(
				snookerDims, engine.balls(), engine.legalTargetBalls(), true, true);
		assertTrue(SnookerRuleEngine.isValidSnookerDPlacement(snookerDims, engine.balls(), dPos[0], dPos[1]));
	}

	@Test
	void doublesTurnTrackerRotatesAcrossAllFourSeatsProperly() {
		BilliardsMatchEngine match = new BilliardsMatchEngine(
				BilliardsGameMode.NINE_BALL, BilliardsMatchFormat.DOUBLES, DIMS);
		DoublesTurnTracker tt = match.turnTracker();
		assertEquals(0, tt.activeSeatIndex(PlayerSeat.PLAYER_ONE));

		// Legal break with miss switches A1(0) -> B1(1)
		match.evaluateShotTrace(new BilliardsPhysics.ShotTrace(
				BallId.BALL_1, Collections.<BallId>emptyList(), true,
				new LinkedHashSet<BallId>(Arrays.asList(BallId.BALL_1, BallId.BALL_2, BallId.BALL_3, BallId.BALL_4)),
				4, 4, 0.8, true), match.prepareBeforeShot());
		assertEquals(PlayerSeat.PLAYER_TWO, match.currentTeam());
		assertEquals(1, match.currentSeatIndex());

		// Team B misses -> switches B1(1) -> A2(2)
		match.evaluateShotTrace(new BilliardsPhysics.ShotTrace(
				BallId.BALL_1, Collections.<BallId>emptyList(), true,
				new LinkedHashSet<BallId>(Arrays.asList(BallId.BALL_1)),
				1, 1, 0.5, true), match.prepareBeforeShot());
		assertEquals(PlayerSeat.PLAYER_ONE, match.currentTeam());
		assertEquals(2, match.currentSeatIndex());

		// A2 pots 1-ball -> A2 keeps shooting (stays seat 2)
		BilliardsMatchEngine.PreShotSnapshot potSnap = match.prepareBeforeShot();
		match.findBall(BallId.BALL_1).markPocketed(1);
		match.evaluateShotTrace(new BilliardsPhysics.ShotTrace(
				BallId.BALL_1, Arrays.asList(BallId.BALL_1), false,
				Collections.<BallId>emptySet(), 1, 0, 0.4, true), potSnap);
		assertEquals(2, match.currentSeatIndex());

		// A2 misses -> switches A2(2) -> B2(3)
		match.evaluateShotTrace(new BilliardsPhysics.ShotTrace(
				BallId.BALL_2, Collections.<BallId>emptyList(), true,
				new LinkedHashSet<BallId>(Arrays.asList(BallId.BALL_2)),
				1, 1, 0.5, true), match.prepareBeforeShot());
		assertEquals(3, match.currentSeatIndex());

		// B2 misses -> wraps cleanly back to A1(0)
		match.evaluateShotTrace(new BilliardsPhysics.ShotTrace(
				BallId.BALL_2, Collections.<BallId>emptyList(), true,
				new LinkedHashSet<BallId>(Arrays.asList(BallId.BALL_2)),
				1, 1, 0.5, true), match.prepareBeforeShot());
		assertEquals(0, match.currentSeatIndex());
	}
}
