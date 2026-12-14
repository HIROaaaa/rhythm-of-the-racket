package io.github.hiroaaaa.ballsports.mahjong.world;

import io.github.hiroaaaa.ballsports.core.util.HallPlacement;
import io.github.hiroaaaa.ballsports.core.registry.ModBlocks;
import net.minecraft.block.BarrelBlock;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.DoorBlock;
import net.minecraft.block.LanternBlock;
import net.minecraft.block.PillarBlock;
import net.minecraft.block.SlabBlock;
import net.minecraft.block.StairsBlock;
import net.minecraft.block.WallBannerBlock;
import net.minecraft.block.enums.DoorHinge;
import net.minecraft.block.enums.DoubleBlockHalf;
import net.minecraft.block.enums.SlabType;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.tooltip.TooltipType;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Hand;
import net.minecraft.util.TypedActionResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.World;

import java.util.List;

/**
 * 方庭牌屋建造卷轴（11×11×7）：
 * 右键在玩家前方一键生成中式木构牌屋（石砖地基、云杉木地板、5×5 红绿双色地毯、深色橡木柱梁、
 * 格栅纸窗、双扇木门与吊灯、双坡飞檐屋顶、书架盆栽茶桌软装，以及中央可直接开局的 3×3 自动麻将桌）。
 */
public class MahjongParlorBuilderItem extends Item {

    private static final int HALF_WIDTH = 5;
    private static final int DEPTH = 11;
    private static final int HEIGHT = 7;
    private static final int CENTER_DEPTH = 6;

    public MahjongParlorBuilderItem(Settings settings) {
        super(settings);
    }

    @Override
    public void appendTooltip(ItemStack stack, TooltipContext context, List<Text> tooltip, TooltipType type) {
        String prefix = tooltipKeyPrefix();
        tooltip.add(Text.translatable(prefix + ".tip1").formatted(Formatting.AQUA));
        tooltip.add(Text.translatable(prefix + ".tip2").formatted(Formatting.GRAY));
    }

    protected String tooltipKeyPrefix() {
        return "item.ballsports.mahjong_parlor_builder";
    }

    protected String messageKeyPrefix() {
        return "message.ballsports.mahjong_parlor";
    }

    @Override
    public TypedActionResult<ItemStack> use(World world, PlayerEntity user, Hand hand) {
        ItemStack stack = user.getStackInHand(hand);
        if (world.isClient) {
            return TypedActionResult.success(stack);
        }
        if (!(world instanceof ServerWorld)) {
            return TypedActionResult.pass(stack);
        }

        ServerWorld serverWorld = (ServerWorld) world;
        Direction forward = user.getHorizontalFacing();
        Direction right = forward.rotateYClockwise();
        BlockPos base = user.getBlockPos().down();

        for (int d = 1; d <= DEPTH; d++) {
            for (int w = -HALF_WIDTH; w <= HALF_WIDTH; w++) {
                for (int y = -1; y <= HEIGHT; y++) {
                    BlockPos p = offset(base, forward, right, d, w, y);
                    if (!serverWorld.isInBuildLimit(p)) {
                        user.sendMessage(Text.translatable(messageKeyPrefix() + "_out_of_bounds").formatted(Formatting.RED), true);
                        return TypedActionResult.fail(stack);
                    }
                    if (serverWorld.getBlockState(p).getHardness(serverWorld, p) < 0.0F) {
                        user.sendMessage(Text.translatable(messageKeyPrefix() + "_blocked").formatted(Formatting.RED), true);
                        return TypedActionResult.fail(stack);
                    }
                }
            }
        }

        buildParlor(serverWorld, base, forward, right);

        serverWorld.playSound(null, user.getX(), user.getY(), user.getZ(),
                SoundEvents.BLOCK_ANVIL_USE, SoundCategory.BLOCKS, 0.75F, 1.15F);
        serverWorld.playSound(null, user.getX(), user.getY(), user.getZ(),
                SoundEvents.ENTITY_PLAYER_LEVELUP, SoundCategory.PLAYERS, 0.70F, 1.28F);

        BlockPos center = offset(base, forward, right, CENTER_DEPTH, 0, 2);
        serverWorld.spawnParticles(ParticleTypes.HAPPY_VILLAGER,
                center.getX() + 0.5, center.getY() + 0.5, center.getZ() + 0.5,
                40, 4.0, 1.5, 4.0, 0.05);

        if (user instanceof ServerPlayerEntity) {
            user.sendMessage(Text.translatable(messageKeyPrefix() + "_built").formatted(Formatting.GREEN), true);
        }
        if (!user.getAbilities().creativeMode) {
            stack.decrement(1);
        }
        user.getItemCooldownManager().set(this, 20);
        return TypedActionResult.success(stack);
    }

    private void buildParlor(ServerWorld world, BlockPos base, Direction forward, Direction right) {
        HallPlacement placement = new HallPlacement(world, Block.NOTIFY_ALL);
        BlockState darkOakLogV = Blocks.DARK_OAK_LOG.getDefaultState().with(PillarBlock.AXIS, Direction.Axis.Y);
        BlockState darkOakLogF = Blocks.DARK_OAK_LOG.getDefaultState().with(PillarBlock.AXIS, forward.getAxis());
        BlockState darkOakLogR = Blocks.DARK_OAK_LOG.getDefaultState().with(PillarBlock.AXIS, right.getAxis());
        BlockState paperWindow = Blocks.WHITE_STAINED_GLASS_PANE.getDefaultState();
        BlockState stoneBricks = Blocks.STONE_BRICKS.getDefaultState();
        BlockState darkPlanks = Blocks.DARK_OAK_PLANKS.getDefaultState();
        BlockState calcite = Blocks.CALCITE.getDefaultState();

        // 1. 地基、室内木地板、5x5 双色嵌地毯与清空室内空间
        for (int d = 1; d <= DEPTH; d++) {
            for (int w = -HALF_WIDTH; w <= HALF_WIDTH; w++) {
                placement.set(offset(base, forward, right, d, w, -1), stoneBricks);

                BlockState floorState;
                boolean isWallBase = (d == DEPTH || Math.abs(w) == HALF_WIDTH || (d == 2 && w != -1 && w != 0));
                if (d == 1 || isWallBase) {
                    floorState = stoneBricks;
                } else if (d == 2) {
                    floorState = Blocks.POLISHED_ANDESITE.getDefaultState();
                } else if (d >= 5 && d <= 7 && Math.abs(w) <= 1) {
                    floorState = Blocks.GREEN_WOOL.getDefaultState();
                } else if (d >= 4 && d <= 8 && Math.abs(w) <= 2) {
                    floorState = Blocks.RED_WOOL.getDefaultState();
                } else {
                    floorState = Blocks.SPRUCE_PLANKS.getDefaultState();
                }
                placement.set(offset(base, forward, right, d, w, 0), floorState);

                for (int y = 1; y <= HEIGHT; y++) {
                    placement.set(offset(base, forward, right, d, w, y), Blocks.AIR.getDefaultState());
                }
            }
        }

        // 2. 前廊柱与门廊横梁（d = 1）
        for (int y = 1; y <= 3; y++) {
            placement.set(offset(base, forward, right, 1, -HALF_WIDTH, y), darkOakLogV);
            placement.set(offset(base, forward, right, 1, HALF_WIDTH, y), darkOakLogV);
        }
        for (int w = -4; w <= 4; w++) {
            placement.set(offset(base, forward, right, 1, w, 4), darkOakLogR);
        }
        placement.set(offset(base, forward, right, 1, -2, 3), Blocks.LANTERN.getDefaultState().with(LanternBlock.HANGING, true));
        placement.set(offset(base, forward, right, 1, 1, 3), Blocks.LANTERN.getDefaultState().with(LanternBlock.HANGING, true));

        // 3. 正门墙体（d = 2）：双扇木门 + 格栅纸窗 + 门旁迎客红幡
        for (int w = -HALF_WIDTH; w <= HALF_WIDTH; w++) {
            boolean isPillar = Math.abs(w) == HALF_WIDTH || w == -2 || w == 1;
            boolean isDoor = (w == -1 || w == 0);
            if (isDoor) {
                DoorHinge hinge = (w == -1) ? DoorHinge.LEFT : DoorHinge.RIGHT;
                placement.set(offset(base, forward, right, 2, w, 1), Blocks.OAK_DOOR.getDefaultState()
                        .with(DoorBlock.FACING, forward)
                        .with(DoorBlock.HALF, DoubleBlockHalf.LOWER)
                        .with(DoorBlock.HINGE, hinge));
                placement.set(offset(base, forward, right, 2, w, 2), Blocks.OAK_DOOR.getDefaultState()
                        .with(DoorBlock.FACING, forward)
                        .with(DoorBlock.HALF, DoubleBlockHalf.UPPER)
                        .with(DoorBlock.HINGE, hinge));
                placement.set(offset(base, forward, right, 2, w, 3), darkPlanks);
            } else if (isPillar) {
                for (int y = 1; y <= 3; y++) {
                    placement.set(offset(base, forward, right, 2, w, y), darkOakLogV);
                }
            } else if (w == 4) {
                placement.set(offset(base, forward, right, 2, w, 1), darkPlanks);
                placement.set(offset(base, forward, right, 2, w, 2), calcite);
                placement.set(offset(base, forward, right, 2, w, 3), darkOakLogR);
                placement.set(offset(base, forward, right, 1, w, 2),
                        Blocks.RED_WALL_BANNER.getDefaultState().with(WallBannerBlock.FACING, forward.getOpposite()));
            } else {
                placement.set(offset(base, forward, right, 2, w, 1), darkPlanks);
                placement.set(offset(base, forward, right, 2, w, 2), paperWindow);
                placement.set(offset(base, forward, right, 2, w, 3), paperWindow);
            }
        }

        // 4. 左右侧墙（|w| = 5, d = 3..11）：三段对称纸窗 + 深色橡木柱梁
        for (int d = 3; d <= DEPTH; d++) {
            boolean isSidePillar = (d == 5 || d == 8 || d == DEPTH);
            for (int side = -1; side <= 1; side += 2) {
                int w = side * HALF_WIDTH;
                if (isSidePillar) {
                    for (int y = 1; y <= 3; y++) {
                        placement.set(offset(base, forward, right, d, w, y), darkOakLogV);
                    }
                } else {
                    placement.set(offset(base, forward, right, d, w, 1), darkPlanks);
                    placement.set(offset(base, forward, right, d, w, 2), paperWindow);
                    placement.set(offset(base, forward, right, d, w, 3), darkOakLogF);
                }
            }
        }

        // 5. 后墙（d = 11, w = -4..4）：两侧纸窗 + 中央粉白照壁
        for (int w = -4; w <= 4; w++) {
            boolean isBackPillar = (Math.abs(w) == 2);
            if (isBackPillar) {
                for (int y = 1; y <= 3; y++) {
                    placement.set(offset(base, forward, right, DEPTH, w, y), darkOakLogV);
                }
            } else if (Math.abs(w) <= 1) {
                placement.set(offset(base, forward, right, DEPTH, w, 1), darkPlanks);
                placement.set(offset(base, forward, right, DEPTH, w, 2), calcite);
                placement.set(offset(base, forward, right, DEPTH, w, 3), calcite);
            } else {
                placement.set(offset(base, forward, right, DEPTH, w, 1), darkPlanks);
                placement.set(offset(base, forward, right, DEPTH, w, 2), paperWindow);
                placement.set(offset(base, forward, right, DEPTH, w, 3), paperWindow);
            }
        }

        // 6. 双坡飞檐屋顶与山墙封顶（d = 1..11, y = 4..7）
        for (int d = 1; d <= DEPTH; d++) {
            boolean isGableWall = (d == 2 || d == DEPTH);
            for (int w = -HALF_WIDTH; w <= HALF_WIDTH; w++) {
                int aw = Math.abs(w);
                if (isGableWall && aw <= 4) {
                    placement.set(offset(base, forward, right, d, w, 4), (aw <= 3) ? calcite : darkOakLogR);
                    if (aw <= 2) {
                        placement.set(offset(base, forward, right, d, w, 5), calcite);
                    }
                }

                if (aw == 5) {
                    Direction stairFacing = (w < 0) ? right : right.getOpposite();
                    placement.set(offset(base, forward, right, d, w, 4),
                            Blocks.DARK_OAK_STAIRS.getDefaultState().with(StairsBlock.FACING, stairFacing));
                } else if (aw == 4) {
                    placement.set(offset(base, forward, right, d, w, 5),
                            Blocks.DARK_OAK_SLAB.getDefaultState().with(SlabBlock.TYPE, SlabType.BOTTOM));
                } else if (aw == 3) {
                    Direction stairFacing = (w < 0) ? right : right.getOpposite();
                    placement.set(offset(base, forward, right, d, w, 5),
                            Blocks.DARK_OAK_STAIRS.getDefaultState().with(StairsBlock.FACING, stairFacing));
                } else if (aw == 2) {
                    placement.set(offset(base, forward, right, d, w, 6),
                            Blocks.DARK_OAK_SLAB.getDefaultState().with(SlabBlock.TYPE, SlabType.BOTTOM));
                } else if (aw == 1) {
                    Direction stairFacing = (w < 0) ? right : right.getOpposite();
                    placement.set(offset(base, forward, right, d, w, 6),
                            Blocks.DARK_OAK_STAIRS.getDefaultState().with(StairsBlock.FACING, stairFacing));
                } else {
                    placement.set(offset(base, forward, right, d, 0, 6), darkOakLogF);
                    placement.set(offset(base, forward, right, d, 0, 7),
                            Blocks.DEEPSLATE_TILE_SLAB.getDefaultState().with(SlabBlock.TYPE, SlabType.BOTTOM));
                }
            }
        }

        // 7. 室内木构梁架与五盏暖光吊灯（梁架实心托举，吊灯无悬空缝隙）
        BlockState hangingLantern = Blocks.LANTERN.getDefaultState().with(LanternBlock.HANGING, true);
        for (int beamD : new int[]{3, CENTER_DEPTH, 9}) {
            for (int bw = -2; bw <= 2; bw++) {
                placement.set(offset(base, forward, right, beamD, bw, 5), darkOakLogR);
            }
        }
        placement.set(offset(base, forward, right, CENTER_DEPTH, 0, 4), hangingLantern);
        for (int ld = 3; ld <= 9; ld += 6) {
            for (int lw = -2; lw <= 2; lw += 4) {
                placement.set(offset(base, forward, right, ld, lw, 4), hangingLantern);
            }
        }

        // 8. 室内四角茶水与雅集软装（书架、茶桶、竹盆栽、边桌）
        BlockState barrelUp = Blocks.BARREL.getDefaultState().with(BarrelBlock.FACING, Direction.UP);
        // 左后角：书架与翠竹
        placement.set(offset(base, forward, right, 10, -4, 1), Blocks.BOOKSHELF.getDefaultState());
        placement.set(offset(base, forward, right, 10, -4, 2), Blocks.BOOKSHELF.getDefaultState());
        placement.set(offset(base, forward, right, 10, -4, 3), Blocks.POTTED_BAMBOO.getDefaultState());
        placement.set(offset(base, forward, right, 10, -3, 1), barrelUp);
        placement.set(offset(base, forward, right, 10, -3, 2), Blocks.FLOWER_POT.getDefaultState());

        // 右后角：书架与茶水矮几
        placement.set(offset(base, forward, right, 10, 4, 1), Blocks.BOOKSHELF.getDefaultState());
        placement.set(offset(base, forward, right, 10, 4, 2), Blocks.BOOKSHELF.getDefaultState());
        placement.set(offset(base, forward, right, 10, 4, 3), Blocks.POTTED_RED_TULIP.getDefaultState());
        placement.set(offset(base, forward, right, 10, 3, 1), Blocks.DARK_OAK_FENCE.getDefaultState());
        placement.set(offset(base, forward, right, 10, 3, 2), Blocks.OAK_PRESSURE_PLATE.getDefaultState());

        // 左前与右前角：客座茶桶与盆栽
        placement.set(offset(base, forward, right, 3, -4, 1), barrelUp);
        placement.set(offset(base, forward, right, 3, -4, 2), Blocks.POTTED_BAMBOO.getDefaultState());
        placement.set(offset(base, forward, right, 3, 4, 1), barrelUp);
        placement.set(offset(base, forward, right, 3, 4, 2), Blocks.LANTERN.getDefaultState().with(LanternBlock.HANGING, false));

        // 9. 中央直接开局的 3×3 自动牌桌
        BlockPos tableCenter = offset(base, forward, right, CENTER_DEPTH, 0, 1);
        placeCenterTable(placement, world, tableCenter, forward);
        placement.finish();
    }

    protected void placeCenterTable(HallPlacement placement, ServerWorld world, BlockPos tableCenter, Direction forward) {
        placement.set(tableCenter, ModBlocks.MAHJONG_TABLE.getDefaultState());
        Block partBlock = ModBlocks.MAHJONG_TABLE_PART;
        if (partBlock != null) {
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    if (dx == 0 && dz == 0) {
                        continue;
                    }
                    BlockState partState = partBlock.getDefaultState()
                            .with(MahjongTablePartBlock.DX, dx + 1)
                            .with(MahjongTablePartBlock.DZ, dz + 1);
                    placement.set(tableCenter.add(dx, 0, dz), partState);
                }
            }
        }
    }

    private static BlockPos offset(BlockPos base, Direction forward, Direction right, int forwardSteps, int rightSteps, int upSteps) {
        return base.offset(forward, forwardSteps).offset(right, rightSteps).up(upSteps);
    }
}
