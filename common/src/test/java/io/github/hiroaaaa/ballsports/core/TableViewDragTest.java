package io.github.hiroaaaa.ballsports.core;

import io.github.hiroaaaa.ballsports.core.util.TableTopDownMath.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class TableViewDragTest {
    @Test void firstPersonTurnsAtEyeWithoutChangingOrbit() {
        Drag drag = new Drag();
        assertEquals(DragMode.FIRST_PERSON_LOOK, drag.route(false, true, 0));
        assertFalse(drag.press(false));
        assertFalse(drag.move(30, 30, 60, 10, 20));
        drag.press(true);
        assertFalse(drag.move(3, 0, 60, 10, 20));
        assertTrue(drag.move(1, 0, 60, 10, 20));
        assertEquals(11.4, drag.lookYaw(), .001);
        assertTrue(drag.move(-8, -900, 60, drag.lookYaw(), 20));
        assertEquals(8.6, drag.lookYaw(), .001);
        assertEquals(-85, drag.lookPitch());
        drag.move(0, 900, 60, 10, -85);
        assertEquals(85, drag.lookPitch());
        drag.step(1);
        assertEquals(0, drag.yaw());
        assertEquals(60, drag.pitch(60));
        assertFalse(drag.release());
        assertFalse(drag.move(20, 0, 60));
    }

    @Test void everyPerspectiveAndOverheadChangeDisarmsIncludingFrontToBack() {
        Drag drag = new Drag();
        drag.route(false, true, 0);
        drag.press(true);
        for (int type : new int[]{1,2,1,0}) {
            assertEquals(DragMode.THIRD_PERSON_ORBIT, drag.route(type == 0, type == 0, type));
            assertFalse(drag.armed());
            drag.press(true);
            assertTrue(drag.move(20, 900, 60));
            drag.step(1);
            assertEquals(85, drag.pitch(60), .001);
            drag.move(0, -900, 60);
            drag.step(1);
            assertEquals(18, drag.pitch(60), .001);
        }
        drag.route(false, true, 0);
        assertFalse(drag.armed());
        drag.reset();
        assertEquals(0, drag.yaw());
        assertEquals(60, drag.pitch(60));
    }
}
