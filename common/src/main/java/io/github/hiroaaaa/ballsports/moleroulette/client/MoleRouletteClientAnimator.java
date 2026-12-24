package io.github.hiroaaaa.ballsports.moleroulette.client;

import static io.github.hiroaaaa.ballsports.moleroulette.core.MoleAnimationTimeline.*;

import io.github.hiroaaaa.ballsports.core.client.EntityAnimCache;
import io.github.hiroaaaa.ballsports.moleroulette.core.AnimationVariant;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleRouletteGeometry;
import net.minecraft.entity.LivingEntity;
import io.github.hiroaaaa.ballsports.moleroulette.core.MolePose;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleRouletteGeometry.FoxRig;
import net.minecraft.util.math.Vec3d;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleFlight;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.math.RotationAxis;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;

import java.util.Map;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Client-side animation state tracker for Mole Roulette resolve sequences.
 * Both actors share one clock, including the impact hold.
 */
public final class MoleRouletteClientAnimator {
    public static java.util.function.Function<LivingEntity,String> modelId = entity -> "";
    public static java.util.function.ToDoubleFunction<String> modelScale = id -> .65;

    public static boolean pullVictim(int id) {
        ResolveAnim anim = ENTITY_ANIMS.get(id);
        return anim != null && anim.isTailPull() && anim.entityId == id;
    }

    private static double clock() {
        MinecraftClient mc = MinecraftClient.getInstance();
        return mc.world == null ? 0 : mc.world.getTime() + (double)mc.getRenderTickCounter().getTickDelta(false);
    }

    public static final class ResolveAnim {
        public final BlockPos pos;
        public final int entityId, partnerId;
        public final int resolveTargetHole, resolveRealHole, facing, round;
        final float initialYaw;
        public final MoleFlight flight;
        public final boolean finale, heavy, attackerTailSlam;
        public final boolean isHit;
        public final boolean substituteTriggered;
        public final AnimationVariant variant;
        public final double startTick;
        public final int duration;
        public final boolean terminal;
        final MoleRouletteSfx sfx;
        private Vec3d shotCenter, closeOffset;
        private Vec3d[] lockedShot, lockedWhipFront, lockedBonkShot;

        public boolean isTailPull() {
            return !finale && isHit && variant.isTailPull();
        }

        public boolean isTailWhip() {
            return !finale && !isHit && variant.isTailWhip();
        }

        public boolean isTailSlam() {
            return !finale && (attackerTailSlam || variant.isTailSlam());
        }

        public boolean isFlyingKick() {
            return !finale && !isHit && variant == AnimationVariant.DODGE_TAUNT;
        }

        public boolean isMaidBonk() {
            return !finale && !isHit && variant == AnimationVariant.MAID_BONK;
        }

        ResolveAnim(BlockPos pos, int partnerId, int entityId, int target, int real, int facing, int round, boolean isHit,
                    boolean substituteTriggered, AnimationVariant variant, boolean terminal, int remaining, MoleFlight flight, float windup, boolean heavy, boolean finale, boolean helmet) {
            this(pos, partnerId, entityId, target, real, facing, round, isHit, substituteTriggered, variant,
                    terminal, remaining, flight, windup, heavy, finale, helmet, variant != null && variant.isTailSlam());
        }

        ResolveAnim(BlockPos pos, int partnerId, int entityId, int target, int real, int facing, int round, boolean isHit,
                    boolean substituteTriggered, AnimationVariant variant, boolean terminal, int remaining, MoleFlight flight, float windup, boolean heavy, boolean finale, boolean helmet, boolean attackerTailSlam) {
            this.pos = pos;
            this.entityId = entityId;
            this.partnerId = partnerId;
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
            this.attackerTailSlam = !finale && (attackerTailSlam || this.variant.isTailSlam());
            this.sfx = new MoleRouletteSfx(isHit, this.variant, heavy, helmet, finale, flight, this.attackerTailSlam);
            duration = finale ? FINALE : io.github.hiroaaaa.ballsports.moleroulette.core.MoleRouletteEngine.duration(isHit, this.variant, terminal);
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
    private static final Int2ObjectOpenHashMap<ResolveAnim> ENTITY_ANIMS = new Int2ObjectOpenHashMap<>();

    private static final Int2ObjectOpenHashMap<Runnable> RESTORE = new Int2ObjectOpenHashMap<>();
    private static final IntOpenHashSet BONE_MALLET = new IntOpenHashSet();

    public static void markBoneMallet(int id) {
        BONE_MALLET.add(id);
    }

    public static boolean hasBoneMallet(int id) {
        return BONE_MALLET.contains(id);
    }

    public static boolean isFinale(int id) {
        ResolveAnim a = ENTITY_ANIMS.get(id);
        return a != null && !a.expired() && a.finale;
    }

    public static boolean shouldDrawWinnerMallet(int id) {
        ResolveAnim a = ENTITY_ANIMS.get(id);
        if (a == null || a.expired() || a.entityId == id) return false;
        if (a.finale) return true;
        if (a.attackerTailSlam) return false;
        return !a.terminal && a.isHit && a.variant == AnimationVariant.STANDARD
                && a.tick() >= hitCelebrateStart(a.heavy) && a.tick() <= HIT_END - 2;
    }

    public static boolean isHitCelebrating(int id) {
        ResolveAnim a = ENTITY_ANIMS.get(id);
        return a != null && !a.expired() && a.entityId != id
                && MolePose.isHitCelebrating(a.variant, a.isHit, false, a.finale, a.terminal, a.heavy, a.tick());
    }

    public static boolean isWinnerHeavyMallet(int id) {
        ResolveAnim a = ENTITY_ANIMS.get(id);
        return a != null && a.heavy;
    }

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
        triggerResolve(pos, partnerId, entityId, target, real, facing, round, isHit, substituteTriggered, variant,
                terminal, remaining, flight, windup, heavy, finale, helmet, variant != null && variant.isTailSlam());
    }

    public static void triggerResolve(BlockPos pos, int partnerId, int entityId, int target, int real, int facing, int round, boolean isHit,
                                      boolean substituteTriggered, AnimationVariant variant, boolean terminal, int remaining, MoleFlight flight, float windup, boolean heavy, boolean finale, boolean helmet, boolean attackerTailSlam) {
        ResolveAnim previous = getMachineAnim(pos);
        if (previous != null && previous.entityId == entityId && previous.variant == variant
                && previous.isHit == isHit && previous.attackerTailSlam == (attackerTailSlam || (variant != null && variant.isTailSlam()))
                && (previous.flight != null || flight == null) && ENTITY_ANIMS.get(partnerId) == previous
                && previous.finale == finale && previous.round == round && previous.resolveTargetHole == target) return;
        stop(pos);
        ResolveAnim anim = new ResolveAnim(pos, partnerId, entityId, target, real, facing, round, isHit, substituteTriggered, variant, terminal, remaining, flight, windup, heavy, finale, helmet, attackerTailSlam);
        if (pos != null) {
            MACHINE_ANIMS.put(pos, anim);
        }
        if (partnerId >= 0) ENTITY_ANIMS.put(partnerId, anim);
        if (entityId >= 0) {
            ENTITY_ANIMS.put(entityId, anim);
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

    /**
     * Whole-body backward tilt (radians) applied around the hip pivot for DODGE_TAUNT Rider Kick,
     * keeping torso and waist seamlessly fused for Vanilla PlayerModel, Bedrock, and GeckoLib rigs.
     */
    private static float riderKickTilt(ResolveAnim anim, int entityId) {
        if (anim == null || anim.expired() || !anim.isFlyingKick() || anim.entityId == entityId) {
            return 0.0F;
        }
        MolePose raw = MolePose.sample(anim.variant, anim.isHit, false, anim.finale, anim.flight, anim.tick(), anim.heavy, anim.terminal);
        return raw.torso < -0.02F ? raw.torso : 0.0F;
    }

    public static EntityAnimCache.BonePose sampleMaid(LivingEntity entity) {
        if (!hasActiveMatch() || entity == null) {
            return null;
        }
        ResolveAnim anim = ENTITY_ANIMS.get(entity.getId());
        if (anim == null) {
            return null;
        }
        if (anim.expired()) {
            return null;
        }
        MolePose p = MolePose.sample(anim.variant, anim.isHit, anim.entityId == entity.getId(),
                anim.finale, anim.flight, anim.tick(), anim.heavy, anim.terminal, anim.attackerTailSlam);
        float kickTilt = riderKickTilt(anim, entity.getId());
        EntityAnimCache.BonePose out = new EntityAnimCache.BonePose();
        out.swingActive = out.hasHeadOverride = true;
        if (kickTilt < -0.02F) {
            // transform() owns whole-body tilt so torso & hips never tear apart; head compensates to stare forward.
            out.headWorldRotX = MathHelper.clamp(p.head - kickTilt, -0.85F, 1.05F);
            out.bodyRotX = 0.0F;
        } else {
            out.headWorldRotX = p.head;
            out.bodyRotX = p.torso;
        }
        out.headWorldRotY = p.headYaw;
        out.bodyRotY = anim.isTailWhip() && anim.partnerId == entity.getId() ? 0 : p.torsoYaw;
        out.rightForeArmRotX = out.leftForeArmRotX = p.elbow;
        out.bodyRotZ = p.sway;
        out.leftArmRotX = p.left + p.shoulderBack;
        out.rightArmRotX = p.right + p.shoulderBack;
        out.rightArmRotY = p.yaw;
        out.leftArmRotY = -p.yaw;
        out.rightArmRotZ = p.roll;
        out.leftArmRotZ = -p.roll;
        out.tailSweep = p.tail;
        return out;
    }

    private static MolePose joints(ResolveAnim a, int id) {
        MolePose p = MolePose.sample(a.variant, a.isHit, a.entityId == id, a.finale, a.flight, a.tick(), a.heavy, a.terminal, a.attackerTailSlam);
        float kickTilt = riderKickTilt(a, id);
        if (kickTilt < -0.02F) {
            // Express legs relative to the tilted entity matrix so rendered world angles stay exact:
            // rightLeg -> -1.55 rad (~horizontal straight kick into chest), leftLeg -> -0.20 rad (~77 deg scissor gap).
            p.rightLeg -= kickTilt;
            p.leftLeg -= kickTilt;
        }
        return p;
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
        boolean pull = anim.isTailPull();
        boolean whip = anim.isTailWhip();
        int launchAt = anim.flight == null ? launchTick(anim.variant) : anim.flight.launchTick;
        int beatAt = anim.isHit ? (pull ? TUG_ONE : IMPACT) : counterBeat(anim.variant);
        if (anim.finale) yaw = anim.facing+180;
        else if (pull) {
            if (attacker) {
                yaw = t < POP ? anim.initialYaw + MathHelper.wrapDegrees(target-anim.initialYaw)*progress(t,0,GRAB)
                        : MoleRouletteGeometry.spinYaw(anim.resolveTargetHole, anim.facing, t);
            } else if (t < SPIN) {
                yaw = MoleRouletteGeometry.yawToFaceHole(anim.resolveRealHole, anim.facing);
            } else if (anim.flight != null && t >= FLING) {
                yaw = MoleRouletteGeometry.spinYaw(anim.resolveTargetHole, anim.facing, FLING);
                yaw += MathHelper.wrapDegrees(anim.flight.yaw()-yaw)*progress(t, FLING, anim.flight.impact);
            } else {
                yaw = MoleRouletteGeometry.spinYaw(anim.resolveTargetHole, anim.facing, t);
            }
        } else if (attacker) {
            yaw = anim.initialYaw + MathHelper.wrapDegrees(target-anim.initialYaw)*progress(t,0,WINDUP);
            if (anim.flight != null) yaw += MathHelper.wrapDegrees(anim.flight.yaw()-yaw)*progress(t,launchAt,anim.flight.impact);
        } else if (whip) {
            yaw = MoleRouletteGeometry.whipYaw(anim.resolveRealHole, anim.facing, t);
        } else if (!anim.isHit && anim.variant == AnimationVariant.MAID_BONK) {
            yaw += MathHelper.wrapDegrees(target-yaw)*progress(t,EMERGE,COUNTER);
        }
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
        if (pull && f != null && f.wall()) land = ease(t,launchAt,Math.max(1,f.impact-launchAt-1));
        float bank = f == null || f.wall() ? 0 : (pull ? 0 : 78*ramp(t,launchAt,4));
        String id = pull && victim ? modelId.apply(actor) : "";
        FoxRig rig = id.endsWith(":foxmaid") ? FoxRig.FOX : id.startsWith("geckolib:") ? FoxRig.WINE : FoxRig.BEDROCK;
        double pixel = pull && victim ? Math.max(.01,modelScale.applyAsDouble(id))/16 : 0;
        double pivot = pull && victim ? rig.hip*pixel : actor.getHeight()*.51;
        if (anim.finale) {
            matrices.translate(0,joints(anim,actor.getId()).hop,0);
        } else {
            double[] point = null;
            if (f != null && t >= launchAt) point = f.at(t);
            else if (attacker) point = anim.attackerTailSlam
                    ? MoleRouletteGeometry.tailSlamPos(anim.resolveTargetHole, anim.facing, anim.heavy, t)
                    : MoleRouletteGeometry.step(anim.resolveTargetHole,anim.facing,pull,t);
            else if (!anim.isHit && t >= IMPACT) point = MoleRouletteGeometry.counterPosition(anim.resolveRealHole,
                    anim.resolveTargetHole,anim.facing,anim.variant,t);
            else if (anim.isHit && (pull || t >= 6)) point = MoleRouletteGeometry.peek(anim.resolveRealHole,anim.facing,
                    actor.getHeight(),pull,anim.substituteTriggered,t);
            if (point != null) {
                Vec3d correction = Vec3d.ofBottomCenter(anim.pos).add(vector(point)).subtract(actor.getLerpedPos(delta));
                matrices.translate(correction.x, correction.y, correction.z);
            }
            if (isHitCelebrating(actor.getId())) {
                matrices.translate(0, joints(anim, actor.getId()).hop, 0);
            }
        }
        if (f != null && land > 0) {
            double bounce = f.impactBounce(t);
            double lift = f.wall() ? 0 : (.25 + .08*Math.sin(Math.PI*ramp(t,f.impact,5)) + .14*bounce - pivot);
            double offset = f.wallOffset(t);
            if (pull && f.wall()) {
                offset = f.faceOffset(t,rig,pixel);
                lift = f.slideLift(t,rig,pixel);
            }
            matrices.translate(offset*f.nx*land, lift*land, offset*f.nz*land);
        }
        // High-frequency hitstop micro-vibration on impact (victim & secondary wall/ground landing).
        if (!anim.finale && victim) {
            float[] jit = null;
            if (pull) {
                if (t >= TUG_ONE - 1 && t < TUG_ONE + 3) jit = hitstopJitter(t, TUG_ONE - 1, 4, false);
                else if (t >= TUG_TWO - 1 && t < TUG_TWO + 3) jit = hitstopJitter(t, TUG_TWO - 1, 4, false);
                else if (t >= POP && t < POP + 4) jit = hitstopJitter(t, POP, 4, false);
            } else if (anim.isHit && anim.variant != AnimationVariant.DOLL_SWAP) {
                int hold = hitstopEnd(anim.heavy) - IMPACT;
                jit = hitstopJitter(t, IMPACT, hold, anim.heavy);
            } else if (!anim.isHit) {
                int hold = Math.max(5, launchAt - beatAt);
                jit = hitstopJitter(t, beatAt, hold, anim.isFlyingKick() || whip);
                if (anim.variant == AnimationVariant.MAID_BONK && t >= COUNTER && t < BONK_STAGGER_END) {
                    float dip = -0.18F * (float)Math.sin(Math.PI * ramp(t, COUNTER, BONK_STAGGER_END - COUNTER));
                    matrices.translate(0, dip, 0);
                }
            }
            if (f != null && t >= f.impact && t < f.impact + 5) {
                float[] landJit = hitstopJitter(t, f.impact, 5, true);
                matrices.translate(landJit[0]*(1-Math.abs(f.nx)), landJit[1], landJit[2]*(1-Math.abs(f.nz)));
            } else if (jit != null && (jit[0] != 0 || jit[1] != 0 || jit[2] != 0)) {
                matrices.translate(jit[0], jit[1], jit[2]);
            }
        }
        if (MolePose.hurting(anim.variant, anim.isHit, victim, anim.finale, t)) {
            double height = actor.getHeight()+.12;
            if (pull && t < SPIN) {
                double feet = MoleRouletteGeometry.foxPullPos(anim.resolveTargetHole, anim.facing, t)[1];
                height = Math.max(MoleRouletteGeometry.DECK_Y+.64-feet, pivot+.62);
            } else if (f != null && t >= launchAt) {
                height = pivot + (f.wall() ? .83 : .68);
            } else if (anim.finale) height -= .24;
            MoleRouletteRenderer.painMark(matrices, buffers, anim, t, height);
        }
        double conceal = pull && victim ? 1-ease(t,POP,SPIN-POP) : 0;
        matrices.translate(0, pivot + conceal*(MoleRouletteGeometry.FOX_MODEL_HIPS_Y-pivot), 0);
        matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(-yaw));
        float kickTilt = riderKickTilt(anim, actor.getId());
        if (pull && victim) {
            float pullPitch = f != null && f.wall() && t >= launchAt ? f.wallPitch(t) : foxPitch(t);
            if (conceal > 0) {
                float scale = (float)rig.concealScale(pixel,conceal);
                matrices.scale(scale,scale,scale);
            }
            if (f != null && f.wall() && land > 0) {
                float compression = (float)f.compression(t);
                matrices.scale(2-compression, compression, 1);
            }
            matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(pullPitch));
        } else if (kickTilt < -0.02F) {
            matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees((float)Math.toDegrees(kickTilt)));
        } else {
            matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(bank*(1-land)));
            if (f != null && f.wall()) {
                float bounce = (float)Math.max(0.0, f.impactBounce(t));
                matrices.scale(1 + .10F * bounce, 1, 1 - Math.min(0.76F, .66F*land + .09F*bounce));
            } else if (f != null && land > 0) {
                float bounce = (float)Math.max(0.0, f.impactBounce(t));
                matrices.scale(1 + .08F * bounce, 1 - .14F * bounce, 1 + .08F * bounce);
            }
            float pitchAngle = f != null && !f.wall() ? 90*land : 0;
            matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(pitchAngle));
        }

        matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(yaw));
        matrices.translate(0, -pivot, 0);
    }

    public static float spread(int id) {
        ResolveAnim a = ENTITY_ANIMS.get(id);
        if (a == null || a.expired()) return 0;
        if (a.isTailWhip() && a.partnerId == id) return .135F*pride(a.tick());
        if (a.entityId != id || a.flight == null) return 0;
        float t = a.tick();
        if (a.isTailPull() && a.flight.wall()) return 0;
        float angle = a.flight.wall() ? .42F - .28F*a.flight.slideProgress(t) : .63F;
        return angle*ramp(t, a.flight.impact-2, 2);
    }

    public static boolean hasActiveMatch() { return !ENTITY_ANIMS.isEmpty(); }

    // Membership stays stable across the dispatcher push/pop, even on the last fractional frame.
    public static boolean tracked(int id) { return hasActiveMatch() && ENTITY_ANIMS.containsKey(id); }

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

    /**
     * Returns {focus, eye0, eye1, ...} for low-pitch camera moves that select the clearest side/angle:
     * - DODGE_TAUNT: 90-degree side-scrolling fighting camera (EMERGE .. KICK_LAUNCH)
     * - RESOLVE_HIT (non-KO STANDARD): slightly low front-side celebration two-shot
     * Returns null when bonk/whip/generic cameras handle the shot.
     */
    public static Vec3d[] sideCameraCandidates(ResolveAnim a) {
        if (a == null) {
            return null;
        }
        Vec3d center = Vec3d.ofBottomCenter(a.pos);
        float t = a.tick();
        if (a.isTailSlam() && t >= 0 && t < slamHitstopEnd(a.heavy)) {
            double[][] raw = MoleRouletteGeometry.slamCameraCandidates(a.resolveTargetHole, a.facing);
            float punch = cameraPunch(t, IMPACT, a.heavy);
            double shake = t >= IMPACT && t < slamHitstopEnd(a.heavy)
                    ? (a.heavy ? 0.16 : 0.12) * (1 - ramp(t, IMPACT, 6)) : 0.0;
            Vec3d jitter = new Vec3d(shake * Math.cos(8.0 * t), shake * Math.sin(7.1 * t), 0.0);
            Vec3d focus = center.add(vector(raw[0]));
            Vec3d[] out = new Vec3d[raw.length];
            out[0] = focus;
            for (int i = 1; i < raw.length; i++) {
                Vec3d eye = center.add(vector(raw[i]));
                if (punch > 0) {
                    eye = eye.add(focus.subtract(eye).normalize().multiply((a.heavy ? 0.26 : 0.18) * punch));
                }
                out[i] = eye.add(jitter);
            }
            return out;
        }
        if (a.isFlyingKick() && t >= EMERGE && t < KICK_LAUNCH) {
            double[] kickerPos = MoleRouletteGeometry.counterPosition(
                    a.resolveRealHole, a.resolveTargetHole, a.facing, a.variant, t);
            double[][] raw = MoleRouletteGeometry.kickCameraCandidates(a.resolveRealHole, a.facing, kickerPos);
            float punch = cameraPunch(t, KICK_CONTACT, false);
            double shake = t >= KICK_CONTACT && t < KICK_CONTACT + 5 ? 0.09 * (1 - ramp(t, KICK_CONTACT, 5)) : 0.0;
            Vec3d jitter = new Vec3d(shake * Math.cos(7.2 * t), shake * Math.sin(6.4 * t), 0.0);
            Vec3d focus = center.add(vector(raw[0]));
            Vec3d[] out = new Vec3d[raw.length];
            out[0] = focus;
            for (int i = 1; i < raw.length; i++) {
                Vec3d eye = center.add(vector(raw[i]));
                if (punch > 0) {
                    eye = eye.add(focus.subtract(eye).normalize().multiply(0.18 * punch));
                }
                out[i] = eye.add(jitter);
            }
            return out;
        }
        if (!a.finale && !a.terminal && a.isHit && (a.variant == AnimationVariant.STANDARD || a.variant == AnimationVariant.WINE_FOX_TAIL_SLAM)
                && t >= hitstopEnd(a.heavy) + 2 && t < HIT_END - 4) {
            double[][] raw = MoleRouletteGeometry.hitCelebrateCamera(a.resolveTargetHole, a.facing);
            Vec3d focus = center.add(vector(raw[0]));
            Vec3d eyeA = center.add(vector(raw[1]));
            Vec3d eyeB = center.add(vector(raw[2]));
            return new Vec3d[]{focus, eyeA, eyeB};
        }
        return null;
    }

    /**
     * Low rear-side oblique camera for MAID_BONK (EMERGE .. end), flipping sides around walls
     * before ever touching height, then smoothly chasing flight after LAUNCH.
     */
    public static Vec3d[] bonkCamera(ResolveAnim a, java.util.function.BiPredicate<Vec3d, Vec3d> clear) {
        if (a == null || !a.isMaidBonk() || a.tick() < EMERGE) return null;
        if (a.lockedBonkShot == null) {
            Vec3d center = Vec3d.ofBottomCenter(a.pos);
            a.shotCenter = center;
            if (a.flight != null) a.closeOffset = vector(a.flight.closeUp());
            double[][] raw = MoleRouletteGeometry.bonkCameraCandidates(a.resolveRealHole, a.resolveTargetHole, a.facing);
            Vec3d focus = center.add(vector(raw[0]));
            Vec3d chosen = null;
            for (int i = 1; i < raw.length; i++) {
                Vec3d cand = center.add(vector(raw[i]));
                if (clear == null || clear.test(focus, cand)) {
                    chosen = cand;
                    break;
                }
            }
            if (chosen == null) chosen = center.add(vector(raw[1]));
            a.lockedBonkShot = new Vec3d[]{focus, chosen};
        }
        float t = a.tick();
        Vec3d focus = a.lockedBonkShot[0];
        Vec3d eye = a.lockedBonkShot[1];
        double shake = t >= COUNTER && t < COUNTER + 5 ? 0.11 * (1 - ramp(t, COUNTER, 5)) : 0.0;
        float punch = cameraPunch(t, COUNTER, false);
        MoleFlight f = a.flight;
        if (f != null && t >= LAUNCH) {
            Vec3d chase = a.shotCenter.add(vector(f.at(t))).add(0, f.wall() ? .96 : .94 - .55 * ease(t, f.impact - 3, 3), 0);
            focus = focus.lerp(chase, ease(t, LAUNCH, Math.min(4, Math.max(1, f.impact - LAUNCH))));
            Vec3d from = eye.subtract(a.lockedBonkShot[0]);
            Vec3d close = a.closeOffset;
            double u = ease(t, LAUNCH, Math.max(1, f.impact - LAUNCH));
            double angle = Math.atan2(from.x, from.z);
            angle += Math.toRadians(MathHelper.wrapDegrees(Math.toDegrees(Math.atan2(close.x, close.z) - angle))) * u;
            double radius = from.horizontalLength() * (1 - u) + close.horizontalLength() * u;
            eye = focus.add(Math.sin(angle) * radius, from.y * (1 - u) + close.y * u, Math.cos(angle) * radius);
            if (t >= f.impact) {
                shake = Math.max(shake, 0.14 * (1 - ramp(t, f.impact, 6)));
                punch = Math.max(punch, cameraPunch(t, f.impact, true));
            }
        }
        if (punch > 0 && eye.subtract(focus).lengthSquared() > 1e-6) {
            eye = eye.add(focus.subtract(eye).normalize().multiply(0.18 * punch));
        }
        return new Vec3d[]{focus, eye.add(shake * Math.cos(7.2 * t), shake * Math.sin(6.4 * t), 0)};
    }

    public static Vec3d[] whipCamera(ResolveAnim a, java.util.function.BiPredicate<Vec3d, Vec3d> clear) {
        if (!a.isTailWhip() || a.tick() < WHIP_EMERGE) return null;
        if (a.lockedShot == null) {
            Vec3d center = Vec3d.ofBottomCenter(a.pos);
            a.shotCenter = center;
            if (a.flight != null) a.closeOffset = vector(a.flight.closeUp());
            // Stage 1: eye-level 3/4 front portrait of proud Wine Fox (WHIP_EMERGE .. WHIP_COIL).
            double[][] frontRaw = MoleRouletteGeometry.whipFrontCameraCandidates(a.resolveRealHole, a.facing);
            Vec3d frontFocus = center.add(vector(frontRaw[0]));
            Vec3d frontEye = null;
            for (int i = 1; i < frontRaw.length; i++) {
                Vec3d cand = center.add(vector(frontRaw[i]));
                if (clear == null || clear.test(frontFocus, cand)) {
                    frontEye = cand;
                    break;
                }
            }
            // Stage 2: low micro-pitch 3/4 open-side sweep shot (WHIP_COIL .. WHIP_LAUNCH).
            double[][] raw = MoleRouletteGeometry.whipCameraCandidates(a.resolveRealHole, a.facing);
            Vec3d[] shots = new Vec3d[raw.length];
            for (int i = 0; i < raw.length; i++) shots[i] = center.add(vector(raw[i]));
            Vec3d fox = center.add(vector(MoleRouletteGeometry.counterPosition(a.resolveRealHole,
                    a.resolveTargetHole, a.facing, a.variant, WHIP_HOLD)));
            Vec3d tail = fox.add(vector(MoleRouletteGeometry.whipTip(a.resolveRealHole, a.facing, WHIP_HOLD)));
            Vec3d sweep = fox.add(vector(MoleRouletteGeometry.whipTip(a.resolveRealHole, a.facing,
                    (WHIP_SNAP + WHIP_CONTACT)*.5F)));
            double[] hole = MoleRouletteGeometry.holeOffset(a.resolveRealHole,a.facing);
            Vec3d rim = center.add(hole[0],MoleRouletteGeometry.DECK_Y+.2,hole[1]);
            Vec3d chest = center.add(0,4,0), body = fox.add(0,1,0);
            int selected = clear == null ? 1 : MoleRouletteGeometry.clearWhipCamera(raw, i -> clear.test(shots[0], shots[i])
                    && clear.test(chest, shots[i]) && clear.test(body, shots[i]) && clear.test(rim, shots[i])
                    && clear.test(tail, shots[i]) && clear.test(sweep, shots[i]));
            if (selected < 0 && clear != null) {
                // Relax secondary rim/tip rays before giving up so we stay on a low side angle.
                selected = MoleRouletteGeometry.clearWhipCamera(raw, i -> clear.test(shots[0], shots[i])
                        && clear.test(body, shots[i]));
            }
            a.lockedShot = selected < 0 ? new Vec3d[]{shots[0], shots[1]} : new Vec3d[]{shots[0], shots[selected]};
            a.lockedWhipFront = frontEye != null ? new Vec3d[]{frontFocus, frontEye} : a.lockedShot;
        }
        float t = a.tick();
        if (t < WHIP_COIL) {
            return a.lockedWhipFront;
        }
        Vec3d focus = a.lockedShot[0], eye = a.lockedShot[1];
        if (t < WHIP_WINDUP + 2) {
            float b = ease(t, WHIP_COIL, Math.max(1, WHIP_WINDUP + 2 - WHIP_COIL));
            Vec3d f0 = a.lockedWhipFront[0], e0 = a.lockedWhipFront[1];
            focus = f0.lerp(focus, b);
            Vec3d r0 = e0.subtract(f0), r1 = eye.subtract(a.lockedShot[0]);
            double a0 = Math.atan2(r0.x, r0.z), a1 = Math.atan2(r1.x, r1.z);
            double ang = a0 + Math.toRadians(MathHelper.wrapDegrees(Math.toDegrees(a1 - a0))) * b;
            double rad = r0.horizontalLength() * (1 - b) + r1.horizontalLength() * b;
            eye = focus.add(Math.sin(ang) * rad, r0.y * (1 - b) + r1.y * b, Math.cos(ang) * rad);
            return new Vec3d[]{focus, eye};
        }
        MoleFlight f = a.flight;
        if (f == null || t <= WHIP_LAUNCH) return a.lockedShot;
        Vec3d chase = a.shotCenter.add(vector(f.at(t))).add(0, f.wall() ? .96 : .94-.55*ease(t,f.impact-3,3),0);
        focus = focus.lerp(chase, ease(t, WHIP_LAUNCH, Math.min(4, Math.max(1, f.impact-WHIP_LAUNCH))));
        Vec3d from = eye.subtract(a.lockedShot[0]), close = a.closeOffset;
        double u = ease(t, WHIP_LAUNCH, Math.max(1, f.impact-WHIP_LAUNCH));
        double angle = Math.atan2(from.x,from.z);
        angle += Math.toRadians(MathHelper.wrapDegrees(Math.toDegrees(Math.atan2(close.x,close.z)-angle))) * u;
        double radius = from.horizontalLength()*(1-u) + close.horizontalLength()*u;
        return new Vec3d[]{focus, focus.add(Math.sin(angle)*radius, from.y*(1-u)+close.y*u, Math.cos(angle)*radius)};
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
        Vec3d[] sideCands = sideCameraCandidates(a);
        if (sideCands != null) {
            return new Vec3d[]{sideCands[0], sideCands[1]};
        }
        Vec3d[] bonkShot = bonkCamera(a, null);
        if (bonkShot != null) {
            return bonkShot;
        }
        Vec3d[] whipShot = whipCamera(a, null);
        if (whipShot != null) {
            return whipShot;
        }
        double[] target = MoleRouletteGeometry.holeOffset(a.resolveTargetHole,a.facing);
        double[] real = MoleRouletteGeometry.holeOffset(a.resolveRealHole,a.facing);
        if (a.isTailPull()) {
            double[] hole = MoleRouletteGeometry.holeOffset(a.resolveRealHole, a.facing);
            Vec3d holeFocus = center.add(hole[0], MoleRouletteGeometry.DECK_Y + 0.45, hole[1]);
            Vec3d spinFocus = center.add(0, MoleRouletteGeometry.DECK_Y + 0.95, 0);
            float toSpin = ease(t, POP, SPIN - POP);
            focus = holeFocus.lerp(spinFocus, toSpin);
            Vec3d hero = vector(MoleRouletteGeometry.hero(a.resolveRealHole, a.facing));
            double angle = Math.atan2(hero.x, hero.z);
            double peekRadius = 3.2;
            double spinRadius = 4.35;
            double radius = peekRadius + (spinRadius - peekRadius) * toSpin;
            double camY = 1.65 + (3.15 - 1.65) * toSpin;
            Vec3d offset = new Vec3d(Math.sin(angle) * radius, camY, Math.cos(angle) * radius);
            double shake = t >= POP && t < POP + 5 ? .11 * (1 - ramp(t, POP, 5)) : 0;
            float punch = cameraPunch(t, POP, false);
            if (a.flight != null && t >= FLING) {
                MoleFlight f = a.flight;
                Vec3d chase = center.add(vector(f.at(t))).add(0, f.wall() ? .96 : .94 - .55 * ease(t, f.impact - 3, 3), 0);
                focus = focus.lerp(chase, ease(t, FLING, Math.min(3, f.impact-FLING)));
                Vec3d close = vector(f.closeUp());
                double push = f.push(t);
                double turn = MathHelper.wrapDegrees(Math.toDegrees(Math.atan2(close.x, close.z) - angle));
                double azimuth = angle + Math.toRadians(turn) * push;
                double dist = offset.horizontalLength() * (1 - push) + close.horizontalLength() * push;
                offset = new Vec3d(Math.sin(azimuth) * dist, offset.y * (1 - push) + close.y * push, Math.cos(azimuth) * dist);
                if (t >= f.impact) {
                    shake = .15 * (1 - ramp(t, f.impact, 6));
                    punch = Math.max(punch, cameraPunch(t, f.impact, true));
                }
            }
            if (punch > 0 && offset.lengthSquared() > 1e-6) {
                offset = offset.subtract(offset.normalize().multiply(0.24 * punch));
            }
            return new Vec3d[]{focus, focus.add(offset).add(shake * Math.cos(7.2 * t), shake * Math.sin(6.4 * t), 0)};
        }
        float pan = a.isHit ? 0 : ease(t,IMPACT,EMERGE-IMPACT);
        focus = focus.add(.48*(target[0]*(1-pan)+real[0]*pan),-.17,.48*(target[1]*(1-pan)+real[1]*pan));
        Vec3d hero = vector(MoleRouletteGeometry.hero(a.resolveTargetHole,a.facing));
        Vec3d other = vector(MoleRouletteGeometry.hero(a.resolveRealHole,a.facing));
        double angle = Math.atan2(hero.x,hero.z);
        angle += MathHelper.wrapDegrees(Math.toDegrees(Math.atan2(other.x,other.z)-angle))*Math.PI/180*pan;
        int beat = a.isHit ? IMPACT : counterBeat(a.variant);
        boolean bigBeat = a.isHit && a.heavy;
        double zoom = 1-.31*ease(t,4,WINDUP)+.32*ease(t,beat,10);
        double baseCamY = a.isHit ? 1.45 : 1.05;
        Vec3d offset = new Vec3d(Math.sin(angle)*3.9, baseCamY, Math.cos(angle)*3.9).multiply(zoom);
        double shake = (1-ramp(t,beat,bigBeat ? 6 : 5))*(t>=beat ? (bigBeat ? .16 : .11) : 0);
        float punch = cameraPunch(t, beat, bigBeat);
        if (a.isHit) {
            focus = focus.add(0,-.24,0);
        }
        int launchAt = a.flight == null ? launchTick(a.variant) : a.flight.launchTick;
        if (a.flight != null && t >= launchAt) {
            MoleFlight f = a.flight;
            Vec3d chase = center.add(vector(f.at(t))).add(0, f.wall() ? .96 : .94-.55*ease(t,f.impact-3,3),0);
            focus = focus.lerp(chase,ease(t,launchAt,2));
            Vec3d close = vector(f.closeUp());
            double push = f.push(t);
            double turn = MathHelper.wrapDegrees(Math.toDegrees(Math.atan2(close.x,close.z)-angle));
            double azimuth = angle+Math.toRadians(turn)*push;
            double radius = offset.horizontalLength()*(1-push)+close.horizontalLength()*push;
            offset = new Vec3d(Math.sin(azimuth)*radius, offset.y*(1-push)+close.y*push, Math.cos(azimuth)*radius);
            if (t >= f.impact) {
                shake = .15*(1-ramp(t,f.impact,6));
                punch = Math.max(punch, cameraPunch(t, f.impact, true));
            }
        }
        // Safe directional camera punch along viewing axis (capped <= 0.28 blocks).
        if (punch > 0 && offset.lengthSquared() > 1e-6) {
            offset = offset.subtract(offset.normalize().multiply((bigBeat ? 0.28 : 0.20) * punch));
        }
        return new Vec3d[]{focus,focus.add(offset).add(shake*Math.cos(7.2*t),shake*Math.sin(6.4*t),0)};
    }

    private static float ramp(float t, int start, int duration) {
        return MathHelper.clamp((t-start)/duration, 0, 1);
    }

    /**
     * Open-air light sample position above the hole while the fox's body is inside the shaft (or normal null otherwise).
     * Shared with tests so dark-tail prevention is directly verifiable.
     */
    public static double[] openAirLightSample(ResolveAnim a, int entityId) {
        if (a == null || a.expired() || !a.isTailPull() || a.entityId != entityId) return null;
        if (a.tick() >= FLING) return null;
        double[] h = MoleRouletteGeometry.holeOffset(a.resolveRealHole, a.facing);
        return new double[]{a.pos.getX() + 0.5 + h[0], a.pos.getY() + MoleRouletteGeometry.DECK_Y + 0.5, a.pos.getZ() + 0.5 + h[1]};
    }

    public static int overrideLight(net.minecraft.entity.Entity entity, int original) {
        if (!hasActiveMatch() || entity == null || !tracked(entity.getId())) return original;
        ResolveAnim a = ENTITY_ANIMS.get(entity.getId());
        double[] sample = openAirLightSample(a, entity.getId());
        if (sample == null || entity.getWorld() == null) return original;
        return net.minecraft.client.render.WorldRenderer.getLightmapCoordinates(
                entity.getWorld(), BlockPos.ofFloored(sample[0], sample[1], sample[2]));
    }

    public static boolean needsTailPose(int id) {
        ResolveAnim a = ENTITY_ANIMS.get(id);
        if (a == null || a.expired() || a.finale) return false;
        if (isHitCelebrating(id)) return true;
        if (a.attackerTailSlam && (a.isHit ? a.partnerId == id : a.entityId == id)) return true;
        if (!a.isHit && a.variant == AnimationVariant.DODGE_TAUNT && a.partnerId == id) return true;
        return needsTailPose(id, a.variant, a.isHit, a.entityId, a.partnerId);
    }

    public static boolean needsTailPose(int id, AnimationVariant variant, boolean hit, int victim, int partner) {
        return id >= 0 && (hit ? (variant.isTailPull() && id == victim) || (variant.isTailSlam() && id == partner)
                : variant.isTailWhip() && id == partner && id != victim);
    }

    public static boolean seated(int id) {
        ResolveAnim a = ENTITY_ANIMS.get(id);
        return a != null && a.finale && a.entityId == id && !a.expired();
    }

    public static void clear() {
        RESTORE.values().forEach(Runnable::run);
        RESTORE.clear();
        BONE_MALLET.clear();
        MACHINE_ANIMS.clear();
        ENTITY_ANIMS.clear();
    }
}
