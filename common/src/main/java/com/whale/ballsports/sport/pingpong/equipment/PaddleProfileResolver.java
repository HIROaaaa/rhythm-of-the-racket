package com.whale.ballsports.sport.pingpong.equipment;

import com.whale.ballsports.sport.pingpong.item.CustomPingPongPaddleItem;
import com.whale.ballsports.sport.pingpong.item.GiantMaidPingPongPaddleItem;
import com.whale.ballsports.sport.pingpong.item.MaidPingPongPaddleItem;
import com.whale.ballsports.sport.pingpong.physics.PaddlePhysicsProfile;
import net.minecraft.entity.LivingEntity;
import net.minecraft.item.ItemStack;

/**
 * Resolves the effective {@link PaddlePhysicsProfile} for any entity holding a ping-pong paddle
 * (custom dual-sided blade+rubber paddle, classic dyed paddle, or Maid / Giant Maid paddle).
 */
public final class PaddleProfileResolver {

	private static final PaddlePhysicsProfile MAID_PADDLE_PROFILE = new PaddlePhysicsProfile(
			1.00, 0.02, 1.00, 0.92, 0.00, 0.000, 0.000, 1.05, 0.4, 1.00);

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
		if (entity == null) {
			return PaddlePhysicsProfile.BASELINE;
		}
		return resolveForStack(entity.getMainHandStack(),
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
		if (stack == null || stack.isEmpty()) {
			return PaddlePhysicsProfile.BASELINE;
		}
		if (stack.getItem() instanceof CustomPingPongPaddleItem) {
			PaddleConfig cfg = CustomPingPongPaddleItem.getConfig(stack);
			return cfg.resolveProfile(power, isLoop, isDrive, isPush, isChop, isFarTable, incomingSpeed);
		}
		if (stack.getItem() instanceof MaidPingPongPaddleItem
				|| stack.getItem() instanceof GiantMaidPingPongPaddleItem) {
			return MAID_PADDLE_PROFILE;
		}
		return PaddlePhysicsProfile.BASELINE;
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
