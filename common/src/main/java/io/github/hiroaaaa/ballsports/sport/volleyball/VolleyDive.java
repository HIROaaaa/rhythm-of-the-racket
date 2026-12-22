package io.github.hiroaaaa.ballsports.sport.volleyball;

import io.github.hiroaaaa.ballsports.core.util.LoadedBlocks;
import io.github.hiroaaaa.ballsports.core.util.LoadedArea;
import io.github.hiroaaaa.ballsports.core.net.ModNetworking;
import io.github.hiroaaaa.ballsports.sport.volleyball.core.VolleyballMatchLogic;
import io.github.hiroaaaa.ballsports.sport.volleyball.core.VolleyballMatchLogic.Shot;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.Vec3d;
import java.util.Map;
import java.util.WeakHashMap;

public final class VolleyDive {
    private static final Map<PlayerEntity,VolleyDive> DIVES = new WeakHashMap<>();
    private final int start;
    private final Vec3d direction;
    private final Shot shot;
    private boolean saved, cancelled;

    private VolleyDive(PlayerEntity p, int side, int forward) {
        start = p.age;
        shot = side > 0 ? Shot.DIVE_LEFT : Shot.DIVE_RIGHT;
        Vec3d look = Vec3d.fromPolar(0,p.getYaw());
        direction = new Vec3d(look.z*side,0,-look.x*side).add(look.multiply(.35*Integer.signum(forward))).normalize();
    }

    static void begin(PlayerEntity p, int side, int forward) {
        VolleyDive old = DIVES.get(p);
        int remaining = old == null ? 0 : old.start + VolleyballMatchLogic.DIVE + VolleyballMatchLogic.RECOVERY - p.age;
        if (p.hasVehicle() || p.getAbilities().flying || VolleyballMatchLogic.dive(true,true,p.isOnGround(),
                remaining,true,side>0,side<0)==0) return;
        VolleyDive dive = new VolleyDive(p,side,forward);
        DIVES.put(p,dive);
        ModNetworking.broadcastEntityAnim((ServerWorld)p.getWorld(),p,(byte)(10+dive.shot.ordinal()),null,null,1,12,0);
    }

    static void cancel(PlayerEntity p) {
        VolleyDive dive = DIVES.get(p);
        if (dive!=null) dive.cancelled = true;
    }

    public static void tick(PlayerEntity p) {
        VolleyDive dive = DIVES.get(p);
        if (dive == null) return;
        int t = p.age-dive.start;
        if (t >= VolleyballMatchLogic.DIVE + VolleyballMatchLogic.RECOVERY) {
            DIVES.remove(p);
            return;
        }
        if (dive.cancelled || t >= VolleyballMatchLogic.DIVE || !p.isAlive() || p.hasVehicle()) return;
        VolleyballEntity ball = VolleyballEntity.nearby(p);
        if (ball == null) return;
        // Vanilla player movement resolves the swept collision box against walls and the net.
        Vec3d step = dive.direction.multiply(.62*Math.pow(.86,t));
        if (!LoadedArea.space(p.getWorld(), p,p.getBoundingBox().stretch(step))) step = Vec3d.ZERO;
        p.setVelocity(step.x,t <= 1 ? .12 : Math.max(-.24,.2-.08*t),step.z);
        p.velocityModified = true;
        if (t%3==0) ((ServerWorld)p.getWorld()).spawnParticles(
                LoadedBlocks.stateOrAir(p.getWorld(), p.getBlockPos().down()).isOf(io.github.hiroaaaa.ballsports.core.registry.ModBlocks.BEACH_SAND)
                        ? new net.minecraft.particle.BlockStateParticleEffect(ParticleTypes.BLOCK,net.minecraft.block.Blocks.SAND.getDefaultState())
                        : ParticleTypes.POOF,p.getX(),p.getY()+.08,p.getZ(),2,.15,.03,.15,.01);
    }

    static void contact(VolleyballEntity ball) {
        if (DIVES.isEmpty() || ball.shot()==Shot.TOSS || ball.age-ball.lastHit<4) return;
        for (Map.Entry<PlayerEntity,VolleyDive> entry : DIVES.entrySet()) {
            PlayerEntity p = entry.getKey();
            VolleyDive d = entry.getValue();
            if (d.cancelled || d.saved || p.age-d.start >= VolleyballMatchLogic.DIVE || p.getWorld()!=ball.getWorld()
                    || p.hasVehicle() || !ball.active(p)) continue;
            Vec3d delta = ball.getPos().subtract(p.getPos());
            if (!VolleyballMatchLogic.inDiveSaveRange(delta.x, delta.y, delta.z, d.direction.x, d.direction.z)) continue;
            if (!p.canSee(ball)) continue;
            ball.hit(p,.85,d.shot,null);
            if (ball.dead() || ball.lastHit==ball.age) { d.saved = true; return; }
        }
    }
}
