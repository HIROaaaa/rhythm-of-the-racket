package io.github.hiroaaaa.ballsports.whacamole.item;

import net.minecraft.block.BlockState;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.tooltip.TooltipType;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Formatting;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

import java.util.List;

/**
 * Squeaky rubber toy hammer for Whac-A-Mole.
 * Deals strictly zero damage and never triggers hurt() or entity aggro.
 */
public class ToyHammerItem extends Item {
    private final boolean golden;

    public ToyHammerItem(boolean golden, Settings settings) {
        super(settings);
        this.golden = golden;
    }

    public boolean isGolden() {
        return golden;
    }

    public static boolean isToyHammer(ItemStack stack) {
        return stack != null && !stack.isEmpty() && stack.getItem() instanceof ToyHammerItem;
    }

    public static boolean isGoldenHammer(ItemStack stack) {
        return stack != null && !stack.isEmpty()
                && stack.getItem() instanceof ToyHammerItem
                && ((ToyHammerItem) stack.getItem()).isGolden();
    }

    @Override
    public boolean canMine(BlockState state, World world, BlockPos pos, PlayerEntity miner) {
        return false;
    }

    @Override
    public boolean postHit(ItemStack stack, LivingEntity target, LivingEntity attacker) {
        return false;
    }

    @Override
    public ActionResult useOnEntity(ItemStack stack, PlayerEntity user, LivingEntity entity, Hand hand) {
        return ActionResult.PASS;
    }

    @Override
    public void appendTooltip(ItemStack stack, TooltipContext context, List<Text> tooltip, TooltipType type) {
        tooltip.add(Text.translatable(golden ? "item.ballsports.toy_hammer_gold.tip1" : "item.ballsports.toy_hammer_red.tip1")
                .formatted(golden ? Formatting.GOLD : Formatting.RED));
        tooltip.add(Text.translatable("item.ballsports.toy_hammer.tip_zero_dmg").formatted(Formatting.GRAY));
        tooltip.add(Text.translatable("item.ballsports.toy_hammer.tip_controls").formatted(Formatting.AQUA));
    }
}
