package io.github.hiroaaaa.ballsports.sport.hockey.client;

import io.github.hiroaaaa.ballsports.core.match.ScoreboardBlock;
import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;
import io.github.hiroaaaa.ballsports.core.match.ScoreboardMatchRegistry;
import io.github.hiroaaaa.ballsports.core.util.LoadedBlocks;
import io.github.hiroaaaa.ballsports.sport.hockey.Hockey;
import io.github.hiroaaaa.ballsports.sport.hockey.core.HockeyPhysics;
import io.github.hiroaaaa.ballsports.sport.hockey.core.HockeySpeedPolicy;
import io.github.hiroaaaa.ballsports.sport.hockey.core.HockeyStaminaState;
import io.github.hiroaaaa.ballsports.sport.hockey.core.HockeyStickState;
import io.github.hiroaaaa.ballsports.sport.hockey.entity.HockeyPuckEntity;
import io.github.hiroaaaa.ballsports.sport.hockey.item.HockeyStickItem;
import net.minecraft.block.AnvilBlock;
import net.minecraft.block.BedBlock;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.ButtonBlock;
import net.minecraft.block.CraftingTableBlock;
import net.minecraft.block.DoorBlock;
import net.minecraft.block.FenceGateBlock;
import net.minecraft.block.LeverBlock;
import net.minecraft.block.TrapdoorBlock;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;

import java.util.List;

/**
 * Client-side ice hockey controller:
 * - Zero-jitter native skating with sneaking Hockey Stop braking damping & ice spray FX.
 * - LMB: off-puck Poke Check; carrying tap = Wrist Shot, hold = Slapshot charge.
 * - RMB: Sneak+RMB = instant Deke/Toe-Drag; carrying tap = Flat Bank Pass, hold/look-up = Saucer Pass.
 */
public final class HockeyClient {
    private static boolean chargingShot;
    private static boolean chargingPass;
    private static int chargeTicks;
    private static int targetPuckId = -1;
    private static int dekeCooldownClient;
    private static int pokeCooldownClient;
    private static int scrapeSoundCooldown;
    private static int lastDekeSideClient = 1;
    private static final double[] STOP_SCRATCH = new double[2];
    private static final double[] SKATE_SCRATCH = new double[2];
    private static final HockeyStaminaState STAMINA = new HockeyStaminaState();
    public static boolean movementLocked;
    // Client level events maintain only loaded pucks, including free play outside the HUD radius.
    private static final List<HockeyPuckEntity> PUCKS = new java.util.ArrayList<>();
    private static final java.util.Set<java.util.UUID> MATCH_MEMBERS =
            new it.unimi.dsi.fastutil.objects.ObjectOpenHashSet<>();
    private static final Teammates TEAM = new Teammates();

    // One local skater plus at most two maid teammates. No collection or boxed key on outline calls.
    static final class Teammates {
        private java.util.UUID first, second;

        void set(java.util.UUID a, java.util.UUID b) {
            first = a;
            second = b;
        }

        boolean empty() {
            return first == null && second == null;
        }

        boolean contains(java.util.UUID id) {
            return id != null && (id.equals(first) || id.equals(second));
        }

        void remove(java.util.UUID id) {
            if (id.equals(first)) first = null;
            if (id.equals(second)) second = null;
        }
    }

    public static final class MatchHudState {
        public boolean active;
        public int red;
        public int blue;
        public int target = 5;
        public byte phaseOrd;
        public int staleTicks;
        public int finishedLingerTicks;

        public void apply(boolean active, int red, int blue, int target, byte phaseOrd) {
            this.red = Math.max(0, red);
            this.blue = Math.max(0, blue);
            this.target = Math.max(1, target);
            this.phaseOrd = phaseOrd;
            this.staleTicks = 0;
            if (active) {
                this.active = true;
                this.finishedLingerTicks = phaseOrd == 3 ? 60 : 0;
            } else if (this.active && phaseOrd == 3) {
                if (this.finishedLingerTicks <= 0) this.finishedLingerTicks = 60;
            } else {
                this.active = false;
                this.finishedLingerTicks = 0;
            }
        }

        public void tick() {
            if (!active) return;
            if (finishedLingerTicks > 0) {
                finishedLingerTicks--;
                if (finishedLingerTicks == 0) active = false;
                return;
            }
            if (++staleTicks > 35) {
                active = false;
            }
        }

        public void reset() {
            active = false;
            red = blue = 0;
            target = 5;
            phaseOrd = 0;
            staleTicks = 0;
            finishedLingerTicks = 0;
        }
    }

    private static final MatchHudState MATCH_HUD = new MatchHudState();

    public static MatchHudState matchHud() {
        return MATCH_HUD;
    }

    public static boolean hasLiveMatchHud() {
        return MATCH_HUD.active;
    }

    public static boolean shouldShowTeammateGlow(Entity entity) {
        return !TEAM.empty()
                && io.github.hiroaaaa.ballsports.core.client.BallSportsClientSettings.isSoccerTeammateGlowEnabled()
                && entity != null && entity.isAlive() && TEAM.contains(entity.getUuid());
    }
    private static boolean clientStaminaLimited = true;
    private static byte lastSyncedSkateMode = HockeySpeedPolicy.SKATE_MODE_OFF;
    private static byte lastSyncedAnimId = Hockey.ANIM_NONE;
    private static float lastSyncedAnimIntensity;
    private static int ticksSinceAnimSync;
    private static boolean burstActiveNow;
    private static int faceoffCueValue = -1;
    private static int faceoffCueTicks;

    private static HockeyPuckEntity cachedPuck;
    private static boolean skatingOnIce;

    private HockeyClient() {
    }

    public static void handleAnimPacketState(HockeyAnimationState state, int entityId, byte animId,
                                             float intensity, boolean continuous, long now) {
        if (state == null) return;
        if (animId == Hockey.ANIM_SLAP_DEMO) {
            state.triggerSlapDemo(entityId, now);
        } else if (continuous) {
            state.setContinuous(entityId, HockeyAnimationState.Action.byId(animId), intensity, now);
        } else {
            state.trigger(entityId, HockeyAnimationState.Action.byId(animId), intensity, now);
        }
    }

    public static void applyFaceoffCue(int seconds) {
        faceoffCueValue = seconds;
        faceoffCueTicks = seconds > 0 ? 19 : 16;
        if (seconds > 0) {
            HockeyCloseupCamera.reset();
        }
    }

    public static int faceoffCueTicks() {
        return faceoffCueTicks;
    }

    public static void resetFaceoffCue() {
        faceoffCueValue = -1;
        faceoffCueTicks = 0;
    }

    public static void register() {
        HockeyPuckEntity.trailVisible = puck -> MinecraftClient.getInstance().gameRenderer.getCamera()
                .getPos().squaredDistanceTo(puck.getPos()) <= 33.0 * 33.0;
        io.github.hiroaaaa.ballsports.core.client.BallSportsClientSettings.setHockeyCloseupCallbacks(
                HockeyCloseupCamera::reset, HockeyCloseupCamera::disableSlowMo);
        io.github.hiroaaaa.ballsports.core.client.SportSettingsRegistry.setHockeyIconSupplier(
                () -> Hockey.STICK_ITEM != null ? new net.minecraft.item.ItemStack(Hockey.STICK_ITEM) : net.minecraft.item.ItemStack.EMPTY);
        BallSportsServices.client().registerWorldRenderAfterTranslucent(HockeyPlayerAnimator::renderFirstPersonStick);
        BallSportsServices.client().registerS2C(Hockey.MOTION_CHANNEL, buf -> {
            int entityId = buf.readVarInt();
            int rev = buf.readVarInt();
            double px = buf.readDouble();
            double py = buf.readDouble();
            double pz = buf.readDouble();
            float vx = buf.readFloat();
            float vy = buf.readFloat();
            float vz = buf.readFloat();
            float yaw = buf.readFloat();
            float spin = buf.readFloat();
            boolean onIce = buf.readBoolean();
            MinecraftClient mc = MinecraftClient.getInstance();
            mc.execute(() -> {
                if (mc.world == null) return;
                Entity e = mc.world.getEntityById(entityId);
                if (e instanceof HockeyPuckEntity) {
                    ((HockeyPuckEntity) e).acceptClientMotion(
                            rev, new Vec3d(px, py, pz), new Vec3d(vx, vy, vz), yaw, spin, onIce);
                }
            });
        });

        BallSportsServices.client().registerS2C(Hockey.ANIM_CHANNEL, buf -> {
            int entityId = buf.readVarInt();
            byte animId = buf.readByte();
            float intensity = buf.readFloat();
            boolean continuous = buf.readBoolean();
            if (buf.isReadable()) buf.readByte();
            MinecraftClient mc = MinecraftClient.getInstance();
            mc.execute(() -> {
                if (mc.world == null) return;
                handleAnimPacketState(HockeyAnimationState.DEFAULT, entityId, animId, intensity, continuous, mc.world.getTime());
            });
        });

        BallSportsServices.client().registerS2C(Hockey.MATCH_HUD_CHANNEL, buf -> {
            byte kind = buf.readByte();
            if (kind == Hockey.HUD_PKT_SCORE) {
                boolean active = buf.readBoolean();
                int red = buf.readVarInt();
                int blue = buf.readVarInt();
                int target = buf.readVarInt();
                byte phaseOrd = buf.readByte();
                MinecraftClient mc = MinecraftClient.getInstance();
                mc.execute(() -> {
                    MATCH_HUD.apply(active, red, blue, target, phaseOrd);
                    if (!active || phaseOrd == 3) TEAM.set(null, null);
                    if (!active || phaseOrd == 0) {
                        HockeyCloseupCamera.reset();
                    }
                });
            } else if (kind == Hockey.HUD_PKT_FACEOFF_CUE) {
                int seconds = buf.readVarInt();
                MinecraftClient mc = MinecraftClient.getInstance();
                mc.execute(() -> applyFaceoffCue(seconds));
            } else if (kind == Hockey.HUD_PKT_GOAL_CLOSEUP) {
                int scorerId = buf.readVarInt();
                int puckId = buf.readVarInt();
                double ox = buf.readDouble(), oy = buf.readDouble(), oz = buf.readDouble();
                boolean alongX = buf.readBoolean();
                int goalSide = buf.readByte();
                double gx = buf.readDouble(), gy = buf.readDouble(), gz = buf.readDouble();
                double sx = buf.readDouble(), sy = buf.readDouble(), sz = buf.readDouble();
                byte celebAnimId = buf.readByte();
                MinecraftClient mc = MinecraftClient.getInstance();
                mc.execute(() -> {
                    if (mc.world == null) return;
                    if (scorerId >= 0 && celebAnimId > 0) {
                        handleAnimPacketState(HockeyAnimationState.DEFAULT, scorerId, celebAnimId, 1.0F, false, mc.world.getTime());
                    }
                    HockeyCloseupCamera.onServerGoalCloseup(scorerId, puckId,
                            io.github.hiroaaaa.ballsports.sport.hockey.core.HockeyRinkSpec.standard(ox, oy, oz, alongX),
                            goalSide, gx, gy, gz, sx, sy, sz);
                });
            }
        });

        BallSportsServices.client().registerS2C(Hockey.STAMINA_CONFIG_CHANNEL, buf -> {
            boolean limited = buf.readBoolean();
            MinecraftClient mc = MinecraftClient.getInstance();
            boolean locked = buf.isReadable() && buf.readBoolean();
            java.util.UUID first = buf.readableBytes() >= 16 ? buf.readUuid() : null;
            java.util.UUID second = buf.readableBytes() >= 16 ? buf.readUuid() : null;
            mc.execute(() -> {
                clientStaminaLimited = limited;
                movementLocked = locked;
                TEAM.set(first, second);
            });
        });

        BallSportsServices.client().registerClientEntities(entity -> {
            if (entity instanceof HockeyPuckEntity) {
                PUCKS.add((HockeyPuckEntity) entity);
                LOCAL.clear();
            }
        }, HockeyClient::removed, HockeyClient::reset);
        BallSportsServices.client().registerEndClientTick(HockeyClient::tick);
        BallSportsServices.client().registerClientDisconnect(HockeyClient::reset);
    }

    private static void removed(Entity entity) {
        if (entity instanceof HockeyPuckEntity) {
            PUCKS.remove(entity);
            LOCAL.clear();
            if (cachedPuck == entity) cachedPuck = null;
        } else if (entity instanceof LivingEntity) {
            LOCAL.remove(entity);
            HockeyAnimationState.DEFAULT.clearEntity(entity.getId());
            if (!TEAM.empty()) TEAM.remove(entity.getUuid());
            MATCH_MEMBERS.remove(entity.getUuid());
        }
    }

    public static boolean inMatch(Entity entity) {
        return entity != null && entity.isAlive() && MATCH_MEMBERS.contains(entity.getUuid());
    }

    public static void reset() {
        PUCKS.clear();
        LOCAL.clear();
        MATCH_MEMBERS.clear();
        chargingShot = false;
        chargingPass = false;
        chargeTicks = 0;
        targetPuckId = -1;
        dekeCooldownClient = 0;
        pokeCooldownClient = 0;
        scrapeSoundCooldown = 0;
        cachedPuck = null;
        skatingOnIce = false;
        STAMINA.reset();
        movementLocked = false;
        TEAM.set(null, null);
        clientStaminaLimited = true;
        lastSyncedSkateMode = HockeySpeedPolicy.SKATE_MODE_OFF;
        lastSyncedAnimId = Hockey.ANIM_NONE;
        lastSyncedAnimIntensity = 0.0F;
        ticksSinceAnimSync = 0;
        burstActiveNow = false;
        faceoffCueValue = -1;
        faceoffCueTicks = 0;
        MATCH_HUD.reset();
        HockeyCloseupCamera.reset();
        HockeyPlayerAnimator.clear();
        Hockey.clearClientGoals();
    }

    private static final java.util.IdentityHashMap<LivingEntity, Candidates> LOCAL = new java.util.IdentityHashMap<>();

    private static final class Candidates {
        long tick = Long.MIN_VALUE;
        final List<HockeyPuckEntity> nearby = new java.util.ArrayList<>();
    }

    // Keep the entire interpolation sweep, then apply the original exact box and cone at render time.
    private static List<HockeyPuckEntity> candidates(LivingEntity actor) {
        if (PUCKS.size() <= 1) return PUCKS;
        Candidates cached = LOCAL.get(actor);
        if (cached == null) {
            if (LOCAL.size() >= 256) LOCAL.clear();
            cached = new Candidates();
            LOCAL.put(actor, cached);
        }
        long tick = actor.getWorld().getTime();
        if (cached.tick != tick) {
            cached.tick = tick;
            cached.nearby.clear();
            double x = actor.getX(), y = actor.getY(), z = actor.getZ();
            for (HockeyPuckEntity puck : PUCKS) {
                if (puck.getBoundingBox().intersects(Math.min(actor.prevX, x) - 3, Math.min(actor.prevY, y) - 1,
                        Math.min(actor.prevZ, z) - 3, Math.max(actor.prevX, x) + 3,
                        Math.max(actor.prevY, y) + 1.8, Math.max(actor.prevZ, z) + 3)) cached.nearby.add(puck);
            }
        }
        return cached.nearby;
    }

    /**
     * Locates the nearest carried or forward-side free puck within {@link HockeyAnimationState#TRACK_MAX_DIST}
     * and writes its interpolated coordinates in {@code entity}'s body/look horizontal frame:
     * {@code [0]=localFwd, [1]=localLat (+right), [2]=localY}.
     */
    public static HockeyPuckEntity findTrackedPuckForEntity(LivingEntity entity, float tickDelta,
                                                            boolean useLookYaw, double[] outLocalFwdLatY) {
        if (entity == null || entity.getWorld() == null || outLocalFwdLatY == null || outLocalFwdLatY.length < 3) {
            return null;
        }
        double ex = entity.prevX + (entity.getX() - entity.prevX) * tickDelta;
        double ey = entity.prevY + (entity.getY() - entity.prevY) * tickDelta;
        double ez = entity.prevZ + (entity.getZ() - entity.prevZ) * tickDelta;
        float yaw = useLookYaw
                ? lerpAngleDeg(entity.prevYaw, entity.getYaw(), tickDelta)
                : lerpAngleDeg(entity.prevBodyYaw, entity.bodyYaw, tickDelta);
        double rad = Math.toRadians(yaw);
        double fx = -Math.sin(rad);
        double fz = Math.cos(rad);
        double rx = -fz;
        double rz = fx;

        HockeyPuckEntity best = null;
        double bestDistSq = Double.MAX_VALUE;
        int selfId = entity.getId();
        List<HockeyPuckEntity> nearby = candidates(entity);
        for (int i = 0; i < nearby.size(); i++) {
            HockeyPuckEntity p = nearby.get(i);
            if (!p.isAlive() || p.getWorld() != entity.getWorld()
                    || !p.getBoundingBox().intersects(ex - 3, ey - 1, ez - 3, ex + 3, ey + 1.8, ez + 3)) continue;
            double px = p.prevX + (p.getX() - p.prevX) * tickDelta;
            double py = p.prevY + (p.getY() - p.prevY) * tickDelta;
            double pz = p.prevZ + (p.getZ() - p.prevZ) * tickDelta;
            double dx = px - ex;
            double dy = py - ey;
            double dz = pz - ez;
            boolean carried = p.carrierEntityId() == selfId;
            if (!carried && (dy < -0.6 || dy > 1.35)) {
                continue;
            }
            double localFwd = dx * fx + dz * fz;
            double localLat = dx * rx + dz * rz;
            double distSq = localFwd * localFwd + localLat * localLat;
            if (!carried && (localFwd < HockeyAnimationState.TRACK_BEHIND_CUTOFF
                    || distSq > HockeyAnimationState.TRACK_MAX_DIST * HockeyAnimationState.TRACK_MAX_DIST)) {
                continue;
            }
            if (carried || (best == null || distSq < bestDistSq)) {
                best = p;
                bestDistSq = carried ? -1.0 : distSq;
                outLocalFwdLatY[0] = localFwd;
                outLocalFwdLatY[1] = localLat;
                outLocalFwdLatY[2] = dy;
                if (carried) {
                    return best;
                }
            }
        }
        return best;
    }

    private static float lerpAngleDeg(float prev, float cur, float delta) {
        float diff = cur - prev;
        while (diff < -180.0F) diff += 360.0F;
        while (diff >= 180.0F) diff -= 360.0F;
        return prev + diff * delta;
    }

    public static float staminaRatio() { return STAMINA.ratio01(); }
    public static float staminaAlpha() { return clientStaminaLimited ? STAMINA.hudAlpha() : 0.0F; }
    public static boolean isStaminaExhausted() { return STAMINA.isExhaustedLocked(); }
    public static boolean isBurstSkating() { return burstActiveNow; }
    public static int faceoffCueValue() { return faceoffCueTicks > 0 ? faceoffCueValue : -1; }

    public static boolean prefersHockeyHud(MinecraftClient mc) {
        return MATCH_HUD.active || faceoffCueTicks > 0 || isHoldingStick(mc)
                || (skatingOnIce && mc.player != null && mc.player.getMainHandStack().isEmpty());
    }

    public static boolean isHoldingStick(MinecraftClient mc) {
        return mc != null && mc.player != null
                && mc.player.getMainHandStack().getItem() instanceof HockeyStickItem;
    }

    public static boolean isCharging() {
        return chargingShot || chargingPass;
    }

    public static boolean isChargingShot() {
        return chargingShot;
    }

    public static boolean isSlapshotWindup() {
        return chargingShot && chargeTicks > HockeyStickState.WRIST_HOLD_MAX_TICKS;
    }

    public static boolean isSaucerCharge(MinecraftClient mc) {
        if (!chargingPass) return false;
        boolean lookUp = mc != null && mc.player != null
                && mc.player.getPitch() <= HockeyStickState.SAUCER_PITCH_THRESHOLD_DEG;
        return lookUp || chargeTicks > HockeyStickState.PASS_HOLD_MAX_TICKS;
    }

    public static float chargeRatio() {
        if (chargingShot) {
            if (chargeTicks <= HockeyStickState.WRIST_HOLD_MAX_TICKS) {
                return Math.min(1.0F, chargeTicks / (float) HockeyStickState.WRIST_HOLD_MAX_TICKS);
            }
            return Math.min(1.0F,
                    (chargeTicks - HockeyStickState.WRIST_HOLD_MAX_TICKS)
                            / (float) (HockeyStickState.SLAP_MAX_CHARGE_TICKS - HockeyStickState.WRIST_HOLD_MAX_TICKS));
        }
        if (chargingPass) {
            return Math.min(1.0F, chargeTicks / (float) HockeyStickState.SAUCER_MAX_CHARGE_TICKS);
        }
        return 0.0F;
    }

    public static HockeyPuckEntity cachedPuck(MinecraftClient mc) {
        if (mc == null || mc.world == null || mc.player == null) return null;
        return (cachedPuck != null && cachedPuck.isAlive() && cachedPuck.getWorld() == mc.world) ? cachedPuck : null;
    }

    public static boolean isLocalCarrying(MinecraftClient mc, HockeyPuckEntity puck) {
        return mc != null && mc.player != null && puck != null && puck.carrierEntityId() == mc.player.getId();
    }

    public static boolean attack(MinecraftClient mc) {
        if (movementLocked || !isHoldingStick(mc) || mc.currentScreen != null) {
            return false;
        }
        HockeyPuckEntity puck = cachedPuck(mc);
        if (isLocalCarrying(mc, puck)) {
            if (!chargingShot) {
                chargingShot = true;
                chargingPass = false;
                chargeTicks = 0;
                targetPuckId = puck.getId();
            }
            return true;
        }
        // Off-puck left click -> Poke Check lunge
        if (pokeCooldownClient <= 0) {
            pokeCooldownClient = HockeyStickState.POKE_COOLDOWN_TICKS;
            if (mc.world != null) {
                HockeyPlayerAnimator.trigger(mc.player.getId(), Hockey.ANIM_POKE_CHECK, 1.0F, mc.world.getTime());
            }
            sendAction(mc, puck != null ? puck.getId() : -1, Hockey.ACTION_POKE_CHECK, 1.0F, 0);
        }
        return true;
    }

    public static boolean use(MinecraftClient mc) {
        if (movementLocked || !isHoldingStick(mc) || mc.currentScreen != null) {
            return false;
        }
        if (isTargetingInteractableBlock(mc)) {
            return false;
        }
        HockeyPuckEntity puck = cachedPuck(mc);
        if (!isLocalCarrying(mc, puck)) {
            return false;
        }
        // Sneak + RMB while carrying -> instant Deke / Toe-Drag with subtle client skate glide nudge
        if (mc.player.isSneaking()) {
            if (dekeCooldownClient <= 0) {
                dekeCooldownClient = HockeyStickState.DEKE_COOLDOWN_TICKS;
                int strafe = resolveStrafeSign(mc);
                int side = strafe != 0 ? strafe : -lastDekeSideClient;
                lastDekeSideClient = side;
                sendAction(mc, puck.getId(), Hockey.ACTION_DEKE, 1.0F, strafe);
                if (mc.world != null) {
                    HockeyPlayerAnimator.trigger(mc.player.getId(),
                            side > 0 ? Hockey.ANIM_DEKE_RIGHT : Hockey.ANIM_DEKE_LEFT, 1.0F, mc.world.getTime());
                }
                double yawRad = Math.toRadians(mc.player.getYaw());
                double rx = -Math.cos(yawRad);
                double rz = -Math.sin(yawRad);
                Vec3d v = mc.player.getVelocity();
                mc.player.setVelocity(v.x + rx * side * 0.22, v.y, v.z + rz * side * 0.22);
            }
            return true;
        }
        if (!chargingPass) {
            chargingPass = true;
            chargingShot = false;
            chargeTicks = 0;
            targetPuckId = puck.getId();
        }
        return true;
    }

    private static int resolveStrafeSign(MinecraftClient mc) {
        boolean left = mc.options.leftKey.isPressed();
        boolean right = mc.options.rightKey.isPressed();
        if (right && !left) return 1;
        if (left && !right) return -1;
        return 0;
    }

    private static void tick(MinecraftClient mc) {
        if (dekeCooldownClient > 0) dekeCooldownClient--;
        if (pokeCooldownClient > 0) pokeCooldownClient--;
        if (scrapeSoundCooldown > 0) scrapeSoundCooldown--;
        if (mc == null || mc.player == null || mc.world == null) {
            reset();
            return;
        }
        if (faceoffCueTicks > 0) {
            faceoffCueTicks--;
            if (faceoffCueTicks == 0) faceoffCueValue = -1;
        }
        MATCH_HUD.tick();
        if (!MATCH_HUD.active || MATCH_HUD.phaseOrd == 3) TEAM.set(null, null);
        HockeyAnimationState.DEFAULT.prune(mc.world.getTime());
        if (!LOCAL.isEmpty() && mc.world.getTime() % 20 == 0) {
            LOCAL.values().removeIf(c -> mc.world.getTime() - c.tick > 120);
        }
        MATCH_MEMBERS.clear();
        for (io.github.hiroaaaa.ballsports.core.match.ScoreboardBlockEntity board : ScoreboardMatchRegistry.trackedClientBoards()) {
            if (board.getWorld() == mc.world && !board.isRemoved() && board.isHockey() && board.isMatchActiveOrIntermission()) {
                MATCH_MEMBERS.addAll(board.getSoccerRosterIds(true));
                MATCH_MEMBERS.addAll(board.getSoccerRosterIds(false));
            }
        }
        HockeyCloseupCamera.tick(mc);

        if (movementLocked) {
            mc.player.setVelocity(Vec3d.ZERO);
            chargingShot = chargingPass = false;
            STAMINA.tick(false, true);
            return;
        }
        // Refresh nearest puck once per tick (O(1) for HUD & input hooks)
        Box search = PUCKS.isEmpty() ? null : mc.player.getBoundingBox().expand(28.0, 8.0, 28.0);
        HockeyPuckEntity best = null;
        double bestDistSq = Double.MAX_VALUE;
        for (int i = 0; i < PUCKS.size(); i++) {
            HockeyPuckEntity p = PUCKS.get(i);
            if (!p.isAlive() || p.getWorld() != mc.world || !p.getBoundingBox().intersects(search)) continue;
            double d = p.squaredDistanceTo(mc.player);
            if (p.carrierEntityId() == mc.player.getId()) {
                best = p;
                break;
            }
            if (d < bestDistSq) {
                bestDistSq = d;
                best = p;
            }
        }
        cachedPuck = best;

        // Client-owned directional W/AD/Burst skating + stamina + Hockey Stop braking
        tickSkatingAndStop(mc);

        // Hold-and-release input polling for LMB shot & RMB pass
        if (mc.currentScreen != null || !isHoldingStick(mc)
                || (isCharging() && (!isLocalCarrying(mc, best) || best.getId() != targetPuckId))) {
            chargingShot = false;
            chargingPass = false;
            chargeTicks = 0;
            targetPuckId = -1;
            syncContinuousAnim(mc, Hockey.ANIM_NONE, 0.0F);
            return;
        }
        if (chargingShot) {
            if (mc.options.attackKey.isPressed()) {
                chargeTicks = Math.min(HockeyStickState.SLAP_MAX_CHARGE_TICKS, chargeTicks + 1);
            } else {
                boolean slap = chargeTicks > HockeyStickState.WRIST_HOLD_MAX_TICKS;
                float ratio = chargeRatio();
                sendAction(mc, targetPuckId, slap ? Hockey.ACTION_SLAPSHOT : Hockey.ACTION_WRIST_SHOT, ratio, 0);
                HockeyPlayerAnimator.trigger(mc.player.getId(),
                        slap ? Hockey.ANIM_SLAP_STRIKE : Hockey.ANIM_WRIST_SHOT, ratio, mc.world.getTime());
                chargingShot = false;
                chargeTicks = 0;
                targetPuckId = -1;
            }
        } else if (chargingPass) {
            if (mc.options.useKey.isPressed()) {
                chargeTicks = Math.min(HockeyStickState.SAUCER_MAX_CHARGE_TICKS, chargeTicks + 1);
            } else {
                boolean saucer = isSaucerCharge(mc);
                float ratio = chargeRatio();
                sendAction(mc, targetPuckId, saucer ? Hockey.ACTION_SAUCER_PASS : Hockey.ACTION_FLAT_PASS, ratio, 0);
                HockeyPlayerAnimator.trigger(mc.player.getId(),
                        saucer ? Hockey.ANIM_SAUCER_PASS : Hockey.ANIM_PASS, Math.max(0.5F, ratio), mc.world.getTime());
                chargingPass = false;
                chargeTicks = 0;
                targetPuckId = -1;
            }
        }

        // Sync continuous windup / hockey-stop states locally (zero-delay) and throttled to server for observers
        byte contAnim = Hockey.ANIM_NONE;
        float contIntensity = 0.0F;
        if (isSlapshotWindup()) {
            contAnim = Hockey.ANIM_SLAP_WINDUP;
            contIntensity = chargeRatio();
        } else if (isLocalHockeyStopping(mc) && !isCharging() && lastSyncedAnimId != Hockey.ANIM_SLAP_WINDUP) {
            Vec3d v = mc.player.getVelocity();
            float speed = (float) Math.hypot(v.x, v.z);
            contAnim = Hockey.ANIM_HOCKEY_STOP;
            contIntensity = Math.min(1.0F, speed / 0.24F);
        }
        syncContinuousAnim(mc, contAnim, contIntensity);
    }

    private static boolean isLocalHockeyStopping(MinecraftClient mc) {
        if (mc == null || mc.player == null || mc.world == null || !mc.player.isSneaking() || !mc.player.isOnGround()) {
            return false;
        }
        BlockPos under = BlockPos.ofFloored(mc.player.getX(), mc.player.getY() - 0.15, mc.player.getZ());
        if (!mc.world.isChunkLoaded(under) || !mc.world.getBlockState(under).isOf(Hockey.ICE_BLOCK)) {
            return false;
        }
        Vec3d v = mc.player.getVelocity();
        return Math.hypot(v.x, v.z) >= HockeyPhysics.HOCKEY_STOP_MIN_SPEED;
    }

    private static void syncContinuousAnim(MinecraftClient mc, byte animId, float intensity) {
        if (mc == null || mc.player == null || mc.world == null) {
            return;
        }
        long now = mc.world.getTime();
        if (animId != Hockey.ANIM_NONE) {
            HockeyAnimationState.DEFAULT.setContinuous(
                    mc.player.getId(), HockeyAnimationState.Action.byId(animId), intensity, now);
        } else if (lastSyncedAnimId != Hockey.ANIM_NONE) {
            HockeyAnimationState.DEFAULT.setContinuous(
                    mc.player.getId(), HockeyAnimationState.Action.byId(lastSyncedAnimId), 0.0F, now);
        }
        ticksSinceAnimSync++;
        boolean changed = animId != lastSyncedAnimId
                || (animId != Hockey.ANIM_NONE && Math.abs(intensity - lastSyncedAnimIntensity) > 0.08F);
        if (changed || (animId != Hockey.ANIM_NONE && ticksSinceAnimSync >= 4)) {
            lastSyncedAnimId = animId;
            lastSyncedAnimIntensity = intensity;
            ticksSinceAnimSync = 0;
            final byte sendId = animId;
            final float sendVal = intensity;
            BallSportsServices.PLATFORM.sendToServer(Hockey.ANIM_STATE_CHANNEL, buf -> {
                buf.writeByte(sendId);
                buf.writeFloat(sendVal);
                buf.writeByte(0);
            });
        }
    }

    private static void tickSkatingAndStop(MinecraftClient mc) {
        BlockPos under = BlockPos.ofFloored(mc.player.getX(), mc.player.getY() - 0.15, mc.player.getZ());
        boolean onHockeyIce = mc.world.isChunkLoaded(under) && mc.world.getBlockState(under).isOf(Hockey.ICE_BLOCK);
        skatingOnIce = onHockeyIce;
        boolean inRink = onHockeyIce || Hockey.isPlayerInRink(mc.player);
        float fwd = mc.player.input != null ? mc.player.input.movementForward : 0.0F;
        // MC movementSideways: +1 = A (left), -1 = D (right); policy expects +1 = right
        float right = mc.player.input != null ? -mc.player.input.movementSideways : 0.0F;
        boolean sneaking = mc.player.isSneaking();
        boolean sprintKey = mc.options != null && mc.options.sprintKey.isPressed();
        boolean wantBurst = onHockeyIce && !sneaking && fwd > 0.05F && sprintKey;

        boolean burstAllowed = STAMINA.tick(wantBurst, clientStaminaLimited);
        burstActiveNow = burstAllowed;
        if (onHockeyIce && wantBurst && !burstAllowed) {
            mc.player.setSprinting(false);
        }

        byte nextMode = HockeySpeedPolicy.SKATE_MODE_OFF;
        if (onHockeyIce && mc.player.isOnGround() && !sneaking && fwd > 0.05F) {
            nextMode = burstAllowed ? HockeySpeedPolicy.SKATE_MODE_BURST : HockeySpeedPolicy.SKATE_MODE_FWD;
        }
        if (nextMode != lastSyncedSkateMode) {
            lastSyncedSkateMode = nextMode;
            final byte sendMode = nextMode;
            BallSportsServices.PLATFORM.sendToServer(Hockey.SKATE_STATE_CHANNEL, buf -> buf.writeByte(sendMode));
        }

        if (!inRink) {
            return;
        }
        if (!mc.player.isOnGround()) {
            return;
        }
        Vec3d vel = mc.player.getVelocity();
        if (sneaking) {
            if (!onHockeyIce) {
                return;
            }
            double speed = Math.hypot(vel.x, vel.z);
            if (speed <= 0.01) {
                return;
            }
            HockeyPhysics.applyHockeyStopDamping(vel.x, vel.z, true, true, STOP_SCRATCH);
            mc.player.setVelocity(STOP_SCRATCH[0], vel.y, STOP_SCRATCH[1]);
            if (speed >= HockeyPhysics.HOCKEY_STOP_MIN_SPEED) {
                for (int i = 0; i < 2; i++) {
                    double ox = (mc.world.random.nextDouble() - 0.5) * 0.45;
                    double oz = (mc.world.random.nextDouble() - 0.5) * 0.45;
                    mc.world.addParticle(ParticleTypes.SNOWFLAKE,
                            mc.player.getX() + ox, mc.player.getY() + 0.05, mc.player.getZ() + oz,
                            -vel.x * 0.45, 0.06 + mc.world.random.nextDouble() * 0.06, -vel.z * 0.45);
                }
                if (scrapeSoundCooldown <= 0) {
                    scrapeSoundCooldown = 12;
                    mc.player.playSound(Hockey.SOUND_ICE_SCRAPE, 0.36F, 0.96F + mc.world.random.nextFloat() * 0.18F);
                    BallSportsServices.PLATFORM.sendToServer(Hockey.STOP_FX_CHANNEL, buf -> buf.writeByte(0));
                }
            }
            return;
        }

        if (onHockeyIce) {
            double yawRad = Math.toRadians(mc.player.getYaw());
            double fx = -Math.sin(yawRad);
            double fz = Math.cos(yawRad);
            HockeySpeedPolicy.computeDirectionalSkateVelocity(vel.x, vel.z, fx, fz, fwd, right, burstAllowed, SKATE_SCRATCH);
            mc.player.setVelocity(SKATE_SCRATCH[0], vel.y, SKATE_SCRATCH[1]);
            if (burstAllowed && mc.world.random.nextInt(2) == 0) {
                mc.world.addParticle(ParticleTypes.SNOWFLAKE,
                        mc.player.getX() - fx * 0.35 + (mc.world.random.nextDouble() - 0.5) * 0.25,
                        mc.player.getY() + 0.05,
                        mc.player.getZ() - fz * 0.35 + (mc.world.random.nextDouble() - 0.5) * 0.25,
                        -fx * 0.08, 0.02, -fz * 0.08);
            }
        }
    }

    private static void sendAction(MinecraftClient mc, int puckId, byte actionId, float charge01, int strafeSign) {
        final float yaw = mc.player.getYaw();
        final float pitch = mc.player.getPitch();
        BallSportsServices.PLATFORM.sendToServer(Hockey.ACTION_CHANNEL, buf -> {
            buf.writeVarInt(puckId);
            buf.writeByte(actionId);
            buf.writeFloat(charge01);
            buf.writeFloat(yaw);
            buf.writeFloat(pitch);
            buf.writeByte((byte) strafeSign);
        });
    }

    private static boolean isTargetingInteractableBlock(MinecraftClient mc) {
        if (mc.world == null || !(mc.crosshairTarget instanceof BlockHitResult)) {
            return false;
        }
        BlockHitResult hit = (BlockHitResult) mc.crosshairTarget;
        if (hit.getType() != HitResult.Type.BLOCK) {
            return false;
        }
        BlockPos pos = hit.getBlockPos();
        if (!mc.world.isChunkLoaded(pos)) {
            return false;
        }
        BlockState state = mc.world.getBlockState(pos);
        BlockEntity be = LoadedBlocks.entity(mc.world, pos);
        if (be != null) {
            return true;
        }
        Block b = state.getBlock();
        return b instanceof ScoreboardBlock
                || b instanceof DoorBlock
                || b instanceof TrapdoorBlock
                || b instanceof FenceGateBlock
                || b instanceof ButtonBlock
                || b instanceof LeverBlock
                || b instanceof CraftingTableBlock
                || b instanceof AnvilBlock
                || b instanceof BedBlock;
    }
}
