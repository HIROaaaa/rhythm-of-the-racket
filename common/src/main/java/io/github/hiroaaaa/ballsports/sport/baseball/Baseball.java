package io.github.hiroaaaa.ballsports.sport.baseball;

import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;
import io.github.hiroaaaa.ballsports.core.registry.Registrar;
import io.github.hiroaaaa.ballsports.sport.baseball.entity.BaseballEntity;
import io.github.hiroaaaa.ballsports.sport.baseball.item.BaseballBatItem;
import io.github.hiroaaaa.ballsports.sport.baseball.item.BaseballGloveItem;
import io.github.hiroaaaa.ballsports.sport.baseball.item.BaseballItem;
import io.github.hiroaaaa.ballsports.sport.baseball.item.BaseballCageBuilderItem;
import net.minecraft.block.AbstractBlock;
import net.minecraft.block.Block;
import net.minecraft.block.entity.BlockEntityType;
import net.minecraft.item.BlockItem;
import net.minecraft.state.property.Properties;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.SpawnGroup;
import net.minecraft.item.Item;
import net.minecraft.sound.SoundEvent;

public final class Baseball {
	public static Item BALL, BAT, GLOVE, CAGE, MACHINE_ITEM, BOARD_ITEM;
	public static Block MACHINE, BOARD;
	public static BlockEntityType<BaseballPitchingMachineBlockEntity> MACHINE_TYPE;
	public static EntityType<BaseballEntity> ENTITY;
	public static SoundEvent THROW, CATCH, CRACK;

	private Baseball() {}

	public static void register() {
		BattingServer.register();
		BaseballPitchingMachineBlockEntity.register();
		Registrar.block("pitching_machine", () -> new BaseballPitchingMachineBlock(AbstractBlock.Settings.create()
				.strength(3).nonOpaque().luminance(s -> s.get(Properties.LIT) ? 15 : 0)), v -> MACHINE = v);
		Registrar.block("home_run_board", () -> new BaseballHomeRunBoardBlock(AbstractBlock.Settings.create()
				.strength(2).luminance(s -> s.get(Properties.LIT) ? 15 : 5)), v -> BOARD = v);
		Registrar.blockEntityType("pitching_machine", () -> BallSportsServices.PLATFORM.createBlockEntityType(
				BaseballPitchingMachineBlockEntity::new, MACHINE), v -> MACHINE_TYPE = v);
		Registrar.item("pitching_machine", () -> new BlockItem(MACHINE, new Item.Settings()), v -> MACHINE_ITEM = v);
		Registrar.item("home_run_board", () -> new BlockItem(BOARD, new Item.Settings()), v -> BOARD_ITEM = v);
		Registrar.item("baseball_cage", BaseballCageBuilderItem::new, v -> CAGE = v);
		Registrar.item("baseball", BaseballItem::new, v -> BALL = v);
		Registrar.item("baseball_bat", BaseballBatItem::new, v -> BAT = v);
		Registrar.item("baseball_glove", BaseballGloveItem::new, v -> GLOVE = v);
		Registrar.entityType("baseball", () -> BallSportsServices.PLATFORM.createEntityType(
				BaseballEntity::new, SpawnGroup.MISC, 0.18F, 0.18F, 192, 1), v -> ENTITY = v);
		Registrar.soundEvent("baseball.throw", () -> SoundEvent.of(Registrar.id("baseball.throw")), v -> THROW = v);
		Registrar.soundEvent("baseball.catch", () -> SoundEvent.of(Registrar.id("baseball.catch")), v -> CATCH = v);
		Registrar.soundEvent("baseball.crack", () -> SoundEvent.of(Registrar.id("baseball.crack")), v -> CRACK = v);
	}
}
