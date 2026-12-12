package io.github.hiroaaaa.ballsports.core.match;

import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;

import java.util.UUID;

/** Server scoreboard contract for an in-world billiards table. */
public interface BilliardsMatchVenue {
	BlockPos getPos();

	boolean acceptsSeriesRule(BilliardsSeries.Rule rule);

	boolean startSeriesRack(BlockPos boardPos, UUID session, BilliardsSeries.Rule rule,
							boolean doubles, UUID[] seats, boolean[] maids, int breakingSeat);

	boolean ownsSeries(BlockPos boardPos, UUID session);

	void releaseSeries(BlockPos boardPos, UUID session);

	Text activeShooterText();
}
