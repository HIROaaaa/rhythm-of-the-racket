package io.github.hiroaaaa.ballsports.compat.maid.moleroulette;

import com.github.tartaricacid.touhoulittlemaid.entity.chatbubble.ChatBubbleManager;
import com.github.tartaricacid.touhoulittlemaid.entity.chatbubble.IChatBubbleData;
import com.github.tartaricacid.touhoulittlemaid.entity.chatbubble.implement.TextChatBubbleData;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import io.github.hiroaaaa.ballsports.moleroulette.MoleRouletteServer;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleMaidEmotion;
import net.minecraft.text.Text;

import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Drives TLM 1.5.4 native overhead chat bubbles ({@link ChatBubbleManager} + {@link TextChatBubbleData})
 * so every Bedrock, GeckoLib, or custom maid model displays clear Mole Roulette emotions without
 * requiring custom facial bone rigs.
 */
final class MaidMoleEmotionController {
    private static final Map<UUID, Long> ACTIVE_BUBBLES = new ConcurrentHashMap<UUID, Long>();
    private static final Random RNG = new Random();

    private MaidMoleEmotionController() {
    }

    static void show(EntityMaid maid, MoleMaidEmotion emotion) {
        if (maid == null || !maid.isAlive() || emotion == null) {
            return;
        }
        UUID id = maid.getUuid();
        // Resolve reactions can precede the visibility update on a transition tick.
        if (!emotion.visibleWhileHidden() && MoleRouletteServer.isHidden(id)) {
            return;
        }
        ChatBubbleManager manager = maid.getChatBubbleManager();
        if (manager == null) {
            return;
        }
        clearBubbleOnly(manager, id);
        String face = emotion.pickKaomoji(RNG);
        TextChatBubbleData bubble = TextChatBubbleData.create(
                emotion.durationTicks,
                Text.literal(face),
                IChatBubbleData.TYPE_2,
                emotion.priority);
        long bubbleId = manager.addChatBubble(bubble);
        if (bubbleId >= 0L) {
            ACTIVE_BUBBLES.put(id, Long.valueOf(bubbleId));
        }
    }

    static void clear(EntityMaid maid) {
        if (maid == null) {
            return;
        }
        UUID id = maid.getUuid();
        ChatBubbleManager manager = maid.getChatBubbleManager();
        if (manager != null) {
            clearBubbleOnly(manager, id);
        } else {
            ACTIVE_BUBBLES.remove(id);
        }
    }

    static void clearId(UUID maidId) {
        if (maidId != null) {
            ACTIVE_BUBBLES.remove(maidId);
        }
    }

    private static void clearBubbleOnly(ChatBubbleManager manager, UUID id) {
        Long prev = ACTIVE_BUBBLES.remove(id);
        if (prev != null) {
            manager.removeChatBubble(prev.longValue());
        }
    }
}
