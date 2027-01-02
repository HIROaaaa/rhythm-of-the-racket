package io.github.hiroaaaa.ballsports.compat.maid.mixin;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import net.minecraft.client.render.BufferBuilder;
import net.minecraft.client.render.VertexFormat;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * YSM + Oculus/Iris 1.20.1 顶点提交冲突保护：
 * 当 Oculus 启用扩展顶点格式（iris$extending() == true）且 YSM 已批量写入完整四边形
 * （currentElementId == 0、vertexCount 为 4 的正整数倍）时，须在 Oculus 收集扩展顶点属性前跳过空提交。
 */
@Mixin(value = BufferBuilder.class, priority = 500)
abstract class YsmIrisBufferMixin {
	@Shadow private int vertexCount;
	@Shadow private int currentElementId;
	@Shadow private VertexFormat.DrawMode drawMode;

	@Unique private static volatile boolean ballsports$resolved;
	@Unique private static volatile MethodHandle ballsports$extendingHandle;

	@Unique
	private static boolean ballsports$isIrisExtending(Object self) {
		if (!ballsports$resolved) {
			ballsports$resolved = true;
			try {
				Class<?> iface = Class.forName("net.irisshaders.iris.vertices.IrisExtendedBufferBuilder");
				ballsports$extendingHandle = MethodHandles.publicLookup()
						.findVirtual(iface, "iris$extending", MethodType.methodType(boolean.class))
						.asType(MethodType.methodType(boolean.class, Object.class));
			} catch (Throwable ignored) {
				ballsports$extendingHandle = null;
			}
		}
		MethodHandle handle = ballsports$extendingHandle;
		if (handle == null) return false;
		try {
			return (boolean) handle.invokeExact(self);
		} catch (Throwable ignored) {
			return false;
		}
	}

	@Inject(method = "next", at = @At("HEAD"), cancellable = true, require = 1)
	private void ballsports$skipCompletedBatch(CallbackInfo ci) {
		if (currentElementId == 0 && vertexCount > 0 && (vertexCount & 3) == 0
				&& drawMode == VertexFormat.DrawMode.QUADS && ballsports$isIrisExtending(this)) {
			ci.cancel();
		}
	}
}
