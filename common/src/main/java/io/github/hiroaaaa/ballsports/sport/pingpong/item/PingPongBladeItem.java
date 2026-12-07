package io.github.hiroaaaa.ballsports.sport.pingpong.item;

import io.github.hiroaaaa.ballsports.sport.pingpong.equipment.BladeType;
import net.minecraft.client.item.TooltipContext;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.world.World;

import java.util.List;

/**
 * Unassembled competitive table tennis blade item (7 iconic real-world models).
 */
public class PingPongBladeItem extends Item {

	private final BladeType bladeType;

	public PingPongBladeItem(BladeType bladeType, Settings settings) {
		super(settings);
		this.bladeType = bladeType != null ? bladeType : BladeType.VISCARIA;
	}

	public BladeType bladeType() {
		return this.bladeType;
	}

	@Override
	public void appendTooltip(ItemStack stack, World world, List<Text> tooltip, TooltipContext context) {
		tooltip.add(Text.translatable(this.bladeType.passiveKey).formatted(Formatting.AQUA));
		tooltip.add(Text.translatable("tooltip.ballsports.blade.stats",
				Math.round(this.bladeType.speedScale * 100.0),
				Math.round(this.bladeType.spinGenScale * 100.0),
				Math.round(this.bladeType.hitRadiusScale * 100.0)).formatted(Formatting.GRAY));
		tooltip.add(Text.translatable("tooltip.ballsports.blade.craft_hint").formatted(Formatting.DARK_GRAY));
	}
}
