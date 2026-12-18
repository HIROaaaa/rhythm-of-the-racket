package io.github.hiroaaaa.ballsports.sport.volleyball;

import io.github.hiroaaaa.ballsports.core.match.*;
import io.github.hiroaaaa.ballsports.compat.maid.MaidPingPongDifficulty;
import io.github.hiroaaaa.ballsports.sport.volleyball.core.*;
import net.minecraft.entity.*;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.math.Vec3d;
import java.util.UUID;

public final class VolleySession {
    public interface MaidBridge {
        boolean eligible(LivingEntity actor);
        MaidPingPongDifficulty takeControl(LivingEntity actor);
        void release(LivingEntity actor);
        void give(LivingEntity actor, ItemStack ball);
    }

    public static MaidBridge maids;
    public static boolean isMaid(LivingEntity actor) { return maids != null && maids.eligible(actor); }

    private final ScoreboardBlockEntity board;
    private VolleyCourt court;
    private int a, b, missing;
    public UUID live;
    public long pauseUntil;
    private UUID owner;
    private ItemStack original = ItemStack.EMPTY;

    public VolleySession(ScoreboardBlockEntity board) { this.board = board; }

    public VolleyCourt court(ServerWorld world) {
        if (court == null) court = VolleyCourt.find(world, Vec3d.ofCenter(board.getPos()));
        return court;
    }

    public int rotate(boolean red, boolean gain) {
        if (red) return a = VolleyballMatchLogic.rotate(a,2,gain);
        return b = VolleyballMatchLogic.rotate(b,2,gain);
    }

    public void save(NbtCompound tag, RegistryWrapper.WrapperLookup lookup) {
        tag.putInt("VolleyA",a);
        tag.putInt("VolleyB",b);
        if (live != null) tag.putUuid("VolleyLive",live);
        if (!original.isEmpty()) {
            tag.putUuid("VolleyOwner",owner);
            tag.put("VolleyOriginal",original.encode(lookup));
        }
    }

    public void load(NbtCompound tag, RegistryWrapper.WrapperLookup lookup) {
        a = tag.getInt("VolleyA");
        b = tag.getInt("VolleyB");
        live = tag.containsUuid("VolleyLive") ? tag.getUuid("VolleyLive") : null;
        if (tag.containsUuid("VolleyOwner")) {
            owner = tag.getUuid("VolleyOwner");
            original = ItemStack.fromNbtOrEmpty(lookup, tag.getCompound("VolleyOriginal"));
        }
    }

    // Keep one real stake on the board. Only revocable session balls circulate between servers.
    public boolean deposit(UUID player, ItemStack stack) {
        if (!original.isEmpty()) return false;
        owner = player;
        original = stack.split(1);
        board.markDirty();
        return true;
    }

    public boolean deposited() { return !original.isEmpty(); }

    private UUID[] roster() {
        return new UUID[]{board.getParticipantA(),board.getParticipantB(),board.getParticipantA2(),board.getParticipantB2()};
    }

    public boolean tick(ServerWorld world) {
        if (court(world) == null || !court.intact(world)) return false;
        Entity ball = live == null ? null : world.getEntity(live);
        if (live != null && ball == null) {
            if (++missing > 60) return false;
            return true;
        }
        missing = 0;
        for (UUID id : roster()) {
            if (id == null) continue;
            Entity e = world.getEntity(id);
            if (e instanceof PlayerEntity && e.isAlive()) continue;
            if (!(e instanceof LivingEntity) || !isMaid((LivingEntity)e)) return false;
            LivingEntity maid = (LivingEntity)e;
            VolleyballAI.play(world, board, court, maid, maids.takeControl(maid), (VolleyballEntity)ball);
        }
        return true;
    }

    public void close(ServerWorld world) {
        if (world == null) return;
        if (live != null && world.getEntity(live) instanceof VolleyballEntity) world.getEntity(live).discard();
        live = null;
        court = null;
        a = b = missing = 0;
        pauseUntil = 0;
        if (maids != null) for (UUID id : roster()) {
            if (id != null && world.getEntity(id) instanceof LivingEntity)
                maids.release((LivingEntity)world.getEntity(id));
        }
        if (!original.isEmpty()) {
            ItemStack stack = original;
            original = ItemStack.EMPTY;
            give(world,owner,stack,Vec3d.ofCenter(board.getPos()).add(0,1,0));
        }
    }

    public static void give(ServerWorld world, UUID id, ItemStack stack, Vec3d fallback) {
        Entity e = world.getEntity(id);
        if (e instanceof PlayerEntity && e.isAlive()) {
            PlayerEntity player = (PlayerEntity)e;
            if (!VolleyballState.mustDrop(player.getInventory().insertStack(stack),stack.getCount())) return;
            player.sendMessage(Text.translatable("volley.full"),true);
            fallback = e.getPos();
        } else if (e instanceof LivingEntity && e.isAlive() && maids != null) {
            maids.give((LivingEntity)e,stack);
            return;
        }
        world.spawnEntity(new ItemEntity(world,fallback.x,fallback.y,fallback.z,stack));
    }
}
