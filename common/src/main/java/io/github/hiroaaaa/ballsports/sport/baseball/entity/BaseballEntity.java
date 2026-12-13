package io.github.hiroaaaa.ballsports.sport.baseball.entity;

import io.github.hiroaaaa.ballsports.sport.baseball.Baseball;
import io.github.hiroaaaa.ballsports.sport.baseball.BattingServer;
import io.github.hiroaaaa.ballsports.sport.baseball.core.BaseballHitResult;
import io.github.hiroaaaa.ballsports.sport.baseball.core.BaseballPhysics;
import io.github.hiroaaaa.ballsports.sport.baseball.core.BaseballPhysics.Flight;
import io.github.hiroaaaa.ballsports.sport.baseball.core.BaseballPhysics.Surface;
import io.github.hiroaaaa.ballsports.sport.baseball.core.BaseballPhysics.V;
import io.github.hiroaaaa.ballsports.sport.baseball.core.BaseballPitchType;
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
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.text.Text;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

import java.util.UUID;

public final class BaseballEntity extends Entity {
	private static final TrackedData<Float> WX = DataTracker.registerData(BaseballEntity.class, TrackedDataHandlerRegistry.FLOAT);
	private static final TrackedData<Float> WY = DataTracker.registerData(BaseballEntity.class, TrackedDataHandlerRegistry.FLOAT);
	private static final TrackedData<Float> WZ = DataTracker.registerData(BaseballEntity.class, TrackedDataHandlerRegistry.FLOAT);
	private Flight flight = new Flight(BaseballPhysics.ZERO, BaseballPhysics.ZERO);
	private boolean recoverable;
	private int lifetime;
	private UUID batter;
	private Vec3d origin;
	private Vec3d target;
	private double phase;

	public BaseballEntity(EntityType<? extends BaseballEntity> type, World world) {
		super(type, world);
	}

	@Override
	protected void initDataTracker(DataTracker.Builder builder) {
		builder.add(WX, 0F).add(WY, 0F).add(WZ, 0F);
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

	public void applyHit(PlayerEntity hitter, BaseballHitResult hit, Vec3d forward) {
		if (getWorld().isClient || hit.kind == BaseballHitResult.Kind.SWING_MISS) return;
		flight = hit.flight(vector(forward));
		syncMotion();
		batter = hit.kind == BaseballHitResult.Kind.HOME_RUN ? hitter.getUuid() : null;
		origin = getPos();
		playSound(Baseball.CRACK, batter == null ? 0.75F : 1.2F, batter == null ? 0.82F : 1.12F);
		((ServerWorld) getWorld()).spawnParticles(ParticleTypes.CRIT, getX(), getY()+0.09, getZ(), 8, 0.08, 0.08, 0.08, 0.12);
	}

	@Override
	public void updateTrackedPositionAndAngles(double x, double y, double z, float yaw, float pitch, int steps) {
		target = new Vec3d(x, y, z);
	}

	@Override
	public void tick() {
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
		for (int i = 0; i < BaseballPhysics.STEPS; i++) {
			Vec3d start = getPos();
			flight = flight.step();
			Vec3d delta = vec(flight.velocity).multiply(BaseballPhysics.DT);
			move(MovementType.SELF, delta);
			Vec3d actual = getPos().subtract(start);
			Vec3d center = start.add(0, 0.09, 0);
			if (BattingServer.contact(this, center, actual, i, flight)) continue;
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
					announce(world);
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
		BlockPos pos = BlockPos.ofFloored(getPos().add(0, 0.09, 0).subtract(vec(normal).multiply(0.091)));
		BlockState block = getWorld().getBlockState(pos);
		Surface surface = block.isOf(Blocks.GRASS_BLOCK) ? Surface.GRASS
				: block.isIn(BlockTags.DIRT) ? Surface.DIRT : Surface.HARD;
		flight = flight.collide(normal, surface);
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
			if (player.getStackInHand(free).isEmpty()) {
				player.setStackInHand(free, caught);
			} else if (recoverable || !player.isCreative() || !player.getInventory().contains(caught)) {
				player.getInventory().offerOrDrop(caught);
			}
			announce(world);
			discard();
			return true;
		}
		return false;
	}

	private void announce(ServerWorld world) {
		if (batter == null) return;
		long distance = Math.round(Math.hypot(getX() - origin.x, getZ() - origin.z));
		for (PlayerEntity player : world.getPlayers()) {
			if (player.getUuid().equals(batter) || player.squaredDistanceTo(origin) < 4096) {
				player.sendMessage(Text.translatable("baseball.ballsports.home_run", distance).formatted(net.minecraft.util.Formatting.GOLD), true);
			}
		}
		batter = null;
	}

	@Override
	protected void writeCustomDataToNbt(NbtCompound nbt) {
		nbt.putBoolean("Recoverable", recoverable);
		nbt.putInt("Lifetime", lifetime);
		nbt.putDouble("SpinX", flight.spin.x);
		nbt.putDouble("SpinY", flight.spin.y);
		nbt.putDouble("SpinZ", flight.spin.z);
		if (batter != null) {
			nbt.putUuid("Batter", batter);
			nbt.putDouble("OriginX", origin.x);
			nbt.putDouble("OriginZ", origin.z);
		}
	}

	@Override
	protected void readCustomDataFromNbt(NbtCompound nbt) {
		recoverable = nbt.getBoolean("Recoverable");
		lifetime = nbt.getInt("Lifetime");
		flight = new Flight(vector(getVelocity()).scale(20),
				new V(nbt.getDouble("SpinX"), nbt.getDouble("SpinY"), nbt.getDouble("SpinZ")));
		if (nbt.containsUuid("Batter")) {
			batter = nbt.getUuid("Batter");
			origin = new Vec3d(nbt.getDouble("OriginX"), getY(), nbt.getDouble("OriginZ"));
		}
		syncMotion();
	}
}
