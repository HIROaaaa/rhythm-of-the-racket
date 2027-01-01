package io.github.hiroaaaa.ballsports.compat.maid.client;

import com.github.tartaricacid.touhoulittlemaid.api.event.client.MaidContainerGuiEvent;
import com.github.tartaricacid.touhoulittlemaid.client.gui.widget.button.MaidTabButton;
import io.github.hiroaaaa.ballsports.compat.maid.MaidPingPongCompat;
import io.github.hiroaaaa.ballsports.compat.maid.MaidPingPongConfigContainer;
import io.github.hiroaaaa.ballsports.core.registry.ModItems;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.neoforged.neoforge.common.NeoForge;
import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;

/**
 * Client-only Touhou Little Maid compatibility registration.
 * Isolated from common compat classes so dedicated servers never reference maid GUI classes.
 */
public final class MaidPingPongClientCompat {

	private static final Identifier SIDE = Identifier.of("touhou_little_maid", "textures/gui/maid_gui_side.png");

	private static void addSportsTab(MaidContainerGuiEvent.Init event) {
		int id = event.getGui().getMaid().getId();
		MaidTabButton tab = new MaidTabButton(event.getLeftPos() + 169, event.getTopPos() + 5,
				107, "main", button -> MaidPingPongCompat.openSports(id)) {
			@Override
			public void renderWidget(DrawContext context, int mouseX, int mouseY, float delta) {
				if (!this.active) context.drawTexture(SIDE, getX(), getY(), 107, 21, 24, 26);
				context.drawItem(ModItems.PINGPONG_GUIDEBOOK.getDefaultStack(), getX() + 4, getY() + 6);
			}

			@Override
			public void renderTooltip(DrawContext context, MinecraftClient client, int mouseX, int mouseY) {
				context.drawTooltip(client.textRenderer, Text.translatable("gui.ballsports.maid.difficulty.title"), mouseX, mouseY);
			}
		};
		tab.active = !(event.getGui() instanceof MaidPingPongConfigGui);
		event.addButton("ballsports:sports", tab);
	}

	private MaidPingPongClientCompat() {
	}

	public static void registerClient() {
        BallSportsServices.client().registerEndClientTick(client -> MaidBoneAnimHelper.tickModels());
        BallSportsServices.client()
                .registerClientDisconnect(MaidBoneAnimHelper::clearModelCaches);
        io.github.hiroaaaa.ballsports.core.util.YsmBridge.registerMaidDetector(
                io.github.hiroaaaa.ballsports.compat.maid.MaidSeatHeight::inspectEntity);
        io.github.hiroaaaa.ballsports.compat.maid.MaidSeatHeight.modelScale = id ->
            com.github.tartaricacid.touhoulittlemaid.client.resource.models.MaidModels.getInstance()
                .getInfo(id).map(info -> info.getRenderEntityScale()).orElse(1.0F);
        io.github.hiroaaaa.ballsports.moleroulette.client.MoleRouletteClientAnimator.modelId = entity -> {
            if (!(entity instanceof com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid)) {
                return "";
            }
            com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid maid =
                    (com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid) entity;
            return maid.isYsmModel() ? "" : maid.getModelId();
        };
        io.github.hiroaaaa.ballsports.moleroulette.client.MoleRouletteClientAnimator.modelScale =
                io.github.hiroaaaa.ballsports.compat.maid.MaidSeatHeight.modelScale;
		MaidVoiceClient.register();
		MaidChatBubbleBridge.register();
		NeoForge.EVENT_BUS.addListener(MaidPingPongClientCompat::addSportsTab);
		BallSportsServices.client().registerHandledScreen(MaidPingPongConfigContainer.TYPE, MaidPingPongConfigGui::new);
	}
}
