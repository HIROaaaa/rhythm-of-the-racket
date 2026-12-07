package io.github.hiroaaaa.ballsports.sport.pingpong.equipment;

import io.github.hiroaaaa.ballsports.sport.pingpong.item.CustomPingPongPaddleItem;
import io.github.hiroaaaa.ballsports.sport.pingpong.item.PingPongBladeItem;
import io.github.hiroaaaa.ballsports.sport.pingpong.item.PingPongRubberItem;
import net.minecraft.inventory.RecipeInputInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.recipe.RecipeSerializer;
import net.minecraft.recipe.SpecialCraftingRecipe;
import net.minecraft.recipe.book.CraftingRecipeCategory;
import net.minecraft.registry.DynamicRegistryManager;
import net.minecraft.util.Identifier;
import net.minecraft.world.World;

import java.util.ArrayList;
import java.util.List;

/**
 * Dual-mode crafting table assembly recipe (1.20.1 SpecialCraftingRecipe):
 * 1) Assemble new paddle: 1 x {@link PingPongBladeItem} + 2 x {@link PingPongRubberItem}
 *    (1st rubber in grid slot order = Red Forehand, 2nd rubber = Black Backhand).
 * 2) Re-rubber active side: 1 x {@link CustomPingPongPaddleItem} + 1 x {@link PingPongRubberItem}
 *    (replaces currently active side rubber while keeping blade & opposite rubber).
 */
public class PaddleAssemblyRecipe extends SpecialCraftingRecipe {

	public PaddleAssemblyRecipe(Identifier id, CraftingRecipeCategory category) {
		super(id, category);
	}

	@Override
	public boolean matches(RecipeInputInventory input, World world) {
		int blades = 0;
		int rubbers = 0;
		int paddles = 0;
		for (int i = 0; i < input.size(); i++) {
			ItemStack stack = input.getStack(i);
			if (stack.isEmpty()) {
				continue;
			}
			if (stack.getItem() instanceof PingPongBladeItem) {
				blades++;
			} else if (stack.getItem() instanceof PingPongRubberItem) {
				rubbers++;
			} else if (stack.getItem() instanceof CustomPingPongPaddleItem) {
				paddles++;
			} else {
				return false;
			}
		}
		boolean newAssembly = blades == 1 && rubbers == 2 && paddles == 0;
		boolean reRubber = blades == 0 && rubbers == 1 && paddles == 1;
		return newAssembly || reRubber;
	}

	@Override
	public ItemStack craft(RecipeInputInventory input, DynamicRegistryManager registryManager) {
		PingPongBladeItem foundBlade = null;
		ItemStack existingPaddle = ItemStack.EMPTY;
		List<RubberType> rubbers = new ArrayList<RubberType>(2);

		for (int i = 0; i < input.size(); i++) {
			ItemStack stack = input.getStack(i);
			if (stack.isEmpty()) {
				continue;
			}
			if (stack.getItem() instanceof PingPongBladeItem) {
				foundBlade = (PingPongBladeItem) stack.getItem();
			} else if (stack.getItem() instanceof PingPongRubberItem) {
				rubbers.add(((PingPongRubberItem) stack.getItem()).rubberType());
			} else if (stack.getItem() instanceof CustomPingPongPaddleItem) {
				existingPaddle = stack;
			}
		}

		if (foundBlade != null && rubbers.size() == 2 && existingPaddle.isEmpty()) {
			return CustomPingPongPaddleItem.createStack(
					foundBlade.bladeType(), rubbers.get(0), rubbers.get(1), PaddleConfig.SIDE_FOREHAND_RED);
		}
		if (!existingPaddle.isEmpty() && rubbers.size() == 1 && foundBlade == null) {
			PaddleConfig prev = CustomPingPongPaddleItem.getConfig(existingPaddle);
			ItemStack result = new ItemStack(PingPongEquipmentRegistry.CUSTOM_PINGPONG_PADDLE);
			CustomPingPongPaddleItem.setConfig(result, prev.withRubberOnActiveSide(rubbers.get(0)));
			return result;
		}
		return ItemStack.EMPTY;
	}

	@Override
	public boolean fits(int width, int height) {
		return width * height >= 2;
	}

	@Override
	public RecipeSerializer<?> getSerializer() {
		return PingPongEquipmentRegistry.PADDLE_ASSEMBLY_SERIALIZER;
	}
}
