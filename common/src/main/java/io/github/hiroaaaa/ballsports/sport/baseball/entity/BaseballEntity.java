package io.github.hiroaaaa.ballsports.sport.baseball.entity;

import io.github.hiroaaaa.ballsports.core.util.LoadedArea;
import io.github.hiroaaaa.ballsports.core.util.LoadedBlocks;
import io.github.hiroaaaa.ballsports.sport.baseball.Baseball;
import io.github.hiroaaaa.ballsports.sport.baseball.BattingServer;
import io.github.hiroaaaa.ballsports.sport.baseball.core.BaseballHitResult;
import io.github.hiroaaaa.ballsports.sport.baseball.core.BaseballPhysics;
import io.github.hiroaaaa.ballsports.sport.baseball.core.BaseballPhysics.Flight;
import io.github.hiroaaaa.ballsports.sport.baseball.core.BaseballPhysics.Surface;
import io.github.hiroaaaa.ballsports.sport.baseball.core.BaseballPhysics.V;
import io.github.hiroaaaa.ballsports.sport.baseball.core.BaseballPitchType;
import io.github.hiroaaaa.ballsports.core.match.MaidSpeech;
import io.github.hiroaaaa.ballsports.core.match.MaidVoiceRules.Game;
import io.github.hiroaaaa.ballsports.core.match.MaidVoiceRules.Line;
import io.github.hiroaaaa.ballsports.sport.baseball.BaseballHomeRunBoardBlock;
import io.github.hiroaaaa.ballsports.sport.baseball.BaseballPitchingMachineBlockEntity;
import io.github.hiroaaaa.ballsports.sport.baseball.PracticeActors;
import io.github.hiroaaaa.ballsports.sport.baseball.core.Practice;
import net.minecraft.entity.LivingEntity;
import net.minecraft.sound.SoundEvents;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.MovementType;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.data.TrackedData;
import net.minecraft.entity.data.TrackedDataHandlerRegistry;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.text.Text;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

import org.joml.Vector3f;
import java.util.UUID;

public final class BaseballEntity extends Entity {
	private static final TrackedData<Float> WX = DataTracker.registerData(BaseballEntity.class, TrackedDataHandlerRegistry.FLOAT);
	private static final TrackedData<Float> WY = DataTracker.registerData(BaseballEntity.class, TrackedDataHandlerRegistry.FLOAT);
	private static final TrackedData<Float> WZ = DataTracker.registerData(BaseballEntity.class, TrackedDataHandlerRegistry.FLOAT);
	private static final TrackedData<Integer> GUIDE = DataTracker.registerData(BaseballEntity.class, TrackedDataHandlerRegistry.INTEGER);
	private static final TrackedData<BlockPos> SOURCE = DataTracker.registerData(BaseballEntity.class, TrackedDataHandlerRegistry.BLOCK_POS);
	private static final TrackedData<Vector3f> OFFSET = DataTracker.registerData(BaseballEntity.class, TrackedDataHandlerRegistry.VECTOR3F);
	private static final TrackedData<Vector3f> VELOCITY = DataTracker.registerData(BaseballEntity.class, TrackedDataHandlerRegistry.VECTOR3F);
	private static final TrackedData<Vector3f> SPIN = DataTracker.registerData(BaseballEntity.class, TrackedDataHandlerRegistry.VECTOR3F);
	private Flight flight = new Flight(BaseballPhysics.ZERO, BaseballPhysics.ZERO);
	private boolean recoverable;
	private int lifetime;
	private UUID batter, pitcher;
	private double launch;
	private boolean practice, counted;
	private BaseballPitchingMachineBlockEntity machine;
	private Practice.Round session;
	private long advanced = -1;
	private Vec3d origin;
	private Vec3d target;
	private double phase;

	public BaseballEntity(EntityType<? extends BaseballEntity> type, World world) {
		super(type, world);
	}

	// Vanilla scales culling distance by the 18 cm hitbox, shorter than the pitching lane.
	@Override
	public boolean shouldRender(double squaredDistance) {
		return squaredDistance < 160 * 160;
	}

	@Override
	protected void initDataTracker() {
		dataTracker.startTracking(WX, 0F);
		dataTracker.startTracking(WY, 0F);
		dataTracker.startTracking(WZ, 0F);
		dataTracker.startTracking(GUIDE, -1);
		dataTracker.startTracking(SOURCE, BlockPos.ORIGIN);
		dataTracker.startTracking(OFFSET, new Vector3f());
		dataTracker.startTracking(VELOCITY, new Vector3f());
		dataTracker.startTracking(SPIN, new Vector3f());
	}

	private static V vector(Vec3d v) { return new V(v.x, v.y, v.z); }
	private static Vec3d vec(V v) { return new Vec3d(v.x, v.y, v.z); }

	public Vec3d spin() {
		return new Vec3d(dataTracker.get(WX), dataTracker.get(WY), dataTracker.get(WZ));
	}

	public double phase(float partial) {
		return phase + partial * spin().length() / 20;
	}

	private void syncMotion() {
		setVelocity(vec(flight.velocity).multiply(0.05));
		dataTracker.set(WX, (float) flight.spin.x);
		dataTracker.set(WY, (float) flight.spin.y);
		dataTracker.set(WZ, (float) flight.spin.z);
	}

	public void pitch(PlayerEntity player, BaseballPitchType type, int ticks) {
		setPosition(player.getEyePos().add(0, -0.19, 0));
		recoverable = !player.isCreative();
		flight = BaseballPhysics.pitch(type, ticks, vector(player.getRotationVec(1)));
		syncMotion();
	}

	public Flight flight() { return flight; }
	public boolean advancedThisTick() { return advanced == getWorld().getTime(); }

	public int guideId() { return dataTracker.get(GUIDE); }

	public Vec3d releasePoint() {
		Vector3f offset = dataTracker.get(OFFSET);
		return Vec3d.of(dataTracker.get(SOURCE)).add(offset.x, offset.y, offset.z);
	}

	public Flight releaseFlight() {
		Vector3f v = dataTracker.get(VELOCITY), w = dataTracker.get(SPIN);
		return new Flight(new V(v.x,v.y,v.z), new V(w.x,w.y,w.z));
	}

	public static boolean fire(ServerWorld world, Vec3d start, Vec3d goal, BaseballPitchType type,
			double speed, LivingEntity pitcher) {
		Flight release = Practice.aim(vector(goal.subtract(start)), type, speed, false);
		return release != null && spawn(world,start,release,pitcher,null,null) != null;
	}

	public static BaseballEntity firePrepared(ServerWorld world, Practice.Pitch pitch,
			BaseballPitchingMachineBlockEntity machine, Practice.Round session) {
		return spawn(world,vec(pitch.start),pitch.flight,null,machine,session);
	}

	private static BaseballEntity spawn(ServerWorld world, Vec3d start, Flight release, LivingEntity pitcher,
			BaseballPitchingMachineBlockEntity machine, Practice.Round session) {
		BaseballEntity ball = new BaseballEntity(Baseball.ENTITY, world);
		ball.setPosition(start.add(0,-0.09,0));
		ball.flight = release;
		ball.practice = machine != null;
		ball.recoverable = pitcher != null;
		if (machine != null && machine.batterId() >= 0) {
			ball.dataTracker.set(SOURCE, machine.getPos());
			ball.dataTracker.set(OFFSET, start.subtract(Vec3d.of(machine.getPos())).toVector3f());
			ball.dataTracker.set(VELOCITY, vec(release.velocity).toVector3f());
			ball.dataTracker.set(SPIN, vec(release.spin).toVector3f());
			ball.dataTracker.set(GUIDE, machine.batterId());
		}
		ball.pitcher = pitcher == null ? null : pitcher.getUuid();
		ball.machine = machine;
		ball.session = session;
		ball.syncMotion();
		if (!LoadedArea.loaded(world, ball.getBoundingBox()) || !world.spawnEntity(ball)) return null;
		ball.playSound(Baseball.THROW, 1.5F, 1);
		return ball;
	}

	public void applyHit(LivingEntity hitter, BaseballHitResult hit, Vec3d forward) {
		if (getWorld().isClient || hit.kind == BaseballHitResult.Kind.SWING_MISS) return;
		dataTracker.set(GUIDE, -1);
		flight = hit.flight(vector(forward));
		syncMotion();
		batter = hitter.getUuid();
		launch = hit.launchAngle;
		boolean sweet = hit.kind == BaseballHitResult.Kind.HOME_RUN;
		if (hit.kind != BaseballHitResult.Kind.FOUL && !counted) {
			counted = true;
			if (machine != null) machine.score(session, false);
			if (!sweet && !(hitter instanceof PlayerEntity) && hit.kind == BaseballHitResult.Kind.LINE_DRIVE) {
				java.util.List<UUID> participants = pitcher == null
						? java.util.Collections.emptyList()
						: java.util.Collections.singletonList(pitcher);
				MaidSpeech.say((ServerWorld) getWorld(), hitter.getBlockPos(), Game.BASEBALL, hitter, Line.HAPPY, false, null, participants);
			}
		}
		origin = getPos();
		playSound(Baseball.CRACK, sweet ? 1.2F : 0.75F, sweet ? 1.12F : 0.82F);
		((ServerWorld) getWorld()).spawnParticles(ParticleTypes.CRIT, getX(), getY()+0.09, getZ(), 8, 0.08, 0.08, 0.08, 0.12);
	}

	@Override
	public void updateTrackedPositionAndAngles(double x, double y, double z, float yaw, float pitch, int steps, boolean interpolate) {
		target = new Vec3d(x, y, z);
	}

	@Override
	public void tick() {
		if (!getWorld().isClient && !getWorld().isChunkLoaded(getBlockPos())) return;
		super.tick();
		if (getWorld().isClient) {
			phase += spin().length() / 20;
			if (target != null) setPosition(getPos().lerp(target, 0.86));
			return;
		}
		if (++lifetime > 1200) {
			discard();
			return;
		}
		ServerWorld world = (ServerWorld) getWorld();
		advanced = world.getTime();
		for (int i = 0; i < BaseballPhysics.STEPS; i++) {
			Vec3d start = getPos();
			flight = flight.step();
			Vec3d delta = vec(flight.velocity).multiply(BaseballPhysics.DT);
			move(MovementType.SELF, delta);
			Vec3d actual = getPos().subtract(start);
			Vec3d center = start.add(0, 0.09, 0);
			if (BattingServer.contact(this, center, actual, i, flight)
					|| PracticeActors.contact(this, center, actual, i, flight)) continue;
			if (batter != null && distance() >= 110) announce(world, false);
			if (catchBall(world, center, actual)) return;
			if (batter != null || flight.velocity.length() > 30 && i % 2 == 0) {
				world.spawnParticles(batter != null ? ParticleTypes.END_ROD : ParticleTypes.CRIT,
						getX(), getY() + 0.09, getZ(), 1, 0, 0, 0, 0);
			}
			if (Math.abs(delta.x - actual.x) > 1e-7) bounce(new V(-Math.signum(delta.x), 0, 0));
			if (Math.abs(delta.z - actual.z) > 1e-7) bounce(new V(0, 0, -Math.signum(delta.z)));
			if (Math.abs(delta.y - actual.y) > 1e-7) {
				bounce(new V(0, -Math.signum(delta.y), 0));
				if (delta.y < 0) {
					if (flight.velocity.length() < 0.1) {
						if (recoverable) dropItem(Baseball.BALL);
						discard();
						return;
					}
				}
			}
		}
		syncMotion();
	}

	private void bounce(V normal) {
		dataTracker.set(GUIDE, -1);
		BlockPos pos = BlockPos.ofFloored(getPos().add(0, 0.09, 0).subtract(vec(normal).multiply(0.091)));
		BlockState block = LoadedBlocks.stateOrAir(getWorld(), pos);
		if (batter != null) {
			boolean board = block.isOf(Baseball.BOARD);
			if (board) BaseballHomeRunBoardBlock.flash((ServerWorld) getWorld(), pos);
			announce((ServerWorld) getWorld(), board);
			batter = null;
		}
		Surface surface = block.isOf(Blocks.GRASS_BLOCK) ? Surface.GRASS
				: isDirt(block) ? Surface.DIRT : Surface.HARD;
		flight = flight.collide(normal, surface);
	}

	private static boolean isDirt(BlockState block) {
		return block.isOf(Blocks.DIRT) || block.isOf(Blocks.COARSE_DIRT)
				|| block.isOf(Blocks.ROOTED_DIRT) || block.isOf(Blocks.PODZOL)
				|| block.isOf(Blocks.MYCELIUM) || block.isOf(Blocks.MUD)
				|| block.isOf(Blocks.MOSS_BLOCK) || block.isOf(Blocks.MUDDY_MANGROVE_ROOTS);
	}

	private boolean catchBall(ServerWorld world, Vec3d start, Vec3d delta) {
		for (PlayerEntity player : world.getPlayers()) {
			if (BattingServer.active(player) || player.isSpectator() || !player.isAlive() || player.squaredDistanceTo(this) > 16) continue;
			Hand hand = player.getMainHandStack().isOf(Baseball.GLOVE) ? Hand.MAIN_HAND : Hand.OFF_HAND;
			if (!BaseballPhysics.canCatch(player.getStackInHand(hand).isOf(Baseball.GLOVE),
					vector(start.subtract(player.getEyePos())), vector(delta), vector(player.getRotationVec(1)))
					|| !player.canSee(this)) continue;
			player.swingHand(hand, true);
			playSound(Baseball.CATCH, 1, 1);
			Hand free = hand == Hand.MAIN_HAND ? Hand.OFF_HAND : Hand.MAIN_HAND;
			ItemStack caught = new ItemStack(Baseball.BALL);
			if (practice) {
				announce(world, false);
				discard();
				return true;
			}
			if (player.getStackInHand(free).isEmpty()) {
				player.setStackInHand(free, caught);
			} else if (recoverable || !player.isCreative() || !player.getInventory().contains(caught)) {
				player.getInventory().offerOrDrop(caught);
			}
			announce(world, false);
			discard();
			return true;
		}
		return false;
	}

	private double distance() {
		return Math.hypot(getX()-origin.x, getZ()-origin.z);
	}

	private void announce(ServerWorld world, boolean board) {
		if (batter == null || !Practice.homer(true, true, board, distance(), launch)) return;
		long distance = Math.round(distance());
		if (machine != null) {
			if (!counted) machine.score(session, false);
			machine.score(session, true);
			machine = null;
		}
		world.spawnParticles(ParticleTypes.FIREWORK, getX(), getY(), getZ(), 52, 0.6, 0.6, 0.6, 0.18);
		world.playSound(null, origin.x, origin.y, origin.z, SoundEvents.ENTITY_PLAYER_LEVELUP, SoundCategory.PLAYERS, 0.68F, 1.08F);
		java.util.List<UUID> baseballParticipants = new java.util.ArrayList<UUID>();
		if (batter != null) baseballParticipants.add(batter);
		if (pitcher != null) baseballParticipants.add(pitcher);
		Entity hitter = world.getEntity(batter);
		if (hitter != null && !(hitter instanceof PlayerEntity))
			MaidSpeech.say(world, BlockPos.ofFloored(origin), Game.BASEBALL, hitter, Line.HAPPY, true, null, baseballParticipants);
		Entity thrower = pitcher == null ? null : world.getEntity(pitcher);
		if (thrower != null) MaidSpeech.say(world, BlockPos.ofFloored(origin), Game.BASEBALL, thrower, Line.LOSE, true, null, baseballParticipants);
		for (PlayerEntity player : world.getPlayers()) {
			if (player.getUuid().equals(batter) || player.squaredDistanceTo(origin) < 4096) {
				player.sendMessage(Text.translatable("baseball.ballsports.home_run", distance).formatted(net.minecraft.util.Formatting.GOLD), true);
			}
		}
		batter = null;
	}

	@Override
	protected void writeCustomDataToNbt(NbtCompound nbt) {
		nbt.putBoolean("Practice", practice);
		nbt.putDouble("Launch", launch);
		nbt.putBoolean("Recoverable", recoverable);
		nbt.putInt("Lifetime", lifetime);
		nbt.putDouble("SpinX", flight.spin.x);
		nbt.putDouble("SpinY", flight.spin.y);
		nbt.putDouble("SpinZ", flight.spin.z);
		if (batter != null) {
			nbt.putUuid("Batter", batter);
			nbt.putDouble("OriginX", origin.x);
			nbt.putDouble("OriginY", origin.y);
			nbt.putDouble("OriginZ", origin.z);
		}
	}

	@Override
	protected void readCustomDataFromNbt(NbtCompound nbt) {
		practice = nbt.getBoolean("Practice");
		launch = nbt.getDouble("Launch");
		recoverable = nbt.getBoolean("Recoverable");
		lifetime = nbt.getInt("Lifetime");
		flight = new Flight(vector(getVelocity()).scale(20),
				new V(nbt.getDouble("SpinX"), nbt.getDouble("SpinY"), nbt.getDouble("SpinZ")));
		if (nbt.containsUuid("Batter")) {
			batter = nbt.getUuid("Batter");
			origin = new Vec3d(nbt.getDouble("OriginX"), nbt.contains("OriginY") ? nbt.getDouble("OriginY") : getY(), nbt.getDouble("OriginZ"));
		}
		syncMotion();
	}
}
