package io.github.hiroaaaa.ballsports.sport.soccer.entity;

import io.github.hiroaaaa.ballsports.core.match.ScoreboardBlockEntity;
import io.github.hiroaaaa.ballsports.core.util.LoadedArea;
import io.github.hiroaaaa.ballsports.core.util.LoadedBlocks;
import io.github.hiroaaaa.ballsports.sport.soccer.Soccer;
import io.github.hiroaaaa.ballsports.sport.soccer.block.SoccerGoalNetBlockEntity;
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerAerial;
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerStamina;
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerFieldSpec;
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerFreeBallCollision;
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerCloseupTrack;
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerGoalPredictor;
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerMatchMode;
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerMatchRules;
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerPhysics;
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerPossessionState;
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerSpeedPolicy;
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerTrajectoryGuard;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.data.TrackedData;
import net.minecraft.entity.data.TrackedDataHandlerRegistry;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.particle.BlockStateParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.world.World;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Server-authoritative soccer ball entity supporting:
 * - Pitch-bound swept-sphere CCD physics (sandbox, 3v3 match, penalty shootout)
 * - Unbound off-field free ball local world-block collision (tiny swept AABB only)
 * - Discrete foot-touch dribbling with inertial cutback feel & crisp client snap
 * - Gimbal-lock-free quaternion rolling rotation
 */
public final class SoccerBallEntity extends Entity {
    private static final SoccerFieldSpec FREE_WORLD_FRAME = SoccerFieldSpec.standard(0.0, 0.0, 0.0, true);

    private static final TrackedData<Byte> SYNC_MODE =
            DataTracker.registerData(SoccerBallEntity.class, TrackedDataHandlerRegistry.BYTE);
    private static final TrackedData<Integer> CARRIER_ID =
            DataTracker.registerData(SoccerBallEntity.class, TrackedDataHandlerRegistry.INTEGER);
    private static final TrackedData<Integer> SCORE_RED =
            DataTracker.registerData(SoccerBallEntity.class, TrackedDataHandlerRegistry.INTEGER);
    private static final TrackedData<Integer> SCORE_BLUE =
            DataTracker.registerData(SoccerBallEntity.class, TrackedDataHandlerRegistry.INTEGER);
    private static final TrackedData<BlockPos> FIELD_ORIGIN =
            DataTracker.registerData(SoccerBallEntity.class, TrackedDataHandlerRegistry.BLOCK_POS);
    private static final TrackedData<Boolean> FIELD_ALONG_X =
            DataTracker.registerData(SoccerBallEntity.class, TrackedDataHandlerRegistry.BOOLEAN);
    private static final TrackedData<Boolean> FIELD_BOUND =
            DataTracker.registerData(SoccerBallEntity.class, TrackedDataHandlerRegistry.BOOLEAN);
    private static final TrackedData<Byte> FIELD_PRESET =
            DataTracker.registerData(SoccerBallEntity.class, TrackedDataHandlerRegistry.BYTE);
    private static final TrackedData<Integer> FIELD_DIMS =
            DataTracker.registerData(SoccerBallEntity.class, TrackedDataHandlerRegistry.INTEGER);
    private static final TrackedData<Byte> MATCH_MODE =
            DataTracker.registerData(SoccerBallEntity.class, TrackedDataHandlerRegistry.BYTE);
    private static final TrackedData<Integer> MATCH_META =
            DataTracker.registerData(SoccerBallEntity.class, TrackedDataHandlerRegistry.INTEGER);
    private static final TrackedData<Vector3f> SPIN =
            DataTracker.registerData(SoccerBallEntity.class, TrackedDataHandlerRegistry.VECTOR3F);

    private SoccerFieldSpec field = FREE_WORLD_FRAME;
    private boolean fieldBound;
    private BlockPos scoreboardPos;
    private boolean simInitialized;
    private final SoccerPhysics.BallState sim = new SoccerPhysics.BallState();
    private final SoccerPossessionState possession = new SoccerPossessionState();
    private final SoccerMatchRules rules = new SoccerMatchRules();
    private final SoccerMatchMode matchMode = new SoccerMatchMode();

    private int motionRevision = 1;
    private int clientMotionRevision;
    private int clientMotionGraceTicks;
    private Vec3d clientTrackedPos = Vec3d.ZERO;
    private boolean hasClientTrackedPos;
    private boolean clientSnapPending;
    private boolean clientGrounded = true;
    private Vec3d clientVelMs = Vec3d.ZERO;
    private Vec3d clientSpinRad = Vec3d.ZERO;

    private final Quaternionf prevSpinQuat = new Quaternionf();
    private final Quaternionf spinQuat = new Quaternionf();
    private final Quaternionf scratchDeltaQuat = new Quaternionf();
    private final SoccerPhysics.BallState scratchClientPred = new SoccerPhysics.BallState();
    private final SoccerPhysics.Scratch physicsScratch = new SoccerPhysics.Scratch();
    private final SoccerGoalPredictor.Scratch goalPredictorScratch = new SoccerGoalPredictor.Scratch();
    private final SoccerTrajectoryGuard.Scratch trajectoryGuardScratch = new SoccerTrajectoryGuard.Scratch();
    private final List<SoccerPhysics.Event> tickEvents = new ArrayList<SoccerPhysics.Event>(4);
    private final List<SoccerFreeBallCollision.ObstacleBox> scratchBoxes = new ArrayList<SoccerFreeBallCollision.ObstacleBox>(16);
    private final BlockPos.Mutable scratchBlockPos = new BlockPos.Mutable();

    private static final int CLOSEUP_COOLDOWN_TICKS = 28;
    public static final double GK_CATCH_MAX_SPEED_MS = SoccerGoalPredictor.GK_HOLD_MAX_CATCH_SPEED_MS;
    public static final int PLAYER_GK_DIVE_WINDOW_TICKS = 10;
    public static final double PLAYER_GK_DIVE_SAVE_RADIUS = 2.25;
    public static final double PLAYER_GK_DIVE_SAVE_HEIGHT = 2.35;
    /** Brief hard ball freeze after every center kickoff reset to prevent teleport-instant ball bumps. */
    public static final int KICKOFF_RESET_BALL_LOCK_TICKS = 6;

    /** Pure helper grading GK save outcome (controllable catch into GK_HOLD vs power parry wide/endline). */
    public static boolean shouldCatchIntoGkHold(double incomingSpeedMs) {
        return incomingSpeedMs <= GK_CATCH_MAX_SPEED_MS;
    }

    /** Pure helper computing safe parry deflection velocity (never rebounds softly onto own goal line). */
    public static void computeSafeParryVelocity(double ballW, double gkW, double outU,
                                                double incomingVu, double incomingVw, double[] outVuwY) {
        double sideSign = ballW >= gkW ? 1.0 : -1.0;
        double inSpd = Math.hypot(incomingVu, incomingVw);
        // Clear diagonally into the field, keeping the lateral component below the forward speed.
        outVuwY[0] = outU * (6.2 + Math.min(5.0, inSpd * 0.20));
        outVuwY[1] = sideSign * (4.6 + Math.min(2.0, inSpd * 0.08));
        outVuwY[2] = Math.max(2.4, Math.min(3.2, 2.2 + inSpd * 0.04));
    }

    /** Legacy visual clock. Authoritative physics always advances by one tick. */
    public static double computeBallSlowMoScale(int elapsedTicks, int coreTicks, int rampTicks, double coreScale) {
        int total = coreTicks + rampTicks;
        if (elapsedTicks < 0 || total <= 0 || elapsedTicks >= total) {
            return 1.0;
        }
        if (elapsedTicks < coreTicks) {
            return coreScale;
        }
        double t = Math.max(0.0, Math.min(1.0, (elapsedTicks - coreTicks) / (double) Math.max(1, rampTicks)));
        double smooth = t * t * (3.0 - 2.0 * t);
        return coreScale + (1.0 - coreScale) * smooth;
    }

    private static final class ActivePlayerDive {
        final UUID playerId;
        final int team;
        final double dirX;
        final double dirZ;
        int ticksElapsed;
        boolean saved;

        ActivePlayerDive(UUID playerId, int team, double dirX, double dirZ) {
            this.playerId = playerId;
            this.team = team;
            this.dirX = dirX;
            this.dirZ = dirZ;
        }
    }

    private final java.util.Map<UUID, ActivePlayerDive> activePlayerDives = new java.util.HashMap<UUID, ActivePlayerDive>();
    private final java.util.Map<UUID, Long> playerDiveCooldownUntil = new java.util.HashMap<UUID, Long>();
    private final java.util.Map<UUID, Vec3d> preMatchPlayerAnchors = new java.util.HashMap<UUID, Vec3d>();
    private final double[] parryScratch = new double[3];
    private int kickoffBallLockTicks;

    private int celebrationIndex;
    private double keeperRoll = 1;
    public double keeperRoll() { return keeperRoll; }

    private SoccerCloseupTrack closeup;
    private long lastCloseupTick = -1000L;
    private int clientCloseupTrailTicks;
    private int suppressTrailUntil;
    private Vec3d clientAuthoritativeVelMs = Vec3d.ZERO;
    private int lastTouchTeam = SoccerFieldSpec.TEAM_NONE;
    private boolean itemBacked = true;
    private int ticksSinceSync;
    private int rosterSyncTicks;
    private final java.util.Map<UUID, SoccerStamina> stamina = new java.util.HashMap<UUID, SoccerStamina>();

    public boolean tired(UUID id) {
        SoccerStamina state = stamina.get(id);
        return state != null && state.tired();
    }

    public void spendEffort(UUID id, float cost) {
        SoccerStamina state = stamina.get(id);
        if (state != null && matchMode.phase() == SoccerMatchMode.Phase.PLAYING) state.spend(cost);
    }

    private void tickStamina(ServerWorld world, List<UUID> roster) {
        for (UUID id : roster) {
            Entity actor = world.getEntity(id);
            if (!(actor instanceof LivingEntity) || !actor.isAlive() || actor.isSpectator()) continue;
            boolean player = actor instanceof ServerPlayerEntity;
            SoccerStamina state = stamina.computeIfAbsent(id, key -> new SoccerStamina());
            boolean live = matchMode.phase() == SoccerMatchMode.Phase.PLAYING;
            boolean running = !player || actor.isSprinting();
            state.tick(actor.getX(), actor.getZ(), live, running, id.equals(carrierUuid()));
            if (player) Soccer.syncStamina((ServerPlayerEntity) actor, getId(), state.percent(), state.tired(), age % 4 == 0);
        }
    }
    private int maidGuideTick = -1;
    private UUID guidedMaid;
    private boolean maidShield, maidSprint;
    private double previousCarrierU, previousCarrierW;
    private UUID previousCarrier;
    private int previousCarryTick = -1;
    private int penaltyFlightTicks;
    private final List<UUID> fallbackRedIds = new ArrayList<UUID>(5);
    private final List<UUID> fallbackBlueIds = new ArrayList<UUID>(5);
    private final java.util.Map<String, UUID> fallbackRedLineup = new java.util.LinkedHashMap<String, UUID>();
    private final java.util.Map<String, UUID> fallbackBlueLineup = new java.util.LinkedHashMap<String, UUID>();
    private final List<Integer> rosterRedScratch = new ArrayList<Integer>(6);
    private final List<Integer> rosterBlueScratch = new ArrayList<Integer>(6);
    private final double[] fallbackHoldScratch = new double[2];
    private final double[] outSpotScratch = new double[2];

    public SoccerBallEntity(EntityType<? extends SoccerBallEntity> type, World world) {
        super(type, world);
        this.setNoGravity(true);
    }

    @Override
    protected void initDataTracker() {
        dataTracker.startTracking(SYNC_MODE, (byte) 0);
        dataTracker.startTracking(CARRIER_ID, -1);
        dataTracker.startTracking(SCORE_RED, 0);
        dataTracker.startTracking(SCORE_BLUE, 0);
        dataTracker.startTracking(FIELD_ORIGIN, BlockPos.ORIGIN);
        dataTracker.startTracking(FIELD_ALONG_X, Boolean.TRUE);
        dataTracker.startTracking(FIELD_BOUND, Boolean.FALSE);
        dataTracker.startTracking(FIELD_PRESET, (byte) 0);
        dataTracker.startTracking(FIELD_DIMS, 0);
        dataTracker.startTracking(MATCH_MODE, (byte) 0);
        dataTracker.startTracking(MATCH_META, 0);
        dataTracker.startTracking(SPIN, new Vector3f());
    }

    @Override
    public boolean shouldRender(double squaredDistance) {
        return squaredDistance < 144.0 * 144.0;
    }

    @Override
    public boolean canHit() {
        return !isRemoved();
    }

    @Override
    public net.minecraft.util.ActionResult interact(PlayerEntity player, net.minecraft.util.Hand hand) {
        if (player == null || hand != net.minecraft.util.Hand.MAIN_HAND) {
            return net.minecraft.util.ActionResult.PASS;
        }
        if (!player.isSneaking()) {
            return net.minecraft.util.ActionResult.PASS;
        }
        if (getWorld().isClient) {
            return net.minecraft.util.ActionResult.SUCCESS;
        }
        if (isMatchActive()) {
            player.sendMessage(Text.translatable("message.ballsports.soccer.cannot_pickup_in_match")
                    .formatted(Formatting.YELLOW), true);
            return net.minecraft.util.ActionResult.CONSUME;
        }
        ServerWorld sw = (ServerWorld) getWorld();
        sw.playSound(null, getX(), getY(), getZ(),
                SoundEvents.ENTITY_ITEM_PICKUP, SoundCategory.PLAYERS, 0.45F, 1.15F);
        if (this.itemBacked) {
            Soccer.giveItemOrDrop(player, new net.minecraft.item.ItemStack(Soccer.BALL_ITEM, 1));
        }
        player.sendMessage(Text.translatable("message.ballsports.soccer.ball_picked_up")
                .formatted(Formatting.GREEN), true);
        discard();
        return net.minecraft.util.ActionResult.CONSUME;
    }

    public boolean isItemBacked() {
        return this.itemBacked;
    }

    public void setItemBacked(boolean itemBacked) {
        this.itemBacked = itemBacked;
    }

    public boolean isMatchActive() {
        if (getWorld().isClient) {
            if (matchModeId() == 0) {
                return false;
            }
            SoccerMatchMode.Phase p = SoccerMatchMode.unpackPhase(matchHudMeta());
            return p != SoccerMatchMode.Phase.IDLE && p != SoccerMatchMode.Phase.FINISHED;
        }
        return matchMode.isActive();
    }

    public BlockPos scoreboardPos() {
        return scoreboardPos;
    }

    public void bindScoreboard(BlockPos pos) {
        this.scoreboardPos = pos != null ? pos.toImmutable() : null;
    }

    public boolean isFieldBound() {
        return getWorld().isClient ? dataTracker.get(FIELD_BOUND) : fieldBound;
    }

    public byte matchModeId() {
        return getWorld().isClient ? dataTracker.get(MATCH_MODE) : matchMode.mode().id;
    }

    public int matchHudMeta() {
        return getWorld().isClient ? dataTracker.get(MATCH_META) : matchMode.packHudMeta();
    }

    public SoccerMatchMode matchMode() {
        return matchMode;
    }

    public SoccerPossessionState possession() {
        return possession;
    }

    public double simU() { return sim.u; }
    public double simY() { return sim.y; }
    public double simW() { return sim.w; }
    public double simVu() { return sim.vu; }
    public double simVy() { return sim.vy; }
    public double simVw() { return sim.vw; }
    public boolean simOnGround() { return sim.onGround; }
    public SoccerPossessionState.State possessionState() { return possession.state(); }
    public UUID lastKickerUuid() { return possession.lastKickerId(); }

    public SoccerFieldSpec fieldSpec() {
        if (getWorld().isClient) {
            boolean bound = dataTracker.get(FIELD_BOUND);
            if (!bound) {
                field = FREE_WORLD_FRAME;
                fieldBound = false;
                return field;
            }
            BlockPos bp = dataTracker.get(FIELD_ORIGIN);
            SoccerFieldSpec.Preset preset = SoccerFieldSpec.Preset.byId(dataTracker.get(FIELD_PRESET));
            boolean ax = dataTracker.get(FIELD_ALONG_X);
            int packedDims = dataTracker.get(FIELD_DIMS);
            int customL = (packedDims >>> 8) & 0xFF;
            int customW = packedDims & 0xFF;
            boolean hasCustom = customL >= SoccerFieldSpec.CUSTOM_MIN_LENGTH && customW >= SoccerFieldSpec.CUSTOM_MIN_WIDTH;
            double expectedL = hasCustom ? customL : preset.length;
            double expectedW = hasCustom ? customW : preset.width;
            if (!fieldBound || field.alongX != ax
                    || Math.abs(field.length - expectedL) > 0.05
                    || Math.abs(field.width - expectedW) > 0.05
                    || !bp.equals(BlockPos.ofFloored(field.originX, field.originY, field.originZ))) {
                field = hasCustom
                        ? SoccerFieldSpec.custom(bp.getX() + 0.5, bp.getY(), bp.getZ() + 0.5, ax, customL, customW)
                        : SoccerFieldSpec.forPreset(preset, bp.getX() + 0.5, bp.getY(), bp.getZ() + 0.5, ax);
                fieldBound = true;
            }
        }
        return field;
    }

    public void bindField(SoccerFieldSpec spec) {
        if (spec == null) {
            bindFreeWorld();
            return;
        }
        boolean wasFree = !this.fieldBound;
        double wx = getX();
        double wy = getY();
        double wz = getZ();
        double wvx = wasFree ? sim.vu : field.vecToWorldX(sim.vu, sim.vw);
        double wvz = wasFree ? sim.vw : field.vecToWorldZ(sim.vu, sim.vw);
        this.field = spec;
        this.fieldBound = true;
        if (wasFree) {
            sim.setPosition(spec.toLocalU(wx, wz), Math.max(spec.ballRadius, spec.toLocalY(wy + spec.ballRadius)), spec.toLocalW(wx, wz));
            sim.setVelocity(spec.vecToLocalU(wvx, wvz), sim.vy, spec.vecToLocalW(wvx, wvz));
        }
        if (!getWorld().isClient) {
            BlockPos originPos = BlockPos.ofFloored(spec.originX, spec.originY, spec.originZ);
            SoccerFieldSpec.Preset p = spec.preset();
            boolean isCustom = Math.abs(spec.length - p.length) > 0.5 || Math.abs(spec.width - p.width) > 0.5;
            int packedDims = isCustom
                    ? ((((int) Math.round(spec.length)) & 0xFF) << 8) | (((int) Math.round(spec.width)) & 0xFF)
                    : 0;
            dataTracker.set(FIELD_ORIGIN, originPos);
            dataTracker.set(FIELD_ALONG_X, spec.alongX);
            dataTracker.set(FIELD_BOUND, Boolean.TRUE);
            dataTracker.set(FIELD_PRESET, (byte) p.id);
            dataTracker.set(FIELD_DIMS, packedDims);
        }
    }

    public void bindFreeWorld() {
        this.field = FREE_WORLD_FRAME;
        this.fieldBound = false;
        this.scoreboardPos = null;
        this.matchMode.resetToSandbox();
        if (!getWorld().isClient) {
            dataTracker.set(FIELD_BOUND, Boolean.FALSE);
            dataTracker.set(FIELD_ORIGIN, BlockPos.ORIGIN);
            dataTracker.set(FIELD_PRESET, (byte) 0);
            dataTracker.set(FIELD_DIMS, 0);
            dataTracker.set(MATCH_MODE, (byte) 0);
            dataTracker.set(MATCH_META, 0);
        }
    }

    public void syncSimFromEntityPos() {
        double r = field.ballRadius;
        if (fieldBound) {
            sim.setPosition(field.toLocalU(getX(), getZ()),
                    Math.max(r, field.toLocalY(getY() + r)),
                    field.toLocalW(getX(), getZ()));
        } else {
            sim.setPosition(getX(), getY() + r, getZ());
        }
        sim.setVelocity(0.0, 0.0, 0.0);
        sim.setSpin(0.0, 0.0, 0.0);
        sim.onGround = false;
        sim.inNet = false;
        sim.scoringTeam = SoccerFieldSpec.TEAM_NONE;
        simInitialized = true;
    }

    public byte packedMode() { return getWorld().isClient ? dataTracker.get(SYNC_MODE) : possession.packedSyncMode(); }
    public int scoreRed() {
        if (getWorld().isClient) {
            return dataTracker.get(SCORE_RED);
        }
        return matchMode.mode() == SoccerMatchMode.Mode.SANDBOX ? rules.scoreRed() : matchMode.scoreRed();
    }
    public int scoreBlue() {
        if (getWorld().isClient) {
            return dataTracker.get(SCORE_BLUE);
        }
        return matchMode.mode() == SoccerMatchMode.Mode.SANDBOX ? rules.scoreBlue() : matchMode.scoreBlue();
    }
    public int motionRevision() { return motionRevision; }
    public UUID carrierUuid() { return possession.carrierId(); }
    public boolean isGoalLocked() {
        if (getWorld().isClient) {
            return packedMode() == 4;
        }
        return rules.isGoalLocked()
                || matchMode.phase() == SoccerMatchMode.Phase.GOAL_LOCK
                || packedMode() == 4;
    }

    public int carrierEntityId() {
        if (getWorld().isClient) {
            return dataTracker.get(CARRIER_ID);
        }
        UUID id = possession.carrierId();
        if (id == null) return -1;
        Entity e = getWorld() instanceof ServerWorld ? ((ServerWorld) getWorld()).getEntity(id) : null;
        return e == null ? -1 : e.getId();
    }

    public Vec3d getWorldVelocityMs() {
        if (getWorld().isClient) {
            return clientVelMs;
        }
        if (!fieldBound) {
            return new Vec3d(sim.vu, sim.vy, sim.vw);
        }
        return new Vec3d(
                field.vecToWorldX(sim.vu, sim.vw),
                sim.vy,
                field.vecToWorldZ(sim.vu, sim.vw));
    }

    public Vec3d getSpinRadPerSec() {
        if (getWorld().isClient) {
            return clientSpinRad;
        }
        if (!fieldBound) {
            return new Vec3d(sim.wu, sim.wy, sim.ww);
        }
        return new Vec3d(
                field.vecToWorldX(sim.wu, sim.ww),
                sim.wy,
                field.vecToWorldZ(sim.wu, sim.ww));
    }

    public void markClientCloseupShot(int durationTicks) {
        this.clientCloseupTrailTicks = Math.max(this.clientCloseupTrailTicks, Math.max(8, Math.min(45, durationTicks)));
    }

    public void suppressLiveTrail(int ticks) {
        suppressTrailUntil = age + ticks;
    }

    public void clearClientCloseupTrail() {
        suppressTrailUntil = 0;
        this.clientCloseupTrailTicks = 0;
    }

    public Quaternionf interpolatedSpin(float partialTick, Quaternionf out) {
        return prevSpinQuat.slerp(spinQuat, Math.max(0.0F, Math.min(1.0F, partialTick)), out);
    }

    public boolean isCenterKickoffBallLocked() {
        return fieldBound && (matchMode.isPreMatchIntro() || kickoffBallLockTicks > 0);
    }

    public void registerIntroAnchor(UUID playerId, double wx, double wy, double wz) {
        if (playerId != null && matchMode.isPreMatchIntro()) {
            preMatchPlayerAnchors.put(playerId, new Vec3d(wx, wy, wz));
        }
    }

    public void clearIntroAnchor(UUID playerId) {
        if (playerId != null) {
            preMatchPlayerAnchors.remove(playerId);
        }
    }

    public void clearAllIntroAnchors() {
        preMatchPlayerAnchors.clear();
    }

    public void broadcastIntroCeremony(boolean active) {
        if (getWorld() == null || getWorld().isClient) {
            return;
        }
        Soccer.broadcastIntroCeremony(this, active, fieldBound ? field : null,
                matchMode.kickoffTeam(), SoccerMatchMode.INTRO_TOSS_TICKS, SoccerMatchMode.INTRO_COUNTDOWN_TICKS);
    }

    public void resetToCenter() {
        flights.clear();
        cancelCloseup();
        activePlayerDives.clear();
        rules.clearGoalLock();
        possession.reset(age);
        rules.placeAtCenter(sim, field);
        kickoffBallLockTicks = matchMode.mode().isTeamMatch() ? KICKOFF_RESET_BALL_LOCK_TICKS : 0;
        simInitialized = true;
        syncEntityFromSim(true);
    }

    public void resetToPenaltySpot(int defendingGoalSide, boolean clearScores) {
        flights.clear();
        cancelCloseup();
        activePlayerDives.clear();
        if (clearScores) {
            rules.resetScores();
        } else {
            rules.clearGoalLock();
        }
        possession.reset(age);
        penaltyFlightTicks = 0;
        kickoffBallLockTicks = 0;
        preMatchPlayerAnchors.clear();
        rules.placeAtPenaltySpot(sim, field, defendingGoalSide);
        simInitialized = true;
        syncEntityFromSim(true);
    }

    public void bindRosters(List<UUID> redIds, List<UUID> blueIds) {
        bindRosters(redIds, blueIds, null, null);
    }

    public void bindRosters(List<UUID> redIds, List<UUID> blueIds,
                            java.util.Map<String, UUID> redLineup,
                            java.util.Map<String, UUID> blueLineup) {
        fallbackRedIds.clear();
        fallbackBlueIds.clear();
        fallbackRedLineup.clear();
        fallbackBlueLineup.clear();
        if (redIds != null) fallbackRedIds.addAll(redIds);
        if (blueIds != null) fallbackBlueIds.addAll(blueIds);
        if (redLineup != null) fallbackRedLineup.putAll(redLineup);
        if (blueLineup != null) fallbackBlueLineup.putAll(blueLineup);
    }

    public void teleportFallbackPlayersToKickoff(ServerWorld sw, int kickoffTeam) {
        if (sw == null || !fieldBound || sw.getServer() == null) {
            return;
        }
        preMatchPlayerAnchors.clear();
        teleportTeamPlayersKickoff(sw, fallbackRedIds, fallbackRedLineup, SoccerFieldSpec.TEAM_RED,
                kickoffTeam == SoccerFieldSpec.TEAM_RED);
        teleportTeamPlayersKickoff(sw, fallbackBlueIds, fallbackBlueLineup, SoccerFieldSpec.TEAM_BLUE,
                kickoffTeam == SoccerFieldSpec.TEAM_BLUE);
    }

    private static List<UUID> livePlayers(ServerWorld sw, List<UUID> ids) {
        List<UUID> live = new ArrayList<>(ids.size());
        for (UUID id : ids) {
            ServerPlayerEntity player = sw.getServer().getPlayerManager().getPlayer(id);
            if (player != null && player.getWorld() == sw && player.isAlive() && !player.isSpectator()) {
                live.add(id);
            }
        }
        return live;
    }

    private void teleportTeamPlayersKickoff(ServerWorld sw, List<UUID> ids,
                                            java.util.Map<String, UUID> lineup,
                                            int team, boolean isKickoffTeam) {
        ids = livePlayers(sw, ids);
        java.util.Map<UUID, Integer> roles = SoccerFieldSpec.playerKickoffRoles(
                ids, lineup, matchMode.mode() == SoccerMatchMode.Mode.MATCH_5V5);
        UUID takerId = null;
        if (isKickoffTeam) {
            int bestPrio = 99;
            for (int i = 0; i < ids.size(); i++) {
                UUID uid = ids.get(i);
                int rk = roles.get(uid);
                int prio = (rk == SoccerFieldSpec.ROLE_FW || rk == SoccerFieldSpec.ROLE_LFW) ? 0
                        : ((rk == SoccerFieldSpec.ROLE_LMF || rk == SoccerFieldSpec.ROLE_RMF || rk == SoccerFieldSpec.ROLE_MF) ? 1
                        : (rk == SoccerFieldSpec.ROLE_GK ? 3 : 2));
                if (prio < bestPrio) {
                    bestPrio = prio;
                    takerId = uid;
                }
            }
        }
        for (int i = 0; i < ids.size(); i++) {
            UUID uid = ids.get(i);
            ServerPlayerEntity p = sw.getServer().getPlayerManager().getPlayer(uid);
            if (p == null || p.getWorld() != sw || !p.isAlive() || p.isSpectator()) continue;
            boolean taker = isKickoffTeam && uid.equals(takerId);
            int roleKind = roles.get(uid);
            SoccerFieldSpec.FormationPoint fp = field.computeKickoffSlot(team, roleKind, i, taker);
            double wx = field.toWorldX(fp.u, fp.w);
            double wy = field.originY + 0.05;
            double wz = field.toWorldZ(fp.u, fp.w);
            double lx = field.toWorldX(fp.lookU, fp.lookW);
            double lz = field.toWorldZ(fp.lookU, fp.lookW);
            float yaw = (float) (net.minecraft.util.math.MathHelper.atan2(lz - wz, lx - wx) * 57.29577951308232) - 90.0F;
            p.setVelocity(Vec3d.ZERO);
            p.fallDistance = 0.0F;
            p.velocityModified = true;
            p.networkHandler.requestTeleport(wx, wy, wz, yaw, 0.0F);
            registerIntroAnchor(uid, wx, wy, wz);
        }
    }

    public void teleportFallbackPlayersToPenalty(ServerWorld sw) {
        if (sw == null || !fieldBound || sw.getServer() == null) {
            return;
        }
        int turnTeam = matchMode.currentTurnTeam();
        int defSide = matchMode.currentPenaltyDefendingGoalSide();
        List<UUID> kickList = turnTeam == SoccerFieldSpec.TEAM_RED ? fallbackRedIds : fallbackBlueIds;
        List<UUID> defList = turnTeam == SoccerFieldSpec.TEAM_RED ? fallbackBlueIds : fallbackRedIds;
        java.util.Map<String, UUID> kickLineup = turnTeam == SoccerFieldSpec.TEAM_RED ? fallbackRedLineup : fallbackBlueLineup;
        java.util.Map<String, UUID> defLineup = turnTeam == SoccerFieldSpec.TEAM_RED ? fallbackBlueLineup : fallbackRedLineup;
        kickList = livePlayers(sw, kickList);
        defList = livePlayers(sw, defList);
        UUID chosenKicker = SoccerFieldSpec.playerPenaltyRole(kickList, kickLineup, false);
        UUID chosenGk = SoccerFieldSpec.playerPenaltyRole(defList, defLineup, true);
        matchMode.setPenaltyParticipants(chosenKicker, chosenGk);

        int specIdx = 0;
        for (int i = 0; i < kickList.size(); i++) {
            UUID uid = kickList.get(i);
            ServerPlayerEntity p = sw.getServer().getPlayerManager().getPlayer(uid);
            if (p == null || p.getWorld() != sw || !p.isAlive() || p.isSpectator()) continue;
            boolean isKicker = uid.equals(chosenKicker);
            SoccerFieldSpec.FormationPoint fp = field.computePenaltySlot(defSide, isKicker, false, isKicker ? 0 : specIdx++);
            double wx = field.toWorldX(fp.u, fp.w);
            double wz = field.toWorldZ(fp.u, fp.w);
            float yaw = (float) (net.minecraft.util.math.MathHelper.atan2(
                    field.toWorldZ(fp.lookU, fp.lookW) - wz, field.toWorldX(fp.lookU, fp.lookW) - wx) * 57.29577951308232) - 90.0F;
            p.setVelocity(Vec3d.ZERO);
            p.fallDistance = 0.0F;
            p.velocityModified = true;
            p.networkHandler.requestTeleport(wx, field.originY + 0.05, wz, yaw, 0.0F);
        }
        for (int i = 0; i < defList.size(); i++) {
            UUID uid = defList.get(i);
            ServerPlayerEntity p = sw.getServer().getPlayerManager().getPlayer(uid);
            if (p == null || p.getWorld() != sw || !p.isAlive() || p.isSpectator()) continue;
            boolean isGk = uid.equals(chosenGk);
            SoccerFieldSpec.FormationPoint fp = field.computePenaltySlot(defSide, false, isGk, isGk ? 0 : specIdx++);
            double wx = field.toWorldX(fp.u, fp.w);
            double wz = field.toWorldZ(fp.u, fp.w);
            float yaw = (float) (net.minecraft.util.math.MathHelper.atan2(
                    field.toWorldZ(fp.lookU, fp.lookW) - wz, field.toWorldX(fp.lookU, fp.lookW) - wx) * 57.29577951308232) - 90.0F;
            p.setVelocity(Vec3d.ZERO);
            p.fallDistance = 0.0F;
            p.velocityModified = true;
            p.networkHandler.requestTeleport(wx, field.originY + 0.05, wz, yaw, 0.0F);
        }
    }

    private int fallbackTeamOf(UUID actorId) {
        if (actorId == null) return SoccerFieldSpec.TEAM_NONE;
        if (fallbackRedIds.contains(actorId)) return SoccerFieldSpec.TEAM_RED;
        if (fallbackBlueIds.contains(actorId)) return SoccerFieldSpec.TEAM_BLUE;
        return SoccerFieldSpec.TEAM_NONE;
    }

    public void startMatch3v3(int durationSeconds) {
        if (!fieldBound) {
            bindField(SoccerFieldSpec.standard(getX(), getY(), getZ(), true));
        }
        rules.resetScores();
        int coinWinner = this.random.nextBoolean() ? SoccerFieldSpec.TEAM_RED : SoccerFieldSpec.TEAM_BLUE;
        stamina.clear();
        matchMode.startTeamMatch(SoccerMatchMode.Mode.MATCH_3V3, durationSeconds, coinWinner);
        resetToCenter();
        playIntroCoinTossSound();
    }

    public void startMatch5v5(int durationSeconds) {
        if (!fieldBound) {
            bindField(SoccerFieldSpec.standard5v5(getX(), getY(), getZ(), true));
        }
        rules.resetScores();
        int coinWinner = this.random.nextBoolean() ? SoccerFieldSpec.TEAM_RED : SoccerFieldSpec.TEAM_BLUE;
        stamina.clear();
        matchMode.startTeamMatch(SoccerMatchMode.Mode.MATCH_5V5, durationSeconds, coinWinner);
        resetToCenter();
        playIntroCoinTossSound();
    }

    private void playIntroCoinTossSound() {
        if (getWorld() instanceof ServerWorld) {
            ServerWorld sw = (ServerWorld) getWorld();
            sw.playSound(null, getX(), getY(), getZ(),
                    SoundEvents.BLOCK_CHAIN_HIT, SoundCategory.PLAYERS, 0.42F, 1.65F);
            sw.playSound(null, getX(), getY(), getZ(),
                    SoundEvents.BLOCK_NOTE_BLOCK_CHIME.value(), SoundCategory.PLAYERS, 0.40F, 1.35F);
        }
    }

    public void startPenaltyShootout(int rounds) {
        if (!fieldBound) {
            bindField(SoccerFieldSpec.standard(getX(), getY(), getZ(), true));
        }
        rules.resetScores();
        matchMode.startPenaltyShootout(rounds);
        resetToPenaltySpot(matchMode.currentPenaltyDefendingGoalSide(), false);
    }

    public void stopMatchMode() {
        cancelCloseup();
        activePlayerDives.clear();
        preMatchPlayerAnchors.clear();
        kickoffBallLockTicks = 0;
        if (getWorld() instanceof ServerWorld && fieldBound) {
            Soccer.revokeMatchSpeedInPitch((ServerWorld) getWorld(), field);
        }
        matchMode.resetToSandbox();
        rules.resetScores();
        fallbackRedIds.clear();
        fallbackBlueIds.clear();
        fallbackRedLineup.clear();
        fallbackBlueLineup.clear();
        penaltyFlightTicks = 0;
        if (fieldBound) {
            resetToCenter();
        } else {
            pushTrackedState(true);
        }
        broadcastActiveRoster(false);
        broadcastIntroCeremony(false);
    }

    public void placeAtSpot(double localU, double localW) {
        if (!fieldBound) {
            return;
        }
        sim.setPosition(localU, field.ballRadius, localW);
        sim.setVelocity(0.0, 0.0, 0.0);
        sim.setSpin(0.0, 0.0, 0.0);
        sim.onGround = true;
        sim.inNet = false;
        sim.scoringTeam = SoccerFieldSpec.TEAM_NONE;
        possession.reset(age);
        simInitialized = true;
        syncEntityFromSim(true);
    }

    public void broadcastActiveRoster(boolean active) {
        if (getWorld() == null || getWorld().isClient) {
            return;
        }
        if (!active) {
            Soccer.broadcastRoster(this, false, null, null);
            return;
        }
        ServerWorld sw = (ServerWorld) getWorld();
        rosterRedScratch.clear();
        rosterBlueScratch.clear();
        Soccer.SoccerMaidBridge bridge = Soccer.maidBridge();
        if (bridge != null) {
            bridge.collectRosterEntityIds(sw, this, rosterRedScratch, rosterBlueScratch);
        }
        if (rosterRedScratch.isEmpty() && rosterBlueScratch.isEmpty() && sw.getServer() != null) {
            for (int i = 0; i < fallbackRedIds.size(); i++) {
                Entity e = sw.getServer().getPlayerManager().getPlayer(fallbackRedIds.get(i));
                if (e == null) e = sw.getEntity(fallbackRedIds.get(i));
                if (e != null && e.getWorld() == sw && e.isAlive() && !e.isSpectator()) {
                    rosterRedScratch.add(Integer.valueOf(e.getId()));
                }
            }
            for (int i = 0; i < fallbackBlueIds.size(); i++) {
                Entity e = sw.getServer().getPlayerManager().getPlayer(fallbackBlueIds.get(i));
                if (e == null) e = sw.getEntity(fallbackBlueIds.get(i));
                if (e != null && e.getWorld() == sw && e.isAlive() && !e.isSpectator()) {
                    rosterBlueScratch.add(Integer.valueOf(e.getId()));
                }
            }
        }
        Soccer.broadcastRoster(this, true, rosterRedScratch, rosterBlueScratch);
    }

    public void teleportFallbackPlayersToSetPiece(ServerWorld sw) {
        if (!fieldBound || sw == null || sw.getServer() == null) {
            return;
        }
        int rTeam = matchMode.restartTeam();
        int rTypeId = matchMode.restartType().id;
        double bu = matchMode.restartSpotU();
        double bw = matchMode.restartSpotW();
        int endSide = matchMode.restartEndSide();
        List<UUID> takerList = rTeam == SoccerFieldSpec.TEAM_RED ? fallbackRedIds : fallbackBlueIds;
        List<UUID> oppList = rTeam == SoccerFieldSpec.TEAM_RED ? fallbackBlueIds : fallbackRedIds;
        int oppTeam = -rTeam;
        boolean takerPlaced = false;
        for (int i = 0; i < takerList.size(); i++) {
            ServerPlayerEntity p = sw.getServer().getPlayerManager().getPlayer(takerList.get(i));
            if (p == null || p.getWorld() != sw || !p.isAlive() || p.isSpectator()) continue;
            if (!takerPlaced) {
                takerPlaced = true;
                SoccerFieldSpec.FormationPoint fp = field.computeSetPieceTakerSlot(rTypeId, bu, bw, endSide);
                double wx = field.toWorldX(fp.u, fp.w);
                double wz = field.toWorldZ(fp.u, fp.w);
                float yaw = (float) (net.minecraft.util.math.MathHelper.atan2(
                        field.toWorldZ(fp.lookU, fp.lookW) - wz, field.toWorldX(fp.lookU, fp.lookW) - wx) * 57.29577951308232) - 90.0F;
                p.setVelocity(Vec3d.ZERO);
                p.velocityModified = true;
                p.networkHandler.requestTeleport(wx, field.originY + 0.05, wz, yaw, 0.0F);
            }
        }
        for (int i = 0; i < oppList.size(); i++) {
            ServerPlayerEntity p = sw.getServer().getPlayerManager().getPlayer(oppList.get(i));
            if (p == null || p.getWorld() != sw || !p.isAlive() || p.isSpectator()) continue;
            double pu = field.toLocalU(p.getX(), p.getZ());
            double pw = field.toLocalW(p.getX(), p.getZ());
            if (field.isEncroachingSetPiece(pu, pw, oppTeam, rTeam, rTypeId, bu, bw, endSide)) {
                field.clampOutsideSetPiece(pu, pw, rTypeId, bu, bw, endSide, fallbackHoldScratch);
                p.setVelocity(Vec3d.ZERO);
                p.velocityModified = true;
                p.networkHandler.requestTeleport(
                        field.toWorldX(fallbackHoldScratch[0], fallbackHoldScratch[1]),
                        field.originY + 0.05,
                        field.toWorldZ(fallbackHoldScratch[0], fallbackHoldScratch[1]),
                        p.getYaw(), p.getPitch());
            }
        }
    }

    public void onPlayerDisconnect(UUID uuid) {
        preMatchPlayerAnchors.remove(uuid);
        possession.releaseIfCarrier(uuid, age);
        pushTrackedState(false);
    }

    @Override
    public void remove(RemovalReason reason) {
        if (!getWorld().isClient) {
            cancelCloseup();
            preMatchPlayerAnchors.clear();
            kickoffBallLockTicks = 0;
            broadcastActiveRoster(false);
            broadcastIntroCeremony(false);
            Soccer.SoccerMaidBridge bridge = Soccer.maidBridge();
            if (bridge != null) {
                bridge.onBallRemoved(this);
            }
        }
        super.remove(reason);
    }

    public void handleContextCall(ServerPlayerEntity player) {
        if (getWorld().isClient || player == null || !matchMode.mode().isTeamMatch() || matchMode.isPreMatchIntro()) {
            return;
        }
        Soccer.SoccerMaidBridge bridge = Soccer.maidBridge();
        if (bridge == null) {
            return;
        }
        UUID carrierId = possession.carrierId();
        boolean requestPass = carrierId != null && !carrierId.equals(player.getUuid());
        if (requestPass) {
            // Also hint visually with arm swing for raising hand to call for the ball.
            player.swingHand(net.minecraft.util.Hand.MAIN_HAND, true);
        }
        bridge.onPlayerContextCall((ServerWorld) getWorld(), player, this, requestPass);
    }

    public void handlePlayerTackle(ServerPlayerEntity player, double lookWorldX, double lookWorldZ) {
        if (getWorld().isClient || player == null || isGoalLocked()) {
            return;
        }
        ServerWorld sw = (ServerWorld) getWorld();
        if (matchMode.mode() == SoccerMatchMode.Mode.PENALTY_SHOOTOUT || isContactBlocked(sw, player.getUuid())) {
            return;
        }
        UUID prevCarrier = possession.carrierId();
        if (sameTeam(sw, player.getUuid(), prevCarrier)) return;
        Soccer.markPlayerSoccerActive(player.getUuid(), SoccerSpeedPolicy.DRIBBLE_ACTIVE_GRACE_TICKS);
        spendEffort(player.getUuid(), 6);
        Soccer.broadcastAnim(player, Soccer.ANIM_TACKLE_LUNGE, 0.92F, (byte) 0);
        // Subtle standing lunge step along look vector on ground.
        double dirLen = Math.hypot(lookWorldX, lookWorldZ);
        if (dirLen > 1.0e-4 && player.isOnGround()) {
            player.addVelocity((lookWorldX / dirLen) * 0.22, 0.0, (lookWorldZ / dirLen) * 0.22);
            player.velocityModified = true;
        }
        double pu = fieldBound ? field.toLocalU(player.getX(), player.getZ()) : player.getX();
        double pw = fieldBound ? field.toLocalW(player.getX(), player.getZ()) : player.getZ();
        Vec3d pv = player.getVelocity().multiply(20.0);
        double pvu = fieldBound ? field.vecToLocalU(pv.x, pv.z) : pv.x;
        double pvw = fieldBound ? field.vecToLocalW(pv.x, pv.z) : pv.z;
        double lu = fieldBound ? field.vecToLocalU(lookWorldX, lookWorldZ) : lookWorldX;
        double lw = fieldBound ? field.vecToLocalW(lookWorldX, lookWorldZ) : lookWorldZ;
        double localY = fieldBound ? sim.y : (sim.y - player.getY());
        Entity carrierEnt = prevCarrier != null ? sw.getEntity(prevCarrier) : null;
        boolean carrierSneaking = carrierEnt != null && carrierEnt.isSneaking();

        if (fieldBound && carrierEnt instanceof LivingEntity && !(carrierEnt instanceof PlayerEntity)
                && possession.state() == SoccerPossessionState.State.CONTROLLED) {
            double cu = field.toLocalU(carrierEnt.getX(), carrierEnt.getZ());
            double cw = field.toLocalW(carrierEnt.getX(), carrierEnt.getZ());
            Soccer.SoccerMaidBridge bridge = Soccer.maidBridge();
            int tier = bridge == null ? 1 : bridge.matchDifficulty(sw, this);
            carrierSneaking |= possession.dribbleMode() == SoccerPossessionState.DribbleMode.SHIELD
                    || (prevCarrier.equals(guidedMaid) && age - maidGuideTick <= 1 && maidShield);
            if (SoccerPossessionState.maidCoversBall(pu - cu, pw - cw, sim.u - cu, sim.w - cw,
                    carrierSneaking, tier)) return;
        }

        SoccerPossessionState.TackleOutcome outcome = possession.tryPlayerTackle(
                player.getUuid(), pu, pw, pvu, pvw, lu, lw, localY, carrierSneaking, sim, age);
        if (outcome == SoccerPossessionState.TackleOutcome.CLEAN_STEAL
                || outcome == SoccerPossessionState.TackleOutcome.POKE_LOOSE) {
            recordActorTouch(sw, player.getUuid());
            sw.playSound(null, getX(), getY(), getZ(),
                    SoundEvents.ENTITY_PLAYER_ATTACK_SWEEP, SoundCategory.PLAYERS, 0.34F, 1.18F);
            sw.playSound(null, getX(), getY(), getZ(),
                    SoundEvents.BLOCK_WOOL_HIT, SoundCategory.PLAYERS, 0.42F, 1.05F);
            sw.spawnParticles(ParticleTypes.SWEEP_ATTACK, getX(), getY() + 0.18, getZ(), 1, 0.0, 0.0, 0.0, 0.0);
            player.sendMessage(Text.translatable(
                    outcome == SoccerPossessionState.TackleOutcome.CLEAN_STEAL
                            ? "message.ballsports.soccer.tackle_success"
                            : "message.ballsports.soccer.tackle_poke")
                    .formatted(Formatting.GREEN), true);
            syncEntityFromSim(true);
        } else {
            sw.playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.ENTITY_PLAYER_ATTACK_NODAMAGE, SoundCategory.PLAYERS, 0.28F, 0.92F);
            player.sendMessage(Text.translatable("message.ballsports.soccer.tackle_miss")
                    .formatted(Formatting.GRAY), true);
        }
    }

    private static final class Flight {
        int start, tier, landed = -1;
        double x, z, pitch;
        float charge, swipe;
        boolean struck;
        boolean airborneStart;
    }

    private final java.util.Map<UUID, Flight> flights = new java.util.HashMap<UUID, Flight>();
    private UUID footContact;

    public boolean inFlight(UUID id) {
        return flights.containsKey(id);
    }

    public int aerialArrival(double u, double w) {
        return SoccerAerial.arrival(sim, field, u, w);
    }

    public boolean startFlight(LivingEntity actor, double x, double z, double pitch, float charge, float swipe, int tier) {
        if (!fieldBound || !actor.isAlive() || inFlight(actor.getUuid())
                || possession.carrierId() != null && !actor.getUuid().equals(possession.carrierId())
                || possession.isGkHeld()
                || isGoalLocked() || matchMode.mode() == SoccerMatchMode.Mode.PENALTY_SHOOTOUT
                || isContactBlocked((ServerWorld) getWorld(), actor.getUuid())) return false;
        Flight flight = new Flight();
        possession.releaseIfCarrier(actor.getUuid(), age);
        flight.start = age;
        flight.airborneStart = !actor.isOnGround();
        flight.tier = tier;
        flight.x = x;
        flight.z = z;
        flight.pitch = pitch;
        flight.charge = charge;
        flight.swipe = swipe;
        flights.put(actor.getUuid(), flight);
        if (actor.isOnGround()) {
            Vec3d v = actor.getVelocity();
            actor.setVelocity(v.x, SoccerAerial.jumpVelocity(true, v.y), v.z);
            actor.velocityModified = true;
        }
        Soccer.broadcastAnim(actor, Soccer.ANIM_FLYING_KICK, 1, (byte) 1);
        return true;
    }

    private boolean facesBall(LivingEntity actor, double du, double dw) {
        Vec3d face = Vec3d.fromPolar(0, actor instanceof PlayerEntity ? actor.getYaw() : actor.bodyYaw);
        return SoccerPossessionState.inFront(du, dw, fieldBound ? field.vecToLocalU(face.x, face.z) : face.x,
                fieldBound ? field.vecToLocalW(face.x, face.z) : face.z);
    }

    private void tickFlights(ServerWorld sw) {
        if (flights.isEmpty()) return;
        java.util.Iterator<java.util.Map.Entry<UUID, Flight>> it = flights.entrySet().iterator();
        while (it.hasNext()) {
            java.util.Map.Entry<UUID, Flight> entry = it.next();
            Flight f = entry.getValue();
            LivingEntity actor = resolveLivingActor(sw, entry.getKey());
            int elapsed = age - f.start;
            if (actor == null || !actor.isAlive() || elapsed > 40 || !fieldBound || isGoalLocked()) {
                it.remove();
                continue;
            }
            if (elapsed > 1 && actor.isOnGround() && f.landed < 0) f.landed = age;
            if (f.landed >= 0) {
                if (age - f.landed >= 5) it.remove();
                continue;
            }
            if (possession.carrierId() != null) f.struck = true;
            if (SoccerAerial.phase(elapsed + (f.airborneStart ? 1 : 0), actor.isOnGround(), f.struck) != SoccerAerial.Phase.CONTACT) continue;
            double du = sim.u - field.toLocalU(actor.getX(), actor.getZ());
            double dw = sim.w - field.toLocalW(actor.getX(), actor.getZ());
            if (!SoccerAerial.contact(sim.y, field.toWorldY(sim.y) - actor.getY(),
                    Math.hypot(du, dw), facesBall(actor, du, dw))) continue;
            footContact = actor.getUuid();
            try {
                f.struck = tryActorKick(actor, SoccerPossessionState.KickAction.SHOOT, f.charge,
                        f.x, f.z, f.pitch, f.swipe, true, f.tier);
            } finally {
                footContact = null;
            }
        }
    }

    public void handleKickAction(PlayerEntity player, SoccerPossessionState.KickAction action,
                                 float charge, double lookWorldX, double lookWorldZ,
                                 double pitchDeg, float yawSwipeDegPerTick) {
        if (getWorld().isClient || isGoalLocked()) {
            return;
        }
        boolean ok = tryActorKick(player, action, charge, lookWorldX, lookWorldZ, pitchDeg, yawSwipeDegPerTick);
        if (ok) {
            Soccer.markPlayerSoccerActive(player.getUuid(), SoccerSpeedPolicy.DRIBBLE_ACTIVE_GRACE_TICKS);
        }
        if (ok && (action == SoccerPossessionState.KickAction.PASS || action == SoccerPossessionState.KickAction.LOB)
                && player instanceof ServerPlayerEntity) {
            Soccer.SoccerMaidBridge bridge = Soccer.maidBridge();
            if (bridge != null) {
                bridge.onPlayerPass((ServerWorld) getWorld(), (ServerPlayerEntity) player, this);
            }
        }
    }

    /** Unified kick interface reused by players and compat-maid/soccer tactical AI. */
    public boolean tryActorKick(LivingEntity actor, SoccerPossessionState.KickAction action,
                                float charge, double lookWorldX, double lookWorldZ,
                                double pitchDeg, float yawSwipeDegPerTick) {
        boolean defaultIsShot = (action == SoccerPossessionState.KickAction.SHOOT
                || action == SoccerPossessionState.KickAction.HEADER
                || action == SoccerPossessionState.KickAction.LOB);
        int diff = 1;
        if (getWorld() instanceof ServerWorld) {
            Soccer.SoccerMaidBridge b = Soccer.maidBridge();
            if (b != null) diff = b.matchDifficulty((ServerWorld) getWorld(), this);
        }
        return tryActorKick(actor, action, charge, lookWorldX, lookWorldZ, pitchDeg, yawSwipeDegPerTick, defaultIsShot, diff);
    }

    /**
     * Unified kick interface with explicit shot-vs-non-shot classification so all maid kicks pass
     * through {@link SoccerTrajectoryGuard} real-physics validation before motion sync & goal prediction.
     */
    public boolean tryActorKick(LivingEntity actor, SoccerPossessionState.KickAction action,
                                float charge, double lookWorldX, double lookWorldZ,
                                double pitchDeg, float yawSwipeDegPerTick,
                                boolean isShotOnGoal, int aiDifficulty) {
        if (getWorld().isClient || actor == null || isGoalLocked() || isCenterKickoffBallLocked()) {
            return false;
        }
        ServerWorld sw = (ServerWorld) getWorld();
        if (isContactBlocked(sw, actor.getUuid())) {
            return false;
        }
        // Bind on-demand when a freshly placed ball inside a built pitch is shot before the periodic 10-tick check.
        if (!fieldBound) {
            SoccerFieldSpec found = findNearestField(sw, getPos(), 64.0);
            if (found != null && found.isInsidePitchOrGoals(getX(), getY(), getZ(), 0.0)) {
                bindField(found);
            }
        }
        if (matchMode.mode() == SoccerMatchMode.Mode.PENALTY_SHOOTOUT
                && action == SoccerPossessionState.KickAction.STOP) {
            return false;
        }
        // Prevent remote STOP/kick steals while another actor holds CONTROLLED possession.
        if (possession.state() == SoccerPossessionState.State.CONTROLLED
                && possession.carrierId() != null
                && !actor.getUuid().equals(possession.carrierId())) {
            return false;
        }
        double localY = (fieldBound ? field.toWorldY(sim.y) : sim.y) - actor.getY();
        if (action == SoccerPossessionState.KickAction.STOP) {
            double au = fieldBound ? field.toLocalU(actor.getX(), actor.getZ()) : actor.getX();
            double aw = fieldBound ? field.toLocalW(actor.getX(), actor.getZ()) : actor.getZ();
            double dist = Math.hypot(sim.u - au, sim.w - aw);
            if (!possession.canAcquire(actor.getUuid(), age)
                    || dist > SoccerPossessionState.ACQUIRE_RADIUS
                    || localY > SoccerPossessionState.ACQUIRE_HEIGHT
                    || localY < SoccerPossessionState.CONTROL_BREAK_BELOW) {
                return false;
            }
        }
        SoccerPossessionState.KickAction resolved = action;
        boolean flying = actor.getUuid().equals(footContact);
        boolean volleyBonus = flying;
        boolean header = action == SoccerPossessionState.KickAction.HEADER;
        if (!flying && (header || action == SoccerPossessionState.KickAction.SHOOT && !sim.onGround)) {
            double du = sim.u - (fieldBound ? field.toLocalU(actor.getX(), actor.getZ()) : actor.getX());
            double dw = sim.w - (fieldBound ? field.toLocalW(actor.getX(), actor.getZ()) : actor.getZ());
            SoccerAerial.Strike strike = SoccerAerial.classify(fieldBound ? sim.y : localY, localY,
                    Math.hypot(du, dw), facesBall(actor, du, dw), actor.isOnGround(), header, charge);
            if (strike == SoccerAerial.Strike.MISS) return false;
            if (strike == SoccerAerial.Strike.HEADER) resolved = SoccerPossessionState.KickAction.HEADER;
            if (strike == SoccerAerial.Strike.VOLLEY) volleyBonus = true;
            if (strike == SoccerAerial.Strike.FLYING_KICK) {
                return startFlight(actor, lookWorldX, lookWorldZ, pitchDeg, charge, yawSwipeDegPerTick, aiDifficulty);
            }
        }
        double lookU = fieldBound ? field.vecToLocalU(lookWorldX, lookWorldZ) : lookWorldX;
        double lookW = fieldBound ? field.vecToLocalW(lookWorldX, lookWorldZ) : lookWorldZ;
        boolean ok = resolved == SoccerPossessionState.KickAction.STOP
                ? possession.trapBall(actor.getUuid(), actor instanceof PlayerEntity,
                        SoccerPossessionState.stealProtectionTicksForDifficulty(aiDifficulty), sim, age)
                : possession.executeKick(actor.getUuid(), resolved, charge,
                        lookU, lookW, pitchDeg, yawSwipeDegPerTick, sim, age, volleyBonus);
        if (!ok) {
            return false;
        }
        if (resolved != SoccerPossessionState.KickAction.STOP) keeperRoll = random.nextDouble();
        // Final real-physics trajectory OOB validator for ALL non-player (maid) active kicks!
        if (fieldBound && !(actor instanceof PlayerEntity) && resolved != SoccerPossessionState.KickAction.STOP) {
            int atkTeam = resolveAttackingTeam(sw, actor);
            if (isShotOnGoal) {
                SoccerTrajectoryGuard.validateShotOnGoal(field, atkTeam, aiDifficulty,
                        sim.u, sim.y, sim.w, sim.vu, sim.vy, sim.vw, sim.wu, sim.wy, sim.ww,
                        trajectoryGuardScratch);
            } else {
                SoccerTrajectoryGuard.validateInBoundsKick(field,
                        sim.u, sim.y, sim.w, sim.vu, sim.vy, sim.vw, sim.wu, sim.wy, sim.ww,
                        SoccerTrajectoryGuard.SAFE_INBOUNDS_MARGIN, trajectoryGuardScratch);
            }
            sim.setVelocity(trajectoryGuardScratch.outVu, trajectoryGuardScratch.outVy, trajectoryGuardScratch.outVw);
            sim.setSpin(trajectoryGuardScratch.outWu, trajectoryGuardScratch.outWy, trajectoryGuardScratch.outWw);
            sim.clampKickSpeedAndSpin();
        }
        recordActorTouch(sw, actor.getUuid());
        notifyKickoffTouch(sw, actor.getUuid());
        if (matchMode.mode() == SoccerMatchMode.Mode.PENALTY_SHOOTOUT
                && matchMode.phase() == SoccerMatchMode.Phase.PENALTY_AIMING
                && resolved != SoccerPossessionState.KickAction.STOP) {
            matchMode.markPenaltyKicked();
            penaltyFlightTicks = 0;
        }
        boolean closeupTriggered = false;
        boolean offensiveShot = (resolved == SoccerPossessionState.KickAction.SHOOT
                || resolved == SoccerPossessionState.KickAction.LOB
                || resolved == SoccerPossessionState.KickAction.HEADER);
        byte finisherAnim = 0;
        SoccerGoalPredictor.PredictionResult closeupPred = null;
        int closeupAttackingTeam = SoccerFieldSpec.TEAM_NONE;
        if (fieldBound && offensiveShot && (age - lastCloseupTick >= CLOSEUP_COOLDOWN_TICKS)) {
            int attackingTeam = resolveAttackingTeam(sw, actor);
            List<SoccerGoalPredictor.DefenderSnapshot> opponents = collectPredictionOpponents(sw, actor, attackingTeam);
            SoccerGoalPredictor.PredictionResult pred = SoccerGoalPredictor.predict(
                    sim, field, attackingTeam, opponents, goalPredictorScratch);
            if (pred.eligibleForCloseup) {
                closeupTriggered = true;
                closeupPred = pred;
                closeupAttackingTeam = attackingTeam;
                lastCloseupTick = age;
                finisherAnim = flying ? Soccer.ANIM_FLYING_KICK : resolved == SoccerPossessionState.KickAction.HEADER
                        ? Soccer.ANIM_CLOSEUP_HEADER
                        : (volleyBonus ? Soccer.ANIM_CLOSEUP_VOLLEY : Soccer.ANIM_CLOSEUP_SHOOT);
            }
        }

        // Sync post-kick ball velocity/position BEFORE broadcasting closeup so client deviation checks read fresh motion.
        syncEntityFromSim(true);

        if (closeupTriggered && closeupPred != null) {
            closeup = new SoccerCloseupTrack(field, closeupPred, goalPredictorScratch);
            if (!flying) Soccer.broadcastAnim(actor, finisherAnim, 1.0F, (byte) 1);
            Vec3d worldVel = getWorldVelocityMs();
            double impactWx = field.toWorldX(closeupPred.impactU, closeupPred.impactW);
            double impactWy = field.toWorldY(closeupPred.impactY);
            double impactWz = field.toWorldZ(closeupPred.impactU, closeupPred.impactW);
            Soccer.broadcastCloseup(actor, this, finisherAnim, closeupPred.goalTick,
                    impactWx, impactWy, impactWz, worldVel.x, worldVel.y, worldVel.z,
                    closeup);
            playCloseupStrikeFeedback(sw, getX(), getY(), getZ());
            Soccer.SoccerMaidBridge cbBridge = Soccer.maidBridge();
            if (cbBridge != null) {
                cbBridge.onCloseupShot(sw, this, actor, closeupAttackingTeam);
            }
        }

        if (!closeupTriggered) {
            if (resolved == SoccerPossessionState.KickAction.PASS) {
                Soccer.broadcastAnim(actor, Soccer.ANIM_KICK_PASS, 0.45F + 0.55F * charge, (byte) 1);
                sw.playSound(null, getX(), getY(), getZ(),
                        SoundEvents.BLOCK_WOOL_HIT, SoundCategory.PLAYERS, 0.42F, 0.88F + 0.18F * charge);
                sw.playSound(null, getX(), getY(), getZ(),
                        SoundEvents.BLOCK_BAMBOO_HIT, SoundCategory.PLAYERS, 0.22F, 1.05F + 0.16F * charge);
            } else if (resolved == SoccerPossessionState.KickAction.LOB) {
                Soccer.broadcastAnim(actor, Soccer.ANIM_KICK_LOB, 0.50F + 0.50F * charge, (byte) 1);
                sw.playSound(null, getX(), getY(), getZ(),
                        SoundEvents.BLOCK_WOOL_HIT, SoundCategory.PLAYERS, 0.36F, 1.18F + 0.15F * charge);
                sw.playSound(null, getX(), getY(), getZ(),
                        SoundEvents.ENTITY_ARROW_SHOOT, SoundCategory.PLAYERS, 0.22F, 1.32F);
                sw.spawnParticles(ParticleTypes.CLOUD, getX(), getY() + 0.12, getZ(), 3, 0.10, 0.05, 0.10, 0.02);
            } else if (resolved == SoccerPossessionState.KickAction.HEADER) {
                Soccer.broadcastAnim(actor, Soccer.ANIM_HEADER, 0.72F + 0.28F * charge, (byte) 1);
                sw.playSound(null, getX(), getY(), getZ(),
                        SoundEvents.BLOCK_WOOL_HIT, SoundCategory.PLAYERS, 0.46F, 0.62F);
                sw.playSound(null, getX(), getY(), getZ(),
                        SoundEvents.BLOCK_WOOD_HIT, SoundCategory.PLAYERS, 0.26F, 0.70F);
                sw.spawnParticles(ParticleTypes.POOF, getX(), getY() + 0.15, getZ(), 4, 0.10, 0.08, 0.10, 0.02);
            } else if (resolved == SoccerPossessionState.KickAction.SHOOT) {
                if (!flying) Soccer.broadcastAnim(actor, volleyBonus ? Soccer.ANIM_VOLLEY : Soccer.ANIM_KICK_SHOOT, 0.48F + 0.52F * charge, (byte) 1);
                sw.playSound(null, getX(), getY(), getZ(),
                        SoundEvents.BLOCK_WOOD_HIT, SoundCategory.PLAYERS, 0.50F, 0.72F + 0.25F * charge);
                sw.playSound(null, getX(), getY(), getZ(),
                        SoundEvents.ENTITY_PLAYER_ATTACK_KNOCKBACK, SoundCategory.PLAYERS,
                        0.35F + 0.22F * charge, 0.78F + 0.24F * charge);
                if (charge >= 0.72F || volleyBonus) {
                    sw.playSound(null, getX(), getY(), getZ(),
                            SoundEvents.ENTITY_PLAYER_ATTACK_SWEEP, SoundCategory.PLAYERS, 0.28F, 1.12F);
                }
                sw.spawnParticles(ParticleTypes.POOF, getX(), getY() + 0.15, getZ(),
                        4 + (int) (7 * charge), 0.14, 0.06, 0.14, 0.03);
            } else {
                sw.playSound(null, getX(), getY(), getZ(),
                        SoundEvents.BLOCK_WOOL_HIT, SoundCategory.PLAYERS, 0.30F, 0.65F);
            }
        }
        return true;
    }

    private int resolveAttackingTeam(ServerWorld sw, LivingEntity actor) {
        if (matchMode.mode() == SoccerMatchMode.Mode.PENALTY_SHOOTOUT) {
            return matchMode.currentTurnTeam();
        }
        if (matchMode.mode().isTeamMatch()) {
            int team = teamOfActor(sw, actor.getUuid());
            if (team != SoccerFieldSpec.TEAM_NONE) return team;
        }
        return sim.vu >= 0.0 ? SoccerFieldSpec.TEAM_RED : SoccerFieldSpec.TEAM_BLUE;
    }

    private List<SoccerGoalPredictor.DefenderSnapshot> collectPredictionOpponents(
            ServerWorld sw, LivingEntity shooter, int attackingTeam) {
        if (matchMode.mode() != SoccerMatchMode.Mode.SANDBOX) {
            Soccer.SoccerMaidBridge bridge = Soccer.maidBridge();
            if (bridge != null) {
                List<SoccerGoalPredictor.DefenderSnapshot> roster =
                        bridge.collectOpponentsForPrediction(shooter.getUuid(), sw, this, attackingTeam);
                if (!roster.isEmpty()) return roster;
            }
        }
        // Sandbox / no-TLM match: treat other living players on the pitch as potential defenders/GK.
        List<SoccerGoalPredictor.DefenderSnapshot> list = new ArrayList<SoccerGoalPredictor.DefenderSnapshot>(4);
        double targetGoalU = attackingTeam == SoccerFieldSpec.TEAM_RED ? field.halfLength : -field.halfLength;
        for (ServerPlayerEntity p : sw.getPlayers()) {
            if (p == null || !p.isAlive() || p.isSpectator() || p.getUuid().equals(shooter.getUuid())) {
                continue;
            }
            if (!field.isInsidePitchOrGoals(p.getX(), p.getY(), p.getZ(), 2.0)) {
                continue;
            }
            double u = field.toLocalU(p.getX(), p.getZ());
            double y = field.toLocalY(p.getY());
            double w = field.toLocalW(p.getX(), p.getZ());
            Vec3d pv = p.getVelocity().multiply(20.0);
            double vu = field.vecToLocalU(pv.x, pv.z);
            double vw = field.vecToLocalW(pv.x, pv.z);
            Vec3d look = Vec3d.fromPolar(0.0F, p.getYaw());
            double fu = field.vecToLocalU(look.x, look.z);
            double fw = field.vecToLocalW(look.x, look.z);
            boolean actingGk = Math.abs(u - targetGoalU) <= 5.5 && Math.abs(w) <= field.halfGoalWidth + 2.0;
            list.add(actingGk
                    ? SoccerGoalPredictor.DefenderSnapshot.playerGk(u, y, w, vu, vw, fu, fw)
                    : SoccerGoalPredictor.DefenderSnapshot.playerOutfield(u, y, w, vu, vw, fu, fw));
        }
        return list;
    }

    private static void playCloseupStrikeFeedback(ServerWorld sw, double wx, double wy, double wz) {
        sw.playSound(null, wx, wy, wz,
                SoundEvents.ENTITY_PLAYER_ATTACK_KNOCKBACK, SoundCategory.PLAYERS, 0.58F, 0.56F);
        sw.playSound(null, wx, wy, wz,
                SoundEvents.BLOCK_WOOD_HIT, SoundCategory.PLAYERS, 0.54F, 0.52F);
        sw.playSound(null, wx, wy, wz,
                SoundEvents.ENTITY_FIREWORK_ROCKET_LAUNCH, SoundCategory.PLAYERS, 0.34F, 0.88F);
        sw.playSound(null, wx, wy, wz,
                SoundEvents.BLOCK_NOTE_BLOCK_CHIME.value(), SoundCategory.PLAYERS, 0.36F, 1.32F);
        // Shockwave ring + star burst at impact point.
        for (int i = 0; i < 8; i++) {
            double ang = (Math.PI * 2.0 * i) / 8.0;
            double vx = Math.cos(ang) * 0.16;
            double vz = Math.sin(ang) * 0.16;
            sw.spawnParticles(ParticleTypes.END_ROD, wx, wy + 0.22, wz, 0, vx, 0.04, vz, 1.0);
        }
        sw.spawnParticles(ParticleTypes.CRIT, wx, wy + 0.24, wz, 10, 0.22, 0.16, 0.22, 0.18);
        sw.spawnParticles(ParticleTypes.POOF, wx, wy + 0.18, wz, 8, 0.18, 0.08, 0.18, 0.05);
    }

    /** Unified reception/steal interface reused by players and compat-maid/soccer tactical AI. */
    public boolean tryActorAcquireOrSteal(LivingEntity actor, boolean shield, boolean sprint) {
        if (getWorld().isClient || actor == null || isGoalLocked()) {
            return false;
        }
        ServerWorld sw = (ServerWorld) getWorld();
        if (matchMode.mode() == SoccerMatchMode.Mode.PENALTY_SHOOTOUT || isContactBlocked(sw, actor.getUuid())) {
            return false;
        }
        boolean wasControlledByOther = possession.state() == SoccerPossessionState.State.CONTROLLED
                && possession.carrierId() != null
                && !actor.getUuid().equals(possession.carrierId());
        if (wasControlledByOther && sameTeam(sw, actor.getUuid(), possession.carrierId())) return false;
        double au = fieldBound ? field.toLocalU(actor.getX(), actor.getZ()) : actor.getX();
        double aw = fieldBound ? field.toLocalW(actor.getX(), actor.getZ()) : actor.getZ();
        Vec3d av = actor.getVelocity().multiply(20.0);
        double avu = fieldBound ? field.vecToLocalU(av.x, av.z) : av.x;
        double avw = fieldBound ? field.vecToLocalW(av.x, av.z) : av.z;
        double dist = Math.hypot(sim.u - au, sim.w - aw);
        double localY = fieldBound ? sim.y : (sim.y - actor.getY());
        Soccer.SoccerMaidBridge diffBridge = Soccer.maidBridge();
        int diff = diffBridge != null ? diffBridge.matchDifficulty(sw, this) : 1;
        int protTicks = SoccerPossessionState.stealProtectionTicksForDifficulty(diff);
        boolean ok = possession.tryAcquire(actor.getUuid(), avu, avw, shield, sprint,
                actor instanceof PlayerEntity, protTicks, dist, localY, sim, age);
        if (ok) {
            cancelCloseup();
            if (fieldBound && !(actor instanceof PlayerEntity)) {
                int atkTeam = resolveAttackingTeam(sw, actor);
                SoccerTrajectoryGuard.guardBoundaryTouchVelocity(field, atkTeam,
                        sim.u, sim.y, sim.w, sim.vu, sim.vy, sim.vw, sim.wu, sim.wy, sim.ww,
                        trajectoryGuardScratch);
                sim.setVelocity(trajectoryGuardScratch.outVu, trajectoryGuardScratch.outVy, trajectoryGuardScratch.outVw);
                sim.setSpin(trajectoryGuardScratch.outWu, trajectoryGuardScratch.outWy, trajectoryGuardScratch.outWw);
                sim.clampKickSpeedAndSpin();
            }
            recordActorTouch(sw, actor.getUuid());
            notifyKickoffTouch(sw, actor.getUuid());
            sw.playSound(null, getX(), getY(), getZ(),
                    SoundEvents.BLOCK_WOOL_HIT, SoundCategory.PLAYERS,
                    shield ? 0.24F : 0.32F, shield ? 0.68F : 0.82F);
            if (wasControlledByOther) {
                Soccer.SoccerMaidBridge bridge = Soccer.maidBridge();
                if (bridge != null) {
                    bridge.onActorSteal(sw, this, actor);
                }
            }
            syncEntityFromSim(true);
        }
        return ok;
    }

    private int teamOfActor(ServerWorld world, UUID id) {
        Soccer.SoccerMaidBridge bridge = Soccer.maidBridge();
        int team = bridge != null ? bridge.teamOfActor(world, this, id) : SoccerFieldSpec.TEAM_NONE;
        return team != SoccerFieldSpec.TEAM_NONE ? team : fallbackTeamOf(id);
    }

    private boolean sameTeam(ServerWorld world, UUID a, UUID b) {
        if (b == null || !matchMode.mode().isTeamMatch()) return false;
        int team = teamOfActor(world, a);
        return team != SoccerFieldSpec.TEAM_NONE && team == teamOfActor(world, b);
    }

    private void recordActorTouch(ServerWorld sw, UUID actorId) {
        cancelCloseup();
        if (actorId == null) {
            return;
        }
        for (Flight flight : flights.values()) flight.struck = true;
        int team = teamOfActor(sw, actorId);
        if (team != SoccerFieldSpec.TEAM_NONE) {
            this.lastTouchTeam = team;
            this.possession.clearGkReholdIgnoreOnOpponentTouch(team);
        }
    }

    public int lastTouchTeam() {
        return lastTouchTeam;
    }

    private boolean hasRoster() {
        return !fallbackRedIds.isEmpty() || !fallbackBlueIds.isEmpty();
    }

    private boolean isContactBlocked(ServerWorld sw, UUID actorId) {
        if (inFlight(actorId) && !actorId.equals(footContact)) return true;
        if (isCenterKickoffBallLocked()) return true;
        if (matchMode.mode() == SoccerMatchMode.Mode.SANDBOX) return false;
        int team = teamOfActor(sw, actorId);
        return !matchMode.allowsBallContact(actorId, team, hasRoster());
    }

    private void notifyKickoffTouch(ServerWorld sw, UUID actorId) {
        if (actorId == null) {
            return;
        }
        int team = teamOfActor(sw, actorId);
        if (matchMode.isKickoffHold() && (team == SoccerFieldSpec.TEAM_NONE || team == matchMode.kickoffTeam())) {
            if (matchMode.releaseKickoffHold()) {
                pushTrackedState(false);
            }
        } else if (matchMode.isSetPieceHold() && (team == SoccerFieldSpec.TEAM_NONE || team == matchMode.restartTeam())) {
            if (matchMode.releaseSetPieceHold()) {
                pushTrackedState(false);
            }
        }
    }

    /** Unified goalkeeper deflection/save interface supporting graded catch (GK_HOLD) vs safe wide parry. */
    public boolean tryActorSave(LivingEntity gk, double reachRadius, double reachHeight, double deflectOutU) {
        return tryActorSaveGraded(gk, reachRadius, reachHeight, deflectOutU, true) != 0;
    }

    /**
     * Returns 0 = missed, 1 = parried wide/out, 2 = cleanly caught into GK_HOLD.
     */
    public int tryActorSaveGraded(LivingEntity gk, double reachRadius, double reachHeight,
                                  double deflectOutU, boolean allowCatchToHold) {
        if (getWorld().isClient || gk == null || isGoalLocked() || isCenterKickoffBallLocked()
                || !fieldBound || possession.carrierId() != null) {
            return 0;
        }
        if (!matchMode.allowsPenaltySave(gk.getUuid()) || possession.isGkReholdIgnored(gk.getUuid(), age)) {
            return 0;
        }
        double gu = field.toLocalU(gk.getX(), gk.getZ());
        double gw = field.toLocalW(gk.getX(), gk.getZ());
        double dist = Math.hypot(sim.u - gu, sim.w - gw);
        if (dist > reachRadius || sim.y > reachHeight) {
            return 0;
        }
        // Only save shots moving toward the defended goal line (or rolling inside goal mouth).
        boolean movingTowardGoal = (deflectOutU > 0.0 && sim.vu < -0.6) || (deflectOutU < 0.0 && sim.vu > 0.6);
        int defTeam = deflectOutU > 0.0 ? SoccerFieldSpec.TEAM_RED : SoccerFieldSpec.TEAM_BLUE;
        boolean looseInSmallBox = field.isInsideOwnGoalBox(sim.u, sim.w, defTeam)
                && sim.speed() <= 6.5
                && !SoccerPossessionState.shouldSkipGkBoxPickup(sim.vu, defTeam, lastTouchTeam);
        if (!movingTowardGoal && !looseInSmallBox) {
            return 0;
        }
        ServerWorld sw = (ServerWorld) getWorld();
        cancelCloseup();
        double incomingSpd = sim.speed();
        boolean isPenalty = matchMode.mode() == SoccerMatchMode.Mode.PENALTY_SHOOTOUT;
        if (allowCatchToHold && !isPenalty && SoccerGoalPredictor.canHold(dist, sim.y, incomingSpd)
                && !SoccerPossessionState.shouldSkipGkBoxPickup(sim.vu, defTeam, lastTouchTeam)
                && field.isInsideOwnPenaltyBox(gu, gw, defTeam)) {
            int maxHold = gk instanceof PlayerEntity ? SoccerPossessionState.PLAYER_GK_HOLD_MAX_TICKS : 48;
            if (possession.enterGkHold(gk.getUuid(), defTeam, gk instanceof PlayerEntity, maxHold, sim, age)) {
                recordActorTouch(sw, gk.getUuid());
                anchorBallToGkHands(gk);
                Soccer.broadcastAnim(gk, Soccer.ANIM_GK_HOLD, 1.0F, (byte) 1);
                sw.playSound(null, getX(), getY(), getZ(),
                        SoundEvents.BLOCK_WOOL_HIT, SoundCategory.PLAYERS, 0.52F, 0.72F);
                sw.playSound(null, getX(), getY(), getZ(),
                        SoundEvents.ITEM_ARMOR_EQUIP_LEATHER, SoundCategory.PLAYERS, 0.45F, 1.15F);
                sw.spawnParticles(ParticleTypes.CLOUD, getX(), getY() + 0.18, getZ(), 5, 0.14, 0.10, 0.14, 0.03);
                syncEntityFromSim(true);
                return 2;
            }
        }
        computeSafeParryVelocity(sim.w, gw, deflectOutU, sim.vu, sim.vw, parryScratch);
        sim.vu = parryScratch[0];
        sim.vw = parryScratch[1];
        sim.vy = parryScratch[2];
        sim.setSpin(0, 0, 0);
        SoccerTrajectoryGuard.keepKeeperOutletInPlay(field, sim, deflectOutU, trajectoryGuardScratch);
        sim.onGround = false;
        possession.reset(age);
        possession.markGkReleased(gk.getUuid(), defTeam, age);
        recordActorTouch(sw, gk.getUuid());
        sw.playSound(null, getX(), getY(), getZ(),
                SoundEvents.BLOCK_WOOL_HIT, SoundCategory.PLAYERS, 0.56F, 0.85F);
        sw.playSound(null, getX(), getY(), getZ(),
                SoundEvents.ENTITY_PLAYER_ATTACK_KNOCKBACK, SoundCategory.PLAYERS, 0.42F, 0.92F);
        sw.spawnParticles(ParticleTypes.CLOUD, getX(), getY() + 0.18, getZ(), 8, 0.20, 0.14, 0.20, 0.05);
        sw.spawnParticles(ParticleTypes.CRIT, getX(), getY() + 0.22, getZ(), 5, 0.16, 0.12, 0.16, 0.08);
        if (isPenalty && matchMode.phase() == SoccerMatchMode.Phase.PENALTY_IN_FLIGHT) {
            matchMode.resolvePenaltyAttempt(SoccerMatchMode.PenaltyOutcome.SAVED);
        }
        syncEntityFromSim(true);
        return 1;
    }

    /** Direct GK_HOLD pickup inside own small box (root-fixes box clumping!). */
    public boolean tryActorGkHold(LivingEntity gk, int gkTeam, int maxHoldTicks) {
        if (getWorld().isClient || gk == null || isGoalLocked() || isCenterKickoffBallLocked()
                || !fieldBound || possession.carrierId() != null) {
            return false;
        }
        if (possession.isGkReholdIgnored(gk.getUuid(), age)
                || SoccerPossessionState.shouldSkipGkBoxPickup(sim.vu, gkTeam, lastTouchTeam)) {
            return false;
        }
        double gu = field.toLocalU(gk.getX(), gk.getZ());
        double gw = field.toLocalW(gk.getX(), gk.getZ());
        if (!field.isInsideOwnPenaltyBox(gu, gw, gkTeam) || !field.isInsideOwnPenaltyBox(sim.u, sim.w, gkTeam)) {
            return false;
        }
        double dist = Math.hypot(sim.u - gu, sim.w - gw);
        if (!SoccerGoalPredictor.canHold(dist, sim.y, sim.speed())) {
            return false;
        }
        if (!possession.enterGkHold(gk.getUuid(), gkTeam, gk instanceof PlayerEntity, maxHoldTicks, sim, age)) {
            return false;
        }
        ServerWorld sw = (ServerWorld) getWorld();
        cancelCloseup();
        recordActorTouch(sw, gk.getUuid());
        notifyKickoffTouch(sw, gk.getUuid());
        anchorBallToGkHands(gk);
        Soccer.broadcastAnim(gk, Soccer.ANIM_GK_HOLD, 1.0F, (byte) 1);
        sw.playSound(null, getX(), getY(), getZ(),
                SoundEvents.ITEM_ARMOR_EQUIP_LEATHER, SoundCategory.PLAYERS, 0.45F, 1.08F);
        sw.playSound(null, getX(), getY(), getZ(),
                SoundEvents.BLOCK_WOOL_HIT, SoundCategory.PLAYERS, 0.42F, 0.72F);
        syncEntityFromSim(true);
        return true;
    }

    /** Releases a GK_HOLD ball with an overhand directional throw (player RMB or maid GK outlet). */
    public boolean tryActorGkThrow(LivingEntity gk, float charge, double worldDirX, double worldDirZ, double pitchDeg) {
        if (getWorld().isClient || gk == null || !possession.isGkHeld() || !gk.getUuid().equals(possession.carrierId())) {
            return false;
        }
        double lu = fieldBound ? field.vecToLocalU(worldDirX, worldDirZ) : worldDirX;
        double lw = fieldBound ? field.vecToLocalW(worldDirX, worldDirZ) : worldDirZ;
        double gu = fieldBound ? field.toLocalU(gk.getX(), gk.getZ()) : gk.getX();
        double gw = fieldBound ? field.toLocalW(gk.getX(), gk.getZ()) : gk.getZ();
        double outU = SoccerFieldSpec.attackSign(possession.gkHoldTeam());
        if (!(gk instanceof PlayerEntity) && lu * outU < .35 * Math.hypot(lu, lw)) {
            lu = outU;
            lw = -gw / field.halfWidth;
        }
        if (!possession.executeGkThrow(gk.getUuid(), charge, lu, lw, pitchDeg, sim, age, gu, gw)) {
            return false;
        }
        if (fieldBound && !(gk instanceof PlayerEntity)) {
            SoccerTrajectoryGuard.keepKeeperOutletInPlay(field, sim, outU, trajectoryGuardScratch);
        }
        ServerWorld sw = (ServerWorld) getWorld();
        recordActorTouch(sw, gk.getUuid());
        // A maid begins this animation during windup, six ticks before releasing the ball.
        if (gk instanceof PlayerEntity) {
            Soccer.broadcastAnim(gk, Soccer.ANIM_GK_HOLD, -1.0F, (byte) 1);
            Soccer.broadcastAnim(gk, Soccer.ANIM_GK_THROW, 0.65F + 0.35F * charge, (byte) 1);
        }
        sw.playSound(null, getX(), getY(), getZ(),
                SoundEvents.ENTITY_SNOWBALL_THROW, SoundCategory.PLAYERS, 0.50F, 0.82F + 0.20F * charge);
        sw.playSound(null, getX(), getY(), getZ(),
                SoundEvents.BLOCK_WOOL_HIT, SoundCategory.PLAYERS, 0.36F, 0.98F);
        syncEntityFromSim(true);
        return true;
    }

    /** Releases a GK_HOLD ball with a soaring drop-kick punt upfield (player LMB or maid GK clearance). */
    public boolean tryActorGkPunt(LivingEntity gk, float charge, double worldDirX, double worldDirZ, double pitchDeg) {
        if (getWorld().isClient || gk == null || !possession.isGkHeld() || !gk.getUuid().equals(possession.carrierId())) {
            return false;
        }
        double lu = fieldBound ? field.vecToLocalU(worldDirX, worldDirZ) : worldDirX;
        double lw = fieldBound ? field.vecToLocalW(worldDirX, worldDirZ) : worldDirZ;
        double gu = fieldBound ? field.toLocalU(gk.getX(), gk.getZ()) : gk.getX();
        double gw = fieldBound ? field.toLocalW(gk.getX(), gk.getZ()) : gk.getZ();
        double outU = SoccerFieldSpec.attackSign(possession.gkHoldTeam());
        if (!(gk instanceof PlayerEntity) && lu * outU < .35 * Math.hypot(lu, lw)) {
            lu = outU;
            lw = -gw / field.halfWidth;
        }
        if (!possession.executeGkPunt(gk.getUuid(), charge, lu, lw, pitchDeg, sim, age, gu, gw)) {
            return false;
        }
        if (fieldBound && !(gk instanceof PlayerEntity)) {
            SoccerTrajectoryGuard.keepKeeperOutletInPlay(field, sim, outU, trajectoryGuardScratch);
        }
        ServerWorld sw = (ServerWorld) getWorld();
        recordActorTouch(sw, gk.getUuid());
        Soccer.broadcastAnim(gk, Soccer.ANIM_GK_HOLD, -1.0F, (byte) 1);
        Soccer.broadcastAnim(gk, Soccer.ANIM_KICK_LOB, 0.78F + 0.22F * charge, (byte) 1);
        sw.playSound(null, getX(), getY(), getZ(),
                SoundEvents.BLOCK_WOOD_HIT, SoundCategory.PLAYERS, 0.54F, 0.76F);
        sw.playSound(null, getX(), getY(), getZ(),
                SoundEvents.ENTITY_PLAYER_ATTACK_KNOCKBACK, SoundCategory.PLAYERS, 0.44F, 0.85F);
        sw.spawnParticles(ParticleTypes.POOF, getX(), getY() + 0.15, getZ(), 6, 0.15, 0.08, 0.15, 0.04);
        syncEntityFromSim(true);
        return true;
    }

    public void handlePlayerGkThrow(ServerPlayerEntity player, float charge,
                                    double lookX, double lookZ, double pitchDeg) {
        if (player == null || !possession.isGkHeld() || !player.getUuid().equals(possession.carrierId())) {
            return;
        }
        tryActorGkThrow(player, Math.max(0.45F, charge), lookX, lookZ, pitchDeg);
    }

    public void handlePlayerGkPunt(ServerPlayerEntity player, float charge,
                                   double lookX, double lookZ, double pitchDeg) {
        if (player == null || !possession.isGkHeld() || !player.getUuid().equals(possession.carrierId())) {
            return;
        }
        tryActorGkPunt(player, charge, lookX, lookZ, pitchDeg);
    }

    /** Player GK lateral diving save (modeled on VolleyDive physics & feel). */
    public void handlePlayerGkDive(ServerPlayerEntity player, int sideHint) {
        if (getWorld().isClient || player == null || !fieldBound || isGoalLocked()
                || isCenterKickoffBallLocked() || possession.isGkHeld()) {
            return;
        }
        if (player.getUuid().equals(possession.carrierId()) || !matchMode.allowsPenaltySave(player.getUuid())) {
            return;
        }
        ServerWorld sw = (ServerWorld) getWorld();
        long now = sw.getTime();
        Long cdUntil = playerDiveCooldownUntil.get(player.getUuid());
        if (cdUntil != null && now < cdUntil.longValue()) {
            return;
        }
        double pu = field.toLocalU(player.getX(), player.getZ());
        double pw = field.toLocalW(player.getX(), player.getZ());
        int team = teamOfActor(sw, player.getUuid());
        if (team == SoccerFieldSpec.TEAM_NONE) {
            if (matchMode.isActive() && hasRoster()) return;
            team = pu <= 0.0 ? SoccerFieldSpec.TEAM_RED : SoccerFieldSpec.TEAM_BLUE;
        }
        if (!field.isInsideOwnPenaltyBox(pu, pw, team)) {
            return;
        }
        playerDiveCooldownUntil.put(player.getUuid(), Long.valueOf(now + Soccer.PLAYER_GK_DIVE_COOLDOWN_TICKS));

        // Resolve lateral dive direction along the goal line (W axis): A/D hint or auto toward predicted ball W!
        double diveSignW;
        if (sideHint != 0) {
            Vec3d look = Vec3d.fromPolar(0.0F, player.getYaw());
            // Right vector of player in world XZ: (-look.z, look.x)
            double rightW = field.vecToLocalW(-look.z, look.x);
            diveSignW = (rightW * sideHint) >= 0.0 ? 1.0 : -1.0;
        } else {
            double ownGoalU = team == SoccerFieldSpec.TEAM_RED ? -field.halfLength : field.halfLength;
            double predW = sim.w;
            if ((ownGoalU - sim.u) * sim.vu > 0.25) {
                double t = Math.max(0.0, Math.min(1.2, (ownGoalU - sim.u) / sim.vu));
                predW = Math.max(-field.halfGoalWidth, Math.min(field.halfGoalWidth, sim.w + sim.vw * t));
            }
            diveSignW = predW >= pw ? 1.0 : -1.0;
        }
        double dirX = field.vecToWorldX(0.0, diveSignW);
        double dirZ = field.vecToWorldZ(0.0, diveSignW);
        Vec3d look = Vec3d.fromPolar(0.0F, player.getYaw());
        double rightDot = (-look.z) * dirX + look.x * dirZ;
        byte animSide = rightDot >= 0.0 ? (byte) 1 : (byte) -1;

        ActivePlayerDive dive = new ActivePlayerDive(player.getUuid(), team, dirX, dirZ);
        activePlayerDives.put(player.getUuid(), dive);
        Soccer.broadcastAnim(player, Soccer.ANIM_GK_DIVE, 1.0F, animSide);
        player.setVelocity(dirX * 0.62, 0.26, dirZ * 0.62);
        player.velocityModified = true;
        sw.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.ENTITY_PLAYER_ATTACK_SWEEP, SoundCategory.PLAYERS, 0.42F, 1.15F);
        sw.spawnParticles(ParticleTypes.POOF, player.getX(), player.getY() + 0.2, player.getZ(),
                6, 0.22, 0.08, 0.22, 0.03);
    }

    private void tickPlayerGkDives(ServerWorld sw) {
        if (activePlayerDives.isEmpty() || !fieldBound) {
            return;
        }
        java.util.Iterator<ActivePlayerDive> it = activePlayerDives.values().iterator();
        while (it.hasNext()) {
            ActivePlayerDive d = it.next();
            ServerPlayerEntity player = sw.getServer() != null
                    ? sw.getServer().getPlayerManager().getPlayer(d.playerId) : null;
            if (player == null || !player.isAlive() || player.isSpectator() || player.getWorld() != sw) {
                it.remove();
                continue;
            }
            if (d.ticksElapsed >= PLAYER_GK_DIVE_WINDOW_TICKS) {
                it.remove();
                continue;
            }
            // Apply VolleyDive-style smooth decaying lateral dive displacement checked against solid blocks.
            double mag = 0.44 * Math.pow(0.84, d.ticksElapsed);
            Vec3d step = new Vec3d(d.dirX * mag, 0.0, d.dirZ * mag);
            if (LoadedArea.space(sw, player, player.getBoundingBox().offset(step))) {
                player.setVelocity(step.x, Math.max(-0.35, player.getVelocity().y), step.z);
                player.velocityModified = true;
            }
            if ((d.ticksElapsed & 1) == 0) {
                sw.spawnParticles(ParticleTypes.POOF, player.getX(), player.getY() + 0.15, player.getZ(),
                        2, 0.14, 0.06, 0.14, 0.02);
            }
            if (!d.saved && !isGoalLocked() && !possession.isGkHeld()) {
                double outU = d.team == SoccerFieldSpec.TEAM_RED ? 1.0 : -1.0;
                int saveRes = tryActorSaveGraded(player, PLAYER_GK_DIVE_SAVE_RADIUS, PLAYER_GK_DIVE_SAVE_HEIGHT, outU, true);
                if (saveRes != 0) {
                    d.saved = true;
                    player.sendMessage(Text.translatable(saveRes == 2
                            ? "hud.ballsports.soccer.gk_catch"
                            : "hud.ballsports.soccer.gk_save").formatted(Formatting.AQUA, Formatting.BOLD), true);
                }
            }
            d.ticksElapsed++;
        }
    }

    private void anchorBallToGkHands(LivingEntity gk) {
        if (gk == null) {
            return;
        }
        Vec3d look = Vec3d.fromPolar(0.0F, gk.getBodyYaw());
        double wx = gk.getX() + look.x * 0.46;
        double wy = gk.getY() + gk.getStandingEyeHeight() * 0.60;
        double wz = gk.getZ() + look.z * 0.46;
        if (fieldBound) {
            sim.setPosition(field.toLocalU(wx, wz),
                    Math.max(field.ballRadius, field.toLocalY(wy + field.ballRadius)),
                    field.toLocalW(wx, wz));
        } else {
            sim.setPosition(wx, wy + FREE_WORLD_FRAME.ballRadius, wz);
        }
        sim.setVelocity(0.0, 0.0, 0.0);
        sim.setSpin(0.0, 0.0, 0.0);
        sim.onGround = false;
    }

    private void cancelCloseup() {
        if (closeup == null) return;
        closeup = null;
        Soccer.broadcastCloseupCancel(this);
    }

    public void acceptClientMotion(int revision, Vec3d pos, Vec3d velMs, Vec3d spinRad,
                                   byte mode, int carrierId, int red, int blue) {
        if (revision < clientMotionRevision) {
            return;
        }
        double oldHx = clientVelMs.x;
        double oldHz = clientVelMs.z;
        double oldHSpd = Math.hypot(oldHx, oldHz);
        double newHSpd = Math.hypot(velMs.x, velMs.z);
        boolean sharpChange = false;
        if (oldHSpd > 0.8 && newHSpd > 0.8) {
            double cosA = (oldHx * velMs.x + oldHz * velMs.z) / (oldHSpd * newHSpd);
            if (cosA < 0.80) {
                sharpChange = true;
            }
        }
        if (Math.abs(newHSpd - oldHSpd) > 2.2) {
            sharpChange = true;
        }

        clientMotionRevision = revision;
        clientMotionGraceTicks = 2;
        clientAuthoritativeVelMs = velMs;
        clientVelMs = velMs;
        clientSpinRad = spinRad;
        clientSnapPending = sharpChange;
        if (isFieldBound()) {
            clientGrounded = (pos.y <= fieldSpec().originY + 0.035) && Math.abs(velMs.y) < 0.85;
        } else {
            clientGrounded = Math.abs(velMs.y) < 0.35;
        }
        dataTracker.set(SYNC_MODE, mode);
        dataTracker.set(CARRIER_ID, carrierId);
        dataTracker.set(SCORE_RED, red);
        dataTracker.set(SCORE_BLUE, blue);
        clientTrackedPos = pos;
        hasClientTrackedPos = true;
        if (getPos().squaredDistanceTo(pos) > 4.5 || (sharpChange && getPos().squaredDistanceTo(pos) > 1.2)) {
            setPosition(pos.x, pos.y, pos.z);
            prevX = pos.x;
            prevY = pos.y;
            prevZ = pos.z;
            hasClientTrackedPos = false;
            clientSnapPending = false;
        }
    }

    @Override
    public void updateTrackedPositionAndAngles(double x, double y, double z, float yaw, float pitch, int steps, boolean interpolate) {
        if (getWorld().isClient) {
            if (clientMotionGraceTicks > 0) {
                return;
            }
            clientTrackedPos = new Vec3d(x, y, z);
            hasClientTrackedPos = true;
            return;
        }
        super.updateTrackedPositionAndAngles(x, y, z, yaw, pitch, steps, interpolate);
    }

    @Override
    public void tick() {
        if (!getWorld().isClient && !getWorld().isChunkLoaded(getBlockPos())) {
            return;
        }
        super.tick();
        if (getWorld().isClient) {
            tickClient();
            return;
        }

        ServerWorld sw = (ServerWorld) getWorld();
        if (!simInitialized) {
            syncSimFromEntityPos();
        }
        if (!fieldBound && age % 10 == 0) {
            // Only bind if the free ball genuinely enters an existing built pitch (never fabricate an imaginary pitch).
            SoccerFieldSpec found = findNearestField(sw, getPos(), 64.0);
            if (found != null && found.isInsidePitchOrGoals(getX(), getY(), getZ(), 0.0)) {
                bindField(found);
            }
        }

        if (matchMode.mode().isTeamMatch() && matchMode.isActive()) {
            tickStamina(sw, fallbackRedIds);
            tickStamina(sw, fallbackBlueIds);
        } else if (!stamina.isEmpty()) {
            stamina.clear();
        }

        // A rostered game should not grant speed to spectators walking across the pitch.
        if (fieldBound && matchMode.isActive() && age % 5 == 0) {
            for (ServerPlayerEntity p : sw.getPlayers()) {
                if (p != null && p.isAlive() && !p.isSpectator()
                        && (!hasRoster() || fallbackTeamOf(p.getUuid()) != SoccerFieldSpec.TEAM_NONE)
                        && field.isInsidePitchOrGoals(p.getX(), p.getY(), p.getZ(), 2.0)) {
                    Soccer.markPlayerSoccerActive(p.getUuid(), SoccerSpeedPolicy.MATCH_ACTIVE_GRACE_TICKS);
                }
            }
        }

        // Advance match state machine (3v3 / 5v5 / penalty shootout) or sandbox rules.
        if (matchMode.mode() != SoccerMatchMode.Mode.SANDBOX) {
            SoccerMatchMode.TickEvent mEvent = matchMode.tick();
            if (mEvent == SoccerMatchMode.TickEvent.INTRO_TOSS_TO_COUNTDOWN) {
                sw.playSound(null, getX(), getY(), getZ(),
                        SoundEvents.BLOCK_NOTE_BLOCK_PLING.value(), SoundCategory.PLAYERS, 0.48F, 1.00F);
                pushTrackedState(false);
            } else if (mEvent == SoccerMatchMode.TickEvent.INTRO_KICKOFF_WHISTLE) {
                kickoffBallLockTicks = 0;
                preMatchPlayerAnchors.clear();
                sw.playSound(null, getX(), getY(), getZ(),
                        SoundEvents.BLOCK_NOTE_BLOCK_FLUTE.value(), SoundCategory.PLAYERS, 0.55F, 1.95F);
                sw.playSound(null, getX(), getY(), getZ(),
                        SoundEvents.BLOCK_NOTE_BLOCK_CHIME.value(), SoundCategory.PLAYERS, 0.38F, 1.60F);
                pushTrackedState(false);
            } else if (matchMode.isIntroCountdown()) {
                int rem = matchMode.introTicksRemaining();
                if (rem == 40) {
                    sw.playSound(null, getX(), getY(), getZ(),
                            SoundEvents.BLOCK_NOTE_BLOCK_PLING.value(), SoundCategory.PLAYERS, 0.48F, 1.15F);
                    pushTrackedState(false);
                } else if (rem == 20) {
                    sw.playSound(null, getX(), getY(), getZ(),
                            SoundEvents.BLOCK_NOTE_BLOCK_PLING.value(), SoundCategory.PLAYERS, 0.50F, 1.32F);
                    pushTrackedState(false);
                }
            }
            if (matchMode.isPreMatchIntro()) {
                enforcePreMatchPlayerAnchors(sw);
            }
            if (mEvent == SoccerMatchMode.TickEvent.KICKOFF_RESET) {
                resetToCenter();
                Soccer.SoccerMaidBridge koBridge = Soccer.maidBridge();
                if (koBridge != null) {
                    koBridge.onKickoffReset(sw, this, matchMode.kickoffTeam());
                } else {
                    teleportFallbackPlayersToKickoff(sw, matchMode.kickoffTeam());
                }
                broadcastActiveRoster(true);
                return;
            }
            if (mEvent == SoccerMatchMode.TickEvent.SET_PIECE_RESET) {
                placeAtSpot(matchMode.restartSpotU(), matchMode.restartSpotW());
                Soccer.SoccerMaidBridge spBridge = Soccer.maidBridge();
                if (spBridge != null) {
                    spBridge.onSetPieceReset(sw, this, matchMode.restartType(), matchMode.restartTeam(),
                            matchMode.restartSpotU(), matchMode.restartSpotW(), matchMode.restartEndSide());
                } else {
                    teleportFallbackPlayersToSetPiece(sw);
                }
                return;
            }
            if (mEvent == SoccerMatchMode.TickEvent.NEXT_PENALTY_KICK) {
                resetToPenaltySpot(matchMode.currentPenaltyDefendingGoalSide(), false);
                Soccer.SoccerMaidBridge penBridge = Soccer.maidBridge();
                if (penBridge != null) {
                    penBridge.onNextPenaltyKick(sw, this);
                } else {
                    teleportFallbackPlayersToPenalty(sw);
                }
                broadcastActiveRoster(true);
                return;
            }
            if (mEvent == SoccerMatchMode.TickEvent.MATCH_FINISHED) {
                possession.reset(age);
                preMatchPlayerAnchors.clear();
                kickoffBallLockTicks = 0;
                broadcastIntroCeremony(false);
                if (fieldBound) {
                    Soccer.revokeMatchSpeedInPitch(sw, field);
                }
                playVictoryChime(sw);
                broadcastResultMessage(sw, matchMode.winnerTeam());
                notifyBoundScoreboardFinished(sw);
                broadcastActiveRoster(false);
                Soccer.SoccerMaidBridge bridge = Soccer.maidBridge();
                if (bridge != null) {
                    bridge.onMatchFinished(sw, this, matchMode.winnerTeam());
                }
                pushTrackedState(true);
            } else if (mEvent == SoccerMatchMode.TickEvent.PENALTY_TIMEOUT_MISS
                    || mEvent == SoccerMatchMode.TickEvent.PENALTY_FLIGHT_MISS) {
                pushTrackedState(true);
            }
            if (matchMode.isActive()) {
                rosterSyncTicks++;
                if (rosterSyncTicks >= 20) {
                    rosterSyncTicks = 0;
                    broadcastActiveRoster(true);
                }
            }
            Soccer.SoccerMaidBridge bridge = Soccer.maidBridge();
            if (bridge != null) {
                bridge.tickMatch(sw, this);
            } else if (fieldBound && (matchMode.isKickoffHold() || matchMode.isSetPieceHold()) && sw.getServer() != null) {
                if (matchMode.isKickoffHold()) {
                    int koTeam = matchMode.kickoffTeam();
                    List<UUID> defIds = koTeam == SoccerFieldSpec.TEAM_RED ? fallbackBlueIds : fallbackRedIds;
                    int defTeam = -koTeam;
                    for (int i = 0; i < defIds.size(); i++) {
                        ServerPlayerEntity p = sw.getServer().getPlayerManager().getPlayer(defIds.get(i));
                        if (p == null || p.getWorld() != sw || !p.isAlive() || p.isSpectator()) continue;
                        double pu = field.toLocalU(p.getX(), p.getZ());
                        double pw = field.toLocalW(p.getX(), p.getZ());
                        if (field.isEncroachingKickoffHold(pu, pw, defTeam, koTeam)) {
                            field.clampOutsideKickoffHold(pu, pw, defTeam, fallbackHoldScratch);
                            double wx = field.toWorldX(fallbackHoldScratch[0], fallbackHoldScratch[1]);
                            double wz = field.toWorldZ(fallbackHoldScratch[0], fallbackHoldScratch[1]);
                            p.setVelocity(Vec3d.ZERO);
                            p.velocityModified = true;
                            p.networkHandler.requestTeleport(wx, field.originY + 0.05, wz, p.getYaw(), p.getPitch());
                        }
                    }
                } else {
                    int rTeam = matchMode.restartTeam();
                    List<UUID> oppIds = rTeam == SoccerFieldSpec.TEAM_RED ? fallbackBlueIds : fallbackRedIds;
                    int oppTeam = -rTeam;
                    for (int i = 0; i < oppIds.size(); i++) {
                        ServerPlayerEntity p = sw.getServer().getPlayerManager().getPlayer(oppIds.get(i));
                        if (p == null || p.getWorld() != sw || !p.isAlive() || p.isSpectator()) continue;
                        double pu = field.toLocalU(p.getX(), p.getZ());
                        double pw = field.toLocalW(p.getX(), p.getZ());
                        if (field.isEncroachingSetPiece(pu, pw, oppTeam, rTeam, matchMode.restartType().id,
                                matchMode.restartSpotU(), matchMode.restartSpotW(), matchMode.restartEndSide())) {
                            field.clampOutsideSetPiece(pu, pw, matchMode.restartType().id,
                                    matchMode.restartSpotU(), matchMode.restartSpotW(), matchMode.restartEndSide(),
                                    fallbackHoldScratch);
                            p.setVelocity(Vec3d.ZERO);
                            p.velocityModified = true;
                            p.networkHandler.requestTeleport(
                                    field.toWorldX(fallbackHoldScratch[0], fallbackHoldScratch[1]),
                                    field.originY + 0.05,
                                    field.toWorldZ(fallbackHoldScratch[0], fallbackHoldScratch[1]),
                                    p.getYaw(), p.getPitch());
                        }
                    }
                }
            }
        } else if (rules.tick()) {
            resetToCenter();
            return;
        }

        possession.tickClock(age);
        tickPlayerGkDives(sw);

        // Hard center-spot lock during pre-match intro ceremony and first 6 ticks after any kickoff reset.
        if (isCenterKickoffBallLocked()) {
            if (!matchMode.isPreMatchIntro() && kickoffBallLockTicks > 0) {
                kickoffBallLockTicks--;
            }
            sim.setPosition(0.0, field.ballRadius, 0.0);
            sim.setVelocity(0.0, 0.0, 0.0);
            sim.setSpin(0.0, 0.0, 0.0);
            sim.onGround = true;
            sim.inNet = false;
            sim.scoringTeam = SoccerFieldSpec.TEAM_NONE;
            possession.reset(age);
            syncEntityFromSim(matchMode.isPreMatchIntro() && (age % 5 == 0));
            return;
        }

        if (possession.isGkHeld()) {
            UUID gkId = possession.carrierId();
            LivingEntity gk = resolveLivingActor(sw, gkId);
            if (gk == null || !gk.isAlive() || isGoalLocked()) {
                possession.releaseIfCarrier(gkId, age);
            } else {
                anchorBallToGkHands(gk);
                if (gk instanceof ServerPlayerEntity && age >= possession.gkHoldUntilTick()) {
                    double outU = possession.gkHoldTeam() == SoccerFieldSpec.TEAM_RED ? 1.0 : -1.0;
                    tryActorGkThrow(gk, 0.65F, field.vecToWorldX(outU, 0.0), field.vecToWorldZ(outU, 0.0), -6.0);
                } else {
                    syncEntityFromSim(true);
                    return;
                }
            }
        }

        tickFlights(sw);
        boolean forceSync = false;
        // Penalties are stationary until the shot. Only a save may intercept the flight.
        if (!isGoalLocked() && matchMode.mode() != SoccerMatchMode.Mode.PENALTY_SHOOTOUT) {
            forceSync = updatePossession(sw);
            if (possession.isGkHeld()) return;
        }

        sim.clampKickSpeedAndSpin();
        if (fieldBound) {
            boolean detectGoals = !isGoalLocked() && !matchMode.isOutWhistle();
            Soccer.SoccerMaidBridge bridge = Soccer.maidBridge();
            SoccerGoalPredictor.MaidKeeper keeper = bridge != null && detectGoals && possession.carrierId() == null
                    && matchMode.isActive() ? bridge.prepareKeeper(sw, this) : null;
            SoccerPhysics.stepTickScaled(sim, field, detectGoals, true, 1.0, tickEvents, physicsScratch, keeper);
            if (keeper != null) bridge.finishKeeper(sw, this);
        } else {
            // Unbound free ball: query strictly tiny local AABB of loaded world blocks.
            double r = FREE_WORLD_FRAME.ballRadius;
            SoccerFreeBallCollision.stepTick(sim, r,
                    (minX, minY, minZ, maxX, maxY, maxZ, out) ->
                            collectWorldBoxes(sw, minX, minY, minZ, maxX, maxY, maxZ, out),
                    scratchBoxes, tickEvents);
            // Stop void fall gracefully without ever destroying normal off-field balls.
            if (sim.y < sw.getBottomY() - 16.0) {
                sim.y = sw.getBottomY() - 16.0;
                sim.vy = 0.0;
                sim.vu = 0.0;
                sim.vw = 0.0;
            }
        }

        for (SoccerPhysics.Event ev : tickEvents) {
            switch (ev.kind) {
                case POST_HIT:
                    cancelCloseup();
                    forceSync = true;
                    sw.playSound(null, field.toWorldX(ev.u, ev.w), field.toWorldY(ev.y), field.toWorldZ(ev.u, ev.w),
                            SoundEvents.BLOCK_NOTE_BLOCK_IRON_XYLOPHONE.value(), SoundCategory.BLOCKS,
                            Math.min(0.62F, 0.25F + (float) ev.intensity * 0.015F), 1.45F);
                    sw.playSound(null, field.toWorldX(ev.u, ev.w), field.toWorldY(ev.y), field.toWorldZ(ev.u, ev.w),
                            SoundEvents.BLOCK_CHAIN_HIT, SoundCategory.BLOCKS,
                            Math.min(0.55F, 0.20F + (float) ev.intensity * 0.012F), 1.25F);
                    break;
                case NET_HIT: {
                    forceSync = true;
                    double wx = field.toWorldX(ev.u, ev.w);
                    double wy = field.toWorldY(ev.y);
                    double wz = field.toWorldZ(ev.u, ev.w);
                    sw.playSound(null, wx, wy, wz,
                            SoundEvents.BLOCK_WOOL_BREAK, SoundCategory.BLOCKS,
                            Math.min(0.48F, 0.18F + (float) ev.intensity * 0.012F), 0.78F);
                    BlockPos goalPos = BlockPos.ofFloored(
                            field.toWorldX(ev.goalSide * (field.halfLength + field.goalDepth), 0.0),
                            field.originY,
                            field.toWorldZ(ev.goalSide * (field.halfLength + field.goalDepth), 0.0));
                    Soccer.broadcastNetHit(this, goalPos, ev.u, ev.y, ev.w, ev.intensity);
                    break;
                }
                case GROUND_BOUNCE:
                    cancelCloseup();
                    if (ev.intensity > 2.2) {
                        sw.playSound(null, getX(), getY(), getZ(),
                                SoundEvents.BLOCK_WOOL_HIT, SoundCategory.BLOCKS,
                                Math.min(0.42F, 0.08F + (float) ev.intensity * 0.025F), 0.72F);
                    }
                    break;
                case WALL_HIT:
                    forceSync = true;
                    cancelCloseup();
                    if (ev.intensity > 1.5) {
                        sw.playSound(null, getX(), getY(), getZ(),
                                SoundEvents.BLOCK_WOOD_HIT, SoundCategory.BLOCKS,
                                Math.min(0.45F, 0.10F + (float) ev.intensity * 0.020F), 0.90F);
                    }
                    break;
                case GOAL_SCORED:
                    forceSync = true;
                    onGoalScored(sw, ev.scoringTeam);
                    break;
                default:
                    break;
            }
        }

        if (closeup != null) {
            if (!closeup.matches(sim)) cancelCloseup();
            else if (sim.scoringTeam != 0) closeup = null;
        }

        // Penalty in-flight miss detection (ball missed wide/over endline or stopped before goal line).
        if (matchMode.mode() == SoccerMatchMode.Mode.PENALTY_SHOOTOUT
                && matchMode.phase() == SoccerMatchMode.Phase.PENALTY_IN_FLIGHT) {
            penaltyFlightTicks++;
            if (penaltyFlightTicks >= 8
                    && ((Math.abs(sim.u) > field.halfLength + 0.4 && !sim.inNet)
                    || (sim.speed() < 0.35 && sim.y <= field.ballRadius + 0.15))) {
                matchMode.resolvePenaltyAttempt(SoccerMatchMode.PenaltyOutcome.MISSED);
                forceSync = true;
            }
        }

        // Standard out-of-bounds adjudication in formal 3v3 / 5v5 matches (never in sandbox free-play).
        if (fieldBound && matchMode.mode().isTeamMatch() && matchMode.phase() == SoccerMatchMode.Phase.PLAYING
                && !isGoalLocked()) {
            SoccerFieldSpec.OutOfBoundsKind oob = field.checkOutOfBounds(sim.u, sim.y, sim.w, sim.inNet);
            if (oob != SoccerFieldSpec.OutOfBoundsKind.NONE) {
                triggerOutOfBoundsRestart(sw, oob);
                forceSync = true;
            }
        }

        // Recover ONLY pitch-bound balls if cleared low fence far away. Free balls stay free forever!
        if (fieldBound && (Math.abs(sim.u) > field.outerWallHalfLength() + 12.0
                || Math.abs(sim.w) > field.outerWallHalfWidth() + 12.0
                || sim.y < -6.0)) {
            resetToCenter();
            return;
        }

        ticksSinceSync++;
        double spd = sim.speed();
        int interval = spd > 6.0 ? 1 : (spd > 0.05 ? 2 : 10);
        syncEntityFromSim(forceSync || ticksSinceSync >= interval);
    }

    private void enforcePreMatchPlayerAnchors(ServerWorld sw) {
        if (preMatchPlayerAnchors.isEmpty() || sw.getServer() == null) {
            return;
        }
        java.util.Iterator<java.util.Map.Entry<UUID, Vec3d>> it = preMatchPlayerAnchors.entrySet().iterator();
        while (it.hasNext()) {
            java.util.Map.Entry<UUID, Vec3d> e = it.next();
            ServerPlayerEntity p = sw.getServer().getPlayerManager().getPlayer(e.getKey());
            if (p == null || !p.isAlive() || p.isSpectator() || p.getWorld() != sw) {
                it.remove();
                continue;
            }
            Vec3d anchor = e.getValue();
            p.setVelocity(0.0, Math.min(0.0, p.getVelocity().y), 0.0);
            p.fallDistance = 0.0F;
            p.velocityModified = true;
            double dx = p.getX() - anchor.x;
            double dz = p.getZ() - anchor.z;
            double dy = Math.abs(p.getY() - anchor.y);
            if (dx * dx + dz * dz > 0.22 * 0.22 || dy > 0.45) {
                // Preserve player's current yaw/pitch so camera look stays completely smooth and non-snapping.
                p.networkHandler.requestTeleport(anchor.x, anchor.y, anchor.z, p.getYaw(), p.getPitch());
            }
        }
    }

    private LivingEntity resolveLivingActor(ServerWorld sw, UUID id) {
        if (sw == null || id == null) {
            return null;
        }
        if (sw.getServer() != null) {
            ServerPlayerEntity p = sw.getServer().getPlayerManager().getPlayer(id);
            if (p != null && p.getWorld() == sw) {
                return p;
            }
        }
        Entity e = sw.getEntity(id);
        return e instanceof LivingEntity ? (LivingEntity) e : null;
    }

    private void triggerOutOfBoundsRestart(ServerWorld sw, SoccerFieldSpec.OutOfBoundsKind oob) {
        int touchTeam = lastTouchTeam;
        if (touchTeam == SoccerFieldSpec.TEAM_NONE && possession.lastKickerId() != null) {
            Soccer.SoccerMaidBridge b = Soccer.maidBridge();
            touchTeam = b != null ? b.teamOfActor(sw, this, possession.lastKickerId())
                    : fallbackTeamOf(possession.lastKickerId());
        }
        SoccerMatchMode.RestartType rType;
        int awardedTeam;
        int endSide = 0;
        if (oob == SoccerFieldSpec.OutOfBoundsKind.SIDELINE) {
            rType = SoccerMatchMode.RestartType.THROW_IN;
            awardedTeam = touchTeam == SoccerFieldSpec.TEAM_RED
                    ? SoccerFieldSpec.TEAM_BLUE
                    : SoccerFieldSpec.TEAM_RED;
            field.computeThrowInSpot(sim.u, sim.w, outSpotScratch);
        } else {
            endSide = (oob == SoccerFieldSpec.OutOfBoundsKind.ENDLINE_BLUE_GOAL)
                    ? SoccerFieldSpec.TEAM_BLUE
                    : SoccerFieldSpec.TEAM_RED;
            if (touchTeam == endSide) {
                rType = SoccerMatchMode.RestartType.CORNER_KICK;
                awardedTeam = -endSide;
                field.computeCornerSpot(endSide, sim.w, outSpotScratch);
            } else {
                rType = SoccerMatchMode.RestartType.GOAL_KICK;
                awardedTeam = endSide;
                field.computeGoalKickSpot(endSide, sim.w, outSpotScratch);
            }
        }
        if (!matchMode.triggerOutOfBounds(rType, awardedTeam, outSpotScratch[0], outSpotScratch[1], endSide)) {
            return;
        }
        cancelCloseup();
        possession.reset(age);
        sw.playSound(null, getX(), getY(), getZ(),
                SoundEvents.BLOCK_NOTE_BLOCK_FLUTE.value(), SoundCategory.PLAYERS, 0.50F, 1.85F);
        String msgKey;
        if (rType == SoccerMatchMode.RestartType.CORNER_KICK) {
            msgKey = awardedTeam == SoccerFieldSpec.TEAM_BLUE
                    ? "hud.ballsports.soccer.corner_blue" : "hud.ballsports.soccer.corner_red";
        } else if (rType == SoccerMatchMode.RestartType.GOAL_KICK) {
            msgKey = awardedTeam == SoccerFieldSpec.TEAM_BLUE
                    ? "hud.ballsports.soccer.goal_kick_blue" : "hud.ballsports.soccer.goal_kick_red";
        } else {
            msgKey = awardedTeam == SoccerFieldSpec.TEAM_BLUE
                    ? "hud.ballsports.soccer.throw_in_blue" : "hud.ballsports.soccer.throw_in_red";
        }
        Text notice = Text.translatable(msgKey).formatted(
                awardedTeam == SoccerFieldSpec.TEAM_BLUE ? Formatting.AQUA : Formatting.RED, Formatting.BOLD);
        for (ServerPlayerEntity p : sw.getPlayers()) {
            if (p != null && p.squaredDistanceTo(this) <= 84.0 * 84.0) {
                p.sendMessage(notice, true);
            }
        }
        pushTrackedState(false);
    }

    private void onGoalScored(ServerWorld sw, int scoringTeam) {
        if (matchMode.mode().isTeamMatch()) {
            if (!matchMode.recordMatchGoal(scoringTeam)) {
                return;
            }
        } else if (matchMode.mode() == SoccerMatchMode.Mode.PENALTY_SHOOTOUT) {
            if (matchMode.phase() == SoccerMatchMode.Phase.PENALTY_IN_FLIGHT) {
                matchMode.resolvePenaltyAttempt(scoringTeam == matchMode.currentTurnTeam()
                        ? SoccerMatchMode.PenaltyOutcome.GOAL
                        : SoccerMatchMode.PenaltyOutcome.MISSED);
            } else {
                return;
            }
        } else {
            rules.recordGoal(scoringTeam);
        }
        UUID scorerId = possession.carrierId() != null ? possession.carrierId() : possession.lastKickerId();
        possession.enterGoalLock(age);
        playGoalCelebrationFeedback(sw, scoringTeam, scorerId);
        Soccer.SoccerMaidBridge bridge = Soccer.maidBridge();
        if (bridge != null) {
            bridge.onMatchGoal(sw, this, scoringTeam, scorerId);
        }
    }

    private void playGoalCelebrationFeedback(ServerWorld sw, int scoringTeam, UUID scorerId) {
        // Restrained harmonic chime/harp celebration accent (volume <= 0.65F).
        sw.playSound(null, getX(), getY(), getZ(),
                SoundEvents.BLOCK_NOTE_BLOCK_CHIME.value(), SoundCategory.PLAYERS, 0.58F, 1.0F);
        sw.playSound(null, getX(), getY(), getZ(),
                SoundEvents.BLOCK_NOTE_BLOCK_HARP.value(), SoundCategory.PLAYERS, 0.52F, 1.25F);
        sw.playSound(null, getX(), getY(), getZ(),
                SoundEvents.BLOCK_NOTE_BLOCK_CHIME.value(), SoundCategory.PLAYERS, 0.45F, 1.50F);

        // Guaranteed net shockwave ripple even on soft tap-in or deflected goals.
        if (fieldBound) {
            int goalSide = scoringTeam == SoccerFieldSpec.TEAM_RED ? 1 : -1;
            BlockPos goalPos = BlockPos.ofFloored(
                    field.toWorldX(goalSide * (field.halfLength + field.goalDepth), 0.0),
                    field.originY,
                    field.toWorldZ(goalSide * (field.halfLength + field.goalDepth), 0.0));
            double rippleSpeed = Math.max(18.0, Math.min(30.0, sim.speed() + 10.0));
            Soccer.broadcastNetHit(this, goalPos, sim.u, Math.max(0.45, sim.y), sim.w, rippleSpeed);
        }

        // Goal mouth star burst + celebratory particles.
        double gx = getX();
        double gy = getY() + 0.55;
        double gz = getZ();
        sw.spawnParticles(ParticleTypes.HAPPY_VILLAGER, gx, gy, gz, 22, 1.1, 0.65, 1.1, 0.08);
        sw.spawnParticles(ParticleTypes.FIREWORK, gx, gy + 0.35, gz, 18, 0.55, 0.45, 0.55, 0.14);
        sw.spawnParticles(ParticleTypes.NOTE, gx, gy + 0.85, gz, 8, 0.9, 0.35, 0.9, 0.05);
        for (int i = 0; i < 12; i++) {
            double ang = (Math.PI * 2.0 * i) / 12.0;
            sw.spawnParticles(ParticleTypes.END_ROD, gx, gy + 0.2, gz, 0,
                    Math.cos(ang) * 0.22, 0.10 + (i % 3) * 0.04, Math.sin(ang) * 0.22, 1.0);
        }

        if (scorerId != null) {
            Entity scorer = sw.getServer() != null ? sw.getServer().getPlayerManager().getPlayer(scorerId) : null;
            if (scorer == null) {
                scorer = sw.getEntity(scorerId);
            }
            if (scorer instanceof LivingEntity && scorer.isAlive()) {
                Soccer.SoccerMaidBridge bridge = Soccer.maidBridge();
                int scorerTeam = bridge != null ? bridge.teamOfActor(sw, this, scorerId) : SoccerFieldSpec.TEAM_NONE;
                if (scorerTeam == SoccerFieldSpec.TEAM_NONE || scorerTeam == scoringTeam) {
                    Soccer.broadcastCelebration(scorer, this, ++celebrationIndex);
                    sw.spawnParticles(ParticleTypes.END_ROD,
                            scorer.getX(), scorer.getY() + 1.4, scorer.getZ(),
                            10, 0.45, 0.35, 0.45, 0.06);
                    sw.spawnParticles(ParticleTypes.HAPPY_VILLAGER,
                            scorer.getX(), scorer.getY() + 1.2, scorer.getZ(),
                            10, 0.45, 0.35, 0.45, 0.05);
                }
            }
        }
    }

    private void playVictoryChime(ServerWorld sw) {
        sw.playSound(null, getX(), getY(), getZ(),
                SoundEvents.BLOCK_NOTE_BLOCK_CHIME.value(), SoundCategory.PLAYERS, 0.62F, 1.2F);
        sw.playSound(null, getX(), getY(), getZ(),
                SoundEvents.BLOCK_NOTE_BLOCK_HARP.value(), SoundCategory.PLAYERS, 0.55F, 1.5F);
    }

    private void notifyBoundScoreboardFinished(ServerWorld sw) {
        if (scoreboardPos != null && sw.isChunkLoaded(scoreboardPos)) {
            net.minecraft.block.entity.BlockEntity be = LoadedBlocks.entity(sw, scoreboardPos);
            if (be instanceof ScoreboardBlockEntity) {
                ((ScoreboardBlockEntity) be).updateSoccerLiveSnapshot(
                        scoreRed(), scoreBlue(), matchMode.remainingSeconds(), true, matchMode.winnerTeam());
            }
        }
    }

    private void broadcastResultMessage(ServerWorld sw, int winnerTeam) {
        String key = winnerTeam == SoccerFieldSpec.TEAM_RED
                ? "hud.ballsports.soccer.winner_red"
                : (winnerTeam == SoccerFieldSpec.TEAM_BLUE
                ? "hud.ballsports.soccer.winner_blue"
                : "hud.ballsports.soccer.winner_draw");
        Text msg = Text.translatable(key).formatted(Formatting.GOLD, Formatting.BOLD);
        for (ServerPlayerEntity p : sw.getPlayers()) {
            if (p != null && p.squaredDistanceTo(this) <= 84.0 * 84.0) {
                p.sendMessage(msg, false);
            }
        }
    }

    /** A tactical touch is valid for this carrier and this simulation tick only. */
    public void guideMaidDribble(UUID id, boolean shield, boolean sprint) {
        guidedMaid = id;
        maidGuideTick = age;
        maidShield = shield;
        maidSprint = sprint;
    }

    private boolean assignedKeeper(ServerWorld sw, Soccer.SoccerMaidBridge bridge, UUID id, int team) {
        if (bridge != null && bridge.teamOfActor(sw, this, id) != SoccerFieldSpec.TEAM_NONE) {
            return bridge.isKeeper(sw, this, id);
        }
        boolean red = team == SoccerFieldSpec.TEAM_RED;
        return Integer.valueOf(SoccerFieldSpec.ROLE_GK).equals(SoccerFieldSpec.playerKickoffRoles(
                red ? fallbackRedIds : fallbackBlueIds, red ? fallbackRedLineup : fallbackBlueLineup,
                matchMode.mode() == SoccerMatchMode.Mode.MATCH_5V5).get(id));
    }

    private boolean updatePossession(ServerWorld sw) {
        boolean forceSync = false;
        Box box = getBoundingBox().expand(3.8, 2.0, 3.8);
        List<PlayerEntity> nearbyPlayers = LoadedArea.entities(sw, PlayerEntity.class, box,
                p -> p != null && p.isAlive() && !p.isSpectator());

        // Merge player candidates with O(<=6) active match maids from compat-maid bridge (zero LivingEntity scan).
        Soccer.SoccerMaidBridge bridge = Soccer.maidBridge();
        List<LivingEntity> matchActors = bridge != null && matchMode.mode() != SoccerMatchMode.Mode.SANDBOX
                ? bridge.activeMatchActors(sw, this)
                : null;

        UUID carrierId = possession.carrierId();
        LivingEntity carrier = null;
        if (carrierId != null) {
            for (PlayerEntity p : nearbyPlayers) {
                if (p.getUuid().equals(carrierId)) {
                    carrier = p;
                    break;
                }
            }
            if (carrier == null && matchActors != null) {
                for (int i = 0; i < matchActors.size(); i++) {
                    LivingEntity m = matchActors.get(i);
                    if (m != null && m.isAlive() && m.getUuid().equals(carrierId)
                            && m.squaredDistanceTo(this) <= 4.6 * 4.6) {
                        carrier = m;
                        break;
                    }
                }
            }
            if (carrier == null) {
                possession.releaseIfCarrier(carrierId, age);
            }
        }

        // Proximity only traps loose balls. A controlled carrier requires an explicit tackle.
        LivingEntity best = null;
        double bestDist = Double.MAX_VALUE;
        for (PlayerEntity p : nearbyPlayers) {
            if (possession.state() == SoccerPossessionState.State.CONTROLLED) break;
            if (isContactBlocked(sw, p.getUuid())) {
                continue;
            }
            double pu = fieldBound ? field.toLocalU(p.getX(), p.getZ()) : p.getX();
            double pw = fieldBound ? field.toLocalW(p.getX(), p.getZ()) : p.getZ();
            double d = Math.hypot(sim.u - pu, sim.w - pw);
            // A nearby keeper gets first use of hands before a generic foot trap consumes the ball.
            if (fieldBound && matchMode.mode().isTeamMatch() && carrierId == null && d <= SoccerPossessionState.ACQUIRE_RADIUS) {
                int team = teamOfActor(sw, p.getUuid());
                if (team != SoccerFieldSpec.TEAM_NONE && field.isInsideOwnPenaltyBox(pu, pw, team)
                        && field.isInsideOwnPenaltyBox(sim.u, sim.w, team) && assignedKeeper(sw, bridge, p.getUuid(), team)) {
                    if (tryActorGkHold(p, team, SoccerPossessionState.PLAYER_GK_HOLD_MAX_TICKS)) return true;
                    if (sim.speed() > SoccerGoalPredictor.GK_HOLD_MAX_CATCH_SPEED_MS) continue;
                }
            }
            if (d < bestDist && possession.canTrapFrom(sim.u - pu, sim.w - pw, sim.vu, sim.vw)
                    && possession.canAcquire(p.getUuid(), age) && !p.getUuid().equals(possession.carrierId())) {
                bestDist = d;
                best = p;
            }
        }
        // During team matches, AI maids do NOT auto-steal inside updatePossession — they only pick up FREE balls here,
        // and contest a controlled carrier explicitly via SoccerMaidCoordinator after passing windup/cooldown/jockey checks.
        if (matchActors != null && matchMode.mode().isTeamMatch()
                && possession.state() != SoccerPossessionState.State.CONTROLLED) {
            for (int i = 0; i < matchActors.size(); i++) {
                LivingEntity m = matchActors.get(i);
                if (m == null || !m.isAlive()) continue;
                if (isContactBlocked(sw, m.getUuid())) {
                    continue;
                }
                if (bridge != null && bridge.shouldMaidYieldFreeBall(sw, this, m.getUuid())) {
                    continue;
                }
                double mu = fieldBound ? field.toLocalU(m.getX(), m.getZ()) : m.getX();
                double mw = fieldBound ? field.toLocalW(m.getX(), m.getZ()) : m.getZ();
                double d = Math.hypot(sim.u - mu, sim.w - mw);
                Vec3d body = Vec3d.fromPolar(0, m.bodyYaw);
                if (fieldBound && !SoccerPossessionState.inFront(sim.u - mu, sim.w - mw,
                        field.vecToLocalU(body.x, body.z), field.vecToLocalW(body.x, body.z))) continue;
                if (d < bestDist && possession.canTrapFrom(sim.u - mu, sim.w - mw, sim.vu, sim.vw)
                        && possession.canAcquire(m.getUuid(), age) && !m.getUuid().equals(possession.carrierId())) {
                    bestDist = d;
                    best = m;
                }
            }
        }

        if (best != null) {
            double pu = fieldBound ? field.toLocalU(best.getX(), best.getZ()) : best.getX();
            double pw = fieldBound ? field.toLocalW(best.getX(), best.getZ()) : best.getZ();
            Vec3d pv = best.getVelocity().multiply(20.0);
            double pvu = fieldBound ? field.vecToLocalU(pv.x, pv.z) : pv.x;
            double pvw = fieldBound ? field.vecToLocalW(pv.x, pv.z) : pv.z;
            double dist = Math.hypot(sim.u - pu, sim.w - pw);
            double localY = fieldBound ? sim.y : (sim.y - best.getY());
            int diff = bridge != null ? bridge.matchDifficulty(sw, this) : 1;
            SoccerAerial.Reception reception = SoccerAerial.Reception.NONE;
            if (fieldBound && !(best instanceof PlayerEntity) && bridge != null
                    && matchMode.phase() == SoccerMatchMode.Phase.PLAYING && !bridge.isKeeper(sw, this, best.getUuid())) {
                localY = field.toWorldY(sim.y) - best.getY();
                reception = SoccerAerial.reception(localY, dist, sim.vy, facesBall(best, sim.u - pu, sim.w - pw));
                if (reception == SoccerAerial.Reception.HEAD) {
                    double side = SoccerFieldSpec.attackSign(teamOfActor(sw, best.getUuid()));
                    double du = side * field.halfLength - sim.u;
                    boolean shot = Math.hypot(du, sim.w) < 13;
                    double dw = shot ? -sim.w : -sim.w * .35;
                    return tryActorKick(best, SoccerPossessionState.KickAction.HEADER, shot ? .86F : .45F,
                            field.vecToWorldX(du, dw), field.vecToWorldZ(du, dw), shot ? 9 : -12, 0, shot, diff);
                }
                if (localY >= .60 && reception == SoccerAerial.Reception.NONE) return false;
            }
            int protTicks = SoccerPossessionState.stealProtectionTicksForDifficulty(diff);
            boolean acquired = possession.tryAcquire(best.getUuid(), pvu, pvw,
                    !(best instanceof PlayerEntity) || best.isSneaking(), best instanceof PlayerEntity && best.isSprinting(),
                    best instanceof PlayerEntity, protTicks, dist, localY, sim, age);
            if (acquired) {
                cancelCloseup();
                if (reception != SoccerAerial.Reception.NONE) {
                    boolean chest = reception == SoccerAerial.Reception.CHEST;
                    sim.vy = chest ? -2.2 : -1.35;
                    sim.setSpin(0, 0, 0);
                    Soccer.broadcastAnim(best, chest ? Soccer.ANIM_CHEST_TRAP
                            : Soccer.ANIM_THIGH_TRAP, .9F, (byte) 1);
                }
                if (fieldBound && !(best instanceof PlayerEntity)) {
                    int atkTeam = resolveAttackingTeam(sw, best);
                    SoccerTrajectoryGuard.guardBoundaryTouchVelocity(field, atkTeam,
                            sim.u, sim.y, sim.w, sim.vu, sim.vy, sim.vw, sim.wu, sim.wy, sim.ww,
                            trajectoryGuardScratch);
                    sim.setVelocity(trajectoryGuardScratch.outVu, trajectoryGuardScratch.outVy, trajectoryGuardScratch.outVw);
                    sim.setSpin(trajectoryGuardScratch.outWu, trajectoryGuardScratch.outWy, trajectoryGuardScratch.outWw);
                    sim.clampKickSpeedAndSpin();
                }
                recordActorTouch(sw, best.getUuid());
                notifyKickoffTouch(sw, best.getUuid());
                carrier = best;
                forceSync = true;
                sw.playSound(null, getX(), getY(), getZ(),
                        SoundEvents.BLOCK_WOOL_HIT, SoundCategory.PLAYERS,
                        best.isSneaking() ? 0.24F : 0.32F, best.isSneaking() ? 0.68F : 0.82F);
            }
        }

        if (carrier != null && !(carrier instanceof PlayerEntity) && fieldBound
                && field.toWorldY(sim.y) - carrier.getY() >= .60) return forceSync;
        if (carrier != null && carrier.getUuid().equals(possession.carrierId())) {
            if (carrier instanceof ServerPlayerEntity) {
                Soccer.markPlayerCarrying(carrier.getUuid());
            }
            double cu = fieldBound ? field.toLocalU(carrier.getX(), carrier.getZ()) : carrier.getX();
            double cw = fieldBound ? field.toLocalW(carrier.getX(), carrier.getZ()) : carrier.getZ();
            Vec3d cv = carrier.getVelocity().multiply(20.0);
            double cvu = fieldBound ? field.vecToLocalU(cv.x, cv.z) : cv.x;
            double cvw = fieldBound ? field.vecToLocalW(cv.x, cv.z) : cv.z;
            Vec3d look = Vec3d.fromPolar(0.0F, carrier instanceof PlayerEntity ? carrier.getYaw() : carrier.bodyYaw);
            double lu = fieldBound ? field.vecToLocalU(look.x, look.z) : look.x;
            double lw = fieldBound ? field.vecToLocalW(look.x, look.z) : look.z;
            boolean shield = carrier.isSneaking();
            boolean sprint = carrier.isSprinting() && !tired(carrier.getUuid());
            if (!(carrier instanceof PlayerEntity) && fieldBound) {
                if (!possession.allowMaidTouch(sim.u - cu, sim.w - cw, lu, lw, age)) {
                    return forceSync || possession.carrierId() == null;
                }
                boolean guided = maidGuideTick == age && carrier.getUuid().equals(guidedMaid);
                shield = !guided || maidShield;
                sprint = guided && maidSprint && !tired(carrier.getUuid());
            }
            // Entity velocities can already include ground drag. Match the actual stride between touches.
            if (previousCarryTick == age - 1 && carrier.getUuid().equals(previousCarrier)) {
                cvu = (cu - previousCarrierU) / SoccerPhysics.TICK_DT;
                cvw = (cw - previousCarrierW) / SoccerPhysics.TICK_DT;
            }
            previousCarrier = carrier.getUuid();
            previousCarryTick = age;
            previousCarrierU = cu;
            previousCarrierW = cw;
            double carrierLocalY = fieldBound ? sim.y : (sim.y - carrier.getY());
            double prevVu = sim.vu;
            double prevVw = sim.vw;
            SoccerPossessionState.TouchResult touch = possession.applyDribbleTouch(
                    sim, carrierLocalY, cu, cw, cvu, cvw, lu, lw,
                    shield, sprint, age);
            if (fieldBound && !(carrier instanceof PlayerEntity)
                    && (touch == SoccerPossessionState.TouchResult.PUSH
                    || touch == SoccerPossessionState.TouchResult.CUTBACK)) {
                if (shield && touch == SoccerPossessionState.TouchResult.PUSH) {
                    double nearest = 3.2, pressure = 0;
                    for (PlayerEntity opponent : nearbyPlayers) {
                        if (teamOfActor(sw, opponent.getUuid()) != -teamOfActor(sw, carrier.getUuid())) continue;
                        double du = field.toLocalU(opponent.getX(), opponent.getZ()) - cu;
                        double dw = field.toLocalW(opponent.getX(), opponent.getZ()) - cw;
                        double gap = Math.hypot(du, dw);
                        if (gap < nearest) {
                            nearest = gap;
                            pressure = lu * dw - lw * du;
                        }
                    }
                    // Nudge laterally on a real touch, leaving the ball free between strides.
                    if (nearest < 3.2) {
                        double offset = lu * (sim.w - cw) - lw * (sim.u - cu);
                        double target = Math.copySign(.38, pressure == 0 ? 1 : -pressure);
                        double lateral = Math.max(-2.6, Math.min(2.6, (target - offset) * 6));
                        sim.vu -= lw * lateral;
                        sim.vw += lu * lateral;
                    }
                }
                int atkTeam = resolveAttackingTeam(sw, carrier);
                SoccerTrajectoryGuard.guardBoundaryTouchVelocity(field, atkTeam,
                        sim.u, sim.y, sim.w, sim.vu, sim.vy, sim.vw, sim.wu, sim.wy, sim.ww,
                        trajectoryGuardScratch);
                sim.setVelocity(trajectoryGuardScratch.outVu, trajectoryGuardScratch.outVy, trajectoryGuardScratch.outVw);
                sim.setSpin(trajectoryGuardScratch.outWu, trajectoryGuardScratch.outWy, trajectoryGuardScratch.outWw);
                sim.clampKickSpeedAndSpin();
            }
            if (touch == SoccerPossessionState.TouchResult.PUSH) {
                recordActorTouch(sw, carrier.getUuid());
                forceSync = true;
                float tapIntensity = sprint ? 1.0F : (shield ? 0.45F : 0.72F);
                Soccer.broadcastAnim(carrier, Soccer.ANIM_DRIBBLE_TAP, tapIntensity, (byte) 0);
                sw.playSound(null, getX(), getY(), getZ(),
                        SoundEvents.BLOCK_WOOL_HIT, SoundCategory.PLAYERS, 0.22F,
                        sprint ? 0.95F : (shield ? 0.68F : 0.80F));
                if (sprint) {
                    sw.playSound(null, getX(), getY(), getZ(),
                            SoundEvents.BLOCK_GRASS_STEP, SoundCategory.PLAYERS, 0.18F, 1.12F);
                }
            } else if (touch == SoccerPossessionState.TouchResult.CUTBACK) {
                recordActorTouch(sw, carrier.getUuid());
                forceSync = true;
                double cross = prevVu * lw - prevVw * lu;
                byte cutFoot = cross >= 0.0 ? (byte) 1 : (byte) -1;
                float cutIntensity = sprint ? 1.0F : (shield ? 0.65F : 0.85F);
                Soccer.broadcastAnim(carrier, Soccer.ANIM_CUTBACK, cutIntensity, cutFoot);
                sw.playSound(null, getX(), getY(), getZ(),
                        SoundEvents.BLOCK_WOOL_HIT, SoundCategory.PLAYERS, 0.30F, 1.12F);
                sw.playSound(null, getX(), getY(), getZ(),
                        SoundEvents.BLOCK_GRASS_STEP, SoundCategory.PLAYERS, 0.26F, 0.95F);
                scratchBlockPos.set((int) Math.floor(getX()), (int) Math.floor(getY() - 0.12), (int) Math.floor(getZ()));
                BlockState under = LoadedBlocks.stateIfLoaded(sw, scratchBlockPos);
                BlockState chip = (under != null && !under.isAir()) ? under : Blocks.GRASS_BLOCK.getDefaultState();
                int count = sprint ? 7 : (shield ? 3 : 5);
                sw.spawnParticles(new BlockStateParticleEffect(ParticleTypes.BLOCK, chip),
                        getX(), getY() + 0.06, getZ(), count, 0.14, 0.04, 0.14, 0.05);
            }
            // A driven dribble must clear the same corridor as a shot.
            if (fieldBound && (touch == SoccerPossessionState.TouchResult.PUSH || touch == SoccerPossessionState.TouchResult.CUTBACK)
                    && closeup == null && (age - lastCloseupTick >= CLOSEUP_COOLDOWN_TICKS)) {
                int atkTeam = resolveAttackingTeam(sw, carrier);
                double targetGoalU = atkTeam == SoccerFieldSpec.TEAM_RED ? field.halfLength : -field.halfLength;
                double atkDir = atkTeam == SoccerFieldSpec.TEAM_RED ? 1.0 : -1.0;
                double distToGoalLine = (targetGoalU - sim.u) * atkDir;
                if (distToGoalLine >= 0.0 && distToGoalLine <= 4.2
                        && Math.abs(sim.w) <= field.halfGoalWidth - 0.12
                        && sim.vu * atkDir >= 2.6) {
                    List<SoccerGoalPredictor.DefenderSnapshot> opps = collectPredictionOpponents(sw, carrier, atkTeam);
                    SoccerGoalPredictor.PredictionResult dribPred = SoccerGoalPredictor.predict(
                            sim, field, atkTeam, opps, goalPredictorScratch);
                    if (dribPred.eligibleForCloseup) {
                        lastCloseupTick = age;
                        closeup = new SoccerCloseupTrack(field, dribPred, goalPredictorScratch);
                        Soccer.broadcastAnim(carrier, Soccer.ANIM_DRIBBLE_GOAL, 1.0F, (byte) 1);
                        Vec3d worldVel = getWorldVelocityMs();
                        Soccer.broadcastCloseup(carrier, this, Soccer.ANIM_DRIBBLE_GOAL, dribPred.goalTick,
                                field.toWorldX(dribPred.impactU, dribPred.impactW),
                                field.toWorldY(dribPred.impactY),
                                field.toWorldZ(dribPred.impactU, dribPred.impactW),
                                worldVel.x, worldVel.y, worldVel.z,
                                closeup);
                        playCloseupStrikeFeedback(sw, getX(), getY(), getZ());
                        if (bridge != null) {
                            bridge.onCloseupShot(sw, this, carrier, atkTeam);
                        }
                        forceSync = true;
                    }
                }
            }
        }
        return forceSync;
    }

    public void syncEntityFromSim(boolean broadcast) {
        double r = field.ballRadius;
        double wx = fieldBound ? field.toWorldX(sim.u, sim.w) : sim.u;
        double wy = fieldBound ? field.toWorldY(sim.y - r) : (sim.y - r);
        double wz = fieldBound ? field.toWorldZ(sim.u, sim.w) : sim.w;
        setPosition(wx, wy, wz);
        Vec3d velBlockPerTick = getWorldVelocityMs().multiply(SoccerPhysics.TICK_DT);
        setVelocity(velBlockPerTick);
        pushTrackedState(broadcast);
        if (broadcast) {
            motionRevision++;
            ticksSinceSync = 0;
            Soccer.broadcastMotion(this);
        }
    }

    private void pushTrackedState(boolean updateSpinTracker) {
        dataTracker.set(SYNC_MODE, possession.packedSyncMode());
        dataTracker.set(CARRIER_ID, carrierEntityId());
        dataTracker.set(SCORE_RED, scoreRed());
        dataTracker.set(SCORE_BLUE, scoreBlue());
        dataTracker.set(FIELD_BOUND, fieldBound);
        dataTracker.set(MATCH_MODE, matchMode.mode().id);
        int meta = matchMode.packHudMeta();
        if (dataTracker.get(MATCH_META) != meta) {
            dataTracker.set(MATCH_META, meta);
        }
        if (updateSpinTracker) {
            float sx = (float) (fieldBound ? field.vecToWorldX(sim.wu, sim.ww) : sim.wu);
            float sy = (float) sim.wy;
            float sz = (float) (fieldBound ? field.vecToWorldZ(sim.wu, sim.ww) : sim.ww);
            Vector3f prev = dataTracker.get(SPIN);
            float dx = sx - prev.x;
            float dy = sy - prev.y;
            float dz = sz - prev.z;
            if (dx * dx + dy * dy + dz * dz > 0.04F) {
                dataTracker.set(SPIN, new Vector3f(sx, sy, sz));
            }
        }
    }

    public Vec3d getAuthoritativeClientVelMs() {
        return clientAuthoritativeVelMs;
    }

    private void tickClient() {
        if (clientMotionGraceTicks > 0) {
            clientMotionGraceTicks--;
        }
        prevSpinQuat.set(spinQuat);
        if (clientMotionRevision == 0) {
            Vector3f trackedSpin = dataTracker.get(SPIN);
            clientSpinRad = new Vec3d(trackedSpin.x, trackedSpin.y, trackedSpin.z);
        }

        float wx = (float) clientSpinRad.x;
        float wy = (float) clientSpinRad.y;
        float wz = (float) clientSpinRad.z;
        float wMag = (float) Math.sqrt(wx * wx + wy * wy + wz * wz);
        if (wMag > 1.0e-3F) {
            float angle = wMag * (float) (SoccerPhysics.TICK_DT);
            scratchDeltaQuat.rotationAxis(angle, wx / wMag, wy / wMag, wz / wMag);
            spinQuat.premul(scratchDeltaQuat).normalize();
        }

        // Sync client GK_HOLD chest/hand anchor cleanly (zero floating or clipping; client anim synced by SoccerClient).
        byte syncMode = packedMode();
        int holderId = carrierEntityId();
        if (syncMode == 5 && holderId >= 0) {
            Entity holder = getWorld().getEntityById(holderId);
            if (holder instanceof LivingEntity && holder.isAlive()) {
                LivingEntity gk = (LivingEntity) holder;
                Vec3d look = Vec3d.fromPolar(0.0F, gk.getBodyYaw());
                setPosition(gk.getX() + look.x * 0.46,
                        gk.getY() + gk.getStandingEyeHeight() * 0.60,
                        gk.getZ() + look.z * 0.46);
                hasClientTrackedPos = false;
                return;
            }
        }

        boolean bound = isFieldBound();
        SoccerFieldSpec spec = fieldSpec();
        SoccerPhysics.BallState pred = scratchClientPred;
        pred.scoringTeam = SoccerFieldSpec.TEAM_NONE;
        pred.inNet = false;

        Vec3d predictedPos;
        if (bound) {
            pred.setPosition(
                    spec.toLocalU(getX(), getZ()),
                    Math.max(spec.ballRadius, spec.toLocalY(getY() + spec.ballRadius)),
                    spec.toLocalW(getX(), getZ()));
            pred.setVelocity(
                    spec.vecToLocalU(clientVelMs.x, clientVelMs.z),
                    clientVelMs.y,
                    spec.vecToLocalW(clientVelMs.x, clientVelMs.z));
            pred.setSpin(
                    spec.vecToLocalU(clientSpinRad.x, clientSpinRad.z),
                    clientSpinRad.y,
                    spec.vecToLocalW(clientSpinRad.x, clientSpinRad.z));
            pred.onGround = clientGrounded;

            SoccerPhysics.stepClientPrediction(pred, spec, clientGrounded);
            clientGrounded = pred.onGround;
            clientVelMs = new Vec3d(
                    spec.vecToWorldX(pred.vu, pred.vw),
                    pred.vy,
                    spec.vecToWorldZ(pred.vu, pred.vw));
            predictedPos = new Vec3d(
                    spec.toWorldX(pred.u, pred.w),
                    spec.toWorldY(pred.y - spec.ballRadius),
                    spec.toWorldZ(pred.u, pred.w));
        } else {
            double r = FREE_WORLD_FRAME.ballRadius;
            pred.setPosition(getX(), getY() + r, getZ());
            pred.setVelocity(clientVelMs.x, clientVelMs.y, clientVelMs.z);
            pred.setSpin(clientSpinRad.x, clientSpinRad.y, clientSpinRad.z);
            pred.onGround = clientGrounded;
            World w = getWorld();
            SoccerFreeBallCollision.stepClientTick(pred, r,
                    (minX, minY, minZ, maxX, maxY, maxZ, out) ->
                            collectWorldBoxes(w, minX, minY, minZ, maxX, maxY, maxZ, out),
                    scratchBoxes);
            clientGrounded = pred.onGround;
            clientVelMs = new Vec3d(pred.vu, pred.vy, pred.vw);
            predictedPos = new Vec3d(pred.u, pred.y - r, pred.w);
        }

        if (hasClientTrackedPos) {
            double errSq = predictedPos.squaredDistanceTo(clientTrackedPos);
            if (errSq > 6.0 || (clientSnapPending && errSq > 0.45)) {
                predictedPos = clientTrackedPos;
            } else {
                // Crisp snap on cutback/kick velocity discontinuities to eliminate reverse rubberbanding.
                double blend = clientSnapPending ? 0.85 : (packedMode() > 0 && packedMode() < 4 ? 0.42 : 0.35);
                predictedPos = predictedPos.lerp(clientTrackedPos, blend);
            }
            hasClientTrackedPos = false;
            clientSnapPending = false;
        }
        if (bound) {
            double minY = spec.originY;
            if (predictedPos.y < minY && spec.isInsidePitchOrGoals(predictedPos.x, minY, predictedPos.z, 1.0)) {
                predictedPos = new Vec3d(predictedPos.x, minY, predictedPos.z);
            }
        }
        setPosition(predictedPos.x, predictedPos.y, predictedPos.z);

        // Enhanced high-speed trail during guaranteed-goal finisher flight or driven power shots (> 18.5 m/s).
        if (age < suppressTrailUntil) return;
        if (clientCloseupTrailTicks > 0) {
            clientCloseupTrailTicks--;
            if (packedMode() == 4 || clientVelMs.lengthSquared() < 36.0) {
                clientCloseupTrailTicks = 0;
            } else {
                getWorld().addParticle(ParticleTypes.END_ROD,
                        predictedPos.x, predictedPos.y + 0.18, predictedPos.z,
                        0.0, 0.005, 0.0);
                getWorld().addParticle(ParticleTypes.CLOUD,
                        predictedPos.x, predictedPos.y + 0.16, predictedPos.z,
                        0.0, 0.01, 0.0);
            }
        } else if ((age & 1) == 0 && clientVelMs.lengthSquared() > 18.5 * 18.5) {
            getWorld().addParticle(ParticleTypes.CLOUD,
                    predictedPos.x, predictedPos.y + 0.16, predictedPos.z,
                    0.0, 0.01, 0.0);
        }
    }

    private void collectWorldBoxes(World world, double minX, double minY, double minZ,
                                   double maxX, double maxY, double maxZ,
                                   List<SoccerFreeBallCollision.ObstacleBox> out) {
        int x0 = (int) Math.floor(minX);
        int y0 = (int) Math.floor(minY);
        int z0 = (int) Math.floor(minZ);
        int x1 = (int) Math.floor(maxX);
        int y1 = (int) Math.floor(maxY);
        int z1 = (int) Math.floor(maxZ);
        BlockPos.Mutable m = scratchBlockPos;
        for (int bx = x0; bx <= x1; bx++) {
            for (int bz = z0; bz <= z1; bz++) {
                if (!world.isChunkLoaded(m.set(bx, y0, bz))) {
                    continue;
                }
                for (int by = y0; by <= y1; by++) {
                    m.set(bx, by, bz);
                    BlockState st = world.getBlockState(m);
                    if (st.isAir()) {
                        continue;
                    }
                    VoxelShape shape = st.getCollisionShape(world, m);
                    if (shape.isEmpty()) {
                        continue;
                    }
                    final double rest;
                    final double rollDecel;
                    final double slideFriction;
                    if (st.isOf(Blocks.SAND) || st.isOf(Blocks.RED_SAND) || st.isOf(Blocks.GRAVEL)
                            || st.isOf(Blocks.SOUL_SAND) || st.isOf(Blocks.MUD)) {
                        rest = SoccerFreeBallCollision.RESTITUTION_SAND;
                        rollDecel = SoccerFreeBallCollision.ROLL_DECEL_SAND;
                        slideFriction = SoccerFreeBallCollision.SLIDE_FRICTION_SAND;
                    } else if (st.getRegistryEntry().isIn(BlockTags.PLANKS) || st.getRegistryEntry().isIn(BlockTags.LOGS) || st.getRegistryEntry().isIn(BlockTags.WOODEN_SLABS)
                            || st.getRegistryEntry().isIn(BlockTags.WOODEN_STAIRS) || st.getRegistryEntry().isIn(BlockTags.WOODEN_FENCES)) {
                        rest = SoccerFreeBallCollision.RESTITUTION_WOOD;
                        rollDecel = SoccerFreeBallCollision.ROLL_DECEL_WOOD;
                        slideFriction = SoccerFreeBallCollision.SLIDE_FRICTION_WOOD;
                    } else if (st.getRegistryEntry().isIn(BlockTags.BASE_STONE_OVERWORLD) || st.getRegistryEntry().isIn(BlockTags.STONE_BRICKS)
                            || st.getRegistryEntry().isIn(BlockTags.WALLS) || st.getRegistryEntry().isIn(BlockTags.TERRACOTTA)
                            || st.isOf(Blocks.STONE_SLAB) || st.isOf(Blocks.SMOOTH_STONE_SLAB)
                            || st.isOf(Blocks.COBBLESTONE_SLAB) || st.isOf(Blocks.LIME_CONCRETE)
                            || st.isOf(Blocks.GREEN_CONCRETE) || st.isOf(Blocks.WHITE_CONCRETE)
                            || st.isOf(Blocks.GRAY_CONCRETE) || st.isOf(Blocks.LIGHT_GRAY_CONCRETE)
                            || st.isOf(Blocks.IRON_BARS)) {
                        rest = SoccerFreeBallCollision.RESTITUTION_STONE;
                        rollDecel = SoccerFreeBallCollision.ROLL_DECEL_STONE;
                        slideFriction = SoccerFreeBallCollision.SLIDE_FRICTION_STONE;
                    } else if (st.isOf(Blocks.DIRT) || st.isOf(Blocks.COARSE_DIRT) || st.isOf(Blocks.ROOTED_DIRT)
                            || st.isOf(Blocks.PODZOL) || st.isOf(Blocks.FARMLAND)) {
                        rest = SoccerFreeBallCollision.RESTITUTION_DIRT;
                        rollDecel = SoccerFreeBallCollision.ROLL_DECEL_DIRT;
                        slideFriction = SoccerFreeBallCollision.SLIDE_FRICTION_DIRT;
                    } else {
                        rest = SoccerFreeBallCollision.RESTITUTION_TURF;
                        rollDecel = SoccerFreeBallCollision.ROLL_DECEL_TURF;
                        slideFriction = SoccerFreeBallCollision.SLIDE_FRICTION_TURF;
                    }
                    final int fbx = bx, fby = by, fbz = bz;
                    shape.forEachBox((sMinX, sMinY, sMinZ, sMaxX, sMaxY, sMaxZ) -> {
                        double wx0 = fbx + sMinX;
                        double wy0 = fby + sMinY;
                        double wz0 = fbz + sMinZ;
                        double wx1 = fbx + sMaxX;
                        double wy1 = fby + sMaxY;
                        double wz1 = fbz + sMaxZ;
                        if (wx1 >= minX && wx0 <= maxX && wy1 >= minY && wy0 <= maxY && wz1 >= minZ && wz0 <= maxZ) {
                            out.add(new SoccerFreeBallCollision.ObstacleBox(
                                    wx0, wy0, wz0, wx1, wy1, wz1, rest, rollDecel, slideFriction));
                        }
                    });
                }
            }
        }
    }

    public static SoccerFieldSpec findNearestField(World world, Vec3d near, double radius) {
        if (world == null || near == null) {
            return null;
        }
        double maxDistSq = radius * radius;
        SoccerFieldSpec best = null;
        double bestDistSq = Double.MAX_VALUE;
        for (SoccerGoalNetBlockEntity goal : Soccer.trackedGoals(world)) {
            if (goal == null || goal.isRemoved() || goal.getWorld() != world) {
                Soccer.untrackGoal(goal);
                continue;
            }
            if (!world.isChunkLoaded(goal.getPos())) {
                continue;
            }
            SoccerFieldSpec spec = goal.fieldSpec();
            double d = near.squaredDistanceTo(spec.originX, spec.originY, spec.originZ);
            if (d <= maxDistSq && d < bestDistSq) {
                bestDistSq = d;
                best = spec;
            }
        }
        return best;
    }

    @Override
    protected void writeCustomDataToNbt(NbtCompound nbt) {
        nbt.putBoolean("FieldBound", fieldBound);
        nbt.putDouble("OriginX", field.originX);
        nbt.putDouble("OriginY", field.originY);
        nbt.putDouble("OriginZ", field.originZ);
        nbt.putBoolean("AlongX", field.alongX);
        nbt.putInt("FieldPreset", field.preset().id);
        nbt.putInt("ScoreRed", scoreRed());
        nbt.putInt("ScoreBlue", scoreBlue());
        if (fieldBound && (field.length != field.preset().length || field.width != field.preset().width)) {
            nbt.putDouble("PitchLength", field.length);
            nbt.putDouble("PitchWidth", field.width);
        }
        nbt.putBoolean("ItemBacked", this.itemBacked);
        if (scoreboardPos != null) {
            nbt.putLong("ScoreboardPos", scoreboardPos.asLong());
        }
    }

    @Override
    protected void readCustomDataFromNbt(NbtCompound nbt) {
        fieldBound = nbt.getBoolean("FieldBound");
        if (fieldBound) {
            SoccerFieldSpec.Preset preset = nbt.contains("FieldPreset")
                    ? SoccerFieldSpec.Preset.byId(nbt.getInt("FieldPreset"))
                    : SoccerFieldSpec.Preset.SMALL_3V3;
            double x = nbt.getDouble("OriginX"), y = nbt.getDouble("OriginY"), z = nbt.getDouble("OriginZ");
            boolean alongX = nbt.getBoolean("AlongX");
            bindField(nbt.contains("PitchLength") && nbt.contains("PitchWidth")
                    ? SoccerFieldSpec.custom(x, y, z, alongX, nbt.getDouble("PitchLength"), nbt.getDouble("PitchWidth"))
                    : SoccerFieldSpec.forPreset(preset, x, y, z, alongX));
        } else {
            bindFreeWorld();
        }
        scoreboardPos = nbt.contains("ScoreboardPos") ? BlockPos.fromLong(nbt.getLong("ScoreboardPos")) : null;
        this.itemBacked = !nbt.contains("ItemBacked") || nbt.getBoolean("ItemBacked");
        rules.loadScores(nbt.getInt("ScoreRed"), nbt.getInt("ScoreBlue"));
        simInitialized = false;
        pushTrackedState(true);
    }
}
