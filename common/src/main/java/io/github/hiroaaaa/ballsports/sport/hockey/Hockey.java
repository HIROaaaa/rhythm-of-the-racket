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
import net.minecraft.item.BlockItem;
import net.minecraft.item.Item;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

import java.util.Collections;
import java.util.Set;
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

    public static final byte ACTION_WRIST_SHOT = 1;
    public static final byte ACTION_SLAPSHOT = 2;
    public static final byte ACTION_FLAT_PASS = 3;
    public static final byte ACTION_SAUCER_PASS = 4;
    public static final byte ACTION_DEKE = 5;
    public static final byte ACTION_POKE_CHECK = 6;

    public static final byte ANIM_NONE = 0;
    public static final byte ANIM_WRIST_FOLLOW = 1;
    public static final byte ANIM_SLAP_FOLLOW = 2;
    public static final byte ANIM_DEKE_LEFT = 3;
    public static final byte ANIM_DEKE_RIGHT = 4;
    public static final byte ANIM_POKE_LUNGE = 5;
    public static final byte ANIM_SLAP_WINDUP = 6;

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
    private static boolean registered;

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

    public static void broadcastAnim(ServerPlayerEntity actor, byte animId, float intensity) {
        if (actor == null) {
            return;
        }
        final int entityId = actor.getId();
        BallSportsServices.PLATFORM.sendToTracking(actor, actor.getUuid(), ANIM_CHANNEL, buf -> {
            buf.writeVarInt(entityId);
            buf.writeByte(animId);
            buf.writeFloat(intensity);
        });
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
                    broadcastAnim(player, ANIM_POKE_LUNGE, 1.0F);
                    player.getWorld().playSound(null, player.getX(), player.getY() + 0.6, player.getZ(),
                            net.minecraft.sound.SoundEvents.ENTITY_PLAYER_ATTACK_SWEEP,
                            SoundCategory.PLAYERS, 0.35F, 1.15F);
                }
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

        BallSportsServices.PLATFORM.registerPlayerBlockBreakBefore((world, player, pos, state, blockEntity) ->
                player == null || !(player.getMainHandStack().getItem() instanceof HockeyStickItem));

        BallSportsServices.PLATFORM.registerServerWorldUnload(world ->
                SERVER_GOALS.removeIf(g -> g == null || g.isRemoved() || g.getWorld() == world));

        BallSportsServices.PLATFORM.registerServerStopping(server -> SERVER_GOALS.clear());
    }
}
