package io.github.hiroaaaa.ballsports.sport.billiards.client;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class BilliardsSphereTest {
	@Test
	void vertexBudgetFollowsBallCenterInCameraSpace() {
		assertEquals(2560, vertices(0, 0, -1.24F));
		assertEquals(640, vertices(0, 1.25F, 0));
		assertEquals(640, vertices(-3, 0, 2));
		assertEquals(240, vertices(-3, 0, 3));
		assertEquals(128, vertices(9, 0, 0));
	}

	private int vertices(float x, float y, float z) {
		BilliardsSphere sphere = BilliardsSphere.select(x, y, z);
		return sphere.latitudes * sphere.longitudes * 4;
	}

	@Test
	void allMeshesCloseAtTheSeamAndKeepTheSameRadiusAndPoles() {
		for (BilliardsSphere s : BilliardsSphere.values()) {
			assertEquals(1, s.points[0][0].y, 1e-6);
			assertEquals(-1, s.points[s.latitudes][0].y, 1e-6);
			for (int lat = 0; lat <= s.latitudes; lat++) {
				assertEquals(0, s.points[lat][0].distance(s.points[lat][s.longitudes]), 1e-6);
				for (int lon = 0; lon <= s.longitudes; lon++) {
					assertEquals(1, s.points[lat][lon].length(), 1e-6);
				}
			}
		}
	}
}
