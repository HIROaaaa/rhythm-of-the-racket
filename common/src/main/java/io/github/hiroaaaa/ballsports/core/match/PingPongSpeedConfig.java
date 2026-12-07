package io.github.hiroaaaa.ballsports.core.match;

/**
 * 乒乓球双球速倍率配置与控件映射纯 Java 工具类。
 *
 * <p>约定：</p>
 * <ul>
 *   <li>常规击球与必杀模式分别独立配置百分比（默认 {@code 100}%，允许安全范围 {@code 10% ~ 1000%}）。</li>
 *   <li>UI 滑块区间锁定在 {@code 25% ~ 200%}；超出 {@code 200%} 时可通过旁侧输入框直接填写，
 *       滑块停靠在 {@code 200%} 满格位置但绝不覆盖或截断已设置的更高百分比。</li>
 * </ul>
 */
public final class PingPongSpeedConfig {

	public static final int DEFAULT_PERCENT = 100;
	public static final int MIN_PERCENT = 10;
	public static final int MAX_PERCENT = 1000;
	public static final int SLIDER_MIN_PERCENT = 25;
	public static final int SLIDER_MAX_PERCENT = 200;
	public static final int STEP_PERCENT = 5;

	public static final String RULE_NORMAL_SPEED_PERCENT = "pingpong_normal_shot_speed_pct";
	public static final String RULE_ULTIMATE_SPEED_PERCENT = "pingpong_ultimate_shot_speed_pct";

	private PingPongSpeedConfig() {
	}

	/** 将任意百分比安全夹紧到 {@code [10, 1000]}。 */
	public static int clampPercent(int rawPercent) {
		if (rawPercent < MIN_PERCENT) {
			return MIN_PERCENT;
		}
		if (rawPercent > MAX_PERCENT) {
			return MAX_PERCENT;
		}
		return rawPercent;
	}

	/** 从输入文本解析百分比（允许带 {@code %} 或空格），解析失败返回夹紧后的 fallback。 */
	public static int parsePercentOr(String rawText, int fallbackPercent) {
		int safeFallback = clampPercent(fallbackPercent);
		if (rawText == null) {
			return safeFallback;
		}
		String trimmed = rawText.trim();
		if (trimmed.endsWith("%")) {
			trimmed = trimmed.substring(0, trimmed.length() - 1).trim();
		}
		if (trimmed.isEmpty()) {
			return safeFallback;
		}
		try {
			int parsed = Integer.parseInt(trimmed);
			return clampPercent(parsed);
		} catch (NumberFormatException ignored) {
			return safeFallback;
		}
	}

	/** 转为物理速度倍率（例如 100 → 1.0，250 → 2.5）。 */
	public static double multiplier(int percent) {
		return clampPercent(percent) / 100.0;
	}

	/** 百分比是否高于滑块上限（> 200%）。 */
	public static boolean isOverSliderMax(int percent) {
		return clampPercent(percent) > SLIDER_MAX_PERCENT;
	}

	/**
	 * 将真实百分比映射为滑块归一化比例 {@code [0.0, 1.0]}。
	 * 若真实值大于 {@code 200%}，滑块视觉停靠在 {@code 1.0}（{@code 200%}），不改变真实值。
	 */
	public static double sliderRatioFromPercent(int percent) {
		int clampedForSlider = Math.max(SLIDER_MIN_PERCENT, Math.min(SLIDER_MAX_PERCENT, clampPercent(percent)));
		return (double) (clampedForSlider - SLIDER_MIN_PERCENT)
				/ (double) (SLIDER_MAX_PERCENT - SLIDER_MIN_PERCENT);
	}

	/** 将滑块归一化比例 {@code [0.0, 1.0]} 映射为滑块区间百分比（按 5% 步长对齐）。 */
	public static int percentFromSliderRatio(double ratio) {
		double r = Math.max(0.0, Math.min(1.0, ratio));
		double raw = SLIDER_MIN_PERCENT + r * (SLIDER_MAX_PERCENT - SLIDER_MIN_PERCENT);
		int snapped = (int) (Math.round(raw / (double) STEP_PERCENT) * STEP_PERCENT);
		if (snapped < SLIDER_MIN_PERCENT) {
			return SLIDER_MIN_PERCENT;
		}
		if (snapped > SLIDER_MAX_PERCENT) {
			return SLIDER_MAX_PERCENT;
		}
		return snapped;
	}
}
