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
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;
import net.minecraft.network.listener.ClientPlayPacketListener;
import net.minecraft.network.packet.Packet;
import net.minecraft.network.packet.s2c.play.BlockEntityUpdateS2CPacket;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.World;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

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
	private UUID maidSeatUuid;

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
			EightBallRuleEngine.ShotOutcome outcome = be.ruleEngine.evaluateShotTrace(trace, be.shotWasOnEightBefore);
			be.shotInProgress = false;
			be.clearTrace();
			be.notifyShotOutcome(world, pos, outcome);
		}
		be.markDirtyAndSync();
	}

	public void resetRack() {
		this.ruleEngine = new EightBallRuleEngine(this.dims);
		this.shotInProgress = false;
		this.shotWasOnEightBefore = false;
		this.maidSeatUuid = null;
		clearTrace();
		markDirtyAndSync();
	}

	public boolean submitShot(ShotInput input, Entity shooter) {
		if (!submitShot(input)) {
			return false;
		}
		if (this.world != null && !this.world.isClient) {
			float vol = 0.50F + 0.50F * (float) input.effectivePower();
			this.world.playSound(null, this.pos, SoundEvents.BLOCK_WOOD_HIT, SoundCategory.BLOCKS, vol, 1.25F);
			if (shooter != null && !(shooter instanceof PlayerEntity)) {
				this.maidSeatUuid = shooter.getUuid();
			}
		}
		return true;
	}

	public boolean canMaidAct(UUID maidUuid) {
		if (this.shotInProgress || this.ruleEngine.phase() == MatchPhase.FINISHED) {
			return false;
		}
		if (this.ruleEngine.currentShooter() != PlayerSeat.PLAYER_TWO) {
			return false;
		}
		return this.maidSeatUuid == null || this.maidSeatUuid.equals(maidUuid);
	}

	public void claimMaidSeat(UUID maidUuid) {
		if (maidUuid != null && this.maidSeatUuid == null) {
			this.maidSeatUuid = maidUuid;
		}
	}

	public void releaseMaidSeat(UUID maidUuid) {
		if (maidUuid != null && maidUuid.equals(this.maidSeatUuid)) {
			this.maidSeatUuid = null;
		}
	}

	private void notifyShotOutcome(World world, BlockPos pos, EightBallRuleEngine.ShotOutcome outcome) {
		if (!(world instanceof ServerWorld) || outcome == null) {
			return;
		}
		ServerWorld sw = (ServerWorld) world;
		Text notice;
		if (outcome.winner() != null) {
			Text seatLabel = seatText(outcome.winner());
			notice = Text.translatable("message.ballsports.billiards.win", seatLabel).formatted(Formatting.GOLD, Formatting.BOLD);
		} else if (outcome.isFoul()) {
			String foulKey = foulTranslationKey(outcome.foulType());
			notice = Text.translatable(foulKey, seatText(outcome.nextShooter())).formatted(Formatting.RED);
		} else if (outcome.groupsAssignedNow()) {
			notice = Text.translatable("message.ballsports.billiards.groups_assigned",
					groupText(this.ruleEngine.groupOf(PlayerSeat.PLAYER_ONE)),
					groupText(this.ruleEngine.groupOf(PlayerSeat.PLAYER_TWO))).formatted(Formatting.AQUA);
		} else if (outcome.turnContinues()) {
			notice = Text.translatable("message.ballsports.billiards.turn_continue",
					seatText(outcome.nextShooter())).formatted(Formatting.GREEN);
		} else {
			notice = Text.translatable("message.ballsports.billiards.turn_switch",
					seatText(outcome.nextShooter())).formatted(Formatting.YELLOW);
		}
		for (ServerPlayerEntity p : sw.getPlayers()) {
			if (p.squaredDistanceTo(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) <= 100.0) {
				p.sendMessage(notice, true);
			}
		}
	}

	private static Text seatText(PlayerSeat seat) {
		return Text.translatable(seat == PlayerSeat.PLAYER_TWO
				? "message.ballsports.billiards.seat.p2"
				: "message.ballsports.billiards.seat.p1");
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
