package io.github.hiroaaaa.ballsports.mahjong.world;

import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;
import io.github.hiroaaaa.ballsports.core.registry.ModBlocks;
import io.github.hiroaaaa.ballsports.core.registry.Registrar;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.ScreenHandlerType;
import net.minecraft.screen.slot.Slot;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.math.BlockPos;

import java.util.ArrayList;
import java.util.List;

/**
 * 麻将下注暂存容器（5 个下注物品槽 + 玩家背包/快捷栏）：
 * - 玩家将待下注物品放入 0..4 槽位后点击「确认下注/跟注」才正式扣入牌桌托管奖池；
 * - 未确认即关闭界面（ESC/超时/断线/拆桌）时，暂存槽内物品安全退回玩家背包。
 */
public class MahjongWageringScreenHandler extends ScreenHandler {

    public static final int WAGER_SLOT_COUNT = 5;
    private static final int PLAYER_INV_START = WAGER_SLOT_COUNT;
    private static final int PLAYER_HOTBAR_START = PLAYER_INV_START + 27;
    private static final int TOTAL_SLOTS = PLAYER_HOTBAR_START + 9;

    public static ScreenHandlerType<MahjongWageringScreenHandler> TYPE;

    public static void register() {
        Registrar.screenHandlerType(
            "mahjong_wagering",
            () -> BallSportsServices.PLATFORM.createExtendedScreenHandlerType(
                (syncId, inv, buf) -> new MahjongWageringScreenHandler(syncId, inv, buf.readBlockPos())
            ),
            v -> TYPE = v
        );
    }

    private final BlockPos tablePos;
    private final SimpleInventory wagerInput = new SimpleInventory(WAGER_SLOT_COUNT);

    public MahjongWageringScreenHandler(int syncId, PlayerInventory playerInv, BlockPos tablePos) {
        super(TYPE, syncId);
        this.tablePos = tablePos != null ? tablePos : BlockPos.ORIGIN;

        int wagerStartX = 73;
        int wagerY = 71;
        for (int i = 0; i < WAGER_SLOT_COUNT; i++) {
            this.addSlot(new Slot(this.wagerInput, i, wagerStartX + i * 18, wagerY) {
                @Override
                public boolean canInsert(ItemStack stack) {
                    return MahjongLoanManager.isStackSafeForWager(stack, false);
                }
            });
        }

        int invX = 37;
        int invY = 185;
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                this.addSlot(new Slot(playerInv, col + row * 9 + 9, invX + col * 18, invY + row * 18));
            }
        }
        int hotbarY = 243;
        for (int col = 0; col < 9; col++) {
            this.addSlot(new Slot(playerInv, col, invX + col * 18, hotbarY));
        }
    }

    public BlockPos getTablePos() {
        return tablePos;
    }

    public List<ItemStack> peekNonEmptyStacks() {
        List<ItemStack> out = new ArrayList<ItemStack>();
        for (int i = 0; i < WAGER_SLOT_COUNT; i++) {
            ItemStack st = this.wagerInput.getStack(i);
            if (!st.isEmpty()) {
                out.add(st.copy());
            }
        }
        return out;
    }

    public List<ItemStack> extractAllNonEmptyStacks() {
        List<ItemStack> out = new ArrayList<ItemStack>();
        for (int i = 0; i < WAGER_SLOT_COUNT; i++) {
            ItemStack st = this.wagerInput.getStack(i);
            if (!st.isEmpty()) {
                out.add(st.copy());
                this.wagerInput.setStack(i, ItemStack.EMPTY);
            }
        }
        this.wagerInput.markDirty();
        this.sendContentUpdates();
        return out;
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

        if (slotIndex < PLAYER_INV_START) {
            if (!this.insertItem(slotStack, PLAYER_INV_START, TOTAL_SLOTS, true)) {
                return ItemStack.EMPTY;
            }
        } else {
            if (!this.insertItem(slotStack, 0, WAGER_SLOT_COUNT, false)) {
                if (slotIndex < PLAYER_HOTBAR_START) {
                    if (!this.insertItem(slotStack, PLAYER_HOTBAR_START, TOTAL_SLOTS, false)) {
                        return ItemStack.EMPTY;
                    }
                } else if (!this.insertItem(slotStack, PLAYER_INV_START, PLAYER_HOTBAR_START, false)) {
                    return ItemStack.EMPTY;
                }
            }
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
        if (player == null || player.getWorld() == null) {
            return false;
        }
        if (!player.getWorld().isChunkLoaded(this.tablePos) || !player.getWorld().getBlockState(this.tablePos).isOf(ModBlocks.MAHJONG_TABLE)) {
            return false;
        }
        BlockEntity be = player.getWorld().getBlockEntity(this.tablePos);
        if (!(be instanceof MahjongTableBlockEntity)) {
            return false;
        }
        if (((MahjongTableBlockEntity) be).pause.paused()) return false;
        return player.squaredDistanceTo(
            this.tablePos.getX() + 0.5D,
            this.tablePos.getY() + 0.5D,
            this.tablePos.getZ() + 0.5D
        ) <= 144.0D;
    }

    @Override
    public void onClosed(PlayerEntity player) {
        super.onClosed(player);
        if (player != null && !player.getWorld().isClient) {
            List<ItemStack> returned = new ArrayList<ItemStack>();
            for (int i = 0; i < WAGER_SLOT_COUNT; i++) {
                ItemStack st = this.wagerInput.getStack(i);
                if (!st.isEmpty()) {
                    returned.add(st.copy());
                    this.wagerInput.setStack(i, ItemStack.EMPTY);
                }
            }
            if (!returned.isEmpty()) {
                this.wagerInput.markDirty();
                if (player instanceof ServerPlayerEntity) {
                    MahjongTableBlockEntity.giveOrDropItems(
                        player.getWorld(), (ServerPlayerEntity) player, returned, this.tablePos);
                } else {
                    for (int i = 0; i < returned.size(); i++) {
                        player.dropItem(returned.get(i), false);
                    }
                }
            }
        }
    }
}
