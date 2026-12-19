package io.github.hiroaaaa.ballsports.sport.volleyball;

import io.github.hiroaaaa.ballsports.core.registry.ModBlocks;
import io.github.hiroaaaa.ballsports.core.match.*;
import net.minecraft.block.*;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.*;
import net.minecraft.text.Text;
import net.minecraft.util.*;
import net.minecraft.util.math.*;
import net.minecraft.world.World;
import static io.github.hiroaaaa.ballsports.sport.volleyball.VolleyCourt.RULE;

public final class VolleyBuilder extends Item {
    private final boolean hall;
    public VolleyBuilder(boolean hall) {
        super(new Settings().maxCount(1));
        this.hall = hall;
    }

    @Override
    public TypedActionResult<ItemStack> use(World world, PlayerEntity player, Hand hand) {
        ItemStack stack = player.getStackInHand(hand);
        if (world.isClient) return TypedActionResult.success(stack);
        Direction f = player.getHorizontalFacing(), r = f.rotateYClockwise();
        boolean x = f.getAxis() == Direction.Axis.X;
        int end = RULE.length / 2, side = RULE.width / 2;
        int depth = end + (hall ? 6 : 4), width = side + (hall ? 6 : 3), height = hall ? 15 : 4;
        BlockPos center = player.getBlockPos().down().offset(f, depth + 1);
        if (!player.isSneaking()) {
            player.sendMessage(Text.translatable("volley.preview", depth*2+1, width*2+1, height), true);
            return TypedActionResult.fail(stack);
        }
        for (int u = -depth; u <= depth; u++) for (int w = -width; w <= width; w++) {
            BlockPos floor = center.offset(f,u).offset(r,w);
            for (int y = 0; y <= height; y++) {
                BlockPos p = floor.up(y);
                BlockState s = world.getBlockState(p);
                if (!world.isInBuildLimit(p) || !world.getWorldBorder().contains(p) || !world.canPlayerModifyAt(player,p) || s.hasBlockEntity()
                        || !(s.isAir() || s.isReplaceable() || y == 0 && (s.isOf(Blocks.GRASS_BLOCK)
                        || s.isOf(Blocks.DIRT) || s.isOf(Blocks.STONE) || s.isOf(Blocks.SANDSTONE)))
                        || s.getHardness(world,p) < 0 || !s.getFluidState().isEmpty()) {
                    player.sendMessage(Text.translatable("volley.obstructed",p.toShortString()),true);
                    return TypedActionResult.fail(stack);
                }
            }
        }
        for (int i = -depth; i <= depth; i++) for (int j = -width; j <= width; j++) {
            int u = Math.abs(i), w = Math.abs(j);
            BlockPos p = center.offset(f,i).offset(r,j);
            boolean inside = u <= end && w <= side;
            int part = (u == 0 || u == RULE.attackLine || u == end ? 1 : 0)
                    + (w == side ? (x ? -r.getOffsetZ() : r.getOffsetX()) * j > 0 ? 2 : 4 : 0);
            world.setBlockState(p, inside ? ModBlocks.VOLLEY_FLOOR.getDefaultState()
                    .with(VolleySurface.X,x).with(VolleySurface.PART,part) : Blocks.CYAN_CONCRETE.getDefaultState());
            if (u == 0 && w <= side) {
                BlockState net = ModBlocks.VOLLEY_NET.getDefaultState().with(VolleySurface.X,x);
                world.setBlockState(p.up(2),net.with(VolleySurface.PART,w == 0 ? 2 : 0));
                world.setBlockState(p.up(3),net.with(VolleySurface.PART,1));
            }
            if (u == 0 && w == side + 1)
                for (int h = 1; h <= 3; h++) world.setBlockState(p.up(h),ModBlocks.VOLLEY_POST.getDefaultState());
            if (!hall) continue;
            if (u == depth || w == width) {
                for (int h = 1; h < height; h++) {
                    if (u == depth && w <= 1 && h <= 3) continue;
                    world.setBlockState(p.up(h), (h >= 5 && h <= 11 && (i+j)%5 != 0
                            ? Blocks.GLASS : Blocks.SMOOTH_QUARTZ).getDefaultState());
                }
            } else if (w >= width-2 && u < end)
                for (int h = 1; h <= w-width+3; h++) world.setBlockState(p.up(h),Blocks.OAK_PLANKS.getDefaultState());
            world.setBlockState(p.up(height),(u%4 == 0 && w%4 == 0 ? Blocks.SEA_LANTERN : Blocks.DEEPSLATE_TILES).getDefaultState());
        }
        BlockPos board = center.offset(r,side+2).offset(f,-2).up();
        world.setBlockState(board,ModBlocks.SCOREBOARD.getDefaultState().with(ScoreboardBlock.FACING,r.getOpposite()));
        if (world.getBlockEntity(board) instanceof ScoreboardBlockEntity)
            ((ScoreboardBlockEntity)world.getBlockEntity(board)).configureForVolleyball();
        if (!player.isCreative()) stack.decrement(1);
        return TypedActionResult.success(stack);
    }
}
