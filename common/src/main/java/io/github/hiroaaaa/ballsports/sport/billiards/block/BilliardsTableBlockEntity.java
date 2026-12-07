package io.github.hiroaaaa.ballsports.sport.billiards.block;

import io.github.hiroaaaa.ballsports.core.registry.ModBlocks;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BallId;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BallState;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.PocketZone;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.ShotInput;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.TableDimensions;
import io.github.hiroaaaa.ballsports.sport.billiards.core.physics.BilliardsPhysics;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.EightBallRuleEngine;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.EightBallRuleEngine.BallGroup;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.EightBallRuleEngine.MatchPhase;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.EightBallRuleEngine.PlayerSeat;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;
import net.minecraft.network.listener.ClientPlayPacketListener;
import net.minecraft.network.packet.Packet;
import net.minecraft.network.packet.s2c.play.BlockEntityUpdateS2CPacket;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.World;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Server-authoritative BlockEntity holding a Chinese 8-Ball rule engine and driving
 * tick-by-tick physics simulation, NBT persistence, and client sync packets.
 */
public class BilliardsTableBlockEntity extends BlockEntity {

	private static final double TICK_DT = 0.05;

	private final TableDimensions dims = TableDimensions.STANDARD_CHINESE_EIGHT_BALL;
	private EightBallRuleEngine ruleEngine;

	private boolean shotInProgress;
	private boolean shotWasOnEightBefore;
	private double shotElapsedSeconds;
	private BallId traceFirstHit;
	private final List<BallId> tracePocketed = new ArrayList<BallId>();
	private boolean traceAnyRailAfterFirst;
	private final Set<BallId> traceObjHitRail = new LinkedHashSet<BallId>();
	private int traceBallCols;
	private int traceRailCols;
	private int soundCooldownTicks;

	private final BilliardsPhysics.TraceRecorder activeRecorder = new BilliardsPhysics.TraceRecorder() {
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
		}
	};

	public BilliardsTableBlockEntity(BlockPos pos, BlockState state) {
		super(ModBlocks.BILLIARDS_TABLE_BLOCK_ENTITY, pos, state);
		this.ruleEngine = new EightBallRuleEngine(this.dims);
	}

	public static void serverTick(World world, BlockPos pos, BlockState state, BilliardsTableBlockEntity be) {
		if (world == null || world.isClient) {
			return;
		}
		if (be.soundCooldownTicks > 0) {
			be.soundCooldownTicks--;
		}
		if (!be.shotInProgress) {
			return;
		}

		int prevBallCols = be.traceBallCols;
		int prevPocketed = be.tracePocketed.size();
		BilliardsPhysics.step(be.ruleEngine.balls(), be.dims, TICK_DT,
				BilliardsPhysics.BALL_RESTITUTION, be.activeRecorder);
		be.shotElapsedSeconds += TICK_DT;

		if (be.traceBallCols > prevBallCols && be.soundCooldownTicks == 0) {
			world.playSound(null, pos, SoundEvents.BLOCK_STONE_HIT, SoundCategory.BLOCKS, 0.45F, 1.65F);
			be.soundCooldownTicks = 2;
		}
		if (be.tracePocketed.size() > prevPocketed) {
			world.playSound(null, pos, SoundEvents.BLOCK_WOODEN_BUTTON_CLICK_ON, SoundCategory.BLOCKS, 0.65F, 0.75F);
		}

		boolean settled = BilliardsPhysics.isTableAtRest(be.ruleEngine.balls(), be.dims);
		if (settled || be.shotElapsedSeconds >= BilliardsPhysics.MAX_SIM_SECONDS) {
			BilliardsPhysics.ShotTrace trace = new BilliardsPhysics.ShotTrace(
					be.traceFirstHit,
					be.tracePocketed,
					be.traceAnyRailAfterFirst,
					be.traceObjHitRail,
					be.traceBallCols,
					be.traceRailCols,
					be.shotElapsedSeconds,
					settled);
			be.ruleEngine.evaluateShotTrace(trace, be.shotWasOnEightBefore);
			be.shotInProgress = false;
			be.clearTrace();
		}
		be.markDirtyAndSync();
	}

	public void resetRack() {
		this.ruleEngine = new EightBallRuleEngine(this.dims);
		this.shotInProgress = false;
		this.shotWasOnEightBefore = false;
		clearTrace();
		markDirtyAndSync();
	}

	public boolean submitShot(ShotInput input) {
		if (input == null || this.shotInProgress) {
			return false;
		}
		MatchPhase phase = this.ruleEngine.phase();
		if (phase == MatchPhase.FINISHED || phase == MatchPhase.BALL_IN_HAND) {
			return false;
		}
		BallState cue = this.ruleEngine.findBall(BallId.CUE_BALL);
		if (cue == null || cue.isPocketed()) {
			return false;
		}
		BallGroup shooterGroup = this.ruleEngine.groupOf(this.ruleEngine.currentShooter());
		this.shotWasOnEightBefore = (phase == MatchPhase.IN_PROGRESS)
				&& shooterGroup != BallGroup.OPEN
				&& this.ruleEngine.remainingGroupBalls(shooterGroup) == 0;
		clearTrace();
		BilliardsPhysics.applyShot(cue, input, this.dims);
		this.shotInProgress = true;
		markDirtyAndSync();
		return true;
	}

	public boolean placeCueBall(double x, double z) {
		if (this.shotInProgress) {
			return false;
		}
		boolean ok = this.ruleEngine.placeCueBall(x, z);
		if (ok) {
			markDirtyAndSync();
		}
		return ok;
	}

	public TableDimensions getDimensions() {
		return this.dims;
	}

	public EightBallRuleEngine getRuleEngine() {
		return this.ruleEngine;
	}

	public List<BallState> getBalls() {
		return this.ruleEngine.balls();
	}

	public int activeBallCount() {
		int count = 0;
		List<BallState> balls = this.ruleEngine.balls();
		for (int i = 0; i < balls.size(); i++) {
			if (!balls.get(i).isPocketed()) {
				count++;
			}
		}
		return count;
	}

	public boolean isShotInProgress() {
		return this.shotInProgress;
	}

	public Direction getFacing() {
		BlockState state = getCachedState();
		if (state != null && state.contains(BilliardsTableBlock.FACING)) {
			return state.get(BilliardsTableBlock.FACING);
		}
		return Direction.EAST;
	}

	private void clearTrace() {
		this.shotElapsedSeconds = 0.0;
		this.traceFirstHit = null;
		this.tracePocketed.clear();
		this.traceAnyRailAfterFirst = false;
		this.traceObjHitRail.clear();
		this.traceBallCols = 0;
		this.traceRailCols = 0;
	}

	public void markDirtyAndSync() {
		markDirty();
		if (this.world != null && !this.world.isClient) {
			BlockState state = getCachedState();
			this.world.updateListeners(this.pos, state, state, Block.NOTIFY_LISTENERS);
		}
	}

	@Override
	public Packet<ClientPlayPacketListener> toUpdatePacket() {
		return BlockEntityUpdateS2CPacket.create(this, (be, lookup) -> ((BilliardsTableBlockEntity) be).createSyncNbt());
	}

	@Override
	public NbtCompound toInitialChunkDataNbt(RegistryWrapper.WrapperLookup registryLookup) {
		return createSyncNbt();
	}

	public NbtCompound createSyncNbt() {
		NbtCompound nbt = new NbtCompound();
		writeSharedNbt(nbt);
		return nbt;
	}

	@Override
	protected void writeNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup registryLookup) {
		super.writeNbt(nbt, registryLookup);
		writeSharedNbt(nbt);
	}

	@Override
	public void readNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup registryLookup) {
		super.readNbt(nbt, registryLookup);
		readSharedNbt(nbt);
	}

	private void writeSharedNbt(NbtCompound nbt) {
		nbt.putInt("Shooter", this.ruleEngine.currentShooter().ordinal());
		nbt.putInt("P1Group", this.ruleEngine.groupOf(PlayerSeat.PLAYER_ONE).ordinal());
		nbt.putInt("P2Group", this.ruleEngine.groupOf(PlayerSeat.PLAYER_TWO).ordinal());
		nbt.putInt("Phase", this.ruleEngine.phase().ordinal());
		PlayerSeat winner = this.ruleEngine.winner();
		nbt.putInt("Winner", winner != null ? winner.ordinal() : -1);
		nbt.putBoolean("ShotInProgress", this.shotInProgress);

		NbtList list = new NbtList();
		List<BallState> balls = this.ruleEngine.balls();
		for (int i = 0; i < balls.size(); i++) {
			BallState b = balls.get(i);
			NbtCompound entry = new NbtCompound();
			entry.putInt("id", b.id().number);
			entry.putDouble("x", b.x());
			entry.putDouble("z", b.z());
			entry.putDouble("vx", b.vx());
			entry.putDouble("vz", b.vz());
			entry.putDouble("st", b.spinTop());
			entry.putDouble("ss", b.spinSide());
			entry.putDouble("sdx", b.spinDirX());
			entry.putDouble("sdz", b.spinDirZ());
			entry.putBoolean("p", b.isPocketed());
			entry.putInt("pid", b.pocketId());
			list.add(entry);
		}
		nbt.put("Balls", list);
	}

	private void readSharedNbt(NbtCompound nbt) {
		if (!nbt.contains("Balls", NbtElement.LIST_TYPE)) {
			return;
		}
		NbtList list = nbt.getList("Balls", NbtElement.COMPOUND_TYPE);
		List<BallState> loaded = new ArrayList<BallState>(list.size());
		for (int i = 0; i < list.size(); i++) {
			NbtCompound entry = list.getCompound(i);
			BallId id = BallId.byNumber(entry.getInt("id"));
			BallState b = new BallState(id, entry.getDouble("x"), entry.getDouble("z"));
			b.setVelocity(entry.getDouble("vx"), entry.getDouble("vz"));
			b.setSpinDirection(entry.getDouble("sdx"), entry.getDouble("sdz"));
			b.setSpinTop(entry.getDouble("st"));
			b.setSpinSide(entry.getDouble("ss"));
			if (entry.getBoolean("p")) {
				b.markPocketed(entry.getInt("pid"));
			}
			loaded.add(b);
		}
		if (loaded.size() != 16) {
			return;
		}

		PlayerSeat[] seats = PlayerSeat.values();
		BallGroup[] groups = BallGroup.values();
		MatchPhase[] phases = MatchPhase.values();

		int sOrd = clampIdx(nbt.getInt("Shooter"), seats.length);
		int g1Ord = clampIdx(nbt.getInt("P1Group"), groups.length);
		int g2Ord = clampIdx(nbt.getInt("P2Group"), groups.length);
		int pOrd = clampIdx(nbt.getInt("Phase"), phases.length);

		this.ruleEngine = new EightBallRuleEngine(
				this.dims, loaded, seats[sOrd], groups[g1Ord], groups[g2Ord], phases[pOrd]);
		this.shotInProgress = nbt.getBoolean("ShotInProgress");
	}

	private static int clampIdx(int idx, int len) {
		if (idx < 0 || idx >= len) {
			return 0;
		}
		return idx;
	}
}
