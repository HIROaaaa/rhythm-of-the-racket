package io.github.hiroaaaa.ballsports.sport.baseball.item;

import io.github.hiroaaaa.ballsports.core.util.LoadedArea;
import io.github.hiroaaaa.ballsports.sport.baseball.Baseball;
import io.github.hiroaaaa.ballsports.sport.baseball.core.BaseballPitchType;
import io.github.hiroaaaa.ballsports.sport.baseball.entity.BaseballEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.tooltip.TooltipType;
import net.minecraft.sound.SoundCategory;
import net.minecraft.text.Text;
import net.minecraft.util.Hand;
import net.minecraft.util.TypedActionResult;
import net.minecraft.util.UseAction;
import net.minecraft.world.World;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.WeakHashMap;

public final class BaseballItem extends Item {
	private final Map<PlayerEntity, BaseballPitchType> pitches = new WeakHashMap<>();

	public BaseballItem() {
		super(new Settings().maxCount(16));
	}

	@Override
	public void appendTooltip(ItemStack stack, TooltipContext context, List<Text> tooltip, TooltipType type) {
		tooltip.add(Text.translatable("baseball.ballsports.controls"));
	}

	@Override
	public int getMaxUseTime(ItemStack stack, LivingEntity user) { return 72000; }

	@Override
	public UseAction getUseAction(ItemStack stack) { return UseAction.SPEAR; }

	private BaseballPitchType selected(PlayerEntity player) {
		return pitches.getOrDefault(player, BaseballPitchType.FASTBALL);
	}

	private void show(PlayerEntity player, int ticks) {
		BaseballPitchType type = selected(player);
		player.sendMessage(Text.translatable("baseball.ballsports.charge",
				Text.translatable("baseball.ballsports." + type.name().toLowerCase(Locale.ROOT)),
				Math.round(type.speedAt(ticks) * 3.6)), true);
	}

	@Override
	public TypedActionResult<ItemStack> use(World world, PlayerEntity player, Hand hand) {
		ItemStack stack = player.getStackInHand(hand);
		if (player.isSneaking()) {
			if (!world.isClient) {
				BaseballPitchType[] types = BaseballPitchType.values();
				pitches.put(player, types[(selected(player).ordinal() + 1) % types.length]);
				show(player, 0);
				player.getItemCooldownManager().set(this, 8);
			}
			return TypedActionResult.success(stack);
		}
		player.setCurrentHand(hand);
		return TypedActionResult.consume(stack);
	}

	@Override
	public void usageTick(World world, LivingEntity user, ItemStack stack, int remaining) {
		if (!world.isClient && user instanceof PlayerEntity && remaining % 2 == 0) {
			show((PlayerEntity) user, getMaxUseTime(stack, user) - remaining);
		}
	}

	@Override
	public void onStoppedUsing(ItemStack stack, World world, LivingEntity user, int remaining) {
		if (world.isClient || !(user instanceof PlayerEntity)) return;
		PlayerEntity player = (PlayerEntity) user;
		BaseballEntity ball = new BaseballEntity(Baseball.ENTITY, world);
		ball.pitch(player, selected(player), getMaxUseTime(stack, user) - remaining);
		if (!LoadedArea.loaded(world, ball.getBoundingBox()) || !world.spawnEntity(ball)) return;
		player.swingHand(player.getActiveHand(), true);
		world.playSound(null, player.getX(), player.getY(), player.getZ(), Baseball.THROW, SoundCategory.PLAYERS, 0.8F, 1);
		if (!player.isCreative()) stack.decrement(1);
	}
}
