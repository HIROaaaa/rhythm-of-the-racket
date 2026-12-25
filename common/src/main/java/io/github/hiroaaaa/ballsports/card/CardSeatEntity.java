package io.github.hiroaaaa.ballsports.card;

import io.github.hiroaaaa.ballsports.core.util.LoadedArea;
import io.github.hiroaaaa.ballsports.core.util.SeatSpace;
import io.github.hiroaaaa.ballsports.core.registry.ModEntities;
import io.github.hiroaaaa.ballsports.core.util.TableMaidLook;
import net.minecraft.entity.*;
import net.minecraft.entity.data.*;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.world.ServerWorld;
import io.github.hiroaaaa.ballsports.sport.billiards.network.BilliardsMaidBridge;
import net.minecraft.network.listener.ClientPlayPacketListener;
import net.minecraft.network.packet.Packet;
import net.minecraft.network.packet.s2c.play.EntitySpawnS2CPacket;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

public final class CardSeatEntity extends Entity {
    private static final TrackedData<BlockPos> CENTER=DataTracker.registerData(CardSeatEntity.class,TrackedDataHandlerRegistry.BLOCK_POS);
    private boolean suppressingDismountCallback;

    public CardSeatEntity(EntityType<? extends CardSeatEntity> type,World world) {
        super(type,world);
        noClip=true;
        setSilent(true);
        setNoGravity(true);
        setInvisible(true);
        setInvulnerable(true);
    }

    @Override public Packet<ClientPlayPacketListener> createSpawnPacket() { return new EntitySpawnS2CPacket(this); }
    @Override protected void initDataTracker() { dataTracker.startTracking(CENTER,BlockPos.ORIGIN); }
    @Override protected void writeCustomDataToNbt(NbtCompound tag) {}
    @Override protected void readCustomDataFromNbt(NbtCompound tag) {}

    // A mounted mob is skipped by chunk storage. Serialize the rider as the root, never the anchor.
    @Override public boolean shouldSave() {
        Entity rider=getFirstPassenger();
        return io.github.hiroaaaa.ballsports.core.util.SeatSafetyHelper.shouldSerializeSeatEntity(
                rider, rider instanceof PlayerEntity);
    }

    @Override public boolean saveNbt(NbtCompound tag) { return saveSelfNbt(tag); }

    @Override public boolean saveSelfNbt(NbtCompound tag) {
        Entity rider=getFirstPassenger();
        return io.github.hiroaaaa.ballsports.core.util.SeatSafetyHelper.shouldSerializeSeatEntity(
                rider, rider instanceof PlayerEntity) && rider.saveSelfNbt(tag);
    }

    public BlockPos center() { return dataTracker.get(CENTER); }

    public CardTableBlockEntity table() {
        BlockPos pos=center();
        if (pos==null || !getWorld().isChunkLoaded(pos)) return null;
        Object be=getWorld().getBlockEntity(pos);
        return be instanceof CardTableBlockEntity?(CardTableBlockEntity)be:null;
    }

    static boolean mount(CardTableBlockEntity table,int index,Entity rider) {
        if (rider==null || table==null || table.getWorld()==null) return false;
        if (!table.getWorld().isChunkLoaded(table.getPos()) || !LoadedArea.seat(table.getWorld(),rider,table.chair(index,0))) return false;
        if (!(rider instanceof PlayerEntity) && !SeatSpace.clear(rider, table.getPos(), table.chair(index,0))) return false;
        if (rider.getVehicle() instanceof CardSeatEntity) {
            CardSeatEntity current=(CardSeatEntity)rider.getVehicle();
            if (current.table()==table) {
                current.follow(table,index,rider,false);
                return true;
            }
            return false;
        } else if (rider.hasVehicle()) {
            return false;
        }
        if (rider.getWorld() instanceof ServerWorld) {
            BilliardsMaidBridge.tryPrepareMaidForSeat((ServerWorld)rider.getWorld(),rider.getUuid());
        }
        Vec3d p=table.chair(index,0);
        Vec3d dir=p.subtract(Vec3d.ofBottomCenter(table.getPos()));
        float yaw=(float)Math.toDegrees(Math.atan2(dir.x,-dir.z));
        CardSeatEntity seat=new CardSeatEntity(ModEntities.CARD_SEAT,rider.getWorld());
        seat.dataTracker.set(CENTER,table.getPos());
        seat.refreshPositionAndAngles(p.x,p.y,p.z,yaw,0.0F);
        if (!rider.getWorld().spawnEntity(seat)) return false;
        if (rider.startRiding(seat,true)) {
            if (!(rider instanceof PlayerEntity)) {
                rider.refreshPositionAndAngles(p.x,p.y,p.z,yaw,TableMaidLook.DEFAULT_TABLE_PITCH_DEG);
                rider.setHeadYaw(yaw);
                rider.setBodyYaw(yaw);
            }
            seat.follow(table,index,rider,true);
            return true;
        }
        seat.discard();
        return false;
    }

    static void relocate(CardTableBlockEntity table,int index,Entity rider) {
        if (rider!=null && rider.getVehicle() instanceof CardSeatEntity) {
            CardSeatEntity seat=(CardSeatEntity)rider.getVehicle();
            if (seat.table()==table) seat.follow(table,index,rider,false);
        }
    }

    /** Internal release: drop the rider without reporting it as a player-initiated dismount. */
    public void suppressDismountCallback() {
        this.suppressingDismountCallback = true;
    }

    static void release(Entity rider) {
        if (rider==null) return;
        if (rider.getVehicle() instanceof CardSeatEntity) {
            ((CardSeatEntity)rider.getVehicle()).suppressDismountCallback();
        }
        rider.stopRiding();
    }

    private void follow(CardTableBlockEntity table,int index,Entity rider,boolean first) {
        Vec3d p=table.chair(index,0);
        if (!LoadedArea.seat(getWorld(),rider,p)) return;
        Vec3d dir=p.subtract(Vec3d.ofBottomCenter(center()));
        float yaw=(float)Math.toDegrees(Math.atan2(dir.x,-dir.z));
        boolean moved=first || squaredDistanceTo(p)>1e-8;
        setPosition(p);
        setYaw(yaw);
        if (moved || !(rider instanceof PlayerEntity)) {
            rider.setYaw(yaw);
            rider.setHeadYaw(yaw);
            rider.setBodyYaw(yaw);
            if (rider instanceof PlayerEntity) {
                rider.setPitch(TableMaidLook.DEFAULT_TABLE_PITCH_DEG);
            } else {
                float targetPitch = table.thinking(index, 0) > 0
                        ? TableMaidLook.ACTIVE_TABLE_PITCH_DEG
                        : TableMaidLook.DEFAULT_TABLE_PITCH_DEG;
                rider.setPitch(TableMaidLook.stepPitch(rider.getPitch(), targetPitch));
            }
            if (first && rider instanceof ServerPlayerEntity)
                ((ServerPlayerEntity)rider).networkHandler.requestTeleport(p.x,p.y,p.z,yaw,TableMaidLook.DEFAULT_TABLE_PITCH_DEG);
        }
    }

    @Override public void tick() {
        if (!getWorld().isClient && !getWorld().isChunkLoaded(getBlockPos())) return;
        super.tick();
        if (getWorld().isClient) return;
        Entity rider=getFirstPassenger();
        // An unloaded anchor is not evidence that the table was broken.
        if (rider!=null && rider.isAlive() && !getWorld().isChunkLoaded(center())) return;
        CardTableBlockEntity table=table();
        if (table!=null && rider!=null && rider.isAlive()) {
            int seat=table.seatOf(rider.getUuid());
            if (seat>=0) {
                follow(table,seat,rider,false);
                return;
            }
        }
        removeAllPassengers();
        discard();
    }

    @Override protected boolean canAddPassenger(Entity passenger) {
        return getPassengerList().isEmpty();
    }

    // The table releases lobby seats but reserves active seats until the original rider returns.
    @Override protected void removePassenger(Entity passenger) {
        super.removePassenger(passenger);
        if (getWorld().isClient) return;
        if (!suppressingDismountCallback && passenger!=null) {
            CardTableBlockEntity table=table();
            if (table!=null) table.onOccupantDismounted(passenger.getUuid());
        }
        discard();
    }

    @Override public double getMountedHeightOffset() {
        return -0.25D;
    }

    @Override
    protected void updatePassengerPosition(Entity passenger, PositionUpdater update) {
        if (!hasPassenger(passenger)) return;
        double dy = BilliardsMaidBridge.tryIsMaid(passenger)
                ? BilliardsMaidBridge.tryGetMaidSeatYOffset(passenger)
                : getMountedHeightOffset() + passenger.getHeightOffset()
                        + io.github.hiroaaaa.ballsports.core.util.YsmBridge.resolvePlayerSeatYOffset(getMountedHeightOffset(), passenger);
        update.accept(passenger, getX(), getY() + dy, getZ());
    }

    @Override public Vec3d updatePassengerForDismount(LivingEntity rider) {
        World w=getWorld();
        Vec3d origin=Vec3d.ofBottomCenter(center());
        Vec3d dir=getPos().subtract(origin);
        double angle=Math.atan2(dir.x,-dir.z);
        for (int layer:new int[]{0,1,-1,2}) for (int n=0;n<96;n++) {
            double a=CardLayout.exitAngle(angle,n);
            double r=dir.horizontalLength()+.96+n/32*.8;
            Vec3d p=origin.add(Math.sin(a)*r,layer,-Math.cos(a)*r);
            BlockPos floor=BlockPos.ofFloored(p).down();
            if (w.isChunkLoaded(floor) && w.getWorldBorder().contains(floor)
                    && w.getBlockState(floor).isSolidBlock(w,floor) && w.getFluidState(floor.up()).isEmpty()
                    && w.getFluidState(floor.up(2)).isEmpty()
                    && LoadedArea.space(w, rider,rider.getDimensions(net.minecraft.entity.EntityPose.STANDING).getBoxAt(p))) return p;
        }
        return getPos();
    }
}
