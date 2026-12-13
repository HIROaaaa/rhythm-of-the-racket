package io.github.hiroaaaa.ballsports.sport.baseball;

import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;
import io.github.hiroaaaa.ballsports.core.registry.Registrar;
import io.github.hiroaaaa.ballsports.sport.baseball.entity.BaseballEntity;
import io.github.hiroaaaa.ballsports.sport.baseball.item.BaseballBatItem;
import io.github.hiroaaaa.ballsports.sport.baseball.item.BaseballGloveItem;
import io.github.hiroaaaa.ballsports.sport.baseball.item.BaseballItem;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.SpawnGroup;
import net.minecraft.item.Item;
import net.minecraft.sound.SoundEvent;

public final class Baseball {
	public static Item BALL, BAT, GLOVE;
	public static EntityType<BaseballEntity> ENTITY;
	public static SoundEvent THROW, CATCH, CRACK;

	private Baseball() {}

	public static void register() {
		BattingServer.register();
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
