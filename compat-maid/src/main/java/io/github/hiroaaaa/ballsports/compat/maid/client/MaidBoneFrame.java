package io.github.hiroaaaa.ballsports.compat.maid.client;

import com.github.tartaricacid.simplebedrockmodel.client.bedrock.model.BedrockPart;
import com.github.tartaricacid.touhoulittlemaid.geckolib3.geo.animated.AnimatedGeoBone;
import net.minecraft.client.util.math.MatrixStack;

import java.util.IdentityHashMap;

/** One renderer invocation, including equipment layers. Capture only on first write,
 * after TLM has evaluated the current entity's outfit and animation. */
public final class MaidBoneFrame implements AutoCloseable {
    private static final ThreadLocal<MaidBoneFrame> CURRENT = new ThreadLocal<MaidBoneFrame>();
    private final MaidBoneFrame previous = CURRENT.get();
    private final Object actor;
    private final MatrixStack pushedStack;
    private final IdentityHashMap<Object, Runnable> undo = new IdentityHashMap<Object, Runnable>();
    private boolean closed;

    public MaidBoneFrame(Object actor) {
        this(actor, null);
    }

    private MaidBoneFrame(Object actor, MatrixStack pushedStack) {
        this.actor = actor;
        this.pushedStack = pushedStack;
        CURRENT.set(this);
    }

    public static void enter(Object actor, MatrixStack pushedStack) {
        new MaidBoneFrame(actor, pushedStack);
    }

    public static void leave(Object actor) {
        MaidBoneFrame frame = CURRENT.get();
        if (frame != null && frame.actor == actor) {
            frame.close();
        }
    }

    public static void clearAll() {
        MaidBoneFrame frame = CURRENT.get();
        while (frame != null) {
            MaidBoneFrame prev = frame.previous;
            frame.close();
            frame = prev;
        }
        CURRENT.remove();
    }

    static boolean active(Object actor) {
        MaidBoneFrame frame = CURRENT.get();
        return frame != null && frame.actor == actor;
    }

    public static float finite(float value) {
        return Float.isFinite(value) ? value : 0F;
    }

    public static BedrockPart edit(BedrockPart b) {
        MaidBoneFrame frame = CURRENT.get();
        if (frame == null) return b;
        frame.undo.computeIfAbsent(b, key -> {
            float x = finite(b.xRot), y = finite(b.yRot), z = finite(b.zRot);
            float sx = finite(b.xScale), sy = finite(b.yScale), sz = finite(b.zScale);
            float offset = finite(b.offsetY);
            boolean visible = b.visible;
            return () -> {
                b.xRot = x;
                b.yRot = y;
                b.zRot = z;
                b.xScale = sx;
                b.yScale = sy;
                b.zScale = sz;
                b.offsetY = offset;
                b.visible = visible;
            };
        });
        return b;
    }

    public static void setScale(BedrockPart b, float scale) {
        edit(b).xScale = b.yScale = b.zScale = finite(scale);
    }

    private static void save(AnimatedGeoBone b) {
        MaidBoneFrame frame = CURRENT.get();
        if (frame == null) return;
        frame.undo.computeIfAbsent(b, key -> {
            float x = finite(b.getRotationX()), y = finite(b.getRotationY()), z = finite(b.getRotationZ());
            float px = finite(b.getPositionX()), py = finite(b.getPositionY()), pz = finite(b.getPositionZ());
            float sx = finite(b.getScaleX()), sy = finite(b.getScaleY()), sz = finite(b.getScaleZ());
            return () -> {
                b.setRotation(x, y, z);
                b.setPosition(px, py, pz);
                b.setScale(sx, sy, sz);
            };
        });
    }

    public static void setRotation(AnimatedGeoBone b, float x, float y, float z) {
        save(b);
        b.setRotation(finite(x), finite(y), finite(z));
    }

    public static void addRotation(AnimatedGeoBone b, float x, float y, float z) {
        setRotation(b, b.getRotationX() + x, b.getRotationY() + y, b.getRotationZ() + z);
    }

    public static void setRotationX(AnimatedGeoBone b, float x) {
        save(b);
        b.setRotationX(finite(x));
    }

    public static void setRotationY(AnimatedGeoBone b, float y) {
        save(b);
        b.setRotationY(finite(y));
    }

    public static void setScale(AnimatedGeoBone b, float x, float y, float z) {
        save(b);
        b.setScale(finite(x), finite(y), finite(z));
    }

    public static void setPosition(AnimatedGeoBone b, float x, float y, float z) {
        save(b);
        b.setPosition(finite(x), finite(y), finite(z));
    }

    public static void setPositionY(AnimatedGeoBone b, float y) {
        save(b);
        b.setPositionY(finite(y));
    }

    public static void setPositionZ(AnimatedGeoBone b, float z) {
        save(b);
        b.setPositionZ(finite(z));
    }

    @Override
    public void close() {
        if (closed) return;
        closed = true;
        try {
            for (Runnable restore : undo.values()) restore.run();
        } finally {
            if (pushedStack != null) {
                try {
                    pushedStack.pop();
                } catch (RuntimeException ignored) {
                }
            }
            if (previous == null) CURRENT.remove();
            else CURRENT.set(previous);
        }
    }
}
