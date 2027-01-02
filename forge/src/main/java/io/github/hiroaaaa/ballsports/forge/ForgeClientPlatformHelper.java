package io.github.hiroaaaa.ballsports.forge;

import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import io.github.hiroaaaa.ballsports.BallSportsMod;
import io.github.hiroaaaa.ballsports.sport.badminton.client.BadmintonRacketBakedModel;
import io.github.hiroaaaa.ballsports.sport.pingpong.client.PaddleBakedModel;
import io.github.hiroaaaa.ballsports.core.platform.ClientPlatformHelper;
import net.minecraft.block.Block;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.block.entity.BlockEntityType;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.color.item.ItemColorProvider;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.ingame.HandledScreens;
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
import net.minecraftforge.client.ForgeHooksClient;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.client.event.ModelEvent;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.client.event.RegisterColorHandlersEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import io.github.hiroaaaa.ballsports.core.client.GameHotkeyIsolator;
import io.github.hiroaaaa.ballsports.core.client.ThirdPartyHudSuppressor;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.client.event.ViewportEvent;
import io.github.hiroaaaa.ballsports.sport.volleyball.client.VolleyClient;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import org.lwjgl.opengl.GL11;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

/** Forge 1.20.1 客户端平台服务实现。 */
public final class ForgeClientPlatformHelper implements ClientPlatformHelper {

	private static final ModelIdentifier PADDLE_MODEL = new ModelIdentifier("ballsports", "pingpong_paddle", "inventory");
	private static final ModelIdentifier CUSTOM_PADDLE_MODEL = new ModelIdentifier("ballsports", "custom_pingpong_paddle", "inventory");
	private static final ModelIdentifier BADMINTON_RACKET_MODEL = new ModelIdentifier("ballsports", "badminton_racket", "inventory");

	private static final List<Supplier<Block>> CUTOUT_BLOCKS = new ArrayList<Supplier<Block>>();
	private static final List<KeyBinding> KEY_BINDINGS = new ArrayList<KeyBinding>();
	private static final List<Consumer<EntityRenderersEvent.RegisterRenderers>> RENDERER_CALLBACKS =
			new ArrayList<Consumer<EntityRenderersEvent.RegisterRenderers>>();
	private static final List<Consumer<RegisterColorHandlersEvent.Item>> ITEM_COLOR_CALLBACKS =
			new ArrayList<Consumer<RegisterColorHandlersEvent.Item>>();
	private static final List<Runnable> CLIENT_SETUP_CALLBACKS = new ArrayList<Runnable>();
	private static final List<BiConsumer<DrawContext, Float>> HUD_CALLBACKS = new ArrayList<BiConsumer<DrawContext, Float>>();

	private static boolean wrapPaddleModel;
	private static boolean busInitialized;

	public static void initModBus(IEventBus modBus) {
		if (busInitialized) {
			return;
		}
		busInitialized = true;
		// Register all lifecycle listeners together, before wiring gameplay events.
		modBus.addListener(ForgeClientPlatformHelper::onClientSetup);
		modBus.addListener((net.minecraftforge.client.event.RegisterClientReloadListenersEvent event) ->
				event.registerReloadListener((net.minecraft.resource.SynchronousResourceReloader) manager ->
						io.github.hiroaaaa.ballsports.card.client.FolioCardTextures.invalidate()));
		modBus.addListener(ForgeClientPlatformHelper::onRegisterRenderers);
		modBus.addListener(ForgeClientPlatformHelper::onRegisterKeyMappings);
		modBus.addListener(ForgeClientPlatformHelper::onRegisterItemColors);
		modBus.addListener(ForgeClientPlatformHelper::onModifyBakingResult);
		MinecraftForge.EVENT_BUS.addListener((ViewportEvent.ComputeCameraAngles event) -> {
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
		MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGHEST, false, RenderGuiOverlayEvent.Pre.class,
				ForgeClientPlatformHelper::onRenderGuiLayerPre);
		MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGHEST, false, RenderGuiEvent.Pre.class,
				ForgeClientPlatformHelper::onRenderGuiPreHighest);
		MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST, true, RenderGuiEvent.Pre.class,
				ForgeClientPlatformHelper::onRenderGuiPreLowest);
		MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGHEST, false, RenderGuiEvent.Post.class,
				ForgeClientPlatformHelper::onRenderGuiPostHighest);
		MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST, false, RenderGuiEvent.Post.class,
				ForgeClientPlatformHelper::onRenderGuiPost);
		MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST, true, TickEvent.RenderTickEvent.class,
				event -> {
					if (event.phase == TickEvent.Phase.END) ThirdPartyHudSuppressor.forceRestore(MinecraftClient.getInstance());
				});
		MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGHEST, false,
				net.minecraftforge.client.event.ScreenEvent.KeyPressed.Pre.class, event -> {
					MinecraftClient mc = MinecraftClient.getInstance();
					if (GameHotkeyIsolator.onScreenKeyPressed(mc, event.getScreen(),
							event.getKeyCode(), event.getScanCode(), event.getModifiers())) {
						event.setCanceled(true);
					}
				});
		MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGHEST, false,
				net.minecraftforge.client.event.ScreenEvent.KeyReleased.Pre.class, event -> {
					MinecraftClient mc = MinecraftClient.getInstance();
					if (GameHotkeyIsolator.onScreenKeyReleased(mc, event.getScreen(),
							event.getKeyCode(), event.getScanCode(), event.getModifiers())) {
						event.setCanceled(true);
					}
				});
		MinecraftForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut event) -> {
			GameHotkeyIsolator.reset();
			ThirdPartyHudSuppressor.forceRestore(MinecraftClient.getInstance());
		});
		MinecraftForge.EVENT_BUS.addListener((TickEvent.ClientTickEvent event) -> {
			if (event.phase == TickEvent.Phase.END) ThirdPartyHudSuppressor.forceRestore(MinecraftClient.getInstance());
		});
	}

	@SuppressWarnings("deprecation")
	private static void onClientSetup(FMLClientSetupEvent event) {
		io.github.hiroaaaa.ballsports.card.client.FolioClient.registerCodex(
				io.github.hiroaaaa.ballsports.card.client.FolioCodexScreen::open);
		event.enqueueWork(() -> {
			for (int i = 0; i < CUTOUT_BLOCKS.size(); i++) {
				RenderLayers.setRenderLayer(CUTOUT_BLOCKS.get(i).get(), RenderLayer.getCutout());
			}
			for (int i = 0; i < CLIENT_SETUP_CALLBACKS.size(); i++) {
				CLIENT_SETUP_CALLBACKS.get(i).run();
			}
		});
	}

	private static void onRegisterRenderers(EntityRenderersEvent.RegisterRenderers event) {
		for (int i = 0; i < RENDERER_CALLBACKS.size(); i++) {
			RENDERER_CALLBACKS.get(i).accept(event);
		}
	}

	private static void onRegisterKeyMappings(RegisterKeyMappingsEvent event) {
		for (int i = 0; i < KEY_BINDINGS.size(); i++) {
			event.register(KEY_BINDINGS.get(i));
		}
	}

	private static void onRegisterItemColors(RegisterColorHandlersEvent.Item event) {
		for (int i = 0; i < ITEM_COLOR_CALLBACKS.size(); i++) {
			ITEM_COLOR_CALLBACKS.get(i).accept(event);
		}
	}

	private static void onRenderGuiLayerPre(RenderGuiOverlayEvent.Pre event) {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (ThirdPartyHudSuppressor.shouldCancelLayer(mc, event.getOverlay().id().getNamespace())) {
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
		ThirdPartyHudSuppressor.endHideGuiBracket(mc);
		if (HUD_CALLBACKS.isEmpty() || !io.github.hiroaaaa.ballsports.core.client.BallSportsClient.hasVisibleModHud(mc)) {
			return;
		}
		final DrawContext graphics = event.getGuiGraphics();
		final float partialTick = event.getPartialTick();
		final float z = HudPriority.resolveTopmostZ(ForgeHooksClient.getGuiFarPlane());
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
			for (int i = 0; i < HUD_CALLBACKS.size(); i++) {
				HUD_CALLBACKS.get(i).accept(graphics, partialTick);
			}
		});
	}

	private static void onModifyBakingResult(ModelEvent.ModifyBakingResult event) {
		if (!wrapPaddleModel) {
			return;
		}
		Map<Identifier, BakedModel> models = event.getModels();
		BakedModel mainPaddle = models.get(PADDLE_MODEL);
		if (mainPaddle != null && !(mainPaddle instanceof PaddleBakedModel)) {
			models.put(PADDLE_MODEL, new PaddleBakedModel(mainPaddle, true));
			BallSportsMod.LOGGER.info("[ballsports] Forge 球拍模型已替换为 3D 烘焙模型（pingpong_paddle）");
		}
		BakedModel customPaddle = models.get(CUSTOM_PADDLE_MODEL);
		if (customPaddle != null && !(customPaddle instanceof PaddleBakedModel)) {
			PaddleBakedModel wrappedCustom = PaddleBakedModel.forCustomPaddle(customPaddle);
			if (wrappedCustom != null) {
				models.put(CUSTOM_PADDLE_MODEL, wrappedCustom);
				BallSportsMod.LOGGER.info("[ballsports] Forge 定制双面球拍模型已替换为 3D 烘焙模型（custom_pingpong_paddle）");
			}
		}
		BakedModel badmintonRacket = models.get(BADMINTON_RACKET_MODEL);
		if (badmintonRacket != null) {
			models.put(BADMINTON_RACKET_MODEL, new BadmintonRacketBakedModel(badmintonRacket, true));
			BallSportsMod.LOGGER.info("[ballsports] Forge 羽毛球拍模型已替换为 3D 烘焙模型（badminton_racket）");
		}
	}

	@Override
	public void registerS2C(Identifier channel, Consumer<PacketByteBuf> handler) {
		ForgePlatformHelper.registerS2CHandler(channel, handler);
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
	@SuppressWarnings("unchecked")
	public <T extends BlockEntity> void registerBlockEntityRenderer(Supplier<BlockEntityType<T>> type,
																	BlockEntityRendererFactory<T> factory) {
		RENDERER_CALLBACKS.add(event -> {
			BlockEntityType<T> resolved = type.get();
			if (resolved == io.github.hiroaaaa.ballsports.core.registry.ModBlocks.CARD_TABLE_BLOCK_ENTITY) {
				event.registerBlockEntityRenderer(
						(BlockEntityType<io.github.hiroaaaa.ballsports.card.CardTableBlockEntity>) resolved,
						io.github.hiroaaaa.ballsports.forge.client.ForgeCardTableRenderer::new);
				return;
			}
			if (resolved == io.github.hiroaaaa.ballsports.core.registry.ModBlocks.XIANGQI_TABLE_BLOCK_ENTITY) {
				event.registerBlockEntityRenderer(
						(BlockEntityType<io.github.hiroaaaa.ballsports.xiangqi.world.XiangqiTableBlockEntity>) resolved,
						io.github.hiroaaaa.ballsports.forge.client.ForgeXiangqiTableRenderer::new);
				return;
			}
			if (resolved == io.github.hiroaaaa.ballsports.core.registry.ModBlocks.BILLIARDS_TABLE_BLOCK_ENTITY) {
				event.registerBlockEntityRenderer(
						(BlockEntityType<io.github.hiroaaaa.ballsports.sport.billiards.block.BilliardsTableBlockEntity>) resolved,
						io.github.hiroaaaa.ballsports.forge.client.ForgeBilliardsTableRenderer::new);
				return;
			}
			if (resolved == io.github.hiroaaaa.ballsports.core.registry.ModBlocks.MAHJONG_TABLE_BLOCK_ENTITY) {
				event.registerBlockEntityRenderer(
						(BlockEntityType<io.github.hiroaaaa.ballsports.mahjong.world.MahjongTableBlockEntity>) resolved,
						io.github.hiroaaaa.ballsports.forge.client.ForgeMahjongTableRenderer::new);
				return;
			}
			if (resolved == io.github.hiroaaaa.ballsports.moleroulette.MoleRoulette.MACHINE_TYPE) {
				event.registerBlockEntityRenderer(
						(BlockEntityType<io.github.hiroaaaa.ballsports.moleroulette.MoleRouletteBlockEntity>) resolved,
						io.github.hiroaaaa.ballsports.forge.client.ForgeMoleRouletteRenderer::new);
				return;
			}
			event.registerBlockEntityRenderer(resolved, factory);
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
		CLIENT_SETUP_CALLBACKS.add(() -> HandledScreens.register(type, factory::create));
	}

	@Override
	public <M extends ScreenHandler, U extends Screen & ScreenHandlerProvider<M>> void registerHandledScreen(
			Supplier<ScreenHandlerType<M>> type, ScreenFactory<M, U> factory) {
		CLIENT_SETUP_CALLBACKS.add(() -> HandledScreens.register(type.get(), factory::create));
	}

	@Override
	public void registerHudRender(BiConsumer<DrawContext, Float> handler) {
		HUD_CALLBACKS.add(handler);
	}

	@Override
	public void registerEndClientTick(Consumer<MinecraftClient> handler) {
		MinecraftForge.EVENT_BUS.addListener((TickEvent.ClientTickEvent event) -> {
			if (event.phase == TickEvent.Phase.END) {
				handler.accept(MinecraftClient.getInstance());
			}
		});
	}

	@Override
	public void registerClientJoin(Runnable handler) {
		MinecraftForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingIn event) -> handler.run());
	}

	@Override
	public void registerClientDisconnect(Runnable handler) {
		MinecraftForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut event) -> handler.run());
	}

	@Override
	public void registerWorldRenderAfterTranslucent(
			BiConsumer<net.minecraft.client.util.math.MatrixStack, net.minecraft.util.math.Vec3d> handler) {
		MinecraftForge.EVENT_BUS.addListener((net.minecraftforge.client.event.RenderLevelStageEvent event) -> {
			if (event.getStage() == net.minecraftforge.client.event.RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS
					&& !io.github.hiroaaaa.ballsports.core.client.ShadowPass.active()) {
				handler.accept(event.getPoseStack(), event.getCamera().getPos());
			}
		});
	}

	@Override
	public void registerDiagCommand(Function<String, Integer> diagRunner, Function<Float, Integer> bendRunner) {
		MinecraftForge.EVENT_BUS.addListener((RegisterClientCommandsEvent event) ->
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
