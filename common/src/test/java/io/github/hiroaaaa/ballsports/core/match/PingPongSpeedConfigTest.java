package io.github.hiroaaaa.ballsports.core.match;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 纯 Java 测试：乒乓球常规/必杀双球速百分比配置边界、滑块/输入框无覆盖映射与规则读写隔离。
 */
public class PingPongSpeedConfigTest {

	@Test
	public void testIndependentNormalAndUltimateSpeedDefaultsAndBounds() {
		MatchRuleSettings settings = new MatchRuleSettings();
		assertEquals(100, settings.getNormalShotSpeedPercent());
		assertEquals(100, settings.getUltimateShotSpeedPercent());

		settings.setNormalShotSpeedPercent(135);
		settings.setUltimateShotSpeedPercent(420);
		assertEquals(135, settings.getNormalShotSpeedPercent());
		assertEquals(420, settings.getUltimateShotSpeedPercent());

		settings.setNormalShotSpeedPercent(2);
		settings.setUltimateShotSpeedPercent(2500);
		assertEquals(PingPongSpeedConfig.MIN_PERCENT, settings.getNormalShotSpeedPercent());
		assertEquals(PingPongSpeedConfig.MAX_PERCENT, settings.getUltimateShotSpeedPercent());
	}

	@Test
	public void testSliderBounds25To200DoNotClampOverLimitEditBoxValues() {
		assertEquals(0.0, PingPongSpeedConfig.sliderRatioFromPercent(10), 1.0e-9);
		assertEquals(0.0, PingPongSpeedConfig.sliderRatioFromPercent(25), 1.0e-9);
		assertEquals(1.0, PingPongSpeedConfig.sliderRatioFromPercent(200), 1.0e-9);
		assertEquals(1.0, PingPongSpeedConfig.sliderRatioFromPercent(450), 1.0e-9);

		assertEquals(25, PingPongSpeedConfig.percentFromSliderRatio(0.0));
		assertEquals(200, PingPongSpeedConfig.percentFromSliderRatio(1.0));
		assertEquals(100, PingPongSpeedConfig.percentFromSliderRatio(
				PingPongSpeedConfig.sliderRatioFromPercent(100)));

		assertFalse(PingPongSpeedConfig.isOverSliderMax(200));
		assertTrue(PingPongSpeedConfig.isOverSliderMax(201));
		assertTrue(PingPongSpeedConfig.isOverSliderMax(350));

		assertEquals(350, PingPongSpeedConfig.parsePercentOr("350%", 100));
		assertEquals(1000, PingPongSpeedConfig.parsePercentOr("1800", 100));
		assertEquals(100, PingPongSpeedConfig.parsePercentOr("not_a_number", 100));
		assertEquals(2.5, PingPongSpeedConfig.multiplier(250), 1.0e-9);
	}
}
