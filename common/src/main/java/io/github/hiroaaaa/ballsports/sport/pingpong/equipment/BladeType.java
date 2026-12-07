package io.github.hiroaaaa.ballsports.sport.pingpong.equipment;

import io.github.hiroaaaa.ballsports.sport.pingpong.physics.PaddlePhysicsProfile;

/**
 * Seven iconic competitive table tennis blades with signature base stats and passive traits.
 * Pure Java enum (Java 8 compatible).
 */
public enum BladeType {

	/** 蝴蝶王 VIS：经典外置芳碳 ALC，借力稳健、速度与控制均衡。被动：对方来球越快，自身越不吃转且借力反拉增速。 */
	VISCARIA(0, "viscaria",
			1.08, 0.00, 1.04, 0.96, 0.00, 0.000, 0.000, 1.05, 0.6, 0.98,
			0x5BB5D5, "item.ballsports.blade_viscaria", "tooltip.ballsports.blade.viscaria.passive"),

	/** 樊振东 ALC：爆发力升级版外置 ALC，反手重炮支撑与正手暴冲俱佳。被动：高蓄力（power >= 0.70）显著拔高击球初速与上旋。 */
	FAN_ZHENDONG_ALC(1, "fan_zhendong_alc",
			1.12, -0.02, 1.08, 1.00, 0.00, 0.000, 0.000, 1.02, 0.3, 0.94,
			0x3498DB, "item.ballsports.blade_fan_zhendong_alc", "tooltip.ballsports.blade.fan_zhendong_alc.passive"),

	/** 狂飙龙五：经典内置芳碳纤维，深持球大形变。被动：拉弧圈与高蓄力时激活“深持球二速”，大幅增益造转与过网弧线安全度。 */
	HURRICANE_LONG_5(2, "hurricane_long_5",
			1.10, 0.02, 1.16, 1.02, 0.00, 0.000, 0.000, 1.03, 1.2, 1.00,
			0xE2AE3B, "item.ballsports.blade_hurricane_long_5", "tooltip.ballsports.blade.hurricane_long_5.passive"),

	/** 斯蒂卡 CL：七层阿尤斯纯木快攻名板。被动：平击快攻/配合颗粒胶时强化连续击球手速冷却与不转沉球穿透。 */
	STIGA_CLIPPER(3, "stiga_clipper",
			1.14, -0.03, 0.96, 0.92, -0.05, 0.000, 0.025, 1.03, -0.4, 0.88,
			0x8A3229, "item.ballsports.blade_stiga_clipper", "tooltip.ballsports.blade.stiga_clipper.passive"),

	/** 水谷隼 ZLC：轻量高弹超级纤维，中远台相持极稳。被动：退台远距离与低位救球时自动抬升安全过网弧线并触发弹簧加速。 */
	MIZUTANI_JUN_ZLC(4, "mizutani_jun_zlc",
			1.13, -0.04, 1.06, 0.98, 0.00, 0.000, 0.000, 1.06, 1.5, 0.95,
			0xA9242A, "item.ballsports.blade_mizutani_jun_zlc", "tooltip.ballsports.blade.mizutani_jun_zlc.passive"),

	/** 蝴蝶 超级 ZLC：顶级 SZLC 全域大甜区怪兽。被动：大幅拓宽有效甜区半径并略微降低来球吃转率，高攻全能。 */
	SUPER_ZLC(5, "super_zlc",
			1.16, -0.02, 1.10, 0.88, 0.00, 0.000, 0.000, 1.15, 0.8, 0.96,
			0xE5BC4E, "item.ballsports.blade_super_zlc", "tooltip.ballsports.blade.super_zlc.passive"),

	/** 蝴蝶 朱世赫：现代削球大师超大防弧木板面。被动：搓削下旋或使用长胶/防弧时额外卸力吸能、加转与扩大防守覆盖半径。 */
	JOO_SAEHYUK(6, "joo_saehyuk",
			0.94, 0.14, 1.14, 0.82, -0.10, 0.005, 0.010, 1.16, 1.4, 1.02,
			0x752C26, "item.ballsports.blade_joo_saehyuk", "tooltip.ballsports.blade.joo_saehyuk.passive");

	public final int id;
	public final String serializedName;
	public final double speedScale;
	public final double incomingDampingAdd;
	public final double spinGenScale;
	public final double spinSensScale;
	public final double spinReverseAdd;
	public final double wobbleAdd;
	public final double sinkAdd;
	public final double hitRadiusScale;
	public final double arcBonusAdd;
	public final double cooldownScale;
	public final int handleColor;
	public final String translationKey;
	public final String passiveKey;

	BladeType(int id, String serializedName,
			  double speedScale, double incomingDampingAdd,
			  double spinGenScale, double spinSensScale, double spinReverseAdd,
			  double wobbleAdd, double sinkAdd,
			  double hitRadiusScale, double arcBonusAdd, double cooldownScale,
			  int handleColor, String translationKey, String passiveKey) {
		this.id = id;
		this.serializedName = serializedName;
		this.speedScale = speedScale;
		this.incomingDampingAdd = incomingDampingAdd;
		this.spinGenScale = spinGenScale;
		this.spinSensScale = spinSensScale;
		this.spinReverseAdd = spinReverseAdd;
		this.wobbleAdd = wobbleAdd;
		this.sinkAdd = sinkAdd;
		this.hitRadiusScale = hitRadiusScale;
		this.arcBonusAdd = arcBonusAdd;
		this.cooldownScale = cooldownScale;
		this.handleColor = handleColor;
		this.translationKey = translationKey;
		this.passiveKey = passiveKey;
	}

	/** Combines an active rubber with this blade's baseline stats + situational passive bonuses. */
	public PaddlePhysicsProfile buildProfile(RubberType rubber,
											 double power,
											 boolean isLoop,
											 boolean isDrive,
											 boolean isPush,
											 boolean isChop,
											 boolean isFarTable,
											 double incomingSpeed) {
		RubberType active = rubber != null ? rubber : RubberType.INVERTED;
		double speedS = this.speedScale;
		double dampA = this.incomingDampingAdd;
		double spinGenS = this.spinGenScale;
		double spinSensS = this.spinSensScale;
		double revA = this.spinReverseAdd;
		double wobbleA = this.wobbleAdd;
		double sinkA = this.sinkAdd;
		double radiusS = this.hitRadiusScale;
		double arcA = this.arcBonusAdd;
		double cdS = this.cooldownScale;

		double p = Math.max(0.0, Math.min(1.0, power));
		switch (this) {
			case VISCARIA:
				// 来球快时碳素借力稳定反制且抗吃转
				if (incomingSpeed >= 0.48) {
					speedS *= 1.06;
					spinSensS *= 0.85;
				}
				break;
			case FAN_ZHENDONG_ALC:
				// 强发力暴冲额外加速加转
				if (p >= 0.70) {
					speedS *= 1.08;
					spinGenS *= 1.08;
				}
				break;
			case HURRICANE_LONG_5:
				// 深持球形变：拉弧圈或中满力显著放大旋转并抬高安全弧线
				if (isLoop || p >= 0.65) {
					spinGenS *= 1.12;
					arcA += 0.9;
				}
				break;
			case STIGA_CLIPPER:
				// 七层纯木撞击快攻：配合正胶/生胶或平击快速出手与沉球加压
				if (isDrive || active == RubberType.SHORT_PIPS || active == RubberType.MEDIUM_PIPS) {
					speedS *= 1.05;
					sinkA += 0.025;
					cdS *= 0.94;
				}
				break;
			case MIZUTANI_JUN_ZLC:
				// 中远台弹射抬弧线救球
				if (isFarTable) {
					speedS *= 1.07;
					arcA += 1.4;
				}
				break;
			case SUPER_ZLC:
				// 超大甜区额外减免边角/吃转失误
				radiusS *= 1.03;
				spinSensS *= 0.92;
				break;
			case JOO_SAEHYUK:
				// 削球或搭载长胶/防弧时防守铁壁与吸能反制翻倍稳健
				if (isPush || isChop || active == RubberType.LONG_PIPS || active == RubberType.ANTI_SPIN) {
					dampA += 0.12;
					spinGenS *= 1.12;
					spinSensS *= 0.82;
					revA -= 0.06;
				}
				break;
			default:
				break;
		}

		return new PaddlePhysicsProfile(
				active.speedMul * speedS,
				active.incomingSpeedDamping + dampA,
				active.spinGenMul * spinGenS,
				active.spinSensitivity * spinSensS,
				active.spinReverseFactor + revA,
				active.wobbleOut + wobbleA,
				active.sinkBiasOut + sinkA,
				active.hitRadiusMul * radiusS,
				active.arcBonus + arcA,
				active.cooldownMul * cdS);
	}

	public static BladeType byId(int id) {
		BladeType[] values = values();
		if (id < 0 || id >= values.length) {
			return VISCARIA;
		}
		return values[id];
	}

	public static BladeType fromName(String name) {
		if (name == null) {
			return VISCARIA;
		}
		for (BladeType b : values()) {
			if (b.serializedName.equalsIgnoreCase(name)) {
				return b;
			}
		}
		return VISCARIA;
	}
}
