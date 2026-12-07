package io.github.hiroaaaa.ballsports.sport.pingpong.equipment;

/**
 * Five competitive table tennis rubber categories with distinct physics modifiers.
 * Pure Java enum (Java 8 compatible) for JUnit verification without Minecraft bootstrap.
 */
public enum RubberType {

	/** 反胶：高粘/涩抓球，主动造转最强，吃转标准，正反手主力全能胶皮。 */
	INVERTED(0, "inverted",
			1.02, 0.00, 1.25, 1.00, 0.05, 0.000, 0.000, 1.00, 1.0, 1.00,
			0xE03131, "item.ballsports.rubber_inverted", "tooltip.ballsports.rubber.inverted.trait"),

	/** 正胶：颗粒短粗摩擦适中，出球最弹最快，平击下沉、不吃对方强转，近台快攻克弧圈利器。 */
	SHORT_PIPS(1, "short_pips",
			1.15, -0.04, 0.65, 0.58, -0.20, 0.015, 0.095, 1.05, -1.2, 0.90,
			0xF59F00, "item.ballsports.rubber_short_pips", "tooltip.ballsports.rubber.short_pips.trait"),

	/** 生胶：速度与怪异兼具，弹击迅捷且兼具明显下沉与横向微晃，擅长突击压迫。 */
	MEDIUM_PIPS(2, "medium_pips",
			1.10, 0.05, 0.50, 0.42, -0.35, 0.042, 0.110, 1.02, -0.6, 0.92,
			0xAE3EC9, "item.ballsports.rubber_medium_pips", "tooltip.ballsports.rubber.medium_pips.trait"),

	/** 长胶：颗粒细长易倒伏，几乎不吃来球旋转并将强上旋/下旋强烈反转为相反旋转，伴随高振幅怪晃。 */
	LONG_PIPS(3, "long_pips",
			0.92, 0.22, 0.28, 0.22, -0.88, 0.068, 0.030, 1.06, 0.8, 1.02,
			0x2F9E44, "item.ballsports.rubber_long_pips", "tooltip.ballsports.rubber.long_pips.trait"),

	/** 防弧胶：表面光滑低摩擦海绵高吸能，来球极弱吃转并强力缓冲高速扣杀，带稳定反旋转。 */
	ANTI_SPIN(4, "anti_spin",
			0.88, 0.34, 0.32, 0.18, -0.58, 0.012, 0.040, 1.08, 0.6, 1.00,
			0x0CA678, "item.ballsports.rubber_anti_spin", "tooltip.ballsports.rubber.anti_spin.trait");

	public final int id;
	public final String serializedName;
	public final double speedMul;
	public final double incomingSpeedDamping;
	public final double spinGenMul;
	public final double spinSensitivity;
	public final double spinReverseFactor;
	public final double wobbleOut;
	public final double sinkBiasOut;
	public final double hitRadiusMul;
	public final double arcBonus;
	public final double cooldownMul;
	public final int accentColor;
	public final String translationKey;
	public final String traitKey;

	RubberType(int id, String serializedName,
			   double speedMul, double incomingSpeedDamping,
			   double spinGenMul, double spinSensitivity, double spinReverseFactor,
			   double wobbleOut, double sinkBiasOut,
			   double hitRadiusMul, double arcBonus, double cooldownMul,
			   int accentColor, String translationKey, String traitKey) {
		this.id = id;
		this.serializedName = serializedName;
		this.speedMul = speedMul;
		this.incomingSpeedDamping = incomingSpeedDamping;
		this.spinGenMul = spinGenMul;
		this.spinSensitivity = spinSensitivity;
		this.spinReverseFactor = spinReverseFactor;
		this.wobbleOut = wobbleOut;
		this.sinkBiasOut = sinkBiasOut;
		this.hitRadiusMul = hitRadiusMul;
		this.arcBonus = arcBonus;
		this.cooldownMul = cooldownMul;
		this.accentColor = accentColor;
		this.translationKey = translationKey;
		this.traitKey = traitKey;
	}

	public static RubberType byId(int id) {
		RubberType[] values = values();
		if (id < 0 || id >= values.length) {
			return INVERTED;
		}
		return values[id];
	}

	public static RubberType fromName(String name) {
		if (name == null) {
			return INVERTED;
		}
		for (RubberType r : values()) {
			if (r.serializedName.equalsIgnoreCase(name)) {
				return r;
			}
		}
		return INVERTED;
	}
}
