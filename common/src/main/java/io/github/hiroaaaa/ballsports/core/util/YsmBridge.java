package io.github.hiroaaaa.ballsports.core.util;

import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityPose;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.math.Vec3d;

import java.lang.reflect.Method;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BooleanSupplier;
import java.util.function.Function;

/**
 * Zero-hard-dependency soft-compatibility bridge for Yes Steve Model (YSM) across maids and players.
 *
 * <p>Uses cached one-time detection and reflection only against unobfuscated public contracts.
 * Touhou Little Maid integration registers a direct public-API detector from {@code compat-maid}
 * without reflecting over TLM internals. When neither YSM nor TLM is installed, every method
 * degrades to zero-overhead no-ops.
 */
public final class YsmBridge {
    public static final String YSM_MOD_ID = "yes_steve_model";
    private static final String YSM_MAIN_CLASS = "com.elfmcys.yesstevemodel.YesSteveModel";

    /** Immutable snapshot of an entity's YSM model state. */
    public static final class YsmEntityInfo {
        public static final YsmEntityInfo NONE = new YsmEntityInfo(false, "", "", 1.0D, false);

        public final boolean ysmModel;
        public final String modelId;
        public final String textureId;
        public final double scale;
        public final boolean player;

        public YsmEntityInfo(boolean ysmModel, String modelId, String textureId, double scale, boolean player) {
            this.ysmModel = ysmModel;
            this.modelId = modelId == null ? "" : modelId;
            this.textureId = textureId == null ? "" : textureId;
            this.scale = SeatGeometry.clampYsmScale(scale);
            this.player = player;
        }
    }

    private static final class EntityProbe {
        static final EntityProbe NONE = new EntityProbe(null, null, null);
        final Method isYsmMethod;
        final Method modelIdMethod;
        final Method textureMethod;

        EntityProbe(Method isYsmMethod, Method modelIdMethod, Method textureMethod) {
            this.isYsmMethod = isYsmMethod;
            this.modelIdMethod = modelIdMethod;
            this.textureMethod = textureMethod;
        }

        boolean hasAny() {
            return isYsmMethod != null || modelIdMethod != null;
        }
    }

    private static final Map<Class<?>, EntityProbe> PROBES = new ConcurrentHashMap<Class<?>, EntityProbe>();
    private static volatile Boolean cachedInstalled;
    private static volatile BooleanSupplier installedOverride;
    private static volatile Function<Entity, YsmEntityInfo> maidDetector;

    private YsmBridge() {
    }

    /** Called by {@code compat-maid} to inspect TLM {@code EntityMaid} via public API without reflection. */
    public static void registerMaidDetector(Function<Entity, YsmEntityInfo> detector) {
        maidDetector = detector;
    }

    /** Allows unit tests to override YSM installation detection deterministically. */
    static void setInstalledOverrideForTest(BooleanSupplier override) {
        installedOverride = override;
        cachedInstalled = null;
    }

    static void resetForTest() {
        installedOverride = null;
        cachedInstalled = null;
        maidDetector = null;
        PROBES.clear();
    }

    public static boolean isYsmInstalled() {
        BooleanSupplier override = installedOverride;
        if (override != null) {
            return override.getAsBoolean();
        }
        Boolean cached = cachedInstalled;
        if (cached != null) {
            return cached.booleanValue();
        }
        boolean found = detectYsmInstalled();
        cachedInstalled = Boolean.valueOf(found);
        return found;
    }

    private static boolean detectYsmInstalled() {
        try {
            if (BallSportsServices.PLATFORM != null) {
                return BallSportsServices.PLATFORM.isModLoaded(YSM_MOD_ID);
            }
        } catch (Throwable ignored) {
        }
        try {
            Class.forName(YSM_MAIN_CLASS, false, YsmBridge.class.getClassLoader());
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** Computes an entity's standing height ratio relative to its type's baseline standing height. */
    public static double standingScale(Entity entity) {
        if (entity == null) {
            return 1.0D;
        }
        try {
            double base = entity.getType() != null ? entity.getType().getHeight() : 0.0D;
            double current = entity.getDimensions(EntityPose.STANDING).height();
            if (base > 1.0E-4D && Double.isFinite(current) && current > 0.0D) {
                return SeatGeometry.clampYsmScale(current / base);
            }
            if (entity instanceof LivingEntity) {
                double attr = ((LivingEntity) entity).getScale();
                if (Double.isFinite(attr) && attr > 0.0D) {
                    return SeatGeometry.clampYsmScale(attr);
                }
            }
        } catch (Throwable ignored) {
        }
        return 1.0D;
    }

    /**
     * Softly inspects any entity for an explicitly exposed YSM model state.
     * Never throws and never references obfuscated YSM internals.
     */
    public static YsmEntityInfo inspect(Entity entity) {
        if (entity == null) {
            return YsmEntityInfo.NONE;
        }
        Function<Entity, YsmEntityInfo> maidHook = maidDetector;
        if (maidHook != null) {
            try {
                YsmEntityInfo fromMaid = maidHook.apply(entity);
                if (fromMaid != null) {
                    return fromMaid;
                }
            } catch (Throwable ignored) {
            }
        }
        boolean isPlayer = entity instanceof PlayerEntity;
        double scale = standingScale(entity);
        EntityProbe probe = probeFor(entity.getClass());
        if (probe.hasAny()) {
            try {
                boolean active = false;
                if (probe.isYsmMethod != null) {
                    Object res = probe.isYsmMethod.invoke(entity);
                    active = Boolean.TRUE.equals(res);
                }
                String modelId = "";
                if (probe.modelIdMethod != null) {
                    Object res = probe.modelIdMethod.invoke(entity);
                    if (res != null) {
                        modelId = String.valueOf(res);
                    }
                }
                String textureId = "";
                if (probe.textureMethod != null) {
                    Object res = probe.textureMethod.invoke(entity);
                    if (res != null) {
                        textureId = String.valueOf(res);
                    }
                }
                if (active || !modelId.isEmpty()) {
                    return new YsmEntityInfo(true, modelId, textureId, scale, isPlayer);
                }
                return new YsmEntityInfo(false, "", "", scale, isPlayer);
            } catch (Throwable ignored) {
            }
        }
        return new YsmEntityInfo(false, "", "", scale, isPlayer);
    }

    public static boolean usesSportsRoot(Entity entity) {
        return entity != null && sportsRoot(entity instanceof PlayerEntity, hasExplicitYsmModel(entity),
                isYsmInstalled(), probeForSports(entity));
    }

    private static boolean probeForSports(Entity entity) {
        return entity instanceof PlayerEntity && probeFor(entity.getClass()).isYsmMethod != null;
    }

    static boolean sportsRoot(boolean player, boolean explicit, boolean installed, boolean hasPlayerFlag) {
        // YSM can intercept the dispatcher without adding a model flag to client players.
        return explicit || (player && installed && !hasPlayerFlag);
    }

    /** Returns {@code true} only when an entity explicitly reports an active YSM model. */
    public static boolean hasExplicitYsmModel(Entity entity) {
        // Vanilla players have no explicit model probes. Avoid building seat/texture metadata per pass.
        if (entity instanceof PlayerEntity && !probeFor(entity.getClass()).hasAny()) return false;
        return inspect(entity).ysmModel;
    }

    /**
     * Resolves an optional seat Y-offset adjustment for a player (or non-maid) rider when YSM is installed.
     *
     * <p>When YSM is absent, returns {@code 0.0D} immediately so vanilla players are untouched.
     * When YSM is present on a vanilla-scale player with no override, {@code playerSeatYOffset} also
     * returns {@code 0.0D}. Custom {@code ysmSeatYOffsets} are applied on the client only so server
     * seat physics remain deterministic.
     */
    public static double resolvePlayerSeatYOffset(Entity seat, Entity passenger, float seatScaleFactor) {
        if (passenger == null || !(passenger instanceof PlayerEntity) || !isYsmInstalled()) {
            return 0.0D;
        }
        YsmEntityInfo info = inspect(passenger);
        double actualAttachY = SeatGeometry.YSM_SEAT_DROP * info.scale;
        try {
            if (seat != null) {
                Vec3d attach = passenger.getVehicleAttachmentPos(seat);
                if (attach != null && Double.isFinite(attach.y)) {
                    actualAttachY = attach.y;
                }
            }
        } catch (Throwable ignored) {
        }
        boolean isClient = passenger.getWorld() != null && passenger.getWorld().isClient;
        double custom = isClient ? YsmSeatOffsetConfig.lookup(info.modelId, true, true) : 0.0D;
        return SeatGeometry.playerSeatYOffset(info.scale, actualAttachY, true, custom) * seatScaleFactor;
    }

    private static EntityProbe probeFor(Class<?> type) {
        EntityProbe existing = PROBES.get(type);
        if (existing != null) {
            return existing;
        }
        EntityProbe created = discoverProbe(type);
        PROBES.put(type, created);
        return created;
    }

    private static EntityProbe discoverProbe(Class<?> type) {
        Method isYsm = findNoArgMethod(type, "isYsmModel", boolean.class, Boolean.class);
        Method modelId = findNoArgMethod(type, "getYsmModelId", String.class);
        Method textureId = findNoArgMethod(type, "getYsmModelTexture", String.class);
        if (isYsm == null && modelId == null) {
            return EntityProbe.NONE;
        }
        return new EntityProbe(isYsm, modelId, textureId);
    }

    private static Method findNoArgMethod(Class<?> type, String name, Class<?>... allowedReturns) {
        try {
            Method m = type.getMethod(name);
            Class<?> ret = m.getReturnType();
            for (int i = 0; i < allowedReturns.length; i++) {
                if (allowedReturns[i].equals(ret)) {
                    return m;
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }
}
