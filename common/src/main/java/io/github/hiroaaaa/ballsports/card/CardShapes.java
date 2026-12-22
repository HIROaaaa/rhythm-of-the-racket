package io.github.hiroaaaa.ballsports.card;

import java.util.concurrent.atomic.AtomicReferenceArray;
import net.minecraft.block.BlockState;
import net.minecraft.util.function.BooleanBiFunction;
import net.minecraft.util.math.Direction;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.util.shape.VoxelShapes;

final class CardShapes {
    private static final AtomicReferenceArray<VoxelShape> CACHE =
            new AtomicReferenceArray<>(CardLayout.values().length * 7 * 4 * 25);

    /**
     * Pure state lookup used by every shape/light query. Chunk light and render workers run
     * while chunks are still loading, so the seat layout must be read from the block state
     * instead of the block entity (which would force a main-thread chunk load).
     */
    static VoxelShape forState(BlockState state, int dx, int dz) {
        Direction front = state.get(CardTableBlock.FACING);
        CardLayout layout = state.get(CardTableBlock.LAYOUT);
        int count = state.get(CardTableBlock.SEATS);
        return slice(layout, count, front, dx, dz);
    }

    static VoxelShape slice(CardLayout layout, int count, Direction front, int dx, int dz) {
        int index = ((layout.ordinal() * 7 + count - 2) * 4 + front.ordinal() - 2) * 25 + 5 * dx + dz + 12;
        VoxelShape cached = CACHE.get(index);
        if (cached != null) return cached;
        // Concurrent light and mesh workers may compute the same slice, but never wait on each other.
        VoxelShape shape = build(layout, count, layout, count, front, dx, dz, 1);
        return CACHE.compareAndSet(index, null, shape) ? shape : CACHE.get(index);
    }

    static VoxelShape build(CardLayout from,int before,CardLayout layout,int count,Direction front,int dx,int dz,double t) {
        double turn = Math.atan2(front.getOffsetX(), -front.getOffsetZ());
        java.util.List<VoxelShape> parts = new java.util.ArrayList<>();
        if (dx == 0 && dz == 0) {
            java.util.Collections.addAll(parts, VoxelShapes.cuboid(.08, 0, .08, .92, .13, .92),
                    VoxelShapes.cuboid(.12, .13, .12, .88, .17, .88),
                    VoxelShapes.cuboid(.17, .17, .17, .83, .67, .83),
                    VoxelShapes.cuboid(.08, .67, .08, .92, .77, .92),
                    VoxelShapes.cuboid(.41, .96, .365, .59, 1.037, .635));
        }
        double shoe=CardLayout.mix(from==CardLayout.DEALER?1:0,layout==CardLayout.DEALER?1:0,t);
        if (shoe>.01) {
            Direction right=front.rotateYClockwise();
            double x=.5+.52*right.getOffsetX()+.22*front.getOffsetX()-dx;
            double z=.5+.52*right.getOffsetZ()+.22*front.getOffsetZ()-dz;
            double w=front.getOffsetX()==0?.145:.18,h=.325-w;
            if (x+w>0 && x-w<1 && z+h>0 && z-h<1)
                parts.add(VoxelShapes.cuboid(Math.max(0,x-w),.96,Math.max(0,z-h),
                        Math.min(1,x+w),.961+.19*shoe,Math.min(1,z+h)));
        }
        // Sample the convex surface at one model pixel per row.
        for (int z = 0; z < 16; z++) {
            int first = 16, last = -1;
            for (int x = 0; x < 16; x++) {
                double px = dx + (x - 7.5) / 16, pz = dz + (z - 7.5) / 16;
                if (Math.hypot(px, pz) <= CardLayout.mix(from.radius(Math.atan2(px,-pz)-turn),layout.radius(Math.atan2(px,-pz)-turn),t)) {
                    first = Math.min(first, x);
                    last = x;
                }
            }
            if (last >= first) parts.add(VoxelShapes.cuboid(first/16., .77, z/16., (last+1)/16., 1, (z+1)/16.));
        }
        for (int i=0;i<Math.max(before,count);i++) {
            double angle=from.seatAngle(layout,i,before,count,t);
            double r=from.seatRadius(layout,angle,t);
            double sin=Math.sin(turn+angle),cos=Math.cos(turn+angle);
            double cx=.5+sin*r-dx,cz=.5-cos*r-dz;
            double scale=CardLayout.seatScale(i,before,count,t);
            if (scale<.01 || Math.abs(cx-.5)>.96 || Math.abs(cz-.5)>.96) continue;
            CardLayout.chair((x,y,z,w,h,depth,material)->{
                double u=cx+(x*cos-z*sin)*scale,v=cz+(x*sin+z*cos)*scale;
                double halfX=(Math.abs(cos)*w+Math.abs(sin)*depth)*scale*.5;
                double halfZ=(Math.abs(sin)*w+Math.abs(cos)*depth)*scale*.5;
                if (u+halfX<=0 || u-halfX>=1 || v+halfZ<=0 || v-halfZ>=1) return;
                if (Math.abs(sin*cos)<1e-6) {
                    parts.add(VoxelShapes.cuboid(Math.max(0,u-halfX),y*scale,Math.max(0,v-halfZ),
                            Math.min(1,u+halfX),(y+h)*scale,Math.min(1,v+halfZ)));
                    return;
                }
                for (int row=0;row<16;row++) {
                    double b=(row+.5)/16-v;
                    if (Math.abs(b)>halfZ+.01) continue;
                    int start=16,end=-1;
                    for (int col=0;col<16;col++) {
                        double a=(col+.5)/16-u;
                        if (Math.abs(a*cos+b*sin)<=w*scale*.5+.009 && Math.abs(b*cos-a*sin)<=depth*scale*.5+.009) {
                            start=Math.min(start,col);
                            end=col+1;
                        }
                    }
                    if (end>start) parts.add(VoxelShapes.cuboid(start/16.,y*scale,row/16.,end/16.,(y+h)*scale,(row+1)/16.));
                }
            });
        }
        // Merge similarly sized grids. Repeatedly simplifying a growing chair is quadratic.
        if (parts.isEmpty()) return VoxelShapes.empty();
        for (int step = 1; step < parts.size(); step *= 2) {
            for (int i = 0; i + step < parts.size(); i += 2 * step) {
                parts.set(i, VoxelShapes.combine(parts.get(i), parts.get(i + step), BooleanBiFunction.OR));
            }
        }
        return parts.get(0);
    }
}
