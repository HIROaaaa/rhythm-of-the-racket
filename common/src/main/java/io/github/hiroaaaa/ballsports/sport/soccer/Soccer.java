package io.github.hiroaaaa.ballsports.sport.soccer;

import io.github.hiroaaaa.ballsports.BallSportsMod;
import io.github.hiroaaaa.ballsports.core.match.ScoreboardBlockEntity;
import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;
import io.github.hiroaaaa.ballsports.core.registry.Registrar;
import io.github.hiroaaaa.ballsports.core.util.LoadedArea;
import io.github.hiroaaaa.ballsports.sport.soccer.block.SoccerGoalNetBlock;
import io.github.hiroaaaa.ballsports.sport.soccer.block.SoccerGoalNetBlockEntity;
import io.github.hiroaaaa.ballsports.sport.soccer.block.SoccerGoalPartBlock;
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerFieldSpec;
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerCloseupTrack;
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerGoalPredictor;
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerMatchMode;
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerPossessionState;
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerSpeedPolicy;
import io.github.hiroaaaa.ballsports.sport.soccer.entity.SoccerBallEntity;
import io.github.hiroaaaa.ballsports.sport.soccer.item.SoccerBallItem;
import io.github.hiroaaaa.ballsports.sport.soccer.item.SoccerPitchBuilderItem;
import net.minecraft.block.AbstractBlock;
import net.minecraft.block.Block;
import net.minecraft.block.entity.BlockEntityType;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.SpawnGroup;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Self-contained registration bootstrap for Soccer (Stage 1 + Stage 2).
 * Zero new core -> sport dependencies; optional maid AI plugs in strictly via SoccerMaidBridge.
 */
public final class Soccer {
    public static final Identifier ACTION_CHANNEL = BallSportsMod.id("soccer_action");
    public static final Identifier MOTION_CHANNEL = BallSportsMod.id("soccer_motion");
    public static final Identifier NET_HIT_CHANNEL = BallSportsMod.id("soccer_net_hit");
    public static final Identifier ANIM_CHANNEL = BallSportsMod.id("soccer_anim");
    public static final Identifier CLOSEUP_CHANNEL = BallSportsMod.id("soccer_closeup");
    public static final Identifier STAMINA_CHANNEL = BallSportsMod.id("soccer_stamina");
    public static final Identifier ROSTER_CHANNEL = BallSportsMod.id("soccer_roster");
    public static final Identifier LINEUP_CHANNEL = BallSportsMod.id("soccer_lineup");
    public static final Identifier INTRO_CHANNEL = BallSportsMod.id("soccer_intro");

    /** Action byte sent on ACTION_CHANNEL when bare-handed RMB requests a pass or pressing call. */
    public static final byte ACTION_CONTEXT_CALL = 3;
    /** Action byte sent on ACTION_CHANNEL to toggle SoccerPitchBuilderItem between 3v3 and 5v5 presets. */
    public static final byte ACTION_TOGGLE_PITCH_PRESET = 4;
    /** Action byte sent on ACTION_CHANNEL for an active off-ball standing tackle lunge. */
    public static final byte ACTION_TACKLE = 7;
    /** Action byte sent on ACTION_CHANNEL for lightweight third-person charge windup sync. */
    public static final byte ACTION_CHARGE_SYNC = 8;
    /** Action byte sent on ACTION_CHANNEL when a defending player inside own box dives as goalkeeper. */
    public static final byte ACTION_GK_DIVE = 9;
    /** Action byte sent on ACTION_CHANNEL when a GK_HOLD player throws the ball to an in-bounds teammate. */
    public static final byte ACTION_GK_THROW = 10;
    /** Action byte sent on ACTION_CHANNEL when a GK_HOLD player punts/drop-kicks the ball upfield. */
    public static final byte ACTION_GK_PUNT = 11;

    /** Wire animation IDs mirroring SoccerAnimationState.Action without coupling common server to client classes. */
    public static final byte ANIM_DRIBBLE_TAP = 1;
    public static final byte ANIM_CUTBACK = 2;
    public static final byte ANIM_CHARGE_WINDUP = 3;
    public static final byte ANIM_KICK_SHOOT = 4;
    public static final byte ANIM_KICK_LOB = 5;
    public static final byte ANIM_KICK_PASS = 6;
    public static final byte ANIM_TACKLE_LUNGE = 7;
    public static final byte ANIM_HEADER = 8;
    public static final byte ANIM_CHEST_TRAP = 22;
    public static final byte ANIM_THIGH_TRAP = 23;
    public static final byte ANIM_GK_DIVE = 9;
    public static final byte ANIM_CLOSEUP_SHOOT = 10;
    public static final byte ANIM_CLOSEUP_VOLLEY = 11;
    public static final byte ANIM_CLOSEUP_HEADER = 12;
    public static final byte ANIM_CELEBRATE = 13;
    private static final byte[] CELEBRATIONS = {ANIM_CELEBRATE, 19, 20, 21};

    public static byte celebrationAction(int variant) {
        return CELEBRATIONS[Math.floorMod(variant, CELEBRATIONS.length)];
    }

    public static void broadcastCelebration(Entity scorer, SoccerBallEntity ball, int variant) {
        byte action = celebrationAction(variant);
        BallSportsServices.PLATFORM.sendToTracking(ball, scorer instanceof ServerPlayerEntity ? scorer.getUuid() : null,
                ANIM_CHANNEL, buf -> {
                    buf.writeVarInt(scorer.getId());
                    buf.writeByte(action);
                    buf.writeFloat(1);
                    buf.writeByte(1);
                    buf.writeVarInt(ball.getId());
                });
    }
    public static final byte ANIM_GK_HOLD = 14;
    public static final byte ANIM_GK_THROW = 15;
    public static final byte ANIM_DRIBBLE_GOAL = 16;
    public static final byte ANIM_FLYING_KICK = 17;
    public static final byte ANIM_VOLLEY = 18;

    public static final int PLAYER_TACKLE_COOLDOWN_TICKS = 24;
    public static final int PLAYER_GK_DIVE_COOLDOWN_TICKS = 50;

    /** Soft-dependency bridge implemented exclusively by {@code compat-maid/soccer/}. */
    public interface SoccerMaidBridge {
        List<LivingEntity> activeMatchActors(ServerWorld world, SoccerBallEntity ball);
        List<LivingEntity> findEligibleTamedMaids(ServerWorld world, Vec3d center,
                                                  double halfX, double halfZ, Set<UUID> excluded);
        boolean isTamedMaid(LivingEntity entity);
        int startTeamMatch(ServerWorld world, SoccerBallEntity ball, SoccerFieldSpec spec,
                           boolean is5v5, List<UUID> redIds, List<UUID> blueIds,
                           int difficulty, int durationSec);
        default int startTeamMatch(ServerWorld world, SoccerBallEntity ball, SoccerFieldSpec spec,
                                   boolean is5v5, List<UUID> redIds, List<UUID> blueIds,
                                   Map<String, UUID> redLineup, Map<String, UUID> blueLineup,
                                   int difficulty, int durationSec) {
            return startTeamMatch(world, ball, spec, is5v5, redIds, blueIds, difficulty, durationSec);
        }
        int startPenaltyWithRoster(ServerWorld world, SoccerBallEntity ball, SoccerFieldSpec spec,
                                   List<UUID> redIds, List<UUID> blueIds,
                                   int difficulty, int rounds);
        default int startPenaltyWithRoster(ServerWorld world, SoccerBallEntity ball, SoccerFieldSpec spec,
                                           List<UUID> redIds, List<UUID> blueIds,
                                           Map<String, UUID> redLineup, Map<String, UUID> blueLineup,
                                           int difficulty, int rounds) {
            return startPenaltyWithRoster(world, ball, spec, redIds, blueIds, difficulty, rounds);
        }
        void stopMatch(ServerWorld world, SoccerBallEntity ball);
        void onMatchGoal(ServerWorld world, SoccerBallEntity ball, int scoringTeam, UUID scorerId);
        void onMatchFinished(ServerWorld world, SoccerBallEntity ball, int winnerTeam);
        void onPlayerPass(ServerWorld world, ServerPlayerEntity passer, SoccerBallEntity ball);
        void onPlayerContextCall(ServerWorld world, ServerPlayerEntity player, SoccerBallEntity ball,
                                 boolean requestPass);
        void onBallRemoved(SoccerBallEntity ball);
        void onServerStopping();
        void tickMatch(ServerWorld world, SoccerBallEntity ball);
        String diagnostics(SoccerBallEntity ball);
        default boolean shouldMaidYieldFreeBall(ServerWorld world, SoccerBallEntity ball, UUID maidId) {
            return false;
        }
        default boolean isKeeper(ServerWorld world, SoccerBallEntity ball, UUID id) {
            return false;
        }

        default int teamOfActor(ServerWorld world, SoccerBallEntity ball, UUID actorId) {
            return SoccerFieldSpec.TEAM_NONE;
        }
        default List<SoccerGoalPredictor.DefenderSnapshot> collectOpponentsForPrediction(UUID shooterId,
                ServerWorld world, SoccerBallEntity ball, int attackingTeam) {
            return Collections.emptyList();
        }
        default SoccerGoalPredictor.MaidKeeper prepareKeeper(ServerWorld world, SoccerBallEntity ball) {
            return null;
        }
        default void finishKeeper(ServerWorld world, SoccerBallEntity ball) {
        }
        default void onKickoffReset(ServerWorld world, SoccerBallEntity ball, int kickoffTeam) {
        }
        default void onSetPieceReset(ServerWorld world, SoccerBallEntity ball,
                                     SoccerMatchMode.RestartType type, int restartTeam,
                                     double spotU, double spotW, int defendingEndSide) {
        }
        default void onNextPenaltyKick(ServerWorld world, SoccerBallEntity ball) {
        }
        default void collectRosterEntityIds(ServerWorld world, SoccerBallEntity ball,
                                            List<Integer> redOut, List<Integer> blueOut) {
        }
        default void onCloseupShot(ServerWorld world, SoccerBallEntity ball, LivingEntity shooter, int attackingTeam) {
        }
        default void onActorSteal(ServerWorld world, SoccerBallEntity ball, LivingEntity stealer) {
        }
        default int matchDifficulty(ServerWorld world, SoccerBallEntity ball) {
            return 1;
        }
        default boolean hasNearbyWrongTaskMaid(ServerWorld world, Vec3d center, double halfX, double halfZ) {
            return false;
        }
    }

    public static Block GOAL_NET;
    public static Block GOAL_PART;
    public static BlockEntityType<SoccerGoalNetBlockEntity> GOAL_NET_TYPE;
    public static Item BALL_ITEM;
    public static Item PITCH_BUILDER;
    public static EntityType<SoccerBallEntity> BALL_ENTITY;

    private static volatile SoccerMaidBridge maidBridge;

    private static final Set<SoccerGoalNetBlockEntity> SERVER_GOALS = ConcurrentHashMap.newKeySet();
    private static final Set<SoccerGoalNetBlockEntity> CLIENT_GOALS = ConcurrentHashMap.newKeySet();
    private static final Map<UUID, Integer> SOCCER_SPEED_GRACE = new ConcurrentHashMap<UUID, Integer>();
    private static final Set<UUID> TIRED_THIS_TICK = ConcurrentHashMap.newKeySet();

    public static void syncStamina(ServerPlayerEntity player, int ball, int percent, boolean tired, boolean send) {
        if (tired) TIRED_THIS_TICK.add(player.getUuid());
        if (send) BallSportsServices.PLATFORM.sendToPlayer(player, STAMINA_CHANNEL, buf -> {
            buf.writeVarInt(ball);
            buf.writeByte(percent);
            buf.writeBoolean(tired);
        });
    }

    private static final Set<UUID> MANAGED_SPEED_PLAYERS = ConcurrentHashMap.newKeySet();
    private static final Map<UUID, Long> TACKLE_COOLDOWN_UNTIL = new ConcurrentHashMap<UUID, Long>();
    private static final Map<UUID, Long> KICK_COOLDOWN_UNTIL = new ConcurrentHashMap<UUID, Long>();
    public static final int PLAYER_KICK_COOLDOWN_TICKS = 4;

    private static boolean registered;

    private Soccer() {
    }

    public static void registerMaidBridge(SoccerMaidBridge bridge) {
        maidBridge = bridge;
    }

    public static SoccerMaidBridge maidBridge() {
        return maidBridge;
    }

    public static void trackGoal(SoccerGoalNetBlockEntity goal) {
        if (goal == null || goal.getWorld() == null) {
            return;
        }
        (goal.getWorld().isClient ? CLIENT_GOALS : SERVER_GOALS).add(goal);
    }

    public static void untrackGoal(SoccerGoalNetBlockEntity goal) {
        if (goal == null) {
            return;
        }
        SERVER_GOALS.remove(goal);
        CLIENT_GOALS.remove(goal);
    }

    public static void clearClientGoals() {
        CLIENT_GOALS.clear();
    }

    public static Set<SoccerGoalNetBlockEntity> trackedGoals(net.minecraft.world.World world) {
        if (world == null) {
            return Collections.emptySet();
        }
        return world.isClient ? CLIENT_GOALS : SERVER_GOALS;
    }

    public static void register() {
        if (registered) {
            return;
        }
        registered = true;

        Registrar.block("soccer_goal_net",
                () -> new SoccerGoalNetBlock(AbstractBlock.Settings.create()
                        .strength(1.5F, 6.0F)
                        .nonOpaque()),
                v -> GOAL_NET = v);

        Registrar.block("soccer_goal_part",
                () -> new SoccerGoalPartBlock(AbstractBlock.Settings.create()
                        .strength(1.5F, 6.0F)
                        .nonOpaque()),
                v -> GOAL_PART = v);

        Registrar.blockEntityType("soccer_goal_net",
                () -> BallSportsServices.PLATFORM.createBlockEntityType(
                        SoccerGoalNetBlockEntity::new, GOAL_NET),
                v -> GOAL_NET_TYPE = v);

        Registrar.item("soccer_ball", SoccerBallItem::new, v -> BALL_ITEM = v);
        Registrar.item("soccer_pitch_builder", SoccerPitchBuilderItem::new, v -> PITCH_BUILDER = v);

        Registrar.entityType("soccer_ball",
                () -> BallSportsServices.PLATFORM.createEntityType(
                        SoccerBallEntity::new, SpawnGroup.MISC, 0.38F, 0.38F, 128, 1),
                v -> BALL_ENTITY = v);

        registerNetworkingAndEvents();
        registerScoreboardBridge();
        SoccerCommands.register();
    }

    public static void markPlayerCarrying(UUID playerId) {
        markPlayerSoccerActive(playerId, SoccerSpeedPolicy.DRIBBLE_ACTIVE_GRACE_TICKS);
    }

    public static void markPlayerSoccerActive(UUID playerId, int graceTicks) {
        if (playerId == null || graceTicks <= 0) {
            return;
        }
        SOCCER_SPEED_GRACE.compute(playerId, (k, prev) ->
                Integer.valueOf(prev == null ? graceTicks : Math.max(prev.intValue(), graceTicks)));
    }

    public static void revokeMatchSpeedInPitch(ServerWorld world, SoccerFieldSpec spec) {
        if (world == null || spec == null) {
            return;
        }
        for (ServerPlayerEntity p : world.getPlayers()) {
            if (p != null && spec.isInsidePitchOrGoals(p.getX(), p.getY(), p.getZ(), 4.0)) {
                SOCCER_SPEED_GRACE.remove(p.getUuid());
                clearManagedSoccerSpeed(p);
            }
        }
    }

    private static void clearManagedSoccerSpeed(ServerPlayerEntity player) {
        if (player == null) {
            return;
        }
        UUID id = player.getUuid();
        boolean managed = MANAGED_SPEED_PLAYERS.contains(id);
        StatusEffectInstance existing = player.getStatusEffect(StatusEffects.SPEED);
        boolean hasSpeed = existing != null;
        boolean playerPotionParticles = existing != null && existing.shouldShowParticles();
        if (!playerPotionParticles && SoccerSpeedPolicy.shouldClearManagedSpeed(
                false, managed, hasSpeed,
                hasSpeed ? existing.getAmplifier() : -1,
                hasSpeed ? existing.getDuration() : 0)) {
            player.removeStatusEffect(StatusEffects.SPEED);
        }
        MANAGED_SPEED_PLAYERS.remove(id);
    }

    private static void updatePlayerSoccerSpeed(ServerPlayerEntity player) {
        if (player == null || player.isSpectator() || !player.isAlive()) {
            return;
        }
        UUID id = player.getUuid();
        Integer left = SOCCER_SPEED_GRACE.get(id);
        boolean active = false;
        if (left != null) {
            if (left.intValue() > 1) {
                SOCCER_SPEED_GRACE.put(id, Integer.valueOf(left.intValue() - 1));
                active = true;
            } else {
                SOCCER_SPEED_GRACE.remove(id);
            }
        }
        StatusEffectInstance existing = player.getStatusEffect(StatusEffects.SPEED);
        boolean hasSpeed = existing != null;
        int existingAmp = hasSpeed ? existing.getAmplifier() : -1;
        int existingDur = hasSpeed ? existing.getDuration() : 0;
        if (active && !TIRED_THIS_TICK.contains(id)) {
            if (SoccerSpeedPolicy.shouldApplySpeed(true, hasSpeed, existingAmp, existingDur)) {
                player.addStatusEffect(new StatusEffectInstance(
                        StatusEffects.SPEED,
                        SoccerSpeedPolicy.SPEED_DURATION_TICKS,
                        SoccerSpeedPolicy.SPEED_AMPLIFIER,
                        false,
                        false,
                        true));
                MANAGED_SPEED_PLAYERS.add(id);
            }
        } else if (MANAGED_SPEED_PLAYERS.contains(id)) {
            boolean playerPotionParticles = hasSpeed && existing.shouldShowParticles();
            if (!playerPotionParticles && SoccerSpeedPolicy.shouldClearManagedSpeed(
                    false, true, hasSpeed, existingAmp, existingDur)) {
                player.removeStatusEffect(StatusEffects.SPEED);
            }
            MANAGED_SPEED_PLAYERS.remove(id);
        }
    }

    public static void giveItemOrDrop(PlayerEntity player, ItemStack stack) {
        if (player == null || stack == null || stack.isEmpty()) {
            return;
        }
        player.getInventory().insertStack(stack);
        if (!stack.isEmpty()) {
            player.dropItem(stack, false);
        }
    }

    public static List<SoccerBallEntity> findBallsInPitch(ServerWorld world, SoccerFieldSpec spec, double margin) {
        if (world == null || spec == null) {
            return Collections.emptyList();
        }
        double rx = (spec.alongX ? spec.halfLength + spec.goalDepth : spec.halfWidth) + margin;
        double rz = (spec.alongX ? spec.halfWidth : spec.halfLength + spec.goalDepth) + margin;
        Box box = new Box(
                spec.originX - rx, spec.originY - 3.0, spec.originZ - rz,
                spec.originX + rx, spec.originY + 24.0, spec.originZ + rz);
        return LoadedArea.entities(world, SoccerBallEntity.class, box, b -> {
            if (b == null || !b.isAlive()) return false;
            if (!b.isFieldBound()) return spec.isInsidePitchOrGoals(b.getX(), b.getY(), b.getZ(), 0.0);
            SoccerFieldSpec own = b.fieldSpec();
            return Math.abs(own.originX - spec.originX) < 1.0
                    && Math.abs(own.originZ - spec.originZ) < 1.0 && Math.abs(own.originY - spec.originY) < 1.0;
        });
    }

    public static int recallBallsInPitch(ServerWorld world, SoccerFieldSpec spec, ServerPlayerEntity recipient) {
        if (world == null || spec == null) {
            return 0;
        }
        List<SoccerBallEntity> balls = findBallsInPitch(world, spec, 4.0);
        int removed = 0;
        int refunds = 0;
        SoccerMaidBridge bridge = maidBridge;
        for (int i = 0; i < balls.size(); i++) {
            SoccerBallEntity b = balls.get(i);
            if (b.isMatchActive()) continue;
            if (b.isItemBacked()) refunds++;
            if (bridge != null) {
                bridge.stopMatch(world, b);
            }
            b.discard();
            removed++;
        }
        if (refunds > 0 && recipient != null) {
            for (int i = 0; i < refunds; i++) giveItemOrDrop(recipient, new ItemStack(BALL_ITEM, 1));
            world.playSound(null, recipient.getX(), recipient.getY(), recipient.getZ(),
                    SoundEvents.ENTITY_ITEM_PICKUP, SoundCategory.PLAYERS, 0.45F, 1.15F);
        }
        return removed;
    }

    public static SoccerBallEntity ensurePitchBall(ServerWorld world, SoccerFieldSpec spec, BlockPos boardPos) {
        if (world == null || spec == null) {
            return null;
        }
        List<SoccerBallEntity> balls = findBallsInPitch(world, spec, 6.0);
        SoccerBallEntity keeper = null;
        for (SoccerBallEntity ball : balls) {
            if (ball.isMatchActive() && !java.util.Objects.equals(ball.scoreboardPos(), boardPos)) return null;
            if (boardPos != null && boardPos.equals(ball.scoreboardPos())) keeper = ball;
        }
        for (int i = 0; i < balls.size(); i++) {
            SoccerBallEntity b = balls.get(i);
            if (b == keeper || (b.scoreboardPos() != null && !b.scoreboardPos().equals(boardPos))) continue;
            if (keeper == null) {
                keeper = b;
            } else {
                SoccerMaidBridge bridge = maidBridge;
                if (bridge != null) {
                    bridge.stopMatch(world, b);
                }
                if (b.isItemBacked()) b.dropStack(new ItemStack(BALL_ITEM, 1));
                b.discard();
            }
        }
        if (keeper == null) {
            Vec3d center = new Vec3d(spec.originX, spec.originY, spec.originZ);
            if (!LoadedArea.loaded(world, new Box(center, center).expand(0.5))) {
                return null;
            }
            keeper = new SoccerBallEntity(BALL_ENTITY, world);
            keeper.setItemBacked(false);
            keeper.bindField(spec);
            keeper.setPosition(spec.originX, spec.originY, spec.originZ);
            keeper.resetToCenter();
            if (!world.spawnEntity(keeper)) {
                return null;
            }
        } else {
            keeper.bindField(spec);
        }
        if (boardPos != null) {
            keeper.bindScoreboard(boardPos);
        }
        return keeper;
    }

    /** Track the exact entity even while a punt is above the pitch or beyond the end line. */
    private static SoccerBallEntity boardBall(ServerWorld world, ScoreboardBlockEntity board) {
        UUID id = board.getSoccerBallId();
        if (id == null) return null;
        Entity entity = world.getEntity(id);
        if (!(entity instanceof SoccerBallEntity) || !entity.isAlive()) return null;
        SoccerBallEntity ball = (SoccerBallEntity) entity;
        return board.getPos().equals(ball.scoreboardPos()) ? ball : null;
    }

    private static void registerScoreboardBridge() {
        ScoreboardBlockEntity.setSoccerBoardBridge(new ScoreboardBlockEntity.SoccerBoardBridge() {
            @Override
            public boolean isEligibleTamedMaid(LivingEntity entity) {
                SoccerMaidBridge b = maidBridge;
                return b != null && b.isTamedMaid(entity);
            }

            @Override
            public List<LivingEntity> scanEligibleTamedMaids(ServerWorld world, Vec3d center,
                                                             double halfX, double halfZ, Set<UUID> excluded) {
                SoccerMaidBridge b = maidBridge;
                return b != null
                        ? b.findEligibleTamedMaids(world, center, halfX, halfZ, excluded)
                        : Collections.<LivingEntity>emptyList();
            }

            @Override
            public boolean hasNearbyWrongTaskMaid(ServerWorld world, Vec3d center, double halfX, double halfZ) {
                SoccerMaidBridge b = maidBridge;
                return b != null && b.hasNearbyWrongTaskMaid(world, center, halfX, halfZ);
            }

            @Override
            public boolean startMatch(ServerWorld world, ScoreboardBlockEntity board,
                                      BlockPos pitchCenter, boolean alongX, int presetId,
                                      int matchMode, List<UUID> redIds, List<UUID> blueIds,
                                      int difficulty, int durationSec, int penaltyRounds) {
                return startMatch(world, board, pitchCenter, alongX, presetId, matchMode,
                        redIds, blueIds, Collections.<String, UUID>emptyMap(), Collections.<String, UUID>emptyMap(),
                        difficulty, durationSec, penaltyRounds);
            }

            @Override
            public boolean startMatch(ServerWorld world, ScoreboardBlockEntity board,
                                      BlockPos pitchCenter, boolean alongX, int presetId,
                                      int matchMode, List<UUID> redIds, List<UUID> blueIds,
                                      Map<String, UUID> redLineup, Map<String, UUID> blueLineup,
                                      int difficulty, int durationSec, int penaltyRounds) {
                SoccerFieldSpec spec = resolvePitchSpec(world, board.getPos(), pitchCenter, alongX, presetId);
                if (spec == null) {
                    return false;
                }
                if (board.getSoccerCommandLength() > 0 && board.getSoccerCommandWidth() > 0) {
                    spec = SoccerFieldSpec.custom(spec.originX, spec.originY, spec.originZ, spec.alongX,
                            board.getSoccerCommandLength(), board.getSoccerCommandWidth());
                }
                SoccerBallEntity ball = ensurePitchBall(world, spec, board.getPos());
                if (ball == null) {
                    return false;
                }
                board.bindSoccerBall(ball.getUuid());
                SoccerMaidBridge b = maidBridge;
                if (b != null) {
                    b.stopMatch(world, ball);
                }
                ball.bindRosters(redIds, blueIds, redLineup, blueLineup);
                if (matchMode == 2) {
                    ball.startPenaltyShootout(penaltyRounds);
                    if (b != null) {
                        b.startPenaltyWithRoster(world, ball, ball.fieldSpec(), redIds, blueIds,
                                redLineup, blueLineup, difficulty, penaltyRounds);
                    } else {
                        ball.teleportFallbackPlayersToPenalty(world);
                    }
                    ball.broadcastActiveRoster(true);
                } else {
                    boolean is5v5 = (matchMode == 1);
                    if (is5v5) {
                        ball.startMatch5v5(durationSec);
                    } else {
                        ball.startMatch3v3(durationSec);
                    }
                    if (b != null) {
                        b.startTeamMatch(world, ball, ball.fieldSpec(), is5v5, redIds, blueIds,
                                redLineup, blueLineup, difficulty, durationSec);
                    } else {
                        ball.teleportFallbackPlayersToKickoff(world, ball.matchMode().kickoffTeam());
                    }
                    ball.broadcastActiveRoster(true);
                    ball.broadcastIntroCeremony(true);
                }
                return true;
            }

            @Override
            public void stopMatch(ServerWorld world, ScoreboardBlockEntity board,
                                  BlockPos pitchCenter, boolean alongX, int presetId) {
                SoccerBallEntity ball = findBoardBall(world, board, pitchCenter, alongX, presetId);
                if (ball == null) return;
                SoccerMaidBridge b = maidBridge;
                if (b != null) b.stopMatch(world, ball);
                ball.stopMatchMode();
            }

            @Override
            public int recallBall(ServerWorld world, ScoreboardBlockEntity board, ServerPlayerEntity actor,
                                  BlockPos pitchCenter, boolean alongX, int presetId) {
                SoccerFieldSpec spec = resolvePitchSpec(world, board.getPos(), pitchCenter, alongX, presetId);
                return spec != null ? recallBallsInPitch(world, spec, actor) : 0;
            }

            @Override
            public boolean resetBall(ServerWorld world, ScoreboardBlockEntity board,
                                     BlockPos pitchCenter, boolean alongX, int presetId) {
                SoccerBallEntity ball = boardBall(world, board);
                if (ball == null) {
                    if (board.getSoccerBallId() != null && board.isMatchActiveOrIntermission()) return false;
                    SoccerFieldSpec spec = resolvePitchSpec(world, board.getPos(), pitchCenter, alongX, presetId);
                    if (spec == null) return false;
                    ball = ensurePitchBall(world, spec, board.getPos());
                    if (ball == null) return false;
                    board.bindSoccerBall(ball.getUuid());
                }
                if (ball.matchMode().mode() == SoccerMatchMode.Mode.PENALTY_SHOOTOUT) {
                    ball.resetToPenaltySpot(ball.matchMode().currentPenaltyDefendingGoalSide(), false);
                } else {
                    ball.resetToCenter();
                }
                return true;
            }

            @Override
            public void syncLiveStatus(ServerWorld world, ScoreboardBlockEntity board,
                                       BlockPos pitchCenter, boolean alongX, int presetId) {
                SoccerBallEntity ball = findBoardBall(world, board, pitchCenter, alongX, presetId);
                if (ball == null) return;
                SoccerMatchMode m = ball.matchMode();
                boolean lostActiveMatchMode = board.isMatchActiveOrIntermission()
                        && m.mode() == SoccerMatchMode.Mode.SANDBOX;
                boolean finished = (m.phase() == SoccerMatchMode.Phase.FINISHED) || lostActiveMatchMode;
                int winnerTeam = lostActiveMatchMode
                        ? SoccerMatchMode.winnerFromScore(ball.scoreRed(), ball.scoreBlue())
                        : m.winnerTeam();
                board.updateSoccerLiveSnapshot(
                        ball.scoreRed(), ball.scoreBlue(),
                        lostActiveMatchMode ? 0 : m.remainingSeconds(),
                        finished, winnerTeam);
            }

            private SoccerBallEntity findBoardBall(ServerWorld world, ScoreboardBlockEntity board,
                                                   BlockPos pitchCenter, boolean alongX, int presetId) {
                if (board.getSoccerBallId() != null) return boardBall(world, board);
                // Worlds saved without the UUID can recover the binding once from the ball's board position.
                SoccerFieldSpec spec = resolvePitchSpec(world, board.getPos(), pitchCenter, alongX, presetId);
                if (spec == null) return null;
                for (SoccerBallEntity ball : findBallsInPitch(world, spec, 6.0)) {
                    if (board.getPos().equals(ball.scoreboardPos())) {
                        board.bindSoccerBall(ball.getUuid());
                        return ball;
                    }
                }
                return null;
            }

            private SoccerFieldSpec resolvePitchSpec(ServerWorld world, BlockPos boardPos,
                                                     BlockPos pitchCenter, boolean alongX, int presetId) {
                if (pitchCenter != null) {
                    return SoccerFieldSpec.forPreset(
                            SoccerFieldSpec.Preset.byId(presetId),
                            pitchCenter.getX() + 0.5, pitchCenter.getY(), pitchCenter.getZ() + 0.5, alongX);
                }
                return SoccerBallEntity.findNearestField(world, Vec3d.ofCenter(boardPos), 72.0);
            }
        });
    }

    public static boolean isSoccerItem(PlayerEntity player) {
        if (player == null) {
            return false;
        }
        return player.getMainHandStack().isOf(BALL_ITEM)
                || player.getMainHandStack().isOf(PITCH_BUILDER);
    }

    public static SoccerBallEntity findNearbyBall(PlayerEntity player, double radius) {
        if (player == null || player.getWorld() == null) {
            return null;
        }
        Box box = player.getBoundingBox().expand(radius, 8.0, radius);
        List<SoccerBallEntity> list = LoadedArea.entities(player.getWorld(), SoccerBallEntity.class, box,
                b -> b != null && b.isAlive());
        SoccerBallEntity best = null;
        double bestDistSq = Double.MAX_VALUE;
        for (SoccerBallEntity b : list) {
            double d = b.squaredDistanceTo(player);
            if (d < bestDistSq) {
                bestDistSq = d;
                best = b;
            }
        }
        return best;
    }

    private static void registerNetworkingAndEvents() {
        BallSportsServices.PLATFORM.registerC2S(ACTION_CHANNEL, (server, player, buf) -> {
            final int entityId = buf.readVarInt();
            final byte actionId = buf.readByte();
            final float charge = buf.readFloat();
            final float yawSwipeDegPerTick = buf.readFloat();
            final float pitchDeg = buf.readFloat();
            final float yawDeg = buf.readFloat();
            server.execute(() -> handleAction(player, entityId, actionId, charge, yawSwipeDegPerTick, pitchDeg, yawDeg));
        });

        BallSportsServices.PLATFORM.registerC2S(LINEUP_CHANNEL, (server, player, buf) -> {
            final BlockPos boardPos = buf.readBlockPos();
            final byte op = buf.readByte();
            final boolean isBlue = buf.readBoolean();
            final String roleKey = buf.readString(24);
            final boolean hasUuid = buf.readBoolean();
            final UUID memberId = hasUuid ? buf.readUuid() : null;
            server.execute(() -> {
                if (player == null || player.isSpectator() || !player.isAlive()) {
                    return;
                }
                if (!player.getWorld().isChunkLoaded(boardPos)
                        || player.squaredDistanceTo(boardPos.getX() + 0.5, boardPos.getY() + 0.5, boardPos.getZ() + 0.5) > 256.0) {
                    return;
                }
                net.minecraft.block.entity.BlockEntity be = player.getWorld().getBlockEntity(boardPos);
                if (!(be instanceof ScoreboardBlockEntity)) {
                    return;
                }
                ScoreboardBlockEntity board = (ScoreboardBlockEntity) be;
                if (!board.hasTeamLineup() || board.isMatchActiveOrIntermission()) {
                    return;
                }
                if (op == 1) {
                    board.autoFillSoccerLineup();
                } else {
                    board.setSoccerLineupSlot(isBlue, roleKey, memberId);
                }
            });
        });

        BallSportsServices.PLATFORM.registerPlayerBlockBreakBefore((world, player, pos, state, blockEntity) -> {
            if (player == null) {
                return true;
            }
            if (isSoccerItem(player)) {
                return false;
            }
            // Protect turf/ground blocks when playing bare-handed on any bound pitch or right next to a free ball.
            if (player.getMainHandStack().isEmpty()) {
                for (SoccerGoalNetBlockEntity goal : trackedGoals(world)) {
                    if (goal != null && !goal.isRemoved() && goal.getWorld() == world
                            && world.isChunkLoaded(goal.getPos())
                            && goal.fieldSpec().isInsidePitchOrGoals(
                                    player.getX(), player.getY(), player.getZ(), 1.5)) {
                        return false;
                    }
                }
                SoccerBallEntity ball = findNearbyBall(player, 5.0);
                if (ball != null && !ball.isFieldBound() && ball.squaredDistanceTo(player) <= 4.5 * 4.5) {
                    return false;
                }
            }
            return true;
        });

        BallSportsServices.PLATFORM.registerEndServerTick(server -> {
            for (ServerPlayerEntity p : server.getPlayerManager().getPlayerList()) {
                updatePlayerSoccerSpeed(p);
            }
            TIRED_THIS_TICK.clear();
        });

        BallSportsServices.PLATFORM.registerServerPlayerDisconnect((server, player) -> {
            if (player == null || player.getWorld() == null) {
                return;
            }
            SOCCER_SPEED_GRACE.remove(player.getUuid());
            TACKLE_COOLDOWN_UNTIL.remove(player.getUuid());
            KICK_COOLDOWN_UNTIL.remove(player.getUuid());
            clearManagedSoccerSpeed(player);
            SoccerBallEntity ball = findNearbyBall(player, 96.0);
            if (ball != null) {
                ball.onPlayerDisconnect(player.getUuid());
            }
        });

        BallSportsServices.PLATFORM.registerServerWorldUnload(world -> {
            SERVER_GOALS.removeIf(g -> g == null || g.isRemoved() || g.getWorld() == world);
        });

        BallSportsServices.PLATFORM.registerServerStopping(server -> {
            SERVER_GOALS.clear();
            SOCCER_SPEED_GRACE.clear();
            MANAGED_SPEED_PLAYERS.clear();
            TACKLE_COOLDOWN_UNTIL.clear();
            KICK_COOLDOWN_UNTIL.clear();
            SoccerMaidBridge bridge = maidBridge;
            if (bridge != null) {
                bridge.onServerStopping();
            }
        });
    }

    private static void handleAction(ServerPlayerEntity player, int entityId, byte actionId,
                                     float rawCharge, float rawYawSwipe, float rawPitchDeg, float rawYawDeg) {
        if (player == null || player.isSpectator() || !player.isAlive()) {
            return;
        }
        if (actionId == ACTION_TOGGLE_PITCH_PRESET) {
            ItemStack main = player.getMainHandStack();
            if (main.isOf(PITCH_BUILDER)) {
                SoccerFieldSpec.Preset next = SoccerPitchBuilderItem.togglePreset(main, player);
                player.sendMessage(Text.translatable(
                        next == SoccerFieldSpec.Preset.STANDARD_5V5
                                ? "message.ballsports.soccer.builder_mode_5v5"
                                : "message.ballsports.soccer.builder_mode_3v3")
                        .formatted(Formatting.AQUA), true);
                player.getWorld().playSound(null, player.getX(), player.getY(), player.getZ(),
                        SoundEvents.BLOCK_WOODEN_BUTTON_CLICK_ON, SoundCategory.PLAYERS, 0.45F, 1.25F);
            }
            return;
        }
        if (!Float.isFinite(rawCharge) || !Float.isFinite(rawYawSwipe)
                || !Float.isFinite(rawPitchDeg) || !Float.isFinite(rawYawDeg)) {
            return;
        }
        if (actionId == ACTION_CHARGE_SYNC) {
            broadcastAnim(player, ANIM_CHARGE_WINDUP, rawCharge, (byte) 1);
            return;
        }
        Entity entity = entityId >= 0 ? player.getWorld().getEntityById(entityId) : null;
        SoccerBallEntity ball = entity instanceof SoccerBallEntity
                ? (SoccerBallEntity) entity
                : findNearbyBall(player, actionId == ACTION_CONTEXT_CALL ? 80.0 : 5.0);
        if (ball == null || !ball.isAlive() || ball.getWorld() != player.getWorld()) {
            return;
        }
        if (actionId == ACTION_CONTEXT_CALL) {
            if (ball.squaredDistanceTo(player) <= 84.0 * 84.0) {
                ball.handleContextCall(player);
            }
            return;
        }
        if (actionId == ACTION_TACKLE) {
            long now = player.getWorld().getTime();
            Long cdUntil = TACKLE_COOLDOWN_UNTIL.get(player.getUuid());
            if (cdUntil != null && now < cdUntil.longValue()) {
                return;
            }
            if (ball.squaredDistanceTo(player) > 4.2 * 4.2) {
                return;
            }
            TACKLE_COOLDOWN_UNTIL.put(player.getUuid(), Long.valueOf(now + PLAYER_TACKLE_COOLDOWN_TICKS));
            Vec3d look = Vec3d.fromPolar(0.0F, rawYawDeg);
            ball.handlePlayerTackle(player, look.x, look.z);
            return;
        }
        if (actionId == ACTION_GK_DIVE) {
            if (ball.squaredDistanceTo(player) > 36.0 * 36.0) {
                return;
            }
            int sideHint = rawCharge > 0.25F ? 1 : (rawCharge < -0.25F ? -1 : 0);
            ball.handlePlayerGkDive(player, sideHint);
            return;
        }
        if (actionId == ACTION_GK_THROW || actionId == ACTION_GK_PUNT) {
            Vec3d look = Vec3d.fromPolar(0.0F, rawYawDeg);
            float charge = Math.max(0.0F, Math.min(1.0F, rawCharge));
            if (actionId == ACTION_GK_THROW) {
                ball.handlePlayerGkThrow(player, charge, look.x, look.z, rawPitchDeg);
            } else {
                ball.handlePlayerGkPunt(player, charge, look.x, look.z, rawPitchDeg);
            }
            return;
        }
        double distSq = ball.squaredDistanceTo(player);
        boolean isCarrier = player.getUuid().equals(ball.carrierUuid());
        if (!isCarrier && distSq > 4.4 * 4.4) {
            return;
        }
        long nowKick = player.getWorld().getTime();
        Long kickCd = KICK_COOLDOWN_UNTIL.get(player.getUuid());
        if (kickCd != null && nowKick >= kickCd.longValue() - PLAYER_KICK_COOLDOWN_TICKS && nowKick < kickCd.longValue()) {
            return;
        }
        KICK_COOLDOWN_UNTIL.put(player.getUuid(), Long.valueOf(nowKick + PLAYER_KICK_COOLDOWN_TICKS));
        float charge = Math.max(0.0F, Math.min(1.0F, rawCharge));
        float swipe = Math.max(-30.0F, Math.min(30.0F, rawYawSwipe));
        SoccerPossessionState.KickAction action = SoccerPossessionState.KickAction.byId(actionId);
        Vec3d look = Vec3d.fromPolar(0.0F, rawYawDeg);
        ball.handleKickAction(player, action, charge, look.x, look.z, rawPitchDeg, swipe);
    }

    /** Lightweight S2C broadcast of player/maid soccer skeleton animation events. */
    public static void broadcastAnim(Entity actor, byte actionId, float intensity, byte footFlag) {
        if (actor == null || actor.getWorld() == null || actor.getWorld().isClient) {
            return;
        }
        int actorId = actor.getId();
        BallSportsServices.PLATFORM.sendToTracking(actor, actor instanceof ServerPlayerEntity ? actor.getUuid() : null, ANIM_CHANNEL, buf -> {
            buf.writeVarInt(actorId);
            buf.writeByte(actionId);
            buf.writeFloat(intensity);
            buf.writeByte(footFlag);
        });
    }

    public static void broadcastMotion(SoccerBallEntity ball) {
        Vec3d pos = ball.getPos();
        Vec3d vel = ball.getWorldVelocityMs();
        Vec3d spin = ball.getSpinRadPerSec();
        byte mode = ball.packedMode();
        int carrierId = ball.carrierEntityId();
        int revision = ball.motionRevision();
        int scoreRed = ball.scoreRed();
        int scoreBlue = ball.scoreBlue();
        int ballId = ball.getId();
        BallSportsServices.PLATFORM.sendToTracking(ball, null, MOTION_CHANNEL, buf -> {
            buf.writeVarInt(ballId);
            buf.writeVarInt(revision);
            buf.writeDouble(pos.x).writeDouble(pos.y).writeDouble(pos.z);
            buf.writeFloat((float) vel.x).writeFloat((float) vel.y).writeFloat((float) vel.z);
            buf.writeFloat((float) spin.x).writeFloat((float) spin.y).writeFloat((float) spin.z);
            buf.writeByte(mode);
            buf.writeVarInt(carrierId);
            buf.writeVarInt(scoreRed);
            buf.writeVarInt(scoreBlue);
        });
    }

    public static void broadcastNetHit(SoccerBallEntity ball, BlockPos goalPos,
                                       double localU, double localY, double localW, double impactSpeed) {
        BallSportsServices.PLATFORM.sendToTracking(ball, null, NET_HIT_CHANNEL, buf -> {
            buf.writeBlockPos(goalPos);
            buf.writeFloat((float) localU);
            buf.writeFloat((float) localY);
            buf.writeFloat((float) localW);
            buf.writeFloat((float) impactSpeed);
            buf.writeVarInt(ball.getId());
        });
    }

    public static void broadcastCloseupCancel(SoccerBallEntity ball) {
        BallSportsServices.PLATFORM.sendToTracking(ball, null, CLOSEUP_CHANNEL, buf -> {
            buf.writeVarInt(-1);
            buf.writeVarInt(ball.getId());
        });
    }

    public static void broadcastCloseup(Entity shooter, SoccerBallEntity ball, byte kickActionId,
                                        int predictedGoalTicks, double impactX, double impactY, double impactZ,
                                        double velX, double velY, double velZ, SoccerCloseupTrack track) {
        SoccerFieldSpec field = ball.fieldSpec();
        double kickerU = field.toLocalU(shooter.getX(), shooter.getZ());
        double kickerW = field.toLocalW(shooter.getX(), shooter.getZ());
        BallSportsServices.PLATFORM.sendToTracking(ball, shooter instanceof ServerPlayerEntity ? shooter.getUuid() : null, CLOSEUP_CHANNEL, buf -> {
            buf.writeVarInt(shooter.getId());
            buf.writeVarInt(ball.getId());
            buf.writeByte(kickActionId);
            buf.writeVarInt(predictedGoalTicks);
            buf.writeDouble(impactX).writeDouble(impactY).writeDouble(impactZ);
            buf.writeFloat((float) velX).writeFloat((float) velY).writeFloat((float) velZ);
            buf.writeVarInt(track.coreTicks);
            buf.writeVarInt(SoccerCloseupTrack.TAIL);
            buf.writeFloat((float) predictedGoalTicks / track.coreTicks);
            buf.writeDouble(kickerU).writeDouble(kickerW);
            for (double coordinate : track.points) buf.writeFloat((float) coordinate);
        });
    }

    /** Lightweight S2C broadcast syncing active soccer team entity IDs for pure client-side teammate glow & voice guards. */
    public static void broadcastRoster(SoccerBallEntity ball, boolean active,
                                       List<Integer> redEntityIds, List<Integer> blueEntityIds) {
        if (ball == null || ball.getWorld() == null || ball.getWorld().isClient) {
            return;
        }
        int ballId = ball.getId();
        int redCount = active && redEntityIds != null ? Math.min(16, redEntityIds.size()) : 0;
        int blueCount = active && blueEntityIds != null ? Math.min(16, blueEntityIds.size()) : 0;
        int[] redArr = new int[redCount];
        int[] blueArr = new int[blueCount];
        for (int i = 0; i < redCount; i++) redArr[i] = redEntityIds.get(i).intValue();
        for (int i = 0; i < blueCount; i++) blueArr[i] = blueEntityIds.get(i).intValue();
        BallSportsServices.PLATFORM.sendToTracking(ball, null, ROSTER_CHANNEL, buf -> {
            buf.writeVarInt(ballId);
            buf.writeBoolean(active);
            buf.writeVarInt(redArr.length);
            for (int i = 0; i < redArr.length; i++) buf.writeVarInt(redArr[i]);
            buf.writeVarInt(blueArr.length);
            for (int i = 0; i < blueArr.length; i++) buf.writeVarInt(blueArr[i]);
        });
    }

    /** S2C broadcast syncing pre-match coin toss + panoramic intro camera & countdown lock lifecycle. */
    public static void broadcastIntroCeremony(SoccerBallEntity ball, boolean active,
                                              SoccerFieldSpec spec, int kickoffTeam,
                                              int tossTicks, int countdownTicks) {
        if (ball == null || ball.getWorld() == null || ball.getWorld().isClient) {
            return;
        }
        final int ballId = ball.getId();
        final double ox = spec != null ? spec.originX : ball.getX();
        final double oy = spec != null ? spec.originY : ball.getY();
        final double oz = spec != null ? spec.originZ : ball.getZ();
        final boolean alongX = spec == null || spec.alongX;
        final float halfLen = spec != null ? (float) spec.halfLength : 22.0F;
        final float halfWid = spec != null ? (float) spec.halfWidth : 14.0F;
        final byte koTeam = (byte) kickoffTeam;
        BallSportsServices.PLATFORM.sendToTracking(ball, null, INTRO_CHANNEL, buf -> {
            buf.writeVarInt(ballId);
            buf.writeBoolean(active);
            if (active) {
                buf.writeDouble(ox).writeDouble(oy).writeDouble(oz);
                buf.writeBoolean(alongX);
                buf.writeFloat(halfLen).writeFloat(halfWid);
                buf.writeByte(koTeam);
                buf.writeVarInt(tossTicks);
                buf.writeVarInt(countdownTicks);
            }
        });
    }
}
