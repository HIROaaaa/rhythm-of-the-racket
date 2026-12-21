package io.github.hiroaaaa.ballsports.core.util;

import io.github.hiroaaaa.ballsports.card.CardLayout;
import io.github.hiroaaaa.ballsports.card.CardSeatEntity;
import io.github.hiroaaaa.ballsports.mahjong.world.MahjongSeatEntity;
import io.github.hiroaaaa.ballsports.xiangqi.world.XiangqiSeatEntity;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityPose;
import net.minecraft.entity.LivingEntity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

import java.util.List;

/**
 * Ensures tabletop/mahjong/xiangqi seat entities never persist players in a riding state across
 * logout, world unload, or server stop, preventing spawn/chunk-load stalls on rejoin while leaving
 * match/table state intact so players can sit right back down.
 */
public final class SeatSafetyHelper {
    public static final double FALLBACK_EXIT_RADIUS = 1.8D;

    private SeatSafetyHelper() {
    }

    public static boolean isModSeatEntity(Entity entity) {
        return entity instanceof CardSeatEntity
                || entity instanceof MahjongSeatEntity
                || entity instanceof XiangqiSeatEntity;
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
                            && world.isSpaceEmpty(rider, rider.getDimensions(EntityPose.STANDING).getBoxAt(p))) {
                        return p;
                    }
                }
            }
        }
        double[] fb = fallbackStandCoords(origin.x, originPos.getY(), origin.z,
                seatPos.x, seatPos.z, FALLBACK_EXIT_RADIUS);
        return new Vec3d(fb[0], fb[1], fb[2]);
    }

    public static boolean dismountEntitySafely(Entity rider, boolean suppressCallback) {
        if (rider == null) {
            return false;
        }
        Entity vehicle = rider.getVehicle();
        if (!isModSeatEntity(vehicle)) {
            return false;
        }
        BlockPos tablePos = seatTablePos(vehicle);
        Vec3d seatPos = vehicle.getPos();
        Vec3d safePos = findSafeStandPos(rider.getWorld(), tablePos, seatPos, rider);
        if (suppressCallback) {
            suppressDismountCallback(vehicle);
        }
        rider.stopRiding();
        if (!vehicle.isRemoved()) {
            vehicle.discard();
        }
        rider.setPosition(safePos.x, safePos.y, safePos.z);
        rider.setVelocity(Vec3d.ZERO);
        rider.fallDistance = 0.0F;
        if (rider instanceof ServerPlayerEntity) {
            ServerPlayerEntity sp = (ServerPlayerEntity) rider;
            if (!sp.isDisconnected() && sp.networkHandler != null) {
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
            if (dismountEntitySafely(player, true)) {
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
