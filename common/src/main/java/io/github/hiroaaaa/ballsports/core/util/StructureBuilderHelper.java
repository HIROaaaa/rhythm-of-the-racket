package io.github.hiroaaaa.ballsports.core.util;

import net.minecraft.block.BlockState;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.Registries;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Hand;
import net.minecraft.util.Identifier;
import net.minecraft.util.TypedActionResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.World;

/**
 * Shared interaction helper matching the Card &amp; Board Game Room one-click builder standard:
 * sneak + right-click previews the footprint border with END_ROD particles,
 * normal right-click validates the whole volume (bounds, border, permissions, anti-dupe, unbreakable)
 * and builds immediately with restrained audio/particle feedback, ActionBar notice,
 * survival-only item consumption, and a 20-tick cooldown.
 */
public final class StructureBuilderHelper {

    public static final int DEFAULT_COOLDOWN_TICKS = 20;

    public enum Status {
        OK,
        OUT_OF_BOUNDS,
        NO_PERMISSION,
        BLOCKED,
        SKIP
    }

    public static final class Spec {
        public final int minDepth;
        public final int maxDepth;
        public final int halfWidth;
        public final int minY;
        public final int maxY;
        public final int centerDepth;
        public final int centerParticleY;
        public final int previewY;
        public final int particleCount;
        public final double spreadX;
        public final double spreadY;
        public final double spreadZ;
        public final float anvilVolume;
        public final float anvilPitch;
        public final float levelVolume;
        public final float levelPitch;
        public final int cooldownTicks;

        public Spec(int minDepth, int maxDepth, int halfWidth, int minY, int maxY,
                    int centerDepth, int centerParticleY, int previewY,
                    int particleCount, double spreadX, double spreadY, double spreadZ,
                    float anvilVolume, float anvilPitch, float levelVolume, float levelPitch) {
            this.minDepth = minDepth;
            this.maxDepth = maxDepth;
            this.halfWidth = halfWidth;
            this.minY = minY;
            this.maxY = maxY;
            this.centerDepth = centerDepth;
            this.centerParticleY = centerParticleY;
            this.previewY = previewY;
            this.particleCount = particleCount;
            this.spreadX = spreadX;
            this.spreadY = spreadY;
            this.spreadZ = spreadZ;
            this.anvilVolume = anvilVolume;
            this.anvilPitch = anvilPitch;
            this.levelVolume = levelVolume;
            this.levelPitch = levelPitch;
            this.cooldownTicks = DEFAULT_COOLDOWN_TICKS;
        }

        public int width() {
            return halfWidth * 2 + 1;
        }

        public int depth() {
            return maxDepth - minDepth + 1;
        }

        public int height() {
            return maxY - minY + 1;
        }
    }

    public interface BlockAllowedPredicate {
        boolean isAllowed(ServerWorld world, BlockPos pos, BlockState state, int d, int w, int y);
    }

    public interface BuildCallback {
        boolean build(ServerWorld world, PlayerEntity user, BlockPos base, Direction forward, Direction right);
    }

    private StructureBuilderHelper() {
    }

    public static BlockPos offset(BlockPos base, Direction forward, Direction right, int d, int w, int y) {
        return base.offset(forward, d).offset(right, w).up(y);
    }

    /** Pure preview-point stride helper so giant halls stay well-outlined without excessive particles. */
    public static int previewStep(int span) {
        if (span <= 20) return 1;
        if (span <= 48) return 2;
        return 4;
    }

    public static Status checkBlockFlags(boolean inBuildLimit, boolean inWorldBorder, boolean canModify,
                                         boolean hasBlockEntity, float hardness, boolean extraAllowed) {
        if (!inBuildLimit || !inWorldBorder) return Status.OUT_OF_BOUNDS;
        if (!canModify) return Status.NO_PERMISSION;
        if (hasBlockEntity || hardness < 0.0F || !extraAllowed) return Status.BLOCKED;
        return Status.OK;
    }

    public static boolean isUnbreakable(float hardness) {
        return hardness < 0.0F;
    }

    /** Overwrite mode: never fail on existing terrain or bedrock; skip unbreakable blocks only. */
    public static Status checkOverwriteFlags(boolean inBuildLimit, boolean inWorldBorder,
                                             boolean canModify, float hardness) {
        if (!inBuildLimit || !inWorldBorder) return Status.OUT_OF_BOUNDS;
        if (!canModify) return Status.NO_PERMISSION;
        if (isUnbreakable(hardness)) return Status.SKIP;
        return Status.OK;
    }

    public static boolean setBlockIfBreakable(World world, BlockPos pos, BlockState nextState, int flags) {
        if (world == null || pos == null || nextState == null || !world.isChunkLoaded(pos)) {
            return false;
        }
        if (isUnbreakable(world.getBlockState(pos).getHardness(world, pos))) {
            return false;
        }
        return world.setBlockState(pos, nextState, flags);
    }

    public static boolean shouldConsumeItem(boolean creativeMode) {
        return !creativeMode;
    }

    public static void spawnPreviewBorder(ServerWorld world, BlockPos base, Direction forward, Direction right, Spec spec) {
        int stepD = previewStep(spec.maxDepth - spec.minDepth + 1);
        int stepW = previewStep(spec.halfWidth * 2 + 1);
        for (int d = spec.minDepth; d <= spec.maxDepth; d += stepD) {
            spawnPreviewPoint(world, offset(base, forward, right, d, -spec.halfWidth, spec.previewY));
            spawnPreviewPoint(world, offset(base, forward, right, d, spec.halfWidth, spec.previewY));
        }
        spawnPreviewPoint(world, offset(base, forward, right, spec.maxDepth, -spec.halfWidth, spec.previewY));
        spawnPreviewPoint(world, offset(base, forward, right, spec.maxDepth, spec.halfWidth, spec.previewY));
        for (int w = -spec.halfWidth; w <= spec.halfWidth; w += stepW) {
            spawnPreviewPoint(world, offset(base, forward, right, spec.minDepth, w, spec.previewY));
            spawnPreviewPoint(world, offset(base, forward, right, spec.maxDepth, w, spec.previewY));
        }
        spawnPreviewPoint(world, offset(base, forward, right, spec.centerDepth, 0, spec.previewY));
    }

    private static void spawnPreviewPoint(ServerWorld world, BlockPos p) {
        world.spawnParticles(ParticleTypes.END_ROD, p.getX() + 0.5, p.getY() + 0.15, p.getZ() + 0.5, 1, 0, 0, 0, 0);
    }

    public static TypedActionResult<ItemStack> handleUse(
            Item item,
            World world,
            PlayerEntity user,
            Hand hand,
            Spec spec,
            Text outOfBoundsMsg,
            Text blockedMsg,
            Text builtMsg,
            boolean useBlockedPosArg,
            String blockedPosKey,
            BlockAllowedPredicate extraAllowed,
            BuildCallback buildCallback,
            String advancementId) {
        ItemStack stack = user.getStackInHand(hand);
        if (world.isClient) {
            return TypedActionResult.success(stack);
        }
        if (!(world instanceof ServerWorld)) {
            return TypedActionResult.pass(stack);
        }

        ServerWorld serverWorld = (ServerWorld) world;
        Identifier itemId = Registries.ITEM.getId(item);
        long nowTick = serverWorld.getTime();
        BuilderPreviewState.Selection existing = BuilderPreviewState.get(user.getUuid());
        boolean hasSelection = existing != null;
        boolean sameItem = hasSelection && itemId.equals(existing.itemId);
        boolean expired = hasSelection && existing.isExpired(nowTick);
        BuilderPreviewState.InteractionAction action =
                BuilderPreviewState.decideAction(user.isSneaking(), hasSelection, sameItem, expired);

        if (action == BuilderPreviewState.InteractionAction.SELECT_PREVIEW) {
            Direction forward = user.getHorizontalFacing();
            BlockPos base = user.getBlockPos().down();
            if (user instanceof ServerPlayerEntity) {
                BuilderPreviewState.select((ServerPlayerEntity) user, itemId, base, forward, spec, nowTick);
            }
            user.sendMessage(Text.translatable("message.ballsports.builder_selected",
                    spec.width(), spec.depth(), spec.height()).formatted(Formatting.AQUA), true);
            return TypedActionResult.success(stack);
        }

        if (action == BuilderPreviewState.InteractionAction.REQUIRE_SELECT) {
            user.sendMessage(Text.translatable("message.ballsports.builder_select_first")
                    .formatted(Formatting.YELLOW), true);
            return TypedActionResult.fail(stack);
        }

        BlockPos base = existing.base;
        Direction forward = existing.forward;
        Direction right = forward.rotateYClockwise();

        for (int d = spec.minDepth; d <= spec.maxDepth; d++) {
            for (int w = -spec.halfWidth; w <= spec.halfWidth; w++) {
                for (int y = spec.minY; y <= spec.maxY; y++) {
                    BlockPos p = offset(base, forward, right, d, w, y);
                    if (!serverWorld.isChunkLoaded(p)) {
                        user.sendMessage(outOfBoundsMsg.copy().formatted(Formatting.RED), true);
                        return TypedActionResult.fail(stack);
                    }
                    BlockState state = serverWorld.getBlockState(p);
                    Status status = checkOverwriteFlags(
                            serverWorld.isInBuildLimit(p),
                            serverWorld.getWorldBorder().contains(p),
                            serverWorld.canPlayerModifyAt(user, p),
                            state.getHardness(serverWorld, p));
                    if (status == Status.OUT_OF_BOUNDS) {
                        user.sendMessage(outOfBoundsMsg.copy().formatted(Formatting.RED), true);
                        return TypedActionResult.fail(stack);
                    }
                    if (status == Status.NO_PERMISSION) {
                        user.sendMessage(Text.translatable("message.ballsports.builder_no_permission")
                                .formatted(Formatting.RED), true);
                        return TypedActionResult.fail(stack);
                    }
                }
            }
        }

        if (!buildCallback.build(serverWorld, user, base, forward, right)) {
            return TypedActionResult.fail(stack);
        }

        if (user instanceof ServerPlayerEntity) {
            BuilderPreviewState.clearAndNotify((ServerPlayerEntity) user);
        } else {
            BuilderPreviewState.clearPlayer(user.getUuid());
        }

        serverWorld.playSound(null, user.getX(), user.getY(), user.getZ(),
                SoundEvents.BLOCK_ANVIL_USE, SoundCategory.BLOCKS, spec.anvilVolume, spec.anvilPitch);
        serverWorld.playSound(null, user.getX(), user.getY(), user.getZ(),
                SoundEvents.ENTITY_PLAYER_LEVELUP, SoundCategory.PLAYERS, spec.levelVolume, spec.levelPitch);

        BlockPos center = offset(base, forward, right, spec.centerDepth, 0, spec.centerParticleY);
        serverWorld.spawnParticles(ParticleTypes.HAPPY_VILLAGER,
                center.getX() + 0.5, center.getY() + 0.5, center.getZ() + 0.5,
                spec.particleCount, spec.spreadX, spec.spreadY, spec.spreadZ, 0.05);

        if (user instanceof ServerPlayerEntity) {
            if (advancementId != null && !advancementId.isEmpty()) {
                BallSportsAdvancements.grant((ServerPlayerEntity) user, advancementId);
            }
            user.sendMessage(builtMsg.copy().formatted(Formatting.GREEN), true);
        }
        if (shouldConsumeItem(user.getAbilities().creativeMode)) {
            stack.decrement(1);
        }
        user.getItemCooldownManager().set(item, spec.cooldownTicks);
        return TypedActionResult.success(stack);
    }
}
