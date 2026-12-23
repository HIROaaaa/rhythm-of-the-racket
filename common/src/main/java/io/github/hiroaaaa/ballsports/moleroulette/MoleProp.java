package io.github.hiroaaaa.ballsports.moleroulette;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.tooltip.TooltipType;
import net.minecraft.text.Text;

import java.util.List;

final class MoleProp extends Item {
    private final String id;

    MoleProp(String id) {
        super(new Item.Settings().maxCount(1));
        this.id = id;
    }

    @Override
    public void appendTooltip(ItemStack stack, TooltipContext context, List<Text> tooltip, TooltipType type) {
        tooltip.add(Text.translatable("tooltip.ballsports." + id));
    }
}
