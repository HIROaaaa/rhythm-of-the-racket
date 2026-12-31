package io.github.hiroaaaa.ballsports.compat.maid.client;

import io.github.hiroaaaa.ballsports.sport.hockey.client.HockeyPlayerAnimator;
import io.github.hiroaaaa.ballsports.sport.hockey.item.HockeyStickItem;
import io.github.hiroaaaa.ballsports.sport.soccer.client.SoccerAnimationState;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;

import java.lang.reflect.Method;
import java.util.Optional;

public final class YsmPlayerPose implements AutoCloseable {
    private static final ThreadLocal<YsmPlayerPose> CURRENT = new ThreadLocal<>();
    private static final Method LOOKUP = lookup();
    private final YsmPlayerPose previous;
    private final PlayerEntity actor;
    private final float delta;
    private YsmRig.Frame frame;

    public YsmPlayerPose(PlayerEntity actor, float delta) {
        this.actor = actor;
        this.delta = delta;
        previous = CURRENT.get();
        CURRENT.set(this);
    }

    private static Method lookup() {
        try {
            return Class.forName("com.elfmcys.yesstevemodel.OoooO0OO0000O00oo0Oo00OO")
                    .getMethod("oOoo00O0o0oO0o0oO00OO0O0", PlayerEntity.class);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError unsupported) {
            return null;
        }
    }

    public static void afterAnimation(LivingEntity entity) {
        YsmPlayerPose current = CURRENT.get();
        if (LOOKUP == null || current == null || current.frame != null || current.actor != entity
                || !(entity instanceof AbstractClientPlayerEntity) || entity.getWorld() == null
                || !entity.isAlive() || entity.isSleeping()) return;
        try {
            current.animate();
        } catch (ReflectiveOperationException | RuntimeException | LinkageError unsupported) {
            if (current.frame != null) current.frame.close();
            current.frame = null;
        }
    }

    private void animate() throws ReflectiveOperationException {
        YsmGamePose game = YsmGamePose.sample(actor, delta);
        boolean hockey = !actor.hasVehicle() && actor.getMainHandStack().getItem() instanceof HockeyStickItem;
        SoccerAnimationState.Pose kick = null;
        if (game == null && !hockey) {
            if (actor.hasVehicle()) return;
            kick = new SoccerAnimationState.Pose();
            if (!SoccerAnimationState.sample(actor.getId(), actor.getWorld().getTime() + delta, kick)) return;
        }
        Object wrapper = LOOKUP.invoke(null, actor);
        if (!(wrapper instanceof Optional)) return;
        frame = YsmRig.bind(((Optional<?>)wrapper).orElse(null));
        if (frame == null) return;
        if (game != null) game.apply(frame);
        else if (hockey) {
            double speed = Math.hypot(actor.getX() - actor.prevX, actor.getZ() - actor.prevZ);
            float stride = (float)(Math.sin((actor.getWorld().getTime() + delta + actor.getId()) * .42)
                    * Math.min(1, speed * 4));
            frame.skate(HockeyPlayerAnimator.sampleCombined(actor, delta, false), stride);
        } else frame.kick(kick);
    }

    @Override public void close() {
        try {
            if (frame != null) frame.close();
        } finally {
            if (previous == null) CURRENT.remove();
            else CURRENT.set(previous);
        }
    }
}
