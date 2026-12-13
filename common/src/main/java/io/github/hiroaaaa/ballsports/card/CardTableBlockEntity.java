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
import java.util.UUID;
import java.util.function.Consumer;

public class CardTableBlockEntity extends BlockEntity {
    public static final Identifier ACTION = BallSportsMod.id("card_action");
    public static Consumer<CardTableBlockEntity> openSettings;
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
            server.execute(() -> {
                World w = player.getWorld();
                if (!player.isAlive() || player.isSpectator() || !w.isChunkLoaded(pos)
                        || player.squaredDistanceTo(pos.getX()+.5, pos.getY()+.5, pos.getZ()+.5) > 36) return;
                BlockEntity be = w.getBlockEntity(pos);
                if (be instanceof CardTableBlockEntity) ((CardTableBlockEntity) be).act(player, version, action);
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
        if (!(world instanceof ServerWorld) || vault.locked() || rules.wagering()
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

    private void act(ServerPlayerEntity player, int version, int action) {
        if (revision != version || vault.playing() || recover) return;
        if (action == 8) {
            if (vault.contains(player.getUuid())) {
                abortRound();
                return;
            }
            if (!rules.wagering() || player.isCreative() || progress(0) < 1) return;
            int amount = rules.multiplier();
            for (int slot = 0; slot < 36; slot++) {
                ItemStack stack = player.getInventory().getStack(slot);
                if (stack.getCount() >= amount && ItemStack.areItemsAndComponentsEqual(stake, stack)
                        && vault.deposit(player.getUuid(), amount, rules.seats())) {
                    stack.decrement(amount);
                    player.getInventory().markDirty();
                    sync();
                    return;
                }
            }
            player.sendMessage(Text.translatable("card.ballsports.deposit_failed"), true);
            return;
        }
        if (vault.locked()) return;
        if (action >= 10 && action <= 18) {
            ItemStack item = player.getInventory().getStack(action - 10);
            if (item.isEmpty() || item.getMaxCount() < rules.multiplier()) return;
            stake = item.copyWithCount(1);
        } else if (action <= 7) {
            if (action <= 2 && progress(0) < 1) return;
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
        sync();
    }

    public boolean beginRound() {
        if (!(world instanceof ServerWorld) || recover || progress(0) < 1
                || !vault.start(rules.wagering() ? rules.seats() : 0)) return false;
        sync();
        return true;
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
        if (world instanceof ServerWorld && vault.locked()) deliver(vault.refund());
    }

    private void deliver(Map<UUID, Integer> claims) {
        sync();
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
        if (table.vault.locked() && world.getTime() % 20 == 0) {
            for (int i = 0; i < table.vault.size(); i++) {
                ServerPlayerEntity owner = world.getServer().getPlayerManager().getPlayer(table.vault.owner(i));
                if (owner == null || !owner.isAlive() || owner.getWorld() != world
                        || owner.squaredDistanceTo(pos.getX()+.5, pos.getY(), pos.getZ()+.5) > 144) {
                    table.abortRound();
                    break;
                }
            }
        }
    }

    private void sync() {
        revision++;
        locked = vault.locked();
        playing = vault.playing();
        for (int i = 0; i < owners.length; i++) owners[i] = vault.owner(i);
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
            for (int i = 0; i < owners.length; i++) owners[i] = vault.owner(i);
        }
    }
}
