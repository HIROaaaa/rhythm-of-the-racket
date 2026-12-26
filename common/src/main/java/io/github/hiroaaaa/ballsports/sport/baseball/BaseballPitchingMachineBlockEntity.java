package io.github.hiroaaaa.ballsports.sport.baseball;

import io.github.hiroaaaa.ballsports.BallSportsMod;
import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;
import io.github.hiroaaaa.ballsports.sport.baseball.core.BaseballPhysics.V;
import io.github.hiroaaaa.ballsports.sport.baseball.core.BaseballPitchType;
import io.github.hiroaaaa.ballsports.sport.baseball.core.Practice;
import io.github.hiroaaaa.ballsports.sport.baseball.entity.BaseballEntity;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.state.property.Properties;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;

public final class BaseballPitchingMachineBlockEntity extends BlockEntity {
	public static final Identifier OPEN = BallSportsMod.id("pitch_open"), CONFIG = BallSportsMod.id("pitch_config");
	public static final Identifier PREVIEW = BallSportsMod.id("pitch_preview");
	public static final int[] OPTIONS = {4, 5, 3, 4};
	private static final Set<BaseballPitchingMachineBlockEntity> LOADED = Collections.newSetFromMap(new WeakHashMap<>());
	private int[] settings = {1, 0, 0, 1};
	private Practice.Round round;
	private int light;
	private LivingEntity batter;
	private ServerPlayerEntity viewer;
	private BaseballEntity launched;

	public BaseballPitchingMachineBlockEntity(BlockPos pos, BlockState state) {
		super(Baseball.MACHINE_TYPE, pos, state);
	}

	public static void register() {
		BallSportsServices.PLATFORM.registerC2S(CONFIG, (server, player, buf) -> {
			BlockPos pos = buf.readBlockPos();
			int[] options = buf.readIntArray(4);
			boolean run = buf.readBoolean();
			if (!valid(options)) return;
			server.execute(() -> {
				if (player.isSpectator() || !player.canModifyBlocks() || player.squaredDistanceTo(Vec3d.ofCenter(pos)) > 36
						|| !player.getWorld().isChunkLoaded(pos) || !player.getWorld().canPlayerModifyAt(player, pos)) return;
				BlockEntity be = player.getWorld().getBlockEntity(pos);
				if (be instanceof BaseballPitchingMachineBlockEntity) {
					BaseballPitchingMachineBlockEntity machine = (BaseballPitchingMachineBlockEntity) be;
					machine.settings = options;
					machine.arm(run);
				}
			});
		});
	}

	private static boolean valid(int[] values) {
		if (values.length != OPTIONS.length) return false;
		for (int i = 0; i < values.length; i++) if (values[i] < 0 || values[i] >= OPTIONS[i]) return false;
		return true;
	}

	void open(ServerPlayerEntity player) {
		BallSportsServices.PLATFORM.sendToPlayer(player, OPEN, buf -> {
			buf.writeBlockPos(pos);
			buf.writeIntArray(settings);
			buf.writeBoolean(round != null);
		});
	}

	private void clearPreview() {
		if (round != null) round.cancel();
		if (viewer != null && !viewer.isRemoved()) {
			BallSportsServices.PLATFORM.sendToPlayer(viewer, PREVIEW, buf -> {
				buf.writeBlockPos(pos);
				buf.writeVarInt(0);
			});
		}
		viewer = null;
		launched = null;
	}

	@Override
	public void setWorld(World world) {
		super.setWorld(world);
		if (world instanceof ServerWorld) LOADED.add(this);
	}

	@Override
	public void markRemoved() {
		LOADED.remove(this);
		clearPreview();
		batter = null;
		super.markRemoved();
	}

	public void arm(boolean run) {
		clearPreview();
		round = run ? new Practice.Round() : null;
		batter = null;
		light = 0;
		markDirty();
	}

	@Override
	protected void writeNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup lookup) {
		super.writeNbt(nbt, lookup);
		nbt.putIntArray("Settings", settings);
		nbt.putBoolean("Armed", round != null);
		if (round != null) {
			nbt.putInt("Pitches", round.pitches);
			nbt.putInt("Hits", round.hits);
			nbt.putInt("Homers", round.homers);
		}
	}

	@Override
	public void readNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup lookup) {
		super.readNbt(nbt, lookup);
		clearPreview();
		batter = null;
		int[] options = nbt.getIntArray("Settings");
		if (valid(options)) settings = options;
		round = nbt.getBoolean("Armed") ? new Practice.Round() : null;
		if (round != null) {
			round.pitches = nbt.getInt("Pitches");
			round.hits = nbt.getInt("Hits");
			round.homers = nbt.getInt("Homers");
		}
	}

	public int batterId() { return batter instanceof PlayerEntity ? batter.getId() : -1; }

	public Direction facing() { return getCachedState().get(Properties.HORIZONTAL_FACING); }

	public Vec3d plate() {
		return Vec3d.ofBottomCenter(pos.offset(facing(), Practice.MACHINE));
	}

	public static BaseballPitchingMachineBlockEntity nearest(World world, Vec3d feet) {
		BaseballPitchingMachineBlockEntity best = null;
		double range = 12*12;
		for (BaseballPitchingMachineBlockEntity m : LOADED) {
			if (m.isRemoved() || m.world != world || !world.isChunkLoaded(m.pos)) continue;
			double distance = m.plate().squaredDistanceTo(feet);
			if (distance < range) {
				range = distance;
				best = m;
			}
		}
		return best;
	}

	static void tick(World world, BlockPos pos, BlockState state, BaseballPitchingMachineBlockEntity machine) {
		if (machine.round == null && machine.light == 0 && !state.get(Properties.LIT)) return;
		if (!world.isChunkLoaded(pos)) return;
		if (machine.round != null) machine.advance((ServerWorld) world);
		boolean lit = machine.light > 0;
		if (lit) machine.light--;
		if (state.get(Properties.LIT) != lit) world.setBlockState(pos, state.with(Properties.LIT, lit), Block.NOTIFY_LISTENERS);
	}

	private static V vector(Vec3d p) { return new V(p.x,p.y,p.z); }

	private void prepare(ServerWorld server, Vec3d out) {
		int tier = settings[0];
		V spread = Practice.scatter(server.random.nextDouble()*2-1, server.random.nextDouble()*2-1, tier);
		Vec3d start = Vec3d.ofBottomCenter(pos).add(out.multiply(0.68)).add(0,0.72,0);
		Vec3d forward = PracticeActors.forward(batter);
		Vec3d across = forward.crossProduct(new Vec3d(0,1,0));
		Vec3d goal = PracticeActors.zone(batter).add(across.multiply(spread.x)).add(0,spread.y,0);
		int type = settings[1] == 4 ? server.random.nextInt(4) : settings[1];
		Vec3d origin = start.subtract(batter.getPos());
		Practice.Pitch plan = round.prepare(vector(start),vector(goal),BaseballPitchType.values()[type],
				tier,vector(forward).scale(-1),origin.dotProduct(forward)-0.54);
		if (plan == null || plan.samples.isEmpty() || !(batter instanceof ServerPlayerEntity)) return;
		viewer = (ServerPlayerEntity) batter;
		// Preserve double precision and the exact plate-plane intersection through release.
		BallSportsServices.PLATFORM.sendToPlayer(viewer, PREVIEW, buf -> {
			buf.writeBlockPos(pos);
			buf.writeVarInt(plan.samples.size());
			for (V point : plan.samples) {
				buf.writeDouble(origin.x+point.x);
				buf.writeDouble(origin.y+point.y);
				buf.writeDouble(origin.z+point.z);
			}
		});
	}

	private void advance(ServerWorld server) {
		Vec3d plate = plate();
		Vec3d out = Vec3d.of(facing().getVector());
		LivingEntity ready = PracticeActors.ready(server, plate);
		if (ready != null && batter == null) batter = ready;
		boolean present = ready != null && ready == batter;
		if (!present || launched != null && (!launched.isAlive() || launched.guideId() < 0
				|| launched.getPos().subtract(batter.getPos()).dotProduct(PracticeActors.forward(batter)) <= 0.54)) {
			clearPreview();
		}
		int limit = Practice.LIMITS[settings[2]];
		Practice.Round.Event event = round.advance(present, limit, Practice.INTERVALS[settings[3]]);
		if (!present && (limit == 0 || round.pitches < limit)) batter = null;
		if (event == Practice.Round.Event.BEEP) {
			if (!round.prepared()) prepare(server,out);
			light = 5;
			server.playSound(null, pos, SoundEvents.BLOCK_NOTE_BLOCK_PLING.value(), SoundCategory.BLOCKS, 0.60F, 1.55F);
		} else if (event == Practice.Round.Event.FIRE) {
			Practice.Pitch plan = round.take();
			if (plan != null) launched = BaseballEntity.firePrepared(server,plan,this,round);
			if (launched == null) clearPreview();
			light = 3;
			markDirty();
		} else if (event == Practice.Round.Event.END) {
			for (PlayerEntity p : server.getPlayers()) {
				if (p.squaredDistanceTo(plate) < 900) p.sendMessage(Text.translatable("baseball.ballsports.round",
						round.pitches, round.hits, round.homers), false);
			}
			arm(false);
		}
	}

	public void score(Practice.Round session, boolean homer) {
		if (session == null || session != round || isRemoved()) return;
		if (homer) round.homers++;
		else round.hits++;
		markDirty();
	}
}
