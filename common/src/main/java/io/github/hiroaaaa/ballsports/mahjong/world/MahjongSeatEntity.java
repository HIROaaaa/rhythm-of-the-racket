package io.github.hiroaaaa.ballsports.mahjong.world;

import net.minecraft.block.entity.BlockEntity;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.data.TrackedData;
import net.minecraft.entity.data.TrackedDataHandlerRegistry;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.network.listener.ClientPlayPacketListener;
import net.minecraft.network.packet.Packet;
import net.minecraft.network.packet.s2c.play.EntitySpawnS2CPacket;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

/**
 * 通用隐形麻将座位实体（兼容 PlayerEntity 与任何 LivingEntity / 车万女仆）。
 * 位于 3x3 麻将桌四边外侧居中位置，自动朝向桌面中心。
 */
public class MahjongSeatEntity extends Entity {

    private static final TrackedData<BlockPos> TABLE_POS =
        DataTracker.registerData(MahjongSeatEntity.class, TrackedDataHandlerRegistry.BLOCK_POS);
    private static final TrackedData<Integer> SEAT_INDEX =
        DataTracker.registerData(MahjongSeatEntity.class, TrackedDataHandlerRegistry.INTEGER);

    private boolean suppressingDismountCallback = false;

    public MahjongSeatEntity(EntityType<? extends MahjongSeatEntity> type, World world) {
        super(type, world);
        this.noClip = true;
        this.setNoGravity(true);
        this.setInvisible(true);
        this.setInvulnerable(true);
    }

    public static MahjongSeatEntity create(EntityType<? extends MahjongSeatEntity> type,
                                           World world,
                                           BlockPos tablePos,
                                           int seatIndex) {
        MahjongSeatEntity seat = new MahjongSeatEntity(type, world);
        seat.setTablePos(tablePos);
        seat.setSeatIndex(seatIndex);
        Vec3d pos = seatWorldPos(tablePos, seatIndex);
        float yaw = seatFacingYaw(seatIndex);
        seat.refreshPositionAndAngles(pos.x, pos.y, pos.z, yaw, 0.0F);
        seat.setHeadYaw(yaw);
        return seat;
    }

    /**
     * 计算指定座位的世界坐标（位于 3x3 桌边外侧居中）。
     */
    public static Vec3d seatWorldPos(BlockPos tableCenter, int seatIndex) {
        double cx = tableCenter.getX() + 0.5;
        double cy = tableCenter.getY() + MahjongTableLayout.SEAT_ENTITY_OFFSET_Y;
        double cz = tableCenter.getZ() + 0.5;
        double r = MahjongTableLayout.SEAT_RADIUS;
        switch (seatIndex & 3) {
            case 0:
                return new Vec3d(cx, cy, cz + r); // 南边（+Z），面朝北
            case 1:
                return new Vec3d(cx + r, cy, cz); // 东边（+X），面朝西
            case 2:
                return new Vec3d(cx, cy, cz - r); // 北边（-Z），面朝南
            case 3:
                return new Vec3d(cx - r, cy, cz); // 西边（-X），面朝东
            default:
                return new Vec3d(cx, cy, cz + r);
        }
    }

    public static float seatFacingYaw(int seatIndex) {
        switch (seatIndex & 3) {
            case 0:
                return 180.0F; // 面朝 -Z
            case 1:
                return 90.0F;  // 面朝 -X
            case 2:
                return 0.0F;   // 面朝 +Z
            case 3:
                return -90.0F; // 面朝 +X
            default:
                return 180.0F;
        }
    }

    /**
     * 1.20.1 骑乘公式：passenger.y = seat.y + getMountedHeightOffset() + passenger.getHeightOffset() (+ extraOffset)。
     * seat.y = blockY + SEAT_ENTITY_OFFSET_Y (0.645D)，玩家 getHeightOffset() = -0.350D，
     * 返回 -0.250D 后玩家实际 y = blockY + 0.045D（eyeY = +1.665D），与 1.21.1 完全一致。
     */
    public static final double SEAT_BASE_MOUNTED_OFFSET_Y = -0.250D;

    // Never serialize seat anchor into chunk NBT; serialize only non-player riders as root entities.
    @Override
    public boolean shouldSave() {
        Entity rider = getFirstPassenger();
        return io.github.hiroaaaa.ballsports.core.util.SeatSafetyHelper.shouldSerializeSeatEntity(
                rider, rider instanceof net.minecraft.entity.player.PlayerEntity);
    }

    @Override
    public boolean saveNbt(NbtCompound tag) {
        return saveSelfNbt(tag);
    }

    @Override
    public boolean saveSelfNbt(NbtCompound tag) {
        Entity rider = getFirstPassenger();
        return io.github.hiroaaaa.ballsports.core.util.SeatSafetyHelper.shouldSerializeSeatEntity(
                rider, rider instanceof net.minecraft.entity.player.PlayerEntity)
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

    public void setSeatIndex(int seatIndex) {
        this.dataTracker.set(SEAT_INDEX, seatIndex & 3);
    }

    @Override
    public void tick() {
        if (!getWorld().isClient && !getWorld().isChunkLoaded(getBlockPos())) return;
        super.tick();
        if (!this.getWorld().isClient) {
            BlockPos tablePos = getTablePos();
            if (tablePos == null || !this.getWorld().isChunkLoaded(tablePos)) {
                return;
            }
            BlockEntity be = this.getWorld().getBlockEntity(tablePos);
            if (!(be instanceof MahjongTableBlockEntity)) {
                this.discard();
                return;
            }
            if (!this.hasPassengers()) {
                ((MahjongTableBlockEntity) be).onSeatEntityEmpty(getSeatIndex(), this.getId());
                this.discard();
                return;
            }
            Entity first = this.getFirstPassenger();
            if (!(first instanceof LivingEntity) || !first.isAlive()) {
                ((MahjongTableBlockEntity) be).onSeatEntityEmpty(getSeatIndex(), this.getId());
                this.discard();
            }
        }
    }

    @Override
    public double getMountedHeightOffset() {
        return SEAT_BASE_MOUNTED_OFFSET_Y;
    }

    @Override
    protected void updatePassengerPosition(Entity passenger, PositionUpdater positionUpdater) {
        if (!this.hasPassenger(passenger)) {
            return;
        }
        double y = getY() + (MahjongMaidBridge.tryIsMaid(passenger)
                ? MahjongMaidBridge.tryGetMaidSeatYOffset(passenger)
                : getMountedHeightOffset() + passenger.getHeightOffset()
                        + io.github.hiroaaaa.ballsports.core.util.YsmBridge.resolvePlayerSeatYOffset(getMountedHeightOffset(), passenger));
        positionUpdater.accept(passenger, this.getX(), y, this.getZ());
    }

    public void suppressDismountCallback() {
        this.suppressingDismountCallback = true;
    }

    @Override
    protected boolean canAddPassenger(Entity passenger) {
        return this.getPassengerList().isEmpty();
    }

    @Override
    protected void removePassenger(Entity passenger) {
        super.removePassenger(passenger);
        if (!this.getWorld().isClient) {
            if (!this.suppressingDismountCallback) {
                BlockPos tablePos = getTablePos();
                BlockEntity be = (tablePos != null && this.getWorld().isChunkLoaded(tablePos))
                        ? this.getWorld().getBlockEntity(tablePos)
                        : null;
                if (be instanceof MahjongTableBlockEntity) {
                    ((MahjongTableBlockEntity) be).onOccupantDismounted(getSeatIndex(), passenger.getUuid());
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
