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
 * Carries {@link AnimationVariant} so Phase 2 can add Wine Fox skeletal hooks cleanly.
 */
public final class MoleRouletteClientAnimator {
    public static final long RESOLVE_DURATION_NANOS = 1_900_000_000L;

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

    public static void triggerResolve(BlockPos pos, int entityId, int hole, boolean isHit,
                                      boolean substituteTriggered, AnimationVariant variant) {
        ResolveAnim anim = new ResolveAnim(pos, entityId, hole, isHit, substituteTriggered, variant, System.nanoTime());
        if (pos != null) {
            MACHINE_ANIMS.put(pos, anim);
        }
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

    /**
     * Phase 1 maid skeletal pose hook (called from MaidBoneAnimHelper).
     * Phase 2 can branch on {@code anim.variant} for Wine Fox tail whip / fly kick.
     */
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
        float deg = (float) (Math.PI / 180.0);
        EntityAnimCache.BonePose out = new EntityAnimCache.BonePose();
        out.swingActive = true;

        if (anim.isHit && !anim.substituteTriggered) {
            // Brief recoil crouch after being bonked.
            float env = (float) Math.sin(Math.min(1.0F, p * 1.4F) * Math.PI);
            out.bodyRotX = 24.0F * env * deg;
            out.rightArmRotX = -110.0F * env * deg;
            out.leftArmRotX = -110.0F * env * deg;
            out.rightArmRotZ = -20.0F * env * deg;
            out.leftArmRotZ = 20.0F * env * deg;
        } else if (!anim.isHit) {
            // Proud counterattack hop / taunt pose.
            float wave = (float) Math.sin(p * Math.PI * 3.0);
            out.celebrateActive = true;
            out.rightArmRotX = (-145.0F + 14.0F * wave) * deg;
            out.leftArmRotX = (-145.0F - 14.0F * wave) * deg;
            out.bodyRotY = 18.0F * wave * deg;
        } else {
            // Substitute doll pop surprise pose.
            float env = 1.0F - p;
            out.rightArmRotX = -65.0F * env * deg;
            out.leftArmRotX = -65.0F * env * deg;
            out.bodyRotX = -10.0F * env * deg;
        }
        return out;
    }

    public static void clear() {
        MACHINE_ANIMS.clear();
        ENTITY_ANIMS.clear();
    }
}
