package io.github.hiroaaaa.ballsports.compat.maid.client;

import com.github.tartaricacid.touhoulittlemaid.config.subconfig.MaidConfig;
import com.github.tartaricacid.touhoulittlemaid.entity.chatbubble.ChatBubbleDataCollection;
import com.github.tartaricacid.touhoulittlemaid.entity.chatbubble.ChatBubbleManager;
import com.github.tartaricacid.touhoulittlemaid.entity.chatbubble.IChatBubbleData;
import com.github.tartaricacid.touhoulittlemaid.entity.chatbubble.implement.TextChatBubbleData;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import io.github.hiroaaaa.ballsports.core.client.MaidDialogueDisplayMode;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongIterator;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.Entity;
import net.minecraft.text.Text;

/**
 * Client-side Touhou Little Maid overhead chat bubble bridge.
 * Registered exclusively from {@code compat-maid} so {@code common} stays free of TLM references.
 */
final class MaidChatBubbleBridge {

	private static final double MAX_VISIBLE_DIST_SQ = 64.0D * 64.0D;
	private static final int SHORT_MOD_BUBBLE_MAX_TICKS = 140;
	private static final MaidDialogueDisplayMode.BubbleSlotTracker SLOTS =
			new MaidDialogueDisplayMode.BubbleSlotTracker();

	private MaidChatBubbleBridge() {
	}

	static void register() {
		MaidDialogueDisplayMode.registerBubbleSink(MaidChatBubbleBridge::tryShow);
		MaidDialogueDisplayMode.registerResetHook(SLOTS::clear);
	}

	static boolean tryShow(int speakerEntityId, String translationKey) {
		if (io.github.hiroaaaa.ballsports.core.client.BallSportsClientSettings.getMaidVoiceFrequency() <= 0) {
			return false;
		}
		MinecraftClient mc = MinecraftClient.getInstance();
		if (mc == null || mc.world == null || mc.player == null || speakerEntityId < 0
				|| translationKey == null || translationKey.isEmpty()) {
			return false;
		}
		Entity entity = mc.world.getEntityById(speakerEntityId);
		if (!(entity instanceof EntityMaid) || entity.isRemoved()) {
			return false;
		}
		EntityMaid maid = (EntityMaid) entity;
		if (mc.player.squaredDistanceTo(maid) > MAX_VISIBLE_DIST_SQ) {
			return false;
		}
		// Match EntityMaidRenderer preconditions so disabled bubbles fall back instead of disappearing.
		Boolean globalShow = MaidConfig.GLOBAL_MAID_SHOW_CHAT_BUBBLE != null
				? MaidConfig.GLOBAL_MAID_SHOW_CHAT_BUBBLE.get()
				: Boolean.FALSE;
		if (!Boolean.TRUE.equals(globalShow)
				|| maid.getConfigManager() == null
				|| !maid.getConfigManager().isChatBubbleShow()) {
			return false;
		}
		ChatBubbleManager manager = maid.getChatBubbleManager();
		if (manager == null) {
			return false;
		}
		ChatBubbleDataCollection collection = manager.getChatBubbleDataCollection();
		if (collection == null) {
			return false;
		}

		// Replace the previous client bubble and any short server-pushed dialogue bubble (e.g.
		// MaidNewVoice / MoleVoice) while preserving TLM's 300-tick LLM/status text bubbles.
		Long prevKey = SLOTS.getPrevious(speakerEntityId);
		if (prevKey != null) {
			collection.remove(prevKey.longValue());
		}
		LongArrayList staleKeys = new LongArrayList();
		LongIterator it = collection.keySet().iterator();
		while (it.hasNext()) {
			long key = it.nextLong();
			IChatBubbleData existing = collection.get(key);
			if (existing instanceof TextChatBubbleData && existing.existTick() <= SHORT_MOD_BUBBLE_MAX_TICKS) {
				staleKeys.add(key);
			}
		}
		for (int i = 0; i < staleKeys.size(); i++) {
			collection.remove(staleKeys.getLong(i));
		}

		Text msg = Text.translatable(translationKey);
		TextChatBubbleData next = TextChatBubbleData.create(
				MaidDialogueDisplayMode.BUBBLE_DURATION_TICKS,
				msg,
				IChatBubbleData.TYPE_2,
				MaidDialogueDisplayMode.BUBBLE_PRIORITY);
		long newKey = collection.add(next);
		if (newKey < 0L) {
			return false;
		}
		SLOTS.replace(speakerEntityId, newKey);
		manager.forceUpdateChatBubble();
		return true;
	}
}
