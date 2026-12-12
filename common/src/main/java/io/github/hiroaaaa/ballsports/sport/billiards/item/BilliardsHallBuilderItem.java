package io.github.hiroaaaa.ballsports.sport.billiards.item;

import io.github.hiroaaaa.ballsports.core.match.ScoreboardBlock;
import io.github.hiroaaaa.ballsports.core.match.ScoreboardBlockEntity;
import io.github.hiroaaaa.ballsports.core.util.HallPlacement;
import io.github.hiroaaaa.ballsports.core.registry.ModBlocks;
import io.github.hiroaaaa.ballsports.sport.billiards.block.BilliardsTableBlock;
import net.minecraft.block.BarrelBlock;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.DoorBlock;
import net.minecraft.block.LanternBlock;
import net.minecraft.block.PillarBlock;
import net.minecraft.block.SlabBlock;
import net.minecraft.block.StairsBlock;
import net.minecraft.block.entity.BlockEntity;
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
 * Quick-builder scroll generating a 17x13x7 indoor Billiards Hall with timber trusses,
 * overhead table lanterns, lounge seating, cue barrels, and generous clearance for 5x3 or 7x5 Snooker tables.
 */
public class BilliardsHallBuilderItem extends Item {

	public static final int WIDTH = 17;
	public static final int DEPTH = 13;
	public static final int HEIGHT = 7;
	private static final int HALF_WIDTH = 8;
	private static final int CENTER_DEPTH = 7;

	public BilliardsHallBuilderItem(Settings settings) {
		super(settings);
	}

	@Override
	public void appendTooltip(ItemStack stack, TooltipContext context, List<Text> tooltip, TooltipType type) {
		tooltip.add(Text.translatable("item.ballsports.billiards_hall_builder.tip1").formatted(Formatting.AQUA));
		tooltip.add(Text.translatable("item.ballsports.billiards_hall_builder.tip2").formatted(Formatting.GRAY));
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
						user.sendMessage(Text.translatable("message.ballsports.billiards_hall_out_of_bounds")
								.formatted(Formatting.RED), true);
						return TypedActionResult.fail(stack);
					}
					if (serverWorld.getBlockState(p).getHardness(serverWorld, p) < 0.0F) {
						user.sendMessage(Text.translatable("message.ballsports.billiards_hall_blocked")
								.formatted(Formatting.RED), true);
						return TypedActionResult.fail(stack);
					}
				}
			}
		}

		buildHall(serverWorld, base, forward, right);

		serverWorld.playSound(null, user.getX(), user.getY(), user.getZ(),
				SoundEvents.BLOCK_ANVIL_USE, SoundCategory.BLOCKS, 0.75F, 1.12F);
		serverWorld.playSound(null, user.getX(), user.getY(), user.getZ(),
				SoundEvents.ENTITY_PLAYER_LEVELUP, SoundCategory.PLAYERS, 0.70F, 1.25F);

		BlockPos center = offset(base, forward, right, CENTER_DEPTH, 0, 2);
		serverWorld.spawnParticles(ParticleTypes.HAPPY_VILLAGER,
				center.getX() + 0.5, center.getY() + 0.5, center.getZ() + 0.5,
				40, 4.5, 1.5, 4.0, 0.05);

		if (user instanceof ServerPlayerEntity) {
			user.sendMessage(Text.translatable("message.ballsports.billiards_hall_built")
					.formatted(Formatting.GREEN), true);
		}
		if (!user.getAbilities().creativeMode) {
			stack.decrement(1);
		}
		user.getItemCooldownManager().set(this, 20);
		return TypedActionResult.success(stack);
	}

	private static void buildHall(ServerWorld world, BlockPos base, Direction forward, Direction right) {
		HallPlacement placement = new HallPlacement(world, Block.NOTIFY_ALL);
		BlockState darkOakLogV = Blocks.DARK_OAK_LOG.getDefaultState().with(PillarBlock.AXIS, Direction.Axis.Y);
		BlockState darkOakLogF = Blocks.DARK_OAK_LOG.getDefaultState().with(PillarBlock.AXIS, forward.getAxis());
		BlockState darkOakLogR = Blocks.DARK_OAK_LOG.getDefaultState().with(PillarBlock.AXIS, right.getAxis());
		BlockState windowPane = Blocks.LIGHT_GRAY_STAINED_GLASS_PANE.getDefaultState();
		BlockState stoneBricks = Blocks.STONE_BRICKS.getDefaultState();
		BlockState darkPlanks = Blocks.DARK_OAK_PLANKS.getDefaultState();
		BlockState sprucePlanks = Blocks.SPRUCE_PLANKS.getDefaultState();

		// 1. Foundation, floor, central 9x7 framed carpet, and interior clear volume
		for (int d = 1; d <= DEPTH; d++) {
			for (int w = -HALF_WIDTH; w <= HALF_WIDTH; w++) {
				placement.set(offset(base, forward, right, d, w, -1), stoneBricks);

				BlockState floorState;
				boolean isWallBase = (d == DEPTH || Math.abs(w) == HALF_WIDTH || (d == 2 && w != -1 && w != 0));
				if (d == 1 || isWallBase) {
					floorState = stoneBricks;
				} else if (d == 2) {
					floorState = Blocks.POLISHED_ANDESITE.getDefaultState();
				} else if (d >= 5 && d <= 9 && Math.abs(w) <= 3) {
					floorState = Blocks.GREEN_WOOL.getDefaultState();
				} else if (d >= 4 && d <= 10 && Math.abs(w) <= 4) {
					floorState = Blocks.RED_WOOL.getDefaultState();
				} else {
					floorState = sprucePlanks;
				}
				placement.set(offset(base, forward, right, d, w, 0), floorState);

				for (int y = 1; y <= HEIGHT; y++) {
					placement.set(offset(base, forward, right, d, w, y), Blocks.AIR.getDefaultState());
				}
			}
		}

		// 2. Front porch pillars, beam, and lanterns (d = 1)
		for (int y = 1; y <= 3; y++) {
			placement.set(offset(base, forward, right, 1, -HALF_WIDTH, y), darkOakLogV);
			placement.set(offset(base, forward, right, 1, HALF_WIDTH, y), darkOakLogV);
		}
		for (int w = -(HALF_WIDTH - 1); w <= HALF_WIDTH - 1; w++) {
			placement.set(offset(base, forward, right, 1, w, 4), darkOakLogR);
		}
		BlockState hangingLantern = Blocks.LANTERN.getDefaultState().with(LanternBlock.HANGING, true);
		placement.set(offset(base, forward, right, 1, -2, 3), hangingLantern);
		placement.set(offset(base, forward, right, 1, 1, 3), hangingLantern);

		// 3. Front entrance wall (d = 2)
		for (int w = -HALF_WIDTH; w <= HALF_WIDTH; w++) {
			boolean isPillar = Math.abs(w) == HALF_WIDTH || Math.abs(w) == 4 || w == -2 || w == 1;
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
			} else {
				placement.set(offset(base, forward, right, 2, w, 1), darkPlanks);
				placement.set(offset(base, forward, right, 2, w, 2), windowPane);
				placement.set(offset(base, forward, right, 2, w, 3), windowPane);
			}
		}

		// 4. Side walls (|w| = 8, d = 3..13)
		for (int d = 3; d <= DEPTH; d++) {
			boolean isSidePillar = (d == 5 || d == 9 || d == DEPTH);
			for (int side = -1; side <= 1; side += 2) {
				int w = side * HALF_WIDTH;
				if (isSidePillar) {
					for (int y = 1; y <= 3; y++) {
						placement.set(offset(base, forward, right, d, w, y), darkOakLogV);
					}
				} else {
					placement.set(offset(base, forward, right, d, w, 1), darkPlanks);
					placement.set(offset(base, forward, right, d, w, 2), windowPane);
					placement.set(offset(base, forward, right, d, w, 3), darkOakLogF);
				}
			}
		}

		// 5. Back wall (d = 13, w = -7..7)
		for (int w = -(HALF_WIDTH - 1); w <= HALF_WIDTH - 1; w++) {
			boolean isBackPillar = (Math.abs(w) == 4);
			if (isBackPillar) {
				for (int y = 1; y <= 3; y++) {
					placement.set(offset(base, forward, right, DEPTH, w, y), darkOakLogV);
				}
			} else if (Math.abs(w) <= 1) {
				placement.set(offset(base, forward, right, DEPTH, w, 1), darkPlanks);
				placement.set(offset(base, forward, right, DEPTH, w, 2), Blocks.STRIPPED_DARK_OAK_LOG.getDefaultState()
						.with(PillarBlock.AXIS, right.getAxis()));
				placement.set(offset(base, forward, right, DEPTH, w, 3), darkOakLogR);
			} else {
				placement.set(offset(base, forward, right, DEPTH, w, 1), darkPlanks);
				placement.set(offset(base, forward, right, DEPTH, w, 2), windowPane);
				placement.set(offset(base, forward, right, DEPTH, w, 3), windowPane);
			}
		}

		// 6. Gabled roof (d = 1..13, w = -8..8, y = 4..7)
		for (int d = 1; d <= DEPTH; d++) {
			boolean isGableWall = (d == 2 || d == DEPTH);
			for (int w = -HALF_WIDTH; w <= HALF_WIDTH; w++) {
				int aw = Math.abs(w);
				if (isGableWall && aw <= 7) {
					placement.set(offset(base, forward, right, d, w, 4), (aw <= 6) ? sprucePlanks : darkOakLogR);
					if (aw <= 5) {
						placement.set(offset(base, forward, right, d, w, 5), sprucePlanks);
					}
					if (aw <= 2) {
						placement.set(offset(base, forward, right, d, w, 6), sprucePlanks);
					}
				}

				Direction stairFacing = (w < 0) ? right : right.getOpposite();
				if (aw == 8) {
					placement.set(offset(base, forward, right, d, w, 4),
							Blocks.DARK_OAK_STAIRS.getDefaultState().with(StairsBlock.FACING, stairFacing));
				} else if (aw == 7) {
					placement.set(offset(base, forward, right, d, w, 5),
							Blocks.DARK_OAK_SLAB.getDefaultState().with(SlabBlock.TYPE, SlabType.BOTTOM));
				} else if (aw == 6) {
					placement.set(offset(base, forward, right, d, w, 5),
							Blocks.DARK_OAK_STAIRS.getDefaultState().with(StairsBlock.FACING, stairFacing));
				} else if (aw == 5) {
					placement.set(offset(base, forward, right, d, w, 6),
							Blocks.DARK_OAK_SLAB.getDefaultState().with(SlabBlock.TYPE, SlabType.BOTTOM));
				} else if (aw == 4) {
					placement.set(offset(base, forward, right, d, w, 6),
							Blocks.DARK_OAK_SLAB.getDefaultState().with(SlabBlock.TYPE, SlabType.TOP));
				} else if (aw == 3) {
					placement.set(offset(base, forward, right, d, w, 6),
							Blocks.DARK_OAK_STAIRS.getDefaultState().with(StairsBlock.FACING, stairFacing));
				} else if (aw == 2 || aw == 1) {
					placement.set(offset(base, forward, right, d, w, 7),
							Blocks.DARK_OAK_SLAB.getDefaultState().with(SlabBlock.TYPE, SlabType.BOTTOM));
				} else {
					placement.set(offset(base, forward, right, d, 0, 7),
							Blocks.DEEPSLATE_TILE_SLAB.getDefaultState().with(SlabBlock.TYPE, SlabType.TOP));
				}
			}
		}

		// 7. Timber trusses & 3 overhead table lanterns + 4 corner lanterns
		int[] beamDepths = new int[]{4, CENTER_DEPTH, 10};
		for (int i = 0; i < beamDepths.length; i++) {
			int beamD = beamDepths[i];
			for (int bw = -6; bw <= 6; bw++) {
				placement.set(offset(base, forward, right, beamD, bw, 5), darkOakLogR);
			}
		}
		for (int tw = -3; tw <= 3; tw += 3) {
			placement.set(offset(base, forward, right, CENTER_DEPTH, tw, 4), hangingLantern);
		}
		for (int ld = 4; ld <= 10; ld += 6) {
			for (int lw = -5; lw <= 5; lw += 10) {
				placement.set(offset(base, forward, right, ld, lw, 4), hangingLantern);
			}
		}

		// 8. Corner furnishings tucked cleanly along back corners leaving ample walk space
		BlockState barrelUp = Blocks.BARREL.getDefaultState().with(BarrelBlock.FACING, Direction.UP);
		placement.set(offset(base, forward, right, 12, -7, 1), Blocks.BOOKSHELF.getDefaultState());
		placement.set(offset(base, forward, right, 12, -7, 2), Blocks.BOOKSHELF.getDefaultState());
		placement.set(offset(base, forward, right, 12, -7, 3), Blocks.POTTED_BAMBOO.getDefaultState());
		placement.set(offset(base, forward, right, 12, -6, 1), barrelUp);
		placement.set(offset(base, forward, right, 12, -6, 2), Blocks.FLOWER_POT.getDefaultState());

		placement.set(offset(base, forward, right, 12, 7, 1), Blocks.BOOKSHELF.getDefaultState());
		placement.set(offset(base, forward, right, 12, 7, 2), Blocks.BOOKSHELF.getDefaultState());
		placement.set(offset(base, forward, right, 12, 7, 3), Blocks.POTTED_RED_TULIP.getDefaultState());
		placement.set(offset(base, forward, right, 12, 6, 1), barrelUp);
		placement.set(offset(base, forward, right, 12, 6, 2), Blocks.LANTERN.getDefaultState().with(LanternBlock.HANGING, false));

		// Side spectator benches along walls (|w| = 7)
		for (int bd = 6; bd <= 8; bd++) {
			placement.set(offset(base, forward, right, bd, -7, 1),
					Blocks.OAK_STAIRS.getDefaultState().with(StairsBlock.FACING, right.getOpposite()));
			placement.set(offset(base, forward, right, bd, 7, 1),
					Blocks.OAK_STAIRS.getDefaultState().with(StairsBlock.FACING, right));
		}

		// 9. Central Billiards Table (long axis aligned along hall width)
		if (ModBlocks.BILLIARDS_TABLE != null) {
			BlockPos tableCenter = offset(base, forward, right, CENTER_DEPTH, 0, 1);
			BlockState tableState = ModBlocks.BILLIARDS_TABLE.getDefaultState()
					.with(BilliardsTableBlock.FACING, right);
			placement.set(tableCenter, tableState);
			BilliardsTableBlock.placeSurroundingParts(world, tableCenter, tableState);
		}

		BlockPos boardStand = offset(base, forward, right, CENTER_DEPTH + 2, HALF_WIDTH - 1, 1);
		placement.set(boardStand, darkPlanks);
		BlockPos boardPos = boardStand.up();
		placement.set(boardPos, ModBlocks.SCOREBOARD.getDefaultState()
				.with(ScoreboardBlock.FACING, right.getOpposite()));
		BlockEntity board = world.getBlockEntity(boardPos);
		if (board instanceof ScoreboardBlockEntity) {
			((ScoreboardBlockEntity) board).configureForBilliards();
		}
		placement.finish();
	}

	private static BlockPos offset(BlockPos base, Direction forward, Direction right,
								   int forwardSteps, int rightSteps, int upSteps) {
		return base.offset(forward, forwardSteps).offset(right, rightSteps).up(upSteps);
	}
}
