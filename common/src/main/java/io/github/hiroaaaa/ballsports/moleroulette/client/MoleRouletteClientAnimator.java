package io.github.hiroaaaa.ballsports.moleroulette.client;

import io.github.hiroaaaa.ballsports.core.client.EntityAnimCache;
import io.github.hiroaaaa.ballsports.moleroulette.core.AnimationVariant;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleRouletteGeometry;
import net.minecraft.entity.LivingEntity;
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
        private float initialYaw = Float.NaN;
        public final boolean isHit;
        public final boolean substituteTriggered;
        public final AnimationVariant variant;
        public final double startTick;
        public final int duration;
        public final boolean terminal;

        ResolveAnim(BlockPos pos, int entityId, int target, int real, int facing, int round, boolean isHit,
                    boolean substituteTriggered, AnimationVariant variant, boolean terminal, int remaining) {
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
            duration = io.github.hiroaaaa.ballsports.moleroulette.core.MoleRouletteEngine.duration(isHit, variant, terminal);
            startTick = clock() - (duration-remaining);
        }

        public float tick() {
            return MathHelper.clamp((float)(clock()-startTick), 0, duration);
        }

        public float progress() {
            return tick()/duration;
        }

        public boolean expired() {
            return tick() >= duration;
        }
    }

    private static final Map<BlockPos, ResolveAnim> MACHINE_ANIMS = new ConcurrentHashMap<BlockPos, ResolveAnim>();
    private static final Map<Integer, ResolveAnim> ENTITY_ANIMS = new ConcurrentHashMap<Integer, ResolveAnim>();

    private static final Map<Integer, Runnable> RESTORE = new java.util.HashMap<>();

    public static void afterRender(int id, Runnable restore) {
        RESTORE.putIfAbsent(id, restore);
    }

    public static void finishRender(int id) {
        Runnable restore = RESTORE.remove(id);
        if (restore != null) restore.run();
    }

    private MoleRouletteClientAnimator() {
    }

    public static void triggerResolve(BlockPos pos, int partnerId, int entityId, int target, int real, int facing, int round, boolean isHit,
                                      boolean substituteTriggered, AnimationVariant variant, boolean terminal, int remaining) {
        ResolveAnim previous = getMachineAnim(pos);
        if (previous != null && previous.entityId == entityId && previous.variant == variant
                && previous.isHit == isHit && ENTITY_ANIMS.get(partnerId) == previous
                && previous.round == round && previous.resolveTargetHole == target) return;
        stop(pos);
        ResolveAnim anim = new ResolveAnim(pos, entityId, target, real, facing, round, isHit, substituteTriggered, variant, terminal, remaining);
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
            MACHINE_ANIMS.remove(pos);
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
        if (anim.terminal && t >= 65) {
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
        float yaw = MathHelper.lerpAngleDegrees(delta, actor.prevBodyYaw, actor.bodyYaw);
        float t = anim.tick();
        boolean attacker = (anim.entityId == actor.getId()) != anim.isHit;
        float body = yaw;
        if (attacker) {
            if (Float.isNaN(anim.initialYaw)) anim.initialYaw = yaw;
            float target = MoleRouletteGeometry.yawToFaceHole(anim.resolveTargetHole, anim.facing);
            yaw = anim.initialYaw + MathHelper.wrapDegrees(target - anim.initialYaw) * ramp(t, 0, MoleRouletteGeometry.TURN);
        }
        MoleRouletteRenderer.actorProps(actor, matrices, buffers, light, yaw, anim, pose, delta);
        float bank = 0;
        if (!anim.isHit) {
            if (anim.entityId == actor.getId()) bank = 78*ramp(t, 38, 8)*(1-ramp(t, 56, 9));
            else if (anim.variant.isWineFoxSpecial()) bank = -72*ramp(t, 23, 8)*(1-ramp(t, 41, 13));
        }
        matrices.translate(0, actor.getHeight()*.51, 0);
        matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(-yaw));
        matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(bank));
        matrices.multiply(RotationAxis.POSITIVE_X.rotation(.81F*pose.bodyRotX));
        matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(body));
        matrices.translate(0, -actor.getHeight()*.51, 0);
    }

    private static float ramp(float t, int start, int duration) {
        return MathHelper.clamp((t-start)/duration, 0, 1);
    }

    public static boolean seated(int id) {
        ResolveAnim a = ENTITY_ANIMS.get(id);
        return a != null && a.terminal && a.entityId == id && !a.expired() && a.tick() >= 65;
    }

    public static float inversion(int id) {
        ResolveAnim a = ENTITY_ANIMS.get(id);
        if (a == null || a.expired() || !a.isHit || !a.variant.isWineFoxSpecial() || a.entityId != id) return 0;
        return 180F * (1 - ramp(a.tick(), 40, 16));
    }

    public static void clear() {
        RESTORE.values().forEach(Runnable::run);
        RESTORE.clear();
        MACHINE_ANIMS.clear();
        ENTITY_ANIMS.clear();
    }
}
