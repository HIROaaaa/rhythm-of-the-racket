package io.github.hiroaaaa.ballsports.core.registry;
import io.github.hiroaaaa.ballsports.sport.volleyball.*;


import io.github.hiroaaaa.ballsports.sport.badminton.block.BadmintonCoreBlock;
import io.github.hiroaaaa.ballsports.sport.badminton.block.BadmintonCourtBlock;
import io.github.hiroaaaa.ballsports.sport.badminton.block.BadmintonNetBlock;
import io.github.hiroaaaa.ballsports.sport.badminton.item.BadmintonCourtItem;
import io.github.hiroaaaa.ballsports.sport.pingpong.block.GiantPingPongCoreBlock;
import io.github.hiroaaaa.ballsports.sport.pingpong.block.GiantPingPongNetBlock;
import io.github.hiroaaaa.ballsports.sport.pingpong.block.GiantPingPongTableBlock;
import io.github.hiroaaaa.ballsports.sport.pingpong.block.GiantTableBlockEntity;
import io.github.hiroaaaa.ballsports.sport.pingpong.block.PingPongTableBlock;
import io.github.hiroaaaa.ballsports.sport.pingpong.block.RacketWorkbenchBlock;
import io.github.hiroaaaa.ballsports.sport.pingpong.equipment.RacketWorkbenchScreenHandler;
import io.github.hiroaaaa.ballsports.core.match.ScoreboardBlock;
import io.github.hiroaaaa.ballsports.core.match.ScoreboardBlockEntity;
import io.github.hiroaaaa.ballsports.core.match.ScoreboardScreenHandler;
import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;
import io.github.hiroaaaa.ballsports.core.registry.Registrar;
import io.github.hiroaaaa.ballsports.card.CardTableBlock;
import io.github.hiroaaaa.ballsports.card.CardTableBlockEntity;
import io.github.hiroaaaa.ballsports.card.CardTablePartBlock;
import io.github.hiroaaaa.ballsports.mahjong.world.MahjongTableBlock;
import io.github.hiroaaaa.ballsports.mahjong.world.MahjongTableBlockEntity;
import io.github.hiroaaaa.ballsports.mahjong.world.MahjongTablePartBlock;
import io.github.hiroaaaa.ballsports.mahjong.world.MahjongWageringScreenHandler;
import io.github.hiroaaaa.ballsports.xiangqi.world.XiangqiTableBlock;
import io.github.hiroaaaa.ballsports.xiangqi.world.XiangqiTableBlockEntity;
import io.github.hiroaaaa.ballsports.xiangqi.world.XiangqiTablePartBlock;
import io.github.hiroaaaa.ballsports.sport.billiards.block.BilliardsTableBlock;
import io.github.hiroaaaa.ballsports.sport.billiards.block.BilliardsTableBlockEntity;
import io.github.hiroaaaa.ballsports.sport.billiards.block.BilliardsTablePartBlock;
import io.github.hiroaaaa.ballsports.sport.billiards.block.SnookerTableBlock;
import io.github.hiroaaaa.ballsports.sport.billiards.block.SnookerTablePartBlock;
import net.minecraft.block.AbstractBlock;
import net.minecraft.block.Block;
import net.minecraft.block.MapColor;
import net.minecraft.block.entity.BlockEntityType;
import net.minecraft.item.BlockItem;
import net.minecraft.item.Item;
import net.minecraft.sound.BlockSoundGroup;

import java.util.function.Consumer;
import java.util.function.Supplier;

/** 方块注册表。 */
public final class ModBlocks {

	/** 乒乓球台：3×5 格多方块整桌结构。 */
	public static Block PINGPONG_TABLE;

	public static Item PINGPONG_TABLE_ITEM;

	/** 巨型乒乓球台：19×31 格多方块结构与中心锚点、0.90 格球网。 */
	public static Block GIANT_PINGPONG_TABLE;
	public static Item GIANT_PINGPONG_TABLE_ITEM;
	public static Block GIANT_PINGPONG_CORE;
	public static Block GIANT_PINGPONG_NET;

	/** 标准羽毛球场：13×25 格多方块地胶、中心锚点与 1.80 格镂空球网。 */
	public static Block BADMINTON_COURT;
	public static Item BADMINTON_COURT_ITEM;
	public static Block BADMINTON_CORE;
	public static Block BADMINTON_NET;

	/** 记分牌：支持双方准备开启 11 分制比赛。 */
	public static Block SCOREBOARD;

	public static Item SCOREBOARD_ITEM;

	/** 球拍制作台：支持双面贴胶、单面补胶与正反手换胶皮。 */
	public static Block RACKET_WORKBENCH;
	public static Item RACKET_WORKBENCH_ITEM;

	/** 自发光赛事级 PVC 运动地胶方块（亮度 15，兼顾原版与光影下赛场地面均光照明）。 */
	public static Block BLUE_COURT_FLOOR;
	public static Block CYAN_COURT_FLOOR;
	public static Block WHITE_COURT_FLOOR;
	public static Block RED_COURT_FLOOR;
	public static Block GREEN_COURT_FLOOR;
	public static Block ORANGE_COURT_FLOOR;

	public static BlockEntityType<ScoreboardBlockEntity> SCOREBOARD_BLOCK_ENTITY;
	public static BlockEntityType<GiantTableBlockEntity> GIANT_TABLE_BLOCK_ENTITY;

	/** 3x3 多方块麻将桌：中心主块、8 占位块与桌体 BlockEntity。 */
	public static Block CARD_TABLE;
	public static Item CARD_TABLE_ITEM;
	public static Block CARD_TABLE_PART;
	public static BlockEntityType<CardTableBlockEntity> CARD_TABLE_BLOCK_ENTITY;
		public static Block AIR_TABLE;
	public static Item AIR_TABLE_ITEM;
	public static Block AIR_TABLE_PART;
	public static BlockEntityType<CardTableBlockEntity> AIR_TABLE_BLOCK_ENTITY;
	public static Block MAHJONG_TABLE;
	public static Item MAHJONG_TABLE_ITEM;
	public static Block MAHJONG_TABLE_PART;
	public static BlockEntityType<MahjongTableBlockEntity> MAHJONG_TABLE_BLOCK_ENTITY;
	/** 3x3 多方块中国象棋桌：中心主块、8 占位块与桌体 BlockEntity。 */
	public static Block XIANGQI_TABLE;
	public static Item XIANGQI_TABLE_ITEM;
	public static Block XIANGQI_TABLE_PART;
	public static BlockEntityType<XiangqiTableBlockEntity> XIANGQI_TABLE_BLOCK_ENTITY;

	/** 5x3 中式八球台球桌：中心主块、14 占位块与桌体 BlockEntity。 */
	public static Block BILLIARDS_TABLE;
	public static Item BILLIARDS_TABLE_ITEM;
	public static Block BILLIARDS_TABLE_PART;
	public static Block SNOOKER_TABLE;
	public static Item SNOOKER_TABLE_ITEM;
	public static Block SNOOKER_TABLE_PART;
	public static BlockEntityType<BilliardsTableBlockEntity> BILLIARDS_TABLE_BLOCK_ENTITY;

	private ModBlocks() {
	}

	private static Block createCourtFloor(MapColor mapColor) {
		return new Block(CourtFinish.floor(mapColor, BlockSoundGroup.WOOL));
	}

	private static void registerBlockAndItem(String name, Supplier<Block> blockFactory,
											 Consumer<Block> setter, Supplier<Block> blockGetter) {
		Registrar.block(name, blockFactory, setter);
		Registrar.item(name, () -> new BlockItem(blockGetter.get(), new Item.Settings()), item -> { });
	}

	public static Block HALL_WOOD, VOLLEY_WOOD, VOLLEY_NET, VOLLEY_FLOOR, BEACH_SAND, BEACH_BASE, VOLLEY_POST;

	public static void register() {
		Registrar.block("hall_wood", () -> new Block(CourtFinish.floor(MapColor.ORANGE, BlockSoundGroup.WOOD)), b -> HALL_WOOD = b);
		Registrar.block("volleyball_wood", () -> new Block(CourtFinish.volleyWood()), b -> VOLLEY_WOOD = b);
		Registrar.block("volleyball_post", () -> new VolleySurface.Post(AbstractBlock.Settings.create().strength(2).nonOpaque()), b -> VOLLEY_POST = b);
		Registrar.block("volleyball_net", () -> new VolleySurface.Net(AbstractBlock.Settings.create().strength(1).nonOpaque()), b -> VOLLEY_NET = b);
		Registrar.block("beach_sand", () -> new VolleySurface.Sand(VolleySurface.Sand.sandSettings()), b -> BEACH_SAND = b);
		Registrar.block("beach_base", () -> new VolleySurface(VolleySurface.baseSettings()), b -> BEACH_BASE = b);
		Registrar.block("volleyball_floor", () -> new VolleySurface(VolleySurface.floorSettings()), b -> VOLLEY_FLOOR = b);
		Registrar.block("pingpong_table", () -> new PingPongTableBlock(
				AbstractBlock.Settings.create()
						.strength(1.0F)
						.sounds(BlockSoundGroup.WOOD)
						.nonOpaque()), v -> PINGPONG_TABLE = v);
		Registrar.item("pingpong_table", () -> new BlockItem(PINGPONG_TABLE, new Item.Settings()),
				v -> PINGPONG_TABLE_ITEM = v);
		Registrar.block("giant_pingpong_table", () -> new GiantPingPongTableBlock(
				AbstractBlock.Settings.create()
						.strength(1.5F)
						.sounds(BlockSoundGroup.WOOD)
						.nonOpaque()), v -> GIANT_PINGPONG_TABLE = v);
		Registrar.item("giant_pingpong_table", () -> new BlockItem(GIANT_PINGPONG_TABLE, new Item.Settings()),
				v -> GIANT_PINGPONG_TABLE_ITEM = v);
		Registrar.block("giant_pingpong_core", () -> new GiantPingPongCoreBlock(
				AbstractBlock.Settings.create()
						.strength(1.5F)
						.sounds(BlockSoundGroup.WOOD)
						.nonOpaque()), v -> GIANT_PINGPONG_CORE = v);
		Registrar.block("giant_pingpong_net", () -> new GiantPingPongNetBlock(
				AbstractBlock.Settings.create()
						.strength(0.5F)
						.sounds(BlockSoundGroup.WOOL)
						.nonOpaque()), v -> GIANT_PINGPONG_NET = v);
		Registrar.block("badminton_court", () -> new BadmintonCourtBlock(
				CourtFinish.floor(MapColor.GREEN, BlockSoundGroup.WOOL)), v -> BADMINTON_COURT = v);
		Registrar.item("badminton_court", () -> new BadmintonCourtItem(BADMINTON_COURT, new Item.Settings()),
				v -> BADMINTON_COURT_ITEM = v);
		Registrar.block("badminton_core", () -> new BadmintonCoreBlock(
				CourtFinish.floor(MapColor.GREEN, BlockSoundGroup.WOOL)), v -> BADMINTON_CORE = v);
		Registrar.block("badminton_net", () -> new BadmintonNetBlock(
				AbstractBlock.Settings.create()
						.strength(0.5F)
						.sounds(BlockSoundGroup.WOOL)
						.nonOpaque()), v -> BADMINTON_NET = v);
		Registrar.block("scoreboard", () -> new ScoreboardBlock(
				AbstractBlock.Settings.create()
						.strength(1.0F)
						.sounds(BlockSoundGroup.WOOD)
						.nonOpaque()), v -> SCOREBOARD = v);
		Registrar.item("scoreboard", () -> new BlockItem(SCOREBOARD, new Item.Settings()),
				v -> SCOREBOARD_ITEM = v);
		Registrar.block("racket_workbench", () -> new RacketWorkbenchBlock(
				AbstractBlock.Settings.create()
						.mapColor(MapColor.OAK_TAN)
						.strength(2.5F)
						.sounds(BlockSoundGroup.WOOD)), v -> RACKET_WORKBENCH = v);
		Registrar.item("racket_workbench", () -> new BlockItem(RACKET_WORKBENCH, new Item.Settings()),
				v -> RACKET_WORKBENCH_ITEM = v);
		registerBlockAndItem("blue_court_floor", () -> createCourtFloor(MapColor.BLUE),
				v -> BLUE_COURT_FLOOR = v, () -> BLUE_COURT_FLOOR);
		registerBlockAndItem("cyan_court_floor", () -> createCourtFloor(MapColor.CYAN),
				v -> CYAN_COURT_FLOOR = v, () -> CYAN_COURT_FLOOR);
		registerBlockAndItem("white_court_floor", () -> createCourtFloor(MapColor.WHITE),
				v -> WHITE_COURT_FLOOR = v, () -> WHITE_COURT_FLOOR);
		registerBlockAndItem("red_court_floor", () -> createCourtFloor(MapColor.RED),
				v -> RED_COURT_FLOOR = v, () -> RED_COURT_FLOOR);
		registerBlockAndItem("green_court_floor", () -> createCourtFloor(MapColor.GREEN),
				v -> GREEN_COURT_FLOOR = v, () -> GREEN_COURT_FLOOR);
		registerBlockAndItem("orange_court_floor", () -> createCourtFloor(MapColor.ORANGE),
				v -> ORANGE_COURT_FLOOR = v, () -> ORANGE_COURT_FLOOR);
		Registrar.blockEntityType("scoreboard",
				() -> BallSportsServices.PLATFORM.createBlockEntityType(ScoreboardBlockEntity::new, SCOREBOARD),
				v -> SCOREBOARD_BLOCK_ENTITY = v);
		Registrar.blockEntityType("giant_pingpong_table",
				() -> BallSportsServices.PLATFORM.createBlockEntityType(GiantTableBlockEntity::new, GIANT_PINGPONG_CORE),
				v -> GIANT_TABLE_BLOCK_ENTITY = v);
		Registrar.block("card_table", () -> new CardTableBlock(
				AbstractBlock.Settings.create()
						.mapColor(MapColor.DARK_GREEN)
						.strength(1.5F)
						.sounds(BlockSoundGroup.WOOD)
						.dynamicBounds().pistonBehavior(net.minecraft.block.piston.PistonBehavior.BLOCK).nonOpaque()), v -> CARD_TABLE = v);
		Registrar.item("card_table", () -> new BlockItem(CARD_TABLE, new Item.Settings()),
				v -> CARD_TABLE_ITEM = v);
		Registrar.block("card_table_part", () -> new CardTablePartBlock(
				AbstractBlock.Settings.create()
						.mapColor(MapColor.DARK_GREEN)
						.strength(1.5F)
						.sounds(BlockSoundGroup.WOOD)
						.dynamicBounds().pistonBehavior(net.minecraft.block.piston.PistonBehavior.BLOCK).nonOpaque()), v -> CARD_TABLE_PART = v);
		Registrar.blockEntityType("card_table",
				() -> BallSportsServices.PLATFORM.createBlockEntityType(CardTableBlockEntity::new, CARD_TABLE),
				v -> CARD_TABLE_BLOCK_ENTITY = v);
		Registrar.block("aeroplane_table", () -> new CardTableBlock.Air(
				AbstractBlock.Settings.create()
						.mapColor(MapColor.DARK_GREEN)
						.strength(1.5F)
						.sounds(BlockSoundGroup.WOOD)
						.dynamicBounds().pistonBehavior(net.minecraft.block.piston.PistonBehavior.BLOCK).nonOpaque()), v -> AIR_TABLE = v);
		Registrar.item("aeroplane_table", () -> new BlockItem(AIR_TABLE, new Item.Settings()),
				v -> AIR_TABLE_ITEM = v);
		Registrar.block("aeroplane_table_part", () -> new CardTablePartBlock.Air(
				AbstractBlock.Settings.create()
						.mapColor(MapColor.DARK_GREEN)
						.strength(1.5F)
						.sounds(BlockSoundGroup.WOOD)
						.dynamicBounds().pistonBehavior(net.minecraft.block.piston.PistonBehavior.BLOCK).nonOpaque()), v -> AIR_TABLE_PART = v);
		Registrar.blockEntityType("aeroplane_table",
				() -> BallSportsServices.PLATFORM.createBlockEntityType(CardTableBlockEntity::new, AIR_TABLE),
				v -> AIR_TABLE_BLOCK_ENTITY = v);
		Registrar.block("mahjong_table", () -> new MahjongTableBlock(
				AbstractBlock.Settings.create()
						.mapColor(MapColor.DARK_GREEN)
						.strength(1.5F)
						.sounds(BlockSoundGroup.WOOD)
						.nonOpaque()), v -> MAHJONG_TABLE = v);
		Registrar.item("mahjong_table", () -> new BlockItem(MAHJONG_TABLE, new Item.Settings()),
				v -> MAHJONG_TABLE_ITEM = v);
		Registrar.block("mahjong_table_part", () -> new MahjongTablePartBlock(
				AbstractBlock.Settings.create()
						.mapColor(MapColor.DARK_GREEN)
						.strength(1.5F)
						.sounds(BlockSoundGroup.WOOD)
						.nonOpaque()), v -> MAHJONG_TABLE_PART = v);
		Registrar.blockEntityType("mahjong_table",
				() -> BallSportsServices.PLATFORM.createBlockEntityType(MahjongTableBlockEntity::new, MAHJONG_TABLE),
				v -> MAHJONG_TABLE_BLOCK_ENTITY = v);
		Registrar.block("xiangqi_table", () -> new XiangqiTableBlock(
				AbstractBlock.Settings.create()
						.mapColor(MapColor.OAK_TAN)
						.strength(1.5F)
						.sounds(BlockSoundGroup.WOOD)
						.nonOpaque()), v -> XIANGQI_TABLE = v);
		Registrar.item("xiangqi_table", () -> new BlockItem(XIANGQI_TABLE, new Item.Settings()),
				v -> XIANGQI_TABLE_ITEM = v);
		Registrar.block("xiangqi_table_part", () -> new XiangqiTablePartBlock(
				AbstractBlock.Settings.create()
						.mapColor(MapColor.OAK_TAN)
						.strength(1.5F)
						.sounds(BlockSoundGroup.WOOD)
						.nonOpaque()), v -> XIANGQI_TABLE_PART = v);
		Registrar.blockEntityType("xiangqi_table",
				() -> BallSportsServices.PLATFORM.createBlockEntityType(XiangqiTableBlockEntity::new, XIANGQI_TABLE),
				v -> XIANGQI_TABLE_BLOCK_ENTITY = v);
		Registrar.block("billiards_table", () -> new BilliardsTableBlock(
				AbstractBlock.Settings.create()
						.mapColor(MapColor.EMERALD_GREEN)
						.strength(1.5F)
						.sounds(BlockSoundGroup.WOOD)
						.nonOpaque()), v -> BILLIARDS_TABLE = v);
		Registrar.item("billiards_table", () -> new BlockItem(BILLIARDS_TABLE, new Item.Settings()),
				v -> BILLIARDS_TABLE_ITEM = v);
		Registrar.block("billiards_table_part", () -> new BilliardsTablePartBlock(
				AbstractBlock.Settings.create()
						.mapColor(MapColor.EMERALD_GREEN)
						.strength(1.5F)
						.sounds(BlockSoundGroup.WOOD)
						.nonOpaque()), v -> BILLIARDS_TABLE_PART = v);
		Registrar.block("snooker_table", () -> new SnookerTableBlock(
				AbstractBlock.Settings.create()
						.mapColor(MapColor.EMERALD_GREEN)
						.strength(1.8F)
						.sounds(BlockSoundGroup.WOOD)
						.nonOpaque()), v -> SNOOKER_TABLE = v);
		Registrar.item("snooker_table", () -> new BlockItem(SNOOKER_TABLE, new Item.Settings()),
				v -> SNOOKER_TABLE_ITEM = v);
		Registrar.block("snooker_table_part", () -> new SnookerTablePartBlock(
				AbstractBlock.Settings.create()
						.mapColor(MapColor.EMERALD_GREEN)
						.strength(1.8F)
						.sounds(BlockSoundGroup.WOOD)
						.nonOpaque()), v -> SNOOKER_TABLE_PART = v);
		Registrar.blockEntityType("billiards_table",
				() -> BallSportsServices.PLATFORM.createBlockEntityType(
						BilliardsTableBlockEntity::new, BILLIARDS_TABLE, SNOOKER_TABLE),
				v -> BILLIARDS_TABLE_BLOCK_ENTITY = v);
		ScoreboardScreenHandler.register();
		RacketWorkbenchScreenHandler.register();
		MahjongWageringScreenHandler.register();
	}
}
