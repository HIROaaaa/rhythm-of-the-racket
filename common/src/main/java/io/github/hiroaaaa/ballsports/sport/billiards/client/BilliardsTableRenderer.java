package io.github.hiroaaaa.ballsports.sport.billiards.client;

import io.github.hiroaaaa.ballsports.BallSportsMod;
import io.github.hiroaaaa.ballsports.core.client.BallSportsClientSettings;
import io.github.hiroaaaa.ballsports.sport.billiards.block.BilliardsTableBlockEntity;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BallId;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BallState;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BilliardsStanceLogic;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.PocketZone;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.TableDimensions;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.WorldRenderer;
import net.minecraft.client.render.block.entity.BlockEntityRenderer;
import net.minecraft.client.render.block.entity.BlockEntityRendererFactory;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.RotationAxis;
import org.joml.Matrix4f;
import org.joml.Quaternionf;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Detailed 3D BlockEntityRenderer for the 5x3 Chinese 8-Ball table:
 * - Carved multi-tier mahogany legs, brass feet/collars, recessed apron, and pearl diamond sights
 * - Leather pocket collars with hanging drop baskets feeding a semi-open under-table ball return track
 * - Visible head-end open Ball Return Tray with 1.6s smooth pocket-to-tray ball rolling animations
 * - Locked pre-shot cue origin & real-time 3D English tip offset visualization on the cue ball
 */
public class BilliardsTableRenderer implements BlockEntityRenderer<BilliardsTableBlockEntity> {

	private static final Identifier SURFACE_TEXTURE = BallSportsMod.id("textures/entity/billiards_surface.png");

	private static final float RENDER_SCALE = 1.60F;
	private static final float FELT_Y = 0.855F;
	private static final float RAIL_TOP_Y = 0.916F;
	private static final float TRACK_FLOOR_Y = 0.562F;
	private static final float BALL_R = (float) (TableDimensions.STANDARD_CHINESE_EIGHT_BALL.ballRadius() * RENDER_SCALE);

	private static final int[] GROUP_COLORS = new int[]{
			0xF2C94C, // 1 / 9: Yellow
			0x2563EB, // 2 / 10: Blue
			0xDC2626, // 3 / 11: Red
			0x7C3AED, // 4 / 12: Purple
			0xEA580C, // 5 / 13: Orange
			0x15803D, // 6 / 14: Green
			0x7F1D1D  // 7 / 15: Maroon
	};

	private static final Map<BlockPos, ClientRollTracker> ROLL_TRACKERS =
			new ConcurrentHashMap<BlockPos, ClientRollTracker>();

	private static final class ClientRollTracker {
		final double[] prevX = new double[16];
		final double[] prevZ = new double[16];
		final boolean[] initialized = new boolean[16];
		final Quaternionf[] rotations = new Quaternionf[16];
		final boolean[] traySeen = new boolean[16];
		final long[] trayStartMs = new long[16];
		boolean trayInitialized;
		long lastFrameMs = System.currentTimeMillis();

		ClientRollTracker() {
			for (int i = 0; i < 16; i++) {
				this.rotations[i] = new Quaternionf();
			}
		}
	}

	public BilliardsTableRenderer(BlockEntityRendererFactory.Context ctx) {
	}

	@Override
	public boolean rendersOutsideBoundingBox(BilliardsTableBlockEntity blockEntity) {
		return true;
	}

	@Override
	public int getRenderDistance() {
		return 96;
	}

	public Box getRenderBoundingBox(BilliardsTableBlockEntity blockEntity) {
		BlockPos pos = blockEntity.getPos();
		return new Box(
				pos.getX() - 3.0D,
				pos.getY() - 0.1D,
				pos.getZ() - 3.0D,
				pos.getX() + 4.0D,
				pos.getY() + 2.2D,
				pos.getZ() + 4.0D
		);
	}

	@Override
	public void render(BilliardsTableBlockEntity entity,
					   float tickDelta,
					   MatrixStack matrices,
					   VertexConsumerProvider vertexConsumers,
					   int packedLight,
					   int overlay) {
		int light = resolveStableTableLight(entity, packedLight);
		ClientRollTracker tracker = ROLL_TRACKERS.get(entity.getPos());
		if (tracker == null) {
			tracker = new ClientRollTracker();
			ROLL_TRACKERS.put(entity.getPos(), tracker);
		}
		long nowMs = System.currentTimeMillis();
		float frameDt = Math.max(0.001F, Math.min(0.05F, (nowMs - tracker.lastFrameMs) / 1000.0F));
		tracker.lastFrameMs = nowMs;

		VertexConsumer vc = vertexConsumers.getBuffer(RenderLayer.getEntityCutoutNoCull(SURFACE_TEXTURE));

		matrices.push();
		matrices.translate(0.5F, 0.0F, 0.5F);
		matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(yawForFacing(entity.getFacing())));

		TableDimensions dims = entity.getDimensions();
		renderTableBody(matrices, vc, light, dims);
		renderBalls(matrices, vc, light, entity.getBalls(), tracker, frameDt);
		renderBallReturnTrayAndAnimations(matrices, vc, light, dims, entity, tracker, nowMs);
		renderActiveCues(matrices, vc, light, entity);
		if (BallSportsClientSettings.isBilliardsAimGuideEnabled()
				&& BilliardsAimController.isInStanceAt(entity.getPos())) {
			renderAimGuide(matrices, vc, light, dims, entity.getBalls(), BilliardsAimController.getLocalYaw());
		}

		matrices.pop();
	}

	private static float yawForFacing(Direction facing) {
		if (facing == Direction.SOUTH) {
			return -90.0F;
		}
		if (facing == Direction.WEST) {
			return 180.0F;
		}
		if (facing == Direction.NORTH) {
			return 90.0F;
		}
		return 0.0F;
	}

	private static int resolveStableTableLight(BilliardsTableBlockEntity entity, int packedLight) {
		if (entity.getWorld() == null) {
			return packedLight;
		}
		int aboveLight = WorldRenderer.getLightmapCoordinates(entity.getWorld(), entity.getPos().up());
		int blockL = Math.max(
				LightmapTextureManager.getBlockLightCoordinates(packedLight),
				LightmapTextureManager.getBlockLightCoordinates(aboveLight));
		int skyL = Math.max(
				LightmapTextureManager.getSkyLightCoordinates(packedLight),
				LightmapTextureManager.getSkyLightCoordinates(aboveLight));
		return LightmapTextureManager.pack(Math.max(5, blockL), skyL);
	}

	private static void renderTableBody(MatrixStack matrices, VertexConsumer vc, int light, TableDimensions dims) {
		float halfBedX = (float) (dims.halfLength() * RENDER_SCALE);
		float halfBedZ = (float) (dims.halfWidth() * RENDER_SCALE);
		float fullBedW = halfBedX * 2.0F;
		float fullBedD = halfBedZ * 2.0F;

		// 1. Carved multi-tier mahogany legs with brass collars & feet
		float legX = halfBedX - 0.14F;
		float legZ = halfBedZ - 0.06F;
		float[] sx = new float[]{-1.0F, 1.0F};
		for (int ix = 0; ix < 2; ix++) {
			for (int iz = 0; iz < 2; iz++) {
				float lx = sx[ix] * legX;
				float lz = sx[iz] * legZ;
				drawBox(matrices, vc, light, lx, 0.000F, lz, 0.25F, 0.044F, 0.25F, 198, 162, 74);
				drawBox(matrices, vc, light, lx, 0.044F, lz, 0.23F, 0.070F, 0.23F, 76, 36, 20);
				drawBox(matrices, vc, light, lx, 0.114F, lz, 0.18F, 0.510F, 0.18F, 92, 46, 26);
				drawBox(matrices, vc, light, lx, 0.624F, lz, 0.22F, 0.036F, 0.22F, 198, 162, 74);
				drawBox(matrices, vc, light, lx, 0.660F, lz, 0.25F, 0.075F, 0.25F, 102, 50, 28);
			}
		}

		// 2. Sculpted apron cabinet underneath slate bed (leaving open space below 0.72 for ball return track)
		drawBox(matrices, vc, light, 0.0F, 0.720F, 0.0F, fullBedW + 0.28F, 0.098F, fullBedD + 0.28F, 106, 52, 28);
		drawBox(matrices, vc, light, 0.0F, 0.706F, 0.0F, fullBedW + 0.31F, 0.014F, fullBedD + 0.31F, 74, 35, 19);

		// 3. Tournament emerald baize playing bed
		drawBox(matrices, vc, light, 0.0F, 0.818F, 0.0F, fullBedW + 0.08F, 0.037F, fullBedD + 0.08F, 22, 118, 82);

		// 4. Head string line & foot spot strictly above FELT_Y
		float headX = (float) (dims.headStringX() * RENDER_SCALE);
		float footX = (float) (dims.footSpotX() * RENDER_SCALE);
		drawBox(matrices, vc, light, headX, FELT_Y + 0.001F, 0.0F, 0.014F, 0.002F, fullBedD - 0.04F, 196, 232, 212);
		drawBox(matrices, vc, light, footX, FELT_Y + 0.001F, 0.0F, 0.028F, 0.002F, 0.028F, 230, 240, 234);

		// 5. Cushion noses around pocket mouths
		float cMouth = 0.14F;
		float sMouth = 0.13F;
		float sideCushionLen = (halfBedX - cMouth - sMouth);
		float sideCushionCenter = sMouth + sideCushionLen * 0.5F;
		float endCushionLen = (halfBedZ - cMouth) * 2.0F;
		float cushH = 0.047F;

		drawBox(matrices, vc, light, -sideCushionCenter, FELT_Y, -halfBedZ - 0.028F, sideCushionLen, cushH, 0.056F, 18, 102, 70);
		drawBox(matrices, vc, light, sideCushionCenter, FELT_Y, -halfBedZ - 0.028F, sideCushionLen, cushH, 0.056F, 18, 102, 70);
		drawBox(matrices, vc, light, -sideCushionCenter, FELT_Y, halfBedZ + 0.028F, sideCushionLen, cushH, 0.056F, 18, 102, 70);
		drawBox(matrices, vc, light, sideCushionCenter, FELT_Y, halfBedZ + 0.028F, sideCushionLen, cushH, 0.056F, 18, 102, 70);
		drawBox(matrices, vc, light, -halfBedX - 0.028F, FELT_Y, 0.0F, 0.056F, cushH, endCushionLen, 18, 102, 70);
		drawBox(matrices, vc, light, halfBedX + 0.028F, FELT_Y, 0.0F, 0.056F, cushH, endCushionLen, 18, 102, 70);

		// 6. Outer mahogany top rails
		float railW = 0.21F;
		float railCenterX = halfBedX + 0.056F + railW * 0.5F;
		float railCenterZ = halfBedZ + 0.056F + railW * 0.5F;
		float railSpanX = (halfBedX + 0.056F) * 2.0F + railW * 2.0F;
		float railSpanZ = (halfBedZ + 0.056F) * 2.0F;
		float railH = RAIL_TOP_Y - 0.818F;

		drawBox(matrices, vc, light, 0.0F, 0.818F, -railCenterZ, railSpanX, railH, railW, 124, 62, 34);
		drawBox(matrices, vc, light, 0.0F, 0.818F, railCenterZ, railSpanX, railH, railW, 124, 62, 34);
		drawBox(matrices, vc, light, -railCenterX, 0.818F, 0.0F, railW, railH, railSpanZ, 118, 58, 32);
		drawBox(matrices, vc, light, railCenterX, 0.818F, 0.0F, railW, railH, railSpanZ, 118, 58, 32);

		// 7. Pearl-white diamond sights along top rails
		for (int i = 1; i <= 3; i++) {
			float frac = i * 0.25F;
			float dx = halfBedX * frac;
			drawBox(matrices, vc, light, -dx, RAIL_TOP_Y + 0.001F, -railCenterZ, 0.030F, 0.003F, 0.024F, 242, 238, 224);
			drawBox(matrices, vc, light, dx, RAIL_TOP_Y + 0.001F, -railCenterZ, 0.030F, 0.003F, 0.024F, 242, 238, 224);
			drawBox(matrices, vc, light, -dx, RAIL_TOP_Y + 0.001F, railCenterZ, 0.030F, 0.003F, 0.024F, 242, 238, 224);
			drawBox(matrices, vc, light, dx, RAIL_TOP_Y + 0.001F, railCenterZ, 0.030F, 0.003F, 0.024F, 242, 238, 224);
		}
		for (int i = -1; i <= 1; i += 2) {
			float dz = halfBedZ * 0.5F * i;
			drawBox(matrices, vc, light, -railCenterX, RAIL_TOP_Y + 0.001F, dz, 0.024F, 0.003F, 0.030F, 242, 238, 224);
			drawBox(matrices, vc, light, railCenterX, RAIL_TOP_Y + 0.001F, dz, 0.024F, 0.003F, 0.030F, 242, 238, 224);
		}

		// 8. 6 Pocket wells, brass corner/side plates, leather rims & hanging drop baskets
		List<PocketZone> pockets = dims.pockets();
		for (int i = 0; i < pockets.size(); i++) {
			PocketZone p = pockets.get(i);
			float px = (float) (p.x() * RENDER_SCALE);
			float pz = (float) (p.z() * RENDER_SCALE);
			float holeSize = p.isCorner() ? 0.16F : 0.15F;
			drawBox(matrices, vc, light, px, FELT_Y + 0.001F, pz, holeSize, 0.005F, holeSize, 16, 16, 20);
			// Hanging dark woven basket / chute under each pocket connecting into ball return track
			drawBox(matrices, vc, light, px, 0.585F, pz, holeSize * 0.88F, 0.135F, holeSize * 0.88F, 36, 26, 24);
			if (p.isCorner()) {
				float bx = Math.signum(px) * (halfBedX + 0.14F);
				float bz = Math.signum(pz) * (halfBedZ + 0.14F);
				drawBox(matrices, vc, light, bx, RAIL_TOP_Y + 0.001F, bz, 0.25F, 0.006F, 0.25F, 198, 162, 74);
			} else {
				float bz = Math.signum(pz) * (halfBedZ + 0.16F);
				drawBox(matrices, vc, light, 0.0F, RAIL_TOP_Y + 0.001F, bz, 0.25F, 0.006F, 0.20F, 198, 162, 74);
			}
		}

		// 9. Under-table semi-open Ball Return Track rails leading to head-end (-X) Ball Tray
		float trackLen = fullBedW + 0.14F;
		drawBox(matrices, vc, light, 0.0F, TRACK_FLOOR_Y - 0.012F, -0.78F, trackLen, 0.012F, 0.022F, 152, 132, 92);
		drawBox(matrices, vc, light, 0.0F, TRACK_FLOOR_Y - 0.012F, -0.68F, trackLen, 0.012F, 0.022F, 152, 132, 92);
		drawBox(matrices, vc, light, 0.0F, TRACK_FLOOR_Y - 0.012F, 0.68F, trackLen, 0.012F, 0.022F, 152, 132, 92);
		drawBox(matrices, vc, light, 0.0F, TRACK_FLOOR_Y - 0.012F, 0.78F, trackLen, 0.012F, 0.022F, 152, 132, 92);

		// 10. Open Head-End (-X) Visible Ball Collection Tray
		float trayX = -halfBedX - 0.22F;
		float trayD = 1.62F;
		float trayW = 0.22F;
		drawBox(matrices, vc, light, trayX, TRACK_FLOOR_Y - 0.018F, 0.0F, trayW, 0.018F, trayD, 22, 86, 60);
		drawBox(matrices, vc, light, trayX - trayW * 0.5F - 0.015F, TRACK_FLOOR_Y - 0.018F, 0.0F, 0.030F, 0.088F, trayD + 0.04F, 84, 42, 22);
		drawBox(matrices, vc, light, trayX, TRACK_FLOOR_Y - 0.018F, -trayD * 0.5F - 0.015F, trayW + 0.03F, 0.088F, 0.030F, 84, 42, 22);
		drawBox(matrices, vc, light, trayX, TRACK_FLOOR_Y - 0.018F, trayD * 0.5F + 0.015F, trayW + 0.03F, 0.088F, 0.030F, 84, 42, 22);
	}

	private static void renderBalls(MatrixStack matrices,
									VertexConsumer vc,
									int light,
									List<BallState> balls,
									ClientRollTracker tracker,
									float frameDt) {
		for (int i = 0; i < balls.size(); i++) {
			BallState b = balls.get(i);
			if (b.isPocketed()) {
				tracker.initialized[b.id().number] = false;
				continue;
			}
			int idx = b.id().number;
			if (!tracker.initialized[idx]) {
				tracker.prevX[idx] = b.x();
				tracker.prevZ[idx] = b.z();
				tracker.initialized[idx] = true;
			} else {
				double dx = b.x() - tracker.prevX[idx];
				double dz = b.z() - tracker.prevZ[idx];
				double dist = Math.hypot(dx, dz);
				if (dist > 1.0e-5) {
					float angle = (float) (dist / TableDimensions.STANDARD_CHINESE_EIGHT_BALL.ballRadius());
					float ax = (float) (dz / dist);
					float az = (float) (-dx / dist);
					tracker.rotations[idx].premul(new Quaternionf().fromAxisAngleRad(ax, 0.0F, az, angle));
				}
				if (Math.abs(b.spinSide()) > 0.2) {
					tracker.rotations[idx].premul(new Quaternionf().fromAxisAngleRad(
							0.0F, 1.0F, 0.0F, (float) (b.spinSide() * frameDt)));
				}
				tracker.prevX[idx] = b.x();
				tracker.prevZ[idx] = b.z();
			}

			matrices.push();
			matrices.translate((float) (b.x() * RENDER_SCALE), FELT_Y + BALL_R, (float) (b.z() * RENDER_SCALE));
			matrices.multiply(tracker.rotations[idx]);
			drawBallSphere(matrices, vc, light, b.id());
			matrices.pop();
		}
	}

	private static void renderBallReturnTrayAndAnimations(MatrixStack matrices,
														  VertexConsumer vc,
														  int light,
														  TableDimensions dims,
														  BilliardsTableBlockEntity entity,
														  ClientRollTracker tracker,
														  long nowMs) {
		List<BallId> trayOrder = entity.getPocketedTrayOrder();
		boolean[] inTrayNow = new boolean[16];
		for (int i = 0; i < trayOrder.size(); i++) {
			inTrayNow[trayOrder.get(i).number] = true;
		}
		for (int n = 1; n <= 15; n++) {
			if (!inTrayNow[n]) {
				tracker.traySeen[n] = false;
			}
		}

		float halfBedX = (float) (dims.halfLength() * RENDER_SCALE);
		float trayX = -halfBedX - 0.22F;
		float trayBallY = TRACK_FLOOR_Y + BALL_R;
		List<PocketZone> pockets = dims.pockets();

		for (int slot = 0; slot < trayOrder.size(); slot++) {
			BallId id = trayOrder.get(slot);
			int num = id.number;
			if (!tracker.traySeen[num]) {
				tracker.traySeen[num] = true;
				tracker.trayStartMs[num] = tracker.trayInitialized ? nowMs : (nowMs - 2000L);
			}
			float prog = MathHelper.clamp((nowMs - tracker.trayStartMs[num]) / 1600.0F, 0.0F, 1.0F);
			float targetZ = -0.68F + slot * (BALL_R * 2.08F);

			float bx;
			float by;
			float bz;
			if (prog < 1.0F) {
				BallState bs = entity.getRuleEngine().findBall(id);
				int pid = bs != null ? bs.pocketId() : -1;
				PocketZone pz = (pid >= 0 && pid < pockets.size()) ? pockets.get(pid) : pockets.get(0);
				float px = (float) (pz.x() * RENDER_SCALE);
				float pzz = (float) (pz.z() * RENDER_SCALE);
				float railZ = pzz < 0.0F ? -0.73F : 0.73F;

				if (prog < 0.22F) {
					float u = prog / 0.22F;
					bx = px;
					by = MathHelper.lerp(u, FELT_Y - 0.02F, trayBallY);
					bz = MathHelper.lerp(u, pzz, railZ);
				} else if (prog < 0.80F) {
					float u = (prog - 0.22F) / 0.58F;
					bx = MathHelper.lerp(u, px, trayX);
					by = trayBallY;
					bz = railZ;
				} else {
					float u = (prog - 0.80F) / 0.20F;
					bx = trayX;
					by = trayBallY;
					bz = MathHelper.lerp(u, railZ, targetZ);
				}
			} else {
				bx = trayX;
				by = trayBallY;
				bz = targetZ;
			}

			matrices.push();
			matrices.translate(bx, by, bz);
			if (prog < 1.0F) {
				matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(prog * 720.0F));
			}
			drawBallSphere(matrices, vc, light, id);
			matrices.pop();
		}
		tracker.trayInitialized = true;
	}

	private static void drawBallSphere(MatrixStack matrices, VertexConsumer vc, int light, BallId id) {
		MatrixStack.Entry entry = matrices.peek();
		Matrix4f mat = entry.getPositionMatrix();

		final int latBands = 6;
		final int lonSlices = 10;
		for (int lat = 0; lat < latBands; lat++) {
			float theta0 = (float) (-Math.PI * 0.5 + Math.PI * lat / latBands);
			float theta1 = (float) (-Math.PI * 0.5 + Math.PI * (lat + 1) / latBands);
			float y0 = (float) Math.sin(theta0);
			float r0 = (float) Math.cos(theta0);
			float y1 = (float) Math.sin(theta1);
			float r1 = (float) Math.cos(theta1);
			float midY = (y0 + y1) * 0.5F;

			for (int lon = 0; lon < lonSlices; lon++) {
				float phi0 = (float) (2.0 * Math.PI * lon / lonSlices);
				float phi1 = (float) (2.0 * Math.PI * (lon + 1) / lonSlices);

				float x00 = r0 * (float) Math.cos(phi0);
				float z00 = r0 * (float) Math.sin(phi0);
				float x10 = r0 * (float) Math.cos(phi1);
				float z10 = r0 * (float) Math.sin(phi1);
				float x11 = r1 * (float) Math.cos(phi1);
				float z11 = r1 * (float) Math.sin(phi1);
				float x01 = r1 * (float) Math.cos(phi0);
				float z01 = r1 * (float) Math.sin(phi0);

				float nx = (x00 + x10 + x11 + x01) * 0.25F;
				float ny = midY;
				float nz = (z00 + z10 + z11 + z01) * 0.25F;
				float nLen = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
				if (nLen > 1.0e-5F) {
					nx /= nLen;
					ny /= nLen;
					nz /= nLen;
				}

				int rgb = resolveBallPatchColor(id, midY, lat, lon);
				int cr = (rgb >> 16) & 0xFF;
				int cg = (rgb >> 8) & 0xFF;
				int cb = rgb & 0xFF;

				emitSurfaceQuad(vc, entry, mat, light,
						x00 * BALL_R, y0 * BALL_R, z00 * BALL_R,
						x10 * BALL_R, y0 * BALL_R, z10 * BALL_R,
						x11 * BALL_R, y1 * BALL_R, z11 * BALL_R,
						x01 * BALL_R, y1 * BALL_R, z01 * BALL_R,
						nx, ny, nz, cr, cg, cb);
			}
		}
	}

	private static int resolveBallPatchColor(BallId id, float midY, int lat, int lon) {
		if (id.isCueBall()) {
			if (lat == 3 && lon == 0) {
				return 0xC83232;
			}
			return 0xF7F5ED;
		}
		if (id.isEightBall()) {
			if (Math.abs(midY) > 0.78F) {
				return 0xF2EFE6;
			}
			return 0x1A1B20;
		}
		int idx = id.isSolid() ? (id.number - 1) : (id.number - 9);
		int baseColor = GROUP_COLORS[Math.max(0, Math.min(GROUP_COLORS.length - 1, idx))];
		if (id.isSolid()) {
			if (midY > 0.80F) {
				return 0xF4F2EA;
			}
			return baseColor;
		}
		if (Math.abs(midY) <= 0.45F) {
			return baseColor;
		}
		return 0xF5F3EB;
	}

	private static void drawBox(MatrixStack matrices,
								VertexConsumer vc,
								int light,
								float cx,
								float baseY,
								float cz,
								float w,
								float h,
								float d,
								int r,
								int g,
								int b) {
		float x0 = cx - w * 0.5F;
		float x1 = cx + w * 0.5F;
		float y0 = baseY;
		float y1 = baseY + h;
		float z0 = cz - d * 0.5F;
		float z1 = cz + d * 0.5F;

		MatrixStack.Entry entry = matrices.peek();
		Matrix4f mat = entry.getPositionMatrix();

		emitSurfaceQuad(vc, entry, mat, light, x0, y1, z1, x1, y1, z1, x1, y1, z0, x0, y1, z0,
				0.0F, 1.0F, 0.0F, r, g, b);
		emitSurfaceQuad(vc, entry, mat, light, x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1,
				0.0F, -1.0F, 0.0F, (r * 200) / 255, (g * 200) / 255, (b * 200) / 255);
		emitSurfaceQuad(vc, entry, mat, light, x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1,
				0.0F, 0.0F, 1.0F, (r * 235) / 255, (g * 235) / 255, (b * 235) / 255);
		emitSurfaceQuad(vc, entry, mat, light, x1, y0, z0, x0, y0, z0, x0, y1, z0, x1, y1, z0,
				0.0F, 0.0F, -1.0F, (r * 235) / 255, (g * 235) / 255, (b * 235) / 255);
		emitSurfaceQuad(vc, entry, mat, light, x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0,
				-1.0F, 0.0F, 0.0F, (r * 220) / 255, (g * 220) / 255, (b * 220) / 255);
		emitSurfaceQuad(vc, entry, mat, light, x1, y0, z1, x1, y0, z0, x1, y1, z0, x1, y1, z1,
				1.0F, 0.0F, 0.0F, (r * 220) / 255, (g * 220) / 255, (b * 220) / 255);
	}

	private static void emitSurfaceQuad(VertexConsumer vc,
										MatrixStack.Entry entry,
										Matrix4f mat,
										int light,
										float x0, float y0, float z0,
										float x1, float y1, float z1,
										float x2, float y2, float z2,
										float x3, float y3, float z3,
										float nx, float ny, float nz,
										int r, int g, int b) {
		vc.vertex(mat, x0, y0, z0).color(r, g, b, 255).texture(0.1F, 0.9F)
				.overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry, nx, ny, nz);
		vc.vertex(mat, x1, y1, z1).color(r, g, b, 255).texture(0.9F, 0.9F)
				.overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry, nx, ny, nz);
		vc.vertex(mat, x2, y2, z2).color(r, g, b, 255).texture(0.9F, 0.1F)
				.overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry, nx, ny, nz);
		vc.vertex(mat, x3, y3, z3).color(r, g, b, 255).texture(0.1F, 0.1F)
				.overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry, nx, ny, nz);
	}

	private static void renderActiveCues(MatrixStack matrices,
										 VertexConsumer vc,
										 int light,
										 BilliardsTableBlockEntity entity) {
		List<BilliardsClientAnimator.TableCueVisual> visuals =
				BilliardsClientAnimator.getActiveTableVisuals(entity.getPos());
		if (visuals.isEmpty()) {
			return;
		}
		BallState cue = entity.getRuleEngine().findBall(BallId.CUE_BALL);
		for (int i = 0; i < visuals.size(); i++) {
			BilliardsClientAnimator.TableCueVisual v = visuals.get(i);
			double anchorLocalX;
			double anchorLocalZ;
			if (v.hasLockedOrigin) {
				anchorLocalX = v.originX;
				anchorLocalZ = v.originZ;
			} else if (cue != null && !cue.isPocketed()) {
				anchorLocalX = cue.x();
				anchorLocalZ = cue.z();
			} else {
				continue;
			}
			float cx = (float) (anchorLocalX * RENDER_SCALE);
			float cz = (float) (anchorLocalZ * RENDER_SCALE);

			matrices.push();
			matrices.translate(cx, FELT_Y + BALL_R, cz);
			matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees((float) -Math.toDegrees(v.localYaw)));

			float liftRetract = (1.0F - v.stanceBlend);
			float tipYOff = v.tipY * BALL_R * 0.72F + liftRetract * 0.12F;
			float tipZOff = v.tipX * BALL_R * 0.72F;
			float tipX = -(BALL_R + 0.048F) + (float) (v.strokeOffset * 0.45) - liftRetract * 0.32F;

			// Vivid English contact dot right on cue ball back face while aiming
			if (!v.stroking && v.stanceBlend > 0.25F) {
				drawBox(matrices, vc, light, -(BALL_R + 0.004F),
						v.tipY * BALL_R * 0.72F - 0.005F, tipZOff,
						0.008F, 0.010F, 0.010F, 220, 42, 42);
			}

			matrices.push();
			matrices.translate(tipX, tipYOff, tipZOff);
			matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(-6.2F));
			drawBox(matrices, vc, light, -0.014F, -0.010F, 0.0F, 0.028F, 0.020F, 0.020F, 50, 132, 214);
			drawBox(matrices, vc, light, -0.046F, -0.011F, 0.0F, 0.036F, 0.022F, 0.022F, 240, 236, 224);
			drawBox(matrices, vc, light, -0.514F, -0.014F, 0.0F, 0.900F, 0.028F, 0.028F, 224, 186, 128);
			drawBox(matrices, vc, light, -1.214F, -0.018F, 0.0F, 0.500F, 0.036F, 0.036F, 70, 34, 20);
			matrices.pop();

			if (v.usingRestCue) {
				float restX = -0.38F;
				drawBox(matrices, vc, light, restX, -BALL_R + 0.002F, tipZOff * 0.5F, 0.036F, 0.075F, 0.14F, 204, 166, 72);
				drawBox(matrices, vc, light, restX - 0.45F, 0.032F, 0.08F, 0.90F, 0.022F, 0.022F, 148, 92, 48);
			}
			matrices.pop();
		}
	}

	private static void renderAimGuide(MatrixStack matrices,
									   VertexConsumer vc,
									   int light,
									   TableDimensions dims,
									   List<BallState> balls,
									   double localYaw) {
		BilliardsStanceLogic.AimGuidePreview guide = BilliardsStanceLogic.computeAimGuide(dims, balls, localYaw);
		if (guide == null) {
			return;
		}
		float lineY = FELT_Y + 0.005F;
		float sx = (float) (guide.startX() * RENDER_SCALE);
		float sz = (float) (guide.startZ() * RENDER_SCALE);
		float gx = (float) (guide.ghostX() * RENDER_SCALE);
		float gz = (float) (guide.ghostZ() * RENDER_SCALE);

		drawFeltLine(matrices, vc, light, sx, sz, gx, gz, lineY, 0.010F, 245, 248, 255);
		drawGhostRing(matrices, vc, light, gx, gz, lineY + 0.001F, BALL_R, 120, 230, 255);

		if (guide.hitBall()) {
			float tx = (float) (guide.targetCenterX() * RENDER_SCALE);
			float tz = (float) (guide.targetCenterZ() * RENDER_SCALE);
			float ox = (float) (guide.objDirX() * 0.62);
			float oz = (float) (guide.objDirZ() * 0.62);
			drawFeltLine(matrices, vc, light, tx, tz, tx + ox, tz + oz, lineY, 0.011F, 255, 212, 72);
			double sepLen = Math.hypot(guide.cueSepDirX(), guide.cueSepDirZ());
			if (sepLen > 1.0e-3) {
				float cx2 = (float) (guide.cueSepDirX() * 0.42);
				float cz2 = (float) (guide.cueSepDirZ() * 0.42);
				drawFeltLine(matrices, vc, light, gx, gz, gx + cx2, gz + cz2, lineY, 0.009F, 72, 226, 200);
			}
		} else {
			float rx = (float) (guide.reflectDirX() * 0.52);
			float rz = (float) (guide.reflectDirZ() * 0.52);
			drawFeltLine(matrices, vc, light, gx, gz, gx + rx, gz + rz, lineY, 0.009F, 72, 226, 200);
		}
	}

	private static void drawGhostRing(MatrixStack matrices,
									  VertexConsumer vc,
									  int light,
									  float cx,
									  float cz,
									  float y,
									  float radius,
									  int r,
									  int g,
									  int b) {
		final int segs = 12;
		for (int i = 0; i < segs; i++) {
			double a0 = 2.0 * Math.PI * i / segs;
			double a1 = 2.0 * Math.PI * (i + 1) / segs;
			drawFeltLine(matrices, vc, light,
					cx + (float) Math.cos(a0) * radius, cz + (float) Math.sin(a0) * radius,
					cx + (float) Math.cos(a1) * radius, cz + (float) Math.sin(a1) * radius,
					y, 0.006F, r, g, b);
		}
	}

	private static void drawFeltLine(MatrixStack matrices,
									 VertexConsumer vc,
									 int light,
									 float x0, float z0,
									 float x1, float z1,
									 float y, float halfW,
									 int r, int g, int b) {
		float dx = x1 - x0;
		float dz = z1 - z0;
		float len = (float) Math.sqrt(dx * dx + dz * dz);
		if (len < 1.0e-4F) {
			return;
		}
		float px = (-dz / len) * halfW;
		float pz = (dx / len) * halfW;
		MatrixStack.Entry entry = matrices.peek();
		Matrix4f mat = entry.getPositionMatrix();
		emitSurfaceQuad(vc, entry, mat, light,
				x0 - px, y, z0 - pz,
				x0 + px, y, z0 + pz,
				x1 + px, y, z1 + pz,
				x1 - px, y, z1 - pz,
				0.0F, 1.0F, 0.0F, r, g, b);
	}
}
