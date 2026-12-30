package io.github.hiroaaaa.ballsports.sport.volleyball.core;

import com.google.gson.Gson;
import io.github.hiroaaaa.ballsports.core.client.SportSettingsRegistry;
import io.github.hiroaaaa.ballsports.core.client.SportSettingsScreen;
import net.minecraft.client.gui.Element;
import net.minecraft.client.gui.widget.ButtonWidget;
import io.github.hiroaaaa.ballsports.core.client.SportSettingsEntry;
import io.github.hiroaaaa.ballsports.core.match.SportType;
import io.github.hiroaaaa.ballsports.core.client.BallSportsClientSettings.Data;
import net.minecraft.util.math.Vec3d;
import org.junit.jupiter.api.Test;
import static io.github.hiroaaaa.ballsports.sport.volleyball.core.VolleyballMatchLogic.*;
import static org.junit.jupiter.api.Assertions.*;

class VolleyClientLogicTest {
    @Test void fullTickPreservesStartAndInterpolatesSpin() {
        VolleyMotion motion = new VolleyMotion();
        Vec3d start = new Vec3d(2,5,7);
        Flight flight = spike(1,45,2);
        Vec3d velocity = new Vec3d(flight.speed,flight.lift,0);
        assertEquals(19,substeps(velocity.length()));
        motion.tick(start,velocity,Shot.SPIKE,false,false,0);
        assertEquals(start,motion.previous);
        assertEquals(2.24,motion.position.distanceTo(start),1e-10);
        assertEquals(0,motion.spin(0));
        assertEquals(24.5F,motion.spin(.5F));
        assertEquals(49,motion.spin(1));
        motion.tick(motion.position,motion.velocity,Shot.SET,false,false,0);
        assertEquals(49,motion.spin(0));
        assertEquals(58,motion.spin(1));
    }

    @Test void correctionBlendsUnlessReset() {
        VolleyMotion motion = new VolleyMotion();
        motion.track(new Vec3d(1,0,0));
        motion.tick(Vec3d.ZERO,new Vec3d(2,0,0),Shot.SPIKE,false,true,0);
        assertEquals(.35,motion.position.x,1e-10);
        motion.track(new Vec3d(9,0,0));
        motion.tick(motion.position,motion.velocity,Shot.SPIKE,false,false,0);
        assertEquals(11,motion.position.x,1e-10);
        assertEquals(-GRAVITY,motion.velocity.y);
    }

    private static final class Page extends SportSettingsScreen {
        Page(int w, int h) {
            super(null,SportSettingsRegistry.bySport(SportType.VOLLEYBALL));
            width = w;
            height = h;
            init();
        }
    }

    @Test void onlyControlBracketOpensGeneralSettings() {
        assertTrue(SportSettingsRegistry.opensSettings(true, true));
        // Bracket alone or with Alt alone has no Control modifier.
        assertFalse(SportSettingsRegistry.opensSettings(true, false));
        assertFalse(SportSettingsRegistry.opensSettings(false, true));
        assertFalse(SportSettingsRegistry.opensSettings(false, false));
        assertEquals(1, java.util.Collections.frequency(SportSettingsRegistry.allEntries(),
                SportSettingsRegistry.bySport(SportType.VOLLEYBALL)));
    }

    @Test void twoSwitchesAndBackFitScaledScreens() {
        for (int[] size : new int[][]{{320,240},{427,240},{480,270},{640,360},{854,480},{960,540},{1920,1080}}) {
            int count = 0, bottom = 0;
            for (Element child : new Page(size[0],size[1]).children()) {
                if (!(child instanceof ButtonWidget)) continue;
                ButtonWidget button = (ButtonWidget)child;
                if (!button.visible) continue;
                assertTrue(button.getX()>=0 && button.getX()+button.getWidth()<=size[0]);
                assertTrue(button.getY()>=bottom);
                bottom = button.getY()+button.getHeight();
                assertTrue(bottom<=size[1]);
                count++;
            }
            assertEquals(3,count);
        }
    }

    @Test void volleyballPageOnlyHasLocalToggles() {
        SportSettingsEntry page = SportSettingsRegistry.bySport(SportType.VOLLEYBALL);
        assertNotNull(page);
        assertTrue(page.matchRules().isEmpty());
        assertEquals(2,page.controls().size());
        assertEquals("gui.ballsports.settings.label.volleyball_glow",page.controls().get(0).labelKey);
        assertEquals("gui.ballsports.settings.label.volleyball_dive",page.controls().get(1).labelKey);
        for (SportSettingsEntry.ControlDescriptor row : page.controls()) {
            assertEquals(SportSettingsEntry.ControlDescriptor.Kind.TOGGLE,row.kind);
            assertNotNull(row.onPress);
            assertNotNull(row.tooltipKey);
        }
    }

    @Test void diveToggleRoundTripsIndependentlyOfGlow() {
        Gson gson = new Gson();
        Data settings = gson.fromJson("{\"enableVolleyballGlow\":true}",Data.class);
        assertTrue(settings.enableVolleyballDiveSave);
        settings.toggleDive();
        Data saved = gson.fromJson(gson.toJson(settings),Data.class);
        assertFalse(saved.enableVolleyballDiveSave);
        assertTrue(saved.enableVolleyballGlow);
        assertEquals(0,dive(saved.enableVolleyballDiveSave,true,true,0,true,true,false));
        saved.toggleDive();
        assertEquals(1,dive(saved.enableVolleyballDiveSave,true,true,0,true,true,false));
        assertEquals(0,dive(saved.enableVolleyballDiveSave,true,true,RECOVERY,true,true,false));
    }

    @Test void glowDefaultAndRoundTrip() {
        Gson gson = new Gson();
        Data data = gson.fromJson("{}",Data.class);
        assertFalse(data.enableVolleyballGlow);
        data.toggleGlow();
        Data restored = gson.fromJson(gson.toJson(data),Data.class);
        assertTrue(restored.enableVolleyballGlow);
        restored.toggleGlow();
        assertFalse(restored.enableVolleyballGlow);
    }

    @Test void smoothMirroredDives() {
        for (int f=-1;f<=1;f++) {
            float yaw = diveYaw(1,f);
            assertTrue(yaw<0 && yaw>=-64);
            assertEquals(-yaw,diveYaw(-1,f));
            assertEquals(0,diveEnvelope(0));
            assertEquals(0,diveEnvelope(1));
            assertEquals(1,diveEnvelope(.5F));
            float prev = 0;
            for (int i=1;i<=1000;i++) {
                float a = diveEnvelope(i/1000F);
                assertTrue(a>=0 && a<=1 && Math.abs(a-prev)<.005);
                prev = a;
            }
        }
        assertTrue(diveYaw(1,1)>diveYaw(1,0) && diveYaw(1,0)>diveYaw(1,-1));
    }
}
