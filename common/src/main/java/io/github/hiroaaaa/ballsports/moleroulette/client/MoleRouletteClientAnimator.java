package io.github.hiroaaaa.ballsports.moleroulette.client;

import static io.github.hiroaaaa.ballsports.moleroulette.core.MoleAnimationTimeline.*;

import io.github.hiroaaaa.ballsports.core.client.EntityAnimCache;
import io.github.hiroaaaa.ballsports.moleroulette.core.AnimationVariant;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleRouletteGeometry;
import net.minecraft.entity.LivingEntity;
import io.github.hiroaaaa.ballsports.moleroulette.core.MolePose;
import net.minecraft.util.math.Vec3d;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleFlight;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.math.RotationAxis;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Client-side animation state tracker for Mole Roulette resolve sequences.
 * Both actors share one clock, including the impact hold.
 */
public final class MoleRouletteClientAnimator {
    private static double clock() {
        MinecraftClient mc = MinecraftClient.getInstance();
        return mc.world == null ? 0 : mc.world.getTime() + (double)mc.getRenderTickCounter().getTickDelta(false);
    }

    public static final class ResolveAnim {
        public final BlockPos pos;
        public final int entityId;
        public final int resolveTargetHole, resolveRealHole, facing, round;
        final float initialYaw;
        public final MoleFlight flight;
        public final boolean finale, heavy;
        public final boolean isHit;
        public final boolean substituteTriggered;
        public final AnimationVariant variant;
        public final double startTick;
        public final int duration;
        public final boolean terminal;
        final MoleRouletteSfx sfx;

        ResolveAnim(BlockPos pos, int entityId, int target, int real, int facing, int round, boolean isHit,
                    boolean substituteTriggered, AnimationVariant variant, boolean terminal, int remaining, MoleFlight flight, float windup, boolean heavy, boolean finale, boolean helmet) {
            this.pos = pos;
            this.entityId = entityId;
            resolveTargetHole = target;
            resolveRealHole = isHit ? target : real;
            this.facing = facing;
            this.round = round;
            this.isHit = isHit;
            this.substituteTriggered = substituteTriggered;
            this.variant = variant == null ? AnimationVariant.STANDARD : variant;
            this.terminal = terminal;
            this.flight = flight;
            initialYaw = windup;
            this.heavy = heavy;
            this.finale = finale;
            this.sfx = new MoleRouletteSfx(isHit,this.variant,heavy,helmet,finale,flight);
            duration = finale ? FINALE : io.github.hiroaaaa.ballsports.moleroulette.core.MoleRouletteEngine.duration(isHit, variant, terminal);
            startTick = clock() - (duration-remaining);
        }

        public float tick() {
            return MathHelper.clamp((float)(clock()-startTick), 0, duration);
        }

        public float progress() {
            return tick()/duration;
        }

        public boolean expired() {
            // Hold the last pose across short packet jitter, bounded if the final sync is lost.
            return clock()-startTick >= duration+3;
        }
    }

    private static final Map<BlockPos, ResolveAnim> MACHINE_ANIMS = new ConcurrentHashMap<BlockPos, ResolveAnim>();
    private static final Map<Integer, ResolveAnim> ENTITY_ANIMS = new ConcurrentHashMap<Integer, ResolveAnim>();

    private static final Map<Integer, Runnable> RESTORE = new java.util.HashMap<>();

    public static void afterRender(int id, Runnable restore) {
        RESTORE.merge(id, restore, (first, last) -> () -> { last.run(); first.run(); });
    }

    public static void finishRender(int id) {
        Runnable restore = RESTORE.remove(id);
        if (restore != null) restore.run();
    }

    private MoleRouletteClientAnimator() {
    }

    public static void triggerResolve(BlockPos pos, int partnerId, int entityId, int target, int real, int facing, int round, boolean isHit,
                                      boolean substituteTriggered, AnimationVariant variant, boolean terminal, int remaining, MoleFlight flight, float windup, boolean heavy, boolean finale, boolean helmet) {
        ResolveAnim previous = getMachineAnim(pos);
        if (previous != null && previous.entityId == entityId && previous.variant == variant
                && previous.isHit == isHit && ENTITY_ANIMS.get(partnerId) == previous
                && previous.finale == finale && previous.round == round && previous.resolveTargetHole == target) return;
        stop(pos);
        ResolveAnim anim = new ResolveAnim(pos, entityId, target, real, facing, round, isHit, substituteTriggered, variant, terminal, remaining, flight, windup, heavy, finale, helmet);
        if (pos != null) {
            MACHINE_ANIMS.put(pos, anim);
        }
        if (partnerId >= 0) ENTITY_ANIMS.put(partnerId, anim);
        if (entityId >= 0) {
            ENTITY_ANIMS.put(Integer.valueOf(entityId), anim);
        }
    }

    public static void stop(BlockPos pos) {
        MACHINE_ANIMS.remove(pos);
        ENTITY_ANIMS.values().removeIf(a -> a.pos.equals(pos));
    }

    public static ResolveAnim getMachineAnim(BlockPos pos) {
        if (pos == null) {
            return null;
        }
        ResolveAnim anim = MACHINE_ANIMS.get(pos);
        if (anim != null && anim.expired()) {
            stop(pos);
            return null;
        }
        return anim;
    }

    public static EntityAnimCache.BonePose sampleMaid(LivingEntity entity) {
        if (entity == null) {
            return null;
        }
        ResolveAnim anim = ENTITY_ANIMS.get(Integer.valueOf(entity.getId()));
        if (anim == null) {
            return null;
        }
        if (anim.expired()) {
            ENTITY_ANIMS.remove(Integer.valueOf(entity.getId()));
            return null;
        }
        MolePose p = joints(anim,entity.getId());
        EntityAnimCache.BonePose out = new EntityAnimCache.BonePose();
        out.swingActive = out.hasHeadOverride = true;
        out.headWorldRotX = p.head;
        out.bodyRotX = p.torso;
        out.bodyRotZ = p.sway;
        out.leftArmRotX = p.left;
        out.rightArmRotX = p.right;
        out.rightArmRotY = p.yaw;
        out.leftArmRotY = -p.yaw;
        out.rightArmRotZ = p.roll;
        out.leftArmRotZ = -p.roll;
        out.tailSweep = p.tail;
        return out;
    }

    private static MolePose joints(ResolveAnim a, int id) {
        return MolePose.sample(a.variant,a.isHit,a.entityId == id,a.finale,a.flight,a.tick());
    }

    public static MolePose joints(int id) {
        return joints(ENTITY_ANIMS.get(id),id);
    }

    // Apply in body-local space, outside model setup so even a custom rig follows the stunt.
    public static void transform(LivingEntity actor, MatrixStack matrices, float delta, net.minecraft.client.render.VertexConsumerProvider buffers, int light) {
        EntityAnimCache.BonePose pose = sampleMaid(actor);
        if (pose == null) return;
        ResolveAnim anim = ENTITY_ANIMS.get(actor.getId());
        float t = anim.tick();
        boolean victim = anim.entityId == actor.getId();
        boolean attacker = victim != anim.isHit;
        float target = MoleRouletteGeometry.yawToFaceHole(anim.resolveTargetHole, anim.facing);
        float yaw = MoleRouletteGeometry.yawToFaceHole(anim.resolveRealHole, anim.facing)+180;
        if (anim.finale) yaw = anim.facing+180;
        else if (attacker) {
            yaw = anim.initialYaw + MathHelper.wrapDegrees(target-anim.initialYaw)*progress(t,0,WINDUP);
            if (anim.flight != null) yaw += MathHelper.wrapDegrees(anim.flight.yaw()-yaw)*progress(t,LAUNCH,anim.flight.impact);
        } else if (!anim.isHit && anim.variant == AnimationVariant.MAID_BONK) {
            yaw += MathHelper.wrapDegrees(target-yaw)*progress(t,EMERGE,COUNTER);
        } else if (!anim.isHit && anim.variant.isWineFoxSpecial()) yaw += 180*progress(t,EMERGE,COUNTER);
        float body = actor.bodyYaw, oldBody = actor.prevBodyYaw, head = actor.headYaw, oldHead = actor.prevHeadYaw;
        float pitch = actor.getPitch(), oldPitch = actor.prevPitch;
        afterRender(actor.getId(), () -> {
            actor.bodyYaw = body;
            actor.prevBodyYaw = oldBody;
            actor.headYaw = head;
            actor.prevHeadYaw = oldHead;
            actor.setPitch(pitch);
            actor.prevPitch = oldPitch;
        });
        actor.prevBodyYaw = actor.bodyYaw = actor.prevHeadYaw = actor.headYaw = yaw;
        actor.setPitch(actor.prevPitch = (float)Math.toDegrees(pose.headWorldRotX));
        MoleRouletteRenderer.actorProps(actor, matrices, buffers, light, yaw, anim, pose, delta);
        MoleFlight f = victim ? anim.flight : null;
        float land = f == null ? 0 : ramp(t, f.impact-2, 2);
        float bank = f == null ? 0 : 78*ramp(t,LAUNCH,4);
        double pivot = actor.getHeight()*.51;
        if (anim.finale) {
            matrices.translate(0,joints(anim,actor.getId()).hop,0);
        } else {
            double[] point = null;
            if (f != null && t >= LAUNCH) point = f.at(t);
            else if (attacker) point = MoleRouletteGeometry.step(anim.resolveTargetHole,anim.facing,
                    anim.isHit && anim.variant.isWineFoxSpecial(),t);
            else if (!anim.isHit && t >= IMPACT) point = MoleRouletteGeometry.counterPosition(anim.resolveRealHole,
                    anim.resolveTargetHole,anim.facing,anim.variant,t);
            else if (anim.isHit && t >= 6) point = MoleRouletteGeometry.peek(anim.resolveRealHole,anim.facing,
                    actor.getHeight(),anim.variant.isWineFoxSpecial(),anim.substituteTriggered,t);
            if (point != null) {
                Vec3d correction = Vec3d.ofBottomCenter(anim.pos).add(vector(point)).subtract(actor.getLerpedPos(delta));
                matrices.translate(correction.x, correction.y, correction.z);
            }
        }
        if (f != null && land > 0) {
            double lift = f.wall() ? 0 : (.25 + .08*Math.sin(Math.PI*ramp(t,f.impact,5)) - pivot);
            matrices.translate(.17*f.nx*land, lift*land, .17*f.nz*land);
        }
        matrices.translate(0, pivot, 0);
        matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(-yaw));
        matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(bank*(1-land)));
        if (f != null && f.wall()) matrices.scale(1,1,1-.66F*land);
        float pitchAngle = f != null && !f.wall() ? 90*land : 0;
        matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(pitchAngle));

        matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(yaw));
        matrices.translate(0, -pivot, 0);
    }

    public static float spread(int id) {
        ResolveAnim a = ENTITY_ANIMS.get(id);
        if (a == null || a.entityId != id || a.flight == null || a.expired()) return 0;
        return .63F*ramp(a.tick(), a.flight.impact-2, 2);
    }

    public static boolean performing(int id) {
        ResolveAnim a = ENTITY_ANIMS.get(id);
        return a != null && !a.expired();
    }

    private static float ease(float tick, int start, int duration) {
        float u = ramp(tick,start,duration);
        return u*u*(3-2*u);
    }

    private static Vec3d vector(double[] xyz) {
        return new Vec3d(xyz[0],xyz[1],xyz[2]);
    }

    public static Vec3d[] camera(ResolveAnim a) {
        Vec3d center = Vec3d.ofBottomCenter(a.pos);
        float t = a.tick();
        Vec3d focus = center.add(0,4,0);
        if (a.finale) {
            double angle = Math.toRadians(a.facing)+t*.014-.7;
            double distance = 4.3-t*.018;
            return new Vec3d[]{focus, focus.add(Math.sin(angle)*distance,.65,-Math.cos(angle)*distance)};
        }
        double[] target = MoleRouletteGeometry.holeOffset(a.resolveTargetHole,a.facing);
        double[] real = MoleRouletteGeometry.holeOffset(a.resolveRealHole,a.facing);
        float pan = a.isHit ? 0 : ease(t,IMPACT,EMERGE-IMPACT);
        focus = focus.add(.48*(target[0]*(1-pan)+real[0]*pan),-.17,.48*(target[1]*(1-pan)+real[1]*pan));
        Vec3d hero = vector(MoleRouletteGeometry.hero(a.resolveTargetHole,a.facing));
        Vec3d other = vector(MoleRouletteGeometry.hero(a.resolveRealHole,a.facing));
        double angle = Math.atan2(hero.x,hero.z);
        angle += MathHelper.wrapDegrees(Math.toDegrees(Math.atan2(other.x,other.z)-angle))*Math.PI/180*pan;
        int beat = a.isHit ? (a.variant.isWineFoxSpecial() ? POP : IMPACT) : COUNTER;
        double zoom = 1-.31*ease(t,4,WINDUP)+.32*ease(t,beat,10);
        Vec3d offset = new Vec3d(Math.sin(angle)*3.9,1.85,Math.cos(angle)*3.9).multiply(zoom);
        double shake = (1-ramp(t,beat,4))*(t>=beat ? .09 : 0);
        if (a.isHit) {
            double lift = a.variant.isWineFoxSpecial() ? ease(t,POP,HANG-POP)*(1-ease(t,DROP,FOX_SINK-DROP)) : 0;
            focus = focus.add(0,-.24+1.37*lift,0);
            offset = offset.multiply(1+.18*lift);
        }
        if (a.flight != null && t >= LAUNCH) {
            MoleFlight f = a.flight;
            Vec3d chase = center.add(vector(f.at(t))).add(0, f.wall() ? .96 : .94-.55*ease(t,f.impact-3,3),0);
            focus = focus.lerp(chase,ease(t,LAUNCH,2));
            Vec3d close = vector(f.closeUp());
            double push = f.push(t);
            double turn = MathHelper.wrapDegrees(Math.toDegrees(Math.atan2(close.x,close.z)-angle));
            double azimuth = angle+Math.toRadians(turn)*push;
            double radius = offset.horizontalLength()*(1-push)+close.horizontalLength()*push;
            offset = new Vec3d(Math.sin(azimuth)*radius, offset.y*(1-push)+close.y*push, Math.cos(azimuth)*radius);
            if (t >= f.impact) shake = .11*(1-ramp(t,f.impact,5));
        }
        return new Vec3d[]{focus,focus.add(offset).add(shake*Math.cos(6*t),shake*Math.sin(5*t),0)};
    }

    private static float ramp(float t, int start, int duration) {
        return MathHelper.clamp((t-start)/duration, 0, 1);
    }

    public static boolean seated(int id) {
        ResolveAnim a = ENTITY_ANIMS.get(id);
        return a != null && a.finale && a.entityId == id && !a.expired();
    }

    public static float inversion(int id) {
        ResolveAnim a = ENTITY_ANIMS.get(id);
        if (a == null || a.expired() || a.finale || !a.isHit || !a.variant.isWineFoxSpecial() || a.entityId != id) return 0;
        return io.github.hiroaaaa.ballsports.moleroulette.core.MoleAnimationTimeline.inversion(a.tick());
    }

    public static void clear() {
        RESTORE.values().forEach(Runnable::run);
        RESTORE.clear();
        MACHINE_ANIMS.clear();
        ENTITY_ANIMS.clear();
    }
}
