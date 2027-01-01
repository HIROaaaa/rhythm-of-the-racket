package io.github.hiroaaaa.ballsports.compat.maid.mixin;

import net.minecraft.client.render.BufferBuilder;
import net.minecraft.client.render.VertexFormat;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** YSM 批量写入完整四边形后没有待提交的单顶点。须在 Iris 收集 UV 地址之前跳过空提交。 */
@Mixin(value = BufferBuilder.class, priority = 500)
abstract class YsmIrisBufferMixin {
	@Shadow private long vertexPointer;
	@Shadow private int vertexCount;
	@Shadow private int currentMask;
	@Shadow @Final private VertexFormat.DrawMode drawMode;

	@Inject(method = "endVertex", at = @At("HEAD"), cancellable = true, require = 1)
	private void ballsports$skipCompletedBatch(CallbackInfo ci) {
		if (vertexPointer == -1L && vertexCount > 0 && (vertexCount & 3) == 0
				&& currentMask == 0 && drawMode == VertexFormat.DrawMode.QUADS) {
			ci.cancel();
		}
	}
}
