package io.github.hiroaaaa.ballsports.compat.maid;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

/**
 * 持久化在车万女仆实体上的乒乓球模式数据（记录当前对战难度与陪练模式）。
 */
public final class MaidPingPongData {

	public static final MaidPingPongData DEFAULT =
			new MaidPingPongData(MaidPingPongDifficulty.NORMAL, MaidPingPongDrillMode.VERSUS, false);

	public static final Codec<MaidPingPongData> CODEC = RecordCodecBuilder.create(instance ->
			instance.group(
					Codec.INT.optionalFieldOf("difficulty", MaidPingPongDifficulty.NORMAL.id)
							.forGetter(data -> data.difficulty.id),
					Codec.INT.optionalFieldOf("drill_mode", MaidPingPongDrillMode.VERSUS.id)
							.forGetter(data -> data.drillMode.id),
					Codec.BOOL.optionalFieldOf("difficulty_configured", false).forGetter(data -> data.difficultyConfigured),
					Codec.BOOL.optionalFieldOf("pingpong_business", false).forGetter(data -> data.business)
			).apply(instance, (diffId, drillId, configured, business) -> new MaidPingPongData(MaidPingPongDifficulty.byId(diffId),
						MaidPingPongDrillMode.byId(drillId), configured || diffId != MaidPingPongDifficulty.NORMAL.id, business))
	);

	private final MaidPingPongDifficulty difficulty;
	private final MaidPingPongDrillMode drillMode;
	private final boolean difficultyConfigured;
	private final boolean business;

	public MaidPingPongData(MaidPingPongDifficulty difficulty) {
		this(difficulty, MaidPingPongDrillMode.VERSUS);
	}

	public MaidPingPongData(MaidPingPongDifficulty difficulty, MaidPingPongDrillMode drillMode) {
		this(difficulty, drillMode, true);
	}

	public static MaidPingPongData inherited(MaidPingPongDrillMode drillMode) {
		return new MaidPingPongData(MaidPingPongDifficulty.NORMAL, drillMode, false);
	}

	private MaidPingPongData(MaidPingPongDifficulty difficulty, MaidPingPongDrillMode drillMode,
							boolean difficultyConfigured) {
		this(difficulty, drillMode, difficultyConfigured, false);
	}

	private MaidPingPongData(MaidPingPongDifficulty difficulty, MaidPingPongDrillMode drillMode,
							boolean difficultyConfigured, boolean business) {
		this.business = business;
		this.difficultyConfigured = difficultyConfigured;
		this.difficulty = difficulty != null ? difficulty : MaidPingPongDifficulty.NORMAL;
		this.drillMode = drillMode != null ? drillMode : MaidPingPongDrillMode.VERSUS;
	}

	public MaidPingPongData withBusiness(boolean enabled) {
		return new MaidPingPongData(difficulty, drillMode, difficultyConfigured, enabled);
	}

	public boolean business() {
		return business;
	}

	public boolean isDifficultyConfigured() {
		return this.difficultyConfigured;
	}

	public MaidPingPongDifficulty difficulty() {
		return this.difficulty;
	}

	public MaidPingPongDrillMode drillMode() {
		return this.drillMode;
	}
}
