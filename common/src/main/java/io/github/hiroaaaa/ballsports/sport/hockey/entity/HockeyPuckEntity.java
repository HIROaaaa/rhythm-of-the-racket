package io.github.hiroaaaa.ballsports.sport.hockey.entity;

import io.github.hiroaaaa.ballsports.core.match.ScoreboardMatchRegistry;
import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;
import io.github.hiroaaaa.ballsports.core.util.LoadedArea;
import io.github.hiroaaaa.ballsports.sport.hockey.Hockey;
import io.github.hiroaaaa.ballsports.sport.hockey.HockeyMatchController;
import io.github.hiroaaaa.ballsports.sport.hockey.core.HockeyMatchState;
import io.github.hiroaaaa.ballsports.sport.hockey.block.HockeyGoalBlockEntity;
import io.github.hiroaaaa.ballsports.sport.hockey.core.HockeyPhysics;
import io.github.hiroaaaa.ballsports.sport.hockey.core.HockeyRinkSpec;
import io.github.hiroaaaa.ballsports.sport.hockey.core.HockeyStickState;
import io.github.hiroaaaa.ballsports.sport.hockey.item.HockeyStickItem;
import net.minecraft.block.BlockState;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.MovementType;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.data.TrackedData;
import net.minecraft.entity.data.TrackedDataHandlerRegistry;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Formatting;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Server-authoritative ice hockey puck entity with 55 m/s swept CCD physics,
 * stick carry blade tracking, high-elasticity board rebounds, goal lamp celebration,
 * and automatic 2.5s faceoff reset loop.
 */
public final class HockeyPuckEntity extends Entity {
    public static final int GOAL_RESET_TICKS = HockeyMatchState.PAUSE;

    private static final TrackedData<Boolean> RINK_BOUND =
            DataTracker.registerData(HockeyPuckEntity.class, TrackedDataHandlerRegistry.BOOLEAN);
    private static final TrackedData<BlockPos> RINK_ORIGIN =
            DataTracker.registerData(HockeyPuckEntity.class, TrackedDataHandlerRegistry.BLOCK_POS);
    private static final TrackedData<Boolean> RINK_ALONG_X =
            DataTracker.registerData(HockeyPuckEntity.class, TrackedDataHandlerRegistry.BOOLEAN);
    private static final TrackedData<Integer> CARRIER_ID =
            DataTracker.registerData(HockeyPuckEntity.class, TrackedDataHandlerRegistry.INTEGER);
    private static final TrackedData<Boolean> GOAL_LOCKED =
            DataTracker.registerData(HockeyPuckEntity.class, TrackedDataHandlerRegistry.BOOLEAN);

    private HockeyRinkSpec rink = HockeyRinkSpec.standard(0.0, 0.0, 0.0, true);
    private boolean rinkBound;
    private boolean itemBacked;
    private int goalResetCountdown;
    private int motionRevision = 1;
    private int ticksSinceSync;

    private final HockeyPhysics.PuckState sim = new HockeyPhysics.PuckState();
    public HockeyMatchController.Session match;
    public HockeyStickState stick() { return stick; }
    public HockeyPhysics.PuckState simulation() { return sim; }
    public float stickYaw(Entity entity) { return entity.getUuid().equals(windingPlayer) ? releaseYaw : entity.getYaw(); }

    private UUID windingPlayer;
    private UUID lastShooterUuid;
    private int freeCelebrationCounter;
    private long contactTick;
    private float shotCharge, shotPitch, shotYaw, releaseYaw;
    private final HockeyStickState stick = new HockeyStickState();
    private final HockeyPhysics.Scratch physicsScratch = new HockeyPhysics.Scratch();
    private final List<HockeyPhysics.Event> tickEvents = new ArrayList<HockeyPhysics.Event>(4);

    // Client prediction & visual state
    private int clientMotionRevision;
    private Vec3d clientVelMs = Vec3d.ZERO;
    private float clientYawDeg;
    private float clientSpinYawPerSec;
    private boolean clientOnIce = true;

    public HockeyPuckEntity(EntityType<? extends HockeyPuckEntity> type, World world) {
        super(type, world);
        this.setNoGravity(true);
    }

    @Override
    protected void initDataTracker(DataTracker.Builder builder) {
        builder.add(RINK_BOUND, Boolean.FALSE);
        builder.add(RINK_ORIGIN, BlockPos.ORIGIN);
        builder.add(RINK_ALONG_X, Boolean.TRUE);
        builder.add(CARRIER_ID, -1);
        builder.add(GOAL_LOCKED, Boolean.FALSE);
    }

    @Override
    public boolean shouldRender(double squaredDistance) {
        return squaredDistance < 128.0 * 128.0;
    }

    @Override
    public boolean canHit() {
        return !isRemoved();
    }

    public boolean isRinkBound() {
        return getWorld().isClient ? dataTracker.get(RINK_BOUND) : rinkBound;
    }

    public boolean isGoalLocked() {
        return getWorld().isClient ? dataTracker.get(GOAL_LOCKED) : stick.isGoalLocked();
    }

    public int carrierEntityId() {
        return dataTracker.get(CARRIER_ID);
    }

    public void setItemBacked(boolean backed) {
        this.itemBacked = backed;
    }

    public boolean isItemBacked() {
        return itemBacked;
    }

    public HockeyRinkSpec rinkSpec() {
        if (getWorld().isClient && dataTracker.get(RINK_BOUND)) {
            BlockPos o = dataTracker.get(RINK_ORIGIN);
            boolean ax = dataTracker.get(RINK_ALONG_X);
            if (rink == null || rink.originX != o.getX() || rink.originY != o.getY()
                    || rink.originZ != o.getZ() || rink.alongX != ax) {
                rink = HockeyRinkSpec.standard(o.getX(), o.getY(), o.getZ(), ax);
            }
        }
        return rink;
    }

    public Vec3d worldVelocityMs() {
        if (getWorld().isClient) {
            return clientVelMs;
        }
        if (rinkBound) {
            return new Vec3d(
                    rink.vecToWorldX(sim.vu, sim.vw),
                    sim.vy,
                    rink.vecToWorldZ(sim.vu, sim.vw));
        }
        return new Vec3d(sim.vu, sim.vy, sim.vw);
    }

    public float visualYawDeg() {
        return getWorld().isClient ? clientYawDeg : sim.yawDeg;
    }

    public void bindRink(HockeyRinkSpec spec) {
        if (spec == null) {
            return;
        }
        this.rink = spec;
        this.rinkBound = true;
        this.dataTracker.set(RINK_BOUND, Boolean.TRUE);
        this.dataTracker.set(RINK_ORIGIN, new BlockPos((int) Math.floor(spec.originX), (int) Math.floor(spec.originY), (int) Math.floor(spec.originZ)));
        this.dataTracker.set(RINK_ALONG_X, Boolean.valueOf(spec.alongX));
    }

    public void placeAtLocal(double u, double y, double w) {
        sim.setPosition(u, y, w);
        sim.setVelocity(0.0, 0.0, 0.0);
        sim.onIce = true;
        sim.scoredGoalSide = HockeyRinkSpec.GOAL_NONE;
        if (rinkBound) {
            setPosition(rink.toWorldX(u, w), rink.toWorldY(y), rink.toWorldZ(u, w));
        }
    }

    public void syncSimFromEntityPos() {
        if (rinkBound) {
            sim.setPosition(
                    rink.toLocalU(getX(), getZ()),
                    rink.toLocalY(getY()),
                    rink.toLocalW(getX(), getZ()));
        } else {
            sim.setPosition(getX(), getY(), getZ());
        }
        sim.setVelocity(0.0, 0.0, 0.0);
        sim.onIce = true;
        sim.scoredGoalSide = HockeyRinkSpec.GOAL_NONE;
    }

    public void resetToCenter() {
        stick.reset();
        windingPlayer = null;
        goalResetCountdown = 0;
        dataTracker.set(CARRIER_ID, -1);
        dataTracker.set(GOAL_LOCKED, Boolean.FALSE);
        if (rinkBound) {
            placeAtLocal(0.0, rink.puckCenterY, 0.0);
        } else {
            sim.setVelocity(0.0, 0.0, 0.0);
            sim.scoredGoalSide = HockeyRinkSpec.GOAL_NONE;
            sim.onIce = true;
        }
        broadcastMotion(true);
    }

    public static boolean canRecycle(boolean inActiveMatch, boolean sneaking, boolean holdingStick) {
        return !inActiveMatch && sneaking && !holdingStick;
    }

    @Override
    public ActionResult interact(PlayerEntity player, Hand hand) {
        if (player == null || hand != Hand.MAIN_HAND || !player.isSneaking()) {
            return ActionResult.PASS;
        }
        boolean holdingStick = player.getMainHandStack().getItem() instanceof HockeyStickItem;
        if (holdingStick) {
            return ActionResult.PASS;
        }
        if (match != null) {
            if (!getWorld().isClient) {
                player.sendMessage(Text.translatable("message.ballsports.hockey.puck_in_match")
                        .formatted(Formatting.YELLOW), true);
            }
            return getWorld().isClient ? ActionResult.SUCCESS : ActionResult.CONSUME;
        }
        if (getWorld().isClient) {
            return ActionResult.SUCCESS;
        }
        if (canRecycle(false, true, false)) {
            ItemStack refund = new ItemStack(Hockey.PUCK_ITEM, 1);
            player.getInventory().insertStack(refund);
            if (!refund.isEmpty()) {
                player.dropItem(refund, false);
            }
            getWorld().playSound(null, getX(), getY(), getZ(),
                    SoundEvents.ENTITY_ITEM_PICKUP, SoundCategory.PLAYERS, 0.45F, 1.25F);
            ScoreboardMatchRegistry.clearHockeyPuckReference(getWorld(), getUuid());
            discard();
            return ActionResult.CONSUME;
        }
        return ActionResult.PASS;
    }

    /** Server action invoked by Hockey networking packet. */
    public void handleStickAction(ServerPlayerEntity player, byte actionId, float charge01,
                                  float lookYawDeg, float lookPitchDeg, int strafeSign) {
        if (getWorld().isClient || !(getWorld() instanceof ServerWorld)) {
            return;
        }
        ServerWorld sw = (ServerWorld) getWorld();
        long now = sw.getTime();
        if (match != null) {
            if (!match.state.allows(player.getUuid())) return;
            HockeyMatchState.Skater owner = match.state.find(stick.carrierId());
            if (actionId == Hockey.ACTION_POKE_CHECK && owner != null
                    && owner.side == match.state.find(player.getUuid()).side) return;
        }
        if (player.getUuid().equals(windingPlayer)) return;
        if (actionId == Hockey.ACTION_SLAPSHOT) {
            if (!player.getUuid().equals(stick.carrierId()) || stick.isGoalLocked()) return;
            windingPlayer = player.getUuid();
            contactTick = now + HockeyStickState.CONTACT_TICKS;
            shotCharge = Math.max(0, Math.min(1, charge01));
            releaseYaw = lookYawDeg;
            shotYaw = lookYawDeg;
            shotPitch = lookPitchDeg;
            Hockey.broadcastAnim(player, Hockey.ANIM_SLAP_STRIKE, shotCharge, false, true, 0);
            return;
        }
        applyStickAction(player, actionId, charge01, lookYawDeg, lookPitchDeg, strafeSign, sw, now);
    }

    private void applyStickAction(ServerPlayerEntity player, byte actionId, float charge01,
                                  float lookYawDeg, float lookPitchDeg, int strafeSign, ServerWorld sw, long now) {
        double yawRad = Math.toRadians(lookYawDeg);
        double worldFx = -Math.sin(yawRad);
        double worldFz = Math.cos(yawRad);
        double fu = rinkBound ? rink.vecToLocalU(worldFx, worldFz) : worldFx;
        double fw = rinkBound ? rink.vecToLocalW(worldFx, worldFz) : worldFz;
        double pu = rinkBound ? rink.toLocalU(player.getX(), player.getZ()) : player.getX();
        double pw = rinkBound ? rink.toLocalW(player.getX(), player.getZ()) : player.getZ();
        double py = rinkBound ? rink.toLocalY(getY()) : (getY() - player.getY());
        double localPuckY = getY() - player.getY();

        boolean changed = false;
        if (actionId == Hockey.ACTION_WRIST_SHOT || actionId == Hockey.ACTION_SLAPSHOT) {
            boolean slap = actionId == Hockey.ACTION_SLAPSHOT;
            if (stick.executeShot(player.getUuid(), slap, charge01, fu, fw, lookPitchDeg, sim, now)) {
                sw.playSound(null, getX(), getY(), getZ(),
                        slap ? Hockey.SOUND_STICK_SLAP : Hockey.SOUND_STICK_WRIST,
                        SoundCategory.PLAYERS, slap ? 0.65F : 0.55F, slap ? (0.94F + 0.14F * charge01) : 1.04F);
                if (slap && charge01 > 0.45F) {
                    sw.spawnParticles(ParticleTypes.SNOWFLAKE, getX(), getY() + 0.05, getZ(), 10, 0.12, 0.05, 0.12, 0.08);
                }
                if (!slap) Hockey.broadcastAnim(player, Hockey.ANIM_WRIST_SHOT, charge01, false, true);
                changed = true;
            }
        } else if (actionId == Hockey.ACTION_FLAT_PASS || actionId == Hockey.ACTION_SAUCER_PASS) {
            boolean saucer = actionId == Hockey.ACTION_SAUCER_PASS;
            if (stick.executePass(player.getUuid(), saucer, charge01, fu, fw, lookPitchDeg, sim, now)) {
                sw.playSound(null, getX(), getY(), getZ(),
                        Hockey.SOUND_STICK_WRIST, SoundCategory.PLAYERS, 0.48F, saucer ? 1.18F : 0.96F);
                Hockey.broadcastAnim(player, saucer ? Hockey.ANIM_SAUCER_PASS : Hockey.ANIM_PASS, Math.max(0.5F, charge01));
                changed = true;
            }
        } else if (actionId == Hockey.ACTION_DEKE) {
            int handedStrafe = (rinkBound && !rink.alongX) ? -strafeSign : strafeSign;
            int side = stick.executeDeke(player.getUuid(), handedStrafe, fu, fw, sim, now);
            if (side != 0) {
                if (rinkBound) {
                    HockeyPhysics.stepTick(sim, rink, false, tickEvents, physicsScratch);
                }
                int visualSide = (rinkBound && !rink.alongX) ? -side : side;
                sw.playSound(null, getX(), getY(), getZ(),
                        Hockey.SOUND_ICE_SCRAPE, SoundCategory.PLAYERS, 0.42F, 1.25F);
                sw.spawnParticles(ParticleTypes.SNOWFLAKE, getX(), getY() + 0.04, getZ(), 6, 0.10, 0.02, 0.10, 0.04);
                Hockey.broadcastAnim(player, visualSide > 0 ? Hockey.ANIM_DEKE_RIGHT : Hockey.ANIM_DEKE_LEFT, 1.0F);
                changed = true;
            }
        } else if (actionId == Hockey.ACTION_POKE_CHECK) {
            boolean hit = stick.executePokeCheck(player.getUuid(), sim.u - pu, sim.w - pw, localPuckY, fu, fw, sim, now);
            Hockey.broadcastAnim(player, Hockey.ANIM_POKE_CHECK, 1.0F);
            sw.playSound(null, player.getX(), player.getY() + 0.6, player.getZ(),
                    hit ? Hockey.SOUND_STICK_WRIST : SoundEvents.ENTITY_PLAYER_ATTACK_SWEEP,
                    SoundCategory.PLAYERS, 0.45F, hit ? 1.32F : 1.15F);
            if (hit) {
                sw.spawnParticles(ParticleTypes.SNOWFLAKE, getX(), getY() + 0.05, getZ(), 6, 0.08, 0.02, 0.08, 0.05);
                changed = true;
            }
        }

        if (changed) {
            lastShooterUuid = player.getUuid();
            if (match != null) {
                match.state.lastTouch = player.getUuid();
                match.state.passFrom = actionId == Hockey.ACTION_FLAT_PASS || actionId == Hockey.ACTION_SAUCER_PASS
                        ? player.getUuid() : null;
                if (stick.carrierId() == null) match.state.protectedTicks = 0;
            }
            updateCarrierTrackedData();
            broadcastMotion(true);
        }
    }

    @Override
    public void tick() {
        if (!getWorld().isChunkLoaded(getBlockPos())) {
            return;
        }
        super.tick();
        if (getWorld().isClient) {
            tickClient();
            return;
        }
        tickServer();
    }

    public static java.util.function.Predicate<HockeyPuckEntity> trailVisible = puck -> true;

    private void tickClient() {
        clientYawDeg += clientSpinYawPerSec * (float) HockeyPhysics.TICK_DT;
        clientSpinYawPerSec *= clientOnIce ? 0.94F : 0.98F;
        if (isRinkBound()) {
            HockeyRinkSpec spec = rinkSpec();
            HockeyPhysics.PuckState pred = sim;
            pred.yawDeg = pred.spinYawPerSec = 0;
            pred.scoredGoalSide = 0;
            pred.inNet = false;
            pred.setPosition(spec.toLocalU(getX(), getZ()), spec.toLocalY(getY()), spec.toLocalW(getX(), getZ()));
            pred.setVelocity(spec.vecToLocalU(clientVelMs.x, clientVelMs.z), clientVelMs.y,
                    spec.vecToLocalW(clientVelMs.x, clientVelMs.z));
            pred.onIce = clientOnIce;
            HockeyPhysics.stepTick(pred, spec, false, tickEvents, physicsScratch);
            double wx = spec.toWorldX(pred.u, pred.w);
            double wy = spec.toWorldY(pred.y);
            double wz = spec.toWorldZ(pred.u, pred.w);
            setPosition(wx, wy, wz);
            clientVelMs = new Vec3d(spec.vecToWorldX(pred.vu, pred.vw), pred.vy, spec.vecToWorldZ(pred.vu, pred.vw));
            clientOnIce = pred.onIce;
        } else {
            Vec3d next = getPos().add(clientVelMs.multiply(HockeyPhysics.TICK_DT));
            setPosition(next.x, next.y, next.z);
        }
        // Subtle ice crystal trail for high-speed slapshots (> 32 m/s)
        if (!isGoalLocked() && clientVelMs.lengthSquared() > 32.0 * 32.0 && trailVisible.test(this)) {
            getWorld().addParticle(ParticleTypes.SNOWFLAKE, getX(), getY() + 0.05, getZ(), 0.0, 0.01, 0.0);
        }
    }

    public void acceptClientMotion(int rev, Vec3d pos, Vec3d velMs, float yawDeg, float spin, boolean onIce) {
        if (rev < clientMotionRevision) {
            return;
        }
        clientMotionRevision = rev;
        setPosition(pos.x, pos.y, pos.z);
        updateTrackedPosition(pos.x, pos.y, pos.z);
        clientVelMs = velMs;
        clientYawDeg = yawDeg;
        clientSpinYawPerSec = spin;
        clientOnIce = onIce;
    }

    private void tickServer() {
        ServerWorld sw = (ServerWorld) getWorld();
        long now = sw.getTime();

        if (match != null && !match.tick(now)) return;
        if (stick.isGoalLocked()) {
            if (rinkBound) {
                HockeyPhysics.stepTick(sim, rink, false, tickEvents, physicsScratch);
                setPosition(rink.toWorldX(sim.u, sim.w), rink.toWorldY(sim.y), rink.toWorldZ(sim.u, sim.w));
            }
            goalResetCountdown--;
            if (goalResetCountdown <= 0) {
                resetToCenter();
                sw.playSound(null, getX(), getY(), getZ(),
                        SoundEvents.BLOCK_NOTE_BLOCK_CHIME.value(), SoundCategory.PLAYERS, 0.45F, 1.35F);
            } else if (++ticksSinceSync >= 4) {
                broadcastMotion(false);
            }
            return;
        }

        // Stick carry acquisition / follow
        if (match == null) updateStickPossession(sw, now);
        if (windingPlayer != null) {
            if (!windingPlayer.equals(stick.carrierId())) {
                windingPlayer = null;
            } else if (now >= contactTick) {
                PlayerEntity shooter = sw.getPlayerByUuid(windingPlayer);
                windingPlayer = null;
                if (shooter instanceof ServerPlayerEntity) {
                    applyStickAction((ServerPlayerEntity) shooter, Hockey.ACTION_SLAPSHOT, shotCharge,
                            shotYaw, shotPitch, 0, sw, now);
                }
            }
        }
        updateCarrierTrackedData();

        if (rinkBound) {
            double speedBefore = sim.speed();
            HockeyPhysics.stepTick(sim, rink, true, tickEvents, physicsScratch, match == null ? null : match.keeper);
            setPosition(rink.toWorldX(sim.u, sim.w), rink.toWorldY(sim.y), rink.toWorldZ(sim.u, sim.w));
            if (match != null) {
                match.afterPhysics();
                updateCarrierTrackedData();
            }
            processPhysicsEvents(sw, speedBefore);
        } else {
            tickFreeWorld(sw);
        }

        if (++ticksSinceSync >= 2 || !tickEvents.isEmpty()) {
            broadcastMotion(false);
        }
    }

    private void updateStickPossession(ServerWorld sw, long now) {
        UUID curId = stick.carrierId();
        if (curId != null) {
            PlayerEntity carrier = sw.getPlayerByUuid(curId);
            if (carrier == null || !carrier.isAlive() || carrier.isSpectator()
                    || !(carrier.getMainHandStack().getItem() instanceof HockeyStickItem)) {
                stick.releaseWithCooldown(curId, now, HockeyStickState.REACQUIRE_COOLDOWN_TICKS);
                return;
            }
            double pu = rinkBound ? rink.toLocalU(carrier.getX(), carrier.getZ()) : carrier.getX();
            double pw = rinkBound ? rink.toLocalW(carrier.getX(), carrier.getZ()) : carrier.getZ();
            double pvu = (rinkBound ? rink.vecToLocalU(carrier.getVelocity().x, carrier.getVelocity().z) : carrier.getVelocity().x) * 20.0;
            double pvw = (rinkBound ? rink.vecToLocalW(carrier.getVelocity().x, carrier.getVelocity().z) : carrier.getVelocity().z) * 20.0;
            // The release direction is committed during the two-tick downswing.
            double yawRad = Math.toRadians(curId.equals(windingPlayer) ? releaseYaw : carrier.getYaw());
            double wfx = -Math.sin(yawRad);
            double wfz = Math.cos(yawRad);
            double fu = rinkBound ? rink.vecToLocalU(wfx, wfz) : wfx;
            double fw = rinkBound ? rink.vecToLocalW(wfx, wfz) : wfz;
            stick.updateBladeFollow(sim, pu, pw, pvu, pvw, fu, fw, getY() - carrier.getY(), now);
            return;
        }

        if (sw.getPlayers().isEmpty()) return;
        // Find nearest eligible stick holder inside normalized forward cone
        Box search = getBoundingBox().expand(HockeyStickState.ACQUIRE_DIST + 0.5, 1.5, HockeyStickState.ACQUIRE_DIST + 0.5);
        List<PlayerEntity> nearby = LoadedArea.entities(sw, PlayerEntity.class, search,
                p -> p != null && p.isAlive() && !p.isSpectator() && p.getMainHandStack().getItem() instanceof HockeyStickItem);
        double bestDistSq = Double.MAX_VALUE;
        PlayerEntity best = null;
        for (int i = 0; i < nearby.size(); i++) {
            PlayerEntity p = nearby.get(i);
            double d = p.squaredDistanceTo(this);
            if (d < bestDistSq) {
                bestDistSq = d;
                best = p;
            }
        }
        if (best != null) {
            double pu = rinkBound ? rink.toLocalU(best.getX(), best.getZ()) : best.getX();
            double pw = rinkBound ? rink.toLocalW(best.getX(), best.getZ()) : best.getZ();
            double yawRad = Math.toRadians(best.getYaw());
            double wfx = -Math.sin(yawRad);
            double wfz = Math.cos(yawRad);
            double fu = rinkBound ? rink.vecToLocalU(wfx, wfz) : wfx;
            double fw = rinkBound ? rink.vecToLocalW(wfx, wfz) : wfz;
            if (stick.tryAcquire(best.getUuid(), sim.u - pu, sim.w - pw, getY() - best.getY(), fu, fw, now)) {
                sw.playSound(null, getX(), getY(), getZ(),
                        SoundEvents.BLOCK_WOOD_HIT, SoundCategory.PLAYERS, 0.25F, 1.55F);
            }
        }
    }

    private void processPhysicsEvents(ServerWorld sw, double speedBefore) {
        // Keep ordinary impacts intact. Degenerate corner contacts can recur on every CCD substep.
        int impactBudget = 40;
        for (int i = 0; i < tickEvents.size(); i++) {
            HockeyPhysics.Event ev = tickEvents.get(i);
            double wx = rink.toWorldX(ev.u, ev.w);
            double wy = rink.toWorldY(ev.y);
            double wz = rink.toWorldZ(ev.u, ev.w);
            float vol = (float) Math.max(0.18, Math.min(0.65, ev.intensity / 28.0));
            if (ev.kind == HockeyPhysics.EventKind.BOARD_HIT) {
                if (match != null) match.boardHit(ev.w);
                sw.playSound(null, wx, wy, wz, Hockey.SOUND_BOARD_HIT, SoundCategory.BLOCKS, vol,
                        0.92F + (float) Math.min(0.22, ev.intensity * 0.008));
                if (ev.intensity > 12.0 && impactBudget >= 3) {
                    impactBudget -= 3;
                    sw.spawnParticles(ParticleTypes.SNOWFLAKE, wx, wy, wz, 3, 0.06, 0.04, 0.06, 0.02);
                }
            } else if (ev.kind == HockeyPhysics.EventKind.POST_HIT) {
                sw.playSound(null, wx, wy, wz, Hockey.SOUND_POST_CLANG, SoundCategory.BLOCKS,
                        Math.min(0.65F, vol + 0.16F), 0.98F + (float) Math.min(0.15, ev.intensity * 0.005));
                if (impactBudget >= 5) {
                    impactBudget -= 5;
                    sw.spawnParticles(ParticleTypes.CRIT, wx, wy, wz, 5, 0.05, 0.05, 0.05, 0.06);
                }
            } else if (ev.kind == HockeyPhysics.EventKind.NET_HIT) {
                sw.playSound(null, wx, wy, wz, SoundEvents.BLOCK_WOOL_HIT, SoundCategory.BLOCKS, vol * 0.55F, 0.85F);
            } else if (ev.kind == HockeyPhysics.EventKind.GOAL_SCORED) {
                onGoalScored(sw, ev.goalSide, Math.max(ev.speedAtEvent, speedBefore));
            }
        }
    }

    private void onGoalScored(ServerWorld sw, int goalSide, double speedMs) {
        stick.setGoalLocked(true);
        goalResetCountdown = GOAL_RESET_TICKS;
        dataTracker.set(CARRIER_ID, -1);
        dataTracker.set(GOAL_LOCKED, Boolean.TRUE);
        // Flash matching goal lamp + notify nearby players with ActionBar km/h speed & restrained horn
        for (HockeyGoalBlockEntity goal : Hockey.trackedGoals(sw)) {
            if (goal != null && !goal.isRemoved() && goal.getWorld() == sw && goal.goalSide() == goalSide) {
                HockeyRinkSpec gSpec = goal.rinkSpec();
                if (Math.abs(gSpec.originX - rink.originX) < 1.0 && Math.abs(gSpec.originZ - rink.originZ) < 1.0) {
                    goal.triggerLampFlash(GOAL_RESET_TICKS);
                }
            }
        }
        double gx = rink.toWorldX(goalSide * (rink.halfLength + 0.4), 0.0);
        double gy = rink.toWorldY(1.2);
        double gz = rink.toWorldZ(goalSide * (rink.halfLength + 0.4), 0.0);
        sw.playSound(null, gx, gy, gz, Hockey.SOUND_GOAL_HORN, SoundCategory.PLAYERS, 0.62F, 1.0F);
        sw.spawnParticles(ParticleTypes.SNOWFLAKE, gx, gy, gz, 24, 0.8, 0.5, 0.8, 0.08);
        String kmh = String.format(Locale.ROOT, "%.1f", speedMs * 3.6);
        Text endName = Text.translatable(goalSide > 0 ? "message.ballsports.hockey.team_blue" : "message.ballsports.hockey.team_red");
        Text msg = (match != null ? match.score(goalSide, kmh) : Text.translatable("message.ballsports.hockey.goal_scored", endName, kmh)).copy()
                .formatted(Formatting.GOLD, Formatting.BOLD);
        UUID scorerUuid = (match != null && match.state.lastTouch != null) ? match.state.lastTouch : lastShooterUuid;
        Entity scorer = scorerUuid != null ? sw.getEntity(scorerUuid) : null;
        byte celebAnim = match != null ? match.nextCelebrationAnim() : Hockey.celebrationAnimAt(freeCelebrationCounter++);
        if (scorer != null && scorer.isAlive()) {
            Hockey.broadcastAnim(scorer, celebAnim, 1.0F, false, false, 0);
            if (celebAnim == Hockey.ANIM_CELEB_HOT_STICK) {
                double yawRad = Math.toRadians(scorer.getYaw());
                double sx = scorer.getX() - Math.sin(yawRad) * 0.75;
                double sy = scorer.getY() + 0.18;
                double sz = scorer.getZ() + Math.cos(yawRad) * 0.75;
                sw.spawnParticles(ParticleTypes.FLAME, sx, sy, sz, 6, 0.12, 0.05, 0.12, 0.01);
                sw.spawnParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, sx, sy + 0.08, sz, 3, 0.08, 0.04, 0.08, 0.015);
            }
        }
        for (ServerPlayerEntity p : sw.getPlayers()) {
            if (rink.isInsideRinkOrGoals(p.getX(), p.getY(), p.getZ(), 18.0)) {
                p.sendMessage(msg, true);
                if (scorer != null && scorer.isAlive()) {
                    Hockey.sendGoalCloseup(p, scorer.getId(), getId(), rink, goalSide,
                            gx, gy, gz, scorer.getX(), scorer.getY(), scorer.getZ(), celebAnim);
                }
            }
        }
        broadcastMotion(true);
    }

    private void tickFreeWorld(ServerWorld sw) {
        double dt = HockeyPhysics.TICK_DT;
        double h = Math.hypot(sim.vu, sim.vw);
        if (isOnGround()) {
            if (h > HockeyPhysics.STOP_SPEED_EPS) {
                BlockPos underPos = getBlockPos().down();
                boolean onIce = false;
                if (sw.isChunkLoaded(underPos)) {
                    BlockState below = sw.getBlockState(underPos);
                    onIce = below.isOf(Hockey.ICE_BLOCK) || below.getBlock().getSlipperiness() >= 0.90F;
                }
                double decel = onIce ? (HockeyPhysics.ICE_SLIDE_DECEL + HockeyPhysics.ICE_SLIDE_DRAG * h) : 5.5;
                double next = Math.max(0.0, h - decel * dt);
                double k = next / h;
                sim.vu *= k;
                sim.vw *= k;
            } else {
                sim.vu = 0.0;
                sim.vw = 0.0;
            }
            sim.vy = 0.0;
        } else {
            sim.vy -= HockeyPhysics.GRAVITY * dt;
        }
        Vec3d move = new Vec3d(sim.vu * dt, sim.vy * dt, sim.vw * dt);
        Vec3d before = getPos();
        this.move(MovementType.SELF, move);
        Vec3d actual = getPos().subtract(before);
        if (Math.abs(move.x) > 1.0e-4 && Math.abs(actual.x) < Math.abs(move.x) * 0.5) {
            sim.vu = -sim.vu * HockeyPhysics.BOARD_RESTITUTION;
        }
        if (Math.abs(move.z) > 1.0e-4 && Math.abs(actual.z) < Math.abs(move.z) * 0.5) {
            sim.vw = -sim.vw * HockeyPhysics.BOARD_RESTITUTION;
        }
        sim.setPosition(getX(), getY(), getZ());
        sim.onIce = isOnGround();
        sim.yawDeg += sim.spinYawPerSec * (float) dt;
        sim.spinYawPerSec *= 0.95F;
    }

    private void updateCarrierTrackedData() {
        UUID cid = stick.carrierId();
        int entityId = -1;
        if (cid != null && getWorld() instanceof ServerWorld) {
            Entity e = ((ServerWorld) getWorld()).getEntity(cid);
            if (e != null) {
                entityId = e.getId();
            }
        }
        if (dataTracker.get(CARRIER_ID) != entityId) {
            dataTracker.set(CARRIER_ID, entityId);
        }
    }

    public void broadcastMotion(boolean bumpRevision) {
        if (!(getWorld() instanceof ServerWorld)) {
            return;
        }
        if (bumpRevision) {
            motionRevision++;
        }
        ticksSinceSync = 0;
        if (((ServerWorld) getWorld()).getPlayers().isEmpty()) return;
        final int id = getId();
        final int rev = motionRevision;
        final double px = getX();
        final double py = getY();
        final double pz = getZ();
        final Vec3d v = worldVelocityMs();
        final float yaw = sim.yawDeg;
        final float spin = sim.spinYawPerSec;
        final boolean onIce = sim.onIce;
        BallSportsServices.PLATFORM.sendToTracking(this, null, Hockey.MOTION_CHANNEL, buf -> {
            buf.writeVarInt(id);
            buf.writeVarInt(rev);
            buf.writeDouble(px);
            buf.writeDouble(py);
            buf.writeDouble(pz);
            buf.writeFloat((float) v.x);
            buf.writeFloat((float) v.y);
            buf.writeFloat((float) v.z);
            buf.writeFloat(yaw);
            buf.writeFloat(spin);
            buf.writeBoolean(onIce);
        });
    }

    @Override
    protected void readCustomDataFromNbt(NbtCompound nbt) {
        rinkBound = nbt.getBoolean("RinkBound");
        itemBacked = nbt.getBoolean("ItemBacked");
        if (rinkBound) {
            double ox = nbt.getDouble("OriginX");
            double oy = nbt.getDouble("OriginY");
            double oz = nbt.getDouble("OriginZ");
            boolean ax = nbt.getBoolean("AlongX");
            bindRink(HockeyRinkSpec.standard(ox, oy, oz, ax));
        }
        syncSimFromEntityPos();
    }

    @Override
    protected void writeCustomDataToNbt(NbtCompound nbt) {
        nbt.putBoolean("RinkBound", rinkBound);
        nbt.putBoolean("ItemBacked", itemBacked);
        if (rinkBound) {
            nbt.putDouble("OriginX", rink.originX);
            nbt.putDouble("OriginY", rink.originY);
            nbt.putDouble("OriginZ", rink.originZ);
            nbt.putBoolean("AlongX", rink.alongX);
        }
    }
}
