package io.github.hiroaaaa.ballsports.core.client;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;

/** Optional client API. A missing or incompatible Iris/Oculus must never break world rendering. */
public final class ShadowPass {
    private static MethodHandle query = resolve("net.irisshaders.iris.api.v0.IrisApi");

    private ShadowPass() {}

    static MethodHandle resolve(String apiName) {
        try {
            Class<?> api = Class.forName(apiName);
            Object instance = api.getMethod("getInstance").invoke(null);
            return MethodHandles.publicLookup().findVirtual(api, "isRenderingShadowPass",
                    MethodType.methodType(boolean.class)).bindTo(instance);
        } catch (ReflectiveOperationException | LinkageError | RuntimeException unavailable) {
            return null;
        }
    }

    public static boolean active() {
        if (query == null) return false;
        try {
            return (boolean) query.invokeExact();
        } catch (Throwable incompatible) {
            if (incompatible instanceof VirtualMachineError) throw (VirtualMachineError) incompatible;
            query = null;
            return false;
        }
    }
}
