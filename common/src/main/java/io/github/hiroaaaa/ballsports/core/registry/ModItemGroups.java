package io.github.hiroaaaa.ballsports.core.registry;


import io.github.hiroaaaa.ballsports.sport.baseball.Baseball;
import io.github.hiroaaaa.ballsports.sport.badminton.item.BadmintonRacketItem;
import io.github.hiroaaaa.ballsports.sport.pingpong.equipment.PingPongEquipmentRegistry;
import io.github.hiroaaaa.ballsports.sport.pingpong.item.CustomPingPongPaddleItem;
import io.github.hiroaaaa.ballsports.sport.pingpong.item.PingPongPaddleItem;
import io.github.hiroaaaa.ballsports.core.registry.ModBlocks;
import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;
import io.github.hiroaaaa.ballsports.core.registry.Registrar;
import net.minecraft.item.ItemGroup;
import net.minecraft.item.ItemStack;
import net.minecraft.text.Text;

/**
 * 独立的创造模式物品栏（跨 Fabric / Forge 通用）。
 */
public final class ModItemGroups {

	/** 页签本体。所有物品按「球拍 → 球 → 球台」的顺序摆放。 */
	public static ItemGroup PINGPONG;

	private ModItemGroups() {
	}

	/** 注册创造模式物品栏。必须在物品注册之后调用。 */
	public static void register() {
		Registrar.itemGroup(
				"ballsports",
				() -> BallSportsServices.PLATFORM.createItemGroup(
						() -> new ItemStack(ModItems.PINGPONG_GUIDEBOOK),
						Text.translatable("itemGroup.ballsports.ballsports"),
						entries -> {
							entries.add(ModItems.PINGPONG_PADDLE);
							entries.add(PingPongPaddleItem.dyedStack(0x2563EB));
							entries.add(PingPongPaddleItem.dyedStack(0x16A34A));
							entries.add(PingPongPaddleItem.dyedStack(0xF59E0B));
							entries.add(PingPongPaddleItem.dyedStack(0x9333EA));
							entries.add(PingPongPaddleItem.dyedStack(0xEC4899));
							entries.add(PingPongPaddleItem.dyedStack(0x06B6D4));
							entries.add(CustomPingPongPaddleItem.presetViscariaStandard());
							entries.add(CustomPingPongPaddleItem.presetFanZhendongPower());
							entries.add(CustomPingPongPaddleItem.presetHurricaneLong5Loop());
							entries.add(CustomPingPongPaddleItem.presetClipperShortPips());
							entries.add(CustomPingPongPaddleItem.presetMizutaniMediumPips());
							entries.add(CustomPingPongPaddleItem.presetSuperZlc());
							entries.add(CustomPingPongPaddleItem.presetJooSaehyukLongPips());
							entries.add(CustomPingPongPaddleItem.presetAntiSpinControl());
							entries.add(ModBlocks.RACKET_WORKBENCH_ITEM);
							entries.add(PingPongEquipmentRegistry.BLADE_VISCARIA);
							entries.add(PingPongEquipmentRegistry.BLADE_FAN_ZHENDONG_ALC);
							entries.add(PingPongEquipmentRegistry.BLADE_HURRICANE_LONG_5);
							entries.add(PingPongEquipmentRegistry.BLADE_STIGA_CLIPPER);
							entries.add(PingPongEquipmentRegistry.BLADE_MIZUTANI_JUN_ZLC);
							entries.add(PingPongEquipmentRegistry.BLADE_SUPER_ZLC);
							entries.add(PingPongEquipmentRegistry.BLADE_JOO_SAEHYUK);
							entries.add(PingPongEquipmentRegistry.RUBBER_INVERTED);
							entries.add(PingPongEquipmentRegistry.RUBBER_SHORT_PIPS);
							entries.add(PingPongEquipmentRegistry.RUBBER_MEDIUM_PIPS);
							entries.add(PingPongEquipmentRegistry.RUBBER_LONG_PIPS);
							entries.add(PingPongEquipmentRegistry.RUBBER_ANTI_SPIN);
							entries.add(ModItems.PINGPONG_BALL);
							entries.add(ModBlocks.PINGPONG_TABLE.asItem());
							entries.add(ModBlocks.GIANT_PINGPONG_TABLE_ITEM);
							entries.add(ModBlocks.SCOREBOARD_ITEM);
							entries.add(ModBlocks.BLUE_COURT_FLOOR);
							entries.add(ModBlocks.CYAN_COURT_FLOOR);
							entries.add(ModBlocks.WHITE_COURT_FLOOR);
							entries.add(ModBlocks.RED_COURT_FLOOR);
							entries.add(ModBlocks.GREEN_COURT_FLOOR);
							entries.add(ModBlocks.ORANGE_COURT_FLOOR);
							entries.add(ModItems.PINGPONG_HALL_BUILDER);
							entries.add(ModItems.GIANT_PINGPONG_HALL_BUILDER);
							entries.add(ModItems.BADMINTON_RACKET);
							entries.add(BadmintonRacketItem.dyedStack(0x2563EB));
							entries.add(BadmintonRacketItem.dyedStack(0x16A34A));
							entries.add(BadmintonRacketItem.dyedStack(0xF59E0B));
							entries.add(BadmintonRacketItem.dyedStack(0xEC4899));
							entries.add(ModItems.SHUTTLECOCK);
							entries.add(ModItems.VOLLEYBALL);
							entries.add(ModItems.VOLLEY_COURT);
							entries.add(ModItems.BEACH_COURT);
							entries.add(ModItems.VOLLEY_HALL);
							entries.add(ModBlocks.BADMINTON_COURT_ITEM);
							entries.add(ModItems.BADMINTON_HALL_BUILDER);
							entries.add(ModBlocks.CARD_TABLE_ITEM);
							entries.add(ModItems.CARD_PARLOR);
							entries.add(ModBlocks.MAHJONG_TABLE_ITEM);
							entries.add(ModItems.MAHJONG_PARLOR_BUILDER);
							entries.add(ModBlocks.XIANGQI_TABLE_ITEM);
							entries.add(ModItems.XIANGQI_PARLOR);
							entries.add(ModBlocks.BILLIARDS_TABLE_ITEM);
							entries.add(ModBlocks.SNOOKER_TABLE_ITEM);
							entries.add(ModItems.BILLIARDS_CUE);
							entries.add(ModItems.BILLIARDS_REST_CUE);
							entries.add(ModItems.BILLIARDS_HALL_BUILDER);
							entries.add(Baseball.BAT);
							entries.add(Baseball.BALL);
							entries.add(Baseball.GLOVE);
							entries.add(Baseball.MACHINE_ITEM);
							entries.add(Baseball.BOARD_ITEM);
							entries.add(Baseball.CAGE);
							entries.add(io.github.hiroaaaa.ballsports.sport.soccer.Soccer.BALL_ITEM);
							entries.add(io.github.hiroaaaa.ballsports.sport.soccer.Soccer.PITCH_BUILDER);
							entries.add(io.github.hiroaaaa.ballsports.sport.hockey.Hockey.STICK_ITEM);
							entries.add(io.github.hiroaaaa.ballsports.sport.hockey.Hockey.PUCK_ITEM);
							entries.add(io.github.hiroaaaa.ballsports.sport.hockey.Hockey.RINK_BUILDER_ITEM);
							entries.add(io.github.hiroaaaa.ballsports.sport.hockey.Hockey.ICE_ITEM);
							entries.add(io.github.hiroaaaa.ballsports.sport.hockey.Hockey.BOARD_ITEM);
							entries.add(io.github.hiroaaaa.ballsports.whacamole.WhacAMole.MACHINE_ITEM);
							entries.add(io.github.hiroaaaa.ballsports.whacamole.WhacAMole.HAMMER_RED);
							entries.add(io.github.hiroaaaa.ballsports.whacamole.WhacAMole.HAMMER_GOLD);
							entries.add(io.github.hiroaaaa.ballsports.whacamole.WhacAMole.STALL_BUILDER);
							entries.add(io.github.hiroaaaa.ballsports.moleroulette.MoleRoulette.MACHINE_ITEM);
							for (net.minecraft.item.Item prop : io.github.hiroaaaa.ballsports.moleroulette.MoleRoulette.PROPS) entries.add(prop);
							entries.add(ModItems.PINGPONG_GUIDEBOOK);
						}
				),
				v -> PINGPONG = v
		);
	}
}
