package io.github.hiroaaaa.ballsports.card;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.state.property.Properties;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.util.shape.VoxelShapes;
import net.minecraft.world.BlockView;

final class CardShapes {
    private static final Map<Integer, VoxelShape> CACHE = new ConcurrentHashMap<>();

    static VoxelShape at(BlockView world, BlockPos center, BlockPos pos) {
        BlockEntity be = world.getBlockEntity(center);
        if (!(be instanceof CardTableBlockEntity)) return VoxelShapes.fullCube();
        CardTableBlockEntity table = (CardTableBlockEntity) be;
        if (!be.getCachedState().contains(Properties.HORIZONTAL_FACING)) return VoxelShapes.fullCube();
        Direction front = be.getCachedState().get(Properties.HORIZONTAL_FACING);
        CardLayout layout = table.rules.layout();
        int count = table.rules.seats();
        int dx = pos.getX() - center.getX(), dz = pos.getZ() - center.getZ();
        int key = (((layout.ordinal() * 10 + count) * 6 + front.ordinal()) * 3 + dx) * 3 + dz;
        return CACHE.computeIfAbsent(key, ignored -> build(layout, count, front, dx, dz));
    }

    private static VoxelShape build(CardLayout layout, int count, Direction front, int dx, int dz) {
        double turn = Math.atan2(front.getOffsetX(), -front.getOffsetZ());
        VoxelShape shape = VoxelShapes.empty();
        if (dx == 0 && dz == 0) {
            shape = VoxelShapes.union(VoxelShapes.cuboid(.08, 0, .08, .92, .13, .92),
                    VoxelShapes.cuboid(.12, .13, .12, .88, .17, .88),
                    VoxelShapes.cuboid(.17, .17, .17, .83, .67, .83),
                    VoxelShapes.cuboid(.08, .67, .08, .92, .77, .92),
                    VoxelShapes.cuboid(.41, .96, .365, .59, 1.037, .635));
            if (layout == CardLayout.DEALER) {
                Direction right = front.rotateYClockwise();
                double x = .5 + .52*right.getOffsetX() + .22*front.getOffsetX();
                double z = .5 + .52*right.getOffsetZ() + .22*front.getOffsetZ();
                double w = front.getOffsetX() == 0 ? .145 : .18;
                shape = VoxelShapes.union(shape, VoxelShapes.cuboid(x-w,.96,z-(.325-w),x+w,1.151,z+(.325-w)));
            }
        }
        // Sample the convex surface at one model pixel per row.
        for (int z = 0; z < 16; z++) {
            int first = 16, last = -1;
            for (int x = 0; x < 16; x++) {
                double px = dx + (x - 7.5) / 16, pz = dz + (z - 7.5) / 16;
                if (Math.hypot(px, pz) <= layout.radius(Math.atan2(px, -pz) - turn)) {
                    first = Math.min(first, x);
                    last = x;
                }
            }
            if (last >= first) shape = VoxelShapes.union(shape,
                    VoxelShapes.cuboid(first/16., .77, z/16., (last+1)/16., .98, (z+1)/16.));
        }
        for (int i = 0; i < count; i++) {
            double a = turn + layout.angle(i, count), r = layout.distance(i, count);
            double x = Math.sin(a)*r, z = -Math.cos(a)*r;
            if (Math.round(x/r*1.25) != dx || Math.round(z/r*1.25) != dz) continue;
            x += .5 - dx;
            z += .5 - dz;
            shape = VoxelShapes.union(shape,
                    VoxelShapes.cuboid(x-.23, 0, z-.23, x+.23, .1, z+.23),
                    VoxelShapes.cuboid(x-.09, .1, z-.09, x+.09, .4, z+.09),
                    VoxelShapes.cuboid(x-.29, .4, z-.29, x+.29, .55, z+.29));
            for (int j = -2; j <= 2; j++) {
                double u = x + .27*Math.sin(a) + j*.115*Math.cos(a);
                double v = z - .27*Math.cos(a) + j*.115*Math.sin(a);
                shape = VoxelShapes.union(shape, VoxelShapes.cuboid(u-.065,.55,v-.065,u+.065,1.14,v+.065));
            }
        }
        return shape;
    }
}
