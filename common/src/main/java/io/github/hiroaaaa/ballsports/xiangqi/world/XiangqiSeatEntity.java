package io.github.hiroaaaa.ballsports.xiangqi.world;

import io.github.hiroaaaa.ballsports.core.util.SeatSafetyHelper;
import io.github.hiroaaaa.ballsports.core.util.LoadedArea;
import io.github.hiroaaaa.ballsports.core.util.SeatSpace;
import io.github.hiroaaaa.ballsports.core.registry.ModEntities;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.data.TrackedData;
import net.minecraft.entity.data.TrackedDataHandlerRegistry;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.network.listener.ClientPlayPacketListener;
import net.minecraft.network.packet.Packet;
import net.minecraft.network.packet.s2c.play.EntitySpawnS2CPacket;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.state.property.Properties;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

/**
 * Invisible rideable seat entity for the two opposing sides (0 = Red, 1 = Black)
 * of the 3x3 Xiangqi table, oriented according to the table's horizontal facing.
 */
public final class XiangqiSeatEntity extends Entity {

    public static final double SEAT_RADIUS = 1.16D;
    public static final double SEAT_Y_OFFSET = 0.50D;
    public static final float INITIAL_LOOK_PITCH = 42.0F;

    private static final TrackedData<BlockPos> TABLE_POS =
            DataTracker.registerData(XiangqiSeatEntity.class, TrackedDataHandlerRegistry.BLOCK_POS);
    private static final TrackedData<Integer> SEAT_INDEX =
            DataTracker.registerData(XiangqiSeatEntity.class, TrackedDataHandlerRegistry.INTEGER);

    private boolean suppressingDismountCallback;

    public XiangqiSeatEntity(EntityType<? extends XiangqiSeatEntity> type, World world) {
        super(type, world);
        this.noClip = true;
        this.setSilent(true);
        this.setNoGravity(true);
        this.setInvisible(true);
        this.setInvulnerable(true);
    }

    public static Vec3d seatWorldPos(BlockPos tablePos, Direction facing, int seatIndex) {
        Direction dir = facing == null ? Direction.SOUTH : facing;
        // Seat 0 (Red) sits behind facing (+dir.getOpposite() so looking toward facing), Seat 1 (Black) opposite
        Direction seatSide = (seatIndex & 1) == 0 ? dir.getOpposite() : dir;
        double cx = tablePos.getX() + 0.5D + seatSide.getOffsetX() * SEAT_RADIUS;
        double cy = tablePos.getY() + SEAT_Y_OFFSET;
        double cz = tablePos.getZ() + 0.5D + seatSide.getOffsetZ() * SEAT_RADIUS;
        return new Vec3d(cx, cy, cz);
    }

    public static float seatFacingYaw(Direction tableFacing, int seatIndex) {
        Direction dir = tableFacing == null ? Direction.SOUTH : tableFacing;
        Direction lookDir = (seatIndex & 1) == 0 ? dir : dir.getOpposite();
        switch (lookDir) {
            case SOUTH: return 0.0F;
            case WEST: return 90.0F;
            case NORTH: return 180.0F;
            case EAST: return -90.0F;
            default: return 0.0F;
        }
    }

    static boolean mount(XiangqiTableBlockEntity table, int seatIndex, Entity rider) {
        if (rider == null || table == null || table.getWorld() == null) {
            return false;
        }
        if (!table.getWorld().isChunkLoaded(table.getPos()) || !LoadedArea.seat(table.getWorld(), rider,
                seatWorldPos(table.getPos(), table.getCachedState().get(Properties.HORIZONTAL_FACING), seatIndex))) return false;
        if (!(rider instanceof PlayerEntity) && !SeatSpace.clear(rider, table.getPos(), seatWorldPos(table.getPos(), table.getCachedState().get(Properties.HORIZONTAL_FACING), seatIndex))) return false;
        if (rider.getVehicle() instanceof XiangqiSeatEntity) {
            XiangqiSeatEntity current = (XiangqiSeatEntity) rider.getVehicle();
            if (current.getTablePos().equals(table.getPos())) {
                relocate(table, seatIndex, rider);
                return true;
            }
            return false;
        } else if (rider.hasVehicle()) {
            return false;
        }
        if (rider.getWorld() instanceof ServerWorld && XiangqiTableBlockEntity.maidBridge != null) {
            XiangqiTableBlockEntity.maidBridge.prepareMaidForSeat((ServerWorld) rider.getWorld(), rider.getUuid());
        }
        Direction facing = table.getCachedState().contains(Properties.HORIZONTAL_FACING)
                ? table.getCachedState().get(Properties.HORIZONTAL_FACING)
                : Direction.SOUTH;
        XiangqiSeatEntity seat = new XiangqiSeatEntity(ModEntities.XIANGQI_SEAT, rider.getWorld());
        seat.setTablePos(table.getPos());
        seat.setSeatIndex(seatIndex);
        Vec3d pos = seatWorldPos(table.getPos(), facing, seatIndex);
        float yaw = seatFacingYaw(facing, seatIndex);
        seat.refreshPositionAndAngles(pos.x, pos.y, pos.z, yaw, INITIAL_LOOK_PITCH);
        if (!rider.getWorld().spawnEntity(seat)) {
            return false;
        }
        if (rider.startRiding(seat, true)) {
            if (!(rider instanceof PlayerEntity)) {
                rider.refreshPositionAndAngles(pos.x, pos.y, pos.z, yaw, INITIAL_LOOK_PITCH);
                rider.setHeadYaw(yaw);
                rider.setBodyYaw(yaw);
            }
            rider.setYaw(yaw);
            rider.setHeadYaw(yaw);
            rider.setBodyYaw(yaw);
            rider.setPitch(INITIAL_LOOK_PITCH);
            if (rider instanceof ServerPlayerEntity) {
                ((ServerPlayerEntity) rider).networkHandler.requestTeleport(pos.x, pos.y, pos.z, yaw, INITIAL_LOOK_PITCH);
                XiangqiTableBlockEntity.sendSeatView((ServerPlayerEntity) rider, table.getPos(), seatIndex, yaw, INITIAL_LOOK_PITCH);
            }
            return true;
        }
        seat.discard();
        return false;
    }

    static void relocate(XiangqiTableBlockEntity table, int seatIndex, Entity rider) {
        if (rider != null && rider.getVehicle() instanceof XiangqiSeatEntity) {
            XiangqiSeatEntity seat = (XiangqiSeatEntity) rider.getVehicle();
            if (seat.getTablePos().equals(table.getPos())) {
                seat.setSeatIndex(seatIndex);
                Direction facing = table.getCachedState().contains(Properties.HORIZONTAL_FACING)
                        ? table.getCachedState().get(Properties.HORIZONTAL_FACING)
                        : Direction.SOUTH;
                Vec3d p = seatWorldPos(table.getPos(), facing, seatIndex);
                if (!LoadedArea.seat(table.getWorld(), rider, p)) return;
                float yaw = seatFacingYaw(facing, seatIndex);
                seat.refreshPositionAndAngles(p.x, p.y, p.z, yaw, INITIAL_LOOK_PITCH);
                rider.setYaw(yaw);
                rider.setHeadYaw(yaw);
                rider.setBodyYaw(yaw);
                rider.setPitch(INITIAL_LOOK_PITCH);
                if (rider instanceof ServerPlayerEntity) {
                    XiangqiTableBlockEntity.sendSeatView((ServerPlayerEntity) rider, table.getPos(), seatIndex, yaw, INITIAL_LOOK_PITCH);
                }
            }
        }
    }

    // Never serialize seat anchor into chunk NBT; serialize only non-player riders as root entities.
    @Override
    public boolean shouldSave() {
        Entity rider = getFirstPassenger();
        return io.github.hiroaaaa.ballsports.core.util.SeatSafetyHelper.shouldSerializeSeatEntity(
                rider, rider instanceof PlayerEntity);
    }

    @Override
    public boolean saveNbt(NbtCompound tag) {
        return saveSelfNbt(tag);
    }

    @Override
    public boolean saveSelfNbt(NbtCompound tag) {
        Entity rider = getFirstPassenger();
        return io.github.hiroaaaa.ballsports.core.util.SeatSafetyHelper.shouldSerializeSeatEntity(
                rider, rider instanceof PlayerEntity)
                && rider.saveSelfNbt(tag);
    }

    @Override
    public Vec3d updatePassengerForDismount(LivingEntity rider) {
        return io.github.hiroaaaa.ballsports.core.util.SeatSafetyHelper.findSafeStandPos(
                getWorld(), getTablePos(), getPos(), rider);
    }

    @Override
    public Packet<ClientPlayPacketListener> createSpawnPacket() {
        return new EntitySpawnS2CPacket(this);
    }

    @Override
    protected void initDataTracker() {
        this.dataTracker.startTracking(TABLE_POS, BlockPos.ORIGIN);
        this.dataTracker.startTracking(SEAT_INDEX, 0);
    }

    public BlockPos getTablePos() {
        return this.dataTracker.get(TABLE_POS);
    }

    public void setTablePos(BlockPos pos) {
        this.dataTracker.set(TABLE_POS, pos == null ? BlockPos.ORIGIN : pos);
    }

    public int getSeatIndex() {
        return this.dataTracker.get(SEAT_INDEX);
    }

    public void setSeatIndex(int idx) {
        this.dataTracker.set(SEAT_INDEX, idx & 1);
    }

    public void suppressDismountCallback() {
        this.suppressingDismountCallback = true;
    }

    @Override
    public void tick() {
        if (!getWorld().isClient && !getWorld().isChunkLoaded(getBlockPos())) return;
        super.tick();
        if (getWorld().isClient) return;
        BlockEntity be = io.github.hiroaaaa.ballsports.core.util.LoadedBlocks.entity(getWorld(), getTablePos());
        Entity rider = getFirstPassenger();
        if (be instanceof XiangqiTableBlockEntity) {
            XiangqiTableBlockEntity table = (XiangqiTableBlockEntity) be;
            int registered = rider == null ? -1 : table.seatOf(rider.getUuid());
            if (SeatSafetyHelper.registeredSeat(getSeatIndex(), registered,
                    rider instanceof LivingEntity && rider.isAlive() && rider.getVehicle() == this, !table.isRemoved())) return;
        }
        SeatSafetyHelper.ejectSeat(this);
    }

    @Override
    public double getMountedHeightOffset() {
        return -0.25D;
    }

    @Override
    protected void updatePassengerPosition(Entity passenger, PositionUpdater update) {
        if (!hasPassenger(passenger)) return;
        double dy = XiangqiTableBlockEntity.maidBridge != null && XiangqiTableBlockEntity.maidBridge.isMaidEntity(passenger)
                ? XiangqiTableBlockEntity.maidBridge.getMaidSeatYOffset(passenger)
                : getMountedHeightOffset() + passenger.getHeightOffset()
                        + io.github.hiroaaaa.ballsports.core.util.YsmBridge.resolvePlayerSeatYOffset(getMountedHeightOffset(), passenger);
        update.accept(passenger, getX(), getY() + dy, getZ());
    }

    @Override
    protected boolean canAddPassenger(Entity passenger) {
        return this.getPassengerList().isEmpty();
    }

    @Override
    protected void removePassenger(Entity passenger) {
        super.removePassenger(passenger);
        if (!this.getWorld().isClient) {
            if (!suppressingDismountCallback) {
                BlockPos tablePos = getTablePos();
                BlockEntity be = (tablePos != null && this.getWorld().isChunkLoaded(tablePos))
                        ? this.getWorld().getBlockEntity(tablePos)
                        : null;
                if (be instanceof XiangqiTableBlockEntity && passenger != null) {
                    ((XiangqiTableBlockEntity) be).onOccupantDismounted(getSeatIndex(), passenger.getUuid());
                }
            }
            this.discard();
        }
    }

    @Override
    public boolean canHit() {
        return false;
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    protected void readCustomDataFromNbt(NbtCompound nbt) {
        if (nbt.contains("TableX")) {
            setTablePos(new BlockPos(nbt.getInt("TableX"), nbt.getInt("TableY"), nbt.getInt("TableZ")));
        }
        if (nbt.contains("SeatIdx")) {
            setSeatIndex(nbt.getInt("SeatIdx"));
        }
    }

    @Override
    protected void writeCustomDataToNbt(NbtCompound nbt) {
        BlockPos p = getTablePos();
        nbt.putInt("TableX", p.getX());
        nbt.putInt("TableY", p.getY());
        nbt.putInt("TableZ", p.getZ());
        nbt.putInt("SeatIdx", getSeatIndex());
    }
}
