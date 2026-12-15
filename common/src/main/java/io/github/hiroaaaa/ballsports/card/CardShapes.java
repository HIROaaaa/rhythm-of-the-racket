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

    static final class Frame {
        private double time=-1;
        private final VoxelShape[] parts=new VoxelShape[25];

        VoxelShape get(CardTableBlockEntity table,Direction front,int dx,int dz,double t) {
            if (time!=t) {
                java.util.Arrays.fill(parts,null);
                time=t;
            }
            int slot=(dx+2)*5+dz+2;
            if (parts[slot]==null) parts[slot]=build(table.fromPreset(),table.fromSeatCount(),
                    table.rules.layout(),table.rules.seats(),front,dx,dz,t);
            return parts[slot];
        }
    }

    static VoxelShape at(BlockView world, BlockPos center, BlockPos pos) {
        BlockEntity be = world.getBlockEntity(center);
        if (!(be instanceof CardTableBlockEntity)) return VoxelShapes.empty();
        CardTableBlockEntity table = (CardTableBlockEntity) be;
        if (!be.getCachedState().contains(Properties.HORIZONTAL_FACING)) return VoxelShapes.empty();
        Direction front = be.getCachedState().get(Properties.HORIZONTAL_FACING);
        CardLayout layout = table.rules.layout();
        int count = table.rules.seats();
        int dx = pos.getX() - center.getX(), dz = pos.getZ() - center.getZ();
        double t=table.progress(0);
        if (t<1) return table.frame.get(table,front,dx,dz,t);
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
