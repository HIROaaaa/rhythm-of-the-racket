package io.github.hiroaaaa.ballsports.sport.volleyball;

import io.github.hiroaaaa.ballsports.core.registry.ModBlocks;
import io.github.hiroaaaa.ballsports.core.match.volleyball.VolleyballRuleConfig;
import net.minecraft.util.math.*;
import net.minecraft.world.World;

public final class VolleyCourt {
    public static final VolleyballRuleConfig RULE = VolleyballRuleConfig.INDOOR;
    public final Vec3d center;
    public final boolean x;

    public VolleyCourt(Vec3d center, boolean x) {
        this.center = center;
        this.x = x;
    }

    public double u(Vec3d p) { return x ? p.x - center.x : p.z - center.z; }
    public double w(Vec3d p) { return x ? p.z - center.z : p.x - center.x; }
    public Vec3d at(double u, double h, double w) { return center.add(x ? u : w, h, x ? w : u); }
    public boolean near(Vec3d p) {
        return Math.abs(u(p)) <= RULE.length / 2 + 4 && Math.abs(w(p)) <= RULE.width / 2 + 4
                && Math.abs(p.y - center.y) < 6;
    }

    public boolean intact(World world) {
        for (int i = -RULE.width / 2; i <= RULE.width / 2; i++) {
            BlockPos p = BlockPos.ofFloored(at(0, 1, i));
            if (!world.getBlockState(p).isOf(ModBlocks.VOLLEY_NET)
                    || !world.getBlockState(p.up()).isOf(ModBlocks.VOLLEY_NET)
                    || !world.getBlockState(p.down(2)).isOf(ModBlocks.VOLLEY_FLOOR)) return false;
        }
        int post = RULE.width / 2 + 1;
        return world.getBlockState(BlockPos.ofFloored(at(0,1,post))).isOf(ModBlocks.VOLLEY_POST)
                && world.getBlockState(BlockPos.ofFloored(at(0,1,-post))).isOf(ModBlocks.VOLLEY_POST);
    }

    public static VolleyCourt find(World world, Vec3d pos) {
        BlockPos p = BlockPos.ofFloored(pos);
        VolleyCourt best = null;
        double distance = Double.MAX_VALUE;
        for (BlockPos q : BlockPos.iterate(p.add(-14,-3,-14), p.add(14,2,14))) {
            net.minecraft.block.BlockState state = world.getBlockState(q);
            if (!state.isOf(ModBlocks.VOLLEY_NET) || state.get(VolleySurface.PART) != 2) continue;
            VolleyCourt c = new VolleyCourt(Vec3d.ofBottomCenter(q.down()), state.get(VolleySurface.X));
            double d = c.center.squaredDistanceTo(pos);
            if (d < distance && c.intact(world)) {
                best = c;
                distance = d;
            }
        }
        return best;
    }
}
