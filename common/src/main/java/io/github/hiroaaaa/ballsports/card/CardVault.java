package io.github.hiroaaaa.ballsports.card;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtList;
import net.minecraft.nbt.NbtElement;

/** Single denomination. The table retains the exact component-bearing benchmark. */
public final class CardVault {
    private final Map<UUID, Integer> deposits = new LinkedHashMap<>();
    private boolean playing;

    public boolean locked() { return playing || !deposits.isEmpty(); }
    public boolean playing() { return playing; }
    public int size() { return deposits.size(); }
    public boolean contains(UUID id) { return deposits.containsKey(id); }
    public UUID owner(int seat) {
        return seat >= 0 && seat < size() ? deposits.keySet().toArray(new UUID[0])[seat] : null;
    }

    Map<UUID, Integer> snapshot() {
        return java.util.Collections.unmodifiableMap(new LinkedHashMap<>(deposits));
    }

    boolean deposit(UUID id, int count, int seats) {
        if (playing || id == null || count < 1 || count > 64 || size() >= Math.min(8, seats)
                || contains(id) || (!deposits.isEmpty() && !deposits.containsValue(count))) return false;
        deposits.put(id, count);
        return true;
    }

    int amount(UUID id) { return deposits.getOrDefault(id,0); }

    boolean increase(UUID id,int total) {
        if (!contains(id) || total<amount(id) || total>16384) return false;
        deposits.put(id,total);
        return true;
    }

    boolean start(int required) {
        if (playing || size() != required) return false;
        playing = true;
        return true;
    }

    /** Only matched human losses fund real winnings. Carry rounding across seats. */
    Map<UUID,Integer> awards(UUID[] owners,int[] net,int multiplier) {
        Map<UUID,Integer> result=new LinkedHashMap<>();
        int wins=0,losses=0;
        for (int i=0;i<net.length;i++) if (owners[i]!=null) {
            wins+=Math.max(0,net[i]);
            losses+=Math.max(0,-net[i]);
        }
        int matched=Math.min(wins,losses),won=0,lost=0;
        for (int i=0;i<net.length;i++) if (owners[i]!=null) {
            int delta=0;
            if (net[i]>0) {
                delta=(won+net[i])*matched/wins-won*matched/wins;
                won+=net[i];
            } else if (net[i]<0) {
                delta=lost*matched/losses-(lost-net[i])*matched/losses;
                lost-=net[i];
            }
            result.put(owners[i],amount(owners[i])+delta*multiplier);
        }
        return result;
    }

    /** Validate the entire payout before consuming any claim. */
    Map<UUID, Integer> settle(Map<UUID, Integer> awards) {
        if (!playing) throw new IllegalStateException("No round");
        Map<UUID, Integer> result = new LinkedHashMap<>(awards);
        long balance = 0;
        for (int n : deposits.values()) balance += n;
        for (Map.Entry<UUID, Integer> e : result.entrySet()) {
            if (!contains(e.getKey()) || e.getValue() < 0) throw new IllegalArgumentException("Invalid award");
            balance -= e.getValue();
        }
        if (balance != 0) throw new IllegalArgumentException("Unbalanced pot");
        refund();
        return result;
    }

    Map<UUID, Integer> refund() {
        Map<UUID, Integer> claims = new LinkedHashMap<>(deposits);
        deposits.clear();
        playing = false;
        return claims;
    }

    void write(NbtCompound tag) {
        NbtList list = new NbtList();
        deposits.forEach((id, count) -> {
            NbtCompound entry = new NbtCompound();
            entry.putUuid("owner", id);
            entry.putInt("amount", count);
            list.add(entry);
        });
        tag.put("vault", list);
    }

    void read(NbtCompound tag) {
        refund();
        NbtList list = tag.getList("vault", NbtElement.COMPOUND_TYPE);
        for (int i = 0; i < list.size(); i++) {
            NbtCompound entry = list.getCompound(i);
            int amount=entry.getInt("amount");
            if (entry.containsUuid("owner") && amount>0 && amount<=16384 && size()<8)
                deposits.put(entry.getUuid("owner"),amount);
        }
    }
}
