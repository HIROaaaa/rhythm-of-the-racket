package io.github.hiroaaaa.ballsports.card.client;

import io.github.hiroaaaa.ballsports.folios.Action;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static io.github.hiroaaaa.ballsports.card.client.FolioWorldProjector.*;

class FolioGeometryTest {
    @Test
    void clickAndJitterDoNotArmAndZoneDropPreservesExactSelection() {
        assertFalse(FolioDrop.moved(0, 0));
        assertFalse(FolioDrop.moved(6, 0));
        assertTrue(FolioDrop.moved(5, 5));
        Action hand = new Action(Action.Kind.PLAY, 0, 4, 1);
        Action gear = new Action(Action.Kind.PLAY, 0, 4, 1, 20, 0);
        List<Action> actions = java.util.Arrays.asList(gear, hand);
        assertSame(hand, FolioDrop.resolve(actions, -1));
        assertSame(gear, FolioDrop.resolve(actions, 20));
        assertNull(FolioDrop.resolve(java.util.Collections.<Action>emptyList(), 20));
    }

    @Test
    void supplyDragOnlySelectsHealing() {
        assertTrue(FolioDrop.supplyHeal(new Action(Action.Kind.SUPPLY, 0, -1, 2, -1, 2)));
        assertTrue(FolioDrop.supplyHeal(new Action(Action.Kind.SUPPLY, 0, -1, 0, -1, 2)));
        assertFalse(FolioDrop.supplyHeal(new Action(Action.Kind.SUPPLY, 0, -1, 0, 1, 2)));
        assertFalse(FolioDrop.supplyHeal(new Action(Action.Kind.SUPPLY, 0, -1, 0, -1, 3)));
    }

    @Test
    void rayHitsPlayerAndShorterRiderButSkipsCameraAndMisses() {
        Vec3d camera = new Vec3d(0, 1, 0);
        Vec3d end = new Vec3d(0, 1, 10);
        Box near = new Box(-0.3, 0, 2, 0.3, 1.3, 2.6);
        Box far = new Box(-0.3, 0, 4, 0.3, 1.8, 4.6);
        assertEquals(4, bodyDistance(near, camera, end), 1e-6);
        assertEquals(16, bodyDistance(far, camera, end), 1e-6);
        assertTrue(Double.isInfinite(bodyDistance(near, camera, new Vec3d(5, 1, 10))));
        assertTrue(Double.isInfinite(bodyDistance(near, near.getCenter(), end)));
    }

    @Test
    void shallowRayHitsRenderedCardInsteadOfOvershootingIntoNextRow() {
        double eye = 1.6D;
        double depth = 2.6D;
        double renderedY = io.github.hiroaaaa.ballsports.card.BoardMotion.SURFACE + 0.007D;
        double hit = depth * (eye - CARD_WORLD_Y) / (eye - renderedY);
        assertEquals(depth, hit, 1e-6);
        assertTrue(Math.abs(depth - hit) < CARD_D / 2);
    }

    @Test
    void fourSeatsHaveSeparatePortraitCardsAndOutwardBottomEdges() {
        List<Box> cards = new ArrayList<Box>();
        for (int seat = 0; seat < 4; seat++) {
            for (int i = -1; i < 7; i++) {
                double w = i < 0 ? HERO_W : CARD_W;
                double d = i < 0 ? HERO_D : CARD_D;
                assertEquals(1.5, d / w, 1e-6);
                double x = i < 0 ? HERO_X : slotX(i < 4, i % 4);
                double z = i < 0 ? HERO_Z : slotZ(i % 4);
                double cx = seatToTableX(seat, x, z);
                double cz = seatToTableZ(seat, x, z);
                double bx = seatToTableX(seat, x, z - d / 2);
                double bz = seatToTableZ(seat, x, z - d / 2);
                double angle = seat * Math.PI / 2;
                assertEquals(d / 2, (bx - cx) * Math.sin(angle) - (bz - cz) * Math.cos(angle), 1e-6);
                double hx = (seat % 2 == 0 ? w : d) / 2;
                double hz = (seat % 2 == 0 ? d : w) / 2;
                Box card = new Box(cx - hx, 0, cz - hz, cx + hx, 1, cz + hz);
                for (Box other : cards) assertFalse(card.intersects(other));
                cards.add(card);
            }
        }
        assertEquals(32, cards.size());
    }

    /** Matches MC 1.20.1 Camera.m_90572_(float yRot, float xRot): +Z forwards, +X left / -X right, +Y up. */
    private static org.joml.Quaternionf mc1201CameraRot(float yawDeg, float pitchDeg) {
        return new org.joml.Quaternionf().rotationYXZ(
                (float) Math.toRadians(-yawDeg),
                (float) Math.toRadians(pitchDeg),
                0.0F);
    }

    @Test
    void mc1201ProjectionShowsFrontOverheadMaidsCullsBehindAndInvertsCursorRay() {
        int sw = 480;
        int sh = 270;
        double fov = 70.0D;
        Vec3d camPos = new Vec3d(0.0D, 1.6D, 0.0D);

        // 1. Facing South (yaw=0, pitch=0 -> +Z forwards, -X screen-right)
        org.joml.Quaternionf south = mc1201CameraRot(0.0F, 0.0F);
        ScreenPos front = project(0.0D, 1.6D, 3.0D, camPos, south, fov, sw, sh);
        assertTrue(front.visible, "Opposite maid straight ahead (+Z) must be visible in MC 1.20.1");
        assertEquals(3.0F, front.depth, 1e-4F);
        assertEquals(sw * 0.5F, front.sx, 1e-3F);
        assertEquals(sh * 0.5F, front.sy, 1e-3F);

        ScreenPos rightMaid = project(-1.6D, 2.0D, 2.0D, camPos, south, fov, sw, sh);
        assertTrue(rightMaid.visible, "Right-side maid (-X when facing South) must be visible");
        assertTrue(rightMaid.sx > sw * 0.5F, "Right-side maid must project to right half of screen, got " + rightMaid.sx);
        assertTrue(rightMaid.sy < sh * 0.5F, "Above-eye head must project above center, got " + rightMaid.sy);

        ScreenPos leftMaid = project(1.6D, 2.0D, 2.0D, camPos, south, fov, sw, sh);
        assertTrue(leftMaid.visible, "Left-side maid (+X when facing South) must be visible");
        assertTrue(leftMaid.sx < sw * 0.5F, "Left-side maid must project to left half of screen, got " + leftMaid.sx);

        ScreenPos behind = project(0.0D, 1.6D, -2.5D, camPos, south, fov, sw, sh);
        assertFalse(behind.visible, "Entity behind camera (-Z when facing South) must be culled");

        // 2. Facing all 4 cardinal directions + 35 deg downward seated tabletop pitch:
        //    project() and TableTopDownCamera.cursorRay() must be exact inverses!
        float[][] poses = {
            {0.0F, 0.0F}, {90.0F, 15.0F}, {180.0F, 30.0F}, {-90.0F, 35.0F}, {42.5F, 28.0F}
        };
        double[][] pixels = {
            {240.0D, 135.0D}, {95.0D, 62.0D}, {390.0D, 84.0D}, {160.0D, 210.0D}
        };
        for (int p = 0; p < poses.length; p++) {
            org.joml.Quaternionf rot = mc1201CameraRot(poses[p][0], poses[p][1]);
            for (int k = 0; k < pixels.length; k++) {
                double mx = pixels[k][0];
                double my = pixels[k][1];
                Vec3d dir = io.github.hiroaaaa.ballsports.core.client.TableTopDownCamera.cursorRay(
                        rot, fov, sw, sh, mx, my);
                Vec3d worldPt = camPos.add(dir.multiply(3.2D));
                ScreenPos back = project(worldPt.x, worldPt.y, worldPt.z, camPos, rot, fov, sw, sh);
                assertTrue(back.visible, "Projected ray point must be visible for pose " + p);
                assertEquals((float) mx, back.sx, 1e-2F, "cursorRay <-> project X mismatch");
                assertEquals((float) my, back.sy, 1e-2F, "cursorRay <-> project Y mismatch");
            }
        }
    }

    @Test
    void flyingCard3DLayersSeparateFrontRimAndBackAcrossAllScales() {
        double offset = FolioAnimPlayer.CARD_FACE_OFFSET;
        assertTrue(offset >= 0.002D && offset <= 0.005D,
                "Front/back offset must prevent Z-fighting while staying paper-thin, got " + offset);

        float[] scales = {0.05F, 0.45F, 1.0F, 1.54F};
        for (int i = 0; i < scales.length; i++) {
            float s = scales[i];
            // Front transform: scale(s, 1.0F, s)
            org.joml.Matrix4f frontMat = new org.joml.Matrix4f().scale(s, 1.0F, s);
            org.joml.Vector3f frontCenter = frontMat.transformPosition(new org.joml.Vector3f(0.0F, (float) offset, 0.0F));
            org.joml.Vector3f rimCenter = frontMat.transformPosition(new org.joml.Vector3f(0.0F, 0.0F, 0.0F));
            // Back transform: scale(s, 1.0F, s) followed by rotateZ(PI)
            org.joml.Matrix4f backMat = new org.joml.Matrix4f(frontMat).rotateZ((float) Math.PI);
            org.joml.Vector3f backCenter = backMat.transformPosition(new org.joml.Vector3f(0.0F, (float) offset, 0.0F));

            // Strictly ordered along local Y: front (+offset) > rim (0) > back (-offset) independent of scale
            assertEquals((float) offset, frontCenter.y, 1e-6F, "Front Y must stay constant at scale " + s);
            assertEquals(0.0F, rimCenter.y, 1e-6F, "Rim Y must stay at center plane 0");
            assertEquals((float) -offset, backCenter.y, 1e-6F, "Back Y must sit strictly in front of rim on -Y side at scale " + s);
            assertTrue(backMat.determinant() > 0.0F, "Back matrix must preserve CCW winding (det > 0)");

            // Normal vectors: front faces +Y, back faces -Y (properly culled & lit from opposite sides)
            org.joml.Matrix3f frontNormalMat = new org.joml.Matrix3f(frontMat).invert().transpose();
            org.joml.Matrix3f backNormalMat = new org.joml.Matrix3f(backMat).invert().transpose();
            org.joml.Vector3f nFront = frontNormalMat.transform(new org.joml.Vector3f(0.0F, 1.0F, 0.0F)).normalize();
            org.joml.Vector3f nBack = backNormalMat.transform(new org.joml.Vector3f(0.0F, 1.0F, 0.0F)).normalize();
            assertEquals(1.0F, nFront.y, 1e-5F);
            assertEquals(-1.0F, nBack.y, 1e-5F);
        }
    }
}
