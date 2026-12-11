package io.github.hiroaaaa.ballsports.sport.billiards.block;

import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BilliardsCueGeometry;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.TableDimensions;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static io.github.hiroaaaa.ballsports.sport.billiards.block.BilliardsTableCoords.FELT_Y;
import static io.github.hiroaaaa.ballsports.sport.billiards.block.BilliardsTableCoords.RAIL_TOP_Y;
import static io.github.hiroaaaa.ballsports.sport.billiards.block.BilliardsTableCoords.RENDER_SCALE;

/** Table-local structural pieces in block units, shared by voxel shapes and the table mesh. */
public final class BilliardsTableGeometry {
	private static final float CUSHION_DEPTH = BilliardsCueGeometry.CUSHION_DEPTH_BLOCKS;
	private static final float RAIL_DEPTH = BilliardsCueGeometry.RAIL_DEPTH_BLOCKS;
	public static final float RAIL_CENTER_OFFSET = CUSHION_DEPTH + RAIL_DEPTH * 0.5F;
	private static final List<Piece> POOL = build(TableDimensions.STANDARD_CHINESE_EIGHT_BALL);
	private static final List<Piece> SNOOKER = build(TableDimensions.STANDARD_SNOOKER);

	private BilliardsTableGeometry() {
	}

	public static List<Piece> pieces(TableDimensions dims) {
		return dims.isSnooker() ? SNOOKER : POOL;
	}

	public enum Surface {
		FOOT, FOOT_TRIM, FOOT_COLLAR, PLINTH, PLINTH_TRIM, LEG, LEG_BRASS, LEG_SILVER, LEG_COLLAR, BRACE, BRACE_CENTER, APRON_TRIM, APRON_BAND, FELT, CUSHION, RAIL, RAIL_TRIM
	}

	public static final class Piece {
		public final float x, y, z;
		public final float width, height, depth;
		public final Surface surface;

		private Piece(float x, float y, float z, float width, float height, float depth, Surface surface) {
			this.x = x;
			this.y = y;
			this.z = z;
			this.width = width;
			this.height = height;
			this.depth = depth;
			this.surface = surface;
		}
	}

	private static List<Piece> build(TableDimensions dims) {
		List<Piece> boxes = new ArrayList<Piece>();
		float halfBedX = (float) (dims.halfLength() * RENDER_SCALE);
		float halfBedZ = (float) (dims.halfWidth() * RENDER_SCALE);
		float fullBedW = halfBedX * 2.0F;
		float fullBedD = halfBedZ * 2.0F;

		float legX = halfBedX - 0.20F;
		float legZ = halfBedZ - 0.08F;
		float[] legXs = dims.isSnooker()
				? new float[]{-legX, 0.0F, legX}
				: new float[]{-legX, legX};
		float[] sx = new float[]{-1.0F, 1.0F};
		for (int ix = 0; ix < legXs.length; ix++) {
			for (int iz = 0; iz < 2; iz++) {
				float lx = legXs[ix];
				float lz = sx[iz] * legZ;
				add(boxes, lx, 0.000F, lz, 0.30F, 0.024F, 0.30F, Surface.FOOT);
				add(boxes, lx, 0.024F, lz, 0.28F, 0.034F, 0.28F, Surface.FOOT_TRIM);
				add(boxes, lx, 0.058F, lz, 0.25F, 0.030F, 0.25F, Surface.FOOT_COLLAR);
				add(boxes, lx, 0.088F, lz, 0.27F, 0.068F, 0.27F, Surface.PLINTH);
				add(boxes, lx, 0.156F, lz, 0.24F, 0.024F, 0.24F, Surface.PLINTH_TRIM);
				add(boxes, lx, 0.180F, lz, 0.21F, 0.380F, 0.21F, Surface.LEG);

				add(boxes, lx, 0.195F, lz, 0.05F, 0.350F, 0.24F, Surface.LEG_BRASS);
				add(boxes, lx, 0.195F, lz, 0.24F, 0.350F, 0.05F, Surface.LEG_SILVER);
				add(boxes, lx, 0.560F, lz, 0.25F, 0.045F, 0.25F, Surface.LEG_COLLAR);
				add(boxes, lx, 0.605F, lz, 0.29F, 0.112F, 0.29F, Surface.PLINTH);
			}
		}

		add(boxes, -legX, 0.130F, 0.0F, 0.09F, 0.056F, legZ * 2.0F, Surface.BRACE);
		add(boxes, legX, 0.130F, 0.0F, 0.09F, 0.056F, legZ * 2.0F, Surface.BRACE);
		add(boxes, 0.0F, 0.130F, 0.0F, legX * 2.0F, 0.052F, 0.10F, Surface.BRACE);
		add(boxes, 0.0F, 0.126F, 0.0F, 0.26F, 0.060F, 0.14F, Surface.BRACE_CENTER);

		add(boxes, 0.0F, 0.715F, 0.0F, fullBedW, 0.103F, fullBedD, Surface.LEG);

		add(boxes, 0.0F, 0.818F, 0.0F, fullBedW, 0.037F, fullBedD, Surface.FELT);

		for (TableDimensions.Cushion cushion : dims.cushions()) {
			float center = (float) ((cushion.start + cushion.end) * 0.5 * RENDER_SCALE);
			float length = (float) ((cushion.end - cushion.start) * RENDER_SCALE);
			float edge = (float) (cushion.edge * RENDER_SCALE);
			float sign = Math.signum(edge);
			addRail(boxes, cushion.alongX, center, edge + sign * CUSHION_DEPTH * 0.5F,
					FELT_Y, length, BilliardsCueGeometry.CUSHION_HEIGHT_BLOCKS, CUSHION_DEPTH, Surface.CUSHION);
			addRail(boxes, cushion.alongX, center, edge + sign * CUSHION_DEPTH * 0.5F,
					0.715F, length, FELT_Y - 0.715F, CUSHION_DEPTH, Surface.LEG);
			addRail(boxes, cushion.alongX, center, edge + sign * RAIL_CENTER_OFFSET,
					0.715F, length, RAIL_TOP_Y - 0.715F, RAIL_DEPTH, Surface.RAIL);
			addRail(boxes, cushion.alongX, center, edge + sign * (CUSHION_DEPTH + RAIL_DEPTH),
					0.715F, length, 0.012F, 0.006F, Surface.APRON_TRIM);
			addRail(boxes, cushion.alongX, center, edge + sign * (CUSHION_DEPTH + RAIL_DEPTH),
					0.786F, length, 0.014F, 0.006F, Surface.APRON_BAND);
			addRail(boxes, cushion.alongX, center, edge + sign * (CUSHION_DEPTH + RAIL_DEPTH),
					0.878F, length, 0.016F, 0.010F, Surface.RAIL_TRIM);
		}
		return Collections.unmodifiableList(boxes);
	}

	private static void addRail(List<Piece> boxes, boolean alongX, float center, float across, float y,
								float length, float height, float depth, Surface surface) {
		if (alongX) {
			add(boxes, center, y, across, length, height, depth, surface);
		} else {
			add(boxes, across, y, center, depth, height, length, surface);
		}
	}

	private static void add(List<Piece> boxes, float x, float y, float z,
							float width, float height, float depth, Surface surface) {
		boxes.add(new Piece(x, y, z, width, height, depth, surface));
	}
}
