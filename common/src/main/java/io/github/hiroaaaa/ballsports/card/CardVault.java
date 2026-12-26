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

    static boolean safe(String id, boolean modified) {
        if (modified || !id.startsWith("minecraft:")) return false;
        switch (id.substring(10)) {
            case "emerald": case "diamond": case "gold_ingot": case "iron_ingot":
            case "copper_ingot": case "gold_nugget": case "iron_nugget":
            case "coal": case "quartz": case "lapis_lazuli": case "redstone":
            case "amethyst_shard": case "bread": case "apple": case "wheat":
                return true;
            default: return false;
        }
    }

    public static int exposure(int chips,int multiplier) {
        return Math.min(32,Math.min(8,chips)*multiplier);
    }

    /** Match capped losses first. Only a net loss by the maids may fund additional wins. */
    Map<UUID,Integer> finish(UUID[] owners,int[] net,int multiplier,int absent,CardBindings budget,long now) {
        if (!playing || multiplier<1 || multiplier>8) throw new IllegalStateException();
        int[] capped=new int[net.length];
        int humanNet=0,wins=0,losses=0;
        for (int i=0;i<net.length;i++) if (owners[i]!=null) {
            humanNet+=net[i]*multiplier;
            capped[i]=Integer.signum(net[i])*exposure(Math.abs(net[i]),multiplier);
            if ((absent & 1<<i)!=0 && capped[i]>0) capped[i]=0;
            wins+=Math.max(0,capped[i]);
            losses+=Math.max(0,-capped[i]);
            if (amount(owners[i])+capped[i]<0) throw new IllegalStateException("Unfunded card loss");
        }
        Map<UUID,Integer> claims=awards(owners,capped,1);
        if (!claims.keySet().equals(deposits.keySet())) throw new IllegalStateException();
        int unmatched=Math.abs(wins-losses);
        int pool=budget==null?0:Math.min(unmatched,Math.max(0,Integer.signum(wins-losses)*humanNet));
        int cursor=0;
        for (int i=0;i<net.length;i++) {
            UUID id=owners[i];
            if (id==null) continue;
            int principal=amount(id),matched=claims.get(id)-principal;
            int remainder=capped[i]-matched;
            int share=0;
            if (pool>0 && remainder!=0) {
                share=(cursor+Math.abs(remainder))*pool/unmatched-cursor*pool/unmatched;
                cursor+=Math.abs(remainder);
            }
            boolean eligible=(absent & 1<<i)==0;
            int delta=matched;
            if (remainder<0) delta-=share;
            if (remainder>0 && share>0) delta+=budget.reward(id,now,share,eligible);
            claims.put(id,principal+(!eligible && delta>0?0:delta));
        }
        refund();
        return claims;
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

    Map<UUID,Integer> interrupt(CardBindings budget,long now,UUID[] owners) {
        if (playing) for (UUID id:deposits.keySet()) budget.interrupt(id,now);
        java.util.Arrays.fill(owners,null);
        return refund();
    }

    Map<UUID, Integer> refund() {
        Map<UUID, Integer> claims = new LinkedHashMap<>(deposits);
        deposits.clear();
        playing = false;
        return claims;
    }

    int refundOne(UUID id) {
        if (playing || id == null) {
            return 0;
        }
        Integer removed = deposits.remove(id);
        return removed == null ? 0 : removed;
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
