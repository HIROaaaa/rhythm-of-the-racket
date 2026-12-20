package io.github.hiroaaaa.ballsports.card;

import io.github.hiroaaaa.ballsports.core.util.HallPlacement;
import io.github.hiroaaaa.ballsports.core.util.StructureBuilderHelper;
import io.github.hiroaaaa.ballsports.core.registry.ModBlocks;
import net.minecraft.block.BarrelBlock;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.LanternBlock;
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

public class CardParlorBuilderItem extends Item {

    private static final int HALF_WIDTH = 7;
    private static final int DEPTH = 15;
    private static final int HEIGHT = 7;
    private static final int CENTER_DEPTH = 8;
    private static final StructureBuilderHelper.Spec SPEC = new StructureBuilderHelper.Spec(
            1, DEPTH, HALF_WIDTH, -1, HEIGHT, CENTER_DEPTH, 2, 1,
            40, 4.0, 1.5, 4.0, 0.75F, 1.15F, 0.70F, 1.28F);

    public CardParlorBuilderItem(Settings settings) {
        super(settings);
    }

    @Override
    public void appendTooltip(ItemStack stack, TooltipContext context, List<Text> tooltip, TooltipType type) {
        tooltip.add(Text.translatable("item.ballsports.card_parlor.tip1").formatted(Formatting.AQUA));
        tooltip.add(Text.translatable("item.ballsports.card_parlor.tip2").formatted(Formatting.GRAY));
    }

    @Override
    public TypedActionResult<ItemStack> use(World world, PlayerEntity user, Hand hand) {
        return StructureBuilderHelper.handleUse(
                this, world, user, hand, SPEC,
                Text.translatable("message.ballsports.card_parlor_out_of_bounds"),
                Text.translatable("message.ballsports.card_parlor_blocked"),
                Text.translatable("message.ballsports.card_parlor_built"),
                false, null, null,
                (serverWorld, player, base, forward, right) -> {
                    buildParlor(serverWorld, base, forward, right);
                    return true;
                },
                null);
    }

    private static void buildParlor(ServerWorld world, BlockPos base, Direction forward, Direction right) {

        HallPlacement hall = new HallPlacement(world, Block.NOTIFY_ALL);
        for (int d = 1; d <= DEPTH; d++) {
            for (int w = -7; w <= 7; w++) {
                BlockPos p = offset(base, forward, right, d, w, 0);
                int x = Math.abs(w), z = Math.abs(d - 8), ring = Math.max(x, z);
                hall.set(p.down(), Blocks.STONE_BRICKS.getDefaultState());
                Block floor = ring == 7 ? Blocks.POLISHED_ANDESITE : ring == 4 ? Blocks.RED_WOOL
                        : ring == 3 && (x+z)%2 == 0 ? Blocks.YELLOW_WOOL : ring <= 3 ? Blocks.CYAN_WOOL : Blocks.SPRUCE_PLANKS;
                hall.set(p, floor.getDefaultState());
                boolean post = ring == 7 && (x == 7 ? z % 4 == 3 : x % 4 == 3);
                for (int h = 1; h <= 5; h++) {
                    Block wall = Blocks.AIR;
                    if (ring == 7) {
                        if (post || h == 5) wall = Blocks.DARK_OAK_LOG;
                        else if (d == 1 && x <= 1 && h <= 3) wall = Blocks.AIR;
                        else if (h == 1 || h == 4) wall = Blocks.DARK_OAK_PLANKS;
                        else wall = Blocks.ORANGE_STAINED_GLASS_PANE;
                    } else if (h == 5 && (x == 3 || z == 3)) wall = Blocks.DARK_OAK_PLANKS;
                    hall.set(p.up(h), wall.getDefaultState());
                }
                hall.set(p.up(6), (ring == 7 ? Blocks.DEEPSLATE_TILES : Blocks.SPRUCE_PLANKS).getDefaultState());
                hall.set(p.up(7), ring == 6 || ring == 2 ? Blocks.DEEPSLATE_TILE_SLAB.getDefaultState()
                        : ring < 6 ? Blocks.DEEPSLATE_TILES.getDefaultState() : Blocks.AIR.getDefaultState());
                if (x == 3 && z == 3 || x == 6 && z == 3) {
                    hall.set(p.up(4), Blocks.LANTERN.getDefaultState().with(LanternBlock.HANGING, true));
                }
                if (d == 14 && x <= 4 || x == 6 && z == 5) {
                    hall.set(p.up(), Blocks.BARREL.getDefaultState().with(BarrelBlock.FACING, forward.getOpposite()));
                    hall.set(p.up(2), (x % 2 == 0 ? Blocks.POTTED_FERN : Blocks.LANTERN).getDefaultState());
                }
                if (x == 6 && z <= 2) {
                    hall.set(p.up(), Blocks.DARK_OAK_STAIRS.getDefaultState().with(
                            net.minecraft.state.property.Properties.HORIZONTAL_FACING, w>0?right:right.getOpposite()));
                }
                if (x == 5 && z <= 1) hall.set(p.up(), Blocks.SPRUCE_SLAB.getDefaultState());
                if (d == 14 && x >= 2 && x <= 4) {
                    hall.set(p.up(), Blocks.BOOKSHELF.getDefaultState());
                    hall.set(p.up(2), Blocks.BOOKSHELF.getDefaultState());
                    hall.set(p.up(3), Blocks.CHISELED_BOOKSHELF.getDefaultState());
                }
            }
        }
        BlockPos center = offset(base, forward, right, CENTER_DEPTH, 0, 1);
        hall.set(center, ModBlocks.CARD_TABLE.getDefaultState().with(net.minecraft.state.property.Properties.HORIZONTAL_FACING, forward));
        CardTableBlock.placeParts(world, center);
        hall.finish();
    }

    private static void preview(ServerWorld world, BlockPos p) {
        world.spawnParticles(ParticleTypes.END_ROD, p.getX()+.5, p.getY()+.15, p.getZ()+.5, 1, 0, 0, 0, 0);
    }

    private static BlockPos offset(BlockPos base, Direction forward, Direction right, int d, int w, int h) {
        return base.offset(forward, d).offset(right, w).up(h);
    }
}
