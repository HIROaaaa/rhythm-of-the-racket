package io.github.hiroaaaa.ballsports.sport.pingpong.item;

import io.github.hiroaaaa.ballsports.sport.pingpong.equipment.BladeType;
import io.github.hiroaaaa.ballsports.sport.pingpong.equipment.PaddleConfig;
import io.github.hiroaaaa.ballsports.sport.pingpong.equipment.PingPongEquipmentRegistry;
import io.github.hiroaaaa.ballsports.sport.pingpong.equipment.RubberType;
import io.github.hiroaaaa.ballsports.sport.pingpong.physics.PaddlePhysicsProfile;
import net.minecraft.item.ItemStack;
import net.minecraft.item.tooltip.TooltipType;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

import java.util.List;

/**
 * Dual-sided custom ping-pong paddle storing blade, red forehand rubber, black backhand rubber,
 * and active face (0 = Forehand Red, 1 = Backhand Black) inside MC 1.21.1 DataComponentType.
 */
public class CustomPingPongPaddleItem extends PingPongPaddleItem {

	public CustomPingPongPaddleItem(Settings settings) {
		super(settings);
	}

	public static PaddleConfig getConfig(ItemStack stack) {
		if (stack == null || stack.isEmpty() || PingPongEquipmentRegistry.CUSTOM_PADDLE_COMPONENT == null) {
			return PaddleConfig.DEFAULT;
		}
		PaddleConfig cfg = stack.get(PingPongEquipmentRegistry.CUSTOM_PADDLE_COMPONENT);
		return cfg != null ? cfg : PaddleConfig.DEFAULT;
	}

	public static void setConfig(ItemStack stack, PaddleConfig config) {
		if (stack == null || stack.isEmpty() || config == null
				|| PingPongEquipmentRegistry.CUSTOM_PADDLE_COMPONENT == null) {
			return;
		}
		stack.set(PingPongEquipmentRegistry.CUSTOM_PADDLE_COMPONENT, config);
	}

	public static ItemStack createStack(BladeType blade, RubberType forehand, RubberType backhand, int activeSide) {
		ItemStack stack = new ItemStack(PingPongEquipmentRegistry.CUSTOM_PINGPONG_PADDLE);
		setConfig(stack, new PaddleConfig(blade, forehand, backhand, activeSide));
		return stack;
	}

	public static PaddleConfig twiddle(ItemStack stack) {
		PaddleConfig next = getConfig(stack).twiddled();
		setConfig(stack, next);
		return next;
	}

	/** 预设经典配拍 1：蝴蝶王 VIS + 双面反胶 */
	public static ItemStack presetViscariaStandard() {
		return createStack(BladeType.VISCARIA, RubberType.INVERTED, RubberType.INVERTED, PaddleConfig.SIDE_FOREHAND_RED);
	}

	/** 预设经典配拍 2：樊振东 ALC + 双面高粘暴力反胶 */
	public static ItemStack presetFanZhendongPower() {
		return createStack(BladeType.FAN_ZHENDONG_ALC, RubberType.INVERTED, RubberType.INVERTED, PaddleConfig.SIDE_FOREHAND_RED);
	}

	/** 预设经典配拍 3：狂飙龙五 + 双面持球弧圈反胶 */
	public static ItemStack presetHurricaneLong5Loop() {
		return createStack(BladeType.HURRICANE_LONG_5, RubberType.INVERTED, RubberType.INVERTED, PaddleConfig.SIDE_FOREHAND_RED);
	}

	/** 预设经典配拍 4：斯蒂卡 CL + 正手正胶 + 反手反胶（快攻打法） */
	public static ItemStack presetClipperShortPips() {
		return createStack(BladeType.STIGA_CLIPPER, RubberType.SHORT_PIPS, RubberType.INVERTED, PaddleConfig.SIDE_FOREHAND_RED);
	}

	/** 预设经典配拍 5：水谷隼 ZLC + 正手生胶 + 反手反胶（奇袭近中台） */
	public static ItemStack presetMizutaniMediumPips() {
		return createStack(BladeType.MIZUTANI_JUN_ZLC, RubberType.MEDIUM_PIPS, RubberType.INVERTED, PaddleConfig.SIDE_FOREHAND_RED);
	}

	/** 预设经典配拍 6：超级 ZLC + 双面全能反胶 */
	public static ItemStack presetSuperZlc() {
		return createStack(BladeType.SUPER_ZLC, RubberType.INVERTED, RubberType.INVERTED, PaddleConfig.SIDE_FOREHAND_RED);
	}

	/** 预设经典配拍 7：朱世赫 + 正手反胶 + 反手长胶（经典削球反攻） */
	public static ItemStack presetJooSaehyukLongPips() {
		return createStack(BladeType.JOO_SAEHYUK, RubberType.INVERTED, RubberType.LONG_PIPS, PaddleConfig.SIDE_FOREHAND_RED);
	}

	/** 预设经典配拍 8：朱世赫 + 正手反胶 + 反手防弧胶（稳健吸能控制） */
	public static ItemStack presetAntiSpinControl() {
		return createStack(BladeType.JOO_SAEHYUK, RubberType.INVERTED, RubberType.ANTI_SPIN, PaddleConfig.SIDE_FOREHAND_RED);
	}

	@Override
	public int getColor(ItemStack stack) {
		PaddleConfig cfg = getConfig(stack);
		return cfg.blade().handleColor;
	}

	@Override
	public Text getName(ItemStack stack) {
		PaddleConfig cfg = getConfig(stack);
		return Text.translatable("item.ballsports.custom_pingpong_paddle.named",
				Text.translatable(cfg.blade().translationKey));
	}

	@Override
	public void appendTooltip(ItemStack stack, TooltipContext context, List<Text> tooltip, TooltipType type) {
		PaddleConfig cfg = getConfig(stack);
		PaddlePhysicsProfile prof = cfg.resolveBaseProfile();

		tooltip.add(Text.translatable(cfg.blade().passiveKey).formatted(Formatting.AQUA));
		Text fhName = Text.translatable(cfg.forehandRubber().translationKey);
		Text bhName = Text.translatable(cfg.backhandRubber().translationKey);
		tooltip.add(Text.translatable(
				cfg.isBackhandSideActive()
						? "tooltip.ballsports.paddle.side.inactive"
						: "tooltip.ballsports.paddle.side.active",
				Text.translatable("tooltip.ballsports.paddle.face.red"),
				fhName).formatted(cfg.isBackhandSideActive() ? Formatting.GRAY : Formatting.RED));
		tooltip.add(Text.translatable(
				cfg.isBackhandSideActive()
						? "tooltip.ballsports.paddle.side.active"
						: "tooltip.ballsports.paddle.side.inactive",
				Text.translatable("tooltip.ballsports.paddle.face.black"),
				bhName).formatted(cfg.isBackhandSideActive() ? Formatting.WHITE : Formatting.GRAY));

		tooltip.add(Text.translatable("tooltip.ballsports.paddle.profile_line1",
				Math.round(prof.speedMul() * 100.0),
				Math.round(prof.spinGenMul() * 100.0),
				Math.round(prof.spinSensitivity() * 100.0),
				Math.round(prof.hitRadiusMul() * 100.0)).formatted(Formatting.YELLOW));
		if (prof.spinReverseFactor() < -0.15 || prof.wobbleOut() >= 0.015
				|| prof.sinkBiasOut() >= 0.04 || prof.incomingSpeedDamping() >= 0.12) {
			tooltip.add(Text.translatable("tooltip.ballsports.paddle.profile_line2",
					Math.round(-prof.spinReverseFactor() * 100.0),
					Math.round(prof.incomingSpeedDamping() * 100.0),
					Math.round(prof.wobbleOut() * 1000.0),
					Math.round(prof.sinkBiasOut() * 100.0)).formatted(Formatting.LIGHT_PURPLE));
		}
		tooltip.add(Text.translatable("tooltip.ballsports.paddle.twiddle_hint").formatted(Formatting.DARK_GRAY));
	}
}
