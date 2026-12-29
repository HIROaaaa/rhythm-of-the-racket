package io.github.hiroaaaa.ballsports.sport.billiards.block;

import io.github.hiroaaaa.ballsports.core.match.BilliardsMatchVenue;
import io.github.hiroaaaa.ballsports.core.match.BilliardsSeries;
import io.github.hiroaaaa.ballsports.core.match.MaidSpeech;
import io.github.hiroaaaa.ballsports.core.match.MaidVoiceRules;
import io.github.hiroaaaa.ballsports.core.match.ScoreboardBlockEntity;
import io.github.hiroaaaa.ballsports.core.match.ScoreboardMatchRegistry;
import io.github.hiroaaaa.ballsports.core.registry.ModBlocks;
import io.github.hiroaaaa.ballsports.core.registry.ModSounds;
import io.github.hiroaaaa.ballsports.core.util.BlockEntityRenderBounds;
import io.github.hiroaaaa.ballsports.sport.billiards.core.ai.BilliardsMaidStateLogic;
import io.github.hiroaaaa.ballsports.sport.billiards.network.BilliardsMaidBridge;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BallId;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BallState;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.PocketZone;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.ShotInput;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.TableDimensions;
import io.github.hiroaaaa.ballsports.sport.billiards.core.physics.BilliardsPhysics;
import io.github.hiroaaaa.ballsports.sport.billiards.core.physics.BilliardsImpactAudio;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.BilliardsGameMode;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.BilliardsMatchEngine;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.BilliardsMatchFormat;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.BilliardsTablePlay;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.DoublesTurnTracker;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.EightBallRuleEngine;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.EightBallRuleEngine.BallGroup;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.EightBallRuleEngine.MatchPhase;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.EightBallRuleEngine.PlayerSeat;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.SnookerRuleEngine.SnookerTargetPhase;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;
import net.minecraft.network.listener.ClientPlayPacketListener;
import net.minecraft.network.packet.Packet;
import net.minecraft.network.packet.s2c.play.BlockEntityUpdateS2CPacket;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.world.World;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Server-authoritative BlockEntity hosting multi-mode billiards (8-Ball / 9-Ball / Snooker),
 * 1v1 & 2v2 doubles rotation, explicit maid seat bindings, tick-by-tick physics, sound triggers,
 * ordered pocketed-tray tracking, and NBT/client sync.
 */
public class BilliardsTableBlockEntity extends BlockEntity implements BilliardsMatchVenue {

	public static final int RACK_ANIM_TICKS = 28;
	public static final int MAX_SEATS = 4;
	private static final Map<UUID, BilliardsTableBlockEntity> SERIES_MAIDS = new ConcurrentHashMap<UUID, BilliardsTableBlockEntity>();
	private static final Map<UUID, BilliardsTableBlockEntity> BOUND_TABLES = new ConcurrentHashMap<UUID, BilliardsTableBlockEntity>();

	private boolean snookerTable;
	private boolean partFacingsSynced;
	private TableDimensions dims;
	private BilliardsGameMode gameMode;
	private BilliardsMatchFormat matchFormat = BilliardsMatchFormat.SINGLES;
	private BilliardsMatchEngine matchEngine;
	private final List<BallId> pocketedTrayOrder = new ArrayList<BallId>();
	private final List<BallId> trayView = Collections.unmodifiableList(pocketedTrayOrder);

	private boolean shotInProgress;
	private BlockPos seriesBoard;
	private UUID seriesSession;
	private BilliardsMatchEngine.PreShotSnapshot activeShotSnap;
	private List<BallId> activeTraySnap;
	private List<BallId> pendingTraySnap;
	private double shotElapsedSeconds;
	private long lastCueNudgeTick = Long.MIN_VALUE;
	private BallId traceFirstHit;
	private final List<BallId> tracePocketed = new ArrayList<BallId>();
	private boolean traceAnyRailAfterFirst;
	private final Set<BallId> traceObjHitRail = new LinkedHashSet<BallId>();
	private int traceBallCols;
	private int traceRailCols;
	private final BilliardsImpactAudio impacts = new BilliardsImpactAudio();
	private final Set<BallId> traceOffTable = new LinkedHashSet<BallId>();
	private int tickRailHits;
	private double tickMaxRailSpeed;
	private int tickPocketHits;
	private int shotClockSeconds;
	private long shotDeadline;
	private int maidClockSequence = -1;
	private int rackAnimTicksRemaining;
	private int rackAnimSeq;
	// Explicitly removed opponents must not immediately reclaim the open seat.
	private final java.util.Set<UUID> dismissedMaids = new java.util.HashSet<UUID>();
	private int shotSequence;
	private long humanRackGraceUntilTick;
	private int maidDifficulty = -1;
	private UUID lastShooterUuid;
	private UUID consecutivePotOwner;
	private int consecutivePotShots;

	private final UUID[] seatUuids = new UUID[MAX_SEATS];
	private final BilliardsMaidStateLogic.SeatKind[] seatKinds = new BilliardsMaidStateLogic.SeatKind[MAX_SEATS];
	private final UUID[] boundMaidUuids = new UUID[MAX_SEATS];
	private final String[] boundMaidNames = new String[MAX_SEATS];
	private final boolean[] boundMaidObservedSportsTask = new boolean[MAX_SEATS];
	private int bindingAuditCooldown;

	private final BilliardsPhysics.TraceRecorder activeRecorder = new BilliardsPhysics.TraceRecorder() {
		@Override
		public void onBallImpact(double normalSpeed) {
			impacts.record(normalSpeed);
		}

		@Override
		public void onBallOffTable(BallState ball) {
			traceOffTable.add(ball.id());
		}

		@Override
		public void onBallCollision(BallState a, BallState b) {
			traceBallCols++;
			if (traceFirstHit == null) {
				if (a.id().isCueBall() && b.id().isObjectBall()) {
					traceFirstHit = b.id();
				} else if (b.id().isCueBall() && a.id().isObjectBall()) {
					traceFirstHit = a.id();
				}
			}
		}

		@Override
		public void onRailCollision(BallState ball) {
			traceRailCols++;
			tickRailHits++;
			double spd = ball.speed();
			if (spd > tickMaxRailSpeed) {
				tickMaxRailSpeed = spd;
			}
			if (traceFirstHit != null) {
				traceAnyRailAfterFirst = true;
			}
			if (ball.id().isObjectBall()) {
				traceObjHitRail.add(ball.id());
			}
		}

		@Override
		public void onBallPocketed(BallState ball, PocketZone pocket) {
			tracePocketed.add(ball.id());
			tickPocketHits++;
			if (ball.id().isObjectBall() && !pocketedTrayOrder.contains(ball.id())) {
				pocketedTrayOrder.add(ball.id());
			}
		}
	};

	public BilliardsTableBlockEntity(BlockPos pos, BlockState state) {
		super(ModBlocks.BILLIARDS_TABLE_BLOCK_ENTITY, pos, state);
		this.snookerTable = state != null && state.getBlock() instanceof SnookerTableBlock;
		this.dims = this.snookerTable ? TableDimensions.snooker() : TableDimensions.STANDARD_CHINESE_EIGHT_BALL;
		this.gameMode = this.snookerTable ? BilliardsGameMode.SNOOKER : BilliardsGameMode.EIGHT_BALL;
		for (int i = 0; i < MAX_SEATS; i++) {
			this.seatKinds[i] = BilliardsMaidStateLogic.SeatKind.OPEN;
			this.boundMaidNames[i] = "";
		}
		this.matchEngine = new BilliardsMatchEngine(this.gameMode, this.matchFormat, this.dims);
	}

	public static BilliardsTableBlockEntity findBoundTable(World world, UUID maidUuid) {
		if (!(world instanceof ServerWorld) || maidUuid == null) {
			return null;
		}
		BilliardsTableBlockEntity series = SERIES_MAIDS.get(maidUuid);
		if (series != null) {
			if (series.world == world && !series.isRemoved() && series.isSeriesActuallyActive()) {
				return series;
			}
			SERIES_MAIDS.remove(maidUuid, series);
		}
		BilliardsTableBlockEntity bound = BOUND_TABLES.get(maidUuid);
		if (bound != null) {
			if (bound.world == world && !bound.isRemoved() && bound.isMaidBoundHere(maidUuid)) {
				return bound;
			}
			BOUND_TABLES.remove(maidUuid, bound);
		}
		return null;
	}

	public static void onWorldUnload(ServerWorld world) {
		if (world == null) {
			return;
		}
		SERIES_MAIDS.entrySet().removeIf(e -> e.getValue() == null || e.getValue().isRemoved() || e.getValue().world == world);
		BOUND_TABLES.entrySet().removeIf(e -> e.getValue() == null || e.getValue().isRemoved() || e.getValue().world == world);
		BilliardsTableCoords.clearWorld(world);
	}

	public static void onServerStopping() {
		SERIES_MAIDS.clear();
		BOUND_TABLES.clear();
		BilliardsTableCoords.clearAll();
	}

	@Override
	public void setWorld(World world) {
		super.setWorld(world);
		if (world != null && !isRemoved()) {
			BilliardsTableCoords.registerTable(world, this);
		}
		if (world instanceof ServerWorld && !isRemoved()) {
			indexBoundMaids();
			if (this.seriesSession != null) {
				indexSeriesMaids();
			}
		}
	}

	private void indexBoundMaids() {
		if (!(this.world instanceof ServerWorld) || isRemoved()) {
			return;
		}
		for (int i = 0; i < MAX_SEATS; i++) {
			UUID bound = this.boundMaidUuids[i];
			if (bound != null) {
				BOUND_TABLES.put(bound, this);
			}
		}
	}

	private void unindexBoundMaids() {
		for (int i = 0; i < MAX_SEATS; i++) {
			UUID bound = this.boundMaidUuids[i];
			if (bound != null) {
				BOUND_TABLES.remove(bound, this);
			}
		}
	}

	public void onTableBroken() {
		if (!(this.world instanceof ServerWorld)) {
			return;
		}
		ServerWorld sw = (ServerWorld) this.world;
		unindexSeriesMaids();
		for (int i = 0; i < MAX_SEATS; i++) {
			UUID bound = this.boundMaidUuids[i];
			if (bound != null) {
				BOUND_TABLES.remove(bound, this);
				BilliardsMaidBridge.tryReleaseMaidMovement(sw, bound);
			}
			if (this.seatKinds[i] == BilliardsMaidStateLogic.SeatKind.MAID && this.seatUuids[i] != null) {
				BilliardsMaidBridge.tryReleaseMaidMovement(sw, this.seatUuids[i]);
			}
			this.boundMaidUuids[i] = null;
			this.boundMaidNames[i] = "";
			this.boundMaidObservedSportsTask[i] = false;
		}
	}

	@Override
	public void markRemoved() {
		super.markRemoved();
		BilliardsTableCoords.unregisterTable(this.world, this);
		// Singleplayer shares static maps across client/server threads; never purge server indices from client unload.
		if (this.world instanceof ServerWorld) {
			unindexSeriesMaids();
			unindexBoundMaids();
		}
	}

	public static void serverTick(World world, BlockPos pos, BlockState state, BilliardsTableBlockEntity be) {
		if (!(world instanceof ServerWorld)) {
			return;
		}
		ServerWorld serverWorld = (ServerWorld) world;
		// Parts carry the table facing on their own state; repair saves once after load.
		if (!be.partFacingsSynced) {
			BilliardsTableBlock.syncPartFacings(world, pos, state);
			be.partFacingsSynced = true;
		}
		if (be.bindingAuditCooldown == 0) be.indexBoundMaids();
		if (be.seriesSession != null) {
			be.indexSeriesMaids();
			if (!world.isChunkLoaded(be.seriesBoard)) {
				return;
			}
			if (ScoreboardMatchRegistry.getLoadedActiveBoard(world, be.seriesBoard, be.seriesSession) == null) {
				be.releaseSeries(be.seriesBoard, be.seriesSession);
			}
		}
		be.auditLoadedMaidBindings(serverWorld);
		// Sitting maids may not tick their work task, so wake assigned players from the table.
		if (be.controlsMaidMovement()) {
			for (int i = 0; i < be.matchFormat.seatCount(); i++) {
				if (be.seatKinds[i] == BilliardsMaidStateLogic.SeatKind.MAID && be.seatUuids[i] != null) {
					BilliardsMaidBridge.tryControlBilliards(serverWorld, be.seatUuids[i], pos);
				}
			}
		}
		if (be.rackAnimTicksRemaining > 0) {
			be.rackAnimTicksRemaining--;
			if (be.rackAnimTicksRemaining == 0) {
				be.markDirtyAndSync();
			}
			return;
		}
		if (!be.shotInProgress) {
			be.tickShotClock(world.getTime());
			return;
		}

		be.impacts.clear();
		be.tickRailHits = 0;
		be.tickMaxRailSpeed = 0.0;
		be.tickPocketHits = 0;
		BilliardsPhysics.step(be.matchEngine.balls(), be.dims, BilliardsPhysics.TABLE_TICK_SECONDS,
				BilliardsPhysics.BALL_RESTITUTION, be.activeRecorder);
		be.shotElapsedSeconds += BilliardsPhysics.TABLE_TICK_SECONDS;

		if (be.impacts.size() > 0) {
			SoundEvent clackSfx = ModSounds.BILLIARDS_BALL_CLACK != null
					? ModSounds.BILLIARDS_BALL_CLACK
					: SoundEvents.BLOCK_STONE_HIT;
			for (int i = 0; i < be.impacts.size(); i++) {
				float vol = be.impacts.volume(i);
				float pitch = BilliardsImpactAudio.pitch(be.impacts.speed(i)) + (world.getRandom().nextFloat() - 0.5F) * 0.04F;
				world.playSound(null, pos, clackSfx, SoundCategory.BLOCKS, vol, pitch);
			}
		}
		if (be.tickRailHits > 0) {
			float rIntensity = (float) Math.max(0.15, Math.min(1.0, be.tickMaxRailSpeed / 6.0));
			SoundEvent cushionSfx = ModSounds.BILLIARDS_CUSHION != null
					? ModSounds.BILLIARDS_CUSHION
					: SoundEvents.BLOCK_WOOL_HIT;
			world.playSound(null, pos, cushionSfx, SoundCategory.BLOCKS,
					0.25F + 0.65F * rIntensity, 0.88F + 0.16F * rIntensity);
		}
		if (be.tickPocketHits > 0) {
			SoundEvent pocketSfx = ModSounds.BILLIARDS_POCKET != null
					? ModSounds.BILLIARDS_POCKET
					: SoundEvents.BLOCK_WOODEN_BUTTON_CLICK_ON;
			world.playSound(null, pos, pocketSfx, SoundCategory.BLOCKS, 0.85F, 0.94F);
		}

		boolean settled = BilliardsPhysics.isTableAtRest(be.matchEngine.balls(), be.dims);
		if (settled || be.shotElapsedSeconds >= BilliardsPhysics.MAX_SIM_SECONDS) {
			BilliardsPhysics.ShotTrace trace = new BilliardsPhysics.ShotTrace(
					be.traceFirstHit,
					be.tracePocketed,
					be.traceAnyRailAfterFirst,
					be.traceObjHitRail,
					be.traceBallCols,
					be.traceRailCols,
					be.shotElapsedSeconds,
					settled, be.traceOffTable);
			BallState cue = be.matchEngine.findBall(BallId.CUE_BALL);
			boolean cueDisplaced = cue != null && cue.isPocketed();
			EightBallRuleEngine.ShotOutcome outcome = be.matchEngine.evaluateShotTrace(trace, be.activeShotSnap);
			if (be.matchEngine.isSnookerMissDecisionPending()) {
				be.pendingTraySnap = be.activeTraySnap != null ? new ArrayList<BallId>(be.activeTraySnap) : new ArrayList<BallId>(be.pocketedTrayOrder);
			} else {
				be.pendingTraySnap = null;
			}
			be.activeTraySnap = null;
			be.pocketedTrayOrder.removeIf(id -> {
				BallState ball = be.matchEngine.findBall(id);
				return ball != null && !ball.isPocketed();
			});
			be.shotInProgress = false;
			be.shotDeadline = 0L;
			be.maidClockSequence = -1;
			be.activeShotSnap = null;
			be.clearTrace();
			if (be.isPractice()) {
				if (cueDisplaced) {
					be.notifyNearby(cue.isPocketed() ? "message.ballsports.billiards.practice.cue_in_hand"
							: "message.ballsports.billiards.practice.cue_returned", false);
				}
				boolean removedObject = !outcome.pocketedBalls().isEmpty() || trace.offTable().stream().anyMatch(BallId::isObjectBall);
				if (removedObject && be.activeObjectBallCount() == 0) {
					be.notifyNearby("message.ballsports.billiards.practice.cleared", false);
				}
			} else {
				be.notifyShotOutcome(world, pos, outcome);
			}
			be.recordBilliardsShotAdvancements(world, outcome);
			be.markDirtyAndSync();
		} else if (be.tickPocketHits > 0) {
			be.markDirtyAndSync();
		} else {
			be.syncOnly();
		}
	}

	public void resetRack() {
		tryResetRack(null);
	}

	public boolean tryResetRack(PlayerEntity initiator) {
		if (this.rackAnimTicksRemaining > 0 || isSeriesActuallyActive()) {
			return false;
		}
		if (isPractice()) {
			rackForSeat(0);
			return true;
		}
		if (this.world instanceof ServerWorld) {
			cleanZombieDynamicSeats((ServerWorld) this.world);
		}
		int breakingSeat = BilliardsMaidStateLogic.chooseBreakingSeatOnRerack(
				this.matchFormat.seatCount(),
				initiator != null ? initiator.getUuid() : null,
				this.seatUuids,
				this.seatKinds,
				this.boundMaidUuids);
		BilliardsMaidStateLogic.preserveMaidSeatsOnRerack(MAX_SEATS, this.seatUuids, this.seatKinds, this.boundMaidUuids);
		if (initiator != null && this.boundMaidUuids[breakingSeat] == null
				&& this.seatKinds[breakingSeat] != BilliardsMaidStateLogic.SeatKind.MAID) {
			this.seatUuids[breakingSeat] = initiator.getUuid();
			this.seatKinds[breakingSeat] = BilliardsMaidStateLogic.SeatKind.PLAYER;
		}
		rackForSeat(breakingSeat);
		return true;
	}

	private void rackForSeat(int breakingSeat) {
		rackForSeat(breakingSeat, isPractice());
	}

	private void rackForSeat(int breakingSeat, boolean practice) {
		this.dismissedMaids.clear();
		this.lastShooterUuid = null;
		this.consecutivePotOwner = null;
		this.consecutivePotShots = 0;
		this.matchEngine = BilliardsMatchEngine.rackFor(this.gameMode, this.matchFormat, this.dims, breakingSeat);
		this.matchEngine.restorePractice(practice, 0);
		this.shotDeadline = 0L;
		this.maidClockSequence = -1;
		this.pocketedTrayOrder.clear();
		this.shotInProgress = false;
		this.activeShotSnap = null;
		this.activeTraySnap = null;
		this.pendingTraySnap = null;
		this.rackAnimTicksRemaining = RACK_ANIM_TICKS;
		this.rackAnimSeq++;
		this.shotSequence++;
		this.humanRackGraceUntilTick = 0L;
		clearTrace();
		markDirtyAndSync();
	}

	public boolean isSeriesLocked() {
		return this.seriesSession != null;
	}

	private boolean isSeriesActuallyActive() {
		if (this.seriesSession == null) {
			return false;
		}
		if (!(this.world instanceof ServerWorld)) {
			return true;
		}
		if (this.seriesBoard == null || !this.world.isChunkLoaded(this.seriesBoard)) {
			return true;
		}
		if (ScoreboardMatchRegistry.getLoadedActiveBoard(this.world, this.seriesBoard, this.seriesSession) == null) {
			releaseSeries(this.seriesBoard, this.seriesSession);
			return false;
		}
		return true;
	}

	public BlockPos getSeriesBoard() {
		return this.seriesBoard;
	}

	@Override
	public boolean acceptsSeriesRule(BilliardsSeries.Rule rule) {
		return rule != null && BilliardsTablePlay.acceptsSeries(isPractice(), this.snookerTable,
				rule == BilliardsSeries.Rule.SNOOKER);
	}

	@Override
	public boolean ownsSeries(BlockPos boardPos, UUID session) {
		return session != null && session.equals(this.seriesSession) && boardPos.equals(this.seriesBoard);
	}

	@Override
	public boolean startSeriesRack(BlockPos boardPos, UUID session, BilliardsSeries.Rule rule,
								   boolean doubles, UUID[] seats, boolean[] maids, int breakingSeat) {
		if (!acceptsSeriesRule(rule) || this.shotInProgress
				|| (isSeriesActuallyActive() && !ownsSeries(boardPos, session)) || this.rackAnimTicksRemaining > 0) {
			return false;
		}
		for (int i = 0; i < (doubles ? 4 : 2); i++) {
			if (seats[i] == null) {
				return false;
			}
			BilliardsTableBlockEntity other = SERIES_MAIDS.get(seats[i]);
			if (maids[i] && other != null && other != this) {
				if (other.world == this.world && !other.isRemoved() && other.isSeriesActuallyActive()) {
					return false;
				}
				SERIES_MAIDS.remove(seats[i], other);
			}
		}
		unindexSeriesMaids();
		this.seriesBoard = boardPos.toImmutable();
		this.seriesSession = session;
		this.gameMode = BilliardsGameMode.byId(rule.ordinal());
		this.matchFormat = doubles ? BilliardsMatchFormat.DOUBLES : BilliardsMatchFormat.SINGLES;
		for (int i = 0; i < MAX_SEATS; i++) {
			this.seatUuids[i] = i < this.matchFormat.seatCount() ? seats[i] : null;
			this.seatKinds[i] = this.seatUuids[i] == null ? BilliardsMaidStateLogic.SeatKind.OPEN
					: maids[i] ? BilliardsMaidStateLogic.SeatKind.MAID : BilliardsMaidStateLogic.SeatKind.PLAYER;
		}
		indexSeriesMaids();
		rackForSeat(breakingSeat);
		return true;
	}

	@Override
	public void releaseSeries(BlockPos boardPos, UUID session) {
		if (ownsSeries(boardPos, session)) {
			unindexSeriesMaids();
			this.seriesBoard = null;
			this.seriesSession = null;
			this.shotDeadline = 0L;
			this.maidClockSequence = -1;
			resetSeatsPreservingBindings();
			markDirtyAndSync();
		}
	}

	private void indexSeriesMaids() {
		for (int i = 0; i < MAX_SEATS; i++) {
			if (this.seatKinds[i] == BilliardsMaidStateLogic.SeatKind.MAID && this.seatUuids[i] != null) {
				SERIES_MAIDS.put(this.seatUuids[i], this);
			}
		}
	}

	private void unindexSeriesMaids() {
		for (UUID seat : this.seatUuids) {
			if (seat != null) {
				SERIES_MAIDS.remove(seat, this);
			}
		}
	}

	private boolean isSeriesPlayable() {
		if (!isSeriesLocked()) {
			return true;
		}
		ScoreboardBlockEntity board = ScoreboardMatchRegistry.getLoadedActiveBoard(this.world, this.seriesBoard, this.seriesSession);
		return board != null && board.getPhase() == ScoreboardBlockEntity.PHASE_PLAYING;
	}

	private void resetSeatsPreservingBindings() {
		for (int i = 0; i < MAX_SEATS; i++) {
			if (this.boundMaidUuids[i] != null) {
				this.seatUuids[i] = this.boundMaidUuids[i];
				this.seatKinds[i] = BilliardsMaidStateLogic.SeatKind.MAID;
			} else {
				this.seatUuids[i] = null;
				this.seatKinds[i] = BilliardsMaidStateLogic.SeatKind.OPEN;
			}
		}
	}

	public boolean submitShot(ShotInput input) {
		if (input == null || this.shotInProgress || this.rackAnimTicksRemaining > 0 || !isSeriesPlayable()
				|| this.matchEngine.isSnookerMissDecisionPending()) {
			return false;
		}
		MatchPhase phase = this.matchEngine.phase();
		if (phase == MatchPhase.FINISHED || phase == MatchPhase.BALL_IN_HAND) {
			return false;
		}
		BallState cue = this.matchEngine.findBall(BallId.CUE_BALL);
		if (cue == null || cue.isPocketed()) {
			return false;
		}
		this.shotDeadline = 0L;
		this.maidClockSequence = -1;
		this.activeTraySnap = new ArrayList<BallId>(this.pocketedTrayOrder);
		this.activeShotSnap = this.matchEngine.beginShot();
		clearTrace();
		BilliardsPhysics.applyShot(cue, input, this.dims);
		this.shotInProgress = true;
		this.shotSequence++;
		markDirtyAndSync();
		return true;
	}

	public boolean submitShot(ShotInput input, Entity shooter) {
		if (isPractice() && !(shooter instanceof PlayerEntity)) {
			return false;
		}
		int activeIdx = this.matchEngine.currentSeatIndex();
		if (shooter instanceof PlayerEntity) {
			if (!canHumanPlay(shooter.getUuid())) {
				((PlayerEntity) shooter).sendMessage(
						Text.translatable("message.ballsports.billiards.not_your_turn").formatted(Formatting.GOLD), false);
				return false;
			}
		}
		boolean wasBreakReady = this.matchEngine.phase() == MatchPhase.BREAK_READY;
		if (!submitShot(input)) {
			return false;
		}
		if (this.world != null && !this.world.isClient) {
			this.lastShooterUuid = (shooter instanceof ServerPlayerEntity) ? shooter.getUuid() : null;
			if (shooter instanceof ServerPlayerEntity) {
				ServerPlayerEntity sp = (ServerPlayerEntity) shooter;
				if (wasBreakReady) {
					io.github.hiroaaaa.ballsports.core.util.BallSportsAdvancements.grant(sp, "billiards_first_pot");
				}
				BallState cueAfter = this.matchEngine.findBall(BallId.CUE_BALL);
				if (cueAfter != null && cueAfter.vy() > 0.0) {
					io.github.hiroaaaa.ballsports.core.util.BallSportsAdvancements.grant(sp, "billiards_trick_shot");
				}
			}
			float eff = (float) input.effectivePower();
			float vol = BilliardsImpactAudio.cueVolume(eff);
			float pitch = 0.94F + 0.12F * eff + (this.world.getRandom().nextFloat() - 0.5F) * 0.04F;
			SoundEvent cueSfx = eff < 0.30F ? ModSounds.BILLIARDS_CUE_SOFT : ModSounds.BILLIARDS_CUE_HIT;
			if (cueSfx == null) {
				cueSfx = SoundEvents.BLOCK_WOOD_HIT;
			}
			this.world.playSound(null, this.pos, cueSfx, SoundCategory.BLOCKS, vol, pitch);
			boolean seatChanged = false;
			if (shooter != null && !isPractice()) {
				boolean isMaid = !(shooter instanceof PlayerEntity);
				BilliardsMaidStateLogic.SeatKind shooterKind = isMaid
						? BilliardsMaidStateLogic.SeatKind.MAID
						: BilliardsMaidStateLogic.SeatKind.PLAYER;
				if (this.seatUuids[activeIdx] == null) {
					this.seatUuids[activeIdx] = shooter.getUuid();
					this.seatKinds[activeIdx] = shooterKind;
					seatChanged = true;
				}
			}
			if (seatChanged) {
				markDirtyAndSync();
			}
		}
		return true;
	}

	public boolean controlsMaidMovement() {
		return !isPractice() && !isRackingInProgress() && isSeriesPlayable() && matchEngine.phase() != MatchPhase.FINISHED;
	}

	public boolean canMaidAct(UUID maidUuid) {
		return canMaidAct(maidUuid, false);
	}

	public boolean canMaidAct(UUID maidUuid, boolean humanNearHoldingCue) {
		if (dismissedMaids.contains(maidUuid) || isPractice() || this.rackAnimTicksRemaining > 0 || !isSeriesPlayable()) {
			return false;
		}
		int seat = this.matchEngine.currentSeatIndex();
		if (this.seatKinds[seat] == BilliardsMaidStateLogic.SeatKind.PLAYER) {
			return false;
		}
		if (isSeriesLocked()) {
			return !this.shotInProgress && this.matchEngine.phase() != MatchPhase.FINISHED
					&& this.seatKinds[seat] == BilliardsMaidStateLogic.SeatKind.MAID
					&& maidUuid != null && maidUuid.equals(this.seatUuids[seat]);
		}
		return BilliardsMaidStateLogic.canMaidClaimSeat(
				this.matchEngine.currentSeatIndex(),
				this.matchEngine.phase(),
				this.shotInProgress,
				maidUuid,
				this.seatUuids,
				this.seatKinds,
				this.boundMaidUuids,
				humanNearHoldingCue);
	}

	public void claimMaidSeat(UUID maidUuid) {
		if (maidUuid == null || isPractice()) {
			return;
		}
		int activeIdx = this.matchEngine.currentSeatIndex();
		if (this.boundMaidUuids[activeIdx] != null && !this.boundMaidUuids[activeIdx].equals(maidUuid)) {
			return;
		}
		for (int i = 0; i < MAX_SEATS; i++) {
			if (i != activeIdx && maidUuid.equals(this.boundMaidUuids[i])) {
				return;
			}
			if (i != activeIdx && maidUuid.equals(this.seatUuids[i])) {
				return;
			}
		}
		if (this.seatUuids[activeIdx] == null) {
			this.seatUuids[activeIdx] = maidUuid;
			this.seatKinds[activeIdx] = BilliardsMaidStateLogic.SeatKind.MAID;
			markDirtyAndSync();
		}
	}

	public void releaseDynamicMaidSeat(UUID maidUuid) {
		if (maidUuid == null || isSeriesLocked()) {
			return;
		}
		boolean changed = false;
		for (int i = 0; i < MAX_SEATS; i++) {
			if (maidUuid.equals(this.boundMaidUuids[i])) {
				continue;
			}
			if (maidUuid.equals(this.seatUuids[i]) && this.seatKinds[i] == BilliardsMaidStateLogic.SeatKind.MAID) {
				this.seatUuids[i] = null;
				this.seatKinds[i] = BilliardsMaidStateLogic.SeatKind.OPEN;
				changed = true;
			}
		}
		if (changed) {
			markDirtyAndSync();
		}
	}

	public void releaseMaidSeat(UUID maidUuid) {
		releaseDynamicMaidSeat(maidUuid);
	}

	public boolean isPlayerSeated(UUID uuid) {
		if (uuid == null) {
			return false;
		}
		for (int i = 0; i < MAX_SEATS; i++) {
			if (uuid.equals(this.seatUuids[i])) {
				return true;
			}
		}
		return false;
	}

	public boolean isMaidSeated(UUID maidUuid) {
		if (isPractice()) {
			return false;
		}
		if (maidUuid == null) {
			return false;
		}
		for (int i = 0; i < this.matchFormat.seatCount(); i++) {
			if (this.seatKinds[i] == BilliardsMaidStateLogic.SeatKind.MAID && maidUuid.equals(this.seatUuids[i])) {
				return true;
			}
		}
		return false;
	}

	public boolean isMaidBoundHere(UUID maidUuid) {
		if (maidUuid == null) {
			return false;
		}
		for (int i = 0; i < MAX_SEATS; i++) {
			if (maidUuid.equals(this.boundMaidUuids[i])) {
				return true;
			}
		}
		return false;
	}

	public BilliardsMaidStateLogic.BindResult tryBindMaidToSeat(int seatIdx, UUID maidUuid, String maidName) {
		if (seatIdx < 0 || seatIdx >= MAX_SEATS || maidUuid == null) {
			return BilliardsMaidStateLogic.BindResult.INVALID_SEAT;
		}
		if (isSeriesActuallyActive()) {
			return BilliardsMaidStateLogic.BindResult.SERIES_LOCKED;
		}
		if (this.world instanceof ServerWorld) {
			BilliardsMaidBridge.MaidBindStatus status = BilliardsMaidBridge.tryCheckMaidStatus((ServerWorld) this.world, maidUuid);
			if (status == BilliardsMaidBridge.MaidBindStatus.INVALID_OR_DEAD) {
				return BilliardsMaidStateLogic.BindResult.MAID_UNAVAILABLE;
			}
			BilliardsTableBlockEntity seriesOther = SERIES_MAIDS.get(maidUuid);
			if (seriesOther != null && seriesOther != this) {
				if (seriesOther.world == this.world && !seriesOther.isRemoved() && seriesOther.isSeriesActuallyActive()) {
					return BilliardsMaidStateLogic.BindResult.OTHER_TABLE_SERIES_LOCKED;
				}
				SERIES_MAIDS.remove(maidUuid, seriesOther);
			}
			BilliardsTableBlockEntity prevBound = BOUND_TABLES.get(maidUuid);
			if (prevBound != null && prevBound != this) {
				if (prevBound.world == this.world && !prevBound.isRemoved()) {
					if (prevBound.isSeriesActuallyActive()) {
						return BilliardsMaidStateLogic.BindResult.OTHER_TABLE_SERIES_LOCKED;
					}
					prevBound.unbindMaidByUuid(maidUuid);
				} else {
					BOUND_TABLES.remove(maidUuid, prevBound);
				}
			}
		}
		this.dismissedMaids.remove(maidUuid);
		UUID displaced = this.boundMaidUuids[seatIdx];
		if (displaced != null && !displaced.equals(maidUuid)) {
			this.dismissedMaids.add(displaced);
			BOUND_TABLES.remove(displaced, this);
			if (this.world instanceof ServerWorld) {
				BilliardsMaidBridge.tryReleaseMaidMovement((ServerWorld) this.world, displaced);
			}
		}
		BilliardsMaidStateLogic.applyBindMaidToSeat(
				MAX_SEATS, seatIdx, maidUuid, this.seatUuids, this.seatKinds, this.boundMaidUuids);
		for (int i = 0; i < MAX_SEATS; i++) {
			if (this.boundMaidUuids[i] == null) {
				this.boundMaidNames[i] = "";
				this.boundMaidObservedSportsTask[i] = false;
			}
		}
		this.boundMaidNames[seatIdx] = maidName != null ? maidName : "";
		this.boundMaidObservedSportsTask[seatIdx] = (this.world instanceof ServerWorld)
				&& BilliardsMaidBridge.tryCheckMaidStatus((ServerWorld) this.world, maidUuid) == BilliardsMaidBridge.MaidBindStatus.VALID;
		if (seatIdx == this.matchEngine.currentSeatIndex()) {
			this.shotDeadline = 0L;
			this.maidClockSequence = -1;
		}
		if (this.world instanceof ServerWorld) {
			BOUND_TABLES.put(maidUuid, this);
		}
		markDirtyAndSync();
		return BilliardsMaidStateLogic.BindResult.SUCCESS;
	}

	public void bindMaidToSeat(int seatIdx, UUID maidUuid, String maidName) {
		tryBindMaidToSeat(seatIdx, maidUuid, maidName);
	}

	public void unbindSeat(int seatIdx) {
		if (seatIdx < 0 || seatIdx >= MAX_SEATS || isSeriesActuallyActive()) {
			return;
		}
		UUID prev = BilliardsMaidStateLogic.applyUnbindSeat(
				MAX_SEATS, seatIdx, this.seatUuids, this.seatKinds, this.boundMaidUuids);
		for (int i = 0; i < MAX_SEATS; i++) {
			if (this.boundMaidUuids[i] == null) {
				this.boundMaidNames[i] = "";
				this.boundMaidObservedSportsTask[i] = false;
			}
		}
		if (prev != null) {
			this.dismissedMaids.add(prev);
			BOUND_TABLES.remove(prev, this);
			if (this.world instanceof ServerWorld) {
				BilliardsMaidBridge.tryReleaseMaidMovement((ServerWorld) this.world, prev);
			}
		}
		markDirtyAndSync();
	}

	private void unbindMaidByUuid(UUID maidUuid) {
		if (maidUuid == null) {
			return;
		}
		boolean changed = BilliardsMaidStateLogic.applyUnbindMaidByUuid(
				MAX_SEATS, maidUuid, this.seatUuids, this.seatKinds, this.boundMaidUuids);
		for (int i = 0; i < MAX_SEATS; i++) {
			if (this.boundMaidUuids[i] == null) {
				this.boundMaidNames[i] = "";
				this.boundMaidObservedSportsTask[i] = false;
			}
		}
		BOUND_TABLES.remove(maidUuid, this);
		if (this.world instanceof ServerWorld) {
			BilliardsMaidBridge.tryReleaseMaidMovement((ServerWorld) this.world, maidUuid);
		}
		if (changed) {
			markDirtyAndSync();
		}
	}

	public boolean repairBoundSeat(UUID maidUuid) {
		if (maidUuid == null || isPractice() || isSeriesActuallyActive() || !isMaidBoundHere(maidUuid)) {
			return false;
		}
		boolean changed = BilliardsMaidStateLogic.repairBoundSeats(
				MAX_SEATS, this.seatUuids, this.seatKinds, this.boundMaidUuids);
		if (changed) {
			markDirtyAndSync();
		}
		return isMaidSeated(maidUuid);
	}

	private boolean cleanZombieDynamicSeats(ServerWorld world) {
		boolean changed = false;
		for (int i = 0; i < MAX_SEATS; i++) {
			if (this.boundMaidUuids[i] != null) {
				continue;
			}
			if (this.seatKinds[i] == BilliardsMaidStateLogic.SeatKind.MAID && this.seatUuids[i] != null) {
				BilliardsMaidBridge.MaidBindStatus status = BilliardsMaidBridge.tryCheckMaidStatus(world, this.seatUuids[i]);
				if (status == BilliardsMaidBridge.MaidBindStatus.INVALID_OR_DEAD
						|| status == BilliardsMaidBridge.MaidBindStatus.WRONG_TASK) {
					this.seatUuids[i] = null;
					this.seatKinds[i] = BilliardsMaidStateLogic.SeatKind.OPEN;
					changed = true;
				}
			}
		}
		return changed;
	}

	private void auditLoadedMaidBindings(ServerWorld world) {
		if (!isPractice() && !isSeriesLocked()
				&& BilliardsMaidStateLogic.repairBoundSeats(MAX_SEATS, this.seatUuids, this.seatKinds, this.boundMaidUuids)) {
			markDirtyAndSync();
		}
		if (this.bindingAuditCooldown > 0) {
			this.bindingAuditCooldown--;
			return;
		}
		this.bindingAuditCooldown = 20 + io.github.hiroaaaa.ballsports.core.util.ServerAiStagger.phaseOffset(this.pos, 5);
		boolean changed = false;
		for (int i = 0; i < MAX_SEATS; i++) {
			UUID bound = this.boundMaidUuids[i];
			if (bound == null) {
				continue;
			}
			BilliardsMaidBridge.MaidBindStatus status = BilliardsMaidBridge.tryCheckMaidStatus(world, bound);
			if (status == BilliardsMaidBridge.MaidBindStatus.UNLOADED) {
				continue;
			}
			if (status == BilliardsMaidBridge.MaidBindStatus.VALID) {
				this.boundMaidObservedSportsTask[i] = true;
				if (this.boundMaidNames[i] == null || this.boundMaidNames[i].isEmpty()) {
					String resolved = BilliardsMaidBridge.tryResolveMaidName(world, bound);
					if (!resolved.isEmpty()) {
						this.boundMaidNames[i] = resolved;
						changed = true;
					}
				}
				continue;
			}
			if ((status == BilliardsMaidBridge.MaidBindStatus.INVALID_OR_DEAD
					|| (status == BilliardsMaidBridge.MaidBindStatus.WRONG_TASK && this.boundMaidObservedSportsTask[i]))
					&& !isSeriesLocked()) {
				BilliardsMaidStateLogic.applyUnbindSeat(MAX_SEATS, i, this.seatUuids, this.seatKinds, this.boundMaidUuids);
				this.boundMaidNames[i] = "";
				this.boundMaidObservedSportsTask[i] = false;
				BOUND_TABLES.remove(bound, this);
				BilliardsMaidBridge.tryReleaseMaidMovement(world, bound);
				changed = true;
			}
		}
		if (!isSeriesLocked()) {
			changed |= cleanZombieDynamicSeats(world);
		}
		if (changed) {
			markDirtyAndSync();
		}
	}

	public boolean canHumanPlay(UUID player) {
		int seat = this.matchEngine.currentSeatIndex();
		return BilliardsTablePlay.canHumanPlay(isPractice(), isSeriesPlayable(),
				this.seatKinds[seat] == BilliardsMaidStateLogic.SeatKind.MAID, this.seatUuids[seat], player);
	}

	public boolean resolveSnookerMissDecision(boolean askReplay, Entity actor) {
		return resolveSnookerMissDecision(askReplay, actor, -1);
	}

	public boolean resolveSnookerMissDecision(boolean askReplay, Entity actor, int expectedShotSequence) {
		if (!this.matchEngine.isSnookerMissDecisionPending() || this.shotInProgress
				|| this.rackAnimTicksRemaining > 0 || !isSeriesPlayable()) {
			return false;
		}
		if (expectedShotSequence >= 0 && expectedShotSequence != this.shotSequence) {
			return false;
		}
		if (actor instanceof PlayerEntity) {
			if (!canHumanPlay(actor.getUuid())) {
				return false;
			}
		} else if (actor != null) {
			int seat = this.matchEngine.currentSeatIndex();
			if (this.seatKinds[seat] == BilliardsMaidStateLogic.SeatKind.PLAYER
					|| (this.seatUuids[seat] != null && !actor.getUuid().equals(this.seatUuids[seat]))) {
				return false;
			}
		}
		boolean ok = this.matchEngine.resolveSnookerMissDecision(askReplay);
		if (!ok) {
			return false;
		}
		if (askReplay && this.pendingTraySnap != null) {
			this.pocketedTrayOrder.clear();
			this.pocketedTrayOrder.addAll(this.pendingTraySnap);
		}
		this.pendingTraySnap = null;
		this.shotSequence++;
		this.shotDeadline = 0L;
		this.maidClockSequence = -1;
		if (this.world instanceof ServerWorld) {
			ServerWorld sw = (ServerWorld) this.world;
			sw.playSound(null, this.pos, SoundEvents.BLOCK_NOTE_BLOCK_CHIME.value(),
					SoundCategory.BLOCKS, 0.35F, askReplay ? 0.92F : 1.18F);
		}
		notifyNearby(askReplay ? "message.ballsports.billiards.snooker.miss_replay"
				: "message.ballsports.billiards.snooker.miss_play", false);
		markDirtyAndSync();
		return true;
	}

	public boolean canHumanPlaceCueBall(UUID player) {
		return !this.shotInProgress && this.rackAnimTicksRemaining == 0
				&& !this.matchEngine.isSnookerMissDecisionPending()
				&& canHumanPlay(player) && this.matchEngine.canPlaceCueBall();
	}

	public void placeCueBallForPlayer(double x, double z, UUID player) {
		if (!canHumanPlaceCueBall(player) || !this.matchEngine.placeCueBall(x, z)) {
			return;
		}
		int seat = this.matchEngine.currentSeatIndex();
		if (isPractice()) {
			this.shotSequence++;
		} else if (this.seatUuids[seat] == null) {
			this.seatUuids[seat] = player;
			this.seatKinds[seat] = BilliardsMaidStateLogic.SeatKind.PLAYER;
		}
		markDirtyAndSync();
	}

	public boolean nudgeCueBall(int dx, int dz, long tick) {
		if (this.shotInProgress || isRackingInProgress()
				|| this.matchEngine.isSnookerMissDecisionPending()
				|| tick == this.lastCueNudgeTick || !this.matchEngine.nudgeCueBall(dx, dz)) {
			return false;
		}
		this.lastCueNudgeTick = tick;
		if (isPractice()) {
			this.shotSequence++;
		}
		markDirtyAndSync();
		return true;
	}

	public boolean placeCueBall(double x, double z) {
		if (this.shotInProgress || this.rackAnimTicksRemaining > 0 || this.matchEngine.isSnookerMissDecisionPending()) {
			return false;
		}
		boolean ok = this.matchEngine.placeCueBall(x, z);
		if (ok) {
			markDirtyAndSync();
		}
		return ok;
	}

	public boolean isSnookerTable() {
		return this.snookerTable;
	}

	public BilliardsGameMode getGameMode() {
		return this.gameMode;
	}

	public void setGameMode(BilliardsGameMode mode, PlayerEntity initiator) {
		if (isSeriesLocked() || (!isPractice() && this.shotInProgress) || mode == null
				|| (!isPractice() && (this.snookerTable || mode == BilliardsGameMode.SNOOKER))) {
			return;
		}
		if (this.gameMode == mode) {
			return;
		}
		this.gameMode = mode;
		if (isRackingInProgress() || isPractice()) {
			rackForSeat(isPractice() ? 0 : this.matchEngine.currentSeatIndex());
		} else {
			tryResetRack(initiator);
		}
	}

	public boolean isPractice() {
		return this.matchEngine.isPractice();
	}

	public void setPractice(boolean enabled, PlayerEntity initiator) {
		if (isSeriesLocked() || this.shotInProgress || enabled == isPractice()) {
			return;
		}
		if (!enabled) {
			this.gameMode = this.snookerTable ? BilliardsGameMode.SNOOKER
					: this.gameMode == BilliardsGameMode.SNOOKER ? BilliardsGameMode.EIGHT_BALL : this.gameMode;
		}
		resetSeatsPreservingBindings();
		rackForSeat(0, enabled);
		if (initiator != null) {
			initiator.sendMessage(Text.translatable(enabled
					? "message.ballsports.billiards.practice.enabled" : "message.ballsports.billiards.practice.disabled"), false);
		}
	}

	public int getShotClockSeconds() {
		return this.shotClockSeconds;
	}

	public void setShotClockSeconds(int seconds) {
		if (isSeriesLocked() || isPractice() || (seconds != 0 && seconds != 15 && seconds != 30 && seconds != 45 && seconds != 60)) {
			return;
		}
		this.shotClockSeconds = seconds;
		this.shotDeadline = 0L;
		this.maidClockSequence = -1;
		markDirtyAndSync();
	}

	public boolean isParticipantOrVacant(UUID playerUuid) {
		if (playerUuid == null) {
			return false;
		}
		boolean anyHuman = false;
		for (int i = 0; i < MAX_SEATS; i++) {
			if (this.seatKinds[i] == BilliardsMaidStateLogic.SeatKind.PLAYER && this.seatUuids[i] != null) {
				anyHuman = true;
				if (playerUuid.equals(this.seatUuids[i])) {
					return true;
				}
			}
		}
		return !anyHuman;
	}

	public void startStandaloneShotClock() {
		if (!isPractice() && !isSeriesLocked() && this.shotClockSeconds > 0 && this.shotDeadline == 0L
				&& this.world instanceof ServerWorld && this.matchEngine.phase() != MatchPhase.FINISHED) {
			this.shotDeadline = this.world.getTime() + 20L * this.shotClockSeconds;
			markDirtyAndSync();
		}
	}

	public int getShotSecondsRemaining() {
		if (this.world == null || isPractice() || this.shotDeadline == 0L) {
			return -1;
		}
		return (int) Math.max(0L, (this.shotDeadline - this.world.getTime() + 19L) / 20L);
	}

	private boolean hasOccupiedSeat() {
		for (UUID seat : this.seatUuids) {
			if (seat != null) {
				return true;
			}
		}
		return false;
	}

	private boolean isActiveSeatMaid() {
		int idx = this.matchEngine.currentSeatIndex();
		return this.seatKinds[idx] == BilliardsMaidStateLogic.SeatKind.MAID
				|| this.boundMaidUuids[idx] != null;
	}

	private void tickShotClock(long tick) {
		int limit = BilliardsTablePlay.shotLimit(isPractice(), isSeriesLocked(), this.shotClockSeconds);
		if (limit == 0 || this.matchEngine.phase() == MatchPhase.FINISHED || !isSeriesPlayable()
				|| (this.shotDeadline == 0L && !isSeriesLocked() && !hasOccupiedSeat())) {
			if (this.shotDeadline != 0L || this.maidClockSequence != -1) {
				this.shotDeadline = 0L;
				this.maidClockSequence = -1;
				markDirtyAndSync();
			}
			return;
		}
		if (this.shotDeadline == 0L) {
			boolean maidTurn = isActiveSeatMaid();
			this.shotDeadline = tick + BilliardsTablePlay.turnDurationTicks(
					limit, maidTurn, BilliardsMaidStateLogic.MAX_TURN_TICKS);
			this.maidClockSequence = maidTurn ? this.shotSequence : -1;
			markDirtyAndSync();
		} else if (BilliardsTablePlay.isClockExpired(tick, this.shotDeadline)) {
			if (this.matchEngine.isSnookerMissDecisionPending()) {
				resolveSnookerMissDecision(false, null);
			} else if (this.matchEngine.expireTurn()) {
				this.shotSequence++;
				boolean maidTurn = isActiveSeatMaid();
				this.shotDeadline = tick + BilliardsTablePlay.turnDurationTicks(
						limit, maidTurn, BilliardsMaidStateLogic.MAX_TURN_TICKS);
				this.maidClockSequence = maidTurn ? this.shotSequence : -1;
				notifyNearby("message.ballsports.billiards.shot_timeout", false);
				markDirtyAndSync();
			}
		}
	}

	public void reserveMaidTurnTime() {
		if (this.shotDeadline == 0 || this.maidClockSequence == this.shotSequence) return;
		this.maidClockSequence = this.shotSequence;
		long minimum = this.world.getTime() + BilliardsMaidStateLogic.MAX_TURN_TICKS;
		if (this.shotDeadline < minimum) {
			this.shotDeadline = minimum;
			markDirtyAndSync();
		}
	}

	/** An unusable board must not keep a maid's seat forever, even with the shot clock disabled. */
	public void expireBlockedMaidTurn(UUID maidUuid) {
		if (this.world != null && !this.world.isClient && isMaidSeated(maidUuid)
				&& canMaidAct(maidUuid) && this.matchEngine.expireTurn()) {
			this.shotSequence++;
			this.shotDeadline = 0L;
			this.maidClockSequence = -1;
			notifyNearby("message.ballsports.billiards.shot_timeout", false);
			markDirtyAndSync();
		}
	}

	public BilliardsMatchFormat getMatchFormat() {
		return this.matchFormat;
	}

	public void setMatchFormat(BilliardsMatchFormat format) {
		if (isSeriesLocked() || isPractice()) {
			return;
		}
		if (format == null || this.matchFormat == format) {
			return;
		}
		this.matchFormat = format;
		this.matchEngine.setFormat(format);
		markDirtyAndSync();
	}

	public TableDimensions getDimensions() {
		return this.dims;
	}

	public BilliardsMatchEngine getMatchEngine() {
		return this.matchEngine;
	}

	public EightBallRuleEngine getRuleEngine() {
		EightBallRuleEngine eight = this.matchEngine.asEightBallOrNull();
		if (eight != null) {
			return eight;
		}
		return new EightBallRuleEngine(
				this.dims,
				this.matchEngine.balls(),
				this.matchEngine.currentTeam(),
				BallGroup.OPEN,
				BallGroup.OPEN,
				this.matchEngine.phase());
	}

	public List<BallState> getBalls() {
		return this.matchEngine.balls();
	}

	public List<BallId> getPocketedTrayOrder() {
		return trayView;
	}

	public int activeBallCount() {
		int count = 0;
		List<BallState> balls = this.matchEngine.balls();
		for (int i = 0; i < balls.size(); i++) {
			if (!balls.get(i).isPocketed()) {
				count++;
			}
		}
		return count;
	}

	public int activeObjectBallCount() {
		BallState cue = this.matchEngine.findBall(BallId.CUE_BALL);
		return activeBallCount() - (cue != null && !cue.isPocketed() ? 1 : 0);
	}

	public boolean isShotInProgress() {
		return this.shotInProgress;
	}

	public boolean isRackingInProgress() {
		return this.rackAnimTicksRemaining > 0;
	}

	public int getRackAnimTicks() {
		return this.rackAnimTicksRemaining;
	}

	public int getShotSequence() {
		return this.shotSequence;
	}

	public int getRackAnimSeq() {
		return this.rackAnimSeq;
	}

	public boolean isWithinHumanRackGrace(long worldTime) {
		return worldTime > 0L && worldTime < this.humanRackGraceUntilTick;
	}

	public int getMaidDifficulty() {
		return this.maidDifficulty;
	}

	public void setMaidDifficulty(int diff) {
		int clamped = diff == -1 ? -1 : BilliardsMaidStateLogic.clampMaidDifficulty(diff);
		if (this.maidDifficulty != clamped) {
			this.maidDifficulty = clamped;
			markDirtyAndSync();
		}
	}

	public BilliardsMaidStateLogic.SeatKind getSeatKind(int seatIdx) {
		int idx = clampIdx(seatIdx, MAX_SEATS);
		return this.seatKinds[idx];
	}

	public BilliardsMaidStateLogic.SeatKind getSeatKind(PlayerSeat seat) {
		int idx = this.matchEngine.turnTracker().activeSeatIndex(seat);
		return getSeatKind(idx);
	}

	public UUID getBoundMaidUuid(int seatIdx) {
		int idx = clampIdx(seatIdx, MAX_SEATS);
		return this.boundMaidUuids[idx];
	}

	public String getBoundMaidName(int seatIdx) {
		int idx = clampIdx(seatIdx, MAX_SEATS);
		return this.boundMaidNames[idx];
	}

	public Text seatText(int seatIdx) {
		int idx = clampIdx(seatIdx, MAX_SEATS);
		String key = BilliardsMaidStateLogic.seatLabelKey(this.matchFormat, idx, this.seatKinds[idx]);
		String boundName = this.boundMaidNames[idx];
		if (this.seatKinds[idx] == BilliardsMaidStateLogic.SeatKind.MAID && boundName != null && !boundName.isEmpty()) {
			return Text.translatable(key).append(" (" + boundName + ")");
		}
		return Text.translatable(key);
	}

	public Text seatText(PlayerSeat team) {
		if (this.matchFormat == BilliardsMatchFormat.DOUBLES) {
			return Text.translatable(team == PlayerSeat.PLAYER_TWO
					? "message.ballsports.billiards.team.b"
					: "message.ballsports.billiards.team.a");
		}
		return seatText(team == PlayerSeat.PLAYER_TWO ? 1 : 0);
	}

	public Text activeShooterText() {
		return seatText(this.matchEngine.currentSeatIndex());
	}

	public Direction getFacing() {
		BlockState state = getCachedState();
		if (state != null && state.contains(BilliardsTableBlock.FACING)) {
			return state.get(BilliardsTableBlock.FACING);
		}
		return Direction.EAST;
	}

	private void notifyNearby(String key, boolean overlay) {
		sendNearby(Text.translatable(key), overlay);
	}

	private void sendNearby(Text notice, boolean overlay) {
		if (this.world instanceof ServerWorld) {
			for (ServerPlayerEntity player : ((ServerWorld) this.world).getPlayers()) {
				if (player.squaredDistanceTo(this.pos.getX() + 0.5, this.pos.getY() + 0.5, this.pos.getZ() + 0.5) <= 120.0) {
					player.sendMessage(notice, overlay);
				}
			}
		}
	}

	private void notifyShotOutcome(World world, BlockPos pos, EightBallRuleEngine.ShotOutcome outcome) {
		if (!(world instanceof ServerWorld) || outcome == null) {
			return;
		}
		ServerWorld sw = (ServerWorld) world;
		if (outcome.winner() != null || outcome.isFoul() || outcome.turnContinues()) {
			PlayerSeat favored = outcome.winner() != null ? outcome.winner() : this.matchEngine.currentTeam();
			int first = favored == PlayerSeat.PLAYER_ONE ? 0 : 1;
			java.util.List<UUID> humanPlayers = new java.util.ArrayList<UUID>();
			for (int i = 0; i < seatUuids.length; i++) {
				if (seatKinds[i] == BilliardsMaidStateLogic.SeatKind.PLAYER && seatUuids[i] != null) {
					humanPlayers.add(seatUuids[i]);
				}
			}
			MaidSpeech.result(sw, pos, MaidVoiceRules.Game.BILLIARDS,
					java.util.Arrays.asList(seatUuids[first], seatUuids[first + 2]),
					java.util.Arrays.asList(seatUuids[1 - first], seatUuids[3 - first]), outcome.winner() != null,
					humanPlayers);
		}
		Text notice;
		if (outcome.winner() != null) {
			if (isSeriesLocked()) {
				ScoreboardMatchRegistry.notifyBilliardsRackWon(sw, this.seriesBoard, pos, this.seriesSession,
						outcome.winner() == PlayerSeat.PLAYER_ONE ? 0 : 1);
				return;
			}
			grantStandaloneWinAdvancements(sw, outcome.winner());
			String winKey = this.gameMode == BilliardsGameMode.SNOOKER
					? "message.ballsports.billiards.snooker.win"
					: (this.gameMode == BilliardsGameMode.NINE_BALL
					? "message.ballsports.billiards.nine_ball.win"
					: "message.ballsports.billiards.win");
			notice = this.gameMode == BilliardsGameMode.SNOOKER
					? Text.translatable(winKey, this.seatText(outcome.winner()),
							this.matchEngine.teamAScore(), this.matchEngine.teamBScore())
							.formatted(Formatting.GOLD, Formatting.BOLD)
					: Text.translatable(winKey, this.seatText(outcome.winner()))
							.formatted(Formatting.GOLD, Formatting.BOLD);
		} else if (outcome.isFoul()) {
			if (this.gameMode == BilliardsGameMode.SNOOKER) {
				if (this.matchEngine.isSnookerMissDecisionPending()) {
					notice = Text.translatable("message.ballsports.billiards.snooker.foul_miss",
							this.matchEngine.lastSnookerFoulPenalty(),
							this.activeShooterText()).formatted(Formatting.GOLD);
				} else {
					notice = Text.translatable(outcome.foulType() == EightBallRuleEngine.FoulType.BALL_OFF_TABLE
							? "message.ballsports.billiards.snooker.off_table" : "message.ballsports.billiards.snooker.foul",
							this.matchEngine.lastSnookerFoulPenalty(),
							this.activeShooterText()).formatted(Formatting.RED);
				}
			} else {
				notice = Text.translatable(foulTranslationKey(outcome.foulType()),
						this.activeShooterText()).formatted(Formatting.RED);
			}
		} else if (outcome.groupsAssignedNow()) {
			notice = Text.translatable("message.ballsports.billiards.groups_assigned",
					groupText(this.matchEngine.eightBallGroupOf(PlayerSeat.PLAYER_ONE)),
					groupText(this.matchEngine.eightBallGroupOf(PlayerSeat.PLAYER_TWO))).formatted(Formatting.AQUA);
		} else if (outcome.turnContinues()) {
			if (this.gameMode == BilliardsGameMode.SNOOKER) {
				notice = Text.translatable("message.ballsports.billiards.snooker.score",
						this.matchEngine.lastSnookerPointsScored(),
						this.activeShooterText()).formatted(Formatting.GREEN);
			} else {
				notice = Text.translatable("message.ballsports.billiards.turn_continue",
						this.activeShooterText()).formatted(Formatting.GREEN);
			}
		} else {
			notice = Text.translatable("message.ballsports.billiards.turn_switch",
					this.activeShooterText()).formatted(Formatting.YELLOW);
		}
		sendNearby(notice, false);
	}

	private void recordBilliardsShotAdvancements(World world, EightBallRuleEngine.ShotOutcome outcome) {
		if (!(world instanceof ServerWorld) || outcome == null) {
			return;
		}
		boolean legalPot = !outcome.isFoul() && !outcome.pocketedBalls().isEmpty();
		if (this.lastShooterUuid != null && legalPot) {
			if (!this.lastShooterUuid.equals(this.consecutivePotOwner)) {
				this.consecutivePotOwner = this.lastShooterUuid;
				this.consecutivePotShots = 1;
			} else {
				this.consecutivePotShots++;
			}
			ServerWorld sw = (ServerWorld) world;
			ServerPlayerEntity shooter = sw.getServer() == null ? null
					: sw.getServer().getPlayerManager().getPlayer(this.lastShooterUuid);
			if (shooter != null) {
				io.github.hiroaaaa.ballsports.core.util.BallSportsAdvancements.grant(shooter, "billiards_first_pot");
				if (this.consecutivePotShots >= 2) {
					io.github.hiroaaaa.ballsports.core.util.BallSportsAdvancements.grant(shooter, "billiards_trick_shot");
				}
			}
		} else {
			this.consecutivePotOwner = null;
			this.consecutivePotShots = 0;
		}
		this.lastShooterUuid = null;
	}

	private void grantStandaloneWinAdvancements(ServerWorld sw, PlayerSeat winner) {
		if (sw.getServer() == null) {
			return;
		}
		int first = winner == PlayerSeat.PLAYER_ONE ? 0 : 1;
		grantBilliardsSeat(sw, first, "billiards_win");
		grantBilliardsSeat(sw, first + 2, "billiards_win");
		boolean hasMaid = false;
		for (int i = 0; i < MAX_SEATS; i++) {
			if (this.seatUuids[i] != null && BilliardsMaidBridge.tryIsMaid(sw.getEntity(this.seatUuids[i]))) {
				hasMaid = true;
				break;
			}
		}
		if (hasMaid) {
			for (int i = 0; i < MAX_SEATS; i++) {
				grantBilliardsSeat(sw, i, "maid_sparring");
			}
		}
	}

	private void grantBilliardsSeat(ServerWorld sw, int seat, String advId) {
		if (seat < 0 || seat >= MAX_SEATS || this.seatUuids[seat] == null || sw.getServer() == null) {
			return;
		}
		ServerPlayerEntity player = sw.getServer().getPlayerManager().getPlayer(this.seatUuids[seat]);
		if (player != null) {
			io.github.hiroaaaa.ballsports.core.util.BallSportsAdvancements.grant(player, advId);
		}
	}

	private static Text groupText(BallGroup group) {
		if (group == BallGroup.SOLIDS) {
			return Text.translatable("hud.ballsports.billiards.group.solids");
		}
		if (group == BallGroup.STRIPES) {
			return Text.translatable("hud.ballsports.billiards.group.stripes");
		}
		return Text.translatable("hud.ballsports.billiards.group.open");
	}

	private static String foulTranslationKey(EightBallRuleEngine.FoulType foul) {
		if (foul == null) {
			return "message.ballsports.billiards.foul.scratch";
		}
		switch (foul) {
			case BALL_OFF_TABLE:
				return "message.ballsports.billiards.foul.off_table";
			case NO_BALL_HIT:
				return "message.ballsports.billiards.foul.no_hit";
			case WRONG_FIRST_CONTACT:
				return "message.ballsports.billiards.foul.wrong_first";
			case NO_RAIL_OR_POCKET:
				return "message.ballsports.billiards.foul.no_rail";
			case ILLEGAL_BREAK:
				return "message.ballsports.billiards.foul.illegal_break";
			case EARLY_EIGHT_BALL:
				return "message.ballsports.billiards.foul.early_eight";
			case SCRATCH_CUE_BALL:
			default:
				return "message.ballsports.billiards.foul.scratch";
		}
	}

	private void clearTrace() {
		this.shotElapsedSeconds = 0.0;
		this.traceFirstHit = null;
		this.tracePocketed.clear();
		this.traceOffTable.clear();
		this.traceAnyRailAfterFirst = false;
		this.traceObjHitRail.clear();
		this.traceBallCols = 0;
		this.traceRailCols = 0;
	}

	public void syncOnly() {
		if (this.world != null && !this.world.isClient) {
			io.github.hiroaaaa.ballsports.core.BlockEntitySync.send(this);
		}
	}

	public void markDirtyAndSync() {
		markDirty();
		if (this.world != null && !this.world.isClient) {
			io.github.hiroaaaa.ballsports.core.BlockEntitySync.send(this);
		}
	}

	@Override
	public Packet<ClientPlayPacketListener> toUpdatePacket() {
		return BlockEntityUpdateS2CPacket.create(this, be -> ((BilliardsTableBlockEntity) be).createSyncNbt());
	}

	@Override
	public NbtCompound toInitialChunkDataNbt() {
		return createSyncNbt();
	}

	/** Forge 1.20.1 IForgeBlockEntity#getRenderBoundingBox：覆盖 5x3 与 7x5 斯诺克球台及全部球体。 */
	public Box getRenderBoundingBox() {
		return BlockEntityRenderBounds.billiardsTable(this.getPos());
	}

	public NbtCompound createSyncNbt() {
		NbtCompound nbt = new NbtCompound();
		writeSharedNbt(nbt, true);
		return nbt;
	}

	@Override
	protected void writeNbt(NbtCompound nbt) {
		super.writeNbt(nbt);
		writeSharedNbt(nbt, false);
	}

	@Override
	public void readNbt(NbtCompound nbt) {
		super.readNbt(nbt);
		readSharedNbt(nbt);
	}

	private void writeSharedNbt(NbtCompound nbt, boolean forClientSync) {
		nbt.putBoolean("IsSnookerTable", this.snookerTable);
		nbt.putInt("GameMode", this.gameMode.id);
		nbt.putInt("MatchFormat", this.matchFormat.id);
		DoublesTurnTracker tt = this.matchEngine.turnTracker();
		nbt.putInt("TeamASub", tt.teamASubIndex());
		nbt.putInt("TeamBSub", tt.teamBSubIndex());

		nbt.putInt("Shooter", this.matchEngine.currentTeam().ordinal());
		nbt.putInt("P1Group", this.matchEngine.eightBallGroupOf(PlayerSeat.PLAYER_ONE).ordinal());
		nbt.putInt("P2Group", this.matchEngine.eightBallGroupOf(PlayerSeat.PLAYER_TWO).ordinal());
		nbt.putInt("Phase", this.matchEngine.phase().ordinal());
		PlayerSeat winner = this.matchEngine.winner();
		nbt.putInt("Winner", winner != null ? winner.ordinal() : -1);
		nbt.putInt("ScoreA", this.matchEngine.teamAScore());
		nbt.putInt("ScoreB", this.matchEngine.teamBScore());
		nbt.putInt("SnookerPhase", this.matchEngine.snookerTargetPhase().ordinal());
		nbt.putInt("SnookerClearIdx", this.matchEngine.snookerClearanceIndex());
		nbt.putBoolean("SnookerMissPending", this.matchEngine.isSnookerMissDecisionPending());
		nbt.putInt("SnookerMissCount", this.matchEngine.consecutiveSnookerMisses());
		nbt.putInt("SnookerMissPenalty", this.matchEngine.pendingSnookerMissPenalty());
		if (!forClientSync && this.matchEngine.isSnookerMissDecisionPending()
				&& this.matchEngine.pendingSnookerMissSnapshot() != null) {
			BilliardsMatchEngine.SnookerMissSnapshot snap = this.matchEngine.pendingSnookerMissSnapshot();
			NbtCompound ms = new NbtCompound();
			ms.putInt("Phase", snap.phaseBefore().ordinal());
			ms.putInt("TargetPhase", snap.targetPhaseBefore().ordinal());
			ms.putInt("ClearIdx", snap.clearanceIdxBefore());
			ms.putInt("Shooter", snap.shooterTeamBefore().ordinal());
			ms.putInt("TeamASub", snap.teamASubBefore());
			ms.putInt("TeamBSub", snap.teamBSubBefore());
			ms.putBoolean("CueRepo", snap.cueRepositionOpenBefore());
			ms.putInt("Penalty", snap.penaltyAwarded());
			if (this.pendingTraySnap != null) {
				int[] pTray = new int[this.pendingTraySnap.size()];
				for (int i = 0; i < this.pendingTraySnap.size(); i++) {
					pTray[i] = this.pendingTraySnap.get(i).number;
				}
				ms.putIntArray("Tray", pTray);
			}
			NbtList mBalls = new NbtList();
			List<BallState> sBalls = snap.copyBalls();
			for (int i = 0; i < sBalls.size(); i++) {
				mBalls.add(writeBallNbt(sBalls.get(i)));
			}
			ms.put("Balls", mBalls);
			nbt.put("SnookerMissSnap", ms);
		}
		nbt.putBoolean("ShotInProgress", this.shotInProgress);
		if (this.shotInProgress) {
			if (!this.traceOffTable.isEmpty()) {
				nbt.putIntArray("OffTable", this.traceOffTable.stream().mapToInt(id -> id.number).toArray());
			}
			if (!forClientSync) {
				nbt.putInt("TraceFirstHit", this.traceFirstHit != null ? this.traceFirstHit.number : -1);
				nbt.putIntArray("TracePocketed", this.tracePocketed.stream().mapToInt(id -> id.number).toArray());
				nbt.putBoolean("TraceAnyRail", this.traceAnyRailAfterFirst);
				nbt.putIntArray("TraceObjRail", this.traceObjHitRail.stream().mapToInt(id -> id.number).toArray());
				nbt.putInt("TraceBallCols", this.traceBallCols);
				nbt.putInt("TraceRailCols", this.traceRailCols);
				nbt.putDouble("ShotElapsed", this.shotElapsedSeconds);
				if (this.activeShotSnap != null) {
					NbtCompound ps = new NbtCompound();
					ps.putBoolean("WasOnEight", this.activeShotSnap.wasOnEightBefore());
					ps.putInt("NineLowest", this.activeShotSnap.nineLowestBefore() != null ? this.activeShotSnap.nineLowestBefore().number : -1);
					ps.putInt("SnookerPhase", this.activeShotSnap.snookerPhaseBefore() != null ? this.activeShotSnap.snookerPhaseBefore().ordinal() : 0);
					ps.putInt("SnookerClear", this.activeShotSnap.snookerClearanceBefore());
					ps.putInt("Shooter", this.activeShotSnap.shooterTeamBefore() != null ? this.activeShotSnap.shooterTeamBefore().ordinal() : 0);
					ps.putInt("MatchPhase", this.activeShotSnap.snookerMatchPhaseBefore() != null ? this.activeShotSnap.snookerMatchPhaseBefore().ordinal() : 0);
					ps.putInt("TeamASub", this.activeShotSnap.teamASubBefore());
					ps.putInt("TeamBSub", this.activeShotSnap.teamBSubBefore());
					ps.putBoolean("CueRepo", this.activeShotSnap.cueRepositionOpenBefore());
					ps.putInt("ScoreA", this.activeShotSnap.scoreABefore());
					ps.putInt("ScoreB", this.activeShotSnap.scoreBBefore());
					ps.putInt("MaxPts", this.activeShotSnap.maxPointsBefore());
					List<BallState> sb = this.activeShotSnap.snookerBallsBefore();
					if (sb != null) {
						NbtList sbList = new NbtList();
						for (int i = 0; i < sb.size(); i++) {
							sbList.add(writeBallNbt(sb.get(i)));
						}
						ps.put("SnookerBalls", sbList);
					}
					nbt.put("ActiveShotSnap", ps);
				}
			}
		}
		nbt.putBoolean("CueRepositionOpen", this.matchEngine.isCueRepositionOpen());
		nbt.putBoolean("Practice", isPractice());
		nbt.putInt("PracticeStreak", this.matchEngine.practiceStreak());
		nbt.putInt("ShotClockSeconds", this.shotClockSeconds);
		nbt.putLong("ShotDeadline", forClientSync ? this.shotDeadline : 0L);

		for (int i = 0; i < MAX_SEATS; i++) {
			nbt.putInt("Seat" + i + "Kind", this.seatKinds[i].ordinal());
			if (this.seatUuids[i] != null) {
				nbt.putUuid("Seat" + i + "Uuid", this.seatUuids[i]);
			}
			if (this.boundMaidUuids[i] != null) {
				nbt.putUuid("Bound" + i + "Uuid", this.boundMaidUuids[i]);
			}
			if (this.boundMaidNames[i] != null && !this.boundMaidNames[i].isEmpty()) {
				nbt.putString("Bound" + i + "Name", this.boundMaidNames[i]);
			}
		}

		nbt.putInt("RackAnimTicks", forClientSync ? this.rackAnimTicksRemaining : 0);
		nbt.putInt("ShotSequence", this.shotSequence);
		nbt.putInt("RackAnimSeq", this.rackAnimSeq);
		if (this.seriesSession != null && this.seriesBoard != null) {
			nbt.putUuid("SeriesSession", this.seriesSession);
			nbt.putLong("SeriesBoard", this.seriesBoard.asLong());
		}
		nbt.putInt("MaidDifficulty", this.maidDifficulty);
		nbt.putBoolean("MaidDifficultyOverride", this.maidDifficulty >= 0);

		int[] trayNums = new int[this.pocketedTrayOrder.size()];
		for (int i = 0; i < this.pocketedTrayOrder.size(); i++) {
			trayNums[i] = this.pocketedTrayOrder.get(i).number;
		}
		nbt.putIntArray("TrayOrder", trayNums);

		NbtList list = new NbtList();
		List<BallState> balls = this.matchEngine.balls();
		for (int i = 0; i < balls.size(); i++) {
			list.add(writeBallNbt(balls.get(i)));
		}
		nbt.put("Balls", list);
	}

	private static NbtCompound writeBallNbt(BallState b) {
		NbtCompound entry = new NbtCompound();
		entry.putInt("id", b.id().number);
		entry.putDouble("x", b.x());
		entry.putDouble("z", b.z());
		entry.putDouble("vx", b.vx());
		entry.putDouble("y", b.y());
		entry.putDouble("vy", b.vy());
		entry.putDouble("vz", b.vz());
		entry.putDouble("st", b.spinTop());
		entry.putDouble("ss", b.spinSide());
		entry.putDouble("sdx", b.spinDirX());
		entry.putDouble("sdz", b.spinDirZ());
		entry.putFloat("qx", (float) b.rotationX());
		entry.putFloat("qy", (float) b.rotationY());
		entry.putFloat("qz", (float) b.rotationZ());
		entry.putFloat("qw", (float) b.rotationW());
		entry.putBoolean("p", b.isPocketed());
		entry.putInt("pid", b.pocketId());
		return entry;
	}

	private void readSharedNbt(NbtCompound nbt) {
		if (!nbt.contains("Balls", NbtElement.LIST_TYPE)) {
			return;
		}
		if (nbt.contains("IsSnookerTable")) {
			this.snookerTable = nbt.getBoolean("IsSnookerTable");
		}
		BilliardsGameMode loadedMode = nbt.contains("GameMode", NbtElement.INT_TYPE)
				? BilliardsGameMode.byId(nbt.getInt("GameMode"))
				: (this.snookerTable ? BilliardsGameMode.SNOOKER : BilliardsGameMode.EIGHT_BALL);
		boolean practice = nbt.getBoolean("Practice") && !nbt.containsUuid("SeriesSession");
		if (this.snookerTable && !practice) {
			loadedMode = BilliardsGameMode.SNOOKER;
		}
		this.gameMode = loadedMode;
		this.dims = this.snookerTable ? TableDimensions.snooker()
				: TableDimensions.STANDARD_CHINESE_EIGHT_BALL;
		this.matchFormat = nbt.contains("MatchFormat", NbtElement.INT_TYPE)
				? BilliardsMatchFormat.byId(nbt.getInt("MatchFormat"))
				: BilliardsMatchFormat.SINGLES;

		NbtList list = nbt.getList("Balls", NbtElement.COMPOUND_TYPE);
		List<BallState> loaded = new ArrayList<BallState>(list.size());
		for (int i = 0; i < list.size(); i++) {
			NbtCompound entry = list.getCompound(i);
			BallId id = BallId.byNumber(entry.getInt("id"));
			BallState b = new BallState(id, entry.getDouble("x"), entry.getDouble("z"));
			b.setVelocity(entry.getDouble("vx"), entry.getDouble("vz"));
			b.setVerticalMotion(entry.getDouble("y"), entry.getDouble("vy"));
			b.setSpinDirection(entry.getDouble("sdx"), entry.getDouble("sdz"));
			b.setSpinTop(entry.getDouble("st"));
			b.setSpinSide(entry.getDouble("ss"));
			b.setRotation(entry.getFloat("qx"), entry.getFloat("qy"), entry.getFloat("qz"), entry.getFloat("qw"));
			if (entry.getBoolean("p")) {
				b.markPocketed(entry.getInt("pid"));
			}
			loaded.add(b);
		}
		if (loaded.size() < 10) {
			return;
		}

		PlayerSeat[] seats = PlayerSeat.values();
		BallGroup[] groups = BallGroup.values();
		MatchPhase[] phases = MatchPhase.values();
		SnookerTargetPhase[] sPhases = SnookerTargetPhase.values();

		boolean hasP1Key = nbt.contains("P1Group", NbtElement.NUMBER_TYPE);
		boolean hasP2Key = nbt.contains("P2Group", NbtElement.NUMBER_TYPE);
		int loadedRackSeq = nbt.getInt("RackAnimSeq");
		int sOrd = clampIdx(nbt.getInt("Shooter"), seats.length);
		int g1Ord = clampIdx(nbt.getInt("P1Group"), groups.length);
		int g2Ord = clampIdx(nbt.getInt("P2Group"), groups.length);
		int pOrd = clampIdx(nbt.getInt("Phase"), phases.length);
		int spOrd = clampIdx(nbt.getInt("SnookerPhase"), sPhases.length);
		int winnerOrd = nbt.contains("Winner", NbtElement.INT_TYPE) ? nbt.getInt("Winner") : -1;
		PlayerSeat winSeat = (winnerOrd >= 0 && winnerOrd < seats.length) ? seats[winnerOrd] : null;
		BallGroup[] resolvedGroups = resolveLoadedGroups(
				this.matchEngine, this.rackAnimSeq, this.gameMode, practice, phases[pOrd], loadedRackSeq,
				hasP1Key, groups[g1Ord], hasP2Key, groups[g2Ord]);

		this.matchEngine = new BilliardsMatchEngine(
				this.gameMode,
				this.matchFormat,
				this.dims,
				loaded,
				seats[sOrd],
				resolvedGroups[0],
				resolvedGroups[1],
				phases[pOrd],
				winSeat,
				nbt.getInt("TeamASub"),
				nbt.getInt("TeamBSub"),
				sPhases[spOrd],
				nbt.getInt("SnookerClearIdx"),
				nbt.getInt("ScoreA"),
				nbt.getInt("ScoreB"));
		this.matchEngine.restorePractice(practice, nbt.getInt("PracticeStreak"));
		boolean missPending = nbt.getBoolean("SnookerMissPending");
		int missCount = nbt.getInt("SnookerMissCount");
		int missPenalty = nbt.getInt("SnookerMissPenalty");
		BilliardsMatchEngine.SnookerMissSnapshot restoredSnap = null;
		this.pendingTraySnap = null;
		if (missPending && nbt.contains("SnookerMissSnap", NbtElement.COMPOUND_TYPE)) {
			NbtCompound ms = nbt.getCompound("SnookerMissSnap");
			NbtList mList = ms.getList("Balls", NbtElement.COMPOUND_TYPE);
			List<BallState> mBalls = new ArrayList<BallState>(mList.size());
			for (int i = 0; i < mList.size(); i++) {
				NbtCompound e = mList.getCompound(i);
				int idNum = e.getInt("id");
				if (idNum >= 0 && idNum < BallId.TOTAL_COUNT) {
					BallState b = new BallState(BallId.byNumber(idNum), e.getDouble("x"), e.getDouble("z"));
					b.setVelocity(e.getDouble("vx"), e.getDouble("vz"));
					b.setVerticalMotion(e.getDouble("y"), e.getDouble("vy"));
					b.setSpinDirection(e.getDouble("sdx"), e.getDouble("sdz"));
					b.setSpinTop(e.getDouble("st"));
					b.setSpinSide(e.getDouble("ss"));
					if (e.contains("qw", NbtElement.FLOAT_TYPE)) {
						b.setRotation(e.getFloat("qx"), e.getFloat("qy"), e.getFloat("qz"), e.getFloat("qw"));
					}
					if (e.getBoolean("p")) {
						b.markPocketed(e.getInt("pid"));
					}
					mBalls.add(b);
				}
			}
			restoredSnap = new BilliardsMatchEngine.SnookerMissSnapshot(
					mBalls,
					phases[clampIdx(ms.getInt("Phase"), phases.length)],
					sPhases[clampIdx(ms.getInt("TargetPhase"), sPhases.length)],
					ms.getInt("ClearIdx"),
					seats[clampIdx(ms.getInt("Shooter"), seats.length)],
					ms.getInt("TeamASub"),
					ms.getInt("TeamBSub"),
					ms.getBoolean("CueRepo"),
					ms.getInt("Penalty"));
			if (ms.contains("Tray", NbtElement.INT_ARRAY_TYPE)) {
				this.pendingTraySnap = new ArrayList<BallId>();
				for (int num : ms.getIntArray("Tray")) {
					if (num >= 1 && num < BallId.TOTAL_COUNT) {
						this.pendingTraySnap.add(BallId.byNumber(num));
					}
				}
			}
		}
		this.matchEngine.restoreSnookerMissState(missPending, restoredSnap, missCount, missPenalty);
		this.shotClockSeconds = Math.max(0, Math.min(60, nbt.getInt("ShotClockSeconds")));
		this.shotDeadline = practice ? 0L : nbt.getLong("ShotDeadline");
		this.shotSequence = nbt.getInt("ShotSequence");
		this.shotInProgress = nbt.getBoolean("ShotInProgress");
		clearTrace();
		this.activeShotSnap = null;
		if (this.shotInProgress) {
			for (int number : nbt.getIntArray("OffTable")) {
				if (number >= 0 && number < BallId.values().length) {
					this.traceOffTable.add(BallId.byNumber(number));
				}
			}
			if (nbt.contains("TraceFirstHit", NbtElement.INT_TYPE)) {
				int fh = nbt.getInt("TraceFirstHit");
				this.traceFirstHit = (fh >= 0 && fh < BallId.TOTAL_COUNT) ? BallId.byNumber(fh) : null;
			}
			for (int number : nbt.getIntArray("TracePocketed")) {
				if (number >= 0 && number < BallId.TOTAL_COUNT) {
					this.tracePocketed.add(BallId.byNumber(number));
				}
			}
			this.traceAnyRailAfterFirst = nbt.getBoolean("TraceAnyRail");
			for (int number : nbt.getIntArray("TraceObjRail")) {
				if (number >= 0 && number < BallId.TOTAL_COUNT) {
					this.traceObjHitRail.add(BallId.byNumber(number));
				}
			}
			this.traceBallCols = nbt.getInt("TraceBallCols");
			this.traceRailCols = nbt.getInt("TraceRailCols");
			this.shotElapsedSeconds = nbt.getDouble("ShotElapsed");
			if (nbt.contains("ActiveShotSnap", NbtElement.COMPOUND_TYPE)) {
				NbtCompound ps = nbt.getCompound("ActiveShotSnap");
				int nl = ps.getInt("NineLowest");
				BallId nineLow = (nl >= 0 && nl < BallId.TOTAL_COUNT) ? BallId.byNumber(nl) : null;
				List<BallState> sbBalls = null;
				if (ps.contains("SnookerBalls", NbtElement.LIST_TYPE)) {
					NbtList sbList = ps.getList("SnookerBalls", NbtElement.COMPOUND_TYPE);
					sbBalls = new ArrayList<BallState>(sbList.size());
					for (int i = 0; i < sbList.size(); i++) {
						NbtCompound e = sbList.getCompound(i);
						int idNum = e.getInt("id");
						if (idNum >= 0 && idNum < BallId.TOTAL_COUNT) {
							BallState b = new BallState(BallId.byNumber(idNum), e.getDouble("x"), e.getDouble("z"));
							b.setVelocity(e.getDouble("vx"), e.getDouble("vz"));
							b.setVerticalMotion(e.getDouble("y"), e.getDouble("vy"));
							b.setSpinDirection(e.getDouble("sdx"), e.getDouble("sdz"));
							b.setSpinTop(e.getDouble("st"));
							b.setSpinSide(e.getDouble("ss"));
							if (e.contains("qw", NbtElement.FLOAT_TYPE)) {
								b.setRotation(e.getFloat("qx"), e.getFloat("qy"), e.getFloat("qz"), e.getFloat("qw"));
							}
							if (e.getBoolean("p")) {
								b.markPocketed(e.getInt("pid"));
							}
							sbBalls.add(b);
						}
					}
				}
				this.activeShotSnap = new BilliardsMatchEngine.PreShotSnapshot(
						ps.getBoolean("WasOnEight"),
						nineLow,
						sPhases[clampIdx(ps.getInt("SnookerPhase"), sPhases.length)],
						ps.getInt("SnookerClear"),
						seats[clampIdx(ps.getInt("Shooter"), seats.length)],
						sbBalls,
						phases[clampIdx(ps.getInt("MatchPhase"), phases.length)],
						ps.getInt("TeamASub"),
						ps.getInt("TeamBSub"),
						ps.getBoolean("CueRepo"),
						ps.getInt("ScoreA"),
						ps.getInt("ScoreB"),
						ps.getInt("MaxPts"));
			}
		}
		this.seriesSession = nbt.containsUuid("SeriesSession") && nbt.contains("SeriesBoard")
				? nbt.getUuid("SeriesSession") : null;
		this.seriesBoard = this.seriesSession != null ? BlockPos.fromLong(nbt.getLong("SeriesBoard")) : null;
		this.matchEngine.setCueRepositionOpen(!this.shotInProgress && nbt.getBoolean("CueRepositionOpen"));

		if (this.world instanceof ServerWorld) {
			unindexBoundMaids();
		}
		BilliardsMaidStateLogic.SeatKind[] skValues = BilliardsMaidStateLogic.SeatKind.values();
		for (int i = 0; i < MAX_SEATS; i++) {
			this.seatKinds[i] = skValues[clampIdx(nbt.getInt("Seat" + i + "Kind"), skValues.length)];
			this.seatUuids[i] = nbt.containsUuid("Seat" + i + "Uuid") ? nbt.getUuid("Seat" + i + "Uuid") : null;
			this.boundMaidUuids[i] = nbt.containsUuid("Bound" + i + "Uuid") ? nbt.getUuid("Bound" + i + "Uuid") : null;
			this.boundMaidNames[i] = nbt.contains("Bound" + i + "Name", NbtElement.STRING_TYPE)
					? nbt.getString("Bound" + i + "Name")
					: "";
			if (this.boundMaidUuids[i] != null && this.world instanceof ServerWorld && !isRemoved()) {
				BOUND_TABLES.put(this.boundMaidUuids[i], this);
			}
		}
		// Backward-compatibility migration from legacy Seat1/Seat2 keys if Seat0 not present
		if (!nbt.contains("Seat0Kind") && nbt.contains("Seat1Kind")) {
			this.seatKinds[0] = skValues[clampIdx(nbt.getInt("Seat1Kind"), skValues.length)];
			this.seatKinds[1] = skValues[clampIdx(nbt.getInt("Seat2Kind"), skValues.length)];
			this.seatUuids[0] = nbt.containsUuid("Seat1Uuid") ? nbt.getUuid("Seat1Uuid") : null;
			this.seatUuids[1] = nbt.containsUuid("Seat2Uuid") ? nbt.getUuid("Seat2Uuid") : null;
		}
		if (!isPractice() && !isSeriesLocked()) {
			BilliardsMaidStateLogic.repairBoundSeats(MAX_SEATS, this.seatUuids, this.seatKinds, this.boundMaidUuids);
		}

		this.rackAnimSeq = loadedRackSeq;
		if (this.world != null && this.world.isClient) {
			this.rackAnimTicksRemaining = Math.max(0, nbt.getInt("RackAnimTicks"));
		} else {
			this.rackAnimTicksRemaining = 0;
		}
		if (nbt.contains("MaidDifficulty", NbtElement.INT_TYPE)) {
			int saved = nbt.getInt("MaidDifficulty");
			this.maidDifficulty = saved < 0 || (saved == 1 && !nbt.getBoolean("MaidDifficultyOverride"))
					? -1 : BilliardsMaidStateLogic.clampMaidDifficulty(saved);
		}

		this.pocketedTrayOrder.clear();
		if (nbt.contains("TrayOrder", NbtElement.INT_ARRAY_TYPE)) {
			int[] nums = nbt.getIntArray("TrayOrder");
			for (int i = 0; i < nums.length; i++) {
				if (nums[i] >= 1 && nums[i] < BallId.TOTAL_COUNT) {
					BallId id = BallId.byNumber(nums[i]);
					if (!this.pocketedTrayOrder.contains(id)) {
						this.pocketedTrayOrder.add(id);
					}
				}
			}
		} else {
			for (int i = 0; i < loaded.size(); i++) {
				BallState b = loaded.get(i);
				if (b.isPocketed() && b.pocketId() != BallState.OFF_TABLE && b.id().isObjectBall()) {
					this.pocketedTrayOrder.add(b.id());
				}
			}
		}
	}

	public static BallGroup[] resolveLoadedGroups(BilliardsMatchEngine existing,
												  int existingRackSeq,
												  BilliardsGameMode loadedMode,
												  boolean practice,
												  MatchPhase loadedPhase,
												  int loadedRackSeq,
												  boolean hasP1Key,
												  BallGroup loadedP1,
												  boolean hasP2Key,
												  BallGroup loadedP2) {
		BallGroup[] norm = EightBallRuleEngine.normalizeGroupPair(loadedP1, loadedP2);
		if (loadedMode == BilliardsGameMode.EIGHT_BALL && !practice && loadedPhase != MatchPhase.BREAK_READY
				&& existing != null && existing.mode() == BilliardsGameMode.EIGHT_BALL && !existing.isPractice()
				&& loadedRackSeq == existingRackSeq) {
			BallGroup existingP1 = existing.eightBallGroupOf(PlayerSeat.PLAYER_ONE);
			BallGroup existingP2 = existing.eightBallGroupOf(PlayerSeat.PLAYER_TWO);
			if ((existingP1 != BallGroup.OPEN || existingP2 != BallGroup.OPEN)
					&& (!hasP1Key || !hasP2Key || (norm[0] == BallGroup.OPEN && norm[1] == BallGroup.OPEN))) {
				return EightBallRuleEngine.normalizeGroupPair(existingP1, existingP2);
			}
		}
		return norm;
	}

	private static int clampIdx(int idx, int len) {
		if (idx < 0 || idx >= len) {
			return 0;
		}
		return idx;
	}
}
