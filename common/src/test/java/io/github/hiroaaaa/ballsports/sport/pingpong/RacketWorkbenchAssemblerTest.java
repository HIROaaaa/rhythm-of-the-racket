package io.github.hiroaaaa.ballsports.sport.pingpong;

import io.github.hiroaaaa.ballsports.core.util.PlayerHand;
import io.github.hiroaaaa.ballsports.sport.pingpong.equipment.BladeType;
import io.github.hiroaaaa.ballsports.sport.pingpong.equipment.PaddleConfig;
import io.github.hiroaaaa.ballsports.sport.pingpong.equipment.PaddleProfileResolver;
import io.github.hiroaaaa.ballsports.sport.pingpong.equipment.RacketWorkbenchAssembler;
import io.github.hiroaaaa.ballsports.sport.pingpong.equipment.RacketWorkbenchAssembler.AssemblyMode;
import io.github.hiroaaaa.ballsports.sport.pingpong.equipment.RacketWorkbenchAssembler.AssemblyPlan;
import io.github.hiroaaaa.ballsports.sport.pingpong.equipment.RacketWorkbenchAssembler.BaseKind;
import io.github.hiroaaaa.ballsports.sport.pingpong.equipment.RubberType;
import io.github.hiroaaaa.ballsports.sport.pingpong.physics.PaddlePhysicsProfile;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Pure-Java unit tests for Racket Workbench assembly modes, slot consumption rules,
 * re-rubbering edge cases, and resulting physics profiles.
 */
public class RacketWorkbenchAssemblerTest {

	@Test
	void dualSideAssemblyConsumesAllThreeSlotsAndSetsRedActive() {
		AssemblyPlan plan = RacketWorkbenchAssembler.evaluate(
				BaseKind.BLADE, BladeType.HURRICANE_LONG_5, null,
				RubberType.INVERTED, RubberType.LONG_PIPS);
		assertNotNull(plan);
		assertEquals(AssemblyMode.NEW_DUAL_SIDE, plan.mode());
		assertTrue(plan.consumeBase());
		assertTrue(plan.consumeForehand());
		assertTrue(plan.consumeBackhand());
		assertEquals(BladeType.HURRICANE_LONG_5, plan.resultConfig().blade());
		assertEquals(RubberType.INVERTED, plan.resultConfig().forehandRubber());
		assertEquals(RubberType.LONG_PIPS, plan.resultConfig().backhandRubber());
		assertEquals(PaddleConfig.SIDE_FOREHAND_RED, plan.resultConfig().activeSide());
	}

	@Test
	void singleSideAssemblyDefaultsMissingFaceToInvertedWithoutConsumingEmptySlot() {
		AssemblyPlan fhOnly = RacketWorkbenchAssembler.evaluate(
				BaseKind.BLADE, BladeType.STIGA_CLIPPER, null,
				RubberType.SHORT_PIPS, null);
		assertNotNull(fhOnly);
		assertEquals(AssemblyMode.NEW_SINGLE_SIDE, fhOnly.mode());
		assertTrue(fhOnly.consumeBase());
		assertTrue(fhOnly.consumeForehand());
		assertFalse(fhOnly.consumeBackhand());
		assertEquals(RubberType.SHORT_PIPS, fhOnly.resultConfig().forehandRubber());
		assertEquals(RubberType.INVERTED, fhOnly.resultConfig().backhandRubber());

		AssemblyPlan bhOnly = RacketWorkbenchAssembler.evaluate(
				BaseKind.BLADE, BladeType.JOO_SAEHYUK, null,
				null, RubberType.ANTI_SPIN);
		assertNotNull(bhOnly);
		assertEquals(AssemblyMode.NEW_SINGLE_SIDE, bhOnly.mode());
		assertTrue(bhOnly.consumeBase());
		assertFalse(bhOnly.consumeForehand());
		assertTrue(bhOnly.consumeBackhand());
		assertEquals(RubberType.INVERTED, bhOnly.resultConfig().forehandRubber());
		assertEquals(RubberType.ANTI_SPIN, bhOnly.resultConfig().backhandRubber());
	}

	@Test
	void starterPaddleUpgradeTargetsViscariaAndRespectsSingleOrDualRubbers() {
		AssemblyPlan upgrade = RacketWorkbenchAssembler.evaluate(
				BaseKind.STARTER_PADDLE, null, null,
				RubberType.MEDIUM_PIPS, RubberType.ANTI_SPIN);
		assertNotNull(upgrade);
		assertEquals(AssemblyMode.UPGRADE_PADDLE, upgrade.mode());
		assertTrue(upgrade.consumeBase());
		assertTrue(upgrade.consumeForehand());
		assertTrue(upgrade.consumeBackhand());
		assertEquals(BladeType.VISCARIA, upgrade.resultConfig().blade());
		assertEquals(RubberType.MEDIUM_PIPS, upgrade.resultConfig().forehandRubber());
		assertEquals(RubberType.ANTI_SPIN, upgrade.resultConfig().backhandRubber());
	}

	@Test
	void reRubberingPreservesBladeActiveSideAndUnchangedRubbers() {
		PaddleConfig existingTwiddled = new PaddleConfig(
				BladeType.SUPER_ZLC, RubberType.INVERTED, RubberType.SHORT_PIPS, PaddleConfig.SIDE_BACKHAND_BLACK);

		AssemblyPlan swapFh = RacketWorkbenchAssembler.evaluate(
				BaseKind.CUSTOM_PADDLE, null, existingTwiddled,
				RubberType.MEDIUM_PIPS, null);
		assertNotNull(swapFh);
		assertEquals(AssemblyMode.RE_RUBBER_FOREHAND, swapFh.mode());
		assertTrue(swapFh.consumeBase());
		assertTrue(swapFh.consumeForehand());
		assertFalse(swapFh.consumeBackhand());
		assertEquals(BladeType.SUPER_ZLC, swapFh.resultConfig().blade());
		assertEquals(RubberType.MEDIUM_PIPS, swapFh.resultConfig().forehandRubber());
		assertEquals(RubberType.SHORT_PIPS, swapFh.resultConfig().backhandRubber());
		assertEquals(PaddleConfig.SIDE_BACKHAND_BLACK, swapFh.resultConfig().activeSide());

		AssemblyPlan partialRedundant = RacketWorkbenchAssembler.evaluate(
				BaseKind.CUSTOM_PADDLE, null, existingTwiddled,
				RubberType.INVERTED, RubberType.LONG_PIPS);
		assertNotNull(partialRedundant);
		assertEquals(AssemblyMode.RE_RUBBER_BACKHAND, partialRedundant.mode());
		assertTrue(partialRedundant.consumeBase());
		assertFalse(partialRedundant.consumeForehand(), "Unchanged forehand rubber must not be consumed");
		assertTrue(partialRedundant.consumeBackhand());
		assertEquals(RubberType.INVERTED, partialRedundant.resultConfig().forehandRubber());
		assertEquals(RubberType.LONG_PIPS, partialRedundant.resultConfig().backhandRubber());

		AssemblyPlan swapBoth = RacketWorkbenchAssembler.evaluate(
				BaseKind.CUSTOM_PADDLE, null, existingTwiddled,
				RubberType.SHORT_PIPS, RubberType.ANTI_SPIN);
		assertNotNull(swapBoth);
		assertEquals(AssemblyMode.RE_RUBBER_BOTH, swapBoth.mode());
		assertTrue(swapBoth.consumeForehand());
		assertTrue(swapBoth.consumeBackhand());
	}

	@Test
	void invalidAndNoOpCombinationsReturnNull() {
		assertNull(RacketWorkbenchAssembler.evaluate(
				BaseKind.NONE, null, null, RubberType.INVERTED, RubberType.INVERTED));
		assertNull(RacketWorkbenchAssembler.evaluate(
				null, BladeType.VISCARIA, null, RubberType.INVERTED, null));
		assertNull(RacketWorkbenchAssembler.evaluate(
				BaseKind.BLADE, BladeType.VISCARIA, null, null, null));
		assertNull(RacketWorkbenchAssembler.evaluate(
				BaseKind.STARTER_PADDLE, null, null, null, null));

		PaddleConfig existing = new PaddleConfig(
				BladeType.FAN_ZHENDONG_ALC, RubberType.INVERTED, RubberType.LONG_PIPS, PaddleConfig.SIDE_FOREHAND_RED);
		assertNull(RacketWorkbenchAssembler.evaluate(
				BaseKind.CUSTOM_PADDLE, null, existing,
				RubberType.INVERTED, RubberType.LONG_PIPS),
				"Identical rubbers must not produce a wasteful no-op output");
	}

	@Test
	void assembledConfigIntegratesWithPaddleProfileResolver() {
		AssemblyPlan plan = RacketWorkbenchAssembler.evaluate(
				BaseKind.BLADE, BladeType.JOO_SAEHYUK, null,
				RubberType.INVERTED, RubberType.LONG_PIPS);
		assertNotNull(plan);

		PaddlePhysicsProfile fhProf = PaddleProfileResolver.resolveForConfig(
				plan.resultConfig(), PlayerHand.FOREHAND, 0.70, true, false, false, false, false, 0.35);
		PaddlePhysicsProfile bhProf = PaddleProfileResolver.resolveForConfig(
				plan.resultConfig(), PlayerHand.BACKHAND, 0.50, false, false, false, true, false, 0.55);

		assertTrue(fhProf.spinGenMul() > bhProf.spinGenMul(),
				"Forehand Inverted must generate higher active spin than backhand Long Pips");
		assertTrue(bhProf.spinReverseFactor() <= -0.90 && bhProf.wobbleOut() >= 0.06,
				"Backhand Long Pips on Joo Sae-Hyuk must preserve spin reversal and wobble");
	}
}
