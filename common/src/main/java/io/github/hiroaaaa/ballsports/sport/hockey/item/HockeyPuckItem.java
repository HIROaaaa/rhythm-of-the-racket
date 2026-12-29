package io.github.hiroaaaa.ballsports.sport.hockey.item;

import io.github.hiroaaaa.ballsports.sport.hockey.Hockey;
import io.github.hiroaaaa.ballsports.sport.hockey.core.HockeyRinkSpec;
import io.github.hiroaaaa.ballsports.sport.hockey.entity.HockeyPuckEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.ItemUsageContext;
import net.minecraft.item.tooltip.TooltipType;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

import java.util.List;

/** Drops a free vulcanized rubber hockey puck onto the targeted surface (auto-binds inside a rink). */
public final class HockeyPuckItem extends Item {
    public HockeyPuckItem(Settings settings) {
        super(settings);
    }

    @Override
    public void appendTooltip(ItemStack stack, TooltipContext context, List<Text> tooltip, TooltipType type) {
        tooltip.add(Text.translatable("item.ballsports.hockey_puck.tip1").formatted(Formatting.GRAY));
        tooltip.add(Text.translatable("item.ballsports.hockey_puck.tip2").formatted(Formatting.DARK_GRAY));
    }

    @Override
    public ActionResult useOnBlock(ItemUsageContext context) {
        World world = context.getWorld();
        if (world.isClient) {
            return ActionResult.SUCCESS;
        }
        Vec3d hit = context.getHitPos();
        double py = hit.y + 0.045;
        HockeyPuckEntity puck = new HockeyPuckEntity(Hockey.PUCK_ENTITY, world);
        puck.setItemBacked(true);
        HockeyRinkSpec rink = Hockey.findNearestRink(world, hit);
        if (rink != null && rink.isInsideRinkOrGoals(hit.x, py, hit.z, 0.5)) {
            if (io.github.hiroaaaa.ballsports.sport.hockey.HockeyMatchController.INSTANCE.busy(
                    (net.minecraft.server.world.ServerWorld) world, rink)) return ActionResult.FAIL;
            puck.bindRink(rink);
            double u = Math.max(-rink.halfLength + 0.4, Math.min(rink.halfLength - 0.4, rink.toLocalU(hit.x, hit.z)));
            double w = Math.max(-rink.halfWidth + 0.4, Math.min(rink.halfWidth - 0.4, rink.toLocalW(hit.x, hit.z)));
            puck.placeAtLocal(u, rink.puckCenterY, w);
        } else {
            puck.setPosition(hit.x, py, hit.z);
            puck.syncSimFromEntityPos();
        }
        world.spawnEntity(puck);
        world.playSound(null, hit.x, py, hit.z, SoundEvents.BLOCK_STONE_PLACE, SoundCategory.PLAYERS, 0.45F, 1.35F);
        PlayerEntity player = context.getPlayer();
        if (player != null && !player.getAbilities().creativeMode) {
            context.getStack().decrement(1);
        }
        return ActionResult.CONSUME;
    }
}
