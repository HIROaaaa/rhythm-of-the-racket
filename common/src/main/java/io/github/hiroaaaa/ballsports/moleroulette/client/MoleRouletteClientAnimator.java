package io.github.hiroaaaa.ballsports.moleroulette.client;

import io.github.hiroaaaa.ballsports.core.client.EntityAnimCache;
import io.github.hiroaaaa.ballsports.moleroulette.core.AnimationVariant;
import net.minecraft.entity.LivingEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Client-side animation state tracker for Mole Roulette resolve sequences.
 * Both actors share one clock, including the impact hold.
 */
public final class MoleRouletteClientAnimator {
    private static final long TICK = 50_000_000L;

    public static final class ResolveAnim {
        public final BlockPos pos;
        public final int entityId;
        public final int hole;
        public final boolean isHit;
        public final boolean substituteTriggered;
        public final AnimationVariant variant;
        public final long startNanos;
        public final int duration;
        public final boolean terminal;

        ResolveAnim(BlockPos pos, int entityId, int hole, boolean isHit,
                    boolean substituteTriggered, AnimationVariant variant, boolean terminal, int remaining) {
            this.pos = pos;
            this.entityId = entityId;
            this.hole = hole;
            this.isHit = isHit;
            this.substituteTriggered = substituteTriggered;
            this.variant = variant == null ? AnimationVariant.STANDARD : variant;
            this.terminal = terminal;
            duration = io.github.hiroaaaa.ballsports.moleroulette.core.MoleRouletteEngine.duration(isHit, variant, terminal);
            startNanos = System.nanoTime() - (duration-remaining)*TICK;
        }

        public float tick() {
            return MathHelper.clamp((System.nanoTime()-startNanos)/(float)TICK, 0, duration);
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

    private MoleRouletteClientAnimator() {
    }

    public static void triggerResolve(BlockPos pos, int partnerId, int entityId, int hole, boolean isHit,
                                      boolean substituteTriggered, AnimationVariant variant, boolean terminal, int remaining) {
        ResolveAnim anim = new ResolveAnim(pos, entityId, hole, isHit, substituteTriggered, variant, terminal, remaining);
        if (pos != null) {
            MACHINE_ANIMS.put(pos, anim);
        }
        if (partnerId >= 0) ENTITY_ANIMS.put(partnerId, anim);
        if (entityId >= 0) {
            ENTITY_ANIMS.put(Integer.valueOf(entityId), anim);
        }
    }

    public static void stop(BlockPos pos) {
        if (MACHINE_ANIMS.remove(pos) != null) ENTITY_ANIMS.values().removeIf(a -> a.pos.equals(pos));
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
        float raise = ramp(t, 0, anim.isHit ? 14 : 7);
        float strike = ramp(t, anim.isHit ? 14 : 7, anim.isHit ? 8 : 5);
        float hold = 1-ramp(t, anim.isHit ? (fox ? 34 : 26) : 25, 10);
        float arc = ramp(t, 16, 19)*(1-ramp(t, 42, 16));
        float recoil = ramp(t, anim.isHit ? 26 : 42, 5)*(1-ramp(t, anim.isHit ? 49 : 55, 10));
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
            float pull = fox && anim.isHit ? ramp(t, 23, 10) : 0;
            out.rightArmRotX = out.leftArmRotX = -(2.9F*raise - 1.8F*strike*strike + pull)*hold - recoil;
            out.rightArmRotY = -.38F*hold;
            out.leftArmRotY = -out.rightArmRotY;
            out.bodyRotX = (.48F*strike - 1.15F*pull)*hold - recoil;
        } else if (anim.isHit && !anim.substituteTriggered) {
            out.bodyRotX = .65F*recoil;
            out.rightArmRotX = out.leftArmRotX = -2.35F*recoil;
            out.rightArmRotZ = .65F*recoil;
            out.leftArmRotZ = -.65F*recoil;
            if (fox) out.tailSweep = .65F*(float)Math.sin((t >= 22 && t < 26 ? 22 : t)*.6);
        } else if (!anim.isHit && anim.variant == AnimationVariant.MAID_BONK) {
            float blow = ramp(t, 32, 6);
            out.rightArmRotX = out.leftArmRotX = -(2.9F-1.7F*blow)*arc;
            out.bodyRotX = .6F*arc*blow;
        } else if (!anim.isHit) {
            out.bodyRotX = -.48F*arc;
            out.rightArmRotZ = -1.3F*arc;
            out.leftArmRotZ = 1.3F*arc;
            if (fox) out.tailSweep = (3.4F*ramp(t, 30, 8)-1.7F)*arc;
            else out.kick = 1.65F*arc;
        }
        return out;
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
        MACHINE_ANIMS.clear();
        ENTITY_ANIMS.clear();
    }
}
