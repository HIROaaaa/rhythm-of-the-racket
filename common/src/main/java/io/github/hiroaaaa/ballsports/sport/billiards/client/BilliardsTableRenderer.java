package io.github.hiroaaaa.ballsports.sport.billiards.client;

import io.github.hiroaaaa.ballsports.BallSportsMod;
import io.github.hiroaaaa.ballsports.core.client.BallSportsClientSettings;
import io.github.hiroaaaa.ballsports.core.client.TableRenderCulling;
import io.github.hiroaaaa.ballsports.core.registry.ModItems;
import io.github.hiroaaaa.ballsports.sport.billiards.block.BilliardsTableBlockEntity;
import io.github.hiroaaaa.ballsports.sport.billiards.block.BilliardsTableGeometry;
import io.github.hiroaaaa.ballsports.sport.billiards.client.BilliardsPocketMesh.Segment;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BallId;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BallState;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BilliardsCueGeometry;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BilliardsStanceLogic;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.PocketZone;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.TableDimensions;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.BilliardsGameMode;

import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.WorldRenderer;
import net.minecraft.client.render.block.entity.BlockEntityRenderer;
import net.minecraft.client.render.block.entity.BlockEntityRendererFactory;
import net.minecraft.client.render.model.json.ModelTransformationMode;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.RotationAxis;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;

import static io.github.hiroaaaa.ballsports.sport.billiards.block.BilliardsTableCoords.FELT_Y;
import static io.github.hiroaaaa.ballsports.sport.billiards.block.BilliardsTableCoords.RAIL_TOP_Y;
import static io.github.hiroaaaa.ballsports.sport.billiards.block.BilliardsTableCoords.RENDER_SCALE;

/**
 * Detailed 3D BlockEntityRenderer for the 5x3 Chinese 8-Ball tournament table:
 * - Sculpted electroplated gold & chrome-silver pedestal legs, piano-black lacquered apron,
 *   classic tournament green baize, recessed circular pockets with curved castings, and diamond sights
 * - Seamless sloped exterior side-rim return chutes & mitered corner elbows feeding a compact,
 *   downward-tilted (+X) foot-end triangular rack collection tray opposite the (-X) cue ball spot
 * - 1.40s four-phase mechanical triangular rack setup animation from the +X collection tray
 * - Synchronized single-source-of-truth 3D cue & rest-bridge rendering with English tip contact dot
 */
public class BilliardsTableRenderer implements BlockEntityRenderer<BilliardsTableBlockEntity> {

	private static final RenderLayer BALL_LAYER = RenderLayer.getEntityCutout(
			BallSportsMod.id("textures/entity/billiards_balls.png"));
	private static final Identifier SURFACE_TEXTURE = BallSportsMod.id("textures/entity/billiards_surface.png");

	// Center of the opaque white texel in the 16px surface texture.
	private static final float WHITE_UV = 8.5F / 16.0F;
	private static final float TRAY_BASE_Y = 0.500F;
	private static final float TRAY_TILT_DEG = -25.0F;
	private static final float CHUTE_HIGH_Y = 0.650F;
	private static final float CHUTE_LOW_Y = 0.545F;
	private static final float TRAY_ENTRY_Y = 0.505F;
	private static final float EXT_CHUTE_Z_OFFSET = 0.255F;
	private static final float RACK_DURATION_MS = BilliardsTableBlockEntity.RACK_ANIM_TICKS * 50.0F;

	private static final int[] TABLE_COLORS = {
			0x181A1E, // FOOT
			0xD4DAE2, // FOOT_TRIM
			0xEEF2F8, // FOOT_COLLAR
			0xE2BA56, // PLINTH
			0xF8E294, // PLINTH_TRIM
			0x1A1C22, // LEG
			0xE4BE5C, // LEG_BRASS
			0xDEE4EC, // LEG_SILVER
			0xE8ECF2, // LEG_COLLAR
			0xC4CCD6, // BRACE
			0xE4BC58, // BRACE_CENTER
			0xD6DCE4, // APRON_TRIM
			0xE6BE5C, // APRON_BAND
			0x167644, // FELT
			0x105E34, // CUSHION
			0x221E20, // RAIL
			0xE2BA58, // RAIL_TRIM
	};

	private static final Map<BilliardsTableBlockEntity, TableAnimationState> ANIMATIONS =
			new WeakHashMap<BilliardsTableBlockEntity, TableAnimationState>();

	private static final class TableAnimationState {
		BallState sample;
		long sampleTimeMs;
		final Quaternionf orientation = new Quaternionf();
		final Quaternionf rotation = new Quaternionf();
		final float[] pose = new float[4];
		final float[] slot = new float[2];
		final boolean[] inTray = new boolean[BallId.TOTAL_COUNT];
		final boolean[] traySeen = new boolean[BallId.TOTAL_COUNT];
		final long[] trayStartMs = new long[BallId.TOTAL_COUNT];
		boolean trayInitialized;
		int lastRackSeq = -1;
		long rackAnimStartMs;
	}

	public BilliardsTableRenderer(BlockEntityRendererFactory.Context ctx) {
	}

	@Override
	public boolean rendersOutsideBoundingBox(BilliardsTableBlockEntity blockEntity) {
		return false;
	}

	@Override
	public int getRenderDistance() {
		return 112;
	}

	public Box getRenderBoundingBox(BilliardsTableBlockEntity blockEntity) {
		BlockPos pos = blockEntity.getPos();
		return new Box(
				pos.getX() - 5.5D,
				pos.getY() - 0.2D,
				pos.getZ() - 5.5D,
				pos.getX() + 6.5D,
				pos.getY() + 2.8D,
				pos.getZ() + 6.5D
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
		MinecraftClient mc = MinecraftClient.getInstance();
		boolean participant = BilliardsAimController.isInStanceAt(entity.getPos())
				|| (mc != null && mc.player != null && entity.isPlayerSeated(mc.player.getUuid()));
		boolean showOverlay = TableRenderCulling.shouldRenderOverlay(
				entity.getPos(), TableRenderCulling.TableKind.BILLIARDS, participant);
		boolean showDetail = TableRenderCulling.shouldRenderDetail(
				entity.getPos(), TableRenderCulling.TableKind.BILLIARDS, participant);
		TableAnimationState tracker = ANIMATIONS.computeIfAbsent(entity, table -> new TableAnimationState());
		long nowMs = System.currentTimeMillis();

		int rackTicks = entity.getRackAnimTicks();
		int rackSeq = entity.getRackAnimSeq();
		float rackProgress = -1.0F;
		if (rackTicks > 0) {
			if (tracker.lastRackSeq != rackSeq) {
				tracker.lastRackSeq = rackSeq;
				float elapsedMs = (BilliardsTableBlockEntity.RACK_ANIM_TICKS - rackTicks) * 50.0F;
				tracker.rackAnimStartMs = nowMs - (long) Math.max(0.0F, elapsedMs);
			}
			rackProgress = MathHelper.clamp((nowMs - tracker.rackAnimStartMs) / RACK_DURATION_MS, 0.0F, 1.0F);
		} else {
			tracker.lastRackSeq = rackSeq;
		}



		matrices.push();
		matrices.translate(0.5F, 0.0F, 0.5F);
		matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(yawForFacing(entity.getFacing())));

		TableDimensions dims = entity.getDimensions();
		BilliardsGameMode mode = entity.getGameMode();
		float ballR = (float) (dims.ballRadius() * RENDER_SCALE);
		VertexConsumer vc = vertexConsumers.getBuffer(RenderLayer.getEntityCutoutNoCull(SURFACE_TEXTURE));
		renderTableBody(matrices, vc, light, dims, mode, ballR);
		if (!showDetail) {
			matrices.pop();
			return;
		}
		renderRackFrame(matrices, vc, light, dims, mode, ballR, rackProgress, tracker);

		if (showOverlay
				&& rackProgress < 0.0F
				&& BallSportsClientSettings.isBilliardsAimGuideEnabled()
				&& BilliardsAimController.isInStanceAt(entity.getPos())) {
			renderAimGuide(matrices, vc, LightmapTextureManager.pack(15, 15), dims, ballR);
		}

		if (rackProgress < 0.0F) {
			renderActiveCues(matrices, vertexConsumers, light, entity, showOverlay);
		}

		List<BallState> balls = entity.getBalls();
		if (!balls.isEmpty() && tracker.sample != balls.get(0)) {
			tracker.sample = balls.get(0);
			tracker.sampleTimeMs = nowMs;
		}
		float sampleAge = MathHelper.clamp((nowMs - tracker.sampleTimeMs) / 1000.0F, 0.0F, 0.05F);
		VertexConsumer ballVertices = vertexConsumers.getBuffer(BALL_LAYER);
		renderBalls(matrices, ballVertices, light, dims, mode, ballR, balls, sampleAge, rackProgress, tracker);
		renderBallReturnTrayAndAnimations(matrices, ballVertices, light, dims, mode, ballR,
				entity, tracker, nowMs, rackProgress);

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

	private static void renderTableBody(MatrixStack matrices,
										VertexConsumer vc,
										int light,
										TableDimensions dims,
										BilliardsGameMode mode,
										float ballR) {
		float halfBedX = (float) (dims.halfLength() * RENDER_SCALE);
		float halfBedZ = (float) (dims.halfWidth() * RENDER_SCALE);

		for (BilliardsTableGeometry.Piece box : BilliardsTableGeometry.pieces(dims)) {
			int rgb = TABLE_COLORS[box.surface.ordinal()];
			if (box.surface == BilliardsTableGeometry.Surface.CUSHION) {
				drawCushion(matrices, vc, light, box, rgb);
			} else {
				drawBox(matrices, vc, light, box.x, box.y, box.z, box.width, box.height, box.depth,
						(rgb >> 16) & 255, (rgb >> 8) & 255, rgb & 255);
			}
		}

		// Flat markings avoid a second, nearly coplanar underside against the cloth.
		float headX = (float) (dims.headStringX() * RENDER_SCALE);
		float footX = (float) (dims.footSpotX() * RENDER_SCALE);
		drawFeltLine(matrices, vc, light, headX, -halfBedZ + 0.02F, headX, halfBedZ - 0.02F,
				FELT_Y + 0.004F, 0.007F, 214, 236, 220);
		if (!dims.isSnooker()) {
			drawFeltLine(matrices, vc, light, footX - 0.012F, 0, footX + 0.012F, 0,
					FELT_Y + 0.007F, 0.012F, 236, 244, 238);
		}
		if (dims.isSnooker()) {
			float dRad = (float) (dims.snookerDRadius() * RENDER_SCALE);
			final int dSegs = 16;
			float lineY = FELT_Y + 0.005F;
			for (int s = 0; s < dSegs; s++) {
				double a0 = Math.PI * 0.5 + Math.PI * s / dSegs;
				double a1 = Math.PI * 0.5 + Math.PI * (s + 1) / dSegs;
				drawFeltLine(matrices, vc, light,
						headX + (float) Math.cos(a0) * dRad, (float) Math.sin(a0) * dRad,
						headX + (float) Math.cos(a1) * dRad, (float) Math.sin(a1) * dRad,
						lineY, 0.007F, 224, 242, 230);
			}
			for (int c = 0; c < BallId.SNOOKER_COLOR_ORDER.length; c++) {
				double[] sp = dims.snookerSpot(BallId.SNOOKER_COLOR_ORDER[c]);
				float x = (float) (sp[0] * RENDER_SCALE);
				float z = (float) (sp[1] * RENDER_SCALE);
				drawFeltLine(matrices, vc, light, x - 0.011F, z, x + 0.011F, z,
						FELT_Y + 0.008F, 0.011F, 236, 244, 238);
			}
		}

		float railCenterX = halfBedX + BilliardsTableGeometry.RAIL_CENTER_OFFSET;
		float railCenterZ = halfBedZ + BilliardsTableGeometry.RAIL_CENTER_OFFSET;

		// 7. Pearl-white diamond sights along top rails
		for (int i = 1; i <= 3; i++) {
			float frac = i * 0.25F;
			float dx = halfBedX * frac;
			drawBox(matrices, vc, light, -dx, RAIL_TOP_Y + 0.001F, -railCenterZ, 0.030F, 0.003F, 0.024F, 244, 240, 228);
			drawBox(matrices, vc, light, dx, RAIL_TOP_Y + 0.001F, -railCenterZ, 0.030F, 0.003F, 0.024F, 244, 240, 228);
			drawBox(matrices, vc, light, -dx, RAIL_TOP_Y + 0.001F, railCenterZ, 0.030F, 0.003F, 0.024F, 244, 240, 228);
			drawBox(matrices, vc, light, dx, RAIL_TOP_Y + 0.001F, railCenterZ, 0.030F, 0.003F, 0.024F, 244, 240, 228);
		}
		for (int i = -1; i <= 1; i += 2) {
			float dz = halfBedZ * 0.5F * i;
			drawBox(matrices, vc, light, -railCenterX, RAIL_TOP_Y + 0.001F, dz, 0.024F, 0.003F, 0.030F, 244, 240, 228);
			drawBox(matrices, vc, light, railCenterX, RAIL_TOP_Y + 0.001F, dz, 0.024F, 0.003F, 0.030F, 244, 240, 228);
		}

		// Recessed wells and rail-facing liners feed the exterior return chutes.
		float extChuteZ = halfBedZ + EXT_CHUTE_Z_OFFSET;
		float chuteStartX = -halfBedX - 0.16F;
		float chuteCornerX = halfBedX + 0.10F;
		List<PocketZone> pockets = dims.pockets();
		for (int i = 0; i < pockets.size(); i++) {
			PocketZone p = pockets.get(i);
			float px = (float) (p.x() * RENDER_SCALE);
			float pz = (float) (p.z() * RENDER_SCALE);
			float sideZSign = pz < 0.0F ? -1.0F : 1.0F;
			drawPocket(matrices, vc, light, dims, p, px, pz);

			// Angled chrome drop spout connecting pocket bottom seamlessly into the sloped exterior side chute
			float clampedX = MathHelper.clamp(px, chuteStartX + 0.05F, chuteCornerX - 0.05F);
			float chuteYHere = chuteYAtX(halfBedX, clampedX);
			float spoutStartY = 0.665F;
			float spoutMidZ = (pz + sideZSign * extChuteZ) * 0.5F;
			float spoutSpanZ = Math.abs(sideZSign * extChuteZ - pz) + 0.04F;
			float spoutMidY = (spoutStartY + chuteYHere) * 0.5F;
			float spoutSlopeX = -sideZSign * (float) Math.atan2(chuteYHere - spoutStartY, Math.max(0.05F, spoutSpanZ));
			matrices.push();
			matrices.translate(clampedX, spoutMidY, spoutMidZ);
			matrices.multiply(RotationAxis.POSITIVE_X.rotation(spoutSlopeX));
			drawBox(matrices, vc, light, 0.0F, -0.014F, 0.0F, 0.105F, 0.014F, spoutSpanZ, 198, 204, 214);
			drawBox(matrices, vc, light, -0.052F, -0.010F, 0.0F, 0.014F, 0.032F, spoutSpanZ, 226, 186, 88);
			drawBox(matrices, vc, light, 0.052F, -0.010F, 0.0F, 0.014F, 0.032F, spoutSpanZ, 226, 186, 88);
			matrices.pop();
		}

		// 9. Seamless Exterior Side-Rim Ball Return Chutes sloping (-X -> +X) into Mitered Corner Elbows & Foot Cross-Chutes
		float chuteLen = chuteCornerX - chuteStartX;
		float chuteMidX = (chuteStartX + chuteCornerX) * 0.5F;
		float chuteMidY = (CHUTE_HIGH_Y + CHUTE_LOW_Y) * 0.5F;
		float sideSlopeRad = (float) Math.atan2(CHUTE_LOW_Y - CHUTE_HIGH_Y, chuteLen);

		float crossInnerZ = 0.24F;
		float crossSpanZ = extChuteZ - crossInnerZ;
		float crossMidY = (CHUTE_LOW_Y + TRAY_ENTRY_Y) * 0.5F;

		for (int s = -1; s <= 1; s += 2) {
			float cz = s * extChuteZ;
			// Side open chute
			matrices.push();
			matrices.translate(chuteMidX, chuteMidY, cz);
			matrices.multiply(RotationAxis.POSITIVE_Z.rotation(sideSlopeRad));
			drawBox(matrices, vc, light, 0.0F, -0.014F, 0.0F, chuteLen, 0.014F, 0.112F, 208, 214, 224);
			drawBox(matrices, vc, light, 0.0F, -0.002F, s * 0.056F, chuteLen, 0.050F, 0.016F, 226, 186, 86);
			drawBox(matrices, vc, light, 0.0F, -0.002F, -s * 0.056F, chuteLen, 0.038F, 0.014F, 180, 186, 196);
			matrices.pop();
			// Closed cap at high head end (-X)
			drawBox(matrices, vc, light, chuteStartX - 0.008F, CHUTE_HIGH_Y - 0.014F, cz, 0.016F, 0.062F, 0.128F, 226, 186, 86);

			// Chrome support brackets tying exterior chute back into main apron
			for (int b = -1; b <= 1; b++) {
				float bx = b * 1.25F;
				float by = chuteYAtX(halfBedX, bx);
				drawBox(matrices, vc, light, bx, by - 0.022F, cz - s * 0.085F, 0.06F, 0.022F, 0.18F, 192, 198, 210);
			}

			// Seamless mitered 90-degree corner elbow at (chuteCornerX, CHUTE_LOW_Y, 卤extChuteZ)
			drawBox(matrices, vc, light, chuteCornerX, CHUTE_LOW_Y - 0.014F, cz, 0.120F, 0.014F, 0.120F, 208, 214, 224);
			drawBox(matrices, vc, light, chuteCornerX + 0.056F, CHUTE_LOW_Y - 0.002F, cz, 0.016F, 0.050F, 0.120F, 226, 186, 86);
			drawBox(matrices, vc, light, chuteCornerX, CHUTE_LOW_Y - 0.002F, cz + s * 0.056F, 0.120F, 0.050F, 0.016F, 226, 186, 86);
			matrices.push();
			matrices.translate(chuteCornerX + 0.046F, CHUTE_LOW_Y - 0.002F, cz + s * 0.046F);
			matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(-s * 45.0F));
			drawBox(matrices, vc, light, 0.0F, 0.0F, 0.0F, 0.020F, 0.050F, 0.075F, 236, 198, 102);
			matrices.pop();

			// Seamless sloped foot-end (+X) inward cross-chute feeding the compact tilted triangular tray
			float crossMidZ = s * (extChuteZ + crossInnerZ) * 0.5F;
			float crossSlopeX = -s * (float) Math.atan2(CHUTE_LOW_Y - TRAY_ENTRY_Y, crossSpanZ);
			matrices.push();
			matrices.translate(chuteCornerX, crossMidY, crossMidZ);
			matrices.multiply(RotationAxis.POSITIVE_X.rotation(crossSlopeX));
			drawBox(matrices, vc, light, 0.0F, -0.014F, 0.0F, 0.112F, 0.014F, crossSpanZ + 0.04F, 208, 214, 224);
			drawBox(matrices, vc, light, 0.056F, -0.002F, 0.0F, 0.016F, 0.050F, crossSpanZ + 0.04F, 226, 186, 86);
			drawBox(matrices, vc, light, -0.056F, -0.002F, 0.0F, 0.014F, 0.036F, crossSpanZ + 0.02F, 180, 186, 196);
			matrices.pop();
		}

		// 10. Lowered Apex-Outward (+X) Mode-Specific Sloped (-25 deg) Collection Tray (clear of apron skirt)
		float trayBaseX = halfBedX + 0.04F;
		float spacing = ballR * 2.04F;
		float rowDx = spacing * 0.8660254F;
		int maxTrayRows = (mode == BilliardsGameMode.SNOOKER) ? 5 : 4;
		float trayApexXRel = ballR + 0.025F + maxTrayRows * rowDx + ballR * 2.0F + 0.030F;
		float trayHalfBaseZ = 2.2F * spacing + ballR + 0.044F;

		// Vertical chrome support struts suspending the lowered tray below apron underside (0.715F -> TRAY_BASE_Y)
		float strutH = 0.720F - TRAY_BASE_Y;
		drawBox(matrices, vc, light, trayBaseX + 0.02F, TRAY_BASE_Y + 0.01F, -0.18F, 0.038F, strutH, 0.038F, 198, 204, 214);
		drawBox(matrices, vc, light, trayBaseX + 0.02F, TRAY_BASE_Y + 0.01F, 0.18F, 0.038F, strutH, 0.038F, 198, 204, 214);

		matrices.push();
		matrices.translate(trayBaseX, TRAY_BASE_Y, 0.0F);
		matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(TRAY_TILT_DEG));

		final int strips = 8;
		float stripW = trayApexXRel / strips + 0.006F;
		if (mode == BilliardsGameMode.NINE_BALL) {
			float midDiagX = trayApexXRel * 0.5F;
			for (int sIdx = 0; sIdx < strips; sIdx++) {
				float frac = (sIdx + 0.5F) / strips;
				float sxLocal = frac * trayApexXRel;
				float triFrac = frac <= 0.5F ? (0.45F + 1.1F * frac) : Math.max(0.18F, 1.0F - (frac - 0.5F) * 1.8F);
				float halfW = Math.max(0.040F, triFrac * trayHalfBaseZ * 0.78F);
				drawBox(matrices, vc, light, sxLocal, -0.022F, 0.0F, stripW, 0.010F, halfW * 2.0F + 0.03F, 26, 28, 34);
				drawBox(matrices, vc, light, sxLocal, -0.012F, 0.0F, stripW, 0.012F, halfW * 2.0F, 20, 98, 56);
			}
			float diamondHalfZ = 1.4F * spacing + ballR + 0.032F;
			float wingLen = (float) Math.hypot(midDiagX, diamondHalfZ);
			float wingAng = (float) Math.atan2(diamondHalfZ, midDiagX);
			for (int sxSign = -1; sxSign <= 1; sxSign += 2) {
				float cxWall = sxSign < 0 ? midDiagX * 0.5F : (midDiagX + trayApexXRel) * 0.5F;
				for (int szSign = -1; szSign <= 1; szSign += 2) {
					matrices.push();
					matrices.translate(cxWall, -0.014F, szSign * diamondHalfZ * 0.5F);
					float deg = (float) Math.toDegrees(-sxSign * szSign * wingAng);
					matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(deg));
					drawBox(matrices, vc, light, 0.0F, 0.0F, 0.0F, wingLen, 0.062F, 0.020F, 26, 28, 34);
					drawBox(matrices, vc, light, 0.0F, 0.062F, 0.0F, wingLen, 0.010F, 0.022F, 226, 186, 86);
					matrices.pop();
				}
			}
			drawBox(matrices, vc, light, trayApexXRel - 0.010F, -0.014F, 0.0F, 0.036F, 0.072F, 0.056F, 226, 186, 86);
		} else {
			for (int sIdx = 0; sIdx < strips; sIdx++) {
				float frac = (sIdx + 0.5F) / strips;
				float sxLocal = frac * trayApexXRel;
				float halfW = Math.max(0.042F, (1.0F - frac) * trayHalfBaseZ);
				drawBox(matrices, vc, light, sxLocal, -0.022F, 0.0F, stripW, 0.010F, halfW * 2.0F + 0.03F, 26, 28, 34);
				drawBox(matrices, vc, light, sxLocal, -0.012F, 0.0F, stripW, 0.012F, halfW * 2.0F, 20, 98, 56);
			}
			drawBox(matrices, vc, light, -0.010F, -0.014F, 0.0F, 0.022F, 0.062F, trayHalfBaseZ * 2.04F, 26, 28, 34);
			drawBox(matrices, vc, light, -0.010F, 0.048F, 0.0F, 0.024F, 0.010F, trayHalfBaseZ * 2.06F, 226, 186, 86);
			float trayLegLen = (float) Math.hypot(trayApexXRel, trayHalfBaseZ);
			float traySideAngle = (float) Math.atan2(trayHalfBaseZ, trayApexXRel);
			float trayWallMidX = trayApexXRel * 0.5F;
			float trayWallMidZ = trayHalfBaseZ * 0.5F;
			for (int s = -1; s <= 1; s += 2) {
				matrices.push();
				matrices.translate(trayWallMidX, -0.014F, s * trayWallMidZ);
				matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees((float) Math.toDegrees(s * traySideAngle)));
				drawBox(matrices, vc, light, 0.0F, 0.0F, 0.0F, trayLegLen, 0.062F, 0.020F, 26, 28, 34);
				drawBox(matrices, vc, light, 0.0F, 0.062F, 0.0F, trayLegLen, 0.010F, 0.022F, 226, 186, 86);
				matrices.pop();
			}
			drawBox(matrices, vc, light, trayApexXRel - 0.010F, -0.014F, 0.0F, 0.036F, 0.072F, 0.056F, 226, 186, 86);
		}
		matrices.pop();
	}

	private static float chuteYAtX(float halfBedX, float x) {
		float chuteStartX = -halfBedX - 0.16F;
		float chuteCornerX = halfBedX + 0.10F;
		float t = MathHelper.clamp((x - chuteStartX) / (chuteCornerX - chuteStartX), 0.0F, 1.0F);
		return MathHelper.lerp(t, CHUTE_HIGH_Y, CHUTE_LOW_Y);
	}

	private static final int[] DIAMOND_ROWS = {1, 2, 3, 2, 1};

	private static void trayRackOffsetForMode(int slot, BilliardsGameMode mode, float ballR, float[] outXZ) {
		float spacing = ballR * 2.04F;
		float rowDx = spacing * 0.8660254F;
		float baseInnerX = ballR + 0.025F;
		if (mode == BilliardsGameMode.NINE_BALL) {
			int[] rowCounts = DIAMOND_ROWS;
			int idx = 0;
			for (int r = 0; r < rowCounts.length; r++) {
				int cnt = rowCounts[r];
				if (slot < idx + cnt) {
					int col = slot - idx;
					outXZ[0] = baseInnerX + (4 - r) * rowDx;
					outXZ[1] = (-0.5F * (cnt - 1) + col) * spacing;
					return;
				}
				idx += cnt;
			}
			outXZ[0] = baseInnerX + 4.0F * rowDx;
			outXZ[1] = 0.0F;
			return;
		}
		int maxRow = (mode == BilliardsGameMode.SNOOKER) ? 5 : 4;
		int idx = 0;
		for (int row = 0; row <= maxRow; row++) {
			int count = row + 1;
			if (slot < idx + count) {
				int col = slot - idx;
				outXZ[0] = baseInnerX + (maxRow - row) * rowDx;
				outXZ[1] = (-0.5F * row + col) * spacing;
				return;
			}
			idx += count;
		}
		outXZ[0] = baseInnerX + maxRow * rowDx;
		outXZ[1] = 0.0F;
	}

	private static void rackPoseForPhase(TableDimensions dims,
										 BilliardsGameMode mode,
										 float ballR,
										 float rackProgress,
										 float[] outPose4) {
		float halfBedX = (float) (dims.halfLength() * RENDER_SCALE);
		float trayBaseX = halfBedX + 0.04F;
		float footX = (float) (mode == BilliardsGameMode.SNOOKER
				? dims.snookerRedApexX() * RENDER_SCALE
				: dims.footSpotX() * RENDER_SCALE);
		float spacing = ballR * 2.04F;
		float rowDx = spacing * 0.8660254F;
		float baseInnerX = ballR + 0.025F;
		float trayCentroidDist = baseInnerX + 2.0F * rowDx;
		float tiltRad = (float) Math.toRadians(TRAY_TILT_DEG);

		float trayCentroidX = trayBaseX + trayCentroidDist * MathHelper.cos(tiltRad);
		float trayCentroidY = TRAY_BASE_Y + trayCentroidDist * MathHelper.sin(tiltRad);
		float tableCentroidX = footX + 2.0F * rowDx;
		float liftY = RAIL_TOP_Y + 0.30F;

		if (rackProgress < 0.0F) {
			outPose4[0] = trayCentroidX;
			outPose4[1] = trayCentroidY;
			outPose4[2] = TRAY_TILT_DEG;
			outPose4[3] = 180.0F;
			return;
		}
		if (rackProgress < 0.20F) {
			float t = smooth01(rackProgress / 0.20F);
			outPose4[0] = trayCentroidX;
			outPose4[1] = MathHelper.lerp(t, trayCentroidY, liftY);
			outPose4[2] = MathHelper.lerp(t, TRAY_TILT_DEG, 0.0F);
			outPose4[3] = 180.0F;
		} else if (rackProgress < 0.52F) {
			float t = smooth01((rackProgress - 0.20F) / 0.32F);
			outPose4[0] = MathHelper.lerp(t, trayCentroidX, tableCentroidX);
			outPose4[1] = liftY + 0.08F * MathHelper.sin(t * (float) Math.PI);
			outPose4[2] = 0.0F;
			outPose4[3] = MathHelper.lerp(t, 180.0F, 0.0F);
		} else if (rackProgress < 0.68F) {
			float t = smooth01((rackProgress - 0.52F) / 0.16F);
			outPose4[0] = tableCentroidX;
			outPose4[1] = MathHelper.lerp(t, liftY, FELT_Y);
			outPose4[2] = 0.0F;
			outPose4[3] = 0.0F;
		} else if (rackProgress < 0.78F) {
			float t = smooth01((rackProgress - 0.68F) / 0.10F);
			outPose4[0] = tableCentroidX;
			outPose4[1] = MathHelper.lerp(t, FELT_Y, liftY);
			outPose4[2] = 0.0F;
			outPose4[3] = 0.0F;
		} else if (rackProgress < 0.92F) {
			float t = smooth01((rackProgress - 0.78F) / 0.14F);
			outPose4[0] = MathHelper.lerp(t, tableCentroidX, trayCentroidX);
			outPose4[1] = liftY + 0.06F * MathHelper.sin(t * (float) Math.PI);
			outPose4[2] = 0.0F;
			outPose4[3] = MathHelper.lerp(t, 0.0F, 180.0F);
		} else {
			float t = smooth01((rackProgress - 0.92F) / 0.08F);
			outPose4[0] = trayCentroidX;
			outPose4[1] = MathHelper.lerp(t, liftY, trayCentroidY);
			outPose4[2] = MathHelper.lerp(t, 0.0F, TRAY_TILT_DEG);
			outPose4[3] = 180.0F;
		}
	}

	private static void renderRackFrame(MatrixStack matrices,
										VertexConsumer vc,
										int light,
										TableDimensions dims,
										BilliardsGameMode mode,
										float ballR,
										float rackProgress, TableAnimationState tracker) {
		float[] pose = tracker.pose;
		rackPoseForPhase(dims, mode, ballR, rackProgress, pose);
		float cx = pose[0];
		float baseY = pose[1];
		float tiltDeg = pose[2];
		float yawDeg = pose[3];

		float spacing = ballR * 2.04F;
		float rowDx = spacing * 0.8660254F;
		float frameH = 0.044F;

		matrices.push();
		matrices.translate(cx, baseY, 0.0F);
		if (Math.abs(tiltDeg) > 0.01F) {
			matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(tiltDeg));
		}
		if (Math.abs(yawDeg) > 0.01F) {
			matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(yawDeg));
		}

		if (mode == BilliardsGameMode.NINE_BALL) {
			float tipX = 2.0F * rowDx + ballR * 2.0F + 0.018F;
			float tipZ = 1.4F * spacing + ballR + 0.022F;
			float wingLen = (float) Math.hypot(tipX, tipZ);
			float wingAng = (float) Math.atan2(tipZ, tipX);
			for (int sxSign = -1; sxSign <= 1; sxSign += 2) {
				for (int szSign = -1; szSign <= 1; szSign += 2) {
					matrices.push();
					matrices.translate(sxSign * tipX * 0.5F, 0.002F, szSign * tipZ * 0.5F);
					matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(
							(float) Math.toDegrees(-sxSign * szSign * wingAng)));
					drawBox(matrices, vc, light, 0.0F, 0.0F, 0.0F, wingLen, frameH, 0.022F, 48, 30, 22);
					drawBox(matrices, vc, light, 0.0F, frameH, 0.0F, wingLen, 0.008F, 0.024F, 226, 186, 86);
					matrices.pop();
				}
			}
			drawBox(matrices, vc, light, -tipX - 0.015F, 0.002F, 0.0F, 0.048F, frameH + 0.016F, 0.048F, 226, 186, 86);
		} else {
			float backXRel = 2.0F * rowDx + ballR + 0.018F;
			float frontTipXRel = -2.0F * rowDx - ballR * 2.0F - 0.018F;
			float halfSideZ = 2.0F * spacing + ballR + 0.028F;
			float legLen = (float) Math.hypot(backXRel - frontTipXRel, halfSideZ);
			float sideAngle = (float) Math.atan2(halfSideZ, backXRel - frontTipXRel);

			drawBox(matrices, vc, light, backXRel, 0.002F, 0.0F, 0.022F, frameH, halfSideZ * 2.04F, 48, 30, 22);
			drawBox(matrices, vc, light, backXRel, frameH + 0.002F, 0.0F, 0.024F, 0.008F, halfSideZ * 2.04F, 226, 186, 86);

			float midX = (frontTipXRel + backXRel) * 0.5F;
			float midZ = halfSideZ * 0.5F;
			for (int s = -1; s <= 1; s += 2) {
				matrices.push();
				matrices.translate(midX, 0.002F, s * midZ);
				matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees((float) -Math.toDegrees(s * sideAngle)));
				drawBox(matrices, vc, light, 0.0F, 0.0F, 0.0F, legLen, frameH, 0.022F, 48, 30, 22);
				drawBox(matrices, vc, light, 0.0F, frameH, 0.0F, legLen, 0.008F, 0.024F, 226, 186, 86);
				matrices.pop();
			}
			drawBox(matrices, vc, light, frontTipXRel + 0.03F, 0.002F, 0.0F, 0.05F, frameH + 0.016F, 0.05F, 226, 186, 86);
		}
		matrices.pop();
	}

	private static float smooth01(float v) {
		float c = MathHelper.clamp(v, 0.0F, 1.0F);
		return c * c * (3.0F - 2.0F * c);
	}

	private static void renderBalls(MatrixStack matrices,
									VertexConsumer vc,
									int light,
									TableDimensions dims,
									BilliardsGameMode mode,
									float ballR,
									List<BallState> balls,
									float sampleAge,
									float rackProgress, TableAnimationState tracker) {
		float halfBedX = (float) (dims.halfLength() * RENDER_SCALE);
		float footX = (float) (mode == BilliardsGameMode.SNOOKER
				? dims.snookerRedApexX() * RENDER_SCALE
				: dims.footSpotX() * RENDER_SCALE);
		float headX = (float) (dims.headStringX() * RENDER_SCALE);
		float spacing = ballR * 2.04F;
		float rowDx = spacing * 0.8660254F;
		float tableCentroidX = footX + 2.0F * rowDx;
		boolean ballsMovingInRack = rackProgress >= 0.0F && rackProgress < 0.68F;
		float[] rackPose = tracker.pose;
		if (ballsMovingInRack) {
			rackPoseForPhase(dims, mode, ballR, rackProgress, rackPose);
		}

		for (int i = 0; i < balls.size(); i++) {
			BallState b = balls.get(i);
			if (b.isPocketed()) {
				continue;
			}

			if (ballsMovingInRack && !b.id().isCueBall()
					&& (mode != BilliardsGameMode.SNOOKER || b.id().isSnookerRed())) {
				float relX = (float) (b.x() * RENDER_SCALE) - tableCentroidX;
				float relZ = (float) (b.z() * RENDER_SCALE);
				matrices.push();
				matrices.translate(rackPose[0], rackPose[1], 0.0F);
				if (Math.abs(rackPose[2]) > 0.01F) {
					matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(rackPose[2]));
				}
				if (Math.abs(rackPose[3]) > 0.01F) {
					matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(rackPose[3]));
				}
				matrices.translate(relX, ballR, relZ);
				matrices.multiply(ballOrientation(b, sampleAge, tracker));
				BilliardsBallMesh.draw(matrices, vc, light, b.id(), mode, ballR);
				matrices.pop();
				continue;
			}

			float drawX = (float) (b.x() * RENDER_SCALE);
			double altitude = b.y() > 0.0 || b.vy() > 0.0
					? Math.max(0.0, b.y() + b.vy() * sampleAge - 4.905 * sampleAge * sampleAge) : 0.0;
			float drawY = FELT_Y + ballR + (float) (altitude * RENDER_SCALE);
			float drawZ = (float) (b.z() * RENDER_SCALE);

			if (ballsMovingInRack && mode == BilliardsGameMode.SNOOKER && b.id().isSnookerColor()) {
				int cOrd = b.id().number - BallId.SNOOKER_YELLOW.number;
				float startW = 0.08F + cOrd * 0.05F;
				float t = smooth01((rackProgress - startW) / 0.34F);
				float startX = halfBedX + 0.16F;
				float startZ = (cOrd - 2.5F) * 0.10F;
				drawX = MathHelper.lerp(t, startX, drawX);
				drawZ = MathHelper.lerp(t, startZ, drawZ);
				drawY = MathHelper.lerp(t, TRAY_BASE_Y + ballR + 0.06F, FELT_Y + ballR)
						+ 0.34F * MathHelper.sin(t * (float) Math.PI);
			} else if (ballsMovingInRack && b.id().isCueBall()) {
				float t = smooth01((rackProgress - 0.16F) / 0.44F);
				drawX = MathHelper.lerp(t, headX - 0.55F, drawX);
				drawZ = MathHelper.lerp(t, 0.32F, drawZ);
				drawY = MathHelper.lerp(t, FELT_Y + ballR + 0.18F, FELT_Y + ballR)
						+ 0.22F * MathHelper.sin(t * (float) Math.PI);
			}

			matrices.push();
			matrices.translate(drawX, drawY, drawZ);
			matrices.multiply(ballOrientation(b, sampleAge, tracker));
			BilliardsBallMesh.draw(matrices, vc, light, b.id(), mode, ballR);
			matrices.pop();
		}
	}

	private static void renderBallReturnTrayAndAnimations(MatrixStack matrices,
														  VertexConsumer vc,
														  int light,
														  TableDimensions dims,
														  BilliardsGameMode mode,
														  float ballR,
														  BilliardsTableBlockEntity entity,
														  TableAnimationState tracker,
														  long nowMs,
														  float rackProgress) {
		if (rackProgress >= 0.0F) {
			for (int n = 1; n < BallId.TOTAL_COUNT; n++) {
				tracker.traySeen[n] = false;
			}
			return;
		}
		List<BallId> trayOrder = entity.getPocketedTrayOrder();
		boolean[] inTrayNow = tracker.inTray;
		java.util.Arrays.fill(inTrayNow, false);
		for (int i = 0; i < trayOrder.size(); i++) {
			inTrayNow[trayOrder.get(i).number] = true;
		}
		for (int n = 1; n < BallId.TOTAL_COUNT; n++) {
			if (!inTrayNow[n]) {
				tracker.traySeen[n] = false;
			}
		}

		float halfBedX = (float) (dims.halfLength() * RENDER_SCALE);
		float halfBedZ = (float) (dims.halfWidth() * RENDER_SCALE);
		float extChuteZ = halfBedZ + EXT_CHUTE_Z_OFFSET;
		float chuteStartX = -halfBedX - 0.16F;
		float chuteCornerX = halfBedX + 0.10F;
		float trayBaseX = halfBedX + 0.04F;
		List<PocketZone> pockets = dims.pockets();
		float[] slotXZ = tracker.slot;

		for (int slot = 0; slot < trayOrder.size(); slot++) {
			BallId id = trayOrder.get(slot);
			int num = id.number;
			if (!tracker.traySeen[num]) {
				tracker.traySeen[num] = true;
				tracker.trayStartMs[num] = tracker.trayInitialized ? nowMs : (nowMs - 2000L);
			}
			float prog = MathHelper.clamp((nowMs - tracker.trayStartMs[num]) / 1600.0F, 0.0F, 1.0F);
			trayRackOffsetForMode(slot, mode, ballR, slotXZ);

			if (prog >= 1.0F) {
				matrices.push();
				matrices.translate(trayBaseX, TRAY_BASE_Y, 0.0F);
				matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(TRAY_TILT_DEG));
				matrices.translate(slotXZ[0], ballR, slotXZ[1]);
				BilliardsBallMesh.draw(matrices, vc, light, id, mode, ballR);
				matrices.pop();
				continue;
			}

			float tiltRad = (float) Math.toRadians(TRAY_TILT_DEG);
			float slotWorldX = trayBaseX + slotXZ[0] * MathHelper.cos(tiltRad) - ballR * MathHelper.sin(tiltRad);
			float slotWorldY = TRAY_BASE_Y + slotXZ[0] * MathHelper.sin(tiltRad) + ballR * MathHelper.cos(tiltRad);
			float slotWorldZ = slotXZ[1];

			BallState bs = entity.getMatchEngine().findBall(id);
			int pid = bs != null ? bs.pocketId() : -1;
			PocketZone pz = (pid >= 0 && pid < pockets.size()) ? pockets.get(pid) : pockets.get(0);
			float px = (float) (pz.x() * RENDER_SCALE);
			float pzz = (float) (pz.z() * RENDER_SCALE);
			float railZ = (pzz < 0.0F ? -1.0F : 1.0F) * extChuteZ;
			float clampedX = MathHelper.clamp(px, chuteStartX + 0.05F, chuteCornerX - 0.05F);
			float entryY = chuteYAtX(halfBedX, clampedX) + ballR;

			float bx;
			float by;
			float bz;
			if (prog < 0.08F && bs != null && pid >= 0) {
				float u = prog / 0.08F;
				bx = MathHelper.lerp(u, (float) (bs.x() * RENDER_SCALE), px);
				bz = MathHelper.lerp(u, (float) (bs.z() * RENDER_SCALE), pzz);
				by = FELT_Y + ballR - u * u * (ballR + 0.02F);
			} else if (prog < 0.16F) {
				float u = Math.max(0, (prog - 0.08F) / 0.08F);
				bx = MathHelper.lerp(u, px, clampedX);
				by = MathHelper.lerp(u, FELT_Y - 0.02F, entryY);
				bz = MathHelper.lerp(u, pzz, railZ);
			} else if (prog < 0.72F) {
				float u = (prog - 0.16F) / 0.56F;
				bx = MathHelper.lerp(u, clampedX, chuteCornerX);
				by = chuteYAtX(halfBedX, bx) + ballR;
				bz = railZ;
			} else if (prog < 0.86F) {
				float u = (prog - 0.72F) / 0.14F;
				bx = chuteCornerX;
				by = MathHelper.lerp(u, CHUTE_LOW_Y + ballR, TRAY_ENTRY_Y + ballR);
				bz = MathHelper.lerp(u, railZ, Math.signum(railZ) * 0.24F);
			} else {
				float u = (prog - 0.86F) / 0.14F;
				bx = MathHelper.lerp(u, chuteCornerX, slotWorldX);
				by = MathHelper.lerp(u, TRAY_ENTRY_Y + ballR, slotWorldY);
				bz = MathHelper.lerp(u, Math.signum(railZ) * 0.24F, slotWorldZ);
			}

			matrices.push();
			matrices.translate(bx, by, bz);
			matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(-prog * 720.0F));
			BilliardsBallMesh.draw(matrices, vc, light, id, mode, ballR);
			matrices.pop();
		}
		tracker.trayInitialized = true;
	}

	private static void drawPocket(MatrixStack matrices, VertexConsumer vc, int light,
								   TableDimensions dims, PocketZone p, float cx, float cz) {
		MatrixStack.Entry entry = matrices.peek();
		Matrix4f mat = entry.getPositionMatrix();
		List<Segment> ring = BilliardsPocketMesh.segments(dims, p);
		float bottom = BilliardsTableGeometry.DECK_BOTTOM;
		for (int i = 0; i < 2; i++) drawJaw(vc, entry, mat, light, p.jaw(i));
		Segment fasciaStart = null;
		for (int i = 0; i < ring.size(); i++) {
			Segment a = ring.get(i);
			Segment b = ring.get((i + 1) % ring.size());
			int color = TABLE_COLORS[a.surface.ordinal()];
			float ay = a.top(a.surface);
			float by = b.top(a.surface);
			emitTopTriangle(vc, entry, mat, light, color,
					a.x, ay, a.z, b.x, by, b.z, a.outerX, ay, a.outerZ);
			emitTopTriangle(vc, entry, mat, light, color,
					b.x, by, b.z, b.outerX, by, b.outerZ, a.outerX, ay, a.outerZ);
			float nx = a.inwardX + b.inwardX;
			float nz = a.inwardZ + b.inwardZ;
			float length = (float) Math.hypot(nx, nz);
			emitSurfaceQuad(vc, entry, mat, light,
					a.x, bottom, a.z, b.x, bottom, b.z,
					b.x, by, b.z, a.x, ay, a.z,
					nx / length, 0, nz / length, 24, 22, 22);
			emitSurfaceQuad(vc, entry, mat, light,
					cx, bottom, cz, a.x, bottom, a.z, b.x, bottom, b.z, cx, bottom, cz,
					0, 1, 0, 10, 11, 14);
			if (a.exterior) {
				// Only the circular well needs subdivisions. Each straight outer rail is one span.
				if (fasciaStart == null) fasciaStart = a;
				if (!b.exterior || a.fasciaX != b.fasciaX || a.fasciaZ != b.fasciaZ) {
					drawPocketFascia(vc, entry, mat, light, fasciaStart, b);
					fasciaStart = null;
				}
			}
		}
	}

	// The radial strip already fills the straight chord. Cap the thin crescent
	// between that chord and the physical knuckle, then follow the tangent to the well.
	private static void drawJaw(VertexConsumer vc, MatrixStack.Entry entry, Matrix4f mat, int light, PocketZone.Jaw jaw) {
		float top = FELT_Y + BilliardsCueGeometry.CUSHION_HEIGHT_BLOCKS;
		int color = TABLE_COLORS[BilliardsTableGeometry.Surface.CUSHION.ordinal()];
		float x0 = (float) (jaw.x0 * RENDER_SCALE), z0 = (float) (jaw.z0 * RENDER_SCALE);
		float x = x0, z = z0;
		for (int i = 1; i <= 9; i++) {
			double angle = jaw.angle * Math.min(i, 8) / 8;
			double u = i == 9 ? jaw.tangentU + jaw.length * jaw.cos : jaw.radius * Math.sin(angle);
			double v = i == 9 ? jaw.tangentV + jaw.length * jaw.sin : jaw.radius * (1 - Math.cos(angle));
			float bx = (float) ((jaw.x0 + u * jaw.ux + v * jaw.vx) * RENDER_SCALE);
			float bz = (float) ((jaw.z0 + u * jaw.uz + v * jaw.vz) * RENDER_SCALE);
			double mid = i == 9 ? angle : angle - jaw.angle / 16;
			float nx = (float) (Math.sin(mid) * jaw.ux - Math.cos(mid) * jaw.vx);
			float nz = (float) (Math.sin(mid) * jaw.uz - Math.cos(mid) * jaw.vz);
			drawFasciaBand(vc, entry, mat, light, x, z, bx, bz, FELT_Y, top, nx, nz, color);
			if (i > 1) emitTopTriangle(vc, entry, mat, light, color, x0, top, z0, x, top, z, bx, top, bz);
			x = bx;
			z = bz;
		}
	}

	private static void drawPocketFascia(VertexConsumer vc, MatrixStack.Entry entry, Matrix4f mat, int light,
										 Segment a, Segment b) {
		float nx = a.fasciaX;
		float nz = a.fasciaZ;
		int base = TABLE_COLORS[BilliardsTableGeometry.Surface.RAIL.ordinal()];
		drawFasciaBand(vc, entry, mat, light, a.outerX, a.outerZ, b.outerX, b.outerZ,
				BilliardsTableGeometry.DECK_BOTTOM, RAIL_TOP_Y, nx, nz, base);
		for (BilliardsTableGeometry.RailBand band : BilliardsTableGeometry.railBands()) {
			float offset = 0.5F * band.depth;
			int color = TABLE_COLORS[band.surface.ordinal()];
			float bx = b.outerX + nx * offset;
			float bz = b.outerZ + nz * offset;
			drawFasciaBand(vc, entry, mat, light, a.outerX + nx * offset, a.outerZ + nz * offset,
					bx, bz, band.y, band.y + band.height, nx, nz, color);
			// Bridge perpendicular strips with a short chamfer, without extending both axes.
			if (b.exterior && nx != b.fasciaX) {
				drawFasciaBand(vc, entry, mat, light, bx, bz, b.outerX + b.fasciaX * offset, b.outerZ + b.fasciaZ * offset,
						band.y, band.y + band.height, (nx + b.fasciaX) * 0.7071F, (nz + b.fasciaZ) * 0.7071F, color);
			}
		}
	}

	private static void drawFasciaBand(VertexConsumer vc, MatrixStack.Entry entry, Matrix4f mat, int light,
										float ax, float az, float bx, float bz, float bottom, float top,
										float nx, float nz, int rgb) {
		int shade = nx == 0.0F ? 235 : 220;
		emitSurfaceQuad(vc, entry, mat, light,
				ax, bottom, az, bx, bottom, bz, bx, top, bz, ax, top, az,
				nx, 0, nz, ((rgb >> 16) & 255) * shade / 255, ((rgb >> 8) & 255) * shade / 255, (rgb & 255) * shade / 255);
	}

	private static void emitTopTriangle(VertexConsumer vc, MatrixStack.Entry entry, Matrix4f mat, int light, int rgb,
										 float ax, float ay, float az, float bx, float by, float bz,
										 float cx, float cy, float cz) {
		float nx = (by - ay) * (cz - az) - (bz - az) * (cy - ay);
		float ny = (bz - az) * (cx - ax) - (bx - ax) * (cz - az);
		float nz = (bx - ax) * (cy - ay) - (by - ay) * (cx - ax);
		float length = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
		if (length > 1.0e-8F) {
			float scale = Math.copySign(1.0F / length, ny);
			emitSurfaceQuad(vc, entry, mat, light,
					ax, ay, az, bx, by, bz, cx, cy, cz, cx, cy, cz,
					nx * scale, ny * scale, nz * scale, (rgb >> 16) & 255, (rgb >> 8) & 255, rgb & 255);
		}
	}

	private static void drawCushion(MatrixStack matrices, VertexConsumer vc, int light,
									 BilliardsTableGeometry.Piece box, int rgb) {
		boolean alongX = box.width > box.depth;
		float length = alongX ? box.width : box.depth;
		float across = alongX ? box.z : box.x;
		float depth = alongX ? box.depth : box.width;
		float bevel = 0.034F;
		float inside = across - Math.copySign(0.5F * depth, across);
		float outside = across + Math.copySign(0.5F * depth, across);
		float center = alongX ? box.x : box.z;
		float top = box.y + box.height;
		drawBox(matrices, vc, light, box.x, box.y, box.z,
				alongX ? length - 2.0F * bevel : depth, box.height,
				alongX ? depth : length - 2.0F * bevel, (rgb >> 16) & 255, (rgb >> 8) & 255, rgb & 255);
		MatrixStack.Entry entry = matrices.peek();
		Matrix4f mat = entry.getPositionMatrix();
		for (int sign = -1; sign <= 1; sign += 2) {
			float start = center + sign * (0.5F * length - bevel);
			float end = center + sign * 0.5F * length;
			float ax = alongX ? start : inside;
			float az = alongX ? inside : start;
			float bx = alongX ? start : outside;
			float bz = alongX ? outside : start;
			float cx = alongX ? end : outside;
			float cz = alongX ? outside : end;
			float dx = alongX ? end : inside;
			float dz = alongX ? inside : end;
			emitTopTriangle(vc, entry, mat, light, rgb, ax, top, az, bx, top, bz, cx, RAIL_TOP_Y, cz);
			emitTopTriangle(vc, entry, mat, light, rgb, ax, top, az, cx, RAIL_TOP_Y, cz, dx, top, dz);
			int shade = alongX ? 235 : 220;
			emitSurfaceQuad(vc, entry, mat, light, ax, box.y, az, dx, box.y, dz, dx, top, dz, ax, top, az,
					alongX ? 0.0F : -Math.signum(inside), 0.0F, alongX ? -Math.signum(inside) : 0.0F,
					((rgb >> 16) & 255) * shade / 255, ((rgb >> 8) & 255) * shade / 255, (rgb & 255) * shade / 255);
		}
	}

	private static Quaternionf ballOrientation(BallState ball, float age, TableAnimationState tracker) {
		Quaternionf orientation = tracker.orientation.set((float) ball.rotationX(), (float) ball.rotationY(),
				(float) ball.rotationZ(), (float) ball.rotationW());
		// Predict between server snapshots in table space using the same angular velocity.
		return tracker.rotation.identity().integrate(age, (float) ball.angularX(), (float) ball.angularY(),
				(float) ball.angularZ()).mul(orientation);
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
		if (y0 != 0.0F) {
			emitSurfaceQuad(vc, entry, mat, light, x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1,
					0.0F, -1.0F, 0.0F, (r * 200) / 255, (g * 200) / 255, (b * 200) / 255);
		}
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
		// All four vertices share the same transformed normal and color.
		Matrix3f n = entry.getNormalMatrix();
		float tx = n.m00() * nx + n.m10() * ny + n.m20() * nz;
		float ty = n.m01() * nx + n.m11() * ny + n.m21() * nz;
		float tz = n.m02() * nx + n.m12() * ny + n.m22() * nz;
		float rf = r / 255.0F, gf = g / 255.0F, bf = b / 255.0F;
		surfaceVertex(vc, mat, light, x0, y0, z0, tx, ty, tz, rf, gf, bf);
		surfaceVertex(vc, mat, light, x1, y1, z1, tx, ty, tz, rf, gf, bf);
		surfaceVertex(vc, mat, light, x2, y2, z2, tx, ty, tz, rf, gf, bf);
		surfaceVertex(vc, mat, light, x3, y3, z3, tx, ty, tz, rf, gf, bf);
	}

	private static void surfaceVertex(VertexConsumer vc, Matrix4f m, int light, float x, float y, float z,
									  float nx, float ny, float nz, float r, float g, float b) {
		vc.vertex(m.m00() * x + m.m10() * y + m.m20() * z + m.m30(),
				m.m01() * x + m.m11() * y + m.m21() * z + m.m31(),
				m.m02() * x + m.m12() * y + m.m22() * z + m.m32(),
				r, g, b, 1.0F, WHITE_UV, WHITE_UV, OverlayTexture.DEFAULT_UV, light, nx, ny, nz);
	}

	private static void renderActiveCues(MatrixStack matrices,
										 VertexConsumerProvider vertices,
										 int light,
										 BilliardsTableBlockEntity entity,
										 boolean showOverlay) {
		List<BilliardsClientAnimator.TableCueVisual> visuals =
				BilliardsClientAnimator.getActiveTableVisuals(entity.getPos());
		if (visuals.isEmpty()) {
			return;
		}
		for (BilliardsClientAnimator.TableCueVisual v : visuals) {
			BilliardsCuePose pose = BilliardsCuePose.resolve(entity, v.localYaw, v.elevation, v.strokeOffset,
					v.tipX, v.tipY, v.hasLockedOrigin && v.stroking, v.originX, v.originZ);
			if (pose == null) {
				continue;
			}
			if (showOverlay && !v.stroking && v.stanceBlend > 0.25F) {
				Vec3d contact = pose.point(0.003);
				VertexConsumer mark = vertices.getBuffer(RenderLayer.getEntityCutoutNoCull(SURFACE_TEXTURE));
				drawBox(matrices, mark, light, (float) contact.x, (float) contact.y - 0.004F, (float) contact.z,
						0.008F, 0.008F, 0.008F, 220, 42, 42);
			}
			Vec3d tip = pose.tip();
			matrices.push();
			matrices.translate(tip.x, tip.y, tip.z);
			matrices.multiply(RotationAxis.POSITIVE_Y.rotation((float) -pose.yaw));
			matrices.multiply(RotationAxis.POSITIVE_Z.rotation((float) -pose.elevation));
			renderCueModel(matrices, vertices, light, entity, ModItems.BILLIARDS_CUE, BilliardsCueGeometry.CUE_LENGTH_BLOCKS / 2.25F, 1.125F);
			matrices.pop();

			if (v.usingRestCue) {
				Vec3d bridge = pose.point(0.26);
				matrices.push();
				matrices.translate(bridge.x, FELT_Y + 0.050F, bridge.z);
				matrices.multiply(RotationAxis.POSITIVE_Y.rotation((float) -pose.yaw));
				renderCueModel(matrices, vertices, light, entity, ModItems.BILLIARDS_REST_CUE, 0.67F, 1.025F);
				matrices.pop();
			}
			if (v.localPlayer) {
				BilliardsFirstPersonBridge.render(matrices, vertices, light, pose);
			}
		}
	}

	// The baked item mesh has its tip along +Y and is centered by ItemRenderer.
	private static void renderCueModel(MatrixStack matrices, VertexConsumerProvider vertices, int light,
									   BilliardsTableBlockEntity table, Item cue, float scale, float tipY) {
		matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(-90.0F));
		matrices.scale(scale, scale, scale);
		matrices.translate(0.0F, -tipY, 0.0F);
		MinecraftClient.getInstance().getItemRenderer().renderItem(new ItemStack(cue), ModelTransformationMode.NONE,
				light, OverlayTexture.DEFAULT_UV, matrices, vertices, table.getWorld(), 0);
	}

	private static void renderAimGuide(MatrixStack matrices,
									   VertexConsumer vc,
									   int light,
									   TableDimensions dims,
									   float ballR) {
		BilliardsStanceLogic.AimGuidePreview guide = BilliardsAimController.aimGuide();
		if (guide == null) {
			return;
		}
		float lineY = FELT_Y + 0.012F;
		float sx = (float) (guide.startX() * RENDER_SCALE);
		float sz = (float) (guide.startZ() * RENDER_SCALE);
		float gx = (float) (guide.ghostX() * RENDER_SCALE);
		float gz = (float) (guide.ghostZ() * RENDER_SCALE);

		drawFeltLine(matrices, vc, light, sx, sz, gx, gz, lineY, 0.010F, 245, 248, 255);
		drawGhostRing(matrices, vc, light, gx, gz, lineY + 0.003F, ballR, 120, 230, 255);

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
		final int segs = 32;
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
