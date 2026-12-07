package io.github.hiroaaaa.ballsports.sport.pingpong.equipment;

import io.github.hiroaaaa.ballsports.sport.pingpong.item.CustomPingPongPaddleItem;
import io.github.hiroaaaa.ballsports.sport.pingpong.item.PingPongBladeItem;
import io.github.hiroaaaa.ballsports.sport.pingpong.item.PingPongPaddleItem;
import io.github.hiroaaaa.ballsports.sport.pingpong.item.PingPongRubberItem;
import net.minecraft.item.ItemStack;

/**
 * Pure assembly planner and ItemStack adapter for the Racket Workbench.
 * Supports dual-sided new assembly, single-sided assembly, starter paddle upgrades,
 * and non-wasteful re-rubbering of existing custom paddles.
 */
public final class RacketWorkbenchAssembler {

	public enum BaseKind {
		NONE,
		STARTER_PADDLE,
		BLADE,
		CUSTOM_PADDLE
	}

	public enum AssemblyMode {
		NEW_DUAL_SIDE("gui.ballsports.workbench.mode.new_dual"),
		NEW_SINGLE_SIDE("gui.ballsports.workbench.mode.new_single"),
		UPGRADE_PADDLE("gui.ballsports.workbench.mode.upgrade"),
		RE_RUBBER_FOREHAND("gui.ballsports.workbench.mode.rerubber_fh"),
		RE_RUBBER_BACKHAND("gui.ballsports.workbench.mode.rerubber_bh"),
		RE_RUBBER_BOTH("gui.ballsports.workbench.mode.rerubber_both");

		public final String translationKey;

		AssemblyMode(String translationKey) {
			this.translationKey = translationKey;
		}
	}

	public static final class AssemblyPlan {
		private final PaddleConfig resultConfig;
		private final AssemblyMode mode;
		private final boolean consumeBase;
		private final boolean consumeForehand;
		private final boolean consumeBackhand;

		public AssemblyPlan(PaddleConfig resultConfig,
							AssemblyMode mode,
							boolean consumeBase,
							boolean consumeForehand,
							boolean consumeBackhand) {
			this.resultConfig = resultConfig;
			this.mode = mode;
			this.consumeBase = consumeBase;
			this.consumeForehand = consumeForehand;
			this.consumeBackhand = consumeBackhand;
		}

		public PaddleConfig resultConfig() {
			return this.resultConfig;
		}

		public AssemblyMode mode() {
			return this.mode;
		}

		public boolean consumeBase() {
			return this.consumeBase;
		}

		public boolean consumeForehand() {
			return this.consumeForehand;
		}

		public boolean consumeBackhand() {
			return this.consumeBackhand;
		}
	}

	private RacketWorkbenchAssembler() {
	}

	/**
	 * Evaluates workbench input slots in pure Java (no Minecraft bootstrap required).
	 * Returns null when the inputs cannot form a valid or non-redundant output.
	 */
	public static AssemblyPlan evaluate(BaseKind baseKind,
										BladeType blade,
										PaddleConfig existingConfig,
										RubberType forehandRubber,
										RubberType backhandRubber) {
		if (baseKind == null || baseKind == BaseKind.NONE) {
			return null;
		}
		if (forehandRubber == null && backhandRubber == null) {
			return null;
		}

		if (baseKind == BaseKind.BLADE) {
			BladeType targetBlade = blade != null ? blade : BladeType.VISCARIA;
			RubberType fh = forehandRubber != null ? forehandRubber : RubberType.INVERTED;
			RubberType bh = backhandRubber != null ? backhandRubber : RubberType.INVERTED;
			AssemblyMode mode = (forehandRubber != null && backhandRubber != null)
					? AssemblyMode.NEW_DUAL_SIDE
					: AssemblyMode.NEW_SINGLE_SIDE;
			return new AssemblyPlan(
					new PaddleConfig(targetBlade, fh, bh, PaddleConfig.SIDE_FOREHAND_RED),
					mode, true, forehandRubber != null, backhandRubber != null);
		}

		if (baseKind == BaseKind.STARTER_PADDLE) {
			RubberType fh = forehandRubber != null ? forehandRubber : RubberType.INVERTED;
			RubberType bh = backhandRubber != null ? backhandRubber : RubberType.INVERTED;
			return new AssemblyPlan(
					new PaddleConfig(BladeType.VISCARIA, fh, bh, PaddleConfig.SIDE_FOREHAND_RED),
					AssemblyMode.UPGRADE_PADDLE, true, forehandRubber != null, backhandRubber != null);
		}

		// Custom paddle: only replace faces whose new rubber differs from the existing sheet.
		PaddleConfig prev = existingConfig != null ? existingConfig : PaddleConfig.DEFAULT;
		boolean changeFh = forehandRubber != null && forehandRubber != prev.forehandRubber();
		boolean changeBh = backhandRubber != null && backhandRubber != prev.backhandRubber();
		if (!changeFh && !changeBh) {
			return null;
		}

		RubberType nextFh = changeFh ? forehandRubber : prev.forehandRubber();
		RubberType nextBh = changeBh ? backhandRubber : prev.backhandRubber();
		AssemblyMode mode;
		if (changeFh && changeBh) {
			mode = AssemblyMode.RE_RUBBER_BOTH;
		} else if (changeFh) {
			mode = AssemblyMode.RE_RUBBER_FOREHAND;
		} else {
			mode = AssemblyMode.RE_RUBBER_BACKHAND;
		}
		return new AssemblyPlan(
				new PaddleConfig(prev.blade(), nextFh, nextBh, prev.activeSide()),
				mode, true, changeFh, changeBh);
	}

	public static boolean isValidBaseItem(ItemStack stack) {
		if (stack == null || stack.isEmpty()) {
			return false;
		}
		return stack.getItem() instanceof PingPongBladeItem
				|| stack.getItem() instanceof PingPongPaddleItem;
	}

	public static boolean isValidRubberItem(ItemStack stack) {
		return stack != null && !stack.isEmpty() && stack.getItem() instanceof PingPongRubberItem;
	}

	public static AssemblyPlan evaluateStacks(ItemStack baseStack, ItemStack fhStack, ItemStack bhStack) {
		if (baseStack == null || baseStack.isEmpty()) {
			return null;
		}
		BaseKind kind = BaseKind.NONE;
		BladeType blade = null;
		PaddleConfig existing = null;
		if (baseStack.getItem() instanceof CustomPingPongPaddleItem) {
			kind = BaseKind.CUSTOM_PADDLE;
			existing = CustomPingPongPaddleItem.getConfig(baseStack);
		} else if (baseStack.getItem() instanceof PingPongBladeItem) {
			kind = BaseKind.BLADE;
			blade = ((PingPongBladeItem) baseStack.getItem()).bladeType();
		} else if (baseStack.getItem() instanceof PingPongPaddleItem) {
			kind = BaseKind.STARTER_PADDLE;
		}

		RubberType fh = isValidRubberItem(fhStack)
				? ((PingPongRubberItem) fhStack.getItem()).rubberType()
				: null;
		RubberType bh = isValidRubberItem(bhStack)
				? ((PingPongRubberItem) bhStack.getItem()).rubberType()
				: null;
		return evaluate(kind, blade, existing, fh, bh);
	}

	public static ItemStack createResultStack(AssemblyPlan plan) {
		if (plan == null || plan.resultConfig() == null) {
			return ItemStack.EMPTY;
		}
		PaddleConfig cfg = plan.resultConfig();
		return CustomPingPongPaddleItem.createStack(
				cfg.blade(), cfg.forehandRubber(), cfg.backhandRubber(), cfg.activeSide());
	}
}
