package io.github.hiroaaaa.ballsports.card;

import io.github.hiroaaaa.ballsports.BallSportsMod;
import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;
import io.github.hiroaaaa.ballsports.core.registry.ModBlocks;
import net.minecraft.block.BlockState;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.network.listener.ClientPlayPacketListener;
import net.minecraft.network.packet.Packet;
import net.minecraft.network.packet.s2c.play.BlockEntityUpdateS2CPacket;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import java.util.Map;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

public class CardTableBlockEntity extends BlockEntity {
    public static final Identifier ACTION = BallSportsMod.id("card_action");
    public static final Identifier VIEW = BallSportsMod.id("card_view");
    public static Consumer<CardTableBlockEntity> openSettings, openGame;
    private CardRound round;
    private CardRound.View publicView, personal;
    private int personalVersion=-1, ready, absent, dealer;
    private long deadline, idle;
    private final List<Integer> shoe=new ArrayList<>();
    private static final java.security.SecureRandom RANDOM=new java.security.SecureRandom();

    public CardRound.View display() { return publicView; }
    public CardRound.View hand() { return personalVersion==revision ? personal : publicView; }
    public void receive(int version,int[] data) {
        if (version<revision) return;
        personalVersion=version;
        personal=CardSnapshot.decode(data);
    }
    public long deadline() { return deadline; }
    public boolean ready(int i) { return (ready & 1<<i)!=0; }
    public int seat(UUID id) {
        for (int i=0;i<rules.seats();i++) if (id.equals(owners[i])) return i;
        return -1;
    }
    public final CardRules rules = new CardRules();
    private final CardVault vault = new CardVault();
    private ItemStack stake = new ItemStack(Items.EMERALD);
    private long morphStartTick = -1;
    private CardLayout fromPreset = rules.layout();
    private int fromSeatCount = rules.seats();
    private boolean recover, locked, playing;
    private int revision;
    private final UUID[] maids = new UUID[8];
    private final UUID[] owners = new UUID[8];

    public CardTableBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlocks.CARD_TABLE_BLOCK_ENTITY, pos, state);
    }

    public static void register() {
        BallSportsServices.PLATFORM.registerC2S(ACTION, (server, player, buf) -> {
            BlockPos pos = buf.readBlockPos();
            int version = buf.readInt();
            int action = buf.readUnsignedByte();
            int value=action>=32 ? buf.readInt() : 0;
            int[] indices=action>=32 ? buf.readIntArray(40) : new int[0];
            server.execute(() -> {
                World w = player.getWorld();
                if (!player.isAlive() || player.isSpectator() || !w.isChunkLoaded(pos)
                        || player.squaredDistanceTo(pos.getX()+.5, pos.getY()+.5, pos.getZ()+.5) > 36) return;
                BlockEntity be = w.getBlockEntity(pos);
                if (be instanceof CardTableBlockEntity) {
                    CardTableBlockEntity table=(CardTableBlockEntity)be;
                    table.protect(() -> table.act(player,version,action,value,indices));
                }
            });
        });
    }

    public int revision() { return revision; }
    public boolean locked() { return locked; }
    public boolean playing() { return playing; }
    public UUID occupant(int index) { return maids[index] != null ? maids[index] : owners[index]; }
    public boolean maidSeat(int index) { return maids[index] != null; }

    /** Server-side integration hook. Wagered seats require an actual deposit. */
    public boolean reserveMaid(int index, UUID maid) {
        if (!(world instanceof ServerWorld) || locked || rules.wagering()
                || index < 0 || index >= rules.seats()) return false;
        if (maid != null) {
            if (occupant(index) != null) return false;
            for (UUID current : maids) if (maid.equals(current)) return false;
        }
        maids[index] = maid;
        sync();
        return true;
    }
    public Text stakeName() { return stake.getName(); }
    public CardLayout fromPreset() { return fromPreset; }
    public int fromSeatCount() { return fromSeatCount; }
    public double progress(float partial) {
        return world == null ? 1 : CardLayout.progress(morphStartTick, world.getTime(), partial);
    }

    void join(ServerPlayerEntity player) {
        if (recover || player.isSpectator() || !player.isAlive() || progress(0)<1) return;
        int s=seat(player.getUuid());
        if (s>=0) {
            if (playing && (absent & 1<<s)!=0) {
                absent &= ~(1<<s);
                sync();
            } else sendView(s);
            return;
        }
        if (playing) return;
        for (int i=0;i<rules.seats();i++) if (occupant(i)==null) {
            round=null;
            owners[i]=player.getUuid();
            idle=world.getTime()+2400;
            sync();
            return;
        }
    }

    private ServerPlayerEntity online(int i) {
        if (owners[i]==null) return null;
        ServerPlayerEntity p=world.getServer().getPlayerManager().getPlayer(owners[i]);
        return p!=null && p.isAlive() && !p.isSpectator() && p.getWorld()==world
                && p.squaredDistanceTo(pos.getX()+.5,pos.getY()+.5,pos.getZ()+.5)<=36 ? p : null;
    }

    private int available(ServerPlayerEntity p) {
        if (p==null || p.isCreative()) return 0;
        int count=vault.amount(p.getUuid());
        for (int i=0;i<36;i++) {
            ItemStack stack=p.getInventory().getStack(i);
            if (ItemStack.areItemsAndComponentsEqual(stake,stack)) count+=stack.getCount();
        }
        return count;
    }

    private boolean secure(int i,int chips) {
        if (!rules.wagering()) return true;
        UUID id=owners[i];
        int total=chips*rules.multiplier(), left=total-vault.amount(id);
        if (left<=0) return true;
        ServerPlayerEntity player=online(i);
        if (available(player)<total) return false;
        if (vault.contains(id) ? !vault.increase(id,total) : !vault.deposit(id,total,rules.seats())) return false;
        for (int slot=0;slot<36 && left>0;slot++) {
            ItemStack stack=player.getInventory().getStack(slot);
            if (!ItemStack.areItemsAndComponentsEqual(stake,stack)) continue;
            int count=Math.min(left,stack.getCount());
            stack.decrement(count);
            left-=count;
        }
        player.getInventory().markDirty();
        markDirty();
        return true;
    }

    private void protect(Runnable transition) {
        try {
            transition.run();
        } catch (RuntimeException failure) {
            BallSportsMod.LOGGER.error("Interrupted card round at {}",pos,failure);
            cancel();
        }
    }

    private void act(ServerPlayerEntity player,int version,int action,int value,int[] indices) {
        if (revision!=version || recover || !playing && progress(0)<1) return;
        int s=seat(player.getUuid());
        if (action==23) { join(player); return; }
        if (action==27 && s>=0 && !playing && !ready(s)) {
            for (int j=1;j<rules.seats();j++) {
                int target=(s+j)%rules.seats();
                if (occupant(target)!=null) continue;
                owners[target]=owners[s];
                owners[s]=null;
                round=null;
                sync();
                break;
            }
            return;
        }
        if (action==24 && s>=0) {
            if (playing) { absent|=1<<s; sync(); }
            else {
                owners[s]=null;
                cancel();
            }
            return;
        }
        if (playing) {
            int code=action-32;
            if (round==null || s<0 || (absent & 1<<s)!=0 || code<0 || code>=CardRound.Action.values().length) return;
            CardRound.Action move=CardRound.Action.values()[code];
            if (round.act(s,move,value,indices)) {
                changed(move!=CardRound.Action.SHOUT && move!=CardRound.Action.CATCH);
            } else player.sendMessage(Text.translatable("card.ballsports.invalid"),true);
            return;
        }
        if (action==8 || action==25) {
            if (s<0) {
                join(player);
                s=seat(player.getUuid());
            }
            if (s<0) return;
            if (ready(s)) { cancel(); return; }
            if (!secure(s,1)) {
                player.sendMessage(Text.translatable("card.ballsports.deposit_failed"),true);
                return;
            }
            ready|=1<<s;
            idle=world.getTime()+2400;
            round=null;
            sync();
            return;
        }
        if (action==26 && s>=0 && ready(s)) { start(player); return; }
        if (locked) return;
        if (action >= 10 && action <= 18) {
            ItemStack item = player.getInventory().getStack(action - 10);
            if (item.isEmpty() || item.getMaxCount() < rules.multiplier()) return;
            stake = item.copyWithCount(1);
        } else if (action <= 7 || action>=20 && action<=22) {
            if (action <= 2 && progress(0) < 1) return;
            if (action<=2) {
                for (UUID id:owners) if (id!=null && !id.equals(player.getUuid())) return;
                Arrays.fill(owners,null);
            }
            CardLayout old = rules.layout();
            int count = rules.seats();
            rules.cycle(action);
            if (action <= 2 || action == 6) java.util.Arrays.fill(maids, null);
            while (rules.multiplier() > stake.getMaxCount()) rules.cycle(7);
            if (action <= 2) {
                fromPreset = old;
                fromSeatCount = count;
                morphStartTick = world.getTime();
                world.playSound(null, pos, SoundEvents.BLOCK_BARREL_OPEN, SoundCategory.BLOCKS, .6f, 1.25f);
                ((ServerWorld) world).spawnParticles(ParticleTypes.WAX_ON, pos.getX()+.5, pos.getY()+1.1,
                        pos.getZ()+.5, 9, .8, .04, .8, .02);
            }
        } else return;
        round=null;
        sync();
    }

    private void cancel() {
        ready=0;
        round=null;
        if (vault.locked()) abortRound();
        else sync();
    }

    private void start(ServerPlayerEntity player) {
        int count=0;
        for (int i=0;i<rules.seats();i++) if (occupant(i)!=null) {
            if (!ready(i) || online(i)==null) {
                player.sendMessage(Text.translatable("card.ballsports.waiting"),true);
                return;
            }
            count++;
        }
        boolean resize=count<rules.seats() && rules.game().min==2 && rules.game().accepts(count);
        if (!resize && count!=rules.seats() && (count!=1 || rules.wagering())) {
            player.sendMessage(Text.translatable("card.ballsports.waiting"),true);
            return;
        }
        int[] stacks=new int[resize?count:rules.seats()];
        int index=0;
        for (int i=0;i<rules.seats();i++) {
            if (resize && owners[i]==null) continue;
            int available=rules.wagering()?available(online(i))/rules.multiplier():64;
            stacks[index++]=Math.min(64,available);
            if (rules.wagering() && available<CardRound.liability(rules,i)) {
                player.sendMessage(Text.translatable("card.ballsports.deposit_failed"),true);
                return;
            }
        }
        if (resize) {
            fromPreset=rules.layout();
            fromSeatCount=rules.seats();
            int seat=0;
            for (UUID owner:owners) if (owner!=null) owners[seat++]=owner;
            Arrays.fill(owners,seat,owners.length,null);
            rules.resize(count);
            morphStartTick=world.getTime();
        }
        round=CardRound.create(rules,RANDOM,dealer,stacks);
        if (rules.game()==CardRules.Game.BLACKJACK && shoe.size()>104) {
            round.deck.clear();
            round.deck.addAll(shoe);
        }
        shoe.clear();
        if (!vault.start(rules.wagering()?count:0)) { cancel(); return; }
        for (int i=0;i<stacks.length;i++) if (!secure(i,round.reserve[i])) { cancel(); return; }
        round.funding=this::secure;
        dealer=(dealer+1)%stacks.length;
        ready=absent=0;
        changed(true);
    }

    private void changed(boolean resetClock) {
        if (round.done()) {
            Map<UUID,Integer> awards=new LinkedHashMap<>();
            if (rules.wagering()) for (int i=0;i<rules.seats();i++)
                awards.put(owners[i],vault.amount(owners[i])+round.net[i]*rules.multiplier());
            if (rules.game()==CardRules.Game.BLACKJACK) shoe.addAll(round.deck);
            deadline=0;
            idle=world.getTime()+2400;
            settleRound(awards);
        } else {
            if (resetClock) deadline=world.getTime()+600;
            sync();
        }
    }

    private void sendView(int i) {
        if (round==null || owners[i]==null) return;
        ServerPlayerEntity player=online(i);
        if (player==null) return;
        int[] data=CardSnapshot.encode(round.view(i));
        BallSportsServices.PLATFORM.sendToPlayer(player,VIEW,buf -> {
            buf.writeBlockPos(pos);
            buf.writeInt(revision);
            buf.writeIntArray(data);
        });
    }

    public boolean beginRound() {
        if (!(world instanceof ServerWorld) || recover || progress(0)<1 || playing) return false;
        for (int i=0;i<rules.seats();i++) if (ready(i) && online(i)!=null) {
            start(online(i));
            return playing;
        }
        return false;
    }

    /** Engines convert their chip balances and rule multipliers to whole stake items. */
    public interface Settlement {
        Map<UUID, Integer> payouts(CardRules rules, Map<UUID, Integer> deposits);
    }

    public void settleChips(Settlement settlement) {
        if (!(world instanceof ServerWorld) || !vault.playing()) return;
        settleRound(settlement.payouts(rules, vault.snapshot()));
    }

    public void settleRound(Map<UUID, Integer> payouts) {
        if (world instanceof ServerWorld) deliver(vault.settle(payouts));
    }

    public void abortRound() {
        if (world instanceof ServerWorld && vault.locked()) {
            ready=0;
            round=null;
            deliver(vault.refund());
        }
    }

    private void deliver(Map<UUID, Integer> claims) {
        markDirty();
        for (Map.Entry<UUID, Integer> claim : claims.entrySet()) {
            ServerPlayerEntity player = world.getServer().getPlayerManager().getPlayer(claim.getKey());
            for (int left = claim.getValue(); left > 0; left -= stake.getMaxCount()) {
                ItemStack stack = stake.copyWithCount(Math.min(left, stake.getMaxCount()));
                if (player != null && player.isAlive() && !player.isCreative()) player.getInventory().insertStack(stack);
                if (!stack.isEmpty()) {
                    ItemEntity drop = new ItemEntity(world, pos.getX()+.5, pos.getY()+1.25, pos.getZ()+.5, stack);
                    drop.setOwner(claim.getKey());
                    drop.setNeverDespawn();
                    drop.setInvulnerable(true);
                    world.spawnEntity(drop);
                }
            }
        }
        sync();
    }

    public static void serverTick(World world, BlockPos pos, BlockState state, CardTableBlockEntity table) {
        if (table.recover) {
            table.recover = false;
            table.abortRound();
        }
        if (table.morphStartTick >= 0 && table.progress(0) >= 1) {
            table.morphStartTick = -1;
            world.playSound(null, pos, SoundEvents.BLOCK_BARREL_CLOSE, SoundCategory.BLOCKS, .55f, 1.1f);
        }
        if (table.playing && table.round!=null) {
            int actor=table.round.actor();
            if (world.getTime()>=table.deadline || world.getTime()%6==0
                    && ((table.absent & 1<<actor)!=0 || table.online(actor)==null)) {
                table.protect(() -> {
                    int before=table.round.steps;
                    if (table.owners[actor]==null && !table.rules.wagering()
                            && table.round.legal(actor).contains(CardRound.Action.CALL)) {
                        table.round.act(actor,CardRound.Action.CALL,0);
                    } else table.round.timeout();
                    if (before==table.round.steps) table.cancel();
                    else table.changed(true);
                });
            }
        } else if (world.getTime()%20==0) {
            boolean removed=false;
            for (int i=0;i<table.rules.seats();i++) if (table.owners[i]!=null
                    && (table.online(i)==null || table.ready!=0 && world.getTime()>=table.idle)) {
                table.owners[i]=null;
                removed=true;
            }
            if (removed) table.cancel();
        }
    }

    private void sync() {
        revision++;
        locked = vault.locked() || ready!=0;
        playing = vault.playing();
        publicView=round==null?null:round.view(-1);
        for (int i=0;i<rules.seats();i++) sendView(i);
        markDirty();
        world.updateListeners(pos, getCachedState(), getCachedState(), 3);
    }

    private NbtCompound view(RegistryWrapper.WrapperLookup lookup) {
        NbtCompound tag = new NbtCompound();
        rules.write(tag);
        tag.put("stake", stake.encode(lookup));
        tag.putInt("revision", revision);
        tag.putBoolean("locked", locked);
        tag.putBoolean("playing", playing);
        for (int i = 0; i < owners.length; i++) if (owners[i] != null) tag.putUuid("seat"+i, owners[i]);
        return tag;
    }

    @Override public boolean copyItemDataRequiresOperator() { return true; }

    @Override public void removeFromCopiedStackNbt(NbtCompound tag) {
        super.removeFromCopiedStackNbt(tag);
        tag.remove("vault");
        tag.remove("vaultPos");
        tag.remove("locked");
        tag.remove("playing");
        for (int i = 0; i < owners.length; i++) tag.remove("seat"+i);
    }

    @Override public NbtCompound toInitialChunkDataNbt(RegistryWrapper.WrapperLookup lookup) {
        NbtCompound tag = view(lookup);
        CardSnapshot.publish(tag,round);
        tag.putInt("ready",ready);
        tag.putLong("deadline",deadline);
        for (int i = 0; i < maids.length; i++) if (maids[i] != null) tag.putUuid("maid"+i, maids[i]);
        return tag;
    }

    @Override public Packet<ClientPlayPacketListener> toUpdatePacket() {
        return BlockEntityUpdateS2CPacket.create(this, (be, lookup) -> {
            NbtCompound tag = toInitialChunkDataNbt(lookup);
            tag.putLong("morphStartTick", morphStartTick);
            tag.putString("fromPreset", fromPreset.name());
            tag.putInt("fromSeatCount", fromSeatCount);
            return tag;
        });
    }

    @Override protected void writeNbt(NbtCompound tag, RegistryWrapper.WrapperLookup lookup) {
        super.writeNbt(tag, lookup);
        tag.copyFrom(view(lookup));
        tag.putLong("vaultPos", pos.asLong());
        vault.write(tag);
    }

    @Override protected void readNbt(NbtCompound tag, RegistryWrapper.WrapperLookup lookup) {
        super.readNbt(tag, lookup);
        rules.read(tag);
        publicView=CardSnapshot.decode(tag.getIntArray("tableView"));
        ready=tag.getInt("ready");
        deadline=tag.getLong("deadline");
        revision = tag.getInt("revision");
        locked = tag.getBoolean("locked");
        playing = tag.getBoolean("playing");
        for (int i = 0; i < owners.length; i++) owners[i] = tag.containsUuid("seat"+i) ? tag.getUuid("seat"+i) : null;
        for (int i = 0; i < maids.length; i++) maids[i] = tag.containsUuid("maid"+i) ? tag.getUuid("maid"+i) : null;
        stake = ItemStack.fromNbtOrEmpty(lookup, tag.getCompound("stake"));
        if (stake.isEmpty()) stake = new ItemStack(Items.EMERALD);
        morphStartTick = tag.contains("morphStartTick") ? tag.getLong("morphStartTick") : -1;
        fromPreset = morphStartTick < 0 ? rules.layout() : CardLayout.valueOf(tag.getString("fromPreset"));
        fromSeatCount = morphStartTick < 0 ? rules.seats() : tag.getInt("fromSeatCount");
        if (tag.contains("vault") && tag.getLong("vaultPos") == pos.asLong()) {
            vault.read(tag);
            recover = vault.locked();
            playing = false;
            locked = recover;
            Arrays.fill(owners,null);
        }
    }
}
