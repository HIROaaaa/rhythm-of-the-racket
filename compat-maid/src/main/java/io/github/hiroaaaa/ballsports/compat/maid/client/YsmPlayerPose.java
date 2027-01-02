package io.github.hiroaaaa.ballsports.compat.maid.client;

import io.github.hiroaaaa.ballsports.sport.hockey.client.HockeyPlayerAnimator;
import io.github.hiroaaaa.ballsports.sport.hockey.item.HockeyStickItem;
import io.github.hiroaaaa.ballsports.sport.soccer.client.SoccerAnimationState;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraftforge.common.capabilities.Capability;

import java.lang.reflect.Field;

public final class YsmPlayerPose implements AutoCloseable {
    private static final ThreadLocal<YsmPlayerPose> CURRENT = new ThreadLocal<YsmPlayerPose>();
    private static final Field CAPABILITY_FIELD = lookupCapabilityField();
    private final YsmPlayerPose previous;
    private final PlayerEntity actor;
    private final float delta;
    private YsmRig.Frame frame;
    private boolean closed;

    public YsmPlayerPose(PlayerEntity actor, float delta) {
        this.actor = actor;
        this.delta = delta;
        previous = CURRENT.get();
        CURRENT.set(this);
    }

    public static void enter(PlayerEntity actor, float delta) {
        new YsmPlayerPose(actor, delta);
    }

    public static void leave(PlayerEntity actor) {
        YsmPlayerPose current = CURRENT.get();
        if (current != null && current.actor == actor) {
            current.close();
        }
    }

    public static void clearAll() {
        YsmPlayerPose current = CURRENT.get();
        while (current != null) {
            YsmPlayerPose prev = current.previous;
            current.close();
            current = prev;
        }
        CURRENT.remove();
    }

    private static Field lookupCapabilityField() {
        // YSM 2.6.2 (Forge 1.20.1) & YSM 2.6.5 (Forge 1.20.1) Forge Capability static fields.
        String[][] candidates = {
                {"com.elfmcys.yesstevemodel.OoOOOoOOo0O00OO0OOOo0OOo", "Ooo0oOo0oo0ooO0OO0oo000o"},
                {"com.elfmcys.yesstevemodel.O0OooOo0oOOoOoOoOooO000o", "Oo0Oo0o00O00Oo0OOoOOoooo"}
        };
        for (int i = 0; i < candidates.length; i++) {
            try {
                Field f = Class.forName(candidates[i][0]).getField(candidates[i][1]);
                if (Capability.class.isAssignableFrom(f.getType())) {
                    return f;
                }
            } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
            }
        }
        return null;
    }

    public static void afterAnimation(LivingEntity entity) {
        YsmPlayerPose current = CURRENT.get();
        if (CAPABILITY_FIELD == null || current == null || current.frame != null || current.actor != entity
                || !(entity instanceof AbstractClientPlayerEntity) || entity.getWorld() == null
                || !entity.isAlive() || entity.isSleeping()) return;
        try {
            current.animate();
        } catch (ReflectiveOperationException | RuntimeException | LinkageError unsupported) {
            if (current.frame != null) current.frame.close();
            current.frame = null;
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private void animate() throws ReflectiveOperationException {
        YsmGamePose game = YsmGamePose.sample(actor, delta);
        boolean hockey = !actor.hasVehicle() && actor.getMainHandStack().getItem() instanceof HockeyStickItem;
        SoccerAnimationState.Pose kick = null;
        if (game == null && !hockey) {
            if (actor.hasVehicle()) return;
            kick = new SoccerAnimationState.Pose();
            if (!SoccerAnimationState.sample(actor.getId(), actor.getWorld().getTime() + delta, kick)) return;
        }
        Object rawCap = CAPABILITY_FIELD.get(null);
        if (!(rawCap instanceof Capability)) return;
        Object wrapper = actor.getCapability((Capability) rawCap).orElse(null);
        if (wrapper == null) return;
        frame = YsmRig.bind(wrapper);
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
        if (closed) return;
        closed = true;
        try {
            if (frame != null) frame.close();
        } finally {
            if (previous == null) CURRENT.remove();
            else CURRENT.set(previous);
        }
    }
}
