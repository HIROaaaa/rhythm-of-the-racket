package io.github.hiroaaaa.ballsports.core.client;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

public class ShadowPassTest {
    public static final class Api {
        static final Api INSTANCE = new Api();
        boolean shadows;
        public static Api getInstance() { return INSTANCE; }
        public boolean isRenderingShadowPass() { return shadows; }
    }

    @Test void missingOrIncompatibleApiIsOptional() {
        assertNull(ShadowPass.resolve("missing.iris.Api"));
        assertNull(ShadowPass.resolve(String.class.getName()));
        assertFalse(ShadowPass.active());
    }

    @Test void cachedHandleReadsCurrentPass() throws Throwable {
        java.lang.invoke.MethodHandle check = ShadowPass.resolve(Api.class.getName());
        assertFalse((boolean) check.invokeExact());
        Api.INSTANCE.shadows = true;
        assertTrue((boolean) check.invokeExact());
        Api.INSTANCE.shadows = false;
        assertFalse((boolean) check.invokeExact());
    }
}
