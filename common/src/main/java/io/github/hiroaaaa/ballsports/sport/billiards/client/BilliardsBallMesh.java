package io.github.hiroaaaa.ballsports.sport.billiards.client;

import io.github.hiroaaaa.ballsports.BallSportsMod;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BallId;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.BilliardsGameMode;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.math.RotationAxis;
import org.joml.Quaternionf;
import org.joml.Vector3f;

final class BilliardsBallMesh {
	static final RenderLayer LAYER = RenderLayer.getEntityCutout(
			BallSportsMod.id("textures/entity/billiards_balls.png"));
	private static final int LATITUDES = 20;
	private static final int LONGITUDES = 32;
	private static final int COLUMNS = 4;
	private static final int ROWS = 5;
	private static final int TILE_WIDTH = 256;
	private static final int TILE_HEIGHT = 128;
	private static final int SNOOKER_TILE = 16;
	private static final int[] SNOOKER_COLORS = {
			0xE6B520, 0x177343, 0x883B20, 0x2257B7, 0xE66891, 0x17171C
	};
	private static final Quaternionf LABEL_UP = RotationAxis.POSITIVE_Z.rotationDegrees(55.0F);
	private static final Vector3f[][] SPHERE = buildSphere();

	private BilliardsBallMesh() {
	}

	static void draw(MatrixStack matrices, VertexConsumer vc, int light, BallId id,
					 BilliardsGameMode mode, float radius, boolean distant) {
		int step = distant ? 2 : 1;
		int tile = id.number;
		int rgb = 0xFFFFFF;
		if (mode == BilliardsGameMode.SNOOKER && !id.isCueBall()) {
			tile = SNOOKER_TILE;
			rgb = id.isSnookerRed() ? 0xBD2027 : SNOOKER_COLORS[id.number - BallId.SNOOKER_YELLOW.number];
		}
		float u = (tile % COLUMNS * TILE_WIDTH + 0.5F) / (COLUMNS * TILE_WIDTH);
		float v = (tile / COLUMNS * TILE_HEIGHT + 0.5F) / (ROWS * TILE_HEIGHT);
		float du = (TILE_WIDTH - 1.0F) / (COLUMNS * TILE_WIDTH * LONGITUDES);
		float dv = (TILE_HEIGHT - 1.0F) / (ROWS * TILE_HEIGHT * LATITUDES);

		matrices.push();
		matrices.multiply(LABEL_UP);
		MatrixStack.Entry entry = matrices.peek();
		for (int lat = 0; lat < LATITUDES; lat += step) {
			float v0 = v + lat * dv;
			float v1 = v0 + step * dv;
			for (int lon = 0; lon < LONGITUDES; lon += step) {
				float u0 = u + lon * du;
				float u1 = u0 + step * du;
				emit(vc, entry, light, radius, SPHERE[lat][lon], u0, v0, rgb);
				emit(vc, entry, light, radius, SPHERE[lat + step][lon], u0, v1, rgb);
				emit(vc, entry, light, radius, SPHERE[lat + step][lon + step], u1, v1, rgb);
				emit(vc, entry, light, radius, SPHERE[lat][lon + step], u1, v0, rgb);
			}
		}
		matrices.pop();
	}

	private static void emit(VertexConsumer vc, MatrixStack.Entry entry, int light, float radius,
							 Vector3f normal, float u, float v, int rgb) {
		vc.vertex(entry.getPositionMatrix(), normal.x * radius, normal.y * radius, normal.z * radius)
				.color((rgb >> 16) & 255, (rgb >> 8) & 255, rgb & 255, 255).texture(u, v)
				.overlay(OverlayTexture.DEFAULT_UV).light(light)
				.normal(entry.getNormalMatrix(), normal.x, normal.y, normal.z).next();
	}

	private static Vector3f[][] buildSphere() {
		Vector3f[][] sphere = new Vector3f[LATITUDES + 1][LONGITUDES + 1];
		for (int lat = 0; lat <= LATITUDES; lat++) {
			double theta = Math.PI * (0.5 - lat / (double) LATITUDES);
			for (int lon = 0; lon <= LONGITUDES; lon++) {
				double phi = -2.0 * Math.PI * ((lon / (double) LONGITUDES) - 0.25);
				sphere[lat][lon] = new Vector3f((float) (Math.cos(theta) * Math.cos(phi)),
						(float) Math.sin(theta), (float) (Math.cos(theta) * Math.sin(phi)));
			}
		}
		return sphere;
	}
}
