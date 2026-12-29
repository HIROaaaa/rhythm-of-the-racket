package io.github.hiroaaaa.ballsports.sport.volleyball;

import io.github.hiroaaaa.ballsports.core.util.LoadedArea;
import io.github.hiroaaaa.ballsports.core.match.MatchBallHelper;
import io.github.hiroaaaa.ballsports.core.match.ScoreboardMatchRegistry;
import io.github.hiroaaaa.ballsports.sport.volleyball.core.VolleyPracticeRules;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;

import java.util.*;
import static io.github.hiroaaaa.ballsports.sport.volleyball.VolleyCourt.RULE;

/** Server-thread court ownership. Only IDs survive between ticks, never entity or world references. */
public final class VolleyPractice {
    private static final Map<ServerWorld,Map<Vec3d,VolleyPractice>> GAMES = new WeakHashMap<>();
    private final VolleyCourt court;
    private final UUID player;
    private final int side;
    private final List<UUID> team = new ArrayList<>();
    private final Set<UUID> withdrawn = new HashSet<>();
    private UUID ballId;
    private int idle;

    private VolleyPractice(VolleyCourt court, PlayerEntity player) {
        this.court = court;
        this.player = player.getUuid();
        side = court.u(player.getPos()) < 0 ? 1 : -1;
    }

    public static boolean controls(LivingEntity actor) {
        if (!(actor.getWorld() instanceof ServerWorld)) return false;
        Map<Vec3d,VolleyPractice> games = GAMES.get(actor.getWorld());
        if (games != null) for (VolleyPractice game : games.values())
            if (game.team.contains(actor.getUuid())) return true;
        return false;
    }

    static void begin(ServerWorld world, VolleyCourt court, LivingEntity owner, VolleyballEntity ball) {
        Map<Vec3d,VolleyPractice> games = GAMES.computeIfAbsent(world,w -> new HashMap<>());
        VolleyPractice game = games.get(court.center);
        if (owner instanceof PlayerEntity) {
            if (game != null) game.release(world);
            game = new VolleyPractice(court,(PlayerEntity)owner);
            games.put(court.center,game);
        }
        if (game != null) {
            game.ballId = ball.getUuid();
            game.idle = 0;
        }
    }

    public static void onWorldUnload(ServerWorld world) {
        if (world == null) return;
        Map<Vec3d, VolleyPractice> games = GAMES.remove(world);
        if (games != null) {
            for (VolleyPractice game : games.values()) {
                game.release(world);
            }
            games.clear();
        }
    }

    public static void onServerStopping() {
        GAMES.clear();
    }

    public static void tick(MinecraftServer server) {
        int serverTicks = server.getTicks();
        for (ServerWorld world : server.getWorlds()) {
            Map<Vec3d,VolleyPractice> games = GAMES.get(world);
            if (games != null && !games.isEmpty()) {
                for (VolleyPractice game : new ArrayList<>(games.values()))
                    if (!game.update(world)) stop(world,game.court);
            }
            // A maid with real stock can initiate practice even before a player has tossed.
            // Check cached court lookup first and stagger players across 20 ticks to avoid entity-box spikes.
            for (PlayerEntity p : world.getPlayers()) {
                if (((serverTicks + (p.getId() & 15)) % 20) != 0) continue;
                if (!ready(world,p)) continue;
                VolleyCourt court = VolleyCourt.find(world,p.getPos());
                if (court == null || !court.near(p.getPos())) continue;
                if (games != null && games.containsKey(court.center)) continue;
                if (ScoreboardMatchRegistry.activeVolleyCourt(world,court.center)!=null) continue;
                for (MobEntity maid : LoadedArea.entities(world, MobEntity.class,p.getBoundingBox().expand(RULE.length+4,4,RULE.length+4), e -> !controls(e) && VolleySession.maids.available(e,false))) {
                    if (stock(maid).isEmpty()) continue;
                    if (!court.near(maid.getPos()) || court.u(p.getPos())*court.u(maid.getPos())>=0) continue;
                    if (games == null) games = GAMES.computeIfAbsent(world, w -> new HashMap<>());
                    VolleyPractice game = new VolleyPractice(court,p);
                    VolleySession.maids.takeControl(maid);
                    game.team.add(maid.getUuid());
                    games.put(court.center,game);
                    break;
                }
            }
        }
    }

    private static boolean ready(ServerWorld world, PlayerEntity p) {
        return p.isAlive() && !p.isSpectator() && !p.hasVehicle()
                && ScoreboardMatchRegistry.findActiveMatchForParticipant(world,p.getUuid()) == null;
    }

    private static ItemStack stock(LivingEntity actor) {
        return VolleySession.maids.serveBall(actor,stack -> !MatchBallHelper.isMatchBall(stack));
    }

    private boolean update(ServerWorld world) {
        Entity human = world.getEntity(player);
        if (!(human instanceof PlayerEntity) || !ready(world,(PlayerEntity)human)
                || !VolleyPracticeRules.retain(court.near(human.getPos()),court.intact(world),
                ScoreboardMatchRegistry.activeVolleyCourt(world,court.center)!=null,idle)) return false;
        Entity entity = ballId == null ? null : world.getEntity(ballId);
        VolleyballEntity ball = entity instanceof VolleyballEntity && !((VolleyballEntity)entity).dead()
                ? (VolleyballEntity)entity : null;
        if (ball == null) idle++;
        for (Iterator<UUID> it=team.iterator();it.hasNext();) {
            UUID id = it.next();
            Entity member = world.getEntity(id);
            if (!(member instanceof LivingEntity) || !court.near(member.getPos())
                    || !VolleySession.maids.available((LivingEntity)member,true)) {
                it.remove();
                withdrawn.add(id);
                if (member instanceof LivingEntity) releaseActor((LivingEntity)member);
            }
        }
        if (ball != null && team.size()<2 && (ball.age<=1 || ball.age%5==0)) {
            double span = court.rule.length+10;
            List<MobEntity> candidates = LoadedArea.entities(world, MobEntity.class, Box.of(court.center,span,10,span),
                    e -> !withdrawn.contains(e.getUuid()) && !controls(e) && court.near(e.getPos())
                            && side*court.u(e.getPos())>.4 && VolleySession.maids.available(e,false));
            candidates.sort(Comparator.comparingDouble(e -> e.squaredDistanceTo(court.at(side*court.rule.length*.25,0,0))));
            for (MobEntity e : candidates) {
                if (team.size()==2) break;
                team.add(e.getUuid());
            }
        }
        for (UUID id : team) {
            LivingEntity actor = (LivingEntity)world.getEntity(id);
            Entity mate = team.size()<2 ? null : world.getEntity(team.get(0).equals(id) ? team.get(1) : team.get(0));
            VolleyballAI.play(world,null,court,actor,VolleySession.maids.takeControl(actor),ball,mate,(PlayerEntity)human,side);
            if (ball == null && idle >= VolleyPracticeRules.REST && side*court.u(actor.getPos())>court.rule.approachDistance()) {
                ItemStack stack = stock(actor);
                if (!VolleyPracticeRules.canToss(ScoreboardMatchRegistry.activeVolleyCourt(world,court.center)!=null,
                        ball!=null,stack.getCount(),MatchBallHelper.isMatchBall(stack))) continue;
                ItemStack taken = VolleySession.maids.takeRealBall(actor);
                if (taken.isEmpty()) continue;
                if (VolleyballEntity.toss(actor,taken)) break;
                VolleySession.give(world,id,taken,actor.getPos());
            }
        }
        return true;
    }

    private static void releaseActor(LivingEntity actor) {
        if (ScoreboardMatchRegistry.findActiveMatchForParticipant(actor.getWorld(),actor.getUuid()) == null)
            VolleySession.maids.release(actor);
    }

    private void release(ServerWorld world) {
        for (UUID id : team) {
            Entity e = world.getEntity(id);
            if (e instanceof LivingEntity) releaseActor((LivingEntity)e);
        }
        team.clear();
    }

    static void stop(ServerWorld world, VolleyCourt court) {
        Map<Vec3d,VolleyPractice> games = GAMES.get(world);
        VolleyPractice game = games == null ? null : games.remove(court.center);
        if (game == null) return;
        game.release(world);
        Entity e = game.ballId == null ? null : world.getEntity(game.ballId);
        if (e instanceof VolleyballEntity) ((VolleyballEntity)e).finishPractice();
    }
}
