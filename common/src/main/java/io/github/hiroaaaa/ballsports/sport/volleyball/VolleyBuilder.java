package io.github.hiroaaaa.ballsports.sport.volleyball;

import io.github.hiroaaaa.ballsports.core.registry.ModBlocks;
import io.github.hiroaaaa.ballsports.core.match.*;
import io.github.hiroaaaa.ballsports.core.util.StructureBuilderHelper;
import net.minecraft.block.*;
import io.github.hiroaaaa.ballsports.sport.volleyball.core.VolleyHall;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.*;
import net.minecraft.text.Text;
import net.minecraft.util.*;
import net.minecraft.util.math.*;
import net.minecraft.world.World;
import static io.github.hiroaaaa.ballsports.sport.volleyball.VolleyCourt.RULE;

public final class VolleyBuilder extends Item {
    private final boolean hall;
    private final boolean beach;
    public VolleyBuilder(boolean hall) { this(hall, false); }

    public VolleyBuilder(boolean hall, boolean beach) {
        super(new Settings().maxCount(1));
        this.hall = hall;
        this.beach = beach;
    }

    @Override
    public void appendTooltip(ItemStack stack, TooltipContext context, java.util.List<Text> tooltip,
                              net.minecraft.item.tooltip.TooltipType type) {
        tooltip.add(Text.translatable(getTranslationKey() + ".tip1").formatted(Formatting.AQUA));
        tooltip.add(Text.translatable(getTranslationKey() + ".tip2").formatted(Formatting.GRAY));
    }

    @Override
    public ActionResult useOnBlock(ItemUsageContext context) {
        // Delegate to use() so right-clicking a block or air behaves identically.
        return ActionResult.PASS;
    }

    private StructureBuilderHelper.Spec spec() {
        int halfDepth = hall ? VolleyHall.DEPTH : beach ? VolleyCourt.BEACH.halfDeckLength() : RULE.halfDeckLength();
        int halfWidth = hall ? VolleyHall.WIDTH : beach ? VolleyCourt.BEACH.halfDeckWidth() : RULE.halfDeckWidth();
        int maxY = hall ? VolleyHall.HEIGHT : 4;
        int minY = beach ? -1 : 0;
        int centerDepth = halfDepth + 1;
        return new StructureBuilderHelper.Spec(
                1, halfDepth * 2 + 1, halfWidth, minY, maxY, centerDepth, 2, 1,
                hall ? 64 : 40, hall ? 8.0 : 5.0, hall ? 2.0 : 1.2, hall ? 8.0 : 5.0,
                hall ? 0.85F : 0.75F, 1.12F, hall ? 0.75F : 0.70F, 1.25F);
    }

    @Override
    public TypedActionResult<ItemStack> use(World world, PlayerEntity player, Hand hand) {
        int halfDepth = hall ? VolleyHall.DEPTH : beach ? VolleyCourt.BEACH.halfDeckLength() : RULE.halfDeckLength();
        return StructureBuilderHelper.handleUse(
                this, world, player, hand, spec(),
                Text.translatable("message.ballsports.hall_out_of_bounds"),
                Text.translatable("message.ballsports.card_parlor_blocked"),
                Text.translatable(hall ? "volley.hall_built" : "volley.placed"),
                true, "volley.obstructed",
                (serverWorld, p, s, d, w, y) ->
                        s.getFluidState().isEmpty()
                                && (s.isAir() || s.isReplaceable()
                                || beach && y == -1 && (s.isOf(Blocks.SAND) || s.isOf(Blocks.GRAVEL))
                                || (hall && y == 0 || beach && y == -1) && (s.isOf(Blocks.GRASS_BLOCK)
                                || s.isOf(Blocks.DIRT) || s.isOf(Blocks.STONE) || s.isOf(Blocks.SANDSTONE))),
                (serverWorld, user, base, forward, right) -> {
                    BlockPos center = base.offset(forward, halfDepth + 1);
                    return place(serverWorld, user, center, forward, hall, beach);
                },
                hall ? "build_hall" : null);
    }

    public static boolean place(World world, PlayerEntity player, BlockPos center, Direction f, boolean hall) {
        return place(world,player,center,f,hall,false);
    }

    public static boolean place(World world, PlayerEntity player, BlockPos center, Direction f, boolean hall, boolean beach) {
        if (hall && beach) return false;
        Direction r = f.rotateYClockwise();
        boolean x = f.getAxis() == Direction.Axis.X;
        int depth = hall ? VolleyHall.DEPTH : beach ? VolleyCourt.BEACH.halfDeckLength() : RULE.halfDeckLength();
        int width = hall ? VolleyHall.WIDTH : beach ? VolleyCourt.BEACH.halfDeckWidth() : RULE.halfDeckWidth();
        int height = hall ? VolleyHall.HEIGHT : 4;
        for (int u = -depth; u <= depth; u++) for (int w = -width; w <= width; w++) {
            BlockPos floor = center.offset(f,u).offset(r,w);
            for (int y = beach ? -1 : 0; y <= height; y++) {
                BlockPos p = floor.up(y);
                BlockState s = world.getBlockState(p);
                if (!world.isInBuildLimit(p) || !world.getWorldBorder().contains(p) || player != null && !world.canPlayerModifyAt(player,p) || s.hasBlockEntity()
                        || !(s.isAir() || s.isReplaceable() || beach && y == -1 && (s.isOf(Blocks.SAND) || s.isOf(Blocks.GRAVEL))
                        || (hall && y == 0 || beach && y == -1) && (s.isOf(Blocks.GRASS_BLOCK)
                        || s.isOf(Blocks.DIRT) || s.isOf(Blocks.STONE) || s.isOf(Blocks.SANDSTONE)))
                        || s.getHardness(world,p) < 0 || !s.getFluidState().isEmpty()) {
                    if (player != null) player.sendMessage(Text.translatable("volley.obstructed",p.toShortString()),true);
                    return false;
                }
            }
        }
        VolleyCourt.place(world,center,x,beach ? VolleyCourt.BEACH : RULE);
        if (!hall) {
            if (player != null && player.getBlockY() == center.getY()
                    && world.getBlockState(player.getBlockPos()).isOf(beach ? ModBlocks.BEACH_BASE : ModBlocks.VOLLEY_FLOOR))
                player.requestTeleport(player.getX(),center.getY()+1.02,player.getZ());
            return true;
        }
        for (int i = -depth; i <= depth; i++) for (int j = -width; j <= width; j++) {
            int u = Math.abs(i), w = Math.abs(j);
            BlockPos p = center.offset(f,i).offset(r,j);
            if (u > RULE.halfDeckLength() || w > RULE.halfDeckWidth())
                world.setBlockState(p,ModBlocks.VOLLEY_WOOD.getDefaultState());
        }
        VolleyHall.build((u,w,y,part) -> {
            Direction outward = w<0 ? r.getOpposite() : r;
            BlockState state = material(part,outward);
            world.setBlockState(center.offset(f,u).offset(r,w).up(y),state);
        });
        BlockPos board = center.offset(r,8).up(2);
        world.setBlockState(board,ModBlocks.SCOREBOARD.getDefaultState().with(ScoreboardBlock.FACING,r.getOpposite()));
        if (world.getBlockEntity(board) instanceof ScoreboardBlockEntity)
            ((ScoreboardBlockEntity)world.getBlockEntity(board)).configureForVolleyball();
        return true;
    }

    private static BlockState material(VolleyHall.Part part, Direction outward) {
        Block block;
        switch (part) {
            case PAD: block = Blocks.BLUE_CONCRETE; break;
            case PANEL: block = Blocks.OAK_PLANKS; break;
            case FRAME: block = Blocks.STRIPPED_SPRUCE_LOG; break;
            case WINDOW: block = Blocks.GLASS; break;
            case WALL: block = Blocks.SMOOTH_QUARTZ; break;
            case ROOF: block = Blocks.DEEPSLATE_TILES; break;
            case BEAM: block = Blocks.DARK_OAK_PLANKS; break;
            case STEEL: block = Blocks.LIGHT_GRAY_CONCRETE; break;
            case CHAIN: block = Blocks.CHAIN; break;
            case LAMP: return Blocks.LANTERN.getDefaultState().with(LanternBlock.HANGING,true);
            case SEAT: block = Blocks.BIRCH_STAIRS; break;
            case STEP: block = Blocks.STONE_BRICK_STAIRS; break;
            case RAIL: block = Blocks.IRON_BARS; break;
            case PLATFORM: block = Blocks.SMOOTH_QUARTZ; break;
            case CHAIR: block = Blocks.CRIMSON_STAIRS; break;
            case BENCH: block = Blocks.SPRUCE_STAIRS; break;
            case MARK: block = outward == Direction.NORTH || outward == Direction.EAST
                    ? Blocks.LIGHT_BLUE_CARPET : Blocks.ORANGE_CARPET; break;
            case TACTICS: block = Blocks.TARGET; break;
            case CART: block = Blocks.CAULDRON; break;
            case BALL: block = Blocks.YELLOW_STAINED_GLASS; break;
            case BACKING: block = Blocks.BLACK_CONCRETE; break;
            default: throw new AssertionError(part);
        }
        if (block instanceof StairsBlock) return block.getDefaultState().with(StairsBlock.FACING,outward);
        return block.getDefaultState();
    }
}
