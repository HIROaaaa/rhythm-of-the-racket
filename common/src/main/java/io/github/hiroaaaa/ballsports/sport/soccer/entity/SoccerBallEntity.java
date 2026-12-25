package io.github.hiroaaaa.ballsports.sport.soccer.entity;

import io.github.hiroaaaa.ballsports.core.util.LoadedArea;
import io.github.hiroaaaa.ballsports.core.util.LoadedBlocks;
import io.github.hiroaaaa.ballsports.sport.soccer.Soccer;
import io.github.hiroaaaa.ballsports.sport.soccer.block.SoccerGoalNetBlockEntity;
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerFieldSpec;
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerMatchRules;
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerPhysics;
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerPossessionState;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.data.TrackedData;
import net.minecraft.entity.data.TrackedDataHandlerRegistry;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Server-authoritative soccer ball entity with dual-mode (ground roll / air flight)
 * client motion prediction, soft-impulse possession, swept-sphere CCD physics,
 * and quaternion rolling rotation (zero gimbal lock).
 */
public final class SoccerBallEntity extends Entity {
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
    private static final TrackedData<Vector3f> SPIN =
            DataTracker.registerData(SoccerBallEntity.class, TrackedDataHandlerRegistry.VECTOR3F);

    private SoccerFieldSpec field = SoccerFieldSpec.standard(0.5, 0.0, 0.5, true);
    private boolean fieldBound;
    private final SoccerPhysics.BallState sim = new SoccerPhysics.BallState();
    private final SoccerPossessionState possession = new SoccerPossessionState();
    private final SoccerMatchRules rules = new SoccerMatchRules();

    private int motionRevision = 1;
    private int clientMotionRevision;
    private int clientMotionGraceTicks;
    private Vec3d clientTrackedPos = Vec3d.ZERO;
    private boolean hasClientTrackedPos;
    private boolean clientGrounded = true;
    private Vec3d clientVelMs = Vec3d.ZERO;
    private Vec3d clientSpinRad = Vec3d.ZERO;

    private final Quaternionf prevSpinQuat = new Quaternionf();
    private final Quaternionf spinQuat = new Quaternionf();
    private final Quaternionf scratchDeltaQuat = new Quaternionf();
    private final SoccerPhysics.BallState scratchClientPred = new SoccerPhysics.BallState();
    private final SoccerPhysics.Scratch physicsScratch = new SoccerPhysics.Scratch();
    private final List<SoccerPhysics.Event> tickEvents = new ArrayList<SoccerPhysics.Event>(4);

    private int ticksSinceSync;

    public SoccerBallEntity(EntityType<? extends SoccerBallEntity> type, World world) {
        super(type, world);
        this.setNoGravity(true);
    }

    @Override
    protected void initDataTracker(DataTracker.Builder builder) {
        builder.add(SYNC_MODE, (byte) 0);
        builder.add(CARRIER_ID, -1);
        builder.add(SCORE_RED, 0);
        builder.add(SCORE_BLUE, 0);
        builder.add(FIELD_ORIGIN, BlockPos.ORIGIN);
        builder.add(FIELD_ALONG_X, Boolean.TRUE);
        builder.add(SPIN, new Vector3f());
    }

    @Override
    public boolean shouldRender(double squaredDistance) {
        return squaredDistance < 144.0 * 144.0;
    }

    public SoccerFieldSpec fieldSpec() {
        if (getWorld().isClient && !fieldBound) {
            BlockPos bp = dataTracker.get(FIELD_ORIGIN);
            if (!bp.equals(BlockPos.ORIGIN)) {
                field = SoccerFieldSpec.standard(bp.getX() + 0.5, bp.getY(), bp.getZ() + 0.5,
                        dataTracker.get(FIELD_ALONG_X));
                fieldBound = true;
            }
        }
        return field;
    }

    public void bindField(SoccerFieldSpec spec) {
        this.field = spec;
        this.fieldBound = true;
        if (!getWorld().isClient) {
            BlockPos originPos = BlockPos.ofFloored(spec.originX, spec.originY, spec.originZ);
            dataTracker.set(FIELD_ORIGIN, originPos);
            dataTracker.set(FIELD_ALONG_X, spec.alongX);
        }
    }

    public byte packedMode() { return getWorld().isClient ? dataTracker.get(SYNC_MODE) : possession.packedSyncMode(); }
    public int scoreRed() { return getWorld().isClient ? dataTracker.get(SCORE_RED) : rules.scoreRed(); }
    public int scoreBlue() { return getWorld().isClient ? dataTracker.get(SCORE_BLUE) : rules.scoreBlue(); }
    public int motionRevision() { return motionRevision; }
    public UUID carrierUuid() { return possession.carrierId(); }
    public boolean isGoalLocked() { return rules.isGoalLocked() || packedMode() == 4; }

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
        return new Vec3d(
                field.vecToWorldX(sim.vu, sim.vw),
                sim.vy,
                field.vecToWorldZ(sim.vu, sim.vw));
    }

    public Vec3d getSpinRadPerSec() {
        if (getWorld().isClient) {
            return clientSpinRad;
        }
        return new Vec3d(
                field.vecToWorldX(sim.wu, sim.ww),
                sim.wy,
                field.vecToWorldZ(sim.wu, sim.ww));
    }

    public Quaternionf interpolatedSpin(float partialTick, Quaternionf out) {
        return prevSpinQuat.slerp(spinQuat, Math.max(0.0F, Math.min(1.0F, partialTick)), out);
    }

    public void resetToCenter() {
        rules.clearGoalLock();
        possession.reset(age);
        rules.placeAtCenter(sim, field);
        syncEntityFromSim(true);
    }

    public void resetToPenaltySpot(int defendingGoalSide, boolean clearScores) {
        if (clearScores) {
            rules.resetScores();
        } else {
            rules.clearGoalLock();
        }
        possession.reset(age);
        rules.placeAtPenaltySpot(sim, field, defendingGoalSide);
        syncEntityFromSim(true);
    }

    public void onPlayerDisconnect(UUID uuid) {
        possession.releaseIfCarrier(uuid, age);
        pushTrackedState();
    }

    public void handleKickAction(PlayerEntity player, SoccerPossessionState.KickAction action,
                                 float charge, double lookWorldX, double lookWorldZ,
                                 double pitchDeg, float yawSwipeDegPerTick) {
        if (getWorld().isClient || rules.isGoalLocked()) {
            return;
        }
        double lookU = field.vecToLocalU(lookWorldX, lookWorldZ);
        double lookW = field.vecToLocalW(lookWorldX, lookWorldZ);
        boolean ok = possession.executeKick(player.getUuid(), action, charge,
                lookU, lookW, pitchDeg, yawSwipeDegPerTick, sim, age);
        if (!ok) {
            return;
        }
        // Restrained crisp kick audio.
        ServerWorld sw = (ServerWorld) getWorld();
        if (action == SoccerPossessionState.KickAction.PASS) {
            sw.playSound(null, getX(), getY(), getZ(),
                    SoundEvents.BLOCK_WOOL_HIT, SoundCategory.PLAYERS, 0.42F, 0.85F + 0.18F * charge);
        } else if (action == SoccerPossessionState.KickAction.SHOOT) {
            sw.playSound(null, getX(), getY(), getZ(),
                    SoundEvents.BLOCK_WOOD_HIT, SoundCategory.PLAYERS, 0.50F, 0.72F + 0.25F * charge);
            sw.playSound(null, getX(), getY(), getZ(),
                    SoundEvents.ENTITY_PLAYER_ATTACK_KNOCKBACK, SoundCategory.PLAYERS,
                    0.35F + 0.22F * charge, 0.78F + 0.24F * charge);
            sw.spawnParticles(ParticleTypes.POOF, getX(), getY() + 0.15, getZ(),
                    4 + (int) (6 * charge), 0.12, 0.06, 0.12, 0.02);
        } else {
            sw.playSound(null, getX(), getY(), getZ(),
                    SoundEvents.BLOCK_WOOL_HIT, SoundCategory.PLAYERS, 0.30F, 0.65F);
        }
        syncEntityFromSim(true);
    }

    public void acceptClientMotion(int revision, Vec3d pos, Vec3d velMs, Vec3d spinRad,
                                   byte mode, int carrierId, int red, int blue) {
        if (revision < clientMotionRevision) {
            return;
        }
        clientMotionRevision = revision;
        clientMotionGraceTicks = 2;
        clientVelMs = velMs;
        clientSpinRad = spinRad;
        clientGrounded = (pos.y <= fieldSpec().originY + 0.035) && Math.abs(velMs.y) < 0.85;
        dataTracker.set(SYNC_MODE, mode);
        dataTracker.set(CARRIER_ID, carrierId);
        dataTracker.set(SCORE_RED, red);
        dataTracker.set(SCORE_BLUE, blue);
        clientTrackedPos = pos;
        hasClientTrackedPos = true;
        if (getPos().squaredDistanceTo(pos) > 4.5) {
            setPosition(pos.x, pos.y, pos.z);
            prevX = pos.x;
            prevY = pos.y;
            prevZ = pos.z;
            hasClientTrackedPos = false;
        }
    }

    @Override
    public void updateTrackedPositionAndAngles(double x, double y, double z, float yaw, float pitch, int steps) {
        if (getWorld().isClient) {
            if (clientMotionGraceTicks > 0) {
                return;
            }
            clientTrackedPos = new Vec3d(x, y, z);
            hasClientTrackedPos = true;
            return;
        }
        super.updateTrackedPositionAndAngles(x, y, z, yaw, pitch, steps);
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
        if (!fieldBound) {
            SoccerFieldSpec found = findNearestField(getWorld(), getPos(), 32.0);
            if (found != null) {
                bindField(found);
            } else {
                bindField(SoccerFieldSpec.standard(getX(), getY(), getZ(), true));
            }
            sim.setPosition(field.toLocalU(getX(), getZ()),
                    Math.max(field.ballRadius, field.toLocalY(getY() + field.ballRadius)),
                    field.toLocalW(getX(), getZ()));
        }

        ServerWorld sw = (ServerWorld) getWorld();
        if (rules.tick()) {
            resetToCenter();
            return;
        }

        possession.tickClock(age);
        if (!rules.isGoalLocked()) {
            updatePossession(sw);
        }

        SoccerPhysics.stepTick(sim, field, !rules.isGoalLocked(), tickEvents, physicsScratch);
        boolean forceSync = false;
        for (SoccerPhysics.Event ev : tickEvents) {
            switch (ev.kind) {
                case POST_HIT:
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
                    if (ev.intensity > 2.2) {
                        sw.playSound(null, getX(), getY(), getZ(),
                                SoundEvents.BLOCK_WOOL_HIT, SoundCategory.BLOCKS,
                                Math.min(0.42F, 0.08F + (float) ev.intensity * 0.025F), 0.72F);
                    }
                    break;
                case WALL_HIT:
                    forceSync = true;
                    if (ev.intensity > 1.5) {
                        sw.playSound(null, getX(), getY(), getZ(),
                                SoundEvents.BLOCK_WOOD_HIT, SoundCategory.BLOCKS,
                                Math.min(0.45F, 0.10F + (float) ev.intensity * 0.020F), 0.90F);
                    }
                    break;
                case GOAL_SCORED:
                    forceSync = true;
                    rules.recordGoal(ev.scoringTeam);
                    possession.enterGoalLock(age);
                    sw.playSound(null, getX(), getY(), getZ(),
                            SoundEvents.BLOCK_NOTE_BLOCK_CHIME.value(), SoundCategory.PLAYERS, 0.58F, 1.0F);
                    sw.playSound(null, getX(), getY(), getZ(),
                            SoundEvents.BLOCK_NOTE_BLOCK_HARP.value(), SoundCategory.PLAYERS, 0.52F, 1.25F);
                    sw.spawnParticles(ParticleTypes.HAPPY_VILLAGER, getX(), getY() + 0.5, getZ(),
                            18, 0.9, 0.5, 0.9, 0.06);
                    break;
                default:
                    break;
            }
        }

        // Recover if ball somehow cleared the low fence far away.
        if (Math.abs(sim.u) > field.halfLength + field.goalDepth + 12.0
                || Math.abs(sim.w) > field.halfWidth + 12.0
                || sim.y < -6.0) {
            resetToCenter();
            return;
        }

        ticksSinceSync++;
        double spd = sim.speed();
        boolean controlled = possession.state() == SoccerPossessionState.State.CONTROLLED;
        int interval = (spd > 6.0 || controlled) ? 1 : (spd > 0.05 ? 2 : 10);
        syncEntityFromSim(forceSync || ticksSinceSync >= interval);
    }

    private void updatePossession(ServerWorld sw) {
        Box box = getBoundingBox().expand(3.2, 2.0, 3.2);
        List<PlayerEntity> nearby = LoadedArea.entities(sw, PlayerEntity.class, box,
                p -> p != null && p.isAlive() && !p.isSpectator());

        UUID carrierId = possession.carrierId();
        PlayerEntity carrier = null;
        if (carrierId != null) {
            for (PlayerEntity p : nearby) {
                if (p.getUuid().equals(carrierId)) {
                    carrier = p;
                    break;
                }
            }
            if (carrier == null) {
                possession.releaseIfCarrier(carrierId, age);
            }
        }

        // Allow closest contesting player to acquire or steal according to cooldown rules.
        PlayerEntity best = null;
        double bestDist = Double.MAX_VALUE;
        for (PlayerEntity p : nearby) {
            double pu = field.toLocalU(p.getX(), p.getZ());
            double pw = field.toLocalW(p.getX(), p.getZ());
            double d = Math.hypot(sim.u - pu, sim.w - pw);
            if (d < bestDist && possession.canAcquire(p.getUuid(), age) && !p.getUuid().equals(possession.carrierId())) {
                bestDist = d;
                best = p;
            }
        }

        if (best != null) {
            double pu = field.toLocalU(best.getX(), best.getZ());
            double pw = field.toLocalW(best.getX(), best.getZ());
            Vec3d pv = best.getVelocity().multiply(20.0);
            double pvu = field.vecToLocalU(pv.x, pv.z);
            double pvw = field.vecToLocalW(pv.x, pv.z);
            double dist = Math.hypot(sim.u - pu, sim.w - pw);
            boolean acquired = possession.tryAcquire(best.getUuid(), pvu, pvw,
                    best.isSneaking(), best.isSprinting(), dist, sim.y, sim, age);
            if (acquired) {
                carrier = best;
                sw.playSound(null, getX(), getY(), getZ(),
                        SoundEvents.BLOCK_WOOL_HIT, SoundCategory.PLAYERS,
                        best.isSneaking() ? 0.24F : 0.32F, best.isSneaking() ? 0.68F : 0.82F);
            }
        }

        if (carrier != null && carrier.getUuid().equals(possession.carrierId())) {
            double cu = field.toLocalU(carrier.getX(), carrier.getZ());
            double cw = field.toLocalW(carrier.getX(), carrier.getZ());
            Vec3d cv = carrier.getVelocity().multiply(20.0);
            double cvu = field.vecToLocalU(cv.x, cv.z);
            double cvw = field.vecToLocalW(cv.x, cv.z);
            Vec3d look = Vec3d.fromPolar(0.0F, carrier.getYaw());
            double lu = field.vecToLocalU(look.x, look.z);
            double lw = field.vecToLocalW(look.x, look.z);
            boolean touched = possession.applySoftDribble(sim, cu, cw, cvu, cvw, lu, lw,
                    carrier.isSneaking(), carrier.isSprinting(), age);
            if (touched) {
                sw.playSound(null, getX(), getY(), getZ(),
                        SoundEvents.BLOCK_WOOL_HIT, SoundCategory.PLAYERS, 0.22F,
                        carrier.isSprinting() ? 0.92F : 0.76F);
            }
        }
    }

    private void syncEntityFromSim(boolean broadcast) {
        double wx = field.toWorldX(sim.u, sim.w);
        double wy = field.toWorldY(sim.y - field.ballRadius);
        double wz = field.toWorldZ(sim.u, sim.w);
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

    private void pushTrackedState() {
        pushTrackedState(true);
    }

    private void pushTrackedState(boolean updateSpinTracker) {
        dataTracker.set(SYNC_MODE, possession.packedSyncMode());
        dataTracker.set(CARRIER_ID, carrierEntityId());
        dataTracker.set(SCORE_RED, rules.scoreRed());
        dataTracker.set(SCORE_BLUE, rules.scoreBlue());
        if (updateSpinTracker) {
            float sx = (float) field.vecToWorldX(sim.wu, sim.ww);
            float sy = (float) sim.wy;
            float sz = (float) field.vecToWorldZ(sim.wu, sim.ww);
            Vector3f prev = dataTracker.get(SPIN);
            float dx = sx - prev.x;
            float dy = sy - prev.y;
            float dz = sz - prev.z;
            if (dx * dx + dy * dy + dz * dz > 0.04F) {
                dataTracker.set(SPIN, new Vector3f(sx, sy, sz));
            }
        }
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

        // Advance quaternion roll from angular velocity (rad/s * 0.05s) without gimbal lock.
        float wx = (float) clientSpinRad.x;
        float wy = (float) clientSpinRad.y;
        float wz = (float) clientSpinRad.z;
        float wMag = (float) Math.sqrt(wx * wx + wy * wy + wz * wz);
        if (wMag > 1.0e-3F) {
            float angle = wMag * (float) SoccerPhysics.TICK_DT;
            scratchDeltaQuat.rotationAxis(angle, wx / wMag, wy / wMag, wz / wMag);
            spinQuat.premul(scratchDeltaQuat).normalize();
        }

        SoccerFieldSpec spec = fieldSpec();
        SoccerPhysics.BallState pred = scratchClientPred;
        pred.scoringTeam = SoccerFieldSpec.TEAM_NONE;
        pred.inNet = false;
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

        Vec3d predictedPos = new Vec3d(
                spec.toWorldX(pred.u, pred.w),
                spec.toWorldY(pred.y - spec.ballRadius),
                spec.toWorldZ(pred.u, pred.w));

        if (hasClientTrackedPos) {
            double errSq = predictedPos.squaredDistanceTo(clientTrackedPos);
            if (errSq > 6.0) {
                predictedPos = clientTrackedPos;
            } else {
                double blend = packedMode() > 0 && packedMode() < 4 ? 0.50 : 0.35;
                predictedPos = predictedPos.lerp(clientTrackedPos, blend);
            }
            hasClientTrackedPos = false;
        }
        // Clamp rendered ball strictly above turf surface.
        double minY = spec.originY;
        if (predictedPos.y < minY && spec.isInsidePitchOrGoals(predictedPos.x, minY, predictedPos.z, 1.0)) {
            predictedPos = new Vec3d(predictedPos.x, minY, predictedPos.z);
        }
        setPosition(predictedPos.x, predictedPos.y, predictedPos.z);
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
        nbt.putInt("ScoreRed", rules.scoreRed());
        nbt.putInt("ScoreBlue", rules.scoreBlue());
    }

    @Override
    protected void readCustomDataFromNbt(NbtCompound nbt) {
        fieldBound = nbt.getBoolean("FieldBound");
        if (fieldBound) {
            bindField(SoccerFieldSpec.standard(
                    nbt.getDouble("OriginX"),
                    nbt.getDouble("OriginY"),
                    nbt.getDouble("OriginZ"),
                    nbt.getBoolean("AlongX")));
        }
        rules.loadScores(nbt.getInt("ScoreRed"), nbt.getInt("ScoreBlue"));
        pushTrackedState();
    }
}
