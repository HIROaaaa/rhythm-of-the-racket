package io.github.hiroaaaa.ballsports.forge;

import io.github.hiroaaaa.ballsports.card.CardTableBlock;
import io.github.hiroaaaa.ballsports.card.CardTableBlockEntity;
import io.github.hiroaaaa.ballsports.card.CardTablePartBlock;
import io.github.hiroaaaa.ballsports.core.util.LoadedBlocks;
import io.github.hiroaaaa.ballsports.xiangqi.world.XiangqiTableBlock;
import io.github.hiroaaaa.ballsports.xiangqi.world.XiangqiTableBlockEntity;
import io.github.hiroaaaa.ballsports.xiangqi.world.XiangqiTablePartBlock;
import net.minecraft.block.BlockState;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.event.level.ExplosionEvent;
import net.minecraftforge.eventbus.api.EventPriority;

final class WagerTableGuard {
    private WagerTableGuard() {}

    static void register() {
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST, false, BlockEvent.BreakEvent.class, event -> {
            if (event.getLevel() instanceof World) {
                World world = (World) event.getLevel();
                if (deny(world, event.getPos(), event.getState(), event.getPlayer(), true)) {
                    event.setCanceled(true);
                }
            }
        });
        MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, ExplosionEvent.Detonate.class, event -> {
            World world = event.getLevel();
            if (!world.isClient) event.getAffectedBlocks().removeIf(pos ->
                    deny(world, pos, LoadedBlocks.stateOrAir(world, pos), null, false));
        });
    }

    // Resolve the encoded offset even for the outer ring of a large card table.
    static boolean deny(World world, BlockPos pos, BlockState state, PlayerEntity player, boolean breaking) {
        BlockPos center = pos;
        if (state.getBlock() instanceof CardTablePartBlock) center = CardTablePartBlock.centerPosOf(pos, state);
        else if (state.getBlock() instanceof XiangqiTablePartBlock) center = XiangqiTablePartBlock.centerPosOf(pos, state);
        else if (!(state.getBlock() instanceof CardTableBlock || state.getBlock() instanceof XiangqiTableBlock)) return false;

        BlockEntity entity = LoadedBlocks.entity(world, center);
        boolean creative = player != null && player.isCreative();
        boolean participant;
        if (entity instanceof CardTableBlockEntity) {
            CardTableBlockEntity card = (CardTableBlockEntity) entity;
            if (card.blocksMining(creative)) return reject(player);
            participant = creative && card.hasCommittedStake(player.getUuid());
        } else if (entity instanceof XiangqiTableBlockEntity) {
            XiangqiTableBlockEntity chess = (XiangqiTableBlockEntity) entity;
            if (chess.blocksMining(creative)) return reject(player);
            participant = creative && chess.hasCommittedStake(player.getUuid());
        } else {
            // Do not load a neighboring chunk to decide if the rim is protected.
            return !creative && !world.isChunkLoaded(center) && reject(player);
        }
        if (breaking && participant) {
            for (PlayerEntity nearby : world.getPlayers())
                if (nearby.squaredDistanceTo(Vec3d.ofCenter(center)) < 256)
                    nearby.sendMessage(Text.translatable("message.ballsports.mahjong.break_loss", player.getName()), false);
        }
        return false;
    }

    private static boolean reject(PlayerEntity player) {
        if (player != null) player.sendMessage(Text.translatable("message.ballsports.mahjong.locked"), true);
        return true;
    }
}
