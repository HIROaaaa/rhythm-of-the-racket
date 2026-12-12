package io.github.hiroaaaa.ballsports.sport.billiards.block;

import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BilliardsCueGeometry;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.PocketZone;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.TableDimensions;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Table-local structural pieces in block units, shared by voxel shapes and the table mesh. */
public final class BilliardsTableGeometry {
	private static final float CUSHION_DEPTH = BilliardsCueGeometry.CUSHION_DEPTH_BLOCKS;
	private static final float RAIL_DEPTH = BilliardsCueGeometry.RAIL_DEPTH_BLOCKS;
	private static final float RENDER_SCALE = BilliardsCueGeometry.BLOCKS_PER_METER;
	private static final float FELT_Y = BilliardsCueGeometry.FELT_HEIGHT_BLOCKS;
	private static final float RAIL_TOP_Y = BilliardsCueGeometry.RAIL_TOP_BLOCKS;
	public static final float DECK_BOTTOM = 0.715F;
	public static final float RAIL_CENTER_OFFSET = CUSHION_DEPTH + RAIL_DEPTH * 0.5F;
	private static final float OUTER_OFFSET = CUSHION_DEPTH + RAIL_DEPTH;
	private static final float FRAME_EDGE_DEPTH = 0.020F;
	private static final List<RailBand> RAIL_BANDS = Collections.unmodifiableList(Arrays.asList(
			new RailBand(0.715F, 0.012F, 0.006F, Surface.APRON_TRIM),
			new RailBand(0.786F, 0.014F, 0.006F, Surface.APRON_BAND),
			new RailBand(0.878F, 0.016F, 0.010F, Surface.RAIL_TRIM)));
	private static final List<Piece> POOL = build(TableDimensions.STANDARD_CHINESE_EIGHT_BALL);
	private static final List<Piece> SNOOKER = build(TableDimensions.STANDARD_SNOOKER);
	private static final List<Piece> POOL_COLLISION = buildCollision(TableDimensions.STANDARD_CHINESE_EIGHT_BALL, POOL);
	private static final List<Piece> SNOOKER_COLLISION = buildCollision(TableDimensions.STANDARD_SNOOKER, SNOOKER);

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

	public static final class RailBand {
		public final float y, height, depth;
		public final Surface surface;

		private RailBand(float y, float height, float depth, Surface surface) {
			this.y = y;
			this.height = height;
			this.depth = depth;
			this.surface = surface;
		}
	}

	public static List<RailBand> railBands() {
		return RAIL_BANDS;
	}

	public static final class PocketEdge {
		public final float x, z, top;
		public final Surface surface;
		public final boolean exterior;

		private PocketEdge(float x, float z, float top, Surface surface, boolean exterior) {
			this.x = x;
			this.z = z;
			this.top = top;
			this.surface = surface;
			this.exterior = exterior;
		}
	}

	/** Boundary of the ring patch, from one straight cushion end to the other via the bed and exterior. */
	public static List<PocketEdge> pocketOutline(TableDimensions dims, PocketZone pocket) {
		float x = (float) (dims.halfLength() * RENDER_SCALE);
		float z = (float) (dims.halfWidth() * RENDER_SCALE);
		float end = 0.0F;
		float middle = 0.0F;
		float jaw = 0.0F;
		for (TableDimensions.Cushion rail : dims.cushions()) {
			if (rail.alongX && rail.start > 0) {
				end = (float) (rail.end * RENDER_SCALE);
				middle = (float) (rail.start * RENDER_SCALE);
			} else if (!rail.alongX) {
				jaw = (float) (rail.end * RENDER_SCALE);
			}
		}
		float sx = pocket.x() < 0.0 ? -1.0F : 1.0F;
		float sz = Math.signum((float) pocket.z());
		List<PocketEdge> outline = new ArrayList<PocketEdge>(8);
		Surface cap = Surface.RAIL_TRIM;
		if (pocket.isCorner()) {
			outline.add(new PocketEdge(sx * end, sz * (z + CUSHION_DEPTH), RAIL_TOP_Y, Surface.CUSHION, false));
			outline.add(new PocketEdge(sx * end, sz * z, FELT_Y, Surface.FELT, false));
			outline.add(new PocketEdge(sx * x, sz * z, FELT_Y, Surface.FELT, false));
			outline.add(new PocketEdge(sx * x, sz * jaw, FELT_Y, Surface.CUSHION, false));
			outline.add(new PocketEdge(sx * (x + CUSHION_DEPTH), sz * jaw, RAIL_TOP_Y, cap, false));
			outline.add(new PocketEdge(sx * (x + OUTER_OFFSET), sz * jaw, RAIL_TOP_Y, cap, true));
			outline.add(new PocketEdge(sx * (x + OUTER_OFFSET), sz * (z + OUTER_OFFSET), RAIL_TOP_Y, cap, true));
			outline.add(new PocketEdge(sx * end, sz * (z + OUTER_OFFSET), RAIL_TOP_Y, cap, false));
		} else {
			outline.add(new PocketEdge(-middle, sz * (z + CUSHION_DEPTH), RAIL_TOP_Y, Surface.CUSHION, false));
			outline.add(new PocketEdge(-middle, sz * z, FELT_Y, Surface.FELT, false));
			outline.add(new PocketEdge(0.0F, sz * z, FELT_Y, Surface.FELT, false));
			outline.add(new PocketEdge(middle, sz * z, FELT_Y, Surface.CUSHION, false));
			outline.add(new PocketEdge(middle, sz * (z + CUSHION_DEPTH), RAIL_TOP_Y, cap, false));
			outline.add(new PocketEdge(middle, sz * (z + OUTER_OFFSET), RAIL_TOP_Y, cap, true));
			outline.add(new PocketEdge(-middle, sz * (z + OUTER_OFFSET), RAIL_TOP_Y, cap, false));
		}
		return outline;
	}

	static final class Bounds {
		final double minX, minY, minZ, maxX, maxY, maxZ;

		private Bounds(double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
			this.minX = minX;
			this.minY = minY;
			this.minZ = minZ;
			this.maxX = maxX;
			this.maxY = maxY;
			this.maxZ = maxZ;
		}
	}

	static List<Bounds> collisionSlice(TableDimensions dims, int fx, int fz, int dx, int dz) {
		List<Bounds> slice = new ArrayList<Bounds>();
		for (Piece box : dims.isSnooker() ? SNOOKER_COLLISION : POOL_COLLISION) {
			double x = 0.5 - dx + box.x * fx - box.z * fz;
			double z = 0.5 - dz + box.x * fz + box.z * fx;
			double hx = 0.5 * (box.width * Math.abs(fx) + box.depth * Math.abs(fz));
			double hz = 0.5 * (box.width * Math.abs(fz) + box.depth * Math.abs(fx));
			double minX = Math.max(0.0, x - hx);
			double minZ = Math.max(0.0, z - hz);
			double maxX = Math.min(1.0, x + hx);
			double maxZ = Math.min(1.0, z + hz);
			if (maxX > minX && maxZ > minZ) {
				slice.add(new Bounds(minX, box.y, minZ, maxX, box.y + box.height, maxZ));
			}
		}
		return slice;
	}

	private static List<Piece> buildCollision(TableDimensions dims, List<Piece> structure) {
		List<Piece> boxes = new ArrayList<Piece>(structure);
		float bedX = (float) (dims.halfLength() * RENDER_SCALE);
		float bedZ = (float) (dims.halfWidth() * RENDER_SCALE);
		for (PocketZone pocket : dims.pockets()) {
			List<PocketEdge> outline = pocketOutline(dims, pocket);
			float x = outline.get(0).x;
			float xOuter = outline.get(5).x;
			float z = Math.copySign(bedZ, (float) pocket.z());
			float zOuter = z + Math.signum(z) * OUTER_OFFSET;
			if (pocket.isCorner()) {
				float zJaw = outline.get(3).z;
				addPocketDeck(boxes, pocket, x, xOuter, z, zOuter);
				addPocketDeck(boxes, pocket, Math.copySign(bedX, xOuter), xOuter, zJaw, z);
			} else {
				addPocketDeck(boxes, pocket, x, xOuter, z, zOuter);
			}
			for (int i = 0; i < outline.size(); i++) {
				PocketEdge a = outline.get(i);
				if (!a.exterior) {
					continue;
				}
				PocketEdge b = outline.get((i + 1) % outline.size());
				float xInset = a.x == b.x ? Math.copySign(FRAME_EDGE_DEPTH, a.x) : 0.0F;
				float zInset = a.z == b.z ? Math.copySign(FRAME_EDGE_DEPTH, a.z) : 0.0F;
				addBounds(boxes, a.x - xInset, b.x, a.z - zInset, b.z, DECK_BOTTOM, RAIL_TOP_Y);
			}
		}
		return boxes;
	}

	private static void addPocketDeck(List<Piece> boxes, PocketZone pocket, float ax, float bx, float az, float bz) {
		float x0 = Math.min(ax, bx);
		float x1 = Math.max(ax, bx);
		float z0 = Math.min(az, bz);
		float z1 = Math.max(az, bz);
		float cx = (float) (pocket.x() * RENDER_SCALE);
		float cz = (float) (pocket.z() * RENDER_SCALE);
		float radius = (float) (pocket.openingRadius() * RENDER_SCALE);
		int rows = (int) Math.ceil((z1 - z0) / 0.016F);
		for (int i = 0; i < rows; i++) {
			float near = z0 + (z1 - z0) * i / rows;
			float far = z0 + (z1 - z0) * (i + 1) / rows;
			float dz = Math.max(0.0F, Math.max(near - cz, cz - far));
			if (dz >= radius) {
				addBounds(boxes, x0, x1, near, far, DECK_BOTTOM, FELT_Y);
			} else {
				// Leave the full circular opening clear even where a voxel row crosses the rim.
				float halfGap = (float) Math.sqrt(radius * radius - dz * dz);
				if (cx - halfGap > x0) {
					addBounds(boxes, x0, Math.min(x1, cx - halfGap), near, far, DECK_BOTTOM, FELT_Y);
				}
				if (cx + halfGap < x1) {
					addBounds(boxes, Math.max(x0, cx + halfGap), x1, near, far, DECK_BOTTOM, FELT_Y);
				}
			}
		}
	}

	private static void addBounds(List<Piece> boxes, float ax, float bx, float az, float bz, float y0, float y1) {
		add(boxes, (ax + bx) * 0.5F, y0, (az + bz) * 0.5F,
				Math.abs(bx - ax), y1 - y0, Math.abs(bz - az), Surface.RAIL);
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
			for (RailBand band : RAIL_BANDS) {
				addRail(boxes, cushion.alongX, center, edge + sign * OUTER_OFFSET,
						band.y, length, band.height, band.depth, band.surface);
			}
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
