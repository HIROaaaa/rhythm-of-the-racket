package io.github.hiroaaaa.ballsports.sport.pingpong.item;

import io.github.hiroaaaa.ballsports.sport.pingpong.equipment.RubberType;
import net.minecraft.client.item.TooltipContext;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.world.World;

import java.util.List;

/**
 * Modular table tennis rubber sheet item used for crafting dual-sided custom paddles.
 */
public class PingPongRubberItem extends Item {

	private final RubberType rubberType;

	public PingPongRubberItem(RubberType rubberType, Settings settings) {
		super(settings);
		this.rubberType = rubberType != null ? rubberType : RubberType.INVERTED;
	}

	public RubberType rubberType() {
		return this.rubberType;
	}

	@Override
	public void appendTooltip(ItemStack stack, World world, List<Text> tooltip, TooltipContext context) {
		tooltip.add(Text.translatable(this.rubberType.traitKey).formatted(Formatting.GOLD));
		tooltip.add(Text.translatable("tooltip.ballsports.rubber.stats",
				Math.round(this.rubberType.speedMul * 100.0),
				Math.round(this.rubberType.spinGenMul * 100.0),
				Math.round(this.rubberType.spinSensitivity * 100.0)).formatted(Formatting.GRAY));
		if (this.rubberType.spinReverseFactor < -0.15 || this.rubberType.wobbleOut >= 0.015 || this.rubberType.sinkBiasOut >= 0.05) {
			tooltip.add(Text.translatable("tooltip.ballsports.rubber.weird_stats",
					Math.round(-this.rubberType.spinReverseFactor * 100.0),
					Math.round(this.rubberType.wobbleOut * 1000.0),
					Math.round(this.rubberType.sinkBiasOut * 100.0)).formatted(Formatting.AQUA));
		}
		tooltip.add(Text.translatable("tooltip.ballsports.rubber.craft_hint").formatted(Formatting.DARK_GRAY));
	}
}
