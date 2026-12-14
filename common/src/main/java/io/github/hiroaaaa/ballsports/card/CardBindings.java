package io.github.hiroaaaa.ballsports.card;

import java.util.*;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtList;
import net.minecraft.nbt.NbtElement;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.PersistentState;

/** Dimension-owned seat records outlive the table chunk, maid brain and individual rounds. */
public final class CardBindings extends PersistentState {
    private static final Type<CardBindings> TYPE=new Type<>(CardBindings::new,CardBindings::read,null);
    private final Map<BlockPos,UUID[]> tables=new HashMap<>();
    private final Map<UUID,BlockPos> index=new HashMap<>();
    private final Map<UUID,UUID> keepers=new HashMap<>();

    private final Map<UUID,long[]> limits=new HashMap<>();

    // Stored on the overworld clock so changing tables, dimensions or time of day cannot reset it.
    int reward(UUID id,long now,int wanted,boolean eligible) {
        long[] window=limits.computeIfAbsent(id,k->new long[]{now,0,0});
        if (now-window[0]>=24000) {
            window[0]=now;
            window[1]=0;
        }
        if (!eligible || now<window[2] || wanted<=0) return 0;
        int paid=Math.min(wanted,64-(int)window[1]);
        window[1]+=paid;
        window[2]=now+1200;
        markDirty();
        return paid;
    }

    void interrupt(UUID id,long now) {
        long[] window=limits.computeIfAbsent(id,k->new long[]{now,0,0});
        window[2]=Math.max(window[2],now+1200);
        markDirty();
    }

    static CardBindings get(ServerWorld world) {
        return world.getPersistentStateManager().getOrCreate(TYPE,"ballsports_card_seats");
    }

    public static CardTableBlockEntity find(ServerWorld world,UUID id) {
        BlockPos pos=get(world).index.get(id);
        if (pos==null || !world.isChunkLoaded(pos)) return null;
        Object table=world.getBlockEntity(pos);
        return table instanceof CardTableBlockEntity?(CardTableBlockEntity)table:null;
    }

    public static void died(ServerWorld world,UUID id) {
        CardBindings state=get(world);
        BlockPos pos=state.index.get(id);
        if (pos!=null) state.remove(pos,id);
    }

    void compact(BlockPos pos,UUID[] owners,UUID[] maids) {
        int next=0;
        UUID[] seated=tables.get(pos);
        for (int i=0;i<owners.length;i++) if (owners[i]!=null || maids[i]!=null) {
            owners[next]=owners[i];
            if (seated!=null) seated[next]=maids[i];
            next++;
        }
        Arrays.fill(owners,next,owners.length,null);
        if (seated!=null) Arrays.fill(seated,next,seated.length,null);
        markDirty();
    }

    boolean mayRelease(UUID id,UUID player) { return player.equals(keepers.get(id)); }

    boolean bind(BlockPos pos,int seat,UUID id,UUID keeper) {
        UUID[] seats=tables.computeIfAbsent(pos,p->new UUID[8]);
        if (seats[seat]!=null && !id.equals(seats[seat])) return false;
        BlockPos old=index.get(id);
        if (old!=null && !old.equals(pos)) remove(old,id);
        for (int i=0;i<8;i++) if (id.equals(seats[i])) seats[i]=null;
        seats[seat]=id;
        index.put(id,pos);
        keepers.put(id,keeper);
        markDirty();
        return true;
    }

    void remove(BlockPos pos,UUID id) {
        UUID[] seats=tables.get(pos);
        if (seats!=null) {
            for (int i=0;i<8;i++) if (id.equals(seats[i])) seats[i]=null;
            if (Arrays.stream(seats).allMatch(Objects::isNull)) tables.remove(pos);
        }
        if (index.remove(id,pos)) keepers.remove(id);
        markDirty();
    }

    void swapSeats(BlockPos pos,int a,int b) {
        if (a==b || a<0 || a>=8 || b<0 || b>=8) return;
        UUID[] seats=tables.get(pos);
        if (seats==null) return;
        UUID tmp=seats[a];
        seats[a]=seats[b];
        seats[b]=tmp;
        markDirty();
    }

    boolean refresh(BlockPos pos,UUID[] mirror,int count) {
        UUID[] seats=tables.get(pos);
        boolean changed=false;
        for (int i=0;i<8;i++) {
            UUID id=seats==null?null:seats[i];
            if (id!=null && i>=count) {
                remove(pos,id);
                id=null;
            }
            changed|=!Objects.equals(mirror[i],id);
            mirror[i]=id;
        }
        return changed;
    }

    static CardBindings read(NbtCompound tag,RegistryWrapper.WrapperLookup lookup) {
        CardBindings state=new CardBindings();
        NbtList list=tag.getList("seats",NbtElement.COMPOUND_TYPE);
        for (int i=0;i<list.size();i++) {
            NbtCompound e=list.getCompound(i);
            int seat=e.getInt("seat");
            if (seat>=0 && seat<8 && e.containsUuid("maid") && e.containsUuid("keeper"))
                state.bind(BlockPos.fromLong(e.getLong("table")),seat,e.getUuid("maid"),e.getUuid("keeper"));
        }
        NbtList limits=tag.getList("limits",NbtElement.COMPOUND_TYPE);
        for (int i=0;i<limits.size();i++) {
            NbtCompound entry=limits.getCompound(i);
            long[] data=entry.getLongArray("window");
            if (entry.containsUuid("player") && data.length==3 && data[1]>=0 && data[1]<=64)
                state.limits.put(entry.getUuid("player"),data);
        }
        return state;
    }

    @Override public NbtCompound writeNbt(NbtCompound tag,RegistryWrapper.WrapperLookup lookup) {
        NbtList list=new NbtList();
        tables.forEach((pos,seats)->{
            for (int i=0;i<8;i++) if (seats[i]!=null) {
                NbtCompound entry=new NbtCompound();
                entry.putLong("table",pos.asLong());
                entry.putInt("seat",i);
                entry.putUuid("maid",seats[i]);
                entry.putUuid("keeper",keepers.get(seats[i]));
                list.add(entry);
            }
        });
        tag.put("seats",list);
        NbtList windows=new NbtList();
        limits.forEach((id,data)->{
            NbtCompound entry=new NbtCompound();
            entry.putUuid("player",id);
            entry.putLongArray("window",data);
            windows.add(entry);
        });
        tag.put("limits",windows);
        return tag;
    }
}
