package io.github.hiroaaaa.ballsports.mixin;

import io.github.hiroaaaa.ballsports.core.client.BallSportsAnimations;
import io.github.hiroaaaa.ballsports.sport.hockey.client.HockeyPlayerAnimator;
import net.minecraft.client.util.math.MatrixStack;
import org.joml.Matrix4f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SportsRenderTest {
    @Test
    void unknownModelsDoNotEnterVanillaPoseCode() throws ReflectiveOperationException {
        java.lang.reflect.Method check = PlayerEntityModelMixin.class.getDeclaredMethod(
                "ballsports$completeModel", Object.class);
        check.setAccessible(true);
        assertNull(check.invoke(null, new Object()));
        assertNull(check.invoke(null, (Object)null));
    }

    @Test
    void bladePlaneIsIndependentOfMaidLeanAndNestedTransforms() {
        MatrixStack caller = new MatrixStack();
        MatrixStack skater = HockeyPlayerAnimator.stickFrame(caller, 7, 1, 2, 3);
        BallSportsAnimations.rotateRoot(skater, 180, 1.5F, .36F, .4F, .25F, 5.4F);
        Matrix4f ice = HockeyPlayerAnimator.rinkFrame(skater, 7, 180);
        assertNotNull(ice);
        assertEquals(2, ice.transformPosition(new org.joml.Vector3f(.2F, 0, -.9F)).y, .0001F);
        ice.translate(0, 8, 0);
        assertEquals(2, HockeyPlayerAnimator.rinkFrame(skater, 7, 180).m31(), .0001F);
        assertNull(HockeyPlayerAnimator.rinkFrame(skater, 8, 180));
        assertNull(HockeyPlayerAnimator.rinkFrame(caller, 7, 180));
    }

    @Test
    void cancelledPreAndNestedDispatchLeaveCallerUntouched() {
        MatrixStack caller = new MatrixStack();
        caller.translate(3, 4, 5);
        Matrix4f original = new Matrix4f(caller.peek().getPositionMatrix());
        MatrixStack actor = BallSportsAnimations.copyStack(caller);
        BallSportsAnimations.rotateRoot(actor, 90, 1.8F, .2F, .3F, .1F, 4);
        Matrix4f pose = new Matrix4f(actor.peek().getPositionMatrix());
        assertNotEquals(original, pose);
        MatrixStack nested = HockeyPlayerAnimator.stickFrame(actor, 12, 1, 2, 3);
        nested.translate(0, -1, 0);
        // A cancelled renderer never calls Post or RETURN.
        assertEquals(pose, actor.peek().getPositionMatrix());
        assertEquals(original, caller.peek().getPositionMatrix());
        assertTrue(caller.isEmpty());
        assertTrue(actor.isEmpty());
        assertTrue(caller.peek().getNormalMatrix().equals(new org.joml.Matrix3f()));
    }
}
