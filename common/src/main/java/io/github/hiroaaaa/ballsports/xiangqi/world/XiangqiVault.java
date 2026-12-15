package io.github.hiroaaaa.ballsports.xiangqi.world;

import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiSide;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;

/**
 * Anti-duplication single-denomination item escrow for Xiangqi tables (mirrors CardVault).
 *
 * <p>Only vanilla un-modified stackable items are accepted. In PvP matches, matched human wagers
 * pay out the full pot to the winner (or refund 100% on draw). In human-vs-maid matches, human
 * wagers are safely returned without minting free items. Leaving, kicking, breaking the table, or
 * server reload recovery refunds every locked stake losslessly.</p>
 */
public final class XiangqiVault {

    public static final int BASE_STAKE = 1;
    public static final int MAX_MULTIPLIER = 8;

    private final Map<UUID, Integer> deposits = new LinkedHashMap<UUID, Integer>();
    private boolean playing;

    public boolean locked() {
        return playing || !deposits.isEmpty();
    }

    public boolean isPlaying() {
        return playing;
    }

    public int size() {
        return deposits.size();
    }

    public boolean contains(UUID id) {
        return deposits.containsKey(id);
    }

    public int amount(UUID id) {
        Integer v = deposits.get(id);
        return v == null ? 0 : v.intValue();
    }

    public Map<UUID, Integer> snapshot() {
        return java.util.Collections.unmodifiableMap(new LinkedHashMap<UUID, Integer>(deposits));
    }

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

    public boolean start(int requiredHumans) {
        if (playing || deposits.size() != requiredHumans) {
            return false;
        }
        playing = true;
        return true;
    }

    /**
     * Settles finished match escrow:
     * - Draw: every deposited human receives their exact principal back.
     * - Win (2 human deposits): winner receives the full sum of deposits.
     * - Win (1 human deposit vs maid): human receives exact principal back (never mints items).
     */
    public Map<UUID, Integer> finish(UUID[] owners, XiangqiSide winner) {
        if (!playing) {
            throw new IllegalStateException("XiangqiVault not playing");
        }
        Map<UUID, Integer> claims = new LinkedHashMap<UUID, Integer>();
        if (winner == null) {
            return refund();
        }
        UUID winnerId = owners != null && winner.id < owners.length ? owners[winner.id] : null;
        if (winnerId != null && contains(winnerId) && deposits.size() == 2) {
            int pot = 0;
            for (Integer amt : deposits.values()) {
                pot += amt.intValue();
            }
            for (UUID id : deposits.keySet()) {
                claims.put(id, id.equals(winnerId) ? Integer.valueOf(pot) : Integer.valueOf(0));
            }
            deposits.clear();
            playing = false;
            return claims;
        }
        if (deposits.size() == 2 && winnerId == null) {
            // Invalid winner UUID fallback: refund safely
            return refund();
        }
        // Single human vs maid or winner not in deposits: lossless return of principal
        return refund();
    }

    public int refundOne(UUID id) {
        if (playing || id == null) {
            return 0;
        }
        Integer removed = deposits.remove(id);
        return removed == null ? 0 : removed.intValue();
    }

    public Map<UUID, Integer> refund() {
        Map<UUID, Integer> claims = new LinkedHashMap<UUID, Integer>(deposits);
        deposits.clear();
        playing = false;
        return claims;
    }

    public void write(NbtCompound tag) {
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
        deposits.clear();
        playing = false;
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
    }
}
