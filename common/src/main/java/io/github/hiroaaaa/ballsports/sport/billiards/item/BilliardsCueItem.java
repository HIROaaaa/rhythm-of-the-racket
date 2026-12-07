package io.github.hiroaaaa.ballsports.sport.billiards.item;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.tooltip.TooltipType;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

import java.util.List;

/**
 * Standard Chinese 8-Ball pool cue item.
 */
public class BilliardsCueItem extends Item {

	public BilliardsCueItem(Settings settings) {
		super(settings);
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
	public void appendTooltip(ItemStack stack, TooltipContext context, List<Text> tooltip, TooltipType type) {
		tooltip.add(Text.translatable("item.ballsports.billiards_cue.tip1").formatted(Formatting.AQUA));
		tooltip.add(Text.translatable("item.ballsports.billiards_cue.tip2").formatted(Formatting.GRAY));
	}
}
