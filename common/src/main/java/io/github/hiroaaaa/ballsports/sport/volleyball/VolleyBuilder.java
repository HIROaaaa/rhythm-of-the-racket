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
    public void appendTooltip(ItemStack stack, TooltipContext context, java.util.List<Text> tooltip,
                              net.minecraft.item.tooltip.TooltipType type) {
        if (!hall) tooltip.add(Text.translatable("item.ballsports.volleyball_court.tip").formatted(Formatting.GRAY));
    }

    @Override
    public ActionResult useOnBlock(ItemUsageContext context) {
        if (hall) return ActionResult.PASS;
        PlayerEntity player = context.getPlayer();
        if (player == null) return ActionResult.FAIL;
        World world = context.getWorld();
        Direction f = context.getHorizontalPlayerFacing();
        BlockPos center = new ItemPlacementContext(context).getBlockPos().offset(f,RULE.halfDeckLength());
        if (!world.isClient) {
            if (!place(world,player,center,f,false)) return ActionResult.FAIL;
            if (!player.isCreative()) context.getStack().decrement(1);
            player.sendMessage(Text.translatable("volley.placed"),true);
        }
        return ActionResult.success(world.isClient);
    }

    @Override
    public TypedActionResult<ItemStack> use(World world, PlayerEntity player, Hand hand) {
        ItemStack stack = player.getStackInHand(hand);
        if (world.isClient) return TypedActionResult.success(stack);
        Direction f = player.getHorizontalFacing();
        if (!hall) return TypedActionResult.pass(stack);
        if (!player.isSneaking()) {
            player.sendMessage(Text.translatable("volley.preview", RULE.length+13, RULE.width+12, 15), true);
            return TypedActionResult.fail(stack);
        }
        BlockPos center = player.getBlockPos().down().offset(f,RULE.length/2+7);
        if (!place(world,player,center,f,true)) return TypedActionResult.fail(stack);
        if (!player.isCreative()) stack.decrement(1);
        return TypedActionResult.success(stack);
    }

    public static boolean place(World world, PlayerEntity player, BlockPos center, Direction f, boolean hall) {
        Direction r = f.rotateYClockwise();
        boolean x = f.getAxis() == Direction.Axis.X;
        int end = RULE.length/2, side = RULE.width/2;
        int depth = hall ? end+6 : RULE.halfDeckLength();
        int width = hall ? side+6 : RULE.halfDeckWidth();
        int height = hall ? 15 : 4;
        for (int u = -depth; u <= depth; u++) for (int w = -width; w <= width; w++) {
            BlockPos floor = center.offset(f,u).offset(r,w);
            for (int y = 0; y <= height; y++) {
                BlockPos p = floor.up(y);
                BlockState s = world.getBlockState(p);
                if (!world.isInBuildLimit(p) || !world.getWorldBorder().contains(p) || player != null && !world.canPlayerModifyAt(player,p) || s.hasBlockEntity()
                        || !(s.isAir() || s.isReplaceable() || hall && y == 0 && (s.isOf(Blocks.GRASS_BLOCK)
                        || s.isOf(Blocks.DIRT) || s.isOf(Blocks.STONE) || s.isOf(Blocks.SANDSTONE)))
                        || s.getHardness(world,p) < 0 || !s.getFluidState().isEmpty()) {
                    if (player != null) player.sendMessage(Text.translatable("volley.obstructed",p.toShortString()),true);
                    return false;
                }
            }
        }
        VolleyCourt.place(world,center,x);
        if (!hall) {
            if (player != null && player.getBlockY() == center.getY()
                    && world.getBlockState(player.getBlockPos()).isOf(ModBlocks.VOLLEY_FLOOR))
                player.requestTeleport(player.getX(),center.getY()+1.02,player.getZ());
            return true;
        }
        for (int i = -depth; i <= depth; i++) for (int j = -width; j <= width; j++) {
            int u = Math.abs(i), w = Math.abs(j);
            BlockPos p = center.offset(f,i).offset(r,j);
            if (u > RULE.halfDeckLength() || w > RULE.halfDeckWidth())
                world.setBlockState(p,ModBlocks.HALL_WOOD.getDefaultState());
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
        return true;
    }
}
