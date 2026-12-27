package io.github.hiroaaaa.ballsports.sport.volleyball;

import io.github.hiroaaaa.ballsports.core.util.LoadedArea;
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
        boolean available(LivingEntity actor, boolean controlled);
        MaidPingPongDifficulty takeControl(LivingEntity actor);
        void release(LivingEntity actor);
        ItemStack serveBall(LivingEntity actor, java.util.function.Predicate<ItemStack> filter);
        ItemStack takeRealBall(LivingEntity actor);
        boolean give(LivingEntity actor, ItemStack ball);
    }

    public static MaidBridge maids;
    public static boolean isMaid(LivingEntity actor) { return maids != null && maids.eligible(actor); }

    private final ScoreboardBlockEntity board;
    private VolleyCourt court;
    private int a, b;
    private final VolleySessionHealth health = new VolleySessionHealth();
    public UUID live;
    public long pauseUntil;
    public final io.github.hiroaaaa.ballsports.core.match.MaidNewVoice.Tracker voiceTracker =
            new io.github.hiroaaaa.ballsports.core.match.MaidNewVoice.Tracker();
    private static final java.util.Map<ServerWorld, io.github.hiroaaaa.ballsports.core.match.MaidNewVoice.Tracker> PRACTICE_TRACKERS =
            new java.util.WeakHashMap<ServerWorld, io.github.hiroaaaa.ballsports.core.match.MaidNewVoice.Tracker>();

    public static io.github.hiroaaaa.ballsports.core.match.MaidNewVoice.Tracker practiceTracker(ServerWorld world) {
        return PRACTICE_TRACKERS.computeIfAbsent(world, w -> new io.github.hiroaaaa.ballsports.core.match.MaidNewVoice.Tracker());
    }
    private UUID owner;
    private ItemStack original = ItemStack.EMPTY;

    public VolleySession(ScoreboardBlockEntity board) { this.board = board; }

    public VolleyCourt court(ServerWorld world) {
        if (court == null) court = VolleyCourt.find(world, Vec3d.ofCenter(board.getPos()));
        return court;
    }

    public boolean owns(ServerWorld world, Vec3d center) {
        return court(world) != null && court.center.equals(center);
    }

    public boolean canStart(ServerWorld world) {
        court = VolleyCourt.find(world, Vec3d.ofCenter(board.getPos()));
        if (court == null || ScoreboardMatchRegistry.activeVolleyCourt(world,court.center) != null) return false;
        for (UUID id : roster()) {
            if (id != null && ScoreboardMatchRegistry.findActiveMatchForParticipant(world,id) != null) return false;
        }
        VolleyPractice.stop(world,court);
        for (VolleyballEntity ball : LoadedArea.entities(world, VolleyballEntity.class,net.minecraft.util.math.Box.of(
                court.center,48,48,48), e -> !e.dead() && e.belongsTo(court))) ball.finishPractice();
        return true;
    }

    public UUID open(ServerWorld world, boolean red) {
        health.reset();
        a = preferred(world,board.getParticipantA(),board.getParticipantA2());
        b = preferred(world,board.getParticipantB(),board.getParticipantB2());
        return server(red,false);
    }

    private int preferred(ServerWorld world, UUID first, UUID second) {
        return second!=null && world.getEntity(second) instanceof PlayerEntity
                && !(world.getEntity(first) instanceof PlayerEntity) ? 1 : 0;
    }

    public UUID server(boolean red, boolean gain) {
        int slot = rotate(red,gain);
        return red ? (slot==0 ? board.getParticipantA() : board.getParticipantA2())
                : (slot==0 ? board.getParticipantB() : board.getParticipantB2());
    }

    private int rotate(boolean red, boolean gain) {
        if (red) return a = VolleyballMatchLogic.rotate(a,2,gain);
        return b = VolleyballMatchLogic.rotate(b,2,gain);
    }

    public void save(NbtCompound tag, RegistryWrapper.WrapperLookup lookup) {
        tag.putLong("VolleyPause",pauseUntil);
        tag.putInt("VolleyA",a);
        tag.putInt("VolleyB",b);
        if (live != null) tag.putUuid("VolleyLive",live);
        if (!original.isEmpty()) {
            tag.putUuid("VolleyOwner",owner);
            tag.put("VolleyOriginal",original.encode(lookup));
        }
    }

    public void load(NbtCompound tag, RegistryWrapper.WrapperLookup lookup) {
        pauseUntil = tag.getLong("VolleyPause");
        a = tag.getInt("VolleyA");
        b = tag.getInt("VolleyB");
        live = tag.containsUuid("VolleyLive") ? tag.getUuid("VolleyLive") : null;
        if (tag.containsUuid("VolleyOwner")) {
            owner = tag.getUuid("VolleyOwner");
            original = ItemStack.fromNbtOrEmpty(lookup, tag.getCompound("VolleyOriginal"));
        }
    }

    // Keep one real stake on the board. Only revocable session balls circulate between servers.
    public void reserve(LivingEntity actor) {
        if (deposited()) return;
        ItemStack stack = actor instanceof PlayerEntity ? actor.getMainHandStack() : maids.takeRealBall(actor);
        if (actor instanceof PlayerEntity && !(stack.getItem() instanceof VolleyballItem)) stack = actor.getOffHandStack();
        if (!(stack.getItem() instanceof VolleyballItem) || MatchBallHelper.isMatchBall(stack)) return;
        UUID player = actor.getUuid();
        owner = player;
        original = stack.split(1);
        board.markDirty();
    }

    public boolean deposited() { return !original.isEmpty(); }

    private UUID[] roster() {
        return new UUID[]{board.getParticipantA(),board.getParticipantB(),board.getParticipantA2(),board.getParticipantB2()};
    }

    public boolean tick(ServerWorld world) {
        VolleyCourt c = court(world);
        boolean loaded = c != null && c.isLoaded(world);
        if (!health.tickCourt(c != null, loaded, loaded && c.intactLoaded(world))) return false;
        if (!loaded) return true;

        Entity ball = live == null ? null : world.getEntity(live);
        boolean wrongType = ball != null && !(ball instanceof VolleyballEntity);
        boolean deadBall = ball instanceof VolleyballEntity && ((VolleyballEntity) ball).dead();
        if (health.shouldRecoverBall(live != null, ball != null, wrongType, deadBall)) {
            live = null;
            pauseUntil = world.getTime() + 16;
            ball = null;
        }
        VolleyballEntity liveBall = health.isWaitingForBallRecovery() || wrongType || deadBall
                ? null : (VolleyballEntity) ball;

        for (int i = 0; i < VolleySessionHealth.MAX_SEATS; i++) {
            if (!board.isMatchActiveOrIntermission()) break;
            UUID id = i == 0 ? board.getParticipantA() : i == 1 ? board.getParticipantB()
                    : i == 2 ? board.getParticipantA2() : board.getParticipantB2();
            if (id == null) {
                health.tickSeat(i, false, false, true);
                continue;
            }
            Entity e = world.getEntity(id);
            boolean playerPresent = e instanceof PlayerEntity && e.isAlive();
            boolean maidPresent = !playerPresent && e instanceof LivingEntity && e.isAlive() && isMaid((LivingEntity) e);
            boolean maidSeat = maidPresent || (i == 0 ? board.isAIsMaid() : i == 1 ? board.isBIsMaid()
                    : i == 2 ? board.isA2IsMaid() : board.isB2IsMaid());
            if (!health.tickSeat(i, true, maidSeat, playerPresent || maidPresent)) return false;
            if (maidPresent && !health.isWaitingForBallRecovery()) {
                LivingEntity maid = (LivingEntity) e;
                VolleyballAI.play(world, board, c, maid, maids.takeControl(maid), liveBall);
            }
        }
        return true;
    }

    public void close(ServerWorld world) {
        if (world == null) return;
        if (live != null && world.getEntity(live) instanceof VolleyballEntity) world.getEntity(live).discard();
        live = null;
        court = null;
        a = b = 0;
        health.reset();
        pauseUntil = 0;
        voiceTracker.reset();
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
        if (e == null) e = world.getServer().getPlayerManager().getPlayer(id);
        if (e instanceof PlayerEntity && e.isAlive()) {
            PlayerEntity player = (PlayerEntity)e;
            player.getInventory().insertStack(stack);
            if (!VolleyballState.mustDrop(stack.getCount())) return;
            player.sendMessage(Text.translatable("volley.full"),true);
            player.dropItem(stack,false);
            return;
        } else if (e instanceof LivingEntity && e.isAlive() && maids != null) {
            if (maids.give((LivingEntity)e,stack)) return;
            fallback = e.getPos();
        }
        world.spawnEntity(new ItemEntity(world,fallback.x,fallback.y,fallback.z,stack));
    }
}
