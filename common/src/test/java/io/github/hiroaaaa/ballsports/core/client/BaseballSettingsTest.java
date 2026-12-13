package io.github.hiroaaaa.ballsports.core.client;

import com.google.gson.Gson;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class BaseballSettingsTest {
	@Test
	void legacyDefaultsAndIndependentTogglesPersist() {
		Gson gson = new Gson();
		BallSportsClientSettings.Data data = gson.fromJson("{}",BallSportsClientSettings.Data.class);
		assertTrue(data.trajectory(false));
		assertFalse(data.trajectory(true));
		data.toggleTrajectory(true);
		assertTrue(data.trajectory(false));
		assertTrue(data.trajectory(true));
		data.toggleTrajectory(false);
		data = gson.fromJson(gson.toJson(data),BallSportsClientSettings.Data.class);
		assertFalse(data.trajectory(false));
		assertTrue(data.trajectory(true));
		data.toggleTrajectory(true);
		assertFalse(data.trajectory(false));
		assertFalse(data.trajectory(true));
	}
}
