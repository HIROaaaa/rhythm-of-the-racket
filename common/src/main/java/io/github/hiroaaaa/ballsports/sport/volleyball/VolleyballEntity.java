package io.github.hiroaaaa.ballsports.sport.volleyball;

import io.github.hiroaaaa.ballsports.core.util.LoadedArea;
import io.github.hiroaaaa.ballsports.core.util.LoadedBlocks;
import io.github.hiroaaaa.ballsports.core.match.*;
import io.github.hiroaaaa.ballsports.core.net.ModNetworking;
import io.github.hiroaaaa.ballsports.core.registry.*;
import io.github.hiroaaaa.ballsports.core.match.NetPlane.Result;
import io.github.hiroaaaa.ballsports.sport.volleyball.core.*;
import io.github.hiroaaaa.ballsports.sport.volleyball.core.VolleyballMatchLogic.Shot;
import net.minecraft.entity.*;
import net.minecraft.entity.data.*;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.*;
import net.minecraft.text.Text;
import net.minecraft.util.math.*;
import net.minecraft.world.World;
import java.util.UUID;
import static io.github.hiroaaaa.ballsports.sport.volleyball.VolleyCourt.RULE;

public final class VolleyballEntity extends Entity {
    public static final double DRAG = VolleyballMatchLogic.DRAG, GRAVITY = VolleyballMatchLogic.GRAVITY;
    private static final TrackedData<Integer> SERVER = DataTracker.registerData(VolleyballEntity.class, TrackedDataHandlerRegistry.INTEGER);
    private static final TrackedData<Long> BOARD = DataTracker.registerData(VolleyballEntity.class, TrackedDataHandlerRegistry.LONG);
    private static final TrackedData<Integer> STATUS = DataTracker.registerData(VolleyballEntity.class, TrackedDataHandlerRegistry.INTEGER);
    final VolleyballMatchLogic rally = new VolleyballMatchLogic();
    private final VolleyballState state = new VolleyballState();
    private UUID owner, session;
    private BlockPos boardPos;
    private ItemStack original = ItemStack.EMPTY;
    private VolleyCourt court;
    private final VolleyMotion prediction = new VolleyMotion();
    private boolean crossed, spent;
    private int bounce, hold;
    int lastHit;
    UUID hitter;

    public VolleyballEntity(EntityType<? extends VolleyballEntity> type, World world) {
        super(type,world);
        setNoGravity(true);
    }

    @Override
    public net.minecraft.network.packet.Packet<net.minecraft.network.listener.ClientPlayPacketListener> createSpawnPacket() {
        return new net.minecraft.network.packet.s2c.play.EntitySpawnS2CPacket(this);
    }

    @Override
    protected void initDataTracker() { dataTracker.startTracking(STATUS,0); dataTracker.startTracking(BOARD,0L); dataTracker.startTracking(SERVER,-1); }
    private double wind() {
        return (dataTracker.get(STATUS) & 256) != 0 ? VolleyCourt.BEACH.windAccel : RULE.windAccel;
    }
    private static final Shot[] SHOTS = Shot.values();
    private Vec3d projectedFrom, projectedVelocity, reception;
    private double projectedHeight, projectedWind;

    // All defenders share this projection, including after a mid-tick deflection.
    Vec3d receptionPoint(VolleyCourt area) {
        Vec3d start = getPos(), velocity = getVelocity();
        double height = area.center.y + 1.65, wind = area.rule.windAccel;
        if (start.equals(projectedFrom) && velocity.equals(projectedVelocity)
                && height == projectedHeight && wind == projectedWind) return reception;
        projectedFrom = start;
        projectedVelocity = velocity;
        projectedHeight = height;
        projectedWind = wind;
        double x = start.x, y = start.y, z = start.z;
        double vx = velocity.x, vy = velocity.y, vz = velocity.z;
        for (int t = 0; t < 50; t++) {
            x += vx;
            y += vy;
            z += vz;
            if (vy < 0 && y < height) break;
            vx = vx * DRAG + wind;
            vy = vy * DRAG - GRAVITY;
            vz *= DRAG;
        }
        reception = new Vec3d(x, y, z);
        return reception;
    }

    public Shot shot() { return SHOTS[dataTracker.get(STATUS) & 7]; }
    public int touches() { return dataTracker.get(STATUS) >> 3 & 7; }
    public boolean dead() { return dataTracker.get(STATUS) < 0 || isRemoved(); }

    boolean belongsTo(VolleyCourt area) {
        return court != null && area != null && area.center.equals(court.center);
    }

    boolean ownedBy(UUID id) { return id.equals(owner); }

    void finishPractice() {
        if (session == null && !dead()) end(-rally.side,"timeout",false);
    }

    public static boolean toss(LivingEntity actor, ItemStack stack) {
        if (!actor.isAlive() || actor.isSpectator() || !stack.isOf(ModItems.VOLLEYBALL)) return false;
        ServerWorld world = (ServerWorld)actor.getWorld();
        UUID uid = actor.getUuid();
        ScoreboardBlockEntity b = ScoreboardMatchRegistry.findActiveMatchForParticipant(world,uid);
        if (b != null && (!b.isVolley() || !VolleyballMatchLogic.canServe(uid,b.getCurrentServerUuid(),
                b.getPhase()==ScoreboardBlockEntity.PHASE_PLAYING,b.volley.live!=null,b.volley.pauseUntil-world.getTime()))) return false;
        boolean token = MatchBallHelper.isMatchBall(stack);
        if (token && (b == null || !MatchBallHelper.matchesSession(stack,b.getPos(),b.getMatchSession()))) return false;
        VolleyCourt c = b == null ? VolleyCourt.find(world,actor.getPos()) : b.volley.court(world);
        if (b != null && (c == null || c.u(actor.getPos())*b.assignedSideSign(uid) < .65)) return false;
        if (c != null && !c.near(actor.getPos())) {
            if (b != null) return false;
            c = null;
        }
        if (b == null && c != null) {
            ScoreboardBlockEntity match = ScoreboardMatchRegistry.activeVolleyCourt(world,c.center);
            if (match != null && match.isVolley()) return false;
        }
        if (b != null && !token) return false;
        if (b == null && !(actor instanceof PlayerEntity) && (c == null || !VolleyPractice.controls(actor))) return false;
        final VolleyCourt area = c;
        if (!LoadedArea.entities(world, VolleyballEntity.class,actor.getBoundingBox().expand(32),
                e -> !e.dead() && (uid.equals(e.owner) || e.belongsTo(area))).isEmpty()) return false;
        VolleyballEntity ball = new VolleyballEntity(ModEntities.VOLLEYBALL,world);
        ball.owner = uid;
        ball.dataTracker.set(SERVER,actor.getId());
        ball.court = c;
        ball.rally.side = b != null ? b.assignedSideSign(uid) : c != null && c.u(actor.getPos()) < 0 ? -1 : 1;
        if (b != null) {
            ball.boardPos = b.getPos();
            ball.dataTracker.set(BOARD,ball.boardPos.asLong());
            ball.session = b.getMatchSession();
        }
        Vec3d dir = Vec3d.fromPolar(0,actor.getYaw());
        ball.setPosition(actor.getPos().add(0,1.45,0).add(dir.multiply(.52)));
        ball.setVelocity(0,.46,0);
        if (!LoadedArea.loaded(world, ball.getBoundingBox()) || !world.spawnEntity(ball)) return false;
        if (b == null) ball.original = stack.split(1);
        else {
            ScoreboardMatchRegistry.reclaimEntityMatchBalls(actor,b.getPos(),b.getMatchSession(),false,0);
            b.volley.live = ball.getUuid();
            b.markDirty();
        }
        ball.animate(actor,Shot.TOSS);
        if (b == null && c != null && VolleySession.maids != null)
            VolleyPractice.begin(world,c,actor,ball);
        return true;
    }

    private ScoreboardBlockEntity board() {
        return session == null ? null : ScoreboardMatchRegistry.getLoadedActiveBoard(getWorld(),boardPos,session);
    }

    public boolean active(PlayerEntity player) {
        if (dead() || player.isSpectator() || !player.isAlive()) return false;
        if (getWorld().isClient && court == null && (dataTracker.get(STATUS) & 64) != 0) {
            court = VolleyCourt.find(getWorld(),player.getPos());
        }
        boolean match = (dataTracker.get(STATUS) & 128) != 0;
        ScoreboardBlockEntity b = match ? ScoreboardMatchRegistry.findActiveMatchForParticipant(getWorld(),player.getUuid()) : null;
        boolean onCourt = court != null ? court.near(player.getPos())
                : dataTracker.get(SERVER) == player.getId() && squaredDistanceTo(player) < 144;
        return state.active(onCourt,
                !match || b != null && b.isVolley() && (getWorld().isClient
                        ? b.getPos().equals(BlockPos.fromLong(dataTracker.get(BOARD))) : b == board()));
    }

    public static VolleyballEntity nearby(PlayerEntity player) {
        VolleyballEntity best = null;
        for (VolleyballEntity ball : LoadedArea.entities(player.getWorld(), VolleyballEntity.class,
                player.getBoundingBox().expand(30), e -> e.active(player))) {
            if (best == null || ball.squaredDistanceTo(player) < best.squaredDistanceTo(player)) best = ball;
        }
        return best;
    }

    public static void swing(PlayerEntity player, int tier, int action, int forward) {
        if (action==VolleyballMatchLogic.CANCEL_DIVE) {
            VolleyDive.cancel(player);
            return;
        }
        VolleyballEntity ball = nearby(player);
        if (ball == null || tier < 1 || tier > 9) return;
        if (action==2 || action==3) VolleyDive.begin(player,action==2 ? 1 : -1,forward);
        else if (action==0 || action==1) ball.hit(player,tier/9.0,action==1 ? Shot.SPIKE : null,null);
    }

    public boolean spikeReady(LivingEntity actor) {
        return !actor.isOnGround() || getY() > actor.getY()+RULE.top;
    }

    void hit(LivingEntity actor, double power, Shot requested, Vec3d target) {
        hit(actor,power,requested,target,null);
    }

    void hit(LivingEntity actor, double power, Shot requested, Vec3d target, VolleyballMatchLogic.Flight planned) {
        boolean save = requested==Shot.DIVE_LEFT || requested==Shot.DIVE_RIGHT;
        if (dead() || !save && !VolleyballMatchLogic.inHitRange(
                getX() - actor.getX(), getY() - actor.getEyeY(), getZ() - actor.getZ(), requested == Shot.SPIKE)) return;
        ScoreboardBlockEntity b = board();
        UUID uid = actor.getUuid();
        int team = b != null ? b.assignedSideSign(uid) : court == null ? -rally.side : court.u(actor.getPos()) < 0 ? -1 : 1;
        boolean serve = shot() == Shot.TOSS;
        if (serve && !uid.equals(owner) || team == 0 || session != null && b == null) return;
        if (serve) team = rally.side;
        boolean player = actor instanceof PlayerEntity;
        double height = getY() - (court == null ? actor.getY() : court.center.y) - RULE.top;
        double actorSide = court == null ? 0 : team*court.u(actor.getPos());
        double ballSide = court == null ? 0 : team*court.u(getPos());
        Vec3d motion = getVelocity();
        boolean block = court != null && VolleyballMatchLogic.canBlock(shot(),team != rally.side,
                !actor.isOnGround() && actor.getY()>court.center.y,actorSide,ballSide,height,team*(court.x ? motion.x : motion.z),motion.y);
        Shot type = save ? requested : player
                ? VolleyballMatchLogic.playerShot(requested==Shot.SPIKE,serve,block,getY()>actor.getEyeY()+.18)
                : serve ? Shot.SERVE : block && (requested==Shot.BLOCK || requested==Shot.SPIKE) ? Shot.BLOCK
                : requested==Shot.BLOCK ? Shot.BUMP : requested;
        if (!VolleyballMatchLogic.legalContact(type,actorSide,ballSide,block)) return;
        if (type != Shot.BLOCK && !VolleyballMatchLogic.ready(serve,age-lastHit)) return;
        if (!player && type == Shot.SPIKE && (planned==null || !VolleyballMatchLogic.maidSpike(!actor.isOnGround(),height)))
            type = Shot.BUMP;
        String fault = rally.contact(uid,team,type);
        if (fault != null && court != null) { end(-team,fault,false); return; }
        crossed = court != null && ballSide <= 0;
        lastHit = age;
        hitter = uid;
        if (save && court != null) target = court.at(team*2,.3,0);
        Vec3d aim = target == null ? actor.getRotationVec(1) : target.subtract(getPos());
        Vec3d dir = new Vec3d(aim.x,0,aim.z).normalize();
        double speed = .25 + .36*power;
        double lift = .44 + .12*power;
        if (type == Shot.SERVE) {
            speed = .4 + .42*power;
            lift = .29 + .16*power + .16*aim.normalize().y;
            if (!actor.isOnGround()) { speed += .12; lift -= .06; }
        } else if (type == Shot.SET) {
            speed *= .65;
            lift += .08;
        } else if (type == Shot.SPIKE) {
            if (player) dir = Vec3d.fromPolar(0,actor.getYaw());
            VolleyballMatchLogic.Flight flight = player ? VolleyballMatchLogic.spike(power,actor.getPitch(),height) : planned;
            speed = flight.speed;
            lift = flight.lift;
            hold = 1;
        } else if (type == Shot.BLOCK) {
            Vec3d incoming = getVelocity();
            Vec3d normal = court.at(-team,0,0).subtract(court.center);
            dir = normal.add(incoming.multiply(.4,0,.4)).add(dir.multiply(.2)).normalize();
            speed = .16 + .55*incoming.horizontalLength();
            lift = getVelocity().y < -.18 ? .24 : -.08;
        }
        if (target != null && type != Shot.BLOCK && type != Shot.SPIKE) {
            double ticks = save ? 31 : type == Shot.SERVE ? 27 : type == Shot.SET ? 29 : 25;
            double travel = (1-Math.pow(DRAG,ticks))/(1-DRAG);
            speed = Math.min(speed,aim.horizontalLength()/travel);
            lift = MathHelper.clamp((aim.y+GRAVITY*(ticks-travel)/(1-DRAG))/travel,-.65,.65);
        }
        setVelocity(dir.multiply(speed).add(0,lift,0));
        syncMotion();
        animate(actor,type);
        if (!player && VolleySession.isMaid(actor) && getWorld() instanceof ServerWorld) {
            ServerWorld sw = (ServerWorld) getWorld();
            io.github.hiroaaaa.ballsports.core.match.MaidNewVoice.Tracker tracker =
                    b != null ? b.volley.voiceTracker : VolleySession.practiceTracker(sw);
            io.github.hiroaaaa.ballsports.core.match.MaidNewVoice voice = null;
            double chance = 0.0;
            if (type == Shot.SERVE) {
                if (court != null && court.rule == VolleyCourt.BEACH) {
                    voice = io.github.hiroaaaa.ballsports.core.match.MaidNewVoice.VOLLEY_BEACH_SERVE;
                    chance = 0.70;
                } else {
                    voice = sw.random.nextBoolean()
                            ? io.github.hiroaaaa.ballsports.core.match.MaidNewVoice.VOLLEY_SERVE_1
                            : io.github.hiroaaaa.ballsports.core.match.MaidNewVoice.VOLLEY_SERVE_2;
                    chance = 0.45;
                }
            } else if (type == Shot.BUMP) {
                voice = io.github.hiroaaaa.ballsports.core.match.MaidNewVoice.VOLLEY_RECEIVE;
                chance = 0.30;
            } else if (type == Shot.SET) {
                voice = io.github.hiroaaaa.ballsports.core.match.MaidNewVoice.VOLLEY_SET;
                chance = 0.30;
            } else if (type == Shot.SPIKE) {
                voice = sw.random.nextBoolean()
                        ? io.github.hiroaaaa.ballsports.core.match.MaidNewVoice.VOLLEY_SPIKE_1
                        : io.github.hiroaaaa.ballsports.core.match.MaidNewVoice.VOLLEY_SPIKE_2;
                chance = 0.55;
            } else if (type == Shot.BLOCK) {
                voice = io.github.hiroaaaa.ballsports.core.match.MaidNewVoice.VOLLEY_BLOCK;
                chance = 0.80;
            } else if (type == Shot.DIVE_LEFT || type == Shot.DIVE_RIGHT) {
                voice = io.github.hiroaaaa.ballsports.core.match.MaidNewVoice.VOLLEY_DIVE;
                chance = 0.80;
            }
            if (voice != null && sw.random.nextDouble() < chance) {
                java.util.List<UUID> participants = b != null
                        ? b.collectParticipantUuids()
                        : java.util.Arrays.asList(owner, hitter);
                io.github.hiroaaaa.ballsports.core.match.MaidNewVoice.emit(sw, actor, voice, tracker, false, true, participants);
            }
        }
        if (actor instanceof net.minecraft.server.network.ServerPlayerEntity && (type == Shot.SERVE || type == Shot.SPIKE)) {
            io.github.hiroaaaa.ballsports.core.util.BallSportsAdvancements.grant(
                    (net.minecraft.server.network.ServerPlayerEntity) actor, "volleyball_first_action");
        }
        boolean spike = type == Shot.SPIKE;
        playSound(spike ? SoundEvents.ENTITY_FIREWORK_ROCKET_BLAST : SoundEvents.ENTITY_SNOWBALL_THROW,.62F,spike ? 1.2F+.45F*(float)power : .8F);
        int count = 8 + (int)(12*power);
        if (spike) for (int i=0;i<count;i++) {
            double t = 2*Math.PI*i/count;
            ((ServerWorld)getWorld()).spawnParticles(ParticleTypes.CLOUD,getX()+.42*Math.cos(t),getY(),getZ()+.42*Math.sin(t),1,0,0,0,.02);
        }
    }

    private void animate(LivingEntity actor, Shot type) {
        dataTracker.set(STATUS,type.ordinal() | Math.min(3,rally.touches)<<3 | (court == null ? 0 : 64) | (session == null ? 0 : 128)
                | (court != null && court.rule == VolleyCourt.BEACH ? 256 : 0));
        if (type==Shot.DIVE_LEFT || type==Shot.DIVE_RIGHT) {
            ((ServerWorld)getWorld()).spawnParticles(ParticleTypes.CLOUD,getX(),getY(),getZ(),6,.2,.08,.2,.03);
            return;
        }
        ModNetworking.broadcastEntityAnim((ServerWorld)getWorld(),actor,(byte)(10+type.ordinal()),null,null,1,10,0);
    }

    private void syncMotion() {
        velocityDirty = true;
        ModNetworking.broadcastVolleyMotion(this,hold>0);
    }

    public float spin(float delta) { return prediction.spin(delta); }

    public void acceptMotion(Vec3d pos, Vec3d velocity, boolean pause) {
        prediction.track(pos);
        setVelocity(velocity);
        hold = pause ? 1 : 0;
    }

    @Override
    public void updateTrackedPositionAndAngles(double x, double y, double z, float yaw, float pitch, int steps, boolean interpolate) {
        if (getWorld().isClient) prediction.track(new Vec3d(x,y,z));
        else super.updateTrackedPositionAndAngles(x,y,z,yaw,pitch,steps,interpolate);
    }

    @Override
    public void tick() {
        if (!getWorld().isClient && !getWorld().isChunkLoaded(getBlockPos())) return;
        super.tick();
        if (getWorld().isClient) {
            prediction.tick(getPos(),getVelocity(),shot(),dead(),hold>0,wind());
            hold = 0;
            setPosition(prediction.position);
            setVelocity(prediction.velocity);
            if (shot() == Shot.SPIKE && !dead()) getWorld().addParticle(ParticleTypes.CLOUD,getX(),getY(),getZ(),0,0,0);
            return;
        }
        if (spent) {
            if (--bounce <= 0) discard();
            else {
                setPosition(getPos().add(getVelocity()));
                setVelocity(getVelocity().multiply(.94).add(0,-GRAVITY,0));
            }
            return;
        }
        ScoreboardBlockEntity b = session == null ? null : board();
        if (session != null && (b == null || !getUuid().equals(b.volley.live))) { discard(); return; }
        if (hold > 0) { hold--; return; }
        if (court != null && session != null && court.isLoaded(getWorld()) && !court.intact(getWorld())) {
            b.resetMatch();
            return;
        }
        if (VolleyballMatchLogic.rallyTimedOut(age, lastHit) || getY() < getWorld().getBottomY()+1
                || session == null && court != null && court.isLoaded(getWorld()) && !court.intact(getWorld())) {
            end(-rally.side,"timeout",false);
            return;
        }
        Vec3d velocity = getVelocity();
        int steps = VolleyballMatchLogic.substeps(velocity.length());
        for (int i=0;i<steps;i++) {
            VolleyDive.contact(this);
            if (spent || lastHit==age) return;
            Vec3d p = getPos(), q = p.add(velocity.multiply(1.0/steps));
            if (court != null) {
                Vec3d a = p.subtract(court.center), d = q.subtract(court.center);
                Result cross = court.rule.sweep(court.x,0,a.x,a.y,a.z,d.x,d.y,d.z);
                if (cross == Result.UNDER) { end(-rally.side,"under",false); return; }
                if (cross == Result.MESH) {
                    setVelocity(-velocity.x*.24, Math.min(-.08,velocity.y*.25),-velocity.z*.24);
                    syncMotion();
                    playSound(SoundEvents.BLOCK_WOOL_HIT,.55F,.7F);
                    return;
                }
                if (cross == Result.OVER && court.u(p) != 0) {
                    crossed = court.u(q)*rally.side <= 0;
                    if (crossed && Math.min(a.y,d.y)<RULE.top+.1) {
                        velocity = velocity.multiply(.91,.85,.91);
                        setVelocity(velocity);
                        syncMotion();
                        playSound(SoundEvents.BLOCK_WOOL_HIT,.4F,1.3F);
                    }
                }
            }
            BlockPos block = BlockPos.ofFloored(q.add(0,-.13,0));
            net.minecraft.block.BlockState s = LoadedBlocks.stateOrAir(getWorld(), block);
            if (!s.isOf(ModBlocks.VOLLEY_NET) && !s.getCollisionShape(getWorld(),block).isEmpty()) {
                boolean floor = court != null && block.getY() == court.center.y-1 && velocity.y < 0;
                double t = floor ? MathHelper.clamp((court.center.y+.13-p.y)/(q.y-p.y),0,1) : 1;
                Vec3d impact = p.lerp(q,t);
                boolean in = floor && court.rule.inside(court.u(impact),court.w(impact));
                int winner = VolleyballMatchLogic.landing(rally.side,crossed,in,court == null ? 0 : court.u(impact));
                setPosition(impact);
                end(winner,shot()==Shot.TOSS ? "miss" : in ? "land" : "out",velocity.y < 0);
                return;
            }
            setPosition(q);
        }
        setVelocity(velocity.multiply(DRAG).add(wind(),-GRAVITY,0));
    }

    private void end(int winner, String reason, boolean ground) {
        ScoreboardBlockEntity b = board();
        UUID recipient = state.finish(owner,b == null ? null : b.getCurrentServerUuid());
        if (recipient == null) return;
        spent = true;
        dataTracker.set(STATUS,dataTracker.get(STATUS) | Integer.MIN_VALUE);
        ServerWorld world = (ServerWorld)getWorld();
        if (b != null) {
            b.awardPointBySideSign(getUuid(),winner,"volley."+reason,shot()==Shot.SPIKE && winner==rally.side);
        } else if (!original.isEmpty()) {
            VolleySession.give(world,recipient,original,getPos());
            original = ItemStack.EMPTY;
            Entity server = world.getEntity(owner);
            if (server instanceof PlayerEntity) ((PlayerEntity)server).sendMessage(Text.translatable("volley."+reason),true);
        }
        if (!ground) { discard(); return; }
        playSound(SoundEvents.BLOCK_SLIME_BLOCK_FALL,.55F,1.25F);
        if (shot()==Shot.SPIKE || court != null && court.rule == VolleyCourt.BEACH) {
            net.minecraft.block.BlockState surface = LoadedBlocks.stateOrAir(getWorld(), getBlockPos().down());
            world.spawnParticles(new net.minecraft.particle.BlockStateParticleEffect(ParticleTypes.BLOCK,surface),
                    getX(),getY(),getZ(),12,.3,.04,.3,.04);
        }
        double up = Math.min(.24,-getVelocity().y*.38);
        bounce = Math.max(1,(int)(2*up/GRAVITY));
        setVelocity(getVelocity().multiply(.18,0,.18).add(0,up,0));
        syncMotion();
    }

    @Override
    protected void writeCustomDataToNbt(NbtCompound tag) {
        if (!original.isEmpty()) {
            tag.putUuid("Owner",owner);
            tag.put("Ball",original.writeNbt(new NbtCompound()));
        }
    }

    @Override
    protected void readCustomDataFromNbt(NbtCompound tag) {
        // A reloaded practice ball is dead. Match inventory is held by the persistent board.
        if (!tag.containsUuid("Owner")) { spent = true; return; }
        owner = tag.getUuid("Owner");
        original = ItemStack.fromNbt(tag.getCompound("Ball"));
        age = VolleyballMatchLogic.RALLY_IDLE_TIMEOUT_TICKS + 1;
    }
}
