package io.github.hiroaaaa.ballsports.sport.hockey.block;

import io.github.hiroaaaa.ballsports.sport.hockey.Hockey;
import io.github.hiroaaaa.ballsports.sport.hockey.core.HockeyRinkSpec;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.network.packet.s2c.play.BlockEntityUpdateS2CPacket;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.world.World;

/**
 * Holds rink geometry metadata and goal-lamp celebration flash state for one hockey goal.
 */
public final class HockeyGoalBlockEntity extends BlockEntity {
    private boolean configured;
    private double originX;
    private double originY;
    private double originZ;
    private boolean alongX = true;
    private int goalSide = HockeyRinkSpec.GOAL_BLUE_END;
    private long lampFlashUntilTick = -1L;

    private HockeyRinkSpec cachedSpec;
    private Box cachedRenderBox;

    public HockeyGoalBlockEntity(BlockPos pos, BlockState state) {
        super(Hockey.GOAL_BE_TYPE, pos, state);
    }

    @Override
    public void setWorld(World world) {
        super.setWorld(world);
        if (world != null) {
            Hockey.trackGoal(this);
        }
    }

    @Override
    public void markRemoved() {
        Hockey.untrackGoal(this);
        super.markRemoved();
    }

    public void configure(HockeyRinkSpec spec, int goalSide) {
        this.configured = true;
        this.originX = spec.originX;
        this.originY = spec.originY;
        this.originZ = spec.originZ;
        this.alongX = spec.alongX;
        this.goalSide = goalSide >= 0 ? HockeyRinkSpec.GOAL_BLUE_END : HockeyRinkSpec.GOAL_RED_END;
        this.cachedSpec = null;
        this.cachedRenderBox = null;
        markDirty();
        if (world != null) {
            Hockey.trackGoal(this);
            if (!world.isClient) {
                world.updateListeners(pos, getCachedState(), getCachedState(), Block.NOTIFY_LISTENERS);
            }
        }
    }

    public void triggerLampFlash(int durationTicks) {
        if (world == null) {
            return;
        }
        this.lampFlashUntilTick = world.getTime() + Math.max(10, durationTicks);
        if (!world.isClient) {
            markDirty();
            world.updateListeners(pos, getCachedState(), getCachedState(), Block.NOTIFY_LISTENERS);
        }
    }

    public boolean isLampLit(long worldTime) {
        return worldTime < lampFlashUntilTick;
    }

    public int goalSide() {
        return goalSide;
    }

    public HockeyRinkSpec rinkSpec() {
        if (!configured) {
            return HockeyRinkSpec.standard(pos.getX(), pos.getY(), pos.getZ(), true);
        }
        if (cachedSpec == null) {
            cachedSpec = HockeyRinkSpec.standard(originX, originY, originZ, alongX);
        }
        return cachedSpec;
    }

    public Box computeRenderBoundingBox() {
        HockeyRinkSpec spec = rinkSpec();
        if (cachedRenderBox == null) {
            double[] b = spec.goalRenderBounds(goalSide, 1.5);
            cachedRenderBox = new Box(b[0], b[1], b[2], b[3], b[4], b[5]);
        }
        return cachedRenderBox;
    }

    @Override
    protected void writeNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup registryLookup) {
        super.writeNbt(nbt, registryLookup);
        nbt.putBoolean("Configured", configured);
        nbt.putDouble("OriginX", originX);
        nbt.putDouble("OriginY", originY);
        nbt.putDouble("OriginZ", originZ);
        nbt.putBoolean("AlongX", alongX);
        nbt.putInt("GoalSide", goalSide);
        nbt.putLong("LampFlashUntil", lampFlashUntilTick);
    }

    @Override
    protected void readNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup registryLookup) {
        super.readNbt(nbt, registryLookup);
        configured = nbt.getBoolean("Configured");
        if (configured) {
            originX = nbt.getDouble("OriginX");
            originY = nbt.getDouble("OriginY");
            originZ = nbt.getDouble("OriginZ");
            alongX = nbt.getBoolean("AlongX");
            goalSide = nbt.getInt("GoalSide") >= 0 ? HockeyRinkSpec.GOAL_BLUE_END : HockeyRinkSpec.GOAL_RED_END;
        }
        lampFlashUntilTick = nbt.getLong("LampFlashUntil");
        cachedSpec = null;
        cachedRenderBox = null;
        if (world != null) {
            Hockey.trackGoal(this);
        }
    }

    @Override
    public BlockEntityUpdateS2CPacket toUpdatePacket() {
        return BlockEntityUpdateS2CPacket.create(this);
    }

    @Override
    public NbtCompound toInitialChunkDataNbt(RegistryWrapper.WrapperLookup registryLookup) {
        return createNbt(registryLookup);
    }
}
