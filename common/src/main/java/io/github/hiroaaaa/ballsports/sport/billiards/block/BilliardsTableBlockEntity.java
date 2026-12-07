package io.github.hiroaaaa.ballsports.sport.billiards.block;

import io.github.hiroaaaa.ballsports.core.registry.ModBlocks;
import io.github.hiroaaaa.ballsports.core.registry.ModSounds;
import io.github.hiroaaaa.ballsports.sport.billiards.core.ai.BilliardsMaidStateLogic;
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
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.World;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Server-authoritative BlockEntity holding a Chinese 8-Ball rule engine and driving
 * tick-by-tick physics simulation, ordered pocketed ball tray tracking, seat arbitration,
 * NBT persistence, and client sync packets.
 */
public class BilliardsTableBlockEntity extends BlockEntity {

	private static final double TICK_DT = 0.05;
	public static final int RACK_ANIM_TICKS = 28;

	private final TableDimensions dims = TableDimensions.STANDARD_CHINESE_EIGHT_BALL;
	private EightBallRuleEngine ruleEngine;
	private final List<BallId> pocketedTrayOrder = new ArrayList<BallId>();

	private boolean shotInProgress;
	private boolean shotWasOnEightBefore;
	private double shotElapsedSeconds;
	private BallId traceFirstHit;
	private final List<BallId> tracePocketed = new ArrayList<BallId>();
	private boolean traceAnyRailAfterFirst;
	private final Set<BallId> traceObjHitRail = new LinkedHashSet<BallId>();
	private int traceBallCols;
	private int traceRailCols;
	private int tickBallHits;
	private double tickMaxBallSpeed;
	private int tickRailHits;
	private double tickMaxRailSpeed;
	private int tickPocketHits;
	private int rackAnimTicksRemaining;
	private int rackAnimSeq;
	private long humanRackGraceUntilTick;
	private int maidDifficulty = BilliardsMaidStateLogic.DEFAULT_MAID_DIFFICULTY;

	private UUID seatOneUuid;
	private boolean seatOneIsMaid;
	private BilliardsMaidStateLogic.SeatKind seatOneKind = BilliardsMaidStateLogic.SeatKind.OPEN;
	private UUID seatTwoUuid;
	private boolean seatTwoIsMaid;
	private BilliardsMaidStateLogic.SeatKind seatTwoKind = BilliardsMaidStateLogic.SeatKind.OPEN;

	private final BilliardsPhysics.TraceRecorder activeRecorder = new BilliardsPhysics.TraceRecorder() {
		@Override
		public void onBallCollision(BallState a, BallState b) {
			traceBallCols++;
			tickBallHits++;
			double relSpeed = Math.hypot(a.vx() - b.vx(), a.vz() - b.vz());
			if (relSpeed > tickMaxBallSpeed) {
				tickMaxBallSpeed = relSpeed;
			}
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
		this.ruleEngine = new EightBallRuleEngine(this.dims);
	}

	public static void serverTick(World world, BlockPos pos, BlockState state, BilliardsTableBlockEntity be) {
		if (world == null || world.isClient) {
			return;
		}
		if (be.rackAnimTicksRemaining > 0) {
			be.rackAnimTicksRemaining--;
			if (be.rackAnimTicksRemaining == 0) {
				be.markDirtyAndSync();
			}
			return;
		}
		if (!be.shotInProgress) {
			return;
		}

		be.tickBallHits = 0;
		be.tickMaxBallSpeed = 0.0;
		be.tickRailHits = 0;
		be.tickMaxRailSpeed = 0.0;
		be.tickPocketHits = 0;
		BilliardsPhysics.step(be.ruleEngine.balls(), be.dims, TICK_DT,
				BilliardsPhysics.BALL_RESTITUTION, be.activeRecorder);
		be.shotElapsedSeconds += TICK_DT;

		if (be.tickBallHits > 0) {
			float intensity = (float) Math.max(0.15, Math.min(1.0, be.tickMaxBallSpeed / 7.5));
			SoundEvent clackSfx = ModSounds.BILLIARDS_BALL_CLACK != null
					? ModSounds.BILLIARDS_BALL_CLACK
					: SoundEvents.BLOCK_STONE_HIT;
			int plays = Math.min(2, be.tickBallHits);
			for (int s = 0; s < plays; s++) {
				float vol = (0.28F + 0.72F * intensity) * (s == 0 ? 1.0F : 0.65F);
				float pitch = 0.92F + 0.18F * intensity + s * 0.05F;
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
		tryResetRack(null);
	}

	public boolean tryResetRack(PlayerEntity initiator) {
		if (this.rackAnimTicksRemaining > 0) {
			return false;
		}
		this.ruleEngine = new EightBallRuleEngine(this.dims);
		this.pocketedTrayOrder.clear();
		this.shotInProgress = false;
		this.shotWasOnEightBefore = false;
		this.seatOneUuid = null;
		this.seatOneIsMaid = false;
		this.seatOneKind = BilliardsMaidStateLogic.SeatKind.OPEN;
		this.seatTwoUuid = null;
		this.seatTwoIsMaid = false;
		this.seatTwoKind = BilliardsMaidStateLogic.SeatKind.OPEN;
		this.rackAnimTicksRemaining = RACK_ANIM_TICKS;
		this.rackAnimSeq++;
		if (initiator != null && this.world != null) {
			this.humanRackGraceUntilTick = this.world.getTime() + 100L;
		} else {
			this.humanRackGraceUntilTick = 0L;
		}
		clearTrace();
		markDirtyAndSync();
		return true;
	}

	public boolean submitShot(ShotInput input) {
		if (input == null || this.shotInProgress || this.rackAnimTicksRemaining > 0) {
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

	public boolean submitShot(ShotInput input, Entity shooter) {
		PlayerSeat activeSeat = this.ruleEngine.currentShooter();
		if (shooter instanceof PlayerEntity) {
			boolean seatOwnedByMaid = (activeSeat == PlayerSeat.PLAYER_ONE && this.seatOneKind == BilliardsMaidStateLogic.SeatKind.MAID)
					|| (activeSeat == PlayerSeat.PLAYER_TWO && this.seatTwoKind == BilliardsMaidStateLogic.SeatKind.MAID);
			if (seatOwnedByMaid) {
				((PlayerEntity) shooter).sendMessage(
						Text.translatable("message.ballsports.billiards.not_your_turn").formatted(Formatting.GOLD), true);
				return false;
			}
		}
		if (!submitShot(input)) {
			return false;
		}
		if (this.world != null && !this.world.isClient) {
			float eff = (float) input.effectivePower();
			float vol = 0.35F + 0.65F * eff;
			float pitch = 0.90F + 0.22F * eff;
			SoundEvent cueSfx = ModSounds.BILLIARDS_CUE_HIT != null
					? ModSounds.BILLIARDS_CUE_HIT
					: SoundEvents.BLOCK_WOOD_HIT;
			this.world.playSound(null, this.pos, cueSfx, SoundCategory.BLOCKS, vol, pitch);
			boolean seatChanged = false;
			if (shooter != null) {
				boolean isMaid = !(shooter instanceof PlayerEntity);
				BilliardsMaidStateLogic.SeatKind shooterKind = isMaid
						? BilliardsMaidStateLogic.SeatKind.MAID
						: BilliardsMaidStateLogic.SeatKind.PLAYER;
				if (activeSeat == PlayerSeat.PLAYER_ONE) {
					if (this.seatOneUuid == null && !shooter.getUuid().equals(this.seatTwoUuid)) {
						this.seatOneUuid = shooter.getUuid();
						this.seatOneIsMaid = isMaid;
						this.seatOneKind = shooterKind;
						seatChanged = true;
					}
				} else {
					if (this.seatTwoUuid == null && !shooter.getUuid().equals(this.seatOneUuid)) {
						this.seatTwoUuid = shooter.getUuid();
						this.seatTwoIsMaid = isMaid;
						this.seatTwoKind = shooterKind;
						seatChanged = true;
					}
				}
			}
			if (seatChanged) {
				markDirtyAndSync();
			}
		}
		return true;
	}

	public boolean canMaidAct(UUID maidUuid) {
		return canMaidAct(maidUuid, false);
	}

	public boolean canMaidAct(UUID maidUuid, boolean humanNearHoldingCue) {
		if (this.rackAnimTicksRemaining > 0) {
			return false;
		}
		return BilliardsMaidStateLogic.canMaidClaimTurn(
				this.ruleEngine.currentShooter(),
				this.ruleEngine.phase(),
				this.shotInProgress,
				maidUuid,
				this.seatOneUuid,
				this.seatOneIsMaid,
				this.seatTwoUuid,
				this.seatTwoIsMaid,
				humanNearHoldingCue);
	}

	public void claimMaidSeat(UUID maidUuid) {
		if (maidUuid == null) {
			return;
		}
		PlayerSeat seat = this.ruleEngine.currentShooter();
		boolean changed = false;
		if (seat == PlayerSeat.PLAYER_ONE && this.seatOneUuid == null && !maidUuid.equals(this.seatTwoUuid)) {
			this.seatOneUuid = maidUuid;
			this.seatOneIsMaid = true;
			this.seatOneKind = BilliardsMaidStateLogic.SeatKind.MAID;
			changed = true;
		} else if (seat == PlayerSeat.PLAYER_TWO && this.seatTwoUuid == null && !maidUuid.equals(this.seatOneUuid)) {
			this.seatTwoUuid = maidUuid;
			this.seatTwoIsMaid = true;
			this.seatTwoKind = BilliardsMaidStateLogic.SeatKind.MAID;
			changed = true;
		}
		if (changed) {
			markDirtyAndSync();
		}
	}

	public void releaseMaidSeat(UUID maidUuid) {
		if (maidUuid == null) {
			return;
		}
		boolean changed = false;
		if (maidUuid.equals(this.seatOneUuid) && this.seatOneIsMaid) {
			this.seatOneUuid = null;
			this.seatOneIsMaid = false;
			this.seatOneKind = BilliardsMaidStateLogic.SeatKind.OPEN;
			changed = true;
		}
		if (maidUuid.equals(this.seatTwoUuid) && this.seatTwoIsMaid) {
			this.seatTwoUuid = null;
			this.seatTwoIsMaid = false;
			this.seatTwoKind = BilliardsMaidStateLogic.SeatKind.OPEN;
			changed = true;
		}
		if (changed) {
			markDirtyAndSync();
		}
	}

	public boolean placeCueBall(double x, double z) {
		if (this.shotInProgress || this.rackAnimTicksRemaining > 0) {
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

	public List<BallId> getPocketedTrayOrder() {
		return Collections.unmodifiableList(this.pocketedTrayOrder);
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

	public boolean isRackingInProgress() {
		return this.rackAnimTicksRemaining > 0;
	}

	public int getRackAnimTicks() {
		return this.rackAnimTicksRemaining;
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
		int clamped = BilliardsMaidStateLogic.clampMaidDifficulty(diff);
		if (this.maidDifficulty != clamped) {
			this.maidDifficulty = clamped;
			markDirtyAndSync();
		}
	}

	public BilliardsMaidStateLogic.SeatKind getSeatKind(PlayerSeat seat) {
		return seat == PlayerSeat.PLAYER_TWO ? this.seatTwoKind : this.seatOneKind;
	}

	public UUID getSeatUuid(PlayerSeat seat) {
		return seat == PlayerSeat.PLAYER_TWO ? this.seatTwoUuid : this.seatOneUuid;
	}

	public Text seatText(PlayerSeat seat) {
		return Text.translatable(BilliardsMaidStateLogic.seatLabelKey(seat, getSeatKind(seat)));
	}

	public Direction getFacing() {
		BlockState state = getCachedState();
		if (state != null && state.contains(BilliardsTableBlock.FACING)) {
			return state.get(BilliardsTableBlock.FACING);
		}
		return Direction.EAST;
	}

	private void notifyShotOutcome(World world, BlockPos pos, EightBallRuleEngine.ShotOutcome outcome) {
		if (!(world instanceof ServerWorld) || outcome == null) {
			return;
		}
		ServerWorld sw = (ServerWorld) world;
		Text notice;
		if (outcome.winner() != null) {
			Text seatLabel = this.seatText(outcome.winner());
			notice = Text.translatable("message.ballsports.billiards.win", seatLabel).formatted(Formatting.GOLD, Formatting.BOLD);
		} else if (outcome.isFoul()) {
			String foulKey = foulTranslationKey(outcome.foulType());
			notice = Text.translatable(foulKey, this.seatText(outcome.nextShooter())).formatted(Formatting.RED);
		} else if (outcome.groupsAssignedNow()) {
			notice = Text.translatable("message.ballsports.billiards.groups_assigned",
					groupText(this.ruleEngine.groupOf(PlayerSeat.PLAYER_ONE)),
					groupText(this.ruleEngine.groupOf(PlayerSeat.PLAYER_TWO))).formatted(Formatting.AQUA);
		} else if (outcome.turnContinues()) {
			notice = Text.translatable("message.ballsports.billiards.turn_continue",
					this.seatText(outcome.nextShooter())).formatted(Formatting.GREEN);
		} else {
			notice = Text.translatable("message.ballsports.billiards.turn_switch",
					this.seatText(outcome.nextShooter())).formatted(Formatting.YELLOW);
		}
		for (ServerPlayerEntity p : sw.getPlayers()) {
			if (p.squaredDistanceTo(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) <= 100.0) {
				p.sendMessage(notice, true);
			}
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
		writeSharedNbt(nbt, true);
		return nbt;
	}

	@Override
	protected void writeNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup registryLookup) {
		super.writeNbt(nbt, registryLookup);
		writeSharedNbt(nbt, false);
	}

	@Override
	public void readNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup registryLookup) {
		super.readNbt(nbt, registryLookup);
		readSharedNbt(nbt);
	}

	private void writeSharedNbt(NbtCompound nbt, boolean forClientSync) {
		nbt.putInt("Shooter", this.ruleEngine.currentShooter().ordinal());
		nbt.putInt("P1Group", this.ruleEngine.groupOf(PlayerSeat.PLAYER_ONE).ordinal());
		nbt.putInt("P2Group", this.ruleEngine.groupOf(PlayerSeat.PLAYER_TWO).ordinal());
		nbt.putInt("Phase", this.ruleEngine.phase().ordinal());
		PlayerSeat winner = this.ruleEngine.winner();
		nbt.putInt("Winner", winner != null ? winner.ordinal() : -1);
		nbt.putBoolean("ShotInProgress", this.shotInProgress);
		nbt.putInt("Seat1Kind", this.seatOneKind.ordinal());
		nbt.putInt("Seat2Kind", this.seatTwoKind.ordinal());
		if (this.seatOneUuid != null) {
			nbt.putUuid("Seat1Uuid", this.seatOneUuid);
		}
		if (this.seatTwoUuid != null) {
			nbt.putUuid("Seat2Uuid", this.seatTwoUuid);
		}
		nbt.putInt("RackAnimTicks", forClientSync ? this.rackAnimTicksRemaining : 0);
		nbt.putInt("RackAnimSeq", this.rackAnimSeq);
		nbt.putInt("MaidDifficulty", this.maidDifficulty);

		int[] trayNums = new int[this.pocketedTrayOrder.size()];
		for (int i = 0; i < this.pocketedTrayOrder.size(); i++) {
			trayNums[i] = this.pocketedTrayOrder.get(i).number;
		}
		nbt.putIntArray("TrayOrder", trayNums);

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
		int winnerOrd = nbt.contains("Winner", NbtElement.INT_TYPE) ? nbt.getInt("Winner") : -1;
		if (winnerOrd >= 0 && winnerOrd < seats.length) {
			this.ruleEngine.restoreWinner(seats[winnerOrd]);
		}
		this.shotInProgress = nbt.getBoolean("ShotInProgress");

		BilliardsMaidStateLogic.SeatKind[] seatKinds = BilliardsMaidStateLogic.SeatKind.values();
		this.seatOneKind = seatKinds[clampIdx(nbt.getInt("Seat1Kind"), seatKinds.length)];
		this.seatTwoKind = seatKinds[clampIdx(nbt.getInt("Seat2Kind"), seatKinds.length)];
		this.seatOneIsMaid = (this.seatOneKind == BilliardsMaidStateLogic.SeatKind.MAID);
		this.seatTwoIsMaid = (this.seatTwoKind == BilliardsMaidStateLogic.SeatKind.MAID);
		this.seatOneUuid = nbt.containsUuid("Seat1Uuid") ? nbt.getUuid("Seat1Uuid") : null;
		this.seatTwoUuid = nbt.containsUuid("Seat2Uuid") ? nbt.getUuid("Seat2Uuid") : null;

		if (this.world != null && this.world.isClient) {
			this.rackAnimTicksRemaining = Math.max(0, nbt.getInt("RackAnimTicks"));
			this.rackAnimSeq = nbt.getInt("RackAnimSeq");
		} else {
			// Guard against unfinished rack animation lingering across chunk reload
			this.rackAnimTicksRemaining = 0;
		}
		if (nbt.contains("MaidDifficulty", NbtElement.INT_TYPE)) {
			this.maidDifficulty = BilliardsMaidStateLogic.clampMaidDifficulty(nbt.getInt("MaidDifficulty"));
		}

		this.pocketedTrayOrder.clear();
		if (nbt.contains("TrayOrder", NbtElement.INT_ARRAY_TYPE)) {
			int[] nums = nbt.getIntArray("TrayOrder");
			for (int i = 0; i < nums.length; i++) {
				if (nums[i] >= 1 && nums[i] <= 15) {
					BallId id = BallId.byNumber(nums[i]);
					if (!this.pocketedTrayOrder.contains(id)) {
						this.pocketedTrayOrder.add(id);
					}
				}
			}
		} else {
			for (int i = 0; i < loaded.size(); i++) {
				BallState b = loaded.get(i);
				if (b.isPocketed() && b.id().isObjectBall()) {
					this.pocketedTrayOrder.add(b.id());
				}
			}
		}
	}

	private static int clampIdx(int idx, int len) {
		if (idx < 0 || idx >= len) {
			return 0;
		}
		return idx;
	}
}
