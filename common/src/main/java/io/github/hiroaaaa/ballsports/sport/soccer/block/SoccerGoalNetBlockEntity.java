package io.github.hiroaaaa.ballsports.sport.soccer.block;

import io.github.hiroaaaa.ballsports.sport.soccer.Soccer;
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerFieldSpec;
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerNetDeform;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.network.packet.s2c.play.BlockEntityUpdateS2CPacket;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.state.property.Properties;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.world.World;

/**
 * Holds field metadata and client-side spring-ripple deformation state for one full soccer goal.
 * Exposes a wide render bounding box covering the entire goal cage + bulge margin so frustum culling
 * never hides the goal when looking obliquely from a goalpost.
 */
public final class SoccerGoalNetBlockEntity extends BlockEntity {
    private boolean configured;
    private double originX;
    private double originY;
    private double originZ;
    private boolean alongX = true;
    private int goalSide = SoccerFieldSpec.TEAM_BLUE;
    private double pitchLength = SoccerFieldSpec.DEFAULT_LENGTH;
    private double pitchWidth = SoccerFieldSpec.DEFAULT_WIDTH;
    private double goalWidth = SoccerFieldSpec.DEFAULT_GOAL_WIDTH;
    private double goalHeight = SoccerFieldSpec.DEFAULT_GOAL_HEIGHT;
    private double goalDepth = SoccerFieldSpec.DEFAULT_GOAL_DEPTH;

    private final SoccerNetDeform deform = new SoccerNetDeform();
    private SoccerFieldSpec cachedSpec;
    private Box cachedRenderBox;
    private Direction cachedFallbackFacing;

    public SoccerGoalNetBlockEntity(BlockPos pos, BlockState state) {
        super(Soccer.GOAL_NET_TYPE, pos, state);
    }

    @Override
    public void setWorld(World world) {
        super.setWorld(world);
        if (world != null) {
            Soccer.trackGoal(this);
        }
    }

    @Override
    public void markRemoved() {
        Soccer.untrackGoal(this);
        super.markRemoved();
    }

    private void invalidateCache() {
        cachedSpec = null;
        cachedRenderBox = null;
        cachedFallbackFacing = null;
    }

    public void configure(SoccerFieldSpec spec, int goalSide) {
        this.configured = true;
        this.originX = spec.originX;
        this.originY = spec.originY;
        this.originZ = spec.originZ;
        this.alongX = spec.alongX;
        this.goalSide = goalSide >= 0 ? 1 : -1;
        this.pitchLength = spec.length;
        this.pitchWidth = spec.width;
        this.goalWidth = spec.goalWidth;
        this.goalHeight = spec.goalHeight;
        this.goalDepth = spec.goalDepth;
        invalidateCache();
        markDirty();
        if (world != null) {
            Soccer.trackGoal(this);
            if (!world.isClient) {
                world.updateListeners(pos, getCachedState(), getCachedState(), Block.NOTIFY_LISTENERS);
            }
        }
    }

    public SoccerNetDeform deform() {
        return deform;
    }

    public int goalSide() {
        return goalSide;
    }

    public SoccerFieldSpec fieldSpec() {
        if (configured) {
            if (cachedSpec == null) {
                SoccerFieldSpec.Preset preset = SoccerFieldSpec.Preset.infer(pitchLength);
                cachedSpec = new SoccerFieldSpec(
                        originX, originY, originZ, alongX,
                        pitchLength, pitchWidth,
                        goalWidth, goalHeight, goalDepth,
                        SoccerFieldSpec.DEFAULT_POST_RADIUS,
                        SoccerFieldSpec.DEFAULT_BALL_RADIUS,
                        SoccerFieldSpec.DEFAULT_WALL_HEIGHT,
                        preset.penaltyAreaDepth,
                        preset.penaltyAreaWidth,
                        preset.penaltySpotDist,
                        preset.centerCircleRadius);
                cachedRenderBox = null;
            }
            return cachedSpec;
        }
        // Fallback for manually placed standalone anchor block (e.g. smoke tests).
        Direction facing = getCachedState().contains(Properties.HORIZONTAL_FACING)
                ? getCachedState().get(Properties.HORIZONTAL_FACING)
                : Direction.NORTH;
        if (cachedSpec != null && facing == cachedFallbackFacing) {
            return cachedSpec;
        }
        boolean ax = facing.getAxis() == Direction.Axis.X;
        double dist = SoccerFieldSpec.DEFAULT_LENGTH * 0.5 + SoccerFieldSpec.DEFAULT_GOAL_DEPTH;
        double cx = pos.getX() + 0.5 + facing.getOffsetX() * dist;
        double cz = pos.getZ() + 0.5 + facing.getOffsetZ() * dist;
        int side = ax ? (facing.getOffsetX() > 0 ? -1 : 1) : (facing.getOffsetZ() > 0 ? -1 : 1);
        this.goalSide = side;
        this.cachedFallbackFacing = facing;
        this.cachedSpec = SoccerFieldSpec.standard(cx, pos.getY(), cz, ax);
        this.cachedRenderBox = null;
        return cachedSpec;
    }

    /** Wide world-space render bounding box covering the whole goal frame plus bulge margin. */
    public Box computeRenderBoundingBox() {
        SoccerFieldSpec spec = fieldSpec();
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
        nbt.putDouble("PitchLength", pitchLength);
        nbt.putDouble("PitchWidth", pitchWidth);
        nbt.putDouble("GoalWidth", goalWidth);
        nbt.putDouble("GoalHeight", goalHeight);
        nbt.putDouble("GoalDepth", goalDepth);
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
            goalSide = nbt.getInt("GoalSide") >= 0 ? 1 : -1;
            pitchLength = Math.max(12.0, nbt.getDouble("PitchLength"));
            pitchWidth = Math.max(8.0, nbt.getDouble("PitchWidth"));
            goalWidth = Math.max(1.5, nbt.getDouble("GoalWidth"));
            goalHeight = Math.max(1.5, nbt.getDouble("GoalHeight"));
            goalDepth = Math.max(1.0, nbt.getDouble("GoalDepth"));
        }
        invalidateCache();
        if (world != null) {
            Soccer.trackGoal(this);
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
