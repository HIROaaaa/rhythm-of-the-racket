package io.github.hiroaaaa.ballsports.sport.soccer.item;

import io.github.hiroaaaa.ballsports.core.util.LoadedArea;
import io.github.hiroaaaa.ballsports.sport.soccer.Soccer;
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerFieldSpec;
import io.github.hiroaaaa.ballsports.sport.soccer.entity.SoccerBallEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.tooltip.TooltipType;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Hand;
import net.minecraft.util.TypedActionResult;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

import java.util.List;

/**
 * Lightweight sandbox soccer ball item:
 * - Right-click: spawn or reset ball to pitch center (or at player's feet outside a pitch).
 * - Sneak + right-click: place ball on the nearest penalty spot and reset sandbox scores.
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
    }

    @Override
    public TypedActionResult<ItemStack> use(World world, PlayerEntity player, Hand hand) {
        ItemStack stack = player.getStackInHand(hand);
        if (world.isClient) {
            return TypedActionResult.success(stack);
        }
        ServerWorld sw = (ServerWorld) world;
        SoccerFieldSpec spec = SoccerBallEntity.findNearestField(sw, player.getPos(), 40.0);
        if (spec == null) {
            Vec3d fwd = Vec3d.fromPolar(0.0F, player.getYaw()).multiply(1.4);
            spec = SoccerFieldSpec.standard(
                    player.getX() + fwd.x,
                    player.getY(),
                    player.getZ() + fwd.z,
                    Math.abs(fwd.x) >= Math.abs(fwd.z));
        }

        SoccerBallEntity ball = Soccer.findNearbyBall(player, 64.0);
        if (ball == null) {
            Vec3d spawnPos = new Vec3d(spec.originX, spec.originY, spec.originZ);
            if (!LoadedArea.loaded(sw, new net.minecraft.util.math.Box(spawnPos, spawnPos).expand(0.5))) {
                return TypedActionResult.fail(stack);
            }
            ball = new SoccerBallEntity(Soccer.BALL_ENTITY, sw);
            ball.bindField(spec);
            ball.setPosition(spec.originX, spec.originY, spec.originZ);
            if (!sw.spawnEntity(ball)) {
                return TypedActionResult.fail(stack);
            }
        } else {
            ball.bindField(spec);
        }

        if (player.isSneaking()) {
            int defendingSide = spec.toLocalU(player.getX(), player.getZ()) >= 0.0 ? 1 : -1;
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
}
