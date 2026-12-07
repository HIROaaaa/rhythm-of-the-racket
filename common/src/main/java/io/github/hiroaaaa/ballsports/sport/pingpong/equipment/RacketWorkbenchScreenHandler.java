package io.github.hiroaaaa.ballsports.sport.pingpong.equipment;

import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;
import io.github.hiroaaaa.ballsports.core.registry.ModBlocks;
import io.github.hiroaaaa.ballsports.core.registry.Registrar;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.inventory.CraftingResultInventory;
import net.minecraft.inventory.Inventory;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.ScreenHandlerContext;
import net.minecraft.screen.ScreenHandlerType;
import net.minecraft.screen.slot.Slot;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;

/**
 * Container menu for {@code ballsports:racket_workbench}:
 * Slot 0 = Base (Blade / Starter Paddle / Custom Paddle),
 * Slot 1 = Forehand Red Rubber, Slot 2 = Backhand Black Rubber,
 * Slot 3 = Assembled Custom Paddle Output.
 */
public class RacketWorkbenchScreenHandler extends ScreenHandler {

	public static final int BASE_SLOT = 0;
	public static final int FOREHAND_SLOT = 1;
	public static final int BACKHAND_SLOT = 2;
	public static final int OUTPUT_SLOT = 3;
	private static final int PLAYER_INV_START = 4;
	private static final int PLAYER_HOTBAR_START = 31;
	private static final int TOTAL_SLOTS = 40;

	public static ScreenHandlerType<RacketWorkbenchScreenHandler> TYPE;

	public static void register() {
		Registrar.screenHandlerType(
				"racket_workbench",
				() -> BallSportsServices.PLATFORM.createExtendedScreenHandlerType(
						(syncId, inv, buf) -> {
							buf.readBlockPos();
							return new RacketWorkbenchScreenHandler(syncId, inv, ScreenHandlerContext.EMPTY);
						}
				),
				v -> TYPE = v);
	}

	private final ScreenHandlerContext context;
	private final SimpleInventory input = new SimpleInventory(3) {
		@Override
		public void markDirty() {
			super.markDirty();
			RacketWorkbenchScreenHandler.this.onContentChanged(this);
		}
	};
	private final CraftingResultInventory output = new CraftingResultInventory();

	public RacketWorkbenchScreenHandler(int syncId, PlayerInventory playerInv, ScreenHandlerContext context) {
		super(TYPE, syncId);
		this.context = context != null ? context : ScreenHandlerContext.EMPTY;

		this.addSlot(new Slot(this.input, BASE_SLOT, 22, 48) {
			@Override
			public boolean canInsert(ItemStack stack) {
				return RacketWorkbenchAssembler.isValidBaseItem(stack);
			}

			@Override
			public int getMaxItemCount() {
				return 1;
			}
		});

		this.addSlot(new Slot(this.input, FOREHAND_SLOT, 58, 26) {
			@Override
			public boolean canInsert(ItemStack stack) {
				return RacketWorkbenchAssembler.isValidRubberItem(stack);
			}
		});

		this.addSlot(new Slot(this.input, BACKHAND_SLOT, 58, 70) {
			@Override
			public boolean canInsert(ItemStack stack) {
				return RacketWorkbenchAssembler.isValidRubberItem(stack);
			}
		});

		this.addSlot(new Slot(this.output, 0, 104, 48) {
			@Override
			public boolean canInsert(ItemStack stack) {
				return false;
			}

			@Override
			public void onTakeItem(PlayerEntity player, ItemStack stack) {
				RacketWorkbenchScreenHandler.this.handleTakeResult(player, stack);
				super.onTakeItem(player, stack);
			}
		});

		for (int row = 0; row < 3; row++) {
			for (int col = 0; col < 9; col++) {
				this.addSlot(new Slot(playerInv, col + row * 9 + 9, 47 + col * 18, 110 + row * 18));
			}
		}

		for (int col = 0; col < 9; col++) {
			this.addSlot(new Slot(playerInv, col, 47 + col * 18, 168));
		}
	}

	private void handleTakeResult(PlayerEntity player, ItemStack taken) {
		RacketWorkbenchAssembler.AssemblyPlan plan = getPreviewPlan();
		if (plan != null) {
			if (plan.consumeBase()) {
				this.input.removeStack(BASE_SLOT, 1);
			}
			if (plan.consumeForehand()) {
				this.input.removeStack(FOREHAND_SLOT, 1);
			}
			if (plan.consumeBackhand()) {
				this.input.removeStack(BACKHAND_SLOT, 1);
			}
			this.input.markDirty();
			this.context.run((world, pos) -> world.playSound(
					null, pos, SoundEvents.BLOCK_SMITHING_TABLE_USE, SoundCategory.BLOCKS, 0.85F, 1.1F));
		}
		updateResult();
	}

	@Override
	public void onContentChanged(Inventory inventory) {
		super.onContentChanged(inventory);
		if (inventory == this.input) {
			updateResult();
		}
	}

	private void updateResult() {
		RacketWorkbenchAssembler.AssemblyPlan plan = getPreviewPlan();
		ItemStack next = RacketWorkbenchAssembler.createResultStack(plan);
		this.output.setStack(0, next);
		this.sendContentUpdates();
	}

	public RacketWorkbenchAssembler.AssemblyPlan getPreviewPlan() {
		return RacketWorkbenchAssembler.evaluateStacks(
				this.input.getStack(BASE_SLOT),
				this.input.getStack(FOREHAND_SLOT),
				this.input.getStack(BACKHAND_SLOT));
	}

	public ItemStack getBaseStack() {
		return this.input.getStack(BASE_SLOT);
	}

	@Override
	public ItemStack quickMove(PlayerEntity player, int slotIndex) {
		ItemStack copied = ItemStack.EMPTY;
		Slot slot = this.slots.get(slotIndex);
		if (slot == null || !slot.hasStack()) {
			return ItemStack.EMPTY;
		}
		ItemStack slotStack = slot.getStack();
		copied = slotStack.copy();

		if (slotIndex == OUTPUT_SLOT) {
			if (!this.insertItem(slotStack, PLAYER_INV_START, TOTAL_SLOTS, true)) {
				return ItemStack.EMPTY;
			}
			slot.onQuickTransfer(slotStack, copied);
		} else if (slotIndex < PLAYER_INV_START) {
			if (!this.insertItem(slotStack, PLAYER_INV_START, TOTAL_SLOTS, false)) {
				return ItemStack.EMPTY;
			}
		} else if (RacketWorkbenchAssembler.isValidBaseItem(slotStack)) {
			if (!this.insertItem(slotStack, BASE_SLOT, BASE_SLOT + 1, false)) {
				return ItemStack.EMPTY;
			}
		} else if (RacketWorkbenchAssembler.isValidRubberItem(slotStack)) {
			if (!this.insertItem(slotStack, FOREHAND_SLOT, BACKHAND_SLOT + 1, false)) {
				return ItemStack.EMPTY;
			}
		} else if (slotIndex < PLAYER_HOTBAR_START) {
			if (!this.insertItem(slotStack, PLAYER_HOTBAR_START, TOTAL_SLOTS, false)) {
				return ItemStack.EMPTY;
			}
		} else if (!this.insertItem(slotStack, PLAYER_INV_START, PLAYER_HOTBAR_START, false)) {
			return ItemStack.EMPTY;
		}

		if (slotStack.isEmpty()) {
			slot.setStack(ItemStack.EMPTY);
		} else {
			slot.markDirty();
		}

		if (slotStack.getCount() == copied.getCount()) {
			return ItemStack.EMPTY;
		}

		slot.onTakeItem(player, slotStack);
		return copied;
	}

	@Override
	public boolean canUse(PlayerEntity player) {
		return canUse(this.context, player, ModBlocks.RACKET_WORKBENCH);
	}

	@Override
	public void onClosed(PlayerEntity player) {
		super.onClosed(player);
		this.context.run((world, pos) -> this.dropInventory(player, this.input));
	}
}
