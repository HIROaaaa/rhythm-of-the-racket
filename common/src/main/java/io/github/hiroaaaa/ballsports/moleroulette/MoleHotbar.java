package io.github.hiroaaaa.ballsports.moleroulette;

import io.github.hiroaaaa.ballsports.moleroulette.core.HotbarOverlay;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleItemType;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleRouletteEngine;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.NbtComponent;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;
import net.minecraft.server.network.ServerPlayerEntity;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

public final class MoleHotbar {
    private static final String MARK = "ballsports:roulette";
    private static final Map<ServerPlayerEntity, HotbarOverlay<ItemStack>> ACTIVE = new WeakHashMap<>();

    private MoleHotbar() {}

    public static boolean marked(ItemStack stack) {
        NbtComponent data = stack.get(DataComponentTypes.CUSTOM_DATA);
        return data != null && data.copyNbt().contains(MARK);
    }

    static void sync(ServerPlayerEntity player, List<MoleItemType> items) {
        if (player == null || !player.isAlive()) return;
        int count = Math.min(items.size(), MoleRouletteEngine.HOTBAR_SIZE);
        List<ItemStack> props = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            MoleItemType item = items.get(i);
            ItemStack stack = MoleRoulette.PROPS[item.getId()].getDefaultStack();
            NbtComponent.set(DataComponentTypes.CUSTOM_DATA, stack, tag -> tag.putUuid(MARK, player.getUuid()));
            props.add(stack);
        }
        ACTIVE.computeIfAbsent(player, p -> new HotbarOverlay<>(ItemStack.EMPTY, ItemStack::copy)).sync(player.getInventory().main, props);
        refresh(player);
    }

    public static boolean reserved(ServerPlayerEntity player, int slot) {
        HotbarOverlay<ItemStack> overlay = ACTIVE.get(player);
        return overlay != null && overlay.reserved(slot);
    }

    private static void refresh(ServerPlayerEntity player) {
        player.getInventory().markDirty();
        player.playerScreenHandler.syncState();
        if (player.currentScreenHandler != player.playerScreenHandler) player.currentScreenHandler.syncState();
    }

    static int heldIndex(ServerPlayerEntity player, int slot, List<MoleItemType> items) {
        HotbarOverlay<ItemStack> overlay = ACTIVE.get(player);
        if (overlay == null || slot != player.getInventory().selectedSlot) return -1;
        int index = overlay.index(slot);
        ItemStack held = player.getMainHandStack();
        NbtComponent data = held.get(DataComponentTypes.CUSTOM_DATA);
        if (index < 0 || index >= items.size() || !held.isOf(MoleRoulette.PROPS[items.get(index).getId()])
                || data == null || !data.copyNbt().containsUuid(MARK)
                || !player.getUuid().equals(data.copyNbt().getUuid(MARK))) return -1;
        return index;
    }

    static void consume(ServerPlayerEntity player, int slot) {
        HotbarOverlay<ItemStack> overlay = ACTIVE.get(player);
        if (overlay == null) return;
        overlay.consume(player.getInventory().main, slot);
        refresh(player);
    }

    public static boolean active(ServerPlayerEntity player) {
        return ACTIVE.containsKey(player);
    }

    public static void restore(ServerPlayerEntity player) {
        HotbarOverlay<ItemStack> overlay = ACTIVE.remove(player);
        if (overlay == null) return;
        overlay.restore(player.getInventory().main);
        refresh(player);
    }

    // Persist the original inventory directly, even if shutdown saves before disconnect.
    public static void save(ServerPlayerEntity player, NbtCompound tag) {
        HotbarOverlay<ItemStack> overlay = ACTIVE.get(player);
        if (overlay == null) return;
        NbtList inventory = tag.getList("Inventory", NbtElement.COMPOUND_TYPE);
        overlay.writeOriginals((slot, stack) -> {
            inventory.removeIf(entry -> ((NbtCompound)entry).getByte("Slot") == slot);
            if (!stack.isEmpty()) {
                NbtCompound entry = (NbtCompound)stack.encode(player.getRegistryManager());
                entry.putByte("Slot", slot.byteValue());
                inventory.add(entry);
            }
        });
        tag.put("Inventory", inventory);
    }
}
