package io.github.hiroaaaa.ballsports.neoforge;

import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import io.github.hiroaaaa.ballsports.BallSportsMod;
import io.github.hiroaaaa.ballsports.core.platform.ClientPlatformHelper;
import io.github.hiroaaaa.ballsports.neoforge.client.NeoForgeBilliardsTableRenderer;
import io.github.hiroaaaa.ballsports.neoforge.client.NeoForgeCardTableRenderer;
import io.github.hiroaaaa.ballsports.neoforge.client.NeoForgeMoleRouletteRenderer;
import io.github.hiroaaaa.ballsports.neoforge.client.NeoForgeMahjongTableRenderer;
import io.github.hiroaaaa.ballsports.neoforge.client.NeoForgeXiangqiTableRenderer;
import io.github.hiroaaaa.ballsports.sport.badminton.client.BadmintonRacketBakedModel;
import io.github.hiroaaaa.ballsports.sport.pingpong.client.PaddleBakedModel;
import net.minecraft.block.Block;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.block.entity.BlockEntityType;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.color.item.ItemColorProvider;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.ingame.ScreenHandlerProvider;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.RenderLayers;
import net.minecraft.client.render.block.entity.BlockEntityRendererFactory;
import net.minecraft.client.render.entity.EntityRendererFactory;
import net.minecraft.client.render.model.BakedModel;
import net.minecraft.client.util.ModelIdentifier;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.item.Item;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.ScreenHandlerType;
import net.minecraft.server.command.CommandManager;
import net.minecraft.util.Identifier;
import com.mojang.blaze3d.systems.RenderSystem;
import io.github.hiroaaaa.ballsports.core.client.HudPriority;
import io.github.hiroaaaa.ballsports.core.client.GameHotkeyIsolator;
import io.github.hiroaaaa.ballsports.core.client.ThirdPartyHudSuppressor;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.ClientHooks;
import net.neoforged.neoforge.client.event.ViewportEvent;
import io.github.hiroaaaa.ballsports.sport.volleyball.client.VolleyClient;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import net.neoforged.neoforge.client.event.RegisterColorHandlersEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.lwjgl.opengl.GL11;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

/** NeoForge 1.21.1 客户端平台服务实现。 */
public final class NeoForgeClientPlatformHelper implements ClientPlatformHelper {

	private static final ModelIdentifier PADDLE_MODEL =
			ModelIdentifier.ofInventoryVariant(BallSportsMod.id("pingpong_paddle"));
	private static final ModelIdentifier CUSTOM_PADDLE_MODEL =
			ModelIdentifier.ofInventoryVariant(BallSportsMod.id("custom_pingpong_paddle"));
	private static final ModelIdentifier BADMINTON_RACKET_MODEL =
			ModelIdentifier.ofInventoryVariant(BallSportsMod.id("badminton_racket"));

	private static final List<Supplier<Block>> CUTOUT_BLOCKS = new ArrayList<>();
	private static final List<KeyBinding> KEY_BINDINGS = new ArrayList<>();
	private static final List<Consumer<EntityRenderersEvent.RegisterRenderers>> RENDERER_CALLBACKS = new ArrayList<>();
	private static final List<Consumer<RegisterColorHandlersEvent.Item>> ITEM_COLOR_CALLBACKS = new ArrayList<>();
	private static final List<Consumer<RegisterMenuScreensEvent>> SCREEN_CALLBACKS = new ArrayList<>();
	private static final List<Runnable> CLIENT_SETUP_CALLBACKS = new ArrayList<>();
	private static final List<BiConsumer<DrawContext, Float>> HUD_CALLBACKS = new ArrayList<>();

	private static boolean wrapPaddleModel;
	private static boolean busInitialized;

	public static void initModBus(IEventBus modBus) {
		NeoForge.EVENT_BUS.addListener((ViewportEvent.ComputeCameraAngles event) -> {
			if (event.getCamera().getFocusedEntity() == MinecraftClient.getInstance().player) {
				if (!event.getCamera().isThirdPerson()) {
					float dip = VolleyClient.dip((float) event.getPartialTick());
					if (dip > 0) event.setRoll(event.getRoll() + Math.signum(VolleyClient.cameraYaw()) * 4 * dip);
				}
				float soccerRoll = io.github.hiroaaaa.ballsports.sport.soccer.client.SoccerCloseupCamera
						.subtleRollDeg((float) event.getPartialTick());
				if (Math.abs(soccerRoll) > 1.0e-3F) {
					event.setRoll(event.getRoll() + soccerRoll);
				}
			}
		});
		if (busInitialized) {
			return;
		}
		busInitialized = true;
		modBus.addListener(NeoForgeClientPlatformHelper::onClientSetup);
		modBus.addListener((net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent event) ->
				event.registerReloadListener((net.minecraft.resource.SynchronousResourceReloader) manager ->
						io.github.hiroaaaa.ballsports.card.client.FolioCardTextures.invalidate()));
		modBus.addListener(NeoForgeClientPlatformHelper::onRegisterRenderers);
		modBus.addListener(NeoForgeClientPlatformHelper::onRegisterKeyMappings);
		modBus.addListener(NeoForgeClientPlatformHelper::onRegisterItemColors);
		modBus.addListener(NeoForgeClientPlatformHelper::onRegisterMenuScreens);
		modBus.addListener(NeoForgeClientPlatformHelper::onModifyBakingResult);
		NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, false, RenderGuiLayerEvent.Pre.class,
				NeoForgeClientPlatformHelper::onRenderGuiLayerPre);
		NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, false, RenderGuiEvent.Pre.class,
				NeoForgeClientPlatformHelper::onRenderGuiPreHighest);
		NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, true, RenderGuiEvent.Pre.class,
				NeoForgeClientPlatformHelper::onRenderGuiPreLowest);
		NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, false, RenderGuiEvent.Post.class,
				NeoForgeClientPlatformHelper::onRenderGuiPostHighest);
		NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, false, RenderGuiEvent.Post.class,
				NeoForgeClientPlatformHelper::onRenderGuiPost);
		NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, true, RenderFrameEvent.Post.class,
				event -> ThirdPartyHudSuppressor.forceRestore(MinecraftClient.getInstance()));
		NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, false,
				net.neoforged.neoforge.client.event.ScreenEvent.KeyPressed.Pre.class, event -> {
					MinecraftClient mc = MinecraftClient.getInstance();
					if (GameHotkeyIsolator.onScreenKeyPressed(mc, event.getScreen(),
							event.getKeyCode(), event.getScanCode(), event.getModifiers())) {
						event.setCanceled(true);
					}
				});
		NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, false,
				net.neoforged.neoforge.client.event.ScreenEvent.KeyReleased.Pre.class, event -> {
					MinecraftClient mc = MinecraftClient.getInstance();
					if (GameHotkeyIsolator.onScreenKeyReleased(mc, event.getScreen(),
							event.getKeyCode(), event.getScanCode(), event.getModifiers())) {
						event.setCanceled(true);
					}
				});
		NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut event) -> {
			GameHotkeyIsolator.reset();
			ThirdPartyHudSuppressor.forceRestore(MinecraftClient.getInstance());
		});
		NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post event) ->
				ThirdPartyHudSuppressor.forceRestore(MinecraftClient.getInstance()));
	}

	@SuppressWarnings("deprecation")
	private static void onClientSetup(FMLClientSetupEvent event) {
		io.github.hiroaaaa.ballsports.card.client.FolioClient.registerCodex(
				io.github.hiroaaaa.ballsports.card.client.FolioCodexScreen::open);
		event.enqueueWork(() -> {
			for (Supplier<Block> s : CUTOUT_BLOCKS) {
				RenderLayers.setRenderLayer(s.get(), RenderLayer.getCutout());
			}
			for (Runnable r : CLIENT_SETUP_CALLBACKS) {
				r.run();
			}
		});
	}

	private static void onRegisterRenderers(EntityRenderersEvent.RegisterRenderers event) {
		for (Consumer<EntityRenderersEvent.RegisterRenderers> cb : RENDERER_CALLBACKS) {
			cb.accept(event);
		}
	}

	private static void onRegisterKeyMappings(RegisterKeyMappingsEvent event) {
		for (KeyBinding key : KEY_BINDINGS) {
			event.register(key);
		}
	}

	private static void onRegisterItemColors(RegisterColorHandlersEvent.Item event) {
		for (Consumer<RegisterColorHandlersEvent.Item> cb : ITEM_COLOR_CALLBACKS) {
			cb.accept(event);
		}
	}

	private static void onRegisterMenuScreens(RegisterMenuScreensEvent event) {
		for (Consumer<RegisterMenuScreensEvent> cb : SCREEN_CALLBACKS) {
			cb.accept(event);
		}
	}

	private static void onRenderGuiLayerPre(RenderGuiLayerEvent.Pre event) {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (ThirdPartyHudSuppressor.shouldCancelLayer(mc, event.getName().getNamespace())) {
			event.setCanceled(true);
		}
	}

	private static void onRenderGuiPreHighest(RenderGuiEvent.Pre event) {
		MinecraftClient mc = MinecraftClient.getInstance();
		ThirdPartyHudSuppressor.beginFrame(mc);
		ThirdPartyHudSuppressor.beginHideGuiBracket(mc);
	}

	private static void onRenderGuiPreLowest(RenderGuiEvent.Pre event) {
		ThirdPartyHudSuppressor.endHideGuiBracket(MinecraftClient.getInstance());
	}

	private static void onRenderGuiPostHighest(RenderGuiEvent.Post event) {
		ThirdPartyHudSuppressor.beginHideGuiBracket(MinecraftClient.getInstance());
	}

	private static void onRenderGuiPost(RenderGuiEvent.Post event) {
		MinecraftClient mc = MinecraftClient.getInstance();
		// Restore original F1 hideGui BEFORE our own topmost HUD renders.
		ThirdPartyHudSuppressor.endHideGuiBracket(mc);
		if (HUD_CALLBACKS.isEmpty() || !io.github.hiroaaaa.ballsports.core.client.BallSportsClient.hasVisibleModHud(mc)) {
			return;
		}
		final DrawContext graphics = event.getGuiGraphics();
		final float tickDelta = event.getPartialTick().getTickDelta(false);
		final float z = HudPriority.resolveTopmostZ(ClientHooks.getGuiFarPlane());
		HudPriority.renderTopmost(z, new HudPriority.RenderStateOps() {
			@Override public void flush() { graphics.draw(); }
			@Override public void pushPose() { graphics.getMatrices().push(); }
			@Override public void translateZ(float dz) { graphics.getMatrices().translate(0.0F, 0.0F, dz); }
			@Override public boolean isDepthTestEnabled() { return GL11.glIsEnabled(GL11.GL_DEPTH_TEST); }
			@Override public boolean isDepthMaskEnabled() { return GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK); }
			@Override public void setDepthTest(boolean enabled) {
				if (enabled) RenderSystem.enableDepthTest();
				else RenderSystem.disableDepthTest();
			}
			@Override public void setDepthMask(boolean write) { RenderSystem.depthMask(write); }
			@Override public void popPose() { graphics.getMatrices().pop(); }
		}, () -> {
			for (BiConsumer<DrawContext, Float> cb : HUD_CALLBACKS) {
				cb.accept(graphics, tickDelta);
			}
		});
	}

	private static void onModifyBakingResult(ModelEvent.ModifyBakingResult event) {
		if (!wrapPaddleModel) {
			return;
		}
		Map<ModelIdentifier, BakedModel> models = event.getModels();
		if (models == null) {
			return;
		}
		BakedModel mainPaddle = models.get(PADDLE_MODEL);
		if (mainPaddle != null && !(mainPaddle instanceof PaddleBakedModel)) {
			models.put(PADDLE_MODEL, new PaddleBakedModel(mainPaddle, true));
			BallSportsMod.LOGGER.info("[ballsports] NeoForge 球拍模型已替换为 3D 烘焙模型（pingpong_paddle）");
		}
		BakedModel customPaddle = models.get(CUSTOM_PADDLE_MODEL);
		if (customPaddle != null && !(customPaddle instanceof PaddleBakedModel)) {
			PaddleBakedModel wrappedCustom = PaddleBakedModel.forCustomPaddle(customPaddle);
			if (wrappedCustom != null) {
				models.put(CUSTOM_PADDLE_MODEL, wrappedCustom);
				BallSportsMod.LOGGER.info("[ballsports] NeoForge 双面定制球拍已替换为红黑倒板 3D 烘焙模型（custom_pingpong_paddle）");
			}
		}
		BakedModel badmintonRacket = models.get(BADMINTON_RACKET_MODEL);
		if (badmintonRacket != null) {
			models.put(BADMINTON_RACKET_MODEL, new BadmintonRacketBakedModel(badmintonRacket, true));
			BallSportsMod.LOGGER.info("[ballsports] NeoForge 羽毛球拍模型已替换为 3D 烘焙模型（badminton_racket）");
		}
	}

	@Override
	public void registerS2C(Identifier channel, Consumer<PacketByteBuf> handler) {
		NeoForgePlatformHelper.registerS2CHandler(channel, handler);
	}

	@Override
	public void registerBlockCutout(Block block) {
		CUTOUT_BLOCKS.add(() -> block);
	}

	@Override
	public void registerBlockCutout(Supplier<Block> block) {
		CUTOUT_BLOCKS.add(block);
	}

	@Override
	public void registerKeyBinding(KeyBinding key) {
		KEY_BINDINGS.add(key);
	}

	@Override
	public <T extends Entity> void registerEntityRenderer(EntityType<T> type, EntityRendererFactory<T> factory) {
		RENDERER_CALLBACKS.add(event -> event.registerEntityRenderer(type, factory));
	}

	@Override
	public <T extends Entity> void registerEntityRenderer(Supplier<EntityType<T>> type, EntityRendererFactory<T> factory) {
		RENDERER_CALLBACKS.add(event -> event.registerEntityRenderer(type.get(), factory));
	}

	@Override
	public <T extends BlockEntity> void registerBlockEntityRenderer(BlockEntityType<T> type,
																	BlockEntityRendererFactory<T> factory) {
		RENDERER_CALLBACKS.add(event -> event.registerBlockEntityRenderer(type, factory));
	}

	@Override
	public <T extends BlockEntity> void registerBlockEntityRenderer(Supplier<BlockEntityType<T>> type,
																	BlockEntityRendererFactory<T> factory) {
		RENDERER_CALLBACKS.add(event -> {
			BlockEntityType<T> resolved = type.get();
			if (resolved == io.github.hiroaaaa.ballsports.moleroulette.MoleRoulette.MACHINE_TYPE) {
				event.registerBlockEntityRenderer(io.github.hiroaaaa.ballsports.moleroulette.MoleRoulette.MACHINE_TYPE,
						NeoForgeMoleRouletteRenderer::new);
			} else if (resolved == io.github.hiroaaaa.ballsports.core.registry.ModBlocks.CARD_TABLE_BLOCK_ENTITY) {
				@SuppressWarnings("unchecked")
				BlockEntityRendererFactory<T> nf = (BlockEntityRendererFactory<T>) (BlockEntityRendererFactory<?>)
					(BlockEntityRendererFactory<io.github.hiroaaaa.ballsports.card.CardTableBlockEntity>) NeoForgeCardTableRenderer::new;
				event.registerBlockEntityRenderer(resolved, nf);
			} else if (resolved == io.github.hiroaaaa.ballsports.core.registry.ModBlocks.MAHJONG_TABLE_BLOCK_ENTITY) {
				@SuppressWarnings("unchecked")
				BlockEntityRendererFactory<T> nf = (BlockEntityRendererFactory<T>) (BlockEntityRendererFactory<?>)
					(BlockEntityRendererFactory<io.github.hiroaaaa.ballsports.mahjong.world.MahjongTableBlockEntity>) NeoForgeMahjongTableRenderer::new;
				event.registerBlockEntityRenderer(resolved, nf);
			} else if (resolved == io.github.hiroaaaa.ballsports.core.registry.ModBlocks.BILLIARDS_TABLE_BLOCK_ENTITY) {
				@SuppressWarnings("unchecked")
				BlockEntityRendererFactory<T> nf = (BlockEntityRendererFactory<T>) (BlockEntityRendererFactory<?>)
					(BlockEntityRendererFactory<io.github.hiroaaaa.ballsports.sport.billiards.block.BilliardsTableBlockEntity>) NeoForgeBilliardsTableRenderer::new;
				event.registerBlockEntityRenderer(resolved, nf);
			} else {
				if (resolved == io.github.hiroaaaa.ballsports.core.registry.ModBlocks.XIANGQI_TABLE_BLOCK_ENTITY) {
					@SuppressWarnings("unchecked")
					BlockEntityRendererFactory<T> nf = (BlockEntityRendererFactory<T>) (BlockEntityRendererFactory<?>)
						(BlockEntityRendererFactory<io.github.hiroaaaa.ballsports.xiangqi.world.XiangqiTableBlockEntity>) NeoForgeXiangqiTableRenderer::new;
					event.registerBlockEntityRenderer(resolved, nf);
				} else if (resolved == io.github.hiroaaaa.ballsports.sport.soccer.Soccer.GOAL_NET_TYPE) {
					@SuppressWarnings("unchecked")
					BlockEntityRendererFactory<T> nf = (BlockEntityRendererFactory<T>) (BlockEntityRendererFactory<?>)
						(BlockEntityRendererFactory<io.github.hiroaaaa.ballsports.sport.soccer.block.SoccerGoalNetBlockEntity>) io.github.hiroaaaa.ballsports.neoforge.client.NeoForgeSoccerGoalNetRenderer::new;
					event.registerBlockEntityRenderer(resolved, nf);
				} else {
					event.registerBlockEntityRenderer(resolved, factory);
				}
			}
		});
	}

	@Override
	public void registerItemColor(ItemColorProvider provider, Item... items) {
		ITEM_COLOR_CALLBACKS.add(event -> event.register(provider, items));
	}

	@Override
	public void registerItemColor(ItemColorProvider provider, Supplier<Item> item) {
		ITEM_COLOR_CALLBACKS.add(event -> event.register(provider, item.get()));
	}

	@Override
	public <M extends ScreenHandler, U extends Screen & ScreenHandlerProvider<M>> void registerHandledScreen(
			ScreenHandlerType<M> type, ScreenFactory<M, U> factory) {
		SCREEN_CALLBACKS.add(event -> event.register(type, factory::create));
	}

	@Override
	public <M extends ScreenHandler, U extends Screen & ScreenHandlerProvider<M>> void registerHandledScreen(
			Supplier<ScreenHandlerType<M>> type, ScreenFactory<M, U> factory) {
		SCREEN_CALLBACKS.add(event -> event.register(type.get(), factory::create));
	}

	@Override
	public void registerHudRender(BiConsumer<DrawContext, Float> handler) {
		HUD_CALLBACKS.add(handler);
	}

	@Override
	public void registerEndClientTick(Consumer<MinecraftClient> handler) {
		NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post event) -> handler.accept(MinecraftClient.getInstance()));
	}

	@Override
	public void registerClientJoin(Runnable handler) {
		NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingIn event) -> handler.run());
	}

	@Override
	public void registerClientDisconnect(Runnable handler) {
		NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut event) -> handler.run());
	}

	@Override
	public void registerClientEntities(java.util.function.Consumer<net.minecraft.entity.Entity> added,
			java.util.function.Consumer<net.minecraft.entity.Entity> removed, Runnable unload) {
		NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST, false,
				net.neoforged.neoforge.event.entity.EntityJoinLevelEvent.class, event -> {
					if (event.getLevel().isClient()) added.accept(event.getEntity());
				});
		NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent event) -> {
			if (event.getLevel().isClient()) removed.accept(event.getEntity());
		});
		NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.level.LevelEvent.Unload event) -> {
			if (event.getLevel().isClient()) unload.run();
		});
	}

	@Override
	public void registerWorldRenderAfterTranslucent(
			BiConsumer<net.minecraft.client.util.math.MatrixStack, net.minecraft.util.math.Vec3d> handler) {
		NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.client.event.RenderLevelStageEvent event) -> {
			if (event.getStage() == net.neoforged.neoforge.client.event.RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS
					&& !io.github.hiroaaaa.ballsports.core.client.ShadowPass.active()) {
				handler.accept(event.getPoseStack(), event.getCamera().getPos());
			}
		});
	}

	@Override
	public void registerDiagCommand(Function<String, Integer> diagRunner, Function<Float, Integer> bendRunner) {
		NeoForge.EVENT_BUS.addListener((RegisterClientCommandsEvent event) ->
				event.getDispatcher().register(CommandManager.literal("ballsports")
						.then(CommandManager.literal("diag")
								.executes(ctx -> diagRunner.apply(""))
								.then(CommandManager.argument("note", StringArgumentType.greedyString())
										.executes(ctx -> diagRunner.apply(StringArgumentType.getString(ctx, "note")))))
						.then(CommandManager.literal("bend")
								.then(CommandManager.argument("degrees", FloatArgumentType.floatArg(-1.0F, 180.0F))
										.executes(ctx -> bendRunner.apply(FloatArgumentType.getFloat(ctx, "degrees")))))));
	}

	@Override
	public void registerPaddleModelWrapper() {
		wrapPaddleModel = true;
	}

	@Override
	public void initOptionalMaidClient() {
		io.github.hiroaaaa.ballsports.compat.maid.client.MaidPingPongClientCompat.registerClient();
	}
}
