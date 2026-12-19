package io.github.hiroaaaa.ballsports.sport.volleyball.core;

import com.google.gson.Gson;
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
