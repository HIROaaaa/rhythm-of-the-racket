package io.github.hiroaaaa.ballsports.whacamole.item;

import io.github.hiroaaaa.ballsports.core.util.LoadedBlocks;
import io.github.hiroaaaa.ballsports.core.util.StructureBuilderHelper;
import io.github.hiroaaaa.ballsports.whacamole.WhacAMole;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.entity.BarrelBlockEntity;
import net.minecraft.block.entity.SignBlockEntity;
import net.minecraft.block.entity.SignText;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.ItemUsageContext;
import net.minecraft.item.tooltip.TooltipType;
import net.minecraft.state.property.Properties;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.DyeColor;
import net.minecraft.util.Formatting;
import net.minecraft.util.Hand;
import net.minecraft.util.TypedActionResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.World;

import java.util.List;

/**
 * One-click Carnival Whac-A-Mole Stall builder (7x6x5).
 * Reuses StructureBuilderHelper two-step anti-misclick:
 * normal right-click previews the 3D X-ray wireframe, Shift+right-click builds
 * (overwriting terrain while skipping unbreakable bedrock).
 */
public class WhacAMoleStallBuilderItem extends Item {
    private static final StructureBuilderHelper.Spec SPEC = new StructureBuilderHelper.Spec(
            1, 6, 3, 0, 5, 3, 2, 1,
            32, 3.0, 1.5, 3.0, 0.72F, 1.15F, 0.65F, 1.30F);

    public WhacAMoleStallBuilderItem(Settings settings) {
        super(settings);
    }

    @Override
    public void appendTooltip(ItemStack stack, TooltipContext context, List<Text> tooltip, TooltipType type) {
        tooltip.add(Text.translatable("item.ballsports.whac_stall_builder.tip1").formatted(Formatting.GOLD));
        tooltip.add(Text.translatable("item.ballsports.whac_stall_builder.tip2").formatted(Formatting.GRAY));
    }

    @Override
    public ActionResult useOnBlock(ItemUsageContext ctx) {
        return ActionResult.PASS;
    }

    @Override
    public TypedActionResult<ItemStack> use(World world, PlayerEntity user, Hand hand) {
        return StructureBuilderHelper.handleUse(
                this, world, user, hand, SPEC,
                Text.translatable("message.ballsports.whac_stall_out_of_bounds"),
                Text.translatable("message.ballsports.whac_stall_blocked"),
                Text.translatable("message.ballsports.whac_stall_built"),
                false, null, null,
                (sw, u, base, f, r) -> buildStall(sw, base, f, r),
                null);
    }

    private static boolean buildStall(World world, BlockPos base, Direction f, Direction r) {
        Direction frontFace = f.getOpposite();
        for (int d = 1; d <= 6; d++) {
            for (int w = -3; w <= 3; w++) {
                // Ground floor (y=0): checkered warm carnival wood & red carpet trim
                BlockPos floorPos = StructureBuilderHelper.offset(base, f, r, d, w, 0);
                BlockState floorState = ((d + w) & 1) == 0
                        ? Blocks.SPRUCE_PLANKS.getDefaultState()
                        : Blocks.SMOOTH_QUARTZ.getDefaultState();
                if (w == -3 || w == 3 || d == 1 || d == 6) {
                    floorState = Blocks.DARK_OAK_PLANKS.getDefaultState();
                }
                StructureBuilderHelper.setBlockIfBreakable(world, floorPos, floorState, Block.NOTIFY_ALL);

                // Clear interior volume (y=1..5)
                for (int y = 1; y <= 5; y++) {
                    BlockPos p = StructureBuilderHelper.offset(base, f, r, d, w, y);
                    BlockState placed = null;

                    // Corner & mid dark oak pillars
                    if ((w == -3 || w == 3) && (d == 1 || d == 6) && y <= 4) {
                        placed = Blocks.DARK_OAK_LOG.getDefaultState();
                    } else if (d == 6 && y <= 4) {
                        // Back wall with festive red & cream vertical carnival stripes
                        placed = (Math.abs(w) % 2 == 0)
                                ? Blocks.RED_TERRACOTTA.getDefaultState()
                                : Blocks.WHITE_TERRACOTTA.getDefaultState();
                        if (y == 3 && (w == -2 || w == 0 || w == 2)) {
                            placed = Blocks.GLOWSTONE.getDefaultState();
                        }
                    } else if ((w == -3 || w == 3) && d >= 2 && d <= 5 && y == 1) {
                        // Side counter railing
                        placed = Blocks.SPRUCE_FENCE.getDefaultState();
                    } else if (d == 1 && y == 4) {
                        // Front red-and-white awning overhang lip
                        placed = ((w + 3) % 2 == 0)
                                ? Blocks.RED_WOOL.getDefaultState()
                                : Blocks.WHITE_WOOL.getDefaultState();
                    } else if (d >= 2 && d <= 6 && y == 5) {
                        // Striped carnival roof canopy
                        placed = ((w + 3) % 2 == 0)
                                ? Blocks.RED_WOOL.getDefaultState()
                                : Blocks.WHITE_WOOL.getDefaultState();
                    } else if (d == 1 && y == 3 && (w == -2 || w == 2)) {
                        // Hanging string lights
                        placed = Blocks.LANTERN.getDefaultState().with(Properties.HANGING, true);
                    } else if (d == 2 && y == 4 && w == 0) {
                        placed = Blocks.LANTERN.getDefaultState().with(Properties.HANGING, true);
                    } else if (d == 4 && y == 1 && (w == -1 || w == 1)) {
                        // Dual side-by-side PK Whac-A-Mole machines!
                        placed = WhacAMole.MACHINE.getDefaultState().with(Properties.HORIZONTAL_FACING, frontFace);
                    } else if (d == 4 && y == 1 && w == 0) {
                        // Center hammer supply barrel
                        placed = Blocks.BARREL.getDefaultState().with(Properties.FACING, frontFace);
                    } else if (d == 5 && y == 1 && (w == -2 || w == 2)) {
                        placed = Blocks.HAY_BLOCK.getDefaultState();
                    }

                    if (placed != null) {
                        StructureBuilderHelper.setBlockIfBreakable(world, p, placed, Block.NOTIFY_ALL);
                    } else if (!world.isAir(p)) {
                        StructureBuilderHelper.setBlockIfBreakable(world, p, Blocks.AIR.getDefaultState(), Block.NOTIFY_ALL);
                    }
                }
            }
        }

        // Fill supply barrel with 2 red hammers + 1 gold hammer so players can jump right in!
        BlockPos barrelPos = StructureBuilderHelper.offset(base, f, r, 4, 0, 1);
        if (LoadedBlocks.entity(world, barrelPos) instanceof BarrelBlockEntity) {
            BarrelBlockEntity barrel = (BarrelBlockEntity) LoadedBlocks.entity(world, barrelPos);
            barrel.setStack(0, new ItemStack(WhacAMole.HAMMER_RED));
            barrel.setStack(1, new ItemStack(WhacAMole.HAMMER_RED));
            barrel.setStack(2, new ItemStack(WhacAMole.HAMMER_GOLD));
            barrel.markDirty();
        }

        // Glowing carnival marquee sign at front fascia
        BlockPos signPos = StructureBuilderHelper.offset(base, f, r, 1, 0, 4);
        BlockPos mountBehind = StructureBuilderHelper.offset(base, f, r, 2, 0, 4);
        StructureBuilderHelper.setBlockIfBreakable(world, mountBehind, Blocks.DARK_OAK_PLANKS.getDefaultState(), Block.NOTIFY_ALL);
        StructureBuilderHelper.setBlockIfBreakable(world, signPos,
                Blocks.DARK_OAK_WALL_SIGN.getDefaultState().with(Properties.HORIZONTAL_FACING, frontFace),
                Block.NOTIFY_ALL);
        if (LoadedBlocks.entity(world, signPos) instanceof SignBlockEntity) {
            SignText text = new SignText()
                    .withColor(DyeColor.YELLOW)
                    .withGlowing(true)
                    .withMessage(1, Text.literal("★ WHAC-A-MOLE ★"))
                    .withMessage(2, Text.literal("1P · 2P · PK"));
            ((SignBlockEntity) LoadedBlocks.entity(world, signPos)).setText(text, true);
        }
        return true;
    }
}
