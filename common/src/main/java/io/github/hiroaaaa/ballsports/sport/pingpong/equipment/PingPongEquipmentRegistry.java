package io.github.hiroaaaa.ballsports.sport.pingpong.equipment;

import io.github.hiroaaaa.ballsports.core.registry.Registrar;
import io.github.hiroaaaa.ballsports.sport.pingpong.item.CustomPingPongPaddleItem;
import io.github.hiroaaaa.ballsports.sport.pingpong.item.PingPongBladeItem;
import io.github.hiroaaaa.ballsports.sport.pingpong.item.PingPongRubberItem;
import net.minecraft.component.ComponentType;
import net.minecraft.item.Item;
import net.minecraft.recipe.RecipeSerializer;
import net.minecraft.recipe.SpecialRecipeSerializer;

/**
 * Registers the 1.21.1 DataComponent, SpecialCraftingRecipe serializer, 5 rubbers,
 * 7 competitive blades, and the modular dual-sided custom ping-pong paddle.
 */
public final class PingPongEquipmentRegistry {

	public static ComponentType<PaddleConfig> CUSTOM_PADDLE_COMPONENT;
	public static RecipeSerializer<PaddleAssemblyRecipe> PADDLE_ASSEMBLY_SERIALIZER;

	public static Item RUBBER_INVERTED;
	public static Item RUBBER_SHORT_PIPS;
	public static Item RUBBER_MEDIUM_PIPS;
	public static Item RUBBER_LONG_PIPS;
	public static Item RUBBER_ANTI_SPIN;

	public static Item BLADE_VISCARIA;
	public static Item BLADE_FAN_ZHENDONG_ALC;
	public static Item BLADE_HURRICANE_LONG_5;
	public static Item BLADE_STIGA_CLIPPER;
	public static Item BLADE_MIZUTANI_JUN_ZLC;
	public static Item BLADE_SUPER_ZLC;
	public static Item BLADE_JOO_SAEHYUK;

	public static Item CUSTOM_PINGPONG_PADDLE;

	private static boolean registered;

	private PingPongEquipmentRegistry() {
	}

	public static void register() {
		if (registered) {
			return;
		}
		registered = true;

		Registrar.dataComponentType("custom_pingpong_paddle",
				() -> ComponentType.<PaddleConfig>builder()
						.codec(PaddleConfig.CODEC)
						.packetCodec(PaddleConfig.PACKET_CODEC)
						.build(),
				v -> CUSTOM_PADDLE_COMPONENT = v);

		Registrar.recipeSerializer("paddle_assembly",
				() -> new SpecialRecipeSerializer<PaddleAssemblyRecipe>(PaddleAssemblyRecipe::new),
				v -> PADDLE_ASSEMBLY_SERIALIZER = v);

		Registrar.item("rubber_inverted",
				() -> new PingPongRubberItem(RubberType.INVERTED, new Item.Settings()),
				v -> RUBBER_INVERTED = v);
		Registrar.item("rubber_short_pips",
				() -> new PingPongRubberItem(RubberType.SHORT_PIPS, new Item.Settings()),
				v -> RUBBER_SHORT_PIPS = v);
		Registrar.item("rubber_medium_pips",
				() -> new PingPongRubberItem(RubberType.MEDIUM_PIPS, new Item.Settings()),
				v -> RUBBER_MEDIUM_PIPS = v);
		Registrar.item("rubber_long_pips",
				() -> new PingPongRubberItem(RubberType.LONG_PIPS, new Item.Settings()),
				v -> RUBBER_LONG_PIPS = v);
		Registrar.item("rubber_anti_spin",
				() -> new PingPongRubberItem(RubberType.ANTI_SPIN, new Item.Settings()),
				v -> RUBBER_ANTI_SPIN = v);

		Registrar.item("blade_viscaria",
				() -> new PingPongBladeItem(BladeType.VISCARIA, new Item.Settings().maxCount(1)),
				v -> BLADE_VISCARIA = v);
		Registrar.item("blade_fan_zhendong_alc",
				() -> new PingPongBladeItem(BladeType.FAN_ZHENDONG_ALC, new Item.Settings().maxCount(1)),
				v -> BLADE_FAN_ZHENDONG_ALC = v);
		Registrar.item("blade_hurricane_long_5",
				() -> new PingPongBladeItem(BladeType.HURRICANE_LONG_5, new Item.Settings().maxCount(1)),
				v -> BLADE_HURRICANE_LONG_5 = v);
		Registrar.item("blade_stiga_clipper",
				() -> new PingPongBladeItem(BladeType.STIGA_CLIPPER, new Item.Settings().maxCount(1)),
				v -> BLADE_STIGA_CLIPPER = v);
		Registrar.item("blade_mizutani_jun_zlc",
				() -> new PingPongBladeItem(BladeType.MIZUTANI_JUN_ZLC, new Item.Settings().maxCount(1)),
				v -> BLADE_MIZUTANI_JUN_ZLC = v);
		Registrar.item("blade_super_zlc",
				() -> new PingPongBladeItem(BladeType.SUPER_ZLC, new Item.Settings().maxCount(1)),
				v -> BLADE_SUPER_ZLC = v);
		Registrar.item("blade_joo_saehyuk",
				() -> new PingPongBladeItem(BladeType.JOO_SAEHYUK, new Item.Settings().maxCount(1)),
				v -> BLADE_JOO_SAEHYUK = v);

		Registrar.item("custom_pingpong_paddle",
				() -> new CustomPingPongPaddleItem(new Item.Settings().maxCount(1)),
				v -> CUSTOM_PINGPONG_PADDLE = v);
	}
}
