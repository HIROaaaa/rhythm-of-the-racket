package io.github.hiroaaaa.ballsports.neoforge;

import io.github.hiroaaaa.ballsports.BallSportsMod;
import io.github.hiroaaaa.ballsports.core.util.LoadedBlocks;
import io.github.hiroaaaa.ballsports.mahjong.world.MahjongTableBlock;
import io.github.hiroaaaa.ballsports.mahjong.world.MahjongTablePartBlock;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;

/**
 * NeoForge 1.21.1 主模组入口（零硬性依赖车万女仆 / playerAnimator）。
 */
@Mod(BallSportsMod.MOD_ID)
public final class BallSportsNeoForge {

	public BallSportsNeoForge(IEventBus modBus, ModContainer modContainer) {
		NeoForgePlatformHelper.initModBus(modBus);
		BallSportsMod.init();
		WagerTableGuard.register();
		// Reject the first swing as well as the authoritative BreakEvent at completion.
		net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(PlayerInteractEvent.LeftClickBlock.class, event -> {
			if (event.getAction() != PlayerInteractEvent.LeftClickBlock.Action.START || event.getLevel().isClient) return;
			var world = event.getLevel();
			var pos = event.getPos();
			var state = LoadedBlocks.stateOrAir(world, pos);
			if (WagerTableGuard.deny(world, pos, state, event.getEntity(), false)) {
				event.setCanceled(true);
				return;
			}
			if (!(state.getBlock() instanceof MahjongTableBlock || state.getBlock() instanceof MahjongTablePartBlock)) return;
			if (!MahjongTableBlock.allowMining(world, event.getEntity(), pos, state, LoadedBlocks.entity(world, pos))) {
				event.setCanceled(true);
			}
		});
		io.github.hiroaaaa.ballsports.neoforge.folios.NeoForgeFolioHostBridge.register();
		net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(
				net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.EntityInteract.class, event -> {
					if (io.github.hiroaaaa.ballsports.moleroulette.MoleRouletteServer.concealed(event.getTarget())) {
						event.setCanceled(true);
					}
				});
		net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(
				net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.EntityInteractSpecific.class, event -> {
					if (io.github.hiroaaaa.ballsports.moleroulette.MoleRouletteServer.concealed(event.getTarget())) {
						event.setCanceled(true);
					}
				});
		net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(
				net.neoforged.neoforge.event.entity.player.AttackEntityEvent.class,
				event -> {
					if (io.github.hiroaaaa.ballsports.moleroulette.MoleRouletteServer.concealed(event.getTarget())
							|| io.github.hiroaaaa.ballsports.whacamole.item.ToyHammerItem.isToyHammer(
							event.getEntity().getMainHandStack())) {
						event.setCanceled(true);
					}
				});
		net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(
				net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent.class,
				event -> {
					if (io.github.hiroaaaa.ballsports.moleroulette.MoleRouletteServer.isProtected(
							event.getEntity().getUuid())) {
						event.setCanceled(true);
					}
				});
	}
}
