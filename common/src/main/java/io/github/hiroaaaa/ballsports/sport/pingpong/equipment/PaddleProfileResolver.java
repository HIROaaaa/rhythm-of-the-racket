package io.github.hiroaaaa.ballsports.sport.pingpong.equipment;

import io.github.hiroaaaa.ballsports.core.util.PlayerHand;
import io.github.hiroaaaa.ballsports.sport.pingpong.item.CustomPingPongPaddleItem;
import io.github.hiroaaaa.ballsports.sport.pingpong.physics.PaddlePhysicsProfile;
import net.minecraft.entity.LivingEntity;
import net.minecraft.item.ItemStack;

/**
 * Resolves the effective {@link PaddlePhysicsProfile} for any player or maid holding a ping-pong paddle
 * (custom dual-sided blade+rubber paddle or classic dyed paddle).
 */
public final class PaddleProfileResolver {

	private PaddleProfileResolver() {
	}

	public static PaddlePhysicsProfile resolveForEntity(LivingEntity entity,
														double power,
														boolean isLoop,
														boolean isDrive,
														boolean isPush,
														boolean isChop,
														boolean isFarTable,
														double incomingSpeed) {
		return resolveForEntity(entity, null, power, isLoop, isDrive, isPush, isChop, isFarTable, incomingSpeed);
	}

	/**
	 * Resolves the effective physics profile for an entity; when {@code hand} is non-null (e.g. maid stroke),
	 * automatically selects the forehand or backhand rubber face (respecting twiddle state).
	 */
	public static PaddlePhysicsProfile resolveForEntity(LivingEntity entity,
														PlayerHand hand,
														double power,
														boolean isLoop,
														boolean isDrive,
														boolean isPush,
														boolean isChop,
														boolean isFarTable,
														double incomingSpeed) {
		if (entity == null) {
			return PaddlePhysicsProfile.BASELINE;
		}
		return resolveForStack(entity.getMainHandStack(), hand,
				power, isLoop, isDrive, isPush, isChop, isFarTable, incomingSpeed);
	}

	public static PaddlePhysicsProfile resolveForStack(ItemStack stack,
													   double power,
													   boolean isLoop,
													   boolean isDrive,
													   boolean isPush,
													   boolean isChop,
													   boolean isFarTable,
													   double incomingSpeed) {
		return resolveForStack(stack, null, power, isLoop, isDrive, isPush, isChop, isFarTable, incomingSpeed);
	}

	public static PaddlePhysicsProfile resolveForStack(ItemStack stack,
													   PlayerHand hand,
													   double power,
													   boolean isLoop,
													   boolean isDrive,
													   boolean isPush,
													   boolean isChop,
													   boolean isFarTable,
													   double incomingSpeed) {
		if (stack == null || stack.isEmpty()) {
			return PaddlePhysicsProfile.BASELINE;
		}
		if (stack.getItem() instanceof CustomPingPongPaddleItem) {
			PaddleConfig cfg = CustomPingPongPaddleItem.getConfig(stack);
			return resolveForConfig(cfg, hand, power, isLoop, isDrive, isPush, isChop, isFarTable, incomingSpeed);
		}
		return PaddlePhysicsProfile.BASELINE;
	}

	/** Pure-Java profile resolution shared by players, maids, and unit tests. */
	public static PaddlePhysicsProfile resolveForConfig(PaddleConfig cfg,
														PlayerHand hand,
														double power,
														boolean isLoop,
														boolean isDrive,
														boolean isPush,
														boolean isChop,
														boolean isFarTable,
														double incomingSpeed) {
		if (cfg == null) {
			return PaddlePhysicsProfile.BASELINE;
		}
		if (hand != null) {
			return cfg.resolveProfileForHand(hand == PlayerHand.BACKHAND,
					power, isLoop, isDrive, isPush, isChop, isFarTable, incomingSpeed);
		}
		return cfg.resolveProfile(power, isLoop, isDrive, isPush, isChop, isFarTable, incomingSpeed);
	}

	public static BladeType resolveBladeType(ItemStack stack) {
		if (stack != null && !stack.isEmpty() && stack.getItem() instanceof CustomPingPongPaddleItem) {
			return CustomPingPongPaddleItem.getConfig(stack).blade();
		}
		return null;
	}

	public static RubberType resolveEffectiveRubber(ItemStack stack, PlayerHand hand) {
		if (stack != null && !stack.isEmpty() && stack.getItem() instanceof CustomPingPongPaddleItem) {
			PaddleConfig cfg = CustomPingPongPaddleItem.getConfig(stack);
			return hand != null ? cfg.rubberForStroke(hand == PlayerHand.BACKHAND) : cfg.activeRubber();
		}
		return null;
	}

	/** Base hit-radius multiplier for sweet-spot / reach checks prior to swing impact. */
	public static double hitRadiusMultiplier(ItemStack stack) {
		if (stack != null && stack.getItem() instanceof CustomPingPongPaddleItem) {
			return CustomPingPongPaddleItem.getConfig(stack).resolveBaseProfile().hitRadiusMul();
		}
		return 1.0;
	}

	/** Base swing cooldown multiplier (faster blades recover slightly sooner). */
	public static double cooldownMultiplier(ItemStack stack) {
		if (stack != null && stack.getItem() instanceof CustomPingPongPaddleItem) {
			return CustomPingPongPaddleItem.getConfig(stack).resolveBaseProfile().cooldownMul();
		}
		return 1.0;
	}
}
