package io.github.hiroaaaa.ballsports.sport.soccer.client;

import io.github.hiroaaaa.ballsports.core.match.ScoreboardBlock;
import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;
import io.github.hiroaaaa.ballsports.core.util.LoadedBlocks;
import io.github.hiroaaaa.ballsports.sport.soccer.Soccer;
import io.github.hiroaaaa.ballsports.sport.soccer.block.SoccerGoalNetBlock;
import io.github.hiroaaaa.ballsports.sport.soccer.block.SoccerGoalNetBlockEntity;
import io.github.hiroaaaa.ballsports.sport.soccer.block.SoccerGoalPartBlock;
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerFieldSpec;
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerMatchMode;
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerPossessionState;
import io.github.hiroaaaa.ballsports.sport.soccer.entity.SoccerBallEntity;
import net.minecraft.block.AbstractChestBlock;
import net.minecraft.block.AbstractFurnaceBlock;
import net.minecraft.block.AbstractSignBlock;
import net.minecraft.block.AnvilBlock;
import net.minecraft.block.BarrelBlock;
import net.minecraft.block.BeaconBlock;
import net.minecraft.block.BedBlock;
import net.minecraft.block.BellBlock;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.BrewingStandBlock;
import net.minecraft.block.ButtonBlock;
import net.minecraft.block.CakeBlock;
import net.minecraft.block.CandleBlock;
import net.minecraft.block.CartographyTableBlock;
import net.minecraft.block.ChiseledBookshelfBlock;
import net.minecraft.block.ComparatorBlock;
import net.minecraft.block.ComposterBlock;
import net.minecraft.block.CrafterBlock;
import net.minecraft.block.CraftingTableBlock;
import net.minecraft.block.DaylightDetectorBlock;
import net.minecraft.block.DecoratedPotBlock;
import net.minecraft.block.DispenserBlock;
import net.minecraft.block.DoorBlock;
import net.minecraft.block.DragonEggBlock;
import net.minecraft.block.EnchantingTableBlock;
import net.minecraft.block.EnderChestBlock;
import net.minecraft.block.FenceGateBlock;
import net.minecraft.block.FletchingTableBlock;
import net.minecraft.block.FlowerPotBlock;
import net.minecraft.block.GrindstoneBlock;
import net.minecraft.block.HopperBlock;
import net.minecraft.block.LecternBlock;
import net.minecraft.block.LeverBlock;
import net.minecraft.block.LoomBlock;
import net.minecraft.block.NoteBlock;
import net.minecraft.block.RepeaterBlock;
import net.minecraft.block.RespawnAnchorBlock;
import net.minecraft.block.ShulkerBoxBlock;
import net.minecraft.block.SmithingTableBlock;
import net.minecraft.block.StonecutterBlock;
import net.minecraft.block.SweetBerryBushBlock;
import net.minecraft.block.TrapdoorBlock;
import net.minecraft.block.entity.BlockEntity;
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerCloseupTrack;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.Entity;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

/**
 * Client-side soccer input, zero-delay charge-release kick dispatch, yaw-swipe curl detection,
 * lob/header/volley/tackle actions, interactable-block passthrough, turf-break protection,
 * and S2C motion/net-deform/animation reception.
 */
public final class SoccerClient {
    public static final int SHOOT_MAX_CHARGE_TICKS = 18;
    public static final int PASS_MAX_CHARGE_TICKS = 10;
    public static final int LOB_MAX_CHARGE_TICKS = 14;

    private static boolean chargingShoot;
    private static boolean chargingLob;
    private static boolean chargingPass;
    private static int chargeTicks;
    private static int targetBallId = -1;
    private static int togglePresetCooldown;
    private static int tackleCooldown;
    private static int gkDiveCooldown;
    private static int syncedGkHolderId = -1;
    private static boolean remoteChargeSent;

    private static float prevYaw = Float.NaN;
    private static final float[] YAW_DELTAS = new float[3];
    private static int yawCursor;

    // Per-tick caches so rendering, HUD suppression, and block-break guards stay O(1) with zero per-frame entity scans.
    private static SoccerBallEntity cachedHudBall;
    private static boolean cachedActive;

    // Client-side active soccer team roster for pure-client teammate glow & TLM vanilla voice muting (O(1) per frame).
    public static final int TEAMMATE_GLOW_RED_RGB = 0xFFFFFF;
    public static final int TEAMMATE_GLOW_BLUE_RGB = 0xFFFFFF;
    private static final int ROSTER_STALE_TICKS = 80;
    private static int rosterBallId = -1;
    private static boolean rosterActive;
    private static long rosterExpireTick;
    private static int staminaBall = -1, staminaPercent;
    private static boolean exhausted;
    private static long staminaUntil;

    static int stamina(SoccerBallEntity ball) {
        return ball.getId() == staminaBall && ball.isMatchActive() && ball.getWorld().getTime() <= staminaUntil
                ? staminaPercent : -1;
    }

    static boolean tired() { return exhausted; }
    private static final it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap TEAMS =
            new it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap();

    private SoccerClient() {
    }

    public static void register() {
        BallSportsServices.client().registerS2C(Soccer.MOTION_CHANNEL, buf -> {
            int entityId = buf.readVarInt();
            int revision = buf.readVarInt();
            double px = buf.readDouble();
            double py = buf.readDouble();
            double pz = buf.readDouble();
            float vx = buf.readFloat();
            float vy = buf.readFloat();
            float vz = buf.readFloat();
            float sx = buf.readFloat();
            float sy = buf.readFloat();
            float sz = buf.readFloat();
            byte mode = buf.readByte();
            int carrierId = buf.readVarInt();
            int scoreRed = buf.readVarInt();
            int scoreBlue = buf.readVarInt();
            MinecraftClient mc = MinecraftClient.getInstance();
            mc.execute(() -> {
                if (mc.world == null) return;
                Entity e = mc.world.getEntityById(entityId);
                if (e instanceof SoccerBallEntity) {
                    ((SoccerBallEntity) e).acceptClientMotion(
                            revision, new Vec3d(px, py, pz), new Vec3d(vx, vy, vz),
                            new Vec3d(sx, sy, sz), mode, carrierId, scoreRed, scoreBlue);
                }
            });
        });

        BallSportsServices.client().registerS2C(Soccer.NET_HIT_CHANNEL, buf -> {
            BlockPos goalPos = buf.readBlockPos();
            float u = buf.readFloat();
            float y = buf.readFloat();
            float w = buf.readFloat();
            float intensity = buf.readFloat();
            int ballId = buf.isReadable() ? buf.readVarInt() : -1;
            MinecraftClient mc = MinecraftClient.getInstance();
            mc.execute(() -> SoccerCloseupCamera.onRipple(ballId, () -> {
                if (mc.world == null || !mc.world.isChunkLoaded(goalPos)) return;
                if (LoadedBlocks.entity(mc.world, goalPos) instanceof SoccerGoalNetBlockEntity) {
                    ((SoccerGoalNetBlockEntity) LoadedBlocks.entity(mc.world, goalPos))
                            .deform().trigger(u, y, w, intensity, mc.world.getTime());
                }
            }));
        });

        BallSportsServices.client().registerS2C(Soccer.ANIM_CHANNEL, buf -> {
            int entityId = buf.readVarInt();
            byte actionId = buf.readByte();
            float intensity = buf.readFloat();
            byte footFlag = buf.readByte();
            int goalBall = buf.isReadable() ? buf.readVarInt() : -1;
            MinecraftClient mc = MinecraftClient.getInstance();
            mc.execute(() -> {
                if (mc.world == null) return;
                SoccerAnimationState.Action act = SoccerAnimationState.Action.byId(actionId);
                if (act.celebration() && goalBall >= 0) {
                    SoccerCloseupCamera.onCelebration(entityId, goalBall, () -> {
                        if (mc.world == null) return;
                        SoccerAnimationState.trigger(entityId, act, intensity, footFlag, mc.world.getTime());
                        SoccerCloseupCamera.onScored(mc, entityId, goalBall);
                    });
                } else if (act != SoccerAnimationState.Action.NONE) {
                    SoccerAnimationState.trigger(entityId, act, intensity, footFlag, mc.world.getTime());
                }
            });
        });

        BallSportsServices.client().registerS2C(Soccer.CLOSEUP_CHANNEL, buf -> {
            int shooterId = buf.readVarInt();
            int ballId = buf.readVarInt();
            if (shooterId == -1) {
                MinecraftClient.getInstance().execute(() -> SoccerCloseupCamera.cancel(ballId));
                return;
            }
            byte kickActionId = buf.readByte();
            int predictedGoalTicks = buf.readVarInt();
            if (predictedGoalTicks <= 0 || predictedGoalTicks > 70) return;
            double impactX = buf.readDouble();
            double impactY = buf.readDouble();
            double impactZ = buf.readDouble();
            float velX = buf.readFloat();
            float velY = buf.readFloat();
            float velZ = buf.readFloat();
            int slowMoCoreTicks = buf.isReadable() ? buf.readVarInt() : SoccerCloseupCamera.DEFAULT_SLOWMO_CORE_TICKS;
            int slowMoRampTicks = buf.isReadable() ? buf.readVarInt() : SoccerCloseupCamera.DEFAULT_SLOWMO_RAMP_TICKS;
            float slowMoCoreScale = buf.isReadable() ? buf.readFloat() : (float) SoccerCloseupCamera.SLOWMO_CORE_TIME_SCALE;
            double kickerU = buf.isReadable() ? buf.readDouble() : Double.NaN;
            double kickerW = buf.isReadable() ? buf.readDouble() : Double.NaN;
            double[] points = new double[buf.isReadable() ? (predictedGoalTicks + SoccerCloseupTrack.TAIL + 1) * 3 : 0];
            for (int i = 0; i < points.length; i++) points[i] = buf.readFloat();
            MinecraftClient mc = MinecraftClient.getInstance();
            mc.execute(() -> SoccerCloseupCamera.onServerCloseup(
                    mc, shooterId, ballId, kickActionId, predictedGoalTicks,
                    impactX, impactY, impactZ, velX, velY, velZ,
                    slowMoCoreTicks, slowMoRampTicks, slowMoCoreScale, kickerU, kickerW, points));
        });

        BallSportsServices.client().registerS2C(Soccer.STAMINA_CHANNEL, buf -> {
            int id = buf.readVarInt();
            int percent = buf.readUnsignedByte();
            boolean tired = buf.readBoolean();
            MinecraftClient mc = MinecraftClient.getInstance();
            mc.execute(() -> {
                if (mc.world == null) return;
                staminaBall = id;
                staminaPercent = Math.min(100, percent);
                exhausted = tired;
                staminaUntil = mc.world.getTime() + 12;
            });
        });
        BallSportsServices.client().registerS2C(Soccer.ROSTER_CHANNEL, buf -> {
            int ballId = buf.readVarInt();
            boolean active = buf.readBoolean();
            int redCount = Math.max(0, Math.min(16, buf.readVarInt()));
            int[] reds = new int[redCount];
            for (int i = 0; i < redCount; i++) reds[i] = buf.readVarInt();
            int blueCount = Math.max(0, Math.min(16, buf.readVarInt()));
            int[] blues = new int[blueCount];
            for (int i = 0; i < blueCount; i++) blues[i] = buf.readVarInt();
            MinecraftClient mc = MinecraftClient.getInstance();
            mc.execute(() -> {
                if (!active || mc.world == null) {
                    if (rosterBallId == ballId || mc.world == null) {
                        clearRoster();
                    }
                    return;
                }
                // A nearby match also broadcasts to spectators. Keep the local player's own roster.
                if (ballId != rosterBallId && mc.player != null
                        && participantBallId(mc.player.getId(), mc.world.getTime()) >= 0
                        && mc.world.getEntityById(rosterBallId) != null) {
                    return;
                }
                rosterBallId = ballId;
                rosterActive = true;
                TEAMS.clear();
                for (int id : blues) TEAMS.put(id, SoccerFieldSpec.TEAM_BLUE);
                for (int id : reds) TEAMS.put(id, SoccerFieldSpec.TEAM_RED);
                rosterExpireTick = mc.world.getTime() + ROSTER_STALE_TICKS;
            });
        });

        BallSportsServices.client().registerS2C(Soccer.INTRO_CHANNEL, buf -> {
            int ballId = buf.readVarInt();
            boolean active = buf.readBoolean();
            double ox = active ? buf.readDouble() : 0.0;
            double oy = active ? buf.readDouble() : 0.0;
            double oz = active ? buf.readDouble() : 0.0;
            boolean alongX = !active || buf.readBoolean();
            float halfLen = active ? buf.readFloat() : 22.0F;
            float halfWid = active ? buf.readFloat() : 14.0F;
            byte koTeam = active ? buf.readByte() : (byte) SoccerFieldSpec.TEAM_RED;
            int tossTicks = active ? buf.readVarInt() : SoccerMatchMode.INTRO_TOSS_TICKS;
            int countdownTicks = active ? buf.readVarInt() : SoccerMatchMode.INTRO_COUNTDOWN_TICKS;
            MinecraftClient mc = MinecraftClient.getInstance();
            mc.execute(() -> SoccerIntroCamera.onServerIntro(
                    mc, ballId, active, ox, oy, oz, alongX, halfLen, halfWid, koTeam, tossTicks, countdownTicks));
        });

        BallSportsServices.client().registerEndClientTick(SoccerClient::tick);
        BallSportsServices.client().registerClientEntities(entity -> {}, entity -> {
            if (!rosterActive) return;
            if (entity.getId() == rosterBallId) clearRoster();
            else TEAMS.remove(entity.getId());
        }, SoccerClient::reset);
        BallSportsServices.client().registerClientDisconnect(SoccerClient::reset);
        io.github.hiroaaaa.ballsports.core.client.ScoreboardScreen.setSoccerLineupOpener(
                (parent, board) -> new SoccerLineupScreen(parent, board));
    }

    public static void reset() {
        chargingShoot = false;
        chargingLob = false;
        chargingPass = false;
        chargeTicks = 0;
        targetBallId = -1;
        togglePresetCooldown = 0;
        tackleCooldown = 0;
        gkDiveCooldown = 0;
        syncedGkHolderId = -1;
        remoteChargeSent = false;
        cachedHudBall = null;
        cachedActive = false;
        prevYaw = Float.NaN;
        for (int i = 0; i < YAW_DELTAS.length; i++) {
            YAW_DELTAS[i] = 0.0F;
        }
        SoccerAnimationState.clear();
        SoccerCloseupCamera.reset();
        SoccerIntroCamera.reset();
        clearRoster();
    }

    private static void clearRoster() {
        rosterBallId = -1;
        rosterActive = false;
        rosterExpireTick = 0L;
        staminaBall = -1;
        TEAMS.clear();
    }

    /** Pure client-side query: returns TEAM_RED, TEAM_BLUE, or TEAM_NONE for an entity in the active synced match. */
    public static int teamOfClientEntity(int entityId) {
        return rosterActive ? TEAMS.getOrDefault(entityId, SoccerFieldSpec.TEAM_NONE) : SoccerFieldSpec.TEAM_NONE;
    }

    /** Returns true if an entity (player or maid) is currently participating in the active synced soccer match. */
    public static boolean isMatchParticipantEntity(int entityId) {
        return teamOfClientEntity(entityId) != SoccerFieldSpec.TEAM_NONE;
    }

    static int participantBallId(int entityId, long nowTick) {
        return nowTick <= rosterExpireTick && isMatchParticipantEntity(entityId) ? rosterBallId : -1;
    }

    /** Pure logic predicate (unit-testable) deciding whether {@code targetId} gets client-only teammate glow. */
    public static boolean shouldGlowTeammate(boolean settingEnabled, boolean matchActive,
                                             int localPlayerId, int targetEntityId,
                                             int localTeam, int targetTeam) {
        if (!settingEnabled || !matchActive || localPlayerId == targetEntityId) {
            return false;
        }
        return localTeam != SoccerFieldSpec.TEAM_NONE && localTeam == targetTeam;
    }

    /** Pure client-side teammate glow outline check invoked by MinecraftClientMixin.hasOutline. */
    public static boolean shouldShowTeammateGlow(Entity entity) {
        if (!rosterActive || !io.github.hiroaaaa.ballsports.core.client.BallSportsClientSettings.isSoccerTeammateGlowEnabled()
                || entity == null || !entity.isAlive()) {
            return false;
        }
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc == null || mc.player == null || mc.world == null) {
            return false;
        }
        if (mc.world.getTime() > rosterExpireTick) {
            return false;
        }
        int localTeam = teamOfClientEntity(mc.player.getId());
        int targetTeam = teamOfClientEntity(entity.getId());
        return shouldGlowTeammate(true,
                rosterActive, mc.player.getId(), entity.getId(), localTeam, targetTeam);
    }

    /** Returns RGB outline tint for a glowing soccer teammate, or -1 if vanilla color should be kept. */
    public static int teammateGlowColorRgb(Entity entity) {
        if (!shouldShowTeammateGlow(entity)) {
            return -1;
        }
        int team = teamOfClientEntity(entity.getId());
        return team == SoccerFieldSpec.TEAM_RED ? TEAMMATE_GLOW_RED_RGB : TEAMMATE_GLOW_BLUE_RGB;
    }

    public static boolean isCharging() {
        return chargingShoot || chargingLob || chargingPass;
    }

    public static boolean isChargingPass() {
        return chargingPass;
    }

    public static boolean isChargingLob() {
        return chargingLob;
    }

    public static int targetBallId() {
        return targetBallId;
    }

    public static float chargeRatio() {
        if (chargingShoot) {
            return Math.min(1.0F, chargeTicks / (float) SHOOT_MAX_CHARGE_TICKS);
        }
        if (chargingLob) {
            return Math.min(1.0F, chargeTicks / (float) LOB_MAX_CHARGE_TICKS);
        }
        if (chargingPass) {
            return Math.min(1.0F, chargeTicks / (float) PASS_MAX_CHARGE_TICKS);
        }
        return 0.0F;
    }

    /** Pure block-class predicate guaranteeing right-clicks on scoreboards and interactable blocks always pass through. */
    public static boolean shouldPassThroughBlockClass(Class<?> blockClass, boolean hasBlockEntity) {
        if (blockClass == null) {
            return false;
        }
        if (ScoreboardBlock.class.isAssignableFrom(blockClass)) {
            return true;
        }
        if (SoccerGoalNetBlock.class.isAssignableFrom(blockClass)
                || SoccerGoalPartBlock.class.isAssignableFrom(blockClass)) {
            return false;
        }
        if (hasBlockEntity) {
            return true;
        }
        return CraftingTableBlock.class.isAssignableFrom(blockClass)
                || AnvilBlock.class.isAssignableFrom(blockClass)
                || CartographyTableBlock.class.isAssignableFrom(blockClass)
                || FletchingTableBlock.class.isAssignableFrom(blockClass)
                || GrindstoneBlock.class.isAssignableFrom(blockClass)
                || LoomBlock.class.isAssignableFrom(blockClass)
                || SmithingTableBlock.class.isAssignableFrom(blockClass)
                || StonecutterBlock.class.isAssignableFrom(blockClass)
                || DoorBlock.class.isAssignableFrom(blockClass)
                || TrapdoorBlock.class.isAssignableFrom(blockClass)
                || FenceGateBlock.class.isAssignableFrom(blockClass)
                || ButtonBlock.class.isAssignableFrom(blockClass)
                || LeverBlock.class.isAssignableFrom(blockClass)
                || NoteBlock.class.isAssignableFrom(blockClass)
                || RepeaterBlock.class.isAssignableFrom(blockClass)
                || ComparatorBlock.class.isAssignableFrom(blockClass)
                || CakeBlock.class.isAssignableFrom(blockClass)
                || BedBlock.class.isAssignableFrom(blockClass)
                || ComposterBlock.class.isAssignableFrom(blockClass)
                || RespawnAnchorBlock.class.isAssignableFrom(blockClass)
                || BellBlock.class.isAssignableFrom(blockClass)
                || SweetBerryBushBlock.class.isAssignableFrom(blockClass)
                || CandleBlock.class.isAssignableFrom(blockClass)
                || FlowerPotBlock.class.isAssignableFrom(blockClass)
                || DaylightDetectorBlock.class.isAssignableFrom(blockClass)
                || DragonEggBlock.class.isAssignableFrom(blockClass)
                || AbstractSignBlock.class.isAssignableFrom(blockClass)
                || AbstractChestBlock.class.isAssignableFrom(blockClass)
                || AbstractFurnaceBlock.class.isAssignableFrom(blockClass)
                || ShulkerBoxBlock.class.isAssignableFrom(blockClass)
                || HopperBlock.class.isAssignableFrom(blockClass)
                || DispenserBlock.class.isAssignableFrom(blockClass)
                || EnchantingTableBlock.class.isAssignableFrom(blockClass)
                || BrewingStandBlock.class.isAssignableFrom(blockClass)
                || BeaconBlock.class.isAssignableFrom(blockClass)
                || LecternBlock.class.isAssignableFrom(blockClass)
                || EnderChestBlock.class.isAssignableFrom(blockClass)
                || BarrelBlock.class.isAssignableFrom(blockClass)
                || ChiseledBookshelfBlock.class.isAssignableFrom(blockClass)
                || DecoratedPotBlock.class.isAssignableFrom(blockClass)
                || CrafterBlock.class.isAssignableFrom(blockClass);
    }

    public static boolean shouldPassThroughBlockUse(BlockState state, BlockEntity blockEntity) {
        if (state == null) {
            return false;
        }
        Block block = state.getBlock();
        return shouldPassThroughBlockClass(block != null ? block.getClass() : null, blockEntity != null);
    }

    /** Pure decision gate deciding whether local player WASD/jump should be silently locked during pre-match intro. */
    public static boolean shouldLockPreMatchMovement(byte matchModeId, int matchHudMeta, boolean isMatchParticipant) {
        if (!isMatchParticipant) {
            return false;
        }
        if (matchModeId != SoccerMatchMode.Mode.MATCH_3V3.id
                && matchModeId != SoccerMatchMode.Mode.MATCH_5V5.id) {
            return false;
        }
        SoccerMatchMode.Phase phase = SoccerMatchMode.unpackPhase(matchHudMeta);
        return phase == SoccerMatchMode.Phase.INTRO_TOSS || phase == SoccerMatchMode.Phase.INTRO_COUNTDOWN;
    }

    /** Client check invoked by KeyboardInputMixin to silently suppress WASD/jump without affecting look or ESC. */
    public static boolean isPreMatchMovementLocked(MinecraftClient mc) {
        if (mc == null || mc.player == null || mc.world == null || mc.player.isSpectator()) {
            return false;
        }
        int ballId = participantBallId(mc.player.getId(), mc.world.getTime());
        if (ballId < 0) {
            return false;
        }
        Entity entity = mc.world.getEntityById(ballId);
        if (!(entity instanceof SoccerBallEntity) || !entity.isAlive()) {
            return false;
        }
        SoccerBallEntity ball = (SoccerBallEntity) entity;
        return shouldLockPreMatchMovement(ball.matchModeId(), ball.matchHudMeta(), true);
    }

    /** Pure decision gate for bare-handed off-ball RMB context calls (never intercepts post-match or interactive blocks). */
    public static boolean shouldInterceptContextCall(byte matchModeId, int matchHudMeta,
                                                     boolean targetingInteractableBlock) {
        if (targetingInteractableBlock) {
            return false;
        }
        if (matchModeId != SoccerMatchMode.Mode.MATCH_3V3.id
                && matchModeId != SoccerMatchMode.Mode.MATCH_5V5.id) {
            return false;
        }
        SoccerMatchMode.Phase phase = SoccerMatchMode.unpackPhase(matchHudMeta);
        return phase != SoccerMatchMode.Phase.IDLE
                && phase != SoccerMatchMode.Phase.FINISHED
                && phase != SoccerMatchMode.Phase.INTRO_TOSS
                && phase != SoccerMatchMode.Phase.INTRO_COUNTDOWN;
    }

    public static boolean isTargetingInteractableBlock(MinecraftClient mc) {
        if (mc == null || mc.world == null || !(mc.crosshairTarget instanceof BlockHitResult)) {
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
        return shouldPassThroughBlockUse(state, be);
    }

    public static boolean isTargetingScoreboard(MinecraftClient mc) {
        if (mc == null || mc.world == null || !(mc.crosshairTarget instanceof BlockHitResult)) {
            return false;
        }
        BlockHitResult hit = (BlockHitResult) mc.crosshairTarget;
        if (hit.getType() != HitResult.Type.BLOCK) {
            return false;
        }
        BlockPos pos = hit.getBlockPos();
        return mc.world.isChunkLoaded(pos) && mc.world.getBlockState(pos).getBlock() instanceof ScoreboardBlock;
    }

    public static boolean isGkHoldLocalPlayer(MinecraftClient mc, SoccerBallEntity ball) {
        return mc != null && mc.player != null && ball != null
                && ball.packedMode() == 5
                && ball.carrierEntityId() == mc.player.getId();
    }

    /** The keeper cannot start a save on a stationary penalty, or the client spends the cooldown too soon. */
    public static boolean allowsPenaltyInput(byte modeId, int meta, int team, boolean dive) {
        if (modeId != SoccerMatchMode.Mode.PENALTY_SHOOTOUT.id) return true;
        int attacking = SoccerMatchMode.unpackBlueTurn(meta) ? SoccerFieldSpec.TEAM_BLUE : SoccerFieldSpec.TEAM_RED;
        SoccerMatchMode.Phase phase = SoccerMatchMode.unpackPhase(meta);
        if (dive) return phase == SoccerMatchMode.Phase.PENALTY_IN_FLIGHT && team == -attacking;
        return phase == SoccerMatchMode.Phase.PENALTY_AIMING
                && (team == SoccerFieldSpec.TEAM_NONE || team == attacking);
    }

    private static int localBallTeam(MinecraftClient mc, SoccerBallEntity ball) {
        return rosterBallId == ball.getId() && mc.world != null && mc.world.getTime() <= rosterExpireTick
                ? teamOfClientEntity(mc.player.getId()) : SoccerFieldSpec.TEAM_NONE;
    }

    static boolean canKick(MinecraftClient mc, SoccerBallEntity ball) {
        byte modeId = ball.matchModeId();
        return modeId != SoccerMatchMode.Mode.PENALTY_SHOOTOUT.id
                || allowsPenaltyInput(modeId, ball.matchHudMeta(), localBallTeam(mc, ball), false);
    }

    /** True when the local player is inside their own penalty box and a live ball threatens goal -> LMB/RMB dives! */
    public static boolean isGkDiveCandidate(MinecraftClient mc, SoccerBallEntity ball) {
        if (mc == null || mc.player == null || ball == null || !ball.isFieldBound()) {
            return false;
        }
        if (ball.packedMode() == 4 || ball.packedMode() == 5 || ball.carrierEntityId() == mc.player.getId()) {
            return false;
        }
        SoccerFieldSpec spec = ball.fieldSpec();
        double pu = spec.toLocalU(mc.player.getX(), mc.player.getZ());
        double pw = spec.toLocalW(mc.player.getX(), mc.player.getZ());
        int team = localBallTeam(mc, ball);
        if (team == SoccerFieldSpec.TEAM_NONE) {
            team = pu <= 0.0 ? SoccerFieldSpec.TEAM_RED : SoccerFieldSpec.TEAM_BLUE;
        }
        if (!allowsPenaltyInput(ball.matchModeId(), ball.matchHudMeta(), team, true)
                || !spec.isInsideOwnPenaltyBox(pu, pw, team)) {
            return false;
        }
        double bu = spec.toLocalU(ball.getX(), ball.getZ());
        double bw = spec.toLocalW(ball.getX(), ball.getZ());
        Vec3d vel = ball.getWorldVelocityMs();
        double bvu = spec.vecToLocalU(vel.x, vel.z);
        double ownGoalU = team == SoccerFieldSpec.TEAM_RED ? -spec.halfLength : spec.halfLength;
        double distToBall = Math.hypot(bu - pu, bw - pw);
        boolean approachingOwnGoal = ((ownGoalU - bu) * bvu > 0.35)
                && vel.horizontalLength() > 4.2
                && Math.abs(bu - ownGoalU) <= spec.penaltyAreaDepth + 14.0;
        boolean lowMidInBox = spec.isInsideOwnPenaltyBox(bu, bw, team)
                && distToBall >= 1.25 && distToBall <= 9.5;
        return approachingOwnGoal || lowMidInBox;
    }

    private static float resolveDiveSideHint(MinecraftClient mc) {
        if (mc == null || mc.options == null) return 0.0F;
        boolean left = mc.options.leftKey.isPressed();
        boolean right = mc.options.rightKey.isPressed();
        if (right && !left) return 1.0F;
        if (left && !right) return -1.0F;
        return 0.0F;
    }

    public static boolean isTackleTarget(MinecraftClient mc, SoccerBallEntity ball) {
        if (mc == null || mc.player == null || ball == null) {
            return false;
        }
        int cid = ball.carrierEntityId();
        return cid >= 0 && cid != mc.player.getId()
                && ball.squaredDistanceTo(mc.player) <= 2.85 * 2.85;
    }

    public static boolean isAerialTarget(MinecraftClient mc, SoccerBallEntity ball) {
        if (mc == null || mc.player == null || ball == null) {
            return false;
        }
        if (ball.squaredDistanceTo(mc.player) > 3.1 * 3.1) {
            return false;
        }
        double localY = ball.getY() - mc.player.getY();
        return localY >= 0.72 && localY <= 2.45;
    }

    /** O(1) cached lookup of the nearest soccer ball (within 76 blocks), refreshed once per client tick. */
    public static SoccerBallEntity cachedHudBall(MinecraftClient mc) {
        if (mc == null || mc.world == null || mc.player == null) {
            return null;
        }
        SoccerBallEntity ball = cachedHudBall;
        return (ball != null && ball.isAlive() && ball.getWorld() == mc.world) ? ball : null;
    }

    static boolean acceptsInput(net.minecraft.entity.player.PlayerEntity player) {
        return player.getMainHandStack().isEmpty() || Soccer.isSoccerItem(player);
    }

    /** True when player is actively playing soccer (O(1) cached; prevents accidental left-click turf breaking). */
    public static boolean active(MinecraftClient mc) {
        if (mc == null || mc.player == null || mc.currentScreen != null || !acceptsInput(mc.player)) {
            return false;
        }
        if (chargingShoot || chargingLob || chargingPass) {
            return true;
        }
        if (Soccer.isSoccerItem(mc.player)) {
            return mc.player.getMainHandStack().isOf(Soccer.BALL_ITEM);
        }
        return mc.player.getMainHandStack().isEmpty() && cachedActive;
    }

    private static SoccerBallEntity kickTarget(MinecraftClient mc) {
        if (mc == null || mc.player == null) {
            return null;
        }
        SoccerBallEntity cached = cachedHudBall(mc);
        if (cached != null && cached.squaredDistanceTo(mc.player) <= 17.5) {
            return cached;
        }
        return Soccer.findNearbyBall(mc.player, 4.2);
    }

    public static boolean attack(MinecraftClient mc) {
        if (mc == null || mc.player == null || mc.currentScreen != null || !acceptsInput(mc.player)) {
            return false;
        }
        if (isPreMatchMovementLocked(mc)) {
            return true;
        }
        if (mc.player.getMainHandStack().isOf(Soccer.PITCH_BUILDER)) {
            if (togglePresetCooldown <= 0) {
                togglePresetCooldown = 6;
                final float pitch = mc.player.getPitch();
                final float yaw = mc.player.getYaw();
                BallSportsServices.PLATFORM.sendToServer(Soccer.ACTION_CHANNEL, buf -> {
                    buf.writeVarInt(-1);
                    buf.writeByte(Soccer.ACTION_TOGGLE_PITCH_PRESET);
                    buf.writeFloat(0.0F);
                    buf.writeFloat(0.0F);
                    buf.writeFloat(pitch);
                    buf.writeFloat(yaw);
                });
            }
            return true;
        }
        SoccerBallEntity hudBall = cachedHudBall(mc);
        // Local player holding ball in GK_HOLD: LMB executes high/long drop-kick punt upfield!
        if (isGkHoldLocalPlayer(mc, hudBall)) {
            sendRawAction(mc, hudBall.getId(), Soccer.ACTION_GK_PUNT, mc.player.isSneaking() ? 0.0F : 1.0F, 0.0F);
            return true;
        }
        // Defending inside own penalty box as goalkeeper: LMB triggers lateral diving save!
        if (isGkDiveCandidate(mc, hudBall) && !isTackleTarget(mc, hudBall)) {
            if (gkDiveCooldown <= 0) {
                gkDiveCooldown = Soccer.PLAYER_GK_DIVE_COOLDOWN_TICKS;
                sendRawAction(mc, hudBall.getId(), Soccer.ACTION_GK_DIVE, resolveDiveSideHint(mc), 0.0F);
            }
            return true;
        }
        SoccerBallEntity ball = kickTarget(mc);
        if (ball == null) {
            // Still guard turf-breaking when inside pitch bare-handed or holding soccer ball.
            return active(mc);
        }
        if (!canKick(mc, ball)) return true;
        // Defending close to an opposing carrier: active standing tackle lunge!
        if (isTackleTarget(mc, ball)) {
            if (tackleCooldown <= 0) {
                tackleCooldown = Soccer.PLAYER_TACKLE_COOLDOWN_TICKS;
                if (mc.world != null) {
                    SoccerAnimationState.trigger(mc.player.getId(), SoccerAnimationState.Action.TACKLE_LUNGE,
                            0.92F, 0, mc.world.getTime());
                }
                sendRawAction(mc, ball.getId(), Soccer.ACTION_TACKLE, 0.0F, 0.0F);
            }
            return true;
        }
        // Sneak at head height for an explicit header. Leave a normal press available for a charged strike.
        double relY = ball.getY() + SoccerFieldSpec.DEFAULT_BALL_RADIUS - mc.player.getY();
        if (mc.player.isSneaking() && relY >= 1.45 && relY <= 2.35
                && ball.squaredDistanceTo(mc.player) <= 3.1 * 3.1) {
            if (mc.world != null) {
                SoccerAnimationState.trigger(mc.player.getId(), SoccerAnimationState.Action.HEADER,
                        0.85F, 1, mc.world.getTime());
            }
            targetBallId = ball.getId();
            sendKick(mc, SoccerPossessionState.KickAction.HEADER, 0.65F);
            targetBallId = -1;
            return true;
        }
        if (!chargingShoot && !chargingLob) {
            boolean lob = mc.player.isSneaking();
            chargingLob = lob;
            chargingShoot = !lob;
            chargingPass = false;
            chargeTicks = 0;
            targetBallId = ball.getId();
        }
        return true;
    }

    public static boolean use(MinecraftClient mc) {
        if (mc == null || mc.player == null || mc.currentScreen != null || !acceptsInput(mc.player)) {
            return false;
        }
        // Unconditionally allow ScoreboardBlock and all vanilla/modded interactable blocks (free, in-match, or post-match).
        if (isTargetingInteractableBlock(mc)) {
            return false;
        }
        if (isPreMatchMovementLocked(mc)) {
            return true;
        }
        // Let SoccerBallItem and SoccerPitchBuilderItem run their own right-click reset/build/place actions!
        if (Soccer.isSoccerItem(mc.player)) {
            return false;
        }
        if (!mc.player.getMainHandStack().isEmpty()) {
            return false;
        }
        SoccerBallEntity hudBall = cachedHudBall(mc);
        // Local player holding ball in GK_HOLD: RMB executes directional hand throw to in-bounds teammate!
        if (isGkHoldLocalPlayer(mc, hudBall)) {
            sendRawAction(mc, hudBall.getId(), Soccer.ACTION_GK_THROW, 0.68F, 0.0F);
            return true;
        }
        // Sneak + right-click directly on a ball entity must reach SoccerBallEntity.interact() to pick up free balls.
        if (mc.player.isSneaking()
                && mc.crosshairTarget instanceof net.minecraft.util.hit.EntityHitResult
                && ((net.minecraft.util.hit.EntityHitResult) mc.crosshairTarget).getEntity() instanceof SoccerBallEntity) {
            return false;
        }
        // Defending inside own penalty box as goalkeeper: RMB triggers lateral diving save!
        if (isGkDiveCandidate(mc, hudBall)) {
            if (gkDiveCooldown <= 0) {
                gkDiveCooldown = Soccer.PLAYER_GK_DIVE_COOLDOWN_TICKS;
                sendRawAction(mc, hudBall.getId(), Soccer.ACTION_GK_DIVE, resolveDiveSideHint(mc), 0.0F);
            }
            return true;
        }
        SoccerBallEntity ball = kickTarget(mc);
        if (ball != null) {
            if (!canKick(mc, ball)) return true;
            if (!chargingPass) {
                chargingPass = true;
                chargingShoot = false;
                chargingLob = false;
                chargeTicks = 0;
                targetBallId = ball.getId();
            }
            return true;
        }
        // Context-sensitive bare-handed RMB away from ball ONLY during an actively playing 3v3/5v5 match.
        if (hudBall != null && shouldInterceptContextCall(hudBall.matchModeId(), hudBall.matchHudMeta(), false)) {
            sendContextCall(mc, hudBall.getId());
            return true;
        }
        return false;
    }

    private static void tick(MinecraftClient mc) {
        if (rosterActive && (mc == null || mc.world == null || mc.player == null
                || mc.world.getTime() > rosterExpireTick)) clearRoster();
        if (togglePresetCooldown > 0) {
            togglePresetCooldown--;
        }
        if (tackleCooldown > 0) {
            tackleCooldown--;
        }
        if (gkDiveCooldown > 0) {
            gkDiveCooldown--;
        }
        if (mc == null || mc.player == null || mc.world == null || mc.currentScreen != null) {
            tickCharge(mc, true);
            cachedHudBall = null;
            cachedActive = false;
            prevYaw = Float.NaN;
            SoccerCloseupCamera.reset();
            SoccerIntroCamera.tick(mc);
            return;
        }
        SoccerCloseupCamera.tick(mc);
        SoccerIntroCamera.tick(mc);

        SoccerBallEntity nearby = Soccer.findNearbyBall(mc.player, 76.0);
        cachedHudBall = nearby;
        if (nearby != null && nearby.packedMode() == 5 && nearby.carrierEntityId() >= 0) {
            int hid = nearby.carrierEntityId();
            if (syncedGkHolderId >= 0 && syncedGkHolderId != hid) {
                SoccerAnimationState.setGkHold(syncedGkHolderId, false, mc.world.getTime());
            }
            SoccerAnimationState.setGkHold(hid, true, mc.world.getTime());
            syncedGkHolderId = hid;
        } else if (syncedGkHolderId >= 0) {
            SoccerAnimationState.setGkHold(syncedGkHolderId, false, mc.world.getTime());
            syncedGkHolderId = -1;
        }
        if (nearby == null) {
            cachedActive = false;
        } else if (nearby.isFieldBound()) {
            cachedActive = nearby.fieldSpec().isInsidePitchOrGoals(
                    mc.player.getX(), mc.player.getY(), mc.player.getZ(), 2.0);
        } else {
            // Free ball off-field: protect ground blocks only when right beside the ball so mining stays natural.
            cachedActive = nearby.squaredDistanceTo(mc.player) <= 4.5 * 4.5;
        }

        // Track crosshair yaw swipe rate solely from mouse rotation (never from A/D strafe!).
        float curYaw = mc.player.getYaw();
        if (!Float.isNaN(prevYaw)) {
            float delta = MathHelper.wrapDegrees(curYaw - prevYaw);
            YAW_DELTAS[yawCursor] = delta;
            yawCursor = (yawCursor + 1) % YAW_DELTAS.length;
        }
        prevYaw = curYaw;

        boolean blocked = !acceptsInput(mc.player) || isPreMatchMovementLocked(mc);
        if (!blocked && isCharging()) {
            Entity target = mc.world.getEntityById(targetBallId);
            blocked = !(target instanceof SoccerBallEntity) || !canKick(mc, (SoccerBallEntity) target);
        }
        tickCharge(mc, blocked);
    }

    private static void tickCharge(MinecraftClient mc, boolean blocked) {
        if (blocked) {
            if (remoteChargeSent && mc != null && mc.player != null) {
                SoccerAnimationState.setCharge(mc.player.getId(), false, 0.0F, true,
                        mc.world != null ? mc.world.getTime() : 0L);
                sendRawAction(mc, -1, Soccer.ACTION_CHARGE_SYNC, -1.0F, 0.0F);
            }
            remoteChargeSent = false;
            chargingShoot = false;
            chargingLob = false;
            chargingPass = false;
            chargeTicks = 0;
            targetBallId = -1;
            return;
        }
        if (!isCharging() && !remoteChargeSent) {
            return;
        }
        long nowTick = mc.world.getTime();
        if (chargingShoot || chargingLob) {
            int cap = chargingLob ? LOB_MAX_CHARGE_TICKS : SHOOT_MAX_CHARGE_TICKS;
            if (mc.options.attackKey.isPressed()) {
                chargeTicks = Math.min(cap, chargeTicks + 1);
                float ratio = chargeRatio();
                SoccerAnimationState.setCharge(mc.player.getId(), true, ratio, true, nowTick);
                if (!remoteChargeSent || (chargeTicks % 4 == 0)) {
                    sendRawAction(mc, -1, Soccer.ACTION_CHARGE_SYNC, ratio, 0.0F);
                    remoteChargeSent = true;
                }
            } else {
                SoccerPossessionState.KickAction kick = chargingLob
                        ? SoccerPossessionState.KickAction.LOB
                        : SoccerPossessionState.KickAction.SHOOT;
                float ratio = chargeRatio();
                SoccerAnimationState.setCharge(mc.player.getId(), false, 0.0F, true, nowTick);
                SoccerAnimationState.trigger(mc.player.getId(),
                        chargingLob ? SoccerAnimationState.Action.KICK_LOB : SoccerAnimationState.Action.KICK_SHOOT,
                        0.48F + 0.52F * ratio, 1, nowTick);
                sendKick(mc, kick, ratio);
                chargingShoot = false;
                chargingLob = false;
                chargeTicks = 0;
                targetBallId = -1;
                remoteChargeSent = false;
            }
        } else if (chargingPass) {
            if (mc.options.useKey.isPressed()) {
                chargeTicks = Math.min(PASS_MAX_CHARGE_TICKS, chargeTicks + 1);
                float ratio = chargeRatio();
                SoccerAnimationState.setCharge(mc.player.getId(), true, ratio * 0.65F, true, nowTick);
                if (!remoteChargeSent || (chargeTicks % 4 == 0)) {
                    sendRawAction(mc, -1, Soccer.ACTION_CHARGE_SYNC, ratio * 0.65F, 0.0F);
                    remoteChargeSent = true;
                }
            } else {
                float ratio = chargeRatio();
                SoccerAnimationState.setCharge(mc.player.getId(), false, 0.0F, true, nowTick);
                SoccerAnimationState.trigger(mc.player.getId(), SoccerAnimationState.Action.KICK_PASS,
                        0.45F + 0.55F * ratio, 1, nowTick);
                sendKick(mc, SoccerPossessionState.KickAction.PASS, ratio);
                chargingPass = false;
                chargeTicks = 0;
                targetBallId = -1;
                remoteChargeSent = false;
            }
        } else if (remoteChargeSent) {
            SoccerAnimationState.setCharge(mc.player.getId(), false, 0.0F, true, nowTick);
            sendRawAction(mc, -1, Soccer.ACTION_CHARGE_SYNC, -1.0F, 0.0F);
            remoteChargeSent = false;
        }
    }

    private static float smoothedYawSwipe() {
        float sum = 0.0F;
        for (float d : YAW_DELTAS) {
            sum += d;
        }
        return sum / YAW_DELTAS.length;
    }

    private static void sendRawAction(MinecraftClient mc, int ballId, byte actionId, float charge, float swipe) {
        final float pitch = mc.player.getPitch();
        final float yaw = mc.player.getYaw();
        BallSportsServices.PLATFORM.sendToServer(Soccer.ACTION_CHANNEL, buf -> {
            buf.writeVarInt(ballId);
            buf.writeByte(actionId);
            buf.writeFloat(charge);
            buf.writeFloat(swipe);
            buf.writeFloat(pitch);
            buf.writeFloat(yaw);
        });
    }

    private static void sendKick(MinecraftClient mc, SoccerPossessionState.KickAction action, float charge) {
        int id = targetBallId;
        if (id < 0) {
            SoccerBallEntity near = kickTarget(mc);
            if (near == null) return;
            id = near.getId();
        }
        final float safeCharge = Math.max(0.0F, Math.min(1.0F, charge));
        sendRawAction(mc, id, (byte) action.id, safeCharge, smoothedYawSwipe());
    }

    private static void sendContextCall(MinecraftClient mc, int ballId) {
        sendRawAction(mc, ballId, Soccer.ACTION_CONTEXT_CALL, 0.0F, 0.0F);
    }
}
