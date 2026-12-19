package io.github.hiroaaaa.ballsports.card;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.block.BlockState;
import net.minecraft.util.math.Direction;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.util.shape.VoxelShapes;

final class CardShapes {
    private static final Map<Integer, VoxelShape> CACHE = new ConcurrentHashMap<>();

    /**
     * Pure state lookup used by every shape/light query. Chunk light and render workers run
     * while chunks are still loading, so the seat layout must be read from the block state
     * instead of the block entity (which would force a main-thread chunk load).
     */
    private static final VoxelShape[] AIR = new VoxelShape[25];
    static {
        // Four identical chairs, invariant under quarter turns.
        for (int x=-2;x<=2;x++) for (int z=-2;z<=2;z++) {
            VoxelShape shape=build(CardLayout.SQUARE,4,CardLayout.SQUARE,4,Direction.NORTH,x,z,1);
            if (Math.abs(x)==1 && Math.abs(z)==1) {
                double u=.5-.13*x, v=.5-.13*z;
                shape=VoxelShapes.union(shape,VoxelShapes.cuboid(u-.07,0,v-.07,u+.07,.77,v+.07));
            }
            AIR[5*x+z+12]=shape;
        }
    }

    static VoxelShape forState(BlockState state, int dx, int dz) {
        if (state.getBlock() instanceof CardTableBlock.Air || state.getBlock() instanceof CardTablePartBlock.Air)
            return AIR[5*dx+dz+12];
        Direction front = state.get(CardTableBlock.FACING);
        CardLayout layout = state.get(CardTableBlock.LAYOUT);
        int count = state.get(CardTableBlock.SEATS);
        int key = (((layout.ordinal()*10+count)*6+front.ordinal())*5+dx+2)*5+dz+2;
        return CACHE.computeIfAbsent(key, ignored -> build(layout,count,layout,count,front,dx,dz,1));
    }

    static VoxelShape build(CardLayout from,int before,CardLayout layout,int count,Direction front,int dx,int dz,double t) {
        double turn = Math.atan2(front.getOffsetX(), -front.getOffsetZ());
        VoxelShape shape = VoxelShapes.empty();
        if (dx == 0 && dz == 0) {
            shape = VoxelShapes.union(VoxelShapes.cuboid(.08, 0, .08, .92, .13, .92),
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
                shape=VoxelShapes.union(shape,VoxelShapes.cuboid(Math.max(0,x-w),.96,Math.max(0,z-h),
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
            if (last >= first) shape = VoxelShapes.union(shape,
                    VoxelShapes.cuboid(first/16., .77, z/16., (last+1)/16., 1, (z+1)/16.));
        }
        java.util.List<VoxelShape> parts=new java.util.ArrayList<>();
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
        return parts.isEmpty()?shape:VoxelShapes.union(shape,parts.toArray(new VoxelShape[0]));
    }
}
