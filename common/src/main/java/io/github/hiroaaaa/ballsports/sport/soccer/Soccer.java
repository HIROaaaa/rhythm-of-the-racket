package io.github.hiroaaaa.ballsports.sport.soccer;

import io.github.hiroaaaa.ballsports.BallSportsMod;
import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;
import io.github.hiroaaaa.ballsports.core.registry.Registrar;
import io.github.hiroaaaa.ballsports.core.util.LoadedArea;
import io.github.hiroaaaa.ballsports.sport.soccer.block.SoccerGoalNetBlock;
import io.github.hiroaaaa.ballsports.sport.soccer.block.SoccerGoalNetBlockEntity;
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerFieldSpec;
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerPossessionState;
import io.github.hiroaaaa.ballsports.sport.soccer.entity.SoccerBallEntity;
import io.github.hiroaaaa.ballsports.sport.soccer.item.SoccerBallItem;
import io.github.hiroaaaa.ballsports.sport.soccer.item.SoccerPitchBuilderItem;
import net.minecraft.block.AbstractBlock;
import net.minecraft.block.Block;
import net.minecraft.block.entity.BlockEntityType;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.SpawnGroup;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;

import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Self-contained registration bootstrap for Soccer (Stage 1 + Stage 2).
 * Zero new core -> sport dependencies; optional maid AI plugs in strictly via SoccerMaidBridge.
 */
public final class Soccer {
    public static final Identifier ACTION_CHANNEL = BallSportsMod.id("soccer_action");
    public static final Identifier MOTION_CHANNEL = BallSportsMod.id("soccer_motion");
    public static final Identifier NET_HIT_CHANNEL = BallSportsMod.id("soccer_net_hit");

    /** Action byte sent on ACTION_CHANNEL when bare-handed RMB requests a pass or pressing call. */
    public static final byte ACTION_CONTEXT_CALL = 3;

    /** Soft-dependency bridge implemented exclusively by {@code compat-maid/soccer/}. */
    public interface SoccerMaidBridge {
        List<LivingEntity> activeMatchActors(ServerWorld world, SoccerBallEntity ball);
        int startMatch3v3(ServerWorld world, ServerPlayerEntity player, SoccerBallEntity ball,
                          SoccerFieldSpec spec, int durationSec);
        int startPenaltyShootout(ServerWorld world, ServerPlayerEntity player, SoccerBallEntity ball,
                                 SoccerFieldSpec spec, int rounds);
        void stopMatch(ServerWorld world, SoccerBallEntity ball);
        void onMatchGoal(ServerWorld world, SoccerBallEntity ball, int scoringTeam);
        void onMatchFinished(ServerWorld world, SoccerBallEntity ball, int winnerTeam);
        void onPlayerPass(ServerWorld world, ServerPlayerEntity passer, SoccerBallEntity ball);
        void onPlayerContextCall(ServerWorld world, ServerPlayerEntity player, SoccerBallEntity ball,
                                 boolean requestPass);
        void onBallRemoved(SoccerBallEntity ball);
        void onServerStopping();
        void tickMatch(ServerWorld world, SoccerBallEntity ball);
        String diagnostics(SoccerBallEntity ball);
    }

    public static Block GOAL_NET;
    public static BlockEntityType<SoccerGoalNetBlockEntity> GOAL_NET_TYPE;
    public static Item BALL_ITEM;
    public static Item PITCH_BUILDER;
    public static EntityType<SoccerBallEntity> BALL_ENTITY;

    private static volatile SoccerMaidBridge maidBridge;

    private static final Set<SoccerGoalNetBlockEntity> SERVER_GOALS = ConcurrentHashMap.newKeySet();
    private static final Set<SoccerGoalNetBlockEntity> CLIENT_GOALS = ConcurrentHashMap.newKeySet();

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
                        .nonOpaque()
                        .noCollision()),
                v -> GOAL_NET = v);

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
        SoccerCommands.register();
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

        BallSportsServices.PLATFORM.registerPlayerBlockBreakBefore((world, player, pos, state, blockEntity) -> {
            if (player == null) {
                return true;
            }
            if (isSoccerItem(player)) {
                return false;
            }
            // Protect turf/ground blocks when playing bare-handed on a pitch or right next to a free ball.
            if (player.getMainHandStack().isEmpty()) {
                SoccerBallEntity ball = findNearbyBall(player, 24.0);
                if (ball != null) {
                    if (ball.isFieldBound() && ball.fieldSpec().isInsidePitchOrGoals(
                            player.getX(), player.getY(), player.getZ(), 1.5)) {
                        return false;
                    }
                    if (!ball.isFieldBound() && ball.squaredDistanceTo(player) <= 4.5 * 4.5) {
                        return false;
                    }
                }
            }
            return true;
        });

        BallSportsServices.PLATFORM.registerServerPlayerDisconnect((server, player) -> {
            if (player == null || player.getWorld() == null) {
                return;
            }
            SoccerBallEntity ball = findNearbyBall(player, 64.0);
            if (ball != null) {
                ball.onPlayerDisconnect(player.getUuid());
            }
        });

        BallSportsServices.PLATFORM.registerServerStopping(server -> {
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
        if (!Float.isFinite(rawCharge) || !Float.isFinite(rawYawSwipe)
                || !Float.isFinite(rawPitchDeg) || !Float.isFinite(rawYawDeg)) {
            return;
        }
        net.minecraft.entity.Entity entity = entityId >= 0 ? player.getWorld().getEntityById(entityId) : null;
        SoccerBallEntity ball = entity instanceof SoccerBallEntity
                ? (SoccerBallEntity) entity
                : findNearbyBall(player, actionId == ACTION_CONTEXT_CALL ? 36.0 : 5.0);
        if (ball == null || !ball.isAlive() || ball.getWorld() != player.getWorld()) {
            return;
        }
        if (actionId == ACTION_CONTEXT_CALL) {
            if (ball.squaredDistanceTo(player) <= 40.0 * 40.0) {
                ball.handleContextCall(player);
            }
            return;
        }
        double distSq = ball.squaredDistanceTo(player);
        boolean isCarrier = player.getUuid().equals(ball.carrierUuid());
        if (!isCarrier && distSq > 4.2 * 4.2) {
            return;
        }
        float charge = Math.max(0.0F, Math.min(1.0F, rawCharge));
        float swipe = Math.max(-30.0F, Math.min(30.0F, rawYawSwipe));
        SoccerPossessionState.KickAction action = SoccerPossessionState.KickAction.byId(actionId);
        Vec3d look = Vec3d.fromPolar(0.0F, rawYawDeg);
        ball.handleKickAction(player, action, charge, look.x, look.z, rawPitchDeg, swipe);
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
        for (ServerPlayerEntity p : BallSportsServices.PLATFORM.trackingPlayers(ball)) {
            BallSportsServices.PLATFORM.sendToPlayer(p, MOTION_CHANNEL, buf -> {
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
    }

    public static void broadcastNetHit(SoccerBallEntity ball, BlockPos goalPos,
                                       double localU, double localY, double localW, double impactSpeed) {
        for (ServerPlayerEntity p : BallSportsServices.PLATFORM.trackingPlayers(ball)) {
            BallSportsServices.PLATFORM.sendToPlayer(p, NET_HIT_CHANNEL, buf -> {
                buf.writeBlockPos(goalPos);
                buf.writeFloat((float) localU);
                buf.writeFloat((float) localY);
                buf.writeFloat((float) localW);
                buf.writeFloat((float) impactSpeed);
            });
        }
    }
}
