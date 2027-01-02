package io.github.hiroaaaa.ballsports.sport.billiards.client;

import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BallId;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.BilliardsGameMode;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.math.RotationAxis;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

final class BilliardsBallMesh {
	private static final int COLUMNS = 4;
	private static final int ROWS = 5;
	private static final int TILE_WIDTH = 256;
	private static final int TILE_HEIGHT = 128;
	private static final int SNOOKER_TILE = 16;
	private static final int[] SNOOKER_COLORS = {
			0xE6B520, 0x177343, 0x883B20, 0x2257B7, 0xE66891, 0x17171C
	};
	private static final Quaternionf LABEL_UP = RotationAxis.POSITIVE_Z.rotationDegrees(55.0F);

	private BilliardsBallMesh() {
	}

	static void draw(MatrixStack matrices, VertexConsumer vc, int light, BallId id,
					 BilliardsGameMode mode, float radius) {
		// The block entity pose already places this ball's center relative to the camera.
		Matrix4f pose = matrices.peek().getPositionMatrix();
		BilliardsSphere sphere = BilliardsSphere.select(pose.m30(), pose.m31(), pose.m32());
		int tile = id.number;
		int rgb = 0xFFFFFF;
		if (mode == BilliardsGameMode.SNOOKER && !id.isCueBall()) {
			tile = SNOOKER_TILE;
			rgb = id.isSnookerRed() ? 0xBD2027 : SNOOKER_COLORS[id.number - BallId.SNOOKER_YELLOW.number];
		}
		float u = (tile % COLUMNS * TILE_WIDTH + 0.5F) / (COLUMNS * TILE_WIDTH);
		float v = (tile / COLUMNS * TILE_HEIGHT + 0.5F) / (ROWS * TILE_HEIGHT);
		float du = (TILE_WIDTH - 1.0F) / (COLUMNS * TILE_WIDTH * sphere.longitudes);
		float dv = (TILE_HEIGHT - 1.0F) / (ROWS * TILE_HEIGHT * sphere.latitudes);

		matrices.push();
		matrices.multiply(LABEL_UP);
		MatrixStack.Entry entry = matrices.peek();
		for (int lat = 0; lat < sphere.latitudes; lat++) {
			float v0 = v + lat * dv;
			float v1 = v0 + dv;
			for (int lon = 0; lon < sphere.longitudes; lon++) {
				float u0 = u + lon * du;
				float u1 = u0 + du;
				emit(vc, entry, light, radius, sphere.points[lat][lon], u0, v0, rgb);
				emit(vc, entry, light, radius, sphere.points[lat + 1][lon], u0, v1, rgb);
				emit(vc, entry, light, radius, sphere.points[lat + 1][lon + 1], u1, v1, rgb);
				emit(vc, entry, light, radius, sphere.points[lat][lon + 1], u1, v0, rgb);
			}
		}
		matrices.pop();
	}

	private static void emit(VertexConsumer vc, MatrixStack.Entry entry, int light, float radius,
							 Vector3f normal, float u, float v, int rgb) {
		Matrix4f m = entry.getPositionMatrix();
		Matrix3f n = entry.getNormalMatrix();
		float x = normal.x, y = normal.y, z = normal.z;
		vc.vertex(m.m30() + radius * (m.m00() * x + m.m10() * y + m.m20() * z),
				m.m31() + radius * (m.m01() * x + m.m11() * y + m.m21() * z),
				m.m32() + radius * (m.m02() * x + m.m12() * y + m.m22() * z),
				((rgb >> 16) & 255) / 255.0F, ((rgb >> 8) & 255) / 255.0F, (rgb & 255) / 255.0F, 1.0F,
				u, v, OverlayTexture.DEFAULT_UV, light,
				n.m00() * x + n.m10() * y + n.m20() * z,
				n.m01() * x + n.m11() * y + n.m21() * z,
				n.m02() * x + n.m12() * y + n.m22() * z);
	}
}
