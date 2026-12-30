package io.github.hiroaaaa.ballsports.sport.hockey;

import io.github.hiroaaaa.ballsports.BallSportsMod;
import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;
import io.github.hiroaaaa.ballsports.core.registry.Registrar;
import io.github.hiroaaaa.ballsports.sport.hockey.block.HockeyBoardBlock;
import io.github.hiroaaaa.ballsports.sport.hockey.block.HockeyGoalBlock;
import io.github.hiroaaaa.ballsports.sport.hockey.block.HockeyGoalBlockEntity;
import io.github.hiroaaaa.ballsports.sport.hockey.block.HockeyGoalPartBlock;
import io.github.hiroaaaa.ballsports.sport.hockey.block.HockeyIceBlock;
import io.github.hiroaaaa.ballsports.sport.hockey.core.HockeyRinkSpec;
import io.github.hiroaaaa.ballsports.sport.hockey.core.HockeySpeedPolicy;
import io.github.hiroaaaa.ballsports.sport.hockey.entity.HockeyPuckEntity;
import io.github.hiroaaaa.ballsports.sport.hockey.item.HockeyPuckItem;
import io.github.hiroaaaa.ballsports.sport.hockey.item.HockeyRinkBuilderItem;
import io.github.hiroaaaa.ballsports.sport.hockey.item.HockeyStickItem;
import net.minecraft.block.AbstractBlock;
import net.minecraft.block.Block;
import net.minecraft.block.entity.BlockEntityType;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.SpawnGroup;
import net.minecraft.entity.attribute.EntityAttributeInstance;
import net.minecraft.entity.attribute.EntityAttributeModifier;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.BlockItem;
import net.minecraft.item.Item;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

import java.util.Collections;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Self-contained bootstrap for the standalone Ice Hockey MVP prototype.
 * Zero new core -> sport dependencies; zero coupling to ScoreboardBlockEntity, Soccer, or Touhou Little Maid.
 */
public final class Hockey {
    public static final Identifier ACTION_CHANNEL = BallSportsMod.id("hockey_action");
    public static final Identifier MOTION_CHANNEL = BallSportsMod.id("hockey_motion");
    public static final Identifier ANIM_CHANNEL = BallSportsMod.id("hockey_anim");
    public static final Identifier STOP_FX_CHANNEL = BallSportsMod.id("hockey_stop_fx");
    public static final Identifier SKATE_STATE_CHANNEL = BallSportsMod.id("hockey_skate_state");
    public static final Identifier STAMINA_CONFIG_CHANNEL = BallSportsMod.id("hockey_stamina_cfg");
    public static final Identifier ANIM_STATE_CHANNEL = BallSportsMod.id("hockey_anim_state");
    public static final Identifier MATCH_HUD_CHANNEL = BallSportsMod.id("hockey_match_hud");
    private static final Identifier SKATE_SPEED_MOD_ID = BallSportsMod.id("hockey_skate_speed");

    public static final byte HUD_PKT_SCORE = 1;
    public static final byte HUD_PKT_FACEOFF_CUE = 2;
    public static final byte HUD_PKT_GOAL_CLOSEUP = 3;

    public static final byte ACTION_WRIST_SHOT = 1;
    public static final byte ACTION_SLAPSHOT = 2;
    public static final byte ACTION_FLAT_PASS = 3;
    public static final byte ACTION_SAUCER_PASS = 4;
    public static final byte ACTION_DEKE = 5;
    public static final byte ACTION_POKE_CHECK = 6;

    // Wire IDs aligned with HockeyAnimationState.Action (plus ANIM_SLAP_DEMO chained preview).
    public static final byte ANIM_NONE = 0;
    public static final byte ANIM_WRIST_SHOT = 1;
    public static final byte ANIM_SLAP_WINDUP = 2;
    public static final byte ANIM_SLAP_STRIKE = 3;
    public static final byte ANIM_PASS = 4;
    public static final byte ANIM_SAUCER_PASS = 5;
    public static final byte ANIM_DEKE_LEFT = 6;
    public static final byte ANIM_DEKE_RIGHT = 7;
    public static final byte ANIM_POKE_CHECK = 8;
    public static final byte ANIM_HOCKEY_STOP = 9;
    public static final byte ANIM_SLAP_DEMO = 10;
    public static final byte ANIM_CELEB_HOT_STICK = 13;
    public static final byte ANIM_CELEB_KNEE_SLIDE = 14;
    public static final byte ANIM_CELEB_SALUTE = 15;
    public static final byte ANIM_CELEB_WINDMILL_PUMP = 16;

    public static final byte[] CELEBRATION_ANIMS = new byte[]{
            ANIM_CELEB_HOT_STICK,
            ANIM_CELEB_KNEE_SLIDE,
            ANIM_CELEB_SALUTE,
            ANIM_CELEB_WINDMILL_PUMP
    };

    public static byte celebrationAnimAt(int index) {
        return CELEBRATION_ANIMS[Math.floorMod(index, CELEBRATION_ANIMS.length)];
    }

    public static Block ICE_BLOCK;
    public static Block BOARD_BLOCK;
    public static Block GOAL_BLOCK;
    public static Block GOAL_PART;
    public static BlockEntityType<HockeyGoalBlockEntity> GOAL_BE_TYPE;

    public static Item ICE_ITEM;
    public static Item BOARD_ITEM;
    public static Item STICK_ITEM;
    public static Item PUCK_ITEM;
    public static Item RINK_BUILDER_ITEM;
    public static EntityType<HockeyPuckEntity> PUCK_ENTITY;

    public static SoundEvent SOUND_STICK_WRIST;
    public static SoundEvent SOUND_STICK_SLAP;
    public static SoundEvent SOUND_BOARD_HIT;
    public static SoundEvent SOUND_POST_CLANG;
    public static SoundEvent SOUND_ICE_SCRAPE;
    public static SoundEvent SOUND_GOAL_HORN;

    private static final Set<HockeyGoalBlockEntity> SERVER_GOALS = ConcurrentHashMap.newKeySet();
    private static final Set<HockeyGoalBlockEntity> CLIENT_GOALS = ConcurrentHashMap.newKeySet();
    private static final Set<UUID> MANAGED_SPEED_PLAYERS = ConcurrentHashMap.newKeySet();
    private static final Map<UUID, Byte> PLAYER_SKATE_MODES = new ConcurrentHashMap<UUID, Byte>();
    private static volatile boolean staminaLimited = true;
    private static boolean registered;

    public static boolean isStaminaLimited() {
        return staminaLimited;
    }

    public static void setStaminaLimited(MinecraftServer server, boolean limited) {
        staminaLimited = limited;
        if (server != null) {
            for (ServerPlayerEntity p : server.getPlayerManager().getPlayerList()) {
                sendStaminaConfig(p);
            }
        }
    }

    public static void sendStaminaConfig(ServerPlayerEntity player) {
        if (player == null || !BallSportsServices.PLATFORM.canSendToPlayer(player, STAMINA_CONFIG_CHANNEL)) {
            return;
        }
        HockeyMatchController.Session game = HockeyMatchController.INSTANCE.session(player.getUuid());
        boolean locked = game != null && game.state.phase == io.github.hiroaaaa.ballsports.sport.hockey.core.HockeyMatchState.Phase.FACEOFF;
        BallSportsServices.PLATFORM.sendToPlayer(player, STAMINA_CONFIG_CHANNEL, buf -> {
            buf.writeBoolean(staminaLimited || game != null);
            buf.writeBoolean(locked);
            if (game != null) {
                int side = game.state.find(player.getUuid()).side;
                for (io.github.hiroaaaa.ballsports.sport.hockey.core.HockeyMatchState.Skater mate : game.state.players) {
                    if (!mate.human && mate.side == side) buf.writeUuid(mate.id);
                }
            }
        });
    }

    public static void sendFaceoffCue(ServerPlayerEntity player, int seconds) {
        if (player == null || !BallSportsServices.PLATFORM.canSendToPlayer(player, MATCH_HUD_CHANNEL)) {
            return;
        }
        BallSportsServices.PLATFORM.sendToPlayer(player, MATCH_HUD_CHANNEL, buf -> {
            buf.writeByte(HUD_PKT_FACEOFF_CUE);
            buf.writeVarInt(seconds);
        });
    }

    public static void sendMatchHud(ServerPlayerEntity player, boolean active, int red, int blue, int target, byte phaseOrd) {
        if (player == null || !BallSportsServices.PLATFORM.canSendToPlayer(player, MATCH_HUD_CHANNEL)) {
            return;
        }
        BallSportsServices.PLATFORM.sendToPlayer(player, MATCH_HUD_CHANNEL, buf -> {
            buf.writeByte(HUD_PKT_SCORE);
            buf.writeBoolean(active);
            buf.writeVarInt(red);
            buf.writeVarInt(blue);
            buf.writeVarInt(target);
            buf.writeByte(phaseOrd);
        });
    }

    public static void sendGoalCloseup(ServerPlayerEntity player, int scorerId, int puckId, HockeyRinkSpec rink,
                                       int goalSide, double goalX, double goalY, double goalZ,
                                       double scorerX, double scorerY, double scorerZ, byte celebAnimId) {
        if (player == null || rink == null || !BallSportsServices.PLATFORM.canSendToPlayer(player, MATCH_HUD_CHANNEL)) {
            return;
        }
        BallSportsServices.PLATFORM.sendToPlayer(player, MATCH_HUD_CHANNEL, buf -> {
            buf.writeByte(HUD_PKT_GOAL_CLOSEUP);
            buf.writeVarInt(scorerId);
            buf.writeVarInt(puckId);
            buf.writeDouble(rink.originX);
            buf.writeDouble(rink.originY);
            buf.writeDouble(rink.originZ);
            buf.writeBoolean(rink.alongX);
            buf.writeByte((byte) goalSide);
            buf.writeDouble(goalX);
            buf.writeDouble(goalY);
            buf.writeDouble(goalZ);
            buf.writeDouble(scorerX);
            buf.writeDouble(scorerY);
            buf.writeDouble(scorerZ);
            buf.writeByte(celebAnimId);
        });
    }

    public static boolean isPlayerInRink(PlayerEntity player) {
        if (player == null || player.getWorld() == null) {
            return false;
        }
        World w = player.getWorld();
        BlockPos under = BlockPos.ofFloored(player.getX(), player.getY() - 0.15, player.getZ());
        if (w.isChunkLoaded(under) && w.getBlockState(under).isOf(ICE_BLOCK)) {
            return true;
        }
        for (HockeyGoalBlockEntity g : trackedGoals(w)) {
            if (g == null || g.isRemoved() || g.getWorld() != w) {
                continue;
            }
            if (g.rinkSpec().isInsideRinkOrGoals(player.getX(), player.getY(), player.getZ(), 1.5)) {
                return true;
            }
        }
        return false;
    }

    private Hockey() {
    }

    public static void trackGoal(HockeyGoalBlockEntity goal) {
        if (goal == null || goal.getWorld() == null) {
            return;
        }
        (goal.getWorld().isClient ? CLIENT_GOALS : SERVER_GOALS).add(goal);
    }

    public static void untrackGoal(HockeyGoalBlockEntity goal) {
        if (goal == null) {
            return;
        }
        SERVER_GOALS.remove(goal);
        CLIENT_GOALS.remove(goal);
    }

    public static void clearClientGoals() {
        CLIENT_GOALS.clear();
    }

    public static Set<HockeyGoalBlockEntity> trackedGoals(World world) {
        if (world == null) {
            return Collections.emptySet();
        }
        return world.isClient ? CLIENT_GOALS : SERVER_GOALS;
    }

    public static HockeyRinkSpec findNearestRink(World world, Vec3d pos) {
        if (world == null || pos == null) {
            return null;
        }
        HockeyRinkSpec best = null;
        double bestDistSq = 64.0 * 64.0;
        for (HockeyGoalBlockEntity g : trackedGoals(world)) {
            if (g == null || g.isRemoved() || g.getWorld() != world) {
                continue;
            }
            HockeyRinkSpec spec = g.rinkSpec();
            double dx = spec.originX - pos.x;
            double dz = spec.originZ - pos.z;
            double dSq = dx * dx + dz * dz;
            if (dSq < bestDistSq) {
                bestDistSq = dSq;
                best = spec;
            }
        }
        return best;
    }

    public static void broadcastAnim(Entity actor, byte animId, float intensity,
                                     boolean continuous, boolean excludeSelfIfPlayer) {
        broadcastAnim(actor, animId, intensity, continuous, excludeSelfIfPlayer, 0);
    }

    public static void broadcastAnim(Entity actor, byte animId, float intensity,
                                     boolean continuous, boolean excludeSelfIfPlayer, int sweep) {
        if (actor == null || actor.getWorld().getPlayers().isEmpty()) return;
        final int entityId = actor.getId();
        final float safeIntensity = Float.isFinite(intensity) ? Math.max(0.0F, Math.min(1.0F, intensity)) : 0.0F;
        // Tracking already excludes the actor. Include only unpredicted actions on the owner's client.
        final UUID include = !excludeSelfIfPlayer && actor instanceof ServerPlayerEntity ? actor.getUuid() : null;
        BallSportsServices.PLATFORM.sendToTracking(actor, include, ANIM_CHANNEL, buf -> {
            buf.writeVarInt(entityId);
            buf.writeByte(animId);
            buf.writeFloat(safeIntensity);
            buf.writeBoolean(continuous);
            buf.writeByte(sweep);
        });
    }

    public static void broadcastAnim(Entity actor, byte animId, float intensity, boolean continuous) {
        broadcastAnim(actor, animId, intensity, continuous, false);
    }

    public static void broadcastAnim(ServerPlayerEntity actor, byte animId, float intensity) {
        broadcastAnim((Entity) actor, animId, intensity, false, true);
    }

    public static void register() {
        if (registered) {
            return;
        }
        registered = true;

        Registrar.block("hockey_ice", () -> new HockeyIceBlock(HockeyIceBlock.defaultSettings()), v -> ICE_BLOCK = v);
        Registrar.item("hockey_ice", () -> new BlockItem(ICE_BLOCK, new Item.Settings()), v -> ICE_ITEM = v);

        Registrar.block("hockey_board", () -> new HockeyBoardBlock(HockeyBoardBlock.defaultSettings()), v -> BOARD_BLOCK = v);
        Registrar.item("hockey_board", () -> new BlockItem(BOARD_BLOCK, new Item.Settings()), v -> BOARD_ITEM = v);

        Registrar.block("hockey_goal",
                () -> new HockeyGoalBlock(AbstractBlock.Settings.create().strength(1.5F, 6.0F).nonOpaque()),
                v -> GOAL_BLOCK = v);
        Registrar.block("hockey_goal_part",
                () -> new HockeyGoalPartBlock(AbstractBlock.Settings.create().strength(1.5F, 6.0F).nonOpaque()),
                v -> GOAL_PART = v);
        Registrar.blockEntityType("hockey_goal",
                () -> BallSportsServices.PLATFORM.createBlockEntityType(HockeyGoalBlockEntity::new, GOAL_BLOCK),
                v -> GOAL_BE_TYPE = v);

        Registrar.item("hockey_stick", () -> new HockeyStickItem(new Item.Settings().maxCount(1)), v -> STICK_ITEM = v);
        Registrar.item("hockey_puck", () -> new HockeyPuckItem(new Item.Settings().maxCount(16)), v -> PUCK_ITEM = v);
        Registrar.item("hockey_rink_builder", () -> new HockeyRinkBuilderItem(new Item.Settings().maxCount(1)), v -> RINK_BUILDER_ITEM = v);

        Registrar.entityType("hockey_puck",
                () -> BallSportsServices.PLATFORM.createEntityType(
                        HockeyPuckEntity::new, SpawnGroup.MISC, 0.34F, 0.14F, 128, 1),
                v -> PUCK_ENTITY = v);

        Registrar.soundEvent("hockey.stick_wrist", () -> SoundEvent.of(Registrar.id("hockey.stick_wrist")), v -> SOUND_STICK_WRIST = v);
        Registrar.soundEvent("hockey.stick_slap", () -> SoundEvent.of(Registrar.id("hockey.stick_slap")), v -> SOUND_STICK_SLAP = v);
        Registrar.soundEvent("hockey.board_hit", () -> SoundEvent.of(Registrar.id("hockey.board_hit")), v -> SOUND_BOARD_HIT = v);
        Registrar.soundEvent("hockey.post_clang", () -> SoundEvent.of(Registrar.id("hockey.post_clang")), v -> SOUND_POST_CLANG = v);
        Registrar.soundEvent("hockey.ice_scrape", () -> SoundEvent.of(Registrar.id("hockey.ice_scrape")), v -> SOUND_ICE_SCRAPE = v);
        Registrar.soundEvent("hockey.goal_horn", () -> SoundEvent.of(Registrar.id("hockey.goal_horn")), v -> SOUND_GOAL_HORN = v);

        registerNetworkingAndEvents();
        io.github.hiroaaaa.ballsports.core.match.ScoreboardBlockEntity.setHockeyBridge(HockeyMatchController.INSTANCE);
        HockeyCommands.register();
    }

    private static void registerNetworkingAndEvents() {
        BallSportsServices.PLATFORM.registerC2S(ACTION_CHANNEL, (server, player, buf) -> {
            final int puckId = buf.readVarInt();
            final byte actionId = buf.readByte();
            final float charge01 = buf.readFloat();
            final float yawDeg = buf.readFloat();
            final float pitchDeg = buf.readFloat();
            final int strafeSign = buf.readByte();
            server.execute(() -> {
                if (player == null || !player.isAlive() || player.isSpectator()) {
                    return;
                }
                if (!(player.getMainHandStack().getItem() instanceof HockeyStickItem)) {
                    return;
                }
                if (!Float.isFinite(charge01) || !Float.isFinite(yawDeg) || !Float.isFinite(pitchDeg)) {
                    return;
                }
                Entity e = puckId >= 0 ? player.getWorld().getEntityById(puckId) : null;
                if (e instanceof HockeyPuckEntity) {
                    ((HockeyPuckEntity) e).handleStickAction(player, actionId, charge01, yawDeg, pitchDeg, strafeSign);
                } else if (actionId == Hockey.ACTION_POKE_CHECK) {
                    broadcastAnim(player, ANIM_POKE_CHECK, 1.0F);
                    player.getWorld().playSound(null, player.getX(), player.getY() + 0.6, player.getZ(),
                            net.minecraft.sound.SoundEvents.ENTITY_PLAYER_ATTACK_SWEEP,
                            SoundCategory.PLAYERS, 0.35F, 1.15F);
                }
            });
        });

        BallSportsServices.PLATFORM.registerC2S(ANIM_STATE_CHANNEL, (server, player, buf) -> {
            final byte animId = buf.readByte();
            final float rawIntensity = buf.readFloat();
            if (buf.isReadable()) buf.readByte();
            server.execute(() -> {
                if (player == null || !player.isAlive() || player.isSpectator()) {
                    return;
                }
                if (!Float.isFinite(rawIntensity)) {
                    return;
                }
                if (animId != ANIM_NONE && animId != ANIM_SLAP_WINDUP && animId != ANIM_HOCKEY_STOP) {
                    return;
                }
                float clamped = Math.max(0.0F, Math.min(1.0F, rawIntensity));
                broadcastAnim(player, animId, clamped, true, true, 0);
            });
        });

        BallSportsServices.PLATFORM.registerC2S(STOP_FX_CHANNEL, (server, player, buf) -> {
            server.execute(() -> {
                if (player == null || !player.isAlive()) {
                    return;
                }
                player.getWorld().playSound(null, player.getX(), player.getY(), player.getZ(),
                        SOUND_ICE_SCRAPE, SoundCategory.PLAYERS, 0.28F, 1.0F);
            });
        });

        BallSportsServices.PLATFORM.registerC2S(SKATE_STATE_CHANNEL, (server, player, buf) -> {
            final byte rawMode = buf.readByte();
            final byte safeMode = (rawMode == HockeySpeedPolicy.SKATE_MODE_BURST
                    || rawMode == HockeySpeedPolicy.SKATE_MODE_FWD)
                    ? rawMode : HockeySpeedPolicy.SKATE_MODE_OFF;
            server.execute(() -> {
                if (player == null || !player.isAlive() || player.isSpectator()) {
                    return;
                }
                PLAYER_SKATE_MODES.put(player.getUuid(), Byte.valueOf(safeMode));
                if (HockeyMatchController.INSTANCE.session(player.getUuid()) == null)
                    applySkateAttribute(player, isPlayerInRink(player) ? safeMode : HockeySpeedPolicy.SKATE_MODE_OFF);
            });
        });

        BallSportsServices.PLATFORM.registerServerPlayerJoin(Hockey::sendStaminaConfig);

        BallSportsServices.PLATFORM.registerServerPlayerDisconnect((server, player) -> {
            if (player == null) {
                return;
            }
            UUID id = player.getUuid();
            PLAYER_SKATE_MODES.remove(id);
            HockeyMatchController.Session session = HockeyMatchController.INSTANCE.session(id);
            if (session != null) session.board.resetMatch();
            clearManagedSpeed(player);
            applySkateAttribute(player, HockeySpeedPolicy.SKATE_MODE_OFF);
        });

        BallSportsServices.PLATFORM.registerEndServerTick(server -> {
            for (ServerPlayerEntity p : server.getPlayerManager().getPlayerList()) {
                updatePlayerRinkEffects(p);
            }
        });

        BallSportsServices.PLATFORM.registerPlayerBlockBreakBefore((world, player, pos, state, blockEntity) ->
                player == null || !(player.getMainHandStack().getItem() instanceof HockeyStickItem));

        BallSportsServices.PLATFORM.registerServerWorldUnload(world ->
                SERVER_GOALS.removeIf(g -> g == null || g.isRemoved() || g.getWorld() == world));

        BallSportsServices.PLATFORM.registerServerStopping(server -> {
            HockeyMatchController.INSTANCE.clear();
            SERVER_GOALS.clear();
            MANAGED_SPEED_PLAYERS.clear();
            PLAYER_SKATE_MODES.clear();
        });
    }

    private static void updatePlayerRinkEffects(ServerPlayerEntity player) {
        if (player == null || !player.isAlive() || player.isSpectator()) {
            return;
        }
        UUID id = player.getUuid();
        boolean inRink = isPlayerInRink(player);
        StatusEffectInstance existing = player.getStatusEffect(StatusEffects.SPEED);
        boolean has = existing != null;
        int amp = has ? existing.getAmplifier() : -1;
        int dur = has ? existing.getDuration() : 0;
        boolean showPart = has && existing.shouldShowParticles();
        if (inRink) {
            if (HockeySpeedPolicy.shouldApplySpeed(true, has, amp, dur, showPart)) {
                player.addStatusEffect(new StatusEffectInstance(
                        StatusEffects.SPEED,
                        HockeySpeedPolicy.SPEED_DURATION_TICKS,
                        HockeySpeedPolicy.SPEED_AMPLIFIER,
                        false,
                        false,
                        true));
                MANAGED_SPEED_PLAYERS.add(id);
            }
            Byte mode = PLAYER_SKATE_MODES.get(id);
            byte desired = mode != null ? mode.byteValue() : HockeySpeedPolicy.SKATE_MODE_OFF;
            HockeyMatchController.Session session = HockeyMatchController.INSTANCE.session(id);
            if (session != null && !session.state.burst(id, desired == HockeySpeedPolicy.SKATE_MODE_BURST)
                    && desired == HockeySpeedPolicy.SKATE_MODE_BURST) desired = HockeySpeedPolicy.SKATE_MODE_FWD;
            applySkateAttribute(player, desired);
        } else {
            if (MANAGED_SPEED_PLAYERS.contains(id)) {
                clearManagedSpeed(player);
            }
            PLAYER_SKATE_MODES.remove(id);
            applySkateAttribute(player, HockeySpeedPolicy.SKATE_MODE_OFF);
        }
    }

    private static void clearManagedSpeed(ServerPlayerEntity player) {
        UUID id = player.getUuid();
        StatusEffectInstance existing = player.getStatusEffect(StatusEffects.SPEED);
        boolean has = existing != null;
        int amp = has ? existing.getAmplifier() : -1;
        int dur = has ? existing.getDuration() : 0;
        boolean showPart = has && existing.shouldShowParticles();
        if (HockeySpeedPolicy.shouldClearManagedSpeed(false, MANAGED_SPEED_PLAYERS.contains(id), has, amp, dur, showPart)) {
            player.removeStatusEffect(StatusEffects.SPEED);
        }
        MANAGED_SPEED_PLAYERS.remove(id);
    }

    private static void applySkateAttribute(ServerPlayerEntity player, byte mode) {
        EntityAttributeInstance attr = player.getAttributeInstance(EntityAttributes.GENERIC_MOVEMENT_SPEED);
        if (attr == null) {
            return;
        }
        double target = HockeySpeedPolicy.attributeBonusForMode(mode);
        EntityAttributeModifier existing = attr.getModifier(SKATE_SPEED_MOD_ID);
        if (target <= 0.0) {
            if (existing != null) {
                attr.removeModifier(SKATE_SPEED_MOD_ID);
            }
            return;
        }
        if (existing != null && Math.abs(existing.value() - target) < 1.0e-6) {
            return;
        }
        if (existing != null) {
            attr.removeModifier(SKATE_SPEED_MOD_ID);
        }
        attr.addTemporaryModifier(new EntityAttributeModifier(
                SKATE_SPEED_MOD_ID,
                target,
                EntityAttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
    }
}
