package io.github.hiroaaaa.ballsports.sport.hockey.item;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.tooltip.TooltipType;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

import java.util.List;

/** Composite curved ice hockey stick item. Action inputs are handled in HockeyClient / Hockey networking. */
public final class HockeyStickItem extends Item {
    public HockeyStickItem(Settings settings) {
        super(settings);
    }

    @Override
    public void appendTooltip(ItemStack stack, TooltipContext context, List<Text> tooltip, TooltipType type) {
        tooltip.add(Text.translatable("item.ballsports.hockey_stick.tip1").formatted(Formatting.AQUA));
        tooltip.add(Text.translatable("item.ballsports.hockey_stick.tip2").formatted(Formatting.GRAY));
        tooltip.add(Text.translatable("item.ballsports.hockey_stick.tip3").formatted(Formatting.DARK_GRAY));
    }
}
