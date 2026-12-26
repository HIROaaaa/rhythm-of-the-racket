package io.github.hiroaaaa.ballsports.mahjong.world;

import io.github.hiroaaaa.ballsports.mahjong.core.wagering.WageringItemEntry;
import net.minecraft.block.Block;
import net.minecraft.block.BlockWithEntity;
import net.minecraft.block.ShulkerBoxBlock;
import net.minecraft.item.BlockItem;
import net.minecraft.item.BundleItem;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 麻将下注贷款服务端协调器：
 * - 校验禁贷高危物品（容器/潜影盒/收纳袋/不可堆叠装备/含附魔或自定义组件 NBT 物品）；
 * - 每 5 ticks 以 O(1) 守卫检查在线欠款玩家的主背包与副手，自动扣还并发送双语提示；
 * - 分批投递超大规模赢牌溢出物品，防止瞬间生成海量掉落物实体卡顿服务器。
 */
public final class MahjongLoanManager {

    public static final String[] PRESET_LOAN_ITEM_IDS = new String[]{
        "minecraft:iron_ingot",
        "minecraft:gold_ingot",
        "minecraft:emerald",
        "minecraft:diamond"
    };

    private static final int RECLAIM_INTERVAL_TICKS = 5;
    private static final int PENDING_DELIVERY_INTERVAL_TICKS = 10;
    private static final int MAX_PENDING_STACKS_PER_BATCH = 16;

    private MahjongLoanManager() {
    }

    public static boolean isStackEligibleForLoanTemplate(ItemStack stack) {
        if (stack == null || stack.isEmpty() || stack.getMaxCount() <= 1) {
            return false;
        }
        Item item = stack.getItem();
        if (item == Items.AIR || item instanceof BundleItem) {
            return false;
        }
        if (item instanceof BlockItem) {
            Block block = ((BlockItem) item).getBlock();
            if (block instanceof ShulkerBoxBlock || block instanceof BlockWithEntity) {
                return false;
            }
        }
        if (stack.hasEnchantments()) {
            return false;
        }
        return stack.getComponentChanges().isEmpty();
    }

    public static boolean isPresetLoanItemId(String itemId) {
        if (itemId == null || itemId.isEmpty()) {
            return false;
        }
        for (int i = 0; i < PRESET_LOAN_ITEM_IDS.length; i++) {
            if (PRESET_LOAN_ITEM_IDS[i].equals(itemId)) {
                return true;
            }
        }
        return false;
    }

    public static boolean isStackSafeForWager(ItemStack stack, boolean soloDouble) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        Item item = stack.getItem();
        if (item == Items.AIR || item instanceof BundleItem) {
            return false;
        }
        if (item instanceof BlockItem) {
            Block block = ((BlockItem) item).getBlock();
            if (block instanceof ShulkerBoxBlock || block instanceof BlockWithEntity) {
                return false;
            }
        }
        if (soloDouble) {
            return isStackEligibleForLoanTemplate(stack);
        }
        return true;
    }

    public static boolean isItemIdEligibleForLoan(String itemId) {
        if (!isPresetLoanItemId(itemId)) {
            return false;
        }
        Identifier id = Identifier.tryParse(itemId);
        if (id == null || !Registries.ITEM.containsId(id)) {
            return false;
        }
        Item item = Registries.ITEM.get(id);
        if (item == Items.AIR) {
            return false;
        }
        return isStackEligibleForLoanTemplate(new ItemStack(item));
    }

    public static String resolveItemDisplayName(String itemId) {
        Identifier id = Identifier.tryParse(itemId);
        if (id != null && Registries.ITEM.containsId(id)) {
            return Registries.ITEM.get(id).getName().getString();
        }
        return itemId == null ? "" : itemId;
    }

    public static void tickServer(MinecraftServer server) {
        if (server == null) {
            return;
        }
        int tick = server.getTicks();
        boolean checkReclaim = (tick % RECLAIM_INTERVAL_TICKS) == 0;
        boolean checkDeliver = (tick % PENDING_DELIVERY_INTERVAL_TICKS) == 0;
        if (!checkReclaim && !checkDeliver) {
            return;
        }

        MahjongLoanState state = MahjongLoanState.get(server);
        if (checkReclaim && state.hasAnyDebts()) {
            for (ServerPlayerEntity player : server.getPlayerManager().getPlayerList()) {
                reclaimFromPlayerInventory(state, player);
            }
        }
        if (checkDeliver && state.hasAnyPendingDeliveries()) {
            for (ServerPlayerEntity player : server.getPlayerManager().getPlayerList()) {
                deliverPendingBatch(state, player);
            }
        }
    }

    private static void reclaimFromPlayerInventory(MahjongLoanState state, ServerPlayerEntity player) {
        if (player == null || player.isRemoved()) {
            return;
        }
        UUID uuid = player.getUuid();
        if (!state.hasAnyDebt(uuid)) {
            return;
        }

        Map<String, Integer> reclaimedTotals = new LinkedHashMap<String, Integer>();
        for (int i = 0; i < player.getInventory().main.size(); i++) {
            reclaimSlot(state, uuid, player.getInventory().main.get(i), reclaimedTotals);
        }
        for (int i = 0; i < player.getInventory().offHand.size(); i++) {
            reclaimSlot(state, uuid, player.getInventory().offHand.get(i), reclaimedTotals);
        }
        if (reclaimedTotals.isEmpty()) {
            return;
        }

        player.getInventory().markDirty();
        if (player.playerScreenHandler != null) {
            player.playerScreenHandler.sendContentUpdates();
        }
        if (player.currentScreenHandler != null && player.currentScreenHandler != player.playerScreenHandler) {
            player.currentScreenHandler.sendContentUpdates();
        }

        for (Map.Entry<String, Integer> e : reclaimedTotals.entrySet()) {
            String itemId = e.getKey();
            int taken = e.getValue().intValue();
            int remaining = state.getDebt(uuid, itemId);
            String itemName = resolveItemDisplayName(itemId);
            if (remaining <= 0) {
                player.sendMessage(Text.translatable(
                    "message.ballsports.mahjong.loan_reclaimed_paid", itemName, taken
                ).formatted(Formatting.GREEN), false);
            } else {
                player.sendMessage(Text.translatable(
                    "message.ballsports.mahjong.loan_reclaimed_partial", itemName, taken, remaining
                ).formatted(Formatting.YELLOW), false);
            }
        }
    }

    private static void reclaimSlot(MahjongLoanState state,
                                    UUID playerId,
                                    ItemStack stack,
                                    Map<String, Integer> reclaimedTotals) {
        if (!isStackEligibleForLoanTemplate(stack)) {
            return;
        }
        String itemId = Registries.ITEM.getId(stack.getItem()).toString();
        if (state.getDebt(playerId, itemId) <= 0) {
            return;
        }
        int taken = state.reclaimDebt(playerId, itemId, stack.getCount());
        if (taken > 0) {
            stack.decrement(taken);
            Integer prev = reclaimedTotals.get(itemId);
            reclaimedTotals.put(itemId, Integer.valueOf((prev == null ? 0 : prev.intValue()) + taken));
        }
    }

    private static void deliverPendingBatch(MahjongLoanState state, ServerPlayerEntity player) {
        if (player == null || player.isRemoved()) {
            return;
        }
        UUID uuid = player.getUuid();
        List<WageringItemEntry> pending = state.getPendingDeliveries(uuid);
        if (pending.isEmpty()) {
            return;
        }

        int stacksLeft = MAX_PENDING_STACKS_PER_BATCH;
        boolean deliveredAny = false;
        for (int i = 0; i < pending.size() && stacksLeft > 0; i++) {
            WageringItemEntry entry = pending.get(i);
            Identifier id = Identifier.tryParse(entry.getItemId());
            if (id == null || !Registries.ITEM.containsId(id)) {
                state.consumePendingDelivery(uuid, entry.getItemId(), entry.getCount());
                continue;
            }
            Item item = Registries.ITEM.get(id);
            if (item == Items.AIR) {
                state.consumePendingDelivery(uuid, entry.getItemId(), entry.getCount());
                continue;
            }
            int maxStack = Math.max(1, item.getMaxCount());
            int remainingForItem = entry.getCount();
            int consumed = 0;
            while (remainingForItem > 0 && stacksLeft > 0) {
                int take = Math.min(remainingForItem, maxStack);
                ItemStack chunk = new ItemStack(item, take);
                player.getInventory().insertStack(chunk);
                if (!chunk.isEmpty()) {
                    player.dropItem(chunk, false);
                }
                consumed += take;
                remainingForItem -= take;
                stacksLeft--;
                deliveredAny = true;
            }
            if (consumed > 0) {
                state.consumePendingDelivery(uuid, entry.getItemId(), consumed);
            }
        }
        if (deliveredAny) {
            player.getInventory().markDirty();
            if (player.playerScreenHandler != null) {
                player.playerScreenHandler.sendContentUpdates();
            }
        }
    }
}
