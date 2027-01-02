package io.github.hiroaaaa.ballsports.forge;

import io.github.hiroaaaa.ballsports.BallSportsMod;
import io.github.hiroaaaa.ballsports.core.util.LoadedBlocks;
import io.github.hiroaaaa.ballsports.mahjong.world.MahjongTableBlock;
import io.github.hiroaaaa.ballsports.mahjong.world.MahjongTablePartBlock;
import net.minecraft.block.BlockState;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;

/** Forge 1.20.1 模组主入口。 */
@Mod(BallSportsMod.MOD_ID)
public final class BallSportsForge {

	public BallSportsForge() {
		IEventBus modBus = FMLJavaModLoadingContext.get().getModEventBus();
		ForgePlatformHelper.initModBus(modBus);
		BallSportsMod.init();
		WagerTableGuard.register();
		// Reject the first swing as well as the authoritative BreakEvent at completion.
		net.minecraftforge.common.MinecraftForge.EVENT_BUS.addListener((PlayerInteractEvent.LeftClickBlock event) -> {
			if (event.getAction() != PlayerInteractEvent.LeftClickBlock.Action.START || event.getLevel().isClient) return;
			World world = event.getLevel();
			BlockPos pos = event.getPos();
			BlockState state = LoadedBlocks.stateOrAir(world, pos);
			if (WagerTableGuard.deny(world, pos, state, event.getEntity(), false)) {
				event.setCanceled(true);
				return;
			}
			if (!(state.getBlock() instanceof MahjongTableBlock || state.getBlock() instanceof MahjongTablePartBlock)) return;
			if (!MahjongTableBlock.allowMining(world, event.getEntity(), pos, state, LoadedBlocks.entity(world, pos))) {
				event.setCanceled(true);
			}
		});
		io.github.hiroaaaa.ballsports.forge.folios.ForgeFolioHostBridge.register();
		net.minecraftforge.common.MinecraftForge.EVENT_BUS.addListener(
				(net.minecraftforge.event.entity.player.PlayerInteractEvent.EntityInteract event) -> {
					if (io.github.hiroaaaa.ballsports.moleroulette.MoleRouletteServer.concealed(event.getTarget())) {
						event.setCanceled(true);
					}
				});
		net.minecraftforge.common.MinecraftForge.EVENT_BUS.addListener(
				(net.minecraftforge.event.entity.player.PlayerInteractEvent.EntityInteractSpecific event) -> {
					if (io.github.hiroaaaa.ballsports.moleroulette.MoleRouletteServer.concealed(event.getTarget())) {
						event.setCanceled(true);
					}
				});
		net.minecraftforge.common.MinecraftForge.EVENT_BUS.addListener(
				(net.minecraftforge.event.entity.player.AttackEntityEvent event) -> {
					if (io.github.hiroaaaa.ballsports.moleroulette.MoleRouletteServer.concealed(event.getTarget())
							|| io.github.hiroaaaa.ballsports.whacamole.item.ToyHammerItem.isToyHammer(
							event.getEntity().getMainHandStack())) {
						event.setCanceled(true);
					}
				});
		net.minecraftforge.common.MinecraftForge.EVENT_BUS.addListener(
				(net.minecraftforge.event.entity.living.LivingAttackEvent event) -> {
					if (io.github.hiroaaaa.ballsports.moleroulette.MoleRouletteServer.isProtected(
							event.getEntity().getUuid())) {
						event.setCanceled(true);
					}
				});
		DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> BallSportsForgeClient.init(modBus));
	}
}
