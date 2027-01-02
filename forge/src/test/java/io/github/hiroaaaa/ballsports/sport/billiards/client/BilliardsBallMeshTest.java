package io.github.hiroaaaa.ballsports.sport.billiards.client;

import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BallId;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.BilliardsGameMode;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.util.math.MatrixStack;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;

import static org.junit.jupiter.api.Assertions.assertEquals;

class BilliardsBallMeshTest {
	@Test
	void vertexBudgetFollowsBallCenterInCameraSpace() {
		assertEquals(2560, vertices(0, 0, -1.24F));
		assertEquals(640, vertices(0, 1.25F, 0));
		assertEquals(640, vertices(-3, 0, 2));
		assertEquals(240, vertices(-3, 0, 3));
		assertEquals(128, vertices(9, 0, 0));
	}

	private int vertices(float x, float y, float z) {
		MatrixStack matrices = new MatrixStack();
		matrices.translate(x, y, z);
		int[] count = {0};
		VertexConsumer counter = (VertexConsumer) Proxy.newProxyInstance(VertexConsumer.class.getClassLoader(),
				new Class<?>[]{VertexConsumer.class}, (proxy, method, args) -> {
					// MC 1.20.1 packed vertex submission takes 14 args (xyz, rgba floats, uv, overlay, light, nxyz).
					assertEquals(14, args.length);
					assertEquals(1.0F, (float) args[3], 1e-6F);
					assertEquals(1.0F, (float) args[4], 1e-6F);
					assertEquals(1.0F, (float) args[5], 1e-6F);
					assertEquals(1.0F, (float) args[6], 1e-6F);
					assertEquals(0, (int) args[10]);
					float dx = (float) args[0] - x;
					float dy = (float) args[1] - y;
					float dz = (float) args[2] - z;
					assertEquals(0.05, Math.sqrt(dx * dx + dy * dy + dz * dz), 1e-6);
					count[0]++;
					return null;
				});
		BilliardsBallMesh.draw(matrices, counter, 0, BallId.BALL_8, BilliardsGameMode.EIGHT_BALL, 0.05F);
		return count[0];
	}
}
