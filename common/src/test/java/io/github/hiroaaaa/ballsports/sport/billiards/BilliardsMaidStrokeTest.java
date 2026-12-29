package io.github.hiroaaaa.ballsports.sport.billiards;

import io.github.hiroaaaa.ballsports.sport.billiards.core.ai.BilliardsDifficulty;
import io.github.hiroaaaa.ballsports.sport.billiards.core.ai.BilliardsMaidStateLogic;
import io.github.hiroaaaa.ballsports.sport.billiards.core.ai.BilliardsMaidStateLogic.Phase;
import io.github.hiroaaaa.ballsports.sport.billiards.core.ai.BilliardsMaidStateLogic.Stroke;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BilliardsCueGeometry;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class BilliardsMaidStrokeTest {
	@Test
	void higherDifficultySettlesSoonerWithoutSkippingTheStroke() {
		int previous = 80;
		for (BilliardsDifficulty difficulty : BilliardsDifficulty.values()) {
			Stroke stroke = new Stroke();
			stroke.walk();
			int tick = 0;
			while (tick < 80 && !stroke.advance(true, true, difficulty)) tick++;
			assertTrue(tick >= 50 && tick < previous, difficulty.name());
			assertEquals(Phase.FOLLOW_THROUGH, stroke.phase());
			previous = tick;
		}
	}

	@Test
	void requiresArrivalAndAlignmentEvenAfterTimeoutOrDisplacement() {
		Stroke stroke = new Stroke();
		stroke.walk();
		for (int i = 0; i < 700; i++) {
			assertFalse(stroke.advance(false, true));
			assertEquals(Phase.WALKING, stroke.phase());
			assertFalse(stroke.phase().cueVisible());
		}
		for (int i = 0; i < 20; i++) assertFalse(stroke.advance(true, false));
		assertEquals(Phase.ALIGNING, stroke.phase());
		assertFalse(stroke.phase().cueVisible());
		for (int i = 0; i < 42; i++) assertFalse(stroke.advance(true, true));
		assertEquals(Phase.STRIKING, stroke.phase());
		assertFalse(stroke.advance(false, true));
		assertEquals(Phase.WALKING, stroke.phase());
		assertFalse(BilliardsMaidStateLogic.hasReachedStandPosition(0.301));
		assertFalse(BilliardsMaidStateLogic.settled(0.03, 0.09, true));
		assertFalse(BilliardsMaidStateLogic.settled(0.03, 0.0, false));
		assertTrue(BilliardsMaidStateLogic.settled(0.30, 0.03, true));
	}

	@Test
	void fiveShotsContactExactlyOnceAtTickFiftyAndRecover() {
		Stroke stroke = new Stroke();
		for (int shot = 0; shot < 5; shot++) {
			stroke.walk();
			for (int tick = 0; tick <= 64; tick++) {
				assertEquals(tick == 50, stroke.advance(true, true));
				Phase expected = tick < 8 ? Phase.ALIGNING : tick < 34 ? Phase.AIMING : tick < 46 ? Phase.PULLBACK
						: tick < 50 ? Phase.STRIKING : tick < 64 ? Phase.FOLLOW_THROUGH : Phase.IDLE;
				assertEquals(expected, stroke.phase());
				double offset = stroke.phase().offset(stroke.ticks(), shot / 4.0);
				if (tick < 50) assertTrue(offset < BilliardsCueGeometry.READY_GAP);
				if (tick == 50) assertEquals(BilliardsCueGeometry.READY_GAP, offset, 1e-9);
			}
		}
		assertEquals(Phase.PULLBACK.offset(10, 1), Phase.PULLBACK.offset(12, 1));
		assertTrue(Phase.PULLBACK.offset(12, 1) < Phase.PULLBACK.offset(12, 0.2));
		assertEquals(0, Phase.FOLLOW_THROUGH.blend(14));
	}

	@Test
	void walkEachSegmentAroundBothFootprintsAndExpireOnlyWhenBlocked() {
		for (double length : new double[]{2.5, 3.5}) {
			double width = length - 1;
			double x = -length - 0.85;
			double z = 0;
			List<double[]> path = BilliardsMaidStateLogic.computePerimeterWaypointsLocalBlocks(
					x, z, length + 0.85, 0, length, width, 0.90);
			assertTrue(path.size() >= 3);
			BilliardsMaidStateLogic.Turn turn = new BilliardsMaidStateLogic.Turn();
			turn.update(0, BilliardsDifficulty.EASY, 0);
			int tick = 0;
			for (double[] target : path) {
				while (Math.hypot(target[0] - x, target[1] - z) > 1e-6) {
					double fraction = Math.min(1, 0.06 / Math.hypot(target[0] - x, target[1] - z));
					x += (target[0] - x) * fraction;
					z += (target[1] - z) * fraction;
					assertFalse(BilliardsMaidStateLogic.isInsideTableExclusionZone(x, z, length, width, 0.55));
					turn.progress(++tick);
					assertFalse(turn.blocked(tick));
				}
			}
			assertEquals(length + 0.85, x, 1e-6);
			assertTrue(tick > 160);
			assertTrue(turn.blocked(tick + 160));
			turn.progress(599);
			assertTrue(turn.blocked(600));
		}
	}
}
