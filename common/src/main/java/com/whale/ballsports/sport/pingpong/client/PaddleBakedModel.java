package com.whale.ballsports.sport.pingpong.client;

import com.whale.ballsports.sport.pingpong.equipment.BladeType;
import com.whale.ballsports.sport.pingpong.equipment.PaddleConfig;
import com.whale.ballsports.sport.pingpong.item.CustomPingPongPaddleItem;
import com.whale.ballsports.sport.pingpong.item.PingPongPaddleItem;
import net.minecraft.block.BlockState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.model.BakedModel;
import net.minecraft.client.render.model.BakedQuad;
import net.minecraft.client.render.model.json.ModelOverrideList;
import net.minecraft.client.render.model.json.ModelTransformation;
import net.minecraft.client.texture.Sprite;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.LivingEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.random.Random;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 球拍 3D 自定义烘焙模型：采用纯原版 {@link BakedQuad} 生成真实竞赛级 FL 横板立体几何体。
 *
 * <p>特性：
 * <ol>
 *   <li>共享顶点 7 切片 FL 放样拍柄（Loft Mesh）：平滑连续收腰 + 顶部斜面贴合底板木芯，零台阶与零断层；</li>
 *   <li>五层立体拍头：贯通底板木芯（含两翼弧形原木拍肩与斯蒂卡 CL 双红夹层）、平直切齐海绵层与倒角双面胶皮；</li>
 *   <li>全部 7 款名板 + 经典原木/可染色拍 + 女仆拍独立拼色纵纹、正背标牌与金属尾标；</li>
 *   <li>显式 {@link #packAbgr(int)} 顶点色搭配纯白/高亮度中性 UV，绝不将深色底纹与 tintIndex 叠乘造成发黑发脏。</li>
 * </ol>
 */
public final class PaddleBakedModel implements BakedModel {

	/** 模型像素转归一化方块空间（0~1） */
	private static final float PX = 1.0F / 16.0F;
	private static final float CX = 8.0F;
	private static final float CZ = 8.0F;

	/** 底板木芯、海绵与胶皮分层厚度（模型像素，总拍头厚度 = 0.90，明显薄于 1.48 级立体拍柄） */
	public static final float CORE_HALF = 0.19F;
	public static final float SPONGE_THICK = 0.13F;
	public static final float RUBBER_THICK = 0.13F;
	public static final float HEAD_TOTAL_THICK = (CORE_HALF + SPONGE_THICK + RUBBER_THICK) * 2.0F;
	public static final float RUBBER_CUT_Y = 6.34F;

	/** 缩放锚点位于 FL 握柄主握区中心，保证 2.8x 巨型女仆拍依然严丝合缝握在掌心 */
	private static final float SCALE_ANCHOR_X = 8.0F;
	private static final float SCALE_ANCHOR_Y = 2.8F;
	private static final float SCALE_ANCHOR_Z = 8.0F;

	/** 7 个严格共享顶点的 FL 横板拍柄放样截面 [y, width, thickness] */
	public static final float[][] FL_SLICES = {
		{0.20F, 2.10F, 1.52F},
		{1.10F, 1.94F, 1.49F},
		{2.20F, 1.78F, 1.46F},
		{3.50F, 1.66F, 1.42F},
		{4.80F, 1.60F, 1.38F},
		{5.85F, 1.66F, 1.34F},
		{6.22F, 1.60F, 0.42F}
	};

	/** 拍头水平切片轮廓（从 y=5.65 拍肩根部顺滑扩展至 y=15.75 拍顶，y=6.34 处为胶皮平直切齐线） */
	private static final float[] HEAD_Y = {
		5.65F, 5.95F, 6.34F, 6.75F, 7.30F, 8.05F, 8.95F, 9.95F,
		11.15F, 12.35F, 13.45F, 14.35F, 15.05F, 15.52F, 15.75F
	};
	private static final float[] HEAD_HW = {
		0.82F, 1.24F, 1.85F, 2.68F, 3.46F, 4.08F, 4.44F, 4.54F,
		4.50F, 4.24F, 3.74F, 3.04F, 2.22F, 1.38F, 0.72F
	};
	private static final int HEAD_RUBBER_START_SLICE = 2; // HEAD_Y[2] == 6.34F

	/** 12 站对称圆润扁椭圆截面归一化 X 坐标，覆盖 7 段纵纹与两侧露木芯 */
	private static final float[] HANDLE_U = {
		-1.00F, -0.84F, -0.60F, -0.34F, -0.25F, -0.19F,
		0.19F, 0.25F, 0.34F, 0.60F, 0.84F, 1.00F
	};

	/** 专用于顶点着色的 32×32 高亮度中性表面图集四象限 UV（0..16 模型语义） */
	public static final float[] UV_WHITE = {0.0F, 0.0F, 8.0F, 8.0F};
	public static final float[] UV_RUBBER = {8.0F, 0.0F, 16.0F, 8.0F};
	public static final float[] UV_WOOD_NEUTRAL = {0.0F, 8.0F, 8.0F, 16.0F};
	public static final float[] UV_METAL = {8.0F, 8.0F, 16.0F, 16.0F};

	private static final int BLACK_RUBBER_RGB = 0x222428;
	private static final int MAID_RUBBER_FRONT_RGB = 0xDF4478;
	private static final int CL_RED_PLY_RGB = 0xA82428;

	/** 球拍 3D 外观配色方案（7 款名板 + 经典原木/染色 + 女仆专用）。 */
	public static final class HandlePalette {
		public final int outerColor;
		public final int stripeColor;
		public final int stripeAccentColor;
		public final int centerColor;
		public final int woodCoreColor;
		public final int wingColor;
		public final int spongeColor;
		public final int frontEmblemRimColor;
		public final int frontEmblemCoreColor;
		public final int backHoloColor;
		public final int buttTagBgColor;
		public final int buttTagAccentColor;
		public final int defaultFrontRubberRgb;
		public final boolean clRedPly;
		public final boolean oversizedDefHead;

		public HandlePalette(int outerColor, int stripeColor, int stripeAccentColor, int centerColor,
							 int woodCoreColor, int wingColor, int spongeColor,
							 int frontEmblemRimColor, int frontEmblemCoreColor, int backHoloColor,
							 int buttTagBgColor, int buttTagAccentColor, int defaultFrontRubberRgb,
							 boolean clRedPly, boolean oversizedDefHead) {
			this.outerColor = outerColor;
			this.stripeColor = stripeColor;
			this.stripeAccentColor = stripeAccentColor;
			this.centerColor = centerColor;
			this.woodCoreColor = woodCoreColor;
			this.wingColor = wingColor;
			this.spongeColor = spongeColor;
			this.frontEmblemRimColor = frontEmblemRimColor;
			this.frontEmblemCoreColor = frontEmblemCoreColor;
			this.backHoloColor = backHoloColor;
			this.buttTagBgColor = buttTagBgColor;
			this.buttTagAccentColor = buttTagAccentColor;
			this.defaultFrontRubberRgb = defaultFrontRubberRgb;
			this.clRedPly = clRedPly;
			this.oversizedDefHead = oversizedDefHead;
		}
	}

	private static final HandlePalette PALETTE_CLASSIC = new HandlePalette(
			0x7D502D, 0xDFC295, 0xDFC295, 0x4D2E18,
			0xE0C497, 0xDFC295, 0xEE9E4C,
			0xDFC295, 0x8A4E24, 0xC8B088,
			0xD4B483, 0x6A4020, PingPongPaddleItem.DEFAULT_RUBBER_COLOR, false, false);

	private static final HandlePalette PALETTE_MAID = new HandlePalette(
			0xD9AE88, 0xF8DCE4, 0xFFFFFF, 0xE88AA8,
			0xE6CBA2, 0xE4C59B, 0xF4A8B8,
			0xFFFFFF, 0xE06B92, 0xF09BB8,
			0xF0F2F5, 0xE06B92, MAID_RUBBER_FRONT_RGB, false, false);

	private static final HandlePalette PALETTE_VISCARIA = new HandlePalette(
			0x3C4148, 0x5BB5D5, 0xD8BE86, 0x4A5562,
			0xDFC295, 0xD9BA8A, 0xF0A858,
			0xD8BE86, 0x1A202C, 0x3AC4E8,
			0xCFD6DE, 0x3C78A8, PingPongPaddleItem.CUSTOM_RED_RUBBER_COLOR, false, false);

	private static final HandlePalette PALETTE_FAN_ZHENDONG = new HandlePalette(
			0x353B45, 0x3498DB, 0x1F5DA0, 0x2A303B,
			0xDEC193, 0xD7B887, 0xEF9B4C,
			0xCFD6DE, 0x1E242E, 0x46B6EB,
			0xCFD6DE, 0x2874C8, PingPongPaddleItem.CUSTOM_RED_RUBBER_COLOR, false, false);

	private static final HandlePalette PALETTE_MIZUTANI = new HandlePalette(
			0x23252A, 0xECEFF2, 0xECEFF2, 0xA9242A,
			0xE0C497, 0xDAC090, 0xF3B162,
			0xECEFF2, 0xA9242A, 0x4CC0E0,
			0xD6DCE2, 0xA9242A, PingPongPaddleItem.CUSTOM_RED_RUBBER_COLOR, false, false);

	private static final HandlePalette PALETTE_LONG_5 = new HandlePalette(
			0x222328, 0xE2AE3B, 0xC2272A, 0x2E2A26,
			0xDEC092, 0xD8B785, 0xE87C38,
			0xE2AE3B, 0x18191D, 0xD89C38,
			0xB82226, 0xE5B84B, PingPongPaddleItem.CUSTOM_RED_RUBBER_COLOR, false, false);

	private static final HandlePalette PALETTE_JOO_SAEHYUK = new HandlePalette(
			0xC9A172, 0x4E2E1A, 0xE2C89D, 0x752C26,
			0xDAB686, 0xD7B484, 0xEC8E48,
			0xB82428, 0x1E1B1A, 0xC88A52,
			0xCFD5DC, 0x1E1E22, PingPongPaddleItem.CUSTOM_RED_RUBBER_COLOR, false, true);

	private static final HandlePalette PALETTE_SUPER_ZLC = new HandlePalette(
			0x1E222B, 0xE5BC4E, 0x265FB5, 0x252E3F,
			0xDFC396, 0xD8B989, 0xF4A950,
			0xE5BC4E, 0x151820, 0x5CC8F0,
			0xDFC068, 0x265FB5, PingPongPaddleItem.CUSTOM_RED_RUBBER_COLOR, false, false);

	private static final HandlePalette PALETTE_STIGA_CLIPPER = new HandlePalette(
			0x8A3229, 0xE0C088, 0xE0C088, 0x472419,
			0xE2C89D, 0xDBBD8E, 0xF2AE52,
			0xC92B2E, 0xE4E8EE, 0xD45542,
			0xD8DDE3, 0xB82226, PingPongPaddleItem.CUSTOM_RED_RUBBER_COLOR, true, false);

	/** 返回经典球拍配色方案（供单元测试与外部校验使用）。 */
	public static HandlePalette classicPalette() {
		return PALETTE_CLASSIC;
	}

	/** 返回女仆球拍配色方案（供单元测试与外部校验使用）。 */
	public static HandlePalette maidPalette() {
		return PALETTE_MAID;
	}

	/** 根据底板枚举返回高还原度实物 3D 配色方案。 */
	public static HandlePalette paletteForBlade(BladeType blade) {
		if (blade == null) {
			return PALETTE_VISCARIA;
		}
		switch (blade) {
			case VISCARIA:
				return PALETTE_VISCARIA;
			case FAN_ZHENDONG_ALC:
				return PALETTE_FAN_ZHENDONG;
			case MIZUTANI_JUN_ZLC:
				return PALETTE_MIZUTANI;
			case HURRICANE_LONG_5:
				return PALETTE_LONG_5;
			case JOO_SAEHYUK:
				return PALETTE_JOO_SAEHYUK;
			case SUPER_ZLC:
				return PALETTE_SUPER_ZLC;
			case STIGA_CLIPPER:
				return PALETTE_STIGA_CLIPPER;
			default:
				return PALETTE_VISCARIA;
		}
	}

	/**
	 * 将 0xRRGGBB 打包为小端序 BakedQuad 顶点色 ABGR（0xAABBGGRR），彻底杜绝 ARGB 红蓝反转。
	 */
	public static int packAbgr(int rgb) {
		return 0xFF000000 | ((rgb & 0xFF) << 16) | (rgb & 0xFF00) | ((rgb >> 16) & 0xFF);
	}

	/** 供单元测试无头校验用的纯几何四边形接收器。 */
	public interface QuadConsumer {
		void accept(float[] uv, Direction dir,
					float x0, float y0, float z0,
					float x1, float y1, float z1,
					float x2, float y2, float z2,
					float x3, float y3, float z3,
					int rgb, int tintIndex);
	}

	private final BakedModel original;
	private final Sprite sprite;
	private final int redRubberTintIndex;
	private final boolean tintHandleCenter;
	private final boolean swappedFaces;
	private final float modelScale;
	private final HandlePalette palette;
	private final ModelOverrideList customOverrides;
	private volatile List<BakedQuad> cachedQuads;

	public PaddleBakedModel(BakedModel original) {
		this(original, 0, true, false, 1.0F, PALETTE_CLASSIC, true);
	}

	public PaddleBakedModel(BakedModel original, boolean tintableRubber) {
		this(original, tintableRubber ? 0 : -1, false, false, 1.0F,
				tintableRubber ? PALETTE_CLASSIC : PALETTE_MAID, tintableRubber);
	}

	public PaddleBakedModel(BakedModel original, boolean tintableRubber, float modelScale) {
		this(original, tintableRubber ? 0 : -1, false, false, modelScale,
				tintableRubber ? PALETTE_CLASSIC : PALETTE_MAID, tintableRubber);
	}

	/** 构造双面定制球拍：为 7 款名板 × 正反倒板预置精确 ABGR 烘焙变体（完全脱离 tintIndex=0 污染）。 */
	public static PaddleBakedModel forCustomPaddle(BakedModel original) {
		if (original == null) {
			return null;
		}
		if (original instanceof PaddleBakedModel) {
			return (PaddleBakedModel) original;
		}
		BladeType[] blades = BladeType.values();
		PaddleBakedModel[][] variants = new PaddleBakedModel[blades.length][2];
		for (int i = 0; i < blades.length; i++) {
			HandlePalette pal = paletteForBlade(blades[i]);
			variants[i][0] = new PaddleBakedModel(original, 1, false, false, 1.0F, pal, null);
			variants[i][1] = new PaddleBakedModel(original, 1, false, true, 1.0F, pal, null);
		}
		return new PaddleBakedModel(original, 1, false, false, 1.0F, PALETTE_VISCARIA,
				new CustomPaddleOverrideList(variants));
	}

	/** 定制球拍物品染色通道：仅 tintIndex=1 染深红胶皮（手柄与木芯使用 direct ABGR + tintIndex=-1）。 */
	public static int customItemColor(ItemStack stack, int tintIndex) {
		if (tintIndex == 0 && stack != null && stack.getItem() instanceof CustomPingPongPaddleItem) {
			return 0xFF000000 | ((CustomPingPongPaddleItem) stack.getItem()).getColor(stack);
		}
		if (tintIndex == 1) {
			return 0xFF000000 | PingPongPaddleItem.CUSTOM_RED_RUBBER_COLOR;
		}
		return -1;
	}

	/** 返回当前朝向配置下的 [frontTintIndex, backTintIndex]，保证红面恒受着色、黑面恒用曜石黑。 */
	public static int[] resolveFaceTints(boolean swappedFaces, int redRubberTintIndex) {
		int frontTint = swappedFaces ? -1 : redRubberTintIndex;
		int backTint = swappedFaces ? redRubberTintIndex : -1;
		return new int[]{frontTint, backTint};
	}

	private PaddleBakedModel(BakedModel original, int redRubberTintIndex, boolean tintHandleCenter,
							 boolean swappedFaces, float modelScale, HandlePalette palette, boolean withClassicOverrides) {
		this(original, redRubberTintIndex, tintHandleCenter, swappedFaces, modelScale, palette,
				withClassicOverrides ? buildClassicOverrides(original, redRubberTintIndex, swappedFaces, modelScale, palette) : null);
	}

	private static ModelOverrideList buildClassicOverrides(BakedModel original, int redRubberTintIndex,
														   boolean swappedFaces, float modelScale,
														   HandlePalette palette) {
		PaddleBakedModel undyed = new PaddleBakedModel(original, redRubberTintIndex, false, swappedFaces, modelScale, palette, null);
		PaddleBakedModel dyed = new PaddleBakedModel(original, redRubberTintIndex, true, swappedFaces, modelScale, palette, null);
		return new ClassicPaddleOverrideList(undyed, dyed);
	}

	private PaddleBakedModel(BakedModel original, int redRubberTintIndex, boolean tintHandleCenter,
							 boolean swappedFaces, float modelScale, HandlePalette palette,
							 ModelOverrideList overrideList) {
		BakedModel unwrapped = (original instanceof PaddleBakedModel) ? ((PaddleBakedModel) original).original : original;
		this.original = unwrapped;
		this.sprite = resolveSafeSprite(unwrapped);
		this.redRubberTintIndex = redRubberTintIndex;
		this.tintHandleCenter = tintHandleCenter;
		this.swappedFaces = swappedFaces;
		this.modelScale = modelScale > 0.01F ? modelScale : 1.0F;
		this.palette = palette != null ? palette : PALETTE_CLASSIC;
		this.customOverrides = overrideList;
	}

	public boolean isSwappedFaces() {
		return this.swappedFaces;
	}

	public int getRedRubberTintIndex() {
		return this.redRubberTintIndex;
	}

	private static Sprite resolveSafeSprite(BakedModel model) {
		Sprite s = model != null ? model.getParticleSprite() : null;
		if (s != null) {
			return s;
		}
		MinecraftClient client = MinecraftClient.getInstance();
		if (client != null && client.getBakedModelManager() != null) {
			BakedModel missing = client.getBakedModelManager().getMissingModel();
			if (missing != null && missing.getParticleSprite() != null) {
				return missing.getParticleSprite();
			}
		}
		return null;
	}

	private static final class CustomPaddleOverrideList extends ModelOverrideList {
		private final PaddleBakedModel[][] variants;

		CustomPaddleOverrideList(PaddleBakedModel[][] variants) {
			super();
			this.variants = variants;
		}

		@Override
		public BakedModel apply(BakedModel model, ItemStack stack, ClientWorld world,
								LivingEntity entity, int seed) {
			PaddleConfig cfg = (stack != null && !stack.isEmpty() && stack.getItem() instanceof CustomPingPongPaddleItem)
					? CustomPingPongPaddleItem.getConfig(stack)
					: PaddleConfig.DEFAULT;
			BladeType blade = cfg != null ? cfg.blade() : BladeType.VISCARIA;
			int idx = blade.id >= 0 && blade.id < this.variants.length ? blade.id : 0;
			int side = (cfg != null && cfg.isBackhandSideActive()) ? 1 : 0;
			return this.variants[idx][side];
		}
	}

	private static final class ClassicPaddleOverrideList extends ModelOverrideList {
		private final PaddleBakedModel undyed;
		private final PaddleBakedModel dyed;

		ClassicPaddleOverrideList(PaddleBakedModel undyed, PaddleBakedModel dyed) {
			super();
			this.undyed = undyed;
			this.dyed = dyed;
		}

		@Override
		public BakedModel apply(BakedModel model, ItemStack stack, ClientWorld world,
								LivingEntity entity, int seed) {
			if (stack != null && !stack.isEmpty() && stack.getItem() instanceof PingPongPaddleItem) {
				if (((PingPongPaddleItem) stack.getItem()).hasCustomColor(stack)) {
					return this.dyed;
				}
			}
			return this.undyed;
		}
	}

	@Override
	public List<BakedQuad> getQuads(BlockState state, Direction face, Random random) {
		if (face != null) {
			return Collections.emptyList();
		}
		List<BakedQuad> quads = this.cachedQuads;
		if (quads == null) {
			quads = bakeQuads();
			this.cachedQuads = quads;
		}
		return quads;
	}

	private List<BakedQuad> bakeQuads() {
		List<BakedQuad> out = new ArrayList<>(512);
		emitFullGeometry(this.palette, this.redRubberTintIndex, this.swappedFaces, this.tintHandleCenter,
				(uv, dir, x0, y0, z0, x1, y1, z1, x2, y2, z2, x3, y3, z3, rgb, tintIndex) ->
						emitQuad(out, uv, dir, x0, y0, z0, x1, y1, z1, x2, y2, z2, x3, y3, z3, rgb, tintIndex));
		return Collections.unmodifiableList(out);
	}

	/** 供运行时烘焙与纯 Java 单元测试共用的 3D FL 球拍几何生成管线。 */
	public static void emitFullGeometry(HandlePalette pal, int redRubberTintIndex,
										boolean swappedFaces, boolean tintHandleCenter,
										QuadConsumer out) {
		QuadConsumer directedOut = (uv, hintDir, x0, y0, z0, x1, y1, z1, x2, y2, z2, x3, y3, z3, rgb, tintIndex) -> {
			float[] n = computeQuadNormal(x0, y0, z0, x1, y1, z1, x2, y2, z2, x3, y3, z3);
			Direction resolved = n[3] > 1.0e-6F ? resolveQuadDirection(n[0], n[1], n[2], hintDir) : hintDir;
			out.accept(uv, resolved, x0, y0, z0, x1, y1, z1, x2, y2, z2, x3, y3, z3, rgb, tintIndex);
		};
		buildHead(pal, redRubberTintIndex, swappedFaces, directedOut);
		buildFlHandle(pal, tintHandleCenter, directedOut);
		buildHandleEmblems(pal, directedOut);
	}

	private static float headHalfWidth(int sliceIdx, HandlePalette pal) {
		float base = HEAD_HW[sliceIdx];
		if (!pal.oversizedDefHead || sliceIdx == 0) {
			return base;
		}
		return base + (base - HEAD_HW[0]) * 0.055F;
	}

	/** 五层立体拍头：贯通木芯 + 弧形原木拍肩 + 平直切齐海绵 + 双面海绵倒角胶皮。 */
	private static void buildHead(HandlePalette pal, int redRubberTintIndex, boolean swappedFaces, QuadConsumer out) {
		float coreZ0 = CZ - CORE_HALF;
		float coreZ1 = CZ + CORE_HALF;
		float frontSpongeZ = coreZ1 + SPONGE_THICK;
		float backSpongeZ = coreZ0 - SPONGE_THICK;
		float frontRubberZ = frontSpongeZ + RUBBER_THICK;
		float backRubberZ = backSpongeZ - RUBBER_THICK;

		int[] faceTints = resolveFaceTints(swappedFaces, redRubberTintIndex);
		int frontTint = faceTints[0];
		int backTint = faceTints[1];
		int frontRubberRgb = swappedFaces ? BLACK_RUBBER_RGB : (frontTint >= 0 ? 0xFFFFFF : pal.defaultFrontRubberRgb);
		int backRubberRgb = swappedFaces ? (backTint >= 0 ? 0xFFFFFF : pal.defaultFrontRubberRgb) : BLACK_RUBBER_RGB;

		// 1. 连续水平切片放样贯通木芯（y=5.65..6.34 显露原木拍肩，y=6.34..15.75 外露 0.38 木芯边缘）
		for (int i = 0; i < HEAD_Y.length - 1; i++) {
			float y0 = HEAD_Y[i];
			float y1 = HEAD_Y[i + 1];
			float hw0 = headHalfWidth(i, pal);
			float hw1 = headHalfWidth(i + 1, pal);
			int faceRgb = (i < HEAD_RUBBER_START_SLICE) ? pal.wingColor : pal.woodCoreColor;

			out.accept(UV_WOOD_NEUTRAL, Direction.SOUTH,
					CX - hw0, y0, coreZ1, CX + hw0, y0, coreZ1,
					CX + hw1, y1, coreZ1, CX - hw1, y1, coreZ1, faceRgb, -1);
			out.accept(UV_WOOD_NEUTRAL, Direction.NORTH,
					CX - hw0, y0, coreZ0, CX - hw1, y1, coreZ0,
					CX + hw1, y1, coreZ0, CX + hw0, y0, coreZ0, faceRgb, -1);

			emitWoodRimSegment(out, pal, false, CX - hw0, y0, CX - hw1, y1, coreZ0, coreZ1);
			emitWoodRimSegment(out, pal, true, CX + hw0, y0, CX + hw1, y1, coreZ0, coreZ1);
		}
		// 拍头底缘（拍肩根部封闭）与拍顶帽封闭
		float hwTop = headHalfWidth(HEAD_Y.length - 1, pal);
		emitWoodRimCap(out, pal, Direction.UP, CX - hwTop, CX + hwTop, HEAD_Y[HEAD_Y.length - 1], coreZ0, coreZ1);

		// 2. 平直切齐海绵与胶皮（下缘严格平直于 y = 6.34F，露出下方两翼原木拍肩）
		float cutHw = headHalfWidth(HEAD_RUBBER_START_SLICE, pal);
		// 下缘平直横切面（DOWN）：海绵边 + 胶皮斜边
		out.accept(UV_WHITE, Direction.DOWN,
				CX - cutHw, RUBBER_CUT_Y, coreZ1, CX + cutHw, RUBBER_CUT_Y, coreZ1,
				CX + cutHw, RUBBER_CUT_Y, frontSpongeZ, CX - cutHw, RUBBER_CUT_Y, frontSpongeZ,
				pal.spongeColor, -1);
		out.accept(UV_WHITE, Direction.DOWN,
				CX - cutHw, RUBBER_CUT_Y, backSpongeZ, CX + cutHw, RUBBER_CUT_Y, backSpongeZ,
				CX + cutHw, RUBBER_CUT_Y, coreZ0, CX - cutHw, RUBBER_CUT_Y, coreZ0,
				pal.spongeColor, -1);
		out.accept(UV_RUBBER, Direction.DOWN,
				CX - cutHw, RUBBER_CUT_Y, frontSpongeZ, CX + cutHw, RUBBER_CUT_Y, frontSpongeZ,
				CX + cutHw, RUBBER_CUT_Y, frontRubberZ, CX - cutHw, RUBBER_CUT_Y, frontRubberZ,
				frontRubberRgb, frontTint);
		out.accept(UV_RUBBER, Direction.DOWN,
				CX - cutHw, RUBBER_CUT_Y, backRubberZ, CX + cutHw, RUBBER_CUT_Y, backRubberZ,
				CX + cutHw, RUBBER_CUT_Y, backSpongeZ, CX - cutHw, RUBBER_CUT_Y, backSpongeZ,
				backRubberRgb, backTint);

		for (int i = HEAD_RUBBER_START_SLICE; i < HEAD_Y.length - 1; i++) {
			float y0 = HEAD_Y[i];
			float y1 = HEAD_Y[i + 1];
			float hw0 = headHalfWidth(i, pal);
			float hw1 = headHalfWidth(i + 1, pal);

			// 正反海绵边带（左右侧）
			out.accept(UV_WHITE, Direction.WEST,
					CX - hw0, y0, coreZ1, CX - hw0, y0, frontSpongeZ,
					CX - hw1, y1, frontSpongeZ, CX - hw1, y1, coreZ1, pal.spongeColor, -1);
			out.accept(UV_WHITE, Direction.EAST,
					CX + hw0, y0, coreZ1, CX + hw1, y1, coreZ1,
					CX + hw1, y1, frontSpongeZ, CX + hw0, y0, frontSpongeZ, pal.spongeColor, -1);
			out.accept(UV_WHITE, Direction.WEST,
					CX - hw0, y0, backSpongeZ, CX - hw0, y0, coreZ0,
					CX - hw1, y1, coreZ0, CX - hw1, y1, backSpongeZ, pal.spongeColor, -1);
			out.accept(UV_WHITE, Direction.EAST,
					CX + hw0, y0, backSpongeZ, CX + hw1, y1, backSpongeZ,
					CX + hw1, y1, coreZ0, CX + hw0, y0, coreZ0, pal.spongeColor, -1);

			// 正反胶皮主面与左右包边
			out.accept(UV_RUBBER, Direction.SOUTH,
					CX - hw0, y0, frontRubberZ, CX + hw0, y0, frontRubberZ,
					CX + hw1, y1, frontRubberZ, CX - hw1, y1, frontRubberZ, frontRubberRgb, frontTint);
			out.accept(UV_RUBBER, Direction.NORTH,
					CX - hw0, y0, backRubberZ, CX - hw1, y1, backRubberZ,
					CX + hw1, y1, backRubberZ, CX + hw0, y0, backRubberZ, backRubberRgb, backTint);

			out.accept(UV_RUBBER, Direction.WEST,
					CX - hw0, y0, frontSpongeZ, CX - hw0, y0, frontRubberZ,
					CX - hw1, y1, frontRubberZ, CX - hw1, y1, frontSpongeZ, frontRubberRgb, frontTint);
			out.accept(UV_RUBBER, Direction.EAST,
					CX + hw0, y0, frontSpongeZ, CX + hw1, y1, frontSpongeZ,
					CX + hw1, y1, frontRubberZ, CX + hw0, y0, frontRubberZ, frontRubberRgb, frontTint);
			out.accept(UV_RUBBER, Direction.WEST,
					CX - hw0, y0, backRubberZ, CX - hw0, y0, backSpongeZ,
					CX - hw1, y1, backSpongeZ, CX - hw1, y1, backRubberZ, backRubberRgb, backTint);
			out.accept(UV_RUBBER, Direction.EAST,
					CX + hw0, y0, backRubberZ, CX + hw1, y1, backRubberZ,
					CX + hw1, y1, backSpongeZ, CX + hw0, y0, backSpongeZ, backRubberRgb, backTint);
		}
		// 拍顶海绵与胶皮帽封闭
		float yTop = HEAD_Y[HEAD_Y.length - 1];
		out.accept(UV_WHITE, Direction.UP,
				CX - hwTop, yTop, coreZ1, CX - hwTop, yTop, frontSpongeZ,
				CX + hwTop, yTop, frontSpongeZ, CX + hwTop, yTop, coreZ1, pal.spongeColor, -1);
		out.accept(UV_WHITE, Direction.UP,
				CX - hwTop, yTop, backSpongeZ, CX - hwTop, yTop, coreZ0,
				CX + hwTop, yTop, coreZ0, CX + hwTop, yTop, backSpongeZ, pal.spongeColor, -1);
		out.accept(UV_RUBBER, Direction.UP,
				CX - hwTop, yTop, frontSpongeZ, CX - hwTop, yTop, frontRubberZ,
				CX + hwTop, yTop, frontRubberZ, CX + hwTop, yTop, frontSpongeZ, frontRubberRgb, frontTint);
		out.accept(UV_RUBBER, Direction.UP,
				CX - hwTop, yTop, backRubberZ, CX - hwTop, yTop, backSpongeZ,
				CX + hwTop, yTop, backSpongeZ, CX + hwTop, yTop, backRubberZ, backRubberRgb, backTint);
	}

	private static void emitWoodRimSegment(QuadConsumer out, HandlePalette pal, boolean eastSide,
										   float x0, float y0, float x1, float y1, float z0, float z1) {
		if (!pal.clRedPly) {
			if (eastSide) {
				out.accept(UV_WOOD_NEUTRAL, Direction.EAST, x0, y0, z0, x1, y1, z0, x1, y1, z1, x0, y0, z1, pal.woodCoreColor, -1);
			} else {
				out.accept(UV_WOOD_NEUTRAL, Direction.WEST, x0, y0, z0, x0, y0, z1, x1, y1, z1, x1, y1, z0, pal.woodCoreColor, -1);
			}
			return;
		}
		// 斯蒂卡 CL 专属 5 层红大芯纹理（两道标志性深红染木夹层 #A82428）
		float dz = z1 - z0;
		float[] frac = {0.00F, 0.22F, 0.38F, 0.62F, 0.78F, 1.00F};
		for (int b = 0; b < 5; b++) {
			float bz0 = z0 + dz * frac[b];
			float bz1 = z0 + dz * frac[b + 1];
			int rgb = (b == 1 || b == 3) ? CL_RED_PLY_RGB : pal.woodCoreColor;
			if (eastSide) {
				out.accept(UV_WHITE, Direction.EAST, x0, y0, bz0, x1, y1, bz0, x1, y1, bz1, x0, y0, bz1, rgb, -1);
			} else {
				out.accept(UV_WHITE, Direction.WEST, x0, y0, bz0, x0, y0, bz1, x1, y1, bz1, x1, y1, bz0, rgb, -1);
			}
		}
	}

	private static void emitWoodRimCap(QuadConsumer out, HandlePalette pal, Direction dir,
									   float x0, float x1, float y, float z0, float z1) {
		if (!pal.clRedPly) {
			if (dir == Direction.UP) {
				out.accept(UV_WOOD_NEUTRAL, Direction.UP, x0, y, z0, x0, y, z1, x1, y, z1, x1, y, z0, pal.woodCoreColor, -1);
			} else {
				out.accept(UV_WOOD_NEUTRAL, Direction.DOWN, x0, y, z0, x1, y, z0, x1, y, z1, x0, y, z1, pal.woodCoreColor, -1);
			}
			return;
		}
		float dz = z1 - z0;
		float[] frac = {0.00F, 0.22F, 0.38F, 0.62F, 0.78F, 1.00F};
		for (int b = 0; b < 5; b++) {
			float bz0 = z0 + dz * frac[b];
			float bz1 = z0 + dz * frac[b + 1];
			int rgb = (b == 1 || b == 3) ? CL_RED_PLY_RGB : pal.woodCoreColor;
			if (dir == Direction.UP) {
				out.accept(UV_WHITE, Direction.UP, x0, y, bz0, x0, y, bz1, x1, y, bz1, x1, y, bz0, rgb, -1);
			} else {
				out.accept(UV_WHITE, Direction.DOWN, x0, y, bz0, x1, y, bz0, x1, y, bz1, x0, y, bz1, rgb, -1);
			}
		}
	}

	private static float handleStationDz(float u, float hz) {
		float absU = Math.abs(u);
		if (absU >= 0.999F) {
			return CORE_HALF;
		}
		float profile = (float) Math.sqrt(Math.max(0.0, 1.0 - absU * absU * 0.74));
		return CORE_HALF + (hz - CORE_HALF) * profile;
	}

	/** 共享顶点 7 切片 FL 放样拍柄 + 两侧贯通夹芯 + 底端封闭尾标。 */
	private static void buildFlHandle(HandlePalette pal, boolean tintHandleCenter, QuadConsumer out) {
		int nSlices = FL_SLICES.length;
		int nU = HANDLE_U.length;
		float[][] sx = new float[nSlices][nU];
		float[][] sfz = new float[nSlices][nU];
		float[][] sbz = new float[nSlices][nU];

		for (int k = 0; k < nSlices; k++) {
			float hw = FL_SLICES[k][1] * 0.5F;
			float hz = FL_SLICES[k][2] * 0.5F;
			for (int j = 0; j < nU; j++) {
				float u = HANDLE_U[j];
				float dz = handleStationDz(u, hz);
				sx[k][j] = CX + u * hw;
				sfz[k][j] = CZ + dz;
				sbz[k][j] = CZ - dz;
			}
		}

		// 沿 Y 轴拼接相邻截面切片（严格共享顶点）
		for (int k = 0; k < nSlices - 1; k++) {
			float y0 = FL_SLICES[k][0];
			float y1 = FL_SLICES[k + 1][0];
			float zCore0 = CZ - CORE_HALF;
			float zCore1 = CZ + CORE_HALF;

			// 左右露木夹芯边（CL 保留经典双红夹层）
			emitWoodRimSegment(out, pal, false, sx[k][0], y0, sx[k + 1][0], y1, zCore0, zCore1);
			emitWoodRimSegment(out, pal, true, sx[k][nU - 1], y0, sx[k + 1][nU - 1], y1, zCore0, zCore1);

			for (int j = 0; j < nU - 1; j++) {
				int bandTint = -1;
				int rgb = stripColorForBand(pal, j);
				float[] uv = (j <= 1 || j >= nU - 3) ? UV_WOOD_NEUTRAL : UV_WHITE;
				if (tintHandleCenter && j == 5) {
					bandTint = 0;
					rgb = 0xFFFFFF;
					uv = UV_WHITE;
				}
				// 正面 (+Z) 外斜四边形
				out.accept(uv, Direction.SOUTH,
						sx[k][j], y0, sfz[k][j],
						sx[k][j + 1], y0, sfz[k][j + 1],
						sx[k + 1][j + 1], y1, sfz[k + 1][j + 1],
						sx[k + 1][j], y1, sfz[k + 1][j],
						rgb, bandTint);
				// 背面 (-Z) 外斜四边形
				out.accept(uv, Direction.NORTH,
						sx[k][j], y0, sbz[k][j],
						sx[k + 1][j], y1, sbz[k + 1][j],
						sx[k + 1][j + 1], y1, sbz[k + 1][j + 1],
						sx[k][j + 1], y0, sbz[k][j + 1],
						rgb, bandTint);
			}
		}

		// 顶部截面 s6 (y=6.22) 与木芯齐平微斜封口
		int last = nSlices - 1;
		float yTop = FL_SLICES[last][0];
		for (int j = 0; j < nU - 1; j++) {
			int rgb = stripColorForBand(pal, j);
			int bandTint = (tintHandleCenter && j == 5) ? 0 : -1;
			if (bandTint >= 0) {
				rgb = 0xFFFFFF;
			}
			out.accept(UV_WHITE, Direction.UP,
					sx[last][j], yTop, CZ + CORE_HALF,
					sx[last][j], yTop, sfz[last][j],
					sx[last][j + 1], yTop, sfz[last][j + 1],
					sx[last][j + 1], yTop, CZ + CORE_HALF,
					rgb, bandTint);
			out.accept(UV_WHITE, Direction.UP,
					sx[last][j], yTop, sbz[last][j],
					sx[last][j], yTop, CZ - CORE_HALF,
					sx[last][j + 1], yTop, CZ - CORE_HALF,
					sx[last][j + 1], yTop, sbz[last][j + 1],
					rgb, bandTint);
		}

		// 底部截面 s0 (y=0.20) 完整封闭并嵌装金属尾标
		float yBot = FL_SLICES[0][0];
		out.accept(UV_METAL, Direction.DOWN,
				sx[0][0], yBot, CZ - CORE_HALF,
				sx[0][nU - 1], yBot, CZ - CORE_HALF,
				sx[0][nU - 1], yBot, CZ + CORE_HALF,
				sx[0][0], yBot, CZ + CORE_HALF,
				pal.buttTagBgColor, -1);
		for (int j = 0; j < nU - 1; j++) {
			out.accept(UV_METAL, Direction.DOWN,
					sx[0][j], yBot, CZ + CORE_HALF,
					sx[0][j + 1], yBot, CZ + CORE_HALF,
					sx[0][j + 1], yBot, sfz[0][j + 1],
					sx[0][j], yBot, sfz[0][j],
					pal.buttTagBgColor, -1);
			out.accept(UV_METAL, Direction.DOWN,
					sx[0][j], yBot, sbz[0][j],
					sx[0][j + 1], yBot, sbz[0][j + 1],
					sx[0][j + 1], yBot, CZ - CORE_HALF,
					sx[0][j], yBot, CZ - CORE_HALF,
					pal.buttTagBgColor, -1);
		}
		// 底端嵌装中心彩色铭牌尾标
		float tagX0 = CX - 0.34F;
		float tagX1 = CX + 0.34F;
		float tagZ0 = CZ - 0.24F;
		float tagZ1 = CZ + 0.24F;
		float tagY0 = yBot - 0.02F;
		emitBoxQuads(out, tagX0, tagY0, tagZ0, tagX1, yBot, tagZ1, UV_METAL, pal.buttTagAccentColor, false);
	}

	private static int stripColorForBand(HandlePalette pal, int j) {
		switch (j) {
			case 0:
			case 1:
			case 2:
			case 8:
			case 9:
			case 10:
				return pal.outerColor;
			case 3:
			case 7:
				return pal.stripeColor;
			case 4:
			case 6:
				return pal.stripeAccentColor;
			case 5:
			default:
				return pal.centerColor;
		}
	}

	private static float interpolateHandleSurfaceDz(float y, float dxFromCenter) {
		float hw = FL_SLICES[FL_SLICES.length - 1][1] * 0.5F;
		float hz = FL_SLICES[FL_SLICES.length - 1][2] * 0.5F;
		for (int k = 0; k < FL_SLICES.length - 1; k++) {
			float y0 = FL_SLICES[k][0];
			float y1 = FL_SLICES[k + 1][0];
			if (y >= y0 && y <= y1) {
				float t = (y - y0) / (y1 - y0);
				hw = (FL_SLICES[k][1] + (FL_SLICES[k + 1][1] - FL_SLICES[k][1]) * t) * 0.5F;
				hz = (FL_SLICES[k][2] + (FL_SLICES[k + 1][2] - FL_SLICES[k][2]) * t) * 0.5F;
				break;
			}
		}
		float u = Math.min(0.99F, Math.abs(dxFromCenter) / Math.max(0.1F, hw));
		return handleStationDz(u, hz);
	}

	/** 正面 Y∈[3.15, 4.55] 双层精致椭圆标牌 + 背面 Y∈[3.40, 4.25] 全息小圆标。 */
	private static void buildHandleEmblems(HandlePalette pal, QuadConsumer out) {
		// 正面双层嵌标（外框贴合曲面 + 内芯微凸，零穿模零浮空）
		float fEy0 = 3.15F;
		float fEy1 = 4.55F;
		float rimW = 0.29F;
		float zRimBot = CZ + interpolateHandleSurfaceDz(fEy0, rimW) + 0.025F;
		float zRimTop = CZ + interpolateHandleSurfaceDz(fEy1, rimW) + 0.025F;
		float zBase = CZ + Math.min(interpolateHandleSurfaceDz(fEy0, rimW), interpolateHandleSurfaceDz(fEy1, rimW)) - 0.02F;
		emitTaperedEmblem(out, CX - rimW, CX + rimW, fEy0, fEy1, zBase, zRimBot, zRimTop, true, pal.frontEmblemRimColor);

		float cEy0 = 3.35F;
		float cEy1 = 4.35F;
		float coreW = 0.18F;
		float zCoreBot = CZ + interpolateHandleSurfaceDz(cEy0, coreW) + 0.045F;
		float zCoreTop = CZ + interpolateHandleSurfaceDz(cEy1, coreW) + 0.045F;
		emitTaperedEmblem(out, CX - coreW, CX + coreW, cEy0, cEy1, zRimBot - 0.005F, zCoreBot, zCoreTop, true, pal.frontEmblemCoreColor);

		// 背面全息小圆标
		float bEy0 = 3.40F;
		float bEy1 = 4.25F;
		float bW = 0.24F;
		float bzBot = CZ - interpolateHandleSurfaceDz(bEy0, bW) - 0.025F;
		float bzTop = CZ - interpolateHandleSurfaceDz(bEy1, bW) - 0.025F;
		float bzBase = CZ - Math.min(interpolateHandleSurfaceDz(bEy0, bW), interpolateHandleSurfaceDz(bEy1, bW)) + 0.02F;
		emitTaperedEmblem(out, CX - bW, CX + bW, bEy0, bEy1, bzBase, bzBot, bzTop, false, pal.backHoloColor);
	}

	private static void emitTaperedEmblem(QuadConsumer out, float x0, float x1, float y0, float y1,
										  float zBase, float zOutBot, float zOutTop,
										  boolean frontSide, int rgb) {
		if (frontSide) {
			out.accept(UV_METAL, Direction.SOUTH, x0, y0, zOutBot, x1, y0, zOutBot, x1, y1, zOutTop, x0, y1, zOutTop, rgb, -1);
			out.accept(UV_METAL, Direction.DOWN, x0, y0, zBase, x1, y0, zBase, x1, y0, zOutBot, x0, y0, zOutBot, rgb, -1);
			out.accept(UV_METAL, Direction.UP, x0, y1, zBase, x0, y1, zOutTop, x1, y1, zOutTop, x1, y1, zBase, rgb, -1);
			out.accept(UV_METAL, Direction.WEST, x0, y0, zBase, x0, y0, zOutBot, x0, y1, zOutTop, x0, y1, zBase, rgb, -1);
			out.accept(UV_METAL, Direction.EAST, x1, y0, zBase, x1, y1, zBase, x1, y1, zOutTop, x1, y0, zOutBot, rgb, -1);
		} else {
			out.accept(UV_METAL, Direction.NORTH, x0, y0, zOutBot, x0, y1, zOutTop, x1, y1, zOutTop, x1, y0, zOutBot, rgb, -1);
			out.accept(UV_METAL, Direction.DOWN, x0, y0, zOutBot, x1, y0, zOutBot, x1, y0, zBase, x0, y0, zBase, rgb, -1);
			out.accept(UV_METAL, Direction.UP, x0, y1, zOutTop, x0, y1, zBase, x1, y1, zBase, x1, y1, zOutTop, rgb, -1);
			out.accept(UV_METAL, Direction.WEST, x0, y0, zOutBot, x0, y0, zBase, x0, y1, zBase, x0, y1, zOutTop, rgb, -1);
			out.accept(UV_METAL, Direction.EAST, x1, y0, zOutBot, x1, y1, zOutTop, x1, y1, zBase, x1, y0, zBase, rgb, -1);
		}
	}

	private static void emitBoxQuads(QuadConsumer out, float x0, float y0, float z0,
									 float x1, float y1, float z1, float[] uv, int rgb, boolean includeUp) {
		if (includeUp) {
			out.accept(uv, Direction.UP, x0, y1, z0, x0, y1, z1, x1, y1, z1, x1, y1, z0, rgb, -1);
		}
		out.accept(uv, Direction.DOWN, x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1, rgb, -1);
		out.accept(uv, Direction.NORTH, x0, y0, z0, x0, y1, z0, x1, y1, z0, x1, y0, z0, rgb, -1);
		out.accept(uv, Direction.SOUTH, x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1, rgb, -1);
		out.accept(uv, Direction.WEST, x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0, rgb, -1);
		out.accept(uv, Direction.EAST, x1, y0, z0, x1, y1, z0, x1, y1, z1, x1, y0, z1, rgb, -1);
	}

	private float scaleX(float x) {
		return (SCALE_ANCHOR_X + (x - SCALE_ANCHOR_X) * this.modelScale) * PX;
	}

	private float scaleY(float y) {
		return (SCALE_ANCHOR_Y + (y - SCALE_ANCHOR_Y) * this.modelScale) * PX;
	}

	private float scaleZ(float z) {
		return (SCALE_ANCHOR_Z + (z - SCALE_ANCHOR_Z) * this.modelScale) * PX;
	}

	/** 使用纯跨版本一致的 minU/maxU 线性插值计算 UV，彻底消除 1.20.1 与 1.21.1 getFrameU 标度差异。 */
	public static float[] interpolateQuadUv(float minU, float maxU, float minV, float maxV, float[] uv) {
		float normU0 = (uv[0] + 0.15F) / 16.0F;
		float normV0 = (uv[1] + 0.15F) / 16.0F;
		float normU1 = (uv[2] - 0.15F) / 16.0F;
		float normV1 = (uv[3] - 0.15F) / 16.0F;
		return new float[]{
				minU + (maxU - minU) * normU0,
				minV + (maxV - minV) * normV0,
				minU + (maxU - minU) * normU1,
				minV + (maxV - minV) * normV1
		};
	}

	/** 计算对角线叉积单位法线 {@code [nx, ny, nz, len]}，兼容矩形与首尾退化三角形封口。 */
	public static float[] computeQuadNormal(float x0, float y0, float z0,
											float x1, float y1, float z1,
											float x2, float y2, float z2,
											float x3, float y3, float z3) {
		float ax = x2 - x0;
		float ay = y2 - y0;
		float az = z2 - z0;
		float bx = x3 - x1;
		float by = y3 - y1;
		float bz = z3 - z1;
		float nx = ay * bz - az * by;
		float ny = az * bx - ax * bz;
		float nz = ax * by - ay * bx;
		float len = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
		if (len > 1.0e-6F) {
			nx /= len;
			ny /= len;
			nz /= len;
		}
		return new float[]{nx, ny, nz, len};
	}

	/** 按单位法线最大绝对分量推导精确 {@link Direction}，保证与 BakedQuad 顶点法线一致。 */
	public static Direction resolveQuadDirection(float nx, float ny, float nz, Direction fallback) {
		if (nx * nx + ny * ny + nz * nz <= 1.0e-12F) {
			return fallback;
		}
		return Direction.getFacing(nx, ny, nz);
	}

	/** 将单位法线打包为 3×signed-byte 顶点法线字段。 */
	public static int packNormal(float nx, float ny, float nz) {
		int nbx = ((byte) Math.round(nx * 127.0F)) & 0xFF;
		int nby = ((byte) Math.round(ny * 127.0F)) & 0xFF;
		int nbz = ((byte) Math.round(nz * 127.0F)) & 0xFF;
		return nbx | (nby << 8) | (nbz << 16);
	}

	/** 按原版 {@code POSITION_COLOR_TEXTURE_LIGHT_NORMAL} 布局打包 32-int 顶点数组。 */
	public static int[] buildQuadVertexData(float vx0, float vy0, float vz0,
											float vx1, float vy1, float vz1,
											float vx2, float vy2, float vz2,
											float vx3, float vy3, float vz3,
											int abgrColor, float u0, float v0, float u1, float v1,
											int packedNormal) {
		int[] data = new int[32];
		packVertex(data, 0, vx0, vy0, vz0, abgrColor, u0, v0, packedNormal);
		packVertex(data, 1, vx1, vy1, vz1, abgrColor, u1, v0, packedNormal);
		packVertex(data, 2, vx2, vy2, vz2, abgrColor, u1, v1, packedNormal);
		packVertex(data, 3, vx3, vy3, vz3, abgrColor, u0, v1, packedNormal);
		return data;
	}

	private void emitQuad(List<BakedQuad> out, float[] uv, Direction dir,
						  float x0, float y0, float z0,
						  float x1, float y1, float z1,
						  float x2, float y2, float z2,
						  float x3, float y3, float z3,
						  int rgb, int tintIndex) {
		float vx0 = scaleX(x0);
		float vy0 = scaleY(y0);
		float vz0 = scaleZ(z0);
		float vx1 = scaleX(x1);
		float vy1 = scaleY(y1);
		float vz1 = scaleZ(z1);
		float vx2 = scaleX(x2);
		float vy2 = scaleY(y2);
		float vz2 = scaleZ(z2);
		float vx3 = scaleX(x3);
		float vy3 = scaleY(y3);
		float vz3 = scaleZ(z3);

		float[] normal = computeQuadNormal(vx0, vy0, vz0, vx1, vy1, vz1, vx2, vy2, vz2, vx3, vy3, vz3);
		int packedNormal = normal[3] > 1.0e-6F ? packNormal(normal[0], normal[1], normal[2]) : 0;
		Direction resolvedDir = normal[3] > 1.0e-6F
				? resolveQuadDirection(normal[0], normal[1], normal[2], dir)
				: dir;

		Sprite quadSprite = this.sprite != null ? this.sprite : resolveSafeSprite(this.original);
		if (quadSprite == null) {
			return;
		}
		float[] quadUv = interpolateQuadUv(
				quadSprite.getMinU(), quadSprite.getMaxU(),
				quadSprite.getMinV(), quadSprite.getMaxV(), uv);
		int abgrColor = (tintIndex >= 0) ? -1 : packAbgr(rgb);
		int[] data = buildQuadVertexData(
				vx0, vy0, vz0, vx1, vy1, vz1, vx2, vy2, vz2, vx3, vy3, vz3,
				abgrColor, quadUv[0], quadUv[1], quadUv[2], quadUv[3], packedNormal);

		out.add(new BakedQuad(data, tintIndex, resolvedDir, quadSprite, true));
	}

	private static void packVertex(int[] data, int vertexIndex,
								   float x, float y, float z, int abgrColor,
								   float u, float v, int packedNormal) {
		int base = vertexIndex * 8;
		data[base] = Float.floatToRawIntBits(x);
		data[base + 1] = Float.floatToRawIntBits(y);
		data[base + 2] = Float.floatToRawIntBits(z);
		data[base + 3] = abgrColor;
		data[base + 4] = Float.floatToRawIntBits(u);
		data[base + 5] = Float.floatToRawIntBits(v);
		data[base + 6] = 0;
		data[base + 7] = packedNormal;
	}

	@Override
	public boolean useAmbientOcclusion() {
		return false;
	}

	@Override
	public boolean hasDepth() {
		return true;
	}

	@Override
	public boolean isSideLit() {
		return true;
	}

	@Override
	public boolean isBuiltin() {
		return false;
	}

	@Override
	public Sprite getParticleSprite() {
		return this.sprite != null ? this.sprite : resolveSafeSprite(this.original);
	}

	@Override
	public ModelTransformation getTransformation() {
		if (this.original != null && this.original.getTransformation() != null) {
			return this.original.getTransformation();
		}
		return ModelTransformation.NONE;
	}

	@Override
	public ModelOverrideList getOverrides() {
		if (this.customOverrides != null) {
			return this.customOverrides;
		}
		if (this.original != null && this.original.getOverrides() != null) {
			return this.original.getOverrides();
		}
		return ModelOverrideList.EMPTY;
	}
}
