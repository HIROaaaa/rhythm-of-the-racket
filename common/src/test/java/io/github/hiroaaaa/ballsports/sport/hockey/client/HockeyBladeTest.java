package io.github.hiroaaaa.ballsports.sport.hockey.client;

import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class HockeyBladeTest {
    @Test void handDisplayLeavesHeelAndGripAnchoredOnEitherSide() {
        for (boolean first : new boolean[]{false, true}) {
            for (int sign : new int[]{-1, 1}) {
                Vector3f heel = new Vector3f(.23F * sign, first ? -.43F : .01F, -.76F);
                Vector3f grip = new Vector3f(.35F * sign, first ? -.08F : .90F, -.38F);
                Vector3f blade = new Vector3f(sign, 0, 0);
                Matrix4f model = new Matrix4f();
                HockeyPlayerAnimator.alignModel(model, new Vector3f(grip), heel, blade, first, sign);
                if (!first) {
                    model.translate(0, -2.4F/16, -3.2F/16).rotateX(rad(55)).scale(.95F, 1.2F, .95F);
                }
                model.translate(-.5F, -.5F, -.5F);
                assertTrue(model.determinant() > 0);
                assertTrue(model.transformPosition(new Vector3f(.5F, 0, .5F)).distance(heel) < .0001);
                assertTrue(model.transformPosition(new Vector3f(.5F, 1 / (first ? .92F : 1.03F), .5F))
                        .distance(grip) < .0001);
                assertEquals(0, model.transformPosition(new Vector3f(.5F, 0, .27F)).x, .0001);
            }
        }
    }

    @Test void cameraTurnsDoNotMoveTheBladeOffThePuck() {
        for (int yaw : new int[]{-179, -90, 0, 45, 178}) {
            for (int pitch : new int[]{0, 35, 60, 85}) {
                float angle = rad(180 - yaw);
                Vector3f puck = new Vector3f(.14F, -1.57F, -.95F).rotateY(angle);
                Vector3f hand = new Vector3f(.41F, -.24F, -.43F).rotateX(-rad(pitch)).rotateY(angle);
                Matrix4f view = new Matrix4f().rotateX(rad(pitch)).rotateY(-angle);
                Matrix4f item = new Matrix4f(view);
                Vector3f grip = HockeyPlayerAnimator.anchorGrip(item, hand, yaw, puck.x, puck.y, puck.z);
                HockeyPlayerAnimator.alignModel(item, grip, new Vector3f(.23F,.01F,.193F),
                        new Vector3f(1,0,0), true, 1);
                item.translate(-.5F,-.5F,-.5F);
                Vector3f actual = item.transformPosition(new Vector3f(.5F,0,.27F));
                Vector3f target = view.transformPosition(puck.add(new Vector3f(0,.01F,.193F).rotateY(angle)));
                assertTrue(actual.distance(target) < .0001F);
                assertTrue(item.transformPosition(new Vector3f(.5F,1/.92F,.5F))
                        .distance(.41F,-.24F,-.43F) < .0001F);
            }
        }
    }

    private static float rad(int degrees) { return (float) Math.toRadians(degrees); }
}
