package io.github.hiroaaaa.ballsports.moleroulette;

import net.minecraft.client.item.TooltipContext;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.text.Text;
import net.minecraft.world.World;

import java.util.List;

final class MoleProp extends Item {
    private final String id;

    MoleProp(String id) {
        super(new Item.Settings().maxCount(1));
        this.id = id;
    }

    @Override
    public void appendTooltip(ItemStack stack, World world, List<Text> tooltip, TooltipContext context) {
        tooltip.add(Text.translatable("tooltip.ballsports." + id));
    }
}
