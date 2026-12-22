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
    public static final long RESOLVE_DURATION_NANOS = 2_000_000_000L;

    public static final class ResolveAnim {
        public final BlockPos pos;
        public final int entityId;
        public final int hole;
        public final boolean isHit;
        public final boolean substituteTriggered;
        public final AnimationVariant variant;
        public final long startNanos;

        ResolveAnim(BlockPos pos, int entityId, int hole, boolean isHit,
                    boolean substituteTriggered, AnimationVariant variant, long startNanos) {
            this.pos = pos;
            this.entityId = entityId;
            this.hole = hole;
            this.isHit = isHit;
            this.substituteTriggered = substituteTriggered;
            this.variant = variant == null ? AnimationVariant.STANDARD : variant;
            this.startNanos = startNanos;
        }

        public float progress() {
            long elapsed = System.nanoTime() - startNanos;
            if (elapsed <= 0L) {
                return 0.0F;
            }
            return MathHelper.clamp((float) elapsed / (float) RESOLVE_DURATION_NANOS, 0.0F, 1.0F);
        }

        public boolean expired() {
            return System.nanoTime() - startNanos > RESOLVE_DURATION_NANOS;
        }
    }

    private static final Map<BlockPos, ResolveAnim> MACHINE_ANIMS = new ConcurrentHashMap<BlockPos, ResolveAnim>();
    private static final Map<Integer, ResolveAnim> ENTITY_ANIMS = new ConcurrentHashMap<Integer, ResolveAnim>();

    private MoleRouletteClientAnimator() {
    }

    public static void triggerResolve(BlockPos pos, int partnerId, int entityId, int hole, boolean isHit,
                                      boolean substituteTriggered, AnimationVariant variant) {
        ResolveAnim anim = new ResolveAnim(pos, entityId, hole, isHit, substituteTriggered, variant, System.nanoTime());
        if (pos != null) {
            MACHINE_ANIMS.put(pos, anim);
        }
        if (partnerId >= 0) ENTITY_ANIMS.put(partnerId, anim);
        if (entityId >= 0) {
            ENTITY_ANIMS.put(Integer.valueOf(entityId), anim);
        }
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
        float p = anim.progress();
        boolean victim = anim.entityId == entity.getId();
        boolean fox = anim.variant.isWineFoxSpecial();
        float strike = MathHelper.clamp((p - .06F) / .18F, 0, 1);
        float release = MathHelper.clamp((p - .32F) / .26F, 0, 1);
        float swing = (1 - release) * (2.75F - 1.6F * strike * strike);
        float arc = (float)Math.sin(Math.PI * MathHelper.clamp((p-.2F)/.46F, 0, 1));
        float recoil = (float)Math.sin(Math.PI * MathHelper.clamp((p-(anim.isHit?.32F:.48F))/.42F, 0, 1));
        EntityAnimCache.BonePose out = new EntityAnimCache.BonePose();
        out.swingActive = true;
        if (victim != anim.isHit) {
            out.rightArmRotX = out.leftArmRotX = -swing - recoil;
            out.rightArmRotY = -.38F * (1-release);
            out.leftArmRotY = -out.rightArmRotY;
            out.bodyRotX = fox && anim.isHit ? .55F * (1-strike) - .65F * arc : .38F * strike * (1-release) - recoil;
        } else if (anim.isHit) {
            out.bodyRotX = anim.substituteTriggered ? 0 : .65F * recoil;
            out.rightArmRotX = out.leftArmRotX = -1.8F * recoil;
            out.rightArmRotZ = -recoil;
            out.leftArmRotZ = recoil;
        } else if (anim.variant == AnimationVariant.MAID_BONK) {
            float blow = MathHelper.clamp((p-.36F)/.16F, 0, 1);
            out.rightArmRotX = out.leftArmRotX = -(2.9F-1.7F*blow)*arc;
            out.bodyRotX = .6F*arc;
        } else {
            out.bodyRotX = -.48F*arc;
            out.rightArmRotZ = -1.3F*arc;
            out.leftArmRotZ = 1.3F*arc;
            if (fox) out.tailSweep = 1.55F*(float)Math.sin(14*p)*arc;
            else out.kick = 1.65F*arc;
        }
        return out;
    }

    public static float inversion(int id) {
        ResolveAnim a = ENTITY_ANIMS.get(id);
        if (a == null || a.expired() || !a.isHit || !a.variant.isWineFoxSpecial() || a.entityId != id) return 0;
        return 180F * (1 - MathHelper.clamp((a.progress() - .43F) / .25F, 0, 1));
    }

    public static void clear() {
        MACHINE_ANIMS.clear();
        ENTITY_ANIMS.clear();
    }
}
