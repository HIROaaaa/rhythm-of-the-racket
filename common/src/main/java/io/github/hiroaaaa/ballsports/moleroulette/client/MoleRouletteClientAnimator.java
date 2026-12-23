package io.github.hiroaaaa.ballsports.moleroulette.client;

import io.github.hiroaaaa.ballsports.core.client.EntityAnimCache;
import io.github.hiroaaaa.ballsports.moleroulette.core.AnimationVariant;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleRouletteGeometry;
import net.minecraft.entity.LivingEntity;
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

        ResolveAnim(BlockPos pos, int entityId, int target, int real, int facing, int round, boolean isHit,
                    boolean substituteTriggered, AnimationVariant variant, boolean terminal, int remaining, MoleFlight flight, float windup, boolean heavy, boolean finale) {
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
            duration = finale ? 100 : io.github.hiroaaaa.ballsports.moleroulette.core.MoleRouletteEngine.duration(isHit, variant, terminal);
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
                                      boolean substituteTriggered, AnimationVariant variant, boolean terminal, int remaining, MoleFlight flight, float windup, boolean heavy, boolean finale) {
        ResolveAnim previous = getMachineAnim(pos);
        if (previous != null && previous.entityId == entityId && previous.variant == variant
                && previous.isHit == isHit && ENTITY_ANIMS.get(partnerId) == previous
                && previous.finale == finale && previous.round == round && previous.resolveTargetHole == target) return;
        stop(pos);
        ResolveAnim anim = new ResolveAnim(pos, entityId, target, real, facing, round, isHit, substituteTriggered, variant, terminal, remaining, flight, windup, heavy, finale);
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
        float t = anim.tick();
        boolean victim = anim.entityId == entity.getId();
        boolean fox = anim.variant.isWineFoxSpecial();
        float raise = ramp(t, 0, MoleRouletteGeometry.TURN);
        float strike = ramp(t, MoleRouletteGeometry.TURN, MoleRouletteGeometry.IMPACT - MoleRouletteGeometry.TURN);
        float hold = 1-ramp(t, anim.isHit ? (fox ? 34 : 26) : 25, 10);
        float arc = ramp(t, 16, 19)*(1-ramp(t, 42, 16));
        float recoil = ramp(t, anim.isHit ? MoleRouletteGeometry.RELEASE : 42, 5)*(1-ramp(t, anim.isHit ? 49 : 55, 10));
        EntityAnimCache.BonePose out = new EntityAnimCache.BonePose();
        out.swingActive = true;
        boolean landed = victim && anim.flight != null && t >= anim.flight.impact;
        out.hasHeadOverride = true;
        out.headWorldRotX = MoleRouletteGeometry.headPitch(victim != anim.isHit, fox && anim.isHit, landed, t);
        if (landed) {
            float bounce = (float)Math.sin(Math.PI*ramp(t, anim.flight.impact, 5));
            out.rightArmRotZ = (anim.flight.wall() ? 2.12F : 1.9F) + .22F*bounce;
            out.leftArmRotZ = -out.rightArmRotZ;
        } else if (anim.finale || anim.terminal && t >= 65) {
            out.headWorldRotX = victim ? .35F : -.3F;
            out.bodyRotX = victim ? .64F : -.15F;
            out.leftArmRotX = victim ? -2.4F : .24F;
            out.rightArmRotX = victim ? -2.4F : -2.65F;
            out.leftArmRotZ = victim ? -.45F : -.7F;
            out.rightArmRotZ = victim ? .45F : .85F + .38F*(float)Math.sin(t);
            out.kick = victim ? 1.45F : 0;
        } else if (victim != anim.isHit) {
            float pull = fox && anim.isHit ? ramp(t, 14, 6) : 0;
            out.rightArmRotX = out.leftArmRotX = -(3.18F*raise - 1.85F*strike*strike)*hold - recoil;
            out.rightArmRotY = -.38F*hold;
            out.leftArmRotY = -out.rightArmRotY;
            out.bodyRotX = (.95F*strike - .23F*raise)*hold - 1.18F*recoil;
            if (pull > 0) {
                float tug = .5F + .5F*(float)Math.cos((t-23)*.93);
                out.bodyRotX = (.62F - 1.65F*tug)*pull*hold;
                out.rightArmRotX = out.leftArmRotX = -(1.67F-.55F*tug)*hold;
            }
            if (!anim.isHit && t >= 38) {
                out.leftArmRotZ = -1.5F*recoil;
                out.rightArmRotZ = 1.5F*recoil;
            }
        } else if (anim.isHit && !anim.substituteTriggered) {
            out.bodyRotX = -.98F*recoil;
            out.rightArmRotX = out.leftArmRotX = -2.35F*recoil;
            out.rightArmRotZ = .65F*recoil;
            out.leftArmRotZ = -.65F*recoil;
            if (fox) out.tailSweep = .65F*(float)Math.sin((t >= 12 && t < 16 ? 12 : t)*.6);
        } else if (!anim.isHit && anim.variant == AnimationVariant.MAID_BONK) {
            float blow = ramp(t, 32, 6);
            out.rightArmRotX = out.leftArmRotX = -(2.9F-1.7F*blow)*arc;
            out.bodyRotX = (.83F*(1-ramp(t, 28, 4)) + .84F*blow)*arc;
            out.kick = .86F*(float)Math.sin(t*1.35)*arc*(1-ramp(t, 30, 3));
        } else if (!anim.isHit) {
            out.bodyRotX = -.87F*arc;
            out.rightArmRotZ = -1.3F*arc;
            out.leftArmRotZ = 1.3F*arc;
            if (fox) out.tailSweep = (3.4F*ramp(t, 30, 8)-1.7F)*arc;
            else out.kick = 1.48F*arc;
        }
        return out;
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
            yaw = anim.initialYaw + MathHelper.wrapDegrees(target-anim.initialYaw)*ramp(t,0,7);
            if (anim.flight != null) yaw += MathHelper.wrapDegrees(anim.flight.yaw()-yaw)*ramp(t,42,anim.flight.impact-42);
        } else if (!anim.isHit && anim.variant == AnimationVariant.MAID_BONK) {
            yaw += MathHelper.wrapDegrees(target-yaw)*ramp(t,23,10);
        } else if (!anim.isHit && anim.variant.isWineFoxSpecial()) yaw += 360*ramp(t,23,15);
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
        float bank = 0;
        if (!anim.isHit && !anim.finale) {
            if (anim.entityId == actor.getId()) bank = 78*ramp(t, 42, 4)*(1-ramp(t, 56, 9));
            else if (anim.variant.isWineFoxSpecial()) bank = -72*ramp(t, 23, 8)*(1-ramp(t, 41, 13));
        }
        MoleFlight f = victim ? anim.flight : null;
        float land = f == null ? 0 : ramp(t, f.impact-2, 2);
        double pivot = actor.getHeight()*.51;
        if (f != null && t >= 42) {
            Vec3d path = Vec3d.ofBottomCenter(anim.pos).add(vector(f.at(t)));
            Vec3d correction = path.subtract(actor.getLerpedPos(delta));
            matrices.translate(correction.x, correction.y, correction.z);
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
        matrices.multiply(RotationAxis.POSITIVE_X.rotation(.81F*pose.bodyRotX*(1-land)));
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
        float pan = a.isHit ? 0 : ease(t,15,10);
        focus = focus.add(.48*(target[0]*(1-pan)+real[0]*pan),-.17,.48*(target[1]*(1-pan)+real[1]*pan));
        Vec3d hero = vector(MoleRouletteGeometry.hero(a.resolveTargetHole,a.facing));
        Vec3d other = vector(MoleRouletteGeometry.hero(a.resolveRealHole,a.facing));
        double angle = Math.atan2(hero.x,hero.z);
        angle += MathHelper.wrapDegrees(Math.toDegrees(Math.atan2(other.x,other.z)-angle))*Math.PI/180*pan;
        int beat = a.isHit ? (a.variant.isWineFoxSpecial() ? 34 : 12) : 38;
        double zoom = 1-.31*ease(t,3,9)+.32*ease(t,beat,10);
        Vec3d offset = new Vec3d(Math.sin(angle)*3.9,1.85,Math.cos(angle)*3.9).multiply(zoom);
        double shake = (1-ramp(t,beat,4))*(t>=beat ? .09 : 0);
        if (a.flight != null && t >= 42) {
            MoleFlight f = a.flight;
            Vec3d chase = center.add(vector(f.at(t))).add(0, f.wall() ? .96 : .94-.55*ease(t,f.impact-3,3),0);
            focus = focus.lerp(chase,ease(t,42,2));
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
        return a != null && a.terminal && a.flight == null && a.entityId == id && !a.expired() && (a.finale || a.tick() >= 65);
    }

    public static float inversion(int id) {
        ResolveAnim a = ENTITY_ANIMS.get(id);
        if (a == null || a.expired() || a.finale || !a.isHit || !a.variant.isWineFoxSpecial() || a.entityId != id) return 0;
        return 180F * (1 - ramp(a.tick(), 40, 16));
    }

    public static void clear() {
        RESTORE.values().forEach(Runnable::run);
        RESTORE.clear();
        MACHINE_ANIMS.clear();
        ENTITY_ANIMS.clear();
    }
}
