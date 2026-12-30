package io.github.hiroaaaa.ballsports.sport.hockey;

import io.github.hiroaaaa.ballsports.core.match.ScoreboardBlockEntity;
import io.github.hiroaaaa.ballsports.core.match.MaidNewVoice;
import io.github.hiroaaaa.ballsports.core.util.LoadedArea;
import io.github.hiroaaaa.ballsports.sport.hockey.core.*;
import io.github.hiroaaaa.ballsports.sport.hockey.core.HockeyMatchState.*;
import io.github.hiroaaaa.ballsports.sport.hockey.entity.HockeyPuckEntity;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;

import java.util.*;

public final class HockeyMatchController implements ScoreboardBlockEntity.HockeyBridge {
    public interface MaidBridge {
        boolean eligible(LivingEntity entity);
        void join(LivingEntity entity);
        void leave(LivingEntity entity);
        void move(LivingEntity entity, Skater p, HockeyRinkSpec rink);
        void think(HockeyMatchState state, long now);
    }

    public static final HockeyMatchController INSTANCE = new HockeyMatchController();
    public static MaidBridge maids;
    private final Map<ScoreboardBlockEntity, Session> games = new HashMap<>();
    private final Map<UUID, Session> members = new HashMap<>();

    private HockeyMatchController() {}

    private static HockeyRinkSpec rink(ScoreboardBlockEntity board) {
        HockeyRinkSpec r = Hockey.findNearestRink(board.getWorld(), Vec3d.ofCenter(board.getPos()));
        return r != null && r.isInsideRinkOrGoals(board.getPos().getX(), board.getPos().getY(), board.getPos().getZ(), 12)
                ? r : null;
    }

    public boolean nearRink(ScoreboardBlockEntity board) {
        HockeyRinkSpec r = rink(board);
        return r != null && r.isInsideRinkOrGoals(board.getPos().getX(), board.getPos().getY(), board.getPos().getZ(), 4);
    }

    public boolean busy(ServerWorld world, HockeyRinkSpec r) {
        for (Session game : games.values()) if (game.world == world && same(game.r, r)) return true;
        return false;
    }

    private static boolean same(HockeyRinkSpec a, HockeyRinkSpec b) {
        return a.originX == b.originX && a.originY == b.originY && a.originZ == b.originZ && a.alongX == b.alongX;
    }

    public List<LivingEntity> candidates(ScoreboardBlockEntity board) {
        HockeyRinkSpec r = rink(board);
        if (maids == null || r == null) return Collections.emptyList();
        Vec3d center = new Vec3d(r.originX, r.originY, r.originZ);
        List<LivingEntity> result = new ArrayList<>(LoadedArea.entities(board.getWorld(), LivingEntity.class,
                Box.of(center, 48, 12, 48), e -> maids.eligible(e) && !members.containsKey(e.getUuid())
                        && !board.isInSoccerTeam(e.getUuid(), true) && !board.isInSoccerTeam(e.getUuid(), false)));
        result.sort(Comparator.comparingDouble(e -> e.squaredDistanceTo(Vec3d.ofCenter(board.getPos()))));
        return result;
    }

    public boolean start(ScoreboardBlockEntity board, boolean resume) {
        Session current = games.get(board);
        if (current != null) {
            if (current.ball.isRemoved()) stop(board);
            else return resume;
        }
        if (!board.isHockey() || board.isHockeyFree() || !(board.getWorld() instanceof ServerWorld)
                || resume != board.isMatchActiveOrIntermission()) return false;
        ServerWorld world = (ServerWorld) board.getWorld();
        HockeyRinkSpec r = rink(board);
        if (r == null || busy(world, r)) return false;
        // A board can tick before its puck chunk is loaded. Avoid rebuilding both lineups on each retry.
        Entity bound = resume && board.hockeyPuck() != null ? world.getEntity(board.hockeyPuck()) : null;
        if (resume && (!(bound instanceof HockeyPuckEntity) || !((HockeyPuckEntity) bound).isRinkBound()
                || !same(((HockeyPuckEntity) bound).rinkSpec(), r))) return false;
        Skater[] skaters = new Skater[6];
        Set<UUID> live = new HashSet<>(), humans = new HashSet<>();
        List<LivingEntity> extras = new ArrayList<>();
        List<LivingEntity> pool = resume || (board.getSoccerTeamCount(true) >= 3 && board.getSoccerTeamCount(false) >= 3)
                ? Collections.emptyList() : candidates(board);
        for (int i = 0; i < 6; i += 3) {
            boolean red = i == 0;
            List<UUID> ids = new ArrayList<>(board.getSoccerRosterIds(red));
            while (ids.size() < 3 && extras.size() < pool.size()) {
                LivingEntity extra = pool.get(extras.size());
                extras.add(extra);
                ids.add(extra.getUuid());
            }
            for (UUID id : ids) {
                Entity e = world.getEntity(id);
                if (!(e instanceof LivingEntity) || !e.isAlive() || e.isSpectator() || members.containsKey(id)
                        || !live.add(id) || !r.isInsideRinkOrGoals(e.getX(), e.getY(), e.getZ(), 24)) return false;
                if (e instanceof ServerPlayerEntity) {
                    if (e.hasVehicle()) return false;
                    humans.add(id);
                }
                else if (maids == null || !maids.eligible((LivingEntity) e)) return false;
            }
            UUID[] order = HockeyMatchState.lineup(ids, board.getSoccerLineup(red), humans, live);
            if (order == null) return false;
            for (int j = 0; j < 3; j++) skaters[i + j] = new Skater(order[j], red ? -1 : 1,
                    Role.values()[j], humans.contains(order[j]), board.getSoccerDifficulty());
        }
        HockeyPuckEntity ball;
        if (resume) {
            ball = (HockeyPuckEntity) bound;
        } else {
            List<HockeyPuckEntity> pucks = LoadedArea.entities(world, HockeyPuckEntity.class,
                    Box.of(new Vec3d(r.originX, r.originY, r.originZ), 40, 12, 40),
                    p -> p.isRinkBound() && same(p.rinkSpec(), r));
            if (pucks.size() > 1) return false;
            if (pucks.isEmpty()) {
                ball = new HockeyPuckEntity(Hockey.PUCK_ENTITY, world);
                ball.bindRink(r);
                ball.placeAtLocal(0, r.puckCenterY, 0);
                if (!world.spawnEntity(ball)) return false;
            } else ball = pucks.get(0);
        }
        for (LivingEntity extra : extras) board.addHockeyMaid(board.getSoccerTeamCount(true) < 3, extra);
        Session game = new Session(board, ball, skaters, resume);
        games.put(board, game);
        ball.match = game;
        board.bindHockey(ball.getUuid());
        for (Skater p : skaters) {
            members.put(p.id, game);
            LivingEntity entity = (LivingEntity) world.getEntity(p.id);
            if (!p.human) maids.join(entity);
            else Hockey.sendStaminaConfig((ServerPlayerEntity) entity);
        }
        game.syncMatchHud(true);
        return true;
    }

    public void stop(ScoreboardBlockEntity board) {
        Session game = games.remove(board);
        if (game == null) return;
        game.ball.match = null;
        game.syncMatchHud(false);
        for (Skater p : game.state.players) {
            members.remove(p.id);
            Entity e = game.world.getEntity(p.id);
            if (e == null && !p.human) {
                for (LivingEntity previous : game.actors)
                    if (previous != null && previous.getUuid().equals(p.id)) e = previous;
            }
            if (e == null && p.human) e = game.world.getServer().getPlayerManager().getPlayer(p.id);
            if (e instanceof ServerPlayerEntity) {
                Hockey.sendStaminaConfig((ServerPlayerEntity) e);
                Hockey.sendMatchHud((ServerPlayerEntity) e, false, game.state.red, game.state.blue,
                        game.state.target, (byte) game.state.phase.ordinal());
            } else if (!p.human && e instanceof LivingEntity) maids.leave((LivingEntity) e);
        }
        if (!game.ball.isRemoved()) game.ball.resetToCenter();
    }

    public void clear() {
        for (ScoreboardBlockEntity b : new ArrayList<>(games.keySet())) stop(b);
    }

    public Session session(UUID id) { return members.get(id); }

    public final class Session {
        final ServerWorld world;
        final ScoreboardBlockEntity board;
        final HockeyPuckEntity ball;
        final HockeyRinkSpec r;
        public final HockeyMatchState state;
        public final HockeyGoalkeeperController keeper;
        private final LivingEntity[] actors = new LivingEntity[6];
        private int carried, passes, banks, slaps, saves, gloves, drops, hudSyncTicks, celebrationCounter;
        private boolean bankPending;
        private final HockeyVoice voices;

        public byte nextCelebrationAnim() {
            return Hockey.celebrationAnimAt(celebrationCounter++);
        }

        void syncMatchHud(boolean active) {
            byte phaseOrd = (byte) state.phase.ordinal();
            for (ServerPlayerEntity p : world.getPlayers()) {
                if (r.isInsideRinkOrGoals(p.getX(), p.getY(), p.getZ(), 18)) {
                    Hockey.sendMatchHud(p, active, state.red, state.blue, state.target, phaseOrd);
                }
            }
        }

        public void boardHit(double w) {
            if (bankPending && Math.abs(w) > r.halfWidth - .3) {
                banks++;
                bankPending = false;
            }
        }

        Session(ScoreboardBlockEntity board, HockeyPuckEntity ball, Skater[] players, boolean resume) {
            this.board = board;
            this.ball = ball;
            world = (ServerWorld) board.getWorld();
            r = ball.rinkSpec();
            ball.resetToCenter();
            state = new HockeyMatchState(players, board.getTargetPoints(), world.getRandom().nextLong(),
                    ball.stick(), ball.simulation());
            keeper = new HockeyGoalkeeperController(state);
            Set<UUID> participants = new HashSet<>();
            for (Skater p : players) if (p.human) participants.add(p.id);
            voices = new HockeyVoice(state, p -> {
                Entity actor = world.getEntity(p.id);
                return actor != null && actor.isAlive() && !actor.isSilent();
            }, (p, line) -> MaidNewVoice.emit(world, world.getEntity(p.id), line, null,
                    false, true, participants), new Random());
            if (resume) {
                state.red = board.getScoreA();
                state.blue = board.getScoreB();
                if (Math.max(state.red, state.blue) >= state.target && state.red != state.blue) {
                    state.phase = Phase.GOAL;
                    state.remaining = 1;
                }
            }
        }

        public String status() {
            return state.phase + " " + state.red + "-" + state.blue + " stamina=forced drops=" + drops + " carryTicks=" + carried
                    + " passes=" + passes + " banks=" + banks + " slap=" + slaps + " butterfly=" + saves + " glove=" + gloves;
        }

        private void tell(Text text) {
            for (ServerPlayerEntity p : world.getPlayers())
                if (r.isInsideRinkOrGoals(p.getX(), p.getY(), p.getZ(), 18)) p.sendMessage(text, true);
        }

        private void faceoffCue(int seconds) {
            for (ServerPlayerEntity p : world.getPlayers()) {
                if (!r.isInsideRinkOrGoals(p.getX(), p.getY(), p.getZ(), 18)) continue;
                Hockey.sendFaceoffCue(p, seconds);
                if (seconds > 0) {
                    p.playSoundToPlayer(SoundEvents.BLOCK_NOTE_BLOCK_PLING.value(), SoundCategory.PLAYERS,
                            .48F, 1F + (3 - seconds) * .16F);
                } else {
                    p.playSoundToPlayer(SoundEvents.BLOCK_NOTE_BLOCK_FLUTE.value(), SoundCategory.PLAYERS, .55F, 1.95F);
                    p.playSoundToPlayer(SoundEvents.BLOCK_NOTE_BLOCK_CHIME.value(), SoundCategory.PLAYERS, .38F, 1.6F);
                }
            }
        }

        private void syncPlayers() {
            for (LivingEntity e : actors) if (e instanceof ServerPlayerEntity) Hockey.sendStaminaConfig((ServerPlayerEntity) e);
        }

        public boolean tick(long now) {
            for (int i = 0; i < 6; i++) {
                Entity e = world.getEntity(state.players[i].id);
                if (!(e instanceof LivingEntity) || e.isSpectator() || !e.isAlive()) {
                    board.resetMatch();
                    return false;
                }
                actors[i] = (LivingEntity) e;
                if (!state.players[i].human && !actors[i].getMainHandStack().isOf(Hockey.STICK_ITEM)) {
                    board.resetMatch();
                    return false;
                }
            }
            if (!r.isInsideRinkOrGoals(ball.getX(), ball.getY(), ball.getZ(), 1)) {
                ball.resetToCenter();
                state.faceoff();
                syncPlayers();
            }
            if (state.phase == Phase.FACEOFF) {
                voices.countdown(now);
                if (state.remaining % 20 == 0) faceoffCue(state.remaining / 20);
                for (int i = 0; i < 6; i++) position(actors[i], state.players[i], state.remaining == 60);
            }
            if (++hudSyncTicks >= 10) {
                hudSyncTicks = 0;
                syncMatchHud(true);
            }
            Phase previous = state.phase;
            if (!state.advance()) {
                if (state.phase == Phase.FINISHED) {
                    voices.finish(now);
                    board.hockeyScore(state.red, state.blue, true);
                    syncMatchHud(true);
                    tell(Text.translatable("gui.ballsports.scoreboard.winner", board.getWinnerName()));
                    org.slf4j.LoggerFactory.getLogger("ballsports").info("Hockey {}", status());
                    stop(board);
                } else if (previous == Phase.GOAL && state.phase == Phase.FACEOFF) {
                    ball.resetToCenter();
                    syncPlayers();
                    syncMatchHud(true);
                }
                return false;
            }
            if (previous == Phase.FACEOFF) {
                drops++;
                syncPlayers();
                syncMatchHud(true);
                faceoffCue(0);
            }
            keeper.now = now;
            keeper.saved = null;
            for (int i = 0; i < 6; i++) {
                Skater p = state.players[i];
                LivingEntity e = actors[i];
                if (!r.isInsideRinkOrGoals(e.getX(), e.getY(), e.getZ(), .5)) {
                    p.reset();
                    position(e, p, true);
                }
                if (p.human) {
                    p.u = r.toLocalU(e.getX(), e.getZ());
                    p.w = r.toLocalW(e.getX(), e.getZ());
                    p.height = r.toLocalY(e.getY());
                    p.armed = e.getMainHandStack().isOf(Hockey.STICK_ITEM);
                    p.crouch = e.isSneaking();
                    double yaw = Math.toRadians(ball.stickYaw(e));
                    p.fu = r.vecToLocalU(-Math.sin(yaw), Math.cos(yaw));
                    p.fw = r.vecToLocalW(-Math.sin(yaw), Math.cos(yaw));
                }
            }
            UUID previousCarrier = state.stick.carrierId();
            if (maids != null) maids.think(state, now);
            for (int i = 0; i < 6; i++) {
                Skater p = state.players[i];
                if (!p.human) {
                    maids.move(actors[i], p, r);
                    voices.release(now, p, previousCarrier);
                    if (p.animation == Hockey.ANIM_SLAP_STRIKE) slaps++;
                    if (p.animation == Hockey.ANIM_WRIST_SHOT || p.animation == Hockey.ANIM_SLAP_STRIKE
                            || p.animation == Hockey.ANIM_PASS || p.animation == Hockey.ANIM_SAUCER_PASS
                            || p.animation == Hockey.ANIM_POKE_CHECK)
                        world.playSound(null, ball.getX(), ball.getY(), ball.getZ(),
                                p.animation == Hockey.ANIM_SLAP_STRIKE ? Hockey.SOUND_STICK_SLAP : Hockey.SOUND_STICK_WRIST,
                                SoundCategory.PLAYERS, .5F, 1F);
                    if (p.animation == Hockey.ANIM_PASS || p.animation == Hockey.ANIM_SAUCER_PASS) {
                        passes++;
                        bankPending = p.bank;
                    }
                    if (p.animation == -1) Hockey.broadcastAnim(actors[i], Hockey.ANIM_NONE, 0, true);
                    if (p.animation > 0) Hockey.broadcastAnim(actors[i], (byte) p.animation, 1,
                            p.animation == Hockey.ANIM_SLAP_WINDUP || p.animation == Hockey.ANIM_HOCKEY_STOP, false, 0);
                }
            }
            voices.beforePossession();
            state.possession(now);
            voices.possession(now);
            if (state.stick.carrierId() != null) {
                carried++;
                bankPending = false;
            }
            return true;
        }

        private void position(LivingEntity e, Skater p, boolean force) {
            double x = r.toWorldX(p.u, p.w), z = r.toWorldZ(p.u, p.w);
            if (force || e.squaredDistanceTo(x, r.originY, z) > .001) {
                float yaw = (float) Math.toDegrees(Math.atan2(-r.vecToWorldX(p.fu, p.fw), r.vecToWorldZ(p.fu, p.fw)));
                if (e instanceof ServerPlayerEntity) {
                    ((ServerPlayerEntity) e).networkHandler.requestTeleport(x, r.originY, z, yaw, 0);
                } else e.requestTeleport(x, r.originY, z);
                e.setYaw(yaw);
                e.setBodyYaw(yaw);
                e.setHeadYaw(yaw);
            }
            e.setVelocity(Vec3d.ZERO);
        }

        public void afterPhysics() {
            if (keeper.saved == null) return;
            voices.save(world.getTime(), keeper.saved);
            bankPending = false;
            if (keeper.action == HockeyGoalkeeperController.BUTTERFLY) saves++;
            else gloves++;
            Hockey.broadcastAnim(world.getEntity(keeper.saved.id), (byte) keeper.action, 1, false);
            ball.broadcastMotion(true);
        }

        public Text score(int end, String speed) {
            bankPending = false;
            boolean live = state.phase == Phase.LIVE;
            state.goal(end);
            if (live) voices.goal(world.getTime(), end);
            board.hockeyScore(state.red, state.blue, false);
            syncMatchHud(true);
            Entity scorer = state.lastTouch == null ? null : world.getEntity(state.lastTouch);
            return Text.translatable("message.ballsports.hockey.score",
                    Text.translatable("message.ballsports.hockey.team_" + (end > 0 ? "red" : "blue")),
                    scorer == null ? Text.literal("-") : scorer.getName(), speed, state.red, state.blue);
        }
    }
}
