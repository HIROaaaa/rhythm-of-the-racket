package io.github.hiroaaaa.ballsports.compat.maid.client;

import io.github.hiroaaaa.ballsports.sport.hockey.client.HockeyAnimationState;
import io.github.hiroaaaa.ballsports.sport.soccer.client.SoccerAnimationState;
import io.github.hiroaaaa.ballsports.core.client.EntityAnimCache.BonePose;
import io.github.hiroaaaa.ballsports.moleroulette.core.MolePose;
import org.joml.Vector3f;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/** Public methods of YSM 2.6.5. No YSM class is linked on clients without it.
 * TLM exposes read-only locators, so reject unknown runtime layouts before changing a joint. */
final class YsmRig {
    private static final String MODEL = "O00OOOo00Oo0OO0000oOo0oo";
    private static final String BONES = "OO000o0ooOooooOOOOO0Ooo0";
    private static final String NAME = "OOO0oooOOo00OOooo0OooOOo";
    private static final String REST = "O0OO0O0o00o0o00oOoO0o0oO";
    private static final String[] CHANNELS = {
            "oOo0OO0O0o000OO0O000oo0o", "oOoo00O0o0oO0o0oO00OO0O0", "OO000o0ooOooooOOOOO0Ooo0",
            "OOo0o0000Ooo0o00OO0oOOoO", "Oo0O0OoOo0O0oOoo0000O0oO", "O0o0OoOOooOo0O0OOoo0Oo00"
    };
    private static final Map<Object, YsmRig> CACHE = new IdentityHashMap<>();
    private static final ClassValue<Optional<Method>> MODELS = new ClassValue<Optional<Method>>() {
        @Override protected Optional<Method> computeValue(Class<?> type) {
            try {
                Method model = type.getMethod(MODEL);
                if (Map.class.isAssignableFrom(model.getReturnType().getMethod(BONES).getReturnType()))
                    return Optional.of(model);
            } catch (ReflectiveOperationException | LinkageError ignored) {
                // An older renderer can still use the dispatcher pose and the hand locator.
            }
            return Optional.empty();
        }
    };

    static void clear() { CACHE.clear(); }

    static Frame bind(Object geo) throws ReflectiveOperationException {
        if (geo == null) return null;
        Method getter = MODELS.get(geo.getClass()).orElse(null);
        if (getter == null) return null;
        Object model = getter.invoke(geo);
        if (model == null) return null;
        YsmRig rig = CACHE.get(model);
        Object raw = model.getClass().getMethod(BONES).invoke(model);
        if (rig == null || !(raw instanceof Map) || !rig.matches((Map<?, ?>) raw)) {
            if (!(raw instanceof Map) || ((Map<?, ?>)raw).isEmpty()) return null;
            rig = new YsmRig((Map<?, ?>)raw);
            if (CACHE.size() >= 128) CACHE.clear();
            CACHE.put(model, rig);
        }
        return rig.joints.isEmpty() ? null : new Frame(rig);
    }

    private final Map<Object, Object> bindings = new HashMap<>();

    private boolean matches(Map<?, ?> bones) {
        if (bones.size() != bindings.size()) return false;
        for (Map.Entry<Object, Object> e : bindings.entrySet())
            if (bones.get(e.getKey()) != e.getValue()) return false;
        return true;
    }

    private final MethodHandle[] read = new MethodHandle[6];
    private final MethodHandle[] write = new MethodHandle[6];
    private final Map<String, Joint> joints = new HashMap<>();
    private static final class Joint {
        final Object bone;
        final Vector3f rest;
        final int offset;
        Joint(Object bone, Vector3f rest, int offset) {
            this.bone = bone;
            this.rest = rest;
            this.offset = offset;
        }
    }

    private YsmRig(Map<?, ?> bones) throws ReflectiveOperationException {
        bindings.putAll(bones);
        Class<?> type = null;
        Method name = null, rest = null;
        for (Object bone : bones.values()) {
            if (bone == null) continue;
            if (type == null) {
                type = bone.getClass();
                name = type.getMethod(NAME);
                rest = type.getMethod(REST);
                for (int i = 0; i < CHANNELS.length; i++) {
                    // Adapt once. Per-joint per-frame calls must not box floats or allocate varargs arrays.
                    MethodHandles.Lookup lookup = MethodHandles.publicLookup();
                    read[i] = lookup.findVirtual(type, CHANNELS[i], MethodType.methodType(float.class))
                            .asType(MethodType.methodType(float.class, Object.class));
                    write[i] = lookup.findVirtual(type, CHANNELS[i], MethodType.methodType(void.class, float.class))
                            .asType(MethodType.methodType(void.class, Object.class, float.class));
                }
            }
            if (!type.isInstance(bone)) continue;
            Object id = name.invoke(bone);
            if (!(id instanceof String)) continue;
            String key = jointKey((String)id);
            if (key == null || joints.containsKey(key)) continue;
            Object base = rest.invoke(bone);
            if (base instanceof Vector3f && ((Vector3f)base).isFinite())
                joints.put(key, new Joint(bone, new Vector3f((Vector3f)base), joints.size() * 6));
        }
        // A root or a head alone does not make a humanoid. Leave unrelated rigs intact.
        if (!joints.containsKey("rightarm") && !joints.containsKey("leftarm")
                && !joints.containsKey("rightleg") && !joints.containsKey("leftleg")) joints.clear();
    }

    private float read(Object bone, int i) throws ReflectiveOperationException {
        try {
            return (float)read[i].invokeExact(bone);
        } catch (Throwable failure) {
            if (failure instanceof Error) throw (Error)failure;
            throw new ReflectiveOperationException(failure);
        }
    }

    private void write(Object bone, int i, float value) throws ReflectiveOperationException {
        try {
            write[i].invokeExact(bone, Float.isFinite(value) ? value : 0F);
        } catch (Throwable failure) {
            if (failure instanceof Error) throw (Error)failure;
            throw new ReflectiveOperationException(failure);
        }
    }

    static String jointKey(String id) {
        String key = id.toLowerCase(Locale.ROOT).replace("_", "").replace("-", "").replace(" ", "");
        if (key.startsWith("mixamorig:")) {
            key = key.substring("mixamorig:".length());
            if (key.equals("rightleg") || key.equals("leftleg")) return key.replace("leg", "lowerleg");
        }
        switch (key) {
            case "armr":
            case "armright":
            case "rightupperarm":
            case "upperarmr":
                return "rightarm";
            case "arml":
            case "armleft":
            case "leftupperarm":
            case "upperarml":
                return "leftarm";
            case "legr":
            case "rightupleg":
            case "legright":
            case "rightthigh":
            case "rightupperleg":
            case "thighr":
                return "rightleg";
            case "legl":
            case "leftupleg":
            case "legleft":
            case "leftthigh":
            case "leftupperleg":
            case "thighl":
                return "leftleg";
            case "rightcalf":
            case "rightshin":
                return "rightlowerleg";
            case "leftcalf":
            case "leftshin":
                return "leftlowerleg";
            case "rightlowerarm":
                return "rightforearm";
            case "leftlowerarm":
                return "leftforearm";
            case "root":
            case "mroot":
            case "mallbody":
            case "allbody":
            case "upbody":
            case "mupbody":
            case "upperbody":
            case "mupperbody":
            case "downbody":
            case "body":
            case "tail":
            case "torso":
            case "head":
            case "allhead":
            case "mhead":
            case "arm":
            case "leg":
            case "leftarm":
            case "rightarm":
            case "leftleg":
            case "rightleg":
            case "leftlowerleg":
            case "rightlowerleg":
            case "leftforearm":
            case "rightforearm":
            case "lefthand":
            case "righthand":
            case "leftfoot":
            case "rightfoot":
                return key;
            default:
                return null;
        }
    }

    static final class Frame implements AutoCloseable {
        private final YsmRig rig;
        private final float[] saved;
        private boolean open;

        Frame(YsmRig rig) throws ReflectiveOperationException {
            this.rig = rig;
            saved = new float[rig.joints.size() * 6];
            for (Joint joint : rig.joints.values()) {
                for (int i = 0; i < 6; i++)
                    saved[joint.offset + i] = rig.read(joint.bone, i);
            }
            open = true;
        }

        private void reset() throws ReflectiveOperationException {
            for (Joint j : rig.joints.values()) {
                for (int i = 0; i < 6; i++)
                    rig.write(j.bone, i, i < 3 ? j.rest.get(i) : 0F);
            }
        }

        private void turn(String key, float pitch, float yaw, float roll) throws ReflectiveOperationException {
            Joint j = rig.joints.get(key);
            if (j == null || !Float.isFinite(pitch + yaw + roll)) return;
            rig.write(j.bone, 0, j.rest.x - pitch);
            rig.write(j.bone, 1, j.rest.y - yaw);
            rig.write(j.bone, 2, j.rest.z + roll);
        }

        // YSM can use a knees-to-chest sitting animation. Keep the rig's seat height
        // and lower only articulated legs so they stay underneath the table.
        void sit() throws ReflectiveOperationException {
            if (rig.joints.containsKey("rightlowerleg") && rig.joints.containsKey("rightleg")) {
                turn("rightleg", -1.48F, -.1F, 0);
                turn("rightlowerleg", 1.46F, 0, 0);
            }
            if (rig.joints.containsKey("leftlowerleg") && rig.joints.containsKey("leftleg")) {
                turn("leftleg", -1.48F, .1F, 0);
                turn("leftlowerleg", 1.46F, 0, 0);
            }
        }

        // Preserve mount offsets, legs and locomotion. Clear only the parent rotations
        // that would otherwise add a second idle or falling animation to the arms.
        void play(BonePose p, MolePose reaction, float leg) throws ReflectiveOperationException {
            String body = rig.joints.containsKey("upbody") ? "upbody"
                    : rig.joints.containsKey("upperbody") ? "upperbody"
                    : rig.joints.containsKey("body") ? "body" : "torso";
            float yaw = rig.joints.containsKey(body) ? p.bodyRotY : 0;
            turn(body, p.bodyRotX, yaw, p.bodyRotZ);
            turn("arm", 0, 0, 0);
            turn("rightarm", p.rightArmRotX + (rig.joints.containsKey("rightforearm") ? 0 : .45F*p.rightForeArmRotX),
                    p.rightArmRotY - yaw, p.rightArmRotZ);
            turn("leftarm", p.leftArmRotX + (rig.joints.containsKey("leftforearm") ? 0 : .35F*p.leftForeArmRotX),
                    p.leftArmRotY - yaw, p.leftArmRotZ);
            turn("rightforearm", p.rightForeArmRotX, 0, 0);
            turn("leftforearm", p.leftForeArmRotX, 0, 0);
            turn("righthand", 0, 0, 0);
            turn("lefthand", 0, 0, 0);
            if (p.hasHeadOverride) turn("head", p.headWorldRotX - (rig.joints.containsKey(body) ? p.bodyRotX : 0),
                    p.headWorldRotY - yaw, 0);
            if (reaction != null) {
                turn("rightleg", reaction.rightLeg, 0, 0);
                turn("leftleg", reaction.leftLeg, 0, 0);
            } else if (p.kick != 0) turn("rightleg", -p.kick, 0, 0);
            if (leg != 0) turn("leftleg", -leg, 0, 0);
            if (p.tailSweep != 0) turn("tail", 0, p.tailSweep, 0);
        }

        void skate(HockeyAnimationState.Pose p, float stride) throws ReflectiveOperationException {
            reset();
            turn("leftarm", p.leftArmPitch, p.leftArmYaw, p.leftArmRoll);
            turn("rightarm", p.rightArmPitch, p.rightArmYaw, p.rightArmRoll);
            // Bedrock shoulders often have an outward bind angle. Bring the forearms
            // toward the shaft instead of carrying the stick in a spread jump pose.
            turn("rightforearm", -.32F, 0, -.34F);
            turn("leftforearm", -.46F, 0, .63F);
            float push = p.action == HockeyAnimationState.Action.NONE ? stride : 0;
            turn("leftleg", p.leftLegPitch + .21F * push, p.leftLegYaw, p.leftLegRoll - .28F * Math.max(0, -push));
            turn("rightleg", p.rightLegPitch - .21F * push, p.rightLegYaw, p.rightLegRoll + .28F * Math.max(0, push));
            float knee = p.action == HockeyAnimationState.Action.BUTTERFLY_SAVE ? .78F * p.weight : .18F;
            turn("leftlowerleg", -knee, 0, 0);
            turn("rightlowerleg", -knee, 0, 0);
            turn("head", p.hasHeadOverride ? p.headPitch : -p.bodyPitch * .6F, p.headYaw, 0);
        }

        void kick(SoccerAnimationState.Pose p) throws ReflectiveOperationException {
            reset();
            turn("leftarm", p.leftArmPitch, p.leftArmYaw, p.leftArmRoll);
            turn("rightarm", p.rightArmPitch, p.rightArmYaw, p.rightArmRoll);
            turn("leftleg", p.leftLegPitch, p.leftLegYaw, p.leftLegRoll);
            turn("rightleg", p.rightLegPitch, p.rightLegYaw, p.rightLegRoll);
            if (p.hasHeadOverride) turn("head", p.headPitch, p.headYaw, 0);
        }

        @Override public void close() {
            if (!open) return;
            open = false;
            for (Joint j : rig.joints.values()) {
                for (int i = 0; i < 6; i++) {
                    try {
                        rig.write(j.bone, i, saved[j.offset + i]);
                    } catch (ReflectiveOperationException | RuntimeException ignored) {
                        CACHE.clear();
                    }
                }
            }
        }
    }
}
