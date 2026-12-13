package io.github.hiroaaaa.ballsports.sport.baseball.item;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.tooltip.TooltipType;
import net.minecraft.text.Text;

import java.util.List;

public final class BaseballBatItem extends Item {
	public BaseballBatItem() {
		super(new Settings().maxCount(1));
	}

	@Override
	public void appendTooltip(ItemStack stack, TooltipContext context, List<Text> tooltip, TooltipType type) {
		tooltip.add(Text.translatable("baseball.ballsports.bat_controls"));
	}
}
