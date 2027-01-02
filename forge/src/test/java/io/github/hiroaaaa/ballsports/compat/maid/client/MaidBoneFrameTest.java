package io.github.hiroaaaa.ballsports.compat.maid.client;

import com.github.tartaricacid.simplebedrockmodel.client.bedrock.model.BedrockPart;
import com.github.tartaricacid.touhoulittlemaid.geckolib3.geo.animated.AnimatedGeoBone;
import com.github.tartaricacid.touhoulittlemaid.geckolib3.geo.render.built.GeoBone;
import io.github.hiroaaaa.ballsports.core.client.EntityAnimCache;
import io.github.hiroaaaa.ballsports.sport.hockey.client.HockeyAnimationState;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class MaidBoneFrameTest {
    @Test void geckoUsesLiveOutfitAndUnwindsNestedDrawEvenOnFailure() {
        GeoBone base = new GeoBone(List.of(), "Root", new Vector3f(), new Vector3f(), null, false, 0d, false, false);
        AnimatedGeoBone b = new AnimatedGeoBone(base, new HashMap<>());
        for (float offset : new float[]{2.25F, -4.5F}) {
            b.setPositionY(offset);
            b.setScale(.8F, .9F, 1);
            b.setRotation(.2F, .3F, .4F);
            b.setHidden(true);
            assertThrows(IllegalStateException.class, () -> {
                try (MaidBoneFrame ignored = new MaidBoneFrame(this)) {
                    MaidBoneFrame.setPositionY(b, Float.NaN);
                    MaidBoneFrame.setRotation(b, Float.NEGATIVE_INFINITY, 2, Float.POSITIVE_INFINITY);
                    assertEquals(0F, b.getPositionY());
                    assertEquals(0F, b.getRotationX());
                    assertEquals(0F, b.getRotationZ());
                    try (MaidBoneFrame nested = new MaidBoneFrame(new Object())) {
                        MaidBoneFrame.setRotationY(b, 3);
                        MaidBoneFrame.setScale(b, 0, 0, 0);
                    }
                    assertEquals(2F, b.getRotationY());
                    assertEquals(.8F, b.getScaleX());
                    throw new IllegalStateException();
                }
            });
            assertEquals(offset, b.getPositionY());
            assertEquals(.3F, b.getRotationY());
            assertEquals(.9F, b.getScaleY());
            assertTrue(b.isHidden());
            assertFalse(MaidBoneFrame.active(this));
        }
    }

    @Test void bedrockRestoresVisibilityHipAndScale() {
        BedrockPart part = new BedrockPart();
        part.offsetY = .18F;
        part.visible = false;
        part.xScale = .72F;
        try (MaidBoneFrame ignored = new MaidBoneFrame(this)) {
            MaidBoneFrame.edit(part).offsetY = -.2F;
            MaidBoneFrame.edit(part).visible = true;
            MaidBoneFrame.setScale(part, Float.POSITIVE_INFINITY);
            assertEquals(0F, part.xScale);
        }
        assertEquals(.18F, part.offsetY);
        assertEquals(.72F, part.xScale);
        assertFalse(part.visible);
    }

    @Test void exitStickRemovalAndOutfitChangeInvalidateBothCaches() {
        int id = 4351;
        HockeyAnimationState hockey = HockeyAnimationState.DEFAULT;
        for (int event = 0; event < 4; event++) {
            MaidBoneAnimHelper.Appearance state = new MaidBoneAnimHelper.Appearance();
            state.update(id, false, "taisho", "", true, true, false);
            EntityAnimCache.applyPacket(id, (byte)0, (byte)0, (byte)0, 1, 0, 40);
            hockey.triggerSlapDemo(id, 1);
            HockeyAnimationState.PuckTrackState old = hockey.trackStateFor(id);
            assertNotNull(EntityAnimCache.sample(id));
            state.update(id, false, event == 2 ? "alternate" : "taisho", "", event != 0, event != 1, event == 3);
            assertNull(EntityAnimCache.sample(id));
            assertFalse(hockey.sample(id, 2, new HockeyAnimationState.Pose()));
            assertNotSame(old, hockey.trackStateFor(id));
            hockey.clearEntity(id);
        }
    }
}
