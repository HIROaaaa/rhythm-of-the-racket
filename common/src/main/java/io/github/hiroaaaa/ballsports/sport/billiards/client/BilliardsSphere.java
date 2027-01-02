package io.github.hiroaaaa.ballsports.sport.billiards.client;

import org.joml.Vector3f;

/** Shared unit spheres. The duplicate seam keeps both edges of the atlas tile addressable. */
enum BilliardsSphere {
	CLOSE(20, 32), NORMAL(10, 16), FAR(6, 10), DISTANT(4, 8);

	final int latitudes;
	final int longitudes;
	final Vector3f[][] points;

	static BilliardsSphere select(float x, float y, float z) {
		float distanceSquared = x * x + y * y + z * z;
		if (distanceSquared < 1.25F * 1.25F) return CLOSE;
		if (distanceSquared < 4 * 4) return NORMAL;
		if (distanceSquared < 9 * 9) return FAR;
		return DISTANT;
	}

	BilliardsSphere(int latitudes, int longitudes) {
		this.latitudes = latitudes;
		this.longitudes = longitudes;
		Vector3f[][] sphere = new Vector3f[latitudes + 1][longitudes + 1];
		for (int lat = 0; lat <= latitudes; lat++) {
			double theta = Math.PI * (0.5 - lat / (double) latitudes);
			for (int lon = 0; lon <= longitudes; lon++) {
				double phi = -2.0 * Math.PI * ((lon / (double) longitudes) - 0.25);
				sphere[lat][lon] = new Vector3f((float) (Math.cos(theta) * Math.cos(phi)),
						(float) Math.sin(theta), (float) (Math.cos(theta) * Math.sin(phi)));
			}
		}
		points = sphere;
	}
}
