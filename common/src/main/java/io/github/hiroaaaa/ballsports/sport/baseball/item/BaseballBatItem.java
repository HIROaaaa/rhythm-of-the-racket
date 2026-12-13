package io.github.hiroaaaa.ballsports.sport.baseball.item;

import net.minecraft.client.item.TooltipContext;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.text.Text;
import net.minecraft.world.World;

import java.util.List;

public final class BaseballBatItem extends Item {
	public BaseballBatItem() {
		super(new Settings().maxCount(1));
	}

	@Override
	public void appendTooltip(ItemStack stack, World world, List<Text> tooltip, TooltipContext context) {
		tooltip.add(Text.translatable("baseball.ballsports.bat_controls"));
	}
}
