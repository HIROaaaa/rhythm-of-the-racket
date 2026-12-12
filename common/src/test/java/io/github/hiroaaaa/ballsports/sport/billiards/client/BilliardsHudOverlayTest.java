package io.github.hiroaaaa.ballsports.sport.billiards.client;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;

class BilliardsHudOverlayTest {
	@Test
	void stanceFitsBetweenScoreAndActionBarAtEveryGuiScale() {
		for (int pixels : new int[]{480, 720, 1080, 1440}) {
			for (int scale = 1; scale <= 4; scale++) {
				int height = pixels / scale;
				int anchor = BilliardsHudOverlay.stanceAnchor(height);
				float factor = BilliardsHudOverlay.stanceScale(height);
				assertTrue(factor > 0 && factor <= 1);
				assertTrue((anchor - 53) * factor > 39 * factor);
				assertTrue(Math.ceil((anchor + 13) * factor) < height - 68);
			}
		}
	}
}
