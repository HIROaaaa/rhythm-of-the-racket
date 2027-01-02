package io.github.hiroaaaa.ballsports.sport.pingpong.entity;


import io.github.hiroaaaa.ballsports.core.util.LoadedArea;
import io.github.hiroaaaa.ballsports.core.util.LoadedBlocks;
import io.github.hiroaaaa.ballsports.core.match.MatchBallHelper;
import io.github.hiroaaaa.ballsports.core.match.SportType;
import io.github.hiroaaaa.ballsports.core.match.ScoreboardBlockEntity;
import io.github.hiroaaaa.ballsports.core.match.ScoreboardMatchRegistry;
import io.github.hiroaaaa.ballsports.core.registry.ModEntities;
import io.github.hiroaaaa.ballsports.BallSportsMod;
import io.github.hiroaaaa.ballsports.sport.pingpong.block.GiantPingPongTableBlock;
import io.github.hiroaaaa.ballsports.core.registry.ModBlocks;
import io.github.hiroaaaa.ballsports.sport.pingpong.block.PingPongTableBlock;
import io.github.hiroaaaa.ballsports.sport.pingpong.equipment.RubberType;
import io.github.hiroaaaa.ballsports.core.net.ModNetworking;
import io.github.hiroaaaa.ballsports.sport.pingpong.equipment.PaddleProfileResolver;
import io.github.hiroaaaa.ballsports.sport.pingpong.physics.PaddlePhysicsProfile;
import io.github.hiroaaaa.ballsports.sport.pingpong.physics.PingPongBallistics;
import io.github.hiroaaaa.ballsports.sport.pingpong.physics.PingPongContact;
import io.github.hiroaaaa.ballsports.sport.pingpong.physics.PingPongPhysics;
import io.github.hiroaaaa.ballsports.sport.pingpong.physics.PingPongRallyRules;
import io.github.hiroaaaa.ballsports.sport.pingpong.physics.PingPongSpinPhysics;
import io.github.hiroaaaa.ballsports.core.util.PlayerHand;
import io.github.hiroaaaa.ballsports.core.util.StrokeType;
import io.github.hiroaaaa.ballsports.sport.pingpong.physics.TableGeometry;
import net.minecraft.block.BlockState;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityDimensions;
import net.minecraft.entity.EntityPose;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.MovementType;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.data.TrackedData;
import net.minecraft.entity.data.TrackedDataHandlerRegistry;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.particle.DustParticleEffect;
import net.minecraft.particle.ParticleTypes;
import org.joml.Vector3f;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

import java.util.UUID;
import java.util.function.BiConsumer;

/**
 * 乒乓球实体。
 *
 * 【服务端权威】飞行、马格努斯偏转、弹跳、自旋衰减全部只在服务端 tick 里算，
 * 客户端不跑物理，只接收 / 插值，所以多人联机时所有人看到的球完全一致。
 *
 * 【速度为什么自己存一份】原版 {@code Entity#move} 在碰撞时会把实体速度清零
 * （碰撞后落地瞬间的真实速度会被抹掉，导致无法计算真实反弹）。
 * 所以物理量存在 {@link #physicsVelocity} 里，原版速度只用于追踪同步与渲染。
 *
 * 同步策略：
 * - 位置 / 朝向：原版实体追踪自动同步（trackedUpdateRate = 1）；
 * - 自旋：TrackedData&lt;Float&gt;×3 自动同步（客户端用来做旋转特效与渲染）；
 * - 速度：击球瞬间用自定义 S2C 包补一发（见 ModNetworking#broadcastBallMotion）。
 */
public class PingPongBallEntity extends Entity {

	// ---- 同步数据：自旋（客户端渲染用） ----
	private static final TrackedData<Float> SPIN_X =
			DataTracker.registerData(PingPongBallEntity.class, TrackedDataHandlerRegistry.FLOAT);
	private static final TrackedData<Float> SPIN_Y =
			DataTracker.registerData(PingPongBallEntity.class, TrackedDataHandlerRegistry.FLOAT);
	private static final TrackedData<Float> SPIN_Z =
			DataTracker.registerData(PingPongBallEntity.class, TrackedDataHandlerRegistry.FLOAT);
	/** 归一化上/下旋分量 [-1.5, +1.5]：+ = 上旋前冲下扎，- = 下旋漂浮削短 */
	private static final TrackedData<Float> TOP_SPIN =
			DataTracker.registerData(PingPongBallEntity.class, TrackedDataHandlerRegistry.FLOAT);
	/** 归一化侧旋分量 [-1.5, +1.5]：+ = 飞向击球者右侧弯弧，- = 飞向左侧弯弧 */
	private static final TrackedData<Float> SIDE_SPIN =
			DataTracker.registerData(PingPongBallEntity.class, TrackedDataHandlerRegistry.FLOAT);
	/** 怪球横向/纵向正弦晃动振幅 [0, 0.08]（长胶/生胶怪球） */
	private static final TrackedData<Float> WOBBLE_AMP =
			DataTracker.registerData(PingPongBallEntity.class, TrackedDataHandlerRegistry.FLOAT);
	/** 沉球/平击不转球中后段急坠偏置 [0, 0.14] */
	private static final TrackedData<Float> SINK_BIAS =
			DataTracker.registerData(PingPongBallEntity.class, TrackedDataHandlerRegistry.FLOAT);
	/**
	 * 是否正在「飞回」玩家。
	 *
	 * 【为什么必须同步给客户端】飞回期间服务端每 tick 以控制速度牵引球飞向玩家，
	 * 若不同步状态，客户端仍会按重力与马格努斯公式积分，导致视觉抖动。
	 */
	private static final TrackedData<Boolean> RETURNING =
			DataTracker.registerData(PingPongBallEntity.class, TrackedDataHandlerRegistry.BOOLEAN);
	/** 是否处于刚抛出的发球状态（从 toss 到第一次被球拍击中前为 true；用于发球时不触发自动辅助倾角）。 */
	private static final TrackedData<Boolean> AWAITING_SERVE =
			DataTracker.registerData(PingPongBallEntity.class, TrackedDataHandlerRegistry.BOOLEAN);
	/** 是否已分出胜负 / 落地结束本回合（落地、同侧连弹、自杀下网后置 true：立刻停球，1 秒后飞回背包）。 */
	private static final TrackedData<Boolean> POINT_ENDED =
			DataTracker.registerData(PingPongBallEntity.class, TrackedDataHandlerRegistry.BOOLEAN);
	/** 是否处于必杀高速暴扣飞行阶段（服务端与客户端同步强下扎马格努斯倍率，弹台后自动恢复常态）。 */
	private static final TrackedData<Boolean> SMASH_SHOT =
			DataTracker.registerData(PingPongBallEntity.class, TrackedDataHandlerRegistry.BOOLEAN);
	/** 球体视觉与碰撞箱缩放倍数（标准台 1.0F，巨型球台/无规则大乱斗自动放大至 2.5F）。 */
	private static final TrackedData<Float> BALL_SCALE =
			DataTracker.registerData(PingPongBallEntity.class, TrackedDataHandlerRegistry.FLOAT);
	/** 是否开启高空广角录屏高亮描边。 */
	private static final TrackedData<Boolean> HIGHLIGHT_GLOW =
			DataTracker.registerData(PingPongBallEntity.class, TrackedDataHandlerRegistry.BOOLEAN);
	/** 是否处于遮挡发球前期隐蔽飞行期（过网前隐藏视觉旋转与轨迹线索）。 */
	private static final TrackedData<Boolean> HIDDEN_SERVE_STEALTH =
			DataTracker.registerData(PingPongBallEntity.class, TrackedDataHandlerRegistry.BOOLEAN);
	/** 必杀超高速飞行阶段的下扎马格努斯倍率。 */
	public static final double SMASH_MAGNUS_BOOST = 3.0;

	/**
	 * 调试开关：设置环境变量 PINGPONG_TRACE=1 后，球每 tick 会把位置/速度打进日志，
	 * 用来核对弹跳轨迹（外部采样受服务器命令队列影响，根本对不齐 tick，这个才准）。
	 */
	private static final boolean TRACE = System.getenv("PINGPONG_TRACE") != null;
	private static final int TRACE_TICKS = 260;

	/** 击球后多少 tick 内不允许再次被击打（防止一拍多段连击把球卡在身上） */
	public static final int HIT_COOLDOWN_TICKS = 3;
	/** 单次未击打最长飞行时间（tick）：60 秒兜底清理，每次击球都会重置计时防止长多拍误回收 */
	public static final int MAX_LIFE_TICKS = 1200;
	// ---- 回合结束回收 ----
	/** 静止多少 tick 后开始「飞回」玩家（20 tick = 1 秒，让玩家看清楚球停在哪） */
	public static final int RETURN_DELAY_TICKS = 20;
	/** 飞回时的起始速度（格/tick）：快速干脆收回玩家/女仆背包 */
	public static final double RETURN_START_SPEED = 0.48;
	/** 飞回时每 tick 增加多少速度 */
	public static final double RETURN_ACCEL = 0.085;
	/** 飞回的最大速度（格/tick） */
	public static final double RETURN_MAX_SPEED = 1.30;
	/** 距目标眼睛多近算「接住了」（格） */
	public static final double RETURN_ARRIVE_DISTANCE = 0.95;

	/** 静止多久后自动消失（tick）。比「开始飞回」宽松得多：飞回失败（主人离线）时兜底。 */
	public static final int MAX_REST_TICKS = 200;
	/** 单步移动最大长度：把一 tick 的位移切碎，防止高速穿墙 */
	private static final double MAX_STEP = 0.2;
	/** 实体碰撞箱半宽/半高（与 ModEntities 0.20×0.20 同步） */
	private static final double HITBOX_HALF = 0.10;

	// ---- 击球参数（想改手感就动这几个数，改完必须跑 tools/calibrate_hit_speed.js 与 physics_sanity_check.js） ----
	/**
	 * 基础拍速（格/tick）：轻点一下的最低出球速度。
	 *
	 * 【参数来源】球台几何换算：半场 1.37、全场 2.74、网高 0.15（台面上方），
	 * 击球点约在台面上方 0.23 格、距球网 1.97 格、距远端台缘 3.34 格。
	 * 离线校准（{@code tools/calibrate_hit_speed.js} / {@code tools/calibrate_m76.js}）表明：
	 * 0.24~0.26 在常见仰角下难以过网，0.265~0.27 为低平球的物理可行下界，落点收在约 2.35~2.65 格区间。
	 */
	public static final double BASE_HIT_SPEED = 0.265;
	/** 蓄力加成：满力度额外增加的出球速度（格/tick），满力基础速度 0.31。 */
	public static final double CHARGE_SPEED_BONUS = 0.045;
	/** 借力系数：来球越快回球越快。0.25 会让「挡回去」的球也飞出球台，降到 0.10 */
	public static final double HIT_SPEED_INHERIT = 0.10;
	/** 客户端注入的球体轨迹/击球粒子开关提供器（避免实体类静态引用客户端设置类）。 */
	private static volatile java.util.function.BooleanSupplier clientTrailEnabled = () -> false;
	private static volatile java.util.function.BooleanSupplier clientHitParticlesEnabled = () -> false;

	public static void setClientVfxPredicates(java.util.function.BooleanSupplier trailEnabled,
											  java.util.function.BooleanSupplier hitParticlesEnabled) {
		clientTrailEnabled = trailEnabled != null ? trailEnabled : () -> false;
		clientHitParticlesEnabled = hitParticlesEnabled != null ? hitParticlesEnabled : () -> false;
	}

	/** 速度下限：3×5 格长球台发球/轻挡都能过网的最低球速 */
	public static final double MIN_HIT_SPEED = 0.35;
	/** 速度上限：0.78 格/tick 适配 5 格长球台高速拉冲 */
	public static final double MAX_HIT_SPEED = 0.78;
	/**
	 * 拍面后仰 / 前倾的最大角度（度）。
	 * 这里只负责**玩家能看到的拍面姿态**与自旋强度；出球仰角另由基准曲线 + 拍面偏移给出。
	 */
	public static final double MAX_TILT_DEGREES = 26.0;
	/** 绝对最低仰角（度）：低于它球会贴着台面走，视觉上像「滚」而不是「飞」 */
	public static final double MIN_LAUNCH_ELEVATION_DEGREES = 8.0;
	/**
	 * 基准起跳仰角：力度 0 → 29°，力度 1 → 17°，在不过网与不高飞之间取平衡弧线。
	 */
	public static final double LAUNCH_BASE_SLOW_DEGREES = 29.0;
	/** 力度 1 时的基准仰角（度）。 */
	public static final double LAUNCH_BASE_FAST_DEGREES = 17.0;
	/**
	 * 拍面额外贡献多少仰角（度）。
	 * 方向：**前倾（tilt>0，上旋/弧圈）压低弧线、后仰（tilt<0，下旋/搓削）抬高弧线**。
	 * 取值 12° 是脚本联合扫参结果（与 SPIN_SPEED_COUPLING=0.10 配对）：力度 0.5 时
	 * 上旋仰角 14°（落点 3.11 格、过网余量 0.09）、下旋 38°（落点 2.99 格、余量 0.33），
	 * 两者都在对面台面内，且上旋球落台后**前冲**、下旋球落台后**回缩**。
	 */
	public static final double PADDLE_ELEVATION_MAX_DEGREES = 12.0;
	/**
	 * 玩家视角俯仰还能额外影响多少度（只保留手感，弧线主体由基准曲线保证打得上台）
	 */
	public static final double AIM_PITCH_WEIGHT = 0.25;
	/**
	 * 玩家用滚轮最多能把拍面角调整多少度。
	 * 击球类型自带基准角（攻球 48°/46°、拉球 16°/17°、搓球 33°/32°、削球 42°/41°），
	 * 滚轮仅作 ±12° 微调，以免破坏接触模型的标定范围。
	 */
	public static final double PLAYER_TILT_MAX_DEGREES = 12.0;
	/**
	 * 玩家侧偏（Alt+滚轮）直接偏转出球方向的最大角度（度）。
	 *
	 * 若仅将侧偏输入挥拍方向，切向摩擦会主要将其转化为自旋而难以产生明显的水平变线。
	 * 因此将侧偏拆成两部分：
	 * <ul>
	 *   <li><b>本常量</b>：直接绕竖直轴旋转出球速度的水平方向，提供可见的左右变线；</li>
	 *   <li>{@link #SWING_SIDE_MAX_DEGREES}：偏转挥拍方向，负责产生侧旋弧线。</li>
	 * </ul>
	 * 仅取滚轮输入的侧偏分量参与偏转，正反手固有握姿偏置不额外引入横飘。
	 */
	public static final double PLAYER_SIDE_MAX_DEGREES = 15.0;
	/** 拍面前倾对出球速度的增益系数：前倾角度越大，出球速度越快；后仰越慢。 */
	public static final double TILT_SPEED_COUPLING = 0.18;
	/** 玩家侧偏最多让**挥拍方向**偏多少度（Alt+滚轮），负责产生侧旋（与上一条配对使用） */
	public static final double SWING_SIDE_MAX_DEGREES = 30.0;
	/** 击球后沿出球方向轻推的距离（格）：只为让球脱离玩家碰撞箱，见现象 A 的注释 */
	public static final double PADDLE_HIT_NUDGE = 0.15;
	/** 击球后把球抬高一点（格）：避免贴着地面/台面被判定成"滚球" */
	public static final double PADDLE_HIT_LIFT = 0.05;
	/**
	 * 球台台面的世界高度（格）。与 block/PingPongTableBlock 的碰撞箱一致：
	 * 台面在方块内 0.75 处、方块放在地面上 → 世界高度约 0.76。
	 * 这里单独放一份是为了让「出球可行性试算」不依赖方块类的加载。
	 */
	public static final double PINGPONG_TABLE_TOP_Y = 0.76;
	/**
	 * 自旋对球速的耦合：**上旋更快**（前冲弧圈：球被"抽"出去，出球速度本来就高），
	 * **下旋更慢**（搓/削：速度换转速，球慢慢飘过去）。用 1 + tilt×COUPLING。
	 * 取 0.10 而非更大的值：再大就会让上旋球出台（脚本扫参：0.15 时上旋落点 3.24 格已偏出台）。
	 */
	public static final double SPIN_SPEED_COUPLING = 0.10;
	/**
	 * 侧旋轴相对竖直方向的倾斜角（度）。
	 * 【物理约束】纯竖直轴自旋在水平地面上的接触点切向速度 ω×r 恒为 0，不会产生落地侧拐。
	 * 将侧旋轴写作 sin(θ)·up + cos(θ)·flat 后，竖直分量 sin(θ) 负责飞行阶段侧弯，
	 * 行进分量 cos(θ) 负责落地侧向搓动。
	 * 取 75°（配合 {@code tools/side_spin_sweep.js} 扫参）兼顾第一跳前的肉眼可见侧弯与落地侧拐。
	 */
	public static final double SIDE_AXIS_TILT_DEGREES = 75.0;
	private static final double SIDE_AXIS_TILT = Math.toRadians(SIDE_AXIS_TILT_DEGREES);
	/** 最大自旋（rad/tick） */
	public static final double MAX_SPIN = PingPongPhysics.MAX_SPIN;
	/**
	 * 贴地时自旋的额外每 tick 衰减。
	 * 【物理约束】地面接触会把自旋不断转化为切向冲量，若不施加额外衰减，
	 * 侧旋球会在地面反复侧向搓动滚出失真位移。0.85/tick 可使自旋在约 15 tick 内自然耗散。
	 */
	public static final double GROUND_SPIN_DECAY = 0.85;
	/** 贴地时的滚动阻力：水平速度每 tick 保留比例（乒乓球的滚动阻力很大，滚不远） */
	public static final double GROUND_ROLL_FRICTION = 0.96;

	// ---- 服务端状态 ----
	/**
	 * 自己维护的权威速度。原版 Entity#move 会在碰撞时清零实体速度，物理不能依赖它。
	 */
	private Vec3d physicsVelocity = Vec3d.ZERO;
	/** 自旋向量 ω（rad/tick）。服务端权威值，客户端请用 getSpin() 读同步值。 */
	private double spinX;
	private double spinY;
	private double spinZ;
	/** Stage 1 独立归一化旋转与怪球状态。 */
	private float topSpin;
	private float sideSpin;
	private float wobbleAmp;
	private float sinkBias;
	private int flightAge;
	private int lifeTicks;
	private int restTicks;
	private int hitCooldown;
	/**
	 * 出生后的若干 tick 里不与抛球者本人碰撞。
	 * 抛球点虽然在头顶上方，但球开始下落时正是玩家要击球的时候，贴身状态下
	 * 原版 {@code Entity#move} 会把玩家碰撞箱当墙，球会被"顶住"看着像卡在身上。
	 */
	private int noSelfCollisionTicks;
	private boolean spinDirty = true;
	private UUID ownerUuid;
	private UUID lastHitterUuid;
	private UUID serveOwnerUuid;
	private boolean trainingBall;
	private boolean maidOwnedBall;
	private BlockPos serveTable;
	// null 为旧存档或女仆用球，EMPTY 表示创造模式未扣物品。
	private ItemStack returnStack;
	/** 0 = 正常回合；1 = 发球后等待己方半台第 1 跳；2 = 己方已跳，等待过网落对方半台第 2 跳 */
	private int servePhase;
	private boolean netTouchedThisShot;
	private static BiConsumer<LivingEntity, ItemStack> nonPlayerReturnHandler;
	/** 飞回进度（tick）：仅服务端有意义，见 {@link #tickReturning(PersistenceType)} */
	private int returnTicks;
	/** 本回合结束后的静止倒计时（tick） */
	private int pointEndTicks;
	/** 最近一次在球台弹跳所在的半台（-1 / +1，0=尚未落台） */
	private int lastBounceSide;
	/** 最近一次击球时击球者所在半台（-1 / +1，0=无球台） */
	private int lastHitterSide;
	/** 当前这一拍击出后已在接球方半台弹跳次数（>=1 才允许合法回击，>=2 判死球） */
	private int receiverTableBounces;
	/** 回合死球锁：一旦判分结束，立即锁死直至飞回，绝不允许滞后挥拍复活或取消判分 */
	private boolean pointResolved;
	/** 上一次台面弹跳时刻，防止同一帧多子步误判成两跳 */
	private int lastTableBounceTick = -10;
	/** 当前这一拍是否发球出球（发球首跳允许落己方台面，否则不算己方失误） */
	private boolean hitByServe;
	/** 本拍击球是否使用了必杀模式（不随第一次落台清除，供回合结束判分与战报/成就读取） */
	private boolean pointHadSmash;
	/**
	 * 本回合归属的记分牌坐标（被记分赛参赛者击中时记下）。
	 *
	 * <p>击球时刻球仍紧贴球台，此时记录裁判记分牌坐标可保证即使必杀球飞出十余格后落点远离球台，
	 * 回合结束判分仍能准确定位该场比赛而不丢失判分。</p>
	 */
	private net.minecraft.util.math.BlockPos matchBoardPos;
	private boolean matchBall;
	private UUID matchSessionUuid;
	/** 双打/自由双人配合时：记录最近一次在本方负半区/正半区击球的队员 UUID，避免连击同一侧 */
	private UUID lastNegSideHitterUuid;
	private UUID lastPosSideHitterUuid;
	/** 客户端平滑插值状态：缓冲服务端位置包并在客户端 tick 边界按物理步进平滑融合，消除帧间卡顿 */
	private Vec3d clientTrackedPos = Vec3d.ZERO;
	private boolean hasClientTrackedPos;
	private boolean clientPosInitialized;
	/** 每次击球/弹台递增的版本号，供百名女仆共享轨迹预测缓存 O(1) 判定命中或失效。 */
	private int motionRevision = 1;
	/** 客户端最近一次应用权威运动包时的修订号与保护倒计时（防止延迟的旧位置包把刚击出的球拉回原地抖动）。 */
	private int clientMotionRevision = 0;
	private int clientMotionGraceTicks = 0;
	/** 同队防连击锁：大乱斗下一方击中球后短窗口内阻断同侧其他女仆/玩家重复挥拍。 */
	private long teamHitLockUntilTick = -1L;
	private int teamHitLockSide = 0;

	public PingPongBallEntity(EntityType<? extends PingPongBallEntity> entityType, World world) {
		super(entityType, world);
		// 重力由我们自己按 PingPongPhysics.GRAVITY 施加，这里只做标记
		this.setNoGravity(true);
		this.ignoreCameraFrustum = true;
	}

	// ==================================================================
	// 物理速度（自己维护，不被原版 move 破坏）
	// ==================================================================

	public Vec3d getPhysicsVelocity() {
		return this.physicsVelocity;
	}

	private void setPhysicsVelocity(Vec3d velocity) {
		this.physicsVelocity = velocity;
		// 同步给原版，用于实体追踪包与渲染
		this.setVelocity(velocity);
	}

	// ==================================================================
	// 生成
	// ==================================================================

	/** 抛出后多少 tick 内不与抛球者本人碰撞（贴身球会被自己的碰撞箱挡住） */
	private static final int NO_SELF_COLLISION_TICKS = 2;

	/** 抛球出手点：沿视线水平方向前移多少格（举在面前） */
	private static final double TOSS_FORWARD = 0.45;
	/** 抛球出手点比眼睛低多少格（手举在面前，略低于视线） */
	private static final double TOSS_DROP = 0.15;
	/** 身前被挡住时，向上重试的最大次数（每次 +0.15 格） */
	private static final int TOSS_RETRY_MAX = 4;

	/**
	 * 将球垂直上抛，供玩家在球落回身前时调好拍形发球。
	 *
	 * <p>出手点选在眼睛沿视线水平前方 0.45 格、低 0.15 格处（第一人称可见且不穿模），
	 * 同时水平初速度严格为 0，确保球从出手点垂直起落、不向前漂移。</p>
	 *
	 * @param verticalSpeed 竖直初速度（格/tick）。0.20~0.32 → 峰值约 0.67~1.7 格、滞空 13~21 tick
	 */
	/** 女仆发球：从女仆背包消耗 1 颗球抛出，回合结束后飞回女仆背包。 */
	public static PingPongBallEntity tossFromMaid(World world, LivingEntity maid, Vec3d forwardDir, double verticalSpeed) {
		return spawnTossedBall(world, maid, forwardDir, verticalSpeed, false, true);
	}

	/**
	 * 女仆陪练自动发球抛球（兼容旧调用）：不消耗球，且结束回收时不刷出额外球。
	 */
	public static PingPongBallEntity tossTraining(World world, LivingEntity thrower, double verticalSpeed) {
		return spawnTossedBall(world, thrower, null, verticalSpeed, true, false);
	}

	/** 抛球与对拉共用同一把发球锁。按开球时的台心归属，飞到邻台也不换桌。 */
	public static boolean hasLiveRally(PlayerEntity player) {
		World world = player.getWorld();
		UUID id = player.getUuid();
		ScoreboardBlockEntity board = ScoreboardMatchRegistry.findActiveMatchForParticipant(world, id);
		BlockPos table = tableKey(world, player.getPos());
		for (PingPongBallEntity ball : LoadedArea.entities(world, PingPongBallEntity.class,
				player.getBoundingBox().expand(64.0), b -> !b.isRemoved() && !b.isPointEnded() && !b.isReturning())) {
			if (PingPongRallyRules.blocksServe(id, ball.serveOwnerUuid, ball.lastHitterUuid,
					board != null && board == ball.rallyBoard(), table, ball.serveTable,
					player.squaredDistanceTo(ball))) return true;
		}
		return false;
	}

	private static BlockPos tableKey(World world, Vec3d pos) {
		TableGeometry.TableSpec table = TableGeometry.findTableSpec(world, pos);
		return table == null ? null : BlockPos.ofFloored(table.center);
	}

	public static PingPongBallEntity toss(World world, PlayerEntity player, double speed, ItemStack stack) {
		PingPongBallEntity ball = spawnTossedBall(world, player, null, speed, false, false);
		if (ball != null) {
			ball.returnStack = player.getAbilities().creativeMode ? ItemStack.EMPTY : stack.copyWithCount(1);
		}
		return ball;
	}

	private static PingPongBallEntity spawnTossedBall(World world, LivingEntity thrower, Vec3d explicitForward,
													  double verticalSpeed, boolean training, boolean maidOwned) {
		PingPongBallEntity ball = new PingPongBallEntity(ModEntities.PINGPONG_BALL, world);

		Vec3d dirSource = explicitForward != null ? explicitForward : thrower.getRotationVec(1.0F);
		Vec3d flat = new Vec3d(dirSource.x, 0.0, dirSource.z);
		flat = flat.lengthSquared() < 1.0e-6 ? new Vec3d(0.0, 0.0, 1.0) : flat.normalize();
		Vec3d base = thrower.getEyePos().add(flat.multiply(TOSS_FORWARD)).add(0.0, -TOSS_DROP, 0.0);

		// 身前被方块挡住（贴着墙、或面前就是球台/方块）时逐步抬高出手点，
		// 一路都放不下才退回「正上方」——保证球永远有地方出现，不会卡在方块里。
		Vec3d pos = base;
		boolean placed = false;
		for (int i = 0; i <= TOSS_RETRY_MAX; i++) {
			Vec3d candidate = base.add(0.0, 0.15 * i, 0.0);
			if (LoadedArea.space(world, ball, ball.getBoundingBox().offset(candidate.subtract(ball.getPos())))) {
				pos = candidate;
				placed = true;
				break;
			}
		}
		if (!placed) {
			pos = new Vec3d(thrower.getX(), thrower.getEyePos().y + 0.30, thrower.getZ());
		}

		if (!LoadedArea.loaded(world, ball.getBoundingBox().offset(pos.subtract(ball.getPos())))) {
			pos = Vec3d.ofBottomCenter(thrower.getBlockPos()).add(0, pos.y - thrower.getBlockPos().getY(), 0);
		}
		ball.refreshPositionAndAngles(pos.x, pos.y, pos.z, thrower.getYaw(), thrower.getPitch());
		ball.setOwner(thrower);
		ball.serveOwnerUuid = thrower.getUuid();
		ball.lastHitterUuid = thrower.getUuid();
		ball.trainingBall = training;
		ball.maidOwnedBall = maidOwned;
		ball.servePhase = 0;
		ball.netTouchedThisShot = false;
		ball.receiverTableBounces = 0;
		ball.pointResolved = false;
		// 水平分量严格为 0：这就是「纯垂直向上抛」（与出手点前移不冲突）。
		ball.setPhysicsVelocity(new Vec3d(0.0, verticalSpeed, 0.0));
		ball.setSpin(Vec3d.ZERO);
		ball.setSpinState(0.0F, 0.0F, 0.0F, 0.0F);
		ball.flightAge = 0;
		ball.setAwaitingServe(true);
		ball.noSelfCollisionTicks = NO_SELF_COLLISION_TICKS;
		if (!world.isClient && TableGeometry.findGiantTableNear(world, pos, 42.0) != null) {
			ball.setGiantBallMode(true);
		}
		ball.bumpMotionRevision();

		if (!world.isClient) ball.serveTable = tableKey(world, thrower.getPos());
		if (!world.spawnEntity(ball)) return null;
		if (!world.isClient) ScoreboardMatchRegistry.clearRallySmashNear(world, pos);
		return ball;
	}


	// ==================================================================
	// 数据同步
	// ==================================================================

	/**
	 * 生成包：服务端追踪器（EntityTrackerEntry）会调用它把实体推给客户端。
	 * 球没有额外的生成数据（自旋走 TrackedData），用原版通用生成包即可。
	 */
	@Override
	public net.minecraft.network.packet.Packet<net.minecraft.network.listener.ClientPlayPacketListener> createSpawnPacket() {
		return new net.minecraft.network.packet.s2c.play.EntitySpawnS2CPacket(this);
	}

	@Override
	protected void initDataTracker() {
		this.dataTracker.startTracking(SPIN_X, 0.0F);
		this.dataTracker.startTracking(SPIN_Y, 0.0F);
		this.dataTracker.startTracking(SPIN_Z, 0.0F);
		this.dataTracker.startTracking(TOP_SPIN, 0.0F);
		this.dataTracker.startTracking(SIDE_SPIN, 0.0F);
		this.dataTracker.startTracking(WOBBLE_AMP, 0.0F);
		this.dataTracker.startTracking(SINK_BIAS, 0.0F);
		this.dataTracker.startTracking(RETURNING, false);
		this.dataTracker.startTracking(AWAITING_SERVE, false);
		this.dataTracker.startTracking(POINT_ENDED, false);
		this.dataTracker.startTracking(SMASH_SHOT, false);
		this.dataTracker.startTracking(BALL_SCALE, 1.0F);
		this.dataTracker.startTracking(HIGHLIGHT_GLOW, false);
		this.dataTracker.startTracking(HIDDEN_SERVE_STEALTH, false);
	}

	@Override
	public void onTrackedDataSet(TrackedData<?> data) {
		super.onTrackedDataSet(data);
		if (BALL_SCALE.equals(data)) {
			this.calculateDimensions();
		}
	}

	@Override
	public EntityDimensions getDimensions(EntityPose pose) {
		return super.getDimensions(pose).scaled(this.getBallScale());
	}

	public float getBallScale() {
		float scale = this.dataTracker.get(BALL_SCALE);
		return scale > 0.1F ? scale : 1.0F;
	}

	public boolean isGiantScale() {
		return this.getBallScale() >= 1.5F;
	}

	public boolean isHighlightGlow() {
		return this.dataTracker.get(HIGHLIGHT_GLOW);
	}

	public void setGiantBallMode(boolean giant) {
		this.dataTracker.set(BALL_SCALE, giant ? 2.5F : 1.0F);
		this.dataTracker.set(HIGHLIGHT_GLOW, giant);
		this.setGlowing(giant);
		this.calculateDimensions();
	}

	public double hitboxHalf() {
		return HITBOX_HALF * this.getBallScale();
	}

	public int getMotionRevision() {
		return this.motionRevision;
	}

	public void bumpMotionRevision() {
		this.motionRevision++;
	}

	public boolean isTeamHitLocked(int teamSide, long worldTime) {
		return teamSide != 0 && this.teamHitLockSide == teamSide && worldTime <= this.teamHitLockUntilTick;
	}

	public void lockTeamHit(int teamSide, long worldTime, int durationTicks) {
		if (teamSide == 0) {
			return;
		}
		this.teamHitLockSide = teamSide;
		this.teamHitLockUntilTick = worldTime + durationTicks;
	}

	public PingPongPhysics.PhysicsScale currentPhysicsScale() {
		if (this.isGiantScale() || TableGeometry.findGiantTableNear(this.getWorld(), this.getPos(), 42.0) != null) {
			return PingPongPhysics.PhysicsScale.GIANT;
		}
		return PingPongPhysics.PhysicsScale.STANDARD;
	}

	/** 读取自旋：客户端读同步值，服务端读权威值。 */
	public Vec3d getSpin() {
		if (this.getWorld().isClient) {
			return new Vec3d(this.dataTracker.get(SPIN_X), this.dataTracker.get(SPIN_Y), this.dataTracker.get(SPIN_Z));
		}
		return new Vec3d(this.spinX, this.spinY, this.spinZ);
	}

	public void setSpin(Vec3d spin) {
		Vec3d clamped = PingPongPhysics.clampSpin(spin);
		this.spinX = clamped.x;
		this.spinY = clamped.y;
		this.spinZ = clamped.z;
		this.spinDirty = true;
		this.pushSpin();
	}

	public float getTopSpin() {
		return this.getWorld().isClient ? this.dataTracker.get(TOP_SPIN) : this.topSpin;
	}

	public float getSideSpin() {
		return this.getWorld().isClient ? this.dataTracker.get(SIDE_SPIN) : this.sideSpin;
	}

	public float getWobbleAmp() {
		return this.getWorld().isClient ? this.dataTracker.get(WOBBLE_AMP) : this.wobbleAmp;
	}

	public float getSinkBias() {
		return this.getWorld().isClient ? this.dataTracker.get(SINK_BIAS) : this.sinkBias;
	}

	public int getFlightAge() {
		return this.flightAge;
	}

	public boolean hasActiveSpinState() {
		float t = this.getTopSpin();
		float s = this.getSideSpin();
		return Math.abs(t) > 0.22F || Math.abs(s) > 0.22F
				|| this.getWobbleAmp() > 0.015F || this.getSinkBias() > 0.025F;
	}

	public void setSpinState(float topSpin, float sideSpin, float wobbleAmp, float sinkBias) {
		this.topSpin = PingPongSpinPhysics.clampSpin(topSpin);
		this.sideSpin = PingPongSpinPhysics.clampSpin(sideSpin);
		this.wobbleAmp = PingPongSpinPhysics.clampWobble(wobbleAmp);
		this.sinkBias = PingPongSpinPhysics.clampSinkBias(sinkBias);
		this.spinDirty = true;
		this.pushSpin();
	}

	/** 客户端收到 S2C 速度包时顺带覆盖一次自旋显示值。 */
	public void applyClientSpin(Vec3d spin) {
		this.spinX = spin.x;
		this.spinY = spin.y;
		this.spinZ = spin.z;
		this.spinDirty = true;
		this.pushSpin();
	}

	/**
	 * 客户端原子应用服务端发来的击球/弹跳运动状态（位置 + 速度 + 自旋 + 必杀标记 + 修订号），
	 * 彻底消除高速必杀球回击瞬间因实体追踪位置包与自定义速度包异步导致的「球在拍前抖一下」现象。
	 */
	public void applyAuthoritativeMotion(double x, double y, double z,
										 double vx, double vy, double vz,
										 Vec3d spin, boolean smashShot, int revision) {
		this.applyAuthoritativeMotion(x, y, z, vx, vy, vz, spin, smashShot, revision,
				this.getTopSpin(), this.getSideSpin(), this.getWobbleAmp(), this.getSinkBias(), this.flightAge);
	}

	public void applyAuthoritativeMotion(double x, double y, double z,
										 double vx, double vy, double vz,
										 Vec3d spin, boolean smashShot, int revision,
										 float topSpin, float sideSpin, float wobbleAmp,
										 float sinkBias, int flightAge) {
		if (revision > 0 && revision < this.clientMotionRevision) {
			return;
		}
		if (revision > this.clientMotionRevision) {
			Vec3d authPos = new Vec3d(x, y, z);
			this.setPosition(x, y, z);
			this.prevX = x;
			this.prevY = y;
			this.prevZ = z;
			this.clientTrackedPos = authPos;
			this.hasClientTrackedPos = false;
			this.clientPosInitialized = true;
			this.clientMotionGraceTicks = 3;
			this.clientMotionRevision = revision;
		}
		this.dataTracker.set(SMASH_SHOT, smashShot);
		this.setVelocity(vx, vy, vz);
		this.topSpin = PingPongSpinPhysics.clampSpin(topSpin);
		this.sideSpin = PingPongSpinPhysics.clampSpin(sideSpin);
		this.wobbleAmp = PingPongSpinPhysics.clampWobble(wobbleAmp);
		this.sinkBias = PingPongSpinPhysics.clampSinkBias(sinkBias);
		this.flightAge = Math.max(0, flightAge);
		this.dataTracker.set(TOP_SPIN, this.topSpin);
		this.dataTracker.set(SIDE_SPIN, this.sideSpin);
		this.dataTracker.set(WOBBLE_AMP, this.wobbleAmp);
		this.dataTracker.set(SINK_BIAS, this.sinkBias);
		this.applyClientSpin(spin);
	}

	/** 把服务端自旋写进 TrackedData（变化时才写，省带宽）。 */
	private void pushSpin() {
		if (!this.spinDirty) {
			return;
		}
		this.dataTracker.set(SPIN_X, (float) this.spinX);
		this.dataTracker.set(SPIN_Y, (float) this.spinY);
		this.dataTracker.set(SPIN_Z, (float) this.spinZ);
		this.dataTracker.set(TOP_SPIN, this.topSpin);
		this.dataTracker.set(SIDE_SPIN, this.sideSpin);
		this.dataTracker.set(WOBBLE_AMP, this.wobbleAmp);
		this.dataTracker.set(SINK_BIAS, this.sinkBias);
		this.spinDirty = false;
	}

	/** 是否正在飞回玩家（服务端与客户端都读得到，见 RETURNING 的注释）。 */
	public boolean isReturning() {
		return this.dataTracker.get(RETURNING);
	}

	/** 是否为发球状态（抛球后尚未被第一次击出）。 */
	public boolean isAwaitingServe() {
		return this.dataTracker.get(AWAITING_SERVE);
	}

	public void setAwaitingServe(boolean awaitingServe) {
		this.dataTracker.set(AWAITING_SERVE, awaitingServe);
	}

	/** 本局是否已经分出胜负 / 落地待回收。 */
	public boolean isPointEnded() {
		return this.dataTracker.get(POINT_ENDED);
	}

	public void setPointEnded(boolean pointEnded) {
		this.dataTracker.set(POINT_ENDED, pointEnded);
	}

	public boolean isSmashShot() {
		return this.dataTracker.get(SMASH_SHOT);
	}

	public boolean hadSmashThisShot() {
		return this.pointHadSmash;
	}

	public void setSmashShot(boolean smashShot) {
		this.dataTracker.set(SMASH_SHOT, smashShot);
	}

	private boolean armedHiddenServe = false;
	private boolean pointHadHiddenServe = false;
	private int hiddenServeStealthTicks = 0;

	public void armHiddenServeForNextHit() {
		this.armedHiddenServe = true;
	}

	public boolean isHiddenServeStealth() {
		return this.dataTracker.get(HIDDEN_SERVE_STEALTH);
	}

	public boolean hadHiddenServeThisShot() {
		return this.pointHadHiddenServe;
	}

	/** 本球当前回合是否已经彻底锁死结束（包含死球/出台锁定态）。 */
	public boolean isResolvedDeadBall() {
		return this.pointResolved || this.isPointEnded() || this.isReturning();
	}

	/** 获取本拍在接球方半台已弹跳次数。 */
	public int getReceiverTableBounces() {
		return this.receiverTableBounces;
	}

	/** 判断处于飞行态的未弹跳球是否已经飞出球台 XZ 边界之外。 */
	public boolean isOutsideTableXZInFlight() {
		if (this.trainingBall || this.isAwaitingServe() || this.lastHitterSide == 0 || this.receiverTableBounces > 0) {
			return false;
		}
		TableGeometry.TableSpec spec = TableGeometry.findTableSpec(this.getWorld(), this.getPos());
		if (spec == null) {
			return true;
		}
		double relU = spec.alongX ? (this.getX() - spec.center.x) : (this.getZ() - spec.center.z);
		double relW = spec.alongX ? (this.getZ() - spec.center.z) : (this.getX() - spec.center.x);
		return !PingPongRallyRules.isWithinTableXZ(relU, relW, spec.halfAlong, spec.halfAcross, this.hitboxHalf());
	}

	private int resolveHitterSide(LivingEntity hitter) {
		if (hitter != null) {
			int side = this.tableHalfSide(hitter.getPos());
			if (side != 0) {
				return side;
			}
		}
		int ballSide = this.tableHalfSide(this.getPos());
		if (ballSide != 0) {
			return ballSide;
		}
		return this.lastHitterSide != 0 ? -this.lastHitterSide : 0;
	}

	private void settleImmediatePointFault(int winnerSide, String reason) {
		if (this.pointResolved || this.isPointEnded() || this.isReturning()) {
			this.pointResolved = true;
			return;
		}
		this.pointResolved = true;
		if (winnerSide != 0 && this.lastHitterSide != 0) {
			traceJudge(reason, winnerSide);
			ScoreboardMatchRegistry.notifyPointWon(this, winnerSide, reason);
			ScoreboardMatchRegistry.clearRallySmashNear(this.getWorld(), this.getPos());
			BlockPos nearTable = TableGeometry.findTable(this.getWorld(), this.getPos());
			if (nearTable != null) {
				ScoreboardMatchRegistry.recordFreePlayPoint(this.getWorld(), nearTable, this.getUuid());
			}
		}
		this.endPoint();
		ModNetworking.broadcastBallMotion(this);
	}

	private boolean enforcePreHitRallyLegality(LivingEntity hitter) {
		if (this.getWorld().isClient) {
			return false;
		}
		if (this.pointResolved || this.isPointEnded() || this.isReturning()) {
			this.pointResolved = true;
			return false;
		}
		if (this.trainingBall) return true;
		ScoreboardBlockEntity board = rallyBoard();
		if (this.matchBall && board == null) return false;
		if (board != null && !board.allowsRacketContact(hitter.getUuid(), this.serveOwnerUuid, this.isAwaitingServe())) {
			return false;
		}
		if (this.isAwaitingServe() || this.lastHitterSide == 0) {
			return true;
		}
		TableGeometry.TableSpec spec = TableGeometry.findTableSpec(this.getWorld(), this.getPos());
		double relU = spec != null
				? (spec.alongX ? (this.getX() - spec.center.x) : (this.getZ() - spec.center.z))
				: 999.0;
		double relW = spec != null
				? (spec.alongX ? (this.getZ() - spec.center.z) : (this.getX() - spec.center.x))
				: 0.0;
		double halfAlong = spec != null ? spec.halfAlong : TableGeometry.TABLE_HALF_ALONG;
		double halfAcross = spec != null ? spec.halfAcross : TableGeometry.TABLE_HALF_ACROSS;
		int hitterSide = resolveHitterSide(hitter);
		PingPongRallyRules.HitAttemptVerdict verdict = PingPongRallyRules.judgePreHitAttempt(
				this.isAwaitingServe(), this.pointResolved, this.isReturning(),
				this.lastHitterSide, hitterSide, this.servePhase, this.receiverTableBounces,
				relU, relW, halfAlong, halfAcross, this.hitboxHalf());
		switch (verdict) {
			case ALLOW_SERVE:
			case ALLOW_RETURN:
				return true;
			case REJECT_DEAD_BALL:
				this.pointResolved = true;
				return false;
			case FAULT_STRIKER_OOB:
				settleImmediatePointFault(-this.lastHitterSide, "out_in_flight");
				return false;
			case FAULT_RECEIVER_VOLLEY:
				settleImmediatePointFault(this.lastHitterSide, "volley_fault");
				return false;
			case FAULT_RECEIVER_DOUBLE_BOUNCE:
				settleImmediatePointFault(this.lastHitterSide, "double_bounce");
				return false;
			case FAULT_STRIKER_DOUBLE_HIT:
				settleImmediatePointFault(-this.lastHitterSide, "double_hit");
				return false;
			default:
				return true;
		}
	}

	private boolean checkInFlightOutOfBounds() {
		if (this.trainingBall || this.pointResolved || this.isPointEnded() || this.isReturning()
				|| this.isAwaitingServe() || this.lastHitterSide == 0 || this.receiverTableBounces > 0) {
			return false;
		}
		TableGeometry.TableSpec spec = TableGeometry.findTableSpec(this.getWorld(), this.getPos());
		double relU;
		double relW;
		double velU;
		double velW;
		double tableTopY;
		double halfAlong;
		double halfAcross;
		if (spec == null) {
			relU = 999.0;
			relW = 0.0;
			velU = 1.0;
			velW = 0.0;
			tableTopY = PINGPONG_TABLE_TOP_Y;
			halfAlong = TableGeometry.TABLE_HALF_ALONG;
			halfAcross = TableGeometry.TABLE_HALF_ACROSS;
		} else {
			relU = spec.alongX ? (this.getX() - spec.center.x) : (this.getZ() - spec.center.z);
			relW = spec.alongX ? (this.getZ() - spec.center.z) : (this.getX() - spec.center.x);
			velU = spec.alongX ? this.physicsVelocity.x : this.physicsVelocity.z;
			velW = spec.alongX ? this.physicsVelocity.z : this.physicsVelocity.x;
			tableTopY = spec.center.y;
			halfAlong = spec.halfAlong;
			halfAcross = spec.halfAcross;
		}
		PingPongRallyRules.InFlightOutcome outcome = PingPongRallyRules.evaluateInFlightOutOfBounds(
				this.isAwaitingServe(), this.pointResolved, this.lastHitterSide,
				this.servePhase, this.receiverTableBounces,
				relU, relW, this.getY(), velU, this.physicsVelocity.y, velW,
				tableTopY, halfAlong, halfAcross, this.hitboxHalf());
		if (outcome == PingPongRallyRules.InFlightOutcome.STRIKER_OOB_FAULT) {
			settleImmediatePointFault(-this.lastHitterSide, "out_in_flight");
			return true;
		}
		return false;
	}

	/** 立即判负结束本回合：停在原地不再弹跳，等待 1 秒后快速飞回玩家背包。 */
	private void endPoint() {
		if (this.isPointEnded() || this.isReturning()) {
			this.pointResolved = true;
			return;
		}
		this.pointResolved = true;
		this.setPointEnded(true);
		this.setSmashShot(false);
		this.pointHadSmash = false;
		this.pointEndTicks = 0;
		this.setAwaitingServe(false);
		this.setPhysicsVelocity(Vec3d.ZERO);
		this.setVelocity(Vec3d.ZERO);
		this.setSpin(Vec3d.ZERO);
		this.setSpinState(0.0F, 0.0F, 0.0F, 0.0F);
		this.flightAge = 0;
	}

	/**
	 * 判分痕迹：把「这一拍按什么理由、判给哪一侧」写进服务端日志，便于二分定位判分链路问题。
	 */
	private void traceJudge(String reason, int winnerSide) {
		io.github.hiroaaaa.ballsports.BallSportsMod.LOGGER.info(
				"[judge] 球判定 {} 胜方侧={}（击球方侧={} 发球相位={} 上次落台侧={} 位置=({}, {}, {})）",
				reason, winnerSide, this.lastHitterSide, this.servePhase, this.lastBounceSide,
				String.format("%.1f", this.getX()), String.format("%.1f", this.getY()), String.format("%.1f", this.getZ()));
	}

	/** 判定某个世界坐标位于球台的哪一侧半台（+1 / -1），附近无球台返回 0。 */
	private int tableHalfSide(Vec3d pos) {
		TableGeometry.TableSpec spec = TableGeometry.findTableSpec(this.getWorld(), pos);
		if (spec == null) {
			return 0;
		}
		double diff = spec.alongX ? (pos.x - spec.center.x) : (pos.z - spec.center.z);
		return diff >= 0.0 ? 1 : -1;
	}

	/** 开始飞回：女仆/大乱斗等非玩家接发球场景直接静默回收并放回锁定发球人背包，彻底消除球体跨场乱飞穿帮。 */
	private void startReturn() {
		if (this.matchBall && !this.getWorld().isClient
				&& ScoreboardMatchRegistry.getLoadedActiveBoard(this.getWorld(), this.matchBoardPos, this.matchSessionUuid) == null) {
			this.discard();
			return;
		}
		LivingEntity recipient = this.resolveReturnRecipient();
		if (shouldUseSilentReturn(recipient)) {
			this.finishReturnSilent(recipient);
			return;
		}
		this.returnTicks = 0;
		this.noClip = true;
		this.setPhysicsVelocity(Vec3d.ZERO);
		this.setVelocity(Vec3d.ZERO);
		this.setSpin(Vec3d.ZERO);
		this.setSpinState(0.0F, 0.0F, 0.0F, 0.0F);
		this.flightAge = 0;
		this.dataTracker.set(RETURNING, true);
		this.getWorld().playSound(null, this.getX(), this.getY(), this.getZ(),
				net.minecraft.sound.SoundEvents.ENTITY_ITEM_PICKUP, net.minecraft.sound.SoundCategory.PLAYERS,
				0.25F, 1.8F);
	}

	private boolean shouldUseSilentReturn(LivingEntity recipient) {
		if (recipient == null) {
			return this.matchBall || this.trainingBall || this.maidOwnedBall || this.isGiantScale();
		}
		if (!(recipient instanceof PlayerEntity)) {
			return true;
		}
		return this.maidOwnedBall || this.isGiantScale();
	}

	private void giveReturnedBallToEntity(LivingEntity recipient) {
		if (this.trainingBall) return;
		if (recipient == null) {
			if (!matchBall && !maidOwnedBall && serveOwnerUuid != null) {
				ItemStack stack = returnedItem();
				if (!stack.isEmpty()) {
					net.minecraft.entity.ItemEntity drop = dropStack(stack);
					if (drop != null) drop.setOwner(serveOwnerUuid);
				}
			}
			return;
		}
		if (this.matchBall) {
			ScoreboardBlockEntity board = ScoreboardMatchRegistry.getLoadedActiveBoard(
					this.getWorld(), this.matchBoardPos, this.matchSessionUuid);
			if (board == null || !board.isParticipant(recipient.getUuid())
					|| ScoreboardMatchRegistry.hasMatchBallForSession(recipient, this.matchBoardPos, this.matchSessionUuid)) {
				return;
			}
			ItemStack stack = MatchBallHelper.createMatchBall(
					io.github.hiroaaaa.ballsports.core.registry.ModItems.PINGPONG_BALL,
					1, this.matchBoardPos, this.matchSessionUuid);
			if (recipient instanceof ServerPlayerEntity) {
				MatchBallHelper.givePlayerMatchBall((ServerPlayerEntity) recipient, stack);
			} else if (nonPlayerReturnHandler != null) {
				nonPlayerReturnHandler.accept(recipient, stack);
			}
			return;
		}
		ItemStack stack = returnedItem();
		if (stack.isEmpty()) return;
		if (recipient instanceof ServerPlayerEntity) {
			ServerPlayerEntity player = (ServerPlayerEntity) recipient;
			if (!player.giveItemStack(stack)) {
				net.minecraft.entity.ItemEntity drop = player.dropItem(stack, false);
				if (drop != null) drop.setOwner(player.getUuid());
			}
		} else if (nonPlayerReturnHandler != null) {
			nonPlayerReturnHandler.accept(recipient, stack);
		} else {
			recipient.dropStack(stack);
		}
	}

	private ItemStack returnedItem() {
		return returnStack == null ? new ItemStack(io.github.hiroaaaa.ballsports.core.registry.ModItems.PINGPONG_BALL)
				: returnStack.copy();
	}

	public boolean tryRecover(PlayerEntity player) {
		if (!(player instanceof ServerPlayerEntity) || isRemoved()
				|| !PingPongRallyRules.canRecover(player.getUuid(), serveOwnerUuid, isPointEnded(), isReturning(),
						matchBall || trainingBall || maidOwnedBall || matchBoardPos != null)
				|| (returnStack != null && returnStack.isEmpty()) || rallyBoard() != null) return false;
		finishReturnSilent(player);
		return true;
	}

	private void finishReturnSilent(LivingEntity recipient) {
		giveReturnedBallToEntity(recipient);
		this.discard();
	}

	public void discardFromMatchCleanup() {
		if (this.matchBall) {
			this.discard();
			return;
		}
		if (!isRemoved()) finishReturnSilent(resolveReturnRecipient());
	}

	/** 注册非玩家实体（例如车万女仆）收球回调，避免核心物理类直接强依赖联动 Mod。 */
	public static void registerReturnHandler(BiConsumer<LivingEntity, ItemStack> handler) {
		nonPlayerReturnHandler = handler;
	}

	/** 确定回收归属：正式记分赛的比赛专用球发往当前发球人；普通玩家球回到其持有者，绝不转交他人或洗白。 */
	private LivingEntity resolveReturnRecipient() {
		if (this.matchBall) {
			if (this.getWorld().isClient) {
				return null;
			}
			return ScoreboardMatchRegistry.resolveActiveMatchServerEntity(
					this.getWorld(), this.matchBoardPos, this.matchSessionUuid);
		}
		if (this.trainingBall || this.maidOwnedBall) {
			return this.resolveTrainerEntity();
		}
		return this.resolveOwner();
	}

	/**
	 * 飞回：女仆发球飞回女仆身上，其余球高速飞回目标玩家背包。
	 */
	private void tickReturning() {
		this.returnTicks++;
		this.noClip = true;
		if (this.matchBall && !this.getWorld().isClient
				&& ScoreboardMatchRegistry.getLoadedActiveBoard(this.getWorld(), this.matchBoardPos, this.matchSessionUuid) == null) {
			this.discard();
			return;
		}
		LivingEntity targetEntity = this.resolveReturnRecipient();
		if (targetEntity == null) {
			if (this.matchBall || this.trainingBall || this.maidOwnedBall || this.returnTicks > 50) {
				this.finishReturnSilent(null);
			}
			return;
		}

		Vec3d target = targetEntity.getEyePos();
		Vec3d toTarget = target.subtract(this.getPos());
		if (toTarget.length() < RETURN_ARRIVE_DISTANCE || this.returnTicks > 40) {
			this.finishReturn(targetEntity);
			return;
		}

		double maxRetSpd = this.isGiantScale() ? 2.40 : RETURN_MAX_SPEED;
		double speed = Math.min(maxRetSpd, RETURN_START_SPEED + RETURN_ACCEL * (this.isGiantScale() ? 2.0 : 1.0) * this.returnTicks);
		Vec3d velocity = toTarget.normalize().multiply(speed);
		this.physicsVelocity = velocity;
		this.setVelocity(velocity);
		this.move(MovementType.SELF, velocity);
		this.updateRotationFromVelocity();
	}

	/** 飞到目标身上了：还回物品栏后消失；比赛专用球受同场次与单球上限保护，绝不落成普通掉落物。 */
	private void finishReturn(LivingEntity owner) {
		giveReturnedBallToEntity(owner);
		this.getWorld().playSound(null, owner.getX(), owner.getY(), owner.getZ(),
				net.minecraft.sound.SoundEvents.ENTITY_ITEM_PICKUP, net.minecraft.sound.SoundCategory.PLAYERS,
				0.35F, 2.0F);
		this.discard();
	}

	/** 女仆陪练自动发球的发起者实体。 */
	private LivingEntity resolveTrainerEntity() {
		if (this.ownerUuid == null || !(this.getWorld() instanceof ServerWorld)) {
			return null;
		}
		Entity e = ((ServerWorld) this.getWorld()).getEntity(this.ownerUuid);
		return e instanceof LivingEntity ? (LivingEntity) e : null;
	}

	/** 击球会更新同步目标，物品仍归原抛球人。 */
	private ServerPlayerEntity resolveOwner() {
		if (this.serveOwnerUuid == null || !(this.getWorld() instanceof ServerWorld)) {
			return null;
		}
		return ((ServerWorld) this.getWorld()).getServer().getPlayerManager().getPlayer(this.serveOwnerUuid);
	}

	@Override
	protected void writeCustomDataToNbt(NbtCompound nbt) {
		nbt.putDouble("SpinX", this.spinX);
		nbt.putDouble("SpinY", this.spinY);
		nbt.putDouble("SpinZ", this.spinZ);
		nbt.putInt("LifeTicks", this.lifeTicks);
		if (serveTable != null) nbt.putLong("ServeTable", serveTable.asLong());
		if (returnStack != null && !matchBall) {
			nbt.put("ReturnStack", returnStack.isEmpty() ? new NbtCompound() : returnStack.writeNbt(new NbtCompound()));
		}
		nbt.putBoolean("AwaitingServe", this.isAwaitingServe());
		nbt.putBoolean("TrainingBall", this.trainingBall);
		nbt.putBoolean("MaidOwnedBall", this.maidOwnedBall);
		if (this.serveOwnerUuid != null) nbt.putUuid("ServeOwner", this.serveOwnerUuid);
		if (this.lastHitterUuid != null) nbt.putUuid("LastHitter", this.lastHitterUuid);
		nbt.putInt("LastHitterSide", this.lastHitterSide);
		nbt.putInt("ServePhase", this.servePhase);
		nbt.putInt("ReceiverBounces", this.receiverTableBounces);
		nbt.putInt("BounceSide", this.lastBounceSide);
		nbt.putBoolean("NetTouched", this.netTouchedThisShot);
		nbt.putBoolean("MatchBall", this.matchBall);
		if (this.matchBoardPos != null) {
			nbt.putLong("MatchBoardPos", this.matchBoardPos.asLong());
		}
		if (this.matchSessionUuid != null) {
			nbt.putUuid("MatchSession", this.matchSessionUuid);
		}
		nbt.putFloat("BallScale", this.getBallScale());
		nbt.putBoolean("HighlightGlow", this.isHighlightGlow());
		if (this.ownerUuid != null) {
			nbt.putUuid("Owner", this.ownerUuid);
		}
	}

	@Override
	protected void readCustomDataFromNbt(NbtCompound nbt) {
		this.spinX = nbt.getDouble("SpinX");
		this.spinY = nbt.getDouble("SpinY");
		this.spinZ = nbt.getDouble("SpinZ");
		this.lifeTicks = nbt.getInt("LifeTicks");
		this.setAwaitingServe(nbt.getBoolean("AwaitingServe"));
		serveTable = nbt.contains("ServeTable") ? BlockPos.fromLong(nbt.getLong("ServeTable")) : null;
		returnStack = nbt.contains("ReturnStack")
				? ItemStack.fromNbt(nbt.getCompound("ReturnStack")) : null;
		this.trainingBall = nbt.getBoolean("TrainingBall");
		this.maidOwnedBall = nbt.getBoolean("MaidOwnedBall");
		this.matchBall = nbt.getBoolean("MatchBall");
		if (nbt.contains("MatchBoardPos")) {
			this.matchBoardPos = BlockPos.fromLong(nbt.getLong("MatchBoardPos"));
		}
		if (nbt.containsUuid("MatchSession")) {
			this.matchSessionUuid = nbt.getUuid("MatchSession");
		}
		if (nbt.contains("BallScale")) {
			this.dataTracker.set(BALL_SCALE, MathHelper.clamp(nbt.getFloat("BallScale"), 0.5F, 4.0F));
			this.calculateDimensions();
		}
		if (nbt.contains("HighlightGlow")) {
			boolean glow = nbt.getBoolean("HighlightGlow");
			this.dataTracker.set(HIGHLIGHT_GLOW, glow);
			this.setGlowing(glow);
		}
		if (nbt.containsUuid("Owner")) {
			this.ownerUuid = nbt.getUuid("Owner");
		}
		this.serveOwnerUuid = nbt.containsUuid("ServeOwner") ? nbt.getUuid("ServeOwner") : this.ownerUuid;
		this.lastHitterUuid = nbt.containsUuid("LastHitter") ? nbt.getUuid("LastHitter") : this.serveOwnerUuid;
		this.lastHitterSide = Integer.signum(nbt.getInt("LastHitterSide"));
		this.servePhase = MathHelper.clamp(nbt.getInt("ServePhase"), 0, 2);
		this.receiverTableBounces = MathHelper.clamp(nbt.getInt("ReceiverBounces"), 0, 2);
		this.lastBounceSide = Integer.signum(nbt.getInt("BounceSide"));
		this.netTouchedThisShot = nbt.getBoolean("NetTouched");
		// 从存档恢复时，物理速度取原版存下来的 Motion
		this.physicsVelocity = this.getVelocity();
		this.spinDirty = true;
	}

	public UUID getOwnerUuid() {
		return this.ownerUuid;
	}

	public UUID getLastHitterUuid() {
		return this.lastHitterUuid;
	}

	public UUID getServeOwnerUuid() {
		return this.serveOwnerUuid;
	}

	public int getLastBounceSide() {
		return this.lastBounceSide;
	}

	/** 本回合归属的记分牌坐标（被记分赛参赛者击中时由裁判逻辑写入；null = 不在记分赛里）。 */
	public net.minecraft.util.math.BlockPos getMatchBoardPos() {
		return this.matchBoardPos;
	}

	public void setMatchBoardPos(net.minecraft.util.math.BlockPos pos) {
		this.matchBoardPos = pos;
	}

	public ScoreboardBlockEntity rallyBoard() {
		return ScoreboardMatchRegistry.findRallyBoard(getWorld(), getPos(), SportType.PINGPONG,
				this.matchBall, this.matchBoardPos, this.matchSessionUuid, this.serveOwnerUuid);
	}

	public boolean isMatchBall() {
		return this.matchBall;
	}

	public UUID getMatchSessionUuid() {
		return this.matchSessionUuid;
	}

	public void setMatchBallInfo(boolean matchBall, BlockPos boardPos, UUID sessionUuid) {
		this.matchBall = matchBall;
		if (boardPos != null) {
			this.matchBoardPos = boardPos.toImmutable();
		}
		this.matchSessionUuid = sessionUuid;
	}

	public boolean isMaidOwnedBall() {
		return this.maidOwnedBall;
	}

	public boolean isTrainingBall() {
		return this.trainingBall;
	}

	public void setOwner(LivingEntity entity) {
		this.ownerUuid = entity.getUuid();
	}

	// ==================================================================
	// tick
	// ==================================================================

	@Override
	public void tick() {
		if (!getWorld().isClient && !getWorld().isChunkLoaded(getBlockPos())) return;
		super.tick();

		if (this.getWorld().isClient) {
			this.tickClient();
		} else {
			this.tickServer();
		}
	}

	/** 服务端：唯一的物理权威。 */
	private void tickServer() {
		if (this.hitCooldown > 0) {
			this.hitCooldown--;
		}
		if (this.noSelfCollisionTicks > 0) {
			this.noSelfCollisionTicks--;
		}
		if (this.hiddenServeStealthTicks > 0) {
			this.hiddenServeStealthTicks--;
			boolean crossedNetNow = false;
			if (this.lastHitterSide != 0) {
				int curSide = this.tableHalfSide(this.getPos());
				if (curSide != 0 && curSide != this.lastHitterSide) {
					crossedNetNow = true;
				}
			}
			if (this.hiddenServeStealthTicks <= 0 || crossedNetNow || this.isPointEnded() || this.isAwaitingServe()) {
				this.hiddenServeStealthTicks = 0;
				if (this.isHiddenServeStealth()) {
					this.dataTracker.set(HIDDEN_SERVE_STEALTH, false);
					ModNetworking.broadcastBallMotion(this);
				}
			}
		}
		this.lifeTicks++;
		if (this.matchBall && (this.lifeTicks % 10 == 0)
				&& ScoreboardMatchRegistry.getLoadedActiveBoard(this.getWorld(), this.matchBoardPos, this.matchSessionUuid) == null) {
			this.discard();
			return;
		}

		// --- 0. 飞回阶段 ---
		// 独立分支：飞回期间不跑重力/马格努斯/碰撞，否则球会被物理拖住、回不到玩家身上。
		if (this.isReturning()) {
			this.tickReturning();
			return;
		}

		// --- 0.5 本回合已结束（落地 / 同侧连弹 / 死网）：停死不动，等短暂展示后收回 ---
		if (this.isPointEnded()) {
			this.setPhysicsVelocity(Vec3d.ZERO);
			this.setVelocity(Vec3d.ZERO);
			this.pointEndTicks++;
			int returnDelay = (this.isGiantScale() || this.maidOwnedBall) ? 10 : RETURN_DELAY_TICKS;
			if (this.pointEndTicks >= returnDelay) {
				this.startReturn();
			}
			return;
		}

		// --- 1~3. 必杀阶段与常规阶段同源推进 ---
		PingPongPhysics.PhysicsScale scale = this.currentPhysicsScale();
		if (this.isSmashShot()) {
			PingPongBallistics.PhysicsParams smashParams = new PingPongBallistics.PhysicsParams(
					scale.gravity(), scale.dragLinear(), scale.dragQuadratic(),
					scale.magnusCoefficient(), scale.spinDecay(), SMASH_MAGNUS_BOOST);
			Vec3d curSpinVec = this.getSpin();
			double[] stepped = PingPongBallistics.advanceSmashMotion(
					this.physicsVelocity.x, this.physicsVelocity.y, this.physicsVelocity.z,
					curSpinVec.x, curSpinVec.y, curSpinVec.z, smashParams);
			this.setPhysicsVelocity(new Vec3d(stepped[0], stepped[1], stepped[2]));
			this.spinX = stepped[3];
			this.spinY = stepped[4];
			this.spinZ = stepped[5];
			this.flightAge++;
			this.topSpin *= 0.992F;
			this.sideSpin *= 0.992F;
			this.spinDirty = true;
		} else {
			Vec3d spin = PingPongPhysics.decaySpin(this.getSpin(), scale);
			this.spinX = spin.x;
			this.spinY = spin.y;
			this.spinZ = spin.z;
			this.flightAge++;
			this.topSpin *= 0.992F;
			this.sideSpin *= 0.992F;
			this.spinDirty = true;

			double gravScale = scale.gravity() / PingPongSpinPhysics.BASE_GRAVITY;
			PingPongSpinPhysics.FlightAccel spinAccel = PingPongSpinPhysics.computeFlightAcceleration(
					this.physicsVelocity.x, this.physicsVelocity.y, this.physicsVelocity.z,
					this.topSpin, this.sideSpin, this.wobbleAmp, this.sinkBias, this.flightAge, gravScale);
			Vec3d acceleration = new Vec3d(spinAccel.ax, -scale.gravity() + spinAccel.ay, spinAccel.az);
			this.setPhysicsVelocity(PingPongPhysics.applyAirDrag(this.physicsVelocity.add(acceleration), scale));
		}

		// --- 4. 分步移动 + 碰撞反弹 ---
		this.stepMovement();
		if (this.checkInFlightOutOfBounds()) {
			return;
		}

		// --- 4.5 贴地耗散：地面摩擦快速吃掉自旋，滚动也有阻力 ---
		if (this.isOnGround()) {
			double spinDecay = PingPongPhysics.groundSpinDecay(this.isOnTable());
			this.spinX *= spinDecay;
			this.spinY *= spinDecay;
			this.spinZ *= spinDecay;
			this.topSpin *= (float) spinDecay;
			this.sideSpin *= (float) spinDecay;
			this.wobbleAmp *= 0.72F;
			this.sinkBias *= 0.72F;
			this.spinDirty = true;
			Vec3d rolling = this.physicsVelocity;
			this.setPhysicsVelocity(new Vec3d(
					rolling.x * GROUND_ROLL_FRICTION, rolling.y, rolling.z * GROUND_ROLL_FRICTION));
		}

		this.updateRotationFromVelocity();
		this.pushSpin();

		// --- 4.6 按需把权威速度/自旋补发给客户端（自旋球每 2 tick 一次），防止客户端预测弧线漂移。
		ModNetworking.syncBallMotionIfNeeded(this);

		// --- 5. 静止 / 生命周期判定 ---
		if (this.isOnGround() && PingPongPhysics.isNearlyStill(this.physicsVelocity)) {
			this.restTicks++;
			// 贴地滚动时把残余速度抹掉，免得一直抖
			Vec3d rolling = this.physicsVelocity;
			this.setPhysicsVelocity(new Vec3d(rolling.x * 0.6, 0.0, rolling.z * 0.6));
			this.setSpin(this.getSpin().multiply(0.9));
		} else {
			this.restTicks = 0;
		}

		if (TRACE && this.lifeTicks <= TRACE_TICKS) {
			BallSportsMod.LOGGER.info("[trace] t=" + this.lifeTicks
					+ " y=" + this.getY()
					+ " vy=" + this.physicsVelocity.y
					+ " vx=" + this.physicsVelocity.x
					+ " ground=" + this.isOnGround()
					+ " rest=" + this.restTicks);
		}

		// 静止后自动飞回玩家/女仆背包：静止 RETURN_DELAY_TICKS 后启动牵引飞回；
		// MAX_REST_TICKS 作为主人离线或卡死时的兜底销毁阈值。
		if (this.restTicks == RETURN_DELAY_TICKS) {
			this.startReturn();
			return;
		}

		if (this.lifeTicks > MAX_LIFE_TICKS
				|| this.restTicks > MAX_REST_TICKS
				|| this.getY() < this.getWorld().getBottomY() - 16) {
			if (!this.trainingBall && this.lifeTicks <= MAX_LIFE_TICKS + 40) {
				this.startReturn();
				return;
			}
			this.discard();
		}
	}

	@Override
	public void updateTrackedPositionAndAngles(double x, double y, double z, float yaw, float pitch,
											   int interpolationSteps, boolean interpolate) {
		this.setRotation(yaw, pitch);
		if (this.getWorld().isClient) {
			if (this.clientMotionGraceTicks > 0) {
				return;
			}
			Vec3d incoming = new Vec3d(x, y, z);
			if (!this.clientPosInitialized || this.age <= 1 || this.getPos().squaredDistanceTo(incoming) > 9.0) {
				this.setPosition(x, y, z);
				this.prevX = x;
				this.prevY = y;
				this.prevZ = z;
				this.clientTrackedPos = incoming;
				this.hasClientTrackedPos = false;
				this.clientPosInitialized = true;
			} else {
				this.clientTrackedPos = incoming;
				this.hasClientTrackedPos = true;
			}
			return;
		}
		super.updateTrackedPositionAndAngles(x, y, z, yaw, pitch, interpolationSteps, interpolate);
	}

	/**
	 * 客户端平滑预测与追踪融合：
	 * - 每 tick 按与服务端完全相同的重力 + 马格努斯 + 阻力公式推进客户端位置；
	 * - 仅在 tick 边界用 {@link #clientTrackedPos} 做渐进纠偏，彻底消除收包异步导致的「一帧不动、下一帧瞬跳」卡顿感。
	 */
	private void tickClient() {
		this.clientPosInitialized = true;
		if (this.clientMotionGraceTicks > 0) {
			this.clientMotionGraceTicks--;
		}
		Vec3d curPos = this.getPos();

		if (this.isPointEnded()) {
			if (this.hasClientTrackedPos) {
				Vec3d next = curPos.squaredDistanceTo(this.clientTrackedPos) > 1.5
						? this.clientTrackedPos
						: curPos.lerp(this.clientTrackedPos, 0.72);
				this.setPosition(next.x, next.y, next.z);
				if (next.squaredDistanceTo(this.clientTrackedPos) < 1.0e-5) {
					this.hasClientTrackedPos = false;
				}
			}
			return;
		}

		if (this.isReturning()) {
			Vec3d stepped = curPos.add(this.getVelocity());
			if (this.hasClientTrackedPos) {
				double errSq = stepped.squaredDistanceTo(this.clientTrackedPos);
				stepped = errSq > 2.25 ? this.clientTrackedPos : stepped.lerp(this.clientTrackedPos, 0.60);
				this.hasClientTrackedPos = false;
			}
			this.setPosition(stepped.x, stepped.y, stepped.z);
			return;
		}

		Vec3d spin = this.getSpin();
		float cTop = this.getTopSpin();
		float cSide = this.getSideSpin();
		float cWobble = this.getWobbleAmp();
		float cSink = this.getSinkBias();
		this.flightAge++;

		Vec3d velocity = this.getVelocity();

		// 客户端全阶段预测：必杀与服务端闭环求解器同源积分，普通球与 Stage 1 旋转物理一致
		PingPongPhysics.PhysicsScale clientScale = this.currentPhysicsScale();
		Vec3d nextVel;
		if (this.isSmashShot()) {
			PingPongBallistics.PhysicsParams smashParams = new PingPongBallistics.PhysicsParams(
					clientScale.gravity(), clientScale.dragLinear(), clientScale.dragQuadratic(),
					clientScale.magnusCoefficient(), clientScale.spinDecay(), SMASH_MAGNUS_BOOST);
			double[] stepped = PingPongBallistics.advanceSmashMotion(
					velocity.x, velocity.y, velocity.z,
					spin.x, spin.y, spin.z, smashParams);
			nextVel = new Vec3d(stepped[0], stepped[1], stepped[2]);
			this.setVelocity(nextVel);
			if (spin.lengthSquared() > 1.0e-4) {
				this.applyClientSpin(new Vec3d(stepped[3], stepped[4], stepped[5]));
			}
		} else {
			double clientGravScale = clientScale.gravity() / PingPongSpinPhysics.BASE_GRAVITY;
			PingPongSpinPhysics.FlightAccel clientSpinAccel = PingPongSpinPhysics.computeFlightAcceleration(
					velocity.x, velocity.y, velocity.z,
					cTop, cSide, cWobble, cSink, this.flightAge, clientGravScale);
			Vec3d accel = new Vec3d(clientSpinAccel.ax, -clientScale.gravity() + clientSpinAccel.ay, clientSpinAccel.az);
			nextVel = PingPongPhysics.applyAirDrag(velocity.add(accel), clientScale);
			this.setVelocity(nextVel);
			if (spin.lengthSquared() > 1.0e-4) {
				this.applyClientSpin(PingPongPhysics.decaySpin(spin, clientScale));
			}
		}

		Vec3d predictedPos = curPos.add(nextVel);
		if (this.hasClientTrackedPos) {
			double velLenSq = nextVel.lengthSquared();
			double trackedAheadDot = this.clientTrackedPos.subtract(predictedPos).dotProduct(nextVel);
			boolean trackedBehindMotion = velLenSq > 0.04 && trackedAheadDot < -0.25 * velLenSq;
			if (!trackedBehindMotion) {
				double errSq = predictedPos.squaredDistanceTo(this.clientTrackedPos);
				if (errSq > 3.5) {
					predictedPos = this.clientTrackedPos;
				} else if (errSq > 0.03) {
					predictedPos = predictedPos.lerp(this.clientTrackedPos, 0.55);
				} else {
					predictedPos = predictedPos.lerp(this.clientTrackedPos, 0.35);
				}
			}
			this.hasClientTrackedPos = false;
		}
		this.setPosition(predictedPos.x, predictedPos.y, predictedPos.z);
		if (clientTrailEnabled.getAsBoolean()
				&& !this.isHiddenServeStealth()) {
			this.spawnSpinFlightTrail(curPos, predictedPos, cTop, cSide, cWobble, cSink, this.isSmashShot());
		}
	}

	/** 客户端按开关生成的分色旋转飞行拖尾：开启后按上旋/下旋/侧旋/飘沉/必杀配色渲染，遮挡发球过网前自动隐匿。 */
	private void spawnSpinFlightTrail(Vec3d fromPos, Vec3d toPos,
									  float topSpinVal, float sideSpinVal,
									  float wobbleVal, float sinkVal, boolean smash) {
		if (this.isPointEnded() || this.isReturning() || this.isAwaitingServe()) {
			return;
		}
		double moveSq = fromPos.squaredDistanceTo(toPos);
		if (moveSq < 0.0025) {
			return;
		}
		Vector3f color;
		float scale;
		if (smash) {
			color = new Vector3f(1.0F, 0.45F, 0.08F);
			scale = 0.65F;
		} else if (wobbleVal > 0.28F) {
			color = new Vector3f(0.18F, 0.88F, 0.45F);
			scale = 0.55F;
		} else if (sinkVal > 0.28F) {
			color = new Vector3f(0.55F, 0.18F, 0.88F);
			scale = 0.55F;
		} else if (topSpinVal > 0.25F) {
			color = new Vector3f(1.0F, 0.36F, 0.12F);
			scale = 0.55F;
		} else if (topSpinVal < -0.25F) {
			color = new Vector3f(0.22F, 0.72F, 1.0F);
			scale = 0.55F;
		} else if (Math.abs(sideSpinVal) > 0.25F) {
			color = new Vector3f(0.84F, 0.32F, 1.0F);
			scale = 0.55F;
		} else {
			color = new Vector3f(0.95F, 0.95F, 0.95F);
			scale = 0.44F;
		}
		DustParticleEffect dust = new DustParticleEffect(color, scale);
		int samples = (smash || moveSq > 0.40) ? 2 : 1;
		double halfH = this.hitboxHalf();
		for (int i = 0; i < samples; i++) {
			double frac = (i + 0.5) / samples;
			double px = MathHelper.lerp(frac, fromPos.x, toPos.x);
			double py = MathHelper.lerp(frac, fromPos.y, toPos.y) + halfH;
			double pz = MathHelper.lerp(frac, fromPos.z, toPos.z);
			this.getWorld().addParticle(dust, px, py, pz, 0.0, 0.0, 0.0);
			if (smash && i == 0) {
				this.getWorld().addParticle(ParticleTypes.CRIT, px, py, pz, 0.0, 0.0, 0.0);
			}
		}
	}

	/**
	 * 分步移动：把这一 tick 的位移切成若干小步，每步做一次碰撞检测。
	 * 撞到东西就用 PingPongPhysics.bounce() 算反射速度与自旋变化 ——
	 * 这就是「自旋影响弹跳方向」的地方。
	 *
	 * 碰撞用的是 {@link #physicsVelocity}（自己维护的那份），不是原版速度 ——
	 * 原版 Entity#move 会在碰撞时清零实体速度，用它就永远算不出反弹。
	 */
	private void stepMovement() {
		double distance = this.physicsVelocity.length();
		if (distance < 1.0e-6) {
			return;
		}

		int steps = Math.max(1, PingPongBallistics.computeSubstepCount(distance));
		Vec3d step = this.physicsVelocity.multiply(1.0 / steps);

		for (int i = 0; i < steps; i++) {
			Vec3d preMoveVelocity = this.physicsVelocity;

			Vec3d before = this.getPos();
			this.move(MovementType.SELF, step);
			Vec3d actual = this.getPos().subtract(before);
			Vec3d residual = step.subtract(actual);

			if (residual.lengthSquared() > 1.0e-8) {
				Vec3d normal = this.dominantCollisionNormal(step, residual);
				if (normal != null) {
					PingPongPhysics.PhysicsScale stepScale = this.currentPhysicsScale();
					PingPongPhysics.Surface surface = this.surfaceFor(normal);
					// 压线/薄台面最外缘优先按顶面有效弹跳判定，杜绝侧棱轻微刮擦误判为侧面/出界
					if ((surface == PingPongPhysics.Surface.TABLE_SIDE || surface == PingPongPhysics.Surface.GROUND)
							&& preMoveVelocity.y < -0.005) {
						TableGeometry.TableSpec edgeSpec = TableGeometry.findTableSpec(this.getWorld(), this.getPos());
						double edgeTol = this.hitboxHalf() + 0.18;
						if (edgeSpec != null
								&& this.getY() >= edgeSpec.center.y - 0.16
								&& this.getY() <= edgeSpec.center.y + 0.12
								&& edgeSpec.isWithinTableSurface(this.getPos(), edgeTol)) {
							double relU = edgeSpec.alongX
									? (this.getX() - edgeSpec.center.x)
									: (this.getZ() - edgeSpec.center.z);
							if (Math.abs(relU) > 0.25 || this.getY() <= edgeSpec.center.y + 0.06) {
								normal = new Vec3d(0.0, 1.0, 0.0);
								surface = PingPongPhysics.Surface.TABLE;
							}
						}
					}
					float bounceInTop = this.topSpin;
					float bounceInSide = this.sideSpin;
					float bounceInSink = this.sinkBias;
					PingPongPhysics.BounceResult result =
							PingPongPhysics.bounce(preMoveVelocity, this.getSpin(), normal, surface, stepScale);

					double impactSpeed = Math.abs(preMoveVelocity.dotProduct(normal));

					if (surface == PingPongPhysics.Surface.TABLE) {
						PingPongSpinPhysics.BounceMutationResult mutated = PingPongSpinPhysics.applyTableBounceMutation(
								result.velocity().x, result.velocity().y, result.velocity().z,
								this.topSpin, this.sideSpin, this.wobbleAmp, this.sinkBias, this.isGiantScale());
						this.setPhysicsVelocity(new Vec3d(mutated.vx, mutated.vy, mutated.vz));
						this.topSpin = mutated.topSpin;
						this.sideSpin = mutated.sideSpin;
						this.wobbleAmp = mutated.wobbleAmp;
						this.sinkBias = mutated.sinkBias;
						this.flightAge = 0;
						double[] vis = PingPongSpinPhysics.toVisualSpinVector(
								mutated.vx, mutated.vz, mutated.topSpin, mutated.sideSpin);
						this.setSpin(result.spin().multiply(0.4).add(new Vec3d(vis[0], vis[1], vis[2]).multiply(0.6)));
					} else {
						this.setPhysicsVelocity(result.velocity());
						this.setSpin(result.spin());
						if (surface == PingPongPhysics.Surface.NET) {
							this.topSpin *= 0.55F;
							this.sideSpin *= 0.55F;
							this.wobbleAmp *= 0.50F;
						} else {
							this.topSpin *= 0.40F;
							this.sideSpin *= 0.40F;
							this.wobbleAmp *= 0.30F;
							this.sinkBias *= 0.30F;
						}
						this.flightAge = 0;
						this.spinDirty = true;
						this.pushSpin();
					}
					this.bumpMotionRevision();

					// 沿法线推出去一点，避免下一步还在同一个面上反复触发
					this.setPosition(this.getPos().add(normal.multiply(1.0e-3)));
					this.playBounceEffects(surface, normal, impactSpeed, bounceInTop, bounceInSide, bounceInSink);

					// 胜负/出界判定：落地直接停死，同侧连弹、己方回球落己台或死网同样结束本局
					if (this.evaluatePointEndOnBounce(surface, normal)) {
						this.endPoint();
						ModNetworking.broadcastBallMotion(this);
						return;
					}
					if (surface == PingPongPhysics.Surface.TABLE || surface == PingPongPhysics.Surface.NET) {
						this.setSmashShot(false);
						ModNetworking.broadcastBallMotion(this);
					}

					// 后续步进按新速度重新分配
					step = this.physicsVelocity.multiply(1.0 / steps);
					if (this.physicsVelocity.lengthSquared() < 1.0e-6) {
						break;
					}
				}
			}
		}
	}

	/**
	 * 从「期望位移 - 实际位移」的残差里推断碰撞法线。
	 * 原版 Entity#move 只给出「某个轴被挡住了」，残差最大的那个轴就是主要碰撞面。
	 */
	private Vec3d dominantCollisionNormal(Vec3d intent, Vec3d residual) {
		double rx = intent.x != 0.0 ? Math.abs(residual.x) : 0.0;
		double ry = intent.y != 0.0 ? Math.abs(residual.y) : 0.0;
		double rz = intent.z != 0.0 ? Math.abs(residual.z) : 0.0;

		if (rx <= 1.0e-9 && ry <= 1.0e-9 && rz <= 1.0e-9) {
			return null;
		}

		if (rx >= ry && rx >= rz) {
			return new Vec3d(-Math.signum(intent.x), 0.0, 0.0);
		}
		if (ry >= rx && ry >= rz) {
			return new Vec3d(0.0, -Math.signum(intent.y), 0.0);
		}
		return new Vec3d(0.0, 0.0, -Math.signum(intent.z));
	}

	/**
	 * 判断撞到的是什么材质的表面：球台台面 / 球台侧面 / 球网 / 普通地面。
	 * 做法：沿法线反方向退一点点取那个方块，再看撞击点在同一方块内的高度来区分台面与网。
	 */
	private PingPongPhysics.Surface surfaceFor(Vec3d normal) {
		Vec3d probe = this.getPos().add(normal.multiply(-0.05));
		BlockPos surfacePos = BlockPos.ofFloored(probe.x, probe.y, probe.z);
		BlockState state = LoadedBlocks.stateOrAir(this.getWorld(), surfacePos);

		if (state.isOf(ModBlocks.GIANT_PINGPONG_NET)) {
			return PingPongPhysics.Surface.NET;
		}
		if (GiantPingPongTableBlock.isGiantTablePart(state)) {
			if (normal.y > 0.5) {
				return PingPongPhysics.Surface.TABLE;
			}
			return PingPongPhysics.Surface.TABLE_SIDE;
		}
		if (!state.isOf(ModBlocks.PINGPONG_TABLE)) {
			// #1 修复落到球台边缘时球心刚好探在台沿外几厘米导致误判为 GROUND 直接停住：
			// 若向下撞击点碰撞箱投影仍压在球台方块顶面，则按球台弹跳处理
			if (normal.y > 0.5) {
				BlockPos edgeTable = findTableInFootprint(probe);
				if (edgeTable != null) {
					surfacePos = edgeTable;
					state = LoadedBlocks.stateOrAir(this.getWorld(), surfacePos);
					if (state.isOf(ModBlocks.GIANT_PINGPONG_NET)) {
						return PingPongPhysics.Surface.NET;
					}
					if (GiantPingPongTableBlock.isGiantTablePart(state)) {
						return PingPongPhysics.Surface.TABLE;
					}
				} else {
					return PingPongPhysics.Surface.GROUND;
				}
			} else {
				return PingPongPhysics.Surface.GROUND;
			}
		}
		// 球台正中块 (U==2) 的网片占据 y 0.75~0.90；擦网顶部时 normal 朝上 (+y)，
		// 必须先按高度与网块位置区分球网与台面，否则擦网会被误判成一次台面弹跳。
		double localY = this.getY() - surfacePos.getY();
		boolean isNetBlock = state.get(PingPongTableBlock.U) == 2;
		if (isNetBlock && (localY > PingPongTableBlock.TOP_Y + 0.04
				|| (normal.y <= 0.5 && localY > PingPongTableBlock.TOP_Y - 0.05))) {
			return PingPongPhysics.Surface.NET;
		}
		if (normal.y > 0.5) {
			return PingPongPhysics.Surface.TABLE;          // 台面朝上：硬，弹得高
		}
		return PingPongPhysics.Surface.TABLE_SIDE;
	}

	private BlockPos findTableInFootprint(Vec3d probe) {
		double r = this.hitboxHalf() + 0.18;
		double[] offsets = {-r, 0.0, r};
		for (double ox : offsets) {
			for (double oz : offsets) {
				BlockPos p = BlockPos.ofFloored(probe.x + ox, probe.y, probe.z + oz);
				BlockState st = LoadedBlocks.stateOrAir(this.getWorld(), p);
				if (st.isOf(ModBlocks.PINGPONG_TABLE)
						|| GiantPingPongTableBlock.isGiantTablePart(st)
						|| st.isOf(ModBlocks.GIANT_PINGPONG_NET)) {
					return p;
				}
			}
		}
		return null;
	}

	/**
	 * 球是否正站在**球台台面**上（不是普通地面）。
	 * 用来决定贴地自旋衰减用哪一档 —— 台面要留住自旋（侧旋继续侧拐），普通地面要快速吃掉。
	 */
	private boolean isOnTable() {
		BlockPos below = BlockPos.ofFloored(this.getX(), this.getY() - 0.08, this.getZ());
		BlockState st = LoadedBlocks.stateOrAir(this.getWorld(), below);
		return st.isOf(ModBlocks.PINGPONG_TABLE) || GiantPingPongTableBlock.isGiantTablePart(st);
	}

	/** 弹跳音效 + 粒子：区分球台台面（清脆乒乓弹台声 + 上/下/侧/怪球音色差异）、球网、台侧与地面。 */
	private void playBounceEffects(PingPongPhysics.Surface surface, Vec3d normal, double impactSpeed,
								   float inTopSpin, float inSideSpin, float inSinkBias) {
		if (impactSpeed < 0.015) {
			return;
		}
		if (surface == PingPongPhysics.Surface.TABLE) {
			float volume = (float) MathHelper.clamp(0.48 + impactSpeed * 1.4, 0.40, 1.0);
			if (inTopSpin < -0.35F || inSinkBias >= 0.045F) {
				// 强烈下旋 / 沉球滞涩闷响
				float dullPitch = (float) MathHelper.clamp(1.18 + impactSpeed * 0.22, 1.08, 1.38);
				this.getWorld().playSound(null, this.getX(), this.getY(), this.getZ(),
						SoundEvents.BLOCK_BAMBOO_HIT, SoundCategory.BLOCKS, volume * 0.82F, dullPitch);
				this.getWorld().playSound(null, this.getX(), this.getY(), this.getZ(),
						SoundEvents.BLOCK_WOOL_HIT, SoundCategory.BLOCKS, volume * 0.50F, 1.12F);
			} else if (inTopSpin > 0.40F) {
				// 强上旋前冲爆响
				float crispPitch = (float) MathHelper.clamp(1.88 + impactSpeed * 0.30, 1.80, 2.0);
				this.getWorld().playSound(null, this.getX(), this.getY(), this.getZ(),
						SoundEvents.BLOCK_BAMBOO_HIT, SoundCategory.BLOCKS, volume, crispPitch);
				this.getWorld().playSound(null, this.getX(), this.getY(), this.getZ(),
						SoundEvents.BLOCK_NOTE_BLOCK_XYLOPHONE.value(), SoundCategory.BLOCKS,
						volume * 0.72F, 1.98F);
			} else if (Math.abs(inSideSpin) >= 0.38F) {
				// 侧旋擦响
				this.getWorld().playSound(null, this.getX(), this.getY(), this.getZ(),
						SoundEvents.BLOCK_BAMBOO_WOOD_HIT, SoundCategory.BLOCKS, volume * 0.90F, 1.82F);
				this.getWorld().playSound(null, this.getX(), this.getY(), this.getZ(),
						SoundEvents.BLOCK_BAMBOO_HIT, SoundCategory.BLOCKS, volume * 0.85F, 1.68F);
			} else {
				float pitch = (float) MathHelper.clamp(1.72 + impactSpeed * 0.35, 1.55, 2.0);
				this.getWorld().playSound(null, this.getX(), this.getY(), this.getZ(),
						SoundEvents.BLOCK_BAMBOO_HIT, SoundCategory.BLOCKS, volume, pitch);
				this.getWorld().playSound(null, this.getX(), this.getY(), this.getZ(),
						SoundEvents.BLOCK_NOTE_BLOCK_XYLOPHONE.value(), SoundCategory.BLOCKS,
						volume * 0.65F, (float) MathHelper.clamp(1.85 + impactSpeed * 0.2, 1.70, 2.0));
			}
		} else if (surface == PingPongPhysics.Surface.NET) {
			float volume = (float) MathHelper.clamp(0.32 + impactSpeed, 0.25, 0.85);
			this.getWorld().playSound(null, this.getX(), this.getY(), this.getZ(),
					SoundEvents.BLOCK_WOOL_HIT, SoundCategory.BLOCKS, volume, 1.40F);
		} else if (surface == PingPongPhysics.Surface.TABLE_SIDE) {
			float volume = (float) MathHelper.clamp(0.38 + impactSpeed * 1.1, 0.30, 0.90);
			this.getWorld().playSound(null, this.getX(), this.getY(), this.getZ(),
					SoundEvents.BLOCK_WOOD_HIT, SoundCategory.BLOCKS, volume, 1.35F);
		} else {
			float volume = (float) MathHelper.clamp(0.16 + impactSpeed * 0.45, 0.10, 0.42);
			this.getWorld().playSound(null, this.getX(), this.getY(), this.getZ(),
					SoundEvents.BLOCK_BAMBOO_HIT, SoundCategory.BLOCKS, volume, 1.15F);
		}

		// 仅必杀球高速弹跳保留火花粒子，普通击球保持球体视野干净（Java 8 兼容显式强转）
		if (this.isSmashShot() && this.getWorld() instanceof ServerWorld && impactSpeed > 0.25) {
			ServerWorld serverWorld = (ServerWorld) this.getWorld();
			serverWorld.spawnParticles(ParticleTypes.CRIT,
					this.getX(), this.getY() + this.currentPhysicsScale().ballRadius(), this.getZ(),
					2, 0.05, 0.05, 0.05, 0.01);
		}
	}

	/** 判断本次碰撞是否意味着一局分出胜负 / 落地死球，并在记分赛中通知记分牌裁判。 */
	private boolean evaluatePointEndOnBounce(PingPongPhysics.Surface surface, Vec3d normal) {
		if (isAwaitingServe() && !trainingBall) {
			ScoreboardBlockEntity board = rallyBoard();
			if (board != null && board.allowsRacketContact(serveOwnerUuid, serveOwnerUuid, true)) {
				ScoreboardMatchRegistry.notifyPointWon(this, -board.sideSignOfServer(), "serve_fault");
			}
			return true;
		}
		if (surface == PingPongPhysics.Surface.GROUND) {
			// 1. 落到地面或球台外障碍物上：一旦未落台直接结束本回合
			boolean ended = normal.y > 0.5;
			if (!ended) {
				TableGeometry.TableSpec nearSpec = TableGeometry.findTableSpec(this.getWorld(), this.getPos());
				double tableTopY = nearSpec != null ? nearSpec.center.y : PINGPONG_TABLE_TOP_Y;
				ended = this.getY() < tableTopY - 0.05;
			}
			if (ended && this.lastHitterSide != 0) {
				int winnerSide = (this.servePhase == 0 && this.lastBounceSide != 0 && this.lastBounceSide != this.lastHitterSide)
						? this.lastHitterSide
						: -this.lastHitterSide;
				traceJudge("out", winnerSide);
				io.github.hiroaaaa.ballsports.core.match.ScoreboardMatchRegistry.notifyPointWon(this, winnerSide, "out");
				io.github.hiroaaaa.ballsports.core.match.ScoreboardMatchRegistry.clearRallySmashNear(this.getWorld(), this.getPos());
				BlockPos nearTable = TableGeometry.findTable(this.getWorld(), this.getPos());
				if (nearTable != null) {
					io.github.hiroaaaa.ballsports.core.match.ScoreboardMatchRegistry.recordFreePlayPoint(this.getWorld(), nearTable, this.getUuid());
				}
			} else if (ended) {
				traceJudge("out(未判：lastHitterSide=0)", 0);
			}
			if (ended) {
				this.pointResolved = true;
			}
			return ended;
		}
		if (surface == PingPongPhysics.Surface.NET) {
			this.netTouchedThisShot = true;
			// 2. 只有正面撞网且彻底失速才算下网死球；擦网上沿带速飞过时允许继续落向对方半台
			double netStopSpeed = this.isGiantScale() ? 0.16 : 0.09;
			if (normal.y <= 0.5 && this.physicsVelocity.length() < netStopSpeed) {
				this.pointResolved = true;
				if (this.lastHitterSide != 0) {
					traceJudge("net", -this.lastHitterSide);
					io.github.hiroaaaa.ballsports.core.match.ScoreboardMatchRegistry.notifyPointWon(this, -this.lastHitterSide, "net");
					io.github.hiroaaaa.ballsports.core.match.ScoreboardMatchRegistry.clearRallySmashNear(this.getWorld(), this.getPos());
					BlockPos nearTable = TableGeometry.findTable(this.getWorld(), this.getPos());
					if (nearTable != null) {
						io.github.hiroaaaa.ballsports.core.match.ScoreboardMatchRegistry.recordFreePlayPoint(this.getWorld(), nearTable, this.getUuid());
					}
				}
				return true;
			}
			return false;
		}
		if (surface == PingPongPhysics.Surface.TABLE && normal.y > 0.5) {
			int side = this.tableHalfSide(this.getPos());
			boolean distinctBounce = (this.lifeTicks - this.lastTableBounceTick) >= 2;
			if (distinctBounce && side != 0) {
				this.lastTableBounceTick = this.lifeTicks;
				if (this.servePhase == 1) {
					if (this.lastHitterSide == 0 || side == this.lastHitterSide) {
						if (this.lastHitterSide != 0 && io.github.hiroaaaa.ballsports.core.match.ScoreboardMatchRegistry.isDoublesMatchEnforced(this)) {
							double wRight = serverRightOffset(this.getPos(), this.lastHitterSide);
							if (wRight < -0.10) {
								this.pointResolved = true;
								traceJudge("doubles_serve_court", -this.lastHitterSide);
								io.github.hiroaaaa.ballsports.core.match.ScoreboardMatchRegistry.notifyPointWon(this, -this.lastHitterSide, "doubles_serve_court");
								io.github.hiroaaaa.ballsports.core.match.ScoreboardMatchRegistry.clearRallySmashNear(this.getWorld(), this.getPos());
								return true;
							}
						}
						// 发球第一跳合法落在本方半台
						this.servePhase = 2;
						this.lastBounceSide = side;
						this.receiverTableBounces = 0;
						this.hitByServe = false;
						return false;
					}
					// 记分赛严格判罚：发球未落本台直接飞过网判失误
					if (io.github.hiroaaaa.ballsports.core.match.ScoreboardMatchRegistry.isMatchServeEnforced(this)) {
						this.pointResolved = true;
						traceJudge("serve_fault(未先落本台)", -this.lastHitterSide);
						io.github.hiroaaaa.ballsports.core.match.ScoreboardMatchRegistry.notifyPointWon(this, -this.lastHitterSide, "serve_fault");
						io.github.hiroaaaa.ballsports.core.match.ScoreboardMatchRegistry.clearRallySmashNear(this.getWorld(), this.getPos());
						return true;
					}
					this.servePhase = 0;
					this.lastBounceSide = side;
					this.receiverTableBounces = 1;
					this.hitByServe = false;
					return false;
				}
				if (this.servePhase == 2) {
					if (side == this.lastBounceSide) {
						this.pointResolved = true;
						traceJudge("serve_fault(两跳同侧)", -this.lastHitterSide);
						io.github.hiroaaaa.ballsports.core.match.ScoreboardMatchRegistry.notifyPointWon(this, -this.lastHitterSide, "serve_fault");
						io.github.hiroaaaa.ballsports.core.match.ScoreboardMatchRegistry.clearRallySmashNear(this.getWorld(), this.getPos());
						return true;
					}
					if (this.lastHitterSide != 0 && io.github.hiroaaaa.ballsports.core.match.ScoreboardMatchRegistry.isDoublesMatchEnforced(this)) {
						double wRight = serverRightOffset(this.getPos(), this.lastHitterSide);
						if (wRight > 0.10) {
							this.pointResolved = true;
							io.github.hiroaaaa.ballsports.core.match.ScoreboardMatchRegistry.notifyPointWon(this, -this.lastHitterSide, "doubles_serve_court");
							io.github.hiroaaaa.ballsports.core.match.ScoreboardMatchRegistry.clearRallySmashNear(this.getWorld(), this.getPos());
							return true;
						}
					}
					if (this.netTouchedThisShot && io.github.hiroaaaa.ballsports.core.match.ScoreboardMatchRegistry.isMatchServeEnforced(this)) {
						// 官方规则：发球擦网并落入对方半台 → Let 重发
						this.pointResolved = true;
						io.github.hiroaaaa.ballsports.core.match.ScoreboardMatchRegistry.notifyServeLet(this);
						return true;
					}
					this.servePhase = 0;
					this.lastBounceSide = side;
					this.receiverTableBounces = 1;
					return false;
				}
				// 3. 乒乓球连续在球台同一侧弹跳两下（未过网或对方漏接）
				if (this.lastBounceSide != 0 && side == this.lastBounceSide) {
					this.receiverTableBounces = Math.max(2, this.receiverTableBounces + 1);
					this.pointResolved = true;
					traceJudge("double_bounce", -side);
					io.github.hiroaaaa.ballsports.core.match.ScoreboardMatchRegistry.notifyPointWon(this, -side, "double_bounce");
					io.github.hiroaaaa.ballsports.core.match.ScoreboardMatchRegistry.clearRallySmashNear(this.getWorld(), this.getPos());
					BlockPos nearTable = TableGeometry.findTable(this.getWorld(), this.getPos());
					if (nearTable != null) {
						io.github.hiroaaaa.ballsports.core.match.ScoreboardMatchRegistry.recordFreePlayPoint(this.getWorld(), nearTable, this.getUuid());
					}
					return true;
				}
				// 4. 非发球回击：第一跳直接落回击球者自己的半台（未过网失误）
				if (!this.hitByServe && this.lastBounceSide == 0
						&& this.lastHitterSide != 0 && side == this.lastHitterSide) {
					this.pointResolved = true;
					traceJudge("own_side", -this.lastHitterSide);
					io.github.hiroaaaa.ballsports.core.match.ScoreboardMatchRegistry.notifyPointWon(this, -this.lastHitterSide, "own_side");
					io.github.hiroaaaa.ballsports.core.match.ScoreboardMatchRegistry.clearRallySmashNear(this.getWorld(), this.getPos());
					BlockPos nearTable = TableGeometry.findTable(this.getWorld(), this.getPos());
					if (nearTable != null) {
						io.github.hiroaaaa.ballsports.core.match.ScoreboardMatchRegistry.recordFreePlayPoint(this.getWorld(), nearTable, this.getUuid());
					}
					return true;
				}
				this.lastBounceSide = side;
				this.receiverTableBounces = (this.lastHitterSide == 0 || side != this.lastHitterSide) ? 1 : 0;
				this.hitByServe = false;
			}
		}
		return false;
	}

	/** 让球「头朝着飞行方向」（原版会用这个 yaw/pitch 做位置包同步）。 */
	private void updateRotationFromVelocity() {
		Vec3d velocity = this.physicsVelocity;
		double horizontal = Math.sqrt(velocity.x * velocity.x + velocity.z * velocity.z);
		if (horizontal > 1.0e-4 || Math.abs(velocity.y) > 1.0e-4) {
			this.setYaw((float) (MathHelper.atan2(velocity.x, velocity.z) * 57.29577951308232));
			this.setPitch((float) (-MathHelper.atan2(velocity.y, horizontal) * 57.29577951308232));
		}
	}

	// ==================================================================
	// 击球（由服务端网络包调用）
	// ==================================================================

	/**
	 * 把出球速度的水平方向按玩家侧偏转一个角度。
	 *
	 * <p>方向约定与「挥拍向哪边偏」一致：侧偏量 s &gt; 0 时向击球者**右手侧**偏转。
	 * 旋转公式直接照搬 {@link StrokeType#worldSwing} 里对局部坐标的写法，
	 * 保证「看到的拍子偏移方向」和「球飞出去偏的方向」是同一个符号。
	 *
	 * @param result   夹紧后的接触结果（速度/自旋/接触量）
	 * @param basis    当拍的前进方向基（只用其水平 forward / right 两轴）
	 * @param side     玩家侧偏量 −1~1（Alt + 滚轮，只有它参与偏转）
	 * @param speed    出球速度大小（格/tick）；水平分量会被重新归一化后乘回这个大小
	 */
	private static PingPongContact.Result applySideDeflection(PingPongContact.Result result,
															 StrokeType.Basis basis,
															 double side, double speed) {
		double deflectDegrees = side * PLAYER_SIDE_MAX_DEGREES;
		if (Math.abs(deflectDegrees) < 1.0e-4 || speed < 1.0e-4) {
			return result;
		}
		Vec3d velocity = result.velocity();
		Vec3d flat = new Vec3d(velocity.x, 0.0, velocity.z);
		double flatLen = flat.length();
		if (flatLen < 1.0e-6) {
			return result;   // 纯竖直方向的球（理论上不该出现）：没有水平方向可偏
		}
		Vec3d flatDir = flat.normalize();
		double rad = Math.toRadians(deflectDegrees);
		double x = flatDir.x * Math.cos(rad) - flatDir.z * Math.sin(rad);
		double z = flatDir.x * Math.sin(rad) + flatDir.z * Math.cos(rad);
		// 只旋转水平速度矢量、保持竖直分量与总速率不变，避免破坏 clampElevation 求得的出球仰角
		Vec3d rotated = new Vec3d(x * flatLen, velocity.y, z * flatLen);
		return new PingPongContact.Result(rotated, result.spin(),
				result.slipSpeed(), result.slipping(), result.normalImpulse());
	}

	/**
	 * 把自旋向量投影成「上旋量」（沿 topAxis = up × 前进方向 的分量，正 = 上旋）。
	 * 夹紧试算只需要知道球是上旋还是下旋、有多强，横向分量对纵向落点影响很小。
	 */
	private static double calculateTopspin(Vec3d spin, Vec3d forward) {
		Vec3d flat = new Vec3d(forward.x, 0.0, forward.z);
		if (flat.lengthSquared() < 1.0e-8) {
			return 0.0;
		}
		flat = flat.normalize();
		Vec3d topspinAxis = new Vec3d(0.0, 1.0, 0.0).crossProduct(flat).normalize();
		// 由 PingPongPhysics#magnusAcceleration = ω×v：当 ω 与 up×dir 同向时，ω×v 朝下（上旋下扎），故正 dot 为上旋
		return spin.dotProduct(topspinAxis);
	}

	/**
	 * 把起跳仰角夹到「这个速度下物理上打得过网」的范围里。
	 *
	 * 【为什么需要】击球点只比台面高 0.23 格，球网却在 1.97 格外高出 0.15 格。
	 * 于是每个速度都有一个**可行的仰角窗口**：太快 → 怎么打都出台；太慢 → 怎么打都爬不过网。
	 * 玩家把拍面压到极限（前倾 + 低力度）或仰到极限（后仰 + 满力度）时就会落到窗口外，
	 * 表现得像「球一碰就下网」这种不讲道理的手感。这里用与运行时同一套公式快速试算，
	 * 把仰角夹回窗口内 —— 结果依然尊重玩家的拍面选择（窗口内不动），只是不再出物理笑话。
	 *
	 * 试算场景取「球台前 0.6 格、台面上方 0.23 格、正对球网」，与 TableGeometry 的击球点一致。
	 */
	private static double clampElevation(double speed, double elevationRad, double topspinRadPerTick,
										 double contactY, double tableTopY, double netX, double farEdgeX) {
		return clampElevation(speed, elevationRad, topspinRadPerTick, contactY, tableTopY, netX, farEdgeX,
				PingPongTableBlock.NET_HEIGHT, TableGeometry.TABLE_HALF_ALONG, PingPongPhysics.PhysicsScale.STANDARD, false);
	}

	private static double clampElevation(double speed, double elevationRad, double topspinRadPerTick,
										 double contactY, double tableTopY, double netX, double farEdgeX,
										 double netHeight, double halfAlong, PingPongPhysics.PhysicsScale scale,
										 boolean isGiant) {
		PingPongPhysics.PhysicsScale sc = scale != null ? scale : PingPongPhysics.PhysicsScale.STANDARD;
		double minNetClearance = isGiant ? 0.22 : 0.10;
		final double netTopY = tableTopY + netHeight;
		double targetLanding = netX + (farEdgeX - netX) * 0.55;

		for (int pass = 0; pass < 2; pass++) {
			double reqClear = pass == 0 ? minNetClearance : (isGiant ? 0.08 : 0.04);
			double maxApexY = Math.max(contactY + (isGiant ? 2.4 : 0.30),
					tableTopY + (isGiant ? (pass == 0 ? 4.2 : 5.4) : (pass == 0 ? 0.96 : 1.20)));
			int maxIndex = (pass == 0 && contactY >= tableTopY - 0.02) ? 92 : 140;
			double minElevation = Double.NaN;
			double maxElevation = Double.NaN;
			double bestOverNetRad = Double.NaN;
			double bestOverNetErr = Double.MAX_VALUE;

			for (int i = 0; i <= maxIndex; i++) {
				double deg = -6.0 + i * 0.5;
				double rad = Math.toRadians(deg);

				double vx = speed * Math.cos(rad);
				double vy = speed * Math.sin(rad);
				double spin = topspinRadPerTick;
				double startX = PADDLE_HIT_NUDGE * Math.cos(rad);
				double x = startX;
				double y = contactY + PADDLE_HIT_NUDGE * Math.sin(rad) + PADDLE_HIT_LIFT;
				double netFrontX = Math.max(x + 0.01, netX - 0.15);
				double netBackX = Math.max(netFrontX + 0.01, netX + 0.04);
				double ownEndX = netX > halfAlong + 0.25
						? Math.max(startX + 0.14, netX - halfAlong - 0.10)
						: Double.NaN;
				boolean checkedFront = false;
				boolean reachedNet = false;
				double netClearance = Double.NaN;
				double landingX = Double.NaN;

				for (int t = 0; t < 240; t++) {
					double prevX = x;
					double prevY = y;
					double magnusX = sc.magnusCoefficient() * (spin * vy);
					double magnusY = sc.magnusCoefficient() * (-spin * vx);
					vx += magnusX;
					vy += -sc.gravity() + magnusY;
					double spd = Math.hypot(vx, vy);
					double factor = MathHelper.clamp(1.0 - (sc.dragLinear() + sc.dragQuadratic() * spd), 0.75, 1.0);
					vx *= factor;
					vy *= factor;
					spin *= sc.spinDecay();
					x += vx;
					y += vy;

					if (y > maxApexY) {
						break;
					}
					if (pass == 0 && !Double.isNaN(ownEndX) && x >= ownEndX && x < netFrontX && y <= tableTopY + 0.01) {
						break;
					}

					if (!checkedFront && x >= netFrontX) {
						double frac = Math.abs(x - prevX) > 1.0e-6 ? MathHelper.clamp((netFrontX - prevX) / (x - prevX), 0.0, 1.0) : 1.0;
						double yFront = MathHelper.lerp(frac, prevY, y);
						netClearance = yFront - netTopY;
						if (netClearance <= reqClear) {
							break;
						}
						checkedFront = true;
					}
					if (!reachedNet && x >= netBackX) {
						double frac = Math.abs(x - prevX) > 1.0e-6 ? MathHelper.clamp((netBackX - prevX) / (x - prevX), 0.0, 1.0) : 1.0;
						double yBack = MathHelper.lerp(frac, prevY, y);
						double backClear = yBack - netTopY;
						netClearance = Double.isNaN(netClearance) ? backClear : Math.min(netClearance, backClear);
						if (netClearance <= reqClear) {
							break;
						}
						reachedNet = true;
						continue;
					}
					if (reachedNet && y <= tableTopY) {
						landingX = x;
						break;
					}
					if (y < tableTopY - 2.5) {
						break;
					}
				}

				if (reachedNet && !Double.isNaN(landingX) && netClearance > reqClear) {
					double err = Math.abs(landingX - targetLanding);
					if (err < bestOverNetErr) {
						bestOverNetErr = err;
						bestOverNetRad = rad;
					}
					double margin = isGiant ? 0.45 : 0.14;
					if (landingX > netX + margin && landingX < farEdgeX - margin) {
						if (Double.isNaN(minElevation)) {
							minElevation = rad;
						}
						maxElevation = rad;
					}
				}
			}

			if (!Double.isNaN(minElevation)) {
				return MathHelper.clamp(elevationRad, minElevation, maxElevation);
			}
			if (pass == 1) {
				return !Double.isNaN(bestOverNetRad) ? bestOverNetRad : Math.toRadians(32.0);
			}
		}
		return Math.toRadians(32.0);
	}

	/** 计算结合击球类型、球拍前倾角与蓄力力度的目标出球仰角（度）。 */
	public static double launchElevationDegrees(StrokeType stroke, double tilt, double power) {
		double base = LAUNCH_BASE_SLOW_DEGREES + (LAUNCH_BASE_FAST_DEGREES - LAUNCH_BASE_SLOW_DEGREES) * power;
		double adjust = (stroke != null && stroke.isLoop())
				? (4.5 - tilt * PADDLE_ELEVATION_MAX_DEGREES)
				: (-tilt * PADDLE_ELEVATION_MAX_DEGREES * 0.65);
		return MathHelper.clamp(base + adjust, MIN_LAUNCH_ELEVATION_DEGREES, 44.0);
	}

	/** 按击球类型与拍面倾角补强拉球上旋/削球下旋。 */
	public static Vec3d adjustStrokeSpin(StrokeType stroke, Vec3d spin, StrokeType.Basis basis,
										 double tilt, double hitPower) {
		if (stroke == null) {
			return spin;
		}
		Vec3d flatForward = new Vec3d(basis.forward().x, 0.0, basis.forward().z);
		if (flatForward.lengthSquared() <= 1.0e-8) {
			return spin;
		}
		Vec3d backspinAxis = flatForward.normalize().crossProduct(new Vec3d(0.0, 1.0, 0.0)).normalize();
		if (stroke.isChop()) {
			double curBackspin = spin.dotProduct(backspinAxis);
			double minChopBackspin = 1.90 + 1.30 * hitPower;
			if (curBackspin < minChopBackspin) {
				return PingPongPhysics.clampSpin(spin.add(backspinAxis.multiply(minChopBackspin - curBackspin)));
			}
		} else if (stroke.isLoop()) {
			double extraTopspin = 0.35 + Math.max(0.0, tilt) * 0.90 + 0.45 * hitPower;
			return PingPongPhysics.clampSpin(spin.add(backspinAxis.multiply(-extraTopspin)));
		}
		return spin;
	}

	/** 兼容旧签名：内部自动采样空间上下文。 */
	public boolean hitByPaddle(LivingEntity player, double tilt, double sideTilt, double power,
							   PlayerHand hand, StrokeType strokeType) {
		TableGeometry.SpatialContext ctx = TableGeometry.captureContext(this.getWorld(), player, this);
		return hitByPaddle(player, tilt, sideTilt, power, hand, strokeType, ctx, 1.0);
	}

	public boolean hitByPaddle(LivingEntity player, double tilt, double sideTilt, double power,
							   PlayerHand hand, StrokeType strokeType, TableGeometry.SpatialContext ctx) {
		return hitByPaddle(player, tilt, sideTilt, power, hand, strokeType, ctx, 1.0);
	}

	/**
	 * 被球拍击中（1 格内精准物理击球，同时支持玩家与女仆等实体）。
	 *
	 * @param player          击球实体（玩家或女仆）
	 * @param tilt            拍面俯仰：&gt; 0 = 前倾（压低弧线+强上旋）；&lt; 0 = 后仰（高弧线/下旋）
	 * @param sideTilt        拍面侧偏：产生侧旋与变线
	 * @param power           击球力度 0~1
	 * @param hand            正手 / 反手
	 * @param ctx             实时人-球-台空间快照
	 * @param speedMultiplier 球速倍率（默认 1.0，女仆不同难度可调节球速）
	 * @return 是否真的打到
	 */
	public boolean hitByPaddle(LivingEntity player, double tilt, double sideTilt, double power,
							   PlayerHand hand, StrokeType strokeType, TableGeometry.SpatialContext ctx,
							   double speedMultiplier) {
		return hitByPaddle(player, tilt, sideTilt, power, hand, strokeType, ctx, speedMultiplier, true, false);
	}

	/**
	 * 被球拍击中（1 格内精准物理击球，同时支持玩家、女仆、发球模式与必杀模式）。
	 */
	public boolean hitByPaddle(LivingEntity player, double tilt, double sideTilt, double power,
							   PlayerHand hand, StrokeType strokeType, TableGeometry.SpatialContext ctx,
							   double speedMultiplier, boolean serveMode, boolean smashMode) {
		return hitByPaddle(player, tilt, sideTilt, power, hand, strokeType, ctx, speedMultiplier, serveMode, smashMode, true);
	}

	/**
	 * 解析击球者手中球拍的纯 Java 物理参数档位（接入底板 + 激活面胶皮 + 情境被动）。
	 */
	protected PaddlePhysicsProfile resolvePaddleProfile(LivingEntity player) {
		return PaddleProfileResolver.resolveForEntity(player, 0.55, false, false, false, false, false,
				this.physicsVelocity.length());
	}

	protected PaddlePhysicsProfile resolvePaddleProfile(LivingEntity player, double hitPower,
														StrokeType stroke, TableGeometry.SpatialContext spatial,
														double incomingSpeed) {
		boolean farTable = spatial != null && spatial.hasTable && spatial.tableCenter != null && player != null
				&& TableGeometry.distanceOutsideTable(spatial.tableCenter, spatial.tableAlongX, player.getPos()) > 1.8;
		return PaddleProfileResolver.resolveForEntity(
				player, hitPower,
				stroke != null && stroke.isLoop(),
				stroke != null && stroke.isDrive(),
				stroke != null && stroke.isPush(),
				stroke != null && stroke.isChop(),
				farTable,
				incomingSpeed);
	}

	/**
	 * 被球拍击中（完整版：含自动模式上台倾角/速度自适应与必杀/固定发球模式求解）。
	 */
	public boolean hitByPaddle(LivingEntity player, double tilt, double sideTilt, double power,
							   PlayerHand hand, StrokeType strokeType, TableGeometry.SpatialContext ctx,
							   double speedMultiplier, boolean serveMode, boolean smashMode, boolean autoTiltAssist) {
		return hitByPaddle(player, tilt, sideTilt, power, hand, strokeType, ctx,
				speedMultiplier, serveMode, smashMode, autoTiltAssist, 0, false, 0.0);
	}

	/**
	 * 被球拍击中（完整版 + Stage 1 直觉造转输入：前推 W / 潜行 Shift / 横扫视角 yawDelta）。
	 */
	public boolean hitByPaddle(LivingEntity player, double tilt, double sideTilt, double power,
							   PlayerHand hand, StrokeType strokeType, TableGeometry.SpatialContext ctx,
							   double speedMultiplier, boolean serveMode, boolean smashMode, boolean autoTiltAssist,
							   int forwardInput, boolean sneaking, double yawDeltaDeg) {
		if (!this.enforcePreHitRallyLegality(player)) {
			return false;
		}
		if (this.hitCooldown > 0) {
			return false;
		}

		double t = MathHelper.clamp(tilt, -1.0, 1.0);
		double s = MathHelper.clamp(sideTilt, -1.0, 1.0);
		double hitPower = MathHelper.clamp(power, 0.0, 1.0);

		double preHitSpeed = this.physicsVelocity.length();
		float preHitTop = this.topSpin;
		float preHitSide = this.sideSpin;

		TableGeometry.SpatialContext spatial = ctx != null ? ctx : TableGeometry.captureContext(this.getWorld(), player, this);
		Vec3d forward = TableGeometry.hitDirection(spatial);

		StrokeType stroke = strokeType == null ? StrokeType.DRIVE_FOREHAND : strokeType;
		stroke = stroke.flipHandIf(hand == PlayerHand.BACKHAND);
		StrokeType.Basis basis = StrokeType.Basis.of(forward);
		PaddlePhysicsProfile profile = resolvePaddleProfile(player, hitPower, stroke, spatial, preHitSpeed);

		double tiltOffset = -t * PLAYER_TILT_MAX_DEGREES + player.getPitch() * AIM_PITCH_WEIGHT;
		Vec3d normal = stroke.worldNormal(basis, tiltOffset);
		double sideDegrees = s * SWING_SIDE_MAX_DEGREES + (hand == PlayerHand.FOREHAND ? 3.5 : -3.5);
		Vec3d swing = stroke.worldSwing(basis, sideDegrees);

		boolean isGiantTable = spatial.tableSpec != null && spatial.tableSpec.isGiant;
		PingPongPhysics.PhysicsScale hitScale = isGiantTable ? PingPongPhysics.PhysicsScale.GIANT : this.currentPhysicsScale();
		double netHeight = spatial.tableSpec != null ? spatial.tableSpec.netHeight : PingPongTableBlock.NET_HEIGHT;
		double halfAlong = spatial.tableSpec != null ? spatial.tableSpec.halfAlong : TableGeometry.TABLE_HALF_ALONG;

		Vec3d incomingVelocity = this.physicsVelocity;
		Vec3d incomingSpin = this.getSpin();
		PingPongContact.Result contactResult = PingPongContact.hit(
				incomingVelocity, incomingSpin,
				hitScale.ballRadius(), PingPongPhysics.MASS, hitScale.inertia(),
				normal, swing, stroke.swingSpeed, hitPower, stroke.surface);

		// Stage 1: 直觉造转 + 对手接球吃转与速度吸能公式
		PingPongSpinPhysics.ActiveSpinInput activeSpin = PingPongSpinPhysics.computeIntuitiveActiveSpin(
				stroke.isLoop(), stroke.isDrive(), stroke.isPush(), stroke.isChop(),
				t, s, hitPower, forwardInput, sneaking, 0, yawDeltaDeg, smashMode && !spatial.isServe);
		boolean matchingCounter = (preHitTop > 0.30F && (stroke.isLoop() || stroke.isDrive()))
				|| (preHitTop < -0.30F && (stroke.isPush() || stroke.isChop()));
		double counterMitigation = (autoTiltAssist && !spatial.isServe)
				? 0.45
				: (matchingCounter ? 0.30 : 0.0);
		PingPongSpinPhysics.ReceiveContactResult receive = PingPongSpinPhysics.resolveReceiveContact(
				preHitSpeed, preHitTop, preHitSide,
				activeSpin.topSpin, activeSpin.sideSpin, hitPower,
				stroke.isDrive() || (smashMode && !spatial.isServe),
				profile, counterMitigation);

		double normalSpeedScale = ScoreboardMatchRegistry.getPingPongNormalSpeedMultiplier(
				this.getWorld(), spatial.hasTable ? spatial.tableCenter : this.getPos(),
				player != null ? player.getUuid() : null);
		double ultimateSpeedScale = ScoreboardMatchRegistry.getPingPongUltimateSpeedMultiplier(
				this.getWorld(), spatial.hasTable ? spatial.tableCenter : this.getPos(),
				player != null ? player.getUuid() : null);

		double maxSpeed = TableGeometry.effectiveMaxHitSpeed(spatial) * Math.max(1.0, profile.speedMul()) * normalSpeedScale;
		double distScale = TableGeometry.farDistanceSpeedScale(spatial);
		double minOutSpeed = stroke.isPush()
				? (spatial.isServe ? 0.17 + 0.14 * hitPower : 0.20 + 0.16 * hitPower)
				: Math.min(TableGeometry.effectiveMaxHitSpeed(spatial) * Math.max(1.0, profile.speedMul()), 0.36 + 0.14 * hitPower);
		if (isGiantTable) {
			minOutSpeed = Math.min(maxSpeed, minOutSpeed * 2.5);
		}
		minOutSpeed *= normalSpeedScale;
		double diffScale = MathHelper.clamp(speedMultiplier, 0.55, 1.45) * distScale;
		double tiltSpeedScale = MathHelper.clamp(1.0 + t * TILT_SPEED_COUPLING, 0.78, 1.25);
		double rawOutSpeed = contactResult.velocity().length() * tiltSpeedScale * diffScale * receive.speedScale * normalSpeedScale;
		double finalOutSpeed = MathHelper.clamp(rawOutSpeed,
				minOutSpeed * (isGiantTable ? 1.0 : Math.min(1.0, diffScale * Math.min(1.0, receive.speedScale))), maxSpeed);
		if (smashMode && !spatial.isServe) {
			double smashMin = (isGiantTable ? 2.45 : 1.38) * Math.min(1.0, profile.speedMul()) * ultimateSpeedScale;
			double smashMax = Math.max(isGiantTable ? 2.75 : 1.55, TableGeometry.effectiveMaxHitSpeed(spatial))
					* Math.max(1.0, profile.speedMul()) * ultimateSpeedScale;
			finalOutSpeed = MathHelper.clamp(1.45 * distScale * profile.speedMul() * ultimateSpeedScale, smashMin, smashMax);
			maxSpeed = smashMax;
		}
		double stamSpeedScale = effectiveStaminaSpeedScale(player, smashMode && !spatial.isServe, spatial.isServe);
		if (stamSpeedScale < 0.999) {
			finalOutSpeed *= stamSpeedScale;
			maxSpeed *= stamSpeedScale;
		}

		if (contactResult.velocity().lengthSquared() > 1.0e-8) {
			contactResult = new PingPongContact.Result(
					contactResult.velocity().normalize().multiply(finalOutSpeed), contactResult.spin(),
					contactResult.slipSpeed(), contactResult.slipping(), contactResult.normalImpulse());
		} else {
			contactResult = new PingPongContact.Result(
					forward.normalize().multiply(finalOutSpeed), contactResult.spin(),
					contactResult.slipSpeed(), contactResult.slipping(), contactResult.normalImpulse());
		}

		float outTop = receive.outTopSpin;
		float outSide = receive.outSideSpin;
		float outWobble = receive.outWobbleAmp;
		float outSink = receive.outSinkBias;
		if (spatial.isServe && spatial.hasTable && serveMode && !stroke.isPush() && !stroke.isChop() && outTop > 0.35F) {
			// 发球高上旋适度封顶防一跳飞出台，保留发球侧下/平快手感
			outTop = 0.35F;
		}
		double[] visualSpinArr = PingPongSpinPhysics.toVisualSpinVector(forward.x, forward.z, outTop, outSide);
		Vec3d syncedVisualSpin = PingPongPhysics.clampSpin(new Vec3d(visualSpinArr[0], visualSpinArr[1], visualSpinArr[2]));
		contactResult = new PingPongContact.Result(
				contactResult.velocity(), syncedVisualSpin,
				contactResult.slipSpeed(), contactResult.slipping(), contactResult.normalImpulse());

		// --- 2. 弧线随前倾角变化 + 发球模式两跳求解 / 可行性兜底夹紧 ---
		double topspinForClamp = calculateTopspin(contactResult.spin(), basis.forward());
		double outgoingSpeed = contactResult.velocity().length();
		double eatElevOffset = !spatial.isServe
				? receive.spinElevationBiasRad * (autoTiltAssist ? 0.30 : 0.85)
				: 0.0;
		double elevationRad = Math.toRadians(launchElevationDegrees(stroke, t, hitPower) + profile.arcBonus()) + eatElevOffset;
		double tableTopY = spatial.hasTable ? spatial.tableCenter.y : PINGPONG_TABLE_TOP_Y;
		// 碰撞箱与球网高度判定以真实球底 getY 为基准（允许低于台面的低球真实向上拉起）
		double contactY = Math.max(tableTopY - 0.65, this.getY());
		Vec3d deflectedHoriz = deflectHorizontal(basis.forward(), s);
		double netX = spatial.distToNet;
		double farX = spatial.distToFarEdge;
		if (spatial.hasTable) {
			double[] range = TableGeometry.oppositeTableRange(spatial, deflectedHoriz);
			netX = range[0];
			farX = range[1];
		}

		boolean useServeAssist = spatial.isServe && spatial.hasTable
				&& (serveMode || stroke.isPush() || stroke.isChop()
				|| io.github.hiroaaaa.ballsports.core.match.ScoreboardMatchRegistry.isMatchServeEnforced(this));
		boolean smashSolved3D = false;
		boolean serveSolved2Bounce = false;
		if (useServeAssist) {
			// 同源两跳闭环辅助发球（普通拍 & 5胶7板定制拍、普通 & 遮挡发球全统一）：先算装备/球速倍率与旋转，再反解不过网绝不撞网的一跳+二跳速度
			boolean pushOrChop = stroke.isPush() || stroke.isChop();
			boolean doublesServe = io.github.hiroaaaa.ballsports.core.match.ScoreboardMatchRegistry.isDoublesMatchEnforced(this);
			Vec3d fixedAxis = TableGeometry.longAxisFor(spatial.tableAlongX, spatial.toward);
			Vec3d oppRight = fixedAxis.crossProduct(new Vec3d(0.0, 1.0, 0.0)).normalize();
			double targetOppU = isGiantTable
					? (spatial.tableSpec.halfAlong * (pushOrChop ? 0.45 : 0.62))
					: (pushOrChop ? (hitPower < 0.45 ? 0.72 : 1.32) : (hitPower < 0.45 ? 1.25 : 1.75));
			double maxOppW = Math.max(0.10, (spatial.tableSpec != null ? spatial.tableSpec.halfAcross : TableGeometry.TABLE_HALF_ACROSS)
					- (isGiantTable ? 0.65 : PingPongBallistics.DEFAULT_INTERIOR_SIDE_MARGIN));
			double rawTargetW;
			if (doublesServe) {
				rawTargetW = -(isGiantTable ? Math.min(maxOppW * 0.55, 3.8) : 0.72);
			} else {
				double projW = 0.0;
				Vec3d lookHoriz = new Vec3d(spatial.playerLook.x, 0.0, spatial.playerLook.z);
				if (lookHoriz.lengthSquared() > 1.0e-6) {
					lookHoriz = lookHoriz.normalize();
					double forwardDot = Math.max(0.35, lookHoriz.dotProduct(fixedAxis));
					double rayU = targetOppU - player.getPos().subtract(spatial.tableCenter).dotProduct(fixedAxis);
					if (rayU > 0.35) {
						double rawProjW = player.getPos().subtract(spatial.tableCenter).dotProduct(oppRight)
								+ lookHoriz.dotProduct(oppRight) * (rayU / forwardDot);
						projW = MathHelper.clamp(rawProjW * 0.70, -maxOppW * 0.80, maxOppW * 0.80);
					}
				}
				rawTargetW = MathHelper.clamp(projW + s * (isGiantTable ? 2.2 : 0.72), -maxOppW, maxOppW);
			}
			double safeOriginY = PingPongBallistics.clampServeSafeOriginY(this.getY(), tableTopY, isGiantTable);
			if (this.getY() < safeOriginY) {
				this.setPosition(this.getX(), safeOriginY, this.getZ());
			}
			double desiredServeSpeed = (pushOrChop ? (0.35 + 0.06 * hitPower) : (0.39 + 0.08 * hitPower))
					* (isGiantTable ? 3.10 : 1.0)
					* MathHelper.clamp(profile.speedMul(), 0.84, 1.15)
					* normalSpeedScale * stamSpeedScale;
			double serveHalfAlong = spatial.tableSpec != null ? spatial.tableSpec.halfAlong : TableGeometry.TABLE_HALF_ALONG;
			double serveHalfAcross = spatial.tableSpec != null ? spatial.tableSpec.halfAcross : TableGeometry.TABLE_HALF_ACROSS;
			PingPongBallistics.ServeSolveResult serveRes = PingPongPhysics.solveClosedLoopServe(
					this.getPos(), spatial.tableCenter, serveHalfAlong, serveHalfAcross, netHeight,
					hitScale, isGiantTable, fixedAxis, oppRight,
					targetOppU, rawTargetW,
					outTop, outSide, outWobble, outSink,
					desiredServeSpeed, doublesServe, PADDLE_HIT_NUDGE, PADDLE_HIT_LIFT);
			Vec3d launchedVel = new Vec3d(serveRes.vx, serveRes.vy, serveRes.vz);
			Vec3d launchedSpin = new Vec3d(serveRes.spinX, serveRes.spinY, serveRes.spinZ);
			outTop = serveRes.topSpin;
			outSide = serveRes.sideSpin;
			outWobble = serveRes.wobbleAmp;
			outSink = serveRes.sinkBias;
			contactResult = new PingPongContact.Result(
					launchedVel, launchedSpin,
					contactResult.slipSpeed(), contactResult.slipping(), contactResult.normalImpulse());
			Vec3d serveFlat = new Vec3d(launchedVel.x, 0.0, launchedVel.z);
			if (serveFlat.lengthSquared() > 1.0e-6) {
				forward = serveFlat.normalize();
			}
			outgoingSpeed = launchedVel.length();
			s = 0.0;
			serveSolved2Bounce = true;
		} else if (outgoingSpeed > 1.0e-4) {
			double solvedSpeed = outgoingSpeed;
			double solvedElev = elevationRad;
			if (smashMode && spatial.hasTable) {
				// 闭环 3D 必定上台必杀求解：先把球安全抬离台面/网高以下（与求解器起击点严格同高）再闭环反解，抑制必杀飞行段飘球偏离
				double safeOriginY = PingPongBallistics.clampSafeOriginY(this.getY(), tableTopY, isGiantTable);
				if (this.getY() < safeOriginY) {
					this.setPosition(this.getX(), safeOriginY, this.getZ());
				}
				PingPongBallistics.SmashSolveResult smashResult = solveClosedLoop3DSmash(
						this.getPos(), spatial, player, contactResult.spin(), s, maxSpeed,
						Math.min(maxSpeed, (isGiantTable ? 2.40 : PLAYER_SMASH_MIN_SPEED) * ultimateSpeedScale * stamSpeedScale),
						this.random);
				if (smashResult != null) {
					Vec3d solvedSmashVel = new Vec3d(smashResult.vx, smashResult.vy, smashResult.vz);
					Vec3d solvedSmashSpin = new Vec3d(smashResult.sx, smashResult.sy, smashResult.sz);
					contactResult = new PingPongContact.Result(
							solvedSmashVel, solvedSmashSpin,
							contactResult.slipSpeed(), contactResult.slipping(), contactResult.normalImpulse());
					Vec3d smashFlat = new Vec3d(solvedSmashVel.x, 0.0, solvedSmashVel.z);
					if (smashFlat.lengthSquared() > 1.0e-6) {
						forward = smashFlat.normalize();
					}
					outgoingSpeed = solvedSmashVel.length();
					outWobble = 0.0F;
					outSink = 0.0F;
					smashSolved3D = true;
				}
			}
			if (!smashSolved3D) {
				if (smashMode) {
					double span = Math.max(0.8, farX - netX);
					double targetDist = netX + span * (0.45 + this.random.nextDouble() * 0.25);
					double[] smashScales = {0.96, 0.91, 0.86, 0.81, 0.76, 0.70, 0.64, 0.56, 0.48, 0.40};
					double endMargin = Math.min(isGiantTable ? 1.8 : 0.42, Math.max(0.20, span * 0.18));
					double[] solved = solveGuaranteedShot(
							this.getY(), tableTopY, outgoingSpeed, topspinForClamp, netX, farX,
							targetDist, Math.toRadians(5.0), smashScales,
							isGiantTable ? 0.95 : 0.36, Math.max(isGiantTable ? 2.25 : 1.06, maxSpeed),
							-26.0, 42.0, 0.25, endMargin, isGiantTable ? 0.12 : 0.045, true, SMASH_MAGNUS_BOOST,
							netHeight, halfAlong, hitScale, isGiantTable);
					solvedSpeed = solved[0];
					solvedElev = solved[1];
				} else if (autoTiltAssist && spatial.hasTable) {
					// 常规自动模式：限制最高弧顶高度并优先中低自然弧线
					double targetFrac = (stroke.isPush() || stroke.isChop()) ? (isGiantTable ? 0.55 : 0.45) : (isGiantTable ? 0.68 : 0.58);
					double targetDist = netX + (farX - netX) * targetFrac;
					double[] autoScales = {0.92, 0.85, 1.00, 0.76, 0.66, 0.55, 0.45, 0.35, 1.06};
					double normalMagnus = normalSpeedScale > 1.25 ? Math.min(2.6, 0.8 + 0.7 * normalSpeedScale) : 1.0;
					double[] solved = solveGuaranteedShot(
							contactY, tableTopY, outgoingSpeed, topspinForClamp, netX, farX,
							targetDist, elevationRad, autoScales, isGiantTable ? 0.85 : 0.22 * normalSpeedScale, maxSpeed,
							9.0, 58.0, 0.50, isGiantTable ? 0.85 : 0.22, isGiantTable ? 0.18 : 0.10, false, normalMagnus,
							netHeight, halfAlong, hitScale, isGiantTable);
					solvedSpeed = solved[0];
					solvedElev = solved[1];
				} else {
					solvedElev = clampElevation(outgoingSpeed, elevationRad, topspinForClamp, contactY, tableTopY, netX, farX,
							netHeight, halfAlong, hitScale, isGiantTable);
				}
				outgoingSpeed = solvedSpeed;
				Vec3d flatDir = new Vec3d(basis.forward().x, 0.0, basis.forward().z).normalize();
				Vec3d launched = new Vec3d(
						flatDir.x * Math.cos(solvedElev),
						Math.sin(solvedElev),
						flatDir.z * Math.cos(solvedElev)).normalize();
				contactResult = new PingPongContact.Result(
						launched.multiply(outgoingSpeed), contactResult.spin(),
						contactResult.slipSpeed(), contactResult.slipping(), contactResult.normalImpulse());
			}
		}

		// --- 3. 侧偏：把出球方向的水平分量按滚轮侧偏与对手来球侧旋吃转角偏转 ---
		if (!smashSolved3D && !serveSolved2Bounce) {
			double eatSideRad = !spatial.isServe
					? receive.spinLateralDeflectRad * (autoTiltAssist ? 0.35 : 0.95)
					: 0.0;
			double totalSideRatio = s + (Math.toDegrees(eatSideRad) / Math.max(1.0, PLAYER_SIDE_MAX_DEGREES));
			contactResult = applySideDeflection(contactResult, basis, totalSideRatio, outgoingSpeed);
		}
		int cooldownTicks = Math.max(1, (int) Math.round(HIT_COOLDOWN_TICKS * profile.cooldownMul()));
		return finishBallHit(player, contactResult.velocity(), contactResult.spin(), forward, hitPower,
				smashMode && !spatial.isServe, true, hand, stroke,
				outTop, outSide, outWobble, outSink, cooldownTicks);
	}

	private static final double[] SMASH_SPEED_TIERS = {1.52, 1.40, 1.28, 1.16, 1.02, 0.88, 0.74, 0.62, 0.50, 0.40, 0.32};
	private static final double[] GIANT_SMASH_SPEED_TIERS = {3.65, 3.30, 2.95, 2.60, 2.25, 1.90, 1.60, 1.35, 1.12, 0.92};
	private static final double[] SMASH_YAW_OFFSETS_DEG = {0.0, -3.0, 3.0, -6.0, 6.0, -10.0, 10.0, -15.0, 15.0, -22.0, 22.0};

	/** 玩家必杀的「速度地板」：低于它就不算必杀了，所以玩家路径不许把上限压到 1.55 以下。 */
	public static final double PLAYER_SMASH_MIN_SPEED = 1.55;

	/** 供女仆与玩家共用的 3D 必定上台高速必杀击球入口（确保双方必杀球速与下扎曲线完全一致）。 */
	public boolean hitBySmash(LivingEntity hitter, TableGeometry.SpatialContext ctx, Vec3d spin,
							  double sideInput, double maxSpeedCap, double power) {
		return hitBySmash(hitter, ctx, spin, sideInput, maxSpeedCap, power, PLAYER_SMASH_MIN_SPEED);
	}

	/**
	 * 带「速度地板」的必杀击球（女仆按难度压球速时使用）。
	 *
	 * <p>由于求解器内部默认按 {@code max(PLAYER_SMASH_MIN_SPEED, maxSpeedCap)} 下限约束，
	 * 女仆降低难度球速时需同步传入较低的 {@code minSmashSpeed} 以使上限真正生效。</p>
	 *
	 * @param minSmashSpeed 速度地板；女仆传自己的上限即可（地板 == 上限 → 上限真正生效）
	 */
	public boolean hitBySmash(LivingEntity hitter, TableGeometry.SpatialContext ctx, Vec3d spin,
							  double sideInput, double maxSpeedCap, double power, double minSmashSpeed) {
		if (!this.enforcePreHitRallyLegality(hitter)) {
			return false;
		}
		if (this.hitCooldown > 0) {
			return false;
		}
		double stamScale = effectiveStaminaSpeedScale(hitter, true, false);
		TableGeometry.SpatialContext spatial = ctx != null ? ctx : TableGeometry.captureContext(this.getWorld(), hitter, this);
		double ultimateSpeedScale = ScoreboardMatchRegistry.getPingPongUltimateSpeedMultiplier(
				this.getWorld(), spatial.hasTable ? spatial.tableCenter : this.getPos(),
				hitter != null ? hitter.getUuid() : null);
		Vec3d forward = TableGeometry.hitDirection(spatial);
		Vec3d outVel;
		Vec3d outSpin = spin;
		if (spatial.hasTable) {
			boolean isGiant = spatial.tableSpec != null && spatial.tableSpec.isGiant;
			double safeOriginY = PingPongBallistics.clampSafeOriginY(this.getY(), spatial.tableCenter.y, isGiant);
			if (this.getY() < safeOriginY) {
				this.setPosition(this.getX(), safeOriginY, this.getZ());
			}
			PingPongBallistics.SmashSolveResult smashResult = solveClosedLoop3DSmash(
					this.getPos(), spatial, hitter, spin, sideInput,
					maxSpeedCap * ultimateSpeedScale * stamScale,
					minSmashSpeed * ultimateSpeedScale * stamScale,
					this.random);
			if (smashResult != null) {
				outVel = new Vec3d(smashResult.vx, smashResult.vy, smashResult.vz);
				outSpin = new Vec3d(smashResult.sx, smashResult.sy, smashResult.sz);
			} else {
				double rescueHoriz = Math.max(0.32, Math.min(0.42, maxSpeedCap * ultimateSpeedScale * stamScale));
				outVel = new Vec3d(forward.x, 0.36, forward.z).normalize().multiply(rescueHoriz);
			}
		} else {
			outVel = forward.normalize().multiply(Math.max(1.25, maxSpeedCap) * ultimateSpeedScale * stamScale);
		}
		Vec3d flat = new Vec3d(outVel.x, 0.0, outVel.z);
		if (flat.lengthSquared() > 1.0e-6) {
			forward = flat.normalize();
		}
		return finishBallHit(hitter, outVel, outSpin, forward, MathHelper.clamp(power, 0.0, 1.0), true, true, null, null);
	}

	/** 由女仆必杀求解器直接提交精确物理必杀初速度与上旋（求解阶段已计入全额阻力/3×马格努斯/球网包络）。 */
	public boolean hitBySolvedSmash(LivingEntity hitter, Vec3d velocity, Vec3d spin,
									  Vec3d fallbackDir, double power) {
		return hitBySolvedSmash(hitter, velocity, spin, fallbackDir, power, null, null);
	}

	/** 携带手别与击球类型信息的同源必杀提交入口（保证女仆与玩家继承完全一致的冷却、胶皮音效与必杀粒子）。 */
	public boolean hitBySolvedSmash(LivingEntity hitter, Vec3d velocity, Vec3d spin,
									  Vec3d fallbackDir, double power,
									  PlayerHand hand, StrokeType stroke) {
		if (!this.enforcePreHitRallyLegality(hitter)) {
			return false;
		}
		if (this.hitCooldown > 0) {
			return false;
		}
		return finishBallHit(hitter, velocity, spin, fallbackDir, MathHelper.clamp(power, 0.0, 1.0),
				true, true, hand, stroke);
	}

	/** 指定目标局部坐标 (targetU, targetW) 的 3D 闭环必杀求解（同时返回高速下自补偿下扎上旋）。 */
	public static PingPongBallistics.SmashSolveResult solveClosedLoopSmashForTarget(
			Vec3d preOrigin, TableGeometry.TableSpec table,
			Vec3d oppDir, Vec3d oppRight,
			double targetU, double targetW,
			Vec3d baseSpin, double desiredSpeed, double minSmashSpeed, double maxSpeedCap) {
		if (table == null) {
			return null;
		}
		return PingPongPhysics.solveClosedLoopSmash(
				preOrigin, table.center, table.halfAlong, table.halfAcross, table.netHeight,
				table.physicsScale(), table.isGiant, oppDir, oppRight,
				targetU, targetW, baseSpin, desiredSpeed, minSmashSpeed, maxSpeedCap,
				PADDLE_HIT_NUDGE, PADDLE_HIT_LIFT);
	}

	/** 指定目标局部坐标 (targetU, targetW) 的 3D 必定上台高速必杀求解（供女仆 AI 与离线物理仿真共用）。 */
	public static Vec3d solveGuaranteed3DSmashForTarget(Vec3d preOrigin, TableGeometry.TableSpec table,
													   Vec3d oppDir, Vec3d oppRight,
													   double targetU, double targetW,
													   Vec3d spin, double maxSpeedCap, double minSmashSpeed) {
		PingPongBallistics.SmashSolveResult closed = solveClosedLoopSmashForTarget(
				preOrigin, table, oppDir, oppRight, targetU, targetW, spin, maxSpeedCap, minSmashSpeed, maxSpeedCap);
		return closed != null ? new Vec3d(closed.vx, closed.vy, closed.vz) : null;
	}

	private static PingPongBallistics.SmashSolveResult solveClosedLoop3DSmash(
			Vec3d preOrigin, TableGeometry.SpatialContext spatial,
			LivingEntity hitter, Vec3d spin, double sideInput,
			double maxSpeedCap, double minSmashSpeed,
			net.minecraft.util.math.random.Random rng) {
		Vec3d tableCenter = spatial.tableCenter;
		boolean isGiant = spatial.tableSpec != null && spatial.tableSpec.isGiant;
		double halfAlong = spatial.tableSpec != null ? spatial.tableSpec.halfAlong : TableGeometry.TABLE_HALF_ALONG;
		double halfAcross = spatial.tableSpec != null ? spatial.tableSpec.halfAcross : TableGeometry.TABLE_HALF_ACROSS;
		Vec3d oppDir = TableGeometry.longAxisFor(spatial.tableAlongX, spatial.toward);
		Vec3d oppRight = oppDir.crossProduct(new Vec3d(0.0, 1.0, 0.0)).normalize();

		double maxSafeW = halfAcross - (isGiant ? 1.10 : PingPongBallistics.DEFAULT_INTERIOR_SIDE_MARGIN);
		double aimW = 0.0;
		Vec3d lookHoriz = new Vec3d(spatial.playerLook.x, 0.0, spatial.playerLook.z);
		if (lookHoriz.lengthSquared() > 1.0e-6) {
			lookHoriz = lookHoriz.normalize();
			double forwardDot = Math.max(0.35, lookHoriz.dotProduct(oppDir));
			double rayU = (isGiant ? halfAlong * 0.62 : 1.45) - hitter.getPos().subtract(tableCenter).dotProduct(oppDir);
			if (rayU > 0.4) {
				double projW = hitter.getPos().subtract(tableCenter).dotProduct(oppRight)
						+ lookHoriz.dotProduct(oppRight) * (rayU / forwardDot);
				aimW = MathHelper.clamp(projW * 0.65, -maxSafeW * 0.75, maxSafeW * 0.75);
			}
		}
		double targetW = MathHelper.clamp(
				aimW + sideInput * (isGiant ? 2.5 : 0.75) + (rng.nextDouble() - 0.5) * (isGiant ? 3.5 : 0.70),
				-maxSafeW, maxSafeW);
		double targetU = isGiant
				? MathHelper.clamp(halfAlong * 0.64 + (rng.nextDouble() - 0.5) * 4.0, halfAlong * 0.40, halfAlong - 1.25)
				: MathHelper.clamp(1.35 + (rng.nextDouble() - 0.5) * 0.75, 0.45, halfAlong - PingPongBallistics.DEFAULT_INTERIOR_END_MARGIN);

		TableGeometry.TableSpec spec = spatial.tableSpec != null
				? spatial.tableSpec
				: TableGeometry.standardSpec(null, tableCenter, spatial.tableAlongX);
		return solveClosedLoopSmashForTarget(
				preOrigin, spec, oppDir, oppRight, targetU, targetW,
				spin, maxSpeedCap, minSmashSpeed, maxSpeedCap);
	}

	/** 统一弹道保底求解器：从真实击球后推点（nudge + lift）与 tickServer 同序积分求解 [speed, elevationRad]。 */
	private static double[] solveGuaranteedShot(double preHitY, double tableTopY, double baseSpeed,
												  double topspinRadPerTick, double netX, double farEdgeX,
												  double targetDist, double prefElevRad,
												  double[] speedScales, double minSpd, double maxSpd,
												  double minDeg, double maxDeg, double stepDeg,
												  double endMargin, double minNetClearance, boolean preferHighestSpeed,
												  double magnusBoost) {
		return solveGuaranteedShot(preHitY, tableTopY, baseSpeed, topspinRadPerTick, netX, farEdgeX,
				targetDist, prefElevRad, speedScales, minSpd, maxSpd, minDeg, maxDeg, stepDeg,
				endMargin, minNetClearance, preferHighestSpeed, magnusBoost,
				PingPongTableBlock.NET_HEIGHT, TableGeometry.TABLE_HALF_ALONG, PingPongPhysics.PhysicsScale.STANDARD, false);
	}

	private static double[] solveGuaranteedShot(double preHitY, double tableTopY, double baseSpeed,
												  double topspinRadPerTick, double netX, double farEdgeX,
												  double targetDist, double prefElevRad,
												  double[] speedScales, double minSpd, double maxSpd,
												  double minDeg, double maxDeg, double stepDeg,
												  double endMargin, double minNetClearance, boolean preferHighestSpeed,
												  double magnusBoost, double netHeight, double halfAlong,
												  PingPongPhysics.PhysicsScale scale, boolean isGiant) {
		PingPongPhysics.PhysicsScale sc = scale != null ? scale : PingPongPhysics.PhysicsScale.STANDARD;
		double netTopY = tableTopY + netHeight;
		double fallbackNetClear = isGiant ? 0.08 : 0.045;
		for (int pass = 0; pass < 2; pass++) {
			double reqNetClear = pass == 0 ? minNetClearance : fallbackNetClear;
			double maxApexY = Math.max(preHitY + (isGiant ? 2.4 : 0.28),
					tableTopY + (isGiant ? (pass == 0 ? 4.4 : 5.6) : (pass == 0 ? 0.90 : 1.08)));
			double localMaxDeg = (!preferHighestSpeed && pass == 0 && preHitY >= tableTopY - 0.02)
					? Math.min(maxDeg, 36.0)
					: maxDeg;
			for (double spdScale : speedScales) {
				double speed = MathHelper.clamp(baseSpeed * spdScale, minSpd, maxSpd);
				double bestRad = Double.NaN;
				double bestScore = Double.MAX_VALUE;
				double minWin = Double.NaN;
				double maxWin = Double.NaN;
				for (double deg = minDeg; deg <= localMaxDeg + 1.0e-4; deg += stepDeg) {
					double rad = Math.toRadians(deg);
					double land = simulateOverNetLanding(preHitY, tableTopY, netTopY, speed, rad, topspinRadPerTick,
							netX, reqNetClear, maxApexY, magnusBoost, halfAlong, sc);
					if (Double.isNaN(land)) {
						continue;
					}
					if (land > netX + Math.min(isGiant ? 0.85 : 0.18, Math.max(0.10, (farEdgeX - netX) * 0.10))
							&& land < farEdgeX - Math.min(endMargin, Math.max(0.12, (farEdgeX - netX) * 0.22))) {
						if (Double.isNaN(minWin)) {
							minWin = rad;
						}
						maxWin = rad;
						double err = Math.abs(land - targetDist);
						if (!preferHighestSpeed) {
							err += Math.abs(rad - prefElevRad) * 0.45;
						}
						if (err < bestScore) {
							bestScore = err;
							bestRad = rad;
						}
					}
				}
				if (!Double.isNaN(bestRad)) {
					if (preferHighestSpeed || spdScale != speedScales[0]) {
						return new double[]{speed, bestRad};
					}
					double clamped = MathHelper.clamp(prefElevRad, minWin, maxWin);
					double blended = MathHelper.lerp(0.55, clamped, bestRad);
					return new double[]{speed, blended};
				}
			}
			if (minNetClearance <= fallbackNetClear) {
				break;
			}
		}
		double rescueApexY = Math.max(preHitY + (isGiant ? 2.6 : 0.35), tableTopY + (isGiant ? 6.0 : 1.15));
		double[] rescueSpeeds = isGiant
				? new double[]{Math.min(1.55, maxSpd), 1.25, 0.95}
				: new double[]{Math.min(0.46, maxSpd), 0.32, 0.24};
		double rescueMinMargin = isGiant ? 0.35 : 0.08;
		double rescueEndMargin = isGiant ? 0.50 : 0.12;
		for (double rescueSpd : rescueSpeeds) {
			double bestRescueRad = Double.NaN;
			double bestRescueErr = Double.MAX_VALUE;
			for (double deg = minDeg; deg <= 56.0; deg += stepDeg) {
				double rad = Math.toRadians(deg);
				double land = simulateOverNetLanding(preHitY, tableTopY, netTopY, rescueSpd, rad, topspinRadPerTick,
						netX, fallbackNetClear, rescueApexY, magnusBoost, halfAlong, sc);
				if (!Double.isNaN(land) && land > netX + rescueMinMargin && land < farEdgeX - rescueEndMargin) {
					double err = Math.abs(land - targetDist);
					if (err < bestRescueErr) {
						bestRescueErr = err;
						bestRescueRad = rad;
					}
				}
			}
			if (!Double.isNaN(bestRescueRad)) {
				return new double[]{rescueSpd, bestRescueRad};
			}
		}
		double fallbackElev = clampElevation(baseSpeed, prefElevRad, topspinRadPerTick,
				Math.max(tableTopY - 0.85, preHitY), tableTopY, netX, farEdgeX, netHeight, halfAlong, sc, isGiant);
		return new double[]{baseSpeed, fallbackElev};
	}

	private static double simulateOverNetLanding(double preHitY, double tableTopY, double netTopY,
												 double speed, double rad, double topspinRadPerTick,
												 double netX, double minNetClearance, double maxApexY,
												 double magnusBoost, double halfAlong,
												 PingPongPhysics.PhysicsScale scale) {
		PingPongPhysics.PhysicsScale sc = scale != null ? scale : PingPongPhysics.PhysicsScale.STANDARD;
		double vx = speed * Math.cos(rad);
		double vy = speed * Math.sin(rad);
		double spin = topspinRadPerTick;
		// 与 finishBallHit 保持完全一致：沿 3D 出球方向前推 PADDLE_HIT_NUDGE 并抬高 PADDLE_HIT_LIFT
		double startX = PADDLE_HIT_NUDGE * Math.cos(rad);
		double x = startX;
		double y = preHitY + PADDLE_HIT_NUDGE * Math.sin(rad) + PADDLE_HIT_LIFT;
		double netFrontX = Math.max(x + 0.01, netX - 0.15);
		double netBackX = Math.max(netFrontX + 0.01, netX + 0.04);
		double ownEndX = netX > halfAlong + 0.25
				? Math.max(startX + 0.14, netX - halfAlong - 0.10)
				: Double.NaN;
		boolean checkedFront = false;
		boolean reachedNet = false;
		for (int t = 0; t < 240; t++) {
			double prevX = x;
			double prevY = y;
			// 与 tickServer 同序：自旋衰减 -> 重力+马格努斯 -> 空气阻力 -> 步进
			spin *= sc.spinDecay();
			double magnusX = sc.magnusCoefficient() * (spin * vy) * magnusBoost;
			double magnusY = sc.magnusCoefficient() * (-spin * vx) * magnusBoost;
			vx += magnusX;
			vy += -sc.gravity() + magnusY;
			double spd = Math.hypot(vx, vy);
			double factor = MathHelper.clamp(1.0 - (sc.dragLinear() + sc.dragQuadratic() * spd), 0.75, 1.0);
			vx *= factor;
			vy *= factor;
			x += vx;
			y += vy;
			if (y > maxApexY) {
				return Double.NaN;
			}
			if (minNetClearance > 0.05 && !Double.isNaN(ownEndX) && x >= ownEndX && x < netFrontX && y <= tableTopY + 0.01) {
				return Double.NaN;
			}
			if (!checkedFront && x >= netFrontX) {
				double frac = Math.abs(x - prevX) > 1.0e-6 ? MathHelper.clamp((netFrontX - prevX) / (x - prevX), 0.0, 1.0) : 1.0;
				double yFront = MathHelper.lerp(frac, prevY, y);
				if (yFront - netTopY <= minNetClearance) {
					return Double.NaN;
				}
				checkedFront = true;
			}
			if (!reachedNet && x >= netBackX) {
				double frac = Math.abs(x - prevX) > 1.0e-6 ? MathHelper.clamp((netBackX - prevX) / (x - prevX), 0.0, 1.0) : 1.0;
				double yBack = MathHelper.lerp(frac, prevY, y);
				if (yBack - netTopY <= minNetClearance) {
					return Double.NaN;
				}
				reachedNet = true;
			}
			if (reachedNet && y <= tableTopY && vy < 0.0) {
				double denomY = prevY - y;
				double frac = Math.abs(denomY) > 1.0e-6 ? MathHelper.clamp((prevY - tableTopY) / denomY, 0.0, 1.0) : 1.0;
				return MathHelper.lerp(frac, prevX, x);
			}
			if (y < tableTopY - 2.5) {
				return Double.NaN;
			}
		}
		return Double.NaN;
	}

	private static Vec3d deflectHorizontal(Vec3d forward, double side) {
		Vec3d flat = new Vec3d(forward.x, 0.0, forward.z);
		if (flat.lengthSquared() < 1.0e-8) {
			return new Vec3d(1.0, 0.0, 0.0);
		}
		Vec3d flatDir = flat.normalize();
		double deflectDegrees = side * PLAYER_SIDE_MAX_DEGREES;
		if (Math.abs(deflectDegrees) < 1.0e-4) {
			return flatDir;
		}
		double rad = Math.toRadians(deflectDegrees);
		return new Vec3d(
				flatDir.x * Math.cos(rad) - flatDir.z * Math.sin(rad),
				0.0,
				flatDir.x * Math.sin(rad) + flatDir.z * Math.cos(rad)).normalize();
	}

	/**
	 * 宽松延伸区（距离 > 1 格）击中：随机生成一个大致正常过网的物理轨迹并随机落在对方台面内。
	 */
	public boolean hitRandomOnTable(LivingEntity player, double power,
									PlayerHand hand, StrokeType strokeType, TableGeometry.SpatialContext ctx) {
		if (!this.enforcePreHitRallyLegality(player)) {
			return false;
		}
		if (this.hitCooldown > 0) {
			return false;
		}
		double hitPower = MathHelper.clamp(power, 0.0, 1.0);
		TableGeometry.SpatialContext spatial = ctx != null ? ctx : TableGeometry.captureContext(this.getWorld(), player, this);
		Vec3d target = TableGeometry.randomTableTarget(spatial, this.random);
		Vec3d start = this.getPos().add(0.0, PingPongPhysics.BALL_RADIUS, 0.0);
		Vec3d toTarget = new Vec3d(target.x - start.x, 0.0, target.z - start.z);
		double horizDist = toTarget.length();
		Vec3d forward = horizDist > 1.0e-5 ? toTarget.normalize() : TableGeometry.hitDirection(spatial);

		StrokeType stroke = strokeType == null ? StrokeType.DRIVE_FOREHAND : strokeType;
		stroke = stroke.flipHandIf(hand == PlayerHand.BACKHAND);
		StrokeType.Basis basis = StrokeType.Basis.of(forward);

		boolean isGiant = spatial.tableSpec != null && spatial.tableSpec.isGiant;
		PingPongPhysics.PhysicsScale sc = isGiant ? PingPongPhysics.PhysicsScale.GIANT : PingPongPhysics.PhysicsScale.STANDARD;
		double normalSpeedScale = this.isAwaitingServe()
				? 1.0
				: ScoreboardMatchRegistry.getPingPongNormalSpeedMultiplier(
						this.getWorld(), spatial.hasTable ? spatial.tableCenter : this.getPos(),
						player != null ? player.getUuid() : null);
		double maxSpd = TableGeometry.effectiveMaxHitSpeed(spatial) * normalSpeedScale;
		double speed = MathHelper.clamp((0.38 + 0.14 * hitPower + (this.random.nextDouble() - 0.5) * 0.06)
						* (isGiant ? 2.55 : 1.0) * normalSpeedScale,
				MIN_HIT_SPEED * Math.min(1.0, normalSpeedScale), maxSpd);
		Vec3d randomSpin = stroke.isLoop()
				? basis.forward().crossProduct(new Vec3d(0.0, 1.0, 0.0)).multiply(-0.6 - this.random.nextDouble() * 0.6)
				: (stroke.isChop() || stroke.isPush())
				? basis.forward().crossProduct(new Vec3d(0.0, 1.0, 0.0)).multiply(0.8 + this.random.nextDouble() * 0.7)
				: Vec3d.ZERO;
		double topspinClamp = calculateTopspin(randomSpin, basis.forward());
		double rawElevRad = Math.toRadians(22.0 + this.random.nextDouble() * 7.0);
		double tableTopY = spatial.hasTable ? spatial.tableCenter.y : PINGPONG_TABLE_TOP_Y;
		double netDist = Math.max(0.45, spatial.distToNet);
		double farDist = Math.max(netDist + 1.0, Math.min(spatial.distToFarEdge, horizDist + (isGiant ? 1.5 : 0.45)));
		double preHitY = Math.max(tableTopY - 0.65, this.getY());
		double netHeight = spatial.tableSpec != null ? spatial.tableSpec.netHeight : PingPongTableBlock.NET_HEIGHT;
		double halfAlong = spatial.tableSpec != null ? spatial.tableSpec.halfAlong : TableGeometry.TABLE_HALF_ALONG;
		double[] solved = solveGuaranteedShot(
				preHitY, tableTopY, speed, topspinClamp, netDist, farDist, horizDist, rawElevRad,
				new double[]{1.00, 0.85, 0.72, 0.58, 0.44, 0.34}, isGiant ? 0.85 : 0.22, maxSpd,
				12.0, 66.0, 0.50, isGiant ? 0.85 : 0.22, isGiant ? 0.20 : 0.13, false, 1.0,
				netHeight, halfAlong, sc, isGiant);
		double safeSpeed = solved[0];
		double safeElev = solved[1];
		Vec3d outVel = new Vec3d(
				forward.x * Math.cos(safeElev),
				Math.sin(safeElev),
				forward.z * Math.cos(safeElev)).normalize().multiply(safeSpeed);
		return finishBallHit(player, outVel, randomSpin, forward, hitPower, false, false, hand, stroke);
	}

	/** 由高精度落点求解器（例如女仆 AI）直接以计算好的物理出球速度与自旋击球。 */
	public boolean hitWithSolvedMotion(LivingEntity hitter, Vec3d velocity, Vec3d spin,
									   Vec3d fallbackDir, double hitPower) {
		if (!this.enforcePreHitRallyLegality(hitter)) {
			return false;
		}
		if (this.hitCooldown > 0) {
			return false;
		}
		return finishBallHit(hitter, velocity, spin, fallbackDir, MathHelper.clamp(hitPower, 0.0, 1.0),
				false, true, null, null);
	}

	/** 由闭环发球/回球求解器直接提交完整预结算的速度与四维旋转参数，严禁二次改写。 */
	public boolean hitWithSolvedMotion(LivingEntity hitter, Vec3d velocity, Vec3d spin,
									   Vec3d fallbackDir, double hitPower,
									   float outTopSpin, float outSideSpin,
									   float outWobbleAmp, float outSinkBias) {
		return hitWithSolvedMotion(hitter, velocity, spin, fallbackDir, hitPower, null, null,
				outTopSpin, outSideSpin, outWobbleAmp, outSinkBias);
	}

	/** 携带手别与击球类型的完整闭环回球/发球提交入口，供女仆真实继承玩家装备冷却、正反面胶皮与击球视听特效。 */
	public boolean hitWithSolvedMotion(LivingEntity hitter, Vec3d velocity, Vec3d spin,
									   Vec3d fallbackDir, double hitPower,
									   PlayerHand hand, StrokeType stroke,
									   float outTopSpin, float outSideSpin,
									   float outWobbleAmp, float outSinkBias) {
		if (!this.enforcePreHitRallyLegality(hitter)) {
			return false;
		}
		if (this.hitCooldown > 0) {
			return false;
		}
		double p = MathHelper.clamp(hitPower, 0.0, 1.0);
		boolean isLoop = stroke != null && stroke.isLoop();
		boolean isDrive = stroke != null && stroke.isDrive();
		boolean isPush = stroke != null && stroke.isPush();
		boolean isChop = stroke != null && stroke.isChop();
		PaddlePhysicsProfile profile = PaddleProfileResolver.resolveForEntity(
				hitter, hand, p, isLoop, isDrive, isPush, isChop, false, this.physicsVelocity.length());
		int cooldownTicks = Math.max(1, (int) Math.round(HIT_COOLDOWN_TICKS * profile.cooldownMul()));
		return finishBallHit(hitter, velocity, spin, fallbackDir, p,
				false, true, hand, stroke, outTopSpin, outSideSpin, outWobbleAmp, outSinkBias, cooldownTicks);
	}

	private double effectiveStaminaSpeedScale(LivingEntity player, boolean smashShot, boolean isServe) {
		if (player == null || this.getWorld().isClient
				|| !io.github.hiroaaaa.ballsports.core.match.ScoreboardMatchRegistry.isStaminaActiveFor(this.getWorld(), player.getUuid())) {
			return 1.0;
		}
		float curStamina = io.github.hiroaaaa.ballsports.core.match.ScoreboardMatchRegistry.getStamina(player.getUuid());
		return (smashShot && !isServe)
				? Math.min(io.github.hiroaaaa.ballsports.core.match.MatchStamina.shotSpeedMultiplier(curStamina),
				io.github.hiroaaaa.ballsports.core.match.MatchStamina.smashPowerMultiplier(curStamina))
				: io.github.hiroaaaa.ballsports.core.match.MatchStamina.shotSpeedMultiplier(curStamina);
	}

	private boolean finishBallHit(LivingEntity player, Vec3d velocity, Vec3d spin,
								  Vec3d fallbackDir, double hitPower, boolean smashShot,
								  boolean velocityStaminaPreScaled,
								  PlayerHand hand, StrokeType stroke) {
		Vec3d refDir = fallbackDir != null && fallbackDir.lengthSquared() > 1.0e-6
				? fallbackDir
				: (velocity.lengthSquared() > 1.0e-6 ? velocity : new Vec3d(1.0, 0.0, 0.0));
		double rawTop = calculateTopspin(spin, refDir);
		float derivedTop = PingPongSpinPhysics.clampSpin(rawTop / 3.4);
		float derivedSide = PingPongSpinPhysics.clampSpin(-spin.y / 3.4);
		boolean isLoop = stroke != null && stroke.isLoop();
		boolean isDrive = stroke != null && stroke.isDrive();
		boolean isPush = stroke != null && stroke.isPush();
		boolean isChop = stroke != null && stroke.isChop();
		PaddlePhysicsProfile profile = PaddleProfileResolver.resolveForEntity(
				player, hand, hitPower, isLoop, isDrive, isPush, isChop, false, this.physicsVelocity.length());
		int cooldownTicks = Math.max(1, (int) Math.round(HIT_COOLDOWN_TICKS * profile.cooldownMul()));
		return finishBallHit(player, velocity, spin, fallbackDir, hitPower, smashShot,
				velocityStaminaPreScaled, hand, stroke,
				derivedTop, derivedSide, (float) profile.wobbleOut(),
				(float) (Math.abs(derivedTop) < 0.45F ? profile.sinkBiasOut() : profile.sinkBiasOut() * 0.30),
				cooldownTicks);
	}

	private boolean finishBallHit(LivingEntity player, Vec3d velocity, Vec3d spin,
								  Vec3d fallbackDir, double hitPower, boolean smashShot,
								  boolean velocityStaminaPreScaled,
								  PlayerHand hand, StrokeType stroke,
								  float outTopSpin, float outSideSpin, float outWobbleAmp,
								  float outSinkBias, int cooldownTicks) {
		boolean wasServe = this.isAwaitingServe();
		if (this.pointResolved && !wasServe) {
			return false;
		}
		if (player != null && !this.getWorld().isClient
				&& io.github.hiroaaaa.ballsports.core.match.ScoreboardMatchRegistry.isStaminaActiveFor(this.getWorld(), player.getUuid())) {
			if (!velocityStaminaPreScaled) {
				double stamMul = effectiveStaminaSpeedScale(player, smashShot, wasServe);
				if (stamMul < 0.999) {
					velocity = velocity.multiply(stamMul);
				}
			}
			float drainMul = io.github.hiroaaaa.ballsports.core.match.ScoreboardMatchRegistry
					.getStaminaDrainMultiplier(this.getWorld(), player.getUuid());
			float cost = io.github.hiroaaaa.ballsports.core.match.MatchStamina.pingPongHitCost(hitPower, smashShot && !wasServe) * drainMul;
			io.github.hiroaaaa.ballsports.core.match.ScoreboardMatchRegistry.consumeStamina(this.getWorld(), player.getUuid(), cost);
		}
		this.setPhysicsVelocity(velocity);
		this.topSpin = PingPongSpinPhysics.clampSpin(outTopSpin);
		this.sideSpin = PingPongSpinPhysics.clampSpin(outSideSpin);
		boolean suppressSmashWeirdness = smashShot && !wasServe;
		this.wobbleAmp = suppressSmashWeirdness ? 0.0F : PingPongSpinPhysics.clampWobble(outWobbleAmp);
		this.sinkBias = suppressSmashWeirdness ? 0.0F : PingPongSpinPhysics.clampSinkBias(outSinkBias);
		this.flightAge = 0;
		this.setSpin((smashShot && !wasServe) ? PingPongPhysics.clampSmashSpin(spin) : PingPongPhysics.clampSpin(spin));
		Vec3d direction = velocity.lengthSquared() < 1.0e-9
				? fallbackDir.normalize()
				: velocity.normalize();

		this.noClip = false;
		this.hitCooldown = Math.max(1, cooldownTicks);
		this.lifeTicks = 0;
		this.restTicks = 0;
		this.pointEndTicks = 0;
		this.lastBounceSide = 0;
		this.receiverTableBounces = 0;
		this.pointResolved = false;
		this.lastTableBounceTick = -10;
		this.hitByServe = wasServe;
		this.servePhase = wasServe ? 1 : 0;
		this.netTouchedThisShot = false;
		this.lastHitterSide = this.tableHalfSide(player.getPos());
		this.setPointEnded(false);
		this.setAwaitingServe(false);
		this.pointHadSmash = smashShot && !wasServe;
		this.setSmashShot(this.pointHadSmash);
		this.lastHitterUuid = player.getUuid();
		if (this.lastHitterSide < 0) {
			this.lastNegSideHitterUuid = player.getUuid();
		} else if (this.lastHitterSide > 0) {
			this.lastPosSideHitterUuid = player.getUuid();
		}
		if (!this.getWorld().isClient) {
			if (!this.isGiantScale() && TableGeometry.findGiantTableNear(this.getWorld(), this.getPos(), 42.0) != null) {
				this.setGiantBallMode(true);
			}
			if (this.lastHitterSide != 0 && !wasServe) {
				this.lockTeamHit(this.lastHitterSide, this.getWorld().getTime(), 4);
			}
		}
		this.bumpMotionRevision();
		if (!this.maidOwnedBall && player instanceof PlayerEntity) {
			this.ownerUuid = player.getUuid();
		}

		Vec3d nudge = direction.lengthSquared() < 1.0e-9 ? Vec3d.ZERO : direction;
		this.setPosition(this.getPos().add(nudge.multiply(PADDLE_HIT_NUDGE))
				.add(0.0, PADDLE_HIT_LIFT, 0.0));

		boolean legalDoublesHit = io.github.hiroaaaa.ballsports.core.match.ScoreboardMatchRegistry.onMatchBallHit(this, player, wasServe);
		if (!legalDoublesHit) {
			this.pointResolved = true;
			this.setPhysicsVelocity(Vec3d.ZERO);
			this.setSpin(Vec3d.ZERO);
			this.setPointEnded(true);
		}

		ModNetworking.broadcastBallMotion(this);

		boolean hiddenServeCloud = wasServe && this.armedHiddenServe;
		this.pointHadHiddenServe = hiddenServeCloud;
		this.armedHiddenServe = false;
		if (this.pointHadHiddenServe) {
			this.hiddenServeStealthTicks = 10;
			this.dataTracker.set(HIDDEN_SERVE_STEALTH, true);
			this.getWorld().playSound(null, this.getX(), this.getY(), this.getZ(),
					SoundEvents.ITEM_ARMOR_EQUIP_LEATHER, SoundCategory.PLAYERS, 0.60F, 1.15F);
		} else {
			this.hiddenServeStealthTicks = 0;
			this.dataTracker.set(HIDDEN_SERVE_STEALTH, false);
		}

		emitUnifiedHitEffects(player, hand, stroke, hitPower, this.pointHadSmash, wasServe,
				this.topSpin, this.sideSpin, this.wobbleAmp, this.sinkBias, hiddenServeCloud);
		return true;
	}

	/**
	 * 客户端按独立开关生成乒乓球击球瞬间爆发粒子：
	 * 仅在 {@code BallSportsClientSettings.isPingPongHitParticlesEnabled()} 为 true 时生成，默认关闭则 0 粒子。
	 */
	public static void spawnClientHitParticles(World world, double px, double py, double pz,
											   byte vfxKind, float hitPower, boolean hiddenServeCloud) {
		if (world == null || !world.isClient
				|| !clientHitParticlesEnabled.getAsBoolean()) {
			return;
		}
		if (hiddenServeCloud) {
			emitClientParticleBurst(world, ParticleTypes.CLOUD, px, py + 0.05, pz, 8, 0.16, 0.10, 0.16, 0.015);
		}
		if (vfxKind == PingPongSpinPhysics.HIT_VFX_SMASH) {
			emitClientParticleBurst(world, ParticleTypes.FLAME, px, py, pz, 10, 0.12, 0.12, 0.12, 0.04);
			emitClientParticleBurst(world, ParticleTypes.CRIT, px, py, pz,
					4 + (int) Math.round(6.0 * MathHelper.clamp(hitPower, 0.0F, 1.0F)),
					0.10, 0.10, 0.10, 0.06);
			return;
		}
		if (vfxKind == PingPongSpinPhysics.HIT_VFX_WEIRD_PIPS) {
			DustParticleEffect pipsDust = new DustParticleEffect(new Vector3f(0.18F, 0.88F, 0.45F), 0.85F);
			emitClientParticleBurst(world, pipsDust, px, py, pz, 7, 0.09, 0.09, 0.09, 0.02);
			return;
		}
		if (vfxKind == PingPongSpinPhysics.HIT_VFX_LOOP) {
			DustParticleEffect loopDust = new DustParticleEffect(new Vector3f(1.0F, 0.38F, 0.12F), 0.82F);
			emitClientParticleBurst(world, loopDust, px, py, pz, 6, 0.08, 0.08, 0.08, 0.02);
			emitClientParticleBurst(world, ParticleTypes.CRIT, px, py, pz, 2, 0.06, 0.06, 0.06, 0.04);
			return;
		}
		if (vfxKind == PingPongSpinPhysics.HIT_VFX_BACKSPIN) {
			DustParticleEffect backDust = new DustParticleEffect(new Vector3f(0.22F, 0.72F, 1.0F), 0.78F);
			emitClientParticleBurst(world, backDust, px, py, pz, 6, 0.08, 0.08, 0.08, 0.015);
			return;
		}
		if (vfxKind == PingPongSpinPhysics.HIT_VFX_SIDESPIN) {
			DustParticleEffect sideDust = new DustParticleEffect(new Vector3f(0.84F, 0.32F, 1.0F), 0.78F);
			emitClientParticleBurst(world, sideDust, px, py, pz, 6, 0.08, 0.08, 0.08, 0.02);
			return;
		}
		DustParticleEffect crispDust = new DustParticleEffect(new Vector3f(0.95F, 0.95F, 0.90F), 0.68F);
		emitClientParticleBurst(world, crispDust, px, py, pz, 4, 0.07, 0.07, 0.07, 0.015);
	}

	private static void emitClientParticleBurst(World world, net.minecraft.particle.ParticleEffect effect,
												double px, double py, double pz, int count,
												double spreadX, double spreadY, double spreadZ, double speed) {
		java.util.concurrent.ThreadLocalRandom rng = java.util.concurrent.ThreadLocalRandom.current();
		for (int i = 0; i < count; i++) {
			double ox = rng.nextGaussian() * spreadX;
			double oy = rng.nextGaussian() * spreadY;
			double oz = rng.nextGaussian() * spreadZ;
			double vx = rng.nextGaussian() * speed;
			double vy = rng.nextGaussian() * speed;
			double vz = rng.nextGaussian() * speed;
			world.addParticle(effect, px + ox, py + oy, pz + oz, vx, vy, vz);
		}
	}

	/**
	 * 玩家与女仆共用的统一击球视听特效通道：
	 * 按击球类型（必杀/弧圈/快攻/削搓/发球）、胶皮（反胶/正胶/生胶/长胶/防弧）与力度播放击球音效，
	 * 并将触球爆发粒子改为 S2C 事件由客户端开关统一门控。
	 */
	private void emitUnifiedHitEffects(LivingEntity hitter, PlayerHand hand, StrokeType stroke,
									   double hitPower, boolean smashShot, boolean wasServe,
									   float outTop, float outSide, float outWobble, float outSink,
									   boolean hiddenServeCloud) {
		RubberType rubber = (hitter != null)
				? PaddleProfileResolver.resolveEffectiveRubber(
						hitter.getMainHandStack(),
						hitter instanceof PlayerEntity ? null : hand)
				: null;
		boolean giantScale = this.isGiantScale();
		float baseVol = giantScale
				? 1.20F
				: (float) MathHelper.clamp(0.75 + 0.35 * hitPower, 0.70, 1.15);
		float basePitch = giantScale
				? (float) MathHelper.clamp(0.58 + 0.10 * hitPower, 0.56, 0.68)
				: (float) MathHelper.clamp(1.55 + 0.30 * hitPower, 1.40, 1.95);
		if (rubber == RubberType.SHORT_PIPS || rubber == RubberType.MEDIUM_PIPS) {
			basePitch *= 1.10F;
		} else if (rubber == RubberType.LONG_PIPS || rubber == RubberType.ANTI_SPIN) {
			baseVol *= 0.88F;
			basePitch *= 0.84F;
		}
		this.getWorld().playSound(null, this.getX(), this.getY(), this.getZ(),
				SoundEvents.BLOCK_BAMBOO_WOOD_HIT, SoundCategory.PLAYERS, baseVol, basePitch);
		this.getWorld().playSound(null, this.getX(), this.getY(), this.getZ(),
				SoundEvents.BLOCK_BAMBOO_HIT, SoundCategory.PLAYERS,
				giantScale ? 1.00F : (float) MathHelper.clamp(0.55 + 0.30 * hitPower, 0.50, 0.95),
				giantScale ? 0.65F : (float) MathHelper.clamp((rubber == RubberType.SHORT_PIPS ? 1.92 : 1.80) + 0.18 * hitPower, 1.65, 2.10));

		if (smashShot && !wasServe) {
			this.getWorld().playSound(null, this.getX(), this.getY(), this.getZ(),
					SoundEvents.ENTITY_PLAYER_ATTACK_CRIT, SoundCategory.PLAYERS,
					giantScale ? 1.25F : 0.95F, giantScale ? 0.62F : 1.45F);
		} else if ((stroke != null && (stroke.isLoop() || stroke.isChop()))
				|| Math.abs(outTop) >= 0.60F || Math.abs(outSide) >= 0.55F) {
			this.getWorld().playSound(null, this.getX(), this.getY(), this.getZ(),
					SoundEvents.ENTITY_PLAYER_ATTACK_SWEEP, SoundCategory.PLAYERS,
					0.24F, stroke != null && stroke.isChop() ? 1.35F : 1.75F);
		}

		if (!(this.getWorld() instanceof ServerWorld)) {
			return;
		}
		byte vfxKind = PingPongSpinPhysics.classifyHitBurstVfxKind(
				rubber == RubberType.LONG_PIPS || rubber == RubberType.MEDIUM_PIPS,
				stroke != null && stroke.isLoop(),
				stroke != null && (stroke.isChop() || stroke.isPush()),
				smashShot, wasServe, outTop, outSide, outWobble, outSink);
		ModNetworking.broadcastPingPongHitParticles(this,
				this.getX(), this.getY() + this.hitboxHalf(), this.getZ(),
				vfxKind, (float) hitPower, hiddenServeCloud);
	}

	public UUID getLastTeamHitterUuid(int teamSideSign) {
		return teamSideSign < 0 ? this.lastNegSideHitterUuid : (teamSideSign > 0 ? this.lastPosSideHitterUuid : null);
	}

	public int getLastHitterSide() {
		return this.lastHitterSide;
	}

	/** 计算落点相对于当前发球人面对球网视线右手侧的偏移（>0 = 发球人右半区）。 */
	private double serverRightOffset(Vec3d pos, int hitterSideSign) {
		TableGeometry.TableSpec spec = TableGeometry.findTableSpec(this.getWorld(), pos);
		if (spec == null) {
			return 0.0;
		}
		Vec3d center = spec.center;
		Vec3d uAxis = spec.alongX ? new Vec3d(1.0, 0.0, 0.0) : new Vec3d(0.0, 0.0, 1.0);
		Vec3d serverOppDir = uAxis.multiply(-hitterSideSign);
		Vec3d serverRight = serverOppDir.crossProduct(new Vec3d(0.0, 1.0, 0.0)).normalize();
		return pos.subtract(center).dotProduct(serverRight);
	}

	// ==================================================================
	// 杂项
	// ==================================================================

	/** 球不参与原版实体推挤，否则会被玩家顶着走。 */
	@Override
	public boolean isCollidable() {
		return false;
	}

	/**
	 * 抛球后的头几 tick 忽略抛球者本人：贴身下落时原版 {@code Entity#move} 会把玩家碰撞箱当墙，
	 * 把球顶住看着像卡在身上。只忽略抛球者，别的玩家/生物照常能挡球。
	 * （方法名以 1.20.1 Yarn 为准：{@code collidesWith}，不是 canCollideWith —— 后者在这个版本不存在。）
	 */
	@Override
	public boolean collidesWith(net.minecraft.entity.Entity other) {
		if (this.noSelfCollisionTicks > 0 && ((this.ownerUuid != null && this.ownerUuid.equals(other.getUuid()))
				|| (this.lastHitterUuid != null && this.lastHitterUuid.equals(other.getUuid())))) {
			return false;
		}
		return super.collidesWith(other);
	}

	@Override
	public boolean canHit() {
		return false;
	}

	/** 192 格内都渲染（高远球/大球台全程可见，跳过小碰撞箱视锥裁剪）。 */
	@Override
	public boolean shouldRender(double distance) {
		return distance < 192.0 * 192.0;
	}

	@Override
	public boolean shouldRender(double cameraX, double cameraY, double cameraZ) {
		double dx = this.getX() - cameraX;
		double dy = this.getY() - cameraY;
		double dz = this.getZ() - cameraZ;
		return (dx * dx + dy * dy + dz * dz) < 192.0 * 192.0;
	}

	@Override
	public net.minecraft.util.math.Box getVisibilityBoundingBox() {
		return this.getBoundingBox().expand(1.2);
	}
}
