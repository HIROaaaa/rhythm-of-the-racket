package io.github.hiroaaaa.ballsports.core.util;

import io.github.hiroaaaa.ballsports.card.CardLayout;
import io.github.hiroaaaa.ballsports.card.CardSeatEntity;
import io.github.hiroaaaa.ballsports.mahjong.world.MahjongSeatEntity;
import io.github.hiroaaaa.ballsports.xiangqi.world.XiangqiSeatEntity;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityPose;
import net.minecraft.entity.LivingEntity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtDouble;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

import java.util.List;

/**
 * Ensures tabletop/mahjong/xiangqi seat entities never persist players in a riding state across
 * pause saves, autosaves, logout, world unload, or server stop, preventing spawn/chunk-load stalls
 * and extra teleports on rejoin while leaving match/table state intact so players can sit back down.
 */
public final class SeatSafetyHelper {
    public static final double FALLBACK_EXIT_RADIUS = 1.8D;
    public static final String CARD_SEAT_ID = "ballsports:card_seat";
    public static final String MAHJONG_SEAT_ID = "ballsports:mahjong_seat";
    public static final String XIANGQI_SEAT_ID = "ballsports:xiangqi_seat";

    private SeatSafetyHelper() {
    }

    public static boolean isModSeatEntity(Entity entity) {
        return entity instanceof CardSeatEntity
                || entity instanceof MahjongSeatEntity
                || entity instanceof XiangqiSeatEntity;
    }

    /** Bypass game callbacks when removing an orphan. Its slot may already have a new owner. */
    public static void ejectSeat(Entity seat) {
        suppressDismountCallback(seat);
        seat.removeAllPassengers();
        if (!seat.isRemoved()) seat.discard();
    }

    public static void removeTableSeats(World world, BlockPos pos) {
        // Include unregistered anchors across chunk boundaries without loading adjacent chunks.
        for (Entity seat : LoadedArea.entities(world, Entity.class, new net.minecraft.util.math.Box(pos).expand(8),
                e -> pos.equals(seatTablePos(e)))) {
            ejectSeat(seat);
        }
    }

    public static boolean registeredSeat(int index, int registeredIndex, boolean liveRider, boolean liveTable) {
        return liveRider && liveTable && index >= 0 && index == registeredIndex;
    }

    public static boolean isModSeatEntityId(String entityId) {
        return CARD_SEAT_ID.equals(entityId)
                || MAHJONG_SEAT_ID.equals(entityId)
                || XIANGQI_SEAT_ID.equals(entityId);
    }

    public static boolean shouldStripRootVehicleNbt(boolean emptyEntityTag, String entityId) {
        return emptyEntityTag || isModSeatEntityId(entityId);
    }

    public static boolean shouldSendDismountTeleport(boolean playerDisconnected, boolean disconnectingOrStopping) {
        return !playerDisconnected && !disconnectingOrStopping;
    }

    public static boolean shouldRunLoginSafetyDismount(boolean ridingModSeat) {
        return ridingModSeat;
    }

    public static NbtList toNbtDoubleList(double x, double y, double z) {
        NbtList list = new NbtList();
        list.add(NbtDouble.of(x));
        list.add(NbtDouble.of(y));
        list.add(NbtDouble.of(z));
        return list;
    }

    /**
     * Rewrites serialized player NBT so a player saved while seated on a mod chair persists as
     * unmounted with zero RootVehicle, standing beside the table with zero motion/fall distance.
     */
    public static boolean applySavedStandState(NbtCompound playerTag, double x, double y, double z) {
        if (playerTag == null) {
            return false;
        }
        playerTag.remove("RootVehicle");
        playerTag.put("Pos", toNbtDoubleList(x, y, z));
        playerTag.put("Motion", toNbtDoubleList(0.0D, 0.0D, 0.0D));
        playerTag.putFloat("FallDistance", 0.0F);
        return true;
    }

    /**
     * Strips empty or mod-seat RootVehicle tags from legacy player saves before login reattachment,
     * preventing EntityType load errors and unnecessary login-time dismount teleports.
     */
    public static boolean stripLegacySeatRootVehicle(NbtCompound playerTag) {
        if (playerTag == null || !playerTag.contains("RootVehicle", NbtElement.COMPOUND_TYPE)) {
            return false;
        }
        NbtCompound rootVehicle = playerTag.getCompound("RootVehicle");
        NbtCompound entityTag = rootVehicle.contains("Entity", NbtElement.COMPOUND_TYPE)
                ? rootVehicle.getCompound("Entity")
                : null;
        boolean emptyEntity = entityTag == null || entityTag.isEmpty();
        String id = entityTag != null && entityTag.contains("id", NbtElement.STRING_TYPE)
                ? entityTag.getString("id")
                : "";
        if (!shouldStripRootVehicleNbt(emptyEntity, id)) {
            return false;
        }
        playerTag.remove("RootVehicle");
        return true;
    }

    /**
     * Computes a safe standing position for player NBT serialization without mutating the live
     * riding state, or returns null when the player is not seated on a mod seat entity.
     */
    public static Vec3d resolveSafePosForSerializedSeatedPlayer(Entity rider) {
        if (rider == null) {
            return null;
        }
        Entity vehicle = rider.getVehicle();
        if (!isModSeatEntity(vehicle)) {
            return null;
        }
        return findSafeStandPos(rider.getWorld(), seatTablePos(vehicle), vehicle.getPos(), rider);
    }

    public static BlockPos seatTablePos(Entity seat) {
        if (seat instanceof CardSeatEntity) {
            return ((CardSeatEntity) seat).center();
        }
        if (seat instanceof MahjongSeatEntity) {
            return ((MahjongSeatEntity) seat).getTablePos();
        }
        if (seat instanceof XiangqiSeatEntity) {
            return ((XiangqiSeatEntity) seat).getTablePos();
        }
        return null;
    }

    public static void suppressDismountCallback(Entity seat) {
        if (seat instanceof CardSeatEntity) {
            ((CardSeatEntity) seat).suppressDismountCallback();
        } else if (seat instanceof MahjongSeatEntity) {
            ((MahjongSeatEntity) seat).suppressDismountCallback();
        } else if (seat instanceof XiangqiSeatEntity) {
            ((XiangqiSeatEntity) seat).suppressDismountCallback();
        }
    }

    /**
     * Pure helper for selecting the first safe stand-up candidate index.
     * Returns -1 when no candidate passes all safety predicates (caller uses fallback offset).
     */
    public static int selectSafeExitIndex(boolean[] loadedAndInBorder, boolean[] solidFloor,
                                          boolean[] emptyFluidsAndBody) {
        if (loadedAndInBorder == null || solidFloor == null || emptyFluidsAndBody == null) {
            return -1;
        }
        int len = Math.min(loadedAndInBorder.length, Math.min(solidFloor.length, emptyFluidsAndBody.length));
        for (int i = 0; i < len; i++) {
            if (loadedAndInBorder[i] && solidFloor[i] && emptyFluidsAndBody[i]) {
                return i;
            }
        }
        return -1;
    }

    public static double[] fallbackStandCoords(double tableCenterX, int tableY, double tableCenterZ,
                                               double seatX, double seatZ, double fallbackRadius) {
        double dx = seatX - tableCenterX;
        double dz = seatZ - tableCenterZ;
        double horiz = Math.hypot(dx, dz);
        double dirX;
        double dirZ;
        if (horiz > 1e-4) {
            dirX = dx / horiz;
            dirZ = dz / horiz;
        } else {
            dirX = 0.0D;
            dirZ = 1.0D;
        }
        double r = Math.max(fallbackRadius, horiz + 0.45D);
        return new double[]{tableCenterX + dirX * r, tableY + 0.05D, tableCenterZ + dirZ * r};
    }

    public static Vec3d findSafeStandPos(World world, BlockPos tablePos, Vec3d seatPos, Entity rider) {
        BlockPos originPos = tablePos != null ? tablePos : BlockPos.ofFloored(seatPos);
        Vec3d origin = Vec3d.ofBottomCenter(originPos);
        Vec3d dir = seatPos.subtract(origin);
        double angle = Math.atan2(dir.x, -dir.z);
        double baseHoriz = Math.max(1.0D, dir.horizontalLength());
        if (world != null && rider != null) {
            int[] layers = new int[]{0, 1, -1, 2};
            for (int li = 0; li < layers.length; li++) {
                int layer = layers[li];
                for (int n = 0; n < 96; n++) {
                    double a = CardLayout.exitAngle(angle, n);
                    double r = baseHoriz + 0.96D + (n / 32) * 0.8D;
                    Vec3d p = origin.add(Math.sin(a) * r, layer, -Math.cos(a) * r);
                    BlockPos floor = BlockPos.ofFloored(p).down();
                    if (world.isChunkLoaded(floor)
                            && world.getWorldBorder().contains(floor)
                            && world.getBlockState(floor).isSolidBlock(world, floor)
                            && world.getFluidState(floor.up()).isEmpty()
                            && world.getFluidState(floor.up(2)).isEmpty()
                            && LoadedArea.space(world, rider, rider.getDimensions(EntityPose.STANDING).getBoxAt(p))) {
                        return p;
                    }
                }
            }
        }
        double[] fb = fallbackStandCoords(origin.x, originPos.getY(), origin.z,
                seatPos.x, seatPos.z, FALLBACK_EXIT_RADIUS);
        Vec3d fallback = new Vec3d(fb[0], fb[1], fb[2]);
        return LoadedArea.seat(world, rider, fallback) ? fallback : rider.getPos();
    }

    public static boolean dismountEntitySafely(Entity rider, boolean suppressCallback) {
        return dismountEntitySafely(rider, suppressCallback, true);
    }

    public static boolean dismountEntitySafely(Entity rider, boolean suppressCallback, boolean sendTeleport) {
        if (rider == null) {
            return false;
        }
        Entity vehicle = rider.getVehicle();
        if (!isModSeatEntity(vehicle)) {
            return false;
        }
        BlockPos tablePos = seatTablePos(vehicle);
        Vec3d seatPos = vehicle.getPos();
        Vec3d oldPos = rider.getPos();
        Vec3d safePos = findSafeStandPos(rider.getWorld(), tablePos, seatPos, rider);
        if (suppressCallback) {
            suppressDismountCallback(vehicle);
        }
        rider.stopRiding();
        vehicle.removeAllPassengers();
        if (!vehicle.isRemoved()) vehicle.discard();
        rider.setPosition(safePos.x, safePos.y, safePos.z);
        rider.prevX = safePos.x;
        rider.prevY = safePos.y;
        rider.prevZ = safePos.z;
        rider.lastRenderX = safePos.x;
        rider.lastRenderY = safePos.y;
        rider.lastRenderZ = safePos.z;
        rider.setVelocity(Vec3d.ZERO);
        rider.fallDistance = 0.0F;
        if (rider instanceof ServerPlayerEntity) {
            ServerPlayerEntity sp = (ServerPlayerEntity) rider;
            if (shouldSendDismountTeleport(sp.isDisconnected(), !sendTeleport) && sp.networkHandler != null) {
                ChunkPos oldChunk = new ChunkPos(BlockPos.ofFloored(oldPos));
                ChunkPos newChunk = new ChunkPos(BlockPos.ofFloored(safePos));
                if (!oldChunk.equals(newChunk) && sp.getWorld() instanceof ServerWorld) {
                    ((ServerWorld) sp.getWorld()).getChunkManager().threadedAnvilChunkStorage.updatePosition(sp);
                }
                sp.networkHandler.requestTeleport(safePos.x, safePos.y, safePos.z, sp.getYaw(), sp.getPitch());
            }
        }
        return true;
    }

    public static int dismountAllSeatedPlayersInWorld(ServerWorld world) {
        if (world == null) {
            return 0;
        }
        int count = 0;
        List<ServerPlayerEntity> players = world.getPlayers();
        for (int i = 0; i < players.size(); i++) {
            ServerPlayerEntity player = players.get(i);
            if (dismountEntitySafely(player, true, false)) {
                count++;
            }
        }
        return count;
    }

    public static boolean shouldSerializeSeatEntity(Entity firstPassenger, boolean passengerIsPlayer) {
        return firstPassenger != null && !passengerIsPlayer;
    }

    public static boolean isStandingClearOfSeat(Entity rider) {
        return !(rider instanceof LivingEntity) || !isModSeatEntity(rider.getVehicle());
    }
}
