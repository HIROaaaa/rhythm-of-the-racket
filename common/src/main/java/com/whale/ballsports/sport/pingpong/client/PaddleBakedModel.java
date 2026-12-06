package com.whale.ballsports.sport.pingpong.client;

import com.whale.ballsports.sport.pingpong.item.CustomPingPongPaddleItem;
import net.minecraft.block.BlockState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.model.BakedModel;
import net.minecraft.client.render.model.BakedQuad;
import net.minecraft.client.render.model.json.ModelOverrideList;
import net.minecraft.client.render.model.json.ModelTransformation;
import net.minecraft.client.texture.Sprite;
import net.minecraft.client.texture.SpriteAtlasTexture;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.LivingEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.random.Random;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 球拍的自定义烘焙模型：**用纯原版 {@link BakedQuad} 生成真正的 3D 几何体**（24 边形圆盘拍面 + 三明治结构 + 平直一体拍柄）。
 *
 * <p>不依赖 Fabric Rendering API（{@code RendererAccess} / Indigo / Indium），在原版、Sodium（钠）及光影下均稳定保持真 3D 立体模型；
 * 所有面均采用无退化非共线凸四边形与精确单位法线，防止 Sodium / Iris 重新计算切线/法线时出现 2D 化或阴影异常。
 */
public final class PaddleBakedModel implements BakedModel {

	/** 模型像素转归一化方块空间（0~1） */
	private static final float PX = 1.0F / 16.0F;
	/** 拍面分段数：24 段圆润平滑椭圆形拍面（偶数，两两合并为 12 个无退化凸四边形扇叶） */
	private static final int SEGMENTS = 24;
	/** 拍面半宽/半高（模型像素，微微拉长呈标准水滴/椭圆专业拍面） */
	private static final float RADIUS_X = 5.25F;
	private static final float RADIUS_Y = 5.65F;
	/** 拍面中心（模型像素，居中于 x=8, z=8，y 偏上留出手柄空间） */
	private static final float CX = 8.0F;
	private static final float CY = 10.35F;
	private static final float CZ = 8.0F;
	/** 厚度（模型像素）：木质底板中芯（居中外露）、薄海绵内层、胶皮外层斜边 */
	private static final float CORE_HALF = 0.26F;
	private static final float RUBBER_INNER = 0.14F;
	private static final float RUBBER_OUTER = 0.08F;
	/** 外层胶皮收边比例（做出圆润胶皮边缘，让中间木色底板层次分明） */
	private static final float OUTER_SHRINK = 0.91F;

	/**
	 * 贴图 UV（0~16 语义，对应 32×32 四象限图集）：
	 * [0,0,8,8] 红/可染色胶皮 / [8,0,16,8] 黑胶皮 / [0,8,8,16] 木柄 / [8,8,16,16] 木侧
	 */
	private static final float[] UV_RED = {0.0F, 0.0F, 8.0F, 8.0F};
	private static final float[] UV_BLACK = {8.0F, 0.0F, 16.0F, 8.0F};
	private static final float[] UV_WOOD = {0.0F, 8.0F, 8.0F, 16.0F};
	private static final float[] UV_WOOD_SIDE = {8.0F, 8.0F, 16.0F, 16.0F};

	/** 平直一体拍柄主握区缩放锚点（模型像素），确保放大后手掌依然严丝合缝握在手柄上且拍面朝外上延展不插地 */
	private static final float SCALE_ANCHOR_X = 8.0F;
	private static final float SCALE_ANCHOR_Y = 2.8F;
	private static final float SCALE_ANCHOR_Z = 8.0F;

	/** 平直一体拍柄几何尺寸（模型像素，与拍面底缘 y=4.70F 无缝插接、全程零台阶/零分段断层） */
	public static final float HANDLE_X0 = 6.95F;
	public static final float HANDLE_X1 = 9.05F;
	public static final float HANDLE_STRIPE_X0 = 7.68F;
	public static final float HANDLE_STRIPE_X1 = 8.32F;
	public static final float HANDLE_Y0 = 0.00F;
	public static final float HANDLE_Y1 = 5.10F;
	public static final float HANDLE_Z0 = 7.42F;
	public static final float HANDLE_Z1 = 8.58F;

	private final BakedModel original;
	private final Sprite sprite;
	private final int redRubberTintIndex;
	private final boolean tintHandleAccent;
	private final boolean swappedFaces;
	private final float modelScale;
	private final PaddleBakedModel twiddledCounterpart;
	private final ModelOverrideList customOverrides;
	private volatile List<BakedQuad> cachedQuads;

	public PaddleBakedModel(BakedModel original) {
		this(original, 0, true, false, 1.0F, null);
	}

	public PaddleBakedModel(BakedModel original, boolean tintableRubber) {
		this(original, tintableRubber ? 0 : -1, tintableRubber, false, 1.0F, null);
	}

	public PaddleBakedModel(BakedModel original, boolean tintableRubber, float modelScale) {
		this(original, tintableRubber ? 0 : -1, tintableRubber, false, modelScale, null);
	}

	/** Creates a custom dual-sided 3D model that dynamically flips Red/Black faces when activeSide == 1. */
	public static PaddleBakedModel forCustomPaddle(BakedModel original) {
		if (original == null) {
			return null;
		}
		// 定制球拍固定一红一黑双面胶皮（tintIndex=1 固定染纯红，tintIndex=0 保留 7 款底板柄色；倒板互换正反面）
		PaddleBakedModel blackFront = new PaddleBakedModel(original, 1, true, true, 1.0F, null);
		return new PaddleBakedModel(original, 1, true, false, 1.0F, blackFront);
	}

	/** 定制球拍物品染色通道：tintIndex=0 为底板柄色，tintIndex=1 为纯正红胶皮色（杜绝反手/正面发白）。 */
	public static int customItemColor(ItemStack stack, int tintIndex) {
		if (tintIndex == 0 && stack != null && stack.getItem() instanceof CustomPingPongPaddleItem) {
			return 0xFF000000 | ((CustomPingPongPaddleItem) stack.getItem()).getColor(stack);
		}
		if (tintIndex == 1) {
			return 0xFF000000 | com.whale.ballsports.sport.pingpong.item.PingPongPaddleItem.CUSTOM_RED_RUBBER_COLOR;
		}
		return -1;
	}

	/** 返回当前朝向配置下的 [frontTintIndex, backTintIndex]，保证红面恒受着色、黑面恒用黑色象限。 */
	public static int[] resolveFaceTints(boolean swappedFaces, int redRubberTintIndex) {
		int frontTint = swappedFaces ? -1 : redRubberTintIndex;
		int backTint = swappedFaces ? redRubberTintIndex : -1;
		return new int[]{frontTint, backTint};
	}

	private PaddleBakedModel(BakedModel original, int redRubberTintIndex, boolean tintHandleAccent,
							 boolean swappedFaces, float modelScale, PaddleBakedModel twiddledCounterpart) {
		this.original = original;
		this.sprite = resolveSafeSprite(original);
		this.redRubberTintIndex = redRubberTintIndex;
		this.tintHandleAccent = tintHandleAccent;
		this.swappedFaces = swappedFaces;
		this.modelScale = modelScale > 0.01F ? modelScale : 1.0F;
		this.twiddledCounterpart = twiddledCounterpart;
		if (twiddledCounterpart != null) {
			this.customOverrides = new CustomPaddleOverrideList(this, twiddledCounterpart);
		} else {
			this.customOverrides = null;
		}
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
			return client.getSpriteAtlas(SpriteAtlasTexture.BLOCK_ATLAS_TEXTURE)
					.apply(Identifier.ofVanilla("missingno"));
		}
		return null;
	}

	/** 自定义反手倒板覆盖列表：使用无参 super()，严禁向 ModelOverrideList(Baker, ...) 传入 null Baker。 */
	private static final class CustomPaddleOverrideList extends ModelOverrideList {
		private final PaddleBakedModel frontModel;
		private final PaddleBakedModel backModel;

		CustomPaddleOverrideList(PaddleBakedModel frontModel, PaddleBakedModel backModel) {
			super();
			this.frontModel = frontModel;
			this.backModel = backModel;
		}

		@Override
		public BakedModel apply(BakedModel model, ItemStack stack, ClientWorld world,
								LivingEntity entity, int seed) {
			if (stack != null && !stack.isEmpty() && stack.getItem() instanceof CustomPingPongPaddleItem) {
				com.whale.ballsports.sport.pingpong.equipment.PaddleConfig cfg = CustomPingPongPaddleItem.getConfig(stack);
				if (cfg != null && cfg.isBackhandSideActive()) {
					return this.backModel;
				}
			}
			return this.frontModel;
		}
	}

	@Override
	public List<BakedQuad> getQuads(BlockState state, Direction face, Random random) {
		// 物品与非方块面剔除渲染只读 face == null；其余方向返回空列表避免 7 倍重复绘制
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
		List<BakedQuad> out = new ArrayList<>(256);
		buildBlade(out);
		buildHandle(out);
		return Collections.unmodifiableList(out);
	}

	/** 拍面：正 24 边形微椭圆底板，木芯+防撞护边+双面海绵胶皮（带斜边倒角）。 */
	private void buildBlade(List<BakedQuad> out) {
		float coreZ0 = CZ - CORE_HALF;
		float coreZ1 = CZ + CORE_HALF;
		float redInnerZ1 = coreZ1 + RUBBER_INNER;
		float redOuterZ1 = redInnerZ1 + RUBBER_OUTER;
		float blackInnerZ0 = coreZ0 - RUBBER_INNER;
		float blackOuterZ0 = blackInnerZ0 - RUBBER_OUTER;
		float[] frontUv = this.swappedFaces ? UV_BLACK : UV_RED;
		float[] backUv = this.swappedFaces ? UV_RED : UV_BLACK;
		int[] faceTints = resolveFaceTints(this.swappedFaces, this.redRubberTintIndex);
		int frontTint = faceTints[0];
		int backTint = faceTints[1];

		float[] rx = new float[SEGMENTS + 1];
		float[] ry = new float[SEGMENTS + 1];
		float[] sx = new float[SEGMENTS + 1];
		float[] sy = new float[SEGMENTS + 1];
		for (int i = 0; i <= SEGMENTS; i++) {
			double a = Math.PI * 2.0 * (i % SEGMENTS) / SEGMENTS;
			float cos = (float) Math.cos(a);
			float sin = (float) Math.sin(a);
			rx[i] = CX + cos * RADIUS_X;
			ry[i] = CY + sin * RADIUS_Y;
			sx[i] = CX + cos * RADIUS_X * OUTER_SHRINK;
			sy[i] = CY + sin * RADIUS_Y * OUTER_SHRINK;
		}

		// 前后面：每两段合并为一个无退化四顶点凸多边形（O -> P0 -> P1 -> P2）
		for (int i = 0; i < SEGMENTS; i += 2) {
			emitDiscCap(out, rx[i], ry[i], rx[i + 1], ry[i + 1], rx[i + 2], ry[i + 2], coreZ1, true, UV_WOOD_SIDE, -1);
			emitDiscCap(out, rx[i], ry[i], rx[i + 1], ry[i + 1], rx[i + 2], ry[i + 2], coreZ0, false, UV_WOOD_SIDE, -1);

			emitDiscCap(out, rx[i], ry[i], rx[i + 1], ry[i + 1], rx[i + 2], ry[i + 2], redInnerZ1, true, frontUv, frontTint);
			emitDiscCap(out, sx[i], sy[i], sx[i + 1], sy[i + 1], sx[i + 2], sy[i + 2], redOuterZ1, true, frontUv, frontTint);

			emitDiscCap(out, rx[i], ry[i], rx[i + 1], ry[i + 1], rx[i + 2], ry[i + 2], blackInnerZ0, false, backUv, backTint);
			emitDiscCap(out, sx[i], sy[i], sx[i + 1], sy[i + 1], sx[i + 2], sy[i + 2], blackOuterZ0, false, backUv, backTint);
		}

		// 外缘环带与斜边倒角：逐段保持 24 段光滑圆弧
		for (int i = 0; i < SEGMENTS; i++) {
			float ax = rx[i];
			float ay = ry[i];
			float bx = rx[i + 1];
			float by = ry[i + 1];
			float axOut = sx[i];
			float ayOut = sy[i];
			float bxOut = sx[i + 1];
			float byOut = sy[i + 1];

			emitRimQuad(out, ax, ay, bx, by, ax, ay, bx, by, coreZ0, coreZ1, UV_WOOD_SIDE, -1);
			emitRimQuad(out, ax, ay, bx, by, ax, ay, bx, by, coreZ1, redInnerZ1, frontUv, frontTint);
			emitRimQuad(out, ax, ay, bx, by, axOut, ayOut, bxOut, byOut, redInnerZ1, redOuterZ1, frontUv, frontTint);
			emitRimQuad(out, ax, ay, bx, by, ax, ay, bx, by, blackInnerZ0, coreZ0, backUv, backTint);
			emitRimQuad(out, axOut, ayOut, bxOut, byOut, ax, ay, bx, by, blackOuterZ0, blackInnerZ0, backUv, backTint);
		}
	}

	private void emitDiscCap(List<BakedQuad> out,
							 float p0x, float p0y, float p1x, float p1y, float p2x, float p2y,
							 float z, boolean frontZ, float[] uv, int tintIndex) {
		if (frontZ) {
			emitQuad(out, uv, Direction.SOUTH,
					CX, CY, z,
					p0x, p0y, z,
					p1x, p1y, z,
					p2x, p2y, z, tintIndex);
		} else {
			emitQuad(out, uv, Direction.NORTH,
					CX, CY, z,
					p2x, p2y, z,
					p1x, p1y, z,
					p0x, p0y, z, tintIndex);
		}
	}

	private void emitRimQuad(List<BakedQuad> out,
							 float ax0, float ay0, float bx0, float by0,
							 float ax1, float ay1, float bx1, float by1,
							 float z0, float z1, float[] uv, int tintIndex) {
		float nx = (by0 - ay0 + by1 - ay1) * 0.5F;
		float ny = -(bx0 - ax0 + bx1 - ax1) * 0.5F;
		Direction edgeDir = Direction.getFacing(nx, ny, 0.0F);
		emitQuad(out, uv, edgeDir,
				ax0, ay0, z0,
				bx0, by0, z0,
				bx1, by1, z1,
				ax1, ay1, z1, tintIndex);
	}

	/** 平直一体直柄（ST）：单段连续直棱柱直接无缝嵌入底板底部，零台阶、零分段错位与 Z-fighting。 */
	private void buildHandle(List<BakedQuad> out) {
		if (!this.tintHandleAccent) {
			box(out, HANDLE_X0, HANDLE_Y0, HANDLE_Z0, HANDLE_X1, HANDLE_Y1, HANDLE_Z1, UV_WOOD, -1);
			return;
		}
		// 左木侧、中央着色饰条、右木侧严格共面且 X 区间互斥（[6.95..7.68], [7.68..8.32], [8.32..9.05]），
		// 外表面完全平齐一体化，既保留底板/染色的 handleColor 辨识度又无任何凸起或分段接缝
		emitFlatHandleSpan(out, HANDLE_X0, HANDLE_STRIPE_X0, HANDLE_Y0, HANDLE_Y1, HANDLE_Z0, HANDLE_Z1,
				UV_WOOD, -1, true, false);
		emitFlatHandleSpan(out, HANDLE_STRIPE_X0, HANDLE_STRIPE_X1, HANDLE_Y0, HANDLE_Y1, HANDLE_Z0, HANDLE_Z1,
				UV_RED, 0, false, false);
		emitFlatHandleSpan(out, HANDLE_STRIPE_X1, HANDLE_X1, HANDLE_Y0, HANDLE_Y1, HANDLE_Z0, HANDLE_Z1,
				UV_WOOD, -1, false, true);
	}

	/** 输出平直一体柄的共面条带（仅输出外露面，避免内部重合面）。 */
	private void emitFlatHandleSpan(List<BakedQuad> out, float x0, float x1, float y0, float y1,
									float z0, float z1, float[] uv, int tintIndex,
									boolean includeWest, boolean includeEast) {
		emitQuad(out, uv, Direction.UP, x0, y1, z0, x0, y1, z1, x1, y1, z1, x1, y1, z0, tintIndex);
		emitQuad(out, uv, Direction.DOWN, x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1, tintIndex);
		emitQuad(out, uv, Direction.NORTH, x0, y0, z0, x0, y1, z0, x1, y1, z0, x1, y0, z0, tintIndex);
		emitQuad(out, uv, Direction.SOUTH, x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1, tintIndex);
		if (includeWest) {
			emitQuad(out, uv, Direction.WEST, x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0, tintIndex);
		}
		if (includeEast) {
			emitQuad(out, uv, Direction.EAST, x1, y0, z0, x1, y1, z0, x1, y1, z1, x1, y0, z1, tintIndex);
		}
	}

	/** 标准长方体：6 个面 */
	private void box(List<BakedQuad> out, float x0, float y0, float z0,
					 float x1, float y1, float z1, float[] uv, int tintIndex) {
		emitQuad(out, uv, Direction.UP, x0, y1, z0, x0, y1, z1, x1, y1, z1, x1, y1, z0, tintIndex);
		emitQuad(out, uv, Direction.DOWN, x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1, tintIndex);
		emitQuad(out, uv, Direction.NORTH, x0, y0, z0, x0, y1, z0, x1, y1, z0, x1, y0, z0, tintIndex);
		emitQuad(out, uv, Direction.SOUTH, x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1, tintIndex);
		emitQuad(out, uv, Direction.WEST, x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0, tintIndex);
		emitQuad(out, uv, Direction.EAST, x1, y0, z0, x1, y1, z0, x1, y1, z1, x1, y0, z1, tintIndex);
	}

	/**
	 * 直接按原版 {@code VertexFormats.POSITION_COLOR_TEXTURE_LIGHT_NORMAL} 打包 32-int {@link BakedQuad}。
	 * 兼容 Vanilla / Sodium / Iris，完全不经过 Indigo MeshBuilder。
	 */
	private float scaleX(float x) {
		return (SCALE_ANCHOR_X + (x - SCALE_ANCHOR_X) * this.modelScale) * PX;
	}

	private float scaleY(float y) {
		return (SCALE_ANCHOR_Y + (y - SCALE_ANCHOR_Y) * this.modelScale) * PX;
	}

	private float scaleZ(float z) {
		return (SCALE_ANCHOR_Z + (z - SCALE_ANCHOR_Z) * this.modelScale) * PX;
	}

	private void emitQuad(List<BakedQuad> out, float[] uv, Direction dir,
						  float x0, float y0, float z0,
						  float x1, float y1, float z1,
						  float x2, float y2, float z2,
						  float x3, float y3, float z3,
						  int tintIndex) {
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

		// 计算精确单位面法线 (p1 - p0) × (p3 - p0)
		float ax = vx1 - vx0;
		float ay = vy1 - vy0;
		float az = vz1 - vz0;
		float bx = vx3 - vx0;
		float by = vy3 - vy0;
		float bz = vz3 - vz0;
		float nx = ay * bz - az * by;
		float ny = az * bx - ax * bz;
		float nz = ax * by - ay * bx;
		float len = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
		int packedNormal = 0;
		if (len > 1.0e-6F) {
			nx /= len;
			ny /= len;
			nz /= len;
			int nbx = ((byte) Math.round(nx * 127.0F)) & 0xFF;
			int nby = ((byte) Math.round(ny * 127.0F)) & 0xFF;
			int nbz = ((byte) Math.round(nz * 127.0F)) & 0xFF;
			packedNormal = nbx | (nby << 8) | (nbz << 16);
		}

		Sprite quadSprite = this.sprite != null ? this.sprite : resolveSafeSprite(this.original);
		if (quadSprite == null) {
			return;
		}
		// 轻微内缩 UV 采样中心避免跨象限邻近像素渗色（1.20.2+ getFrameU/V 接收 0~1 归一化坐标）
		float u0 = quadSprite.getFrameU((uv[0] + 0.1F) / 16.0F);
		float v0 = quadSprite.getFrameV((uv[1] + 0.1F) / 16.0F);
		float u1 = quadSprite.getFrameU((uv[2] - 0.1F) / 16.0F);
		float v1 = quadSprite.getFrameV((uv[3] - 0.1F) / 16.0F);

		int[] data = new int[32];
		packVertex(data, 0, vx0, vy0, vz0, u0, v0, packedNormal);
		packVertex(data, 1, vx1, vy1, vz1, u1, v0, packedNormal);
		packVertex(data, 2, vx2, vy2, vz2, u1, v1, packedNormal);
		packVertex(data, 3, vx3, vy3, vz3, u0, v1, packedNormal);

		out.add(new BakedQuad(data, tintIndex, dir, quadSprite, true));
	}

	private static void packVertex(int[] data, int vertexIndex,
								   float x, float y, float z, float u, float v, int packedNormal) {
		int base = vertexIndex * 8;
		data[base] = Float.floatToRawIntBits(x);
		data[base + 1] = Float.floatToRawIntBits(y);
		data[base + 2] = Float.floatToRawIntBits(z);
		data[base + 3] = -1;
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
