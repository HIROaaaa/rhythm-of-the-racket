package io.github.hiroaaaa.ballsports.compat.maid.mixin;

import com.github.tartaricacid.touhoulittlemaid.client.renderer.entity.chatbubble.ChatBubbleRenderer;
import com.github.tartaricacid.touhoulittlemaid.client.renderer.entity.chatbubble.EntityGraphics;
import io.github.hiroaaaa.ballsports.core.client.MaidDialogueDisplayMode;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Suppresses Touhou Little Maid's lower-layer 3D world chat bubble exclusively for maids seated
 * at a card table while a tabletop interaction/spectator {@code Screen} is rendering that maid's
 * dialogue in its top-layer 2D overlay (above hand cards and modals), eliminating double ghosting
 * and restoring normal 3D bubbles the instant the tabletop screen closes.
 */
@Mixin(ChatBubbleRenderer.class)
public abstract class MaidChatBubbleRenderMixin {

	@Inject(method = "render", at = @At("HEAD"), cancellable = true, remap = false)
	private void ballsports$suppress3DBubbleDuringTabletopOverlay(EntityGraphics graphics, CallbackInfo ci) {
		if (graphics != null && graphics.getMaid() != null
				&& MaidDialogueDisplayMode.isTabletop3DBubbleSuppressed(graphics.getMaid().getId())) {
			ci.cancel();
		}
	}
}
