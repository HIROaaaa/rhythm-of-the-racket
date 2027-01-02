package io.github.hiroaaaa.ballsports.xiangqi.world;

import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiSide;
import io.github.hiroaaaa.ballsports.core.util.TableEscrow;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;

/**
 * Anti-duplication single-denomination item escrow for Xiangqi tables (mirrors CardVault).
 *
 * A completed draw refunds principal. A human winner receives the funded pot.
 * An interrupted round cannot be converted into a draw or a lobby refund.
 */
public final class XiangqiVault extends TableEscrow {

    public static final int BASE_STAKE = 1;
    public static final int MAX_MULTIPLIER = 8;

    public boolean isPlaying() { return playing; }

    public static int stakeAmount(int multiplier) {
        return Math.max(1, Math.min(MAX_MULTIPLIER, multiplier));
    }

    public static boolean safe(String id, boolean modified) {
        if (modified || id == null || !id.startsWith("minecraft:")) {
            return false;
        }
        switch (id.substring(10)) {
            case "emerald":
            case "diamond":
            case "gold_ingot":
            case "iron_ingot":
            case "copper_ingot":
            case "gold_nugget":
            case "iron_nugget":
            case "coal":
            case "quartz":
            case "lapis_lazuli":
            case "redstone":
            case "amethyst_shard":
            case "bread":
            case "apple":
            case "wheat":
                return true;
            default:
                return false;
        }
    }

    public boolean deposit(UUID id, int count) {
        if (playing || id == null || count < 1 || count > 64 || deposits.size() >= 2
                || contains(id) || (!deposits.isEmpty() && !deposits.containsValue(Integer.valueOf(count)))) {
            return false;
        }
        deposits.put(id, Integer.valueOf(count));
        return true;
    }

    public Map<UUID, Integer> finish(UUID[] owners, XiangqiSide winner) {
        if (!playing) throw new IllegalStateException("XiangqiVault not playing");
        Map<UUID, Integer> claims = new LinkedHashMap<>();
        if (winner == null) {
            claims.putAll(deposits);
        } else {
            UUID id = owners != null && winner.id < owners.length ? owners[winner.id] : null;
            if (contains(id)) {
                int total = 0;
                for (Integer amount : deposits.values()) total += amount;
                for (UUID owner : deposits.keySet()) claims.put(owner, owner.equals(id) ? total : 0);
            }
        }
        clearLedger();
        return claims;
    }

    public void write(NbtCompound tag) {
        tag.putBoolean("xqPlaying", playing);
        NbtList list = new NbtList();
        for (Map.Entry<UUID, Integer> entry : deposits.entrySet()) {
            NbtCompound e = new NbtCompound();
            e.putUuid("owner", entry.getKey());
            e.putInt("amount", entry.getValue().intValue());
            list.add(e);
        }
        tag.put("xqVault", list);
    }

    public void read(NbtCompound tag) {
        clearLedger();
        if (tag == null || !tag.contains("xqVault")) {
            return;
        }
        NbtList list = tag.getList("xqVault", NbtElement.COMPOUND_TYPE);
        for (int i = 0; i < list.size() && deposits.size() < 2; i++) {
            NbtCompound entry = list.getCompound(i);
            int amt = entry.getInt("amount");
            if (entry.containsUuid("owner") && amt > 0 && amt <= 64) {
                deposits.put(entry.getUuid("owner"), Integer.valueOf(amt));
            }
        }
        // A loaded shell may be removed before its first recovery tick.
        playing = !deposits.isEmpty() && tag.getBoolean("xqPlaying");
    }
}
