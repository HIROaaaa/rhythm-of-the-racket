package io.github.hiroaaaa.ballsports.compat.maid.client;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.geckolib3.geo.IGeoEntityRenderer;
import com.github.tartaricacid.touhoulittlemaid.geckolib3.geo.IGeoEntity;
import com.github.tartaricacid.touhoulittlemaid.geckolib3.geo.animated.ILocationModel;
import io.github.hiroaaaa.ballsports.sport.hockey.client.HockeyAnimationState;
import io.github.hiroaaaa.ballsports.sport.hockey.client.HockeyPlayerAnimator;
import io.github.hiroaaaa.ballsports.sport.hockey.item.HockeyStickItem;
import io.github.hiroaaaa.ballsports.sport.soccer.client.SoccerAnimationState;
import io.github.hiroaaaa.ballsports.sport.soccer.client.SoccerClient;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;

/** A render-thread scope covering both the body and TLM's hand layers. */
public final class YsmMaidPose implements AutoCloseable {
    private static final ThreadLocal<YsmMaidPose> CURRENT = new ThreadLocal<YsmMaidPose>();
    private final YsmMaidPose previous;
    private final IGeoEntityRenderer<Entity> renderer;
    private final LivingEntity actor;
    private final HockeyAnimationState.Pose hockey;
    private final SoccerAnimationState.Pose soccer;
    private final float stride;
    private YsmRig.Frame frame;
    private YsmGamePose game;
    private boolean closed;

    private YsmMaidPose(IGeoEntityRenderer<Entity> renderer, LivingEntity actor, float delta,
                        HockeyAnimationState.Pose hockey, SoccerAnimationState.Pose soccer) {
        this.renderer = renderer;
        this.actor = actor;
        this.hockey = hockey;
        this.soccer = soccer;
        double speed = Math.hypot(actor.getX() - actor.prevX, actor.getZ() - actor.prevZ);
        stride = (float)(Math.sin((actor.getWorld().getTime() + delta + actor.getId()) * .42)
                * Math.min(1, speed * 4));
        previous = CURRENT.get();
        CURRENT.set(this);
    }

    public static void enter(IGeoEntityRenderer<Entity> renderer, Entity actor, float delta) {
        begin(renderer, actor, delta);
    }

    public static void leaveIf(Entity actor) {
        YsmMaidPose current = CURRENT.get();
        if (current != null && current.actor == actor) {
            current.close();
        }
    }

    public static void clearAll() {
        YsmMaidPose current = CURRENT.get();
        while (current != null) {
            YsmMaidPose prev = current.previous;
            current.close();
            current = prev;
        }
        CURRENT.remove();
    }

    public static YsmMaidPose begin(IGeoEntityRenderer<Entity> renderer, Entity actor, float delta) {
        if (renderer == null || !(actor instanceof EntityMaid)) return null;
        EntityMaid maid = (EntityMaid)actor;
        if (!maid.isYsmModel() || maid.getWorld() == null
                || !maid.isAlive() || maid.isSleeping()) return null;
        YsmGamePose game = YsmGamePose.sample(maid, delta);
        if (game != null) {
            YsmMaidPose scope = new YsmMaidPose(renderer, maid, delta, null, null);
            scope.game = game;
            return scope;
        }
        if (maid.hasVehicle()) return null;
        if (maid.getMainHandStack().getItem() instanceof HockeyStickItem) {
            return new YsmMaidPose(renderer, maid, delta, HockeyPlayerAnimator.sampleCombined(maid, delta, false), null);
        }
        SoccerAnimationState.Pose kick = new SoccerAnimationState.Pose();
        if (!SoccerAnimationState.sample(maid.getId(), maid.getWorld().getTime() + delta, kick)) {
            // Client interpolation can report an airborne tick even on the pitch.
            if (!SoccerClient.isMatchParticipantEntity(maid.getId()) || maid.isOnGround()
                    || maid.getVelocity().y > .05 || maid.fallDistance > .35F) return null;
            float phase = (float)Math.sin((maid.age + delta) * .65);
            float swing = phase * (float)Math.min(.8, 3 * Math.hypot(maid.getX() - maid.prevX, maid.getZ() - maid.prevZ));
            kick.rightLegPitch = kick.leftArmPitch = swing;
            kick.leftLegPitch = kick.rightArmPitch = -swing;
        }
        return new YsmMaidPose(renderer, maid, delta, null, kick);
    }

    public static void afterAnimation(Object renderer, LivingEntity actor) {
        YsmMaidPose current = CURRENT.get();
        if (current == null || renderer != current.renderer || actor != current.actor || current.frame != null) return;
        try {
            current.frame = YsmRig.bind(current.renderer.getGeoEntity(actor));
            if (current.frame == null) return;
            if (current.game != null) current.game.apply(current.frame);
            else if (current.hockey != null) current.frame.skate(current.hockey, current.stride);
            else current.frame.kick(current.soccer);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError incompatible) {
            if (current.frame != null) current.frame.close();
            current.frame = null;
        }
    }

    static ILocationModel locations(LivingEntity actor) {
        YsmMaidPose current = CURRENT.get();
        if (current == null || current.actor != actor || current.frame == null) return null;
        try {
            IGeoEntity geo = current.renderer.getGeoEntity(actor);
            return geo == null ? null : geo.getGeoModel();
        } catch (RuntimeException | LinkageError unsupported) {
            return null;
        }
    }

    static HockeyAnimationState.Pose stick(LivingEntity actor) {
        YsmMaidPose current = CURRENT.get();
        return current != null && current.actor == actor ? current.hockey : null;
    }

    @Override
    public void close() {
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
