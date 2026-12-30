package io.github.hiroaaaa.ballsports.sport.soccer.item;

import io.github.hiroaaaa.ballsports.core.util.LoadedArea;
import io.github.hiroaaaa.ballsports.core.util.LoadedBlocks;
import io.github.hiroaaaa.ballsports.sport.soccer.Soccer;
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerFieldSpec;
import io.github.hiroaaaa.ballsports.sport.soccer.entity.SoccerBallEntity;
import net.minecraft.block.BlockState;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.ItemUsageContext;
import net.minecraft.item.tooltip.TooltipType;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Formatting;
import net.minecraft.util.Hand;
import net.minecraft.util.TypedActionResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

import java.util.List;

/**
 * Free-placing and pitch-aware soccer ball item:
 * - Right-click any solid block face: spawn a kickable free SoccerBallEntity on the outside of the clicked face
 *   (no pitch required). Sneak + right-click inside a pitch keeps penalty-spot reset + score clear.
 * - Right-click air: inside a pitch resets/summons to center spot; outside spawns a free ball ~1.2 blocks ahead
 *   safely at player foot level without destroying existing free balls.
 */
public final class SoccerBallItem extends Item {
    public SoccerBallItem() {
        super(new Settings().maxCount(1));
    }

    @Override
    public void appendTooltip(ItemStack stack, TooltipContext context, List<Text> tooltip, TooltipType type) {
        tooltip.add(Text.translatable("item.ballsports.soccer_ball.tip1").formatted(Formatting.AQUA));
        tooltip.add(Text.translatable("item.ballsports.soccer_ball.tip2").formatted(Formatting.GRAY));
        tooltip.add(Text.translatable("item.ballsports.soccer_ball.tip3").formatted(Formatting.DARK_GRAY));
        tooltip.add(Text.translatable("item.ballsports.soccer_ball.tip4").formatted(Formatting.DARK_GRAY));
    }

    @Override
    public ActionResult useOnBlock(ItemUsageContext context) {
        World world = context.getWorld();
        PlayerEntity player = context.getPlayer();
        if (player == null) {
            return ActionResult.PASS;
        }
        BlockPos clickedPos = context.getBlockPos();
        BlockState clickedState = LoadedBlocks.stateIfLoaded(world, clickedPos);
        if (clickedState == null || clickedState.getCollisionShape(world, clickedPos).isEmpty()) {
            return ActionResult.PASS;
        }
        if (world.isClient) {
            return ActionResult.SUCCESS;
        }

        ServerWorld sw = (ServerWorld) world;
        SoccerFieldSpec nearPitch = SoccerBallEntity.findNearestField(sw, player.getPos(), 72.0);
        boolean playerOnPitch = nearPitch != null
                && nearPitch.isInsidePitchOrGoals(player.getX(), player.getY(), player.getZ(), 4.0);

        if (playerOnPitch && player.isSneaking()) {
            SoccerBallEntity ball = ensureBoundBall(sw, player, nearPitch, context.getStack());
            if (ball == null || ball.isMatchActive()) {
                return ActionResult.FAIL;
            }
            int defendingSide = nearPitch.toLocalU(player.getX(), player.getZ()) >= 0.0 ? 1 : -1;
            ball.resetToPenaltySpot(defendingSide, true);
            player.sendMessage(Text.translatable("message.ballsports.soccer.penalty_reset")
                    .formatted(Formatting.GOLD), true);
            sw.playSound(null, ball.getX(), ball.getY(), ball.getZ(),
                    SoundEvents.BLOCK_WOOL_HIT, SoundCategory.PLAYERS, 0.45F, 0.9F);
            player.getItemCooldownManager().set(this, 8);
            return ActionResult.CONSUME;
        }

        Direction side = context.getSide();
        Vec3d hit = context.getHitPos();
        double r = SoccerFieldSpec.DEFAULT_BALL_RADIUS;
        double sx = hit.x + side.getOffsetX() * (r + 0.04);
        double sy = side == Direction.UP
                ? hit.y + 0.02
                : (side == Direction.DOWN ? hit.y - (r * 2.0 + 0.04) : Math.max(findSafeFloorY(sw, sx, hit.y, hit.z + side.getOffsetZ() * (r + 0.04)), hit.y - r));
        double sz = hit.z + side.getOffsetZ() * (r + 0.04);
        Vec3d spawnPos = new Vec3d(sx, sy, sz);

        if (!LoadedArea.loaded(sw, new Box(spawnPos, spawnPos).expand(0.5))) {
            return ActionResult.FAIL;
        }
        SoccerBallEntity ball = new SoccerBallEntity(Soccer.BALL_ENTITY, sw);
        SoccerFieldSpec spawnPitch = nearPitch != null
                && nearPitch.isInsidePitchOrGoals(sx, sy, sz, 1.5) ? nearPitch : null;
        if (spawnPitch != null) {
            ball.bindField(spawnPitch);
        } else {
            ball.bindFreeWorld();
        }
        ball.setItemBacked(!player.getAbilities().creativeMode);
        ball.setPosition(sx, sy, sz);
        ball.syncSimFromEntityPos();
        if (!sw.spawnEntity(ball)) {
            return ActionResult.FAIL;
        }
        if (!player.getAbilities().creativeMode) {
            context.getStack().decrement(1);
        }
        player.sendMessage(Text.translatable(spawnPitch != null
                        ? "message.ballsports.soccer.ball_placed_pitch"
                        : "message.ballsports.soccer.free_ball_placed")
                .formatted(Formatting.GREEN), true);
        sw.playSound(null, sx, sy, sz,
                SoundEvents.BLOCK_WOOL_HIT, SoundCategory.PLAYERS, 0.42F, 0.92F);
        player.getItemCooldownManager().set(this, 6);
        return ActionResult.CONSUME;
    }

    @Override
    public TypedActionResult<ItemStack> use(World world, PlayerEntity player, Hand hand) {
        ItemStack stack = player.getStackInHand(hand);
        if (world.isClient) {
            return TypedActionResult.success(stack);
        }
        ServerWorld sw = (ServerWorld) world;
        SoccerFieldSpec nearPitch = SoccerBallEntity.findNearestField(sw, player.getPos(), 72.0);
        boolean playerOnPitch = nearPitch != null
                && nearPitch.isInsidePitchOrGoals(player.getX(), player.getY(), player.getZ(), 4.0);

        if (playerOnPitch) {
            SoccerBallEntity ball = ensureBoundBall(sw, player, nearPitch, stack);
            if (ball == null || ball.isMatchActive()) {
                return TypedActionResult.fail(stack);
            }
            if (player.isSneaking()) {
                int defendingSide = nearPitch.toLocalU(player.getX(), player.getZ()) >= 0.0 ? 1 : -1;
                ball.resetToPenaltySpot(defendingSide, true);
                player.sendMessage(Text.translatable("message.ballsports.soccer.penalty_reset")
                        .formatted(Formatting.GOLD), true);
            } else {
                ball.resetToCenter();
                player.sendMessage(Text.translatable("message.ballsports.soccer.ball_reset")
                        .formatted(Formatting.GREEN), true);
            }
            sw.playSound(null, ball.getX(), ball.getY(), ball.getZ(),
                    SoundEvents.BLOCK_WOOL_HIT, SoundCategory.PLAYERS, 0.45F, 0.9F);
            player.getItemCooldownManager().set(this, 8);
            return TypedActionResult.success(stack);
        }

        // Off-field air right-click: safely spawn a free ball ~1.2 blocks ahead at player foot height.
        Vec3d fwd = Vec3d.fromPolar(0.0F, player.getYaw()).multiply(1.2);
        double sx = player.getX() + fwd.x;
        double sz = player.getZ() + fwd.z;
        double sy = findSafeFloorY(sw, sx, player.getY(), sz);
        Vec3d spawnPos = new Vec3d(sx, sy, sz);
        if (!LoadedArea.loaded(sw, new Box(spawnPos, spawnPos).expand(0.5))) {
            return TypedActionResult.fail(stack);
        }
        SoccerBallEntity ball = new SoccerBallEntity(Soccer.BALL_ENTITY, sw);
        ball.setItemBacked(!player.getAbilities().creativeMode);
        ball.bindFreeWorld();
        ball.setPosition(sx, sy, sz);
        ball.syncSimFromEntityPos();
        if (!sw.spawnEntity(ball)) {
            return TypedActionResult.fail(stack);
        }
        if (!player.getAbilities().creativeMode) {
            stack.decrement(1);
        }
        player.sendMessage(Text.translatable("message.ballsports.soccer.free_ball_placed")
                .formatted(Formatting.GREEN), true);
        sw.playSound(null, sx, sy, sz,
                SoundEvents.BLOCK_WOOL_HIT, SoundCategory.PLAYERS, 0.42F, 0.92F);
        player.getItemCooldownManager().set(this, 8);
        return TypedActionResult.success(stack);
    }

    private static SoccerBallEntity ensureBoundBall(ServerWorld sw, PlayerEntity player,
                                                    SoccerFieldSpec spec, ItemStack stack) {
        SoccerBallEntity ball = null;
        for (SoccerBallEntity candidate : Soccer.findBallsInPitch(sw, spec, 0.0)) {
            if (candidate.isMatchActive()) return null;
            if (ball == null || candidate.squaredDistanceTo(player) < ball.squaredDistanceTo(player)) {
                ball = candidate;
            }
        }
        if (ball == null) {
            Vec3d spawnPos = new Vec3d(spec.originX, spec.originY, spec.originZ);
            if (!LoadedArea.loaded(sw, new Box(spawnPos, spawnPos).expand(0.5))) {
                return null;
            }
            ball = new SoccerBallEntity(Soccer.BALL_ENTITY, sw);
            ball.setItemBacked(!player.getAbilities().creativeMode && stack != null && !stack.isEmpty());
            ball.bindField(spec);
            ball.setPosition(spec.originX, spec.originY, spec.originZ);
            if (!sw.spawnEntity(ball)) {
                return null;
            }
            if (!player.getAbilities().creativeMode && stack != null && !stack.isEmpty()) {
                stack.decrement(1);
            }
        } else if (!ball.isMatchActive()) {
            ball.bindField(spec);
        }
        return ball;
    }

    private static double findSafeFloorY(ServerWorld world, double x, double refY, double z) {
        int bx = (int) Math.floor(x);
        int bz = (int) Math.floor(z);
        int startY = (int) Math.floor(refY + 0.5);
        BlockPos.Mutable m = new BlockPos.Mutable();
        for (int dy = 0; dy >= -3; dy--) {
            m.set(bx, startY + dy, bz);
            BlockState st = LoadedBlocks.stateIfLoaded(world, m);
            if (st != null && !st.getCollisionShape(world, m).isEmpty()) {
                double maxY = st.getCollisionShape(world, m).getMax(Direction.Axis.Y);
                return m.getY() + maxY + 0.02;
            }
        }
        return refY + 0.02;
    }
}
