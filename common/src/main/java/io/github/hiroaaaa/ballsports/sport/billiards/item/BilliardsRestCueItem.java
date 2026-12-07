package io.github.hiroaaaa.ballsports.sport.billiards.item;

import net.minecraft.item.ItemStack;
import net.minecraft.item.tooltip.TooltipType;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

import java.util.List;

/**
 * Mechanical bridge / rest cue item providing extended reach (+0.65m)
 * with rest-cue power and spin modifiers aligned to ShotInput.usingRestCue.
 */
public class BilliardsRestCueItem extends BilliardsCueItem {

	public BilliardsRestCueItem(Settings settings) {
		super(settings);
	}

	@Override
	public boolean isRestCue() {
		return true;
	}

	@Override
	public double reachBonus() {
		return 0.65;
	}

	@Override
	public double powerScale() {
		return 0.92;
	}

	@Override
	public double spinScale() {
		return 0.80;
	}

	@Override
	public void appendTooltip(ItemStack stack, TooltipContext context, List<Text> tooltip, TooltipType type) {
		tooltip.add(Text.translatable("item.ballsports.billiards_rest_cue.tip1").formatted(Formatting.GOLD));
		tooltip.add(Text.translatable("item.ballsports.billiards_rest_cue.tip2").formatted(Formatting.GRAY));
	}
}
