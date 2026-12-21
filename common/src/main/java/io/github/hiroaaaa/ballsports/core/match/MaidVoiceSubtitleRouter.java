package io.github.hiroaaaa.ballsports.core.match;

import io.github.hiroaaaa.ballsports.BallSportsMod;
import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;
import net.minecraft.entity.Entity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Routes maid voice subtitles by game category:
 * - sports games -> direct chat line to participants and nearby players (never HUD subtitle overlay)
 * - board/card games -> participants get S2C HUD subtitle packet only; nearby spectators get spectator chat
 * - empty-seat virtual AI -> completely silent (no UI subtitle, no chat)
 */
public final class MaidVoiceSubtitleRouter {
    public static final Identifier CHANNEL = BallSportsMod.id("maid_voice_subtitle");

    public static final class RouteResult {
        public final List<UUID> uiRecipients;
        public final List<UUID> chatRecipients;

        public RouteResult(List<UUID> uiRecipients, List<UUID> chatRecipients) {
            this.uiRecipients = uiRecipients;
            this.chatRecipients = chatRecipients;
        }
    }

    private MaidVoiceSubtitleRouter() {
    }

    public static boolean isSportGame(MaidVoiceRules.Game game) {
        if (game == null) {
            return false;
        }
        switch (game) {
            case PINGPONG:
            case BADMINTON:
            case BILLIARDS:
            case BASEBALL:
                return true;
            default:
                return false;
        }
    }

    public static boolean isSportVoiceGroup(String group) {
        return "volley".equals(group) || "whac".equals(group);
    }

    public static RouteResult route(Map<UUID, Double> playerDistSq, Set<UUID> participants,
                                    double radius, boolean virtualAi) {
        return route(playerDistSq, participants, radius, virtualAi, false);
    }

    public static RouteResult route(Map<UUID, Double> playerDistSq, Set<UUID> participants,
                                    double radius, boolean virtualAi, boolean directChatOnly) {
        List<UUID> ui = new ArrayList<UUID>();
        List<UUID> chat = new ArrayList<UUID>();
        if (virtualAi || playerDistSq == null || playerDistSq.isEmpty()) {
            return new RouteResult(ui, chat);
        }
        double limitSq = radius > 0.0 ? radius * radius : -1.0;
        for (Map.Entry<UUID, Double> entry : playerDistSq.entrySet()) {
            UUID id = entry.getKey();
            if (id == null) {
                continue;
            }
            boolean isParticipant = participants != null && participants.contains(id);
            Double distSq = entry.getValue();
            boolean inRange = limitSq > 0.0 && distSq != null && distSq.doubleValue() <= limitSq;
            if (directChatOnly) {
                if (isParticipant || inRange) {
                    chat.add(id);
                }
                continue;
            }
            if (isParticipant) {
                ui.add(id);
                continue;
            }
            if (inRange) {
                chat.add(id);
            }
        }
        return new RouteResult(ui, chat);
    }

    public static Set<UUID> toParticipantSet(Collection<UUID> ids) {
        Set<UUID> set = new HashSet<UUID>();
        if (ids == null) {
            return set;
        }
        for (UUID id : ids) {
            if (id != null) {
                set.add(id);
            }
        }
        return set;
    }

    public static String resolveMaidDisplayName(String customName, String defaultName) {
        if (customName != null && !customName.trim().isEmpty()) {
            return customName;
        }
        return defaultName == null ? "" : defaultName;
    }

    public static String maidDisplayName(Entity maid) {
        if (maid == null) {
            return "";
        }
        Text custom = maid.getCustomName();
        String customStr = custom == null ? null : custom.getString();
        String defaultStr = maid.getType() != null && maid.getType().getName() != null
                ? maid.getType().getName().getString()
                : maid.getName().getString();
        return resolveMaidDisplayName(customStr, defaultStr);
    }

    public static Text directChat(String maidName, String translationKey) {
        String safeName = maidName == null ? "" : maidName;
        return Text.translatable("voice.ballsports.subtitle_format",
                Text.literal(safeName).formatted(Formatting.LIGHT_PURPLE),
                Text.translatable(translationKey).formatted(Formatting.WHITE)).formatted(Formatting.LIGHT_PURPLE);
    }

    public static Text spectatorChat(String maidName, String translationKey) {
        return Text.translatable("voice.ballsports.spectator_prefix").formatted(Formatting.GOLD)
                .append(directChat(maidName, translationKey));
    }

    public static void sendToParticipant(ServerPlayerEntity player, String speaker, String translationKey) {
        if (player == null || player.isDisconnected() || translationKey == null || translationKey.isEmpty()) {
            return;
        }
        final String safeSpeaker = speaker == null ? "" : speaker;
        final String safeKey = translationKey;
        BallSportsServices.PLATFORM.sendToPlayer(player, CHANNEL, buf -> {
            buf.writeString(safeSpeaker, 128);
            buf.writeString(safeKey, 256);
        });
    }

    public static void dispatchSubtitleAndChat(ServerWorld world, Entity maid, String translationKey,
                                               Collection<UUID> participants, double radius, boolean virtualAi) {
        dispatchSubtitleAndChat(world, maid, translationKey, participants, radius, virtualAi, false);
    }

    public static void dispatchSubtitleAndChat(ServerWorld world, Entity maid, String translationKey,
                                               Collection<UUID> participants, double radius, boolean virtualAi,
                                               boolean directChatOnly) {
        if (world == null || maid == null || virtualAi || translationKey == null || translationKey.isEmpty()) {
            return;
        }
        String speaker = maidDisplayName(maid);
        Map<UUID, Double> distMap = new HashMap<UUID, Double>();
        Map<UUID, ServerPlayerEntity> byUuid = new HashMap<UUID, ServerPlayerEntity>();
        for (ServerPlayerEntity p : world.getPlayers()) {
            if (p == null || p.isDisconnected()) {
                continue;
            }
            distMap.put(p.getUuid(), Double.valueOf(p.squaredDistanceTo(maid)));
            byUuid.put(p.getUuid(), p);
        }
        Set<UUID> participantSet = toParticipantSet(participants);
        RouteResult result = route(distMap, participantSet, radius, false, directChatOnly);
        for (UUID uiId : result.uiRecipients) {
            sendToParticipant(byUuid.get(uiId), speaker, translationKey);
        }
        if (!result.chatRecipients.isEmpty()) {
            Text chat = directChatOnly
                    ? directChat(speaker, translationKey)
                    : spectatorChat(speaker, translationKey);
            for (UUID chatId : result.chatRecipients) {
                ServerPlayerEntity sp = byUuid.get(chatId);
                if (sp != null && !sp.isDisconnected()) {
                    sp.sendMessage(chat, false);
                }
            }
        }
    }
}
