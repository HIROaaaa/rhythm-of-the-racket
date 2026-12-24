package io.github.hiroaaaa.ballsports.forge;

import io.github.hiroaaaa.ballsports.BallSportsMod;
import net.minecraftforge.api.distmarker.Dist;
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
