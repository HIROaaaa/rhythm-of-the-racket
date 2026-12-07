package io.github.hiroaaaa.ballsports.sport.billiards.item;

import net.minecraft.client.item.TooltipContext;
import net.minecraft.entity.LivingEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.world.World;

import java.util.List;

/**
 * Standard Chinese 8-Ball pool cue item.
 */
public class BilliardsCueItem extends Item {

	public BilliardsCueItem(Settings settings) {
		super(settings);
	}

	public static boolean isCueStack(ItemStack stack) {
		return stack != null && !stack.isEmpty() && stack.getItem() instanceof BilliardsCueItem;
	}

	public static boolean isRestCueStack(ItemStack stack) {
		return stack != null && !stack.isEmpty() && stack.getItem() instanceof BilliardsRestCueItem;
	}

	public static boolean isHoldingCue(LivingEntity entity) {
		return entity != null && isCueStack(entity.getMainHandStack());
	}

	public static boolean isUsingRestCue(LivingEntity entity) {
		return entity != null
				&& (isRestCueStack(entity.getMainHandStack()) || isRestCueStack(entity.getOffHandStack()));
	}

	public boolean isRestCue() {
		return false;
	}

	public double reachBonus() {
		return 0.0;
	}

	public double powerScale() {
		return 1.0;
	}

	public double spinScale() {
		return 1.0;
	}

	@Override
	public void appendTooltip(ItemStack stack, World world, List<Text> tooltip, TooltipContext context) {
		tooltip.add(Text.translatable("item.ballsports.billiards_cue.tip1").formatted(Formatting.AQUA));
		tooltip.add(Text.translatable("item.ballsports.billiards_cue.tip2").formatted(Formatting.GRAY));
	}
}
